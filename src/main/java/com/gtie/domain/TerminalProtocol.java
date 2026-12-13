package com.gtie.domain;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;

/** Fixed-width GTIE payload inside ModularUI's per-player, per-window sync channel. */
public final class TerminalProtocol {

    public static final int REQUEST_BYTES = 17;
    private static final int HEADER = 18, ROW_BYTES = 30;
    public static final int MAX_BYTES = HEADER + TerminalPage.SIZE * ROW_BYTES;
    private static final State[] STATES = State.values();

    public final long nonce, sequence;
    public final TerminalPage page;

    public TerminalProtocol(long nonce, long sequence, TerminalPage page) {
        this.nonce = nonce;
        this.sequence = sequence;
        this.page = page;
    }

    public byte[] request(int target) {
        if (target < 0 || target >= TerminalPage.pages(page.total) || target == page.index) return null;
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

    public byte[] encode() {
        ByteBuffer buf = ByteBuffer.allocate(HEADER + page.rows.size() * ROW_BYTES);
        buf.putLong(nonce)
            .putLong(sequence)
            .put((byte) page.index)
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
        return buf.array();
    }

    public static TerminalProtocol decode(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER || bytes.length > MAX_BYTES) return null;
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        long nonce = buf.getLong(), sequence = buf.getLong();
        int index = buf.get(), total = buf.get();
        if (sequence < 0 || total < 0
            || total > IndustrialNetwork.MACHINE_LIMIT
            || index < 0
            || index >= TerminalPage.pages(total)) return null;
        int count = Math.min(TerminalPage.SIZE, total - index * TerminalPage.SIZE);
        if (buf.remaining() != count * ROW_BYTES) return null;
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int x = buf.getInt(), y = buf.getInt(), z = buf.getInt(), face = buf.get(), state = buf.get();
            long stored = buf.getLong(), capacity = buf.getLong();
            if (face < 0 || face >= 6 || state < 0 || state >= STATES.length || y < 0 || y >= 256) return null;
            Row row = new Row(x, y, z, face, STATES[state], stored, capacity);
            if (row.hasReading() ? stored < 0 || stored > capacity : stored != -1 || capacity != -1) return null;
            rows.add(row);
        }
        return new TerminalProtocol(nonce, sequence, new TerminalPage(index, total, rows));
    }
}
