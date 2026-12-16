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

    private ControllerPower(Status status, long stored) {
        this.status = status;
        this.stored = stored;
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
