package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** The two centre rows stay open. The optional stair uses one more row for its rear guard. */
final class CampusTerrace {

    static final int COUNT = 36;
    final int left, middle, side, firstRow, endRow;
    final boolean stepped;
    private final Cell masonry;
    private final Map<Pos, Integer> indices = new HashMap<>();

    CampusTerrace(Part room) {
        left = (room.bay.q & 1) == 0 ? room.width : -4;
        middle = room.depth / 2;
        side = room.roomData()
            .cascade();
        stepped = room.roomData()
            .stepped();
        firstRow = middle - (stepped && side == 2 ? 5 : 4);
        endRow = middle + (stepped && side == 1 ? 5 : 4);
        masonry = CampusFacade.finish(room.bay, room.slot).cell;
    }

    // The last stair and the landing need two clear cells above the second course.
    // A floor at +4 is legal only if neither an upper room nor its access occupies that opening.
    static boolean headroom(CampusFloors floors, CampusRooms.Bay bay, CampusRooms.Room room) {
        int y = floors.get(0).y;
        if (room.stepped() && y > 251) return false;
        for (int i = 1; i < floors.size(); i++) {
            int gap = floors.get(i).y - y;
            if (gap == 3) return false;
            if (!room.stepped() || gap != 4) continue;
            CampusRooms.Room area = room.landing(bay.q);
            int x = area.x + 1, z = room.z + room.d / 2 + (room.cascade() == 1 ? 2 : -4);
            // The two outer upper bays are occupied by the fixed raised garden.
            if ((bay.q & 1) != 0) return false;
            CampusRooms.Room opening = new CampusRooms.Room(x, z, 2, 2, 0, 0);
            CampusRooms.Bay above = CampusRooms.layout(floors, i * 36 + bay.id);
            for (int slot = 0; slot < above.size(); slot++) {
                CampusRooms.Room path = above.entrance(slot)
                    .lane(above.q, above.curb());
                if (above.room(slot)
                    .overlaps(opening) || path != null && path.overlaps(opening)) return false;
            }
        }
        return true;
    }

    static Part footprint(Part room) {
        CampusRooms.Room area = room.roomData()
            .landing(room.bay.q);
        return new Part(
            Kind.ACCESS,
            room.district,
            room.level,
            room.number,
            room.bay.left + area.x,
            room.bay.north + area.z,
            area.w,
            area.d,
            room.y,
            room.roomData()
                .stepped() ? 5 : 4);
    }

    boolean contains(int i, int j) {
        return i >= left && i < left + 4 && j >= firstRow && j < endRow;
    }

    int row(boolean cascade, int step) {
        return (side == 1) == cascade ? middle - 2 - step : middle + 1 + step;
    }

    Cell stair() {
        return side == 1 ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH;
    }

    int top(int i, int j) {
        return stepped && (i == left + 1 || i == left + 2) && (j == row(false, 1) || j == row(false, 2)) ? 4 : 3;
    }

    private Cell lookout(boolean edge, int step, int rise) {
        if (step == 3) {
            if (rise == 1) return masonry;
            return edge ? rise == 2 ? Cell.GLOW : Cell.HEDGE : Cell.GLASS;
        }
        int course = step == 0 ? 1 : 2;
        if (rise < course) return masonry;
        if (rise == course) return edge || step == 2 ? masonry : stair();
        if (!edge || rise > course + 1) return Cell.AIR;
        return step == 2 ? Cell.HEDGE : Cell.GLASS;
    }

    // Rows count away from the clear path. Empty recesses are required air, never a water placement.
    Cell target(int i, int j, int rise) {
        int step = j < middle ? middle - 2 - j : j - middle - 1;
        boolean end = i == left || i == left + 3;
        if (step < 0 || rise > 3) return Cell.AIR;
        if ((j < middle) == (side == 1)) {
            if (step == 0) return rise == 1 ? Cell.GLASS : Cell.AIR;
            if (step == 1) return !end || rise == 3 ? Cell.AIR : rise == 1 ? masonry : Cell.HEDGE;
            if (rise == 3 && end) return Cell.GLOW;
            return rise == 2 && !end ? Cell.GLASS : masonry;
        }
        if (stepped) return lookout(end, step, rise);
        if (rise == 1) return step == 2 && !end ? Cell.GLASS : masonry;
        if (rise == 2 && step == 2) return end ? Cell.HEDGE : Cell.GLASS;
        return Cell.AIR;
    }

    int total() {
        return stepped ? 58 : COUNT;
    }

    int count(Cell cell) {
        int total = 0;
        for (int i = left; i < left + 4; i++)
            for (int j = firstRow; j < endRow; j++) for (int k = 1; k <= 3; k++) if (target(i, j, k) == cell) total++;
        return total;
    }

    void generate(CampusFacade wall) {
        // Finish each course from the pool to the outlook before moving up.
        for (int k = 1; k <= 3; k++)
            for (int wing = 0; wing < 2; wing++) for (int step = 0; step < (stepped && wing == 1 ? 4 : 3); step++) {
                int j = row(wing == 0, step);
                for (int i = left; i < left + 4; i++) {
                    Cell cell = target(i, j, k);
                    if (cell == Cell.AIR) continue;
                    Pos pos = new Pos(wall.plan.dimension, wall.x + i, wall.room.y + k, wall.z + j);
                    indices.put(pos, wall.points.size());
                    wall.points.add(new Point(pos, cell, cell == stair() ? Issue.STEP : Issue.FLOOR));
                }
            }
    }

    Integer index(Pos pos) {
        return indices.get(pos);
    }
}
