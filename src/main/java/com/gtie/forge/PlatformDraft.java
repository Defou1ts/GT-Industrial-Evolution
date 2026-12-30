package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** A personal sketch, never a building command. Store only the rectangle, never the surveyed world. */
final class PlatformDraft {

    static final String KEY = "gtiePlatform";
    static final PlatformDraft EMPTY = new PlatformDraft(null, 0, 0);
    final Pos corner;
    final int width, depth;
    final Finish finish;
    final WorkshopBay bay;

    // Stable codes. No registry IDs or arbitrary block states in plans.
    enum Finish {

        COBBLE(0, Cell.PAVING, "stone"),
        BRICK(1, Cell.BRICK, "brick"),
        QUARTZ(2, Cell.QUARTZ, "quartz");

        final int code;
        final Cell cell;
        final String key;

        Finish(int code, Cell cell, String key) {
            this.code = code;
            this.cell = cell;
            this.key = key;
        }

        static Finish byCode(int id) {
            switch (id) {
                case 0:
                    return COBBLE;
                case 1:
                    return BRICK;
                case 2:
                    return QUARTZ;
                default:
                    return null;
            }
        }

        Finish next() {
            return this == COBBLE ? BRICK : this == BRICK ? QUARTZ : COBBLE;
        }
    }

    private PlatformDraft(Pos corner, int width, int depth) {
        this(corner, width, depth, Finish.COBBLE);
    }

    PlatformDraft withFinish(Finish material) {
        return corner == null || material == null ? null : new PlatformDraft(corner, width, depth, material, bay);
    }

    PlatformDraft withStyle(int style) {
        if (corner == null) return null;
        if (style != 0 && !(style >= 1 && style <= 16 && WorkshopBay.valid(width, depth, corner.y))
            && !Gallery.valid(style, width, depth, corner.y)
            && !ControlWalk.valid(style, width, depth, corner.y)) return null;
        return new PlatformDraft(corner, width, depth, finish, style == 0 ? null : new WorkshopBay(style));
    }

    int style() {
        return bay == null ? 0 : bay.style;
    }

    private PlatformDraft(Pos corner, int width, int depth, Finish finish) {
        this(corner, width, depth, finish, null);
    }

    private PlatformDraft(Pos corner, int width, int depth, Finish finish, WorkshopBay bay) {
        this.bay = bay;
        this.finish = finish;
        this.corner = corner;
        this.width = width;
        this.depth = depth;
    }

    static PlatformDraft local(Survey page, int x, int y, int z, int width, int depth) {
        if (x < 0 || y < 0
            || z < 0
            || y >= page.height
            || width > 16
            || depth > 16
            || width < 1
            || depth < 1
            || x > page.width - width
            || z > page.depth - depth) return null;
        Pos o = page.origin;
        return new PlatformDraft(new Pos(o.dimension, o.x + x, o.y + y, o.z + z), width, depth);
    }

    boolean fits(Survey page) {
        if (corner == null || corner.dimension != page.origin.dimension) return false;
        return local(page, corner.x - page.origin.x, corner.y - page.origin.y, corner.z - page.origin.z, width, depth)
            != null;
    }

    int[] encode() {
        if (this == EMPTY) return new int[0];
        if (bay != null) return new int[] { WorkshopBay.version(bay.style), corner.dimension, corner.x, corner.y,
            corner.z, width, depth, finish.code, bay.style };
        if (finish == Finish.COBBLE)
            return new int[] { 1, corner.dimension, corner.x, corner.y, corner.z, width, depth };
        return new int[] { 2, corner.dimension, corner.x, corner.y, corner.z, width, depth, finish.code };
    }

    static PlatformDraft decode(int[] raw) {
        Finish material = Finish.COBBLE;
        boolean workshop = raw.length == 9 && raw[0] >= 3 && raw[0] <= 5;
        if (workshop) {
            material = Finish.byCode(raw[7]);
            if (material == null || raw[8] == 0 || raw[0] != WorkshopBay.version(raw[8])) return null;
        } else if (raw.length == 8 && raw[0] == 2) {
            material = Finish.byCode(raw[7]);
            if (material == null || material == Finish.COBBLE) return null;
        } else if (raw.length != 7 || raw[0] != 1) return null;
        if (raw[5] < 1 || raw[6] < 1
            || raw[5] > 16
            || raw[6] > 16
            || raw[2] < -30000000
            || raw[2] > 30000000 - raw[5]
            || raw[3] < 0
            || raw[3] > 255
            || raw[4] < -30000000
            || raw[4] > 30000000 - raw[6]) return null;
        return new PlatformDraft(new Pos(raw[1], raw[2], raw[3], raw[4]), raw[5], raw[6], material)
            .withStyle(workshop ? raw[8] : 0);
    }

    static PlatformDraft readPlan(PacketBuffer in) {
        if (in.readableBytes() < 28) return null;
        int version = in.readInt();
        if (version < 1 || version > 5) return null;
        int length = version >= 4 ? 9 : 6 + version;
        if (in.readableBytes() < 4 * (length - 1)) return null;
        int[] raw = new int[length];
        raw[0] = version;
        for (int i = 1; i < raw.length; i++) raw[i] = in.readInt();
        return decode(raw);
    }

    static PlatformDraft read(NBTTagCompound data) {
        if (data.hasKey(EntityPlayer.PERSISTED_NBT_TAG) && !data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            return null;
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (!saved.hasKey(KEY)) return EMPTY;
        return saved.hasKey(KEY, 11) ? decode(saved.getIntArray(KEY)) : null;
    }

    boolean save(NBTTagCompound data, PlatformDraft expected) {
        PlatformDraft current = read(data);
        if (this == EMPTY || current == null || expected == null || !Arrays.equals(current.encode(), expected.encode()))
            return false;
        NBTTagCompound saved = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        saved.setIntArray(KEY, encode());
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, saved);
        return true;
    }

    enum Mark {
        ADD,
        KEEP,
        COLLISION,
        LOW,
        UNKNOWN
    }

    private static boolean uncertain(Cell cell) {
        return cell == Cell.UNKNOWN || cell == Cell.PRIVATE || cell == Cell.UNSUPPORTED;
    }

    static final class Quote {

        final Mark[][] marks;
        final int x, y, z;
        int add, conflict, low, unknown;

        Quote(Survey page, PlatformDraft draft) {
            x = draft.corner.x - page.origin.x;
            y = draft.corner.y - page.origin.y;
            z = draft.corner.z - page.origin.z;
            marks = new Mark[draft.width][draft.depth];
            for (int i = 0; i < draft.width; i++) {
                for (int j = 0; j < draft.depth; j++) marks[i][j] = column(page, x + i, z + j, draft.finish.cell);
            }
        }

        // Each column contributes only its own known floor cost. No recovery credit for obstructions.
        private Mark column(Survey page, int col, int row, Cell material) {
            Cell floor = page.at(col, y, row);
            boolean missing = uncertain(floor);
            boolean blocked = !missing && floor != Cell.AIR && floor != material;
            boolean shortSpace = false;
            for (int dy = 1; dy <= 2; dy++) {
                Cell above = y + dy < page.height ? page.at(col, y + dy, row) : Cell.UNKNOWN;
                if (uncertain(above)) missing = true;
                else if (above != Cell.AIR) shortSpace = true;
            }
            if (floor == Cell.AIR) add++;
            if (blocked) conflict++;
            if (shortSpace) low++;
            if (missing) unknown++;
            if (blocked) return Mark.COLLISION;
            if (shortSpace) return Mark.LOW;
            if (missing) return Mark.UNKNOWN;
            return floor == Cell.AIR ? Mark.ADD : Mark.KEEP;
        }
    }

    boolean same(PlatformDraft other) {
        return other != null && Arrays.equals(encode(), other.encode());
    }

    boolean canGrade(Survey page) {
        return fits(page) && width * depth * page.height
            + (bay == null ? 0 : (width + 2) * (depth + 2) * 4 + MachineFaces.budget(page, this)) <= 1024;
    }

    boolean unchanged(Survey page, java.util.function.Function<Pos, Cell> reader, boolean grading) {
        return recheck(
            page,
            pos -> reader.apply(pos)
                .ordinal(),
            grading);
    }

    boolean recheck(Survey page, java.util.function.ToIntFunction<Pos> reader, boolean grading) {
        if (!fits(page) || grading && !canGrade(page)) return false;
        if (bay != null && !new WorkshopBay.Bill(page, this, reader).clear()) return false;
        if (bay != null && !grading) return true;
        int from = grading ? page.origin.y : corner.y;
        int end = Math.min(page.origin.y + page.height, grading ? 256 : corner.y + 3);
        for (int x = corner.x; x < corner.x + width; x++) {
            for (int z = corner.z; z < corner.z + depth; z++) {
                for (int y = from; y < end; y++) {
                    int before = page.code(x - page.origin.x, y - page.origin.y, z - page.origin.z);
                    if (before != reader.applyAsInt(new Pos(corner.dimension, x, y, z))) return false;
                }
            }
        }
        return true;
    }
}
