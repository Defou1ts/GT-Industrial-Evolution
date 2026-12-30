package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One cantilever off the inside of the south gallery. The two-wide ring is an anchor, never billed. */
final class CampusLookout {

    static final int LIP = 83, GATE = 84, RING = 85;
    final Part platform, area, approach;
    final int gate, code;
    final boolean east;

    static boolean valid(CampusFloors levels, int code) {
        if (code < 2 || code >= 2 * CampusFloors.LIMIT) return false;
        CampusFloors.Floor upper = levels.get(code >> 1);
        return upper != null && upper.height >= 4 && upper.y >= levels.get(0).y + 3;
    }

    CampusLookout(CampusFloors levels, int code) {
        this.code = code;
        east = (code & 1) != 0;
        int level = code >> 1, y = levels.get(level).y;
        int x = east ? 77 : 62, z = east ? 79 : 78, width = east ? 6 : 4;
        gate = x + width / 2 - 1;
        platform = new Part(Kind.WALK, 4, level, 0, x, z, width, GATE - z, y, 1);
        area = new Part(Kind.WALK, 4, level, 0, x, z, width, RING - z + 1, y, 3);
        int start = east ? CampusWalk.Entry.F6.x : CampusWalk.Entry.D6.x;
        approach = new Part(Kind.WALK, 4, level, 0, Math.min(start, gate), RING, Math.abs(start - gate) + 2, 2, y, 3);
    }

    CampusFacade.Choice choice() {
        return new CampusFacade.Choice(area.level, 0, east ? 1 : 0, Finish.QUARTZ, CampusFacade.Section.LOOKOUT);
    }

    boolean entrance(int x) {
        return x == gate || x == gate + 1;
    }

    // Campus X/Z and bottom-up offset. The hollow centre is laminated glass, the outer lip is lit.
    Cell target(int x, int z, int k) {
        if (z == GATE && entrance(x)) return k == 0 ? Cell.QUARTZ : Cell.AIR;
        if (!platform.meets(x, z, 1, 1)) return Cell.AIR;
        boolean end = x == area.x || x == area.x + area.width - 1, row = z == area.z || z == LIP;
        if (k == 0) return end && row ? Cell.GLOW : end || row ? Cell.QUARTZ : Cell.GLASS;
        return k == 1 && (end || z == area.z || z == LIP && !entrance(x)) ? Cell.GLASS : Cell.AIR;
    }

    // Grow each row out from the two supported centre columns, floor before balustrade.
    void generate(CampusFacade wall) {
        for (int k = 0; k < 2; k++) for (int z = GATE; z >= area.z; z--) for (int i = 0; i < area.width; i++) {
            int x = (i & 1) == 0 ? gate - i / 2 : gate + 1 + i / 2;
            Cell want = target(x, z, k);
            if (want != Cell.AIR) wall.points.add(new Point(world(wall.plan, x, z, k), want, Issue.FLOOR));
        }
    }

    private Pos world(CampusPlan plan, int x, int z, int k) {
        return new Pos(plan.dimension, plan.west + x, area.y + k, plan.north + z);
    }

    private Cell at(CampusPlan plan, Survey page, int x, int z, int k) {
        int u = plan.west + x - page.origin.x, v = plan.north + z - page.origin.z, h = area.y + k - page.origin.y;
        if (u < 0 || u >= page.width || v < 0 || v >= page.depth || h < 0 || h >= page.height) return null;
        return page.at(u, h, v);
    }

    // A draft can extend into unsurveyed space. An observed obstruction or private cell cannot be ignored.
    Pos conflict(CampusPlan plan, Survey page) {
        for (int z = RING + 1; z >= area.z; z--) {
            Part row = z >= RING ? approach : area;
            for (int x = row.x; x < row.x + row.width; x++) {
                if (z == GATE && !entrance(x)) continue;
                for (int k = 0; k <= 2; k++) {
                    Cell cell = at(plan, page, x, z, k);
                    if (cell == null || cell == Cell.AIR) continue;
                    if (z >= RING && k == 0 ? CampusDeck.support(cell) : cell == target(x, z, k)) continue;
                    return world(plan, x, z, k);
                }
            }
        }
        return null;
    }

    // The first blocked stride and the unobserved strides are different states.
    final class Walk {

        final List<Part> path = new ArrayList<>();
        int blocked = -1, unseen;
        Pos problem;

        Walk(CampusLayout layout) {
            int x = east ? CampusWalk.Entry.F6.x : CampusWalk.Entry.D6.x;
            for (; x != gate; x += Integer.compare(gate, x)) add(layout, x, RING);
            for (int z = RING; z > area.z; z--) add(layout, gate, z);
        }

        private void add(CampusLayout layout, int x, int z) {
            Part pad = new Part(Kind.WALK, 4, area.level, 0, x, z, 2, 2, area.y, 1);
            path.add(pad);
            boolean missing = false;
            for (int v = z; v < z + 2; v++) for (int u = x; u < x + 2; u++) for (int k = 0; k <= 2; k++) {
                Cell cell = at(layout.plan, layout.page, u, v, k);
                if (cell == null) {
                    missing = true;
                    continue;
                }
                if (problem == null && (CampusLayout.protectedCell(cell) || k > 0 && cell != Cell.AIR))
                    problem = world(layout.plan, u, v, k);
            }
            if (missing) unseen++;
            if (blocked == -1 && (problem != null || layout.protectedArea(pad))) {
                blocked = path.size() - 1;
                if (problem == null) problem = world(layout.plan, x, z, 0);
            }
        }

        int end() {
            return blocked < 0 ? path.size() - 1 : blocked - 1;
        }
    }

    // <= 8 x 9 x 3 samples including the margin. Only the exact retained deck can reach this review.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill result = new Bill();
        boolean[] existing = new boolean[area.width * area.depth * 2];
        for (int z = RING + 1; z >= area.z - 1; z--)
            for (int x = area.x - 1; x <= area.x + area.width; x++) for (int k = 0; k <= 2; k++) {
                Pos p = world(wall.plan, x, z, k);
                int code = read.applyAsInt(p);
                if (compare && code != wall.snapshot(p)) return result.fail(Issue.RESCAN, p);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return result.fail(Issue.LOCK, p);
                if (z >= RING && entrance(x)) {
                    if (k == 0 && !CampusDeck.support(cell)) return result.fail(Issue.ANCHOR, p);
                    if (k != 0 && cell != Cell.AIR) return result.fail(Issue.HEIGHT, p);
                    continue;
                }
                if (!platform.meets(x, z, 1, 1) && !(z == GATE && entrance(x))) continue;
                if (cell == Cell.AIR) continue;
                Cell want = target(x, z, k);
                if (want != cell) return result.fail(want == Cell.AIR ? Issue.HEIGHT : Issue.FLOOR, p);
                existing[index(x, z, k)] = true;
            }
        for (Point p : wall.points) {
            if (existing[index(p.pos.x - wall.plan.west, p.pos.z - wall.plan.north, p.pos.y - area.y)]) result.done++;
            else {
                result.missing.add(p);
                if (p.target == Cell.GLASS) result.glass++;
                if (p.target == Cell.GLOW) result.lamps++;
            }
        }
        return result;
    }

    private int index(int x, int z, int k) {
        return ((z - area.z) * area.width + x - area.x) * 2 + k;
    }
}
