package com.gtie.domain;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.FreeSlots;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Location;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalQuery.Filter;

/** Bounded GTIE payload inside ModularUI's per-player, per-window sync channel. */
public final class TerminalProtocol {

    public static final int REQUEST_BYTES = 17;
    private static final int QUERY_HEADER = REQUEST_BYTES + 1;
    public static final int MAX_REQUEST_BYTES = QUERY_HEADER + TerminalQuery.MAX_LENGTH;
    private static final int HEADER = 18, ROW_BYTES = 30;
    // Mark extended pages explicitly so a truncated update cannot pass for a legacy page.
    private static final int WITH_POWER = 0x40, POWER_BYTES = 3;
    private static final int WITH_CONTROLLER = 0x20, CONTROLLER_BYTES = 12;
    private static final int WITH_SLOTS = 0x10, SLOT_BYTES = 5;
    private static final int WITH_FLOW = 0x08, FLOW_BYTES = 3;
    public static final int MAX_BYTES = HEADER + TerminalPage.SIZE * ROW_BYTES
        + POWER_BYTES
        + CONTROLLER_BYTES
        + SLOT_BYTES
        + FLOW_BYTES;
    // Tagged IDLE rows retain both EU values. Split and stale rows reuse the same 16 bytes for details.
    private static final int WITH_DETAIL = 0x40, WITH_RECIPE_CHARGE = 0x20;
    private static final State[] STATES = State.values();
    private static final Filter[] FILTERS = Filter.values();
    private static final Face[] FACES = Face.values();

    public final long nonce, sequence;
    public final TerminalPage page;
    public final ControllerPower power;
    public final Location controller;
    public final FreeSlots slots;

    public TerminalProtocol(long nonce, long sequence, TerminalPage page) {
        this(nonce, sequence, page, ControllerPower.UNAVAILABLE);
    }

    public TerminalProtocol(long nonce, long sequence, TerminalPage page, ControllerPower power) {
        this(nonce, sequence, page, power, null);
    }

    public TerminalProtocol(long nonce, long sequence, TerminalPage page, ControllerPower power, Location controller) {
        this(nonce, sequence, page, power, controller, null);
    }

    public TerminalProtocol(long nonce, long sequence, TerminalPage page, ControllerPower power, Location controller,
        FreeSlots slots) {
        this.nonce = nonce;
        this.sequence = sequence;
        this.page = page;
        this.power = power;
        this.controller = power == ControllerPower.UNAVAILABLE ? null : controller;
        this.slots = this.controller == null ? null : slots;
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
        if (query == null || sequence == Long.MAX_VALUE || query.filter.ordinal() > 0x0f) return null;
        byte[] text = query.coordinates.getBytes(StandardCharsets.US_ASCII);
        // High nibble 0 keeps old queries unchanged. Values 1–6 select one cover face.
        int face = query.face == null ? 0 : query.face.ordinal() + 1;
        return ByteBuffer.allocate(QUERY_HEADER + text.length)
            .putLong(nonce)
            .putLong(sequence + 1)
            .put((byte) (-1 - text.length))
            .put((byte) ((face << 4) | query.filter.ordinal()))
            .put(text)
            .array();
    }

    public static TerminalQuery requestedQuery(byte[] request, long nonce, long sequence) {
        if (request == null || request.length < QUERY_HEADER
            || request.length > MAX_REQUEST_BYTES
            || sequence == Long.MAX_VALUE) return null;
        ByteBuffer input = ByteBuffer.wrap(request);
        if (input.getLong() != nonce || input.getLong() != sequence + 1) return null;
        int length = -1 - input.get(), selector = input.get() & 0xff;
        int filter = selector & 0x0f, face = selector >>> 4;
        if (length != input.remaining() || filter >= FILTERS.length || face > FACES.length) return null;
        return TerminalQuery.select(
            new String(request, QUERY_HEADER, length, StandardCharsets.US_ASCII),
            FILTERS[filter],
            face == 0 ? null : FACES[face - 1]);
    }

    public byte[] encode() {
        boolean extended = power != ControllerPower.UNAVAILABLE;
        int flags = (extended ? WITH_POWER : 0) | (controller != null ? WITH_CONTROLLER : 0)
            | (slots != null ? WITH_SLOTS : 0)
            | (power.hasFlow() ? WITH_FLOW : 0);
        ByteBuffer buf = ByteBuffer.allocate(HEADER + page.rows.size() * ROW_BYTES + trailerSize(flags));
        buf.putLong(nonce)
            .putLong(sequence)
            .put((byte) (page.index | flags))
            .put((byte) page.total);
        for (Row row : page.rows) {
            buf.putInt(row.x)
                .putInt(row.y)
                .putInt(row.z)
                .put((byte) row.face);
            int state = row.state.ordinal();
            if (row.state == State.DISCONNECTED && row.removedCable != null) {
                Location cable = row.removedCable;
                buf.put((byte) (state | WITH_DETAIL))
                    .putInt(cable.x)
                    .putInt(cable.y)
                    .putInt(cable.z)
                    .putInt(-1);
            } else if (row.state == State.STALE && row.staleTicks > IndustrialNetwork.MAX_SAMPLE_AGE) {
                buf.put((byte) (state | WITH_DETAIL))
                    .putLong(row.staleTicks)
                    .putLong(0);
            } else if (row.recipeCheckEU > 0) {
                // Both values fit because 0 <= stored < threshold <= Integer.MAX_VALUE.
                buf.put((byte) (state | WITH_RECIPE_CHARGE))
                    .putInt((int) row.stored)
                    .putInt(row.recipeCheckEU)
                    .putLong(row.capacity);
            } else buf.put((byte) (state | (row.energyStall ? WITH_DETAIL : 0)))
                .putLong(row.stored)
                .putLong(row.capacity);
        }
        if (extended) buf.put((byte) power.status.ordinal())
            .putShort((short) power.stored);
        if (controller != null) buf.putInt(controller.x)
            .putInt(controller.y)
            .putInt(controller.z);
        if (slots != null) buf.putShort((short) slots.cables)
            .put((byte) slots.sensors)
            .put((byte) slots.terminals)
            .put((byte) slots.unloadedSensors);
        if (power.hasFlow()) buf.putShort((short) power.receivedEU)
            .put((byte) (power.spentEU / ControllerPower.COST));
        return buf.array();
    }

    private static int trailerSize(int flags) {
        return ((flags & WITH_POWER) == 0 ? 0 : POWER_BYTES) + ((flags & WITH_CONTROLLER) == 0 ? 0 : CONTROLLER_BYTES)
            + ((flags & WITH_SLOTS) == 0 ? 0 : SLOT_BYTES)
            + ((flags & WITH_FLOW) == 0 ? 0 : FLOW_BYTES);
    }

    public static TerminalProtocol decode(byte[] bytes) {
        if (bytes == null || bytes.length < HEADER || bytes.length > MAX_BYTES) return null;
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        long nonce = buf.getLong(), sequence = buf.getLong();
        int tagged = buf.get(), total = buf.get();
        boolean extended = (tagged & WITH_POWER) != 0;
        boolean located = (tagged & WITH_CONTROLLER) != 0;
        boolean counted = (tagged & WITH_SLOTS) != 0;
        boolean measured = (tagged & WITH_FLOW) != 0;
        if (((located || measured) && !extended) || (counted && !located)) return null;
        int index = tagged & ~(WITH_POWER | WITH_CONTROLLER | WITH_SLOTS | WITH_FLOW);
        if (sequence < 0 || total < 0
            || total > IndustrialNetwork.MACHINE_LIMIT
            || index < 0
            || index >= TerminalPage.pages(total)) return null;
        int count = Math.min(TerminalPage.SIZE, total - index * TerminalPage.SIZE);
        if (buf.remaining() != count * ROW_BYTES + trailerSize(tagged)) return null;
        List<Row> rows = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            int x = buf.getInt(), y = buf.getInt(), z = buf.getInt(), face = buf.get(), state = buf.get();
            boolean detail = (state & WITH_DETAIL) != 0;
            boolean charging = (state & WITH_RECIPE_CHARGE) != 0;
            state &= ~(WITH_DETAIL | WITH_RECIPE_CHARGE);
            if (face < 0 || face >= 6 || state < 0 || state >= STATES.length || y < 0 || y >= 256) return null;
            long stored = -1, capacity = -1, age = -1;
            Location cable = null;
            boolean energyStall = detail && STATES[state] == State.IDLE;
            int recipeCheckEU = 0;
            if (charging) {
                if (detail || STATES[state] != State.IDLE) return null;
                stored = buf.getInt();
                recipeCheckEU = buf.getInt();
                capacity = buf.getLong();
                if (recipeCheckEU <= stored || recipeCheckEU > capacity) return null;
            } else if (!detail || energyStall) {
                stored = buf.getLong();
                capacity = buf.getLong();
                if (energyStall && capacity <= 0) return null;
            } else if (STATES[state] == State.DISCONNECTED) {
                cable = new Location(buf.getInt(), buf.getInt(), buf.getInt());
                if (cable.y < 0 || cable.y >= 256 || buf.getInt() != -1) return null;
            } else if (STATES[state] == State.STALE) {
                age = buf.getLong();
                if (age <= IndustrialNetwork.MAX_SAMPLE_AGE || buf.getLong() != 0) return null;
            } else return null;
            Row row = new Row(x, y, z, face, STATES[state], stored, capacity, age, cable, energyStall, recipeCheckEU);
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
        Location controller = null;
        if (located) {
            controller = new Location(buf.getInt(), buf.getInt(), buf.getInt());
            if (controller.x < -30000000 || controller.x >= 30000000
                || controller.y < 0
                || controller.y >= 256
                || controller.z < -30000000
                || controller.z >= 30000000) return null;
        }
        FreeSlots slots = null;
        if (counted) {
            int cables = buf.getShort(), sensors = buf.get(), terminals = buf.get(), unloaded = buf.get();
            // This terminal occupies one slot. The query can hide sensors but cannot create them.
            int bound = IndustrialNetwork.MACHINE_LIMIT - sensors;
            if (cables < 0 || cables > IndustrialNetwork.CABLE_LIMIT
                || terminals < 0
                || terminals >= IndustrialNetwork.TERMINAL_LIMIT
                || sensors < 0
                || total > bound
                || unloaded < 0
                || unloaded > bound) return null;
            int offlineRows = 0;
            for (Row row : rows) if (row.state == State.UNLOADED) offlineRows++;
            if (offlineRows > unloaded || count - offlineRows > bound - unloaded) return null;
            slots = new FreeSlots(cables, sensors, terminals, unloaded);
        }
        if (measured) {
            power = power.withFlow(buf.getShort(), buf.get());
            if (power == null) return null;
        }
        return new TerminalProtocol(nonce, sequence, new TerminalPage(index, total, rows), power, controller, slots);
    }
}
