package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

/**
 * From a stair or a street door, join a hatch and then a surveyed machine.
 * Search just the two relevant districts, on demand. No world access or persisted routing decisions.
 */
final class CampusService {

    static final int MIN = 48, SIZE = 48, MAX_STEPS = 192;
    private static final int SPAN = SIZE - 1, LIMIT = SPAN * SPAN;
    private static final int[] DX = { 0, 1, 0, -1 }, DZ = { -1, 0, 1, 0 };

    static final class Machine {

        final int x, z, code;

        Machine(int x, int z, int code) {
            this.x = x;
            this.z = z;
            this.code = code;
        }
    }

    final CampusLayout layout;
    final int level, floor;
    final List<Machine> machines = new ArrayList<>();
    final List<Machine> ports = new ArrayList<>();
    private List<CampusSupply> supplies;

    List<CampusSupply> supplies() {
        if (supplies == null) supplies = CampusSupply.find(this);
        return supplies;
    }

    private final List<Part> obstacles = new ArrayList<>();
    final CampusApproach approach;
    private final Step[] cache;
    private final int[] queue, parent;
    int selected;
    boolean outlet;
    Route route;
    private Route west, east;
    private Pos excluded;

    CampusService(CampusLayout layout, int level, Entry start) {
        this(layout, level, start, null);
    }

    CampusService(CampusLayout layout, Part room) {
        this(layout, 0, Entry.E6, new CampusApproach(layout, room));
    }

    private CampusService(CampusLayout layout, int level, Entry start, CampusApproach approach) {
        this.layout = layout;
        this.level = level;
        this.approach = approach;
        int count = approach == null ? LIMIT : SPAN * (2 * SIZE - 1);
        cache = new Step[count];
        parent = new int[count];
        queue = new int[count];
        floor = layout.floors.get(0).y;
        for (Part p : layout.parts) {
            if (p.district == 4 && p.level == 0 && (p.room() || p.kind == Kind.RISER)) obstacles.add(p);
        }
        Survey page = layout.page;
        int dy = floor + 1 - page.origin.y;
        if (page.origin.dimension == layout.plan.dimension && dy >= 0 && dy < page.height) {
            for (int dz = 0; dz < page.depth; dz++) for (int dx = 0; dx < page.width; dx++) {
                int code = page.code(dx, dy, dz);
                int x = page.origin.x + dx - layout.plan.west, z = page.origin.z + dz - layout.plan.north;
                if (CampusLayout.district(x, z) != 4) continue;
                if (MachineFaces.present(code)) machines.add(new Machine(x, z, code));
                if (CampusFeed.portType(code) != null) ports.add(new Machine(x, z, code));
            }
        }
        if (start != null) choose(start);
    }

    static CampusService street(CampusLayout layout, Part room) {
        return new CampusService(layout, 0, null, new CampusApproach(layout, room));
    }

    boolean climbing() {
        return approach != null && level > 0;
    }

    CampusService climb(int upper, Entry entry) {
        if (approach == null || !CampusAscent.supported(layout, upper)) return null;
        CampusService stairs = new CampusService(layout, upper, null, approach);
        stairs.route = stairs.new Route(entry == Entry.F6);
        return stairs;
    }

    // Reproduce just the requested alternative from the operator's saved room and current page.
    boolean passage(Entry hatch, int machine, boolean output, Pos obstacle) {
        if (machines.isEmpty() ? machine != -1 || output : machine < 0 || machine >= machines.size()) return false;
        selected = Math.max(machine, 0);
        outlet = output;
        excluded = obstacle;
        if (hatch != null) route = new Route(hatch == Entry.F6);
        return true;
    }

    Machine target() {
        return machines.isEmpty() ? null : machines.get(selected);
    }

    Pos position(Machine machine) {
        CampusPlan plan = layout.plan;
        return new Pos(plan.dimension, plan.west + machine.x, floor + 1, plan.north + machine.z);
    }

    ForgeDirection face() {
        if (target() == null) return ForgeDirection.UNKNOWN;
        return outlet ? MachineFaces.output(target().code) : MachineFaces.main(target().code);
    }

    void choose(Entry start) {
        if (approach == null) {
            route = new Route(start == Entry.F6);
            if (start == Entry.E6) {
                Route other = new Route(true);
                if (other.rank() < route.rank()) route = other;
            }
            return;
        }
        // Both previews use one immutable survey and one shared clearance cache.
        // Changing the machine or face invalidates the pair. Switching paths retains each cursor.
        if (west == null) {
            west = new Route(false);
            east = new Route(true);
        }
        route = start == Entry.E6 ? (east.rank() < west.rank() ? east : west) : option(start);
    }

    Route option(Entry entry) {
        return entry == Entry.F6 ? east : west;
    }

    // Keep the original route and cursor. Never mutate its clearance cache or the other alternative.
    boolean detour(Entry entry) {
        Route original = option(entry);
        Route next = original.direct;
        if (next == null) {
            if (!original.canDetour()) return false;
            int index = target() == null ? -1 : selected;
            Pos point = original.inspection.point;
            CampusService alternate = street(layout, approach.room);
            boolean found = alternate.passage(entry, index, outlet, point);
            if (!found || !CampusPassage.anchored(alternate, alternate.route)) {
                original.noDetour = true;
                return false;
            }
            next = alternate.route;
            next.direct = original;
        }
        if (entry == Entry.D6) west = next;
        else east = next;
        if (route == original) route = next;
        return true;
    }

    private void refresh() {
        west = east = null;
        choose(route.entry);
    }

    void next(int delta) {
        if (machines.isEmpty()) return;
        selected = Math.floorMod(selected + delta, machines.size());
        refresh();
    }

    void switchFace() {
        if (target() == null) return;
        outlet = !outlet;
        refresh();
    }

    // The approach ends two blocks out. The last cell belongs to the existing machine's
    // service margin. Inspect this air space separately, never lay a floor through the margin.
    private boolean inside(int x, int z) {
        return x >= MIN && z >= MIN && x < MIN + SIZE && z < MIN + SIZE;
    }

    private boolean excluded(Part p) {
        return excluded != null && p.meets(excluded.x - layout.plan.west, excluded.z - layout.plan.north, 1, 1);
    }

    private boolean occupied(Part p) {
        if (excluded(p) || climbing() && CampusAscent.core(p)) return true;
        if (approach != null && approach.occupied(p, false)) return true;
        if (p.meets(60, 60, 24, 24)) return true;
        for (int x = 51; x <= 87; x += 36) for (int z = 51; z <= 87; z += 36) if (p.meets(x, z, 6, 6)) return true;
        for (Part other : obstacles) if (p.meets(other.x, other.z, other.width, other.depth)) return true;
        return false;
    }

    private Step at(int id) {
        if (cache[id] == null) {
            int x = MIN + id % SPAN, z = MIN + id / SPAN;
            Part p = new Part(Kind.WALK, CampusLayout.district(x, z), 0, 0, x, z, 2, 2, floor, 1);
            cache[id] = new Step(layout, p, false, occupied(p));
        }
        return cache[id];
    }

    static Part hatch(boolean east, int floor) {
        return new Part(Kind.WALK, 4, 0, 0, east ? 85 : 57, 85, 2, 2, floor, 1);
    }

    final class Route {

        final Entry entry;
        final List<Step> path = new ArrayList<>();
        final Part hatch;
        int index, missing, cover = -1;
        int bottom = -1, top = -1;
        boolean returning, inspectDown;

        boolean arrived() {
            return climbing() && cover >= 0 && issue == null;
        }

        Entry exit() {
            return arrived() && path.get(path.size() - 1).part.z == 83 ? entry : Entry.E6;
        }

        CampusWalk gallery() {
            Entry door = exit();
            return new CampusWalk(layout, level, door == Entry.F6, false, door, door != Entry.E6);
        }

        int landing(int delta) {
            if (delta != 1 && delta != -1) return -1;
            for (int i = index + delta; i >= 0 && i < path.size(); i += delta) {
                if (i == 0 || path.get(i).landing) return i;
            }
            return -1;
        }

        boolean reached, faceMissing, faceBlocked;
        Part stop;
        String issue;
        volatile CampusPassage.Result inspection;
        int inspectionId;
        Route direct;
        boolean noDetour;

        boolean canDetour() {
            return direct == null && inspection != null && inspection.state == CampusPassage.State.BLOCKED;
        }

        Route(boolean east) {
            entry = east ? Entry.F6 : Entry.D6;
            hatch = hatch(east, floor);
            int start = id(hatch.x, hatch.z);
            if (approach != null) {
                if (!leaveRoom()) return;
            } else {
                CampusStair stair = new CampusStair(layout, east);
                if (stair.upper != level || stair.top < 0) {
                    issue = "serviceLevel";
                    return;
                }
                if (layout.floors.get(level).height < 3 || layout.floors.get(0).height < 3) {
                    issue = "noClearance";
                    return;
                }
                for (int i = stair.top; i >= stair.bottom; i--) if (!append(stair.path.get(i))) return;
                if (!append(at(id(east ? 86 : 56, 85)))) return;
                if (!append(at(start))) return;
            }
            cover = path.size() - 1;
            if (climbing()) {
                for (Step step : CampusAscent.steps(layout, level, east)) {
                    if (path.size() >= MAX_STEPS) {
                        issue = "noAisle";
                        return;
                    }
                    if (!append(step)) return;
                    if (step.landing && bottom < 0) bottom = path.size() - 1;
                    if (step.landing && step.part.y == layout.floors.get(level).y && top < 0) top = path.size() - 1;
                }
                return;
            }
            Machine m = target();
            if (m == null) {
                issue = "scanShop";
                return;
            }
            ForgeDirection d = face();
            if (d.offsetY != 0) {
                issue = "verticalFace";
                return;
            }
            int x = m.x + d.offsetX, z = m.z + d.offsetZ;
            int tx = x + d.offsetX, tz = z + d.offsetZ;
            Part front = new Part(Kind.ACCESS, 4, 0, 0, x, z, 1, 1, floor + 1, 2);
            if (!inside(tx, tz)) {
                issue = "beyondShop";
                return;
            }
            // Off-page airspace stays tentative. Closed or unsupported samples are hard stops.
            Survey s = layout.page;
            int sx = layout.plan.west + x - s.origin.x, sz = layout.plan.north + z - s.origin.z;
            faceBlocked = layout.reserved(front) || occupied(front);
            for (int y = floor + 1; y <= floor + 2; y++) {
                int sy = y - s.origin.y;
                if (sx < 0 || sx >= s.width || sz < 0 || sz >= s.depth || sy < 0 || sy >= s.height) faceMissing = true;
                else if (s.at(sx, sy, sz) != Cell.AIR) faceBlocked = true;
            }
            if (faceBlocked) {
                stop = front;
                issue = "faceBlocked";
                return;
            }
            if (!connect(start, tx, tz, false)) {
                stop = new Part(Kind.ACCESS, 4, 0, 0, tx, tz, 1, 1, floor + 1, 2);
                issue = "noAisle";
                return;
            }
            reached = true;
        }

        private boolean leaveRoom() {
            if (!approach.pinned()) {
                issue = "pinFirst";
                return false;
            }
            if (approach.room.low || approach.room.height < 3) {
                issue = "noClearance";
                return false;
            }
            for (int i = 0; i <= 2; i++) {
                Part door = approach.threshold(i);
                if (!append(new Step(layout, door, false, excluded(door) || approach.occupied(door, true)))) {
                    issue = "blockedDoor";
                    return false;
                }
            }
            Part exit = approach.threshold(2);
            int goal = climbing() ? CampusAscent.foot(entry == Entry.F6) : hatch.x;
            if (connect(id(exit.x, exit.z), goal, hatch.z, true)) return true;
            issue = "blockedHatch";
            if (at(id(goal, hatch.z)).blocked) stop = climbing() ? at(id(goal, hatch.z)).part : hatch;
            return false;
        }

        boolean headroom(int step, Pos point) {
            CampusPlan plan = layout.plan;
            if (step < 0 || step >= path.size()) return false;
            int y = path.get(step).part.y;
            if (point.dimension != plan.dimension || point.y < y + 1 || point.y > y + 2) return false;
            int x = point.x - plan.west, z = point.z - plan.north;
            if (path.get(step).part.meets(x, z, 1, 1)) return true;
            if (!reached || step != path.size() - 1) return false;
            return x == target().x + face().offsetX && z == target().z + face().offsetZ;
        }

        int firstFloorStep() {
            return approach != null ? 0 : cover - 2;
        }

        int sector(int i) {
            Part step = path.get(i).part;
            return layout.plan.sector(layout.plan.west + step.x, layout.plan.north + step.z);
        }

        // Each overview pixel is one block. Allow a narrow picking margin at this scale.
        int nearest(double x, double z) {
            double best = 6.25;
            int hit = -1;
            for (int i = 0; i < path.size(); i++) {
                Part p = path.get(i).part;
                double dx = x - p.x - 1, dz = z - p.z - 1;
                double distance = dx * dx + dz * dz;
                if (distance < best || distance == best && hit >= 0 && Math.abs(i - index) < Math.abs(hit - index)) {
                    hit = i;
                    best = distance;
                }
            }
            return hit;
        }

        int nextSector() {
            if (path.isEmpty()) return -1;
            int current = sector(index);
            for (int i = index + 1; i < path.size(); i++) if (sector(i) != current) return i;
            return -1;
        }

        int firstGap() {
            if (missing > 0) for (int i = 0; i < path.size(); i++) if (path.get(i).unknown) return i;
            return -1;
        }

        // Report the exact unsampled headroom cell, including a missing upper course.
        Pos gap() {
            if (current() == null || !path.get(index).unknown) return null;
            Survey s = layout.page;
            Part p = current();
            for (int y = p.y + 1; y <= p.y + 2; y++)
                for (int z = p.z; z < p.z + p.depth; z++) for (int x = p.x; x < p.x + p.width; x++) {
                    int wx = layout.plan.west + x, wz = layout.plan.north + z;
                    if (wx < s.origin.x || wx >= s.origin.x + s.width
                        || wz < s.origin.z
                        || wz >= s.origin.z + s.depth
                        || y < s.origin.y
                        || y >= s.origin.y + s.height) return new Pos(layout.plan.dimension, wx, y, wz);
                }
            return null;
        }

        private int id(int x, int z) {
            return (z - MIN) * SPAN + x - MIN;
        }

        private boolean append(Step step) {
            if (step.blocked) {
                stop = step.part;
                issue = "stairBlocked";
                return false;
            }
            if (step.unknown) missing++;
            path.add(step);
            return true;
        }

        private boolean connect(int start, int tx, int tz, boolean toHatch) {
            return search(start, tx, tz, toHatch, false) || search(start, tx, tz, toHatch, true);
        }

        // At most 47 × 59 door candidates or 47² workshop candidates. Prefer observed headroom.
        private boolean search(int start, int tx, int tz, boolean toHatch, boolean preview) {
            if (!preview && at(start).unknown) return false;
            Arrays.fill(parent, -1);
            parent[start] = start;
            queue[0] = start;
            int count = 1;
            for (int head = 0; head < count; head++) {
                int id = queue[head];
                Part p = at(id).part;
                if (toHatch ? p.x == tx && p.z == tz : p.meets(tx, tz, 1, 1)) {
                    int first = path.size();
                    for (int i = id; i != start; i = parent[i]) {
                        if (approach != null && path.size() == MAX_STEPS) {
                            path.subList(first, path.size())
                                .clear();
                            missing = 0;
                            for (Step step : path) if (step.unknown) missing++;
                            return false;
                        }
                        append(at(i));
                    }
                    Collections.reverse(path.subList(first, path.size()));
                    return true;
                }
                for (int n = 0; n < 4; n++) {
                    int x = p.x + DX[n], z = p.z + DZ[n];
                    if (x < MIN || x >= MIN + SPAN) continue;
                    if (toHatch ? z < CampusAvenue.NORTH || z >= CampusAvenue.SOUTH : z < MIN || z >= MIN + SPAN)
                        continue;
                    int next = id(x, z);
                    if (parent[next] >= 0) continue;
                    parent[next] = id;
                    Step step = at(next);
                    if (!step.blocked && (preview || !step.unknown)) queue[count++] = next;
                }
            }
            return false;
        }

        int rank() {
            return (reached ? 0 : cover >= 0 ? 2 : 4) * 10000 + (tentative() ? 5000 : 0) + path.size();
        }

        boolean tentative() {
            return missing != 0 || faceMissing;
        }

        Part current() {
            return path.isEmpty() ? null : path.get(index).part;
        }

        boolean jump(int i) {
            if (i < 0 || i >= path.size() || i == index) return false;
            returning = i < index;
            index = i;
            return true;
        }
    }
}
