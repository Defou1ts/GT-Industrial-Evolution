package com.gtie.forge;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.GalleryScene.Box;
import com.gtie.forge.Survey.Cell;

/** One floor of one wing or the combined site. Only wing previews generate close-up detail here. */
final class DistrictScene {

    final List<Box> boxes = new ArrayList<>();
    final List<Part> parts = new ArrayList<>();
    final CampusLayout layout;
    final CampusStyle style;
    final int district, level, left, north, height;
    int count, area, approaches, length;
    private final boolean secondary;
    private boolean detailed;
    private Footprint footprint;
    private WalkSummary[] walks;
    private final DistrictWiring[] trays = new DistrictWiring[2];

    DistrictWiring wiring(boolean zFirst) {
        int slot = zFirst ? 1 : 0;
        if (trays[slot] == null) trays[slot] = new DistrictWiring(this, zFirst);
        return trays[slot];
    }

    // Same two-wide E6 gallery as the editor. Keep only the readings once the player leaves this tab.
    static final class WalkSummary {

        final int distance, unseen, stop, sector;

        WalkSummary(CampusWalk.Route route, CampusPlan plan) {
            stop = route.obstruction;
            distance = stop < 0 ? route.door : -1;
            unseen = route.missing;
            Part at = stop < 0 ? null : route.path.get(stop).part;
            sector = at == null ? -1 : plan.sector(plan.west + at.x, plan.north + at.z);
        }
    }

    WalkSummary walk(boolean detour) {
        if (walks == null) {
            CampusWalk foundry = new CampusWalk(layout, level, false);
            walks = new WalkSummary[] { new WalkSummary(foundry.direct, layout.plan),
                new WalkSummary(foundry.detour, layout.plan) };
        }
        return walks[detour ? 1 : 0];
    }

    // Count one draft plane on demand. A path inside a workshop belongs to that workshop.
    // Only retain the counters. Neither atlas coverage nor an unseen cell is evidence of air.
    static final class Footprint {

        private static final int SIDE = CampusPlan.SIDE * 16;
        final int rooms, total;
        int existing, air, blocked;

        Footprint(DistrictScene scene) {
            BitSet positions = new BitSet(SIDE * SIDE);
            for (Part p : scene.parts) if (p.room() && p.bay != null) mark(positions, p);
            rooms = positions.cardinality();
            for (Part p : scene.parts)
                if (p.kind == Kind.WAY || p.kind == Kind.WALK || p.kind == Kind.ACCESS) mark(positions, p);
            total = positions.cardinality();
            CampusPlan plan = scene.layout.plan;
            Survey page = scene.layout.page;
            int dy = scene.layout.floors.get(scene.level).y - page.origin.y;
            if (page.origin.dimension != plan.dimension || dy < 0 || dy >= page.height) return;
            int left = page.origin.x - plan.west, north = page.origin.z - plan.north;
            for (int z = Math.max(0, -north); z < Math.min(page.depth, SIDE - north); z++)
                for (int x = Math.max(0, -left); x < Math.min(page.width, SIDE - left); x++) {
                    if (!positions.get((north + z) * SIDE + left + x)) continue;
                    Cell cell = page.at(x, dy, z);
                    if (CampusLayout.protectedCell(cell)) continue;
                    if (cell == Cell.AIR) air++;
                    else if (cell == Cell.EARTH || cell == Cell.PAVING) existing++;
                    else blocked++;
                }
        }

        private static void mark(BitSet positions, Part p) {
            for (int z = p.z; z < p.z + p.depth; z++) {
                int from = z * SIDE + p.x;
                positions.set(from, from + p.width);
            }
        }

        int unseen() {
            return total - existing - air - blocked;
        }
    }

    Footprint footprint() {
        if (footprint == null) footprint = new Footprint(this);
        return footprint;
    }

    DistrictScene(CampusLayout layout, int district, int level) {
        this.layout = layout;
        this.district = district;
        this.level = level;
        style = campus() ? layout.floors.base : layout.floors.style(district);
        height = layout.floors.get(level).height;
        left = campus() ? 0 : 48 * (district % 3);
        north = campus() ? 0 : 48 * (district / 3);
        secondary = district % 3 != 1 && district / 3 != 1;
        for (Part p : layout.parts) {
            if (p.level != level || !campus() && p.district != district) continue;
            parts.add(p);
            if (p.district != 4 && (p.kind == Kind.ACCESS || p.kind == Kind.WALK)) {
                approaches++;
                length += p.width * p.depth / 2;
            }
            if (campus()) {
                if (p.room() && p.bay != null) {
                    count++;
                    area += p.width * p.depth;
                }
                continue;
            }
            int x = p.x - left, z = p.z - north;
            if (p.room()) {
                count++;
                area += p.width * p.depth;
            } else if (p.kind == Kind.WAY) {
                box(0x627584, x, z, p.width, p.depth, -.4, 0);
            } else if (p.kind == Kind.ACCESS || p.kind == Kind.WALK) {
                box(0x79988f, x, z, p.width, p.depth, -.35, .01);
                box(GalleryScene.CYAN, x, z, p.width == 2 ? .12 : p.width, p.width == 2 ? p.depth : .12, .01, .04);
            } else if (p.kind == Kind.POND || p.kind == Kind.GARDEN) {
                box(p.kind == Kind.POND ? GalleryScene.BLUE : GalleryScene.LEAF, x, z, p.width, p.depth, -.2, .21);
            }
        }
    }

    boolean campus() {
        return district == 4;
    }

    void detail() {
        if (campus() || detailed) return;
        detailed = true;
        for (Part p : parts) if (p.room()) workshop(p, p.x - left, p.z - north);
        if ((layout.locked & CampusFloors.bit(district)) == 0) street();
    }

    // Projected details are clipped to this band. Never imply a rated cable, a sealed room or a build order.
    private void box(int color, double x, double z, double width, double depth, double lo, double hi) {
        hi = Math.min(height, hi);
        if (hi > lo && width > 0 && depth > 0) boxes.add(new Box(color, x, lo, z, x + width, hi, z + depth));
    }

    private void workshop(Part p, int x, int z) {
        Room r = p.roomData();
        int wall = CampusRenderer.color(p), lamp = CampusRenderer.light(p);
        int w = p.width, d = p.depth, h = p.height;
        double front = x < 24 ? x + w - .18 : x, side = z < 24 ? z + d - .18 : z;
        double sill = Math.min(1, h * .25), top = Math.min(3.6, h * .76);
        int pane = r.glass() ? GalleryScene.GLASS : GalleryScene.DARK;
        box(wall, x + .1, z + .1, w - .2, d - .2, 0, h - .32);
        box(GalleryScene.STEEL, x, z, w, d, 0, sill);
        box(GalleryScene.STEEL, x, z, w, d, h - .38, h - .14);
        box(lamp, x, z, w, d, h - .14, h);
        for (int i = 1; i < d - 1; i++) if (i % 4 != 0) box(pane, front, z + i, .18, .93, sill, top);
        for (int i = 1; i < w - 1; i++) if (i % 4 != 0) box(pane, x + i, side, .93, .18, sill, top);
        for (int i = 0; i <= d; i += 4) {
            double a = z + Math.min(i, d - .3);
            box(GalleryScene.IVORY, front, a, .18, .25, 0, h);
            box(lamp, front, a, .18, .25, .36, .58);
        }
        Room entry = p.bay.template == CampusStyle.HYBRID ? r : p.bay.template.door(r, p.slot);
        if (entry.pinned()) {
            Room path = entry.lane(p.bay.q, p.bay.curb());
            boolean east = entry.alongX();
            double a = east ? front : p.bay.left - left + path.x;
            double b = east ? p.bay.north - north + path.z : side;
            box(GalleryScene.DARK, a, b, east ? .18 : 2, east ? 2 : .18, 0, Math.min(2.25, h));
            box(lamp, a, b, east ? .18 : 2, east ? 2 : .18, 2.25, Math.min(2.52, h));
        }
        if (r.planted()) {
            for (int j = 0; j < d; j += 3) {
                box(GalleryScene.LEAF, front, z + j, .18, 1, h * .62, h - .35);
                box(GalleryScene.LIME, front, z + j, .18, .55, h * .52, h * .62);
            }
        }
    }

    // The street itself keeps its full width. Find one clear shoulder per frontage for the overhead rails.
    private void supports(int edge, int span, double h, int accent, boolean across) {
        for (int side : new int[] { edge - 1, edge + span }) {
            double beam = side < edge ? side + .25 : side;
            box(
                GalleryScene.STEEL,
                across ? 0 : beam,
                across ? beam : 0,
                across ? 48 : .75,
                across ? .75 : 48,
                h - .62,
                h);
            for (int start : new int[] { 0, 10, 28, 38 }) {
                for (int i = 0; i < 10; i++) {
                    int along = start + (i + 4) % 10;
                    int x = across ? along : side, z = across ? side : along;
                    if (!clear(x, z)) continue;
                    box(GalleryScene.IVORY, x + .25, z + .25, .5, .5, 0, h - .5);
                    box(GalleryScene.STEEL, x + .1, z + .1, .8, .8, 0, .48);
                    box(accent, x + .17, z + .17, .66, .66, .48, .68);
                    box(GalleryScene.LIGHT, x + .12, z + .12, .76, .76, h - .8, h - .62);
                    if (style == CampusStyle.TERRACES) {
                        box(GalleryScene.LEAF, x + .06, z + .06, .88, .88, .68, 1.05);
                        box(GalleryScene.LIME, x + .15, z + .15, .7, .7, 1.05, 1.23);
                    }
                    break;
                }
            }
        }
    }

    private boolean clear(int x, int z) {
        for (Part p : parts) if (p.meets(left + x, north + z, 1, 1)) return false;
        return true;
    }

    private void street() {
        int edge = secondary ? 23 : 22, span = secondary ? 3 : 5;
        int accent = style == CampusStyle.BOULEVARD ? GalleryScene.GOLD
            : style == CampusStyle.TERRACES ? GalleryScene.LIME : GalleryScene.CYAN;
        for (int side : new int[] { edge, edge + span - 1 }) {
            double line = side + (side == edge ? .16 : .72);
            box(accent, line, 0, .12, 48, 0, .025);
            box(accent, 0, line, 48, .12, 0, .025);
        }
        for (int i = 1; i < 48; i += 2) {
            box(GalleryScene.STEEL, edge, i, span, .05, 0, .015);
            box(GalleryScene.STEEL, i, edge, .05, span, 0, .015);
            if (i % 4 == 1) box(GalleryScene.IVORY, 24.4, i, .2, .94, 0, .03);
        }
        if (height < 3) return;
        double h = Math.min(height, 7);
        if (style != CampusStyle.HYBRID) supports(edge, span, h, accent, false);
        switch (style) {
            case BOULEVARD:
                for (int z = 5; z <= 41; z += 12) {
                    // Suspended gantries leave the service lanes below open.
                    box(GalleryScene.STEEL, edge, z, span, 1, h - .8, h);
                    box(GalleryScene.GOLD, edge, z, span, 1, h - .72, h - .28);
                    for (int i = 0; i < span * 2; i += 2)
                        box(GalleryScene.DARK, edge + i * .5, z, .46, 1, h - .37, h - .16);
                    box(GalleryScene.LIGHT, 23.8, z, 1.4, .65, h - .95, h - .8);
                }
                for (int i = 0; i < 3; i++)
                    box(i == 2 ? GalleryScene.GOLD : GalleryScene.COPPER, edge + .05 + i * .36, 0, .25, 48, h - .36, h);
                break;
            case ATRIUM:
            case ORBITAL:
                supports(edge, span, h, accent, true);
                boolean hull = style == CampusStyle.ORBITAL;
                for (int i = 0; i < 48; i += hull ? 6 : 4) {
                    box(GalleryScene.IVORY, edge, i, span, .23, h - .66, h - .16);
                    box(GalleryScene.CYAN, edge, i, span, .12, h - .73, h - .66);
                    box(GalleryScene.IVORY, i, edge, .23, span, h - .66, h - .16);
                }
                if (hull) {
                    box(GalleryScene.STEEL, edge, 0, span, 48, h - .14, h);
                    box(GalleryScene.STEEL, 0, edge, 48, span, h - .14, h);
                    for (int i = 2; i < 48; i += 6) box(GalleryScene.LIGHT, 24, i, 1, 2, h - .25, h - .14);
                } else for (int s : new int[] { edge, edge + span - 1 }) {
                    box(GalleryScene.GLASS, s, 0, 1, 48, h - .15, h);
                    box(GalleryScene.GLASS, 0, s, 48, 1, h - .15, h);
                }
                break;
            case TERRACES:
                // Trellises span the two rails above the path.
                for (int z = 3; z < 48; z += 8) {
                    box(GalleryScene.IVORY, edge, z, span, .45, h - .2, h);
                    for (int i = 0; i < span; i++) {
                        box(GalleryScene.LEAF, edge + i, z, 1, .7, h - .55, h - .2);
                        box(GalleryScene.LIME, edge + i, z, .38, .6, h - .8, h - .55);
                    }
                }
                break;
            default:
                break;
        }
    }
}
