package com.gtie.forge;

import java.util.function.BiConsumer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFloorBill.Status;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/**
 * Two to four workshops with at most two crossings. The slot is relative to the originating bay, never a client
 * rectangle.
 */
final class CampusCrossing {

    static final int FIRST = 32;
    static final int ALL = 0, WEST = 1, LINK = 2, EAST = 3, EXTRA = 4, FOURTH = 5;
    private static final int TURN = 71; // The two middle columns of the avenue.
    final Part west, east, extra, fourth;

    private CampusCrossing(Part origin, Part other, Part extra) {
        this(origin, other, extra, null);
    }

    private CampusCrossing(Part origin, Part other, Part extra, Part fourth) {
        this.extra = extra;
        this.fourth = fourth;
        west = origin.bay.id == 30 ? origin : other;
        east = origin.bay.id == 31 ? origin : other;
    }

    static boolean valid(int part) {
        return part >= FIRST && part < FIRST + CampusRooms.CAPACITY;
    }

    // The street already resolved each pinned door on the same authorized layout.
    // Put the single entrance first, then visit the opposite slots in canonical order.
    static CampusCrossing street(CampusSpan span) {
        Part a = span.journey.street.approach.room, b = span.pair.other.street.approach.room;
        Part c = span.pair.third == null ? null : span.pair.third.street.approach.room;
        if (!front(a, a.y) || !front(b, a.y) || c != null && !front(c, a.y)) return null;
        if (span.pair.fourth != null) {
            Part d = span.pair.fourth.street.approach.room;
            if (c == null || !front(d, a.y)
                || CampusAvenue.door(a) < 0
                || CampusAvenue.door(b) < 0
                || CampusAvenue.door(c) < 0
                || CampusAvenue.door(d) < 0) return null;
            return new CampusCrossing(a, b, c, d);
        }
        if (c == null) return a.bay.id == b.bay.id ? null : new CampusCrossing(a, b, null);
        if (a.bay.id == b.bay.id) return a.bay.id == c.bay.id ? null : split(c, a, b);
        return a.bay.id == c.bay.id ? split(b, a, c) : split(a, b, c);
    }

    private static boolean front(Part p, int y) {
        return p.level == 0 && p.y == y && p.height >= 3 && p.bay.frontage() && CampusAvenue.opening(p) >= 0;
    }

    private static CampusCrossing split(Part one, Part a, Part b) {
        return a.slot < b.slot ? new CampusCrossing(one, a, b) : new CampusCrossing(one, b, a);
    }

    static CampusCrossing select(CampusFeed feed, int part) {
        if ((!valid(part) && !CampusStorey.grouped(part)) || feed == null || feed.shaft == null) return null;
        CampusApproach approach = feed.service.approach;
        if (approach == null || approach.transverse || !approach.pinned()) return null;
        Part origin = approach.room;
        if (origin.bay == null || !origin.bay.frontage() || origin.level != 0 || origin.height < 3) return null;
        CampusFloors floors = feed.service.layout.plan.floors;
        CampusRooms.Bay opposite = CampusRooms.layout(floors, origin.bay.id == 30 ? 31 : 30);
        Part other = facing(floors, origin, opposite, CampusStorey.primary(part));
        if (other == null) return null;
        Part extra = null;
        if (CampusStorey.grouped(part)) {
            extra = facing(floors, origin, opposite, CampusStorey.added(part));
            if (extra == null) return null;
        }
        Part fourth = null;
        if (CampusStorey.dual(part)) {
            int slot = CampusStorey.fourth(part);
            if (slot == origin.slot) return null;
            fourth = facing(floors, origin, origin.bay, FIRST + slot);
            if (fourth == null) return null;
        }
        return new CampusCrossing(origin, other, extra, fourth);
    }

    private static Part facing(CampusFloors floors, Part origin, CampusRooms.Bay opposite, int part) {
        int slot = part - FIRST;
        if (slot < 0 || slot >= opposite.size()) return null;
        Part other = opposite.part(floors, slot, false);
        return other.y == origin.y && other.height >= 3 && CampusAvenue.opening(other) >= 0 ? other : null;
    }

    // Rebuild a walking bill for the exact storey selection. Utility prices and
    // checked cells belong to the shaft bill and never stand in for a street check.
    CampusSpan toGallery(CampusService street, int side) {
        if (fourth == null || street == null || street.approach == null) return null;
        Part origin = street.approach.room;
        Part facing = origin.bay.id == 30 ? east : west;
        int address = CampusFork
            .four(CampusFork.key(origin), CampusFork.key(facing), CampusFork.key(extra), CampusFork.key(fourth));
        CampusJourney route = CampusJourney.select(street, CampusAscent.level(street.layout), CampusJourney.NORTH);
        if (route == null || side < 0 || side > 1 || route.paths[side] == null) return null;
        return CampusRim.design(route, side, PlatformDraft.Finish.COBBLE, address, CampusFork.Branch.HALL_ONE, 1, 15);
    }

    boolean split(int side) {
        return side == WEST && secondWest() != west || side == EAST && secondEast() != east;
    }

    private Part secondWest() {
        if (extra == null) return west;
        return extra.bay.id == 30 ? extra : fourth == null ? west : fourth;
    }

    private Part secondEast() {
        if (extra == null) return east;
        return extra.bay.id == 31 ? extra : fourth == null ? east : fourth;
    }

    int splitZone(int side) {
        return (side == WEST ? secondWest() : secondEast()) == fourth ? FOURTH : EXTRA;
    }

    String firstNumbers() {
        return west.number + "+" + east.number;
    }

    String secondNumbers() {
        return secondWest().number + "+" + secondEast().number;
    }

    String numbers() {
        if (fourth != null) return firstNumbers() + "/" + secondNumbers();
        return west.number + " + " + east.number + (extra == null ? "" : " + " + extra.number);
    }

    Part room(int zone) {
        return zone == WEST ? west : zone == EAST ? east : zone == FOURTH ? fourth : extra;
    }

    static int next(CampusFeed feed, int after) {
        int start = valid(after) ? after - FIRST + 1 : 0;
        for (int i = 0; i < CampusRooms.CAPACITY; i++) {
            int part = FIRST + (start + i) % CampusRooms.CAPACITY;
            if (select(feed, part) != null) return part;
        }
        return -1;
    }

    int zone(CampusPlan plan, Pos p) {
        int x = p.x - plan.west;
        if (extra != null) {
            // A recessed second doorway can share an X column with the first workshop's floor.
            int z = p.z - plan.north;
            if (fourth != null && fourth.meets(x, z, 1, 1)) return FOURTH;
            if (extra.meets(x, z, 1, 1)) return EXTRA;
            if (west.meets(x, z, 1, 1)) return WEST;
            if (east.meets(x, z, 1, 1)) return EAST;
            return LINK;
        }
        return x <= CampusAvenue.insideX(west) ? WEST : x >= CampusAvenue.insideX(east) ? EAST : LINK;
    }

    private static boolean hidden(CampusLayout layout, Part room) {
        Part lane = room.bay.part(layout.plan.floors, room.slot, true);
        return layout.protectedArea(room) || lane == null || layout.protectedArea(lane);
    }

    // Walk overlapping 2x2 pads, including two columns inside both rooms. Always traverse west to east
    // so reversing the starting entrance preserves turns, material credits and the order of the guide.
    Status generate(CampusLayout layout, BiConsumer<Pos, Cell> require) {
        Status first = generate(layout, require, false);
        return first == Status.CLEAR && extra != null ? generate(layout, require, true) : first;
    }

    Status generate(CampusLayout layout, BiConsumer<Pos, Cell> require, boolean added) {
        if (hidden(layout, west) || hidden(layout, east)
            || extra != null && hidden(layout, extra)
            || fourth != null && hidden(layout, fourth)) return Status.UNKNOWN;
        return added ? link(layout, secondWest(), secondEast(), require) : link(layout, west, east, require);
    }

    private static Status link(CampusLayout layout, Part west, Part east, BiConsumer<Pos, Cell> require) {
        CampusApproach left = new CampusApproach(layout, west), right = new CampusApproach(layout, east);
        CampusPlan plan = layout.plan;
        int x = CampusAvenue.insideX(west) - 1, z = CampusAvenue.opening(west) - 1;
        int last = CampusAvenue.insideX(east), target = CampusAvenue.opening(east) - 1;
        while (x <= last) {
            Part pad = new Part(Kind.ACCESS, 7, 0, 0, x, z, 2, 2, west.y, 1);
            if (layout.protectedArea(pad)) return Status.UNKNOWN;
            if ((x <= TURN ? left : right).occupied(pad, true)) return Status.CLASH;
            for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) for (int h = 0; h <= 2; h++) require.accept(
                new Pos(plan.dimension, plan.west + x + dx, west.y + h, plan.north + z + dz),
                h == 0 ? Cell.PAVING : Cell.AIR);
            if (x == TURN && z != target) z += Integer.signum(target - z);
            else x++;
        }
        return Status.CLEAR;
    }
}
