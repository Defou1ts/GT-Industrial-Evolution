package com.gtie.forge;

import java.util.function.BiConsumer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFloorBill.Status;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** Two facing street entrances. The slot is relative to the originating bay, never a client rectangle. */
final class CampusCrossing {

    static final int FIRST = 32;
    static final int ALL = 0, WEST = 1, LINK = 2, EAST = 3;
    private static final int TURN = 71; // The two middle columns of the avenue.
    final Part west, east;

    private CampusCrossing(Part origin, Part other) {
        west = origin.bay.id == 30 ? origin : other;
        east = origin.bay.id == 31 ? origin : other;
    }

    static boolean valid(int part) {
        return part >= FIRST && part < FIRST + CampusRooms.CAPACITY;
    }

    static CampusCrossing select(CampusFeed feed, int part) {
        if (!valid(part) || feed == null || feed.shaft == null) return null;
        CampusApproach approach = feed.service.approach;
        if (approach == null || approach.transverse || !approach.pinned()) return null;
        Part origin = approach.room;
        if (origin.bay == null || !origin.bay.frontage() || origin.level != 0 || origin.height < 3) return null;
        CampusFloors floors = feed.service.layout.plan.floors;
        CampusRooms.Bay opposite = CampusRooms.layout(floors, origin.bay.id == 30 ? 31 : 30);
        int slot = part - FIRST;
        if (slot >= opposite.size()) return null;
        Part other = opposite.part(floors, slot, false);
        if (other.y != origin.y || other.height < 3 || CampusAvenue.opening(other) < 0) return null;
        return new CampusCrossing(origin, other);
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
        return x <= CampusAvenue.insideX(west) ? WEST : x >= CampusAvenue.insideX(east) ? EAST : LINK;
    }

    private static boolean hidden(CampusLayout layout, Part room) {
        Part lane = room.bay.part(layout.plan.floors, room.slot, true);
        return layout.protectedArea(room) || lane == null || layout.protectedArea(lane);
    }

    // Walk overlapping 2x2 pads, including two columns inside both rooms. Always traverse west to east
    // so reversing the starting entrance preserves turns, material credits and the order of the guide.
    Status generate(CampusLayout layout, BiConsumer<Pos, Cell> require) {
        if (hidden(layout, west) || hidden(layout, east)) return Status.UNKNOWN;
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
