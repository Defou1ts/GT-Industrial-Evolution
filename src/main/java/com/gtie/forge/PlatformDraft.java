package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** A personal sketch, never a building command. Store only the rectangle, never the surveyed world. */
final class PlatformDraft {

    static final String KEY = "gtiePlatform";
    static final PlatformDraft EMPTY = new PlatformDraft(null, 0, 0);
    final Pos corner;
    final int width, depth;

    private PlatformDraft(Pos corner, int width, int depth) {
        this.corner = corner;
        this.width = width;
        this.depth = depth;
    }

    static PlatformDraft local(Survey page, int x, int y, int z, int width, int depth) {
        if (x < 0 || y < 0
            || z < 0
            || y >= page.height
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
        return this == EMPTY ? new int[0]
            : new int[] { 1, corner.dimension, corner.x, corner.y, corner.z, width, depth };
    }

    static PlatformDraft decode(int[] raw) {
        if (raw.length != 7 || raw[0] != 1
            || raw[5] < 1
            || raw[6] < 1
            || raw[5] > 16
            || raw[6] > 16
            || raw[2] < -30000000
            || raw[2] > 30000000 - raw[5]
            || raw[3] < 0
            || raw[3] > 255
            || raw[4] < -30000000
            || raw[4] > 30000000 - raw[6]) return null;
        return new PlatformDraft(new Pos(raw[1], raw[2], raw[3], raw[4]), raw[5], raw[6]);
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
                for (int j = 0; j < draft.depth; j++) marks[i][j] = column(page, x + i, z + j);
            }
        }

        // Each column contributes only its own known floor cost. No recovery credit for obstructions.
        private Mark column(Survey page, int col, int row) {
            Cell floor = page.at(col, y, row);
            boolean missing = uncertain(floor);
            boolean blocked = !missing && floor != Cell.AIR && floor != Cell.PAVING;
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

    boolean unchanged(Survey before, Survey after) {
        if (after == null || !before.origin.equals(after.origin) || !fits(before) || !fits(after)) return false;
        for (int x = corner.x - before.origin.x; x < corner.x - before.origin.x + width; x++) {
            for (int z = corner.z - before.origin.z; z < corner.z - before.origin.z + depth; z++) {
                for (int y = corner.y - before.origin.y; y <= corner.y - before.origin.y + 2
                    && y < before.height; y++) {
                    if (y >= after.height || before.at(x, y, z) != after.at(x, y, z)) return false;
                }
            }
        }
        return true;
    }
}
