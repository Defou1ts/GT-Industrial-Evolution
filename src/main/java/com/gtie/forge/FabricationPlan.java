package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Straight pairs exchange whole stacks. Buffered sections can take a finite part of a mixed supply. */
final class FabricationPlan {

    static final class Lane {

        final int selector, rate, ticks, cycles;
        final ItemStack feed, forecast, finished, stored;

        Lane(int selector, ItemStack feed, ItemStack forecast, int rate, int ticks, ItemStack finished,
            ItemStack stored, int cycles) {
            this.cycles = cycles;
            this.selector = selector;
            this.feed = ItemStack.copyItemStack(feed);
            this.forecast = ItemStack.copyItemStack(forecast);
            this.rate = rate;
            this.ticks = ticks;
            this.finished = ItemStack.copyItemStack(finished);
            this.stored = ItemStack.copyItemStack(stored);
        }

        int cyclesFor(int wanted) {
            return forecast == null ? 0 : cyclesForOutput(wanted, forecast.stackSize, cycles);
        }

        Lane withCycles(int count) {
            if (count <= 0 || count > cycles) return null;
            ItemStack input = feed.copy();
            ItemStack output = forecast.copy();
            input.stackSize = feed.stackSize / cycles * count;
            output.stackSize = forecast.stackSize / cycles * count;
            return new Lane(selector, input, output, rate, ticks, null, null, count);
        }

        boolean same(Lane other) {
            return cycles == other.cycles && selector == other.selector
                && rate == other.rate
                && ticks == other.ticks
                && ItemStack.areItemStacksEqual(feed, other.feed)
                && ItemStack.areItemStacksEqual(forecast, other.forecast)
                && ItemStack.areItemStacksEqual(finished, other.finished)
                && ItemStack.areItemStacksEqual(stored, other.stored);
        }

        boolean fits() {
            ItemStack item = finished != null ? finished : forecast;
            if (item == null) return true;
            return (stored == null || item.isItemEqual(stored)) && (forecast == null || item.isItemEqual(forecast))
                && size(stored) + size(finished) + size(forecast) <= Math.min(64, item.getMaxStackSize());
        }

        ItemStack collected() {
            if (finished == null) return ItemStack.copyItemStack(stored);
            ItemStack stack = finished.copy();
            stack.stackSize += size(stored);
            return stack;
        }

        private static int size(ItemStack item) {
            return item == null ? 0 : item.stackSize;
        }
    }

    private static final int SECTION = 130, TWO_ROUTES = 131, SHARED = 132;
    private static final int SINGLE = 133, SINGLE_CHOICE = 134, SHARED_TARGETS = 135;
    private static final int PAIR_GOALS = 136, DIRECT_GOALS = 137, REVERSE_GOALS = 138;
    private static final int SINGLE_GOAL = 139, SINGLE_CHOICE_GOAL = 140;
    private static final int SUPPLY = 141, DIRECT_SUPPLY = 142, REVERSE_SUPPLY = 143;
    private static final int TOP_UP = 144, DIRECT_TOP_UP = 145, REVERSE_TOP_UP = 146;
    private static final int SINGLE_TOP_UP = 147, SHARED_TOP_UP = 148;
    private static final int SHARED_SUPPLY = 149, STOCK_TOTALS = 150, REPEAT_TOTALS = 151, REPEAT_ONE = 152;
    private static final int REFILL = 155, MIXED_PICKUP = 156, SHORT_REFILL = 157;
    private static final Lane UNUSED = new Lane(0, null, null, 0, 0, null, null, 0);

    final Pos pos;
    final int single;
    final Lane[] lanes = new Lane[2];

    FabricationPlan alternate;
    SupplyPlan supply;
    // Input page holds the observed stock. A selected top-up carries the two requested totals.
    SupplyPlan stock;
    // Display hint only. Never copied to orders or used as authorization.
    int[] previousTotals;
    MaterialList refill;
    // A single producer for previous totals can coexist with a new order from the current stack.
    boolean recalled;
    FabricationPlan regular;

    boolean distinctProducts() {
        return section() && single < 0 && !lanes[0].forecast.isItemEqual(lanes[1].forecast);
    }

    // Admission data for a one-machine forecast. The second best slot matters only for a shared outlet.
    int outputSlot = -1;
    int spareCycles;

    static boolean separateOutputs(int slot, int spare, int cycles, int otherSlot, int otherSpare, int otherCycles) {
        return slot >= 0 && otherSlot >= 0
            && cycles > 0
            && otherCycles > 0
            && (slot != otherSlot || cycles <= spare || otherCycles <= otherSpare);
    }

    private final int[] slots = { 0, 1 };
    private final int[] available = new int[2];

    boolean section() {
        return single >= 0 || available[0] != 0;
    }

    boolean includes(int lane) {
        return single < 0 || single == lane;
    }

    boolean shared() {
        return single < 0 && section() && slots[0] == slots[1];
    }

    // Either machine could use this stack, but the two minimum cycles cannot run together.
    boolean oneAtATime() {
        return shared() && maximum(0, 1) == 0;
    }

    // Display-only goals. Selected orders and persisted presets never inherit this suggestion.
    private int bendTarget, wireTarget;

    boolean suggest(int bend, int wire) {
        if (!shared() || alternate != null) return false;
        FabricationPlan order = select(lanes[0].cyclesFor(bend), lanes[1].cyclesFor(wire));
        if (order == null || order.inputs() != available[0]) return false;
        bendTarget = bend;
        wireTarget = wire;
        return true;
    }

    // A distinct input per machine may leave unused stock on either side.
    boolean suggestPair(int bend, int wire) {
        if (!section() || single >= 0
            || shared()
            || lanes[0].feed.isItemEqual(lanes[1].feed)
            || select(lanes[0].cyclesFor(bend), lanes[1].cyclesFor(wire)) == null) return false;
        bendTarget = bend;
        wireTarget = wire;
        return true;
    }

    // A single top-up fills the exact shortfall on one slot, never a different feed for the same machine.
    boolean suggestSingle(int goal) {
        if (single < 0 || lanes[single].cyclesFor(goal) != lanes[single].cycles || remaining(single, true) != null)
            return false;
        if (single == 0) bendTarget = goal;
        else wireTarget = goal;
        return true;
    }

    FabricationPlan goalRoute() {
        if (shared() && supply == null) return null;
        int lane = single < 0 ? 0 : single;
        if (supply != null || target(lane) != 0) return this;
        return alternate != null && (alternate.supply != null || alternate.target(lane) != 0) ? alternate : null;
    }

    boolean splitSupply() {
        return shared() && supply != null && supply.active < 0;
    }

    int target(int lane) {
        if (supply != null && (!shared() || splitSupply())) return supply.missing(lane);
        return lane == 0 ? bendTarget : wireTarget;
    }

    int initialCycles(int lane) {
        if (!shared()) return lanes[lane].cycles;
        return target(lane) == 0 ? 1 : lanes[lane].cyclesFor(target(lane));
    }

    // A shared quote contains two independent ceilings. Only selected lots can spend the combined stock.
    int maximum(int lane, int otherCycles) {
        if (!shared()) return lanes[lane].cycles;
        Lane own = lanes[lane], other = lanes[1 - lane];
        return sharedLimit(
            available[lane],
            own.cycles,
            own.feed.stackSize / own.cycles,
            Math.max(1, otherCycles),
            other.feed.stackSize / other.cycles);
    }

    static int sharedLimit(int available, int maximum, int perCycle, int otherCycles, int otherCost) {
        if (available < 1 || available > 64
            || maximum < 1
            || perCycle < 1
            || otherCycles < 1
            || otherCost < 1
            || otherCycles > available / otherCost) return 0;
        return Math.min(maximum, (available - otherCycles * otherCost) / perCycle);
    }

    void source(int lane, int slot, int count) {
        slots[lane] = slot;
        available[lane] = count;
    }

    int slot(int lane) {
        return slots[lane];
    }

    ItemStack remaining(int lane, boolean forward) {
        ItemStack feed = lanes[lane].feed;
        if (feed == null) return null;
        int amount = section() ? available[lane] : feed.stackSize;
        if (forward) amount -= shared() ? inputs() : feed.stackSize;
        if (amount == 0) return null;
        ItemStack stack = feed.copy();
        stack.stackSize = amount;
        return stack;
    }

    FabricationPlan(Pos pos) {
        this(pos, -1);
    }

    FabricationPlan(Pos pos, int single) {
        if (single < -1 || single > 1) throw new IllegalArgumentException();
        this.pos = pos;
        this.single = single;
        if (single >= 0) lanes[1 - single] = UNUSED;
    }

    // Each GT machine runs its own cycles in sequence. Startup, stalls and output transfers are separate.
    long workTicks(int lane) {
        return (long) lanes[lane].ticks * lanes[lane].cycles;
    }

    long parallelTicks() {
        return Math.max(workTicks(0), workTicks(1));
    }

    int limitingLane() {
        return workTicks(1) == workTicks(0) ? -1 : workTicks(1) > workTicks(0) ? 1 : 0;
    }

    int cyclesWithin(int index, long ticks) {
        Lane lane = lanes[index];
        return lane.ticks <= 0 || ticks <= 0 ? 0 : (int) Math.min(ticks / lane.ticks, lane.cycles);
    }

    // Only narrow a manual pair. Reuse the normal selection checks, including the combined stack limit.
    FabricationPlan within(long ticks) {
        if (single >= 0 || stock != null || ticks >= parallelTicks()) return null;
        return select(cyclesWithin(0, ticks), cyclesWithin(1, ticks));
    }

    int inputs() {
        return Lane.size(lanes[0].feed) + Lane.size(lanes[1].feed);
    }

    int returns() {
        return Lane.size(lanes[0].finished) + Lane.size(lanes[1].finished);
    }

    boolean same(FabricationPlan other) {
        return other != null && single == other.single
            && pos.equals(other.pos)
            && java.util.Arrays.equals(slots, other.slots)
            && java.util.Arrays.equals(available, other.available)
            && lanes[0].same(other.lanes[0])
            && lanes[1].same(other.lanes[1]);
    }

    // Only the requested cycle counts come from the client. Source, costs and amounts belong to the server quote.
    FabricationPlan select(int bend, int wire) {
        if (!section() || bend > maximum(0, wire) || wire > maximum(1, bend)) return null;
        return limits(bend, wire);
    }

    // Limit the reviewed load, retaining the original stock totals for the next visit.
    FabricationPlan portion(int bend, int wire) {
        FabricationPlan part = select(bend, wire);
        if (part != null) part.stock = stock;
        return part;
    }

    FabricationPlan limits(int bend, int wire) {
        if (!section()) return null;
        FabricationPlan order = new FabricationPlan(pos, single);
        for (int i = 0; i < 2; i++) {
            if (!includes(i)) {
                if ((i == 0 ? bend : wire) != 0) return null;
                continue;
            }
            order.lanes[i] = lanes[i].withCycles(i == 0 ? bend : wire);
            if (order.lanes[i] == null) return null;
            order.source(i, slots[i], available[i]);
        }
        return order;
    }

    FabricationPlan matchingRoute(FabricationPlan order) {
        if (permits(order)) return this;
        return alternate != null && alternate.permits(order) ? alternate : null;
    }

    boolean permits(FabricationPlan order) {
        if (order == null || section() != order.section()) return false;
        if (!section()) return same(order);
        return order.same(select(order.lanes[0].cycles, order.lanes[1].cycles));
    }

    FabricationPlan request(int id, long revision, PacketBuffer buf) {
        FabricationPlan route = id == 1 ? this : id == 2 ? alternate : null;
        int size = single >= 0 ? 9 : section() ? 10 : 8;
        if (route == null || buf.readableBytes() != size || buf.readLong() != revision) return null;
        if (!section()) return route;
        return route.select(includes(0) ? buf.readUnsignedByte() : 0, includes(1) ? buf.readUnsignedByte() : 0);
    }

    static boolean wholeCycles(int inputs, int outputs, int cycles) {
        return cycles > 0 && inputs > 0
            && outputs > 0
            && inputs <= 64
            && outputs <= 64
            && inputs % cycles == 0
            && outputs % cycles == 0;
    }

    // The quoted forecast already includes the outlet and native stack limits. Never round a request down.
    static int cyclesForOutput(int wanted, int forecast, int cycles) {
        if (wanted < 1 || wanted > forecast || forecast > 64 || cycles < 1 || forecast % cycles != 0) return 0;
        return 1 + (wanted - 1) / (forecast / cycles);
    }

    static int batch(int available, int perCycle, int produced, int limit) {
        if (available < 1 || available > 64 || perCycle < 1 || produced < 1 || limit < 1) return 0;
        return Math.min(available / perCycle, Math.min(64, limit) / produced) * perCycle;
    }

    static int outputCount(int available, int perCycle, int produced, int limit) {
        if (available < 1 || available > 64
            || perCycle < 1
            || produced < 1
            || produced > 64
            || available % perCycle != 0) return 0;
        int total = available / perCycle * produced;
        return total <= Math.min(64, limit) ? total : 0;
    }

    void write(PacketBuffer buf) {
        buf.writeInt(pos.x)
            .writeInt(pos.y)
            .writeInt(pos.z);
        // Straight pairs start with a selector (1..24). Section tags cannot be legacy selectors.
        // With one mixed feed gone, the regular page describes other recipes. Send the original pair separately.
        boolean mixed = refill != null && refill.oneFeedLeft();
        boolean shortage = refill != null && refill.fromPreset;
        if (shortage) buf.writeByte(SHORT_REFILL);
        if (mixed) buf.writeByte(MIXED_PICKUP);
        if (stock != null)
            buf.writeByte(previousTotals == null ? STOCK_TOTALS : refill != null ? REFILL : REPEAT_TOTALS);
        FabricationPlan goals = goalRoute();
        if (splitSupply()) buf.writeByte(SHARED_SUPPLY);
        else if (supply != null && supply.active >= 0) {
            buf.writeByte(recalled ? REPEAT_ONE : shared() ? SHARED_TOP_UP : SINGLE_TOP_UP)
                .writeByte(supply.active);
        } else if (single >= 0) {
            int tag = goals == null ? SINGLE : SINGLE_GOAL;
            if (alternate != null) tag = goals == null ? SINGLE_CHOICE : SINGLE_CHOICE_GOAL;
            buf.writeByte(tag)
                .writeByte(single);
        } else if (shared()) buf.writeByte(bendTarget == 0 ? SHARED : SHARED_TARGETS);
        else if (goals != null && goals.supply != null) {
            if (goals.supply.oneMachine())
                buf.writeByte(alternate == null ? TOP_UP : goals == this ? DIRECT_TOP_UP : REVERSE_TOP_UP);
            else buf.writeByte(alternate == null ? SUPPLY : goals == this ? DIRECT_SUPPLY : REVERSE_SUPPLY);
        } else if (goals != null)
            buf.writeByte(alternate == null ? PAIR_GOALS : goals == this ? DIRECT_GOALS : REVERSE_GOALS);
        else if (section()) buf.writeByte(alternate == null ? SECTION : TWO_ROUTES);
        if (goals != null && goals.supply != null && !recalled) goals.supply.processing.write(buf);
        writeRows(buf);
        if (alternate != null) alternate.writeRows(buf);
        if (stock != null) {
            stock.writeStock(buf);
            if (previousTotals != null) buf.writeByte(previousTotals[0])
                .writeByte(previousTotals[1]);
            if (!mixed && refill != null) refill.writeRefill(buf);
        }
        if (mixed) refill.write(buf);
        FabricationPlan source = goals == null ? this : goals;
        if (single >= 0 && goals != null && goals.supply == null) buf.writeByte(goals.slot(single))
            .writeByte(goals.target(single));
        else if (source.supply != null) {
            source.supply.write(buf);
            if (shortage) refill.writeRefill(buf);
            if (recalled) {
                buf.writeByte(regular == null ? 0 : regular.stock == null ? 1 : 2);
                if (regular != null) {
                    regular.writeRows(buf);
                    if (regular.stock != null) regular.stock.writeStock(buf);
                }
            }
        } else if (source.bendTarget != 0) buf.writeByte(source.bendTarget)
            .writeByte(source.wireTarget);
    }

    void writeRows(PacketBuffer buf) {
        for (int i = 0; i < 2; i++) {
            if (!includes(i)) continue;
            Lane lane = lanes[i];
            buf.writeByte(lane.selector)
                .writeInt(lane.rate)
                .writeInt(lane.ticks);
            if (section()) buf.writeByte(lane.cycles);
            PatternPage.writeStack(buf, lane.feed);
            PatternPage.writeStack(buf, lane.forecast);
            PatternPage.writeStack(buf, lane.finished);
            PatternPage.writeStack(buf, lane.stored);
        }
        if (section()) {
            for (int i = 0; i < 2; i++) {
                if (includes(i)) buf.writeByte(slots[i])
                    .writeByte(available[i]);
            }
        }
    }

    static FabricationPlan read(PacketBuffer buf, int dimension) {
        try {
            Pos pos = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            int tag = buf.getUnsignedByte(buf.readerIndex());
            boolean shortage = tag == SHORT_REFILL;
            if (shortage) {
                buf.readByte();
                tag = buf.getUnsignedByte(buf.readerIndex());
                if (tag < SUPPLY || tag > REVERSE_TOP_UP) return null;
            }
            boolean mixed = tag == MIXED_PICKUP;
            if (mixed) {
                buf.readByte();
                tag = buf.getUnsignedByte(buf.readerIndex());
                if (tag != STOCK_TOTALS && tag != SHARED) return null;
            }
            boolean refill = tag == REFILL;
            boolean repeat = tag == REPEAT_TOTALS || refill;
            boolean totals = tag == STOCK_TOTALS || repeat;
            if (totals) {
                buf.readByte();
                tag = buf.getUnsignedByte(buf.readerIndex());
                if (tag != SHARED && tag != TWO_ROUTES && tag != SECTION) return null;
            }
            if (mixed && tag != SHARED) return null;
            boolean recalled = tag == REPEAT_ONE;
            if (recalled) tag = SINGLE_TOP_UP;
            boolean singleGoal = tag == SINGLE_GOAL || tag == SINGLE_CHOICE_GOAL;
            boolean sole = tag == SINGLE_TOP_UP || tag == SHARED_TOP_UP;
            boolean one = tag == SINGLE_TOP_UP || tag == SINGLE || tag == SINGLE_CHOICE || singleGoal;
            boolean shared = tag == SHARED_SUPPLY || tag == SHARED_TOP_UP || tag == SHARED || tag == SHARED_TARGETS;
            boolean topUp = sole || tag == TOP_UP || tag == DIRECT_TOP_UP || tag == REVERSE_TOP_UP;
            boolean supply = tag == SHARED_SUPPLY || tag == SUPPLY || tag == DIRECT_SUPPLY || tag == REVERSE_SUPPLY;
            boolean routes = tag == DIRECT_TOP_UP || tag == REVERSE_TOP_UP
                || tag == TWO_ROUTES
                || tag == DIRECT_GOALS
                || tag == REVERSE_GOALS
                || tag == DIRECT_SUPPLY
                || tag == REVERSE_SUPPLY;
            boolean section = topUp || one || tag == SECTION || tag == SUPPLY || tag == PAIR_GOALS || routes || shared;
            if (section) buf.readByte();
            int active = sole ? buf.readUnsignedByte() : -1;
            if (active > 1) return null;
            int single = tag == SINGLE_TOP_UP ? active : one ? buf.readUnsignedByte() : -1;
            if (single > 1) return null;
            boolean saved = (topUp || supply) && !recalled;
            StageWork processing = saved ? StageWork.read(buf) : null;
            if (saved && processing == null) return null;
            FabricationPlan plan = readRows(buf, pos, section, single);
            if (plan == null || plan.shared() != shared) return null;
            if (plan.shared() && (!ItemStack.areItemStacksEqual(plan.remaining(0, false), plan.remaining(1, false))
                || !totals && plan.oneAtATime())) return null;
            if (tag == SHARED_TARGETS && !plan.suggest(buf.readUnsignedByte(), buf.readUnsignedByte())) return null;
            if (tag == SINGLE_CHOICE || tag == SINGLE_CHOICE_GOAL) {
                FabricationPlan other = readRows(buf, pos, true, single);
                if (other == null || other.slot(single) <= plan.slot(single)
                    || other.lanes[single].selector != plan.lanes[single].selector) return null;
                plan.alternate = other;
            } else if (routes) {
                FabricationPlan other = readRows(buf, pos, true, -1);
                if (other == null || other.slot(0) != plan.slot(1)
                    || other.slot(1) != plan.slot(0)
                    || !ItemStack.areItemStacksEqual(other.remaining(0, false), plan.remaining(1, false))
                    || !ItemStack.areItemStacksEqual(other.remaining(1, false), plan.remaining(0, false))) return null;
                plan.alternate = other;
            }
            if (totals) {
                plan.stock = SupplyPlan.readStock(buf, plan);
                if (plan.stock == null) return null;
                if (repeat) {
                    int bend = buf.readUnsignedByte(), wire = buf.readUnsignedByte();
                    if (bend < 1 || bend > 64 || wire < 1 || wire > 64) return null;
                    plan.previousTotals = new int[] { bend, wire };
                    if (refill) {
                        plan.refill = MaterialList.readRefill(plan, buf);
                        if (plan.refill == null) return null;
                    }
                }
            }
            if (mixed) {
                MaterialList list = MaterialList.read(buf, dimension);
                if (list == null || !list.oneFeedLeft()
                    || !list.inlet.equals(pos)
                    || plan.stock != null && !plan.stock.destination.equals(list.stock.destination)) return null;
                int i = list.staged(0) > 0 ? 0 : 1;
                ItemStack actual = plan.remaining(i, false);
                if (actual.stackSize != list.staged(i) || !actual.isItemEqual(list.recipes[i].feed)) return null;
                plan.refill = list;
            }
            if (singleGoal) {
                int slot = buf.readUnsignedByte();
                FabricationPlan route = plan.slot(single) == slot ? plan : plan.alternate;
                if (route == null || route.slot(single) != slot || !route.suggestSingle(buf.readUnsignedByte()))
                    return null;
            } else if (topUp || supply) {
                FabricationPlan route = tag == REVERSE_SUPPLY || tag == REVERSE_TOP_UP ? plan.alternate : plan;
                if (recalled) route.recalled = true;
                if (!SupplyPlan.read(buf, route, topUp, active, processing)) return null;
                if (shortage) {
                    plan.refill = MaterialList.readShortage(route, buf);
                    if (plan.refill == null) return null;
                }
                if (recalled && !route.readRegular(buf)) return null;
            } else if (tag == PAIR_GOALS || tag == DIRECT_GOALS || tag == REVERSE_GOALS) {
                FabricationPlan route = tag == REVERSE_GOALS ? plan.alternate : plan;
                if (!route.suggestPair(buf.readUnsignedByte(), buf.readUnsignedByte())) return null;
            }
            return buf.isReadable() ? null : plan;
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            return null;
        }
    }

    // At most one ordinary shared page for the same physical stack. No nested quotes.
    private boolean readRegular(PacketBuffer buf) {
        int kind = buf.readUnsignedByte();
        if (kind == 0) return true;
        if (kind > 2) return false;
        regular = readRows(buf, pos, true, -1);
        if (regular == null || !regular.shared() || regular.slot(single) != slot(single)) return false;
        for (int i = 0; i < 2; i++) {
            if (!ItemStack.areItemStacksEqual(remaining(single, false), regular.remaining(i, false))) return false;
        }
        if (!lanes[single].withCycles(1)
            .same(regular.lanes[single].withCycles(1))) return false;
        if (kind == 1) return !regular.oneAtATime();
        regular.stock = SupplyPlan.readStock(buf, regular);
        return regular.stock != null && regular.stock.destination.equals(supply.destination);
    }

    static FabricationPlan readRows(PacketBuffer buf, Pos pos, boolean section, int single) {
        FabricationPlan plan = new FabricationPlan(pos, single);
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            int selector = buf.readUnsignedByte(), rate = buf.readInt(), ticks = buf.readInt();
            int cycles = section ? buf.readUnsignedByte() : 0;
            ItemStack feed = PatternPage.readStack(buf), forecast = PatternPage.readStack(buf);
            if (selector < 1 || selector > 24
                || (feed == null) != (forecast == null)
                || (feed == null ? rate != 0 || ticks != 0 : rate < 1 || rate > 512 || ticks < 1)) return null;
            if (section && (feed == null || !wholeCycles(feed.stackSize, forecast.stackSize, cycles))) return null;
            plan.lanes[i] = new Lane(
                selector,
                feed,
                forecast,
                rate,
                ticks,
                PatternPage.readStack(buf),
                PatternPage.readStack(buf),
                cycles);
        }
        if (section) {
            for (int i = 0; i < 2; i++) {
                if (!plan.includes(i)) continue;
                Lane lane = plan.lanes[i];
                int index = buf.readUnsignedByte(), count = buf.readUnsignedByte();
                if (lane.feed == null || lane.stored != null
                    || lane.finished != null
                    || index >= 27
                    || count < lane.feed.stackSize
                    || count > Math.min(64, lane.feed.getMaxStackSize())) return null;
                plan.source(i, index, count);
            }
        }
        return plan.inputs() + plan.returns() == 0 ? null : plan;
    }
}
