package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** A bounded choice of physical stacks. The client returns only row numbers and quantities. */
final class BufferOffer {

    private static final int LOCAL_PAIR = 240, LOCAL_LOTS = 241, MIXED = 242;
    private static final int GATHER_PAIR = 237;
    private static final int GATHER_SERIES = 238, WITH_SERIES = 239;
    static final int COMBINE = 12, SERIES = 13, ON_CHARGE = 14;
    private static final int SHARED_POOL = 243, POOLED = 244, GATHER_PRESET = 245, GATHER_RECIPES = 246;
    private static final int WITH_HELD = 247, WITH_INLET_PRESET = 248, WITH_PAIRED_PRESET = 249;
    private static final int WITH_PRESET = 250, WITH_SHARED = 251, WITH_OUTLETS = 252, WITH_RECIPES = 253;
    static final int SLOTS = 27;
    static final int BATCH = 64;
    // A second list names either another inlet or, with firstSource present, the other buffer.
    final Pos target, branch, firstSource;
    final boolean emptyInlet;
    // Only a single occupied inlet slot (or an empty chest) can feed both machines from one stack.
    boolean singleStack;
    Selection preset;
    private int seriesLimit = 1;

    int seriesLimit() {
        return seriesLimit;
    }

    // Multiply the saved whole-cycle yields, then subtract each physical inlet balance once.
    // Check only the quoted rows and output limits here. No additional GT recipe scan per order.
    boolean offerSeries() {
        if (preset == null || !preset.joint()
            || branch != null && !gathering()
            || pool != null
            || usesInletStock()
            || !accepts(preset)) return false;
        while (seriesLimit < BATCH && fitsJoint(scaled(seriesLimit + 1))) seriesLimit++;
        return seriesLimit > 1;
    }

    private Selection scaled(int orders) {
        Row a = preset.row, b = preset.second;
        // Keep debits in source order even when the first buffer feeds the Wiremill.
        int first = preset.wanted * orders, second = preset.otherWanted * orders;
        int lane = preset.machine;
        return new Selection(
            a,
            a.shortfall(lane, first),
            b,
            b.shortfall(1 - lane, second),
            lane,
            first,
            second,
            orders);
    }

    Selection series(int orders) {
        return orders < 2 || orders > seriesLimit ? null : scaled(orders);
    }

    // At most one of the first two occupied slots can be missing from the buffer when a transfer fits.
    // Never include this read-only credit in rows or branchRows.
    private Row held;

    // Physical order is all slots from the first buffer, then all slots from the second.
    static final class Pool {

        final Pos first, second;
        final Row a, b;

        final List<Row> lots;

        final int firstCount;

        private Pool(Pos first, Pos second, List<Row> lots) {
            this(first, second, lots, second == null ? lots.size() : 1);
        }

        private Pool(Pos first, Pos second, List<Row> lots, int firstCount) {
            this.firstCount = firstCount;
            this.first = first;
            this.second = second;
            this.lots = lots;
            this.a = lots.get(0);
            this.b = lots.size() > 1 ? lots.get(1) : null;
        }

        boolean local() {
            return second == null;
        }

        int debit(int index, int total) {
            for (int i = 0; i < index; i++) total -= lots.get(i)
                .limit();
            return Math.max(
                0,
                Math.min(
                    total,
                    lots.get(index)
                        .limit()));
        }

        int firstDebit(int total) {
            return Math.min(total, a.limit());
        }

        int stock(boolean fromFirst) {
            int amount = 0;
            for (int i = fromFirst ? 0 : firstCount; i < (fromFirst ? firstCount : lots.size()); i++)
                amount += lots.get(i).stack.stackSize;
            return amount;
        }
    }

    Pool pool, secondPool;

    // Two distinct materials from one or both buffers. Their rows always follow the physical groups,
    // even when the player reverses the assignment to machines.
    boolean pairedLots() {
        return secondPool != null;
    }

    Pool sourcePool(Row row) {
        return pairedLots() && row == rows.get(1) ? secondPool : pool;
    }

    boolean sharedPool() {
        return pool != null && singleStack;
    }

    // One combined quote per material, using the largest accessible stack in each buffer.
    // These alternatives share a revision and a single approval with the ordinary two-material offer.
    final List<BufferOffer> combinations = new ArrayList<>();

    private static Row largest(List<Row> options, Row sample) {
        Row best = null;
        for (Row row : options) {
            if (row.to == sample.to && row.stored == sample.stored
                && row.stack.isItemEqual(sample.stack)
                && (best == null || row.limit() > best.limit())) best = row;
        }
        return best;
    }

    List<BufferOffer> matchingLots() {
        List<BufferOffer> matches = new ArrayList<>();
        if (gathering()) for (Row a : rows) {
            if (largest(rows, a) != a) continue;
            Row b = largest(branchRows, a);
            if (b != null) matches.add(combine(a, b));
        }
        return matches;
    }

    BufferOffer quoteFor(Selection choice) {
        for (BufferOffer option : combinations) {
            if (choice == option.preset || option.rows.contains(choice.row)) return option;
        }
        return this;
    }

    // Preserve physical slot order on both sides of the wire. The request never contains a slot list.
    List<BufferOffer> localLots(Pos source) {
        List<BufferOffer> options = new ArrayList<>();
        if (branch != null || rows.size() < 2) return options;
        boolean[] grouped = new boolean[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            if (grouped[i]) continue;
            Row sample = rows.get(i);
            List<Row> lots = new ArrayList<>();
            int largest = 0;
            for (int j = i; j < rows.size(); j++) {
                Row row = rows.get(j);
                if (row.to != sample.to || row.stored != sample.stored || !sample.stack.isItemEqual(row.stack))
                    continue;
                lots.add(row);
                grouped[j] = true;
                largest = Math.max(largest, row.limit());
            }
            if (lots.size() < 2 && !emptyInlet) continue;
            BufferOffer option = combine(new Pool(source, null, lots));
            // A single stack can be the partner of a split material, never a separate mode.
            if (option.rows.get(0)
                .limit() > largest) options.add(option);
            else if (emptyInlet) {
                Row best = largest(lots, sample);
                BufferOffer single = combine(new Pool(source, null, java.util.Collections.singletonList(best)));
                System.arraycopy(best.recipes, 0, single.rows.get(0).recipes, 0, 2);
                options.add(single);
            }
        }
        return options;
    }

    // Prefer the saved pair. Without one, only propose an unambiguous pair of materials.
    BufferOffer localPair(List<BufferOffer> groups, FabricationPlan saved) {
        if (!emptyInlet || branch != null) return null;
        BufferOffer candidate = null;
        boolean ambiguous = false;
        for (BufferOffer a : groups) for (BufferOffer b : groups) {
            if (a == b || a.pool.b == null && b.pool.b == null) continue;
            Row first = a.rows.get(0), second = b.rows.get(0);
            if (first.recipes[0] == null || second.recipes[1] == null) continue;
            if (saved != null && first.matches(0, saved.lanes[0]) && second.matches(1, saved.lanes[1])) {
                BufferOffer pair = pair(a, b);
                if (pair.suggestPair(pair.rows.get(0), pair.rows.get(1), saved.lanes[0].cycles, saved.lanes[1].cycles))
                    return pair;
            }
            if (candidate == null) candidate = pair(a, b);
            else if (!candidate.includes(a.pool) || !candidate.includes(b.pool)) ambiguous = true;
        }
        return ambiguous ? null : candidate;
    }

    private boolean includes(Pool group) {
        return pool == group || secondPool == group;
    }

    // Rebuild both source groups from the original physical rows, never from a client slot list.
    BufferOffer gatherPair(ItemStack bend, ItemStack wire) {
        if (!gathering() || bend.isItemEqual(wire)) return null;
        BufferOffer a = gatherMaterial(bend), b = gatherMaterial(wire);
        if (a == null || b == null || a.pool.b == null && b.pool.b == null) return null;
        BufferOffer option = pair(a, b);
        return option.secondSlot(option.rows.get(0), option.rows.get(1)) < 0 ? null : option;
    }

    private BufferOffer gatherMaterial(ItemStack sample) {
        List<Row> lots = new ArrayList<>();
        for (Row row : rows) if (sample.isItemEqual(row.stack)) lots.add(row);
        int first = lots.size();
        for (Row row : branchRows) if (sample.isItemEqual(row.stack)) lots.add(row);
        if (lots.isEmpty()) return null;
        Row head = lots.get(0);
        for (Row row : lots) if (row.to != head.to || row.stored != head.stored) return null;
        return combine(new Pool(firstSource, branch, lots, first));
    }

    boolean savedGatherPair(int bend, int wire) {
        if (!suggestPair(rows.get(0), rows.get(1), bend, wire) || !accepts(preset)) return false;
        int fromFirst = Math.min(pool.stock(true), preset.count) + Math.min(secondPool.stock(true), preset.extra);
        return fromFirst > 0 && fromFirst < preset.total();
    }

    private BufferOffer pair(BufferOffer a, BufferOffer b) {
        BufferOffer result = new BufferOffer(target, emptyInlet);
        result.pool = a.pool;
        result.secondPool = b.pool;
        // Keep a separate identity for quoteFor even when a group also offers a shared-input plan.
        for (BufferOffer group : new BufferOffer[] { a, b }) {
            Row src = group.rows.get(0);
            Row row = new Row(src.from, src.to, src.stack, src.stored);
            System.arraycopy(src.recipes, 0, row.recipes, 0, 2);
            result.rows.add(row);
        }
        return result;
    }

    private BufferOffer combine(Row a, Row b) {
        return combine(new Pool(firstSource, branch, Arrays.asList(a, b)));
    }

    private BufferOffer combine(Pool pool) {
        BufferOffer result = new BufferOffer(target, emptyInlet);
        result.pool = pool;
        Row a = pool.a;
        ItemStack combined = a.stack.copy();
        int available = 0;
        for (Row lot : pool.lots) available += lot.limit();
        combined.stackSize = Math.min(Math.min(combined.getMaxStackSize(), BATCH) - a.stored, available);
        result.rows.add(new Row(a.from, a.to, combined, a.stored));
        return result;
    }

    Row held() {
        return held;
    }

    boolean offerHeld(Row stock) {
        if (held != null || emptyInlet || branch != null || !stock.inletOnly()) return false;
        for (Row source : rows) if (source.to == stock.to) return false;
        for (Row source : rows) {
            if (compatible(source, 0, stock) || compatible(source, 1, stock)) {
                held = stock;
                return true;
            }
        }
        return false;
    }

    private boolean compatible(Row source, int machine, Row stock) {
        return stock != null && machine >= 0
            && machine < 2
            && stock.recipes[1 - machine] != null
            && source.recipes[machine] != null
            && source.recipes[machine].lanes[machine].feed.stackSize > source.stored
            && secondSlot(source, stock) >= 0;
    }

    boolean canUseHeld(Row source, int machine) {
        return compatible(source, machine, held);
    }

    int withHeld(Row source) {
        return canUseHeld(source, 0) ? 0 : canUseHeld(source, 1) ? 1 : -1;
    }

    // Scan the bounded source list in machine order. Reuse the quoted recipes without trying every pair in GT.
    void findPreset(FabricationPlan saved, BiFunction<Integer, FabricationPlan.Lane, Row> inlet) {
        if (saved == null || branch != null) return;
        FabricationPlan.Lane bend = saved.lanes[0], wire = saved.lanes[1];
        if (bend.feed.isItemEqual(wire.feed)) {
            for (Row row : rows)
                if (row.matches(0, bend) && row.matches(1, wire) && suggestPreset(row, bend.cycles, wire.cycles))
                    return;
            return;
        }
        Row first = null, second = null;
        for (Row row : rows) {
            if (first == null && row.matches(0, bend)) first = row;
            if (second == null && row.matches(1, wire)) second = row;
        }
        if (first == null && second == null) return;
        if (first == null) first = inlet.apply(0, bend);
        if (second == null) second = inlet.apply(1, wire);
        if (first != null && second != null) suggestPair(first, second, bend.cycles, wire.cycles);
    }

    boolean usesInletStock() {
        return preset != null && preset.joint() && (preset.row.inletOnly() || preset.second.inletOnly());
    }

    private boolean suggestPair(Row first, Row second, int bend, int wire) {
        if (preset != null || first.recipes[0] == null || second.recipes[1] == null) return false;
        FabricationPlan.Lane a = first.recipes[0].lanes[0].withCycles(bend);
        FabricationPlan.Lane b = second.recipes[1].lanes[1].withCycles(wire);
        if (a == null || b == null) return false;
        Selection quote = Selection.supply(first, 0, a.forecast.stackSize, second, b.forecast.stackSize);
        if (!fitsJoint(quote)) return false;
        preset = quote;
        return true;
    }

    boolean suggestPreset(Row row, int bend, int wire) {
        if (preset != null || !rows.contains(row) || !shareable(row)) return false;
        FabricationPlan.Lane first = row.recipes[0].lanes[0].withCycles(bend);
        FabricationPlan.Lane second = row.recipes[1].lanes[1].withCycles(wire);
        if (first == null || second == null) return false;
        // Presets store whole batches. Recover the actual yields, never the original unrounded goals.
        Selection quote = Selection.shared(row, first.forecast.stackSize, second.forecast.stackSize);
        if (quote.count < 0 || !quote.fits(row.recipes[0], row.recipes[1])) return false;
        preset = quote;
        return true;
    }

    boolean shareable(Row row) {
        return singleStack && branch == null
            && (emptyInlet ? row.stored == 0 && row.to == 0 : row.stored > 0)
            && row.combined(1, 1) >= 0;
    }

    final List<Row> rows = new ArrayList<>();
    final List<Row> branchRows = new ArrayList<>();

    BufferOffer(Pos target, boolean emptyInlet) {
        this(target, emptyInlet, null);
    }

    BufferOffer(Pos target, boolean emptyInlet, Pos branch) {
        this(target, emptyInlet, branch, null);
    }

    BufferOffer(Pos target, boolean emptyInlet, Pos branch, Pos firstSource) {
        this.firstSource = firstSource;
        this.branch = branch;
        this.emptyInlet = emptyInlet;
        this.target = target;
    }

    boolean gathering() {
        return firstSource != null;
    }

    // Rows from the two physical buffers may have the same slot number.
    boolean canGather(Row first, Row second, int machine) {
        boolean sources = pairedLots() ? first == rows.get(0) && second == rows.get(1)
            : gathering() && rows.contains(first) && branchRows.contains(second);
        return sources && machine >= 0
            && machine < 2
            && secondSlot(first, second) >= 0
            && first.recipes[machine] != null
            && second.recipes[1 - machine] != null;
    }

    int gatherMachine(Row first, Row second) {
        return canGather(first, second, 0) ? 0 : canGather(first, second, 1) ? 1 : -1;
    }

    // Look up the two ingredients in producer order. A saved goal always belongs to its machine.
    void findGatherPreset(FabricationPlan saved) {
        if (!gathering() || saved == null || saved.lanes[0].feed.isItemEqual(saved.lanes[1].feed)) return;
        for (int machine = 0; machine < 2; machine++) {
            Row first = matching(rows, machine, saved.lanes[machine]);
            if (first == null) continue;
            Row second = matching(branchRows, 1 - machine, saved.lanes[1 - machine]);
            if (second != null && suggestGather(first, second, machine, saved.lanes[0].cycles, saved.lanes[1].cycles))
                return;
        }
    }

    private static Row matching(List<Row> choices, int lane, FabricationPlan.Lane saved) {
        for (Row row : choices) if (row.matches(lane, saved)) return row;
        return null;
    }

    private boolean suggestGather(Row first, Row second, int machine, int bend, int wire) {
        if (!canGather(first, second, machine)) return false;
        FabricationPlan.Lane a = first.recipes[machine].lanes[machine].withCycles(machine == 0 ? bend : wire);
        FabricationPlan.Lane b = second.recipes[1 - machine].lanes[1 - machine].withCycles(machine == 0 ? wire : bend);
        if (a == null || b == null) return false;
        Selection choice = Selection.supply(first, machine, a.forecast.stackSize, second, b.forecast.stackSize);
        if (!accepts(choice)) return false;
        preset = choice;
        return true;
    }

    boolean splitsStack(Selection selection) {
        return selection.second != null && sameSlot(selection.row, selection.second);
    }

    private boolean sameSlot(Row first, Row second) {
        // Distinct pooled materials may start at the same slot number in opposite buffers.
        return !gathering() && !(pairedLots() && !pool.local()) && first.from == second.from;
    }

    static final class Row {

        final int from, to, stored;
        final ItemStack stack;
        final FabricationPlan[] recipes = new FabricationPlan[2];

        boolean matches(int machine, FabricationPlan.Lane saved) {
            if (recipes[machine] == null || !stack.isItemEqual(saved.feed)) return false;
            FabricationPlan.Lane candidate = recipes[machine].lanes[machine].withCycles(saved.cycles);
            return candidate != null && candidate.same(saved);
        }

        int firstMachine() {
            return recipes[0] != null ? 0 : recipes[1] != null ? 1 : -1;
        }

        int shortfall(int machine, int wanted) {
            int needed = required(machine, wanted);
            return needed < 0 ? -1 : Math.max(0, needed - stored);
        }

        int combined(int bend, int wire) {
            return sharedShortfall(required(0, bend), required(1, wire), stored, limit());
        }

        int required(int machine, int wanted) {
            if (machine < 0 || machine >= recipes.length || recipes[machine] == null) return -1;
            FabricationPlan.Lane lane = recipes[machine].lanes[machine];
            int cycles = lane.cyclesFor(wanted);
            if (cycles == 0) return -1;
            return cycles * (lane.feed.stackSize / lane.cycles);
        }

        Row(int from, int to, ItemStack stack, int stored) {
            this.from = from;
            this.to = to;
            this.stack = stack.copy();
            this.stored = stored;
        }

        // A stack already in the inlet can cover one lane. It is never a selectable source.
        boolean inletOnly() {
            return from == -1;
        }

        int limit() {
            if (inletOnly()) return 0;
            return Math.min(stack.stackSize, Math.min(64, stack.getMaxStackSize()) - stored);
        }

        boolean same(Row other) {
            return other != null && from == other.from
                && to == other.to
                && stored == other.stored
                && ItemStack.areItemStacksEqual(stack, other.stack);
        }
    }

    static int sharedShortfall(int bend, int wire, int held, int limit) {
        if (bend < 1 || bend > BATCH
            || wire < 1
            || wire > BATCH - bend
            || held < 0
            || held >= BATCH
            || limit < 1
            || limit > BATCH - held) return -1;
        int missing = Math.max(0, bend + wire - held);
        return missing > limit ? -1 : missing;
    }

    static final class Selection {

        final Row row;
        final int count;

        final Row second;
        final int extra;
        final int machine, wanted, otherWanted, orders;

        static Selection shared(Row row, int bend, int wire) {
            return new Selection(row, row.combined(bend, wire), null, 0, 0, bend, wire);
        }

        boolean shared() {
            return second == null && otherWanted != 0;
        }

        int target(int lane) {
            return lane == machine ? wanted : otherWanted;
        }

        int cycles(int lane) {
            Row source = joint() && lane != machine ? second : row;
            return source.recipes[lane].lanes[lane].cyclesFor(target(lane));
        }

        boolean joint() {
            return machine >= 0 && second != null;
        }

        static Selection supply(Row row, int machine, int wanted, Row second, int otherWanted) {
            return new Selection(
                row,
                row.shortfall(machine, wanted),
                second,
                second.shortfall(1 - machine, otherWanted),
                machine,
                wanted,
                otherWanted);
        }

        boolean fits(FabricationPlan first, FabricationPlan other) {
            return first != null && other != null
                && FabricationPlan.separateOutputs(
                    first.outputSlot,
                    first.spareCycles,
                    first.lanes[machine].cyclesFor(wanted),
                    other.outputSlot,
                    other.spareCycles,
                    other.lanes[1 - machine].cyclesFor(otherWanted));
        }

        static Selection supply(Row row, int machine, int wanted) {
            return new Selection(row, row.shortfall(machine, wanted), null, 0, machine, wanted, 0);
        }

        Selection(Row row, int count) {
            this(row, count, null, 0);
        }

        Selection(Row row, int count, Row second, int extra) {
            this(row, count, second, extra, -1, 0, 0);
        }

        private Selection(Row row, int count, Row second, int extra, int machine, int wanted, int otherWanted) {
            this(row, count, second, extra, machine, wanted, otherWanted, 1);
        }

        private Selection(Row row, int count, Row second, int extra, int machine, int wanted, int otherWanted,
            int orders) {
            this.orders = orders;
            this.otherWanted = otherWanted;
            this.machine = machine;
            this.wanted = wanted;
            this.row = row;
            this.count = count;
            this.second = second;
            this.extra = extra;
        }

        int total() {
            return count + extra;
        }
    }

    // The single-row quotes both name slot zero on an empty inlet. Reserve slot one for the second material.
    int secondSlot(Row first, Row second) {
        if (sameSlot(first, second) || first.stack.isItemEqual(second.stack)) return -1;
        if (first.to != second.to) return second.to;
        return emptyInlet && first.to == 0 && first.stored == 0 && second.stored == 0 ? 1 : -1;
    }

    Row sameSource(Row first) {
        for (Row row : branchRows) if (row.from == first.from) return row;
        return null;
    }

    // Prefer topping up existing stacks. Break ties in favour of two different products.
    Selection suggested() {
        int best = -1;
        Selection result = null;
        for (Row a : rows) {
            for (Row b : branchRows) {
                int score = (a.stored > 0 ? 2 : 0) + (b.stored > 0 ? 2 : 0) + (sameSlot(a, b) ? 0 : 1);
                if (score <= best) continue;
                Selection choice = quantities(a, b);
                if (accepts(choice)) {
                    result = choice;
                    best = score;
                }
            }
        }
        return result;
    }

    Selection quantities(Row a, Row b) {
        if (sameSlot(a, b)) {
            int share = Math.min(a.stack.stackSize / 2, Math.min(a.limit(), b.limit()));
            return new Selection(a, share, b, share);
        }
        int first = Math.min(a.limit(), BATCH - Math.min(BATCH / 2, b.limit()));
        return new Selection(a, first, b, Math.min(b.limit(), BATCH - first));
    }

    private boolean fitsJoint(Selection order) {
        if (gathering()) {
            if (!canGather(order.row, order.second, order.machine)) return false;
        } else if (branch != null || order.machine > 1
            || !order.row.inletOnly() && !rows.contains(order.row)
            || !order.second.inletOnly() && !rows.contains(order.second)
            || secondSlot(order.row, order.second) < 0) return false;
        if (order.count < 0 || order.extra < 0
            || order.total() > BATCH
            || order.count > order.row.limit()
            || order.extra > order.second.limit()) return false;
        int other = 1 - order.machine;
        return order.count == order.row.shortfall(order.machine, order.wanted)
            && order.extra == order.second.shortfall(other, order.otherWanted)
            && order.fits(order.row.recipes[order.machine], order.second.recipes[other]);
    }

    boolean accepts(Selection choice) {
        if (choice.orders > 1 && (choice.orders > seriesLimit || choice.machine != preset.machine
            || choice.row != preset.row
            || choice.second != preset.second
            || choice.wanted != preset.wanted * choice.orders
            || choice.otherWanted != preset.otherWanted * choice.orders)) return false;
        if (sharedPool() && !choice.shared()) return false;
        if (pairedLots()) return choice.joint() && canGather(choice.row, choice.second, choice.machine)
            && choice.count > 0
            && choice.extra > 0
            && fitsJoint(choice);
        if (pool != null && !singleStack && (!choice.joint() || choice.row.inletOnly() == choice.second.inletOnly()))
            return false;
        if (choice.joint()) {
            if (choice != preset && (choice.row.inletOnly() || choice.second.inletOnly())) {
                if (choice.second != held || choice.row.inletOnly()
                    || choice.extra != 0
                    || !canUseHeld(choice.row, choice.machine)) return false;
            }
            return choice.total() > 0 && fitsJoint(choice);
        }
        if (!rows.contains(choice.row) || choice.count <= 0 || choice.count > choice.row.limit()) return false;
        if (choice.shared())
            return shareable(choice.row) && choice.count == choice.row.combined(choice.wanted, choice.otherWanted)
                && choice.fits(choice.row.recipes[0], choice.row.recipes[1]);
        if (choice.machine != -1 || choice.wanted != 0) return branch == null && choice.second == null
            && choice.count == choice.row.shortfall(choice.machine, choice.wanted);
        if (choice.second == null) return branch == null && choice.extra == 0;
        if (choice.extra <= 0 || choice.extra > choice.second.limit() || choice.total() > BATCH) return false;
        if (branch == null) return rows.contains(choice.second) && secondSlot(choice.row, choice.second) >= 0;
        if (!branchRows.contains(choice.second)) return false;
        if (gathering()) return secondSlot(choice.row, choice.second) >= 0;
        if (splitsStack(choice)) return ItemStack.areItemStacksEqual(choice.row.stack, choice.second.stack)
            && choice.total() <= choice.row.stack.stackSize;
        return !choice.row.stack.isItemEqual(choice.second.stack);
    }

    void writeCombination(PacketBuffer packet, long revision, Selection choice) {
        BufferOffer option = quoteFor(choice);
        packet.writeByte(combinations.indexOf(option));
        if (choice == option.preset) packet.writeByte(9)
            .writeLong(revision);
        else if (option.pairedLots()) {
            packet.writeByte(7)
                .writeLong(revision)
                .writeByte(0)
                .writeByte(choice.machine)
                .writeByte(choice.wanted)
                .writeByte(1)
                .writeByte(choice.otherWanted);
        } else {
            packet.writeByte(option.sharedPool() ? 8 : 10)
                .writeLong(revision)
                .writeByte(0);
            if (!option.sharedPool()) packet.writeByte(choice.machine);
            packet.writeByte(choice.wanted)
                .writeByte(choice.otherWanted);
        }
    }

    Selection request(int id, long revision, PacketBuffer packet) {
        if (id == COMBINE) {
            if (combinations.isEmpty() || packet.readableBytes() < 10) return null;
            int index = packet.readUnsignedByte(), action = packet.readUnsignedByte();
            if (index >= combinations.size() || action != 7 && action != 8 && action != 9 && action != 10) return null;
            return combinations.get(index)
                .request(action, revision, packet);
        }
        if (pool != null && id != 9 && id != (pairedLots() ? 7 : singleStack ? 8 : 10)) return null;
        if (id == SERIES || id == ON_CHARGE) {
            if (packet.readableBytes() != 9 || packet.readLong() != revision) return null;
            if (id == ON_CHARGE && (!gathering() || preset == null)) return null;
            int count = packet.readUnsignedByte();
            Selection order = id == ON_CHARGE && count == 1 ? preset : series(count);
            return order != null && accepts(order) ? order : null;
        }
        // Only the server's quoted preset can be approved, once, for this revision.
        if (id == 9)
            return preset != null && packet.readableBytes() == 8 && packet.readLong() == revision && accepts(preset)
                ? preset
                : null;
        // The receiving slot and both stack sizes come only from the original server offer.
        if (id == 10) {
            if (held == null || packet.readableBytes() != 12 || packet.readLong() != revision) return null;
            int source = packet.readUnsignedByte(), machine = packet.readUnsignedByte();
            if (source >= rows.size() || !canUseHeld(rows.get(source), machine)) return null;
            Selection order = Selection
                .supply(rows.get(source), machine, packet.readUnsignedByte(), held, packet.readUnsignedByte());
            return accepts(order) ? order : null;
        }
        // Two distinct rows, opposite machines. Both quantities come from the server's original quote.
        if (id == 7 || id == 11) {
            if ((id == 7 ? branch != null : !gathering()) || packet.readableBytes() != 13
                || packet.readLong() != revision) return null;
            List<Row> partners = id == 7 ? rows : branchRows;
            int first = packet.readUnsignedByte(), machine = packet.readUnsignedByte(),
                wanted = packet.readUnsignedByte();
            int second = packet.readUnsignedByte(), otherWanted = packet.readUnsignedByte();
            if (machine > 1 || first >= rows.size() || second >= partners.size()) return null;
            Selection order = Selection.supply(rows.get(first), machine, wanted, partners.get(second), otherWanted);
            return accepts(order) ? order : null;
        }
        // Single debit. ID 6 names a machine and goal, ID 8 names two goals in Bender/Wiremill order.
        if (id == 6 || id == 8) {
            if (branch != null || packet.readableBytes() != 11 || packet.readLong() != revision) return null;
            int row = packet.readUnsignedByte();
            if (row >= rows.size()) return null;
            int first = packet.readUnsignedByte(), goal = packet.readUnsignedByte();
            Selection fill = id == 6 ? Selection.supply(rows.get(row), first, goal)
                : Selection.shared(rows.get(row), first, goal);
            return accepts(fill) ? fill : null;
        }
        // IDs 1/2 target one inlet. ID 3 splits a stack. ID 4 assigns different materials to separate inlets.
        // ID 5 collects one stack per buffer. Never interpret a split or a single debit as a collection.
        if (gathering()) {
            if (id != 5) return null;
        } else if (branch == null ? id != 1 && id != 2 : id != 3 && id != 4) return null;
        int length = id == 1 ? 10 : id == 3 ? 11 : 12;
        if (packet.readableBytes() != length || packet.readLong() != revision) return null;
        int index = packet.readUnsignedByte(), count = packet.readUnsignedByte();
        if (index >= rows.size()) return null;
        Row first = rows.get(index);
        Selection choice;
        if (id == 1) choice = new Selection(first, count);
        else if (id == 3) choice = new Selection(first, count, sameSource(first), packet.readUnsignedByte());
        else {
            List<Row> options = branch == null ? rows : branchRows;
            int other = packet.readUnsignedByte();
            if (other >= options.size() || sameSlot(first, options.get(other))) return null;
            choice = new Selection(first, count, options.get(other), packet.readUnsignedByte());
        }
        return accepts(choice) ? choice : null;
    }

    boolean hasRecipes() {
        return branch == null && hasRecipes(rows);
    }

    private static boolean hasRecipes(List<Row> options) {
        for (Row row : options) if (row.firstMachine() >= 0) return true;
        return false;
    }

    void write(PacketBuffer packet) {
        packet.writeInt(target.x)
            .writeInt(target.y)
            .writeInt(target.z)
            .writeBoolean(emptyInlet);
        if (pool != null) {
            packet.writeByte(singleStack ? SHARED_POOL : POOLED);
            for (Pos pos : new Pos[] { pool.first, pool.second }) {
                packet.writeInt(pos.x)
                    .writeInt(pos.y)
                    .writeInt(pos.z);
            }
            writeRows(packet, java.util.Collections.singletonList(pool.a));
            writeRows(packet, java.util.Collections.singletonList(pool.b));
            writePoolRecipes(packet);
            return;
        }
        boolean local = branch == null && !combinations.isEmpty();
        if (local) {
            Pos source = combinations.get(0).pool.first;
            packet.writeByte(LOCAL_LOTS)
                .writeInt(source.x)
                .writeInt(source.y)
                .writeInt(source.z);
        }
        // The optional recipe table is exclusive to a single source and a single receiving inlet.
        if (hasRecipes()) {
            if (held != null) packet.writeByte(WITH_HELD);
            if (preset == null) packet.writeByte(singleStack ? WITH_SHARED : WITH_OUTLETS);
            else if (usesInletStock()) packet.writeByte(WITH_INLET_PRESET);
            else if (seriesLimit > 1) packet.writeByte(WITH_SERIES);
            else packet.writeByte(preset.joint() ? WITH_PAIRED_PRESET : WITH_PRESET);
        }
        if (gathering()) packet.writeByte(combinations.isEmpty() ? 254 : MIXED)
            .writeInt(firstSource.x)
            .writeInt(firstSource.y)
            .writeInt(firstSource.z);
        else if (branch != null) packet.writeByte(255);
        if (branch != null) packet.writeInt(branch.x)
            .writeInt(branch.y)
            .writeInt(branch.z);
        writeRows(packet, rows);
        if (branch != null) writeRows(packet, branchRows);
        if (gathering() && !combinations.isEmpty()) {
            packet.writeByte(combinations.size());
            for (BufferOffer option : combinations) {
                if (option.pairedLots()) {
                    packet.writeByte(GATHER_PAIR)
                        .writeByte(sourceIndex(option.pool))
                        .writeByte(sourceIndex(option.secondPool));
                    option.writePairRecipes(packet);
                    continue;
                }
                packet.writeByte(rows.indexOf(option.pool.a))
                    .writeByte(branchRows.indexOf(option.pool.b))
                    .writeByte(option.sharedPool() ? SHARED_POOL : POOLED);
                option.writePoolRecipes(packet);
            }
        }
        if (gathering() && hasRecipes(rows) && hasRecipes(branchRows)) {
            packet.writeByte(preset == null ? GATHER_RECIPES : seriesLimit > 1 ? GATHER_SERIES : GATHER_PRESET);
            for (Row row : rows) writeRecipes(packet, row);
            for (Row row : branchRows) writeRecipes(packet, row);
        } else if (gathering() && !combinations.isEmpty()) packet.writeByte(0);
        if (hasRecipes()) for (Row row : rows) writeRecipes(packet, row);
        if (held != null) writeRecipes(packet, held);
        if (preset != null) {
            if (gathering()) {
                packet.writeByte(rows.indexOf(preset.row))
                    .writeByte(branchRows.indexOf(preset.second))
                    .writeByte(preset.machine);
            } else if (usesInletStock()) {
                int held = preset.row.inletOnly() ? 0 : 1;
                packet.writeByte(rows.indexOf(held == 0 ? preset.second : preset.row))
                    .writeByte(held);
                writeRecipe(packet, (held == 0 ? preset.row : preset.second).recipes[held]);
            } else {
                packet.writeByte(rows.indexOf(preset.row));
                if (preset.joint()) packet.writeByte(rows.indexOf(preset.second));
            }
            packet.writeByte(preset.cycles(0))
                .writeByte(preset.cycles(1));
        }
        if (local) {
            packet.writeByte(combinations.size());
            for (BufferOffer option : combinations) {
                if (option.pairedLots()) {
                    packet.writeByte(LOCAL_PAIR)
                        .writeByte(rows.indexOf(option.pool.a))
                        .writeByte(rows.indexOf(option.secondPool.a));
                    option.writePairRecipes(packet);
                    continue;
                }
                packet.writeByte(rows.indexOf(option.pool.a))
                    .writeByte(option.sharedPool() ? SHARED_POOL : POOLED);
                option.writePoolRecipes(packet);
            }
        }
    }

    private int sourceIndex(Pool group) {
        return group.firstCount > 0 ? rows.indexOf(group.a) : rows.size() + branchRows.indexOf(group.a);
    }

    private void writePairRecipes(PacketBuffer packet) {
        for (Row row : rows) writeRecipes(packet, row);
        packet.writeByte(preset == null ? 0 : preset.cycles(0))
            .writeByte(preset == null ? 0 : preset.cycles(1));
    }

    private void writePoolRecipes(PacketBuffer packet) {
        writeRecipes(packet, rows.get(0));
        if (singleStack) packet.writeBoolean(preset != null);
        else {
            writeRecipes(packet, held);
            packet.writeByte(preset == null ? 2 : preset.row.inletOnly() ? 1 : 0);
        }
        if (preset != null) packet.writeByte(preset.cycles(0))
            .writeByte(preset.cycles(1));
    }

    private static void writeRecipes(PacketBuffer packet, Row row) {
        for (FabricationPlan recipe : row.recipes) {
            packet.writeBoolean(recipe != null);
            if (recipe != null) writeRecipe(packet, recipe);
        }
    }

    private static void writeRecipe(PacketBuffer packet, FabricationPlan recipe) {
        recipe.writeRows(packet);
        packet.writeByte(recipe.outputSlot)
            .writeByte(recipe.spareCycles);
    }

    private static void writeRows(PacketBuffer packet, List<Row> options) {
        packet.writeByte(options.size());
        for (Row row : options) {
            packet.writeByte(row.from)
                .writeByte(row.to)
                .writeByte(row.stored);
            PatternPage.writeStack(packet, row.stack);
        }
    }

    private static boolean readRows(PacketBuffer packet, int length, List<Row> options) {
        if (length < 1 || length > SLOTS) return false;
        int previous = -1;
        for (int i = 0; i < length; i++) {
            int from = packet.readUnsignedByte(), to = packet.readUnsignedByte(), stored = packet.readUnsignedByte();
            ItemStack stack = PatternPage.readStack(packet);
            if (from <= previous || from >= SLOTS || to >= SLOTS || !BendingRecipe.plain(stack)) return false;
            Row row = new Row(from, to, stack, stored);
            if (row.limit() <= 0) return false;
            options.add(row);
            previous = from;
        }
        return true;
    }

    private boolean readRecipes(PacketBuffer packet, List<Row> options, boolean outlets) {
        for (Row row : options) {
            for (int i = 0; i < 2; i++) {
                int flag = packet.readUnsignedByte();
                if (flag == 0) {
                    row.recipes[i] = null;
                    continue;
                }
                if (flag != 1) return false;
                FabricationPlan plan = readRecipe(packet, i, outlets);
                if (plan == null || plan.slot(i) != row.to
                    || !row.stack.isItemEqual(plan.lanes[i].feed)
                    || plan.remaining(i, false).stackSize != row.stored + row.limit()) return false;
                row.recipes[i] = plan;
            }
        }
        return hasRecipes(options);
    }

    private FabricationPlan readRecipe(PacketBuffer packet, int lane, boolean outlets) {
        FabricationPlan plan = FabricationPlan.readRows(packet, target, true, lane);
        if (plan == null || !BendingRecipe.plain(plan.lanes[lane].forecast)
            || !BendingRecipe.plain(plan.lanes[lane].feed)) return null;
        if (outlets) {
            plan.outputSlot = packet.readUnsignedByte();
            plan.spareCycles = packet.readUnsignedByte();
            if (plan.outputSlot >= SLOTS || plan.spareCycles > plan.lanes[lane].cycles) return null;
        }
        return plan;
    }

    private boolean readHeld(PacketBuffer packet) {
        Row stock = null;
        for (int lane = 0; lane < 2; lane++) {
            int flag = packet.readUnsignedByte();
            if (flag == 0) continue;
            if (flag != 1) return false;
            FabricationPlan plan = readRecipe(packet, lane, true);
            if (plan == null) return false;
            ItemStack stack = plan.remaining(lane, false);
            if (stock == null) stock = new Row(-1, plan.slot(lane), stack, stack.stackSize);
            else if (stock.to != plan.slot(lane) || !ItemStack.areItemStacksEqual(stock.stack, stack)) return false;
            stock.recipes[lane] = plan;
        }
        return stock != null && offerHeld(stock);
    }

    private boolean readInletPreset(PacketBuffer packet) {
        int source = packet.readUnsignedByte(), lane = packet.readUnsignedByte();
        if (emptyInlet || source >= rows.size() || lane > 1) return false;
        FabricationPlan plan = readRecipe(packet, lane, true);
        if (plan == null) return false;
        ItemStack stack = plan.remaining(lane, false);
        Row held = new Row(-1, plan.slot(lane), stack, stack.stackSize);
        held.recipes[lane] = plan;
        Row supplied = rows.get(source);
        singleStack = supplied.stored == 0;
        int bend = packet.readUnsignedByte(), wire = packet.readUnsignedByte();
        return lane == 0 ? suggestPair(held, supplied, bend, wire) : suggestPair(supplied, held, bend, wire);
    }

    private static boolean adjacent(Pos a, Pos b) {
        return a.y == b.y && (a.x >> 4) == (b.x >> 4)
            && (a.z >> 4) == (b.z >> 4)
            && Math.abs(a.x - b.x) + Math.abs(a.z - b.z) == 1;
    }

    private BufferOffer readPool(PacketBuffer packet, boolean shared) {
        if (emptyInlet && !shared || packet.readUnsignedByte() != 1
            || !readRows(packet, 1, rows)
            || packet.readUnsignedByte() != 1
            || !readRows(packet, 1, branchRows)) return null;
        Row a = rows.get(0), b = branchRows.get(0);
        if (largest(branchRows, a) != b) return null;
        BufferOffer page = combine(a, b);
        return readPoolRecipes(packet, page, shared) && !packet.isReadable() ? page : null;
    }

    private boolean readLocalPair(PacketBuffer packet, List<BufferOffer> groups) {
        int first = packet.readUnsignedByte(), second = packet.readUnsignedByte();
        if (first >= rows.size() || second >= rows.size() || first == second) return false;
        BufferOffer a = null, b = null;
        for (BufferOffer group : groups) {
            if (group.pool.a == rows.get(first)) a = group;
            if (group.pool.a == rows.get(second)) b = group;
        }
        if (a == null || b == null || a.pool.b == null && b.pool.b == null) return false;
        BufferOffer option = pair(a, b);
        Row bend = option.rows.get(0), wire = option.rows.get(1);
        if (bend.to != 0 || wire.to != 0
            || bend.stored != 0
            || wire.stored != 0
            || !option.readRecipes(packet, option.rows, true)
            || !option.canGather(bend, wire, 0)) return false;
        int left = packet.readUnsignedByte(), right = packet.readUnsignedByte();
        if ((left != 0 || right != 0) && !option.suggestPair(bend, wire, left, right)) return false;
        combinations.add(option);
        return true;
    }

    private boolean readLocal(PacketBuffer packet, Pos source) {
        int count = packet.readUnsignedByte();
        if (count < 1 || count > rows.size() / 2 + 1) return false;
        List<BufferOffer> options = localLots(source);
        if (packet.getUnsignedByte(packet.readerIndex()) == LOCAL_PAIR) {
            packet.readUnsignedByte();
            if (!emptyInlet || !readLocalPair(packet, options)) return false;
            count--;
        }
        options.removeIf(group -> group.pool.b == null);
        int next = 0;
        for (int i = 0; i < count; i++) {
            int index = packet.readUnsignedByte(), kind = packet.readUnsignedByte();
            if (index >= rows.size() || kind != SHARED_POOL && kind != POOLED) return false;
            // A material without a viable recipe may have been omitted. Reject repeats and reordering.
            while (next < options.size() && options.get(next).pool.a != rows.get(index)) next++;
            if (next == options.size()) return false;
            BufferOffer option = options.get(next++);
            if (!readPoolRecipes(packet, option, kind == SHARED_POOL)) return false;
            combinations.add(option);
        }
        return true;
    }

    private Row sourceRow(int index) {
        return index < rows.size() ? rows.get(index) : branchRows.get(index - rows.size());
    }

    private boolean readGatherPair(PacketBuffer packet) {
        int left = packet.readUnsignedByte(), right = packet.readUnsignedByte();
        if (Math.max(left, right) >= rows.size() + branchRows.size()) return false;
        BufferOffer option = gatherPair(sourceRow(left).stack, sourceRow(right).stack);
        if (option == null || sourceIndex(option.pool) != left
            || sourceIndex(option.secondPool) != right
            || !option.readRecipes(packet, option.rows, true)
            || !option.savedGatherPair(packet.readUnsignedByte(), packet.readUnsignedByte())) return false;
        combinations.add(option);
        return true;
    }

    private boolean readCombinations(PacketBuffer packet) {
        int count = packet.readUnsignedByte();
        if (count == 0) return false;
        if (packet.getUnsignedByte(packet.readerIndex()) == GATHER_PAIR) {
            packet.readUnsignedByte();
            if (!readGatherPair(packet)) return false;
            count--;
        }
        if (count > Math.min(rows.size(), branchRows.size())) return false;
        int previous = -1;
        for (int i = 0; i < count; i++) {
            int a = packet.readUnsignedByte(), b = packet.readUnsignedByte(), kind = packet.readUnsignedByte();
            if (a <= previous || a >= rows.size() || b >= branchRows.size() || kind != POOLED && kind != SHARED_POOL)
                return false;
            Row left = rows.get(a), right = branchRows.get(b);
            if (largest(rows, left) != left || largest(branchRows, left) != right) return false;
            BufferOffer option = combine(left, right);
            if (!readPoolRecipes(packet, option, kind == SHARED_POOL)) return false;
            combinations.add(option);
            previous = a;
        }
        return packet.isReadable();
    }

    private static boolean readPoolRecipes(PacketBuffer packet, BufferOffer page, boolean shared) {
        if (!shared && page.emptyInlet || !page.readRecipes(packet, page.rows, true)) return false;
        if (shared) {
            page.singleStack = true;
            Row row = page.rows.get(0);
            int saved = packet.readUnsignedByte();
            if (!page.shareable(row) || saved > 1
                || saved == 1 && (!page.suggestPreset(row, packet.readUnsignedByte(), packet.readUnsignedByte())
                    || !page.accepts(page.preset)))
                return false;
            return true;
        }
        if (!page.readHeld(packet)) return false;
        int supplied = packet.readUnsignedByte();
        if (supplied < 2) {
            Row source = page.rows.get(0);
            if (!page.canUseHeld(source, supplied) || !page.suggestPair(
                supplied == 0 ? source : page.held,
                supplied == 0 ? page.held : source,
                packet.readUnsignedByte(),
                packet.readUnsignedByte()) || !page.accepts(page.preset)) return false;
        }
        return supplied <= 2;
    }

    static BufferOffer read(PacketBuffer packet, int dimension) {
        try {
            Pos target = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
            boolean empty = packet.readBoolean();
            int length = packet.readUnsignedByte();
            Pos local = null;
            if (length == LOCAL_LOTS) {
                local = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
                if (!adjacent(local, target)) return null;
                length = packet.readUnsignedByte();
                if (length > SLOTS && length != WITH_SERIES && (length < WITH_HELD || length > WITH_RECIPES))
                    return null;
            }
            Pos branch = null, first = null;
            boolean mixed = length == MIXED;
            if (mixed || length == SHARED_POOL || length == POOLED || length == 254 || length == 255) {
                if (length != 255) first = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
                branch = new Pos(dimension, packet.readInt(), packet.readInt(), packet.readInt());
                if (branch.equals(target) || branch.y != target.y) return null;
                if (first != null && (first.equals(branch) || !adjacent(first, target) || !adjacent(branch, target)))
                    return null;
                if (length == SHARED_POOL || length == POOLED)
                    return new BufferOffer(target, empty, branch, first).readPool(packet, length == SHARED_POOL);
                length = packet.readUnsignedByte();
            }
            BufferOffer page = new BufferOffer(target, empty, branch, first);
            boolean withHeld = length == WITH_HELD;
            if (withHeld) {
                if (empty || branch != null) return null;
                length = packet.readUnsignedByte();
                if (length != WITH_SERIES && (length < WITH_INLET_PRESET || length > WITH_OUTLETS)) return null;
            }
            boolean grouped = length == WITH_SERIES;
            if (grouped) length = WITH_PAIRED_PRESET;
            if ((length == WITH_RECIPES || length == WITH_OUTLETS
                || length == WITH_SHARED
                || length == WITH_PRESET
                || length == WITH_INLET_PRESET
                || length == WITH_PAIRED_PRESET) && branch == null) {
                page.singleStack = length == WITH_SHARED || length == WITH_PRESET;
                if (!readRows(packet, packet.readUnsignedByte(), page.rows)
                    || !page.readRecipes(packet, page.rows, length != WITH_RECIPES)) return null;
                if (withHeld && !page.readHeld(packet)) return null;
                if (length == WITH_INLET_PRESET) {
                    if (!page.readInletPreset(packet)) return null;
                } else if (length == WITH_PAIRED_PRESET) {
                    int a = packet.readUnsignedByte(), b = packet.readUnsignedByte();
                    if (a >= page.rows.size() || b >= page.rows.size()) return null;
                    Row bend = page.rows.get(a), wire = page.rows.get(b);
                    if (empty && (bend.to != 0 || wire.to != 0) || empty != (bend.stored == 0 && wire.stored == 0)
                        || !page.suggestPair(bend, wire, packet.readUnsignedByte(), packet.readUnsignedByte()))
                        return null;
                    page.singleStack = bend.stored == 0 || wire.stored == 0;
                    if (grouped && !page.offerSeries()) return null;
                } else if (length == WITH_PRESET) {
                    int index = packet.readUnsignedByte();
                    if (index >= page.rows.size() || !page
                        .suggestPreset(page.rows.get(index), packet.readUnsignedByte(), packet.readUnsignedByte()))
                        return null;
                }
            } else if (!readRows(packet, length, page.rows)) return null;
            if (branch != null) {
                if (!readRows(packet, packet.readUnsignedByte(), page.branchRows)) return null;
                if (!page.gathering()) for (Row row : page.rows) {
                    Row same = page.sameSource(row);
                    if (same != null && !ItemStack.areItemStacksEqual(row.stack, same.stack)) return null;
                }
                if (page.suggested() == null || mixed && !page.readCombinations(packet)) return null;
                if (page.gathering() && packet.isReadable()) {
                    int kind = packet.readUnsignedByte();
                    if (mixed && kind == 0) return packet.isReadable() ? null : page;
                    if (kind != GATHER_RECIPES && kind != GATHER_PRESET && kind != GATHER_SERIES
                        || !page.readRecipes(packet, page.rows, true)
                        || !page.readRecipes(packet, page.branchRows, true)) return null;
                    if (kind == GATHER_PRESET || kind == GATHER_SERIES) {
                        int a = packet.readUnsignedByte(), b = packet.readUnsignedByte();
                        if (a >= page.rows.size() || b >= page.branchRows.size()
                            || !page.suggestGather(
                                page.rows.get(a),
                                page.branchRows.get(b),
                                packet.readUnsignedByte(),
                                packet.readUnsignedByte(),
                                packet.readUnsignedByte()))
                            return null;
                        if (kind == GATHER_SERIES && !page.offerSeries()) return null;
                    }
                }
            }
            if (local != null && !page.readLocal(packet, local)) return null;
            return packet.isReadable() ? null : page;
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            return null;
        }
    }
}
