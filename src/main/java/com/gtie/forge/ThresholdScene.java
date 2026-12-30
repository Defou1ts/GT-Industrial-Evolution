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

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** One local doorway. X runs from street to room, Z follows the plan. Trim and markings are preview details. */
final class ThresholdScene {

    final CampusThreshold door;
    private final DistrictTapScene room;
    private final Part opposite;
    private final DistrictTapScene street;
    private final List<Box> frame = new ArrayList<>(), glass = new ArrayList<>();
    private final double face;
    private final int height;
    private double distance;
    private float[] depth;
    private Bill answer;
    private int revision;
    CampusWorkshopWalk walk;
    private CampusWorkshopWalk painted;
    private int pose;

    ThresholdScene(CampusThreshold door) {
        this(door, door.sheet.room.roomData().benches);
    }

    ThresholdScene(CampusThreshold door, int benches) {
        this(door, benches, door.sheet.room.roomData().rack);
    }

    ThresholdScene(CampusThreshold door, int benches, int rack) {
        this.door = door;
        Part p = door.sheet.room;
        face = CampusAvenue.wall(p) - p.x;
        room = DistrictTapScene.doorway(p, benches, rack);
        Part peer = null;
        for (Part other : new CampusPair(door.sheet.layout, p).neighbours) {
            if (other.bay.id == p.bay.id || !CampusPanels.eligible(other)) continue;
            if (other.z <= p.z + door.first + 1 && other.z + other.depth > p.z + door.first) {
                peer = other;
                break;
            }
        }
        opposite = peer;
        street = peer == null ? null : DistrictTapScene.frontage(peer, -1);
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
        int view = walk == null ? -1 : walk.index * 8 + walk.bearing;
        if (answer != full || painted != walk || view != pose) {
            painted = walk;
            pose = view;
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

    private void trail(StreetLens lens, Part p) {
        for (CampusWorkshopWalk.Step step : walk.path) {
            int x = (step.floor.x - door.sheet.x) * door.inward;
            int z = step.floor.z - door.sheet.z;
            int color = step.checked ? 0x81d899 : step.issue == Issue.MARGIN ? GOLD : CYAN;
            if (step.blocked()) {
                double base = Math.max(0, step.rise - 1);
                for (int i = 0; i < 5; i++) {
                    double y = base + .07 + i * .2;
                    lens.box(box(0xff6159, x + .04, y, z + .04, x + .96, y + .075, z + .96), p.x, p.z, false);
                }
            } else {
                double edge = step.floor.equals(walk.desk) ? .07 : .25;
                lens.box(box(DARK, x + edge, .04, z + edge, x + 1 - edge, .055, z + 1 - edge), p.x, p.z, false);
                for (int i = 0; i < 2; i++) {
                    double a = x + .32 + .23 * i;
                    lens.box(box(color, a, .055, z + .32, a + .13, .07, z + .68), p.x, p.z, false);
                }
            }
        }
    }

    void paint(int[] pixels, float[] distances) {
        Part p = door.sheet.room;
        int direction = door.inside ? -door.inward : door.inward;
        StreetLens lens = new StreetLens(walk == null ? direction > 0 ? 2 : 6 : walk.bearing);
        if (walk == null) {
            distance = door.inside ? Math.min(5.25, p.width - 1.85) : 5.75;
            lens.at(p.x + face + door.inward * (door.inside ? 1 + distance : -distance), p.z + door.first + 1);
        } else {
            boolean stop = walk.here()
                .blocked();
            Pos stand = walk.path.get(Math.max(0, walk.index - (stop ? 1 : 0))).floor;
            double back = stop && walk.index == 0 ? 1.5 * door.inward : 0;
            lens.at(stand.x - door.sheet.layout.plan.west + .5 - back, stand.z - door.sheet.layout.plan.north + .5);
        }
        lens.lamp = CampusRenderer.light(door.sheet.room);
        depth = distances;
        lens.start(pixels, depth, door.dusk);
        lens.pavement(p);
        if (walk != null) {
            if (street != null) {
                lens.pavement(opposite);
                for (Box b : street.boxes) lens.box(b, opposite.x, opposite.z, false);
                for (Box b : street.panes) lens.box(b, opposite.x, opposite.z, true);
            }
            // Centre line of the south avenue. This is only an orientation cue in the preview.
            for (int j = 0; j < p.depth; j += 2) {
                lens.box(new Box(GOLD, 72.43, .016, p.z + j, 72.57, .024, p.z + j + 1), 0, 0, false);
            }
        }
        for (Box b : room.boxes) lens.box(b, p.x, p.z, false);
        for (Box b : frame) lens.box(b, p.x, p.z, false);
        if (walk == null) {
            for (int index = 0; index < CampusThreshold.SITES; index++) pad(lens, p, index);
        } else trail(lens, p);
        for (Box b : room.panes) lens.box(b, p.x, p.z, true);
        for (Box b : glass) lens.box(b, p.x, p.z, true);
        lens.finish();
    }

    // Invert the displayed ray at the visible surface. Ignore floor markings, ceiling, door and rear wall.
    int pickWall(double u, double v) {
        if (walk == null || walk.here()
            .blocked()
            || walk.map
            || depth == null
            || painted != walk
            || pose != walk.index * 8 + walk.bearing
            || u < 0
            || v < 28
            || u >= StreetLens.WIDTH / 2
            || v >= 115) return -1;
        int col = (int) (2 * u), row = (int) (2 * v);
        double range = depth[row * StreetLens.WIDTH + col];
        if (!Double.isFinite(range)) return -1;
        double y = StreetLens.EYE - (row + .5 - StreetLens.HORIZON) * range / StreetLens.FOCAL;
        if (y < .2 || y > 2.45) return -1;
        double offset = (col + .5 - StreetLens.WIDTH * .5) / StreetLens.FOCAL;
        double angle = walk.bearing * Math.PI / 4;
        double dx = Math.sin(angle), dz = -Math.cos(angle);
        Pos p = walk.here().floor;
        Part part = door.sheet.room;
        double x = p.x - door.sheet.layout.plan.west - part.x + .5 + range * (dx - dz * offset);
        double z = p.z - door.sheet.z + .5 + range * (dz + dx * offset);
        if (x < 1 || x >= part.width - 1) return -1;
        if (z >= 0 && z <= 1) return 0;
        if (z <= part.depth && z >= part.depth - 1) return 1;
        if (CampusRack.occupied(part, walk.rack, (int) x, (int) z)) return walk.rack + 1;
        if (CampusBench.occupied(part, walk.benches, (int) x, (int) z)) return z < part.depth * .5 ? 0 : 1;
        return -1;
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
