package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One saved south-avenue wall, in full-width bands. No other room is expanded into blocks. */
final class CampusFacade {

    static final int BAND = 5;

    static final class Choice {

        final int bay, slot, phase;
        final Finish material;

        Choice(int bay, int slot, int phase, Finish material) {
            this.bay = bay;
            this.slot = slot;
            this.phase = phase;
            this.material = material;
        }

        boolean valid() {
            return (bay == 30 || bay == 31) && slot >= 0
                && slot < 4
                && phase >= 0
                && phase * BAND < CampusFloors.MAX_HEIGHT - 1
                && material != null;
        }

        boolean same(Choice other) {
            return other != null && bay == other.bay
                && slot == other.slot
                && phase == other.phase
                && material == other.material;
        }
    }

    final Choice choice;
    final CampusPlan plan;
    final Survey page;
    final Part room;
    final int x, y, z, height, phases, door;
    final PlatformDraft frame;
    final List<Point> points = new ArrayList<>();

    static CampusFacade select(CampusPlan plan, Survey page, Choice choice) {
        if (choice == null || !choice.valid()
            || plan == null
            || plan.revision <= 0
            || plan.floors.size() == 0
            || !plan.contains(page)) return null;
        Bay bay = CampusRooms.layout(plan.floors, choice.bay);
        if (bay.room(choice.slot) == null) return null;
        Part room = bay.part(plan.floors, choice.slot, false);
        if (choice.phase > 0 && choice.phase * BAND >= room.height - 1) return null;
        return new CampusFacade(plan, page, choice, room);
    }

    private CampusFacade(CampusPlan plan, Survey page, Choice choice, Part room) {
        this.choice = choice;
        this.plan = plan;
        this.page = page;
        this.room = room;
        x = plan.west + CampusAvenue.insideX(room);
        y = room.y + 1 + choice.phase * BAND;
        z = plan.north + room.z;
        phases = Math.max(1, (room.height - 1 + BAND - 1) / BAND);
        height = Math.min(BAND, room.y + room.height - y);
        door = CampusAvenue.opening(room) - room.z;
        Pos o = page.origin;
        // Only use a local draft as a render origin. The strip may be longer than a 16-block platform.
        frame = room.height >= 3 && x > o.x
            && x + 1 < o.x + page.width
            && z > o.z
            && z + room.depth < o.z + page.depth
            && y > o.y
            && y + height <= o.y + page.height
                ? PlatformDraft.local(page, x - o.x, y - o.y, z - o.z, 1, 1)
                    .withFinish(choice.material)
                : null;
        // Build the lintel from its nearest jamb, after both uprights, even for a corner door.
        for (int k = y; k < y + height; k++) {
            for (int j = 0; j < room.depth; j++) if (!threshold(j)) add(j, k);
            if (door > 0) {
                add(door == 1 ? 1 : door - 1, k);
                add(door == 1 ? 0 : door, k);
            }
        }
    }

    private boolean threshold(int j) {
        return j == door - 1 || j == door;
    }

    private void add(int j, int k) {
        Cell cell = target(j, k);
        if (cell != Cell.AIR) points.add(new Point(new Pos(plan.dimension, x, k, z + j), cell, Issue.FLOOR));
    }

    Cell target(int j, int k) {
        int rise = k - room.y;
        if (rise <= 2 && threshold(j)) return Cell.AIR;
        // A transverse entrance can overlap the corner of this wall. Leave its headroom clear too.
        Room entry = CampusAvenue.entrance(room);
        if (rise <= 2 && j == 0 && !entry.alongX()) {
            int edge = room.bay.left + entry.access - 20;
            int column = x - plan.west;
            if (column == edge || column == edge - 1) return Cell.AIR;
        }
        if (rise == room.height - 1 && (j == 1 || j == room.depth - 2)) return Cell.GLOW;
        int panel = (4 * j + 2) / room.depth;
        if (j > 0 && j < room.depth - 1
            && rise < room.height - 1
            && rise >= (room.roomData()
                .glass(panel) ? 1 : Math.max(2, room.height * 2 / 5)))
            return Cell.GLASS;
        return choice.material.cell;
    }

    String sector(int worldZ) {
        return CampusPlan.label(plan.sector(x, worldZ));
    }

    int snapshot(Pos pos) {
        Pos o = page.origin;
        return page.code(pos.x - o.x, pos.y - o.y, pos.z - o.z);
    }

    Bill review(SiteReservations sites, ToIntFunction<Pos> read) {
        if (frame == null) return new Bill().fail(Issue.MARGIN, null);
        if (sites == null || CampusLayout.hidden(room, plan, page, sites)) return new Bill().fail(Issue.LOCK, null);
        for (int dx = -1; dx <= 1; dx++) for (int j = -1; j <= room.depth; j++) {
            if (sites.contains(plan.dimension, x + dx, z + j)) return new Bill().fail(Issue.LOCK, null);
        }
        return inspect(read, true);
    }

    // Atomic final check, including both sides of the threshold and one full course below.
    // 3 x (20 + 2) x (5 + 1) <= 396 samples. Use the same pass for live client progress.
    Bill inspect(ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        if (frame == null) return bill.fail(Issue.MARGIN, null);
        boolean[][] installed = new boolean[height][room.depth];
        for (int k = y - 1; k < y + height; k++)
            for (int j = -1; j <= room.depth; j++) for (int dx = -1; dx <= 1; dx++) {
                Pos pos = new Pos(plan.dimension, x + dx, k, z + j);
                int code = read.applyAsInt(pos);
                if (compare && code != snapshot(pos)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
                if (j < 0 || j >= room.depth) continue;
                if (k == room.y) {
                    if ((dx == 0 || threshold(j)) && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                    continue;
                }
                Cell expected = target(j, k);
                if (expected == Cell.AIR) {
                    if (cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
                } else if (dx == 0) {
                    if (k < y) {
                        if (cell != expected) return bill.fail(Issue.SUPPORT, pos);
                    } else if (cell == expected) installed[k - y][j] = true;
                    else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
                }
            }
        for (Point point : points) {
            if (installed[point.pos.y - y][point.pos.z - z]) bill.done++;
            else {
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }
}
