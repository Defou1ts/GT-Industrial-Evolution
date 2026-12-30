package com.gtie.forge;

import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

/** Local focus only. The complete terrace or balcony is inspected on every live refresh. */
final class CampusGardenScope {

    private final CampusFacade wall;
    private int sector = -1;
    private int height = -1;
    private int part = -1;

    // Assign every target once, including each rail at the joint of a flight and the glass span.
    private static final String[] PARTS = { "nearEntry", "deckSpan", "farEntry", "cascade" };

    CampusGardenScope(CampusFacade wall) {
        if (!wall.choice.landing() && wall.lookout == null) throw new IllegalArgumentException();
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

    boolean hasParts() {
        return wall.bed != null && wall.bed.terrace.through;
    }

    String partKey() {
        return part < 0 ? "loopAll" : PARTS[part];
    }

    private int part(Point p) {
        CampusTerrace t = wall.bed.terrace;
        if ((p.pos.z - wall.z < t.middle) == (t.side == 1)) return 3;
        int column = t.column(p.pos.x - wall.x);
        if (column < 4) return 0;
        if (column == 7 && (p.pos.z - wall.z == t.row(false, 0) || p.pos.z - wall.z == t.row(false, 1))) return 2;
        return column < 8 ? 1 : 2;
    }

    private boolean matchesPart(Point p) {
        return part < 0 || part == part(p);
    }

    void nextPart(Bill full) {
        if (!hasParts() || full == null || full.issue != Issue.CLEAR) return;
        int next = PARTS.length;
        for (Point p : full.missing) {
            if (sector >= 0 && sector(p) != sector || height >= 0 && p.pos.y != height) continue;
            int value = part(p);
            if (value > part && value < next) next = value;
        }
        part = next == PARTS.length ? -1 : next;
    }

    // Skip completed intersections. A pass through all remaining choices always returns to the full axis.
    void next(Bill full, boolean bySector) {
        if (full == null || full.issue != Issue.CLEAR) return;
        int current = bySector ? sector : height;
        int next = Integer.MAX_VALUE;
        for (Point p : full.missing) {
            if (!matchesPart(p)) continue;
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
        return matchesPart(point) && (sector < 0 || sector == sector(point)) && (height < 0 || height == point.pos.y);
    }

    Bill visible(Bill full) {
        if (full == null || full.issue != Issue.CLEAR || sector < 0 && height < 0 && part < 0) return full;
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
