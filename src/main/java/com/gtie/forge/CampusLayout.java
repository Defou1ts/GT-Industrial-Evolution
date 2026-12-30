package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.Survey.Cell;

/** Industrial campus. Bounds are half-open in campus X/Z, absolute in Y. No placement, recipes or world access. */
final class CampusLayout {

    enum Kind {
        POST,
        HALL,
        SHOP,
        LAB,
        GARDEN,
        POND,
        WAY,
        WALK,
        ACCESS,
        CORE,
        RISER,
        UTILITY,
        RESERVE,
        LINE,
        LOCK,
        CANOPY
    }

    static final class Part {

        final Kind kind;
        boolean low;
        CampusRooms.Bay bay;
        int slot;

        CampusRooms.Room roomData() {
            return bay == null ? null : bay.room(slot);
        }

        final int district, level, number, x, z, width, depth, y, height;

        Part(Kind kind, int district, int level, int number, int x, int z, int width, int depth, int y, int height) {
            this.kind = kind;
            this.district = district;
            this.level = level;
            this.number = number;
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.y = y;
            this.height = height;
        }

        int centerX() {
            return x + width / 2;
        }

        int centerZ() {
            return z + depth / 2;
        }

        boolean meets(int left, int north, int w, int d) {
            return x < left + w && left < x + width && z < north + d && north < z + depth;
        }

        boolean room() {
            return kind == Kind.POST || kind == Kind.HALL
                || kind == Kind.SHOP
                || kind == Kind.LAB
                || kind == Kind.UTILITY;
        }
    }

    static final class Review {

        int solid, missing;
    }

    final CampusPlan plan;
    final CampusFloors floors;
    final List<Part> parts = new ArrayList<>();
    final int[] order;
    final int[] low;
    final int locked;
    int rooms, skipped;
    final Survey page;
    private final SiteReservations sites;
    private final int[] protectedRows;
    private final int left, north;
    private int level, district;
    private Floor floor;

    static boolean protectedCell(Cell cell) {
        switch (cell) {
            case ACTIVE:
            case IDLE:
            case NETWORK:
            case TERMINAL:
            case CABLE:
            case PRIVATE:
            case UNKNOWN:
            case UNSUPPORTED:
                return true;
            default:
                return false;
        }
    }

    static int district(int x, int z) {
        return x < 0 || z < 0 || x >= 144 || z >= 144 ? -1 : x / 48 + 3 * (z / 48);
    }

    private static int siteMask(CampusPlan plan, SiteReservations sites) {
        int mask = 0;
        for (int i = 0; i < sites.size(); i++) {
            PlatformDraft site = sites.site(i);
            if (site.corner.dimension != plan.dimension) continue;
            int x = site.corner.x - plan.west, z = site.corner.z - plan.north;
            for (int d = 0; d < 9; d++) {
                int dx = d % 3 * 48, dz = d / 3 * 48;
                if (x < dx + 48 && dx < x + site.width && z < dz + 48 && dz < z + site.depth)
                    mask |= CampusFloors.bit(d);
            }
        }
        return mask;
    }

    // One bit per local survey column only. Keep a one-block margin for service access.
    private static int protect(CampusPlan plan, Survey page, SiteReservations sites, int[] rows) {
        int mask = siteMask(plan, sites);
        for (int z = 0; z < page.depth; z++) for (int x = 0; x < page.width; x++) {
            for (int y = 0; y < page.height; y++) {
                if (!protectedCell(page.at(x, y, z))) continue;
                if (rows != null) rows[z] |= 1 << x;
                int px = page.origin.x + x - plan.west, pz = page.origin.z + z - plan.north;
                for (int dz = -1; dz <= 1; dz += 2)
                    for (int dx = -1; dx <= 1; dx += 2) mask |= CampusFloors.bit(district(px + dx, pz + dz));
                break;
            }
        }
        return mask;
    }

    // The server checks the proposed layout against its own snapshot.
    static boolean allowed(CampusPlan plan, Survey page, SiteReservations sites, CampusFloors next) {
        for (int i = 0; i < plan.floors.rooms.size(); i++) {
            CampusRooms.Bay old = plan.floors.rooms.at(i);
            if (!old.preservesBenches(next.rooms.find(old.id))) return false;
        }
        int changed = plan.floors.changedWings(next);
        if (changed == 0 && plan.floors.lookout == 0
            && next.lookout == 0
            && plan.floors.samePost(next)
            && next.rooms.empty()
            && plan.floors.rooms.empty()) return true;
        int[] rows = new int[page.depth];
        return (changed & protect(plan, page, sites, rows)) == 0
            && allowedLookout(plan.floors, next, plan, page, sites, rows)
            && allowedPost(plan.floors, next, plan, page, sites, rows)
            && allowedRooms(plan.floors, next, plan, page, sites, rows);
    }

    // Constrain the two rooms to the clear strips north of the gallery on either side of the main avenue.
    static Part post(CampusFloors levels, boolean twin) {
        int pose = twin ? levels.copy : levels.post;
        Floor main = levels.get(0);
        if (pose < 0 || main == null) return null;
        int offset = pose / 8;
        int x = twin ? (offset == 1 ? 75 : offset == 2 ? 80 : 77) : (offset == 1 ? 57 : offset == 2 ? 63 : 60);
        boolean turned = (pose & 1) != 0;
        int w = turned ? 5 : 7, d = turned ? 7 : 5;
        return new Part(
            Kind.POST,
            4,
            0,
            twin ? 2 : 1,
            x + (turned ? 1 : 0),
            57 - d,
            w,
            d,
            main.y,
            Math.min(6, main.height));
    }

    private static boolean allowedLookout(CampusFloors old, CampusFloors next, CampusPlan plan, Survey page,
        SiteReservations sites, int[] rows) {
        // A save packet can carry new floor elevations without going through FloorView.edit.
        if (old.lookout != 0) {
            for (int i : new int[] { 0, old.lookout >> 1 }) {
                Floor a = old.get(i), b = next.get(i);
                if (b == null || a.y != b.y || a.height != b.height) return false;
            }
        }
        if (old.lookout == next.lookout) return true;
        if (old.lookout != 0 && excluded(new CampusLookout(old, old.lookout).area, plan, page, sites, rows))
            return false;
        if (next.lookout == 0) return true;
        CampusLookout deck = new CampusLookout(next, next.lookout);
        return !excluded(deck.area, plan, page, sites, rows) && !excluded(deck.approach, plan, page, sites, rows)
            && deck.conflict(plan, page) == null;
    }

    private static boolean allowedPost(CampusFloors old, CampusFloors next, CampusPlan plan, Survey page,
        SiteReservations sites, int[] rows) {
        if (old.samePost(next)) return true;
        for (boolean twin : new boolean[] { false, true }) {
            if (twin && old.copy == next.copy) continue;
            for (CampusFloors state : new CampusFloors[] { old, next }) {
                Part room = post(state, twin);
                if (room != null && excluded(room, plan, page, sites, rows)) return false;
            }
        }
        return true;
    }

    private static boolean allowedRooms(CampusFloors old, CampusFloors next, CampusPlan plan, Survey page,
        SiteReservations sites, int[] rows) {
        if (!next.rooms.valid(next)) return false;
        for (int i = 0; i < old.rooms.size(); i++) {
            CampusRooms.Bay bay = old.rooms.at(i);
            CampusRooms.Bay updated = next.rooms.find(bay.id);
            Floor before = old.get(bay.level), after = next.get(bay.level);
            if (after == null) return false;
            boolean moved = before.y != after.y || before.height != after.height;
            if (moved && bay.pinned() || !bay.preservesFittings(updated)) return false;
            if (!moved && bay.same(updated)) continue;
            if (!available(old, bay, plan, page, sites, rows)) return false;
            if (updated == null && !available(next, CampusRooms.layout(next, bay.id), plan, page, sites, rows))
                return false;
        }
        for (int i = 0; i < next.rooms.size(); i++) {
            CampusRooms.Bay bay = next.rooms.at(i);
            CampusRooms.Bay previous = old.rooms.find(bay.id);
            if (previous == null && old.get(bay.level) != null) {
                if (!available(old, CampusRooms.layout(old, bay.id), plan, page, sites, rows)) return false;
            } else if (previous != null && previous.same(bay)
                && old.get(bay.level).y == next.get(bay.level).y
                && old.get(bay.level).height == next.get(bay.level).height) continue;
            if (!available(next, bay, plan, page, sites, rows)) return false;
            for (int slot = 0; slot < bay.size(); slot++) {
                if (bay.room(slot).gantry != 0 && (previous == null || !bay.room(slot)
                    .same(previous.room(slot))) && !new CampusGantry(bay.part(next, slot, false)).clear(plan, page))
                    return false;
                if (bay.room(slot).bed != 0
                    && (!bay.retainsBed(previous, slot) || old.get(bay.level).y != next.get(bay.level).y)
                    && !new CampusBed(bay.part(next, slot, false)).clear(plan, page)) return false;
                if (bay.room(slot).rack == 0) continue;
                if (bay.retainsRack(previous, slot) && old.get(bay.level).y == next.get(bay.level).y) continue;
                if (!CampusRack.clear(bay.part(next, slot, false), plan, page)) return false;
            }
        }
        return true;
    }

    private static boolean available(CampusFloors floors, CampusRooms.Bay bay, CampusPlan plan, Survey page,
        SiteReservations sites, int[] rows) {
        for (int slot = 0; slot < bay.size(); slot++) {
            Part room = bay.part(floors, slot, false);
            if (excluded(room, plan, page, sites, rows)
                || room.roomData().terrace != 0 && excluded(CampusTerrace.footprint(room), plan, page, sites, rows))
                return false;
            Part lane = bay.part(floors, slot, true);
            if (lane != null && excluded(lane, plan, page, sites, rows)) return false;
        }
        return true;
    }

    boolean copyClear(CampusRooms.Bay bay) {
        return clearSlot(bay, bay.size() - 1);
    }

    boolean clearSlot(CampusRooms.Bay bay, int slot) {
        Part room = bay.part(floors, slot, false);
        if (protectedArea(room) || room.roomData().terrace != 0 && protectedArea(CampusTerrace.footprint(room)))
            return false;
        Part lane = bay.part(floors, slot, true);
        return lane == null || !protectedArea(lane);
    }

    // Rank candidates against the same protected columns and reservations as the final check.
    CampusRooms.Change editRoom(Part room, CampusRooms.Action action) {
        if (action == CampusRooms.Action.RESTORE) return room.bay.restore(floors, room.slot);
        return room.bay.edit(room.slot, action, bay -> {
            if (action == CampusRooms.Action.COPY) return copyClear(bay);
            Part lane = bay.part(floors, room.slot, true);
            return lane == null || !protectedArea(lane);
        });
    }

    boolean canEdit(CampusFloors next) {
        return next != null && (floors.changedWings(next) & locked) == 0
            && allowedLookout(floors, next, plan, page, sites, protectedRows)
            && allowedPost(floors, next, plan, page, sites, protectedRows)
            && (floors.rooms == next.rooms || allowedRooms(floors, next, plan, page, sites, protectedRows));
    }

    // Only the requested band is needed for comparisons. District 4 denotes the campus, never an editable wing.
    // The protected rows belong to the original immutable snapshot.
    CampusLayout(CampusLayout source, int district, int level, CampusStyle style) {
        this(
            source,
            district,
            level,
            district == 4 ? source.floors.preset(style, source.locked) : source.floors.style(district, style));
    }

    CampusLayout(CampusLayout source, int district, int level, CampusFloors choice) {
        plan = source.plan;
        floors = choice;
        page = source.page;
        sites = source.sites;
        left = source.left;
        north = source.north;
        protectedRows = source.protectedRows;
        locked = source.locked;
        order = new int[] { level };
        low = new int[floors.size()];
        this.level = level;
        floor = floors.get(level);
        if (district == 4) band();
        else {
            this.district = district;
            wing(48 * (district % 3), 48 * (district / 3));
        }
    }

    CampusLayout expand(CampusFloors next) {
        return floors == next ? this : new CampusLayout(plan, next, page, sites);
    }

    private void band() {
        for (district = 0; district < 9; district++) {
            if (district == 4) atrium();
            else wing(48 * (district % 3), 48 * (district / 3));
        }
    }

    CampusLayout(CampusPlan plan, CampusFloors floors, Survey page, SiteReservations sites) {
        this(plan, floors, page, sites, false);
    }

    // A desk needs only the south wing and bands that could intersect its two blocks of headroom.
    static CampusLayout workshops(CampusPlan plan, Survey page) {
        return new CampusLayout(plan, plan.floors, page, SiteReservations.EMPTY, true);
    }

    private CampusLayout(CampusPlan plan, CampusFloors floors, Survey page, SiteReservations sites, boolean workshops) {
        this.plan = plan;
        this.floors = floors;
        this.page = page;
        this.sites = sites;
        left = page.origin.x - plan.west;
        north = page.origin.z - plan.north;
        protectedRows = new int[page.depth];
        locked = protect(plan, page, sites, protectedRows);
        order = new int[floors.size()];
        for (int i = 0; i < order.length; i++) {
            int at = i;
            while (at > 0 && floors.get(order[at - 1]).y > floors.get(i).y) {
                order[at] = order[at - 1];
                at--;
            }
            order[at] = i;
        }
        for (int i : order) {
            level = i;
            floor = floors.get(level);
            if (!workshops) band();
            else if (floor.y >= floors.get(0).y && floor.y <= floors.get(0).y + 2) {
                district = 7;
                wing(48, 96);
            }
        }
        low = new int[order.length];
        // Two clear cells above a floor. Compare the next bands only where headroom can overlap.
        for (int i = 0; i < order.length; i++) {
            int y = floors.get(order[i]).y;
            if (y <= 253 && (i + 1 == order.length || floors.get(order[i + 1]).y > y + 2)) continue;
            for (Part lower : parts) {
                if (lower.y != y || !(lower.room() || lower.kind == Kind.WAY
                    || lower.kind == Kind.WALK
                    || lower.kind == Kind.ACCESS)) continue;
                lower.low = y > 253;
                if (!lower.low) for (Part upper : parts) {
                    if (upper.y > y + 2) break;
                    if (upper.y <= y || upper.kind == Kind.RESERVE || lower.district != upper.district) continue;
                    if (lower.meets(upper.x, upper.z, upper.width, upper.depth)) {
                        lower.low = true;
                        break;
                    }
                }
                if (lower.low) low[lower.level]++;
            }
        }
    }

    int nearest(int y) {
        int index = order[0];
        for (int i : order) {
            Floor f = floors.get(i);
            if (f.y <= y) index = i;
        }
        return index;
    }

    static boolean hidden(Part room, CampusPlan plan, Survey page, SiteReservations sites) {
        return hidden(room, plan, page, sites, null);
    }

    static boolean hidden(Part room, CampusPlan plan, Survey page, SiteReservations sites, CampusGantry crane) {
        int[] rows = new int[page.depth];
        protect(plan, page, sites, rows);
        if (crane != null) rows = crane.branch.forReview(plan, page, rows);
        Part lane = room.bay.part(plan.floors, room.slot, true);
        return excluded(room, plan, page, sites, rows)
            || room.roomData().terrace != 0 && excluded(CampusTerrace.footprint(room), plan, page, sites, rows)
            || lane != null && excluded(lane, plan, page, sites, rows);
    }

    static boolean excluded(Part part, CampusPlan plan, Survey page, SiteReservations sites) {
        int[] rows = new int[page.depth];
        protect(plan, page, sites, rows);
        return excluded(part, plan, page, sites, rows);
    }

    private static boolean excluded(Part part, CampusPlan plan, Survey page, SiteReservations sites,
        int[] protectedRows) {
        int left = page.origin.x - plan.west, north = page.origin.z - plan.north;
        if (reserved(part, plan, sites)) return true;
        return protectedColumn(part, page, left, north, protectedRows);
    }

    boolean reserved(int x, int z) {
        return sites.contains(plan.dimension, x, z);
    }

    boolean reserved(Part area) {
        return reserved(area, plan, sites);
    }

    private static boolean reserved(Part part, CampusPlan plan, SiteReservations sites) {
        for (int i = 0; i < sites.size(); i++) {
            PlatformDraft s = sites.site(i);
            if (s.corner.dimension == plan.dimension
                && part.meets(s.corner.x - plan.west, s.corner.z - plan.north, s.width, s.depth)) return true;
        }
        return false;
    }

    private static boolean protectedColumn(Part part, Survey page, int left, int north, int[] protectedRows) {
        int start = Math.max(0, part.x - left - 1), end = Math.min(page.width, part.x + part.width - left + 1);
        if (start >= end) return false;
        int range = (int) ((1L << end) - (1L << start));
        for (int z = Math.max(0, part.z - north - 1); z < Math.min(page.depth, part.z + part.depth - north + 1); z++)
            if ((protectedRows[z] & range) != 0) return true;
        return false;
    }

    boolean protectedArea(Part area) {
        return excluded(area, plan, page, sites, protectedRows);
    }

    private void add(Kind kind, int number, int x, int z, int w, int d, int height) {
        Part part = new Part(kind, district, level, number, x, z, w, d, floor.y, Math.min(floor.height, height));
        add(part);
    }

    private void add(Part part) {
        if (excluded(part, plan, page, sites, protectedRows)) {
            skipped++;
            return;
        }
        if (part.room()) rooms++;
        parts.add(part);
    }

    // Keep the central well open except for the chosen cantilever. Four paired stairs and service shafts
    // sit in the corners of D4/F4/D6/F6, outside the three-wide circulation ring.
    private void atrium() {
        if (floors.lookout != 0 && floors.lookout >> 1 == level) {
            CampusLookout deck = new CampusLookout(floors, floors.lookout);
            if (!protectedArea(deck.area)) add(deck.platform);
        }
        if (level == 0) {
            add(post(floors, false));
            if (floors.copy >= 0) add(post(floors, true));
        }
        for (int side : new int[] { 0, 1 }) {
            add((side == 0 ? CampusDeck.Edge.NORTH : CampusDeck.Edge.SOUTH).band(level, floor.y));
            add((side == 0 ? CampusDeck.Edge.WEST : CampusDeck.Edge.EAST).band(level, floor.y));
            int start = side == 0 ? 48 : 87;
            add(Kind.WAY, 0, 70, start, 5, 9, 1);
            add(Kind.WAY, 0, start, 70, 9, 5, 1);
            for (int row : new int[] { 0, 1 }) {
                int x = side == 0 ? 51 : 87, z = row == 0 ? 51 : 87;
                int n = 1 + row * 2 + side;
                add(Kind.CORE, n, x, z, 6, 6, floor.height);
                add(Kind.WALK, n, side == 0 ? 54 : 87, row == 0 ? 57 : 84, 3, 3, 1);
                add(Kind.RISER, n, side == 0 ? 48 : 93, z, 3, 6, floor.height);
            }
        }
    }

    private void wing(int x, int z) {
        boolean secondary = district % 3 != 1 && district / 3 != 1;
        int width = secondary ? 3 : 5;
        int mid = secondary ? 23 : 22;
        add(Kind.WAY, 0, x, z + mid, 48, width, 1);
        add(Kind.WAY, 0, x + mid, z, width, mid, 1);
        add(Kind.WAY, 0, x + mid, z + mid + width, width, 48 - mid - width, 1);
        int main = floors.get(0).y;
        for (int q = 0; q < 4; q++) {
            int a = x + ((q & 1) == 0 ? 2 : 28), b = z + (q < 2 ? 2 : 28), n = 1 + 2 * q;
            boolean high = floor.y > main;
            if (district == 8 && q == 3) {
                add(Kind.RESERVE, n, a, b, 18, 18, 1);
                continue;
            }
            if (district == 7 && q < 2 && floor.y >= main) {
                if (!high) add(Kind.POND, n, a + 2, b, 14, 18, 1);
                continue;
            }
            if (floor.y >= main && (district == 6 && q < 3 || district == 5 && high && q % 2 == 1)) {
                add(Kind.GARDEN, n, a, b, 18, 18, 2);
                continue;
            }
            CampusRooms.Bay bay = CampusRooms.layout(floors, level * 36 + district * 4 + q);
            for (int slot = 0; slot < bay.size(); slot++) {
                Part room = bay.part(floors, slot, false);
                Part approach = bay.part(floors, slot, true);
                if (approach != null && (excluded(approach, plan, page, sites, protectedRows)
                    || excluded(room, plan, page, sites, protectedRows))) {
                    CampusRooms.Bay saved = plan.floors.rooms.find(bay.id);
                    if (room.roomData().branch != 0 && saved != null && saved.same(bay)) {
                        int[] review = new CampusGantry(room).branch.forReview(plan, page, protectedRows);
                        if (!excluded(approach, plan, page, sites, review)
                            && !excluded(room, plan, page, sites, review)) {
                            rooms++;
                            parts.add(room);
                            parts.add(approach);
                            continue;
                        }
                    }
                    skipped += 2;
                    continue;
                }
                add(room);
                if (approach != null) add(approach);
            }
        }
    }

    // This is a local snapshot intersection, never a buildability decision. Historical bits give no credit.
    Review review(Part part) {
        Review r = new Review();
        r.missing = part.width * part.depth * part.height;
        for (int y = Math.max(page.origin.y, part.y); y
            < Math.min(page.origin.y + page.height, part.y + part.height); y++)
            for (int z = Math.max(north, part.z); z < Math.min(north + page.depth, part.z + part.depth); z++)
                for (int x = Math.max(left, part.x); x < Math.min(left + page.width, part.x + part.width); x++) {
                    Cell cell = page.at(x - left, y - page.origin.y, z - north);
                    if (cell == Cell.UNKNOWN || cell == Cell.PRIVATE || cell == Cell.UNSUPPORTED) continue;
                    r.missing--;
                    if (cell != Cell.AIR) r.solid++;
                }
        return r;
    }

    void markers(List<Part> out, int selected) {
        int y = floors.get(selected).y;
        for (int i = 0; i < sites.size(); i++) {
            PlatformDraft site = sites.site(i);
            if (site.corner.dimension != plan.dimension) continue;
            int x = site.corner.x - plan.west, z = site.corner.z - plan.north;
            int x0 = Math.max(0, x), z0 = Math.max(0, z), x1 = Math.min(144, x + site.width),
                z1 = Math.min(144, z + site.depth);
            if (x0 < x1 && z0 < z1)
                out.add(new Part(Kind.LOCK, district(x0, z0), selected, 0, x0, z0, x1 - x0, z1 - z0, y, 1));
        }
        // Only a bounded set of aggregate markers. All columns still participate in exclusions.
        int count = 0;
        for (int z = 0; z < page.depth; z++) for (int x = 0; x < page.width; x++) {
            if ((protectedRows[z] & (1 << x)) == 0) continue;
            int d = district(left + x, north + z);
            if (d < 0) continue;
            out.add(new Part(Kind.LINE, d, selected, 0, left + x, north + z, 1, 1, y, 2));
            if (++count == 64) return;
        }
    }
}
