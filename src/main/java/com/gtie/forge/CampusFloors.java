package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.network.PacketBuffer;

import io.netty.buffer.Unpooled;

/** Named design intervals. A level does not assert headroom, support or survey coverage. */
final class CampusFloors {

    static final int LIMIT = 8, MAX_HEIGHT = 32,
        MAX_BYTES = 11 + CampusRooms.MAX_BYTES + LIMIT * (3 + 2 * PlatformBook.LIMIT);
    static final CampusFloors EMPTY = new CampusFloors(
        new Floor[0],
        0,
        0,
        CampusStyle.HYBRID,
        0,
        0,
        0,
        -1,
        0,
        CampusRooms.EMPTY);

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
    // The mask distinguishes an explicit D (zero) from a district that follows the base.
    final CampusStyle base;
    final int overrides;
    // Two bits per district. Zero keeps the finishes supplied by the generator.
    final int palettes;

    // Ground-floor control room. Each pose has three positions, four rotations and a mirrored desk.
    final int post, copy;
    // One optional observation deck. 0 is absent, bits 1..3 address an upper floor, bit 0 chooses east.
    final int lookout;
    final CampusRooms rooms;

    private CampusFloors(Floor[] floors, int wings, int styles, CampusStyle base, int palettes, int overrides, int post,
        int copy, int lookout, CampusRooms rooms) {
        this.lookout = lookout;
        this.rooms = rooms;
        this.post = post;
        this.copy = copy;
        this.wings = wings;
        this.styles = styles;
        this.base = base;
        this.palettes = palettes;
        this.overrides = overrides;
        this.floors = floors;
    }

    CampusFloors place(int pose, int twin) {
        if (size() == 0 || pose < 0 || pose >= 24 || twin < -1 || twin >= 24) return null;
        return new CampusFloors(floors, wings, styles, base, palettes, overrides, pose, twin, lookout, rooms);
    }

    CampusFloors patch(int id, CampusRooms.Bay bay) {
        if (bay != null) {
            bay = bay.compact(this);
            if (bay.id != id || !bay.valid(this)) return null;
        }
        CampusRooms next = rooms.replace(id, bay);
        return next == null ? null
            : new CampusFloors(floors, wings, styles, base, palettes, overrides, post, copy, lookout, next);
    }

    CampusFloors overlook(int code) {
        if (code != 0 && !CampusLookout.valid(this, code)) return null;
        return code == lookout ? this
            : new CampusFloors(floors, wings, styles, base, palettes, overrides, post, copy, code, rooms);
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
        return new CampusFloors(
            floors,
            wings ^ bit(district),
            styles,
            base,
            palettes,
            overrides,
            post,
            copy,
            lookout,
            rooms);
    }

    CampusStyle style(int district) {
        int bit = bit(district);
        if (bit == 0) return CampusStyle.HYBRID;
        return (overrides & bit) == 0 ? base : CampusStyle.at(styles, bit);
    }

    CampusFloors style(int district, CampusStyle value) {
        int bit = bit(district);
        if (size() == 0 || bit == 0 || value == null) return null;
        int shift = 3 * Integer.numberOfTrailingZeros(bit);
        boolean follow = value == base;
        int next = (styles & ~(7 << shift)) | ((follow ? 0 : value.code) << shift);
        return new CampusFloors(
            floors,
            wings,
            next,
            base,
            palettes,
            follow ? overrides & ~bit : overrides | bit,
            post,
            copy,
            lookout,
            rooms);
    }

    CampusFloors preset(CampusStyle value, int locked) {
        if (size() == 0 || value == null) return null;
        if (value == base) return this;
        // Freeze unedited protected districts at their current geometry. Future surveys may no longer cover them.
        int fixed = overrides, codes = styles;
        for (int i = 0; i < 8; i++) {
            int bit = 1 << i;
            if ((locked & bit) == 0 || (fixed & bit) != 0) continue;
            fixed |= bit;
            codes |= base.code << (3 * i);
        }
        return new CampusFloors(floors, wings, codes, value, palettes, fixed, post, copy, lookout, rooms);
    }

    int palette(int district) {
        int bit = bit(district);
        return bit == 0 ? 0 : palettes >>> (2 * Integer.numberOfTrailingZeros(bit)) & 3;
    }

    int commonPalette(int locked) {
        int result = -1;
        for (int district = 0; district < 9; district++) {
            if ((bit(district) & ~locked) == 0) continue;
            int code = palette(district);
            if (result >= 0 && code != result) return 4;
            result = code;
        }
        return result < 0 ? 4 : result;
    }

    CampusFloors paint(int code, int locked) {
        if (size() == 0 || code < 0 || code > 3) return null;
        int next = palettes;
        for (int i = 0; i < 8; i++) {
            if ((locked & (1 << i)) != 0) continue;
            int shift = 2 * i;
            next = (next & ~(3 << shift)) | (code << shift);
        }
        return next == palettes ? this
            : new CampusFloors(floors, wings, styles, base, next, overrides, post, copy, lookout, rooms);
    }

    boolean sameDesign(CampusFloors other) {
        return lookout == other.lookout && wings == other.wings
            && base == other.base
            && overrides == other.overrides
            && styles == other.styles
            && palettes == other.palettes;
    }

    private static int styled(int codes) {
        int mask = 0;
        for (int i = 0; i < 8; i++) if (((codes >>> (3 * i)) & 7) != 0) mask |= 1 << i;
        return mask;
    }

    int changedWings(CampusFloors other) {
        int mask = wings ^ other.wings;
        for (int i = 0; i < 9; i++) if (style(i) != other.style(i) || palette(i) != other.palette(i)) mask |= bit(i);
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
        if (lookout != 0 && (slot == lookout >> 1 || slot == 0)
            && (floors[slot].y != y || floors[slot].height != height)) return null;
        if (rooms.pinned(slot) && (floors[slot].y != y || floors[slot].height != height)) return null;
        CampusFloors edited = new CampusFloors(
            next,
            wings,
            styles,
            base,
            palettes,
            overrides,
            post,
            copy,
            lookout,
            rooms);
        return rooms.valid(edited) && (lookout == 0 || CampusLookout.valid(edited, lookout)) ? edited : null;
    }

    void write(PacketBuffer out) {
        // Old projects retain the original wire and NBT form until a layout edit.
        // 9..13 in the low nibble were invalid counts. One non-recursive prefix, followed by the legacy record.
        if (palettes != 0 || base != CampusStyle.HYBRID || overrides != styled(styles)) {
            out.writeByte((palettes == 0 ? 0xf9 : 0xe9) + base.code);
            out.writeByte(overrides);
            if (palettes != 0) out.writeShort(palettes);
        }
        boolean office = !samePost(EMPTY) || lookout != 0;
        out.writeByte(
            size() | (wings == 0 ? 0 : 128) | (office ? 64 : 0) | (rooms.empty() ? 0 : 32) | (styles == 0 ? 0 : 16));
        if (styles != 0) out.writeMedium(styles);
        if (wings != 0) out.writeByte(wings);
        if (office) {
            // Poses use five bits. Require both extension markers, so old readers fail closed.
            int marker = lookout == 0 ? 0 : 128;
            out.writeByte(post | marker | ((lookout & 3) << 5));
            out.writeByte((copy + 1) | marker | ((lookout >> 2) << 5));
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
        int flags = in.readUnsignedByte();
        CampusStyle base = CampusStyle.HYBRID;
        int overrides = -1, palettes = 0;
        boolean paint = flags >= 0xe9 && flags <= 0xed;
        if (paint || flags >= 0xf9 && flags <= 0xfd) {
            if (in.readableBytes() < (paint ? 4 : 2)) return null;
            base = CampusStyle.at((flags & 15) - 9, 1);
            overrides = in.readUnsignedByte();
            if (paint) {
                palettes = in.readUnsignedShort();
                if (palettes == 0) return null;
            }
            flags = in.readUnsignedByte();
            if (flags == 0) return null;
        }
        int n = flags & 15;
        if (n > LIMIT || n == 0 && flags != 0) return null;
        int styles = 0;
        if ((flags & 16) != 0) {
            if (in.readableBytes() < 3) return null;
            styles = in.readUnsignedMedium();
            if (styles == 0) return null;
            for (int bit = 1; bit <= 128; bit <<= 1) if (CampusStyle.at(styles, bit) == null) return null;
        }
        int nonzero = styled(styles);
        if (overrides < 0) overrides = nonzero;
        else if ((nonzero & ~overrides) != 0 || palettes == 0 && base == CampusStyle.HYBRID && overrides == nonzero)
            return null;
        int mask = 0, pose = 0, twin = -1, lookout = 0;
        if ((flags & 128) != 0) {
            if (!in.isReadable()) return null;
            mask = in.readUnsignedByte();
            if (mask == 0) return null;
        }
        if ((flags & 64) != 0) {
            if (in.readableBytes() < 2) return null;
            pose = in.readUnsignedByte();
            int second = in.readUnsignedByte();
            if ((pose & second & 128) != 0) {
                lookout = ((pose >> 5) & 3) | ((second >> 3) & 12);
                if (lookout < 2) return null;
                pose &= 31;
                second &= 31;
            }
            twin = second - 1;
            if (pose >= 24 || twin >= 24 || pose == 0 && twin == -1 && lookout == 0) return null;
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
        CampusFloors value = new CampusFloors(
            result.floors,
            mask,
            styles,
            base,
            palettes,
            overrides,
            pose,
            twin,
            lookout,
            rooms);
        return rooms.valid(value) && (lookout == 0 || CampusLookout.valid(value, lookout)) ? value : null;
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
