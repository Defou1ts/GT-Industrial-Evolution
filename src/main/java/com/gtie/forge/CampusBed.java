package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One propagation bed and its two-wide route to the district curb. No plants or fluid simulation. */
final class CampusBed {

    final Part room;
    final int row, left, span, west, east;
    final Finish material;
    // A cursor only affects local ordering after the server approves the complete bed.
    private int first;

    Point selected(CampusFacade wall, Bill bill, boolean advance) {
        if (bill == null || bill.issue != Issue.CLEAR || bill.missing.isEmpty()) return null;
        boolean skip = advance && bill.missing.size() > 1;
        for (int n = 0; n < wall.points.size(); n++) {
            int index = (first + n) % wall.points.size();
            Point point = wall.points.get(index);
            if (bill.missing.contains(point)) {
                if (skip) {
                    skip = false;
                    continue;
                }
                if (advance) first = index;
                return point;
            }
        }
        return null;
    }

    static boolean terrace(int bay) {
        return bay >= 20 && bay <= 23;
    }

    static boolean central(Room entrance) {
        return entrance.alongX() && entrance.access == entrance.z + entrance.d / 2;
    }

    static boolean headroom(CampusFloors levels) {
        int y = levels.get(0).y;
        for (int i = 1; i < levels.size(); i++) {
            int gap = levels.get(i).y - y;
            if (gap > 0 && gap < 3) return false;
        }
        return y <= 252;
    }

    static boolean fits(Part room) {
        return terrace(room.bay.id) && room.width >= 8 && room.depth >= 8 && room.height >= 4;
    }

    CampusBed(Part room) {
        this.room = room;
        span = Math.min(6, room.width - 4);
        left = (room.width - span) / 2;
        row = room.roomData().bed == 1 ? 2 : room.depth - 3;
        material = CampusFacade.finish(room.bay, room.slot);
        // Include the entire shared approach even for a setback room. Indices are relative to this room.
        int curb = room.bay.left - room.x;
        west = (room.bay.q & 1) == 0 ? -1 : curb - room.bay.curb();
        east = (room.bay.q & 1) == 0 ? curb + 19 + room.bay.curb() : room.width;
    }

    Cell target(int i, int rise) {
        boolean end = i == 0 || i == span - 1;
        return rise == 1 ? (end ? material.cell : Cell.HEDGE) : (end ? Cell.GLOW : Cell.GLASS);
    }

    void generate(CampusFacade wall) {
        for (int k = 1; k <= 2; k++) for (int i = 0; i < span; i++) wall.points.add(
            new Point(
                new Pos(wall.plan.dimension, wall.x + left + i, room.y + k, wall.z + row),
                target(i, k),
                Issue.FLOOR));
    }

    // The room's door and the path to each planter share two straight centre rows.
    boolean aisle(int i, int j) {
        int mid = room.depth / 2;
        if (j == mid || j == mid - 1) return (room.bay.q & 1) == 0 ? i >= 2 : i < room.width - 2;
        if (i < left || i >= left + span) return false;
        return row < mid ? j > row && j < mid : j < row && j >= mid;
    }

    private boolean caseAt(int i, int j) {
        return j == row && i >= left && i < left + span;
    }

    // Off-page edits are proposals only. Known conflicts cannot be hidden by editing outside the local view.
    boolean clear(CampusPlan plan, Survey page) {
        int x = plan.west + room.x - page.origin.x, z = plan.north + room.z - page.origin.z;
        for (int j = 0; j < room.depth; j++) for (int i = west; i <= east; i++) {
            if (!caseAt(i, j) && !aisle(i, j)) continue;
            if (x + i < 0 || x + i >= page.width || z + j < 0 || z + j >= page.depth) continue;
            for (int k = 0; k <= 2; k++) {
                int y = room.y + k - page.origin.y;
                if (y < 0 || y >= page.height) continue;
                Cell cell = page.at(x + i, y, z + j);
                if (k == 0 ? !CampusDeck.support(cell)
                    : cell != Cell.AIR && (!caseAt(i, j) || cell != target(i - left, k))) return false;
            }
        }
        return true;
    }

    // At most 22 * 2 * 3 approach samples, 6 * 6 * 3 aisle samples and an 8 * 3 * 4 case with margin.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        boolean[] placed = new boolean[2 * span];
        for (int j = 0; j < room.depth; j++) for (int i = west; i <= east; i++) {
            boolean path = aisle(i, j), bed = caseAt(i, j);
            boolean rim = Math.abs(j - row) <= 1 && i >= left - 1 && i <= left + span;
            if (!path && !rim) continue;
            for (int k = 0; k <= (rim ? 3 : 2); k++) {
                Pos pos = new Pos(wall.plan.dimension, wall.x + i, room.y + k, wall.z + j);
                int code = read.applyAsInt(pos);
                if (compare && code != wall.snapshot(pos)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
                if (k == 0) {
                    if ((path || bed) && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                } else if (k <= 2) {
                    if (path && cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
                    if (bed) {
                        int index = (k - 1) * span + i - left;
                        if (cell == wall.points.get(index).target) placed[index] = true;
                        else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
                    }
                }
            }
        }
        for (int n = 0; n < placed.length; n++) {
            int index = (first + n) % placed.length;
            if (placed[index]) bill.done++;
            else {
                Point point = wall.points.get(index);
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }
}
