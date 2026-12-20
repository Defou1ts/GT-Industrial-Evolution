package com.gtie.forge;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import org.apache.logging.log4j.LogManager;

import appeng.api.AEApi;
import appeng.api.config.CraftingAllow;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;

/** Optional AE2 bridge. No grid, item key or quantity is supplied by a client. */
final class MeStock implements StockUI.Source {

    private static final int MAX_CPUS = 256, MAX_PATTERNS = 64, MAX_OUTPUTS = 64;
    private final TileEntity drive;
    private final IGridNode node;
    private final IGrid grid;
    private boolean failed;

    static boolean drive(TileEntity tile) {
        return tile instanceof IGridHost && AEApi.instance()
            .definitions()
            .blocks()
            .drive()
            .isSameAs(tile.getWorldObj(), tile.xCoord, tile.yCoord, tile.zCoord);
    }

    static StockUI.Source bind(TileEntity drive) {
        return new MeStock(drive);
    }

    private MeStock(TileEntity drive) {
        this.drive = drive;
        node = ((IGridHost) drive).getGridNode(ForgeDirection.UNKNOWN);
        grid = node == null ? null : node.getGrid();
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
        try {
            IStorageGrid storage = grid.getCache(IStorageGrid.class);
            ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
            if (storage == null || crafting == null) return null;
            IMEMonitor<IAEItemStack> monitor = storage.getItemInventory();
            if (monitor == null) return null;
            // AE's network monitor already accounts for its storage buses. Never add a chest or cell to this list.
            return snapshot(targets, monitor.getStorageList(), crafting.getCpus(), crafting.getCraftingMultiPatterns());
        } catch (RuntimeException unavailable) {
            // A third-party storage bus or pattern may fail. Invalidate this window instead of replaying stale counts.
            failed = true;
            LogManager.getLogger(GtieMod.ID)
                .warn("Cannot read ME stock. Closing stock window.", unavailable);
            return null;
        }
    }

    static StockUI.Snapshot snapshot(StockTargets targets, IItemList<IAEItemStack> stock, Set<ICraftingCPU> cpus,
        Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> patterns) {
        if (stock == null || cpus == null || cpus.size() > MAX_CPUS) return null;
        long[] pending = new long[targets.rows.size()];
        boolean free = false;
        // rv3-beta-1095 returns a set of active clusters. Only standalone jobs return to this ME domain.
        for (ICraftingCPU cpu : cpus) {
            if (!cpu.isBusy()) {
                if (!cpu.isSuspended() && cpu.getAvailableStorage() > 0
                    && cpu.getCraftingAllowMode() != CraftingAllow.ONLY_NONPLAYER) free = true;
                continue;
            }
            if (!cpu.isCraftingLinkStandalone()) continue;
            // FinalOutput.get() shrinks on delivery. RemainingItemCount includes intermediate crafts.
            IAEStack<?> remaining = cpu.getFinalMultiOutput();
            if (remaining == null) {
                Arrays.fill(pending, StockPlan.UNKNOWN);
            } else if (remaining instanceof IAEItemStack) {
                ItemStack output = item((IAEItemStack) remaining);
                for (int i = 0; i < pending.length; i++) {
                    if (StockTargets.matches(targets.rows.get(i).sample, output))
                        pending[i] = cpu.isSuspended() ? StockPlan.UNKNOWN
                            : StockPlan.add(pending[i], remaining.getStackSize());
                }
            }
        }
        StockPlan[] rows = new StockPlan[pending.length];
        for (int i = 0; i < rows.length; i++) {
            ItemStack sample = targets.rows.get(i).sample;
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
        return new StockUI.Snapshot(rows, free);
    }

    // AE craftable-only entries can have a physical size of zero. Compare identity on a fresh copy.
    private static ItemStack item(IAEItemStack stack) {
        ItemStack result = stack.getItemStack();
        result.stackSize = 1;
        return result;
    }

    private static long batch(ItemStack sample, List<ICraftingPatternDetails> patterns) {
        if (patterns == null || patterns.isEmpty()) return 0;
        if (patterns.size() > MAX_PATTERNS) return StockPlan.UNKNOWN;
        long size = 0;
        for (ICraftingPatternDetails pattern : patterns) {
            IAEStack<?>[] outputs = pattern.getCondensedAEOutputs();
            if (outputs == null || outputs.length > MAX_OUTPUTS) return StockPlan.UNKNOWN;
            long units = 0;
            for (IAEStack<?> output : outputs) {
                if (output instanceof IAEItemStack && StockTargets.matches(sample, item((IAEItemStack) output)))
                    units = StockPlan.add(units, output.getStackSize());
            }
            // Differing alternatives need a real crafting calculation before rounding is known.
            if (units <= 0 || size != 0 && size != units) return StockPlan.UNKNOWN;
            size = units;
        }
        return size;
    }
}
