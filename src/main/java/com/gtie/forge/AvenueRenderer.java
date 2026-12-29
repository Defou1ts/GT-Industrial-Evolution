package com.gtie.forge;

import net.minecraft.client.renderer.Tessellator;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Fixed north-facing perspective from the south approach, plus a dimensioned elevation of the same wall. */
@SideOnly(Side.CLIENT)
final class AvenueRenderer {

    private static final int IVORY = 0xe1efec, STEEL = 0x385566, EDGE = 0x1b3441, GLASS = 0x397894, CYAN = 0x5ef3f4,
        GOLD = 0xffbc53, STRIPE = 0x67fee1;
    private static final double EYE = 1.62, CENTER = 72.5, FOCAL = 101, HORIZON = 84;
    private Tessellator mesh;
    private double eyeZ, scale;
    private Part elevation;

    private void vertex(double x, double y, double z) {
        double ratio = FOCAL / Math.max(.5, eyeZ - z);
        mesh.addVertex(98 + (x - CENTER) * ratio, HORIZON + (EYE - y) * ratio, 0);
    }

    private void rect(int color, double x, double y, double right, double bottom) {
        mesh.setColorOpaque_I(color);
        mesh.addVertex(x, y, 0);
        mesh.addVertex(right, y, 0);
        mesh.addVertex(right, bottom, 0);
        mesh.addVertex(x, bottom, 0);
    }

    private void front(int color, double z, double x, double end, double low, double high) {
        if (z > eyeZ - .5) return;
        mesh.setColorOpaque_I(color);
        vertex(x, low, z);
        vertex(end, low, z);
        vertex(end, high, z);
        vertex(x, high, z);
    }

    private void flat(int color, double x, double end, double z, double far, double y) {
        z = Math.min(z, eyeZ - .5);
        if (z <= far) return;
        mesh.setColorOpaque_I(color);
        vertex(x, y, z);
        vertex(end, y, z);
        vertex(end, y, far);
        vertex(x, y, far);
    }

    private void side(int color, double x, double start, double end, double low, double high) {
        if (elevation != null) {
            double axis = elevation.z + elevation.depth * .5;
            double unit = elevation.bay.id == 30 ? -scale : scale;
            double base = 78 + elevation.height * scale * .5;
            rect(color, 98 + (start - axis) * unit, base - high * scale, 98 + (end - axis) * unit, base - low * scale);
            return;
        }
        end = Math.min(end, eyeZ - .5);
        if (end <= start) return;
        mesh.setColorOpaque_I(color);
        vertex(x, low, start);
        vertex(x, low, end);
        vertex(x, high, end);
        vertex(x, high, start);
    }

    void render(CampusAvenue street, Tessellator buffer) {
        mesh = buffer;
        eyeZ = street.z + .75;
        elevation = street.closeUp ? street.current() : null;
        if (elevation != null) {
            scale = Math.min(172.0 / elevation.depth, 108.0 / elevation.height);
            for (int i = 6; i < 196; i += 12) rect(0x193942, i, 12, i + .35, 142);
            for (int i = 12; i < 154; i += 12) rect(0x193942, 4, i, 192, i + .35);
            workshop(street, elevation);
            elevation = null;
            return;
        }
        rect(0x5092b1, 0, 0, 196, HORIZON);
        rect(0x7db9cb, 0, 37, 196, HORIZON);
        rect(0xadd7db, 0, 63, 196, HORIZON);
        rect(0x49606a, 0, HORIZON, 196, 154);
        ground(street);
        flat(EDGE, 60, 84, 84, 60, -.3);
        for (int i = 62; i < 84; i += 3) {
            flat(0x24414f, 60, 84, i + .24, i, -.28);
            flat(0x375865, i, i + .17, 84, 60, -.28);
        }
        for (Part p : street.features) if (p.kind == Kind.POST || p.kind == Kind.CORE && p.z < 60) core(p);
        for (Part p : street.features) if (p.kind == Kind.WALK && p.z < 84) gallery(p, p.y - street.floor);
        for (Part p : street.features) if (p.kind == Kind.WALK && p.z == 84) gallery(p, p.y - street.floor);
        for (Part p : street.features) if (p.kind == Kind.CORE && p.z > 84) core(p);
        if (street.arch) gate(street.height, street.layout.floors.base);
        for (Part p : street.fronts) workshop(street, p);
        if (street.stop >= 0) {
            double z = street.stop + .92;
            front(0x612f35, z, 71, 74, .4, 1.35);
            for (int i = 0; i < 6; i++) front(0xff9065, z, 71 + .5 * i, 71.25 + .5 * i, .48, 1.27);
        }
    }

    private void ground(CampusAvenue street) {
        flat(EDGE, 69.75, 75.25, 144, 84, 0);
        flat(0x56717b, 70, 75, 144, 84, 0);
        flat(0x78949a, 71, 74, 144, 84, 0);
        for (int i = 84; i < 144; i += 3) {
            flat(STEEL, 70, 75, i + .05, i, 0);
            flat(IVORY, 72.44, 72.56, i + 1, i + .14, 0);
            for (int s = -1; s <= 1; s += 2) {
                double x = CENTER + s * 2.15;
                flat(GOLD, x - .05, x + .05, i + 2.9, i, 0);
                flat(CYAN, x - .16, x + .16, i + .9, i + .5, 0);
            }
        }
        for (Part p : street.features) {
            if (p.kind == Kind.ACCESS) {
                flat(0x93d7bb, p.x, p.x + p.width, p.z + p.depth, p.z, 0);
            } else if (p.kind == Kind.POND) {
                double edge = p.x + p.width, end = p.z + p.depth;
                flat(IVORY, p.x, edge, end, p.z, 0);
                flat(0x2a8099, p.x + .45, edge - .45, end - .45, p.z + .45, 0);
                for (int i = 1; i <= 16; i++) {
                    double shift = i % 3 * .45;
                    flat(
                        i % 2 == 0 ? 0x4ab7cb : 0x89d7dd,
                        p.x + .7 + shift,
                        edge - 1.6 + shift,
                        p.z + i + .28,
                        p.z + i,
                        0);
                }
                double rim = p.x < CENTER ? edge - .25 : p.x + .25;
                for (int i = 1; i < 18; i += 4) {
                    double at = p.z + i;
                    front(STEEL, at, rim - .14, rim + .14, 0, 1.1);
                    front(CYAN, at, rim - .18, rim + .18, .78, 1.06);
                }
            }
        }
    }

    private void gallery(Part p, double y) {
        int end = p.x + p.width, z = p.z + p.depth;
        flat(STEEL, p.x, end, z, p.z, y);
        front(IVORY, z, p.x, end, y - .35, y);
        if (p.depth > p.width) {
            int x = p.x < 72 ? end : p.x;
            side(IVORY, x, p.z, z, y - .4, y);
            side(CYAN, x, p.z, z, y + .92, y + 1.04);
            for (int i = p.z; i < z; i += 3) side(STEEL, x, i, i + .2, y, y + 1);
        } else if (p.z == 57 || p.z == 84 && p.width == 30) {
            int edge = p.z == 84 ? p.z : z;
            front(CYAN, edge, p.x, end, y + .92, y + 1.04);
            for (int i = p.x; i < end; i += 3) front(STEEL, edge, i, i + .2, y, y + 1);
        }
    }

    private void core(Part p) {
        double end = p.x + p.width, z = p.z + p.depth;
        front(STEEL, z, p.x, end, 0, p.height);
        if (p.kind == Kind.POST) {
            front(IVORY, z, p.x, end, .14, p.height);
            front(GLASS, z, p.x + .32, end - .32, p.height * .29, p.height - .4);
            for (int i = p.x + 1; i < end; i++) front(STEEL, z, i, i + .12, p.height * .29, p.height - .4);
            front(GOLD, z, p.x, end, p.height - .32, p.height - .12);
            return;
        }
        for (int i = 0; i < 6; i++) {
            double y = p.height * i / 6.0;
            front(GLASS, z, p.x + .4, end - .4, y + .07, y + p.height * .14);
            front(i % 2 == 0 ? IVORY : CYAN, z, p.x + .35, end - .35, y, y + .09);
        }
        front(IVORY, z, p.x, p.x + .4, 0, p.height);
        front(IVORY, z, end - .4, end, 0, p.height);
        front(GOLD, z, p.x + .55, p.x + 1, 0, p.height);
    }

    private void gate(int height, CampusStyle style) {
        double top = Math.min(9, height - 1), z = 96;
        if (style != CampusStyle.HYBRID) {
            portal(style, top, z);
            return;
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            double x = CENTER + sign * 3.5;
            side(STEEL, x - sign, 94, z, 0, top);
            side(CYAN, x - sign, 94.6, 94.8, 0, top);
            front(STEEL, z, x - 1, x + 1, 0, top - .3);
            front(IVORY, z, x - .75, x + .75, .32, top - .33);
            front(EDGE, z, x - .34, x + .34, .64, top - .41);
            front(CYAN, z, x - .14, x + .14, .7, top - .49);
            front(IVORY, z, x - 1, x + 1, 0, .4);
            front(0x72b76a, z, x - .92, x + .92, .4, .7);
        }
        front(EDGE, z, 68, 77, top - .96, top);
        front(IVORY, z, 68, 77, top - .72, top - .12);
        front(CYAN, z, 69, 76, top - .9, top - .75);
        front(STEEL, z, 71.45, 73.55, top - .78, top);
        for (int i = 0; i < 3; i++) front(CYAN, z, 71.9 + i * .47, 72.15 + i * .47, top - .62, top - .16);
    }

    // Inside the same checked nine-by-two portal. Keep the middle five columns open below the lintel.
    private void portal(CampusStyle style, double top, double z) {
        boolean steel = style == CampusStyle.BOULEVARD;
        int trim = steel ? GOLD : style == CampusStyle.TERRACES ? 0x8cdb67 : CYAN;
        for (double x : new double[] { 68, 75 }) {
            double jamb = x < CENTER ? x + 2 : x;
            side(EDGE, jamb, 94, z, 0, top);
            side(trim, jamb, 94.2, 94.35, .5, top - .45);
            front(steel ? EDGE : STEEL, z, x, x + 2, 0, top);
            front(steel ? 0xab5c3c : IVORY, z, x + .13, x + 1.87, .18, top - .1);
            front(steel ? STEEL : GLASS, z, x + .42, x + 1.58, .25, top - .23);
            front(trim, z, x + .94, x + 1.06, .35, top - .4);
        }
        flat(EDGE, 68, 77, z, 94, top - .8);
        front(STEEL, z, 68, 77, top - .8, top);
        switch (style) {
            case ATRIUM:
                for (int i = 0; i < 9; i++) {
                    double drop = Math.abs(4 - i) * .16;
                    front(IVORY, z, 68 + i, 69 + i, top - drop - .31, top);
                    front(CYAN, z, 68 + i, 69 + i, top - drop - .39, top - drop - .31);
                }
                for (double x : new double[] { 68, 75 })
                    for (int i = 0; i < 3; i++) front(IVORY, z, x + .25 + i * .64, x + .42 + i * .64, .1, top - .5);
                break;
            case BOULEVARD:
                front(GOLD, z, 68, 77, top - .66, top - .08);
                for (int i = 0; i < 11; i++) front(EDGE, z, 68.15 + .8 * i, 68.54 + .8 * i, top - .61, top - .34);
                for (double x : new double[] { 68, 75 }) for (int i = 0; i < 3; i++)
                    front(i == 1 ? GOLD : 0xcd7843, z, x + .26 + i * .48, x + .52 + i * .48, 0, top - .76);
                front(EDGE, z, 71.5, 73.5, top - .96, top - .46);
                front(0xffe4a3, z, 71.7, 73.3, top - .89, top - .71);
                break;
            case TERRACES:
                for (double x : new double[] { 68, 75 }) {
                    for (double y = .16; y < top - 1; y += 1.2) {
                        front(IVORY, z, x, x + 2, y, y + .27);
                        front(0x438257, z, x + .08, x + 1.92, y + .27, y + .66);
                        front(trim, z, x + .16, x + .85, y + .66, y + .88);
                    }
                }
                for (int i = 0; i < 18; i++)
                    front(i % 3 == 0 ? trim : 0x448c55, z, 68 + i * .5, 68.5 + i * .5, top - .92 + .14 * (i % 3), top);
                break;
            case ORBITAL:
                front(IVORY, z, 68, 77, top - .63, top);
                front(EDGE, z, 70, 75, top - .48, top - .1);
                for (double x : new double[] { 68.2, 75.2 }) for (double y = .4; y < top - .55; y += .5) {
                    front(EDGE, z, x, x + 1.6, y, y + .24);
                    front(GOLD, z, x + .25, x + .52, y, y + .24);
                }
                for (int i = 0; i < 5; i++) front(CYAN, z, 70.45 + i * .82, 71.23 + i * .82, top - .34, top - .23);
                break;
            default:
                throw new IllegalStateException();
        }
    }

    private void workshop(CampusAvenue street, Part p) {
        Room room = p.roomData();
        int wall = CampusRenderer.color(p), lamp = CampusRenderer.light(p);
        double x = CampusAvenue.wall(p), start = p.z, end = start + p.depth, high = p.height;
        int door = CampusAvenue.opening(p);
        side(wall, x, start, end, 0, high);
        side(STEEL, x, start, end, 0, high * .12);
        side(EDGE, x, start, end, high * .82, high * .94);
        side(lamp, x, start, end, high * .85, high * .89);
        side(IVORY, x, start, end, high * .96, high);
        for (int i = 0; i < 4; i++) {
            double left = start + CampusFacade.edge(i, p.depth), right = start + CampusFacade.edge(i + 1, p.depth);
            double span = right - left;
            double sill = high * (room.glass(i) ? .15 : .43);
            boolean highlight = p == street.current() && i == street.section;
            side(highlight ? STRIPE : EDGE, x, left + span * .045, right - span * .045, sill - .05 * high, .8 * high);
            side(GLASS, x, left + span * .085, right - span * .085, sill, .75 * high);
            side(0x6abacc, x, left + span * .085, right - span * .085, .61 * high, .75 * high);
            side(0xb7e9ef, x, left + span * .085, right - span * .085, .69 * high, .715 * high);
            side(STEEL, x, left + span * .47, left + span * .53, sill, .77 * high);
            side(highlight ? STRIPE : IVORY, x, left, left + span * .045, 0, high);
            if (highlight) side(STRIPE, x, left, right, .92 * high, .96 * high);
            if (room.planted() && (door < 0 || left > door + 1 || right < door - 1)) {
                side(EDGE, x, left + .1, right - .1, 0, .1 * high);
                side(0x6dab57, x, left + .12, right - .12, .1 * high, .19 * high);
                side(0x9acf67, x, left + .19, right - .23, .16 * high, .23 * high);
            }
        }
        if (door >= 0) {
            double h = Math.min(2.2, high * .8);
            side(EDGE, x, door - 1, door + 1, 0, h);
            side(lamp, x, door - 1, door + 1, h - .14, h);
            side(GOLD, x, door - 1, door + 1, 0, .08);
            for (int sign = -1; sign <= 1; sign += 2)
                side(IVORY, x, door + sign * .91 - .05, door + sign * .91 + .05, 0, h);
        }
        if (elevation == null) {
            front(wall, end, p.x, p.x + p.width, 0, high);
            front(IVORY, end, p.x, p.x + p.width, high * .94, high);
            front(lamp, end, p.x, p.x + p.width, high * .85, high * .89);
        }
    }
}
