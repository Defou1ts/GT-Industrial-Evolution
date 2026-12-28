package com.gtie.forge;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** Add just the selected workshop to a fresh paving design. One index per physical block. */
final class CampusRim {

    static final int MAX = 76 * (CampusFloors.MAX_HEIGHT - 1) + 18 * 18;
    // Eight 76-block rings, up to 324 roof tiles, 76 supports at the seam and the live GT anchor.
    private static final int ROWS = 8;
    final Part room;
    final int start, layers, pages;
    final BitSet[] seams;
    private final int[] offsets;
    int layer;

    private CampusRim(Part room, int start, int layer) {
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
        return branch == Branch.HALL_ONE || branch == Branch.HALL_TWO || branch == Branch.HALL_THREE;
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, int address, Branch hall, int layer) {
        if (!hall(hall) || !hall.validPaving(address)) return null;
        CampusSpan span = CampusPaving.design(journey, side, finish, address);
        if (span == null) return null;
        CampusJourney selected = hall == Branch.HALL_ONE ? journey
            : hall == Branch.HALL_TWO ? span.pair.other : span.pair.third;
        Part room = selected.street.approach.room;
        CampusLayout layout = journey.street.layout;
        if (room.height < 3 || room.height > CampusFloors.MAX_HEIGHT || room.y + room.height > 256) return null;
        CampusRim rim = new CampusRim(room, span.pads.size(), layer);
        if (layer < 1 || layer > rim.layers) return null;
        CampusFacade wall = CampusFloorBill.facade(layout, room);
        if (wall == null || !CampusAvenue.entrance(room)
            .alongX() || wall.door < 1 || wall.door >= room.depth) return null;
        Map<Pos, Integer> index = new HashMap<>();
        for (int i = 0; i < rim.start; i++) index.put(span.pads.get(i).pos, i);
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
        span.rim = rim;
        span.branch = hall;
        return span;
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
        return layers == room.height && i >= offsets[layers];
    }

    int y() {
        return room.y + Math.min(room.height - 1, layer);
    }

    int step(int delta) {
        return 1 + Math.floorMod(layer - 1 + delta, layers);
    }
}
