package com.gtie.forge;

/** Quantities for one exact sample. Unknown is distinct from no stock, no job or no pattern. */
final class StockPlan {

    static final long UNKNOWN = -1;
    final long held, incoming, batch;

    StockPlan(long held, long incoming, long batch) {
        this.held = held;
        this.incoming = incoming;
        this.batch = batch;
    }

    long shortage(int goal) {
        if (held < 0 || incoming < 0) return UNKNOWN;
        return Math.max(0, Math.max(0, goal - held) - incoming);
    }

    long rounded(int goal) {
        long gap = shortage(goal);
        if (gap < 0 || batch <= 0) return UNKNOWN;
        return gap == 0 ? 0 : (1 + (gap - 1) / batch) * batch;
    }

    static long add(long pending, long units) {
        if (pending < 0 || units < 0 || Long.MAX_VALUE - pending < units) return UNKNOWN;
        return pending + units;
    }
}
