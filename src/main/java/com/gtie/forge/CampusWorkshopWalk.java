package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** One lane from street to the workbench. No world reads, edits or construction credit. */
final class CampusWorkshopWalk {

    static final class Step {

        final Pos floor;
        final Issue issue;
        final int rise;
        final boolean checked;

        Step(Pos floor, Issue issue, int rise, boolean checked) {
            this.floor = floor;
            this.issue = issue;
            this.rise = rise;
            this.checked = checked;
        }

        boolean blocked() {
            return issue != Issue.CLEAR && issue != Issue.MARGIN;
        }
    }

    final CampusThreshold door;
    final Bill bill;
    final int lane, width, depth, benches, rack;
    final List<Step> path = new ArrayList<>();
    final Step[] grid;
    final Pos desk;
    final int boundary;
    int index, bearing;
    boolean map, bounds;

    int west() {
        return Math.min(door.floor(0).x, desk.x);
    }

    int east() {
        return Math.max(door.floor(0).x, desk.x);
    }

    int top() {
        return desk.y + Math.min(CampusFacade.BAND, door.sheet.room.height - 1);
    }

    boolean turn(int delta) {
        bearing = (bearing + delta + 8) % 8;
        return true;
    }

    void restore(Pos position, int direction) {
        for (int i = 0; i < path.size(); i++) {
            if (path.get(i).floor.equals(position)) {
                move(i);
                if (!here().blocked()) bearing = direction;
                return;
            }
        }
        move(attention());
    }

    CampusWorkshopWalk(CampusThreshold door, int lane, Bill bill) {
        this(door, lane, bill, door.sheet.room.roomData().benches, -1);
    }

    CampusWorkshopWalk(CampusThreshold door, int lane, Bill bill, int benches, int side) {
        this(door, lane, bill, benches, side, door.sheet.room.roomData().rack, false);
    }

    CampusWorkshopWalk(CampusThreshold door, int lane, Bill bill, int benches, int side, int rack, boolean toRack) {
        this.rack = rack;
        this.benches = benches;
        this.door = door;
        this.lane = lane;
        this.bill = bill;
        Part room = door.sheet.room;
        width = room.width;
        depth = room.depth;
        grid = new Step[width * depth];
        CampusTrim trim = new CampusTrim(room);
        int[] ceiling = ceilings(room);
        boolean access = door.sheet.layout.clearSlot(room.bay, room.slot);
        // Local row 0 is the street, 1 the sill, 2 the inner landing.
        // Keep one block between the standing position and the fitted rear wall.
        int start = door.column(lane);
        int end = (width - 2) * depth + (depth - 1 + lane) / 2;
        if (side >= 0) {
            int center = toRack ? CampusRack.left(room) + CampusRack.span(room) / 2 : width / 2;
            end = index(center, side == 0 ? 3 : depth - 4);
        }
        for (int row = 0; row <= width - 2; row++) {
            for (int j = 0; j < depth; j++) {
                if (row < 2 && j != start) continue;
                if (row >= 2 && (j == 0 || j == depth - 1) && !(row == 2 && j == start)) continue;
                int x = row - 1;
                int i = door.inward > 0 ? x : width - 1 - x;
                Pos floor = new Pos(
                    door.sheet.layout.plan.dimension,
                    door.sheet.x + x * door.inward,
                    room.y,
                    door.sheet.z + j);
                int n = row * depth + j;
                Step step = assess(floor, access);
                if (!step.blocked() && ceiling[n] > 0) step = new Step(floor, Issue.HEIGHT, ceiling[n], false);
                if (!step.blocked() && trim.count[CampusTrim.ALL] > 0 && trim.side(i, j) >= 0)
                    step = new Step(floor, Issue.FLOOR, 1, false);
                if (!step.blocked()
                    && (CampusBench.occupied(room, benches, i, j) || CampusRack.occupied(room, rack, i, j)))
                    step = new Step(floor, Issue.FLOOR, 1, false);
                grid[n] = step;
            }
        }
        desk = grid[end].floor;
        // Use an entirely sampled detour before drawing a proposal through missing survey margins.
        if (!search(start, end, false)) search(start, end, true);
        int limit = 0;
        while (limit < path.size() && path.get(limit).checked) limit++;
        boundary = limit;
        bearing = inward();
    }

    int index(int i, int j) {
        return (door.inward > 0 ? 1 + i : width - i) * depth + j;
    }

    // A proposed upper floor can close the passage even when this survey shows air.
    private int[] ceilings(Part room) {
        int[] result = new int[grid.length];
        if (room.y > 253) Arrays.fill(result, 256 - room.y);
        int x = CampusAvenue.insideX(room) - door.inward;
        for (Part above : door.sheet.layout.parts) {
            int rise = above.y - room.y;
            if (rise <= 0 || rise > 2 || above.kind == CampusLayout.Kind.RESERVE) continue;
            int first = Math.max(0, above.z - room.z);
            int last = Math.min(depth, above.z + above.depth - room.z);
            if (first >= last) continue;
            for (int row = 0; row < width - 1; row++) {
                int local = x + row * door.inward - above.x;
                if (local < 0 || local >= above.width) continue;
                for (int j = first; j < last; j++) {
                    int n = row * depth + j;
                    if (result[n] == 0 || result[n] > rise) result[n] = rise;
                }
            }
        }
        return result;
    }

    private Step assess(Pos floor, boolean access) {
        Survey page = door.sheet.layout.page;
        if (!access || floor.dimension != page.origin.dimension || door.sheet.layout.reserved(floor.x, floor.z))
            return new Step(floor, Issue.LOCK, 0, false);
        if (bill != null) {
            if (bill.issue == Issue.RESCAN || bill.issue == Issue.LOCK) return new Step(floor, bill.issue, 0, false);
            Pos hit = bill.problem;
            if (hit != null && floor.x == hit.x && floor.z == hit.z && hit.y >= floor.y && hit.y <= floor.y + 2)
                return new Step(floor, bill.issue, hit.y - floor.y, false);
        }
        int x = floor.x - page.origin.x, y = floor.y - page.origin.y, z = floor.z - page.origin.z;
        if (x < 0 || x >= page.width || z < 0 || z >= page.depth) return new Step(floor, Issue.MARGIN, 0, false);
        boolean partial = false;
        for (int k = 0; k < 3; k++) {
            if (y + k < 0 || y + k >= page.height) {
                partial = true;
                continue;
            }
            Cell cell = page.at(x, y + k, z);
            if (CampusLayout.protectedCell(cell)) return new Step(floor, Issue.LOCK, k, false);
            if (k == 0 && !CampusDeck.support(cell)) return new Step(floor, Issue.SUPPORT, 0, false);
            if (k > 0 && cell != Cell.AIR) return new Step(floor, Issue.HEIGHT, k, false);
        }
        boolean verified = !partial && bill != null && bill.issue == Issue.CLEAR && door.index(floor) >= 0;
        return new Step(floor, partial ? Issue.MARGIN : Issue.CLEAR, 0, verified);
    }

    // At most two bounded floods over this one room. An impassable cell may be the reported stop, never a link.
    private boolean search(int start, int end, boolean draft) {
        int[] parent = new int[grid.length], queue = new int[grid.length];
        Arrays.fill(parent, -1);
        parent[start] = start;
        queue[0] = start;
        int best = start, stop = -1;
        int[] offsets = { depth, -1, 1, -depth };
        for (int head = 0, tail = 1; head < tail; head++) {
            int u = queue[head];
            if (u == end || grid[u].blocked()) {
                best = u;
                break;
            }
            if (distance(u, end) < distance(best, end)) best = u;
            for (int offset : offsets) {
                int v = u + offset;
                if (v < 0 || v >= grid.length || grid[v] == null || parent[v] >= 0 || distance(u, v) != 1) continue;
                if (!draft && grid[v].issue == Issue.MARGIN) continue;
                parent[v] = u;
                if (!grid[v].blocked()) queue[tail++] = v;
                else if (stop < 0 || distance(v, end) < distance(stop, end)) stop = v;
            }
        }
        if (best != end && !draft) return false;
        if (best != end && stop >= 0) best = stop;
        for (int u = best;; u = parent[u]) {
            path.add(grid[u]);
            if (u == start) break;
        }
        Collections.reverse(path);
        return true;
    }

    private int distance(int a, int b) {
        return Math.abs(a / depth - b / depth) + Math.abs(a % depth - b % depth);
    }

    int inward() {
        return door.inward > 0 ? 2 : 6;
    }

    Step here() {
        return path.get(index);
    }

    Step last() {
        return path.get(path.size() - 1);
    }

    boolean reached() {
        return !last().blocked() && last().floor.equals(desk);
    }

    int attention() {
        return reached() ? Math.min(boundary, path.size() - 1) : path.size() - 1;
    }

    boolean move(int next) {
        if (next < 0 || next >= path.size()) return false;
        int way = next < index ? -1 : 1;
        index = next;
        int ahead = next + way;
        if (here().blocked() && index > 0) bearing = toward(path.get(index - 1).floor, here().floor);
        else if (ahead < 0) bearing = (inward() + 4) % 8;
        else if (ahead == path.size()) bearing = inward();
        else bearing = toward(here().floor, path.get(ahead).floor);
        return true;
    }

    private static int toward(Pos a, Pos b) {
        if (a.x != b.x) return b.x > a.x ? 2 : 6;
        return b.z > a.z ? 4 : 0;
    }
}
