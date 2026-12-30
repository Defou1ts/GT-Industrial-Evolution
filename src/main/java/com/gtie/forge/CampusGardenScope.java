package com.gtie.forge;

import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

/** Local focus only. The complete terrace is inspected on every live refresh. */
final class CampusGardenScope {

    private final CampusFacade wall;
    private int sector = -1;
    private int height = -1;

    CampusGardenScope(CampusFacade wall) {
        if (!wall.choice.landing()) throw new IllegalArgumentException();
        this.wall = wall;
    }

    int sector() {
        return sector;
    }

    int height() {
        return height;
    }

    private int sector(Point point) {
        return wall.plan.sector(point.pos.x, point.pos.z);
    }

    // Skip completed intersections. A pass through all remaining choices always returns to the full axis.
    void next(Bill full, boolean bySector) {
        if (full == null || full.issue != Issue.CLEAR) return;
        int current = bySector ? sector : height;
        int next = Integer.MAX_VALUE;
        for (Point p : full.missing) {
            int area = sector(p);
            if (bySector ? height >= 0 && p.pos.y != height : sector >= 0 && area != sector) continue;
            int value = bySector ? area : p.pos.y;
            if (value > current && value < next) next = value;
        }
        if (next == Integer.MAX_VALUE) next = -1;
        if (bySector) sector = next;
        else height = next;
    }

    private boolean includes(Point point) {
        return (sector < 0 || sector == sector(point)) && (height < 0 || height == point.pos.y);
    }

    Bill visible(Bill full) {
        if (full == null || full.issue != Issue.CLEAR || sector < 0 && height < 0) return full;
        Bill result = new Bill();
        for (Point point : wall.points) if (includes(point)) result.done++;
        for (Point point : full.missing) {
            if (!includes(point)) continue;
            result.missing.add(point);
            result.done--;
            if (point.target == Cell.GLASS) result.glass++;
            if (point.target == Cell.GLOW) result.lamps++;
            if (point.stair()) result.steps++;
        }
        return result;
    }
}
