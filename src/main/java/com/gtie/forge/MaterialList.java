package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

/** Supplies or completed products for two recipes. A transfer never loads a machine. */
final class MaterialList {

    // Outside the preset mode range. Only used in the opening payload.
    static final int TAG = 154;
    private static final int POCKET_SLOTS = 36;
    final Pos inlet;
    final SupplyPlan stock;
    final Lane[] recipes;
    final int[] pocket = new int[2];

    // Only the server fills this array. Keep exact slot balances out of the display packet.
    private final ItemStack[] carried = new ItemStack[POCKET_SLOTS];
    boolean deposit, fromPreset;
    // Only the server needs this to offer a separate load on the next interaction.
    FabricationPlan verifiedLoad;
    // A single load can be smaller than the total material coverage of the preset.
    int batchLimit = 1;
    BatchPickup pickup, exact;

    BatchPickup choice(boolean leaveSurplus) {
        return leaveSurplus ? exact : pickup;
    }

    boolean canExchange() {
        return pickup != null && pickup.exchange != null || exact != null && exact.exchange != null;
    }

    boolean canTransfer() {
        return deposit || pickup != null && pickup.ready || exact != null && exact.ready || canExchange();
    }

    // Recalculate shortages after the chosen withdrawal. The goods to collect never fund the next load.
    MaterialList afterPickup(int[] taken) {
        MaterialList result = projection(taken);
        return result != null && result.complete() ? result : null;
    }

    // The review also needs the incomplete list. A projection grants no transfer permission.
    MaterialList projection(int[] taken) {
        SupplyPlan next = new SupplyPlan(stock.destination);
        for (int i = 0; i < 2; i++) {
            next.required[i] = stock.required[i];
            next.held[i] = stock.held[i];
            next.buffered[i] = stock.buffered[i] - taken[i];
            if (next.buffered[i] < 0) return null;
        }
        return copyWith(next);
    }

    private MaterialList copyWith(SupplyPlan next) {
        MaterialList result = new MaterialList(inlet, next, recipes[0], recipes[1]);
        System.arraycopy(inletSlots, 0, result.inletSlots, 0, 2);
        System.arraycopy(staged, 0, result.staged, 0, 2);
        System.arraycopy(pocket, 0, result.pocket, 0, pocket.length);
        System.arraycopy(carried, 0, result.carried, 0, carried.length);
        return result;
    }

    private final int[] inletSlots = { -1, -1 };
    private final int[] staged = new int[2];

    int staged() {
        return staged[0] + staged[1];
    }

    int staged(int i) {
        return staged[i];
    }

    // A local request describes the output of this inlet's own preset. There is no upstream buffer.
    boolean local() {
        return inlet.equals(stock.destination);
    }

    // Two distinct stacks at most. Keep the occupied slot even when the other recipe normally uses it.
    FabricationPlan localLoad(FabricationPair source) {
        if (!local()) return null;
        if (oneFeedLeft()) {
            int empty = staged[0] == 0 ? 0 : 1;
            inletSlots[empty] = inletSlots[1 - empty] == 0 ? 1 : 0;
        }
        FabricationPlan pair = inputRoute(source);
        return pair == null ? null : stock.order(pair);
    }

    private FabricationPlan inputRoute(FabricationPair source) {
        if (shared()) return source.sharedDelivery(Math.max(0, inletSlots[0]), input(0));
        return source.pairedDelivery(
            inletSlots[0] < 0 ? 0 : inletSlots[0],
            inletSlots[1] < 0 ? 1 : inletSlots[1],
            input(0),
            input(1));
    }

    // Smaller selections already fit in the chest. Keep those on the ordinary lid editor.
    int firstDeposit() {
        int first = staged[0] / inletAmount(0);
        return 1 + (shared() ? first : Math.min(first, staged[1] / inletAmount(1)));
    }

    private int materialLimit() {
        if (!local() || !deposit) return 1;
        int limit = 64;
        for (int i = 0; i < 2; i++) {
            int needed = inletAmount(i);
            if (needed > 0) {
                int capacity = Math.min(64, recipes[i].feed.getMaxStackSize());
                limit = Math.min(limit, Math.min(available(i), capacity) / needed);
            }
            limit = Math.min(limit, Math.min(64, recipes[i].forecast.getMaxStackSize()) / stock.required[i]);
        }
        return limit;
    }

    // One additional recipe lookup per lane, even for a 64-batch offer. The outlet allocates distinct slots.
    void offerBatches(FabricationPair source) {
        int count = materialLimit();
        if (count < 2) return;
        FabricationPlan route = scaled(count).inputRoute(source);
        if (route == null) return;
        for (int i = 0; i < 2; i++) {
            if (!recipes[i].same(route.lanes[i].withCycles(1))) return;
            count = Math.min(count, route.lanes[i].cycles / cycles(i));
        }
        batchLimit = Math.max(1, count);
    }

    // Multiply the recipe before crediting physical stock. Never multiply the shortage or the carried items.
    private MaterialList scaled(int count) {
        MaterialList next = projection(new int[2]);
        for (int i = 0; i < 2; i++) next.stock.required[i] *= count;
        next.deposit = deposit && next.complete();
        return next;
    }

    // For a downstream preset the first order can already have enough of one product.
    // Scale the finished goods, never the rounded ingot counts or the physical stock.
    // A shopping list is never an approval. It may exceed the inventory or the live output room.
    MaterialList estimate(int count) {
        // A shared input can reopen as a split only if the first order needs both products.
        if (!fromPreset || shared() && stock.oneMachine()) return null;
        SupplyPlan demand = stock.repeated(count);
        if (demand == null || demand.oneMachine()) return null;
        MaterialList next = copyWith(demand);
        if (next.exceedsStack()) return null;
        next.fromPreset = true;
        return next;
    }

    private MaterialList upstream(int count) {
        if (!deposit) return null;
        MaterialList next = estimate(count);
        if (next == null || !next.complete()) return null;
        next.deposit = true;
        return next;
    }

    // The staged quantity can already cover several orders. Do not multiply rounded per-order costs.
    int firstGroup() {
        return transferCount() > 0 ? 2 : groupLimit(next -> next.transferCount() == 0) + 1;
    }

    int groupLimit(boolean requireStock) {
        return groupLimit(next -> !requireStock || next.bring(0) == 0 && next.bring(1) == 0);
    }

    // Each bound is monotone, unlike "can deposit" which excludes already funded quantities.
    private int groupLimit(Predicate<MaterialList> fits) {
        int low = 1, high = 64;
        while (low < high) {
            int mid = (low + high + 1) / 2;
            MaterialList next = estimate(mid);
            if (next == null || !fits.test(next)) high = mid - 1;
            else low = mid;
        }
        return low;
    }

    private int separateLimit() {
        int limit = 64;
        for (int i = 0; i < 2; i++) {
            Lane recipe = recipes[i];
            int cycles = Math.min(available(i), Math.min(64, recipe.feed.getMaxStackSize())) / recipe.feed.stackSize;
            int output = Math.min(Math.min(64, recipe.forecast.getMaxStackSize()), cycles * recipe.forecast.stackSize);
            limit = Math.min(limit, Math.min(64, stock.held[i] + stock.buffered[i] + output) / stock.required[i]);
        }
        return limit;
    }

    // Bound the offer by the real input stacks and the actual producer output space.
    void offerProduction(FabricationPair section) {
        if (!deposit || estimate(2) == null) return;
        int limit = shared() ? groupLimit(true) : separateLimit();
        MaterialList largest = upstream(limit);
        if (largest == null) return;
        FabricationPlan route = largest.inputRoute(section);
        if (route == null) return;
        for (int i = 0; i < 2; i++) {
            Lane row = route.lanes[i];
            if (!recipes[i].same(row.withCycles(1))) return;
            int supplied = stock.held[i] + stock.buffered[i] + row.forecast.stackSize;
            limit = Math.min(limit, supplied / stock.required[i]);
        }
        if (limit >= firstGroup()) batchLimit = limit;
    }

    MaterialList batches(int count) {
        if (count > batchLimit) return null;
        if (!local()) return upstream(count);
        if (count < firstDeposit()) return null;
        return count == 1 ? this : scaled(count);
    }

    boolean needsPair() {
        return stock.missing(0) > 0 && stock.missing(1) > 0;
    }

    boolean oneFeedLeft() {
        return !shared() && ((staged[0] == 0) != (staged[1] == 0));
    }

    // Keep the original input order. Reversing two valid ingots can change both products on reopening.
    boolean restoreEmptySlot(int bendSlot, int wireSlot) {
        if (!oneFeedLeft() || bendSlot < 0 || wireSlot < 0 || bendSlot == wireSlot) return false;
        if (staged[0] > 0 ? inletSlots[0] != bendSlot : inletSlots[1] != wireSlot) return false;
        inletSlots[0] = bendSlot;
        inletSlots[1] = wireSlot;
        return true;
    }

    int toDeposit(int i) {
        return Math.max(0, inletAmount(i) - staged[i]);
    }

    int transferCount() {
        return toDeposit(0) + toDeposit(1);
    }

    boolean sameInlet(MaterialList live) {
        return inlet.equals(live.inlet) && Arrays.equals(staged, live.staged)
            && Arrays.equals(inletSlots, live.inletSlots);
    }

    // Match each stack to the actual recipe. A shared feed always belongs to row zero.
    boolean includeInlet(int slot, ItemStack existing) {
        if (slot < 0 || !BendingRecipe.plain(existing)) return false;
        int i = existing.isItemEqual(recipes[0].feed) ? 0 : 1;
        if (!existing.isItemEqual(recipes[i].feed) || staged[i] != 0 || inletSlots[1 - i] == slot) return false;
        inletSlots[i] = slot;
        staged[i] = existing.stackSize;
        return true;
    }

    private MaterialList(Pos inlet, SupplyPlan stock, Lane bend, Lane wire) {
        this.inlet = inlet;
        this.stock = stock;
        recipes = new Lane[] { bend, wire };
    }

    static MaterialList count(EntityPlayer owner, Pos inlet, SupplyPlan stock, Lane bend, Lane wire) {
        MaterialList result = new MaterialList(inlet, stock, bend, wire);
        // A matching item in the bag is available to bring, never counted as finished stock.
        for (int slot = 0; slot < POCKET_SLOTS; slot++) {
            ItemStack stack = owner.inventory.mainInventory[slot];
            if (!BendingRecipe.plain(stack)) continue;
            int lane = stack.isItemEqual(bend.feed) ? 0 : 1;
            if (lane == 1 && !stack.isItemEqual(wire.feed)) continue;
            result.pocket[lane] += stack.stackSize;
            result.carried[slot] = stack.copy();
        }
        return result;
    }

    static int runs(int missing, int perCycle) {
        return missing <= 0 ? 0 : 1 + (missing - 1) / perCycle;
    }

    int cycles(int i) {
        return runs(stock.missing(i), recipes[i].forecast.stackSize);
    }

    int quantity(int i) {
        return cycles(i) * recipes[i].feed.stackSize;
    }

    boolean shared() {
        return recipes[0].feed.isItemEqual(recipes[1].feed);
    }

    // Quantities belong to machines. A common material occupies just the first inlet and pocket entry.
    int inletAmount(int i) {
        if (!shared()) return quantity(i);
        return i == 0 ? total() : 0;
    }

    int available(int i) {
        return staged[i] + pocket[i];
    }

    // Total material coverage can span several loads. A shared stack pays for both lanes together.
    int coverage() {
        int first = available(0) / inletAmount(0);
        return shared() ? first : Math.min(first, available(1) / inletAmount(1));
    }

    int shortage(int i, int batches) {
        return Math.max(0, inletAmount(i) * batches - available(i));
    }

    int bring(int i) {
        return Math.max(0, toDeposit(i) - pocket[i]);
    }

    boolean exceedsStack() {
        for (int i = 0; i < 2; i++) {
            Lane recipe = recipes[i];
            if (inletAmount(i) > Math.min(64, recipe.feed.getMaxStackSize())
                || cycles(i) * recipe.forecast.stackSize > Math.min(64, recipe.forecast.getMaxStackSize())) return true;
        }
        return false;
    }

    int funded(int i, BatchPower.Charge charge) {
        return charge.batches(cycles(i), (long) recipes[i].rate * recipes[i].ticks, batchLimit);
    }

    long energy(int i) {
        return (long) cycles(i) * recipes[i].rate * recipes[i].ticks;
    }

    int total() {
        return quantity(0) + quantity(1);
    }

    boolean complete() {
        return transferCount() > 0 && !exceedsStack() && bring(0) == 0 && bring(1) == 0;
    }

    private int inletSlot(int i) {
        return inletSlots[i] >= 0 ? inletSlots[i] : i;
    }

    // Reopening sees the whole stack, even when a covered product leaves that feed untouched.
    private ItemStack input(int i) {
        int amount = Math.max(staged[i], inletAmount(i));
        if (amount == 0) return null;
        ItemStack stack = recipes[i].feed.copy();
        stack.stackSize = amount;
        return stack;
    }

    boolean fits(FabricationPair source) {
        if (!complete()) return false;
        ItemStack bend = input(0), wire = input(1);
        if (shared() || staged() > 0 && bend != null && wire != null) {
            FabricationPlan pair = shared() ? source.sharedRefill(bend)
                : source.pairedDelivery(inletSlots[0], inletSlots[1], bend, wire);
            if (pair == null) return false;
            for (int i = 0; i < 2; i++) if (!recipes[i].same(pair.lanes[i].withCycles(1))) return false;
            FabricationPlan load = stock.order(pair);
            return load != null && load.inputs() == total();
        }
        // One missing product can use a single slot, including a partially filled stack.
        FabricationPlan quote = bend == null ? source.delivery(1, inletSlot(1), wire)
            : wire == null ? source.delivery(0, inletSlot(0), bend) : source.pairedDelivery(0, 1, bend, wire);
        if (quote == null) return false;
        for (int i = 0; i < 2; i++) {
            if (cycles(i) == 0) continue;
            Lane actual = quote.lanes[i];
            if (actual.cycles != cycles(i) || !recipes[i].same(actual.withCycles(1))) return false;
        }
        return true;
    }

    boolean matches(MaterialList live) {
        if (!deposit || live == null || !live.deposit || !sameInlet(live) || !stock.same(live.stock)) return false;
        for (int i = 0; i < 2; i++) if (!recipes[i].same(live.recipes[i])) return false;
        for (int slot = 0; slot < POCKET_SLOTS; slot++)
            if (!ItemStack.areItemStacksEqual(carried[slot], live.carried[slot])) return false;
        return true;
    }

    // Called only with the freshly verified server snapshot. Debits precede both credits.
    boolean move(IInventory bag, IInventory chest) {
        if (!deposit) return false;
        List<BufferRoute.Change> changes = stage(bag, chest, false);
        if (changes == null) return false;
        return BufferRoute.applyChanges(() -> {
            bag.markDirty();
            chest.markDirty();
        }, changes.toArray(new BufferRoute.Change[0]));
    }

    List<BufferRoute.Change> stage(IInventory bag, IInventory chest, boolean exchange) {
        if (!complete() || bag == chest) return null;
        List<BufferRoute.Change> changes = new ArrayList<>();
        int[] left = { toDeposit(0), toDeposit(1) };
        // For an exchange, consume smaller stacks first to free the most slots. Prefer main inventory on ties.
        List<Integer> slots = new ArrayList<>();
        for (int n = 0; n < POCKET_SLOTS; n++) {
            int slot = (n + 9) % POCKET_SLOTS;
            if (carried[slot] != null) slots.add(slot);
        }
        if (exchange) slots.sort(java.util.Comparator.comparingInt(slot -> carried[slot].stackSize));
        for (int slot : slots) {
            ItemStack stack = carried[slot];
            if (!ItemStack.areItemStacksEqual(stack, bag.getStackInSlot(slot))) return null;
            int i = stack.isItemEqual(recipes[0].feed) ? 0 : 1;
            if (left[i] == 0) continue;
            ItemStack rest = stack.copy();
            int take = Math.min(rest.stackSize, left[i]);
            rest.stackSize -= take;
            left[i] -= take;
            changes.add(new BufferRoute.Change(bag, slot, rest.stackSize == 0 ? null : rest));
        }
        if (left[0] != 0 || left[1] != 0) return null;
        for (int i = 0; i < (shared() ? 1 : 2); i++) {
            int slot = inletSlot(i);
            ItemStack current = chest.getStackInSlot(slot);
            if (staged[i] == 0 ? current != null
                : !BendingRecipe.plain(current) || current.stackSize != staged[i]
                    || !current.isItemEqual(recipes[i].feed))
                return null;
            if (toDeposit(i) == 0) continue;
            ItemStack stack = input(i);
            if (stack.stackSize > chest.getInventoryStackLimit() || !chest.isItemValidForSlot(slot, stack)) return null;
            changes.add(new BufferRoute.Change(chest, slot, stack));
        }
        return changes;
    }

    // The stock page already carries each inlet stack. Only add the corresponding pocket counts.
    void writeRefill(PacketBuffer buf) {
        buf.writeShort(pocket[0]);
        if (!shared()) buf.writeShort(pocket[1]);
        buf.writeByte(mode());
        writePickup(buf);
    }

    static MaterialList readRefill(FabricationPlan page, PacketBuffer buf) {
        if (page.previousTotals == null || page.stock == null) return null;
        SupplyPlan target = new SupplyPlan(page.stock.destination);
        System.arraycopy(page.stock.held, 0, target.held, 0, 2);
        System.arraycopy(page.stock.buffered, 0, target.buffered, 0, 2);
        System.arraycopy(page.previousTotals, 0, target.required, 0, 2);
        return readRefill(page, target, buf);
    }

    static MaterialList readShortage(FabricationPlan route, PacketBuffer buf) {
        if (route.single >= 0 || route.shared() || route.supply.order(route) != null) return null;
        return readRefill(route, route.supply, buf);
    }

    private static MaterialList readRefill(FabricationPlan page, SupplyPlan target, PacketBuffer buf) {
        MaterialList result = new MaterialList(
            page.pos,
            target,
            page.lanes[0].withCycles(1),
            page.lanes[1].withCycles(1));
        if (page.shared() != result.shared()) return null;
        for (int i = 0; i < (page.shared() ? 1 : 2); i++) {
            if (!result.includeInlet(page.slot(i), page.remaining(i, false)) || result.staged(i) == 0) return null;
            result.pocket[i] = buf.readUnsignedShort();
            if (result.pocket[i] > POCKET_SLOTS * Math.min(64, result.recipes[i].feed.getMaxStackSize())) return null;
        }
        int mode = buf.readUnsignedByte();
        if (target.processing != null) {
            if (mode != VIEW && mode != DEPOSIT || result.transferCount() == 0) return null;
            result.fromPreset = true;
        }
        if (!result.readOffer(buf, mode)) return null;
        if (result.fromPreset) return result;
        if (result.pickup != null) return result;
        return (page.shared() || result.needsPair()) && result.transferCount() > 0 ? result : null;
    }

    // 0/1 retain the ordinary list. The smaller pickup can fit even when the full batch cannot.
    private static final int VIEW = 0, DEPOSIT = 1, NO_ROOM = 2, FULL = 3, EXACT_ONLY = 4;

    // These flags authorize independent previews. The counts are derived from the same two stock rows.
    private static final int SWAP_FULL = 8, SWAP_EXACT = 16, ONE_FEED = 32, PRESET = 64, LOCAL = 128;

    private int mode() {
        if (pickup == null) return deposit ? DEPOSIT : VIEW;
        int mode = pickup.ready ? FULL : exact != null && exact.ready ? EXACT_ONLY : NO_ROOM;
        if (pickup.exchange != null) mode |= SWAP_FULL;
        if (exact != null && exact.exchange != null) mode |= SWAP_EXACT;
        return mode;
    }

    // A preset can top up one shared stack. Its staged amount belongs only to the first row.
    private boolean singleInletStack() {
        return shared() ? fromPreset && staged[0] > 0 && staged[1] == 0 : oneFeedLeft();
    }

    void write(PacketBuffer buf) {
        buf.writeByte(TAG)
            .writeByte(
                local() ? LOCAL | mode() : mode() | (singleInletStack() ? ONE_FEED : 0) | (fromPreset ? PRESET : 0))
            .writeInt(inlet.x)
            .writeInt(inlet.y)
            .writeInt(inlet.z);
        for (Lane recipe : recipes) {
            PatternPage.writeStack(buf, recipe.feed);
            PatternPage.writeStack(buf, recipe.forecast);
            buf.writeInt(recipe.rate)
                .writeInt(recipe.ticks);
        }
        if (local()) buf.writeByte(staged[0])
            .writeByte(staged[1])
            .writeByte(batchLimit);
        else {
            stock.writeStock(buf);
            if (fromPreset) {
                buf.writeByte(batchLimit);
                stock.processing.write(buf);
            }
        }
        for (int i = 0; i < 2; i++) buf.writeShort(pocket[i])
            .writeByte(stock.required[i]);
        if (!local() && singleInletStack()) buf.writeByte(staged[0])
            .writeByte(staged[1]);
        writePickup(buf);
    }

    private void writePickup(PacketBuffer buf) {
        if (pickup != null) buf.writeByte(pickup.counts[0])
            .writeByte(pickup.counts[1]);
    }

    private boolean readOffer(PacketBuffer buf, int mode) {
        int enabled = mode & ~(SWAP_FULL | SWAP_EXACT);
        if (enabled > EXACT_ONLY || enabled < NO_ROOM && enabled != mode) return false;
        if (enabled >= NO_ROOM) {
            pickup = BatchPickup
                .display(this, new int[] { buf.readUnsignedByte(), buf.readUnsignedByte() }, enabled == FULL);
            if (pickup == null) return false;
            exact = pickup.exactDisplay(stock, enabled != NO_ROOM);
            if (enabled == EXACT_ONLY && exact == null) return false;
            if ((mode & SWAP_FULL) != 0 && !pickup.showExchange(this)) return false;
            if ((mode & SWAP_EXACT) != 0 && (exact == null || !exact.showExchange(this))) return false;
        }
        deposit = enabled == DEPOSIT;
        if (deposit && !complete() && !(fromPreset && transferCount() == 0 && upstream(batchLimit) != null))
            return false;
        return true;
    }

    static MaterialList read(PacketBuffer buf, int dimension) {
        try {
            if (buf.readUnsignedByte() != TAG) return null;
            int mode = buf.readUnsignedByte();
            Pos start = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            Lane[] rows = new Lane[2];
            for (int i = 0; i < 2; i++) {
                ItemStack feed = PatternPage.readStack(buf), product = PatternPage.readStack(buf);
                int rate = buf.readInt(), ticks = buf.readInt();
                if (!BendingRecipe.plain(feed) || !BendingRecipe.plain(product) || rate < 1 || rate > 512 || ticks < 1)
                    return null;
                rows[i] = new Lane(0, feed, product, rate, ticks, null, null, 1);
            }
            boolean local = (mode & LOCAL) != 0;
            if (local && mode != LOCAL && mode != (LOCAL | DEPOSIT)) return null;
            SupplyPlan stock = local ? new SupplyPlan(start)
                : SupplyPlan.readStock(buf, start, rows[0].forecast, rows[1].forecast);
            if (stock == null) return null;
            MaterialList result = new MaterialList(start, stock, rows[0], rows[1]);
            result.fromPreset = (mode & PRESET) != 0;
            if (result.fromPreset) {
                result.batchLimit = buf.readUnsignedByte();
                if (result.batchLimit < 1 || result.batchLimit > 64) return null;
                stock.processing = StageWork.read(buf);
                if (stock.processing == null) return null;
            }
            if (local) {
                for (int i = 0; i < 2; i++) {
                    result.staged[i] = buf.readUnsignedByte();
                    if (result.staged[i] > Math.min(64, rows[i].feed.getMaxStackSize())) return null;
                }
                result.batchLimit = buf.readUnsignedByte();
            }
            for (int i = 0; i < 2; i++) {
                result.pocket[i] = buf.readUnsignedShort();
                stock.required[i] = buf.readUnsignedByte();
                if (result.pocket[i] > POCKET_SLOTS * Math.min(64, rows[i].feed.getMaxStackSize())
                    || stock.required[i] < 1
                    || stock.required[i] > 64) return null;
            }
            if (local) {
                for (int i = 0; i < 2; i++) if (stock.required[i] % rows[i].forecast.stackSize != 0) return null;
                if (result.shared() && (result.staged[1] != 0 || result.pocket[1] != 0
                    || rows[0].forecast.isItemEqual(rows[1].forecast))) return null;
                // The local mode was checked above. An already funded base batch cannot be a stand-alone deposit.
                result.deposit = (mode & DEPOSIT) != 0;
                if (result.exceedsStack() || result.batchLimit < result.firstDeposit()
                    || result.batchLimit > result.materialLimit()) return null;
                if (result.deposit && !result.batches(result.firstDeposit())
                    .complete()) return null;
                return buf.isReadable() ? null : result;
            }
            if (result.shared() && result.pocket[1] != 0) return null;
            boolean partial = (mode & ONE_FEED) != 0;
            if (partial) {
                for (int i = 0; i < 2; i++) {
                    result.staged[i] = buf.readUnsignedByte();
                    if (result.staged[i] > Math.min(64, rows[i].feed.getMaxStackSize())) return null;
                }
                if (!result.singleInletStack()) return null;
            }
            if (!result.readOffer(buf, mode & ~(ONE_FEED | PRESET))) return null;
            if (result.fromPreset) {
                int first = result.firstGroup();
                if (result.transferCount() == 0
                    && (!partial || !result.shared() || !result.needsPair() || result.estimate(first) == null))
                    return null;
                if (result.batchLimit > 1
                    && (result.upstream(first) == null || result.upstream(result.batchLimit) == null)) return null;
                StageWork work = stock.processing;
                int bend = work.reversed ? 1 : 0;
                if (result.pickup != null || stock.required[bend] % work.bends != 0
                    || stock.required[1 - bend] % work.draws != 0) return null;
            } else if (partial && result.pickup == null && (!result.needsPair() || result.transferCount() == 0))
                return null;
            return buf.isReadable() ? null : result;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
