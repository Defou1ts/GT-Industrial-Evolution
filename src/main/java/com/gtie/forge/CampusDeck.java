package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** A two-wide strip of the atrium ring on a saved storey. No world coordinates come from the client. */
final class CampusDeck {

    static final int LIMIT = 12;
    static final int PHASES = 10;

    enum Edge {

        SOUTH(false, 84),
        NORTH(false, 57),
        WEST(true, 57),
        EAST(true, 84);

        final boolean vertical;
        final int edge;

        Edge(boolean vertical, int edge) {
            this.vertical = vertical;
            this.edge = edge;
        }

        Part band(int level, int y) {
            return vertical ? new Part(Kind.WALK, 4, level, 0, edge, 60, 3, 24, y, 1)
                : new Part(Kind.WALK, 4, level, 0, 57, edge, 30, 3, y, 1);
        }

        // Keep the two south hatches free, and leave the inner rail lane out of the bill.
        int first() {
            return vertical ? 60 : this == SOUTH ? 59 : 57;
        }

        int span() {
            return vertical ? 24 : this == SOUTH ? 26 : 30;
        }

        int across() {
            return edge == 84 ? 85 : edge;
        }
    }

    enum Issue {
        CLEAR,
        RESCAN,
        MARGIN,
        LEVEL,
        LOCK,
        SUPPORT,
        FLOOR,
        HEIGHT,
        HATCH,
        ANCHOR,
        STEP
    }

    static final class Result {

        final Issue issue;
        final int installed, row;

        Result(Issue issue, int row) {
            this.issue = issue;
            this.row = row;
            installed = 0;
        }

        Result(int installed) {
            issue = Issue.CLEAR;
            this.installed = installed;
            row = -1;
        }

        int done() {
            return Integer.bitCount(installed);
        }
    }

    final int level, start, length;
    final Edge edge;
    final Finish material;

    CampusDeck(int level, Edge edge, int start, int length, Finish material) {
        this.level = level;
        this.edge = edge;
        this.start = start;
        this.length = length;
        this.material = material;
    }

    boolean valid() {
        return edge != null && material != null
            && level >= 0
            && level < CampusFloors.LIMIT
            && length >= 2
            && length <= LIMIT
            && start >= 0
            && start <= edge.span() - length;
    }

    boolean same(CampusDeck other) {
        return other != null && level == other.level
            && edge == other.edge
            && start == other.start
            && length == other.length
            && material == other.material;
    }

    int x(int row) {
        return edge.vertical ? edge.across() : edge.first() + start + row;
    }

    int z(int row) {
        return edge.vertical ? edge.first() + start + row : edge.across();
    }

    int sector(int row) {
        return x(row) / 16 + 9 * (z(row) / 16);
    }

    int split() {
        for (int i = 1; i < length; i++) if (sector(i) != sector(0)) return i;
        return length;
    }

    // Stable work packages per storey. Free selections can jump to their containing phase.
    private int phaseStart() {
        int number = 0;
        for (Edge side : Edge.values()) {
            if (side == edge) break;
            number += (side.span() + LIMIT - 1) / LIMIT;
        }
        return number + start / LIMIT;
    }

    int phase() {
        return start % LIMIT == 0 && length == Math.min(LIMIT, edge.span() - start) ? phaseStart() : -1;
    }

    CampusDeck advance() {
        int index = phase() < 0 ? phaseStart() : (phase() + 1) % PHASES;
        for (Edge side : Edge.values()) {
            int rows = index * LIMIT;
            if (rows < side.span())
                return new CampusDeck(level, side, rows, Math.min(LIMIT, side.span() - rows), material);
            index -= (side.span() + LIMIT - 1) / LIMIT;
        }
        throw new IllegalStateException("Atrium phase outside ring");
    }

    int index(int x, int z) {
        return edge.vertical ? z * 2 + x : x * 2 + z;
    }

    // Choose the longest fully framed strip on this page. No survey cell is inferred from the archive.
    static CampusDeck fit(CampusPlan plan, Survey page, int level, Edge requested, Finish material) {
        int ox = page.origin.x - plan.west, oz = page.origin.z - plan.north;
        CampusDeck best = null;
        for (Edge e : Edge.values()) {
            if (requested != null && requested != e) continue;
            int across = e.vertical ? ox : oz;
            if (e.across() <= across || e.across() + 2 >= across + (e.vertical ? page.width : page.depth)) continue;
            int offset = (e.vertical ? oz : ox) - e.first();
            int from = Math.max(0, offset + 1);
            int end = Math.min(e.span(), offset + (e.vertical ? page.depth : page.width) - 1);
            int count = Math.min(LIMIT, end - from);
            if (count >= 2 && (best == null || best.length < count))
                best = new CampusDeck(level, e, from, count, material);
        }
        return best != null ? best : new CampusDeck(level, requested == null ? Edge.SOUTH : requested, 0, 6, material);
    }

    PlatformDraft draft(CampusPlan plan, Survey page) {
        if (!valid() || plan == null || plan.revision == 0 || !plan.contains(page)) return null;
        Floor f = plan.floors.get(level);
        if (f == null || f.height < 3) return null;
        int dx = plan.west + x(0) - page.origin.x, dz = plan.north + z(0) - page.origin.z;
        int dy = f.y - page.origin.y, w = edge.vertical ? 2 : length, d = edge.vertical ? length : 2;
        if (dx < 1 || dz < 1 || dy < 1 || dx + w >= page.width || dz + d >= page.depth || dy + 2 >= page.height)
            return null;
        return PlatformDraft.local(page, dx, dy, dz, w, d)
            .withFinish(material);
    }

    static boolean support(Cell c) {
        return c == Cell.EARTH || c == Cell.BRICK
            || c == Cell.PAVING
            || c == Cell.QUARTZ
            || c == Cell.CYAN
            || c == Cell.YELLOW;
    }

    // Final pass is atomic on the server thread. (12 + 2) × (2 + 2) × 4 <= 224 samples.
    Result review(CampusPlan plan, Survey page, SiteReservations sites, ToIntFunction<Pos> read) {
        if (!valid() || plan == null || plan.revision == 0 || sites == null) return new Result(Issue.RESCAN, -1);
        Floor f = plan.floors.get(level);
        if (f == null || f.height < 3) return new Result(Issue.LEVEL, -1);
        PlatformDraft strip = draft(plan, page);
        if (strip == null) return new Result(Issue.MARGIN, -1);
        if (sites.intersecting(strip) != null) return new Result(Issue.LOCK, -1);
        int bits = 0;
        Pos o = page.origin;
        for (int x = -1; x <= strip.width; x++) for (int z = -1; z <= strip.depth; z++) {
            boolean interior = x >= 0 && z >= 0 && x < strip.width && z < strip.depth;
            int row = interior ? index(x, z) / 2 : -1;
            int wx = strip.corner.x + x, wz = strip.corner.z + z;
            // Respect the same protected full-height columns as the campus preview.
            for (int y = 0; y < page.height; y++)
                if (CampusLayout.protectedCell(page.at(wx - o.x, y, wz - o.z))) return new Result(Issue.LOCK, row);
            for (int y = f.y - 1; y <= f.y + 2; y++) {
                Pos pos = new Pos(plan.dimension, wx, y, wz);
                int before = page.code(wx - o.x, y - o.y, wz - o.z);
                if (read.applyAsInt(pos) != before) return new Result(Issue.RESCAN, -1);
                if (!interior) continue;
                Cell cell = Survey.type(before);
                if (y < f.y && !support(cell)) return new Result(Issue.SUPPORT, row);
                if (y == f.y) {
                    if (cell == material.cell) bits |= 1 << index(x, z);
                    else if (cell != Cell.AIR) return new Result(Issue.FLOOR, row);
                }
                if (y > f.y && cell != Cell.AIR) return new Result(Issue.HEIGHT, row);
            }
        }
        return new Result(bits);
    }
}
