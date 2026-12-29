package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.PlatformDraft.Finish;

/** A read-only pair of actual rooms on one floor. No synthetic neighbours for omitted areas. */
final class CampusPair {

    final Part anchor;
    final List<Part> neighbours = new ArrayList<>(7);
    private int index;
    private Schedule schedule;

    CampusPair(CampusLayout layout, Part anchor) {
        this.anchor = anchor;
        // A visible sibling does not authorize a preview of an incomplete parcel.
        CampusRooms.Bay[] visible = CampusDirectory.index(layout);
        if (anchor.bay == null || !visible(layout, visible, anchor)) return;
        Part[] nearest = new Part[4];
        for (Part p : layout.parts) {
            if (p == anchor || p.bay == null
                || !p.room()
                || p.level != anchor.level
                || p.y != anchor.y
                || p.height < 3
                || p.meets(anchor.x, anchor.z, anchor.width, anchor.depth)
                || !visible(layout, visible, p)) continue;
            if (p.bay.id == anchor.bay.id) {
                neighbours.add(p);
                continue;
            }
            // One facing room per direction across the street, within twelve blocks of the wall.
            int dx = Math.max(p.x - anchor.x - anchor.width, anchor.x - p.x - p.width);
            int dz = Math.max(p.z - anchor.z - anchor.depth, anchor.z - p.z - p.depth);
            if (dx >= 0 && dz >= 0 || Math.max(dx, dz) > 12) continue;
            int side = dx >= 0 ? (p.x > anchor.x ? CampusWalk.EAST : CampusWalk.WEST)
                : (p.z > anchor.z ? CampusWalk.SOUTH : CampusWalk.NORTH);
            if (nearest[side] == null || distance(p) < distance(nearest[side])) nearest[side] = p;
        }
        neighbours.sort((a, b) -> Integer.compare(distance(a), distance(b)));
        for (Part p : nearest) if (p != null) neighbours.add(p);
    }

    private static boolean visible(CampusLayout layout, CampusRooms.Bay[] parcels, Part room) {
        return parcels[36 * room.level + CampusCopy.cell(room.bay)] == room.bay
            && layout.clearSlot(room.bay, room.slot);
    }

    // Distances and sorting can change after a move. Never substitute a different room for the selected peer.
    CampusPair rebound(CampusLayout layout, Part updated) {
        if (updated == null || other() == null || updated.bay.id != anchor.bay.id || updated.slot != anchor.slot)
            return null;
        CampusPair next = new CampusPair(layout, updated);
        for (int i = 0; i < next.neighbours.size(); i++) {
            Part peer = next.neighbours.get(i);
            if (peer.bay.id == other().bay.id && peer.slot == other().slot) {
                next.index = i;
                return next;
            }
        }
        return null;
    }

    boolean canPin() {
        Part other = other();
        return other != null && (!anchor.roomData()
            .pinned()
            || !other.roomData()
                .pinned())
            && CampusAvenue.entrance(anchor)
                .pinned()
            && CampusAvenue.entrance(other)
                .pinned();
    }

    // Build both changes on the same immutable draft. The owner applies the result once, after canEdit().
    CampusFloors pin(CampusFloors floors) {
        if (!canPin()) return null;
        CampusFloors result = floors;
        for (Part room : new Part[] { anchor, other() }) {
            int id = room.bay.id;
            if (!CampusRooms.layout(floors, id)
                .same(room.bay)) return null;
            if (room.roomData()
                .pinned()) continue;
            CampusRooms.Bay bay = CampusRooms.layout(result, id);
            CampusRooms.Change change = bay.edit(room.slot, CampusRooms.Action.PIN);
            if (change.bay == null || !change.bay.room(room.slot)
                .same(CampusAvenue.entrance(room))) return null;
            result = result.patch(id, change.bay);
            if (result == null) return null;
        }
        return result;
    }

    static int inward(Part p) {
        CampusRooms.Room door = CampusAvenue.entrance(p);
        if (!door.pinned() || door.alongX()) return (p.bay.q & 1) == 0 ? CampusWalk.WEST : CampusWalk.EAST;
        return p.bay.q < 2 ? CampusWalk.NORTH : CampusWalk.SOUTH;
    }

    private int distance(Part p) {
        int dx = p.centerX() - anchor.centerX(), dz = p.centerZ() - anchor.centerZ();
        return dx * dx + dz * dz;
    }

    int index() {
        return index;
    }

    Part other() {
        return neighbours.isEmpty() ? null : neighbours.get(index);
    }

    boolean next() {
        if (neighbours.size() < 2) return false;
        index = (index + 1) % neighbours.size();
        schedule = null;
        return true;
    }

    Schedule schedule() {
        if (schedule == null && other() != null) schedule = new Schedule(anchor, other());
        return schedule;
    }

    /** Design quantities only. Each room owns its inset independently, including on the sector boundary. */
    static final class Schedule {

        final Finish first, second;
        final int[][] quantities = new int[CampusPlan.COUNT][3];
        final int[][][] byRoom = new int[2][CampusPlan.COUNT][3];
        final int[] total = new int[3];
        final int[] rooms = new int[2];

        Schedule(Part a, Part b) {
            CampusTrim left = new CampusTrim(a), right = new CampusTrim(b);
            first = left.material;
            second = first == right.material ? null : right.material;
            add(left, 0);
            add(right, 1);
        }

        // Each pair assigns its own columns. Compare by material even when two columns merge.
        int amount(int sector, Finish material) {
            int[] counts = sector < 0 ? total : quantities[sector];
            if (material == null) return counts[2];
            return material == first ? counts[0] : material == second ? counts[1] : 0;
        }

        boolean hasLedges() {
            return rooms[0] + rooms[1] > 0;
        }

        int step(int sector, int delta) {
            // One extra position displays the combined sheet.
            do {
                sector = Math.floorMod(sector + 1 + delta, CampusPlan.COUNT + 1) - 1;
            } while (sector >= 0 && empty(sector));
            return sector;
        }

        private boolean empty(int sector) {
            int[] counts = quantities[sector];
            return counts[0] + counts[1] + counts[2] == 0;
        }

        private void add(CampusTrim trim, int room) {
            Part p = trim.room;
            rooms[room] = trim.count[CampusTrim.ALL];
            if (rooms[room] == 0) return;
            for (int z = 1; z < p.depth - 1; z++) for (int x = 1; x < p.width - 1; x++) {
                if (trim.side(x, z) < 0) continue;
                int sector = (p.z + z) / 16 * 9 + (p.x + x) / 16;
                int item = trim.lamp(x, z) ? 2 : trim.material == first ? 0 : 1;
                byRoom[room][sector][item]++;
                quantities[sector][item]++;
                total[item]++;
            }
        }
    }
}
