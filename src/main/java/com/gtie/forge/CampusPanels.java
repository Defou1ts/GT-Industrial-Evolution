package com.gtie.forge;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.Survey.Cell;

/** One proposal over the existing four flags. Counts are design quantities, never installed credits. */
final class CampusPanels {

    final CampusLayout layout;
    final Part room;
    final int x, z;
    final PlatformDraft.Finish material;
    final int[] first = new int[4], last = new int[4], delta = new int[4];
    private final boolean[] exposed = new boolean[4];
    private final boolean clear;
    private final Cell[] base, flipped;
    int glass, solids, lamps, selected, mask, column = -1, rise;
    boolean after;

    static boolean eligible(Part p) {
        return p != null && p.room() && p.level == 0 && p.height >= 3 && p.bay != null && p.bay.frontage();
    }

    CampusPanels(CampusLayout layout, Part room, int section) {
        if (!eligible(room) || !layout.parts.contains(room)) throw new IllegalArgumentException("Missing frontage");
        this.layout = layout;
        this.room = room;
        x = layout.plan.west + CampusAvenue.insideX(room);
        z = layout.plan.north + room.z;
        material = CampusFacade.finish(room.bay, room.slot);
        clear = layout.clearSlot(room.bay, room.slot);
        base = new Cell[room.depth * (room.height - 1)];
        flipped = new Cell[base.length];
        CampusAvenue street = new CampusAvenue(layout);
        for (int i = 0; i < 4; i++) {
            exposed[i] = street.available(room, i);
            first[i] = room.depth;
        }
        for (int j = 0; j < room.depth; j++) {
            int p = panel(j);
            first[p] = Math.min(first[p], j);
            last[p] = j;
            for (int k = 1; k < room.height; k++) {
                int index = (k - 1) * room.depth + j;
                boolean glazed = room.roomData()
                    .glass(p);
                Cell cell = base[index] = CampusFacade.front(room, j, k, material.cell, glazed);
                flipped[index] = CampusFacade.front(room, j, k, material.cell, !glazed);
                if (cell == Cell.GLASS) glass++;
                if (cell == Cell.GLOW) lamps++;
                if (cell == material.cell) solids++;
                if (cell != flipped[index]) delta[p] += cell == Cell.GLASS ? -1 : 1;
            }
        }
        if (section < 0 || section >= 4) {
            for (int i = 0; i < 4; i++) if (exposed[i] && delta[i] != 0) {
                section = i;
                break;
            }
        }
        select(section < 0 || section >= 4 ? 0 : section);
    }

    CampusFacade course(Survey page, int phase) {
        if (mask != 0 || layout.plan.revision <= 0 || layout.plan.floors.get(0) == null || !layout.plan.contains(page))
            return null;
        Bay saved = CampusRooms.layout(layout.plan.floors, room.bay.id);
        if (!room.bay.same(saved) || layout.floors.get(0) != layout.plan.floors.get(0)) return null;
        return CampusFacade.select(layout.plan, page, new CampusFacade.Choice(room.bay.id, room.slot, phase, material));
    }

    int phase() {
        return column < 0 ? 0 : (rise - 1) / CampusFacade.BAND;
    }

    Part neighbour(Part preferred) {
        // Reuse the pair editor's access and distance checks, including after undo.
        for (Part p : new CampusPair(layout, room).neighbours)
            if (eligible(p) && (preferred == null || p.bay.id == preferred.bay.id && p.slot == preferred.slot))
                return p;
        return null;
    }

    int panel(int j) {
        return CampusFacade.panel(j, room.depth);
    }

    Cell cell(int j, int k, int changes) {
        Cell[] surface = (changes & (1 << panel(j))) == 0 ? base : flipped;
        return surface[(k - 1) * room.depth + j];
    }

    int difference() {
        int n = 0;
        for (int i = 0; i < 4; i++) if (marked(i)) n += delta[i];
        return n;
    }

    boolean marked(int i) {
        return (mask & (1 << i)) != 0;
    }

    boolean select(int i) {
        if (i < 0 || i >= 4) return false;
        selected = i;
        column = -1;
        return true;
    }

    String reason(int i) {
        if (room.roomData()
            .pinned()) return "panePinned";
        if (!clear || !exposed[i]) return "paneHidden";
        if (delta[i] == 0) return "paneFixed";
        return null;
    }

    boolean toggle() {
        if (reason(selected) != null) return false;
        mask ^= 1 << selected;
        after = mask != 0;
        return true;
    }

    CampusFloors proposal(CampusLayout current) {
        if (mask == 0 || (mask & ~15) != 0 || current != layout) return null;
        int id = room.bay.id;
        Bay bay = room.bay;
        if (!CampusRooms.layout(current.floors, id)
            .same(bay)) return null;
        for (int i = 0; i < 4; i++) if (marked(i)) {
            if (reason(i) != null) return null;
            Change edit = bay.window(room.slot, i);
            if (edit.bay == null) return null;
            bay = edit.bay;
        }
        return current.floors.patch(id, bay.same(CampusRooms.generated(current.floors, id)) ? null : bay);
    }

    // Left to right when facing the west wall is south to north.
    int order(int i, int width) {
        return room.bay.id == 30 ? width - 1 - i : i;
    }

    int left(int j) {
        return 6 + 184 * j / room.depth;
    }

    int top(int k) {
        return 38 + (room.height - 1 - k) * 82 / (room.height - 1);
    }

    boolean pick(double u, double v) {
        if (u < 6 || u >= 190 || v < 26 || v >= 120) return false;
        int i = 0;
        while (i + 1 < room.depth && left(i + 1) <= u) i++;
        int j = order(i, room.depth);
        select(panel(j));
        if (v >= 38) {
            column = j;
            rise = room.height - 1;
            while (rise > 1 && top(rise - 1) <= v) rise--;
        }
        return true;
    }

    static int elevation(Part p, double u, double v) {
        if (!eligible(p)) return -1;
        double unit = Math.min(172.0 / p.depth, 108.0 / p.height);
        double j = (u - 98) / (p.bay.id == 30 ? -unit : unit) + p.depth * .5;
        if (j < 0 || j >= p.depth || Math.abs(v - 78) >= unit * p.height * .5) return -1;
        return CampusFacade.panel((int) j, p.depth);
    }
}
