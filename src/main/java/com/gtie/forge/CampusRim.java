package com.gtie.forge;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** Append selected workshops in door order to a fresh paving design. One index per physical block. */
final class CampusRim {

    static final int MAX = 76 * (CampusFloors.MAX_HEIGHT - 1) + 18 * 18;
    // Eight 76-block rings, up to 324 roof tiles, 76 supports at the seam and the live GT anchor.
    private static final int ROWS = 8;

    // A bill is independent of the active hall and course. Keep page boundaries
    // local to each hall so neither a seam nor a grant can straddle two rooms.
    static final class Group {

        final int mask, start;
        private final CampusRim[] members = new CampusRim[CampusPaving.HALLS.length];
        private final List<CampusRim> bands = new ArrayList<>();

        Group(int mask, int start) {
            this.mask = mask;
            this.start = start;
        }

        CampusRim member(Branch hall) {
            return hall(hall) ? members[Integer.numberOfTrailingZeros(bit(hall))] : null;
        }

        CampusRim owner(int index) {
            if (index >= start) for (CampusRim r : members) if (r != null && r.contains(index)) return r;
            return null;
        }

        int pages() {
            return bands.size();
        }

        int pageStart(int p) {
            CampusRim r = bands.get(p);
            return r.pageStart(p - r.firstPage);
        }

        int pageEnd(int p) {
            CampusRim r = bands.get(p);
            return r.pageEnd(p - r.firstPage);
        }

        BitSet seam(int p) {
            CampusRim r = bands.get(p);
            return r.seams[p - r.firstPage];
        }
    }

    enum Phase {

        ALL("rimBill"),
        WALL("wallShort"),
        ROOF("rimRoof");

        final String key;

        Phase(String key) {
            this.key = key;
        }

        Phase next() {
            return this == ALL ? WALL : this == WALL ? ROOF : ALL;
        }
    }

    /**
     * Cached by the view for one checked bill and sector. A hall can have
     * material left upstairs even when its current course is finished.
     */
    static final class Totals {

        final CampusSpan.Bill bill;
        final int scope;
        final Phase phase;
        final int[] need = new int[Cell.values().length];
        private final int[] owed = new int[CampusPaving.HALLS.length];
        private final int[] first = { -1, -1, -1, -1 };
        int total, missing, walk, floor, wall, roof;

        Totals(CampusSpan span, int scope) {
            this(span, scope, Phase.ALL);
        }

        Totals(CampusSpan span, int scope, Phase phase) {
            this(span, scope, phase, false);
        }

        Totals(CampusSpan span, int scope, Phase phase, boolean beforeLanding) {
            this.phase = phase;
            bill = span.bill;
            this.scope = scope;
            Group group = span.rim.group;
            for (int i = 0; i < span.pads.size(); i++) {
                Pad pad = span.pads.get(i);
                if (!pad.in(scope) || beforeLanding && pad.shared) continue;
                CampusRim owner = group.owner(i);
                boolean cap = owner != null && owner.infill(i);
                if (phase != Phase.ALL && (owner == null || cap != (phase == Phase.ROOF))) continue;
                total++;
                if (!bill.missing(i)) continue;
                missing++;
                need[pad.target.ordinal()]++;
                if (i < span.paving.walk) walk++;
                else if (i < group.start) floor++;
                else {
                    if (cap) roof++;
                    else wall++;
                    for (int n = 0; n < group.members.length; n++) if (group.members[n] == owner) {
                        if (owed[n]++ == 0) first[n] = i;
                        break;
                    }
                }
            }
        }

        int owed(int n) {
            return owed[n];
        }

        int first(int n) {
            return first[n];
        }
    }

    final Group group;
    private final int firstPage;
    final Part room;
    final int start, layers, pages;
    final BitSet[] seams;
    private final int[] offsets;
    int layer;

    private CampusRim(Group group, Part room, int start, int layer) {
        this.group = group;
        firstPage = group.pages();
        this.room = room;
        this.start = start;
        this.layer = layer;
        // At height three the two clear doorway cells reach the top. No lintel or cap.
        layers = layers(room);
        offsets = new int[layers + 2];
        pages = (room.height - 2) / ROWS + 1;
        seams = new BitSet[pages];
        for (int p = 0; p < pages; p++) seams[p] = new BitSet();
    }

    static int layers(Part room) {
        return room.height >= 4 ? room.height : room.height - 1;
    }

    static boolean hall(Branch branch) {
        return bit(branch) != 0;
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, int address, Branch hall, int layer) {
        return design(journey, side, finish, address, hall, layer, bit(hall));
    }

    static int bit(Branch hall) {
        for (int i = 0; i < CampusPaving.HALLS.length; i++) if (hall == CampusPaving.HALLS[i]) return 1 << i;
        return 0;
    }

    static boolean validMask(Branch hall, int address, int mask) {
        return (mask & bit(hall)) != 0 && hall.validPaving(address) && (mask >>> CampusFork.count(address)) == 0;
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, int address, Branch hall, int layer,
        int mask) {
        if (!validMask(hall, address, mask)) return null;
        CampusSpan span = CampusPaving.design(journey, side, finish, address);
        if (span == null) return null;
        Group group = new Group(mask, span.pads.size());
        Map<Pos, Integer> index = new HashMap<>();
        for (int i = 0; i < group.start; i++) index.put(span.pads.get(i).pos, i);
        CampusJourney[] doors = { journey, span.pair.other, span.pair.third, span.pair.fourth };
        for (int n = 0; n < doors.length; n++) {
            if ((mask & (1 << n)) == 0) continue;
            CampusRim r = append(
                span,
                index,
                group,
                doors[n].street.approach.room,
                CampusPaving.HALLS[n] == hall ? layer : 1);
            if (r == null) return null;
            group.members[n] = r;
            for (int p = 0; p < r.pages; p++) group.bands.add(r);
        }
        span.rim = group.member(hall);
        span.branch = hall;
        return span;
    }

    private static CampusRim append(CampusSpan span, Map<Pos, Integer> index, Group group, Part room, int layer) {
        CampusLayout layout = span.journey.street.layout;
        if (room.height < 3 || room.height > CampusFloors.MAX_HEIGHT || room.y + room.height > 256) return null;
        CampusRim rim = new CampusRim(group, room, span.pads.size(), layer);
        if (layer < 1 || layer > rim.layers) return null;
        CampusFacade wall = CampusFloorBill.facade(layout, room);
        if (wall == null || !CampusAvenue.entrance(room)
            .alongX() || wall.door < 1 || wall.door >= room.depth) return null;
        // The walk owns both clear heights throughout the doorway, one step inside and outside.
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 0; dz++) {
            Integer i = index.get(new Pos(layout.plan.dimension, wall.x + dx, room.y, wall.z + wall.door + dz));
            if (i == null || i >= span.paving.walk) return null;
        }
        CampusShell shell = new CampusShell(wall);
        for (int row = 1; row <= rim.layers; row++) {
            int first = span.pads.size();
            rim.offsets[row] = first;
            if (row == room.height) shell.roof((pos, cell) -> span.pads.add(new Pad(layout.plan, pos, cell)));
            else shell.walls(room.y + row, (pos, cell) -> span.pads.add(new Pad(layout.plan, pos, cell)));
            if (span.pads.size() == first || span.pads.size() - rim.start > MAX) return null;
            for (int i = first; i < span.pads.size(); i++) {
                Pad pad = span.pads.get(i);
                Pos at = pad.pos;
                if (pad.sector < 0 || pad.target == Cell.AIR || index.put(at, i) != null) return null;
                Integer base = index.get(new Pos(at.dimension, at.x, room.y, at.z));
                if (base == null || row <= 2 && base < span.paving.walk) return null;
                if ((row - 1) % ROWS == 0 && row < room.height) {
                    Integer below = index.get(pad.at(-1));
                    if (below == null) return null;
                    rim.seams[(row - 1) / ROWS].set(below);
                }
            }
        }
        rim.offsets[rim.layers + 1] = span.pads.size();
        return rim;
    }

    boolean contains(int i) {
        return i >= start && i < offsets[layers + 1];
    }

    int courseAt(int i) {
        if (!contains(i)) return -1;
        int row = 1;
        while (i >= offsets[row + 1]) row++;
        return row;
    }

    boolean selected(int i) {
        return i >= offsets[layer] && i < offsets[layer + 1];
    }

    int pageStart(int page) {
        return offsets[1 + ROWS * page];
    }

    int pageEnd(int page) {
        return page + 1 == pages ? offsets[layers + 1] : pageStart(page + 1);
    }

    boolean infill(int i) {
        return layers == room.height && i >= offsets[layers] && contains(i);
    }

    int y() {
        return room.y + Math.min(room.height - 1, layer);
    }

    int step(int delta) {
        return 1 + Math.floorMod(layer - 1 + delta, layers);
    }
}
