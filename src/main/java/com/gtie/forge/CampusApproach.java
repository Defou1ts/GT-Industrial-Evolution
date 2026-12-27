package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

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
