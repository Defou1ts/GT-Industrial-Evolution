package com.gtie.domain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Predicate;

import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.TelemetryPort;

/**
 * Independent server-thread budgets for recovery and telemetry across dimensions. Unserved networks keep their place on
 * resubmission.
 */
public final class TelemetryScheduler {

    public static final int GLOBAL_BUDGET = 64;

    public static final int GLOBAL_REJOIN_BUDGET = 64;

    private static final class Request<T> {

        long tick;
        T port;
    }

    private final Map<IndustrialNetwork, Request<TelemetryPort>> queue = new LinkedHashMap<>();
    private final Map<IndustrialNetwork, Request<Predicate<Node>>> recovery = new LinkedHashMap<>();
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
        submit(queue, network, port);
    }

    public void submitRejoin(IndustrialNetwork network, Predicate<Node> verify) {
        if (accepting && network.rejoinBudget(tick) > 0) submit(recovery, network, verify);
    }

    private <T> void submit(Map<IndustrialNetwork, Request<T>> requests, IndustrialNetwork network, T port) {
        Request<T> request = requests.computeIfAbsent(network, ignored -> new Request<>());
        request.port = Objects.requireNonNull(port);
        request.tick = tick;
    }

    public void cancel(IndustrialNetwork network) {
        queue.remove(network);
        recovery.remove(network);
    }

    private void recover() {
        int remaining = GLOBAL_REJOIN_BUDGET;
        while (remaining > 0 && !recovery.isEmpty()) {
            IndustrialNetwork network = recovery.keySet()
                .iterator()
                .next();
            Request<Predicate<Node>> request = recovery.remove(network);
            int allowance = request.tick == tick ? Math.min(remaining, network.rejoinBudget(tick)) : 0;
            remaining -= Math.max(1, allowance);
            if (allowance > 0) network.rejoin(tick, allowance, request.port);
        }
    }

    public int finishTick() {
        if (!accepting) return 0;
        accepting = false;
        recover();
        int remaining = GLOBAL_BUDGET, reads = 0;
        while (remaining > 0 && !queue.isEmpty()) {
            IndustrialNetwork network = queue.keySet()
                .iterator()
                .next();
            Request<TelemetryPort> request = queue.remove(network);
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
        recovery.clear();
    }
}
