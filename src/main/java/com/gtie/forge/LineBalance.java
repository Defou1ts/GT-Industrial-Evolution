package com.gtie.forge;

/** Raw EU over one common interval. The battery boundary ends at the buffer's output terminals. */
final class LineBalance {

    static final int TICKS = 20;
    static final int MV = 128;
    // GT5 BaseMetaTileEntity.handleEUOutput debits V + 2^(tier-1) per accepted MV amp.
    private static final int DEBIT = MV + 2;

    long generation, consumption, battery, loss, reserve;
    private int elapsed;

    long deficit() {
        return Math.max(0, consumption + loss - generation);
    }

    boolean complete() {
        return elapsed == TICKS;
    }

    static final class Tick {

        private long generated, used, supplied, sent, received, released;

        boolean generator(long out, long change) {
            if (!packet(out) || change < -out || change > Integer.MAX_VALUE) return false;
            generated += out + change;
            sent += out;
            released -= change;
            return true;
        }

        boolean buffer(long out) {
            if (!packet(out)) return false;
            supplied += out;
            sent += out;
            return true;
        }

        boolean load(long in, long change, long paid) {
            if (in < 0 || in > Integer.MAX_VALUE || paid < 0 || paid > Integer.MAX_VALUE || change != in - paid)
                return false;
            used += paid;
            received += in;
            released -= change;
            return true;
        }

        private static boolean packet(long eu) {
            return eu >= 0 && eu <= Integer.MAX_VALUE && eu % DEBIT == 0;
        }
    }

    boolean accept(Tick tick, long voltageLoss, long amps) {
        if (complete() || voltageLoss < 0
            || voltageLoss >= MV
            || amps < 1
            || tick.sent / DEBIT > amps
            || tick.sent / DEBIT * (MV - voltageLoss) != tick.received) return false;
        generation += tick.generated;
        consumption += tick.used;
        reserve += tick.released;
        battery += tick.supplied;
        loss += tick.sent - tick.received;
        elapsed++;
        return true;
    }
}
