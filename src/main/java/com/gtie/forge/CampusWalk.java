package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.CampusStair.Step;

/** Two bounded routes around the atrium. Each sample is the NW corner of a two-wide turn or stride. */
final class CampusWalk {

    static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3;

    enum Entry {

        D6(55),
        E6(72),
        F6(87);

        final int x;

        Entry(int x) {
            this.x = x;
        }
    }

    final Entry entry;
    final boolean bridge;
    final CampusLayout layout;
    final int level, y, clearance;
    final Part foundry, garden;
    final Bay entrance, alternative;
    final boolean terrace;
    final Route direct, detour;
    Route route;
    int index, heading;

    final class Route {

        final List<Step> path = new ArrayList<>(160);
        final int junction, door;
        int obstruction = -1, missing;

        Route(boolean around) {
            boolean right = terrace != around;
            int x = right ? 85 : 57, exit = terrace ? 85 : 57;
            if (bridge) {
                // Continue at the exact last pad of the ascent. Only the opposite arc goes
                // back to the southern deck. Reach it around both service openings.
                boolean east = entry == Entry.F6;
                int start = east ? 85 : 57;
                add(start, 83, true);
                if (x != start) {
                    int a = CampusAscent.foot(east), b = CampusAscent.foot(!east);
                    line(a, 83);
                    line(a, 85);
                    line(b, 85);
                    line(b, 83);
                    line(x, 83);
                }
            } else {
                add(entry.x, 85, true);
                // Leave a side core on its own landing. The north arc can then bypass a closed E6.
                if (entry != Entry.E6) line(entry == Entry.F6 ? 85 : 57, 85);
                line(x, 85);
            }
            if (around) {
                line(x, 57);
                line(exit, 57);
            }
            line(exit, 71);
            junction = path.size() - 1;
            if (terrace) {
                line(132, 71);
                line(132, 76);
            } else if (entrance != null) {
                Room room = entrance.room(foundry.slot);
                if (room.alongX()) {
                    line(23, 71);
                    line(23, entrance.north + room.access - 1);
                    line(foundry.x, last().z);
                } else {
                    line(entrance.left + room.access - 21, 71);
                    line(last().x, foundry.z);
                }
            } else {
                line(36, 71);
                line(36, 74);
            }
            door = path.size() - 1;
            if (terrace && garden != null) line(132, 87);
            // A masked room has no traversable doorway, even if the last approach looks empty.
            if (obstruction < 0 && (terrace ? garden == null : entrance == null)) obstruction = path.size() - 1;
        }

        private Part last() {
            return path.get(path.size() - 1).part;
        }

        private void line(int x, int z) {
            int dx = Integer.compare(x, last().x), dz = Integer.compare(z, last().z);
            if (dx != 0 && dz != 0) throw new IllegalArgumentException("Diagonal gallery");
            while (last().x != x || last().z != z) {
                int nx = last().x + dx, nz = last().z + dz;
                add(nx, nz, nx == x && nz == z);
            }
        }

        private void add(int x, int z, boolean corner) {
            Step step = new Step(
                layout,
                new Part(Kind.WALK, CampusLayout.district(x, z), level, 0, x, z, 2, 2, y, 1),
                corner);
            if (obstruction < 0 && (clearance < 3 || step.blocked)) obstruction = path.size();
            if (step.unknown) missing++;
            path.add(step);
        }

        int end() {
            return obstruction < 0 ? path.size() - 1 : obstruction - 1;
        }
    }

    CampusWalk(CampusLayout layout, int level, boolean terrace) {
        this(layout, level, terrace, false);
    }

    CampusWalk(CampusLayout layout, int level, boolean terrace, boolean side) {
        this(layout, level, terrace, side, Entry.E6);
    }

    CampusWalk(CampusLayout layout, int level, boolean terrace, boolean side, Entry entry) {
        this(layout, level, terrace, side, entry, false);
    }

    CampusWalk(CampusLayout layout, int level, boolean terrace, boolean side, Entry entry, boolean bridge) {
        this.bridge = bridge && entry != Entry.E6;
        this.entry = entry;
        this.layout = layout;
        this.level = level;
        this.terrace = terrace;
        y = layout.floors.get(level).y;
        int gap = 256 - y;
        for (int slot : layout.order) {
            int above = layout.floors.get(slot).y - y;
            if (above > 0) gap = Math.min(above, gap);
        }
        clearance = Math.min(gap, layout.floors.get(level).height);
        Part shop = null, plants = null;
        for (Part p : layout.parts) {
            if (p.level != level) continue;
            if (p.bay != null && p.bay.id == 36 * level + 15 && p.slot == 0 && p.room()) shop = p;
            if (p.kind == Kind.GARDEN && p.district == 5 && p.z == 76) plants = p;
        }
        foundry = shop;
        garden = plants;
        if (foundry != null && !foundry.low && foundry.height >= 3) {
            if (foundry.roomData()
                .pinned()) {
                entrance = foundry.bay;
                alternative = null;
            } else {
                Bay preferred = door(side), other = door(!side);
                entrance = preferred != null ? preferred : other;
                alternative = preferred != null ? other : null;
            }
        } else {
            entrance = alternative = null;
        }
        direct = new Route(false);
        detour = new Route(true);
        select(direct.obstruction >= 0 && detour.obstruction < 0 ? detour : direct);
    }

    // A remembered crane has no permission to cross a blocked landing. Try the two other public stairs.
    static CampusWalk toCrane(CampusLayout layout, int level) {
        for (Entry entry : new Entry[] { Entry.E6, Entry.D6, Entry.F6 }) {
            CampusWalk path = new CampusWalk(layout, level, false, false, entry);
            if (path.entrance == null || path.foundry.roomData().gantry == 0) return null;
            if (path.route.obstruction >= 0) continue;
            path.go(path.route.end());
            return path;
        }
        return null;
    }

    private Bay door(boolean side) {
        Change change = foundry.bay.edit(foundry.slot, Action.PIN, bay -> {
            if (bay.room(foundry.slot)
                .alongX() != side) return false;
            Part lane = bay.part(layout.floors, foundry.slot, true);
            Part head = side ? new Part(Kind.ACCESS, 3, level, 0, 23, lane.z, foundry.x + 2 - 23, 2, y + 1, 2)
                : new Part(Kind.ACCESS, 3, level, 0, lane.x, 71, 2, foundry.z + 2 - 71, y + 1, 2);
            return !layout.protectedArea(head) && layout.review(head).solid == 0;
        });
        return change.bay;
    }

    boolean sideDoor() {
        return entrance != null && entrance.room(foundry.slot)
            .alongX();
    }

    CampusWalk switchDoor() {
        if (terrace || alternative == null) return this;
        CampusWalk next = new CampusWalk(layout, level, false, !sideDoor(), entry, bridge);
        next.select(route == direct ? next.direct : next.detour);
        // Only the final approach changes. Stay on the shared stem or compare the new threshold.
        next.go(arrived() ? next.route.end() : Math.min(index, route.junction));
        return next;
    }

    void select(Route next) {
        route = next;
        index = 0;
        heading = NORTH;
    }

    // Visit the greenhouse entrance before the cascade. Return to the door from inside.
    int nextStop() {
        if (index < route.door || index == route.end()) return Math.min(route.door, route.end());
        return route.end();
    }

    boolean arrived() {
        return route.obstruction < 0 && index == route.end();
    }

    Part current() {
        return route.path.get(index).part;
    }

    boolean move(int direction, boolean corner) {
        if (direction != 1 && direction != -1) return false;
        int next = index + direction;
        while (corner && next > 0 && next < route.end() && !route.path.get(next).landing) next += direction;
        if (next < 0 || next > route.end()) return false;
        go(next);
        return true;
    }

    void go(int position) {
        index = Math.max(0, Math.min(position, route.end()));
        if (index == 0) {
            heading = NORTH;
            return;
        }
        Part a = current();
        boolean forward = index + 1 < route.path.size();
        Part b = route.path.get(index + (forward ? 1 : -1)).part;
        int dx = forward ? b.x - a.x : a.x - b.x, dz = forward ? b.z - a.z : a.z - b.z;
        heading = dx > 0 ? EAST : dx < 0 ? WEST : dz > 0 ? SOUTH : NORTH;
    }

    boolean canPin() {
        return arrived() && !terrace
            && entrance != null
            && !foundry.roomData()
                .pinned();
    }
}
