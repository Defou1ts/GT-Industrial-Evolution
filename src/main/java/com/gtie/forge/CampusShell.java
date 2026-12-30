package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.Survey.Cell;

/** Three courses of a single street workshop. The wall owns the rim, the roof only the infill. */
final class CampusShell {

    static final int BAND = 3;
    static final int LIMIT = 1024;
    final int left, width, depth, top;
    final Room entrance;
    private final CampusFacade wall;
    private final int front, edge;
    private final List<Point> guards = new ArrayList<>();

    CampusShell(CampusFacade wall) {
        this.wall = wall;
        left = wall.plan.west + wall.room.x;
        width = wall.room.width;
        depth = wall.room.depth;
        top = wall.room.y + wall.room.height - 1;
        front = wall.x - left;
        entrance = CampusAvenue.entrance(wall.room);
        edge = entrance.alongX() ? wall.door : wall.room.bay.left + entrance.access - 20 - wall.room.x;
    }

    boolean available() {
        return entrance.pinned() && wall.room.height >= 4;
    }

    private boolean rim(int i, int j) {
        return i == 0 || i == width - 1 || j == 0 || j == depth - 1;
    }

    private boolean interior(int i, int j) {
        return i > 0 && i < width - 1 && j > 0 && j < depth - 1;
    }

    // A transverse door opens to the north. Keep one cell inside and outside clear even at corners.
    private boolean threshold(int i, int j) {
        int along = entrance.alongX() ? j : i;
        int across = entrance.alongX() ? i - front : j;
        return (along == edge - 1 || along == edge) && Math.abs(across) <= 1;
    }

    private Cell masonry(int i, int k, int j) {
        int rise = k - wall.room.y;
        if (rise <= 2 && threshold(i, j)) return Cell.AIR;
        if (i == front) return wall.target(j, k);
        int u = j == 0 || j == depth - 1 ? i : j;
        int span = j == 0 || j == depth - 1 ? width : depth;
        if (u == 0 || u == span - 1) return wall.choice.material.cell;
        // Window runs between structural ribs, with a light at the head of each run.
        if (k == top && u % 5 == 2) return Cell.GLOW;
        if (k < top && rise >= 2 && u % 5 != 0) return Cell.GLASS;
        return wall.choice.material.cell;
    }

    private Cell skylight(int i, int j) {
        // A solid crossbeam, twin glazed runs and recessed lights, mirrored in either wing.
        int a = Math.min(i, width - 1 - i), b = Math.min(j, depth - 1 - j);
        if (a == 1 && b == 1) return Cell.GLOW;
        if (i == width / 2 || j == depth / 2 || a % 4 == 0 || b % 6 == 0) return wall.choice.material.cell;
        return Cell.GLASS;
    }

    private Pos pos(int i, int k, int j) {
        return new Pos(wall.plan.dimension, left + i, k, wall.z + j);
    }

    private void guard(Pos p, Cell target, Issue conflict) {
        guards.add(new Point(p, target, conflict));
    }

    private void add(Pos p, Cell target) {
        wall.points.add(new Point(p, target, Issue.FLOOR));
    }

    // At maximum size, 76 supports + 4 at the door, two 228-cell rim checks and a 484-cell cap.
    // The preceding incremental pass also covers the room interior and any visible approach.
    void generate() {
        boolean roofOnly = wall.choice.section == Section.ROOF;
        int support = wall.y - 1;
        for (int i = -1; i <= width; i++) for (int j = -1; j <= depth; j++) {
            boolean inRoom = i >= 0 && i < width && j >= 0 && j < depth;
            if (inRoom && rim(i, j) || support == wall.room.y && threshold(i, j)) {
                Cell below = support == wall.room.y ? null : masonry(i, support, j);
                guard(pos(i, support, j), below, roofOnly ? Issue.ANCHOR : Issue.SUPPORT);
            }
        }
        for (int k = wall.y; k < wall.y + wall.height; k++) {
            boolean infill = k == top && wall.choice.section != Section.WALLS;
            for (int i = -1; i <= width; i++) for (int j = -1; j <= depth; j++) {
                if (interior(i, j) && infill) continue;
                if (i >= 2 && i < width - 2 && j >= 2 && j < depth - 2) continue;
                boolean onWall = i >= 0 && i < width && j >= 0 && j < depth && rim(i, j);
                if (threshold(i, j) && k <= wall.room.y + 2) guard(pos(i, k, j), Cell.AIR, Issue.HEIGHT);
                else if (!onWall) guard(pos(i, k, j), null, Issue.LOCK);
                else if (roofOnly) guard(pos(i, k, j), masonry(i, k, j), Issue.ANCHOR);
            }
            if (!roofOnly) walls(k, this::add);
            if (infill) roof(this::add);
        }
    }

    // Shared by the local facade survey and the room + shaft takeoff. The rim owns all four corners.
    void walls(int k, BiConsumer<Pos, Cell> emit) {
        int rise = k - wall.room.y;
        for (int i = 0; i < width; i++) for (int j = 0; j < depth; j++) {
            if (!rim(i, j) || rise <= 3 && threshold(i, j)) continue;
            emit.accept(pos(i, k, j), masonry(i, k, j));
        }
        if (rise == 3) lintel(k, emit);
    }

    void roof(BiConsumer<Pos, Cell> emit) {
        // Extend each row from an existing face. Corners never occur in this loop.
        for (int distance = 1; distance < width - 1; distance++) {
            int i = front == 0 ? distance : front - distance;
            for (int j = 1; j < depth - 1; j++) emit.accept(pos(i, top, j), skylight(i, j));
        }
    }

    private void lintel(int k, BiConsumer<Pos, Cell> emit) {
        // Begin at the jamb away from a corner. Finish the return only after the span.
        for (int n = 0; n < 2; n++) {
            int along = edge == 1 ? 1 - n : edge - 1 + n;
            int i = entrance.alongX() ? front : along;
            int j = entrance.alongX() ? along : 0;
            emit.accept(pos(i, k, j), masonry(i, k, j));
        }
        if (edge == 1 || edge == (entrance.alongX() ? depth : width) - 1) {
            int i = entrance.alongX() ? (front == 0 ? 1 : front - 1) : edge == 1 ? 0 : width - 1;
            int j = entrance.alongX() ? (edge == 1 ? 0 : depth - 1) : 1;
            emit.accept(pos(i, k, j), masonry(i, k, j));
        }
    }

    int samples() {
        return guards.size() + wall.points.size();
    }

    Bill inspect(ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        if (samples() > LIMIT || wall.points.isEmpty()) return bill.fail(Issue.MARGIN, null);
        for (Point point : guards) {
            int code = read.applyAsInt(point.pos);
            if (compare && wall.snapshot(point.pos) != code) return bill.fail(Issue.RESCAN, null);
            Cell cell = Survey.type(code);
            if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, point.pos);
            if (point.conflict == Issue.LOCK) continue;
            if (point.target == null ? !CampusDeck.support(cell) : cell != point.target)
                return bill.fail(point.conflict, point.pos);
        }
        for (Point point : wall.points) {
            int code = read.applyAsInt(point.pos);
            if (compare && wall.snapshot(point.pos) != code) return bill.fail(Issue.RESCAN, null);
            Cell cell = Survey.type(code);
            if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, point.pos);
            if (cell == point.target) bill.done++;
            else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, point.pos);
            else {
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }
}
