package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Demand at the next inlet. Counts are in upstream machine order, never physical slot order. */
final class SupplyPlan {

    final Pos destination;
    final int[] required = new int[2], buffered = new int[2], held = new int[2];

    SupplyPlan(Pos destination) {
        this.destination = destination;
    }

    int missing(int i) {
        return required[i] - buffered[i] - held[i];
    }

    boolean same(SupplyPlan other) {
        return other != null && destination.equals(other.destination)
            && Arrays.equals(required, other.required)
            && Arrays.equals(buffered, other.buffered)
            && Arrays.equals(held, other.held);
    }

    // Only a complete, usable two-machine proposal replaces the ordinary editor.
    boolean offer(FabricationPlan route) {
        if (route == null || route.single >= 0 || !route.section() || route.shared()) return false;
        ItemStack a = route.lanes[0].forecast, b = route.lanes[1].forecast;
        if (a.isItemEqual(b)) return false;
        for (int i = 0; i < 2; i++) {
            if (required[i] > Math.min(64, route.lanes[i].forecast.getMaxStackSize()) || missing(i) <= 0) return false;
        }
        if (required[0] - held[0] + required[1] - held[1] > 64 || !route.suggestPair(missing(0), missing(1)))
            return false;
        route.supply = this;
        return true;
    }

    void write(PacketBuffer buf) {
        buf.writeInt(destination.x)
            .writeInt(destination.z);
        for (int i = 0; i < 2; i++) buf.writeByte(required[i])
            .writeByte(buffered[i])
            .writeByte(held[i]);
    }

    static boolean read(PacketBuffer buf, FabricationPlan route) {
        Pos start = route.pos;
        int x = buf.readInt(), z = buf.readInt();
        if ((x >> 4) != (start.x >> 4) || (z >> 4) != (start.z >> 4)) return false;
        int distance = Math.abs(start.x - x) + Math.abs(start.z - z);
        if (distance != 1 && distance != 3) return false;
        SupplyPlan result = new SupplyPlan(new Pos(start.dimension, x, start.y, z));
        for (int i = 0; i < 2; i++) {
            result.required[i] = buf.readUnsignedByte();
            result.buffered[i] = buf.readUnsignedByte();
            result.held[i] = buf.readUnsignedByte();
        }
        return result.offer(route);
    }
}
