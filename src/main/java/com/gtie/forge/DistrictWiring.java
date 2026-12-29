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
    // Direct runs use two strokes. A bypass can use up to twelve per room.
    final List<Stroke> strokes = new ArrayList<>();
    final BitSet conflicts = new BitSet();
    int longest;
    final List<Tap> taps = new ArrayList<>(), losses = new ArrayList<>();

    /** A proposed room and its assigned riser. Never retain a world sample or infer why access was denied. */
    static final class Tap {

        final Part room;
        final int tap, source, shaftSector;
        final String reason;

        final int first, end;

        Tap(Part room, int source, int reserve, BitSet hits, int first, int end) {
            this.first = first;
            this.end = end;
            this.room = room;
            this.source = source;
            tap = index(room.centerX(), room.centerZ());
            // D4, F4, D6, F6 remain useful labels even when a design omits the riser.
            int group = quadrant(room);
            shaftSector = source < 0 ? 30 + 2 * (group % 2) + 18 * (group / 2) : sector(source);
            if (end > first) reason = null;
            else if (source < 0) reason = "noRiser";
            else if (shaftSector == reserve) reason = "heldRiser";
            else if (sector(tap) == reserve) reason = "heldTap";
            else if (hits.get(source)) reason = "noRiser";
            else if (hits.get(tap)) reason = "noTap";
            else reason = "noPath";
        }
    }

    private static int quadrant(Part room) {
        return (room.centerX() < SIDE / 2 ? 0 : 1) + (room.centerZ() < SIDE / 2 ? 0 : 2);
    }

    // Each room owns a contiguous range of existing strokes, including bends found by the detour search.
    // Expand only the selected route. Crossing a bend twice in one room never makes it shared.
    static final class Trace {

        final BitSet cells = new BitSet(), shared = new BitSet();
        final int unseen;

        private Trace(DistrictWiring wire, Tap selected) {
            for (int i = 0; i < wire.strokes.size(); i++) {
                wire.strokes.get(i)
                    .mark(i >= selected.first && i < selected.end ? cells : shared);
            }
            shared.and(cells);
            BitSet unknown = (BitSet) cells.clone();
            unknown.and(wire.unseen);
            unseen = unknown.cardinality();
        }
    }

    Trace trace(Part room) {
        for (Tap tap : taps) {
            if (tap.room == room && tap.reason == null) return new Trace(this, tap);
        }
        return null;
    }

    private void finish(Part room, int source, int reserve, BitSet hits, int first) {
        Tap tap = new Tap(room, source, reserve, hits, first, strokes.size());
        taps.add(tap);
        if (tap.reason == null) outlets.set(tap.tap);
        else {
            losses.add(tap);
            isolated.set(tap.tap);
        }
    }

    static final class Stroke {

        final int x, z, width, depth;

        Stroke(int x, int z, int width, int depth) {
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
        }

        void mark(BitSet cells) {
            int first = index(x, z);
            if (depth == 1) cells.set(first, first + width);
            else for (int i = 0; i < depth; i++) cells.set(first + i * SIDE);
        }
    }

    DistrictWiring(DistrictScene scene, boolean zFirst) {
        this(scene, zFirst, null, -1);
    }

    DistrictWiring bypass(DistrictScene scene, int reserve) {
        return new DistrictWiring(scene, zFirst, intersections(reserve), reserve);
    }

    BitSet intersections(int reserve) {
        BitSet hits = (BitSet) blocked.clone();
        if (reserve >= 0) {
            for (int i = path.nextSetBit(0); i >= 0; i = path.nextSetBit(i + 1)) if (sector(i) == reserve) hits.set(i);
        }
        return hits;
    }

    private DistrictWiring(DistrictScene scene, boolean zFirst, BitSet hits, int reserve) {
        this.zFirst = zFirst;
        DistrictDetour detour = hits == null ? null : new DistrictDetour(scene, this, reserve);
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
            Part shaft = shafts[quadrant(p)];
            int first = strokes.size();
            if (shaft == null) {
                finish(p, -1, reserve, hits, first);
                continue;
            }
            int sx = shaft.centerX(), sz = shaft.z + 2;
            int tap = index(x, z), source = index(sx, sz), bend = zFirst ? index(sx, z) : index(x, sz);
            if (detour != null && (crosses(hits, source, bend) || crosses(hits, bend, tap))) {
                detour.connect(source, tap);
            } else {
                longest = Math.max(longest, 1 + Math.abs(x - sx) + Math.abs(z - sz));
                stroke(source, bend);
                stroke(bend, tap);
            }
            finish(p, source, reserve, hits, first);
        }
        for (int i = path.nextSetBit(0); i >= 0; i = path.nextSetBit(i + 1)) {
            if (blocked(scene, i)) {
                blocked.set(i);
                conflicts.set(sector(i));
            }
        }
        unseen.and(path);
    }

    static int sector(int i) {
        return i / SIDE / 16 * CampusPlan.SIDE + i % SIDE / 16;
    }

    private static boolean crosses(BitSet hits, int a, int b) {
        int step = a / SIDE == b / SIDE ? 1 : SIDE;
        for (int i = Math.min(a, b); i <= Math.max(a, b); i += step) if (hits.get(i)) return true;
        return false;
    }

    void stroke(int a, int b) {
        int first = Math.min(a, b), last = Math.max(a, b);
        int x = first % SIDE, z = first / SIDE;
        Stroke stroke = new Stroke(x, z, last % SIDE - x + 1, last / SIDE - z + 1);
        strokes.add(stroke);
        stroke.mark(path);
    }

    // Unobserved space stays unverified. A private or unknown sample inside the page is protected.
    boolean blocked(DistrictScene scene, int i) {
        Survey page = scene.layout.page;
        CampusPlan plan = scene.layout.plan;
        int x = i % SIDE, z = i / SIDE;
        int dx = plan.west + x - page.origin.x, dz = plan.north + z - page.origin.z, dy = y - page.origin.y;
        boolean sampled = page.origin.dimension == plan.dimension && dx >= 0
            && dz >= 0
            && dy >= 0
            && dx < page.width
            && dz < page.depth
            && dy < page.height;
        Cell cell = sampled ? page.at(dx, dy, dz) : Cell.UNKNOWN;
        if (cell == Cell.UNKNOWN || cell == Cell.PRIVATE || cell == Cell.UNSUPPORTED) unseen.set(i);
        return sampled && cell != Cell.AIR
            || scene.layout.protectedArea(new Part(Kind.UTILITY, 4, scene.level, 0, x, z, 1, 1, y, 1));
    }

    private static int index(int x, int z) {
        return z * SIDE + x;
    }
}
