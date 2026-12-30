package com.gtie.forge;

import static com.gtie.forge.GalleryScene.CYAN;
import static com.gtie.forge.GalleryScene.DARK;
import static com.gtie.forge.GalleryScene.GOLD;
import static com.gtie.forge.GalleryScene.IVORY;
import static com.gtie.forge.GalleryScene.LIGHT;
import static com.gtie.forge.GalleryScene.STEEL;

import java.util.ArrayList;
import java.util.List;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** Player-height section of the workshop from the foot of the chosen stair. Boxes are preview symbols only. */
final class ServiceScene {

    static final int OUTPUT_LED = 0xffc04a;
    static final int RANGE = 9;
    final List<Box> boxes = new ArrayList<>();
    private final CampusService service;
    private final Route route;
    private int previous = -1;
    private CampusPassage.Result last;
    boolean shell;
    double x, z;
    int heading, generation;
    private double lift;

    boolean stairs() {
        return service.climbing();
    }

    ServiceScene(CampusService service) {
        this.service = service;
        this.route = service.route;
    }

    // Aim along the longest continuous line of checked pads near this gap.
    // The facades are design context. Only reviewed floor columns receive a tile.
    void crossing(CampusSpan span, int index) {
        if (index == previous) return;
        previous = index;
        generation++;
        boxes.clear();
        shell = span.rim != null;
        if (shell) {
            workshopShell(span, index);
            return;
        }
        CampusPlan plan = service.layout.plan;
        Pos at = span.pads.get(index).pos;
        Part inside = null;
        if (span.paving != null && index >= span.paving.walk) {
            for (Part room : service.layout.parts)
                if (room.level == 0 && room.room() && room.meets(at.x - plan.west, at.z - plan.north, 1, 1)) {
                    inside = room;
                    break;
                }
        }
        int[] lines = new int[4];
        for (CampusSpan.Pad pad : span.pads) {
            if (inside != null && !inside.meets(pad.pos.x - plan.west, pad.pos.z - plan.north, 1, 1)) continue;
            int dx = at.x - pad.pos.x, dz = at.z - pad.pos.z;
            int distance = Math.abs(dx) + Math.abs(dz);
            if (dx != 0 && dz != 0 || distance < 1 || distance > 5) continue;
            lines[direction(dx, dz)] |= 1 << (distance - 1);
        }
        int best = 0;
        for (int d = 0; d < 4; d++) {
            int length = Integer.numberOfTrailingZeros(~lines[d]);
            if (length > best) {
                best = length;
                heading = d;
            }
        }
        x = at.x - plan.west + .5 - (heading == CampusWalk.EAST ? best : heading == CampusWalk.WEST ? -best : 0);
        z = at.z - plan.north + .5 - (heading == CampusWalk.SOUTH ? best : heading == CampusWalk.NORTH ? -best : 0);
        for (Part room : service.layout.parts)
            if (room.level == 0 && room.bay != null && room.bay.frontage() && room.room() && room != inside)
                frontage(room);
        if (inside != null) workshop(inside);
        for (int i = 0; i < span.pads.size(); i++) {
            CampusSpan.Pad pad = span.pads.get(i);
            int u = pad.pos.x - plan.west, v = pad.pos.z - plan.north;
            if (Math.abs(u - x) > RANGE || Math.abs(v - z) > RANGE) continue;
            Branch group = span.paving != null && i >= span.paving.walk ? Branch.EXTRA : span.pair.branch(i);
            int color = i == index ? JointScene.PLACEMENT
                : !span.bill.missing(i) ? 0x54877d
                    : group == Branch.LINK || group == Branch.EXTRA ? IVORY
                        : group == Branch.OVERLAP ? 0x5cb6d1 : STEEL;
            box(DARK, u, v, 1, 1, -1, -.06);
            box(color, u + .025, v + .025, .95, .95, -.06, 0);
            if (i == index) box(LIGHT, u + .28, v + .28, .44, .44, 0, .025);
        }
    }

    // Sight the facade straight on from outside so even a corner column is visible.
    // For the infill, stand just under the cap and look along the longer aisle.
    private void workshopShell(CampusSpan span, int index) {
        CampusPlan plan = service.layout.plan;
        Part room = span.rim.room;
        Pos at = span.pads.get(index).pos;
        int u = at.x - plan.west, v = at.z - plan.north;
        boolean cap = span.rim.infill(index);
        if (cap) {
            heading = room.width >= room.depth ? (u - room.x < room.width / 2 ? CampusWalk.WEST : CampusWalk.EAST)
                : (v - room.z < room.depth / 2 ? CampusWalk.NORTH : CampusWalk.SOUTH);
        } else {
            heading = u == room.x ? CampusWalk.EAST
                : u == room.x + room.width - 1 ? CampusWalk.WEST : v == room.z ? CampusWalk.SOUTH : CampusWalk.NORTH;
        }
        double distance = cap ? Math.min(2.5, Math.max(room.width, room.depth) / 2.0 - 1) : 5;
        x = u + .5 + (heading == CampusWalk.WEST ? distance : heading == CampusWalk.EAST ? -distance : 0);
        z = v + .5 + (heading == CampusWalk.NORTH ? distance : heading == CampusWalk.SOUTH ? -distance : 0);
        lift = Math.max(0, at.y - room.y - (cap ? 3 : 2));
        int tint = CampusRenderer.color(room);
        for (int i = 0; i < span.pads.size(); i++) {
            CampusSpan.Pad pad = span.pads.get(i);
            int a = pad.pos.x - plan.west, b = pad.pos.z - plan.north, h = pad.pos.y - room.y - 1;
            if (Math.abs(a - x) > RANGE || Math.abs(b - z) > RANGE || h < lift - 1 || h > lift + 4) continue;
            if (i >= span.rim.group.start && !span.rim.contains(i)) continue;
            if (i < span.rim.group.start) {
                box(DARK, a, b, 1, 1, -1, -.06);
                box(
                    pad.target == Cell.CYAN ? CYAN : pad.target == Cell.GLOW ? LIGHT : STEEL,
                    a + .025,
                    b + .025,
                    .95,
                    .95,
                    -.06,
                    0);
                continue;
            }
            boolean glass = pad.target == Cell.GLASS;
            int rgb = i == index ? JointScene.PLACEMENT
                : !span.bill.missing(i) ? 0x54877d
                    : glass ? GalleryScene.GLASS
                        : pad.target == Cell.GLOW ? LIGHT : pad.target == Cell.QUARTZ ? IVORY : tint;
            box(rgb, a + .012, b + .012, .976, .976, h + .012, h + .988);
            if (span.rim.infill(i)) {
                // The underside is the visible face. Keep it clear of the window rails.
                if (i == index) box(JointScene.PLACEMENT, a, b, 1, 1, h - .035, h + .04);
            } else if (i == index || glass) {
                int rail = i == index ? LIGHT : DARK;
                box(rail, a, b, 1, 1, h, h + .065);
                box(rail, a, b, 1, 1, h + .935, h + 1);
            }
        }
    }

    static boolean onFloor(Route route) {
        return route.cover >= 0 && route.index >= route.firstFloorStep();
    }

    private static int direction(int dx, int dz) {
        return dx > 0 ? CampusWalk.EAST : dx < 0 ? CampusWalk.WEST : dz > 0 ? CampusWalk.SOUTH : CampusWalk.NORTH;
    }

    void update() {
        if (previous == route.index && last == route.inspection) return;
        last = route.inspection;
        previous = route.index;
        generation++;
        boxes.clear();
        if (!onFloor(route)) return;
        Part here = route.current();
        x = here.x + 1;
        z = here.z + here.depth * .5;
        if (stairs()) {
            lift = here.y - service.floor;
            int next = route.index + (route.returning ? -1 : 1);
            if (next >= 0 && next < route.path.size()) {
                Part to = route.path.get(next).part;
                heading = direction(to.x - here.x, to.z - here.z);
            } else
                heading = route.index == 0 ? direction(-service.approach.dx, -service.approach.dz) : CampusWalk.NORTH;
            if (route.arrived() && route.index == route.path.size() - 1) {
                boxes.addAll(new GalleryScene(route.gallery()).boxes);
            } else {
                stairway();
                avenue();
                survey();
            }
            obstacle(last);
            return;
        }
        if (route.index < route.path.size() - 1) {
            Part next = route.path.get(route.index + 1).part;
            heading = direction(next.x - here.x, next.z - here.z);
        } else if (route.reached) {
            Machine target = service.target();
            ForgeDirection d = service.face();
            x = target.x + .5 + d.offsetX * 2;
            z = target.z + .5 + d.offsetZ * 2;
            heading = direction(-d.offsetX, -d.offsetZ);
        } else heading = route.entry == CampusWalk.Entry.D6 ? CampusWalk.EAST : CampusWalk.WEST;
        passage();
        if (service.approach != null) avenue();
        survey();
        if (route.direct != null) obstacle(route.direct.inspection);
        obstacle(last);
    }

    // Red inset marks the measured obstruction, without inventing its block type or drawing a gap as solid.
    private void obstacle(CampusPassage.Result result) {
        if (result == null || result.state != CampusPassage.State.BLOCKED) return;
        int left = result.point.x - service.layout.plan.west, north = result.point.z - service.layout.plan.north;
        if (Math.abs(left - x) > RANGE || Math.abs(north - z) > RANGE) return;
        int low = result.point.y - service.floor - 1;
        box(0xe45344, left + .03, north + .03, .94, .94, low + .02, low + .98);
    }

    private void box(int rgb, double left, double north, double w, double d, double low, double high) {
        boxes.add(new Box(rgb, left, low - lift, north, left + w, high - lift, north + d));
    }

    private void stairway() {
        for (int i = 0; i < route.path.size(); i++) {
            Step step = route.path.get(i);
            Part p = step.part;
            if (Math.abs(p.x + 1 - x) > RANGE || Math.abs(p.z + 1 - z) > RANGE) continue;
            double high = p.y - service.floor;
            int stripe = step.unknown ? GOLD : CYAN;
            if (p.depth == 1) {
                // Each rising block is two half-treads. Flat rows keep a single top.
                Part previous = route.path.get(i - 1).part;
                boolean south = previous.z < p.z;
                boolean rise = previous.y < p.y;
                for (int j = 0; j < 2; j++) {
                    double at = p.z + j * .5;
                    double h = high - (rise && (j == 0) == south ? .5 : 0);
                    box(STEEL, p.x, at, 2, .5, high - 1, h);
                    box(IVORY, p.x + .04, at + .01, 1.92, .48, h - .09, h + .01);
                    box(stripe, p.x + .09, at + (south ? .01 : .43), 1.82, .06, h + .01, h + .02);
                }
                for (double rail : new double[] { p.x - .08, p.x + 2 }) {
                    box(DARK, rail, p.z + .42, .08, .13, high - .6, high + .93);
                    box(CYAN, rail, p.z, .08, 1, high + .9, high + .99);
                }
            } else {
                box(STEEL, p.x, p.z, p.width, p.depth, high - .38, high - .04);
                box(0x6c8691, p.x + .02, p.z + .02, p.width - .04, p.depth - .04, high - .04, high);
                box(stripe, p.x + .87, p.z + .87, .26, .26, high, high + .025);
                if (p.z == 91) {
                    box(GalleryScene.GLASS, p.x, 92.92, 2, .08, high + .05, high + .95);
                    box(LIGHT, p.x, 92.92, 2, .08, high + .95, high + 1.04);
                }
            }
        }
        Part h = route.hatch;
        if (Math.abs(h.x - x) > RANGE || Math.abs(h.z - z) > RANGE) return;
        int rise = service.layout.floors.get(service.level).y - service.floor;
        // Mark the two open shafts without drawing a floor across either aperture.
        for (int height : new int[] { 0, rise }) {
            for (int i = 0; i <= 1; i++) {
                box(GOLD, h.x, h.z + 1.9 * i, 2, .1, height - .1, height + .05);
                box(GOLD, h.x + 1.9 * i, h.z, .1, 2, height - .1, height + .05);
            }
        }
        int left = h.x == 57 ? 51 : 87;
        for (int dx : new int[] { 0, 3, 6 }) {
            double a = left + dx - .1;
            box(STEEL, a, 93, .20, .25, -1, rise + 2.8);
            box(LIGHT, a + .04, 92.98, .12, .04, .5, rise + 2.55);
        }
        box(IVORY, left - .1, 92.95, 6.2, .35, rise + 2.6, rise + 2.92);
    }

    private void passage() {
        for (int i = route.firstFloorStep(); i < route.path.size(); i++) {
            Step step = route.path.get(i);
            Part p = step.part;
            if (Math.abs(p.x + 1 - x) > RANGE || Math.abs(p.z + 1 - z) > RANGE) continue;
            box(STEEL, p.x, p.z, 2, 2, -.38, -.04);
            box(0x72909c, p.x + .04, p.z + .04, 1.92, 1.92, -.04, 0);
            int stripe = step.unknown ? GOLD : CYAN;
            box(stripe, p.x + .88, p.z + .88, .24, .24, 0, .024);
        }
        Part h = route.hatch;
        if (Math.abs(h.x + 1 - x) <= RANGE && Math.abs(h.z + 1 - z) <= RANGE) {
            box(DARK, h.x + .15, h.z + .15, 1.7, 1.7, 0, .03);
            for (int i = 0; i < 2; i++) {
                box(GOLD, h.x + .2, h.z + .2 + 1.49 * i, 1.6, .11, .03, .05);
                box(GOLD, h.x + .2 + 1.49 * i, h.z + .31, .11, 1.38, .03, .05);
                box(IVORY, h.x + .36 + .67 * i, h.z + .36, .61, 1.28, .03, .06);
                box(DARK, h.x + .5 + .67 * i, h.z + .87, .33, .26, .06, .08);
            }
        }
        // Service platform at the lower landing. Leave both ends open for the two-wide approach.
        for (int i = h.x - 2; i < h.x + 4; i++) {
            if (Math.abs(i - x) > RANGE || Math.abs(h.z - z) > RANGE) continue;
            Part edge = new Part(CampusLayout.Kind.WALK, 4, 0, 0, i, h.z - 1, 1, 4, service.floor + 1, 2);
            if (service.layout.protectedArea(edge) || service.layout.review(edge).solid > 0) continue;
            box(DARK, i, h.z - 1, 1, 4, -.55, -.12);
            box(0x597282, i + .025, h.z - .98, .95, 3.96, -.12, -.05);
            for (int lane = 0; lane < 2; lane++) {
                double side = h.z - .80 + lane * 3.5;
                box(STEEL, i, side, 1, .1, -.05, .12);
                box(CYAN, i + .08, side, .84, .1, .12, .15);
            }
        }
        // The south edge of the atrium is outside the maintenance path.
        if (z >= 84 && z <= 83 + RANGE) {
            int height = service.layout.floors.get(0).height;
            for (int i = 60; i < 84; i++) {
                if (Math.abs(i - x) > RANGE) continue;
                Part rail = new Part(CampusLayout.Kind.WALK, 4, 0, 0, i, 83, 1, 1, service.floor + 1, 2);
                if (service.layout.protectedArea(rail) || service.layout.review(rail).solid > 0) continue;
                box(DARK, i, 83.72, 1, .28, -.28, .20);
                box(STEEL, i, 83.79, 1, .11, .5, .6);
                box(CYAN, i, 83.78, 1, .14, .98, 1.08);
                if (i % 3 == 0) {
                    box(IVORY, i, 83.74, .19, .24, 0, 1.1);
                    if (height >= 4) {
                        box(STEEL, i, 83.78, .16, .2, 1, 2.9);
                        box(LIGHT, i, 83.72, .22, .28, 1.75, 2.38);
                    }
                }
            }
        }
    }

    // Design context only. Put the facade outside the last floor tile so it cannot hide a target.
    private void workshop(Part room) {
        double high = Math.min(5, room.height);
        int lamp = CampusRenderer.light(room);
        int wall = CampusRenderer.color(room);
        int door = CampusAvenue.opening(room);
        boolean left = room.bay.id == 30;
        for (int side = 0; side < 4; side++) {
            boolean along = side < 2;
            boolean front = !along && (side == 3) == left;
            double u = room.x + (side == 3 ? room.width : 0), v = room.z + (side == 1 ? room.depth : 0);
            for (int i = 0; i < (along ? room.width : room.depth); i++) {
                double a = u + (along ? i : 0), b = v + (along ? 0 : i);
                if (Math.abs(a - x) > RANGE || Math.abs(b - z) > RANGE) continue;
                double w = along ? 1 : .04, d = along ? .04 : 1;
                boolean open = front && (b == door - 1 || b == door);
                boolean rib = i % 4 == 0 || i == (along ? room.width : room.depth) - 1;
                if (!open) {
                    box(rib ? DARK : wall, a, b, w, d, 0, high);
                    if (!rib && room.roomData()
                        .glass(i * 4 / (along ? room.width : room.depth)))
                        box(GalleryScene.GLASS, a - .025, b - .025, w + .05, d + .05, .6, high - .6);
                    box(STEEL, a - .04, b - .04, w + .08, d + .08, 0, .18);
                }
                box(open ? GOLD : lamp, a - .05, b - .05, w + .1, d + .1, high - .38, high - .24);
            }
        }
    }

    // Same quarter panels and palette as the street, leaving the two opening cells clear.
    private void frontage(Part room) {
        int edge = CampusAvenue.wall(room);
        if (Math.abs(edge - x) > RANGE) return;
        int door = CampusAvenue.opening(room);
        int lamp = CampusRenderer.light(room);
        double high = Math.min(6, room.height);
        for (int i = 0; i < room.depth; i++) {
            int row = room.z + i;
            if (Math.abs(row - z) > RANGE) continue;
            boolean open = door >= 0 && (row == door - 1 || row == door);
            box(CampusRenderer.color(room), edge - .025, row, .05, 1, open ? 2 : 0, high);
            box(DARK, edge - .04, row, .08, 1, high * .82, high * .96);
            box(lamp, edge - .06, row, .12, 1, high * .86, high * .90);
            if (open) {
                box(lamp, edge - .09, row, .18, 1, 2, 2.13);
                box(GOLD, edge - .12, row, .24, 1, .01, .04);
                continue;
            }
            int panel = i * 4 / room.depth;
            double sill = room.roomData()
                .glass(panel) ? .15 : .43;
            box(STEEL, edge - .04, row, .08, 1, 0, .24);
            box(GalleryScene.GLASS, edge - .05, row, .10, 1, high * sill, high * .78);
            box(0x97deea, edge - .06, row, .12, 1, high * .67, high * .72);
            if (i == 0 || panel != (i - 1) * 4 / room.depth || row == door + 1)
                box(IVORY, edge - .08, row, .16, .15, 0, high);
            if (room.roomData()
                .planted()) {
                box(DARK, edge - .15, row + .1, .3, .8, .05, .33);
                box(GalleryScene.LEAF, edge - .13, row + .12, .26, .76, .33, .6);
                box(GalleryScene.LIME, edge - .1, row + .27, .2, .38, .56, .75);
            }
        }
    }

    // Match the doorway, the two reflecting pools and the clear five-wide central arch.
    private void avenue() {
        if (z < 94 - RANGE) return;
        CampusApproach approach = service.approach;
        Part room = approach.room;
        Part door = approach.threshold(1);
        if (approach.transverse && Math.abs(door.x - x) <= RANGE && Math.abs(door.z - z) <= RANGE) {
            for (int a = room.x; a < room.x + room.width; a++) {
                if (Math.abs(a - x) > RANGE) continue;
                boolean open = a == door.x || a == door.x + 1;
                box(CampusRenderer.color(room), a, room.z, 1, .25, open ? 2 : 0, room.height);
                box(open ? CYAN : IVORY, a, room.z - .03, 1, .1, 2, 2.23);
            }
        }
        for (int row = Math.max(96, (int) z - RANGE); row <= Math.min(143, (int) z + RANGE); row++) {
            Part lane = new Part(CampusLayout.Kind.WAY, 7, 0, 0, 70, row, 5, 1, service.floor + 1, 2);
            if (service.layout.protectedArea(lane) || service.layout.review(lane).solid > 0) continue;
            box(0x48606a, 70, row, 5, 1, -.31, -.07);
            if (row % 3 == 0) box(IVORY, 72.43, row, .14, .9, -.07, -.06);
            for (int side = 70; side <= 74; side += 4) {
                box(STEEL, side, row, 1, 1, -.12, -.06);
                box(row % 4 == 0 ? CYAN : GOLD, side + .45, row, .10, 1, -.06, -.05);
            }
        }
        for (Part p : service.layout.parts) {
            if (p.level == 0 && p.bay != null && p.bay.frontage() && p.room()) frontage(p);
            if (p.kind != CampusLayout.Kind.POND || p.level != 0 || p.district != 7) continue;
            int i = p.x;
            if (z < 98 - RANGE || z > 116 + RANGE || x < i - RANGE || x > i + 14 + RANGE) continue;
            box(STEEL, i, 98, 14, 18, -.4, .12);
            box(0x247b98, i + .25, 98.25, 13.5, 17.5, .12, .14);
            double rim = i == 52 ? i + 13.5 : i;
            for (int n = 0; n < 6; n++) {
                int row = 99 + 3 * n;
                box(CYAN, i + .55, row, 12.9, .11, .14, .16);
                box(DARK, rim, row, .5, .55, 0, 1.35);
                box(LIGHT, rim + .05, row + .05, .4, .45, 1.35, 1.69);
                box(GalleryScene.LEAF, rim, row + .65, .5, 2, .12, .58);
                box(GalleryScene.LIME, rim + .06, row + .91, .38, 1.23, .58, .82);
            }
        }
        if (Math.abs(z - 95) <= RANGE && service.layout.floors.get(0).height >= 4) {
            Part arch = new Part(CampusLayout.Kind.WAY, 7, 0, 0, 68, 94, 9, 2, service.floor + 1, 3);
            if (service.layout.protectedArea(arch) || service.layout.review(arch).solid != 0) return;
            for (int side : new int[] { 68, 75 }) {
                box(IVORY, side, 94, 2, 2, 0, 2.8);
                box(STEEL, side + .32, 93.96, 1.36, 2.08, .17, 2.6);
                box(CYAN, side + .9, 93.94, .2, 2.12, .25, 2.45);
            }
            box(STEEL, 68, 94, 9, 2, 2.58, 3);
            for (int i = 0; i < 9; i++) {
                box(i % 2 == 0 ? IVORY : DARK, 68 + i, 93.91, .95, 2.18, 2.88, 3);
                box(i % 2 == 0 ? GOLD : STEEL, 68 + i, 93.91, .95, 2.18, 2.58, 2.73);
            }
            box(LIGHT, 70, 93.96, 5, 2.08, 2.48, 2.58);
        }
    }

    private void survey() {
        Survey page = service.layout.page;
        int ox = page.origin.x - service.layout.plan.west, oz = page.origin.z - service.layout.plan.north;
        int y0 = service.floor + 1 - page.origin.y;
        for (int dz = Math.max(0, (int) z - RANGE - oz); dz < Math.min(page.depth, (int) z + RANGE + 1 - oz); dz++)
            for (int dx = Math.max(0, (int) x - RANGE - ox); dx
                < Math.min(page.width, (int) x + RANGE + 1 - ox); dx++) {
                    int a = ox + dx, b = oz + dz;
                    int district = CampusLayout.district(a, b);
                    if (district != 4 && (service.approach == null || district != 7)) continue;
                    if (y0 > 0 && y0 <= page.height) {
                        Cell base = page.at(dx, y0 - 1, dz);
                        if (base != Cell.AIR && !CampusLayout.protectedCell(base))
                            box(0x597282, a + .012, b + .012, .976, .976, -.6, -.01);
                    }
                    for (int dy = 0; dy < 2; dy++) {
                        if (y0 + dy < 0 || y0 + dy >= page.height) continue;
                        Cell c = page.at(dx, y0 + dy, dz);
                        if (c == Cell.AIR) continue;
                        boolean blocked = route.stop != null && route.stop.meets(a, b, 1, 1);
                        if (dy == 0 && MachineFaces.present(page.code(dx, y0, dz))) {
                            machine(a, b, blocked);
                        } else {
                            int color = blocked ? 0xe45344 : CampusLayout.protectedCell(c) ? 0x946254 : 0x597282;
                            box(color, a, b, 1, 1, dy, dy + 1);
                        }
                    }
                }
    }

    private void machine(int a, int b, boolean blocked) {
        Machine target = service.target();
        boolean selected = target != null && a == target.x && b == target.z;
        box(STEEL, a, b, 1, 1, 0, 1);
        box(blocked ? 0xe45344 : selected ? IVORY : 0x93adba, a - .005, b - .005, 1.01, 1.01, .1, .92);
        if (!selected) return;
        box(DARK, a - .01, b - .01, 1.02, 1.02, .85, .94);
        for (int i = 0; i < 4; i++) box(0x799099, a + .15 + i * .2, b + .12, .09, .76, 1, 1.008);
        ForgeDirection d = service.face();
        if (d.offsetY != 0) return;
        int tint = service.outlet ? OUTPUT_LED : CYAN;
        face(a, b, d, DARK, .8, .17, .86, .014);
        face(a, b, d, tint, .68, .23, .79, .022);
        face(a, b, d, STEEL, .54, .30, .72, .03);
        if (service.outlet) face(a, b, d, DARK, .38, .35, .66, .04);
        else for (int i = 0; i < 3; i++) face(a, b, d, LIGHT, .38, .35 + i * .12, .41 + i * .12, .04);
    }

    private void face(int a, int b, ForgeDirection d, int color, double width, double bottom, double top,
        double relief) {
        double middleX = a + .5 + d.offsetX * (.5 + relief * .5), middleZ = b + .5 + d.offsetZ * (.5 + relief * .5);
        double w = d.offsetX == 0 ? width : relief, depth = d.offsetZ == 0 ? width : relief;
        box(color, middleX - w * .5, middleZ - depth * .5, w, depth, bottom, top);
    }
}
