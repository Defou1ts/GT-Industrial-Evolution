package com.gtie.forge;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusSpan.Bill;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** A checked walk and the ground floors served by it. The two frontage bays each cover at most 20 x 20. */
final class CampusPaving {

    static final int MAX_FLOORS = 2 * 20 * 20;
    static final Branch[] ROWS = { Branch.PATH_ONLY, Branch.SILLS, Branch.EXTRA };
    static final Branch[] HALLS = { Branch.HALL_ONE, Branch.HALL_TWO, Branch.HALL_THREE, Branch.HALL_FOUR };
    final int walk;
    private final BitSet rooms = new BitSet();
    private final int[] ends = new int[HALLS.length];

    private CampusPaving(int walk) {
        this.walk = walk;
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, int address) {
        if (!CampusFork.connected(address)) return null;
        CampusSpan span = CampusFork.design(journey, side, finish, address);
        if (span == null) return null;
        CampusPaving paving = new CampusPaving(span.pads.size());
        Map<Pos, Integer> index = new HashMap<>();
        for (int i = 0; i < paving.walk; i++) index.put(span.pads.get(i).pos, i);
        CampusJourney[] doors = { journey, span.pair.other, span.pair.third, span.pair.fourth };
        for (int i = 0; i < doors.length; i++) {
            if (doors[i] == null) break;
            if (!paving.add(span, index, doors[i].street.approach.room)) return null;
            paving.ends[i] = span.pads.size();
        }
        span.paving = paving;
        return span;
    }

    private boolean add(CampusSpan span, Map<Pos, Integer> index, Part room) {
        CampusLayout layout = span.journey.street.layout;
        CampusPlan plan = layout.plan;
        if (layout.protectedArea(room) || room.width > 20
            || room.depth > 20
            || CampusService.hatch(false, room.y)
                .meets(room.x, room.z, room.width, room.depth)
            || CampusService.hatch(true, room.y)
                .meets(room.x, room.z, room.width, room.depth))
            return false;
        boolean seam = false;
        for (int z = 0; z < room.depth; z++) for (int x = 0; x < room.width; x++) {
            Pos p = new Pos(plan.dimension, plan.west + room.x + x, room.y, plan.north + room.z + z);
            Integer old = index.putIfAbsent(p, span.pads.size());
            if (old != null) {
                if (old >= walk || rooms.get(old) || span.pads.get(old).shared) return false;
                rooms.set(old);
                seam = true;
                continue;
            }
            Pad pad = new Pad(plan, p, -1);
            if (pad.sector < 0) return false;
            rooms.set(span.pads.size());
            span.pads.add(pad);
            if (!span.sectors.contains(pad.sector)) span.sectors.add(pad.sector);
        }
        return seam && rooms.cardinality() <= MAX_FLOORS;
    }

    Branch group(int i) {
        return i >= walk ? Branch.EXTRA : rooms.get(i) ? Branch.SILLS : Branch.PATH_ONLY;
    }

    boolean includes(int i, Branch branch) {
        if (branch == Branch.ROUTE) return i < walk;
        if (branch == Branch.ROOMS) return rooms.get(i);
        if (branch == Branch.HALL_ONE) return i >= walk && i < ends[0];
        if (branch == Branch.HALL_TWO) return i >= ends[0] && i < ends[1];
        if (branch == Branch.HALL_THREE) return i >= ends[1] && i < ends[2];
        if (branch == Branch.HALL_FOUR) return i >= ends[2] && i < ends[3];
        return group(i) == branch;
    }

    // The direct selector is always the same four rows, in A1..I9 order. Sector > can
    // move the window for a resized room which reaches more than four chunks.
    static final class Sections {

        final int[] gaps = new int[CampusPlan.COUNT];
        private final BitSet sectors = new BitSet();

        Sections(CampusSpan span) {
            for (int i = span.paving.walk; i < span.pads.size(); i++) if (span.includes(i, -1)) {
                int sector = span.pads.get(i).sector;
                sectors.set(sector);
                if (span.bill.missing(i)) gaps[sector]++;
            }
        }

        int at(int row, int selected) {
            if (row < 0 || row >= 4) return -1;
            int before = selected < 0 ? 0
                : sectors.get(0, selected)
                    .cardinality();
            int start = Math.min(before / 4 * 4, Math.max(0, sectors.cardinality() - 4));
            int at = sectors.nextSetBit(0);
            for (int n = 0; n < start + row && at >= 0; n++) at = sectors.nextSetBit(at + 1);
            return at;
        }
    }

    // Room-only positions use the floor bill's rules, without implying headroom in a whole workshop.
    // Both pages read the thresholds. Only the walk reads headroom and preserves other walkable surfaces.
    static final class Scan {

        final CampusSpan span;
        private final byte[] floors;
        private final BitSet seen = new BitSet();
        private int page;

        Scan(CampusSpan span) {
            this.span = span;
            floors = new byte[span.pads.size()];
        }

        // One page per granted tick. Repeat the floor, wall bands and walk before returning counts.
        Bill advance(ToIntFunction<Pos> sample) {
            CampusRim.Group rim = span.rim == null ? null : span.rim.group;
            int pass = rim == null ? 2 : rim.pages() + 2;
            if (page >= 2 * pass || !span.anchored(sample)) return CampusSpan.RESCAN;
            CampusPaving paving = span.paving;
            int part = page % pass;
            boolean room = part == 0, walk = part == pass - 1;
            int start = walk || room ? 0 : rim.pageStart(part - 1);
            int end = room ? (rim == null ? floors.length : rim.start) : walk ? paving.walk : rim.pageEnd(part - 1);
            // A newly granted band has to match its bottom seam, even on the first pass.
            if (!room && !walk) {
                BitSet seam = rim.seam(part - 1);
                for (int i = seam.nextSetBit(0); i >= 0; i = seam.nextSetBit(i + 1)) {
                    if (!seen.get(i) || floors[i] != Survey.type(sample.applyAsInt(span.pads.get(i).pos))
                        .ordinal()) return CampusSpan.RESCAN;
                }
            }
            for (int i = start; i < end; i++) {
                if (room && !paving.rooms.get(i)) continue;
                Pad pad = span.pads.get(i);
                for (int dy = 0; dy <= (walk ? 2 : 0); dy++) {
                    Cell c = Survey.type(sample.applyAsInt(pad.at(dy)));
                    if (CampusLayout.protectedCell(c) || CampusPassage.gap(c)) return new Bill(State.GAP, i, dy, null);
                    boolean ok = i < paving.walk ? CampusJourney.walkable(c)
                        : room ? c == Cell.PAVING || c == Cell.EARTH : c == pad.target;
                    if (c != Cell.AIR && (dy != 0 || !ok)) return new Bill(State.BLOCKED, i, dy, null);
                    if (dy != 0) continue;
                    if (seen.get(i) && floors[i] != c.ordinal()) return CampusSpan.RESCAN;
                    floors[i] = (byte) c.ordinal();
                    seen.set(i);
                }
            }
            if (++page < 2 * pass) return null;
            return seen.cardinality() == floors.length ? new Bill(State.CLEAR, -1, 0, floors, paving.walk)
                : CampusSpan.RESCAN;
        }
    }
}
