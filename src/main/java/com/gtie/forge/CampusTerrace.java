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
    // Stair and elbow (4), glass span (4), second landing (2), end rail (1).
    static final int BRIDGE_WIDTH = 11;
    final int left, middle, side, firstRow, endRow, outward;
    final boolean stepped, bridge, through;
    private final Cell masonry;
    private int[] totals;
    private final Map<Pos, Integer> indices = new HashMap<>();

    CampusTerrace(Part room) {
        left = (room.bay.q & 1) == 0 ? room.width : -4;
        middle = room.depth / 2;
        side = room.roomData()
            .cascade();
        stepped = room.roomData()
            .stepped();
        bridge = room.roomData()
            .bridged();
        through = room.roomData()
            .through();
        outward = (room.bay.q & 1) == 0 ? 1 : -1;
        int reach = bridge ? 6 : stepped ? 5 : 4;
        firstRow = middle - (side == 2 ? reach : 4);
        endRow = middle + (side == 1 ? reach : 4);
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
            // Include the extra row around the corner but keep both head cells clear along the stair.
            if (room.bridged() && room.cascade() == 2) z--;
            CampusRooms.Room opening = new CampusRooms.Room(
                x,
                z,
                room.bridged() ? BRIDGE_WIDTH - 2 : 2,
                room.bridged() ? 3 : 2,
                0,
                0);
            CampusRooms.Bay above = CampusRooms.layout(floors, i * 36 + bay.id);
            for (int slot = 0; slot < above.size(); slot++) {
                CampusRooms.Room path = above.entrance(slot)
                    .lane(above.q, above.curb());
                CampusRooms.Room upper = above.room(slot);
                if (upper.overlaps(opening) || path != null && path.overlaps(opening)) return false;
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

    int width() {
        return bridge ? BRIDGE_WIDTH : 4;
    }

    // Column numbers always increase away from the room, also on west-facing terraces.
    int column(int i) {
        return outward > 0 ? i - left : left + 3 - i;
    }

    int localX(int column) {
        return outward > 0 ? left + column : left + 3 - column;
    }

    boolean contains(int i, int j) {
        int n = column(i);
        if (n < 0 || n >= width() || j < firstRow || j >= endRow) return false;
        if (through && (j == middle || j == middle - 1 || n >= 7 && j == row(false, 0))) return true;
        return n < 4 || (side == 1 ? j >= middle + 2 : j < middle - 2);
    }

    int row(boolean cascade, int step) {
        return (side == 1) == cascade ? middle - 2 - step : middle + 1 + step;
    }

    Cell stair() {
        return side == 1 ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH;
    }

    int top(int i, int j) {
        int n = column(i);
        if (bridge && n > 0 && n < BRIDGE_WIDTH - 1 && (j == row(false, 2) || j == row(false, 3))) return 4;
        boolean lane = n == 1 || n == 2 || through && (n == 8 || n == 9);
        return stepped && lane && (j == row(false, 1) || j == row(false, 2)) ? 4 : 3;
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

    private Cell bridgeBlock(int n, int step, int rise) {
        // The outer rail of the stair opens onto the deck. Keep the inner planter.
        if (n < 4 && step < 2) return lookout(n == 0 || n == 3, step, rise);
        // Both flights rise away from the avenue. The walker descends the second one facing back.
        if (through && n >= 7 && step < 2) return lookout(n == 7 || n == 10, step, rise);
        boolean rail = step == 4 || n == 0 || n == BRIDGE_WIDTH - 1 || step == 1;
        boolean span = n >= 4 && n < 8;
        if (rise == 1) return span ? Cell.AIR : masonry;
        boolean lamp = rail && (n == 0 || n == 3 || n == 8 || n == BRIDGE_WIDTH - 1);
        if (rise == 2) return lamp ? Cell.GLOW : span ? Cell.GLASS : masonry;
        if (!rail) return Cell.AIR;
        return lamp ? Cell.HEDGE : Cell.GLASS;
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
        if (bridge) return bridgeBlock(column(i), step, rise);
        if (stepped) return lookout(end, step, rise);
        if (rise == 1) return step == 2 && !end ? Cell.GLASS : masonry;
        if (rise == 2 && step == 2) return end ? Cell.HEDGE : Cell.GLASS;
        return Cell.AIR;
    }

    // The bill can be open for many frames. Count the small local shape once on demand.
    int total() {
        return count(null);
    }

    int count(Cell cell) {
        if (totals == null) {
            totals = new int[Cell.values().length + 1];
            for (int n = 0; n < width(); n++) {
                int i = localX(n);
                for (int j = firstRow; j < endRow; j++) {
                    if (!contains(i, j)) continue;
                    for (int k = 1; k <= 3; k++) {
                        Cell actual = target(i, j, k);
                        if (actual == Cell.AIR) continue;
                        totals[actual.ordinal()]++;
                        totals[totals.length - 1]++;
                    }
                }
            }
        }
        return totals[cell == null ? totals.length - 1 : cell.ordinal()];
    }

    String sectors(CampusPlan plan, Part room) {
        java.util.Set<String> labels = new java.util.LinkedHashSet<>();
        for (int j = firstRow; j < endRow; j++) for (int n = 0; n < width(); n++) {
            int i = localX(n);
            if (contains(i, j))
                labels.add(CampusPlan.label(plan.sector(plan.west + room.x + i, plan.north + room.z + j)));
        }
        return String.join(" ", labels);
    }

    void generate(CampusFacade wall) {
        // Finish each course from the pool to the outlook before moving up.
        for (int k = 1; k <= 3; k++) for (int wing = 0; wing < 2; wing++)
            for (int step = 0; step < (stepped && wing == 1 ? bridge ? 5 : 4 : 3); step++) {
                int j = row(wing == 0, step);
                for (int n = 0; n < width(); n++) {
                    int i = bridge ? localX(n) : left + n;
                    if (!contains(i, j)) continue;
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
