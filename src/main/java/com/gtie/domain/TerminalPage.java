package com.gtie.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;

/** Immutable, bounded view. Neither identities nor machine data outside the selected page leave the server. */
public final class TerminalPage {

    public static final int SIZE = 16;
    public final int index, total;
    public final List<Row> rows;

    public static final class Row {

        public final int x, y, z, face;
        public final State state;
        public final long stored, capacity;

        Row(int x, int y, int z, int face, State state, long stored, long capacity) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.face = face;
            this.state = state;
            this.stored = stored;
            this.capacity = capacity;
        }

        public boolean hasReading() {
            return state == State.ACTIVE || state == State.IDLE;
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
        Node endpoint = network.node(terminal);
        int total = network.sensorCount();
        if (!network.canEdit(actor) || endpoint == null
            || endpoint.kind != Kind.TERMINAL
            || index < 0
            || index >= pages(total)
            || !network.connected(terminal)) return null;
        List<Row> rows = new ArrayList<>(SIZE);
        for (int i = index * SIZE; i < Math.min((index + 1) * SIZE, total); i++) {
            Node sensor = network.sensorAt(i);
            Snapshot sample = network.snapshot(sensor.id, tick);
            boolean valid;
            try {
                valid = sample.state == State.UNLOADED || verify.test(sensor);
            } catch (RuntimeException unavailable) {
                valid = false;
            }
            rows.add(
                new Row(
                    sensor.pos.x,
                    sensor.pos.y,
                    sensor.pos.z,
                    Integer.numberOfTrailingZeros(sensor.faces),
                    valid ? sample.state : State.UNAVAILABLE,
                    valid && sample.reading != null ? sample.reading.storedEU : -1,
                    valid && sample.reading != null ? sample.reading.capacityEU : -1));
        }
        return new TerminalPage(index, total, rows);
    }
}
