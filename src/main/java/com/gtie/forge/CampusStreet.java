package com.gtie.forge;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.GalleryScene.Box;

/** Two designed rooms only. The pavement and camera positions imply no surveyed clearance. */
final class CampusStreet {

    static final int LABEL_W = 22, LABEL_H = 14;

    static final class Entrance {

        final Part room;
        final CampusSection.Door door;
        final int inward;
        private final double x, z;
        int left = -1, top;

        Entrance(Part room, DistrictTapScene scene) {
            this.room = room;
            inward = scene.inward;
            door = inward < 0 ? null : new CampusSection.Door(room, scene);
            x = room.x + scene.entryX();
            z = room.z + scene.entryZ();
        }

        boolean shown() {
            return left >= 0;
        }

        boolean hit(double u, double v) {
            return shown() && u >= left && u < left + LABEL_W && v >= top && v < top + LABEL_H;
        }

        void locate(StreetLens lens) {
            left = -1;
            if (door == null) return;
            double u = x, v = z;
            if (inward == CampusWalk.EAST) u -= .56;
            if (inward == CampusWalk.WEST) u += .56;
            if (inward == CampusWalk.NORTH) v += .56;
            if (inward == CampusWalk.SOUTH) v -= .56;
            int col = lens.opening(u, v);
            if (col < 0) return;
            left = Math.max(1, Math.min(CampusCamera.WIDTH - LABEL_W - 1, col / 2 - LABEL_W / 2));
            top = Math.max(1, lens.lintel(u, v) / 2 - LABEL_H - 2);
        }
    }

    final Entrance first, second;
    final int bearing;
    boolean dusk, sectors;
    private final StreetLens lens;
    private final DistrictTapScene a, b;
    private final double x, z;

    static int initial(Part p, Part q) {
        int one = CampusPair.inward(p), two = CampusPair.inward(q);
        int turn = (two - one + 4) % 4;
        if (turn == 1 || turn == 3) return (one * 2 + (turn == 1 ? 1 : 7)) % 8;
        // Opposing entrances share a street. Look down the gap between their facades.
        return turn == 2 ? (one * 2 + 2) % 8 : one * 2;
    }

    CampusStreet(Part p, Part q, Part focus, Walls walls, int orbit, boolean near) {
        bearing = near ? 2 * CampusPair.inward(focus) : orbit;
        lens = new StreetLens(bearing);
        if (near) {
            DistrictTapScene face = DistrictTapScene.frontage(focus, -1);
            Entrance door = new Entrance(focus, face);
            if (door.door == null) throw new IllegalArgumentException("Missing entrance");
            Part peer = focus == p ? q : p;
            double distance = setback(door, peer);
            x = door.x - distance * lens.dx;
            z = door.z - distance * lens.dz;
            a = focus == p ? face : DistrictTapScene.frontage(p, -1);
            b = focus == q ? face : DistrictTapScene.frontage(q, -1);
        } else {
            double midX = (Math.min(p.x, q.x) + Math.max(p.x + p.width, q.x + q.width)) * .5;
            double midZ = (Math.min(p.z, q.z) + Math.max(p.z + p.depth, q.z + q.depth)) * .5;
            double distance = Math.max(fit(p, midX, midZ), fit(q, midX, midZ));
            x = midX - distance * lens.dx;
            z = midZ - distance * lens.dz;
            a = DistrictTapScene.frontage(p, mask(p, focus, walls));
            b = DistrictTapScene.frontage(q, mask(q, focus, walls));
        }
        lens.at(x, z);
        first = new Entrance(p, a);
        second = new Entrance(q, b);
    }

    private static double setback(Entrance entry, Part peer) {
        double distance = 4.75;
        if (entry.x >= peer.x && entry.x <= peer.x + peer.width) {
            if (entry.inward == CampusWalk.NORTH && peer.z > entry.z)
                distance = Math.min(distance, peer.z - entry.z - .4);
            if (entry.inward == CampusWalk.SOUTH && peer.z + peer.depth < entry.z)
                distance = Math.min(distance, entry.z - peer.z - peer.depth - .4);
        }
        if (entry.z >= peer.z && entry.z <= peer.z + peer.depth) {
            if (entry.inward == CampusWalk.WEST && peer.x > entry.x)
                distance = Math.min(distance, peer.x - entry.x - .4);
            if (entry.inward == CampusWalk.EAST && peer.x + peer.width < entry.x)
                distance = Math.min(distance, entry.x - peer.x - peer.width - .4);
        }
        return Math.max(.75, distance);
    }

    private int mask(Part room, Part focus, Walls walls) {
        if (walls == Walls.CLOSED || walls == Walls.ONE && room != focus) return -1;
        int mask = 0;
        if (x < room.x) mask |= 1 << CampusWalk.WEST;
        if (x > room.x + room.width) mask |= 1 << CampusWalk.EAST;
        if (z < room.z) mask |= 1 << CampusWalk.NORTH;
        if (z > room.z + room.depth) mask |= 1 << CampusWalk.SOUTH;
        return mask;
    }

    private double fit(Part room, double midX, double midZ) {
        double distance = 0;
        for (int i = 0; i < 4; i++) {
            double u = room.x - midX + (i % 2) * room.width;
            double v = room.z - midZ + (i / 2) * room.depth;
            double width = Math.abs(lens.across(u, v)) * StreetLens.FOCAL / (StreetLens.WIDTH * .5 - 19);
            double height = Math.max(4.2, Math.min(6, room.height) - StreetLens.EYE + .25) * 1.95;
            distance = Math.max(distance, Math.max(width, height) - lens.forward(u, v));
        }
        return distance;
    }

    Entrance entrance(Part room) {
        return room == first.room ? first : room == second.room ? second : null;
    }

    Part pick(double u, double v) {
        return first.hit(u, v) ? first.room : second.hit(u, v) ? second.room : null;
    }

    private float[] visible;

    int panel(Part room, double u, double v) {
        return entrance(room) == null ? -1 : lens.panel(room, u, v, visible);
    }

    void paint(int[] pixels, float[] depth) {
        visible = depth;
        lens.sectors = sectors;
        lens.start(pixels, depth, dusk);
        lens.pavement(first.room);
        lens.pavement(second.room);
        room(first.room, a);
        room(second.room, b);
        for (Box window : a.panes) lens.box(window, first.room.x, first.room.z, true);
        for (Box window : b.panes) lens.box(window, second.room.x, second.room.z, true);
        first.locate(lens);
        second.locate(lens);
        if (first.shown() && second.shown()
            && Math.abs(first.left - second.left) < LABEL_W + 1
            && Math.abs(first.top - second.top) < LABEL_H + 1) {
            second.top = first.top > LABEL_H + 1 ? first.top - LABEL_H - 1 : first.top + LABEL_H + 1;
        }
        lens.finish();
    }

    private void room(Part room, DistrictTapScene scene) {
        lens.lamp = CampusRenderer.light(room);
        for (Box box : scene.boxes) lens.box(box, room.x, room.z, false);
    }
}
