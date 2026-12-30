package com.gtie.forge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusWorkshopWalk.Step;
import com.gtie.forge.Survey.Cell;

/** Saved wall consoles. Keep the reviewed approaches fixed throughout manual construction. */
final class CampusDesk {

    final int west, east, span, top;
    final PlatformDraft frame;
    static final int REAR = 4;
    private static final int MARGIN = -1, SUPPORT = -2, CLEARANCE = -3;
    private final Map<Pos, Integer> checks = new LinkedHashMap<>();
    private final List<List<Pos>> paths = new ArrayList<>();
    final boolean both, rack;
    final List<Stage> stages = new ArrayList<>(4);

    // A table spans at most two chunks. Keep the two walls separate even in the same chunk.
    static final class Stage {

        final int side, sector;
        final List<Point> points = new ArrayList<>(8);

        Stage(int side, int sector) {
            this.side = side;
            this.sector = sector;
        }

        int pending(Bill bill) {
            int count = 0;
            for (Point p : points) if (bill.missing.contains(p)) count++;
            return count;
        }
    }

    Stage stage(Point point) {
        for (Stage stage : stages) if (stage.points.contains(point)) return stage;
        throw new IllegalArgumentException("Not part of this workshop");
    }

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
        rack = choice.section == CampusFacade.Section.RACK;
        span = rack ? CampusRack.span(room) : CampusBench.span(room);
        int left = plan.west + room.x + (rack ? CampusRack.left(room) : CampusBench.left(room));
        both = choice.section == CampusFacade.Section.DESKS;
        for (int side = choice.phase; side <= (both ? 1 : choice.phase); side++) {
            int row = z + (side == 0 ? 2 : room.depth - 3);
            for (int rise = 1; rise <= 2; rise++) for (int i = 0; i < span; i++) {
                Cell target = rack ? CampusRack.target(choice.material, span, i, rise)
                    : rise == 1 ? choice.material.cell : i == 0 || i == span - 1 ? Cell.GLOW : Cell.GLASS;
                Point point = new Point(new Pos(plan.dimension, left + i, room.y + rise, row), target, Issue.FLOOR);
                points.add(point);
                int sector = plan.sector(point.pos.x, row);
                Stage group = null;
                for (Stage s : stages) if (s.side == side && s.sector == sector) group = s;
                if (group == null) {
                    group = new Stage(side, sector);
                    stages.add(group);
                }
                group.points.add(point);
            }
        }
        Pos o = page.origin;
        frame = west >= o.x && east < o.x + page.width
            && z > o.z
            && z + room.depth < o.z + page.depth
            && room.y >= o.y
            && top < o.y + page.height
                ? PlatformDraft.local(page, left - o.x, room.y + 1 - o.y, points.get(0).pos.z - o.z, span, 1)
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
            // Routes 0 and 1 always go to the selected piece. Also check the rear
            // aisle and retained stations when shelving is being built.
            for (int route = 0; route < (rack ? 8 : both ? 6 : 2); route++) {
                boolean toRack = rack && route < 2;
                int destination;
                if (rack && !toRack) {
                    destination = route < 4 ? -1 : (route - 4) / 2;
                    if (destination >= 0 && (p.roomData().benches & (1 << destination)) == 0) continue;
                } else destination = !both ? choice.phase : route < REAR ? route / 2 : -1;
                CampusWorkshopWalk walk = new CampusWorkshopWalk(
                    door,
                    route % 2,
                    null,
                    p.roomData().benches,
                    destination,
                    p.roomData().rack,
                    toRack);
                List<Pos> path = new ArrayList<>(walk.path.size());
                for (Step step : walk.path) {
                    if (step.issue != Issue.CLEAR) {
                        fault = step.issue;
                        problem = at(step.floor, step.rise);
                        return;
                    }
                    path.add(step.floor);
                    checks.put(step.floor, SUPPORT);
                    checks.put(at(step.floor, 1), CLEARANCE);
                    checks.put(at(step.floor, 2), CLEARANCE);
                }
                if (!walk.reached()) {
                    fault = Issue.HEIGHT;
                    problem = walk.desk;
                    return;
                }
                paths.add(path);
            }
            // Add rims last. A shared path must keep its stronger support or headroom test.
            for (int start = 0; start < points.size(); start += 2 * span) {
                Pos base = points.get(start).pos;
                for (int i = -1; i <= span; i++) for (int j = -1; j <= 1; j++) for (int k = -1; k <= 2; k++) {
                    Pos pos = new Pos(plan.dimension, base.x + i, base.y + k, base.z + j);
                    if (j != 0 || i < 0 || i >= span || k == 2) checks.putIfAbsent(pos, MARGIN);
                    else if (k < 0) checks.put(pos, SUPPORT);
                    else {
                        Integer prior = checks.put(pos, start + k * span + i);
                        if (prior != null && prior != MARGIN) {
                            fault = Issue.FLOOR;
                            problem = pos;
                            return;
                        }
                    }
                }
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

    // The shared entrance, path intersections and overlapping margins cost one sample per position.
    // Reject oversized geometry before any reads. Four reserved 256-cell slices cover the final review.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        if (fault != Issue.CLEAR) return bill.fail(fault, problem);
        if (frame == null || checks.size() > 1024) return bill.fail(Issue.MARGIN, null);
        boolean[] installed = new boolean[wall.points.size()];
        for (Map.Entry<Pos, Integer> check : checks.entrySet()) {
            Pos pos = check.getKey();
            int code = read.applyAsInt(pos);
            if (compare && code != wall.snapshot(pos)) return bill.fail(Issue.RESCAN, null);
            Cell cell = Survey.type(code);
            if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
            int role = check.getValue();
            if (role == SUPPORT && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
            if (role == CLEARANCE && cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
            if (role < 0) continue;
            if (cell == wall.points.get(role).target) {
                installed[role] = true;
                bill.done++;
            } else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
        }
        // Local cursor changes only the work order. Complete its sector, then its wall, then the other wall.
        Stage selected = stage(wall.points.get(first));
        for (int priority = 0; priority < (both ? 3 : 1); priority++) {
            for (int n = 0; n < installed.length; n++) {
                int i = (first + n) % installed.length;
                if (installed[i]) continue;
                Point point = wall.points.get(i);
                if (both) {
                    Stage group = stage(point);
                    if (priority != (group == selected ? 0 : group.side == selected.side ? 1 : 2)) continue;
                }
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }

    // An occluded far wall must still stop a guide, so filter only after the full inspection.
    Bill visible(Bill full) {
        if (!both || full.issue != Issue.CLEAR || full.missing.isEmpty()) return full;
        Stage stage = stage(full.missing.get(0));
        Bill part = new Bill();
        for (Point p : full.missing) if (stage.points.contains(p)) {
            part.missing.add(p);
            if (p.target == Cell.GLASS) part.glass++;
            if (p.target == Cell.GLOW) part.lamps++;
        }
        part.done = stage.points.size() - part.missing.size();
        return part;
    }
}
