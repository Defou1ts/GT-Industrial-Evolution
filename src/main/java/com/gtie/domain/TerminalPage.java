package com.gtie.domain;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import com.gtie.domain.IndustrialNetwork.CableBreak;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalQuery.Filter;

/** Immutable, bounded view. Neither identities nor machine data outside the selected page leave the server. */
public final class TerminalPage {

    public static final int SIZE = 16;
    public final int index, total;
    public final List<Row> rows;

    /** Same dimension as the open terminal. No binding or quest identity travels with the hint. */
    public static final class Location {

        public final int x, y, z;

        public Location(Pos pos) {
            this(pos.x, pos.y, pos.z);
        }

        public Location(Row row) {
            this(row.x, row.y, row.z);
        }

        Location(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        public String coordinates() {
            return x + " " + y + " " + z;
        }
    }

    public static final class Row {

        public final int x, y, z, face;
        public final State state;
        public final long stored, capacity;
        public final boolean energyStall;
        public final int recipeCheckEU;
        public final long staleTicks;
        public final Location removedCable;
        // Only the server's selected rows carry evidence. Decoding a packet cannot reconstruct it.
        private final Node sensor;
        private final Snapshot sample;
        private final CableBreak cableBreak;

        Row(int x, int y, int z, int face, State state, long stored, long capacity) {
            this(x, y, z, face, state, stored, capacity, -1, null);
        }

        Row(int x, int y, int z, int face, State state, long stored, long capacity, long staleTicks,
            Location removedCable) {
            this(x, y, z, face, state, stored, capacity, staleTicks, removedCable, false, 0);
        }

        Row(int x, int y, int z, int face, State state, long stored, long capacity, long staleTicks,
            Location removedCable, boolean energyStall, int recipeCheckEU) {
            this(
                x,
                y,
                z,
                face,
                state,
                stored,
                capacity,
                staleTicks,
                removedCable,
                energyStall,
                recipeCheckEU,
                null,
                null,
                null);
        }

        private Row(int x, int y, int z, int face, State state, long stored, long capacity, long staleTicks,
            Location removedCable, boolean energyStall, int recipeCheckEU, Node sensor, Snapshot sample,
            CableBreak cableBreak) {
            this.energyStall = energyStall;
            this.recipeCheckEU = recipeCheckEU;
            this.staleTicks = staleTicks;
            this.removedCable = removedCable;
            this.cableBreak = cableBreak;
            this.sensor = sensor;
            this.sample = sample;
            this.x = x;
            this.y = y;
            this.z = z;
            this.face = face;
            this.state = state;
            this.stored = stored;
            this.capacity = capacity;
        }

        public boolean hasReading() {
            return state.hasReading();
        }

        private long distanceSquared(Pos terminal) {
            long dx = (long) x - terminal.x, dy = (long) y - terminal.y, dz = (long) z - terminal.z;
            return dx * dx + dy * dy + dz * dz;
        }

        // Both capacities are positive here. Compare the actual fractions, even for long-sized GT buffers.
        private int compareCharge(Row other) {
            if (capacity == other.capacity) return Long.compare(stored, other.stored);
            if (stored <= Long.MAX_VALUE / other.capacity && other.stored <= Long.MAX_VALUE / capacity)
                return Long.compare(stored * other.capacity, other.stored * capacity);
            return BigInteger.valueOf(stored)
                .multiply(BigInteger.valueOf(other.capacity))
                .compareTo(
                    BigInteger.valueOf(other.stored)
                        .multiply(BigInteger.valueOf(capacity)));
        }

        public String coordinates() {
            return x + " " + y + " " + z;
        }
    }

    /** Record only verified, visible splits after sending this page. The owner may close the GUI to repair. */
    public void recordDisconnections() {
        for (Row row : rows) {
            if (row.cableBreak != null) row.cableBreak.observed(row.sample.tick);
        }
    }

    /** One authorized opening. Only sensors visible on successive sent pages can complete an observation. */
    public static final class Observation {

        private Map<Node, Long> running = new IdentityHashMap<>();

        public boolean sent(TerminalPage page) {
            Map<Node, Long> next = new IdentityHashMap<>();
            boolean finished = false;
            for (Row row : page.rows) {
                if (!row.hasReading() || row.sample == null || row.sample.reading == null) continue;
                Long start = running.get(row.sensor);
                long tick = row.sample.tick;
                if (row.sample.reading.processing) {
                    next.put(row.sensor, tick);
                } else if (start != null && row.sample.reading.cleared
                    && tick > start
                    && tick - start <= IndustrialNetwork.MAX_SAMPLE_AGE) {
                        // GT resets progress on completion and can keep ACTIVE until the following tick.
                        if (row.state == State.ACTIVE) next.put(row.sensor, start);
                        else finished = true;
                    }
            }
            running = next;
            return finished;
        }
    }

    TerminalPage(int index, int total, List<Row> rows) {
        this.index = index;
        this.total = total;
        this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
    }

    public static int pages(int total) {
        return Math.max(1, (total + SIZE - 1) / SIZE);
    }

    public static TerminalPage read(IndustrialNetwork network, UUID actor, UUID terminal, int index, long tick,
        Predicate<Node> verify) {
        return read(network, actor, terminal, index, tick, verify, TerminalQuery.ALL);
    }

    public static TerminalPage read(IndustrialNetwork network, UUID actor, UUID terminal, int index, long tick,
        Predicate<Node> verify, TerminalQuery query) {
        Node endpoint = network.node(terminal);
        int count = network.sensorCount();
        if (!network.canEdit(actor) || endpoint == null
            || endpoint.kind != Kind.TERMINAL
            || index < 0
            || index >= pages(count)
            || !network.connected(terminal)) return null;
        // Unfiltered views only verify the displayed page. A filter runs before pagination over at most 32 members.
        boolean filtered = !TerminalQuery.ALL.equals(query);
        List<Row> rows = new ArrayList<>(filtered ? count : SIZE);
        int start = filtered ? 0 : index * SIZE;
        int end = filtered ? count : Math.min(start + SIZE, count);
        for (int i = start; i < end; i++) {
            Node sensor = network.sensorAt(i);
            // Consult all reservations in this controller's index, including other faces and off-page sensors.
            if (query.filter == Filter.MULTI_COVER && !network.sharesHost(sensor)) continue;
            if (query.face != null && sensor.faces != query.face.mask()) continue;
            if (query.filter != Filter.AT_BREAK && !query.matches(sensor.pos)) continue;
            Snapshot sample = network.snapshot(sensor.id, tick);
            boolean valid;
            try {
                valid = sample.state == State.UNLOADED || verify.test(sensor);
            } catch (RuntimeException unavailable) {
                valid = false;
            }
            State state = valid ? sample.state : State.UNAVAILABLE;
            Reading reading = valid ? sample.reading : null;
            if (!query.filter.matches(state, reading)) continue;
            CableBreak split = state == State.DISCONNECTED ? network.cableBreak(sensor) : null;
            Pos cable = network.removedCable(split);
            // Match the current verified evidence, never the host address or a client-supplied world lookup.
            if (query.filter == Filter.AT_BREAK && (cable == null || !query.matches(cable))) continue;
            rows.add(
                new Row(
                    sensor.pos.x,
                    sensor.pos.y,
                    sensor.pos.z,
                    Integer.numberOfTrailingZeros(sensor.faces),
                    state,
                    reading != null ? reading.storedEU : -1,
                    reading != null ? reading.capacityEU : -1,
                    valid ? sample.staleTicks(tick) : -1,
                    cable == null ? null : new Location(cable),
                    reading != null && reading.energyStall,
                    reading == null ? 0 : reading.recipeCheckEU,
                    sensor,
                    valid ? sample : null,
                    split));
        }
        if (!filtered) return new TerminalPage(index, count, rows);
        // Both orders preserve declaration order for ties. Only rank verified rows before slicing the page.
        if (query.filter == Filter.LOWEST_CHARGE) rows.sort(Row::compareCharge);
        if (query.filter == Filter.NEAREST)
            rows.sort(Comparator.comparingLong(row -> row.distanceSquared(endpoint.pos)));
        int total = rows.size();
        int page = Math.min(index, pages(total) - 1);
        return new TerminalPage(page, total, rows.subList(page * SIZE, Math.min((page + 1) * SIZE, total)));
    }
}
