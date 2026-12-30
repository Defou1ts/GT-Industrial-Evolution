package com.gtie.forge;

import java.util.Arrays;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.GalleryScene.Box;

/** Orthographic view of the lower storey of two rooms. Both use the same scale and campus coordinates. */
final class CampusSection {

    static final int WIDTH = CampusCamera.WIDTH * 2, HEIGHT = CampusCamera.HEIGHT * 2;

    enum Walls {
        OPEN,
        ONE,
        CLOSED
    }

    private final Part a, b, focus;
    private final Walls walls;
    private final boolean surveyLines;
    private Door firstDoor, secondDoor;
    private final byte[] hits = new byte[WIDTH * HEIGHT];
    private final double centerX, centerZ;
    private int[] pixels;
    private float[] depth;
    private double cosine, sine, scale;
    private int mask;

    CampusSection(Part first, Part second, Part selected, Walls walls) {
        this(first, second, selected, walls, false);
    }

    CampusSection(Part first, Part second, Part selected, Walls walls, boolean surveyLines) {
        this.surveyLines = surveyLines;
        a = first;
        b = second;
        focus = selected;
        this.walls = walls;
        centerX = (Math.min(a.x, b.x) + Math.max(a.x + a.width, b.x + b.width)) * .5;
        centerZ = (Math.min(a.z, b.z) + Math.max(a.z + a.depth, b.z + b.depth)) * .5;
    }

    Part pick(int x, int y) {
        if (x < 0 || y < 0 || x >= WIDTH || y >= HEIGHT) return null;
        byte hit = hits[x + WIDTH * y];
        return hit == 1 ? a : hit == 2 ? b : null;
    }

    // Cosine and sine of the elevation. The camera is above and slightly to the side of each doorway.
    private static final double UP = .60, FORWARD = .80;

    void paint(int[] buffer, float[] distances, int heading) {
        double yaw = Math.toRadians(24 - 90 * heading);
        cosine = Math.cos(yaw);
        sine = Math.sin(yaw);
        double width = 2 * (centerX - Math.min(a.x, b.x)) + 1.3, depthSpan = 2 * (centerZ - Math.min(a.z, b.z)) + 1.3;
        double u = width * Math.abs(cosine) + depthSpan * Math.abs(sine);
        double v = width * Math.abs(sine) + depthSpan * Math.abs(cosine);
        scale = Math.min((WIDTH - 10) / u, (HEIGHT - 14) / (v * UP + 5.8 * FORWARD));
        mask = 1 << (sine > 0 ? CampusWalk.EAST : CampusWalk.WEST)
            | 1 << (cosine > 0 ? CampusWalk.SOUTH : CampusWalk.NORTH);
        pixels = buffer;
        depth = distances;
        Arrays.fill(depth, Float.NEGATIVE_INFINITY);
        Arrays.fill(hits, (byte) 0);
        for (int y = 0; y < HEIGHT; y++) for (int x = 0; x < WIDTH; x++) {
            int line = x % 24 == 4 || y % 24 == 10 ? 0x030708 : 0;
            pixels[y * WIDTH + x] = 0xff0c202a + line + ((HEIGHT - y) / 48) * 0x010101;
        }
        room(a, 1);
        room(b, 2);
        pixels = null;
        depth = null;
    }

    private void room(Part part, int id) {
        boolean open = walls == Walls.OPEN || walls == Walls.ONE && part == focus;
        DistrictTapScene scene = new DistrictTapScene(part, open ? mask : 0);
        box(
            id,
            part,
            new Box(part == focus ? 0x50e5c4 : 0x7097af, -.23, -.73, -.23, part.width + .23, -.49, part.depth + .23));
        for (Box block : scene.boxes) box(id, part, block);
        if (surveyLines) guides(part, scene, id);
    }

    /** The two threshold blocks are taken from the rendered entrance, never inferred from a room center. */
    static final class Door {

        final int x, z, lastX, lastZ;

        Door(Part part, DistrictTapScene scene) {
            x = part.x + scene.doorX;
            z = part.z + scene.doorZ;
            lastX = x + (scene.alongX ? 0 : 1);
            lastZ = z + (scene.alongX ? 1 : 0);
        }
    }

    Door door(Part room) {
        return room == a ? firstDoor : room == b ? secondDoor : null;
    }

    // Chunk planes intersect only the two designed footprints. No terrain or intermediate cells are sampled.
    private void guides(Part p, DistrictTapScene scene, int id) {
        double top = Math.min(p.height, 4) + .15;
        for (int x = 16 - p.x % 16; x < p.width; x += 16) {
            box(id, p, new Box(GalleryScene.CYAN, x - .08, .11, 0, x + .08, .15, p.depth));
            box(id, p, new Box(GalleryScene.CYAN, x - .08, top, 0, x + .08, top + .07, p.depth));
        }
        for (int z = 16 - p.z % 16; z < p.depth; z += 16) {
            box(id, p, new Box(GalleryScene.CYAN, 0, .11, z - .08, p.width, .15, z + .08));
            box(id, p, new Box(GalleryScene.CYAN, 0, top, z - .08, p.width, top + .07, z + .08));
        }
        if (scene.inward < 0) return;
        Door entry = new Door(p, scene);
        if (id == 1) firstDoor = entry;
        else secondDoor = entry;
        box(
            id,
            p,
            new Box(
                GalleryScene.GOLD,
                scene.doorX,
                top + .1,
                scene.doorZ,
                entry.lastX + 1 - p.x,
                top + .33,
                entry.lastZ + 1 - p.z));
    }

    // Project the top and both visible side faces. A depth test also resolves a long room in front of a short one.
    private void box(int id, Part p, Box b) {
        double x = (b.x0 + b.x1) * .5 + p.x - centerX, z = (b.z0 + b.z1) * .5 + p.z - centerZ,
            y = (b.y0 + b.y1) * .5 - 1.72;
        double near = x * sine + z * cosine;
        double cx = WIDTH * .5 + scale * (x * cosine - z * sine);
        double cy = HEIGHT * .5 + scale * (near * UP - y * FORWARD);
        double d = near * FORWARD + y * UP;
        double dx = Math.copySign((b.x1 - b.x0) * .5, sine);
        double dz = Math.copySign((b.z1 - b.z0) * .5, cosine);
        double dy = (b.y1 - b.y0) * .5;
        double xx = scale * dx * cosine, xy = scale * dx * sine * UP, xd = dx * sine * FORWARD;
        double zx = -scale * dz * sine, zy = scale * dz * cosine * UP, zd = dz * cosine * FORWARD;
        double yy = -scale * dy * FORWARD, yd = dy * UP;
        boolean lit = b.color == GalleryScene.LIGHT || b.color == GalleryScene.CYAN || b.color == GalleryScene.GOLD;
        face(id, lit ? b.color : shade(b.color, 169), cx + xx, cy + xy, d + xd, zx, zy, zd, 0, yy, yd);
        face(id, lit ? b.color : shade(b.color, 216), cx + zx, cy + zy, d + zd, xx, xy, xd, 0, yy, yd);
        face(id, b.color, cx, cy + yy, d + yd, xx, xy, xd, zx, zy, zd);
    }

    private static int shade(int rgb, int weight) {
        return ((rgb & 0xff00ff) * weight >>> 8 & 0xff00ff) | ((rgb & 0xff00) * weight >>> 8 & 0xff00);
    }

    private void face(int id, int rgb, double x, double y, double d, double ax, double ay, double ad, double bx,
        double by, double bd) {
        double determinant = ax * by - ay * bx;
        if (Math.abs(determinant) < .001) return;
        double w = Math.abs(ax) + Math.abs(bx), h = Math.abs(ay) + Math.abs(by);
        int left = Math.max(0, (int) (x - w)), right = Math.min(WIDTH, (int) Math.ceil(x + w));
        int top = Math.max(0, (int) (y - h)), bottom = Math.min(HEIGHT, (int) Math.ceil(y + h));
        double du = by / determinant, dv = -ay / determinant;
        for (int row = top; row < bottom; row++) {
            double u = ((left + .5 - x) * by - (row + .5 - y) * bx) / determinant;
            double v = ((row + .5 - y) * ax - (left + .5 - x) * ay) / determinant;
            for (int col = left; col < right; col++, u += du, v += dv) {
                if (Math.abs(u) > 1 || Math.abs(v) > 1) continue;
                int i = row * WIDTH + col;
                float distance = (float) (d + u * ad + v * bd);
                if (depth[i] > distance) continue;
                depth[i] = distance;
                pixels[i] = 0xff000000 | rgb;
                hits[i] = (byte) id;
            }
        }
    }
}
