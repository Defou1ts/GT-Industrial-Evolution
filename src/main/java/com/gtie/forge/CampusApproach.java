package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;

/** The two-wide threshold and the fixed footprints between an avenue room and the atrium. */
final class CampusApproach {

    final Part room;
    final boolean transverse;
    final int dx, dz;
    private final int x, z;
    private final List<Part> neighbors = new ArrayList<>();

    CampusApproach(CampusLayout layout, Part room) {
        this.room = room;
        Room door = CampusAvenue.entrance(room);
        transverse = !door.alongX();
        dx = transverse ? 0 : room.bay.id == 30 ? 1 : -1;
        dz = transverse ? -1 : 0;
        x = transverse ? room.bay.left + door.access - 21 : CampusAvenue.insideX(room) - (dx > 0 ? 1 : 0);
        z = transverse ? room.z : CampusAvenue.opening(room) - 1;
        // Even an omitted room (e.g. a private column) is not a shortcut through that bay.
        for (int id = 30; id <= 31; id++) {
            CampusRooms.Bay bay = CampusRooms.layout(layout.floors, id);
            for (int i = 0; i < bay.size(); i++) {
                if (room.bay.id != id || i != room.slot) neighbors.add(bay.part(layout.floors, i, false));
            }
        }
    }

    // Suggested inclusive corners only. No scan allocation, reads or permissions inferred.
    static final class Patch {

        final Pos from, to;
        final int first, last;

        Patch(Pos from, Pos to, int first, int last) {
            this.from = from;
            this.to = to;
            this.first = first;
            this.last = last;
        }
    }

    static List<Patch> patches(CampusService.Route route, CampusPlan plan) {
        List<Patch> result = new ArrayList<>();
        int i = route.firstGap();
        while (i >= 0 && i < route.path.size()) {
            if (!route.path.get(i).unknown) {
                i++;
                continue;
            }
            int first = i;
            // Include the preceding two-wide pad at each seam, even on a turn.
            Part anchor = route.path.get(Math.max(0, i - 1)).part;
            int x = plan.west + anchor.x, z = plan.north + anchor.z, y = anchor.y;
            int right = x + 1, bottom = z + 1;
            while (i < route.path.size() && route.path.get(i).unknown) {
                Part step = route.path.get(i).part;
                int a = plan.west + step.x, b = plan.north + step.z;
                int left = Math.min(a, x), north = Math.min(b, z);
                int east = Math.max(a + 1, right), south = Math.max(b + 1, bottom);
                if (!Survey.valid(left, y, north, east - left + 1, 3, south - north + 1)) break;
                x = left;
                z = north;
                right = east;
                bottom = south;
                i++;
            }
            if (i == first) return java.util.Collections.emptyList();
            result.add(
                new Patch(
                    new Pos(plan.dimension, x, y, z),
                    new Pos(plan.dimension, right, y + 2, bottom),
                    first,
                    i - 1));
        }
        return result;
    }

    boolean pinned() {
        return CampusAvenue.entrance(room)
            .pinned();
    }

    Part threshold(int offset) {
        return new Part(Kind.ACCESS, 7, 0, room.number, x + offset * dx, z + offset * dz, 2, 2, room.y, 1);
    }

    boolean occupied(Part step, boolean leaving) {
        if (!leaving && room.meets(step.x, step.z, step.width, step.depth)) return true;
        for (Part other : neighbors) if (other.meets(step.x, step.z, step.width, step.depth)) return true;
        // Enter through the five centre columns of the gate. Keep both reflecting pools intact.
        if (step.meets(48, 94, 48, 2) && (step.x < 70 || step.x + step.width > 75)) return true;
        return step.meets(52, 98, 14, 18) || step.meets(78, 98, 14, 18);
    }
}
