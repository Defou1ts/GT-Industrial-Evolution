package com.gtie.forge;

import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Room;

/** One 48-block district, using the shared street cross and the same four editable work areas as D. */
enum CampusStyle {

    HYBRID(0, "D"),
    ATRIUM(1, "A"),
    BOULEVARD(2, "B"),
    TERRACES(3, "C"),
    ORBITAL(4, "O");

    final int code;
    final String symbol;

    CampusStyle(int code, String symbol) {
        this.code = code;
        this.symbol = symbol;
    }

    static CampusStyle at(int styles, int bit) {
        int code = (styles >>> (3 * Integer.numberOfTrailingZeros(bit))) & 7;
        switch (code) {
            case 0:
                return HYBRID;
            case 1:
                return ATRIUM;
            case 2:
                return BOULEVARD;
            case 3:
                return TERRACES;
            case 4:
                return ORBITAL;
            default:
                return null;
        }
    }

    // Measure outwards from the intersection. Mirror each parcel, never the district or its neighbours.
    private Room room(int q, int x, int z, int width, int depth, int finish) {
        return new Room((q & 1) == 0 ? 20 - x - width : x, q < 2 ? 20 - z - depth : z, width, depth, 0, 0, finish);
    }

    Bay generate(int id, CampusFloors levels, boolean alternate) {
        int y = levels.get(id / 36).y;
        int above = 0;
        for (int i = 0; i < levels.size(); i++) {
            int h = levels.get(i).y;
            if (h >= levels.get(0).y && h < y) above++;
        }
        return generate(id, alternate, Math.min(3, above));
    }

    private static boolean offset(int q, boolean alternate) {
        return (q == 0 || q == 3) ^ alternate;
    }

    int originals(int id, boolean alternate) {
        return this == ORBITAL || this == BOULEVARD && !offset(id % 4, alternate) ? 3 : 2;
    }

    private Bay generate(int id, boolean alternate, int tier) {
        int q = id % 4;
        boolean offset = offset(q, alternate);
        switch (this) {
            case ATRIUM:
                // A pair of glazed arms per corner around a tall central void.
                int inner = offset ? 11 : 13;
                return new Bay(
                    id,
                    alternate,
                    this,
                    room(q, inner, 1, 19 - inner, inner - 3, 26),
                    room(q, 1, inner, 18, 19 - inner, 26));
            case BOULEVARD:
                // Doors face across a single north-south production street. Long halls or short sheds.
                if (offset) return new Bay(id, alternate, this, room(q, 1, 1, 16, 8, 5), room(q, 1, 11, 18, 8, 5));
                return new Bay(
                    id,
                    alternate,
                    this,
                    room(q, 1, 1, 14, 5, 5),
                    room(q, 1, 8, 17, 4, 5),
                    room(q, 1, 14, 14, 5, 5));
            case TERRACES:
                // Every upper band pulls back from the street and leaves a planted ledge below.
                int setback = 1 + tier * 2;
                return new Bay(
                    id,
                    alternate,
                    this,
                    room(q, setback + (offset ? 4 : 0), 1 + tier, 14 - tier * 2, 8 - tier, 62),
                    room(q, setback + (offset ? 0 : 4), 11, 14 - tier * 2, 8 - tier, 62));
            case ORBITAL:
                // Detached hull modules flank a reserved central garden. No atmosphere or docking simulation.
                int pad = offset ? 1 : 3;
                return new Bay(
                    id,
                    alternate,
                    this,
                    room(q, 11, pad, 8, 7, 27),
                    room(q, pad, 12, 7, 7, 27),
                    room(q, 4, 4, 6, 6, 59));
            default:
                throw new IllegalStateException();
        }
    }

    Room door(Room room, int slot) {
        boolean side = (this == ORBITAL || this == ATRIUM) && slot == 0;
        return room.withAccess(side ? 20 + room.x + room.w / 2 : room.z + room.d / 2);
    }
}
