package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** Eye-height section through a checked point. Only the desired geometry is shown. */
final class JointScene {

    static final int FAULT = 0xff563b, PLACEMENT = 0x4dffb2;
    static final double DISTANCE = 5.5;
    final List<Box> boxes = new ArrayList<>();
    final double x, z;
    final int heading, index;

    JointScene(CampusJoint joint, int index, int heading) {
        this.index = index;
        this.heading = heading;
        Pos at = joint.checks.get(index).pos;
        int dx = heading == CampusWalk.EAST ? 1 : heading == CampusWalk.WEST ? -1 : 0;
        int dz = heading == CampusWalk.SOUTH ? 1 : heading == CampusWalk.NORTH ? -1 : 0;
        x = .5 - DISTANCE * dx;
        z = .5 - DISTANCE * dz;
        for (int i = 0; i < joint.checks.size(); i++) {
            Point p = joint.checks.get(i);
            int u = p.pos.x - at.x, v = p.pos.z - at.z, h = p.pos.y - at.y;
            int forward = u * dx + v * dz, lateral = u * dz - v * dx;
            if (forward < -2 || forward > 10 || Math.abs(lateral) > 8 || h > 4 || h < -4) continue;
            // Remove the foreground and the roof over the cursor, leaving the target visible.
            if (lateral == 0 && (forward < 0 && h >= 0 || forward == 0 && h > 0)) continue;
            boolean fault = joint.report.faults.get(i);
            if (p.target == Cell.AIR && !fault) continue;
            int color = i == index ? (fault ? FAULT : PLACEMENT)
                : fault ? 0xc25040 : joint.report.gaps.get(i) ? material(p.target) : 0x54877d;
            if (p.target == null && fault || p.target == Cell.AIR) {
                // An open frame indicates a failed prerequisite, never a block to place.
                frame(u, h, v, color);
            } else if (p.stair()) {
                boolean south = p.target == Cell.STEPS_SOUTH;
                solid(u, h - 1, v, 1, .5, 1, color);
                solid(u, h - .5, v + (south ? .5 : 0), 1, .5, .5, color);
            } else if (p.target == Cell.GLASS && i != index && !fault) frame(u, h, v, GalleryScene.GLASS);
            else solid(u, h - 1, v, 1, 1, 1, color);
        }
    }

    private static int material(Cell target) {
        if (target == Cell.GLOW) return GalleryScene.LIGHT;
        if (target == Cell.CYAN) return GalleryScene.BLUE;
        if (target == Cell.BRICK) return 0x97796d;
        if (target == Cell.QUARTZ) return GalleryScene.IVORY;
        return 0x91a6b2;
    }

    private void frame(int u, int h, int v, int color) {
        for (int a = 0; a < 2; a++) for (int b = 0; b < 2; b++) {
            double i = .9 * a, j = .9 * b;
            solid(u + i, h - 1, v + j, .1, 1, .1, color);
            solid(u + i, h - 1 + j, v, .1, .1, 1, color);
            solid(u, h - 1 + i, v + j, 1, .1, .1, color);
        }
    }

    private void solid(double u, double h, double v, double w, double height, double depth, int color) {
        boxes.add(new Box(color, u + .015, h + .012, v + .015, u + w - .015, h + height - .012, v + depth - .015));
    }
}
