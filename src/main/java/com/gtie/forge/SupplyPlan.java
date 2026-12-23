package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Demand at the next inlet. Counts are in upstream machine order, never physical slot order. */
final class SupplyPlan {

    final Pos destination;
    // Only a validated receiving preset has a second production stage. Stock targets never do.
    StageWork processing;
    final int[] required = new int[2], buffered = new int[2], held = new int[2];

    // With one raw stack the idle recipe may be absent or make a different product.
    // In that case its material comes exclusively from the receiving preset.
    final int active;
    final ItemStack covered;

    SupplyPlan(Pos destination) {
        this(destination, -1, null);
    }

    SupplyPlan(Pos destination, int active, ItemStack covered) {
        this.active = active;
        this.covered = ItemStack.copyItemStack(covered);
        this.destination = destination;
    }

    ItemStack product(FabricationPlan route, int i) {
        return active >= 0 && i != active ? covered : route.lanes[i].forecast;
    }

    int missing(int i) {
        return Math.max(0, required[i] - buffered[i] - held[i]);
    }

    boolean oneMachine() {
        return (missing(0) == 0) != (missing(1) == 0);
    }

    boolean same(SupplyPlan other) {
        return other != null && destination.equals(other.destination)
            && active == other.active
            && ItemStack.areItemStacksEqual(covered, other.covered)
            && Arrays.equals(required, other.required)
            && Arrays.equals(buffered, other.buffered)
            && Arrays.equals(held, other.held);
    }

    // A covered lane is excluded from the actual load, including its input slot and machine.
    FabricationPlan order(FabricationPlan route) {
        if (!oneMachine())
            return route.select(route.lanes[0].cyclesFor(missing(0)), route.lanes[1].cyclesFor(missing(1)));
        int i = missing(0) > 0 ? 0 : 1;
        FabricationPlan.Lane lane = route.lanes[i];
        FabricationPlan order = new FabricationPlan(route.pos, i);
        order.lanes[i] = lane.withCycles(lane.cyclesFor(missing(i)));
        if (order.lanes[i] == null) return null;
        order.source(i, route.slot(i), route.remaining(i, false).stackSize);
        return order;
    }

    boolean offer(FabricationPlan route) {
        if (route == null || !route.section()) return false;
        if (active >= 0) {
            if (active > 1 || !oneMachine()
                || missing(active) == 0
                || !BendingRecipe.plain(covered)
                || covered.stackSize != required[1 - active]
                || route.single != active && !route.shared()
                || route.shared() && route.lanes[0].forecast.isItemEqual(route.lanes[1].forecast)) return false;
        } else if (route.shared()) {
            // Both shortages must fit the same physical stack. order() checks their combined debit.
            if (missing(0) == 0 || missing(1) == 0
                || !ItemStack.areItemStacksEqual(route.remaining(0, false), route.remaining(1, false))) return false;
        } else if (route.single >= 0 || route.lanes[0].feed.isItemEqual(route.lanes[1].feed)) return false;
        if (product(route, 0).isItemEqual(product(route, 1))) return false;
        int transfer = 0;
        for (int i = 0; i < 2; i++) {
            int limit = Math.min(64, product(route, i).getMaxStackSize());
            if (required[i] < 1 || required[i] > limit || held[i] > limit || buffered[i] > BufferOffer.SLOTS * limit)
                return false;
            transfer += Math.max(0, required[i] - held[i]);
        }
        // Recalled stock totals load A only. There is no combined transfer into C.
        if (!route.recalled && transfer > 64) return false;
        if (order(route) == null && !shortOfInputs(route)) return false;
        route.supply = this;
        return true;
    }

    // Price the full deficit, even when it exceeds the current lane. Keep this estimate separate from the actual load.
    static int requiredFeed(int missing, int inputPerCycle, int outputPerCycle) {
        return missing == 0 ? 0 : (1 + (missing - 1) / outputPerCycle) * inputPerCycle;
    }

    int requiredFeed(FabricationPlan route, int i) {
        FabricationPlan.Lane lane = route.lanes[i];
        return requiredFeed(missing(i), lane.feed.stackSize / lane.cycles, lane.forecast.stackSize / lane.cycles);
    }

    private int receiverCycles(int i) {
        return (i == 0) != processing.reversed ? processing.bends : processing.draws;
    }

    private int possible(int i, int production) {
        return (held[i] + buffered[i] + production) * receiverCycles(i) / required[i];
    }

    // Admit only an actual raw material shortage. A blocked output alone is not a missing ingredient.
    private boolean shortOfInputs(FabricationPlan route) {
        if (processing == null || active >= 0 || route.single >= 0 || route.shared()) return false;
        boolean shortInput = false;
        for (int i = 0; i < 2; i++) {
            if (required[i] % receiverCycles(i) != 0) return false;
            if (requiredFeed(route, i) > route.remaining(i, false).stackSize) shortInput = true;
        }
        return shortInput;
    }

    // Too little for even one receiving cycle still merits a refill, but not a partial load.
    boolean hasPair(FabricationPlan route) {
        return possible(0, route.lanes[0].forecast.stackSize) > 0 && possible(1, route.lanes[1].forecast.stackSize) > 0;
    }

    // Work backwards from complete receiver cycles. Recount both physical stocks before rounding the producer.
    FabricationPlan portion(FabricationPlan route, int bend, int draw) {
        if (processing == null || active >= 0 || route.single >= 0 || route.shared() || route.supply != this)
            return null;
        StageWork next = processing.portion(bend, draw);
        if (next == null) return null;
        SupplyPlan part = new SupplyPlan(destination);
        part.processing = next;
        for (int i = 0; i < 2; i++) {
            boolean press = (i == 0) != processing.reversed;
            int cycles = receiverCycles(i);
            if (required[i] % cycles != 0) return null;
            part.required[i] = required[i] / cycles * (press ? bend : draw);
            part.buffered[i] = buffered[i];
            part.held[i] = held[i];
        }
        if (part.missing(0) == 0 && part.missing(1) == 0) return null;
        FabricationPlan load = part.order(route);
        if (load != null) load.supply = part;
        return load;
    }

    FabricationPlan fit(FabricationPlan route, BatchPower.Sample local, BatchPower.Sample receiver) {
        if (local == null || receiver == null || processing == null || route.single >= 0 || route.shared()) return null;
        int bend = receiver.press.fundedCycles(processing.bends, processing.perCycle(0));
        int draw = receiver.mill.fundedCycles(processing.draws, processing.perCycle(1));
        for (int i = 0; i < 2; i++) {
            boolean press = (i == 0) != processing.reversed;
            BatchPower.Charge charge = i == 0 ? local.press : local.mill;
            int limit = possible(i, charge.fundedItems(route.lanes[i]));
            if (press) bend = Math.min(bend, limit);
            else draw = Math.min(draw, limit);
        }
        return portion(route, bend, draw);
    }

    // Only the receiving demand repeats. Credit both real inventories once, then round the joint deficit.
    int batches = 1;

    SupplyPlan repeated(int count) {
        if (processing == null || active >= 0 || batches != 1 || count < 2 || count > 64) return null;
        SupplyPlan result = new SupplyPlan(destination);
        result.batches = count;
        for (int i = 0; i < 2; i++) {
            int total = required[i] * count;
            if (total < 1 || total > 64) return null;
            result.required[i] = total;
            result.held[i] = held[i];
            result.buffered[i] = buffered[i];
        }
        return result;
    }

    FabricationPlan production(FabricationPlan route, int count) {
        if (route.supply != this || route.single >= 0 || route.recalled) return null;
        SupplyPlan demand = repeated(count);
        if (demand == null) return null;
        FabricationPlan load = demand.order(route);
        if (load != null) load.supply = demand;
        return load;
    }

    // Totals describe stock across both locations. There is no transfer in this transaction.
    FabricationPlan topUp(FabricationPlan route, int bend, int wire) {
        if (bend < 1 || bend > 64 || wire < 1 || wire > 64) return null;
        SupplyPlan target = new SupplyPlan(destination);
        target.required[0] = bend;
        target.required[1] = wire;
        for (int i = 0; i < 2; i++) {
            target.held[i] = held[i];
            target.buffered[i] = buffered[i];
        }
        if (target.missing(0) == 0 && target.missing(1) == 0) return null;
        FabricationPlan load = target.order(route);
        if (load != null) load.stock = target;
        return load;
    }

    void writeStock(PacketBuffer buf) {
        buf.writeInt(destination.x)
            .writeInt(destination.z);
        for (int i = 0; i < 2; i++) buf.writeShort(buffered[i])
            .writeByte(held[i]);
    }

    static SupplyPlan readStock(PacketBuffer buf, FabricationPlan route) {
        return route.distinctProducts() ? readStock(buf, route.pos, route.lanes[0].forecast, route.lanes[1].forecast)
            : null;
    }

    static SupplyPlan readStock(PacketBuffer buf, Pos inlet, ItemStack bend, ItemStack wire) {
        Pos dest = destination(buf, inlet);
        if (dest == null || bend.isItemEqual(wire)) return null;
        SupplyPlan result = new SupplyPlan(dest);
        for (int i = 0; i < 2; i++) {
            int limit = Math.min(64, (i == 0 ? bend : wire).getMaxStackSize());
            result.buffered[i] = buf.readUnsignedShort();
            result.held[i] = buf.readUnsignedByte();
            if (result.buffered[i] > BufferOffer.SLOTS * limit || result.held[i] > limit) return null;
        }
        return result;
    }

    void write(PacketBuffer buf) {
        if (active >= 0) PatternPage.writeStack(buf, covered);
        buf.writeInt(destination.x)
            .writeInt(destination.z);
        for (int i = 0; i < 2; i++) {
            buf.writeByte(required[i]);
            // A covered ingredient can occupy all 27 slots. Keep two-shortage packets byte-compatible.
            if (oneMachine()) buf.writeShort(buffered[i]);
            else buf.writeByte(buffered[i]);
            buf.writeByte(held[i]);
        }
    }

    private static Pos destination(PacketBuffer buf, Pos start) {
        int x = buf.readInt(), z = buf.readInt();
        if ((x >> 4) != (start.x >> 4) || (z >> 4) != (start.z >> 4)) return null;
        int distance = Math.abs(start.x - x) + Math.abs(start.z - z);
        return distance == 1 || distance == 3 ? new Pos(start.dimension, x, start.y, z) : null;
    }

    static boolean read(PacketBuffer buf, FabricationPlan route, boolean one, int active, StageWork processing) {
        ItemStack covered = active >= 0 ? PatternPage.readStack(buf) : null;
        Pos dest = destination(buf, route.pos);
        if (dest == null) return false;
        SupplyPlan result = new SupplyPlan(dest, active, covered);
        for (int i = 0; i < 2; i++) {
            result.required[i] = buf.readUnsignedByte();
            result.buffered[i] = one ? buf.readUnsignedShort() : buf.readUnsignedByte();
            result.held[i] = buf.readUnsignedByte();
        }
        result.processing = processing;
        return result.oneMachine() == one && result.offer(route);
    }
}
