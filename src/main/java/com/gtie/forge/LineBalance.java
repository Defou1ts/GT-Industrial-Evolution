package com.gtie.forge;

import com.gtie.domain.ControllerPower;

/** Raw EU over one common interval. The battery boundary ends at the buffer's output terminals. */
final class LineBalance {

    static final int TICKS = 20;
    static final int MV = 128;
    // GT5 BaseMetaTileEntity.handleEUOutput debits V + 2^(tier-1) per accepted MV amp.
    private static final int DEBIT = MV + 2;

    long generation, consumption, battery, loss, reserve;
    long supplyCableLoss, loadCableLoss;
    long nearInput, farInput;
    long controllerEU;
    int controllers, shortTicks;
    private int elapsed;

    long deficit() {
        return Math.max(0, consumption + controllerEU + loss - generation);
    }

    boolean complete() {
        return elapsed == TICKS;
    }

    static final class Tick {

        private long generated, used, supplied, sent, received, released;

        private long near;
        private long controllerEU;
        private int controllers;
        private boolean shortPower;

        /** Call once after reading all ports of the source segment, before reading the far segment. */
        void endSupplySegment() {
            near = received;
        }

        boolean controller(long in, long change, long debit) {
            if (debit != 0 && debit != ControllerPower.COST || in > MV || !account(in, change, debit)) return false;
            controllers++;
            controllerEU += debit;
            shortPower |= debit == 0;
            return true;
        }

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
            if (!account(in, change, paid)) return false;
            used += paid;
            return true;
        }

        private boolean account(long in, long change, long paid) {
            if (in < 0 || in > Integer.MAX_VALUE || paid < 0 || paid > Integer.MAX_VALUE || change != in - paid)
                return false;
            received += in;
            released -= change;
            return true;
        }

        private static boolean packet(long eu) {
            return eu >= 0 && eu <= Integer.MAX_VALUE && eu % DEBIT == 0;
        }
    }

    boolean accept(Tick tick, long voltageLoss, long amps) {
        return accept(tick, voltageLoss, amps, 0, amps);
    }

    boolean accept(Tick tick, long supplyLoss, long supplyAmps, long loadLoss, long loadAmps) {
        // A packet delivered beside the source never enters the second cable.
        long packets = tick.sent / DEBIT;
        if (complete() || elapsed > 0 && controllers != tick.controllers
            || supplyLoss < 0
            || supplyLoss >= MV
            || loadLoss < 0
            || loadLoss >= MV - supplyLoss
            || supplyAmps < 1
            || loadAmps < 1
            || packets > supplyAmps) return false;
        long firstVoltage = MV - supplyLoss;
        if (tick.near % firstVoltage != 0) return false;
        long crossing = packets - tick.near / firstVoltage;
        long far = tick.received - tick.near;
        if (crossing < 0 || crossing > loadAmps || crossing * (firstVoltage - loadLoss) != far) return false;
        nearInput += tick.near;
        farInput += far;
        supplyCableLoss += packets * supplyLoss;
        loadCableLoss += crossing * loadLoss;
        generation += tick.generated;
        consumption += tick.used;
        controllers = tick.controllers;
        controllerEU += tick.controllerEU;
        if (tick.shortPower) shortTicks++;
        reserve += tick.released;
        battery += tick.supplied;
        loss += tick.sent - tick.received;
        elapsed++;
        return true;
    }
}
