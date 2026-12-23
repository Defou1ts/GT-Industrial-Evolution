package com.gtie.forge;

import static gregtech.api.enums.MetaTileEntityIDs.BENDING_MACHINE_HV;
import static gregtech.api.enums.MetaTileEntityIDs.CHEST_BUFFER_HV;
import static gregtech.api.enums.MetaTileEntityIDs.WIREMILL_HV;
import static gregtech.api.recipe.RecipeMaps.benderRecipes;
import static gregtech.api.recipe.RecipeMaps.wiremillRecipes;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.recipe.RecipeMap;
import gregtech.common.tileentities.automation.MTEChestBuffer;

/** One manually operated HV cell. The native machines own all processing, power and in-flight storage. */
final class FabricationPair {

    private final EntityPlayer owner;
    private final World world;
    private final Pos pos;
    private final TileEntityChest buffer;
    private final BaseMetaTileEntity[] hosts;
    private final MTEBasicMachineWithRecipe[] machines;
    private final ForgeDirection[] ports;
    private final FabricationOutlet outlet;
    private final long opened;
    private final int slot;
    final int single;
    private boolean spent;
    Transfer transfer;
    private FabricationPlan suppliedPair, partialLoad, partialPreset;
    private int suppliedBatches = 1;
    private boolean suppliedOnCharge;
    private BufferRoute supplyRoute;
    private FabricationPlan proposedRoute, proposedLoad, stockPage, repeatPage;
    private LastTotals repeatTargets;
    private MaterialList materials, pairedRefill;
    private FabricationPlan refillPreset;
    boolean preferRefill;

    MaterialList materials() {
        if (pairedRefill != null) return pairedRefill;
        return stockPage != null ? stockPage.refill : materials;
    }

    boolean canViewMaterials(EntityPlayer actor) {
        MaterialList list = materials();
        return list != null && valid(actor) && (list.local() || supplyRoute != null && supplyRoute.valid(actor));
    }

    // No world or player is retained by a session hint. Replacing any part invalidates the match.
    static final class Station {

        private final WeakReference<EntityPlayer> owner;
        private final WeakReference<TileEntityChest> inlet;
        private final WeakReference<MTEBasicMachineWithRecipe> bend, wire;
        private final WeakReference<BaseMetaTileEntity> outlet;

        Station(FabricationPair section) {
            owner = new WeakReference<>(section.owner);
            inlet = new WeakReference<>(section.buffer);
            bend = new WeakReference<>(section.machines[0]);
            wire = new WeakReference<>(section.machines[1]);
            outlet = new WeakReference<>(section.outlet.host);
        }

        boolean matches(FabricationPair section) {
            return section.outlet != null && section.owner == owner.get()
                && section.buffer == inlet.get()
                && section.outlet.host == outlet.get()
                && section.machines[0] == bend.get()
                && section.machines[1] == wire.get();
        }
    }

    // Only the last accepted pair of totals. Recompute availability, stock and costs on every opening.
    private static final Map<EntityPlayer, LastTotals> RECENT = new WeakHashMap<>();

    static void clearTotals() {
        RECENT.clear();
        BufferRoute.clearPortions();
    }

    private static final class LastTotals {

        private final Station station;
        private final WeakReference<TileEntityChest> recipient;
        private final Lane bend, wire;
        private final int[] goals;
        private final int bendSlot, wireSlot;

        private final BatchReceipt receipt;
        private boolean collected;

        LastTotals(FabricationPair section, FabricationPlan load) {
            SupplyPlan accepted = load.stock;
            station = new Station(section);
            recipient = new WeakReference<>(section.supplyRoute.receivingChest());
            bend = section.stockPage.lanes[0].withCycles(1);
            wire = section.stockPage.lanes[1].withCycles(1);
            goals = accepted.required.clone();
            bendSlot = section.stockPage.slot(0);
            wireSlot = section.stockPage.slot(1);
            LastTotals last = RECENT.get(section.owner);
            BatchReceipt previous = last != null && last.matches(section, section.supplyRoute)
                && Arrays.equals(goals, last.goals)
                && bend.same(last.bend)
                && wire.same(last.wire) ? last.receipt : null;
            receipt = record(accepted, load, previous);
        }

        // A recalled order only contains one input. Keep the original two verified recipes and inlet slots.
        private LastTotals(LastTotals last, SupplyPlan accepted, FabricationPlan load) {
            station = last.station;
            recipient = last.recipient;
            goals = last.goals;
            bend = last.bend;
            wire = last.wire;
            bendSlot = last.bendSlot;
            wireSlot = last.wireSlot;
            receipt = record(accepted, load, last.receipt);
        }

        private static BatchReceipt record(SupplyPlan stock, FabricationPlan load, BatchReceipt previous) {
            return BatchReceipt.record(
                stock,
                load.includes(0) ? load.lanes[0].forecast.stackSize : 0,
                load.includes(1) ? load.lanes[1].forecast.stackSize : 0,
                previous);
        }

        private boolean hasBatch() {
            return receipt != null && receipt.complete;
        }

        private boolean matches(FabricationPair section, BufferRoute route) {
            return station.matches(section) && route != null
                && recipient.get() == route.receivingChest()
                && FabricationPreset.absent(section.owner);
        }

        MaterialList atInlet(FabricationPair section, BufferRoute route, boolean partial) {
            if (!matches(section, route)) return null;
            int[] slots = new int[2];
            int count = 0;
            int expectedStacks = partial ? (bend.feed.isItemEqual(wire.feed) ? 1 : 2) : 0;
            for (int i = 0; i < section.buffer.getSizeInventory(); i++) {
                if (section.buffer.getStackInSlot(i) == null) continue;
                if (count == expectedStacks) return null;
                slots[count++] = i;
            }
            boolean depleted = count == 1 && expectedStacks == 2;
            if (count != expectedStacks && !depleted) return null;
            // Recheck one cycle per recipe using the confirmed samples. No synthetic source slots.
            Lane first = section.lane(0, bend.feed);
            Lane second = section.lane(1, wire.feed);
            if (first == null || second == null || !bend.same(first) || !wire.same(second)) return null;
            SupplyPlan stock = route.materials(first.forecast, second.forecast);
            if (stock == null) return null;
            System.arraycopy(goals, 0, stock.required, 0, 2);
            MaterialList result = MaterialList.count(section.owner, section.pos, stock, first, second);
            for (int i = 0; i < count; i++) {
                if (!result.includeInlet(slots[i], section.buffer.getStackInSlot(slots[i]))) return null;
            }
            if (depleted && !result.restoreEmptySlot(bendSlot, wireSlot)) return null;
            // Once both shortages are covered, offer only the products from the confirmed loads.
            int[] made = collected || receipt == null ? null : receipt.pickup(stock);
            if (made != null) {
                result.pickup = route.pickup(result, made, section, section.buffer);
                if (result.pickup != null) {
                    int[] exact = result.pickup.withoutSurplus(stock);
                    if (exact != null) result.exact = route.pickup(result, exact, section, section.buffer);
                }
            }
            // The shortfall for a finished batch only exists after the chosen withdrawal.
            if (result.pickup == null) {
                // A deferred mixed deposit belongs to a confirmed withdrawal. Leave one-product repeats alone.
                if (partial && (result.transferCount() == 0 || !result.shared() && !(collected && result.needsPair())))
                    return null;
                result.deposit = section.owner.inventory.getItemStack() == null && result.fits(section);
            }
            return result;
        }

        FabricationPlan fromRemaining(FabricationPair section, BufferRoute route) {
            if (bend.feed.isItemEqual(wire.feed) || !matches(section, route)) return null;
            int slot = section.soleInput();
            if (slot < 0) return null;
            ItemStack stack = section.buffer.getStackInSlot(slot);
            int active = stack.isItemEqual(bend.feed) ? 0 : 1;
            Lane working = active == 0 ? bend : wire;
            Lane idle = active == 0 ? wire : bend;
            if (!stack.isItemEqual(working.feed)) return null;
            // Simulate one old cycle to check the covered product's recipe and selector.
            // Only the real stack enters the active quote. Never allocate a slot for the missing feed.
            Lane checked = section.lane(1 - active, idle.feed);
            if (checked == null || !idle.same(checked)) return null;
            FabricationPlan quote = section.delivery(active, slot, stack);
            if (quote == null || !working.same(quote.lanes[active].withCycles(1))) return null;
            quote.recalled = true;
            return route.repeat(quote, idle.forecast, goals) ? quote : null;
        }

        void suggest(FabricationPair section, FabricationPlan page) {
            if (station.matches(section) && recipient.get() == section.supplyRoute.receivingChest()
                && bend.same(page.lanes[0].withCycles(1))
                && wire.same(page.lanes[1].withCycles(1))) page.previousTotals = goals.clone();
        }
    }

    // A short-lived receipt for one actual top-up. Keep only a quote and weak session references.
    static final class Transfer {

        private final Station station;
        private final int slot, bendTarget, wireTarget;
        private final long tick;
        private final FabricationPlan load;

        private final boolean fromPreset;
        FabricationPlan partialPreset;
        int presetBatches;
        private boolean onCharge;

        Transfer(FabricationPair section, FabricationPlan load, int bendTarget, int wireTarget, boolean fromPreset) {
            this.fromPreset = fromPreset;
            this.load = load;
            this.bendTarget = bendTarget;
            this.wireTarget = wireTarget;
            tick = section.world.getTotalWorldTime();
            slot = section.slot;
            station = new Station(section);
        }

        boolean requireCharge(BatchPower.Sample sample) {
            if (sample == null || !sample.covers(load)) return false;
            onCharge = true;
            return true;
        }

        static boolean current(long age) {
            return age >= 0 && age <= 600;
        }

        private void suggest(FabricationPair section, FabricationPlan page) {
            if (page == null || !station.matches(section)
                || section.slot != slot
                || !current(section.world.getTotalWorldTime() - tick)) return;
            // A shared buffer transfer uses product targets. Repeated presets carry their original multiplier.
            if (load.shared() && presetBatches == 0) {
                if (page.permits(load)) page.suggest(bendTarget, wireTarget);
            } else if (fromPreset) {
                int batches = Math.max(1, presetBatches);
                if (section.preset(page)
                    .repeated(batches)
                    .matches(page, load)) {
                    section.suppliedPair = load;
                    section.suppliedBatches = batches;
                    section.suppliedOnCharge = onCharge;
                }
            } else {
                FabricationPlan route = page.matchingRoute(load);
                if (route == null) return;
                if (load.single >= 0) route.suggestSingle(load.single == 0 ? bendTarget : wireTarget);
                else if (route.suggestPair(bendTarget, wireTarget) && partialPreset != null) {
                    section.partialLoad = load;
                    section.partialPreset = partialPreset;
                }
            }
        }
    }

    // Keep a usable manual split on the lid. A side click can refill even when the remaining
    // stack could run both machines. With no usable page, offer the same review on the lid.
    FabricationPlan openingForTool() {
        FabricationPlan page = openingPreview();
        // A side click requests a full refill even when a smaller manual pair is possible on the lid.
        if (section() && single < 0
            && (page == null || preferRefill)
            && materials() == null
            && suppliedPair == null
            && partialLoad == null
            && valid(owner)) {
            materials = PresetRefill.local(this, owner, buffer);
            if (materials != null) return null;
        }
        if (proposedRoute != null && proposedLoad == null) {
            pairedRefill = PresetRefill.shortage(this, owner, buffer, proposedRoute);
            page.refill = pairedRefill;
            return page;
        }
        if (!section() || single >= 0
            || materials() != null
            || FabricationPreset.absent(owner)
            || page != null && !(preferRefill && page.shared() && (page.goalRoute() == null || page.splitSupply()))
            || !valid(owner)) return page;
        BaseMetaTileEntity host = outlet.host;
        BufferRoute candidate = BufferRoute.bind(owner, new Pos(pos.dimension, host.xCoord, pos.y, host.zCoord), host);
        FabricationPlan saved = candidate == null ? null : candidate.receiver();
        if (saved == null) return page;
        MaterialList refill = PresetRefill.quote(this, owner, buffer, candidate, saved);
        if (refill == null) return page;
        refillPreset = saved;
        materials = refill;
        supplyRoute = candidate;
        return null;
    }

    FabricationPlan openingPreview() {
        pairedRefill = null;
        refillPreset = null;
        Transfer previous = transfer;
        transfer = null;
        suppliedPair = partialLoad = partialPreset = null;
        suppliedBatches = 1;
        suppliedOnCharge = false;
        FabricationPlan page = preview();
        if (previous != null) previous.suggest(this, page);
        supplyRoute = null;
        proposedRoute = proposedLoad = stockPage = repeatPage = null;
        repeatTargets = null;
        materials = null;
        FabricationPreset request = page == null ? null : preset(page);
        if (section() && single < 0
            && suppliedPair == null
            && (page == null ? valid(owner)
                : page.goalRoute() == null && page.target(0) == 0
                    && (request == FabricationPreset.BLOCKED || request == FabricationPreset.EMPTY))) {
            BaseMetaTileEntity host = outlet.host;
            BufferRoute candidate = BufferRoute
                .bind(owner, new Pos(pos.dimension, host.xCoord, host.yCoord, host.zCoord), host);
            if (candidate == null) return page;
            if (page == null) {
                FabricationPlan choice = independentChoices();
                if (choice != null && preset(choice) == FabricationPreset.EMPTY) {
                    page = choice;
                    request = FabricationPreset.EMPTY;
                }
            }
            if (request == FabricationPreset.EMPTY) {
                page.stock = candidate.stock(page);
                if (page.stock != null) {
                    stockPage = page;
                    supplyRoute = candidate;
                    LastTotals last = RECENT.get(owner);
                    if (last != null) {
                        last.suggest(this, page);
                        if (page.previousTotals != null && (page.shared() || last.hasBatch())
                            && page.stock.topUp(page, page.previousTotals[0], page.previousTotals[1]) == null) {
                            page.refill = last.atInlet(this, candidate, true);
                            if (page.refill != null) repeatTargets = last;
                        }
                    }
                } else if (page.oneAtATime()) page = null;
            }
            if (page == null || request == FabricationPreset.EMPTY && page.shared()) {
                LastTotals last = RECENT.get(owner);
                if (last != null) {
                    if (page == null) {
                        materials = last.atInlet(this, candidate, false);
                        if (materials != null) {
                            repeatTargets = last;
                            supplyRoute = candidate;
                            return null;
                        }
                    }
                    // The surviving stack may itself support a different manual pair.
                    // Keep that page for Edit, but price the withdrawal against the actual last recipes.
                    if (last.hasBatch() && !last.bend.feed.isItemEqual(last.wire.feed) && soleInput() >= 0) {
                        MaterialList offer = last.atInlet(this, candidate, true);
                        if (offer != null) {
                            repeatTargets = last;
                            supplyRoute = candidate;
                            if (page == null) materials = offer;
                            else {
                                stockPage = page;
                                page.refill = offer;
                            }
                            return page;
                        }
                    }
                    repeatPage = last.fromRemaining(this, candidate);
                    if (repeatPage != null) {
                        repeatTargets = last;
                        repeatPage.regular = page;
                        return repeatPage;
                    }
                }
            }
            if (request == FabricationPreset.EMPTY) return page;
            if (page == null || page.shared()) {
                FabricationPlan offered = oneStackSupply(candidate, page);
                if (offered == null) return page;
                page = offered;
            } else if (!candidate.propose(page)) return page;
            proposedRoute = page.goalRoute();
            proposedLoad = proposedRoute.supply.order(proposedRoute);
            supplyRoute = candidate;
        }
        return page;
    }

    private FabricationPlan oneStackSupply(BufferRoute candidate, FabricationPlan page) {
        // A shared page already proves there is just one stack. Keep its manual split available.
        if (page != null) return page.shared() ? candidate.proposeFromStack(page, page) : null;
        int source = soleInput();
        if (source < 0) return null;
        ItemStack input = buffer.getStackInSlot(source);
        return candidate.proposeFromStack(delivery(0, source, input), delivery(1, source, input));
    }

    private int soleInput() {
        int source = -1;
        for (int i = 0; i < buffer.getSizeInventory(); i++) {
            if (buffer.getStackInSlot(i) == null) continue;
            if (source >= 0) return -1;
            source = i;
        }
        return source;
    }

    // Keep per-machine quotes separate. Only a stock order with one covered lane may spend this lot.
    private FabricationPlan independentChoices() {
        int source = soleInput();
        if (source < 0) return null;
        return independentChoices(source, buffer.getStackInSlot(source));
    }

    // Mirror the choice offered on reopening, including one ingot for a single uncovered product.
    FabricationPlan sharedRefill(ItemStack input) {
        FabricationPlan pair = sharedDelivery(0, input);
        return pair == null ? independentChoices(0, input) : pair;
    }

    private FabricationPlan independentChoices(int source, ItemStack input) {
        FabricationPlan choices = new FabricationPlan(pos);
        for (int i = 0; i < 2; i++) {
            FabricationPlan quote = delivery(i, source, input);
            if (quote == null) return null;
            choices.lanes[i] = quote.lanes[i];
            choices.source(i, source, input.stackSize);
        }
        return choices.oneAtATime() && choices.distinctProducts() ? choices : null;
    }

    private static BaseMetaTileEntity neighbor(World world, Pos pos, int dx, int dz, int id) {
        int x = pos.x + dx, z = pos.z + dz;
        if ((x >> 4) != (pos.x >> 4) || (z >> 4) != (pos.z >> 4) || !world.blockExists(x, pos.y, z)) return null;
        TileEntity tile = world.getTileEntity(x, pos.y, z);
        if (!(tile instanceof BaseMetaTileEntity)) return null;
        BaseMetaTileEntity host = (BaseMetaTileEntity) tile;
        return host.getMetaTileID() == id && host.getMetaTileEntity() != null
            && host.getMetaTileEntity()
                .getClass() == (id == CHEST_BUFFER_HV.ID ? MTEChestBuffer.class : MTEBasicMachineWithRecipe.class)
                    ? host
                    : null;
    }

    static FabricationPair bind(EntityPlayer player, Pos pos, TileEntity tile) {
        World world = player.worldObj;
        if (tile == null || world.isRemote
            || pos.dimension != player.dimension
            || !world.blockExists(pos.x, pos.y, pos.z)
            || world.getTileEntity(pos.x, pos.y, pos.z) != tile) return null;
        if (tile.getClass() == TileEntityChest.class) return fromChest(player, pos, (TileEntityChest) tile, -1);
        if (!(tile instanceof BaseMetaTileEntity)) return null;
        int id = ((BaseMetaTileEntity) tile).getMetaTileID();
        int single = id == BENDING_MACHINE_HV.ID ? 0 : id == WIREMILL_HV.ID ? 1 : -1;
        if (single < 0) return null;

        // A direct tool click selects the native host, never a client-supplied machine index.
        FabricationPair match = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (side.offsetY != 0) continue;
            int x = pos.x + side.offsetX, z = pos.z + side.offsetZ;
            if ((x >> 4) != (pos.x >> 4) || (z >> 4) != (pos.z >> 4) || !world.blockExists(x, pos.y, z)) continue;
            TileEntity inlet = world.getTileEntity(x, pos.y, z);
            if (inlet == null || inlet.getClass() != TileEntityChest.class) continue;
            FabricationPair candidate = fromChest(
                player,
                new Pos(pos.dimension, x, pos.y, z),
                (TileEntityChest) inlet,
                single);
            if (candidate == null || !candidate.section() || candidate.hosts[single] != tile) continue;
            if (match != null) return null;
            match = candidate;
        }
        return match;
    }

    private static FabricationPair fromChest(EntityPlayer player, Pos pos, TileEntityChest chest, int single) {
        World world = player.worldObj;
        FabricationPair found = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (side.offsetY != 0) continue;
            BaseMetaTileEntity bend = neighbor(world, pos, side.offsetX, side.offsetZ, BENDING_MACHINE_HV.ID);
            if (bend == null) continue;
            for (ForgeDirection other : ForgeDirection.VALID_DIRECTIONS) {
                if (other.offsetY != 0 || other == side) continue;
                BaseMetaTileEntity wire = neighbor(world, pos, other.offsetX, other.offsetZ, WIREMILL_HV.ID);
                if (wire == null) continue;
                FabricationOutlet outlet = null;
                if (other != side.getOpposite()) {
                    BaseMetaTileEntity corner = neighbor(
                        world,
                        pos,
                        side.offsetX + other.offsetX,
                        side.offsetZ + other.offsetZ,
                        CHEST_BUFFER_HV.ID);
                    if (corner == null) continue;
                    outlet = new FabricationOutlet(corner);
                }
                if (found != null) return null;
                found = new FabricationPair(player, pos, chest, bend, wire, side, other, outlet, single);
            }
        }
        return found;
    }

    private FabricationPair(EntityPlayer player, Pos pos, TileEntityChest buffer, BaseMetaTileEntity bend,
        BaseMetaTileEntity wire, ForgeDirection side, ForgeDirection other, FabricationOutlet outlet, int single) {
        this.single = single;
        this.outlet = outlet;
        this.owner = player;
        this.world = player.worldObj;
        this.pos = pos;
        this.buffer = buffer;
        hosts = new BaseMetaTileEntity[] { bend, wire };
        machines = new MTEBasicMachineWithRecipe[] { (MTEBasicMachineWithRecipe) bend.getMetaTileEntity(),
            (MTEBasicMachineWithRecipe) wire.getMetaTileEntity() };
        ports = new ForgeDirection[] { side.getOpposite(), other.getOpposite() };
        opened = world.getTotalWorldTime();
        slot = player.inventory.currentItem;
    }

    private boolean accessible(TileEntity tile, int x, int z) {
        return !tile.isInvalid() && tile.getWorldObj() == world
            && tile.xCoord == x
            && tile.yCoord == pos.y
            && tile.zCoord == z
            && owner.getDistanceSq(x + .5, pos.y + .5, z + .5) < 64
            && world.blockExists(x, pos.y, z)
            && world.getTileEntity(x, pos.y, z) == tile
            && ConfigurationTool.editableOnAllSides(owner, owner.getHeldItem(), new Pos(pos.dimension, x, pos.y, z));
    }

    boolean valid(EntityPlayer player) {
        long age = world.getTotalWorldTime() - opened;
        ItemStack tool = player.getHeldItem();
        if (spent || player != owner
            || player.worldObj != world
            || player.dimension != pos.dimension
            || age < 0
            || age > 600
            || !player.isEntityAlive()
            || !player.capabilities.allowEdit
            || slot != player.inventory.currentItem
            || tool == null
            || tool.stackSize != 1
            || tool.getItem() != GtieMod.configurationTool
            || !accessible(buffer, pos.x, pos.z)
            || world.getBlock(pos.x, pos.y, pos.z) != Blocks.chest
            || !world.blockExists(pos.x - 1, pos.y, pos.z)
            || !world.blockExists(pos.x + 1, pos.y, pos.z)
            || !world.blockExists(pos.x, pos.y, pos.z - 1)
            || !world.blockExists(pos.x, pos.y, pos.z + 1)
            || !buffer.isUseableByPlayer(player)
            || Blocks.chest.func_149951_m(world, pos.x, pos.y, pos.z) != buffer) return false;
        for (int i = 0; i < 2; i++) {
            BaseMetaTileEntity host = hosts[i];
            if (!accessible(host, pos.x - ports[i].offsetX, pos.z - ports[i].offsetZ)
                || host.getMetaTileID() != (i == 0 ? BENDING_MACHINE_HV.ID : WIREMILL_HV.ID)
                || host.getMetaTileEntity() != machines[i]
                || machines[i].getBaseMetaTileEntity() != host
                || !player.getUniqueID()
                    .equals(host.getOwnerUuid())
                || !host.isUseableByPlayer(player)) return false;
        }
        return outlet == null || accessible(
            outlet.host,
            pos.x - ports[0].offsetX - ports[1].offsetX,
            pos.z - ports[0].offsetZ - ports[1].offsetZ) && outlet.ready(player);
    }

    BatchPower.Sample power(EntityPlayer viewer) {
        if (!section() || !valid(viewer)) return null;
        if (refillPreset != null) {
            if (!canViewMaterials(viewer)) return null;
            for (int i = 0; i < 2; i++) {
                Lane idle = lane(i, null);
                if (idle == null || idle.selector != materials.recipes[i].selector) return null;
            }
        }
        if (materials != null && materials.local()) {
            // Only compare recipe identities here. Refill slots can differ from the original sample.
            FabricationPlan saved = presetInputs();
            if (saved == null) return null;
            for (int i = 0; i < 2; i++) {
                Lane idle = lane(i, null);
                if (idle == null || idle.selector != saved.lanes[i].selector
                    || !saved.lanes[i].same(materials.verifiedLoad.lanes[i])) return null;
            }
        }
        return BatchPower.Sample.capture(hosts, machines);
    }

    BatchPower.Sample receiverPower(EntityPlayer viewer) {
        if (supplyRoute == null || !valid(viewer)) return null;
        if (refillPreset != null) return supplyRoute.refillPower(viewer, refillPreset);
        return proposedRoute == null ? null : supplyRoute.receiverPower(viewer);
    }

    // The quote already verified both recipes. Poll only the bound machines and their start conditions.
    BatchPower.Sample powerFor(EntityPlayer viewer, FabricationPlan saved) {
        if (!valid(viewer) || !saved.same(presetInputs())) return null;
        for (int i = 0; i < 2; i++) {
            Lane idle = lane(i, null);
            if (idle == null || idle.selector != saved.lanes[i].selector) return null;
        }
        return BatchPower.Sample.capture(hosts, machines);
    }

    SectionStatus.Snapshot status(EntityPlayer viewer) {
        if (!section() || single >= 0 || !valid(viewer)) return null;
        SectionStatus.Row press = SectionStatus.Row.sample(hosts[0], machines[0], outlet, ports[1]);
        SectionStatus.Row mill = SectionStatus.Row.sample(hosts[1], machines[1], outlet, ports[0]);
        return press == null || mill == null ? null : new SectionStatus.Snapshot(press, mill, lastStock());
    }

    private SectionStatus.Totals lastStock() {
        LastTotals last = RECENT.get(owner);
        if (last == null || !last.station.matches(this)) return null;
        BaseMetaTileEntity host = outlet.host;
        BufferRoute route = BufferRoute
            .bind(owner, new Pos(pos.dimension, host.xCoord, host.yCoord, host.zCoord), host);
        if (!last.matches(this, route)) return null;
        ItemStack bend = last.bend.forecast, wire = last.wire.forecast;
        SupplyPlan stock = route.materials(bend, wire);
        if (stock == null) return null;
        System.arraycopy(last.goals, 0, stock.required, 0, 2);
        return new SectionStatus.Totals(pos, stock, bend, wire);
    }

    boolean outputsTo(TileEntity tile) {
        return outlet != null && outlet.host == tile;
    }

    boolean section() {
        return outlet != null;
    }

    // Simulate a single-machine load after topping up one inlet slot. Never stage a stack in the world.
    FabricationPlan delivery(int i, int targetSlot, ItemStack supply) {
        if (!section() || !BendingRecipe.plain(supply)) return null;
        Lane row = lane(i, supply);
        if (row == null || !row.fits()) return null;
        FabricationPlan plan = new FabricationPlan(pos, i);
        plan.lanes[i] = row;
        plan.source(i, targetSlot, supply.stackSize);
        return outlet.fit(plan, ports);
    }

    private Lane lane(int i, int source) {
        return lane(i, buffer.getStackInSlot(source));
    }

    private Lane lane(int i, ItemStack feed) {
        BaseMetaTileEntity host = hosts[i];
        MTEBasicMachineWithRecipe machine = machines[i];
        RecipeMap<?> map = i == 0 ? benderRecipes : wiremillRecipes;
        ForgeDirection port = ports[i];
        int selector = BendingRecipe.selector(machine);
        ForgeDirection output = section() ? ports[1 - i].getOpposite() : port;
        if (selector < 1 || host.getFrontFacing() != output
            || machine.doesAutoOutput() != section()
            || !host.isAllowedToWork()
            || machine.getRecipeMap() != map
            || machine.mMaxProgresstime != 0
            || machine.mProgresstime != 0
            || machine.mInputSlotCount != 2
            || machine.mOutputItems.length != 1
            || machine.mOutputItems[0] != null
            || machine.mOutputFluid != null
            || machine.getDrainableStack() != null
            || machine.getFillableStack() != null
            || machine.getStackInSlot(machine.getSpecialSlotIndex()) != null
            || machine.getStackInSlot(machine.getInputSlot()) != null
            || machine.getStackInSlot(machine.getInputSlot() + 1) != null) return null;
        ItemStack finished = machine.getStackInSlot(machine.getOutputSlot());
        if (section() && finished != null) return null;
        ItemStack stored = section() ? null : buffer.getStackInSlot(i + 2);
        if (stored != null && !BendingRecipe.plain(stored)) return null;
        if (finished != null && (!BendingRecipe.plain(finished)
            || !host.canExtractItem(machine.getOutputSlot(), finished.copy(), port.ordinal()))) return null;
        if (feed == null) return new Lane(selector, null, null, 0, 0, finished, stored, 0);
        PatternPage.Row row = BendingRecipe.preview(host, port, feed, selector, map, 512);
        if (row.state != PatternPage.State.READY) return null;
        if (section()) {
            int count = FabricationPlan
                .batch(feed.stackSize, row.input.stackSize, row.output.stackSize, row.output.getMaxStackSize());
            if (count == 0 || !host.canExtractItem(machine.getOutputSlot(), row.output.copy(), output.ordinal()))
                return null;
            feed = feed.copy();
            feed.stackSize = count;
        }
        if (!host.canInsertItem(machine.getInputSlot(), feed.copy(), port.ordinal())) return null;
        int count = FabricationPlan
            .outputCount(feed.stackSize, row.input.stackSize, row.output.stackSize, row.output.getMaxStackSize());
        if (count == 0) return null;
        ItemStack forecast = row.output.copy();
        forecast.stackSize = count;
        return new Lane(
            selector,
            feed,
            forecast,
            row.rate,
            row.ticks,
            finished,
            stored,
            section() ? feed.stackSize / row.input.stackSize : 0);
    }

    FabricationPlan preview() {
        if (!valid(owner)) return null;
        if (!section()) return route(0, 1);
        if (single >= 0) return singlePreview();
        int first = -1;
        for (int slot = 0; slot < buffer.getSizeInventory(); slot++) {
            if (buffer.getStackInSlot(slot) == null) continue;
            if (first < 0) first = slot;
            else {
                // Only inspect the first two stacks. Try both assignments, never skip an unsupported lot.
                FabricationPlan direct = route(first, slot);
                FabricationPlan reverse = route(slot, first);
                if (direct == null) return reverse;
                if (!ItemStack.areItemStacksEqual(buffer.getStackInSlot(first), buffer.getStackInSlot(slot)))
                    direct.alternate = reverse;
                return direct;
            }
        }
        return first < 0 ? null : route(first, first);
    }

    private FabricationPlan singlePreview() {
        FabricationPlan first = null;
        int seen = 0;
        for (int source = 0; source < buffer.getSizeInventory() && seen < 2; source++) {
            ItemStack stack = buffer.getStackInSlot(source);
            if (stack == null) continue;
            seen++;
            Lane row = lane(single, source);
            if (row == null || !row.fits()) continue;
            FabricationPlan plan = new FabricationPlan(pos, single);
            plan.lanes[single] = row;
            plan.source(single, source, stack.stackSize);
            FabricationPlan quoted = outlet.fit(plan, ports);
            if (quoted == null) continue;
            if (first == null) first = quoted;
            else first.alternate = quoted;
        }
        return first;
    }

    FabricationPlan sharedDelivery(int slot, ItemStack supply) {
        return section() && BendingRecipe.plain(supply) ? route(slot, slot, supply, supply) : null;
    }

    FabricationPlan presetInputs() {
        return section() ? FabricationPreset.supply(owner, pos, ports) : null;
    }

    FabricationPlan pairedDelivery(int bend, int wire, ItemStack bendInput, ItemStack wireInput) {
        if (!section() || bend < 0
            || wire < 0
            || bend == wire
            || !BendingRecipe.plain(bendInput)
            || !BendingRecipe.plain(wireInput)
            || bendInput.isItemEqual(wireInput)) return null;
        return route(bend, wire, bendInput, wireInput);
    }

    private FabricationPlan route(int bend, int wire) {
        return route(bend, wire, buffer.getStackInSlot(bend), buffer.getStackInSlot(wire));
    }

    private FabricationPlan route(int bend, int wire, ItemStack bendInput, ItemStack wireInput) {
        FabricationPlan plan = new FabricationPlan(pos);
        for (int i = 0; i < 2; i++) {
            int source = i == 0 ? bend : wire;
            ItemStack input = i == 0 ? bendInput : wireInput;
            Lane row = lane(i, input);
            if (row == null || !row.fits()) return null;
            plan.lanes[i] = row;
            if (section()) plan.source(i, source, input.stackSize);
        }
        if (plan.shared() && plan.maximum(0, 1) == 0) return null;
        if (section()) return outlet.fit(plan, ports);
        return plan.inputs() + plan.returns() > 0 ? plan : null;
    }

    FabricationPreset preset(FabricationPlan page) {
        FabricationPreset preset = FabricationPreset.offer(owner, page, ports);
        if (suppliedPair == null) return preset;
        FabricationPreset proposed = preset.repeated(suppliedBatches);
        return proposed.matches(page, suppliedPair) ? proposed.transferred(suppliedOnCharge) : preset;
    }

    boolean deposit(MaterialList shown) {
        return deposit(shown, 1);
    }

    boolean deposit(MaterialList shown, int batches) {
        return deposit(shown, batches, false);
    }

    boolean deposit(MaterialList shown, int batches, boolean onCharge) {
        return transfer(shown, null, false, batches, onCharge);
    }

    boolean collect(MaterialList shown, boolean leaveSurplus) {
        BatchPickup choice = shown == null ? null : shown.choice(leaveSurplus);
        return choice != null && transfer(shown, choice, false, 1, false);
    }

    boolean exchange(MaterialList shown, boolean leaveSurplus) {
        BatchPickup choice = shown == null ? null : shown.choice(leaveSurplus);
        return choice != null && transfer(shown, choice, true, 1, false);
    }

    private boolean transfer(MaterialList shown, BatchPickup choice, boolean exchange, int batches, boolean onCharge) {
        if (spent || shown == null || shown != materials()) return false;
        try {
            if (batches < 1 || batches > shown.batchLimit
                || !shown.local() && (onCharge || batches > 1 && refillPreset == null)) return false;
            boolean offered = choice == null ? shown.deposit : exchange ? choice.exchange != null : choice.ready;
            if (!offered || !canViewMaterials(owner)) return false;
            if (shown.local()) {
                if (choice != null) return false;
                MaterialList current = PresetRefill.local(this, owner, buffer);
                if (!shown.matches(current)) return false;
                if (!shown.verifiedLoad.same(current.verifiedLoad)) return false;
                MaterialList selected = shown.batches(batches);
                if (selected == null || !selected.complete()) return false;
                // The larger stack must still select the original recipes and fit the live outlet in full.
                FabricationPlan load = batches == 1 ? current.verifiedLoad : selected.localLoad(this);
                if (load == null) return false;
                for (int i = 0; i < 2; i++) {
                    FabricationPlan.Lane lane = load.lanes[i];
                    if (lane.cycles != selected.cycles(i) || !selected.recipes[i].same(lane.withCycles(1)))
                        return false;
                }
                Transfer receipt = new Transfer(this, load, 0, 0, true);
                if (onCharge && !receipt.requireCharge(power(owner))) return false;
                receipt.presetBatches = batches;
                if (!selected.move(owner.inventory, buffer)) return false;
                FabricationUI.INSTANCE.remember(owner, receipt);
                return true;
            }
            BaseMetaTileEntity host = outlet.host;
            BufferRoute live = BufferRoute.bind(owner, new Pos(pos.dimension, host.xCoord, pos.y, host.zCoord), host);
            if (pairedRefill != null) {
                if (choice != null || live == null
                    || live.receivingChest() != supplyRoute.receivingChest()
                    || !supplyRoute.current(proposedRoute)) return false;
                FabricationPlan page = preview();
                if (page == null || !live.propose(page)) return false;
                FabricationPlan route = page.goalRoute();
                if (!proposedRoute.same(route)) return false;
                MaterialList current = PresetRefill.shortage(this, owner, buffer, route);
                return shown.matches(current) && current.move(owner.inventory, buffer);
            }
            if (refillPreset != null) {
                if (choice != null || live == null
                    || live.receivingChest() != supplyRoute.receivingChest()
                    || !refillPreset.same(live.receiver())) return false;
                MaterialList current = PresetRefill.quote(this, owner, buffer, live, refillPreset);
                if (!shown.matches(current)) return false;
                if (batches == 1) return current.move(owner.inventory, buffer);
                MaterialList selected = current.batches(batches);
                return selected != null && selected.fits(this) && selected.move(owner.inventory, buffer);
            }
            if (repeatTargets == null || RECENT.get(owner) != repeatTargets) return false;
            MaterialList updated = repeatTargets.atInlet(this, live, shown.staged() > 0);
            if (choice == null) return shown.matches(updated) && updated.move(owner.inventory, buffer);
            if (updated == null || !shown.sameInlet(updated) || !shown.stock.same(updated.stock)) return false;
            BatchPickup current = updated.choice(choice == shown.exact);
            if (current == null || !(exchange ? choice.exchange.move(current.exchange) : choice.move(current)))
                return false;
            repeatTargets.collected = true;
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        } finally {
            spent = true;
        }
    }

    boolean confirm(FabricationPlan shown) {
        return submit(shown, false);
    }

    boolean submit(FabricationPlan shown, boolean saveOnly) {
        return submit(shown, saveOnly, false);
    }

    boolean submit(FabricationPlan shown, boolean saveOnly, boolean onCharge) {
        if (spent || shown == null || materials != null) return false;
        try {
            boolean repeat = repeatPage != null && shown.single >= 0 && shown.stock == null;
            FabricationPlan current;
            if (repeat) {
                if (saveOnly || !valid(owner) || RECENT.get(owner) != repeatTargets) return false;
                BaseMetaTileEntity host = outlet.host;
                BufferRoute live = BufferRoute
                    .bind(owner, new Pos(pos.dimension, host.xCoord, pos.y, host.zCoord), host);
                current = repeatTargets.fromRemaining(this, live);
            } else if (shown.stock != null && stockPage != null && stockPage.oneAtATime()) {
                if (!valid(owner) || shown.single < 0) return false;
                current = independentChoices();
            } else current = preview();
            boolean partial = onCharge && shown.supply != null;
            if (shown.supply != null && shown.supply.batches > 1) {
                // This is one load at A. Re-bind the path and check the original request at C, not a larger preset.
                if (saveOnly || onCharge
                    || proposedRoute == null
                    || current == null
                    || !supplyRoute.unchangedDemand(proposedRoute)) return false;
                // Shared lane ceilings are alternatives, not a single spendable pair.
                if (proposedRoute.splitSupply() ? !proposedRoute.same(current)
                    : current.matchingRoute(proposedRoute) == null) return false;
                FabricationPlan expected = proposedRoute.supply.production(proposedRoute, shown.supply.batches);
                if (!shown.same(expected) || !shown.supply.same(expected.supply)) return false;
            } else if (partial) {
                if (saveOnly || proposedRoute == null
                    || current == null
                    || current.matchingRoute(proposedRoute) == null
                    || !supplyRoute.acceptsPortion(proposedRoute, shown)) return false;
            } else if (repeat) {
                if (!repeatPage.same(current) || !repeatPage.supply.same(current.supply)) return false;
                FabricationPlan full = current.supply.order(current);
                if (full == null || !(onCharge ? full.permits(shown) : full.same(shown))) return false;
            } else if (shown.stock != null) {
                if (saveOnly || stockPage == null
                    || !stockPage.same(current)
                    || preset(current) != FabricationPreset.EMPTY
                    || !supplyRoute.unchangedStock(stockPage)) return false;
                int[] targets = shown.stock.required;
                FabricationPlan full = stockPage.stock.topUp(current, targets[0], targets[1]);
                if (full == null || !(onCharge ? full.permits(shown) : full.same(shown))) return false;
            } else if (!saveOnly && proposedRoute != null && proposedRoute.splitSupply()) {
                // Edits may change cycle counts. Revalidate both the original demand and the edited split.
                if (current == null || !current.permits(shown)
                    || !proposedRoute.same(oneStackSupply(supplyRoute, current))) return false;
            } else if (shown.same(proposedLoad) && proposedRoute.supply.active >= 0) {
                if (saveOnly || !valid(owner) || !proposedRoute.same(oneStackSupply(supplyRoute, current)))
                    return false;
            } else {
                if (current == null) return false;
                if (shown.single != single) {
                    if (saveOnly || !shown.same(proposedLoad) || current.matchingRoute(proposedRoute) == null)
                        return false;
                } else if (current.matchingRoute(shown) == null) return false;
                if (!saveOnly && shown.same(proposedLoad) && !supplyRoute.current(proposedRoute)) return false;
            }
            // A transferred pair is still only a proposal. Check the personal preset again before loading it.
            if (!saveOnly && shown.same(suppliedPair) && !preset(current).fromTransfer()) return false;
            if (section()) {
                for (int i = 0; i < 2; i++) {
                    if (!shown.includes(i)) continue;
                    if (!hosts[i]
                        .canInsertItem(machines[i].getInputSlot(), shown.lanes[i].feed.copy(), ports[i].ordinal()))
                        return false;
                }
            }
            boolean delivered = !saveOnly && shown.same(partialLoad);
            if (delivered && !partialPreset.same(presetInputs())) return false;
            // The server receipt keeps the guard even if the client sends the ordinary approval.
            if (onCharge || delivered || !saveOnly && suppliedOnCharge && shown.same(suppliedPair)) {
                BatchPower.Sample charge = power(owner);
                if (saveOnly || charge == null || !charge.covers(shown)) return false;
            }
            if (saveOnly) {
                if (!FabricationPreset.save(owner, shown, ports)) return false;
                RECENT.remove(owner);
                BufferRoute.forgetPortion(owner);
                return true;
            }
            LastTotals next = shown.stock == null ? null : new LastTotals(this, shown);
            if (repeat && repeatTargets.receipt != null && !repeatTargets.hasBatch())
                next = new LastTotals(repeatTargets, current.supply, shown);
            buffer.markDirty();
            for (int i = 0; i < 2; i++) if (shown.includes(i)) hosts[i].markDirty();
            boolean complete = false;
            try {
                move(shown, true);
                if (!matches(shown)) return false;
                if (partial) supplyRoute.rememberPortion(shown);
                else BufferRoute.forgetPortion(owner);
                if (next != null) RECENT.put(owner, next);
                else {
                    // An intervening manual load makes the next buffer delta ambiguous.
                    LastTotals last = RECENT.get(owner);
                    if (last != null && last.receipt != null && !last.hasBatch() && last.station.matches(this))
                        RECENT.remove(owner);
                }
                complete = true;
                return true;
            } finally {
                if (!complete) move(shown, false);
            }
        } catch (RuntimeException unavailable) {
            return false;
        } finally {
            spent = true;
        }
    }

    // All touched slots are native, in the same chunk, in one server call.
    // Never synthesize a forecast. Only goods physically in the output slot go back to storage.
    private void move(FabricationPlan plan, boolean forward) {
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            Lane row = plan.lanes[i];
            MTEBasicMachineWithRecipe machine = machines[i];
            if (row.finished != null) {
                machine.setInventorySlotContents(machine.getOutputSlot(), forward ? null : row.finished.copy());
                buffer.setInventorySlotContents(i + 2, forward ? row.collected() : ItemStack.copyItemStack(row.stored));
            }
            if (row.feed != null) {
                if (i == 0 || !plan.shared()) buffer.setInventorySlotContents(plan.slot(i), plan.remaining(i, forward));
                hosts[i].setInventorySlotContents(machine.getInputSlot(), forward ? row.feed.copy() : null);
            }
        }
    }

    private boolean matches(FabricationPlan plan) {
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            Lane row = plan.lanes[i];
            MTEBasicMachineWithRecipe machine = machines[i];
            if (!ItemStack.areItemStacksEqual(buffer.getStackInSlot(plan.slot(i)), plan.remaining(i, true))
                || machine.getStackInSlot(machine.getOutputSlot()) != null
                || !section() && !ItemStack.areItemStacksEqual(buffer.getStackInSlot(i + 2), row.collected())
                || !ItemStack.areItemStacksEqual(machine.getStackInSlot(machine.getInputSlot()), row.feed))
                return false;
        }
        return true;
    }
}
