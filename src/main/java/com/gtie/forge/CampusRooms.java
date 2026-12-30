package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.network.PacketBuffer;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

/**
 * Sparse overrides for the four 20 x 20 work areas in each outer district.
 * A room never owns the intervening streets. A pinned approach ends at the curb.
 */
final class CampusRooms {

    static final int LIMIT = 24, CAPACITY = 4;
    private static final int TRIM_TAG = 0x8000, TEMPLATE_PIN_TAG = 0x4000;
    // Nine low bits address 8 floors x 36 parcels. The mask identifies exactly which slots depart from the template.
    private static final int SHAPE_TAG = 0x2000, SHAPE_SHIFT = 9, SHAPE_BITS = 15 << SHAPE_SHIFT;
    static final int MAX_BYTES = 1 + LIMIT * (3 + 7 * CAPACITY);
    static final CampusRooms EMPTY = new CampusRooms(new Bay[0]);

    enum CopyDoor {
        DEFAULT,
        X,
        Z
    }

    enum Action {
        WEST,
        EAST,
        NORTH,
        SOUTH,
        NARROW,
        WIDEN,
        SHORTEN,
        LENGTHEN,
        TURN,
        MIRROR,
        PIN,
        REROUTE,
        DOOR_MINUS,
        DOOR_PLUS,
        COPY,
        REMOVE,
        WALL,
        BRICK,
        QUARTZ,
        GRAPHITE,
        LIGHT,
        GLASS,
        PLANTS,
        INTERIOR,
        RESTORE,
        RESET
    }

    static final class Room {

        final int x, z, w, d, pose, access;
        // Two bits each for cladding and lighting, one each for glass and planting, two for fittings.
        final int finish;
        // Four glazing sections on the street-facing wall, in world order from north to south.
        final int panes;
        // Zero follows the wall. Bits 0..1 select the ledge material, bit 2 adds light insets.
        final int trim;
        // Bit 0 = north workstation, bit 1 = south. Relative to the street, independent of camera rotation.
        final int benches;
        // One rack in the rear part of the room. 0 = none, 1 = north, 2 = south.
        final int rack;
        // Propagation bed on the east terraces. Zero leaves the existing room untouched.
        final int bed;
        // Cascade north/south. Pairs 1–2, 3–4 and 5–6 select a terrace, stair and glazed bridge. Values 7–8 add a
        // second stair.
        final int terrace;
        // A pinned crane at the near (1) or far (2) end of the west foundry.
        final int gantry;
        // 0 no cable, 1 low, 2 raised between the same two wall taps.
        final int branch;
        final boolean tall;

        Room(int x, int z, int w, int d, int pose, int access) {
            this(x, z, w, d, pose, access, 0);
        }

        Room(int x, int z, int w, int d, int pose, int access, int finish) {
            this(x, z, w, d, pose, access, finish, 0, 0);
        }

        private Room(int x, int z, int w, int d, int pose, int access, int finish, int panes, int trim) {
            this(x, z, w, d, pose, access, finish, panes, trim, false, 0, 0, 0, 0);
        }

        Room fullHeight(boolean value) {
            return tall == value ? this
                : new Room(x, z, w, d, pose, access, finish, panes, trim, value, benches, rack, bed, terrace);
        }

        private Room(int x, int z, int w, int d, int pose, int access, int finish, int panes, int trim, boolean tall,
            int benches, int rack, int bed, int terrace) {
            this(x, z, w, d, pose, access, finish, panes, trim, tall, benches, rack, bed, terrace, 0, 0);
        }

        private Room(int x, int z, int w, int d, int pose, int access, int finish, int panes, int trim, boolean tall,
            int benches, int rack, int bed, int terrace, int gantry, int branch) {
            this.branch = branch;
            this.gantry = gantry;
            this.terrace = terrace;
            this.bed = bed;
            this.rack = rack;
            this.benches = benches;
            this.tall = tall;
            this.trim = trim;
            this.panes = panes;
            this.finish = finish;
            this.x = x;
            this.z = z;
            this.w = w;
            this.d = d;
            this.pose = pose;
            this.access = access;
        }

        Room crane(int setting) {
            return new Room(
                x,
                z,
                w,
                d,
                pose,
                access,
                finish,
                panes,
                trim,
                tall,
                benches,
                rack,
                bed,
                terrace,
                setting,
                0);
        }

        Room withBranch(int route) {
            return new Room(
                x,
                z,
                w,
                d,
                pose,
                access,
                finish,
                panes,
                trim,
                tall,
                benches,
                rack,
                bed,
                terrace,
                gantry,
                route);
        }

        int craneTag() {
            return gantry + 2 * branch;
        }

        int cranePhase() {
            return gantry - 1 | branch << 2;
        }

        int wall() {
            return finish & 3;
        }

        int light() {
            return (finish >> 2) & 3;
        }

        boolean glass() {
            return (finish & 16) != 0;
        }

        boolean glass(int section) {
            return glass() ^ (panes & (1 << section)) != 0;
        }

        Room windows(int mask) {
            return new Room(x, z, w, d, pose, access, finish, mask, trim, tall, benches, rack, bed, terrace);
        }

        Room withTrim(int value) {
            return new Room(x, z, w, d, pose, access, finish, panes, value, tall, benches, rack, bed, terrace);
        }

        Room withBenches(int mask) {
            return new Room(x, z, w, d, pose, access, finish, panes, trim, tall, mask, rack, bed, terrace);
        }

        Room withRack(int value) {
            return new Room(x, z, w, d, pose, access, finish, panes, trim, tall, benches, value, bed, terrace);
        }

        Room withBed(int side) {
            return new Room(
                x,
                z,
                w,
                d,
                pose,
                access,
                finish,
                panes,
                trim,
                tall,
                benches,
                rack,
                side,
                side == 0 ? 0 : terrace);
        }

        Room withTerrace(int side) {
            return new Room(x, z, w, d, pose, access, finish, panes, trim, tall, benches, rack, bed, side);
        }

        boolean stepped() {
            return terrace > 2;
        }

        int cascade() {
            return terrace == 0 ? 0 : 1 + (terrace - 1) % 2;
        }

        boolean bridged() {
            return terrace > 4;
        }

        boolean through() {
            return terrace > 6;
        }

        CampusFacade.Section gardenSection() {
            if (through()) return CampusFacade.Section.GARDEN_LOOP;
            if (bridged()) return CampusFacade.Section.GARDEN_BRIDGE;
            return stepped() ? CampusFacade.Section.GARDEN_STAIR : CampusFacade.Section.TERRACE;
        }

        Room landing(int q) {
            int extra = bridged() ? 2 : stepped() ? 1 : 0;
            int start = z + d / 2 - 4 - (cascade() == 2 ? extra : 0);
            int width = bridged() ? CampusTerrace.BRIDGE_WIDTH : 4;
            return new Room((q & 1) == 0 ? x + w : x - width, start, width, 8 + extra, 0, 0);
        }

        boolean planted() {
            return (finish & 32) != 0;
        }

        int interior() {
            return finish >>> 6;
        }

        Room decorate(int value) {
            return new Room(x, z, w, d, pose, access, value, panes, trim, tall, benches, rack, bed, terrace);
        }

        boolean pinned() {
            return access != 0;
        }

        boolean sameShape(Room other) {
            return other != null && x == other.x && z == other.z && w == other.w && d == other.d && pose == other.pose;
        }

        boolean same(Room other) {
            return sameShape(other) && access == other.access
                && finish == other.finish
                && panes == other.panes
                && benches == other.benches
                && rack == other.rack
                && bed == other.bed
                && gantry == other.gantry
                && branch == other.branch
                && terrace == other.terrace
                && trim == other.trim
                && tall == other.tall;
        }

        boolean overlaps(Room other) {
            return x < other.x + other.w && other.x < x + w && z < other.z + other.d && other.z < z + d;
        }

        boolean fits() {
            return x >= 0 && z >= 0
                && w >= 4
                && d >= 4
                && x + w <= 20
                && z + d <= 20
                && pose >= 0
                && pose < 8
                && finish >= 0
                && finish < 256
                && panes >= 0
                && panes < 16
                && trim >= 0
                && trim < 8
                && (gantry == 0 ? branch == 0
                    : branch >= 0 && branch <= 2
                        && gantry >= 1
                        && gantry <= 2
                        && CampusGantry.fits(this)
                        && trim == 0
                        && panes == 0
                        && benches == 0
                        && rack == 0
                        && bed == 0)
                && (rack == 0 || rack >= 1 && rack <= 2 && alongX() && CampusRack.fits(w, d))
                && (terrace == 0 || bed != 0 && terrace >= 1 && terrace <= 8)
                && (bed == 0 || bed >= 1 && bed <= 2 && w >= 8 && d >= 8 && panes == 0 && benches == 0 && rack == 0)
                && benches >= 0
                && benches < 4
                && (benches == 0 || w >= 8 && d >= 7);
        }

        boolean alongX() {
            return access <= 19;
        }

        // Door center relative to the midpoint of the wall, normalized like the facade.
        double opening() {
            int wall = alongX() ? d : w;
            int center = alongX() ? access - z : access - 20 - x;
            return 2.0 * center / wall - 1;
        }

        Room lane(int q, int curb) {
            if (!pinned()) return null;
            // 1..19 runs along X, 21..39 along Z. Store the door, not a path supplied by a client.
            boolean alongX = alongX();
            int edge = access - (alongX ? 1 : 21);
            int start = alongX ? z : x, end = start + (alongX ? d : w);
            if (edge < start || edge + 2 > end) return null;
            boolean forward = (q & (alongX ? 1 : 2)) == 0;
            int from = alongX ? x : z, to = from + (alongX ? w : d);
            int a = forward ? to : -curb, length = forward ? 20 + curb - to : from + curb;
            return alongX ? new Room(a, edge, length, 2, 0, 0) : new Room(edge, a, 2, length, 0, 0);
        }

        Room withAccess(int edge) {
            return new Room(
                x,
                z,
                w,
                d,
                pose,
                edge,
                finish,
                panes,
                trim,
                tall,
                benches,
                rack,
                bed,
                terrace,
                edge == 0 ? 0 : gantry,
                edge == 0 ? 0 : branch);
        }

        Room transform(Action action) {
            switch (action) {
                case TURN:
                    int left = Math.max(0, Math.min(20 - d, x + (w - d) / 2));
                    int top = Math.max(0, Math.min(20 - w, z + (d - w) / 2));
                    return new Room(left, top, d, w, pose & 4 | (pose + 1) & 3, 0);
                case MIRROR:
                    return new Room(x, z, w, d, pose ^ 4, 0);
                case WEST:
                    return new Room(x - 1, z, w, d, pose, 0);
                case EAST:
                    return new Room(x + 1, z, w, d, pose, 0);
                case NORTH:
                    return new Room(x, z - 1, w, d, pose, 0);
                case SOUTH:
                    return new Room(x, z + 1, w, d, pose, 0);
                case NARROW:
                    return new Room(x, z, w - 1, d, pose, 0);
                case WIDEN:
                    return new Room(x, z, w + 1, d, pose, 0);
                case SHORTEN:
                    return new Room(x, z, w, d - 1, pose, 0);
                case LENGTHEN:
                    return new Room(x, z, w, d + 1, pose, 0);
                default:
                    throw new IllegalArgumentException();
            }
        }
    }

    static final class Bay {

        final int id, level, district, q, left, north;
        final boolean alternate;
        // Only generated bays have automatic approaches. Materialized rooms own their exact geometry.
        final CampusStyle template;
        private final Room[] rooms;
        private final int reshaped;
        // Dense indices address the current revision. Template numbers survive a move out of the parcel.
        private final int[] numbers;

        Bay(int id, boolean alternate, Room... rooms) {
            this(id, alternate, CampusStyle.HYBRID, rooms);
        }

        Bay(int id, boolean alternate, CampusStyle template, Room... rooms) {
            this(id, alternate, template, 0, rooms);
        }

        private Bay(int id, boolean alternate, CampusStyle template, int reshaped, Room[] rooms) {
            this(id, alternate, template, reshaped, rooms, null);
        }

        private Bay(int id, boolean alternate, CampusStyle template, int reshaped, Room[] rooms, int[] numbers) {
            this.numbers = numbers;
            this.reshaped = reshaped;
            this.template = template;
            this.id = id;
            this.alternate = alternate;
            this.rooms = rooms;
            level = id / 36;
            district = id / 4 % 9;
            q = id % 4;
            left = district % 3 * 48 + ((q & 1) == 0 ? 1 : 28);
            north = district / 3 * 48 + (q < 2 ? 1 : 28);
        }

        int size() {
            return rooms.length;
        }

        Room room(int index) {
            return index < 0 || index >= rooms.length ? null : rooms[index];
        }

        private int originals() {
            return template == CampusStyle.HYBRID ? (hall() ? 1 : 2) : template.originals(id, alternate);
        }

        // Use the first vacant number for a new arrival. Never renumber an existing door.
        private int number(int slot) {
            if (numbers == null) return slot;
            if (slot < size()) return numbers[slot];
            int used = 0;
            for (int n : numbers) used |= 1 << n;
            return Integer.numberOfTrailingZeros(~used);
        }

        private Room numbered(int n) {
            for (int i = 0; i < size(); i++) if (number(i) == n) return rooms[i];
            return null;
        }

        private boolean needsNumbers(int[] labels) {
            if (labels.length < originals()) return true;
            for (int i = 0; i < labels.length; i++) if (labels[i] != i) return true;
            return false;
        }

        // The caller checks the complete edited pair, including both approaches, before exposing a draft.
        Bay without(int slot) {
            if (size() <= 1 || room(slot) == null || rooms[slot].pinned()) return null;
            Room[] kept = new Room[size() - 1];
            int[] labels = new int[kept.length];
            int mask = 0;
            for (int i = 0, j = 0; i < size(); i++) {
                if (i == slot) continue;
                kept[j] = rooms[i];
                labels[j] = number(i);
                if ((reshaped & 1 << i) != 0) mask |= 1 << j;
                j++;
            }
            return new Bay(id, alternate, template, mask, kept, needsNumbers(labels) ? labels : null);
        }

        int curb() {
            return district % 3 != 1 && district / 3 != 1 ? 2 : 1;
        }

        // The template still supplies approaches for siblings. An explicit pin takes precedence.
        Room entrance(int slot) {
            Room r = rooms[slot];
            if (r.pinned() || template == CampusStyle.HYBRID) return r;
            // A transverse template door would open into the plants after releasing a pin.
            return r.bed != 0 ? r.withAccess(r.z + r.d / 2) : template.door(r, number(slot));
        }

        int setback() {
            return hall() ? 0 : (q + district) % 3;
        }

        boolean hall() {
            return (q + district) % 3 == (alternate ? 1 : 0);
        }

        boolean pinned() {
            for (Room room : rooms) if (room.pinned()) return true;
            return false;
        }

        CampusStyle standard() {
            if (template != CampusStyle.HYBRID) return template;
            if (district == 3) return CampusStyle.BOULEVARD;
            if (district == 5 || district == 6) return CampusStyle.TERRACES;
            return CampusStyle.ATRIUM;
        }

        CampusStyle interior(int slot) {
            int code = rooms[slot].interior();
            return code == 0 ? standard() : CampusStyle.at(code, 1);
        }

        // The low three count bits suffice for four rooms. Tag extended finishes explicitly so
        // legacy rooms with a stray high bit still fail closed. Zero retains the old byte layout.
        private int treatment() {
            if (template != CampusStyle.HYBRID) return template.code + 1;
            for (Room r : rooms) if (r.interior() != 0) return 1;
            return 0;
        }

        private boolean taggedPins() {
            return template != CampusStyle.HYBRID && pinned();
        }

        // On save, require a separate revision to release a retained pin before changing its workstations.
        // Draft undo is local and may still restore the exact previous geometry in one step.
        boolean retainsBed(Bay previous, int slot) {
            Room old = previous == null ? null : previous.numbered(number(slot));
            return old != null && old.sameShape(rooms[slot])
                && old.bed == rooms[slot].bed
                && old.terrace == rooms[slot].terrace
                && old.wall() == rooms[slot].wall()
                && old.access == rooms[slot].access;
        }

        boolean retainsRack(Bay previous, int slot) {
            Room old = previous == null ? null : previous.numbered(number(slot));
            return old != null && old.sameShape(rooms[slot]) && old.rack == rooms[slot].rack;
        }

        boolean preservesBenches(Bay updated) {
            if (id % 36 == 15) {
                Room old = room(0);
                // Releasing a fitted crane clears its door and attachment in one dedicated edit.
                Room next = updated == null ? null : updated.room(0);
                // A service run can change without releasing the pinned beam or touching the room.
                if (old.gantry != 0) return next != null && old.withBranch(next.branch)
                    .same(next) || old.withAccess(0)
                        .same(next);
                return next == null || next.gantry == 0 || !old.pinned();
            }
            if (!frontage() && !CampusBed.terrace(id)) return true;
            for (int i = 0; i < size(); i++) {
                Room old = rooms[i];
                if (!old.pinned()) continue;
                Room retained = updated == null ? null : updated.numbered(number(i));
                if (old.bed != (retained == null ? 0 : retained.bed)
                    || old.bed != 0 && (!old.sameShape(retained) || old.terrace != retained.terrace)) return false;
                if (old.benches != (retained == null ? 0 : retained.benches)
                    || old.rack != (retained == null ? 0 : retained.rack)) return false;
                if (updated != null) for (Room next : updated.rooms) if (next.x == old.x && next.z == old.z
                    && (next.benches != old.benches || next.rack != old.rack
                        || next.bed != old.bed
                        || next.terrace != old.terrace))
                    return false;
            }
            return true;
        }

        boolean preservesFittings(Bay updated) {
            if (updated == null) return true;
            // Template slots have stable identities. Moving a sibling cannot resize a retained pin.
            for (int i = 0; i < size(); i++) {
                Room old = rooms[i];
                if (!old.pinned()) continue;
                Room retained = updated.numbered(number(i));
                if ((numbers != null || updated.numbers != null) && retained == null) return false;
                if (template != CampusStyle.HYBRID && number(i) < originals()
                    && retained != null
                    && retained.pinned()
                    && !old.sameShape(retained)) return false;
                for (Room next : updated.rooms) {
                    if (next.pinned() && next.x == old.x
                        && next.z == old.z
                        && (next.interior() != old.interior() || next.wall() != old.wall()
                            || next.benches != old.benches
                            || next.rack != old.rack
                            || next.gantry != old.gantry
                            || next.bed != old.bed
                            || next.terrace != old.terrace
                            || next.trim != old.trim
                            || next.tall != old.tall
                            || old.interior() == 0 && standard() != updated.standard()))
                        return false;
                }
            }
            return true;
        }

        boolean same(Bay other) {
            if (other == null || other.id != id
                || other.template != template
                || other.alternate != alternate
                || size() != other.size()) return false;
            for (int i = 0; i < size(); i++)
                if (number(i) != other.number(i) || !rooms[i].same(other.room(i))) return false;
            return true;
        }

        private int differences(Bay original) {
            int mask = 0;
            for (int i = 0; i < size(); i++) if (!rooms[i].sameShape(original.room(number(i)))) mask |= 1 << i;
            return mask;
        }

        // A reverse edit can return a slot to its original shape. Only normalize local drafts, never incoming data.
        Bay compact(CampusFloors levels) {
            if (reshaped == 0 || template == CampusStyle.HYBRID || levels.get(level) == null) return this;
            int mask = reshaped & differences(template.generate(id, levels, alternate));
            return mask == reshaped ? this : new Bay(id, alternate, template, mask, rooms, numbers);
        }

        boolean canRestore(int slot) {
            return room(slot) != null && (reshaped & 1 << slot) != 0
                && !rooms[slot].pinned()
                && number(slot) < originals();
        }

        Change restore(CampusFloors levels, int slot) {
            Room old = room(slot);
            if (old == null || !canRestore(slot)) return new Change("pinned");
            Room original = template.generate(id, levels, alternate)
                .room(number(slot));
            return reshape(
                slot,
                original.decorate(old.finish)
                    .windows(old.panes)
                    .withTrim(old.trim)
                    .withBenches(old.benches)
                    .withRack(old.rack)
                    .withBed(old.bed)
                    .withTerrace(old.terrace)
                    .fullHeight(old.tall));
        }

        boolean valid(CampusFloors levels) {
            if (levels.get(level) == null || district == 4
                || size() < 1
                || size() > CAPACITY
                || (numbers == null ? size() < originals() : !needsNumbers(numbers))) return false;
            int main = levels.get(0).y, y = levels.get(level).y;
            if (district == 8 && q == 3 || y >= main && (district == 7 && q < 2 || district == 6 && q < 3)
                || y > main && district == 5 && (q & 1) == 1) return false;
            if (template == CampusStyle.HYBRID) {
                if (reshaped != 0) return false;
            } else {
                if (y < main) return false;
                Bay expected = template.generate(id, levels, alternate);
                if (reshaped != differences(expected)) return false;
            }
            for (int slot = 0; slot < rooms.length; slot++) {
                Room r = rooms[slot];
                if (!r.fits() || r.tall && setback() == 0 || r.panes != 0 && !frontage() || conflict(r, r) != null)
                    return false;
                Room door = entrance(slot);
                if (r.gantry != 0 && (id % 36 != 15 || slot != 0 || !CampusGantry.level(levels, level))) return false;
                if (r.terrace != 0 && (!landingFits(slot, r) || !CampusTerrace.headroom(levels, this, r))) return false;
                if (r.bed != 0 && (!CampusBed.terrace(id) || part(levels, slot, false).height < 4
                    || !CampusBed.headroom(levels)
                    || door.pinned() && !CampusBed.central(door))) return false;
                if ((r.benches != 0 || r.rack != 0)
                    && (!frontage() || !door.alongX() || part(levels, slot, false).height < 4)) return false;
                if (door.pinned()) {
                    Room lane = door.lane(q, curb());
                    if (lane == null || conflict(lane, r) != null) return false;
                }
            }
            return true;
        }

        boolean frontage() {
            return id == 30 || id == 31;
        }

        private boolean customized() {
            for (Room room : rooms) if (room.panes != 0) return true;
            return false;
        }

        private boolean hasTrim() {
            for (Room room : rooms) if (room.trim != 0) return true;
            return false;
        }

        Change trim(int slot, int value, boolean walls) {
            Room old = room(slot);
            if (old == null || value < 0 || value > 7) return new Change("edge");
            if (old.pinned()) return new Change("pinned");
            if (walls && (value & 3) != 0) {
                old = old.decorate((old.finish & ~3) | (value & 3));
                value &= CampusTrim.LIT;
            }
            return decorate(slot, old.withTrim(value));
        }

        private boolean landingFits(int slot, Room r) {
            Room landing = r.landing(q);
            return landing.fits() && conflict(landing, room(slot)) == null;
        }

        Change terrace(int slot, int bedSide, int side, boolean raise) {
            if (side < 0 || side > 8 || bedSide < 1 || bedSide > 2) return new Change("edge");
            Change fitted = bed(slot, bedSide, raise);
            if (fitted.error != null) return fitted;
            Room next = fitted.bay.room(slot)
                .withTerrace(side);
            if (side != 0 && !landingFits(slot, next)) {
                // A full-width hybrid shed may give up its front strip. Never shift a saved planter.
                if (room(slot).bed != 0 || next.trim != 0)
                    return new Change(next.bridged() ? "bridgeSpace" : next.stepped() ? "stairSpace" : "terraceSpace");
                for (int inset = 1; inset <= 4 && next.w - inset >= 8; inset++) {
                    Room cut = new Room(
                        next.x + ((q & 1) == 0 ? 0 : inset),
                        next.z,
                        next.w - inset,
                        next.d,
                        next.pose,
                        next.access,
                        next.finish,
                        0,
                        0,
                        next.tall,
                        0,
                        0,
                        bedSide,
                        side);
                    if (geometryConflict(slot, cut) == null) return reshape(slot, cut);
                }
                return new Change(next.bridged() ? "bridgeSpace" : next.stepped() ? "stairSpace" : "terraceSpace");
            }
            return decorate(slot, next);
        }

        Change bed(int slot, int side) {
            return bed(slot, side, false);
        }

        Change branch(int route) {
            Room r = room(0);
            if (id % 36 != 15 || r == null || r.gantry == 0 || route < 0 || route > 2) return new Change("craneSpace");
            return decorate(0, r.withBranch(route));
        }

        Change crane(int setting) {
            Room r = room(0);
            if (id % 36 != 15 || r == null
                || !r.pinned()
                || setting < 1
                || setting > 2
                || r.gantry != 0
                || !r.crane(setting)
                    .fits())
                return new Change("craneSpace");
            return decorate(0, r.crane(setting));
        }

        Change bed(int slot, int side, boolean raise) {
            Room r = room(slot);
            if (r == null || !CampusBed.terrace(id) || side < 0 || side > 2) return new Change("edge");
            if (r.pinned()) return new Change("pinned");
            Room next = r.withBed(side);
            if (side != 0 && raise && setback() != 0) next = next.fullHeight(true);
            if (!next.fits()) return new Change("bedSize");
            if (side == 0) return geometryConflict(slot, next) == null ? decorate(slot, next) : new Change("path");
            // Keep both centre rows clear, including the access strip out to the district street.
            Room glazed = next.decorate(r.finish | 16 | 32)
                .withAccess(r.z + r.d / 2);
            if (geometryConflict(slot, glazed) != null) return new Change("path");
            return decorate(slot, glazed);
        }

        Change benches(int slot, int mask, int entry) {
            Room current = room(slot);
            return fittings(slot, mask, entry, current == null ? 0 : current.rack);
        }

        Change fittings(int slot, int mask, int entry, int rack) {
            Room r = room(slot);
            if (r == null || !frontage()
                || !r.withBenches(mask)
                    .withRack(rack)
                    .fits())
                return new Change("edge");
            if (r.pinned()) return new Change("pinned");
            if (entry != 0 && (template != CampusStyle.HYBRID || entry < 1 || entry > 19)) return new Change("path");
            return decorate(
                slot,
                r.withBenches(mask)
                    .withRack(rack)
                    .withAccess(entry));
        }

        Change window(int slot, int section) {
            Room r = room(slot);
            if (!frontage() || r == null || section < 0 || section >= 4) return new Change("edge");
            if (r.pinned()) return new Change("pinned");
            return decorate(slot, r.windows(r.panes ^ (1 << section)));
        }

        private String conflict(Room next, Room ignore) {
            for (int i = 0; i < rooms.length; i++) {
                Room other = rooms[i];
                if (other == ignore) continue;
                if (other.overlaps(next)) return "overlap";
                if (other.terrace != 0 && other.landing(q)
                    .overlaps(next)) return "terraceSpace";
                Room lane = entrance(i).lane(q, curb());
                if (lane != null && lane.overlaps(next)) return "path";
            }
            return null;
        }

        private Bay replacing(int slot, Room value) {
            Room[] changed = Arrays.copyOf(rooms, Math.max(size(), slot + 1));
            changed[slot] = value;
            int mask = template == CampusStyle.HYBRID ? 0 : reshaped | 1 << slot;
            int[] labels = numbers;
            if (numbers != null && slot == size()) {
                labels = Arrays.copyOf(numbers, changed.length);
                labels[slot] = number(slot);
                if (!needsNumbers(labels)) labels = null;
            }
            return new Bay(id, alternate, template, mask, changed, labels);
        }

        private String geometryConflict(int slot, Room next) {
            Room old = room(slot);
            if (next.terrace != 0 && !landingFits(slot, next)) return "terraceSpace";
            String error = conflict(next, old);
            if (error != null || !next.pinned() && template == CampusStyle.HYBRID) return error;
            Room door = next.pinned() ? next
                : next.bed != 0 ? next.withAccess(next.z + next.d / 2) : template.door(next, number(slot));
            Room lane = door.lane(q, curb());
            return lane == null || conflict(lane, old) != null ? "path" : null;
        }

        private Change reshape(int slot, Room next) {
            if (!next.fits()) return new Change("edge");
            String error = geometryConflict(slot, next);
            return error == null ? new Change(replacing(slot, next), slot) : new Change(error);
        }

        private Change decorate(int slot, Room value) {
            Room[] changed = rooms.clone();
            changed[slot] = value;
            return new Change(new Bay(id, alternate, template, reshaped, changed, numbers), slot);
        }

        Part part(CampusFloors levels, int slot, boolean path) {
            Room r = rooms[slot];
            int main = levels.get(0).y, y = levels.get(level).y;
            int height = levels.get(level).height;
            Kind kind = y < main ? Kind.UTILITY : y > main || district == 2 ? Kind.LAB : hall() ? Kind.HALL : Kind.SHOP;
            if (!r.tall) height = Math.max(1, height - setback());
            int n = number(slot);
            int number = n < 2 ? 1 + q * 2 + n : 9 + q * 2 + n - 2;
            if (path) {
                if (!r.pinned() && template != CampusStyle.HYBRID) {
                    r = entrance(slot).lane(q, curb());
                    if (r == null) return null;
                    return new Part(Kind.WALK, district, level, number, left + r.x, north + r.z, r.w, r.d, y, 1);
                }
                r = r.lane(q, curb());
                if (r == null) return null;
                kind = Kind.ACCESS;
                height = 1;
            }
            Part part = new Part(kind, district, level, number, left + r.x, north + r.z, r.w, r.d, y, height);
            part.bay = this;
            part.slot = slot;
            return part;
        }

        private Change doorChange(int slot, Room door, Predicate<Bay> clear) {
            Room lane = door.lane(q, curb());
            if (lane == null || conflict(lane, rooms[slot]) != null) return new Change("path");
            Change next = decorate(slot, door);
            return clear.test(next.bay) ? next : new Change("guard");
        }

        // At most 17 x 17 origins in one parcel. Preserve the old nearest-first order, including Z/X ties.
        List<Bay> copies(int slot, int turns, CopyDoor door, Predicate<Bay> clear) {
            return copies(room(slot), turns, door, clear);
        }

        List<Bay> copies(Room old, int turns, CopyDoor door, Predicate<Bay> clear) {
            return placements(size(), old, turns, door, clear);
        }

        // A replacement searches the vacated slot in place, preserving every other door and number.
        List<Bay> placements(int slot, Room old, int turns, CopyDoor door, Predicate<Bay> clear) {
            List<Bay> result = new ArrayList<>();
            if (slot < 0 || slot > size()
                || slot >= CAPACITY
                || slot < size() && rooms[slot].pinned()
                || old == null
                || old.gantry != 0
                || (old.panes != 0 || old.benches != 0 || old.rack != 0) && !frontage()) return result;
            Room shape = old;
            for (int i = 0; i < (turns & 3); i++) shape = shape.transform(Action.TURN);
            if (old.bed != 0 && (!CampusBed.terrace(id) || door == CopyDoor.Z)) return result;
            int w = shape.w, d = shape.d;
            for (int z = 0; z + d <= 20; z++) for (int x = 0; x + w <= 20; x++) {
                int access = door == CopyDoor.X ? z + d / 2 : door == CopyDoor.Z ? 20 + x + w / 2 : 0;
                Room candidate = new Room(
                    x,
                    z,
                    w,
                    d,
                    shape.pose,
                    access,
                    old.finish,
                    old.panes,
                    old.trim,
                    old.tall && setback() != 0,
                    old.benches,
                    old.rack,
                    old.bed,
                    old.terrace);
                if (!candidate.fits()) continue;
                if (geometryConflict(slot, candidate) != null) continue;
                Bay bay = replacing(slot, candidate);
                if (clear.test(bay)) result.add(bay);
            }
            Room anchor = slot < size() ? rooms[slot] : old;
            result.sort(Comparator.comparingInt(b -> {
                Room r = b.room(slot);
                return Math.abs(r.x - anchor.x) + Math.abs(r.z - anchor.z);
            }));
            return result;
        }

        Bay refit(int slot, Room pattern) {
            Room old = room(slot);
            if (old == null || old.pinned() || pattern.panes != 0 && !frontage()) return null;
            return decorate(
                slot,
                old.decorate(pattern.finish)
                    .windows(pattern.panes)
                    .withTrim(pattern.trim)).bay;
        }

        Change edit(int slot, Action action) {
            return edit(slot, action, bay -> true);
        }

        Change edit(int slot, Action action, Predicate<Bay> clear) {
            Room old = room(slot);
            if (old == null) return new Change("edge");
            if (action == Action.RESET) return pinned() ? new Change("pinned") : new Change(null, 0);
            if (old.gantry != 0 && action != Action.PIN) return new Change("pinned");
            if (action == Action.DOOR_MINUS || action == Action.DOOR_PLUS) {
                int edge = old.access + (action == Action.DOOR_PLUS ? 1 : -1);
                Room shifted = old.withAccess(edge);
                if (!old.pinned() || shifted.alongX() != old.alongX() || shifted.lane(q, curb()) == null)
                    return new Change("doorEdge");
                return doorChange(slot, shifted, clear);
            }
            if (action == Action.PIN || action == Action.REROUTE) {
                boolean reroute = action == Action.REROUTE;
                if (reroute && !old.pinned()) return new Change("path");
                if (!reroute && old.pinned()) {
                    if (old.bed == 0 && template != CampusStyle.HYBRID
                        && conflict(
                            template.door(old, number(slot))
                                .lane(q, curb()),
                            old) != null)
                        return new Change("path");
                    return decorate(slot, old.withAccess(0));
                }
                if (!reroute && template != CampusStyle.HYBRID) {
                    // Keep the doorway the player inspected. Street and gallery tools may require another face.
                    Change original = doorChange(slot, entrance(slot), clear);
                    if (original.bay != null) return original;
                }
                Room best = null;
                int distance = Integer.MAX_VALUE;
                for (int edge = 1; edge <= 39; edge++) {
                    Room candidate = old.withAccess(edge);
                    if (old.bed != 0 && !CampusBed.central(candidate)) continue;
                    if (reroute && candidate.alongX() == old.alongX()) continue;
                    Room lane = candidate.lane(q, curb());
                    if (lane == null || conflict(lane, old) != null) continue;
                    // Shortest clear route, then the most central door on that wall.
                    int cost = (lane.w + lane.d) * 32 + (int) Math.round(Math.abs(candidate.opening()) * 20);
                    if (cost < distance && clear.test(decorate(slot, candidate).bay)) {
                        distance = cost;
                        best = candidate;
                    }
                }
                return best == null ? new Change("path") : decorate(slot, best);
            }
            if (action == Action.COPY) {
                if (size() == CAPACITY) return new Change("full");
                List<Bay> options = copies(slot, 0, CopyDoor.DEFAULT, clear);
                return options.isEmpty() ? new Change("space") : new Change(options.get(0), size());
            }
            if (old.pinned()) return new Change("pinned");
            if (action == Action.REMOVE) {
                if (number(slot) < originals() || size() == 1) return new Change("original");
                return new Change(without(slot), 0);
            }
            int style = old.finish;
            switch (action) {
                case INTERIOR:
                    int next = (old.interior() + 1) & 3;
                    if (next == standard().code) next = (next + 1) & 3;
                    style = (style & 63) | (next << 6);
                    break;
                case BRICK:
                case QUARTZ:
                case GRAPHITE:
                    int wall = action == Action.BRICK ? 1 : action == Action.QUARTZ ? 2 : 3;
                    return decorate(slot, old.decorate((style & ~3) | wall));
                case WALL:
                    style = (style & ~3) | ((old.wall() + 1) & 3);
                    break;
                case LIGHT:
                    style = (style & ~12) | (((old.light() + 1) & 3) << 2);
                    break;
                case GLASS:
                    style ^= 16;
                    break;
                case PLANTS:
                    style ^= 32;
                    break;
                default:
                    break;
            }
            if (style != old.finish) return decorate(slot, old.decorate(style));
            Room moved = old.transform(action)
                .decorate(old.finish)
                .windows(old.panes)
                .withTrim(old.trim)
                .withBenches(old.benches)
                .withRack(old.rack)
                .withBed(old.bed)
                .withTerrace(old.terrace)
                .fullHeight(old.tall);
            return reshape(slot, moved);
        }
    }

    static final class Change {

        final String error;
        final Bay bay;
        final int slot;

        Change(String error) {
            this.error = error;
            bay = null;
            slot = -1;
        }

        Change(Bay bay, int slot) {
            this.bay = bay;
            this.slot = slot;
            error = null;
        }
    }

    // A materialized area retains its original subdivision when the rest of the wing changes.
    static Bay layout(CampusFloors levels, int id) {
        Bay saved = levels.rooms.find(id);
        return saved != null ? saved : generated(levels, id);
    }

    static Bay generated(CampusFloors levels, int id) {
        Bay generated = generate(levels, id);
        int palette = levels.palette(generated.district);
        if (palette == 0 || levels.get(generated.level).y < levels.get(0).y) return generated;
        Room[] result = new Room[generated.size()];
        for (int i = 0; i < result.length; i++) {
            Room room = generated.room(i);
            result[i] = room.decorate((room.finish & 48) | palette | (palette << 2));
        }
        return new Bay(id, generated.alternate, generated.template, result);
    }

    private static Bay generate(CampusFloors levels, int id) {
        int level = id / 36, district = id / 4 % 9, q = id % 4;
        boolean alternate = (levels.wings & CampusFloors.bit(district)) != 0;
        CampusStyle style = levels.style(district);
        if (style != CampusStyle.HYBRID && levels.get(level).y >= levels.get(0).y)
            return style.generate(id, levels, alternate);
        int inset = levels.get(level).y > levels.get(0).y ? (district == 5 ? 4 : 2) : 0;
        int x = ((q & 1) == 0 ? 1 : 0) + inset, z = (q < 2 ? 1 : 0) + inset, span = 18 - 2 * inset;
        if ((q + district) % 3 == (alternate ? 1 : 0)) return new Bay(id, alternate, new Room(x, z, span, span, 0, 0));
        int half = span / 2 - 1;
        boolean parallel = ((q + district) % 2 == 0) ^ alternate;
        int w = parallel ? half : span, d = parallel ? span : half;
        return new Bay(
            id,
            alternate,
            new Room(x, z, w, d, 0, 0),
            new Room(x + (parallel ? half + 2 : 0), z + (parallel ? 0 : half + 2), w, d, 0, 0));
    }

    private final Bay[] bays;

    private CampusRooms(Bay[] bays) {
        this.bays = bays;
    }

    boolean empty() {
        return bays.length == 0;
    }

    int size() {
        return bays.length;
    }

    Bay at(int i) {
        return bays[i];
    }

    Bay find(int id) {
        for (Bay bay : bays) if (bay.id == id) return bay;
        return null;
    }

    CampusRooms replace(int id, Bay value) {
        int i = 0;
        while (i < bays.length && bays[i].id < id) i++;
        boolean present = i < bays.length && bays[i].id == id;
        if (!present && value == null) return this;
        int n = size() + (value == null ? -1 : present ? 0 : 1);
        if (n > LIMIT) return null;
        Bay[] next = Arrays.copyOf(bays, n);
        int start = i + (present ? 1 : 0);
        System.arraycopy(bays, start, next, i + (value == null ? 0 : 1), size() - start);
        if (value != null) next[i] = value;
        return new CampusRooms(next);
    }

    boolean valid(CampusFloors floors) {
        for (Bay bay : bays) if (!bay.valid(floors)) return false;
        return true;
    }

    boolean pinned(int level) {
        for (Bay bay : bays) if (bay.level == level && bay.pinned()) return true;
        return false;
    }

    void write(PacketBuffer out) {
        out.writeByte(size());
        for (Bay bay : bays) {
            // Widths fit in five bits. Old readers reject tagged IDs instead of losing custom trim.
            // Older readers reject a mixed parcel instead of silently dropping pins or automatic doors.
            int shape = bay.reshaped == 0 ? 0 : SHAPE_TAG | bay.reshaped << SHAPE_SHIFT;
            out.writeShort(bay.id | shape | (bay.hasTrim() ? TRIM_TAG : 0) | (bay.taggedPins() ? TEMPLATE_PIN_TAG : 0));
            // An explicit flag keeps old encodings identical and rejects stray high pose bits.
            out.writeByte(
                bay.size() | (bay.treatment() << 3) | (bay.alternate ? 128 : 0) | (bay.customized() ? 64 : 0));
            // Both local coordinates fit five bits. Only displaced labels use the paired tags.
            // Old readers see an impossible position. Ordinary bays keep the exact legacy bytes.
            for (int i = 0; i < bay.size(); i++) {
                Room r = bay.rooms[i];
                out.writeByte(bay.numbers == null ? r.x : 0x80 | bay.number(i) << 5 | r.x);
                out.writeByte(bay.numbers == null ? r.z : 0x80 | bay.number(i) << 5 | r.z);
                out.writeByte(r.w | (r.trim << 5));
                // Preserve the legacy 000/111 depth tags. Rack codes 001/010 (+100 for tall)
                // use 40..59 to distinguish a tagged X entrance from every legacy entrance (0..39).
                // In east bays tag 1/5 means bridge, 2/6 means two stairs. The pose must agree.
                int tag = r.tall ? 7 : 0;
                if (r.bed != 0) tag = r.tall ? 4 : 3;
                if (r.bridged()) tag = (r.tall ? 4 : 0) | (r.through() ? 2 : 1);
                if (r.rack != 0) tag = r.rack | (r.tall ? 4 : 0);
                if (r.gantry != 0) tag = r.craneTag();
                out.writeByte(r.d | tag << 5);
                // Use the reserved bed code 3 on a through walk, cascade code 3 on a short bridge.
                // Both use the X door offset for direction. All other rooms keep their original bytes.
                int detail = r.bed == 0 ? r.panes : r.bed | r.cascade() << 2;
                if (r.bridged()) detail = r.through() ? 3 | r.bed << 2 : r.bed | 3 << 2;
                if (r.gantry != 0) detail = 8 + tag;
                int offset = r.bridged() ? 20 * r.cascade() : r.rack != 0 || r.stepped() ? 40 : 0;
                out.writeByte(r.pose | detail << 3 | (r.benches == 0 ? 0 : 128));
                out.writeByte((r.access + offset) | (r.benches << 6));
                out.writeByte(r.finish);
            }
        }
    }

    static CampusRooms read(PacketBuffer in) {
        if (!in.isReadable()) return null;
        int n = in.readUnsignedByte(), last = -1;
        if (n < 1 || n > LIMIT) return null;
        Bay[] bays = new Bay[n];
        for (int i = 0; i < n; i++) {
            if (in.readableBytes() < 3) return null;
            int id = in.readUnsignedShort(), flags = in.readUnsignedByte(), count = flags & 7;
            boolean trimmed = (id & TRIM_TAG) != 0;
            boolean pins = (id & TEMPLATE_PIN_TAG) != 0;
            int shape = (id & SHAPE_BITS) >>> SHAPE_SHIFT;
            if (((id & SHAPE_TAG) != 0) != (shape != 0)) return null;
            id &= ~(TRIM_TAG | TEMPLATE_PIN_TAG | SHAPE_TAG | SHAPE_BITS);
            int treatment = (flags >>> 3) & 7;
            CampusStyle template = treatment == 0 ? CampusStyle.HYBRID : CampusStyle.at(treatment - 1, 1);
            if (template == null) return null;
            boolean windows = (flags & 64) != 0;
            if (id <= last || id >= 36 * CampusFloors.LIMIT
                || count < 1
                || count > CAPACITY
                || in.readableBytes() < 7 * count) return null;
            Room[] rooms = new Room[count];
            int[] numbers = null;
            int used = 0;
            for (int j = 0; j < count; j++) {
                int x = in.readUnsignedByte(), z = in.readUnsignedByte(), width = in.readUnsignedByte(),
                    depth = in.readUnsignedByte();
                if (j == 0 && (x & 0x80) != 0) numbers = new int[count];
                if (numbers != null) {
                    int label = x >> 5 & 3;
                    if ((x & 0x80) == 0 || (z & 0xe0) != (x & 0xe0) || (used & 1 << label) != 0) return null;
                    numbers[j] = label;
                    used |= 1 << label;
                    x &= 31;
                    z &= 31;
                } else if (x >= 32 || z >= 32) return null;
                int pose = in.readUnsignedByte(), access = in.readUnsignedByte();
                int benches = access >>> 6;
                access &= 63;
                if (((pose & 128) != 0) != (benches != 0) || benches != 0 && id != 30 && id != 31) return null;
                pose &= 127;
                int tag = depth >>> 5;
                int gantry = 0, branch = 0;
                // In the foundry both the depth and otherwise illegal pose must name the same bridge.
                // 1/2 retain the original bytes. 3/4 and 5/6 require the matching cable detail.
                if (id % 36 == 15 && j == 0 && tag >= 1 && tag <= 6) {
                    if (windows || pose >>> 3 != 8 + tag || access == 0 || access >= 40) return null;
                    gantry = 1 + ((tag - 1) & 1);
                    branch = (tag - 1) / 2;
                    tag = 0;
                    pose &= 7;
                }
                int bed = 0, terrace = 0;
                boolean through = (tag == 2 || tag == 6) && CampusBed.terrace(id);
                boolean bridge = through || (tag == 1 || tag == 5) && CampusBed.terrace(id);
                if (bridge || tag == 3 || tag == 4) {
                    bed = (pose >>> 3) & 3;
                    terrace = pose >>> 5;
                    if (through) {
                        if (bed != 3) return null;
                        bed = terrace;
                        terrace = 3;
                    }
                    if (!CampusBed.terrace(id) || windows || bed < 1 || bed > 2) return null;
                    if ((terrace == 3) != bridge) return null;
                    if (bridge) {
                        if (access < 20 || access >= 60) return null;
                        terrace = (through ? 6 : 4) + access / 20;
                        access %= 20;
                    } else if (access >= 40) {
                        if (terrace == 0 || access > 59) return null;
                        terrace += 2;
                        access -= 40;
                    }
                    pose &= 7;
                }
                if (pose >= (windows ? 128 : 8) || !trimmed && width >= 32) return null;
                boolean tall = (tag & 4) != 0;
                int rack = 0;
                if (bed == 0 && tag != 0 && tag != 7) {
                    rack = tag & 3;
                    if ((id != 30 && id != 31) || rack == 0
                        || rack == 3
                        || access < 40
                        || access > 59
                        || !CampusRack.fits(width & 31, depth & 31)) return null;
                    access -= 40;
                } else if (access >= 40) return null;
                depth &= 31;
                rooms[j] = new Room(
                    x,
                    z,
                    width & 31,
                    depth,
                    pose & 7,
                    access,
                    in.readUnsignedByte(),
                    pose >>> 3,
                    width >>> 5,
                    tall,
                    benches,
                    rack,
                    bed,
                    terrace,
                    gantry,
                    branch);
            }
            bays[i] = new Bay(id, (flags & 128) != 0, template, shape, rooms, numbers);
            if (pins != bays[i].taggedPins() || trimmed != bays[i].hasTrim() || treatment != bays[i].treatment())
                return null;
            if (windows != bays[i].customized() || windows && !bays[i].frontage()) return null;
            last = id;
        }
        return new CampusRooms(bays);
    }
}
