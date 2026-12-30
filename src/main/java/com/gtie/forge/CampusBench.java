package com.gtie.forge;

import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusWorkshopWalk.Step;

/** One side of a workshop, two approaches. All routes are calculated on demand, never on redraw. */
final class CampusBench {

    final CampusThreshold door;
    final CampusPanels source;
    final boolean newDoor, both, shelving;
    final int rack;
    final int side, mask;
    final CampusWorkshopWalk[] before = new CampusWorkshopWalk[2], after = new CampusWorkshopWalk[2];
    final Step conflict;
    final String reason;
    final CampusFloors proposal;
    final boolean partial;
    int lane;
    boolean preview = true, map;

    static boolean fits(Part room) {
        return room.width >= 8 && room.depth >= 7 && room.height >= 4;
    }

    static int span(Part room) {
        return Math.min(4, room.width - 6);
    }

    static int left(Part room) {
        return (room.width - span(room)) / 2;
    }

    static boolean occupied(Part room, int mask, int i, int j) {
        if (mask == 0 || i < left(room) || i >= left(room) + span(room)) return false;
        return j == 2 && (mask & 1) != 0 || j == room.depth - 3 && (mask & 2) != 0;
    }

    CampusBench(CampusThreshold door, int lane, int side, Bill bill) {
        this(door, lane, side, bill, door.sheet);
    }

    CampusBench(CampusThreshold door, int lane, int side, Bill bill, CampusPanels source) {
        this(door, lane, side, bill, source, false);
    }

    CampusBench(CampusThreshold door, int lane, int side, Bill bill, CampusPanels source, boolean both) {
        this(door, lane, side, bill, source, both, false);
    }

    CampusBench(CampusThreshold door, int lane, int side, Bill bill, CampusPanels source, boolean both,
        boolean shelving) {
        this.shelving = shelving;
        this.door = door;
        this.source = source;
        newDoor = source != door.sheet;
        this.side = side;
        this.lane = lane;
        Part room = door.sheet.room;
        if (!fits(room) || side < 0 || side > 1) throw new IllegalArgumentException("Missing work wall");
        int original = room.roomData().benches;
        this.both = both;
        if (both && original != 0) throw new IllegalArgumentException("Expected two empty walls");
        if (shelving && !CampusRack.fits(room)) throw new IllegalArgumentException("No rack space");
        int prior = room.roomData().rack;
        rack = both && shelving ? side + 1 : shelving ? (prior == side + 1 ? 0 : side + 1) : prior;
        mask = both ? 3 : shelving ? original : original ^ (1 << side);
        boolean connected = true;
        boolean unseen = false;
        for (int row = 0; row < 2; row++) {
            before[row] = approach(row, original, side, bill, prior, shelving);
            after[row] = approach(row, mask, side, bill, rack, shelving);
            CampusWorkshopWalk rear = new CampusWorkshopWalk(door, row, bill, mask, -1, rack, false);
            connected &= after[row].reached() && rear.reached();
            unseen |= draft(after[row]) || draft(rear);
            // Moving the rack must leave every saved desk reachable and vice versa.
            for (int station = 0; station < 3; station++) {
                boolean tools = station == 2;
                if (tools ? shelving || rack == 0 : (mask & (1 << station)) == 0 || !shelving && station == side)
                    continue;
                CampusWorkshopWalk other = approach(row, mask, tools ? rack - 1 : station, bill, rack, tools);
                connected &= other.reached();
                unseen |= draft(other);
            }
        }
        Step obstruction = null;
        for (int wall = 0; wall < 2; wall++) {
            if ((mask & ~original & (1 << wall)) == 0) continue;
            int j = wall == 0 ? 2 : room.depth - 3;
            for (int i = left(room); i < left(room) + span(room); i++) {
                Step cell = before[0].grid[before[0].index(i, j)];
                if (cell.blocked() && obstruction == null) obstruction = cell;
                unseen |= cell.issue == Issue.MARGIN;
            }
        }
        if (rack != 0 && rack != prior) {
            int j = CampusRack.row(room, rack - 1);
            for (int i = CampusRack.left(room); i < CampusRack.left(room) + CampusRack.span(room); i++) {
                Step cell = before[0].grid[before[0].index(i, j)];
                if (cell.blocked() && obstruction == null) obstruction = cell;
                unseen |= cell.issue == Issue.MARGIN;
            }
        }
        partial = unseen;
        conflict = obstruction;
        CampusLayout layout = source.layout;
        int entry = newDoor ? room.roomData().access : 0;
        Bay bay = source.room.bay.fittings(source.room.slot, mask, entry, rack).bay;
        CampusFloors next = bay == null ? null
            : layout.floors.patch(bay.id, bay.same(CampusRooms.generated(layout.floors, bay.id)) ? null : bay);
        Bay saved = layout.plan.floors.rooms.find(room.bay.id);
        reason = source.room.roomData()
            .pinned()
                ? "benchPinned"
                : saved != null && !saved.preservesBenches(bay) ? "benchRelease"
                    : conflict != null ? (shelving ? "rackClash" : "benchClash")
                        : !connected && (adding() || newDoor) ? "benchNoWay"
                            : next == null || !layout.canEdit(next) ? "benchLocked" : null;
        proposal = reason == null ? next : null;
    }

    private static boolean draft(CampusWorkshopWalk walk) {
        for (Step step : walk.path) if (step.issue == Issue.MARGIN) return true;
        return false;
    }

    private CampusWorkshopWalk approach(int row, int tables, int wall, Bill bill, int tools, boolean toRack) {
        CampusWorkshopWalk walk = new CampusWorkshopWalk(door, row, bill, tables, wall, tools, toRack);
        walk.move(walk.path.size() - 1);
        if (walk.reached()) walk.bearing = wall == 0 ? 0 : 4;
        return walk;
    }

    boolean adding() {
        return both || (shelving ? rack != 0 : (mask & (1 << side)) != 0);
    }

    CampusWorkshopWalk path() {
        return (preview ? after : before)[lane];
    }

    // Clear design width across the table, excluding the two ledges and both outer walls.
    int width(int tables) {
        return door.sheet.room.depth - 4 - Integer.bitCount(tables);
    }

    boolean move(int step) {
        CampusWorkshopWalk walk = path();
        if (!walk.move(step)) return false;
        if (walk.reached() && walk.here() == walk.last()) walk.bearing = side == 0 ? 0 : 4;
        return true;
    }

    CampusFloors apply(CampusLayout current) {
        return preview && current == source.layout && current.canEdit(proposal) ? proposal : null;
    }
}
