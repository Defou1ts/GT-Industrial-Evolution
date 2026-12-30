package com.gtie.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Room;

/** The main south approach in project coordinates. Only reads the current layout and its existing snapshot. */
final class CampusAvenue {

    static final int SOUTH = 143, NORTH = 84, GATE = 95, POOLS = 118;
    final CampusLayout layout;
    final List<Part> fronts = new ArrayList<>(8);
    final List<Part> features = new ArrayList<>();
    final int floor, height;
    final boolean arch;
    final int stop, missing;
    final boolean[] unseen = new boolean[SOUTH - NORTH + 1];
    final boolean[] blocked = new boolean[SOUTH - NORTH + 1];
    int z = SOUTH, section, selected;
    boolean closeUp;
    CampusStair stairs;
    CampusCamera interior;
    int unverified, entryLength;

    CampusAvenue(CampusLayout layout) {
        this.layout = layout;
        floor = layout.floors.get(0).y;
        height = layout.floors.get(0).height;
        int gap = 256 - floor;
        for (int i : layout.order) {
            int above = layout.floors.get(i).y - floor;
            if (above > 0) gap = Math.min(gap, above);
        }
        // Three central lanes, two blocks of headroom. Unknown cells never earn a verified row.
        int first = -1, unknown = 0;
        for (int row = SOUTH; row >= NORTH; row--) {
            Part passage = space(71, row, 3, 1, 2);
            Review scan = layout.review(passage);
            int i = SOUTH - row;
            unseen[i] = scan.missing > 0;
            if (unseen[i]) unknown++;
            blocked[i] = gap < 3 || layout.protectedArea(passage) || scan.solid > 0;
            if (first < 0 && blocked[i]) first = row;
        }
        stop = first;
        missing = unknown;
        // The piers flank the existing five-wide avenue. Never decorate above a protected site.
        Part portal = space(68, GATE - 1, 9, 2, Math.min(height, 10) - 1);
        arch = height >= 4 && !layout.protectedArea(portal) && layout.review(portal).solid == 0;
        for (Part p : layout.parts) {
            if (p.district == 4 && p.kind == Kind.WALK && p.z <= 84 && p.y >= floor
                || p.level == 0 && (p.kind == Kind.CORE || p.kind == Kind.POST)) {
                features.add(p);
                continue;
            }
            if (p.level != 0) continue;
            if (p.bay != null && p.bay.frontage() && p.room()) fronts.add(p);
            if (p.kind == Kind.POND || p.kind == Kind.ACCESS && p.bay.frontage()) features.add(p);
        }
        // Painter order. A set-back workshop can only be edited through exposed sections.
        fronts.sort(
            Comparator.comparingInt(CampusAvenue::setback)
                .reversed());
        if (!choose(30)) choose(31);
    }

    private Part space(int x, int row, int width, int depth, int h) {
        return new Part(Kind.WAY, 7, 0, 0, x, row, width, depth, floor + 1, h);
    }

    static int wall(Part p) {
        return p.bay.id == 30 ? p.x + p.width : p.x;
    }

    private static int setback(Part p) {
        return Math.abs(wall(p) * 2 - 145);
    }

    static int door(Part part) {
        Room r = part.roomData();
        if (!r.pinned() || !r.alongX()) return -1;
        return part.bay.north + r.access;
    }

    // Generated entrances have the same two-block opening, but are not editable pins.
    static Room entrance(Part part) {
        return part.bay.entrance(part.slot);
    }

    static int opening(Part part) {
        Room r = entrance(part);
        return r.pinned() && r.alongX() ? part.bay.north + r.access : -1;
    }

    static int insideX(Part room) {
        return wall(room) - (room.bay.id == 30 ? 1 : 0);
    }

    static int doorWidth(Part room) {
        return Math.abs(insideX(room) - 72) + 1;
    }

    // Cross both door rows from the centerline to the first cell inside the room.
    private Part threshold(Part room) {
        return space(Math.min(insideX(room), 72), door(room) - 1, doorWidth(room), 2, 2);
    }

    private boolean clear(Part room) {
        if (room.height < 3 || room.low || door(room) < 0) return false;
        Part access = threshold(room);
        return !layout.protectedArea(access) && layout.review(access).solid == 0;
    }

    CampusRooms.Change pin() {
        Part p = current();
        if (p.roomData()
            .pinned()) return layout.editRoom(p, CampusRooms.Action.PIN);
        return p.bay
            .edit(p.slot, CampusRooms.Action.PIN, bay -> !p.low && clear(bay.part(layout.floors, p.slot, false)));
    }

    boolean canFurnish() {
        Part p = current();
        return p != null && p.bay.template == CampusStyle.HYBRID
            && !p.roomData()
                .pinned()
            && CampusBench.fits(p);
    }

    // A temporary street door lets an unpinned hybrid room try furniture without changing the draft.
    CampusPanels previewEntrance() {
        if (!canFurnish()) return null;
        Part p = current();
        Bay candidate = pin().bay;
        if (candidate == null) return null;
        CampusFloors levels = layout.floors.patch(candidate.id, candidate);
        if (levels == null || !layout.canEdit(levels)) return null;
        CampusLayout preview = layout.expand(levels);
        for (Part other : preview.parts)
            if (other.room() && other.bay == candidate && other.slot == p.slot && CampusThreshold.available(other))
                return new CampusPanels(preview, other, section);
        return null;
    }

    boolean canFaceBoth() {
        Part p = current();
        return p != null && p.bay.size() == 2 && !p.bay.pinned() && p.bay.template == CampusStyle.HYBRID;
    }

    boolean canDivide() {
        Part p = current();
        return p != null && p.bay.size() == 1
            && p.bay.hall()
            && !p.bay.pinned()
            && p.bay.template == CampusStyle.HYBRID
            && p.depth >= 10;
    }

    // Leave two rows between the workshops, with one street door in the middle of each facade.
    CampusRooms.Change divide() {
        if (!canDivide()) return new CampusRooms.Change("pinned");
        Bay bay = current().bay;
        Room old = bay.room(0);
        int depth = (old.d - 2) / 2;
        Room[] rooms = new Room[2];
        for (int i = 0; i < rooms.length; i++) {
            int z = old.z + i * (depth + 2);
            int d = i == 0 ? depth : old.d - depth - 2;
            rooms[i] = new Room(old.x, z, old.w, d, old.pose, z + d / 2, old.finish).windows(old.panes)
                .withTrim(old.trim)
                .withBenches(old.benches)
                .withRack(old.rack)
                .fullHeight(old.tall);
        }
        return frontages(bay, rooms);
    }

    // If one shop hides the other, turn the two together, preserving their areas, gap and finishes.
    // No intermediate move through a neighbour and no implicit unlocking of an existing entrance.
    CampusRooms.Change faceBoth() {
        if (!canFaceBoth()) return new CampusRooms.Change("pinned");
        Bay bay = current().bay;
        Room a = bay.room(0), b = bay.room(1);
        boolean turn = a.z < b.z + b.d && b.z < a.z + a.d;
        int left = Math.min(a.x, b.x), north = Math.min(a.z, b.z);
        int width = Math.max(a.x + a.w, b.x + b.w) - left;
        int depth = Math.max(a.z + a.d, b.z + b.d) - north;
        Room[] rooms = { a, b };
        for (int i = 0; i < rooms.length; i++) {
            Room r = rooms[i];
            if (turn) {
                int x = Math.min(left, 20 - depth) + north + depth - r.z - r.d;
                int z = Math.min(north, 20 - width) + r.x - left;
                r = new Room(x, z, r.d, r.w, r.transform(CampusRooms.Action.TURN).pose, 0, r.finish).windows(r.panes)
                    .withTrim(r.trim)
                    .withBenches(r.benches)
                    .withRack(r.rack)
                    .fullHeight(r.tall);
            }
            rooms[i] = r.withAccess(r.z + r.d / 2);
        }
        return frontages(bay, rooms);
    }

    private CampusRooms.Change frontages(Bay bay, Room[] rooms) {
        Bay result = new Bay(bay.id, bay.alternate, rooms);
        if (!result.valid(layout.floors)) return new CampusRooms.Change("path");
        for (int i = 0; i < rooms.length; i++) {
            Part part = result.part(layout.floors, i, false);
            if (!clear(part)) return new CampusRooms.Change("blockedDoor");
            if (layout.protectedArea(part)) return new CampusRooms.Change("guard");
        }
        return new CampusRooms.Change(result, current().slot);
    }

    boolean enter() {
        Part p = current();
        if (p == null || door(p) < 0) return false;
        int target = door(p) - 1;
        move(target);
        if (z != target || !clear(p)) return false;
        Part lane = threshold(p);
        unverified = 0;
        entryLength = SOUTH - target + 1 + lane.width;
        for (int i = 0; i <= SOUTH - target; i++) if (unseen[i]) unverified++;
        for (int x = lane.x; x < lane.x + lane.width; x++)
            if (layout.review(space(x, target, 1, 2, 2)).missing > 0) unverified++;
        interior = new CampusCamera(layout, floor, p.centerZ() / 16 * 9 + p.centerX() / 16);
        interior.select(p);
        interior.focus = true;
        interior.turn = p.bay.id == 30 ? 1 : 3;
        interior.project();
        return true;
    }

    boolean available(Part p, int panel) {
        double middle = p.z + (panel + .5) * p.depth / 4;
        for (Part other : fronts) if (other.bay.id == p.bay.id && setback(other) < setback(p)
            && other.z <= middle
            && middle < other.z + other.depth) return false;
        return true;
    }

    Part current() {
        return fronts.isEmpty() ? null : fronts.get(selected);
    }

    boolean choose(int id) {
        for (int i = fronts.size() - 1; i >= 0; i--) {
            Part p = fronts.get(i);
            if (p.bay.id != id) continue;
            for (int j = 0; j < 4; j++) if (available(p, j)) {
                selected = i;
                section = j;
                return true;
            }
        }
        return false;
    }

    void next(int delta) {
        int size = fronts.size() * 4;
        for (int i = 1; i <= size; i++) {
            int index = Math.floorMod(selected * 4 + section + delta * i, size);
            if (available(fronts.get(index / 4), index % 4)) {
                selected = index / 4;
                section = index % 4;
                return;
            }
        }
    }

    void restore(CampusAvenue previous) {
        z = Math.max(limit(), previous.z);
        Part part = previous.current();
        if (part == null) return;
        for (int i = 0; i < fronts.size(); i++) {
            Part p = fronts.get(i);
            if (p.bay.id == part.bay.id && p.slot == part.slot && available(p, previous.section)) {
                selected = i;
                section = previous.section;
                closeUp = previous.closeUp;
                return;
            }
        }
    }

    int limit() {
        return Math.min(SOUTH, Math.max(NORTH, stop + 1));
    }

    boolean climb() {
        move(NORTH);
        if (stop < 0) stairs = new CampusStair(layout, false);
        return true;
    }

    boolean move(int target) {
        stairs = null;
        interior = null;
        z = Math.max(limit(), Math.min(target, SOUTH));
        closeUp = false;
        return true;
    }
}
