package com.gtie.forge;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

/** A display filter on one checked frontage band. Never restrict the survey, doorway checks or live reads. */
final class CampusPaneScope {

    final CampusFacade wall;
    private final int[] total = new int[4], glass = new int[4], lamps = new int[4];
    private int section;

    CampusPaneScope(CampusFacade wall, int section) {
        if (wall.choice.section != CampusFacade.Section.FRONT || section < 0 || section >= 4)
            throw new IllegalArgumentException("Not a frontage panel");
        this.wall = wall;
        this.section = section;
        for (Point p : wall.points) {
            int i = index(p.pos);
            total[i]++;
            if (p.target == Cell.GLASS) glass[i]++;
            if (p.target == Cell.GLOW) lamps[i]++;
        }
    }

    int index(Pos pos) {
        int j = pos.z - wall.z;
        return j < 0 || j >= wall.room.depth ? -1 : CampusFacade.panel(j, wall.room.depth);
    }

    int section() {
        return section;
    }

    int amount(Cell material) {
        if (material == Cell.GLASS) return glass[section];
        if (material == Cell.GLOW) return lamps[section];
        return total[section] - glass[section] - lamps[section];
    }

    boolean pending(Bill full) {
        if (full == null || full.issue != Issue.CLEAR) return false;
        for (Point p : full.missing) if (section < 0 || index(p.pos) == section) return true;
        return false;
    }

    // Cycle unfinished panels in world Z order, with the complete checked band between passes.
    void next(Bill full) {
        if (full == null || full.issue != Issue.CLEAR) return;
        int next = 4;
        for (Point p : full.missing) {
            int i = index(p.pos);
            if (i > section && i < next) next = i;
        }
        section = next == 4 ? -1 : next;
    }

    Bill visible(Bill full) {
        if (full == null || full.issue != Issue.CLEAR || section < 0) return full;
        Bill shown = new Bill();
        for (Point p : full.missing) {
            if (index(p.pos) != section) continue;
            shown.missing.add(p);
            if (p.target == Cell.GLASS) shown.glass++;
            if (p.target == Cell.GLOW) shown.lamps++;
        }
        shown.done = total[section] - shown.missing.size();
        return shown;
    }
}
