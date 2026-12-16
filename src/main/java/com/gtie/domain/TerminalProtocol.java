package com.gtie.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;

/** Bounded GTIE payload inside ModularUI's per-player, per-window sync channel. */
public final class TerminalProtocol {

    public static final int REQUEST_BYTES = 17;
    private static final int QUERY_HEADER = REQUEST_BYTES + 1;
    public static final int MAX_REQUEST_BYTES = QUERY_HEADER + TerminalQuery.MAX_LENGTH;
    private static final int HEADER = 18, ROW_BYTES = 30;
    // Mark extended pages explicitly so a truncated update cannot pass for a legacy page.
    private static final int WITH_POWER = 0x40, POWER_BYTES = 3;
    public static final int MAX_BYTES = HEADER + TerminalPage.SIZE * ROW_BYTES + POWER_BYTES;
    private static final State[] STATES = State.values();

    public final long nonce, sequence;
    public final TerminalPage page;
    public final ControllerPower power;

    public TerminalProtocol(long nonce, long sequence, TerminalPage page) {
        this(nonce, sequence, page, ControllerPower.UNAVAILABLE);
    }

    public TerminalProtocol(long nonce, long sequence, TerminalPage page, ControllerPower power) {
        this.nonce = nonce;
        this.sequence = sequence;
        this.page = page;
        this.power = power;
    }

    public byte[] request(int target) {
        if (sequence == Long.MAX_VALUE || target < 0
            || target >= TerminalPage.pages(page.total)
            || target == page.index) return null;
        return ByteBuffer.allocate(REQUEST_BYTES)
            .putLong(nonce)
            .putLong(sequence + 1)
            .put((byte) target)
            .array();
    }

    public static int requestedPage(byte[] request, long nonce, long sequence, int total) {
        if (request == null || request.length != REQUEST_BYTES || sequence == Long.MAX_VALUE) return -1;
        ByteBuffer input = ByteBuffer.wrap(request);
        if (input.getLong() != nonce || input.getLong() != sequence + 1) return -1;
        int index = input.get();
        return index >= 0 && index < TerminalPage.pages(total) ? index : -1;
    }

    /** A negative length tag keeps truncated queries distinct from ordinary navigation. */
    public byte[] request(TerminalQuery query) {
        if (query == null || sequence == Long.MAX_VALUE) return null;
        byte[] text = query.coordinates.getBytes(StandardCharsets.US_ASCII);
        return ByteBuffer.allocate(QUERY_HEADER + text.length)
            .putLong(nonce)
            .putLong(sequence + 1)
            .put((byte) (-1 - text.length))
            .put((byte) (query.state == null ? 0 : query.state.ordinal() + 1))
            .put(text)
            .array();
    }

    public static TerminalQuery requestedQuery(byte[] request, long nonce, long sequence) {
        if (request == null || request.length < QUERY_HEADER
            || request.length > MAX_REQUEST_BYTES
            || sequence == Long.MAX_VALUE) return null;
        ByteBuffer input = ByteBuffer.wrap(request);
        if (input.getLong() != nonce || input.getLong() != sequence + 1) return null;
        int length = -1 - input.get(), state = input.get();
        if (length != input.remaining() || state < 0 || state > STATES.length) return null;
        return TerminalQuery.of(
            new String(request, QUERY_HEADER, length, StandardCharsets.US_ASCII),
            state == 0 ? null : STATES[state - 1]);
    }

    public byte[] encode() {
        boolean extended = power != ControllerPower.UNAVAILABLE;
        ByteBuffer buf = ByteBuffer.allocate(HEADER + page.rows.size() * ROW_BYTES + (extended ? POWER_BYTES : 0));
        buf.putLong(nonce)
            .putLong(sequence)
            .put((byte) (page.index | (extended ? WITH_POWER : 0)))
            .put((byte) page.total);
        for (Row row : page.rows) {
            buf.putInt(row.x)
                .putInt(row.y)
                .putInt(row.z)
                .put((byte) row.face)
                .put((byte) row.state.ordinal())
                .putLong(row.stored)
                .putLong(row.capacity);
        }
        if (extended) buf.put((byte) power.status.ordinal())
            .putShort((short) power.stored);
        return buf.array();
    }

    public static TerminalProtocol decode(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER || bytes.length > MAX_BYTES) return null;
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        long nonce = buf.getLong(), sequence = buf.getLong();
        int index = buf.get(), total = buf.get();
        boolean extended = (index & WITH_POWER) != 0;
        index &= ~WITH_POWER;
        if (sequence < 0 || total < 0
            || total > IndustrialNetwork.MACHINE_LIMIT
            || index < 0
            || index >= TerminalPage.pages(total)) return null;
        int count = Math.min(TerminalPage.SIZE, total - index * TerminalPage.SIZE);
        if (buf.remaining() != count * ROW_BYTES + (extended ? POWER_BYTES : 0)) return null;
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int x = buf.getInt(), y = buf.getInt(), z = buf.getInt(), face = buf.get(), state = buf.get();
            long stored = buf.getLong(), capacity = buf.getLong();
            if (face < 0 || face >= 6 || state < 0 || state >= STATES.length || y < 0 || y >= 256) return null;
            Row row = new Row(x, y, z, face, STATES[state], stored, capacity);
            if (row.hasReading() ? stored < 0 || stored > capacity : stored != -1 || capacity != -1) return null;
            rows.add(row);
        }
        ControllerPower power = ControllerPower.UNAVAILABLE;
        if (extended) {
            int state = buf.get();
            power = ControllerPower.read(
                state != ControllerPower.Status.DISABLED.ordinal(),
                state == ControllerPower.Status.RUNNING.ordinal(),
                buf.getShort());
            if (power == ControllerPower.UNAVAILABLE || power.status.ordinal() != state) return null;
        }
        return new TerminalProtocol(nonce, sequence, new TerminalPage(index, total, rows), power);
    }
}
