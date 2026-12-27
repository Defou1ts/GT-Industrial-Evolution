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
 * Walk down one core, then look for a two-wide approach to a surveyed machine.
 * Only the central workshop floor is searched. No world access or persisted routing decisions.
 */
final class CampusService {

    static final int MIN = 48, SIZE = 48;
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
    private final List<Part> obstacles = new ArrayList<>();
    private final Step[] cache = new Step[LIMIT];
    private final int[] queue = new int[LIMIT], parent = new int[LIMIT];
    int selected;
    boolean outlet;
    Route route;

    CampusService(CampusLayout layout, int level, Entry start) {
        this.layout = layout;
        this.level = level;
        floor = layout.floors.get(0).y;
        for (Part p : layout.parts) {
            if (p.district == 4 && p.level == 0 && (p.room() || p.kind == Kind.RISER)) obstacles.add(p);
        }
        Survey page = layout.page;
        int dy = floor + 1 - page.origin.y;
        if (page.origin.dimension == layout.plan.dimension && dy >= 0 && dy < page.height) {
            for (int dz = 0; dz < page.depth; dz++) for (int dx = 0; dx < page.width; dx++) {
                int code = page.code(dx, dy, dz);
                if (!MachineFaces.present(code)) continue;
                int x = page.origin.x + dx - layout.plan.west, z = page.origin.z + dz - layout.plan.north;
                if (CampusLayout.district(x, z) == 4) machines.add(new Machine(x, z, code));
            }
        }
        choose(start);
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
        route = new Route(start == Entry.F6);
        if (start == Entry.E6) {
            Route east = new Route(true);
            if (east.rank() < route.rank()) route = east;
        }
    }

    void next(int delta) {
        if (machines.isEmpty()) return;
        selected = Math.floorMod(selected + delta, machines.size());
        choose(route.entry);
    }

    void switchFace() {
        if (target() == null) return;
        outlet = !outlet;
        choose(route.entry);
    }

    // The approach ends two blocks out. The last cell belongs to the existing machine's
    // service margin. Inspect this air space separately, never lay a floor through the margin.
    private boolean inside(int x, int z) {
        return x >= MIN && z >= MIN && x < MIN + SIZE && z < MIN + SIZE;
    }

    private boolean occupied(Part p) {
        if (p.meets(60, 60, 24, 24)) return true;
        for (int x = 51; x <= 87; x += 36) for (int z = 51; z <= 87; z += 36) if (p.meets(x, z, 6, 6)) return true;
        for (Part other : obstacles) if (p.meets(other.x, other.z, other.width, other.depth)) return true;
        return false;
    }

    private Step at(int id) {
        if (cache[id] == null) {
            Part p = new Part(Kind.WALK, 4, 0, 0, MIN + id % SPAN, MIN + id / SPAN, 2, 2, floor, 1);
            cache[id] = new Step(layout, p, false, occupied(p));
        }
        return cache[id];
    }

    final class Route {

        final Entry entry;
        final List<Step> path = new ArrayList<>();
        final Part hatch;
        int index, missing, cover = -1;
        boolean reached, faceMissing, faceBlocked;
        Part stop;
        String issue;

        Route(boolean east) {
            entry = east ? Entry.F6 : Entry.D6;
            CampusStair stair = new CampusStair(layout, east);
            hatch = new Part(Kind.WALK, 4, 0, 0, east ? 85 : 57, 85, 2, 2, floor, 1);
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
            int start = id(hatch.x, hatch.z);
            if (!append(at(start))) return;
            cover = path.size() - 1;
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
            if (!search(start, tx, tz, false) && !search(start, tx, tz, true)) {
                stop = new Part(Kind.ACCESS, 4, 0, 0, tx, tz, 1, 1, floor + 1, 2);
                issue = "noAisle";
                return;
            }
            reached = true;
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

        // At most 47² candidates, once per pass. Prefer a longer observed path to a shortcut off page.
        private boolean search(int start, int tx, int tz, boolean preview) {
            if (!preview && at(start).unknown) return false;
            Arrays.fill(parent, -1);
            parent[start] = start;
            queue[0] = start;
            int count = 1;
            for (int head = 0; head < count; head++) {
                int id = queue[head];
                Part p = at(id).part;
                if (p.meets(tx, tz, 1, 1)) {
                    int first = path.size();
                    for (int i = id; i != start; i = parent[i]) append(at(i));
                    Collections.reverse(path.subList(first, path.size()));
                    return true;
                }
                for (int n = 0; n < 4; n++) {
                    int x = p.x + DX[n], z = p.z + DZ[n];
                    if (!inside(x, z) || !inside(x + 1, z + 1)) continue;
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
            return (reached ? 0 : cover >= 0 ? 2 : 4) * 10000 + (missing > 0 ? 5000 : 0) + path.size();
        }

        boolean tentative() {
            return missing != 0 || faceMissing;
        }

        Part current() {
            return path.isEmpty() ? null : path.get(index).part;
        }

        boolean jump(int i) {
            if (i < 0 || i >= path.size() || i == index) return false;
            index = i;
            return true;
        }
    }
}
