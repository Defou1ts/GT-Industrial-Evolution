package com.gtie.forge;

/** Quantities for one exact sample. Unknown is distinct from no stock, no job or no pattern. */
final class StockPlan {

    static final long UNKNOWN = -1;
    // Multiple valid yields. Only AE can choose the pattern and determine the actual lot.
    static final long VARIABLE = -2;
    final long held, incoming, batch;

    StockPlan(long held, long incoming, long batch) {
        this.held = held;
        this.incoming = incoming;
        this.batch = batch;
    }

    long shortage(int goal) {
        return shortageAfter(goal, 0);
    }

    long shortageAfter(int goal, long debit) {
        if (debit < 0 || held < debit || incoming < 0) return UNKNOWN;
        // Only stored items can pay for this review. Count inbound coverage once, after the debit.
        return Math.max(0, Math.max(0, goal - (held - debit)) - incoming);
    }

    long request(int goal) {
        return batch == VARIABLE ? shortage(goal) : rounded(goal);
    }

    static long production(long total, long perRun, long runs) {
        if (total < 0 || perRun <= 0 || runs <= 0 || runs > (StockTargets.MAX_GOAL - total) / perRun) return UNKNOWN;
        return total + perRun * runs;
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
