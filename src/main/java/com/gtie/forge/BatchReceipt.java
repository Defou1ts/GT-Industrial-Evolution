package com.gtie.forge;

import java.util.Arrays;

/** Session-only quantities. Earlier buffer contents and the receiving chest never belong to this pickup. */
final class BatchReceipt {

    private final int[] held, expected = new int[2], made = new int[2];
    final boolean complete;

    private BatchReceipt(SupplyPlan stock, int bendOutput, int wireOutput, BatchReceipt previous) {
        held = stock.held.clone();
        boolean covered = true;
        for (int i = 0; i < 2; i++) {
            int output = i == 0 ? bendOutput : wireOutput;
            made[i] = output + (previous == null ? 0 : previous.made[i]);
            expected[i] = stock.buffered[i] + output;
            if (expected[i] + held[i] < stock.required[i]) covered = false;
        }
        complete = covered;
    }

    // Call only for the same two recipes, section, recipient and targets.
    static BatchReceipt record(SupplyPlan stock, int bendOutput, int wireOutput, BatchReceipt previous) {
        if (previous != null && (previous.complete || !previous.arrived(stock))) previous = null;
        // A single machine may finish a split pair, never start a two-product receipt.
        if (bendOutput < 0 || wireOutput < 0 || bendOutput + wireOutput == 0) return null;
        if (bendOutput == 0 || wireOutput == 0) {
            if (previous == null || !stock.oneMachine() || (bendOutput == 0) != (stock.missing(0) == 0)) return null;
        }
        return new BatchReceipt(stock, bendOutput, wireOutput, previous);
    }

    private boolean arrived(SupplyPlan stock) {
        return Arrays.equals(stock.buffered, expected) && Arrays.equals(stock.held, held);
    }

    int[] pickup(SupplyPlan stock) {
        return complete && arrived(stock) ? made.clone() : null;
    }
}
