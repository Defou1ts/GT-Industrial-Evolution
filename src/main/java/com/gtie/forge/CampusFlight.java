package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** A single south switchback. Work outwards from the ring, around the service hatch, then up. */
final class CampusFlight {

    static final class Choice {

        final boolean east;
        final Finish material;

        Choice(boolean east, Finish material) {
            this.east = east;
            this.material = material;
        }

        boolean same(Choice other) {
            return other != null && east == other.east && material == other.material;
        }
    }

    static final class Point {

        final Pos pos;
        final Cell target;
        final Issue conflict;
        // A GT lead has a six-face survey code, distinct from the GTIE data cable cell.
        final boolean copper;

        static Point copper(Pos pos) {
            return new Point(pos, null, Issue.FLOOR, true);
        }

        Point(Pos pos, Cell target, Issue conflict) {
            this(pos, target, conflict, false);
        }

        private Point(Pos pos, Cell target, Issue conflict, boolean copper) {
            this.copper = copper;
            this.pos = pos;
            this.target = target;
            this.conflict = conflict;
        }

        boolean stair() {
            return target == Cell.STEPS_SOUTH || target == Cell.STEPS_NORTH;
        }
    }

    static final class Bill {

        final List<Point> missing = new ArrayList<>();
        int done, glass, steps, lamps, copper;
        Issue issue = Issue.CLEAR;
        Pos problem;

        Bill fail(Issue why, Pos where) {
            issue = why;
            problem = where;
            missing.clear();
            done = glass = steps = lamps = copper = 0;
            return this;
        }

        int solids() {
            return missing.size() - glass - steps - lamps - copper;
        }
    }

    final Choice choice;
    final Survey page;
    final Floor bottom, top;
    final int x, z;
    final PlatformDraft frame;
    final List<Point> points = new ArrayList<>();
    private final List<Point> guards = new ArrayList<>();
    private final CampusPlan plan;

    CampusFlight(CampusPlan plan, Survey page, Choice choice) {
        this(plan, page, choice, false);
    }

    // Geometry only. The joint review has its own server-side checks for every dependency.
    static CampusFlight template(CampusPlan plan, Choice choice) {
        return new CampusFlight(plan, null, choice, true);
    }

    List<Point> requirements() {
        return java.util.Collections.unmodifiableList(guards);
    }

    private CampusFlight(CampusPlan plan, Survey page, Choice choice, boolean template) {
        this.choice = choice;
        this.plan = plan;
        this.page = page;
        bottom = plan.floors.get(0);
        Floor above = null;
        for (int i = 1; i < plan.floors.size(); i++) {
            Floor f = plan.floors.get(i);
            if (f.y > bottom.y && (above == null || f.y < above.y)) above = f;
        }
        top = above;
        x = plan.west + (choice.east ? 83 : 51);
        z = plan.north + 83;
        Pos o = template ? null : page.origin;
        frame = !template && levels()
            && plan.revision > 0
            && plan.contains(page)
            && x > o.x
            && z > o.z
            && bottom.y > o.y
            && x + 10 < o.x + page.width
            && z + 11 < o.z + page.depth
            && top.y + 2 < o.y + page.height
                ? PlatformDraft.local(page, x - o.x, bottom.y - o.y, z - o.z, 10, 11)
                    .withFinish(choice.material)
                : null;
        if (template ? !levels() : frame == null) return;
        approach(bottom.y);
        for (int i = 55; i <= 56; i++) for (int j = 85; j <= 86; j++) {
            walk(i, bottom.y, j, choice.material.cell);
        }
        int turn = bottom.y + (top.y - bottom.y + 1) / 2;
        for (int i : new int[] { 51, 56 }) for (int j : new int[] { 91, 92 }) {
            support(i, bottom.y - 1, j);
            for (int y = bottom.y; y < turn; y++) build(i, y, j, choice.material.cell);
        }
        CampusStair.flights(false, bottom.y, top.y - bottom.y, this::tread);
        approach(top.y);
        // Glass skirts face the central well and the far landing. Leave the external riser alone.
        for (int k = 1; k <= 4; k++) {
            rail(54, height(bottom.y, turn, k), 86 + k);
            rail(53, height(turn, top.y, k), 91 - k);
        }
        for (int i = 51; i <= 56; i++) rail(i, turn, 93);
    }

    boolean levels() {
        return top != null && bottom.y > 0
            && bottom.height >= 3
            && top.height >= 3
            && top.y - bottom.y >= 4
            && top.y - bottom.y <= 8;
    }

    // All geometry below is in D6 plan coordinates. Reflect about the centre for F6.
    private Pos pos(int i, int y, int j) {
        return new Pos(plan.dimension, plan.west + (choice.east ? 143 - i : i), y, plan.north + j);
    }

    private void support(int i, int y, int j) {
        guards.add(new Point(pos(i, y, j), null, Issue.SUPPORT));
    }

    private void build(int i, int y, int j, Cell part) {
        points.add(
            new Point(
                pos(i, y, j),
                part,
                part == Cell.STEPS_NORTH || part == Cell.STEPS_SOUTH ? Issue.STEP : Issue.FLOOR));
    }

    private void walk(int i, int y, int j, Cell part) {
        if (y == bottom.y) support(i, y - 1, j);
        if (j == 83 && (i == 57 || i == 58) || j >= 85 && i >= 59) {
            // These twelve floor cells are already in the south and west/east deck phases.
            if (y != bottom.y) support(i, y - 1, j);
            guards.add(new Point(pos(i, y, j), choice.material.cell, Issue.ANCHOR));
        } else build(i, y, j, part);
        for (int k = 1; k <= 2; k++) guards.add(new Point(pos(i, y + k, j), Cell.AIR, Issue.HEIGHT));
    }

    private void approach(int y) {
        for (int i = 59; i <= 60; i++) for (int j = 85; j <= 86; j++) walk(i, y, j, choice.material.cell);
        for (int i = 60; i >= 55; i--) for (int j = 84; j >= 83; j--) walk(i, y, j, choice.material.cell);
        if (y == bottom.y) {
            for (int i = 57; i <= 58; i++) for (int j = 85; j <= 86; j++)
                for (int k = y; k <= top.y + 2; k++) guards.add(new Point(pos(i, k, j), Cell.AIR, Issue.HATCH));
        }
    }

    private static int height(int from, int to, int step) {
        return from + (step * (to - from) + 3) / 4;
    }

    private void tread(int i, int j, int width, int depth, int y, boolean landing) {
        Cell part = choice.material.cell;
        if (depth == 1) {
            int turn = bottom.y + (top.y - bottom.y + 1) / 2;
            boolean south = i == 55;
            int previous = south ? height(bottom.y, turn, j - 87) : height(turn, top.y, 90 - j);
            if (y > previous) part = south ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH;
        }
        // Present the whole supporting row before either of the two oriented stairs.
        if (part != choice.material.cell) for (int u = i; u < i + width; u++) {
            if (y == bottom.y + 1) support(u, y - 2, j);
            build(u, y - 1, j, choice.material.cell);
        }
        // Grow each landing from the preceding edge. This gives every next block a face to click.
        for (int u = 0; u < width; u++) for (int v = 0; v < depth; v++) {
            int x = j == 91 ? i + width - 1 - u : i + u;
            int z = j == 85 ? j + depth - 1 - v : j + v;
            walk(x, y, z, part);
        }
    }

    private void rail(int i, int y, int j) {
        build(i, y, j, Cell.GLASS);
        build(i, y + 1, j, Cell.GLASS);
    }

    int samples() {
        return guards.size() + points.size();
    }

    int snapshot(Pos p) {
        Pos o = page.origin;
        return page.code(p.x - o.x, p.y - o.y, p.z - o.z);
    }

    // After the incremental whole-page pass, recheck all dependencies together on the server thread.
    Bill review(SiteReservations sites, ToIntFunction<Pos> read) {
        if (!levels()) return new Bill().fail(Issue.LEVEL, null);
        if (frame == null || samples() > 512) return new Bill().fail(Issue.MARGIN, null);
        Pos o = page.origin;
        for (int i = x - 1; i <= x + 10; i++) for (int j = z - 1; j <= z + 11; j++) {
            if (sites.contains(o.dimension, i, j)) return new Bill().fail(Issue.LOCK, null);
            for (int k = 0; k < page.height; k++)
                if (CampusLayout.protectedCell(page.at(i - o.x, k, j - o.z))) return new Bill().fail(Issue.LOCK, null);
        }
        return inspect(read, true);
    }

    Bill inspect(ToIntFunction<Pos> read, boolean compare) {
        Bill result = new Bill();
        for (Point p : guards) {
            int code = read.applyAsInt(p.pos);
            if (compare && snapshot(p.pos) != code) return result.fail(Issue.RESCAN, null);
            Cell c = Survey.type(code);
            if (p.conflict == Issue.SUPPORT ? !CampusDeck.support(c) : c != p.target)
                return result.fail(p.conflict, p.pos);
        }
        for (Point p : points) {
            int code = read.applyAsInt(p.pos);
            if (compare && snapshot(p.pos) != code) return result.fail(Issue.RESCAN, null);
            Cell c = Survey.type(code);
            if (c == p.target) result.done++;
            else if (c != Cell.AIR) return result.fail(p.conflict, p.pos);
            else {
                result.missing.add(p);
                if (p.stair()) result.steps++;
                if (p.target == Cell.GLASS) result.glass++;
            }
        }
        return result;
    }
}
