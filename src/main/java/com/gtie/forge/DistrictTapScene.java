package com.gtie.forge;

import static com.gtie.forge.GalleryScene.BLUE;
import static com.gtie.forge.GalleryScene.COPPER;
import static com.gtie.forge.GalleryScene.CYAN;
import static com.gtie.forge.GalleryScene.DARK;
import static com.gtie.forge.GalleryScene.GLASS;
import static com.gtie.forge.GalleryScene.GOLD;
import static com.gtie.forge.GalleryScene.IVORY;
import static com.gtie.forge.GalleryScene.LEAF;
import static com.gtie.forge.GalleryScene.LIGHT;
import static com.gtie.forge.GalleryScene.LIME;
import static com.gtie.forge.GalleryScene.STEEL;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.GalleryScene.Box;

/** One room at player height, on demand. The central marker denotes a proposed tray outlet only. */
final class DistrictTapScene {

    final List<Box> boxes = new ArrayList<>();
    final List<Box> panes = new ArrayList<>();
    private final int w, d, lamp, cut;
    private final double top;
    final int inward, doorX, doorZ;
    final boolean alongX;

    DistrictTapScene(Part room, boolean linked) {
        this(room, linked, true);
    }

    DistrictTapScene(Part room, boolean linked, boolean furnished) {
        this(room, linked, furnished ? room.bay.interior(room.slot) : null);
    }

    DistrictTapScene(Part room, CampusStyle fittings) {
        this(room, null, fittings);
    }

    private DistrictTapScene(Part room, Boolean linked, CampusStyle fittings) {
        this(room, linked, fittings, -1);
    }

    // A nonnegative mask opens the roof and optionally the two walls nearest the section camera.
    DistrictTapScene(Part room, int mask) {
        this(room, null, room.bay.interior(room.slot), mask);
    }

    private DistrictTapScene(Part room, Boolean linked, CampusStyle fittings, int mask) {
        this(room, linked, fittings, mask, false);
    }

    static DistrictTapScene frontage(Part room, int mask) {
        return new DistrictTapScene(room, null, room.bay.interior(room.slot), mask, true);
    }

    static DistrictTapScene doorway(Part room, int benches, int rack) {
        return new DistrictTapScene(room, null, room.bay.interior(room.slot), -1, true, true, benches, rack);
    }

    private DistrictTapScene(Part room, Boolean linked, CampusStyle fittings, int mask, boolean street) {
        this(room, linked, fittings, mask, street, false, room.roomData().benches, room.roomData().rack);
    }

    private DistrictTapScene(Part room, Boolean linked, CampusStyle fittings, int mask, boolean street, boolean doorway,
        int benches, int rack) {
        cut = mask;
        w = room.width;
        d = room.depth;
        top = Math.min(cut < 0 ? 6 : 4, room.height);
        lamp = CampusRenderer.light(room);
        int wall = CampusRenderer.color(room);
        Room door = CampusAvenue.entrance(room);
        int face = door.alongX() ? (room.bay.q % 2 == 0 ? CampusWalk.EAST : CampusWalk.WEST)
            : (room.bay.q < 2 ? CampusWalk.SOUTH : CampusWalk.NORTH);
        int opening = door.alongX() ? room.bay.north + door.access - room.z : room.bay.left + door.access - 20 - room.x;
        // The opening spans two cells. Report the lower X/Z cell and stand between their centres.
        alongX = door.alongX();
        inward = door.pinned() && opening > 0 && opening < (alongX ? d : w) ? (face + 2) % 4 : -1;
        doorX = alongX ? face == CampusWalk.WEST ? 0 : w - 1 : opening - 1;
        doorZ = alongX ? opening - 1 : face == CampusWalk.NORTH ? 0 : d - 1;
        box(STEEL, 0, 0, w, d, -.2, 0);
        if (cut < 0) box(DARK, 0, 0, w, d, top, top + .12);
        else {
            box(DARK, 0, 0, w, d, -.55, -.2);
            if (inward >= 0) box(GOLD, doorX, doorZ, alongX ? 1 : 2, alongX ? 2 : 1, .02, .07);
        }
        for (int i = 0; i < w; i++) {
            box(DARK, i, 0, .035, d, 0, .01);
            if (cut < 0 && i % 3 == 1) {
                box(STEEL, i, 0, .5, d, top - .18, top);
                box(LIGHT, i + .1, .3, .3, d - .6, top - .20, top - .18);
            }
        }
        for (int i = 0; i < d; i++) box(DARK, 0, i, w, .035, 0, .01);
        for (int side = 0; side < 4; side++) {
            boolean across = side % 2 == 0;
            int length = across ? w : d;
            boolean front = room.bay.frontage() && side == (room.bay.id == 30 ? CampusWalk.EAST : CampusWalk.WEST);
            if (front && doorway) continue; // ThresholdScene supplies the actual block profile on this side.
            for (int i = 0; i < length; i++) {
                boolean entry = inward >= 0 && side == face && (i == opening - 1 || i == opening);
                boolean rib = i == length - 1 || i == 0 || !front && i % 4 == 0;
                double x = across ? i : side == CampusWalk.WEST ? 0 : w - .14;
                double z = across ? (side == CampusWalk.NORTH ? 0 : d - .14) : i;
                double dx = across ? 1 : .14, dz = across ? .14 : 1;
                if (cut >= 0) {
                    if ((cut & (1 << side)) != 0) {
                        if (!entry) box(wall, x, z, dx, dz, 0, .23);
                        else box(GOLD, x, z, dx, dz, .07, .14);
                        continue;
                    }
                    box(lamp, x, z, dx, dz, top, top + .10);
                    if (entry) {
                        double end = i == opening ? .88 : 0;
                        box(
                            GOLD,
                            x + (across ? end : 0),
                            z + (across ? 0 : end),
                            across ? .12 : dx,
                            across ? dz : .12,
                            0,
                            2.2);
                    }
                }
                // The four panel bits only belong to the wall facing the south avenue.
                boolean glazed = front ? room.roomData()
                    .glass(CampusFacade.panel(i, length))
                    : room.roomData()
                        .glass();
                boolean window = !entry && !rib && glazed;
                if (street && window) {
                    // Leave a real aperture. Only the nearest pane tints the street view.
                    box(wall, x, z, dx, dz, 0, .75);
                    if (top >= 4) {
                        box(wall, x, z, dx, dz, 2.15, 2.85);
                        panes.add(new Box(GLASS, x, 2.85, z, x + dx, top - .55, z + dz));
                        box(STEEL, x, z, across ? .08 : dx, across ? dz : .08, 2.85, top - .55);
                        box(DARK, x - .12, z - .12, dx + .24, dz + .24, 2.72, 2.85);
                        box(wall, x, z, dx, dz, top - .55, top);
                    } else box(wall, x, z, dx, dz, 2.15, top);
                    panes.add(new Box(GLASS, x, .75, z, x + dx, 2.15, z + dz));
                    box(STEEL, x, z, across ? .045 : dx, across ? dz : .045, .75, 2.15);
                    box(IVORY, x, z, dx, dz, 2.06, 2.11);
                } else box(rib ? DARK : wall, x, z, dx, dz, entry ? 2.2 : 0, top);
                if (street && cut < 0) {
                    box(DARK, x - .13, z - .13, dx + .26, dz + .26, top, top + .12);
                    box(lamp, x, z, dx, dz, top + .12, top + .17);
                    if (entry) {
                        box(GOLD, x, z, dx, dz, .01, .06);
                        box(IVORY, x, z, dx, dz, 2.32, 2.56);
                    }
                }
                box(entry ? GOLD : lamp, x - .04, z - .04, dx + .08, dz + .08, 2.2, 2.32);
                if (entry) continue;
                box(DARK, x - .04, z - .04, dx + .08, dz + .08, 0, .34);
                if (window) {
                    if (!street) box(GLASS, x - .02, z - .02, dx + .04, dz + .04, .75, 2.15);
                    box(IVORY, x - .05, z - .05, dx + .1, dz + .1, .68, .76);
                }
                if (!rib && i % 4 == 2) {
                    // Keep the planter's depth, but trim its overhang beside a two-cell doorway.
                    boolean jamb = inward >= 0 && side == face && (i == opening - 2 || i == opening + 1);
                    double ex = jamb && across ? 0 : .28, ez = jamb && !across ? 0 : .28;
                    box(STEEL, x - ex, z - ez, dx + 2 * ex, dz + 2 * ez, 0, .55);
                    ex -= .07;
                    ez -= .07;
                    box(
                        room.roomData()
                            .planted() ? LEAF : COPPER,
                        x - ex,
                        z - ez,
                        dx + 2 * ex,
                        dz + 2 * ez,
                        .55,
                        .94);
                }
            }
        }
        // A room editor preview has no tray survey. Omit both the outlet and its status lights.
        if (linked != null) {
            int a = w / 2, b = d / 2;
            int signal = linked ? CYAN : 0xff695c;
            box(GOLD, a - .28, b - .28, 1.56, 1.56, .01, .025);
            box(DARK, a - .17, b - .17, 1.34, 1.34, .025, .04);
            box(STEEL, a, b, 1, 1, .04, .35);
            box(signal, a + .04, b + .04, .92, .92, .35, .46);
            box(DARK, a + .12, b + .12, .76, .76, .46, .60);
            for (int i = 0; i < 3; i++) box(signal, a + .25, b + .25, .5, .5, .76 + i * .25, .81 + i * .25);
            box(STEEL, a, b, 1, 1, top - .38, top);
            box(signal, a + .1, b + .1, .8, .8, top - .41, top - .38);
        }
        if (fittings != null && top >= 3) furnish(room, face, fittings);
        if (linked == null) {
            ledge(room);
            if (room.roomData().bed != 0) greenhouse(new CampusBed(room), street, face, opening);
            if (room.roomData().terrace != 0) new TerraceScene(this, room, street).draw();
            if (rack != 0) toolRack(room, rack - 1);
            for (int side = 0; side < 2; side++) if ((benches & (1 << side)) != 0) workstation(room, side);
        }
    }

    // The two real courses have a fine frame and botanical studies in the preview only.
    private void greenhouse(CampusBed bed, boolean street, int face, int opening) {
        double z = bed.row;
        int frame = WorkshopBay.color(bed.material.cell);
        for (int n = 0; n < bed.span; n++) {
            double x = bed.left + n;
            boolean end = n == 0 || n == bed.span - 1;
            box(DARK, x, z, 1, 1, .01, .17);
            if (end) {
                box(frame, x + .02, z + .02, .96, .96, .17, 1);
                box(STEEL, x + .11, z + .11, .78, .78, 1, 1.9);
                for (int a = 0; a < 2; a++) {
                    double front = z + .065 + a * .81;
                    box(LIGHT, x + .23, front, .54, .06, 1.13, 1.81);
                    for (int k = 0; k < 3; k++)
                        box(COPPER, x + .16, front - .02, .68, .10, 1.22 + k * .21, 1.26 + k * .21);
                }
            } else {
                box(LEAF, x + .01, z + .05, .98, .90, .17, .85);
                box(0x286246, x + .05, z + .13, .90, .74, .85, .98);
                for (int t = 0; t < 3; t++) {
                    double u = x + .06 + t * .31;
                    double y = .48 + ((n + t) % 3) * .11;
                    box(t == 1 ? LIME : 0x6ab75b, u, z + .015, .26, .97, y, y + .33);
                }
                sprig(x + .32, z + .41, 1.70 - .11 * (n % 3), n);
                sprig(x + .72, z + .62, 1.36 + .11 * (n % 3), n + 1);
                if (street) panes.add(new Box(GLASS, x, 1, z + .01, x + 1, 1.94, z + .99));
                box(GLASS, x, z, .035, 1, 1, 1.94);
                box(CYAN, x + .04, z + .02, .11, .96, 1.77, 1.82);
            }
            for (int a = 0; a < 2; a++) {
                double front = z + a * .94;
                box(IVORY, x, front, 1, .06, .94, 1.02);
                box(LIGHT, x + .08, front, .84, .06, 1.88, 1.94);
                box(STEEL, x + .03, front, .04, .06, 1, 1.94);
            }
            box(end ? COPPER : GLASS, x, z, 1, 1, 1.94, 2);
        }
        if (!street || inward < 0 || cut >= 0) return;
        // Twin illuminated leaf signs distinguish the conservatory in the paired street view.
        double edge = face == CampusWalk.WEST ? -.32 : w + .02;
        boxes.add(new Box(DARK, edge, 2.36, opening - 1.6, edge + .30, 3.56, opening + 1.6));
        for (int side = -1; side <= 1; side += 2) for (int k = 0; k < 3; k++) {
            double u = opening + side * (.32 + .36 * k);
            double y = 2.49 + .24 * k;
            boxes.add(new Box(k == 2 ? LIME : LEAF, edge - .05, y, u - .28, edge + .35, y + .44, u + .28));
        }
        boxes.add(new Box(LIGHT, edge - .06, 2.38, opening - 1.55, edge + .36, 2.46, opening + 1.55));
    }

    private void sprig(double x, double z, double tip, int n) {
        box(LEAF, x - .025, z - .025, .05, .05, .94, tip);
        for (int k = 0; k < 3; k++) {
            double y = tip - .14 - k * .105;
            double side = (n + k) % 2 == 0 ? -.18 : 0;
            box(k == 0 ? LIME : LEAF, x + side, z - .09, .18, .18, y, y + .075);
            box(LIME, x + (side < 0 ? -.21 : .13), z - .055, .08, .11, y + .075, y + .14);
        }
        int bloom = n % 3 == 0 ? 0xf47b67 : n % 3 == 1 ? IVORY : GOLD;
        box(bloom, x - .11, z - .04, .22, .08, tip, tip + .08);
        box(bloom, x - .04, z - .11, .08, .22, tip, tip + .08);
        box(LIGHT, x - .045, z - .045, .09, .09, tip + .08, tip + .14);
    }

    // The lamps and case are buildable. The tool silhouettes and labels belong only to the preview.
    private void toolRack(Part room, int side) {
        int start = CampusRack.left(room), span = CampusRack.span(room), row = CampusRack.row(room, side);
        int accent = room.bay.interior(room.slot) == CampusStyle.TERRACES ? LIME : GOLD;
        for (int i = 0; i < span; i++) {
            double x = start + i;
            boolean end = i == 0 || i == span - 1;
            rackBox(side, row, DARK, x, .03, 1, .12, .04, 1.97);
            rackBox(side, row, STEEL, x + .06, .15, .88, .045, .12, 1.84);
            for (int k = 0; k < 2; k++) rackBox(side, row, IVORY, x + k * .95, .04, .05, .79, .03, 1.98);
            for (int k = 0; k < 3; k++) {
                double y = .06 + .46 * k;
                rackBox(side, row, DARK, x, .05, 1, .88, y, y + .065);
                rackBox(side, row, accent, x + .08, .93, .84, .025, y + .02, y + .05);
                if (k == 2) continue;
                for (int slot = 0; slot < 2; slot++) {
                    double u = x + .09 + slot * .44;
                    rackBox(side, row, slot == k ? COPPER : STEEL, u, .28, .38, .53, y + .08, y + .38);
                    rackBox(side, row, DARK, u + .03, .81, .32, .025, y + .16, y + .30);
                    rackBox(side, row, IVORY, u + .12, .84, .14, .015, y + .22, y + .26);
                }
            }
            rackBox(side, row, DARK, x, .05, 1, .84, 1.86, 1.99);
            rackBox(side, row, end ? LIGHT : CYAN, x + .07, .66, .86, .18, 1.81, 1.86);
            // Three sizes of hanging open-ended spanner per bay, including the split jaws.
            for (int j = 0; j < 3; j++) {
                double u = x + .21 + .29 * j, low = 1.14 + ((i + j) % 3) * .09;
                int metal = j == 1 ? IVORY : accent;
                rackBox(side, row, DARK, u - .095, .20, .19, .04, low - .04, 1.75);
                rackBox(side, row, metal, u - .036, .27, .072, .08, low, 1.57);
                rackBox(side, row, metal, u - .081, .27, .162, .08, 1.55, 1.62);
                rackBox(side, row, metal, u - .081, .27, .045, .08, 1.62, 1.70);
                rackBox(side, row, metal, u + .036, .27, .045, .08, 1.62, 1.70);
                rackBox(side, row, COPPER, u - .026, .22, .052, .19, 1.64, 1.69);
            }
        }
    }

    private void rackBox(int side, int row, int color, double x, double depth, double width, double thickness,
        double low, double high) {
        box(color, x, row + (side == 0 ? depth : 1 - depth - thickness), width, thickness, low, high);
    }

    // A one-block-deep service console. Keep every surface within its own reserved row and two-block height.
    private void workstation(Part room, int side) {
        int start = CampusBench.left(room), n = CampusBench.span(room);
        double z = side == 0 ? 2 : d - 3;
        double front = z + (side == 0 ? .88 : .04);
        double back = z + (side == 0 ? .05 : .82);
        boolean garden = room.bay.interior(room.slot) == CampusStyle.TERRACES;
        int accent = garden ? LIME : room.bay.interior(room.slot) == CampusStyle.BOULEVARD ? GOLD : CYAN;
        box(DARK, start + .04, z + .06, n - .08, .88, .06, .90);
        box(IVORY, start, z, n, 1, .9, 1);
        box(accent, start, front, n, .08, .82, .89);
        for (int i = 0; i < n; i++) {
            double x = start + i;
            box(STEEL, x + .08, front, .84, .08, .19, .76);
            box(DARK, x + .25, front, .5, .08, .61, .68);
            box(IVORY, x + .02, back, .96, .13, 1.07, 1.93);
            double face = back + (side == 0 ? .13 : -.04);
            box(DARK, x + .075, face, .85, .04, 1.13, 1.86);
            double line = face + (side == 0 ? .041 : -.02);
            box(LIGHT, x + .12, line, .76, .02, 1.78, 1.82);
            for (int j = 0; j < 5; j++) {
                double h = .11 + ((i * 3 + j * 7) % 5) * .085;
                box(j == 2 ? LIGHT : accent, x + .16 + j * .14, line, .095, .02, 1.21, 1.21 + h);
            }
            if (garden) {
                box(COPPER, x + .25, z + .34, .5, .3, 1, 1.15);
                box(LEAF, x + .18, z + .3, .64, .38, 1.15, 1.29);
                box(LIME, x + .34, z + .37, .22, .24, 1.29, 1.46);
            } else {
                box(STEEL, x + .13, z + .35, .74, .29, 1, 1.06);
                for (int k = 0; k < 3; k++) box(k == 0 ? accent : DARK, x + .22 + k * .2, z + .4, .12, .16, 1.06, 1.1);
            }
        }
    }

    private void ledge(Part room) {
        CampusTrim trim = new CampusTrim(room);
        if (trim.count[CampusTrim.ALL] == 0) return;
        PlatformDraft.Finish material = trim.material;
        int color = material == PlatformDraft.Finish.BRICK ? 0x9d6351
            : material == PlatformDraft.Finish.QUARTZ ? IVORY : STEEL;
        for (int i = 1; i < w - 1; i++) for (int j = 1; j < d - 1; j++) {
            if (trim.side(i, j) < 0) continue;
            if (trim.lamp(i, j)) {
                box(GOLD, i + .01, j + .01, .98, .98, 0, 1);
                box(LIGHT, i, j, 1, 1, .18, .82);
                box(LIGHT, i + .12, j + .12, .76, .76, 1, 1.01);
            } else box(color, i + .01, j + .01, .98, .98, 0, 1);
        }
    }

    // Preview fittings occupy only the outer half block of the three non-entry walls.
    // Keep the opening, the player's eye positions and the central outlet clear in every orientation.
    private void furnish(Part room, int entrance, CampusStyle style) {
        int rear = (entrance + 2) % 4;
        double span = rear % 2 == 0 ? w : d;
        double mid = span / 2, half = Math.min(2.75, mid - .6);
        wall(rear, DARK, mid - half, half * 2, .35, 2.68, .25);
        wall(rear, lamp, mid - half, half * 2, 2.52, 2.6, .3);
        wall(rear, STEEL, mid - half, half * 2, .22, .79, .41);
        wall(rear, IVORY, mid - half, half * 2, .79, .89, .50);
        if (style == CampusStyle.BOULEVARD) foundry(rear, mid, half);
        else if (style == CampusStyle.TERRACES) garden(rear, mid, half);
        else if (style == CampusStyle.ORBITAL) orbital(rear, mid, half);
        else terminals(rear, mid, half);
        for (int side : new int[] { (entrance + 1) % 4, (entrance + 3) % 4 }) {
            double length = side % 2 == 0 ? w : d;
            double end = length - 1;
            int accent = style == CampusStyle.BOULEVARD ? GOLD : style == CampusStyle.TERRACES ? LIME : CYAN;
            wall(side, DARK, 1, end - 1, .16, .74, .35);
            wall(side, accent, 1, end - 1, .68, .76, .46);
            for (int i = 1; i < end; i += 2) {
                wall(side, IVORY, i + .06, .86, .27, .59, .4);
                if (style == CampusStyle.TERRACES || room.roomData()
                    .planted()) {
                    wall(side, LEAF, i + .04, .9, .76, 1.02, .44);
                    wall(side, LIME, i + .3, .45, 1, 1.21 + (i % 3) * .13, .4);
                } else {
                    wall(side, DARK, i + .09, .82, 1.04, 1.68, .34);
                    wall(side, i % 3 == 0 ? lamp : accent, i + .18, .64, 1.14, 1.58, .37);
                }
            }
        }
    }

    private void terminals(int side, double mid, double half) {
        int racks = half > 2 ? 5 : 3;
        double pitch = (half * 2 - .32) / racks;
        for (int i = 0; i < racks; i++) {
            double x = mid - half + .16 + i * pitch;
            wall(side, IVORY, x, pitch - .08, .92, 2.39, .34);
            wall(side, BLUE, x + .05, pitch - .18, 1.03, 2.28, .37);
            for (int j = 0; j < 4; j++)
                wall(side, i == racks / 2 ? CYAN : GLASS, x + .1, pitch - .28, 1.1 + .29 * j, 1.26 + .29 * j, .42);
        }
    }

    private void foundry(int side, double mid, double half) {
        for (int row = 0; row < 3; row++) wall(
            side,
            row == 1 ? GOLD : COPPER,
            mid - half + .1,
            2 * half - .2,
            1.13 + row * .43,
            1.36 + row * .43,
            .39);
        for (int sign : new int[] { -1, 1 }) {
            double start = mid + sign * (half - .4) - .09;
            wall(side, STEEL, start, .18, .93, 2.4, .47);
            wall(side, LIGHT, start + .03, .12, 1.57, 1.73, .49);
        }
        if (top < 4) return;
        // Suspended gantry and unloaded hook above headroom.
        double y = Math.min(3.4, top - .52);
        box(GOLD, .42, d * .33, w - .84, .38, y, y + .25);
        box(DARK, w * .32, d * .33 - .05, .8, .48, y - .22, y + .3);
        box(STEEL, w * .32 + .34, d * .33 + .12, .1, .1, 2.53, y - .2);
        box(GOLD, w * .32 + .32, d * .33 + .1, .42, .15, 2.39, 2.55);
        box(GOLD, w * .32 + .6, d * .33 + .1, .14, .15, 2.54, 2.7);
    }

    private void garden(int side, double mid, double half) {
        wall(side, BLUE, mid - .55, 1.1, .9, 2.38, .29);
        for (int i = 0; i < 3; i++) {
            wall(side, i % 2 == 0 ? GLASS : CYAN, mid - .48 + i * .34, .28, .96, 2.35, .34);
            wall(side, STEEL, mid - .6, 1.2, .9 + i * .47, .98 + i * .47, .45);
        }
        for (int i = 0; i < 6; i++) {
            double width = (half - .68) / 3;
            double x = (i < 3 ? mid - half : mid + .68) + (i % 3) * width;
            wall(side, i % 2 == 0 ? LEAF : LIME, x, width, .89, 1.65 + (i * 3 % 5) * .17, .42);
        }
    }

    private void orbital(int side, double mid, double half) {
        wall(side, 0x0b172e, mid - half + .13, 2 * half - .26, .98, 2.42, .31);
        for (int i = 0; i < 16; i++) {
            double x = mid - half + .24 + (2 * half - .55) * (i * 7 % 17) / 17;
            double y = 1.12 + (i * 5 % 13) * .09;
            wall(side, IVORY, x, .055, y, y + .055, .35);
        }
        for (int i = -3; i <= 3; i++) {
            double width = Math.abs(i) == 3 ? .5 : Math.abs(i) == 2 ? .83 : 1.08;
            wall(side, i > 0 ? GLASS : BLUE, mid - width / 2, width, 1.61 + i * .16, 1.77 + i * .16, .38);
        }
        wall(side, CYAN, mid - .95, 1.9, 1.56, 1.65, .43);
    }

    private void wall(int side, int color, double u, double length, double low, double high, double depth) {
        if (cut >= 0 && (cut & (1 << side)) != 0) return;
        if (side % 2 == 0) box(color, u, side == CampusWalk.NORTH ? 0 : d - depth, length, depth, low, high);
        else box(color, side == CampusWalk.WEST ? 0 : w - depth, u, depth, length, low, high);
    }

    private void box(int color, double x, double z, double width, double depth, double lo, double hi) {
        boxes.add(
            new Box(color, Math.max(0, x), lo, Math.max(0, z), Math.min(w, x + width), hi, Math.min(d, z + depth)));
    }

    private static double eye(int length, int delta) {
        double center = length / 2 + .5;
        return Math.max(.85, Math.min(length - .85, center + delta * 3.2));
    }

    double entryX() {
        return doorX + (alongX ? .5 : 1);
    }

    double entryZ() {
        return doorZ + (alongX ? 1 : .5);
    }

    double eyeX(int facing) {
        return eye(w, facing == CampusWalk.EAST ? -1 : facing == CampusWalk.WEST ? 1 : 0);
    }

    double eyeZ(int facing) {
        return eye(d, facing == CampusWalk.NORTH ? 1 : facing == CampusWalk.SOUTH ? -1 : 0);
    }
}
