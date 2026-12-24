package com.gtie.domain;

/** Read-only MK I balance after the most recent server tick, including any subsequent input. */
public final class ControllerPower {

    public static final long CAPACITY = 8192L, COST = 16L;

    public enum Status {
        UNAVAILABLE,
        DISABLED,
        LOW_POWER,
        READY,
        RUNNING
    }

    public static final ControllerPower UNAVAILABLE = new ControllerPower(Status.UNAVAILABLE, -1);
    public final Status status;
    public final long stored;
    public final int receivedEU, spentEU;
    public static final int WINDOW = 20;
    static final int MAX_INPUT = 128;

    private ControllerPower(Status status, long stored) {
        this(status, stored, -1, -1);
    }

    private ControllerPower(Status status, long stored, int received, int spent) {
        this.status = status;
        this.stored = stored;
        receivedEU = received;
        spentEU = spent;
    }

    public boolean hasFlow() {
        return receivedEU >= 0;
    }

    ControllerPower withFlow(int received, int paidTicks) {
        if (status == Status.UNAVAILABLE || status == Status.DISABLED
            || paidTicks < 0
            || paidTicks > WINDOW
            || (status == Status.RUNNING ? paidTicks == 0 : paidTicks == WINDOW)
            || received < 0
            || received > WINDOW * MAX_INPUT
            || received > stored + paidTicks * COST) return null;
        return new ControllerPower(status, stored, received, (int) (paidTicks * COST));
    }

    /** A controller has no other sinks. Compare consecutive balances after the verified 16 EU debit. */
    public static final class Meter {

        private final long[] balances = new long[WINDOW];
        private long lastTick, previous;
        private int count, next, payments, received;

        public void reset() {
            count = next = payments = 0;
        }

        public void record(long tick, long before, long after) {
            if (before < 0 || before > CAPACITY || after != (before >= COST ? before - COST : before)) {
                reset();
                return;
            }
            // The first balance is a baseline. Never count loaded charge, gaps or external edits as input.
            if (count > 0 && (tick != lastTick + 1 || before < previous || before - previous > MAX_INPUT)) reset();
            payments = ((payments << 1) | (before > after ? 1 : 0)) & ((1 << WINDOW) - 1);
            if (count == WINDOW) received = (int) (after - balances[next] + Integer.bitCount(payments) * COST);
            else {
                count++;
                received = -1;
            }
            balances[next] = after;
            next = (next + 1) % WINDOW;
            previous = after;
            lastTick = tick;
        }

        /** Only the verified debit of this exact server tick. A missing observation is not a power cut. */
        public long debitAt(long tick) {
            if (count == 0 || tick != lastTick) return -1;
            return (payments & 1) * COST;
        }

        /** The terminal may run before the tile or after the next packet has arrived. */
        public ControllerPower attach(ControllerPower power, long tick) {
            if (count < WINDOW || received < 0
                || (tick != lastTick && tick != lastTick + 1)
                || power.stored < previous
                || power.stored - previous > MAX_INPUT) return power;
            ControllerPower measured = power.withFlow(received, Integer.bitCount(payments));
            return measured == null ? power : measured;
        }
    }

    /** Whole debits in the last complete measurement window. Unknown is distinct from a stopped controller. */
    public int paidTicks() {
        return hasFlow() ? (int) (spentEU / COST) : -1;
    }

    /** A running controller may have paid its last tick already. Disabled controllers have no pending debit. */
    public long nextShortfall() {
        return status == Status.UNAVAILABLE || status == Status.DISABLED ? -1 : Math.max(0, COST - stored);
    }

    /** Future full debits without further input. The current paid tick has already been deducted. */
    public long reserveTicks() {
        return status == Status.UNAVAILABLE ? -1 : stored / COST;
    }

    /** Space still needed for one complete packet. Zero does not imply that the input is enabled. */
    public long spaceNeeded(long packetEU) {
        if (status == Status.UNAVAILABLE || packetEU <= 0) return -1;
        return Math.max(0, packetEU - (CAPACITY - stored));
    }

    public static ControllerPower disabled(long stored) {
        return read(false, false, stored);
    }

    static ControllerPower read(boolean enabled, boolean paid, long stored) {
        if (stored < 0 || stored > CAPACITY) return UNAVAILABLE;
        if (!enabled) return new ControllerPower(Status.DISABLED, stored);
        // The last paid tick can leave zero EU. Conversely a new packet alone hasn't paid for a tick.
        if (paid) return new ControllerPower(Status.RUNNING, stored);
        return new ControllerPower(stored < COST ? Status.LOW_POWER : Status.READY, stored);
    }
}
