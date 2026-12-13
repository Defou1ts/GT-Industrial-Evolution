package com.gtie.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

import com.gtie.domain.IndustrialNetwork.TelemetryPort;

/** One server-thread queue across dimensions. Unserved networks keep their place on resubmission. */
public final class TelemetryScheduler {

    public static final int GLOBAL_BUDGET = 64;

    private static final class Request {

        long tick;
        TelemetryPort port;
    }

    private final Map<IndustrialNetwork, Request> queue = new LinkedHashMap<>();
    private boolean accepting;
    private long tick;

    public long tick() {
        return tick;
    }

    public void beginTick() {
        if (accepting) return;
        tick++;
        accepting = true;
    }

    public void submit(IndustrialNetwork network, TelemetryPort port) {
        if (!accepting || network.sensorCount() == 0 || !network.controllerLoaded()) return;
        Request request = queue.computeIfAbsent(network, ignored -> new Request());
        request.port = Objects.requireNonNull(port);
        request.tick = tick;
    }

    public void cancel(IndustrialNetwork network) {
        queue.remove(network);
    }

    public int finishTick() {
        if (!accepting) return 0;
        accepting = false;
        int remaining = GLOBAL_BUDGET, reads = 0;
        while (remaining > 0 && !queue.isEmpty()) {
            IndustrialNetwork network = queue.keySet()
                .iterator()
                .next();
            Request request = queue.remove(network);
            // Bound expired and empty entries too. A missed server tick never authorizes a later read.
            if (request.tick != tick || network.sensorCount() == 0) {
                remaining--;
                continue;
            }
            int allowance = Math.min(remaining, Math.min(network.sensorCount(), IndustrialNetwork.READS_PER_TICK));
            remaining -= allowance;
            reads += network.poll(tick, allowance, request.port);
        }
        return reads;
    }

    public void clear() {
        accepting = false;
        queue.clear();
    }
}
