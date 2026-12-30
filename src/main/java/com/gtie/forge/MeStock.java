package com.gtie.forge;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.CraftingAllow;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.crafting.MECraftingInventory;
import appeng.crafting.v2.CraftingJobV2;
import appeng.me.cluster.implementations.CraftingCPUCluster;

/** Optional AE2 bridge. No grid, item key or quantity is supplied by a client. */
final class MeStock implements StockUI.Source {

    private static final int MAX_CPUS = 256, MAX_PATTERNS = 64, MAX_OUTPUTS = 64;
    static final int MAX_PLAN_PARTS = StockInput.LIMIT;
    final TileEntity drive;
    private final IGridNode node;
    final IGrid grid;
    private final MeOrders orders;
    private boolean failed;

    static boolean drive(TileEntity tile) {
        return tile instanceof IGridHost && AEApi.instance()
            .definitions()
            .blocks()
            .drive()
            .isSameAs(tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord);
    }

    static StockUI.Source bind(TileEntity drive, EntityPlayer player) {
        return new MeStock(drive, player);
    }

    private MeStock(TileEntity drive, EntityPlayer player) {
        this.drive = drive;
        node = ((IGridHost) drive).getGridNode(ForgeDirection.UNKNOWN);
        grid = node == null ? null : node.getGrid();
        orders = new MeOrders(this, player);
    }

    @Override
    public boolean accessible(EntityPlayer player) {
        if (failed || grid == null
            || !drive(drive)
            || node != ((IGridHost) drive).getGridNode(ForgeDirection.UNKNOWN)
            || node.getGrid() != grid
            || !node.isActive()) return false;
        IEnergyGrid power = grid.getCache(IEnergyGrid.class);
        ISecurityGrid security = grid.getCache(ISecurityGrid.class);
        return power != null && power.isNetworkPowered() && authorized(security, player);
    }

    static boolean authorized(ISecurityGrid security, EntityPlayer player) {
        return security != null && security.hasPermission(player, SecurityPermissions.EXTRACT)
            && security.hasPermission(player, SecurityPermissions.CRAFT);
    }

    @Override
    public StockUI.Snapshot read(StockTargets targets) {
        return orders.read(targets);
    }

    @Override
    public boolean action(StockTargets targets, StockUI.Request request, int row, BooleanSupplier valid) {
        return orders.action(targets, request, row, valid);
    }

    @Override
    public boolean acknowledge(StockTargets targets, int index, BooleanSupplier valid) {
        return orders.acknowledge(targets, index, valid);
    }

    @Override
    public void discard() {
        orders.discard();
    }

    static final class Reading {

        final StockUI.Snapshot view;
        final ICraftingGrid crafting;
        final long storage;
        final Object patterns;
        private final MeYield[] alternatives = new MeYield[StockTargets.LIMIT];
        private final IItemList<IAEItemStack> items;
        // A cluster can change capacity without changing its identity.
        final Map<ICraftingCPU, Long> idle = new HashMap<>();
        final Map<String, ICraftingCPU> jobs = new HashMap<>();
        private boolean knownJobs = true;
        private final StockDelivery[] tracked;

        Reading(StockUI.Snapshot view, ICraftingGrid crafting, long storage, Object patterns, Set<ICraftingCPU> cpus,
            IItemList<IAEItemStack> items) {
            this.items = items;
            this.tracked = new StockDelivery[view.rows.length];
            this.view = view;
            this.crafting = crafting;
            this.storage = storage;
            this.patterns = patterns;
            for (ICraftingCPU cpu : cpus) {
                if (available(cpu)) idle.put(cpu, cpu.getAvailableStorage());
                if (!cpu.isBusy()) continue;
                ICraftingLink link = cpu instanceof CraftingCPUCluster
                    ? ((CraftingCPUCluster) cpu).getLastCraftingLink()
                    : null;
                if (link == null || link.getCraftingID() == null
                    || link.getCraftingID()
                        .isEmpty())
                    knownJobs = false;
                else if (jobs.put(link.getCraftingID(), cpu) != null)
                    throw new IllegalStateException("Duplicate ME job ID");
            }
        }

        MeYield alternatives(int row) {
            return alternatives[row];
        }

        int reported(StockLedger.Entry entry) {
            if (entry.ordered == 0) return -1;
            ICraftingCPU cpu = jobs.get(entry.job);
            if (cpu == null) {
                if (entry.outcome == StockLedger.Outcome.COMPLETE) return entry.ordered;
                if (entry.outcome == StockLedger.Outcome.CANCELLED && entry.observed > 0) return entry.observed;
                return -1;
            }
            if (entry.outcome != StockLedger.Outcome.WATCHING || !cpu.isCraftingLinkStandalone()) return -1;
            // The CPU's update listener also fires for ingredients. Only its exact final output measures this lot.
            IAEStack<?> remaining = cpu.getFinalMultiOutput();
            if (!(remaining instanceof IAEItemStack)
                || !StockTargets.matches(entry.sample, item((IAEItemStack) remaining))) return -1;
            return StockDelivery.progress(entry.ordered, entry.observed, remaining.getStackSize());
        }

        StockDelivery delivery(StockLedger.Entry entry, StockPlan amounts) {
            return new StockDelivery(entry, amounts, jobs.containsKey(entry.job), knownJobs, reported(entry));
        }

        // Consult only the current monitor list. Earlier readings may point to the same mutable list.
        long held(IAEItemStack key) {
            IAEItemStack entry = items.findPrecise(key);
            return entry == null ? 0 : entry.getStackSize();
        }

        boolean same(Reading other) {
            if (other == null || storage != other.storage
                || crafting != other.crafting
                || patterns != other.patterns
                || !idle.equals(other.idle)
                || knownJobs != other.knownJobs
                || !jobs.equals(other.jobs)
                || view.rows.length != other.view.rows.length) return false;
            for (int i = 0; i < view.rows.length; i++) {
                if (sameLine(other, i)) continue;
                if (!knownJobs || tracked[i] == null
                    || !tracked[i].advanced(other.tracked[i], view.rows[i], other.view.rows[i])) return false;
            }
            return true;
        }

        boolean sameLine(Reading other, int i) {
            StockPlan a = view.rows[i], b = other.view.rows[i];
            return a.held == b.held && a.incoming == b.incoming
                && a.batch == b.batch
                && (a.batch != StockPlan.VARIABLE
                    || alternatives[i] != null && alternatives[i].same(other.alternatives[i]));
        }
    }

    Reading inspect(StockTargets targets) {
        return inspect(targets, null);
    }

    Reading inspect(StockTargets targets, StockLedger ledger) {
        try {
            IStorageGrid storage = grid.getCache(IStorageGrid.class);
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            if (storage == null || crafting == null) return null;
            IMEMonitor<IAEItemStack> monitor = storage.getItemInventory();
            if (monitor == null) return null;
            // AE's network monitor already accounts for its storage buses. Never add a chest or cell to this list.
            NBTTagCompound data = new NBTTagCompound();
            // The pinned node persists its storage number under g. IGrid.getId() changes on restart.
            node.saveToNBT("drive", data);
            NBTTagCompound saved = data.getCompoundTag("drive");
            if (!saved.hasKey("g", 4)) return null;
            Set<ICraftingCPU> cpus = crafting.getCpus();
            Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> patterns = crafting.getCraftingMultiPatterns();
            IItemList<IAEItemStack> stock = monitor.getStorageList();
            StockUI.Snapshot view = snapshot(targets, stock, cpus, patterns);
            if (view == null) return null;
            Reading reading = new Reading(view, crafting, saved.getLong("g"), patterns, cpus, stock);
            for (int i = 0; i < view.rows.length; i++) {
                if (view.rows[i].batch != StockPlan.VARIABLE) continue;
                ItemStack sample = targets.rows.get(i).sample;
                IAEItemStack key = AEApi.instance()
                    .storage()
                    .createItemStack(sample.copy());
                reading.alternatives[i] = new MeYield(sample, patterns.get(key));
            }
            if (ledger != null) {
                List<StockLedger.Entry> entries = ledger.deliveries(reading.storage, targets, view.rows);
                if (!entries.isEmpty()) {
                    ItemStack[] samples = new ItemStack[entries.size()];
                    for (int i = 0; i < samples.length; i++) samples[i] = entries.get(i).sample;
                    StockPlan[] amounts = quantities(samples, stock, cpus, null);
                    view.deliveries = new StockDelivery[samples.length];
                    for (int i = 0; i < samples.length; i++) {
                        StockDelivery delivery = reading.delivery(entries.get(i), amounts[i]);
                        view.deliveries[i] = delivery;
                        if (delivery.state == StockUI.Line.TRACKED) {
                            for (int row = 0; row < targets.rows.size(); row++) {
                                if (StockTargets.matches(delivery.sample, targets.rows.get(row).sample))
                                    reading.tracked[row] = delivery;
                            }
                        }
                    }
                }
            }
            return reading;
        } catch (RuntimeException unavailable) {
            // A third-party storage bus or pattern may fail. Invalidate this window instead of replaying stale counts.
            failed = true;
            LogManager.getLogger(GtieMod.ID)
                .warn("Cannot read ME stock. Closing stock window.", unavailable);
            return null;
        }
    }

    private static boolean available(ICraftingCPU cpu) {
        return !cpu.isBusy() && !cpu.isSuspended()
            && cpu.getAvailableStorage() > 0
            && cpu.getCraftingAllowMode() != CraftingAllow.ONLY_NONPLAYER;
    }

    static StockUI.Snapshot snapshot(StockTargets targets, IItemList<IAEItemStack> stock, Set<ICraftingCPU> cpus,
        Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> patterns) {
        if (stock == null || cpus == null || cpus.size() > MAX_CPUS) return null;
        ItemStack[] samples = new ItemStack[targets.rows.size()];
        for (int i = 0; i < samples.length; i++) samples[i] = targets.rows.get(i).sample;
        boolean free = false;
        for (ICraftingCPU cpu : cpus) if (available(cpu)) free = true;
        return new StockUI.Snapshot(quantities(samples, stock, cpus, patterns), free);
    }

    private static StockPlan[] quantities(ItemStack[] samples, IItemList<IAEItemStack> stock, Set<ICraftingCPU> cpus,
        Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> patterns) {
        long[] pending = new long[samples.length];
        // rv3-beta-1095 returns a set of active clusters. Only standalone jobs return to this ME domain.
        for (ICraftingCPU cpu : cpus) {
            if (!cpu.isBusy() || !cpu.isCraftingLinkStandalone()) continue;
            // FinalOutput.get() shrinks on delivery. RemainingItemCount includes intermediate crafts.
            IAEStack<?> remaining = cpu.getFinalMultiOutput();
            if (remaining == null) {
                Arrays.fill(pending, StockPlan.UNKNOWN);
            } else if (remaining instanceof IAEItemStack) {
                ItemStack output = item((IAEItemStack) remaining);
                for (int i = 0; i < pending.length; i++) {
                    if (StockTargets.matches(samples[i], output)) pending[i] = cpu.isSuspended() ? StockPlan.UNKNOWN
                        : StockPlan.add(pending[i], remaining.getStackSize());
                }
            }
        }
        StockPlan[] rows = new StockPlan[pending.length];
        for (int i = 0; i < rows.length; i++) {
            ItemStack sample = samples[i];
            IAEItemStack key = AEApi.instance()
                .storage()
                .createItemStack(sample.copy());
            if (key == null || !StockTargets.matches(sample, item(key))) {
                rows[i] = new StockPlan(StockPlan.UNKNOWN, StockPlan.UNKNOWN, StockPlan.UNKNOWN);
                continue;
            }
            IAEItemStack stored = stock.findPrecise(key);
            long held = stored == null ? 0 : stored.getStackSize();
            if (held < 0 || stored != null && !StockTargets.matches(sample, item(stored))) held = StockPlan.UNKNOWN;
            long size = patterns == null ? StockPlan.UNKNOWN : batch(sample, patterns.get(key));
            rows[i] = new StockPlan(held, pending[i], size);
        }
        return rows;
    }

    // V2 extraction tasks add physical stacks. Crafted outputs use the separate requestable count.
    static Map<IAEItemStack, Long> inputs(CraftingJobV2<?> job, StockBudget<IAEItemStack> budget) {
        if (job.getContext()
            .getResolvedTasks()
            .size() > MAX_PLAN_PARTS) {
            budget.incomplete();
            return Collections.emptyMap();
        }
        IItemList<IAEStack<?>> plan = AEApi.instance()
            .storage()
            .createAEStackList();
        job.populatePlan(plan);
        Map<IAEItemStack, Long> cost = new LinkedHashMap<>();
        int scanned = 0;
        for (IAEStack<?> part : plan) {
            if (++scanned > MAX_PLAN_PARTS) {
                budget.incomplete();
                return Collections.emptyMap();
            }
            if (part.getStackSize() == 0) continue;
            if (!(part instanceof IAEItemStack) || part.getStackSize() < 0) {
                budget.incomplete();
                continue;
            }
            IAEItemStack key = ((IAEItemStack) part).copy();
            key.reset();
            key.setStackSize(1);
            if (StockInput.supported(item(key.copy()))) cost.put(key, part.getStackSize());
            else budget.incomplete();
        }
        return cost;
    }

    // Like AE2's confirmation screen, compare a simulated plan with its starting inventory, never the live bus.
    static Map<IAEItemStack, Long> missingInputs(CraftingJobV2<?> job, StockBudget<IAEItemStack> budget) {
        if (!job.isSimulation() || job.isCancelled()) return Collections.emptyMap();
        MECraftingInventory initial = job.getStorageAtBeginning();
        if (initial == null) return Collections.emptyMap();
        return budget.shortages(inputs(job, budget), key -> {
            // Capping the simulated read at this job's cost would hide surplus available to other ready jobs.
            IAEItemStack request = key.copy();
            request.setStackSize(Long.MAX_VALUE);
            IAEItemStack found = initial.extractItems(request, Actionable.SIMULATE);
            if (found == null) return 0;
            return StockTargets.matches(item(key.copy()), item(found.copy())) ? found.getStackSize() : -1;
        });
    }

    // AE craftable-only entries can have a physical size of zero. Compare identity on a fresh copy.
    static ItemStack item(IAEItemStack stack) {
        ItemStack result = stack.getItemStack();
        result.stackSize = 1;
        return result;
    }

    private static long batch(ItemStack sample, List<ICraftingPatternDetails> patterns) {
        if (patterns == null || patterns.isEmpty()) return 0;
        if (patterns.size() > MAX_PATTERNS) return StockPlan.UNKNOWN;
        long size = 0;
        for (ICraftingPatternDetails pattern : patterns) {
            long units = outputUnits(sample, pattern);
            if (units <= 0) return StockPlan.UNKNOWN;
            // Keep checking later patterns. One malformed output makes the whole set unknown.
            size = size == 0 || size == units ? units : StockPlan.VARIABLE;
        }
        return size;
    }

    static long outputUnits(ItemStack sample, ICraftingPatternDetails pattern) {
        if (pattern == null) return StockPlan.UNKNOWN;
        IAEStack<?>[] outputs = pattern.getCondensedAEOutputs();
        if (outputs == null || outputs.length > MAX_OUTPUTS) return StockPlan.UNKNOWN;
        long units = 0;
        for (IAEStack<?> output : outputs) {
            if (output == null || output.getStackSize() <= 0) return StockPlan.UNKNOWN;
            if (output instanceof IAEItemStack && StockTargets.matches(sample, item((IAEItemStack) output)))
                units = StockPlan.add(units, output.getStackSize());
        }
        return units;
    }
}
