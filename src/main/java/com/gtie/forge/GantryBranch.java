package com.gtie.forge;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** A single insulated GT copper run between two open wall taps. No port or power claim. */
final class GantryBranch {

    static final int WALL = CampusGantry.SPAN - 1;
    final int height, size;
    private final int end;
    private final CampusGantry crane;

    GantryBranch(CampusGantry crane) {
        this(crane, crane.room.roomData().branch);
    }

    GantryBranch(CampusGantry crane, int height) {
        this.crane = crane;
        this.height = height;
        end = crane.length - 2;
        size = height == 0 ? 0 : end - 1 + 2 * (height - 1);
    }

    // Keep the spare service lane at across=4 completely free at foot and eye height.
    int clearance() {
        int clear = 0;
        while (clear < 3 && crane.target(WALL - 1, crane.beam, clear + 1) == Cell.AIR) clear++;
        return clear;
    }

    boolean channel(int a, int b, int k) {
        return height > 0 && a == WALL && b >= 2 && b <= end && (k == 1 || k == 2);
    }

    boolean wants(int a, int b, int k) {
        return channel(a, b, k) && (k == height || k == 1 && (b == 2 || b == end));
    }

    // Raw survey code 168..231 comes only from GalleryCopper.sample. A tap pointing into a
    // machine, the lane, the beam or any unrelated wire must never unmask the room.
    boolean installed(int a, int b, int k, int code) {
        if (!GalleryCopper.present(code) || !wants(a, b, k)) return false;
        int mask = 0;
        if (wants(a, b, k - 1)) mask |= 1;
        if (wants(a, b, k + 1)) mask |= 2;
        if (wants(a, b - 1, k)) mask |= crane.west ? 16 : 4;
        if (wants(a, b + 1, k)) mask |= crane.west ? 32 : 8;
        return ((code - GalleryCopper.BASE) & ~mask) == 0;
    }

    // This exception is only for displaying and quoting a retained run. Editing, district
    // generation and generic reservations still see every protected column, including this cable.
    int[] forReview(CampusPlan plan, Survey page, int[] rows) {
        if (size == 0) return rows;
        int[] result = rows.clone();
        for (int b = 2; b <= end; b++) {
            int x = plan.west + crane.room.x + crane.x(WALL, b) - page.origin.x;
            int z = plan.north + crane.room.z + crane.z(WALL, b) - page.origin.z;
            if (x < 0 || x >= page.width || z < 0 || z >= page.depth || (rows[z] & 1 << x) == 0) continue;
            boolean safe = true;
            for (int y = 0; y < page.height; y++) {
                int code = page.code(x, y, z);
                if (CampusLayout.protectedCell(Survey.type(code))
                    && !installed(WALL, b, page.origin.y + y - crane.room.y, code)) {
                    safe = false;
                    break;
                }
            }
            if (safe) result[z] &= ~(1 << x);
        }
        return result;
    }

    enum Slot {
        UNUSED,
        UNSEEN,
        EMPTY,
        COPPER,
        BLOCKED
    }

    // Both elevations are read from the same page. No installation credit before a server quote.
    Slot slot(CampusPlan plan, Survey page, int b, int k) {
        if (!wants(WALL, b, k)) return Slot.UNUSED;
        int x = plan.west + crane.room.x + crane.x(WALL, b) - page.origin.x;
        int z = plan.north + crane.room.z + crane.z(WALL, b) - page.origin.z;
        int y = crane.room.y + k - page.origin.y;
        if (x < 0 || x >= page.width || z < 0 || z >= page.depth || y < 0 || y >= page.height) return Slot.UNSEEN;
        int code = page.code(x, y, z);
        if (installed(WALL, b, k, code)) return Slot.COPPER;
        Cell cell = Survey.type(code);
        if (cell == Cell.PRIVATE || cell == Cell.UNKNOWN) return Slot.UNSEEN;
        return cell == Cell.AIR ? Slot.EMPTY : Slot.BLOCKED;
    }

    // Cable order is continuous, including the return drop. No second bill or second world scan.
    void generate(CampusFacade wall) {
        if (size == 0) return;
        if (height == 2) add(wall, 2, 1);
        for (int b = 2; b <= end; b++) add(wall, b, height);
        if (height == 2) add(wall, end, 1);
    }

    private void add(CampusFacade wall, int b, int k) {
        wall.points.add(
            CampusFlight.Point.copper(
                new Pos(wall.plan.dimension, wall.x + crane.x(WALL, b), crane.room.y + k, wall.z + crane.z(WALL, b))));
    }
}
