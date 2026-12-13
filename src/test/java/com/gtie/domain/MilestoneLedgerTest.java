package com.gtie.domain;

import java.util.Arrays;
import java.util.HashSet;
import java.util.UUID;

public final class MilestoneLedgerTest {

    private static int checks;

    private static void check(boolean ok) {
        checks++;
        if (!ok) throw new AssertionError("check " + checks);
    }

    private static void reject(Class<? extends RuntimeException> type, Runnable f) {
        checks++;
        try {
            f.run();
        } catch (RuntimeException e) {
            if (type.isInstance(e)) return;
            throw e;
        }
        throw new AssertionError("Expected " + type);
    }

    public static void main(String[] args) {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID(), op = UUID.randomUUID();
        MilestoneLedger m = new MilestoneLedger(
            owner,
            new HashSet<>(Arrays.asList("sensors_connected", "production_order_completed")));
        check(m.observedCount(owner, "sensors_connected") == 0);
        m.observe(owner, "sensors_connected", 1);
        m.observe(owner, "sensors_connected", 1);
        check(m.observedCount(owner, "sensors_connected") == 1);
        m.observe(owner, "sensors_connected", 8);
        m.observe(owner, "sensors_connected", 2);
        check(m.observedCount(owner, "sensors_connected") == 8);
        check(m.recordCompletion(owner, "production_order_completed", op));
        check(!m.recordCompletion(owner, "production_order_completed", op));
        check(m.completedCount(owner, "production_order_completed") == 1);
        check(m.recordCompletion(owner, "production_order_completed", UUID.randomUUID()));
        check(m.completedCount(owner, "production_order_completed") == 2);
        reject(SecurityException.class, () -> m.observe(other, "sensors_connected", 99));
        reject(SecurityException.class, () -> m.recordCompletion(other, "production_order_completed", op));
        reject(IllegalArgumentException.class, () -> m.observe(owner, "unknown", 1));
        reject(IllegalArgumentException.class, () -> m.observe(owner, "sensors_connected", -1));
        check(m.completedCount(owner, "sensors_connected") == 0);
        System.out.println("PASS: " + checks + " milestone assertions");
    }
}
