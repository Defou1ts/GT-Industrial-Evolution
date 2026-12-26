package com.gtie.forge;

import static gregtech.api.enums.MetaTileEntityIDs.CHEST_BUFFER_HV;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** One approval covers at most two physical paths through adjacent HV sections. */
final class BufferRoute {

    private final EntityPlayer owner;
    private final FabricationPair source;
    private final Inlet primary, branch;
    private final BaseMetaTileEntity outlet;
    private final BufferRoute partner;
    private BufferOffer page;
    private boolean spent;

    static BufferRoute bind(EntityPlayer player, Pos pos, TileEntity tile) {
        World world = player.worldObj;
        if (!(tile instanceof BaseMetaTileEntity) || ((BaseMetaTileEntity) tile).getMetaTileID() != CHEST_BUFFER_HV.ID
            || world.isRemote
            || pos.dimension != player.dimension
            || !world.blockExists(pos.x, pos.y, pos.z)
            || world.getTileEntity(pos.x, pos.y, pos.z) != tile) return null;
        FabricationPair source = null;
        Inlet primary = null, branch = null;
        // Source inlet is diagonal to the clicked output. Only a face neighbour can receive the batch.
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int x = pos.x + dx, z = pos.z + dz;
                if ((x >> 4) != (pos.x >> 4) || (z >> 4) != (pos.z >> 4) || !world.blockExists(x, pos.y, z)) continue;
                TileEntity candidate = world.getTileEntity(x, pos.y, z);
                if (!(candidate instanceof TileEntityChest)) continue;
                Pos location = new Pos(pos.dimension, x, pos.y, z);
                FabricationPair pair = FabricationPair.bind(player, location, candidate);
                if (pair == null || !pair.section()) continue;
                if (pair.outputsTo(tile)) {
                    if (source != null) return null;
                    source = pair;
                } else if (dx == 0 || dz == 0) {
                    Inlet next = new Inlet(pair, (TileEntityChest) candidate, location, dx, dz);
                    if (primary == null) primary = next;
                    else if (branch == null) branch = next;
                    else return null;
                }
            }
        }
        if (source == null || primary == null) return null;
        return new BufferRoute(player, source, (BaseMetaTileEntity) tile, primary, branch, null);
    }

    static BufferRoute gather(EntityPlayer player, Pos pos, TileEntity tile) {
        World world = player.worldObj;
        if (!(tile instanceof TileEntityChest) || world.isRemote || pos.dimension != player.dimension) return null;
        BufferRoute first = null, second = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (side.offsetY != 0) continue;
            int x = pos.x + side.offsetX, z = pos.z + side.offsetZ;
            if ((x >> 4) != (pos.x >> 4) || (z >> 4) != (pos.z >> 4) || !world.blockExists(x, pos.y, z)) continue;
            BufferRoute route = bind(player, new Pos(pos.dimension, x, pos.y, z), world.getTileEntity(x, pos.y, z));
            if (route == null || route.primary.chest != tile || route.branch != null) continue;
            if (first == null) first = route;
            else if (second == null) second = route;
            else return null;
        }
        if (second == null || first.outlet == second.outlet) return null;
        return new BufferRoute(player, first.source, first.outlet, first.primary, null, second);
    }

    // Count only this outlet and the selected receiving chest. Other branches, inventories and
    // unfinished jobs are not stock. Refuse ambiguous inputs instead of assuming an empty inlet.
    private SupplyPlan demand(FabricationPlan route, FabricationPlan saved, int active) {
        if (route == null) return null;
        SupplyPlan result;
        if (active >= 0) {
            ItemStack made = route.lanes[active].forecast;
            int match = made.isItemEqual(saved.lanes[0].feed) ? 0 : 1;
            if (!made.isItemEqual(saved.lanes[match].feed)) return null;
            result = new SupplyPlan(primary.pos, active, saved.lanes[1 - match].feed);
            result.required[active] = saved.lanes[match].feed.stackSize;
            result.required[1 - active] = result.covered.stackSize;
        } else {
            if (route.single >= 0 || route.lanes[0].forecast.isItemEqual(route.lanes[1].forecast)) return null;
            result = new SupplyPlan(primary.pos);
            for (int i = 0; i < 2; i++) {
                ItemStack item = route.lanes[i].forecast;
                if (item.isItemEqual(saved.lanes[0].feed)) result.required[i] = saved.lanes[0].feed.stackSize;
                else if (item.isItemEqual(saved.lanes[1].feed)) result.required[i] = saved.lanes[1].feed.stackSize;
                else return null;
            }
        }
        result.processing = new StageWork(
            saved,
            result.product(route, 0)
                .isItemEqual(saved.lanes[1].feed));
        return measure(route, result);
    }

    // A totals request does not reserve a recipe at the next section or require a saved batch.
    SupplyPlan stock(FabricationPlan route) {
        if (branch != null || !valid(owner) || !route.distinctProducts()) return null;
        return measure(route, new SupplyPlan(primary.pos));
    }

    boolean repeat(FabricationPlan route, ItemStack covered, int[] goals) {
        if (branch != null || !valid(owner)) return false;
        SupplyPlan result = new SupplyPlan(primary.pos, route.single, covered);
        result.covered.stackSize = goals[1 - route.single];
        System.arraycopy(goals, 0, result.required, 0, 2);
        return measure(route, result) != null && result.offer(route);
    }

    TileEntityChest receivingChest() {
        return primary.chest;
    }

    boolean unchangedStock(FabricationPlan route) {
        BufferRoute live = bind(owner, address(), outlet);
        return live != null && live.primary.chest == primary.chest
            && valid(owner)
            && route.stock.same(live.stock(route));
    }

    private SupplyPlan measure(FabricationPlan route, SupplyPlan result) {
        return measure(result, result.product(route, 0), result.product(route, 1));
    }

    SupplyPlan materials(ItemStack bend, ItemStack wire) {
        if (branch != null || !valid(owner) || bend.isItemEqual(wire)) return null;
        return measure(new SupplyPlan(primary.pos), bend, wire);
    }

    private SupplyPlan measure(SupplyPlan result, ItemStack bend, ItemStack wire) {
        return inletBalances(bend, wire, result.held) && bufferBalances(bend, wire, result.buffered) ? result : null;
    }

    private boolean inletBalances(ItemStack bend, ItemStack wire, int[] held) {
        for (int slot = 0; slot < primary.chest.getSizeInventory(); slot++) {
            ItemStack stack = primary.chest.getStackInSlot(slot);
            if (stack == null) continue;
            int i = stack.isItemEqual(bend) ? 0 : 1;
            if (!BendingRecipe.plain(stack) || held[i] != 0 || i == 1 && !stack.isItemEqual(wire)) return false;
            held[i] = stack.stackSize;
        }
        return true;
    }

    private boolean bufferBalances(ItemStack bend, ItemStack wire, int[] totals) {
        for (int slot = 0; slot < BufferOffer.SLOTS; slot++) {
            ItemStack stack = outlet.getStackInSlot(slot);
            if (!BendingRecipe.plain(stack)) continue;
            int i = stack.isItemEqual(bend) ? 0 : 1;
            if (i == 1 && !stack.isItemEqual(wire)) continue;
            if (!accessible(slot, primary) || !outlet.canExtractItem(slot, stack.copy(), primary.side)) return false;
            totals[i] += stack.stackSize;
        }
        return true;
    }

    private FabricationPlan watched;
    private boolean manual;

    // Resolve both GT recipes once. The monitor has no order, even when its last sample is sufficient.
    GatherStock watch() {
        if (partner == null || watched != null || page != null && page.preset != null) return null;
        manual = page != null;
        watched = receiver();
        GatherStock stock = sample(owner);
        if (stock != null && (stock.shortOfStock() || page == null)) {
            page = null;
            return stock;
        }
        watched = null;
        return null;
    }

    private boolean exposed() {
        if (!outlet.canAccessData() || outlet.getSizeInventory() != BufferOffer.SLOTS + 1) return false;
        for (int slot : outlet.getAccessibleSlotsFromSide(primary.side))
            if (slot >= 0 && slot < BufferOffer.SLOTS) return true;
        return false;
    }

    GatherStock sample(EntityPlayer viewer) {
        if (watched == null || viewer != owner
            || !valid(viewer)
            || !exposed()
            || !partner.exposed()
            || primary.section.powerFor(viewer, watched) == null) return null;
        ItemStack a = watched.lanes[0].feed, b = watched.lanes[1].feed;
        GatherStock stock = new GatherStock(a, b, primary.side, partner.primary.side, manual);
        // Both paths terminate at the same chest. Only the two output buffers are independent.
        return inletBalances(a, b, stock.held) && bufferBalances(a, b, stock.first)
            && partner.bufferBalances(a, b, stock.second) ? stock : null;
    }

    // Never promote a reading to an approval. Rebind both outlets and quote real slots from scratch.
    BufferRoute review(EntityPlayer viewer) {
        if (sample(viewer) == null) return null;
        BufferRoute fresh = gather(viewer, primary.pos, primary.chest);
        return fresh != null && fresh.outlet == outlet && fresh.partner.outlet == partner.outlet ? fresh : null;
    }

    FabricationPlan receiver() {
        if (branch != null || !valid(owner)) return null;
        FabricationPlan saved = primary.section.presetInputs();
        if (saved == null) return null;
        // Verify the saved recipe, cost, output space and selectors on the actual downstream pair.
        FabricationPlan preview = primary.section.pairedDelivery(0, 1, saved.lanes[0].feed, saved.lanes[1].feed);
        if (preview == null) return null;
        FabricationPlan load = preview.select(saved.lanes[0].cycles, saved.lanes[1].cycles);
        return load != null && saved.lanes[0].same(load.lanes[0]) && saved.lanes[1].same(load.lanes[1]) ? saved : null;
    }

    private FabricationPlan gatheringPreset;

    // Only the bound receiving machines supply EU. Keep both producers in the access check.
    BatchPower.Sample gatherPower(EntityPlayer viewer) {
        if (viewer != owner || gatheringPreset == null || !valid(viewer)) return null;
        return primary.section.powerFor(viewer, gatheringPreset);
    }

    private FabricationPlan downstream;
    private SupplyPlan quoted;

    BatchPower.Sample receiverPower(EntityPlayer viewer) {
        if (viewer != owner || downstream == null || quoted == null || spent || !source.valid(viewer)) return null;
        return primary.section.powerFor(viewer, downstream);
    }

    // A refill has a receiving preset but no approved producer load yet.
    BatchPower.Sample refillPower(EntityPlayer viewer, FabricationPlan saved) {
        return viewer == owner && branch == null && valid(viewer) ? primary.section.powerFor(viewer, saved) : null;
    }

    boolean propose(FabricationPlan page) {
        downstream = receiver();
        if (downstream == null) return false;
        for (FabricationPlan route : new FabricationPlan[] { page, page.alternate }) {
            SupplyPlan offer = demand(route, downstream, -1);
            if (offer != null && offer.offer(route)) {
                quoted = offer;
                return true;
            }
        }
        return false;
    }

    // Independent lane quotes may both exist even when a single ingot cannot run both.
    FabricationPlan proposeFromStack(FabricationPlan bend, FabricationPlan wire) {
        if (bend == null && wire == null
            || bend != null && wire != null && bend.lanes[0].forecast.isItemEqual(wire.lanes[1].forecast)) return null;
        FabricationPlan saved = receiver();
        if (saved == null) return null;
        if (quoted != null) {
            BufferRoute live = bind(owner, address(), outlet);
            if (!saved.same(downstream) || live == null || live.branch != null || live.primary.chest != primary.chest)
                return null;
        }
        // A shared preview can serve both demands (-1). Independent recipes can only top up one.
        for (int active = bend == wire ? -1 : 0; active < 2; active++) {
            FabricationPlan route = active == 1 ? wire : bend;
            SupplyPlan offer = demand(route, saved, active);
            if (offer == null || !offer.offer(route)) continue;
            if (quoted != null) return offer.same(quoted) ? route : null;
            downstream = saved;
            quoted = offer;
            return route;
        }
        return null;
    }

    boolean current(FabricationPlan order) {
        FabricationPlan saved = receiver();
        return quoted != null && downstream.same(saved) && quoted.same(demand(order, saved, -1));
    }

    boolean unchangedDemand(FabricationPlan route) {
        BufferRoute live = bind(owner, address(), outlet);
        return live != null && live.branch == null && live.primary.chest == primary.chest && current(route);
    }

    boolean acceptsPortion(FabricationPlan route, FabricationPlan load) {
        StageWork requested = load.supply.processing;
        if (requested == null || quoted == null || !current(route)) return false;
        FabricationPlan reduced = quoted.portion(route, requested.bends, requested.draws);
        BatchPower.Sample charge = receiverPower(owner);
        return load.same(reduced) && load.supply.same(reduced.supply)
            && charge != null
            && reduced.supply.processing.coveredBy(charge);
    }

    // A temporary transfer suggestion. No job, reservation or change to the personal preset.
    private static final Map<EntityPlayer, Portion> PORTIONS = new WeakHashMap<>();
    private Portion portion;

    private static final class Portion {

        final FabricationPair.Station producer, receiver;
        final FabricationPlan original, part;
        final int slot;
        final long tick, lifetime;

        Portion(BufferRoute path, FabricationPlan load) {
            producer = new FabricationPair.Station(path.source);
            receiver = new FabricationPair.Station(path.primary.section);
            slot = path.owner.inventory.currentItem;
            tick = path.owner.worldObj.getTotalWorldTime();
            lifetime = load.parallelTicks() + 600;
            original = path.downstream;
            StageWork work = load.supply.processing;
            part = new FabricationPlan(original.pos);
            part.lanes[0] = original.lanes[0].withCycles(work.bends);
            part.lanes[1] = original.lanes[1].withCycles(work.draws);
        }

        boolean matches(BufferRoute path, FabricationPlan saved) {
            long age = path.owner.worldObj.getTotalWorldTime() - tick;
            return age >= 0 && age <= lifetime
                && slot == path.owner.inventory.currentItem
                && producer.matches(path.source)
                && receiver.matches(path.primary.section)
                && original.same(saved);
        }
    }

    static void clearPortions() {
        PORTIONS.clear();
    }

    static void forgetPortion(EntityPlayer owner) {
        PORTIONS.remove(owner);
    }

    void rememberPortion(FabricationPlan load) {
        PORTIONS.put(owner, new Portion(this, load));
    }

    private Pos address() {
        return new Pos(primary.pos.dimension, outlet.xCoord, outlet.yCoord, outlet.zCoord);
    }

    private static final class Inlet {

        final FabricationPair section;
        final TileEntityChest chest;
        final Pos pos;
        final int side;

        Inlet(FabricationPair section, TileEntityChest chest, Pos pos, int dx, int dz) {
            this.section = section;
            this.chest = chest;
            this.pos = pos;
            side = (dx < 0 ? ForgeDirection.WEST
                : dx > 0 ? ForgeDirection.EAST : dz < 0 ? ForgeDirection.NORTH : ForgeDirection.SOUTH).ordinal();
        }
    }

    private BufferRoute(EntityPlayer owner, FabricationPair source, BaseMetaTileEntity outlet, Inlet primary,
        Inlet branch, BufferRoute partner) {
        this.partner = partner;
        this.owner = owner;
        this.source = source;
        this.outlet = outlet;
        this.primary = primary;
        this.branch = branch;
    }

    boolean valid(EntityPlayer player) {
        return !spent && source.valid(player)
            && primary.section.valid(player)
            && (branch == null || branch.section.valid(player))
            && (partner == null || partner.source.valid(player));
    }

    private boolean accessible(int slot, Inlet port) {
        for (int exposed : outlet.getAccessibleSlotsFromSide(port.side)) if (exposed == slot) return true;
        return false;
    }

    BatchPickup pickup(MaterialList list, int[] counts, FabricationPair source, TileEntityChest chest) {
        if (branch != null || !valid(owner) || owner.inventory.getItemStack() != null) return null;
        BatchPickup pickup = BatchPickup.plan(list, counts, outlet, primary.side, owner.inventory);
        if (pickup == null) return null;
        MaterialList refill = list.afterPickup(counts);
        if (refill != null && refill.fits(source)) {
            BatchPickup swap = BatchPickup.plan(list, counts, outlet, primary.side, owner.inventory, refill, chest);
            if (swap != null && swap.ready) {
                refill.deposit = true;
                pickup.exchange = new BatchPickup.Exchange(refill, swap);
            }
        }
        return pickup;
    }

    private Row quote(int slot, Inlet port) {
        TileEntityChest inlet = port.chest;
        ItemStack item = outlet.getStackInSlot(slot);
        if (!BendingRecipe.plain(item) || !outlet.canExtractItem(slot, item.copy(), port.side)) return null;
        // Only the first two occupied slots are usable in the receiving square. Never displace a third material.
        int empty = -1, occupied = 0;
        for (int i = 0; i < inlet.getSizeInventory(); i++) {
            ItemStack material = inlet.getStackInSlot(i);
            if (material == null) {
                if (empty < 0) empty = i;
                continue;
            }
            if (BendingRecipe.plain(material) && material.isItemEqual(item)
                && material.stackSize < Math.min(64, item.getMaxStackSize()))
                return new Row(slot, i, item, material.stackSize);
            if (++occupied == 2) return null;
        }
        return empty < 0 ? null : new Row(slot, empty, item, 0);
    }

    private int occupiedSlots() {
        TileEntityChest inlet = primary.chest;
        int count = 0;
        for (int i = 0; i < inlet.getSizeInventory(); i++) if (inlet.getStackInSlot(i) != null) count++;
        return count;
    }

    private boolean emptyInlet() {
        return occupiedSlots() == 0;
    }

    BufferOffer preview() {
        if (watched != null || !valid(owner)) return null;
        if (page != null) return page;
        BufferOffer offer = partner == null
            ? new BufferOffer(primary.pos, emptyInlet(), branch == null ? null : branch.pos)
            : new BufferOffer(primary.pos, emptyInlet(), partner.address(), address());
        offers(primary, offer.rows);
        if (offer.rows.isEmpty()) return null;
        if (offer.branch != null) {
            if (partner == null) offers(branch, offer.branchRows);
            else partner.offers(partner.primary, offer.branchRows);
            boolean distinct = offer.suggested() != null;
            if (partner != null) {
                // A material may only meet a recipe minimum after adding the second buffer.
                // Quote each combined material once, independently of the ordinary pairs.
                FabricationPlan saved = primary.section.presetInputs();
                for (BufferOffer option : offer.matchingLots()) {
                    if (prepare(option, saved)) offer.combinations.add(option);
                }
                if (!distinct) {
                    if (offer.combinations.isEmpty()) return null;
                    page = offer.combinations.get(0);
                    return page;
                }
                prepare(offer, saved);
                if (offer.preset != null) gatheringPreset = saved;
                else if (saved != null && occupiedSlots() <= 2) {
                    FabricationPlan.Lane bend = saved.lanes[0], wire = saved.lanes[1];
                    BufferOffer pair = offer.gatherPair(bend.feed, wire.feed);
                    if (pair != null) {
                        quoteRecipes(pair.rows);
                        if (pair.savedGatherPair(bend.cycles, wire.cycles) && pairedLoad(pair, pair.preset) != null)
                            offer.combinations.add(0, pair);
                    }
                }
                offer.offerSeries();
            } else if (!distinct) return null;
        } else {
            FabricationPlan saved = primary.section.presetInputs();
            Portion last = PORTIONS.get(owner);
            if (last != null && last.matches(this, saved)) {
                portion = last;
                saved = last.part;
            }
            prepare(offer, saved);
            // A charge-limited portion is a single proposal, never a new repeatable preset.
            if (portion == null) offer.offerSeries();
            List<BufferOffer> groups = offer.localLots(address());
            for (BufferOffer option : groups) {
                if (option.pool.b != null && prepare(option, saved)) offer.combinations.add(option);
            }
            BufferOffer pair = offer.localPair(groups, saved);
            if (pair != null) {
                if (pair.preset != null && pairedLoad(pair, pair.preset) == null) pair.preset = null;
                offer.combinations.add(0, pair);
            }
        }
        page = offer;
        return offer;
    }

    private boolean prepare(BufferOffer offer, FabricationPlan saved) {
        quoteRecipes(offer.rows);
        if (offer.gathering()) {
            quoteRecipes(offer.branchRows);
            offer.findGatherPreset(saved);
        } else {
            offer.singleStack = occupiedSlots() <= 1;
            if (!offer.emptyInlet && offer.hasRecipes()) offerInletStock(offer);
            if (offer.pool != null) {
                offer.singleStack &= offer.held() == null;
                if (offer.held() == null && !offer.shareable(offer.rows.get(0))) return false;
            }
            offer.findPreset(saved, this::covered);
        }
        if (offer.preset != null && offer.preset.joint() && pairedLoad(offer, offer.preset) == null)
            offer.preset = null;
        if (offer.pool != null && offer.preset != null && !offer.accepts(offer.preset)) offer.preset = null;
        return true;
    }

    private void quoteRecipes(List<Row> rows) {
        for (Row row : rows) {
            for (int i = 0; i < 2; i++) row.recipes[i] = delivery(row, i);
        }
    }

    private void offers(Inlet port, List<Row> rows) {
        for (int slot : outlet.getAccessibleSlotsFromSide(port.side)) {
            if (slot < 0 || slot >= BufferOffer.SLOTS) continue;
            Row row = quote(slot, port);
            if (row != null) rows.add(row);
        }
    }

    // Use the same two occupied slots as the machine preview. A full stack can still supply a recipe.
    private void offerInletStock(BufferOffer offer) {
        int seen = 0;
        for (int i = 0; i < primary.chest.getSizeInventory() && seen < 2; i++) {
            ItemStack stack = primary.chest.getStackInSlot(i);
            if (stack == null) continue;
            seen++;
            if (!BendingRecipe.plain(stack)) continue;
            boolean supplied = false;
            for (Row source : offer.rows) if (source.to == i) supplied = true;
            if (supplied) continue;
            Row stock = new Row(-1, i, stack, stack.stackSize);
            for (int lane = 0; lane < 2; lane++) stock.recipes[lane] = delivery(stock, lane);
            if (offer.offerHeld(stock)) return;
        }
    }

    // Match exactly the two stacks the receiving machines will see on their next load.
    private Row inletStock(ItemStack feed) {
        int seen = 0;
        for (int i = 0; i < primary.chest.getSizeInventory() && seen < 2; i++) {
            ItemStack stack = primary.chest.getStackInSlot(i);
            if (stack == null) continue;
            seen++;
            if (BendingRecipe.plain(stack) && stack.isItemEqual(feed)) return new Row(-1, i, stack, stack.stackSize);
        }
        return null;
    }

    private Row covered(int machine, FabricationPlan.Lane saved) {
        Row row = inletStock(saved.feed);
        if (row == null || row.stored < saved.feed.stackSize) return null;
        row.recipes[machine] = delivery(row, machine);
        return row.matches(machine, saved) ? row : null;
    }

    private FabricationPlan delivery(Row row, int machine) {
        // Native machines take one physical stack. Never ignore a second supply of the same material.
        for (int i = 0; i < primary.chest.getSizeInventory(); i++) {
            if (i == row.to) continue;
            ItemStack other = primary.chest.getStackInSlot(i);
            if (other != null && row.stack.isItemEqual(other)) return null;
        }
        return primary.section.delivery(machine, row.to, amount(row.stack, row.stored + row.limit()));
    }

    boolean confirm(Selection selected) {
        return confirm(selected, false);
    }

    boolean confirm(Selection selected, boolean onCharge) {
        if (spent) return false;
        boolean allowed = valid(owner);
        spent = true;
        if (!allowed || page == null || selected == null) return false;
        BufferOffer quote = page.quoteFor(selected);
        if (!quote.accepts(selected)) return false;
        if (onCharge && (gatheringPreset == null || quote != page || selected != page.preset && selected.orders == 1))
            return false;
        if (selected.shared()) return supplyShared(quote, selected);
        if (selected.joint()) return supplyBoth(quote, selected, onCharge);
        if (selected.machine >= 0) return supplySingle(selected);
        Change first = credit(primary, selected.row, selected.count, selected.row.to);
        if (first == null) return false;
        if (branch != null) {
            Change other = credit(branch, selected.second, selected.extra, selected.second.to);
            if (other == null) return false;
            if (page.splitsStack(selected)) return transfer(debit(selected.row, selected.total()), first, other);
            return transfer(debit(selected.row, selected.count), debit(selected.second, selected.extra), first, other);
        }
        if (selected.second == null) return transfer(debit(selected.row, selected.count), first);
        return page.emptyInlet == emptyInlet() && moveBoth(selected, first);
    }

    private boolean supplySingle(Selection order) {
        Row row = order.row;
        int machine = order.machine;
        if (!row.recipes[machine].same(delivery(row, machine))) return false;
        FabricationPlan load = primary.section.delivery(machine, row.to, amount(row.stack, row.stored + order.count));
        if (load == null || load.lanes[machine].cycles != order.cycles(machine)
            || !row.matches(machine, load.lanes[machine])
            || load.remaining(machine, true) != null) return false;
        FabricationPair.Transfer receipt = new FabricationPair.Transfer(
            primary.section,
            load,
            order.target(0),
            order.target(1),
            false);
        if (!topUp(row, order.count, row.to)) return false;
        FabricationUI.INSTANCE.remember(owner, receipt);
        return true;
    }

    private boolean supplyShared(BufferOffer quote, Selection order) {
        Row row = order.row;
        if (occupiedSlots() != (row.stored == 0 ? 0 : 1)) return false;
        FabricationPlan bend = delivery(row, 0), wire = delivery(row, 1);
        if (!row.recipes[0].same(bend) || !row.recipes[1].same(wire) || !order.fits(bend, wire)) return false;
        // Verify the real two-machine offer at the post-transfer quantity before touching either inventory.
        FabricationPlan pair = primary.section.sharedDelivery(row.to, amount(row.stack, row.stored + order.count));
        FabricationPlan load = pair == null ? null : pair.select(order.cycles(0), order.cycles(1));
        if (load == null || order == quote.preset && !currentPreset(load, order)) return false;
        for (int i = 0; i < 2; i++) {
            if (!load.lanes[i].same(row.recipes[i].lanes[i].withCycles(order.cycles(i)))) return false;
        }
        FabricationPair.Transfer receipt = new FabricationPair.Transfer(
            primary.section,
            load,
            order.wanted,
            order.otherWanted,
            order == quote.preset);
        if (quote.pool != null ? !collectOneMaterial(quote.pool, order) : !topUp(row, order.count, row.to))
            return false;
        FabricationUI.INSTANCE.remember(owner, receipt);
        return true;
    }

    private boolean currentPreset(FabricationPlan load, Selection order) {
        if (portion != null) {
            return PORTIONS.get(owner) == portion && portion.matches(this, primary.section.presetInputs())
                && portion.part.lanes[0].same(load.lanes[0])
                && portion.part.lanes[1].same(load.lanes[1]);
        }
        FabricationPreset current = primary.section.preset(load)
            .repeated(order.orders);
        return current.route(load) == load && current.bend == order.cycles(0) && current.wire == order.cycles(1);
    }

    // Simulate both inlet stacks together. Surplus on a covered row can affect the actual outlet assignment.
    private FabricationPlan pairedLoad(BufferOffer offer, Selection order) {
        Row a = order.row, b = order.second;
        int second = offer.secondSlot(a, b);
        ItemStack firstInput = amount(a.stack, a.stored + order.count);
        ItemStack secondInput = amount(b.stack, b.stored + order.extra);
        // Source order determines the physical slots, while a load always lists the Bender first.
        FabricationPlan pair = order.machine == 0
            ? primary.section.pairedDelivery(a.to, second, firstInput, secondInput)
            : primary.section.pairedDelivery(second, a.to, secondInput, firstInput);
        FabricationPlan load = pair == null ? null : pair.select(order.cycles(0), order.cycles(1));
        if (load == null || (order == offer.preset || order.orders > 1) && !currentPreset(load, order)) return null;
        for (int lane = 0; lane < 2; lane++) {
            Row source = lane == order.machine ? a : b;
            if (!source.matches(lane, load.lanes[lane])) return null;
        }
        return load;
    }

    private boolean supplyBoth(BufferOffer quote, Selection order, boolean onCharge) {
        if (quote.emptyInlet != emptyInlet()) return false;
        if (partner != null && (order.orders > 1 || onCharge || quote.pairedLots())) {
            // A new branch or a replaced outlet invalidates the two-source review.
            BufferRoute live = gather(owner, primary.pos, primary.chest);
            if (live == null || live.outlet != outlet || live.partner.outlet != partner.outlet) return false;
        }
        Row a = order.row, b = order.second;
        int i = order.machine;
        FabricationPlan first = delivery(a, i), second = delivery(b, 1 - i);
        if (!a.recipes[i].same(first) || !b.recipes[1 - i].same(second) || !order.fits(first, second)) return false;
        FabricationPlan load = pairedLoad(quote, order);
        if (load == null) return false;
        FabricationPair.Transfer receipt = new FabricationPair.Transfer(
            primary.section,
            load,
            order.target(0),
            order.target(1),
            (order == quote.preset || order.orders > 1) && portion == null);
        if (order.orders > 1) receipt.presetBatches = order.orders;
        if (onCharge && !receipt.requireCharge(primary.section.powerFor(owner, gatheringPreset))) return false;
        if (order == quote.preset && portion != null) {
            BatchPower.Sample charge = primary.section.power(owner);
            if (charge == null || !charge.covers(load)) return false;
            receipt.partialPreset = portion.original;
        }
        if (quote.pairedLots()) {
            List<Change> changes = new ArrayList<>();
            if (!stageMaterial(quote.pool, order.count, a.to, changes)
                || !stageMaterial(quote.secondPool, order.extra, quote.secondSlot(a, b), changes)
                || !transfer(changes.toArray(new Change[0]))) return false;
        } else if (quote.pool != null) {
            if (!collectOneMaterial(quote.pool, order)) return false;
        } else {
            Change firstCredit = order.count == 0 ? null : credit(primary, a, order.count, a.to);
            if (!moveBoth(order, firstCredit)) return false;
        }
        forgetPortion(owner);
        FabricationUI.INSTANCE.remember(owner, receipt);
        return true;
    }

    // Validate every physical slot before writing anything. Credit the inlet only once.
    private boolean collectOneMaterial(BufferOffer.Pool pool, Selection order) {
        if (!order.shared()) {
            Row held = order.row.inletOnly() ? order.row : order.second;
            if (!unchanged(primary, held)) return false;
        }
        List<Change> changes = new ArrayList<>();
        return stageMaterial(pool, order.total(), pool.a.to, changes) && transfer(changes.toArray(new Change[0]));
    }

    // Stage only snapshots until all ingredients and both destination slots have passed validation.
    private boolean stageMaterial(BufferOffer.Pool pool, int total, int target, List<Change> changes) {
        if (pool.local() != (partner == null) || total <= 0
            || target < 0
            || !primary.chest.isItemValidForSlot(target, amount(pool.a.stack, total))) return false;
        int remaining = total;
        int previous = -1;
        for (int i = 0; i < pool.lots.size(); i++) {
            Row row = pool.lots.get(i);
            if (i == pool.firstCount) previous = -1;
            BufferRoute route = i < pool.firstCount ? this : partner;
            if (row.from <= previous || !route.unchanged(route.primary, row)) return false;
            previous = row.from;
            int take = Math.min(remaining, row.limit());
            if (take == 0) continue;
            if (!route.outlet.canExtractItem(row.from, amount(row.stack, take), route.primary.side)) return false;
            changes.add(route.debit(row, take));
            remaining -= take;
        }
        if (remaining != 0) return false;
        changes.add(new Change(primary.chest, target, amount(pool.a.stack, pool.a.stored + total)));
        return true;
    }

    private boolean moveBoth(Selection order, Change one) {
        Row a = order.row, b = order.second;
        BufferRoute other = partner == null ? this : partner;
        // Recheck both materials even if only one needs a top-up. Never write the covered row.
        if (order.count == 0) return unchanged(primary, a) && other.topUp(b, order.extra, page.secondSlot(a, b));
        if (one == null) return false;
        if (order.extra == 0) return other.unchanged(other.primary, b) && transfer(debit(a, order.count), one);
        Change two = other.credit(other.primary, b, order.extra, page.secondSlot(a, b));
        return two != null && transfer(debit(a, order.count), other.debit(b, order.extra), one, two);
    }

    private boolean topUp(Row row, int count, int targetSlot) {
        Change change = credit(primary, row, count, targetSlot);
        return change != null && transfer(debit(row, count), change);
    }

    private boolean unchanged(Inlet port, Row row) {
        if (row.inletOnly()) return port == primary && row.same(inletStock(row.stack));
        return accessible(row.from, port) && row.same(quote(row.from, port));
    }

    private Change credit(Inlet port, Row row, int count, int targetSlot) {
        if (row.inletOnly() || !unchanged(port, row)) return null;
        ItemStack moved = amount(row.stack, count);
        if (!outlet.canExtractItem(row.from, moved, port.side) || !port.chest.isItemValidForSlot(targetSlot, moved))
            return null;
        return new Change(port.chest, targetSlot, amount(row.stack, row.stored + count));
    }

    private Change debit(Row row, int count) {
        return new Change(outlet, row.from, amount(row.stack, row.stack.stackSize - count));
    }

    private static ItemStack amount(ItemStack stack, int count) {
        if (count == 0) return null;
        ItemStack result = stack.copy();
        result.stackSize = count;
        return result;
    }

    static final class Change {

        final IInventory inventory;
        final int slot;
        final ItemStack before, after;

        Change(IInventory inventory, int slot, ItemStack after) {
            this.inventory = inventory;
            this.slot = slot;
            this.before = ItemStack.copyItemStack(inventory.getStackInSlot(slot));
            this.after = after;
        }

        void write(ItemStack stack) {
            inventory.setInventorySlotContents(slot, ItemStack.copyItemStack(stack));
        }

        boolean matches() {
            return ItemStack.areItemStacksEqual(inventory.getStackInSlot(slot), after);
        }
    }

    private void markOutlets() {
        outlet.markDirty();
        if (partner != null) partner.outlet.markDirty();
    }

    // Disjoint slots in one loaded chunk. Restore every balance if a native inventory rejects a write.
    private boolean transfer(Change... changes) {
        return applyChanges(this::markOutlets, changes);
    }

    static boolean applyChanges(Runnable mark, Change... changes) {
        boolean complete = false;
        try {
            for (Change change : changes) change.write(change.after);
            mark.run();
            for (Change change : changes) if (!change.matches()) return false;
            complete = true;
            return true;
        } finally {
            if (!complete) {
                for (int i = changes.length - 1; i >= 0; i--) changes[i].write(changes[i].before);
                mark.run();
            }
        }
    }
}
