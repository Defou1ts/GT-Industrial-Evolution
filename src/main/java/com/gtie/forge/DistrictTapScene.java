package com.gtie.forge;

import static com.gtie.forge.GalleryScene.COPPER;
import static com.gtie.forge.GalleryScene.CYAN;
import static com.gtie.forge.GalleryScene.DARK;
import static com.gtie.forge.GalleryScene.GLASS;
import static com.gtie.forge.GalleryScene.GOLD;
import static com.gtie.forge.GalleryScene.IVORY;
import static com.gtie.forge.GalleryScene.LEAF;
import static com.gtie.forge.GalleryScene.LIGHT;
import static com.gtie.forge.GalleryScene.STEEL;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.GalleryScene.Box;

/** One room at player height, on demand. The central marker denotes a proposed tray outlet only. */
final class DistrictTapScene {

    final List<Box> boxes = new ArrayList<>();
    private final int w, d, lamp;
    private final double top;
    final int inward, doorX, doorZ;
    final boolean alongX;

    DistrictTapScene(Part room, boolean linked) {
        w = room.width;
        d = room.depth;
        top = Math.min(6, room.height);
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
        box(DARK, 0, 0, w, d, top, top + .12);
        for (int i = 0; i < w; i++) {
            box(DARK, i, 0, .035, d, 0, .01);
            if (i % 3 == 1) {
                box(STEEL, i, 0, .5, d, top - .18, top);
                box(LIGHT, i + .1, .3, .3, d - .6, top - .20, top - .18);
            }
        }
        for (int i = 0; i < d; i++) box(DARK, 0, i, w, .035, 0, .01);
        for (int side = 0; side < 4; side++) {
            boolean across = side % 2 == 0;
            int length = across ? w : d;
            for (int i = 0; i < length; i++) {
                boolean entry = inward >= 0 && side == face && (i == opening - 1 || i == opening);
                boolean rib = i == length - 1 || i % 4 == 0;
                double x = across ? i : side == CampusWalk.WEST ? 0 : w - .14;
                double z = across ? (side == CampusWalk.NORTH ? 0 : d - .14) : i;
                double dx = across ? 1 : .14, dz = across ? .14 : 1;
                box(rib ? DARK : wall, x, z, dx, dz, entry ? 2.2 : 0, top);
                box(entry ? GOLD : lamp, x - .04, z - .04, dx + .08, dz + .08, 2.2, 2.32);
                if (entry) continue;
                box(DARK, x - .04, z - .04, dx + .08, dz + .08, 0, .34);
                if (!rib && room.roomData()
                    .glass(i * 4 / length)) {
                    box(GLASS, x - .02, z - .02, dx + .04, dz + .04, .75, 2.15);
                    box(IVORY, x - .05, z - .05, dx + .1, dz + .1, .68, .76);
                }
                if (!rib && i % 4 == 2) {
                    box(STEEL, x - .28, z - .28, dx + .56, dz + .56, 0, .55);
                    box(
                        room.roomData()
                            .planted() ? LEAF : COPPER,
                        x - .21,
                        z - .21,
                        dx + .42,
                        dz + .42,
                        .55,
                        .94);
                }
            }
        }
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
