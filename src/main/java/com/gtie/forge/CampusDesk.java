package com.gtie.forge;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusWorkshopWalk.Step;
import com.gtie.forge.Survey.Cell;

/** One saved wall console. Keep the approved approaches fixed during construction. */
final class CampusDesk {

    final int west, east, span, top;
    final PlatformDraft frame;
    private final Set<Pos> approach = new LinkedHashSet<>();
    private final List<List<Pos>> paths = new ArrayList<>(2);
    // Client display preference only. Both complete approaches and every target are checked in fixed order.
    int first;
    private Issue fault = Issue.CLEAR;
    private Pos problem;

    static boolean available(Part room, int side) {
        return CampusThreshold.available(room) && CampusBench.fits(room)
            && side >= 0
            && side < 2
            && (room.roomData().benches & 1 << side) != 0;
    }

    CampusDesk(CampusPlan plan, Survey page, Part room, Choice choice, List<Point> points) {
        int inward = room.bay.id == 30 ? -1 : 1;
        int x = plan.west + CampusAvenue.insideX(room);
        int street = x - inward;
        int rear = x + inward * (room.width - 3);
        west = Math.min(street, rear);
        east = Math.max(street, rear);
        int z = plan.north + room.z;
        top = room.y + Math.min(room.height - 1, CampusFacade.BAND);
        span = CampusBench.span(room);
        int left = plan.west + room.x + CampusBench.left(room);
        int row = z + (choice.phase == 0 ? 2 : room.depth - 3);
        // A masonry base, glass inserts and two light blocks. The meter faces are only part of the preview.
        for (int rise = 1; rise <= 2; rise++) for (int i = 0; i < span; i++) {
            Cell target = rise == 1 ? choice.material.cell : i == 0 || i == span - 1 ? Cell.GLOW : Cell.GLASS;
            points.add(new Point(new Pos(plan.dimension, left + i, room.y + rise, row), target, Issue.FLOOR));
        }
        Pos o = page.origin;
        frame = west >= o.x && east < o.x + page.width
            && z > o.z
            && z + room.depth < o.z + page.depth
            && room.y >= o.y
            && top < o.y + page.height
                ? PlatformDraft.local(page, left - o.x, room.y + 1 - o.y, row - o.z, span, 1)
                    .withFinish(choice.material)
                : null;
        if (frame == null) return;
        CampusLayout layout = CampusLayout.workshops(plan, page);
        for (Part p : layout.parts) {
            if (!p.room() || p.level != 0 || p.bay == null || p.bay.id != choice.bay || p.slot != choice.slot) continue;
            if (p.low) {
                fault = Issue.HEIGHT;
                return;
            }
            CampusThreshold door = new CampusThreshold(new CampusPanels(layout, p, 0));
            for (int lane = 0; lane < 2; lane++) {
                CampusWorkshopWalk walk = new CampusWorkshopWalk(door, lane, null, p.roomData().benches, choice.phase);
                List<Pos> path = new ArrayList<>(walk.path.size());
                for (Step step : walk.path) {
                    if (step.issue != Issue.CLEAR) {
                        fault = step.issue;
                        problem = at(step.floor, step.rise);
                        return;
                    }
                    path.add(step.floor);
                    approach.add(step.floor);
                }
                if (!walk.reached()) {
                    fault = Issue.HEIGHT;
                    problem = walk.desk;
                    return;
                }
                paths.add(path);
            }
            return;
        }
        fault = Issue.LOCK;
    }

    int steps(int lane) {
        return paths.get(lane)
            .size() - 1;
    }

    Pos floor(int lane, int step) {
        return paths.get(lane)
            .get(step);
    }

    private static Pos at(Pos p, int rise) {
        return new Pos(p.dimension, p.x, p.y + rise, p.z);
    }

    Bill review(CampusFacade wall, SiteReservations sites, ToIntFunction<Pos> read) {
        for (int x = west; x <= east; x++) for (int z = wall.z - 1; z <= wall.z + wall.room.depth; z++)
            if (sites.contains(wall.plan.dimension, x, z)) return new Bill().fail(Issue.LOCK, null);
        return inspect(wall, read, true);
    }

    // Both paths share one set of floor columns. 17 x 18 inside + 6 at the door, three reads each.
    // The desk and one-block safety margin need at most another 6 x 3 x 4 reads. Four 256-cell slices.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        if (fault != Issue.CLEAR) return bill.fail(fault, problem);
        if (approach.size() > 312) return bill.fail(Issue.MARGIN, null);
        for (Pos floor : approach) {
            for (int rise = 0; rise <= 2; rise++) {
                Pos pos = at(floor, rise);
                int code = read.applyAsInt(pos);
                if (compare && code != wall.snapshot(pos)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
                if (rise == 0 && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                if (rise > 0 && cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
            }
        }
        Pos base = wall.points.get(0).pos;
        boolean[] installed = new boolean[wall.points.size()];
        for (int i = -1; i <= span; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 2; k++) {
            Pos pos = new Pos(base.dimension, base.x + i, base.y + k, base.z + j);
            int code = read.applyAsInt(pos);
            if (compare && code != wall.snapshot(pos)) return bill.fail(Issue.RESCAN, null);
            Cell cell = Survey.type(code);
            if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
            if (j != 0 || i < 0 || i >= span || k == 2) continue;
            if (k < 0) {
                if (!CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                continue;
            }
            int index = k * span + i;
            if (cell == wall.points.get(index).target) installed[index] = true;
            else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
        }
        for (int n = 0; n < installed.length; n++) {
            int i = (first + n) % installed.length;
            if (installed[i]) bill.done++;
            else {
                Point point = wall.points.get(i);
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }
}
