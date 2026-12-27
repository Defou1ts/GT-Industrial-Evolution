package com.gtie.forge;

import net.minecraft.network.PacketBuffer;

/** Isolated machine, no replenishment or extraction. Limits count new products, never the output slot stock. */
final class MachineRunway {

    static final int HORIZON = 1200, BYTES = 12;
    final int time, energy, feed, space;
    final int ticks, progress, eut, stored, start, output;

    private MachineRunway(int time, int energy, int feed, int space, int ticks, int progress, int eut, int stored,
        int start, int output) {
        this.ticks = ticks;
        this.progress = progress;
        this.eut = eut;
        this.stored = stored;
        this.start = start;
        this.output = output;
        this.time = time;
        this.energy = energy;
        this.feed = feed;
        this.space = space;
    }

    int units() {
        return Math.min(Math.min(time, energy), Math.min(feed, space));
    }

    void write(PacketBuffer buf) {
        // Only the local recipe state, in whole output units. No slot data or machine identity.
        buf.writeInt(progress)
            .writeShort(stored)
            .writeShort(start)
            .writeShort(feed)
            .writeByte(space)
            .writeByte(output);
    }

    static MachineRunway read(PacketBuffer buf, int ticks, int eut, int n) {
        if (buf.readableBytes() < BYTES || n < 1 || n > 64) return null;
        int progress = buf.readInt(), stored = buf.readUnsignedShort(), start = buf.readUnsignedShort();
        int feed = buf.readUnsignedShort(), space = buf.readUnsignedByte();
        if (buf.readUnsignedByte() != n || feed < 2 * n || feed % n != 0 || space % n != 0) return null;
        return bound(ticks, progress, eut, stored, start, feed / n - 1, space, n);
    }

    static MachineRunway bound(int ticks, int progress, int eut, long stored, long start, int batches, int room,
        int output) {
        if (ticks < 1 || progress < 0
            || progress >= ticks
            || eut < 1
            || eut > 512
            || stored < 0
            || stored > 32768
            || start < 1
            || start > 4096
            || batches < 0
            || batches > 64
            || room < 0
            || room > 64
            || output < 1
            || output > 64) return null;
        // The in-flight input is already debited. Only later starts need the GT half-minimum charge check.
        long remaining = ticks - progress;
        int timed = remaining > HORIZON ? 0 : 1 + (int) ((HORIZON - remaining) / ticks);
        long available = stored - remaining * eut;
        long cost = (long) ticks * eut;
        int paid = available < 0 ? 0 : 1;
        if (available >= Math.max(start, cost)) paid += 1 + (int) ((available - Math.max(start, cost)) / cost);
        return new MachineRunway(
            timed * output,
            paid * output,
            (1 + batches) * output,
            room / output * output,
            ticks,
            progress,
            eut,
            (int) stored,
            (int) start,
            output);
    }
}
