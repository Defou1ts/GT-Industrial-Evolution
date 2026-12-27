package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.network.PacketBuffer;

import io.netty.buffer.Unpooled;

/** Named design intervals. A level does not assert headroom, support or survey coverage. */
final class CampusFloors {

    static final int LIMIT = 8, MAX_HEIGHT = 32,
        MAX_BYTES = 7 + CampusRooms.MAX_BYTES + LIMIT * (3 + 2 * PlatformBook.LIMIT);
    static final CampusFloors EMPTY = new CampusFloors(new Floor[0], 0, 0, 0, -1, CampusRooms.EMPTY);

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

    // One bit per outer district. The central atrium and its vertical cores never move.
    final int wings;
    // Eight 3-bit style codes, in the same order as the per-wing subdivision seeds.
    final int styles;

    // Ground-floor control room. Each pose has three positions, four rotations and a mirrored desk.
    final int post, copy;
    final CampusRooms rooms;

    private CampusFloors(Floor[] floors, int wings, int styles, int post, int copy, CampusRooms rooms) {
        this.rooms = rooms;
        this.post = post;
        this.copy = copy;
        this.wings = wings;
        this.styles = styles;
        this.floors = floors;
    }

    CampusFloors place(int pose, int twin) {
        if (size() == 0 || pose < 0 || pose >= 24 || twin < -1 || twin >= 24) return null;
        return new CampusFloors(floors, wings, styles, pose, twin, rooms);
    }

    CampusFloors patch(int id, CampusRooms.Bay bay) {
        if (bay != null && (bay.id != id || !bay.valid(this))) return null;
        CampusRooms next = rooms.replace(id, bay);
        return next == null ? null : new CampusFloors(floors, wings, styles, post, copy, next);
    }

    boolean samePost(CampusFloors other) {
        return post == other.post && copy == other.copy;
    }

    static int bit(int district) {
        if (district < 0 || district > 8 || district == 4) return 0;
        return 1 << (district < 4 ? district : district - 1);
    }

    CampusFloors swap(int district) {
        if (size() == 0 || bit(district) == 0) return null;
        return new CampusFloors(floors, wings ^ bit(district), styles, post, copy, rooms);
    }

    CampusStyle style(int district) {
        int bit = bit(district);
        return bit == 0 ? CampusStyle.HYBRID : CampusStyle.at(styles, bit);
    }

    CampusFloors style(int district, CampusStyle value) {
        if (size() == 0 || bit(district) == 0 || value == null) return null;
        int shift = 3 * Integer.numberOfTrailingZeros(bit(district));
        int next = (styles & ~(7 << shift)) | (value.code << shift);
        return new CampusFloors(floors, wings, next, post, copy, rooms);
    }

    int changedWings(CampusFloors other) {
        int mask = wings ^ other.wings;
        for (int i = 0; i < 9; i++) if (style(i) != other.style(i)) mask |= bit(i);
        return mask;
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
        if (rooms.pinned(slot) && (floors[slot].y != y || floors[slot].height != height)) return null;
        CampusFloors edited = new CampusFloors(next, wings, styles, post, copy, rooms);
        return rooms.valid(edited) ? edited : null;
    }

    void write(PacketBuffer out) {
        // Old projects retain the original wire and NBT form until a layout edit.
        boolean office = !samePost(EMPTY);
        out.writeByte(
            size() | (wings == 0 ? 0 : 128) | (office ? 64 : 0) | (rooms.empty() ? 0 : 32) | (styles == 0 ? 0 : 16));
        if (styles != 0) out.writeMedium(styles);
        if (wings != 0) out.writeByte(wings);
        if (office) {
            out.writeByte(post);
            out.writeByte(copy + 1);
        }
        if (!rooms.empty()) rooms.write(out);
        for (Floor f : floors) {
            out.writeByte(f.y);
            out.writeByte(f.height);
            PlatformBook.writeName(out, f.name);
        }
    }

    static CampusFloors read(PacketBuffer in) {
        if (!in.isReadable()) return null;
        int flags = in.readUnsignedByte(), n = flags & 15;
        if (n > LIMIT || n == 0 && flags != 0) return null;
        int styles = 0;
        if ((flags & 16) != 0) {
            if (in.readableBytes() < 3) return null;
            styles = in.readUnsignedMedium();
            if (styles == 0) return null;
            for (int bit = 1; bit <= 128; bit <<= 1) if (CampusStyle.at(styles, bit) == null) return null;
        }
        int mask = 0, pose = 0, twin = -1;
        if ((flags & 128) != 0) {
            if (!in.isReadable()) return null;
            mask = in.readUnsignedByte();
            if (mask == 0) return null;
        }
        if ((flags & 64) != 0) {
            if (in.readableBytes() < 2) return null;
            pose = in.readUnsignedByte();
            twin = in.readUnsignedByte() - 1;
            if (pose >= 24 || twin >= 24 || pose == 0 && twin == -1) return null;
        }
        CampusRooms rooms = (flags & 32) == 0 ? CampusRooms.EMPTY : CampusRooms.read(in);
        if (rooms == null) return null;
        CampusFloors result = EMPTY;
        for (int i = 0; i < n; i++) {
            if (in.readableBytes() < 3) return null;
            int y = in.readUnsignedByte(), height = in.readUnsignedByte();
            result = result.edit(i, PlatformBook.readName(in), y, height);
            if (result == null) return null;
        }
        CampusFloors value = new CampusFloors(result.floors, mask, styles, pose, twin, rooms);
        return rooms.valid(value) ? value : null;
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
