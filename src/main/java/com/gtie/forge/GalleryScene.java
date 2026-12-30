package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;

/**
 * Cutaway of one named floor. All vertical offsets are relative to the walk surface.
 * The crane, pipe racks, display and water are visual design references only.
 */
final class GalleryScene {

    static final int IVORY = 0xe2eee9, STEEL = 0x455a68, DARK = 0x192f40, GLASS = 0x488caa, CYAN = 0x60f5f5,
        BLUE = 0x2975a3, GOLD = 0xffb42e, LIGHT = 0xffe5a3, BRICK = 0x994a38, COPPER = 0xc46a3a, LEAF = 0x439851,
        LIME = 0x8bcf5e;

    static final class Box {

        final int color;
        final double x0, y0, z0, x1, y1, z1;

        Box(int color, double x0, double y0, double z0, double x1, double y1, double z1) {
            this.color = color;
            this.x0 = x0;
            this.y0 = y0;
            this.z0 = z0;
            this.x1 = x1;
            this.y1 = y1;
            this.z1 = z1;
        }
    }

    final List<Box> boxes = new ArrayList<>(1200);
    private final CampusWalk walk;
    private final int ceiling;
    private final CampusLookout lookout;

    GalleryScene(CampusWalk walk) {
        this(walk, null);
    }

    GalleryScene(CampusWalk walk, Part shop) {
        this(walk, shop, retained(walk));
    }

    private static CampusLookout retained(CampusWalk walk) {
        CampusFloors f = walk.layout.floors;
        if (f.lookout == 0 || (f.lookout >> 1) != walk.level) return null;
        CampusLookout deck = new CampusLookout(f, f.lookout);
        return walk.layout.protectedArea(deck.area) ? null : deck;
    }

    GalleryScene(CampusWalk walk, Part shop, CampusLookout proposal) {
        this.walk = walk;
        lookout = proposal;
        ceiling = walk.clearance;
        ring();
        hall();
        if (lookout != null) balcony();
        for (Part p : walk.layout.parts) {
            if (p.level != walk.level) continue;
            if (p.kind == Kind.CORE) tower(p);
            if (p.district != 3 && p.district != 5) continue;
            if (p == walk.foundry) foundry(shop == null ? p : shop);
            else if (p == walk.garden) greenhouse(p);
            else if (p.kind == Kind.GARDEN) terraces(p);
            else if (p.room()) workshop(p);
        }
    }

    private boolean free(int x, int z, int w, int d) {
        return !walk.layout
            .protectedArea(new Part(Kind.WALK, CampusLayout.district(x, z), walk.level, 0, x, z, w, d, walk.y, 1));
    }

    private void box(int color, double x, double z, double w, double d, double low, double high) {
        double cap = Math.min(ceiling, high);
        if (w > 0 && d > 0 && cap > low) boxes.add(new Box(color, x, low, z, x + w, cap, z + d));
    }

    private void deck(int x, int z, int w, int d) {
        if (!free(x, z, w, d)) return;
        box(0x789099, x, z, w, d, -.48, 0);
        box(STEEL, x, z, w, .044, 0, .017);
        box(STEEL, x, z, .044, d, 0, .017);
    }

    private void ring() {
        for (int i = 57; i < 87; i++) {
            deck(i, 57, 1, 3);
            deck(i, 84, 1, 3);
            if (i >= 60 && i < 84) {
                deck(57, i, 3, 1);
                deck(84, i, 3, 1);
                for (int edge : new int[] { 60, 84 }) {
                    double a = edge == 60 ? 60 : 83.88;
                    if ((edge != 84 || lookout == null || !lookout.entrance(i))
                        && free(i, edge == 60 ? 59 : 84, 1, 1)) {
                        box(DARK, i, a, 1, .12, -.42, .18);
                        box(CYAN, i, a, 1, .12, .96, 1.05);
                        box(STEEL, i, a, 1, .12, .51, .56);
                        if (i % 3 == 0) box(IVORY, i, a, .11, .12, .1, 1);
                    }
                    if (free(edge == 60 ? 59 : 84, i, 1, 1)) {
                        box(DARK, a, i, .12, 1, -.42, .18);
                        box(CYAN, a, i, .12, 1, .96, 1.05);
                        box(STEEL, a, i, .12, 1, .51, .56);
                        if (i % 3 == 0) box(IVORY, a, i, .12, .11, .1, 1);
                    }
                }
            }
        }
        for (int x = 17; x < 141; x++) {
            if (x >= 57 && x < 87) continue;
            deck(x, 70, 1, 5);
            if (!free(x, 70, 1, 5)) continue;
            int trim = x < 57 ? GOLD : LIME;
            for (double z : new double[] { 70.28, 74.58 }) box(trim, x, z, 1, .13, 0, .03);
            if (x % 3 == 0) box(IVORY, x, 72.35, 1.55, .14, 0, .03);
        }
        for (int z = 48; z < 96; z++) {
            if (z >= 70 && z < 75) continue;
            deck(22, z, 5, 1);
            deck(118, z, 5, 1);
            if (z < 57 || z >= 87) deck(70, z, 5, 1);
        }
        for (int x : new int[] { 54, 87 }) for (int z : new int[] { 57, 84 }) deck(x, z, 3, 3);
    }

    // Inset highlights and thin mullions keep the glass floor and rail legible in the opaque box renderer.
    private void balcony() {
        Part p = lookout.platform;
        for (int z = p.z; z <= CampusLookout.GATE; z++) for (int x = p.x; x < p.x + p.width; x++) {
            Survey.Cell tile = lookout.target(x, z, 0);
            if (tile == Survey.Cell.AIR) continue;
            boolean glass = tile == Survey.Cell.GLASS;
            box(glass ? GLASS : tile == Survey.Cell.GLOW ? LIGHT : IVORY, x, z, 1, 1, -.52, -.02);
            box(STEEL, x, z, 1, .038, -.025, .006);
            box(STEEL, x, z, .038, 1, -.025, .006);
            if (glass) {
                box(0x77cbd6, x + .10, z + .13, .07, .56, -.02, .01);
                box(0x77cbd6, x + .22, z + .13, .04, .26, -.02, .01);
            } else if (lookout.entrance(x)) box(CYAN, x + .10, z + .36, .8, .14, -.02, .012);
            if (lookout.target(x, z, 1) != Survey.Cell.GLASS) continue;
            boolean side = x == p.x || x == p.x + p.width - 1;
            double u = side ? x + (x == p.x ? .06 : .84) : x, v = side ? z : z + (z == p.z ? .06 : .84);
            double w = side ? .1 : 1, d = side ? 1 : .1;
            box(STEEL, u, v, w, d, 0, .13);
            box(0x93dce1, u, v, w, d, .43, .53);
            box(CYAN, u, v, w, d, .91, 1);
            box(IVORY, u, v, .1, .1, 0, 1);
            if (side && (z == p.z || z == CampusLookout.LIP)) {
                box(CYAN, x, z == p.z ? z + .06 : z + .84, 1, .1, .91, 1);
                box(GOLD, u, v, .13, .13, .75, 1.06);
            }
        }
    }

    private void hall() {
        double down = Math.max(-14, walk.layout.floors.get(0).y - walk.y);
        if (free(60, 60, 24, 24)) {
            box(0x263f51, 60, 60, 24, 24, down - .2, down);
            // Recessed, luminous data display suspended inside the atrium void.
            box(STEEL, 67, 67, 10, 10, down, down + .36);
            box(CYAN, 68, 68, 8, 8, down + .36, down + .55);
            box(DARK, 69, 69, 6, 6, down + .55, 1.6);
            for (int i = 0; i < 4; i++) {
                double y = down + .75 + i * (1 - down) / 4;
                box(i % 2 == 0 ? BLUE : GLASS, 68.8, 68.8, 6.4, 6.4, y, y + .43);
                box(CYAN, 68.67, 68.67, 6.66, 6.66, y + .35, y + .47);
            }
            for (int x : new int[] { 68, 75 }) for (int z : new int[] { 68, 75 }) {
                box(IVORY, x, z, 1, 1, down + .6, 2.1);
                box(BLUE, x + .16, z + .16, .68, .68, 2.1, 2.5);
                box(CYAN, x + .31, z + .31, .38, .38, 2.5, ceiling - .38);
            }
            box(STEEL, 69, 69, 6, 6, 1.6, 1.92);
            box(0x77f8df, 70, 70, 4, 4, 1.92, 2.13);
            display(walk.layout.floors.base);
        } else if (lookout != null) {
            // Keep a protected central line visible through the gap between the two displays.
            for (int x : new int[] { 62, 78 }) {
                if (!free(x, 68, 4, 2)) continue;
                for (int j : new int[] { 0, 3 }) {
                    box(STEEL, x + j, 68, 1, 1, down, ceiling);
                    box(CYAN, x + j + .38, 69, .24, .05, down + .5, ceiling - .25);
                }
                box(BLUE, x + 1, 68, 2, .95, -.5, 2.7);
                for (int j = 0; j < 5; j++)
                    box(j == 4 ? IVORY : CYAN, x + 1.15, 69, 1.7 - .27 * (j % 3), .08, .15 + .48 * j, .29 + .48 * j);
            }
        }
        int high = walk.layout.order[walk.layout.order.length - 1];
        int height = walk.layout.floors.get(high).height;
        new CampusCanopy(walk.layout, high, height).detail(boxes, walk.y);
        for (int i = 60; i < 84; i += 4) {
            for (int e : new int[] { 60, 83 }) {
                if ((e != 83 || lookout == null || !lookout.platform.meets(i, e, 1, 1)) && free(i, e, 1, 1))
                    pillar(i + .1, e + .2, down);
                if (free(e, i, 1, 1)) pillar(e + .2, i + .1, down);
            }
        }
        for (int i : new int[] { 61, 65, 77, 81 }) for (int z : new int[] { 59, 84 }) {
            if (z == 84 && lookout != null && (lookout.entrance(i) || lookout.entrance(i + 1))) continue;
            if (!free(i, z, 2, 1)) continue;
            box(IVORY, i, z, 2, .74, 0, .38);
            box(LEAF, i + .06, z + .03, 1.88, .66, .38, .7);
            box(LIME, i + .37, z + .1, .75, .48, .7, 1);
        }
    }

    // A second landmark below the skylight, entirely within the checked central void.
    private void display(CampusStyle style) {
        switch (style) {
            case ATRIUM:
                for (double x : new double[] { 66, 67, 76.5, 77.5 }) {
                    double height = Math.abs(x - 71.75) < 5 ? 3.2 : 2.6;
                    box(IVORY, x, 76, .5, .65, 0, height);
                    box(CYAN, x + .15, 76.65, .2, .08, .3, height - .23);
                    box(GLASS, x, 69, .5, 7, height - .18, height);
                }
                break;
            case BOULEVARD:
                for (double x : new double[] { 66, 77 }) {
                    box(STEEL, x, 76, 1, .7, 0, 3.2);
                    for (int i = 0; i < 3; i++) box(COPPER, x + .1 + i * .3, 76.7, .19, .2, .2, 2.7);
                }
                box(GOLD, 66, 76, 12, .7, 2.65, 3.2);
                for (int i = 0; i < 12; i++) box(DARK, 66.1 + i, 76.7, .48, .06, 2.7, 2.94);
                break;
            case TERRACES:
                for (double x : new double[] { 66, 75 }) for (int i = 0; i < 3; i++) {
                    double h = 1.48 - i * .46;
                    box(IVORY, x, 76 + i, 3, 1, 0, h);
                    box(LEAF, x + .1, 76.1 + i, 2.8, .84, h, h + .27);
                    box(LIME, x + .18 + i * .5, 76.2 + i, .64, .55, h + .2, h + .51);
                    box(0x57bcdf, x + 1.8, 76 + i, .63, 1.03, 0, h + .35);
                }
                break;
            case ORBITAL:
                // Chamfered observation window with amber docking marks.
                for (int i = 0; i < 3; i++) {
                    double x = 65.5 + i * .58, y = 1.85 + i * .49;
                    for (double frame : new double[] { x, 143.45 - x }) {
                        box(IVORY, frame, 76, .55, .72, i == 0 ? 0 : y - .54, y + .51);
                        box(GOLD, frame + .08, 76.72, .39, .08, y + .04, y + .23);
                    }
                }
                box(STEEL, 67, 76, 10, .7, 2.98, 3.34);
                box(CYAN, 68, 76.7, 8, .12, 3, 3.11);
                for (int i = 0; i < 5; i++) box(GOLD, 70 + i * .85, 76.74, .56, .08, .36, .54);
                break;
            default:
                break;
        }
    }

    private void pillar(double x, double z, double bottom) {
        box(IVORY, x, z, .48, .48, bottom, ceiling);
        box(STEEL, x - .06, z - .06, .6, .6, -.2, .48);
        // Keep the style visible around a working line even when it excludes the entire centrepiece.
        switch (walk.layout.floors.base) {
            case ORBITAL:
                box(DARK, x - .08, z - .08, .64, .64, .54, 2.62);
                for (int i = 0; i < 4; i++)
                    box(i == 3 ? GOLD : IVORY, x - .1, z - .1, .68, .68, .62 + i * .55, .75 + i * .55);
                break;
            case BOULEVARD:
                for (int i = 0; i < 2; i++) box(COPPER, x + i * .29, z + .48, .17, .13, .45, 2.4);
                box(GOLD, x - .07, z - .07, .62, .62, 2.26, 2.51);
                break;
            case TERRACES:
                for (int i = 0; i < 4; i++)
                    box(i % 2 == 0 ? LEAF : LIME, x - .1, z - .1, .68, .68, 1.64 + i * .24, 1.82 + i * .24);
                break;
            case ATRIUM:
                box(GLASS, x - .06, z - .06, .6, .6, .45, 2.57);
                box(CYAN, x + .18, z + .54, .12, .07, .54, 2.46);
                break;
            default:
                box(CYAN, x - .04, z - .04, .56, .56, 2.26, 2.51);
        }
        box(GLASS, x - .11, z - .11, .7, .7, ceiling - .74, ceiling - .44);
    }

    private void tower(Part p) {
        box(GLASS, p.x, p.z, p.width, p.depth, -.4, p.height);
        for (int i = 0; i < 6; i++) box(
            i == 3 ? CYAN : IVORY,
            p.x - .06,
            p.z - .06,
            p.width + .12,
            p.depth + .12,
            i * p.height / 6.0,
            i * p.height / 6.0 + .12);
    }

    private void workshop(Part p) {
        int light = p.district == 3 ? GOLD : CYAN;
        int wall = p.district == 3 ? BRICK : IVORY;
        if (p.roomData()
            .wall() != 0) wall = CampusRenderer.color(p);
        if (p.roomData()
            .light() != 0) light = CampusRenderer.light(p);
        box(wall, p.x, p.z, p.width, p.depth, 0, p.height);
        double sill = (p.roomData()
            .glass() ? .18 : .37) * p.height;
        box(GLASS, p.x - .025, p.z - .025, p.width + .05, p.depth + .05, sill, p.height * .78);
        box(light, p.x - .05, p.z - .05, p.width + .1, p.depth + .1, p.height * .81, p.height * .85);
        box(STEEL, p.x - .1, p.z - .1, p.width + .2, p.depth + .2, p.height * .92, p.height);
        for (int x = p.x; x < p.x + p.width; x += 3)
            box(wall, x - .06, p.z - .06, .25, p.depth + .12, 0, p.height * .8);
    }

    private void foundry(Part p) {
        int x = p.x, z = p.z, far = x + p.width, end = z + p.depth;
        int h = p.height, wall = p.roomData()
            .wall() == 0 ? BRICK : CampusRenderer.color(p);
        int light = p.roomData()
            .light() == 0 ? GOLD : CampusRenderer.light(p);
        box(DARK, x, z, p.width, p.depth, -.25, 0);
        box(wall, x, end - .3, p.width, .3, 0, h);
        box(wall, far - .3, z, .3, p.depth, 0, h);
        Room entry = walk.entrance == null ? null : walk.entrance.room(p.slot);
        boolean side = entry != null && entry.alongX();
        double start = entry == null ? 0 : side ? p.bay.north + entry.access - 1 : p.bay.left + entry.access - 21;
        if (entry == null || side) box(wall, x, z, p.width, .24, 0, h);
        else {
            box(wall, x, z, start - x, .24, 0, h);
            box(wall, start + 2, z, far - start - 2, .24, 0, h);
            box(wall, start, z, 2, .24, 2.6, h);
        }
        if (!side) box(wall, x, z, .24, p.depth, 0, h);
        else {
            box(wall, x, z, .24, start - z, 0, h);
            box(wall, x, start + 2, .24, end - start - 2, 0, h);
            box(wall, x, start, .24, 2, 2.6, h);
        }
        if (entry != null) {
            Part approach = walk.entrance.part(walk.layout.floors, p.slot, true);
            box(0x576b75, approach.x, approach.z, approach.width, approach.depth, -.35, 0);
            for (double a : new double[] { start - .12, start + 2 }) {
                if (side) box(light, x - .04, a, .4, .12, 0, 2.6);
                else box(light, a, z - .04, .12, .4, 0, 2.6);
            }
        }
        if (p.roomData().gantry != 0) {
            finishShop(p, wall, light);
            gantry(new CampusGantry(p));
            return;
        }
        if (h < 3 || p.width < 8 || p.depth < 8) return;
        finishShop(p, wall, light);
        // Lift beam above the door and outside the two clear walking cells.
        double beam = h - .85;
        for (double a : new double[] { x + .35, far - .8 }) {
            box(STEEL, a, z + .36, .42, p.depth - .72, beam - .2, beam + .26);
            box(light, a, z + .36, .42, p.depth - .72, beam + .26, beam + .4);
        }
        box(GOLD, x + .36, z + p.depth * .52, p.width - .72, .7, beam - .54, beam);
        for (int i = x + 1; i < far - 1; i++) box(DARK, i, z + p.depth * .52 - .06, .46, .12, beam - .52, beam - .27);
        double center = x + p.width * .5;
        double line = z + p.depth * .52;
        box(STEEL, center - 1, line - .25, 2, 1.2, beam - 1, beam + .4);
        if (h >= 4) {
            for (double a : new double[] { center - .21, center + .21 }) box(IVORY, a, line, .065, .06, 1.3, beam - 1);
            box(GOLD, center - .33, line - .09, .72, .3, 1, 1.43);
            box(COPPER, center - .13, line, .24, .12, .68, 1);
        }
        for (int i = 0; i < 3; i++) {
            double a = .7 + .4 * i;
            box(COPPER, x + .42, end - .68, p.width - .84, .3, a, a + .27);
            box(i == 2 ? CYAN : COPPER, far - .68, z + .42, .3, p.depth - .84, a, a + .27);
        }
        for (int i = x + 1; i < far - 1; i += 3) {
            box(DARK, i, end - .74, .24, .46, .46, 2.1);
            box(LIGHT, i, end - .42, 1, .18, 2.29, 2.54);
            box(STEEL, i, line - .65, .23, 1.88, 0, .09);
        }
        for (double a : new double[] { x + .7, far - 2.6 }) {
            if (side && a < x + 1 && start < line + 1.5 && start + 2 > line - 1.5) continue;
            box(STEEL, a, line - 1.5, 1.9, 3, 0, .96);
            box(0xf46e32, a + .18, line - 1.3, 1.54, 2.6, .96, 1.04);
            box(LIGHT, a + .41, line - 1.1, 1.08, 2.2, 1.04, 1.08);
        }
        if (h >= 4) {
            box(STEEL, x, z - .17, p.width, .48, h - .7, h);
            box(light, x, z - .21, p.width, .5, h - .63, h - .49);
        }
    }

    private void finishShop(Part p, int wall, int light) {
        int x = p.x, z = p.z, far = x + p.width, end = z + p.depth;
        double h = p.height;
        Room room = p.roomData();
        // High windows and a service rack on the two walls opposite the entrances.
        double sill = room.glass() ? 1.68 : 2.45;
        for (int i = 1; i < p.width - 1; i++) {
            int pane = i % 4 == 0 ? wall : i % 2 == 0 ? GLASS : 0x73acbf;
            box(pane, x + i, end - .38, 1, .08, sill, h - .55);
            if (i % 4 == 0) box(STEEL, x + i, end - .5, .28, .2, .1, h);
        }
        for (int i = 1; i < p.depth - 1; i++) {
            int pane = i % 4 == 0 ? wall : i % 2 == 0 ? GLASS : 0x73acbf;
            box(pane, far - .38, z + i, .08, 1, sill, h - .55);
            if (i % 4 == 0) box(STEEL, far - .5, z + i, .2, .28, .1, h);
        }
        if (h >= 4) {
            for (int i = z + 1; i < end; i += 3) {
                box(STEEL, x, i, p.width, .24, h - .31, h);
                box(light, x + 1, i, p.width - 2, .24, h - .37, h - .31);
                box(0x99d5ea, x, i + .24, p.width, 1.19, h - .19, h - .11);
            }
            box(light, x, end - .55, p.width, .25, h - .64, h - .46);
            box(light, far - .55, z, .25, p.depth, h - .64, h - .46);
        }
        if (room.gantry != 0) return;
        for (int a = 1; a < p.depth - 1; a++) {
            int paint = a % 3 == 0 ? DARK : GOLD;
            for (double i : new double[] { x + 2.86, far - 3 }) box(paint, i, z + a, .14, 1, .01, .03);
        }
        for (int a = 1; a < p.width - 1; a++) {
            for (double i : new double[] { z + 2, end - 2.14 }) box(STEEL, x + a, i, 1, .14, .01, .02);
        }
        if (room.planted()) for (int i = x + 1; i < far - 2; i += 3) {
            box(wall, i, end - 1.82, 1.66, .83, 0, .6);
            box(LEAF, i + .08, end - 1.78, 1.5, .75, .6, 1);
            box(LIME, i + .37, end - 1.66, .79, .48, 1, 1.39);
        }
    }

    // Work in local coordinates facing into the shop. The rails, cab and posts follow the same cells as the bill.
    private void detail(CampusGantry g, int color, double a, double b, double w, double d, double lo, double hi) {
        double u = g.offset + a;
        box(color, g.room.x + (g.west ? b : u), g.room.z + (g.west ? u : b), g.west ? d : w, g.west ? w : d, lo, hi);
    }

    private void gantry(CampusGantry g) {
        int skin = CampusRenderer.color(g.room);
        int n = g.length;
        for (int side : new int[] { 0, 5 }) {
            double x = side + .12;
            for (int row : new int[] { 1, n - 1 }) {
                detail(g, STEEL, x, row + .08, .76, .84, 0, 2.6);
                detail(g, skin, x + .08, row + .04, .60, .92, .28, 2.1);
                detail(g, DARK, x - .04, row, .84, 1, 0, .28);
                for (double dy : new double[] { .24, .56, 1.93 }) detail(g, GOLD, x - .04, row, .84, 1, dy, dy + .11);
                detail(g, LIGHT, x, row, .76, 1, 2.17, 2.53);
            }
            detail(g, STEEL, x, 1, .76, n - 1, 2.54, 2.98);
            detail(g, IVORY, x - .05, 1, .86, n - 1, 2.59, 2.67);
        }
        if (g.branch.size == 0) {
            // Unfitted wall reference, excluded from the bill.
            for (int r = 0; r < 3; r++)
                detail(g, r == 2 ? CYAN : COPPER, 5.45, 2, .23, n - 3, .6 + r * .38, .82 + r * .38);
            for (int row = 2; row < n - 1; row += 2) detail(g, STEEL, 5.38, row, .38, .12, .5, 1.72);
        } else {
            double y = g.branch.height - .5;
            detail(g, DARK, 5.21, 2.4, .43, n - 3.8, y - .21, y + .21);
            detail(g, COPPER, 5.18, 2.4, .12, n - 3.8, y - .09, y + .09);
            for (int b = 2; b <= n - 2; b++) {
                detail(g, STEEL, 5.16, b + .41, .54, .18, y - .26, y + .26);
                detail(g, GOLD, 5.15, b + .44, .1, .12, y - .18, y + .18);
            }
            for (int b : new int[] { 2, n - 2 }) {
                if (g.branch.height == 2) {
                    detail(g, DARK, 5.21, b + .29, .43, .42, .5, y);
                    detail(g, COPPER, 5.18, b + .4, .12, .2, .5, y);
                }
                detail(g, COPPER, 5.12, b + .21, .61, .58, .21, .79);
                detail(g, DARK, 5.1, b + .28, .1, .44, .28, .72);
                detail(g, CYAN, 5.08, b + .38, .1, .24, .38, .62);
            }
        }
        for (int row = 0; row < n; row++) {
            for (double x : new double[] { 2, 3.94 })
                detail(g, row % 2 == 0 ? IVORY : GOLD, x, row, .06, .85, .005, .018);
            detail(g, CYAN, 4.5, row, .065, .56, .005, .018);
        }
        double line = g.beam;
        detail(g, GOLD, .16, line + .04, 5.68, .92, 2.12, 2.63);
        detail(g, DARK, .16, line + .02, 5.68, .96, 2.63, 2.78);
        for (int k = 0; k < 11; k++) detail(g, STEEL, .3 + k * .5, line, .23, 1, 2.18, 2.43);
        detail(g, STEEL, 1, line, 1, 1, 2, 2.9);
        detail(g, LIGHT, 1.06, line - .01, .88, 1.02, 2.1, 2.26);
        detail(g, GLASS, 1.1, line + .1, .8, .8, 1.15, 2);
        for (double a : new double[] { 1.05, 1.82 }) detail(g, IVORY, a, line + .04, .13, .92, 1.1, 2);
        detail(g, GOLD, 1.04, line + .04, .92, .92, .85, 1.18);
        detail(g, LIGHT, 1.13, line + .13, .74, .74, .63, .85);
        detail(g, DARK, 1.39, line + .39, .22, .22, .27, .64);
        detail(g, COPPER, 1.39, line + .39, .46, .22, .18, .35);
    }

    private void terraces(Part p) {
        for (int i = 0; i < 3; i++) {
            double x = p.x + 5 * i, h = .42 + i * .63;
            box(IVORY, x, p.z, 6, p.depth, -.1, h);
            box(LEAF, x + .23, p.z + .2, 5.77, p.depth - .4, h, h + .34);
            for (int j = 1; j < p.depth - 2; j += 4) box(LIME, x + .7, p.z + j, 1.83, 2, h + .34, h + 1.06);
            box(0x51bddd, x - .05, p.z + 6, .25, 3, 0, h + .46);
            box(CYAN, x, p.z + 6, 5.6, 3, h + .34, h + .45);
        }
    }

    private void greenhouse(Part p) {
        if (free(131, 75, 5, 1)) deck(131, 75, 5, 1);
        int x = p.x, z = p.z, end = z + p.depth;
        box(0x80b39c, x, z, p.width, p.depth, -.1, 0);
        box(IVORY, x + 8, z, 2, p.depth, 0, .04);
        for (int j = 0; j < 3; j++) {
            double h = .56 + j * .56;
            for (int side : new int[] { 0, 1 }) {
                int row = x + (side == 0 ? 6 - 3 * j : 10 + 3 * j);
                box(IVORY, row, z + 1, 2, p.depth - 2, 0, h);
                box(LEAF, row + .11, z + 1.1, 1.78, p.depth - 2.2, h, h + .38);
                for (int k = 2; k < 16; k += 3) {
                    double top = h + .72 + (k + side) % 4 * .13;
                    box(k % 2 == 0 ? LIME : 0x68af65, row + .4, z + k, .96, 1.1, h + .38, top);
                    box(k % 2 == 0 ? LIGHT : 0xff8351, row + .61, z + k + .2, .34, .37, top, top + .22);
                }
            }
            double a = end - 4 + j;
            box(STEEL, x + 6, a, 6, 1, 0, h);
            box(BLUE, x + 7, a - .18, 4, .28, 0, h + .11);
            box(0x61ddef, x + 7, a, 4, 1.07, h, h + .16);
        }
        for (int j = z; j <= end; j += 3) {
            for (int a : new int[] { x + 1, x + 16 }) box(IVORY, a, j, .21, .23, 0, ceiling - .5);
            box(IVORY, x + 1, j, 15.2, .24, ceiling - .66, ceiling - .48);
            box(CYAN, x + 7, j, 4, .26, ceiling - .72, ceiling - .66);
            if (j < end) box(0x99dded, x + 1, j, 15, 1.25, ceiling - .5, ceiling - .41);
        }
        box(GLASS, x, end - .22, p.width, .22, 0, ceiling);
        for (int i = 1; i < p.width; i += 2) {
            box(IVORY, x + i, end - .34, .16, .16, 0, ceiling - .5);
            box(LEAF, x + i, end - .56, .94, .22, ceiling - 1.43 - i % 3 * .25, ceiling - .6);
        }
        for (int j = z + 1; j < end - 4; j++) {
            box(0x98b3ac, x + 8, j, 2, .06, .04, .05);
            for (double i : new double[] { x + 8, x + 9.88 }) box(j % 4 == 0 ? LIGHT : STEEL, i, j, .12, 1, .04, .06);
        }
        for (int j = 0; j < 3; j++) {
            for (int a = 0; a < 5; a++) {
                box(a % 2 == 0 ? CYAN : 0x379ddd, x + 7.26 + a * .75, end - 4.2 + j, .24, .04, .56 * j, .56 * (j + 1));
            }
        }
    }
}
