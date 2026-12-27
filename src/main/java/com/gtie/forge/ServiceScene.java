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
    double x, z;
    int heading;

    ServiceScene(CampusService service) {
        this.service = service;
        this.route = service.route;
    }

    static boolean onFloor(Route route) {
        return route.cover >= 0 && route.index >= route.cover - 2;
    }

    private static int direction(int dx, int dz) {
        return dx > 0 ? CampusWalk.EAST : dx < 0 ? CampusWalk.WEST : dz > 0 ? CampusWalk.SOUTH : CampusWalk.NORTH;
    }

    void update() {
        if (previous == route.index) return;
        previous = route.index;
        boxes.clear();
        if (!onFloor(route)) return;
        Part here = route.current();
        x = here.x + 1;
        z = here.z + 1;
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
        survey();
    }

    private void box(int rgb, double left, double north, double w, double d, double low, double high) {
        boxes.add(new Box(rgb, left, low, north, left + w, high, north + d));
    }

    private void passage() {
        for (int i = route.cover - 2; i < route.path.size(); i++) {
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

    private void survey() {
        Survey page = service.layout.page;
        int ox = page.origin.x - service.layout.plan.west, oz = page.origin.z - service.layout.plan.north;
        int y0 = service.floor + 1 - page.origin.y;
        for (int dz = Math.max(0, (int) z - RANGE - oz); dz < Math.min(page.depth, (int) z + RANGE + 1 - oz); dz++)
            for (int dx = Math.max(0, (int) x - RANGE - ox); dx
                < Math.min(page.width, (int) x + RANGE + 1 - ox); dx++) {
                    int a = ox + dx, b = oz + dz;
                    if (CampusLayout.district(a, b) != 4) continue;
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
