package com.gtie.forge;

/** Isolated machine, no replenishment or extraction. Limits count new products, never the output slot stock. */
final class MachineRunway {

    final int time, energy, feed, space;

    MachineRunway(int time, int energy, int feed, int space) {
        this.time = time;
        this.energy = energy;
        this.feed = feed;
        this.space = space;
    }

    int units() {
        return Math.min(Math.min(time, energy), Math.min(feed, space));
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
        int timed = remaining > 1200 ? 0 : 1 + (int) ((1200 - remaining) / ticks);
        long available = stored - remaining * eut;
        long cost = (long) ticks * eut;
        int paid = available < 0 ? 0 : 1;
        if (available >= Math.max(start, cost)) paid += 1 + (int) ((available - Math.max(start, cost)) / cost);
        return new MachineRunway(timed * output, paid * output, (1 + batches) * output, room / output * output);
    }
}
