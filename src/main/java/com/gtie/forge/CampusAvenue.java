package com.gtie.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Room;

/** The main south approach in project coordinates. Only reads the current layout and its existing snapshot. */
final class CampusAvenue {

    static final int SOUTH = 143, NORTH = 84, GATE = 95, POOLS = 118;
    final CampusLayout layout;
    final List<Part> fronts = new ArrayList<>(8);
    final List<Part> features = new ArrayList<>();
    final int floor, height;
    final boolean arch;
    final int stop, missing;
    final boolean[] unseen = new boolean[SOUTH - NORTH + 1];
    final boolean[] blocked = new boolean[SOUTH - NORTH + 1];
    int z = SOUTH, section, selected;
    boolean closeUp;
    CampusStair stairs;

    CampusAvenue(CampusLayout layout) {
        this.layout = layout;
        floor = layout.floors.get(0).y;
        height = layout.floors.get(0).height;
        int gap = 256 - floor;
        for (int i : layout.order) {
            int above = layout.floors.get(i).y - floor;
            if (above > 0) gap = Math.min(gap, above);
        }
        // Three central lanes, two blocks of headroom. Unknown cells never earn a verified row.
        int first = -1, unknown = 0;
        for (int row = SOUTH; row >= NORTH; row--) {
            Part passage = space(71, row, 3, 1, 2);
            Review scan = layout.review(passage);
            int i = SOUTH - row;
            unseen[i] = scan.missing > 0;
            if (unseen[i]) unknown++;
            blocked[i] = gap < 3 || layout.protectedArea(passage) || scan.solid > 0;
            if (first < 0 && blocked[i]) first = row;
        }
        stop = first;
        missing = unknown;
        // The piers flank the existing five-wide avenue. Never decorate above a protected site.
        Part portal = space(68, GATE - 1, 9, 2, Math.min(height, 10) - 1);
        arch = height >= 4 && !layout.protectedArea(portal) && layout.review(portal).solid == 0;
        for (Part p : layout.parts) {
            if (p.kind == Kind.WALK && p.z <= 84 && p.y >= floor
                || p.level == 0 && (p.kind == Kind.CORE || p.kind == Kind.POST)) {
                features.add(p);
                continue;
            }
            if (p.level != 0) continue;
            if (p.bay != null && p.bay.frontage() && p.room()) fronts.add(p);
            if (p.kind == Kind.POND || p.kind == Kind.ACCESS && p.bay.frontage()) features.add(p);
        }
        // Painter order. A set-back workshop can only be edited through exposed sections.
        fronts.sort(
            Comparator.comparingInt(CampusAvenue::setback)
                .reversed());
        if (!choose(30)) choose(31);
    }

    private Part space(int x, int row, int width, int depth, int h) {
        return new Part(Kind.WAY, 7, 0, 0, x, row, width, depth, floor + 1, h);
    }

    static int wall(Part p) {
        return p.bay.id == 30 ? p.x + p.width : p.x;
    }

    private static int setback(Part p) {
        return Math.abs(wall(p) * 2 - 145);
    }

    static int door(Part part) {
        Room r = part.roomData();
        if (!r.pinned() || !r.alongX()) return -1;
        return part.bay.north + r.access;
    }

    boolean available(Part p, int panel) {
        double middle = p.z + (panel + .5) * p.depth / 4;
        for (Part other : fronts) if (other.bay.id == p.bay.id && setback(other) < setback(p)
            && other.z <= middle
            && middle < other.z + other.depth) return false;
        return true;
    }

    Part current() {
        return fronts.isEmpty() ? null : fronts.get(selected);
    }

    boolean choose(int id) {
        for (int i = fronts.size() - 1; i >= 0; i--) {
            Part p = fronts.get(i);
            if (p.bay.id != id) continue;
            for (int j = 0; j < 4; j++) if (available(p, j)) {
                selected = i;
                section = j;
                return true;
            }
        }
        return false;
    }

    void next(int delta) {
        int size = fronts.size() * 4;
        for (int i = 1; i <= size; i++) {
            int index = Math.floorMod(selected * 4 + section + delta * i, size);
            if (available(fronts.get(index / 4), index % 4)) {
                selected = index / 4;
                section = index % 4;
                return;
            }
        }
    }

    void restore(CampusAvenue previous) {
        z = Math.max(limit(), previous.z);
        Part part = previous.current();
        if (part == null) return;
        for (int i = 0; i < fronts.size(); i++) {
            Part p = fronts.get(i);
            if (p.bay.id == part.bay.id && p.slot == part.slot && available(p, previous.section)) {
                selected = i;
                section = previous.section;
                closeUp = previous.closeUp;
                return;
            }
        }
    }

    int limit() {
        return Math.min(SOUTH, Math.max(NORTH, stop + 1));
    }

    boolean climb() {
        move(NORTH);
        if (stop < 0) stairs = new CampusStair(layout, false);
        return true;
    }

    boolean move(int target) {
        stairs = null;
        z = Math.max(limit(), Math.min(target, SOUTH));
        closeUp = false;
        return true;
    }
}
