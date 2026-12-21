package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Demand at the next inlet. Counts are in upstream machine order, never physical slot order. */
final class SupplyPlan {

    final Pos destination;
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
        if (transfer > 64 || order(route) == null) return false;
        route.supply = this;
        return true;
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

    static boolean read(PacketBuffer buf, FabricationPlan route, boolean one, int active) {
        ItemStack covered = active >= 0 ? PatternPage.readStack(buf) : null;
        Pos start = route.pos;
        int x = buf.readInt(), z = buf.readInt();
        if ((x >> 4) != (start.x >> 4) || (z >> 4) != (start.z >> 4)) return false;
        int distance = Math.abs(start.x - x) + Math.abs(start.z - z);
        if (distance != 1 && distance != 3) return false;
        SupplyPlan result = new SupplyPlan(new Pos(start.dimension, x, start.y, z), active, covered);
        for (int i = 0; i < 2; i++) {
            result.required[i] = buf.readUnsignedByte();
            result.buffered[i] = one ? buf.readUnsignedShort() : buf.readUnsignedByte();
            result.held[i] = buf.readUnsignedByte();
        }
        return result.oneMachine() == one && result.offer(route);
    }
}
