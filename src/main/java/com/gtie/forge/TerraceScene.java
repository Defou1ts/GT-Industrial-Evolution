package com.gtie.forge;

import static com.gtie.forge.GalleryScene.COPPER;
import static com.gtie.forge.GalleryScene.CYAN;
import static com.gtie.forge.GalleryScene.DARK;
import static com.gtie.forge.GalleryScene.GLASS;
import static com.gtie.forge.GalleryScene.IVORY;
import static com.gtie.forge.GalleryScene.LEAF;
import static com.gtie.forge.GalleryScene.LIGHT;
import static com.gtie.forge.GalleryScene.LIME;
import static com.gtie.forge.GalleryScene.STEEL;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** The same local landing in the street and eye views. Only the dry courses are build targets. */
final class TerraceScene {

    private final DistrictTapScene scene;
    private final CampusTerrace landing;
    private final boolean street;
    private final int direction;

    TerraceScene(DistrictTapScene scene, Part room, boolean street) {
        this.scene = scene;
        this.street = street;
        landing = new CampusTerrace(room);
        direction = landing.side == 1 ? -1 : 1;
    }

    // Positive offsets point into the cascade, negative offsets toward the glass lookout.
    private Box piece(int color, double x, double z, double width, double depth, double low, double high) {
        double u = landing.left + x;
        double v = landing.middle + direction * z - (direction < 0 ? depth : 0);
        return new Box(color, u, low, v, u + width, high, v + depth);
    }

    private void add(int color, double x, double z, double width, double depth, double low, double high) {
        scene.boxes.add(piece(color, x, z, width, depth, low, high));
    }

    void draw() {
        int back = landing.bridge ? -6 : landing.stepped ? -5 : -4;
        add(DARK, 0, back, 4, 4 - back, -.27, -.03);
        for (int col = 0; col < (landing.through ? landing.width() : 4); col++) {
            int n = landing.localX(col) - landing.left;
            add(STEEL, n + .015, -1, .97, 2, -.03, 0);
            for (int sign : new int[] { -1, 1 }) add(LIGHT, n + .12, sign * .87 - .03, .76, .06, 0, .015);
            if (landing.through) {
                boolean stair = col == 1 || col == 2 || col == 8 || col == 9;
                add(stair ? COPPER : CYAN, n + .05, -.52, .9, .08, 0, .02);
                if (stair)
                    for (int mark = 0; mark < 3; mark++) add(IVORY, n + .28, -.74 + mark * .14, .44, .055, .02, .03);
            }
        }
        for (int col = 0; col < landing.width(); col++) {
            int n = landing.localX(col) - landing.left;
            for (int j = back; j < 4; j++) for (int k = 1; k <= 3; k++) {
                int row = landing.middle + (direction < 0 ? -1 - j : j);
                if (!landing.contains(landing.left + n, row)) continue;
                Cell cell = landing.target(landing.left + n, row, k);
                if (cell != Cell.AIR) block(cell, n, j, k - 1);
            }
        }
        // Copper spillway, separate falling ribbons and a splash line in the two-cell recess.
        add(DARK, .88, 2.71, 2.24, .31, 2.27, 2.55);
        add(COPPER, .93, 2.66, 2.14, .33, 2.39, 2.48);
        add(LIGHT, 1, 2.64, 2, .09, 2.32, 2.38);
        add(0x167d99, 1, 2, 2, 1, .01, .47);
        add(0x4ad5ce, 1, 2, 2, 1, .47, .53);
        for (int i = 0; i < 12; i++) {
            double x = 1.05 + i * .16;
            add(i % 3 == 1 ? 0x79f1e7 : 0x258fc1, x, 2.71, .153, .17, .51, 2.34);
            add(i % 2 == 0 ? CYAN : 0x57bddb, x, 2.61, .145, .19, .55, 1.22 + (i % 4) * .18);
            add(IVORY, x, 2.45 + (i % 3) * .08, .14, .17, .53, .59 + (i % 4) * .04);
        }
    }

    // Backlit seams, paired handrails and a copper rim show the bend even on a narrow viewport.
    private void spanGlass(int x, int z, int y) {
        if (y == 1) {
            add(DARK, x, z, 1, 1, 1.72, 1.95);
            add(GLASS, x + .025, z + .025, .95, .95, 1.95, 2);
            add(0x387791, x + .07, z + .07, .86, .86, 2, 2.005);
            add(CYAN, x + .12, z + .1, .04, .8, 2.005, 2.012);
            if (z == -4 || z == -5) add(IVORY, x + .24, z + (z == -4 ? .86 : .06), .52, .08, 2, 2.016);
            return;
        }
        boolean end = z == -4 || z == -5;
        double u = end ? x + (x < 1 ? .81 : .07) : x;
        double v = end ? z : z + (z == -3 ? .07 : .81);
        double w = end ? .12 : 1, d = end ? 1 : .12;
        if (street) scene.panes.add(piece(GLASS, u, v, w, d, y, y + 1));
        add(STEEL, u, v, w, d, y, y + .18);
        add(GLASS, u, v, w, d, y + .18, y + .37);
        add(STEEL, u, v, .12, .12, y, y + .93);
        add(CYAN, u, v, w, d, y + .76, y + .85);
        add(COPPER, u - .02, v - .02, w + .04, d + .04, y + .85, y + 1);
    }

    private void block(Cell cell, int x, int z, int y) {
        int column = landing.column(landing.left + x);
        boolean sideRail = landing.through && (column == 7 || column == 10);
        if (cell == landing.stair()) {
            for (int half = 0; half < 2; half++) {
                double front = z + (1 - half) * .5;
                double top = y + (half + 1) * .5;
                add(DARK, x, front, 1, .5, y, top);
                add(STEEL, x + .02, front + .01, .96, .48, top - .41, top + .005);
                add(IVORY, x, front + .44, 1, .06, top, top + .015);
                add(LIGHT, x + .15, front + .49, .7, .025, top - .15, top - .1);
            }
        } else if (cell == Cell.GLASS && landing.bridge && (z <= -4 || z == -3 && !sideRail && (x < 0 || x > 3))) {
            spanGlass(x, z, y);
        } else if (cell == Cell.GLASS && landing.stepped && (z == -2 || z == -3)) {
            boolean leftEdge = sideRail ? (column == 7) == (landing.outward > 0) : x == 0;
            double rail = x + (leftEdge ? .84 : .04);
            if (street) scene.panes.add(piece(GLASS, rail, z, .12, 1, y, y + 1));
            add(STEEL, rail, z, .12, .1, y, y + 1);
            add(STEEL, rail, z + .9, .12, .1, y, y + 1);
            add(GLASS, rail, z, .12, 1, y, y + .16);
            add(CYAN, rail, z, .12, 1, y + .78, y + .88);
            add(COPPER, rail - .03, z, .18, 1, y + .88, y + 1);
        } else if (cell == Cell.GLASS) {
            double front = z > 0 ? z + .85 : z + .04;
            if (street) scene.panes.add(piece(GLASS, x, front, 1, .1, y, y + 1));
            add(STEEL, x, front, .06, .11, y, y + 1);
            add(STEEL, x + .94, front, .06, .11, y, y + 1);
            add(GLASS, x, front, 1, .12, y, y + .13);
            add(CYAN, x, front, 1, .1, y + .88, y + .92);
            add(IVORY, x, front, 1, .12, y + .92, y + 1);
            add(GLASS, x + .14, front, .06, .11, y + .23, y + .74);
        } else if (cell == Cell.HEDGE) {
            add(STEEL, x, z, 1, 1, y, y + .25);
            add(COPPER, x, z, 1, 1, y + .25, y + .33);
            add(0x236048, x + .05, z + .08, .9, .84, y + .33, y + .66);
            for (int i = 0; i < 4; i++) {
                double h = y + .64 + Math.floorMod(i + x, 3) * .16;
                add(i % 2 == 0 ? LEAF : LIME, x + .04 + i * .23, z + .02, .22, .96, y + .43, h);
                add(i % 2 == 0 ? 0xff9e62 : IVORY, x + .08 + i * .23, z + .36, .13, .14, h, h + .09);
            }
        } else if (cell == Cell.GLOW) {
            add(DARK, x, z, 1, 1, y, y + 1);
            add(LIGHT, x + .09, z - .02, .82, 1.04, y + .11, y + .89);
            for (int i = 0; i < 3; i++) add(COPPER, x, z - .04, 1, 1.08, y + .23 + i * .22, y + .29 + i * .22);
        } else {
            add(DARK, x, z, 1, 1, y, y + 1);
            add(WorkshopBay.color(cell), x + .03, z - .01, .94, 1.02, y + .06, y + .94);
            add(STEEL, x + .02, z + .02, .96, .96, y + .94, y + 1.01);
            if (z == -2) add(LIGHT, x + .07, z + .97, .86, .06, y + .80, y + .87);
        }
    }
}
