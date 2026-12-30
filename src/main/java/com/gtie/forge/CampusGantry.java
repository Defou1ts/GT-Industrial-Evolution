package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.Survey.Cell;

/** The west hall's static travelling bridge. Across 2 and 3 are the door aisle, 4 is a spare service lane. */
final class CampusGantry {

    static final int SPAN = 6;
    final boolean west;
    final int offset, length, beam;
    final Part room;
    final Cell masonry;

    static boolean fits(Room r) {
        int across = r.alongX() ? r.d : r.w;
        int center = r.alongX() ? r.access - r.z : r.access - 20 - r.x;
        return r.pinned() && center >= 3 && center <= across - 3 && (r.alongX() ? r.w : r.d) >= 7;
    }

    static boolean level(CampusFloors floors, int index) {
        int y = floors.get(index).y;
        if (y < floors.get(0).y || y > 252 || floors.get(index).height < 4) return false;
        for (int i = 0; i < floors.size(); i++) {
            int gap = floors.get(i).y - y;
            if (gap > 0 && gap < 4) return false;
        }
        return true;
    }

    CampusGantry(Part room) {
        this.room = room;
        Room r = room.roomData();
        west = r.alongX();
        offset = (west ? r.access - r.z : r.access - 20 - r.x) - 3;
        length = Math.min(11, (west ? r.w : r.d) - 1);
        beam = r.gantry == 1 ? 2 : length - 2;
        masonry = CampusFacade.finish(room.bay, room.slot).cell;
    }

    int x(int a, int b) {
        return west ? b : offset + a;
    }

    int z(int a, int b) {
        return west ? offset + a : b;
    }

    boolean contains(int i, int j) {
        int a = (west ? j : i) - offset, b = west ? i : j;
        return a >= 0 && a < SPAN && b >= 0 && b < length;
    }

    Cell target(int a, int b, int k) {
        if (a == 0 || a == SPAN - 1) {
            if (b == 1 || b == length - 1) return k == 3 ? Cell.GLOW : masonry;
            if (b > 1 && k == 3) return masonry;
        }
        if (b == beam) {
            if (k == 3) return a == 1 ? Cell.GLOW : masonry;
            if (a == 1) return k == 2 ? Cell.GLASS : Cell.GLOW;
        }
        return Cell.AIR;
    }

    // Columns first, then longitudinal rails, crossbeam and suspended cab. The two aisles stay clear below.
    void generate(CampusFacade wall) {
        for (int k = 1; k <= 3; k++) for (int b = 1; b < length; b++) {
            add(wall, 0, b, k);
            add(wall, SPAN - 1, b, k);
        }
        for (int a = 1; a < SPAN - 1; a++) add(wall, a, beam, 3);
        add(wall, 1, beam, 2);
        add(wall, 1, beam, 1);
    }

    private void add(CampusFacade wall, int a, int b, int k) {
        Cell cell = target(a, b, k);
        if (cell == Cell.AIR) return;
        Pos p = new Pos(wall.plan.dimension, wall.x + x(a, b), room.y + k, wall.z + z(a, b));
        wall.points.add(new Point(p, cell, Issue.FLOOR));
    }

    private int phase(CampusFacade wall, Point p) {
        int i = p.pos.x - wall.x, j = p.pos.z - wall.z;
        int a = (west ? j : i) - offset, b = west ? i : j;
        if (a == 0 || a == SPAN - 1) return b == 1 || b == length - 1 ? 1 : 2;
        return p.pos.y == room.y + 3 ? 3 : 4;
    }

    int next(CampusFacade wall, Bill full, int pass) {
        if (full == null || full.issue != Issue.CLEAR) return pass;
        int best = 5;
        for (Point p : full.missing) {
            int step = phase(wall, p);
            if (step > pass && step < best) best = step;
        }
        return best == 5 ? 0 : best;
    }

    Bill visible(CampusFacade wall, Bill full, int pass) {
        if (pass == 0 || full == null || full.issue != Issue.CLEAR) return full;
        Bill result = new Bill();
        for (Point p : wall.points) if (phase(wall, p) == pass) result.done++;
        for (Point p : full.missing) if (phase(wall, p) == pass) {
            result.missing.add(p);
            result.done--;
            if (p.target == Cell.GLASS) result.glass++;
            if (p.target == Cell.GLOW) result.lamps++;
        }
        return result;
    }

    boolean clear(CampusPlan plan, Survey page) {
        Pos o = page.origin;
        for (int a = 0; a < SPAN; a++) for (int b = 0; b < length; b++) {
            int i = plan.west + room.x + x(a, b) - o.x, j = plan.north + room.z + z(a, b) - o.z;
            if (i < 0 || j < 0 || i >= page.width || j >= page.depth) continue;
            for (int k = 0; k <= 3; k++) {
                int y = room.y + k - o.y;
                if (y < 0 || y >= page.height) continue;
                Cell actual = page.at(i, y, j);
                if (k == 0 ? !CampusDeck.support(actual) : actual != Cell.AIR && actual != target(a, b, k))
                    return false;
            }
        }
        return true;
    }

    // At most 8 x 13 x 4 = 416 distinct reads including the margin. An incomplete survey never reaches this pass.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill result = new Bill();
        boolean[] installed = new boolean[SPAN * length * 4];
        for (int a = -1; a <= SPAN; a++) for (int b = -1; b <= length; b++) {
            boolean outside = a < 0 || a >= SPAN || b < 0 || b >= length;
            for (int k = 0; k <= 3; k++) {
                Pos p = new Pos(wall.plan.dimension, wall.x + x(a, b), room.y + k, wall.z + z(a, b));
                int code = read.applyAsInt(p);
                if (compare && code != wall.snapshot(p)) return result.fail(Issue.RESCAN, p);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return result.fail(Issue.LOCK, p);
                if (outside && !(b == -1 && (a == 2 || a == 3))) continue;
                if (k == 0) {
                    if (!CampusDeck.support(cell)) return result.fail(Issue.SUPPORT, p);
                    continue;
                }
                if (outside && k == 3) continue;
                Cell want = outside ? Cell.AIR : target(a, b, k);
                if (cell == Cell.AIR) continue;
                if (want == Cell.AIR) return result.fail(Issue.HEIGHT, p);
                if (want != cell) return result.fail(Issue.FLOOR, p);
                installed[(a * length + b) * 4 + k] = true;
            }
        }
        for (Point point : wall.points) {
            int i = point.pos.x - wall.x, j = point.pos.z - wall.z;
            if (installed[(((west ? j : i) - offset) * length + (west ? i : j)) * 4 + point.pos.y - room.y])
                result.done++;
            else {
                result.missing.add(point);
                if (point.target == Cell.GLASS) result.glass++;
                if (point.target == Cell.GLOW) result.lamps++;
            }
        }
        return result;
    }
}
