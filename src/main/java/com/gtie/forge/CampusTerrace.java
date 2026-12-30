package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** One 4 by 8 landing in the setback. The middle two rows belong to the existing street approach. */
final class CampusTerrace {

    static final int COUNT = 36;
    final int left, middle, side;
    private final Cell masonry;
    private final Map<Pos, Integer> indices = new HashMap<>();

    CampusTerrace(Part room) {
        left = (room.bay.q & 1) == 0 ? room.width : -4;
        middle = room.depth / 2;
        side = room.roomData().terrace;
        masonry = CampusFacade.finish(room.bay, room.slot).cell;
    }

    static boolean headroom(CampusFloors floors) {
        int y = floors.get(0).y;
        for (int i = 1; i < floors.size(); i++) if (floors.get(i).y == y + 3) return false;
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
            4);
    }

    boolean contains(int i, int j) {
        return i >= left && i < left + 4 && j >= middle - 4 && j < middle + 4;
    }

    int row(boolean cascade, int step) {
        return (side == 1) == cascade ? middle - 2 - step : middle + 1 + step;
    }

    // Rows count away from the clear path. Empty recesses are required air, never a water placement.
    Cell target(int i, int j, int rise) {
        int step = j < middle ? middle - 2 - j : j - middle - 1;
        boolean end = i == left || i == left + 3;
        if (step < 0) return Cell.AIR;
        if ((j < middle) == (side == 1)) {
            if (step == 0) return rise == 1 ? Cell.GLASS : Cell.AIR;
            if (step == 1) return !end || rise == 3 ? Cell.AIR : rise == 1 ? masonry : Cell.HEDGE;
            if (rise == 3 && end) return Cell.GLOW;
            return rise == 2 && !end ? Cell.GLASS : masonry;
        }
        if (rise == 1) return step == 2 && !end ? Cell.GLASS : masonry;
        if (rise == 2 && step == 2) return end ? Cell.HEDGE : Cell.GLASS;
        return Cell.AIR;
    }

    int count(Cell cell) {
        int total = 0;
        for (int i = left; i < left + 4; i++) for (int j = middle - 4; j < middle + 4; j++)
            for (int k = 1; k <= 3; k++) if (target(i, j, k) == cell) total++;
        return total;
    }

    void generate(CampusFacade wall) {
        // Finish each course from the pool to the outlook before moving up.
        for (int k = 1; k <= 3; k++) for (int wing = 0; wing < 2; wing++) for (int step = 0; step < 3; step++) {
            int j = row(wing == 0, step);
            for (int i = left; i < left + 4; i++) {
                Cell cell = target(i, j, k);
                if (cell == Cell.AIR) continue;
                Pos pos = new Pos(wall.plan.dimension, wall.x + i, wall.room.y + k, wall.z + j);
                indices.put(pos, wall.points.size());
                wall.points.add(new Point(pos, cell, Issue.FLOOR));
            }
        }
    }

    Integer index(Pos pos) {
        return indices.get(pos);
    }
}
