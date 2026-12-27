package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.network.PacketBuffer;

import io.netty.buffer.Unpooled;

/** Named design intervals. A level does not assert headroom, support or survey coverage. */
final class CampusFloors {

    static final int LIMIT = 8, MAX_HEIGHT = 32, MAX_BYTES = 1 + LIMIT * (3 + 2 * PlatformBook.LIMIT);
    static final CampusFloors EMPTY = new CampusFloors(new Floor[0]);

    static final class Floor {

        final String name;
        final int y, height;

        Floor(String name, int y, int height) {
            this.name = name;
            this.y = y;
            this.height = height;
        }

        int top() {
            return y + height - 1;
        }
    }

    private final Floor[] floors;

    private CampusFloors(Floor[] floors) {
        this.floors = floors;
    }

    int size() {
        return floors.length;
    }

    Floor get(int index) {
        return index >= 0 && index < size() ? floors[index] : null;
    }

    int at(int y) {
        for (int i = 0; i < size(); i++) if (floors[i].y <= y && y <= floors[i].top()) return i;
        return -1;
    }

    CampusFloors edit(int slot, String name, int y, int height) {
        if (slot < 0 || slot > size()
            || slot >= LIMIT
            || !PlatformBook.valid(name)
            || !name.equals(name.trim())
            || y < 0
            || y > 255
            || height < 1
            || height > MAX_HEIGHT
            || y + height > 256) return null;
        for (int i = 0; i < size(); i++) {
            if (i == slot) continue;
            Floor other = floors[i];
            if (name.equalsIgnoreCase(other.name) || y <= other.top() && other.y < y + height) return null;
        }
        Floor[] next = Arrays.copyOf(floors, Math.max(slot + 1, size()));
        next[slot] = new Floor(name, y, height);
        return new CampusFloors(next);
    }

    void write(PacketBuffer out) {
        out.writeByte(size());
        for (Floor f : floors) {
            out.writeByte(f.y);
            out.writeByte(f.height);
            PlatformBook.writeName(out, f.name);
        }
    }

    static CampusFloors read(PacketBuffer in) {
        if (!in.isReadable()) return null;
        int n = in.readUnsignedByte();
        if (n > LIMIT) return null;
        CampusFloors result = EMPTY;
        for (int i = 0; i < n; i++) {
            if (in.readableBytes() < 3) return null;
            int y = in.readUnsignedByte(), height = in.readUnsignedByte();
            result = result.edit(i, PlatformBook.readName(in), y, height);
            if (result == null) return null;
        }
        return result;
    }

    byte[] encode() {
        PacketBuffer out = new PacketBuffer(Unpooled.buffer(MAX_BYTES));
        try {
            write(out);
            byte[] data = new byte[out.readableBytes()];
            out.readBytes(data);
            return data;
        } finally {
            out.release();
        }
    }

    static CampusFloors decode(byte[] data) {
        if (data.length == 0 || data.length > MAX_BYTES) return null;
        PacketBuffer in = new PacketBuffer(Unpooled.wrappedBuffer(data));
        try {
            CampusFloors result = read(in);
            return in.isReadable() ? null : result;
        } finally {
            in.release();
        }
    }
}
