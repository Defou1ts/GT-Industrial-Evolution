package com.gtie.forge;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** A two-high tool display between the rear aisle and the centre consoles. */
final class CampusRack {

    private CampusRack() {}

    static boolean fits(int width, int depth) {
        return width >= 16 && depth >= 8;
    }

    static boolean fits(Part room) {
        return fits(room.width, room.depth) && room.height >= 4;
    }

    static boolean available(Part room, int side) {
        return side >= 0 && side <= 1
            && fits(room)
            && CampusThreshold.available(room)
            && room.roomData().rack == side + 1;
    }

    static int span(Part room) {
        // Leave two steps to turn around at the rear and a full one-block survey rim.
        return Math.min(4, CampusBench.left(room) - 3);
    }

    static int left(Part room) {
        return room.bay.id == 30 ? 3 : room.width - 3 - span(room);
    }

    static int row(Part room, int side) {
        return side == 0 ? 2 : room.depth - 3;
    }

    static boolean occupied(Part room, int rack, int i, int j) {
        return rack != 0 && j == row(room, rack - 1) && i >= left(room) && i < left(room) + span(room);
    }

    // Only a draft may extend outside this survey. A bill always requires the entire room.
    static boolean clear(Part room, CampusPlan plan, Survey page) {
        int z = plan.north + room.z + row(room, room.roomData().rack - 1) - page.origin.z;
        if (z < 0 || z >= page.depth) return true;
        for (int i = 0; i < span(room); i++) {
            int x = plan.west + room.x + left(room) + i - page.origin.x;
            if (x < 0 || x >= page.width) continue;
            for (int k = 0; k <= 2; k++) {
                int y = room.y + k - page.origin.y;
                if (y < 0 || y >= page.height) continue;
                Cell cell = page.at(x, y, z);
                if (k == 0 ? !CampusDeck.support(cell) : cell != Cell.AIR) return false;
            }
        }
        return true;
    }

    // Light the ends of the top shelf and leave a glass display in the lower centre.
    static Cell target(Finish finish, int span, int i, int rise) {
        boolean end = i == 0 || i == span - 1;
        return rise == 1 ? (end ? finish.cell : Cell.GLASS) : (end ? Cell.GLOW : finish.cell);
    }
}
