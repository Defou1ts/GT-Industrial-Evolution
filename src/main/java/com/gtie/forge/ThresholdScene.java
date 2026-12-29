package com.gtie.forge;

import static com.gtie.forge.GalleryScene.COPPER;
import static com.gtie.forge.GalleryScene.CYAN;
import static com.gtie.forge.GalleryScene.DARK;
import static com.gtie.forge.GalleryScene.GLASS;
import static com.gtie.forge.GalleryScene.GOLD;
import static com.gtie.forge.GalleryScene.IVORY;
import static com.gtie.forge.GalleryScene.LIGHT;
import static com.gtie.forge.GalleryScene.STEEL;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** One local doorway. X runs from street to room, Z follows the plan. Trim and markings are preview details. */
final class ThresholdScene {

    final CampusThreshold door;
    private final DistrictTapScene room;
    private final List<Box> frame = new ArrayList<>(), glass = new ArrayList<>();
    private final double face;
    private final int height;
    private double distance;
    private float[] depth;
    private Bill answer;
    private int revision;

    ThresholdScene(CampusThreshold door) {
        this.door = door;
        Part p = door.sheet.room;
        face = CampusAvenue.wall(p) - p.x;
        room = DistrictTapScene.doorway(p);
        height = Math.min(CampusFacade.BAND, p.height - 1);
        for (int j = 0; j < p.depth; j++) for (int y = 0; y < height; y++) {
            Cell cell = door.sheet.cell(j, y + 1, 0);
            if (cell == Cell.GLASS) window(j, y);
            else if (cell == Cell.GLOW) lantern(j, y);
            else if (cell != Cell.AIR) masonry(j, y, cell);
        }
        // A light-coloured reveal on both faces, entirely outside the two clear lanes.
        for (int side = 0; side < 2; side++) {
            double x = side == 0 ? -.09 : .97;
            int start = door.first;
            for (int edge : new int[] { start - 1, start + 2 }) {
                if (edge < 0 || edge >= p.depth) continue;
                double z = edge < start ? start - .19 : start + 2;
                frame.add(box(DARK, x, 0, z, x + .12, 2.18, z + .19));
                frame.add(box(IVORY, x - .01, .12, z + .035, x + .13, 2.03, z + .15));
                for (int i = 0; i < 3; i++)
                    frame.add(box(GOLD, x - .02, .24 + i * .21, z, x + .14, .33 + i * .21, z + .19));
            }
            if (height > 2) {
                frame.add(box(DARK, x, 2, start, x + .12, 2.26, start + 2));
                frame.add(
                    box(
                        CampusRenderer.light(door.sheet.room),
                        x - .02,
                        2.06,
                        start + .12,
                        x + .14,
                        2.15,
                        start + 1.88));
            }
        }
    }

    private Box box(int color, double x, double y, double z, double end, double top, double far) {
        double a = face + x * door.inward, b = face + end * door.inward;
        return new Box(color, Math.min(a, b), y, z, Math.max(a, b), top, far);
    }

    private void masonry(int j, int y, Cell cell) {
        int color = cell == Cell.QUARTZ ? IVORY : cell == Cell.BRICK ? 0xaf6149 : 0x657989;
        frame.add(box(DARK, .04, y, j, .96, y + 1, j + 1));
        frame.add(box(color, 0, y + .026, j + .018, 1, y + .974, j + .982));
        if (cell == Cell.BRICK) {
            frame.add(box(0x7a423a, -.005, y + .48, j, 1.005, y + .52, j + 1));
            frame.add(box(0x7a423a, -.005, y + .52, j + .48, 1.005, y + 1, j + .52));
        }
    }

    private void window(int j, int y) {
        glass.add(box(GLASS, .41, y, j, .59, y + 1, j + 1));
        frame.add(box(STEEL, .32, y, j, .68, y + 1, j + .06));
        frame.add(box(STEEL, .32, y, j + .94, .68, y + 1, j + 1));
        frame.add(box(IVORY, .31, y + .94, j, .69, y + 1, j + 1));
        frame.add(box(DARK, .21, y, j, .79, y + .05, j + 1));
    }

    private void lantern(int j, int y) {
        frame.add(box(DARK, 0, y, j, 1, y + 1, j + 1));
        frame.add(box(COPPER, -.03, y + .08, j + .08, 1.03, y + .92, j + .92));
        for (int i = 0; i < 3; i++)
            frame.add(box(LIGHT, -.06, y + .16 + .25 * i, j + .16, 1.06, y + .34 + .25 * i, j + .84));
    }

    int revision(Bill full) {
        if (answer != full) {
            revision++;
            answer = full;
        }
        return 32 * revision + door.state();
    }

    private void pad(StreetLens lens, Part p, int index) {
        int z = door.column(index), step = index / 2 - 1;
        boolean chosen = door.site == index;
        char state = door.mark(index, answer);
        int tint = state == '!' ? 0xff6159 : state == '+' ? 0x81d899 : GOLD;
        lens.box(box(chosen ? CYAN : STEEL, step + .025, .018, z + .025, step + .975, .03, z + .975), p.x, p.z, false);
        lens.box(box(DARK, step + .08, .03, z + .08, step + .92, .04, z + .92), p.x, p.z, false);
        for (int i = 0; i < 3; i++) {
            double x = step + .18 + i * .25;
            lens.box(box(tint, x, .04, z + .21, x + .12, .055, z + .79), p.x, p.z, false);
        }
        if (state == '!') {
            int y = answer.problem.y - p.y;
            if (y == 0) lens.box(box(tint, step, .05, z, step + 1, .07, z + 1), p.x, p.z, false);
            else for (int i = 0; i < 5; i++) {
                double h = y - 1 + i * .21;
                lens.box(box(tint, step + .02, h, z + .02, step + .98, h + .11, z + .98), p.x, p.z, false);
            }
        }
    }

    void paint(int[] pixels, float[] distances) {
        Part p = door.sheet.room;
        int direction = door.inside ? -door.inward : door.inward;
        StreetLens lens = new StreetLens(direction > 0 ? 2 : 6);
        distance = door.inside ? Math.min(5.25, p.width - 1.85) : 5.75;
        lens.at(p.x + face + door.inward * (door.inside ? 1 + distance : -distance), p.z + door.first + 1);
        lens.lamp = CampusRenderer.light(door.sheet.room);
        depth = distances;
        lens.start(pixels, depth, door.dusk);
        lens.pavement(p);
        for (Box b : room.boxes) lens.box(b, p.x, p.z, false);
        for (Box b : frame) lens.box(b, p.x, p.z, false);
        for (int index = 0; index < CampusThreshold.SITES; index++) pad(lens, p, index);
        for (Box b : room.panes) lens.box(b, p.x, p.z, true);
        for (Box b : glass) lens.box(b, p.x, p.z, true);
        lens.finish();
    }

    // Resolve the visible front at eye height. Air here is a planned opening, never proof of clearance.
    int pick(double u, double v) {
        if (depth == null || u < 0 || v < 0 || u >= StreetLens.WIDTH / 2 || v >= StreetLens.HEIGHT / 2) return -1;
        int col = (int) (2 * u), row = (int) (2 * v);
        if (depth[row * StreetLens.WIDTH + col] + .13 < distance) return -1;
        double across = (col + .5 - StreetLens.WIDTH * .5) * distance / StreetLens.FOCAL;
        int j = (int) Math.floor(door.first + 1 + across * (door.inside ? -door.inward : door.inward));
        int y = (int) Math.floor(StreetLens.EYE - (row + .5 - StreetLens.HORIZON) * distance / StreetLens.FOCAL);
        return j < 0 || j >= door.sheet.room.depth || y < 0 || y >= height ? -1 : y * door.sheet.room.depth + j;
    }
}
