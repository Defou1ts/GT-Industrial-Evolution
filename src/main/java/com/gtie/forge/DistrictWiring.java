package com.gtie.forge;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** One conceptual tray plane below the main rooms. No drops, power, channels or purchase quantities. */
final class DistrictWiring {

    static final int SIDE = 16 * CampusPlan.SIDE;
    final int y;
    final boolean zFirst;
    final BitSet sources = new BitSet(), outlets = new BitSet(), isolated = new BitSet();
    final BitSet path = new BitSet(), blocked = new BitSet(), unseen = new BitSet();
    // Draw at most two straight strokes per room, regardless of path length.
    final List<Stroke> strokes = new ArrayList<>();
    final BitSet conflicts = new BitSet();
    int longest;

    static final class Stroke {

        final int x, z, width, depth;

        Stroke(int x, int z, int width, int depth) {
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
        }
    }

    DistrictWiring(DistrictScene scene, boolean zFirst) {
        this.zFirst = zFirst;
        y = scene.layout.floors.get(scene.level).y - 6;
        Part[] shafts = new Part[4];
        for (Part p : scene.parts) {
            if (p.kind != Kind.RISER || p.district != 4 || p.height < 2 || y < 0) continue;
            shafts[p.number - 1] = p;
            sources.set(index(p.centerX(), p.z + 2));
        }
        for (Part p : scene.parts) {
            if (!p.room() || p.bay == null) continue;
            int x = p.centerX(), z = p.centerZ();
            Part shaft = shafts[(x < SIDE / 2 ? 0 : 1) + (z < SIDE / 2 ? 0 : 2)];
            if (shaft == null) {
                isolated.set(index(x, z));
                continue;
            }
            outlets.set(index(x, z));
            int sx = shaft.centerX(), sz = shaft.z + 2;
            longest = Math.max(longest, 1 + Math.abs(x - sx) + Math.abs(z - sz));
            int row = zFirst ? z : sz, column = zFirst ? sx : x;
            strokes.add(new Stroke(Math.min(x, sx), row, Math.abs(x - sx) + 1, 1));
            strokes.add(new Stroke(column, Math.min(z, sz), 1, Math.abs(z - sz) + 1));
            path.set(index(Math.min(x, sx), row), index(Math.max(x, sx), row) + 1);
            for (int i = Math.min(z, sz); i <= Math.max(z, sz); i++) path.set(index(column, i));
        }
        Survey page = scene.layout.page;
        CampusPlan plan = scene.layout.plan;
        for (int i = path.nextSetBit(0); i >= 0; i = path.nextSetBit(i + 1)) {
            int x = i % SIDE, z = i / SIDE;
            int dx = plan.west + x - page.origin.x, dz = plan.north + z - page.origin.z, dy = y - page.origin.y;
            Cell cell = page.origin.dimension == plan.dimension && dx >= 0
                && dz >= 0
                && dy >= 0
                && dx < page.width
                && dz < page.depth
                && dy < page.height ? page.at(dx, dy, dz) : Cell.UNKNOWN;
            if (cell == Cell.UNKNOWN || cell == Cell.PRIVATE || cell == Cell.UNSUPPORTED) unseen.set(i);
            if (scene.layout.protectedArea(new Part(Kind.UTILITY, 4, scene.level, 0, x, z, 1, 1, y, 1))
                || !unseen.get(i) && cell != Cell.AIR) {
                blocked.set(i);
                conflicts.set(z / 16 * CampusPlan.SIDE + x / 16);
            }
        }
    }

    private static int index(int x, int z) {
        return z * SIDE + x;
    }
}
