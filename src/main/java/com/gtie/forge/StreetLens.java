package com.gtie.forge;

import com.gtie.forge.GalleryScene.Box;

/** Perspective at player height. A column crosses the XZ footprint of a box over one depth interval. */
final class StreetLens {

    static final int WIDTH = CampusSection.WIDTH, HEIGHT = CampusSection.HEIGHT;
    static final double EYE = 1.62, FOCAL = 218;
    private static final int HORIZON = 158;
    private static final double NEAR = .08;
    final double dx, dz;
    private final double[] rayX = new double[WIDTH], rayZ = new double[WIDTH];
    private static final int EMISSION = 1 << 24, WINDOW = 2 << 24;
    int lamp;
    private boolean dusk;
    boolean sectors;
    private final double[] ground = new double[HEIGHT];
    private double x, z;
    private int[] pixels;
    private float[] depth;

    StreetLens(int bearing) {
        dx = Math.sin(bearing * Math.PI / 4);
        dz = -Math.cos(bearing * Math.PI / 4);
        for (int col = 0; col < WIDTH; col++) {
            double side = (col + .5 - WIDTH * .5) / FOCAL;
            rayX[col] = dx - side * dz;
            rayZ[col] = dz + side * dx;
        }
        for (int row = 0; row < HEIGHT; row++) ground[row] = FOCAL / (row + .5 - HORIZON);
    }

    double forward(double u, double v) {
        return dx * u + dz * v;
    }

    double across(double u, double v) {
        return dx * v - dz * u;
    }

    void at(double x, double z) {
        this.x = x;
        this.z = z;
    }

    private static int mix(int a, int b, int f) {
        int rb = ((a & 0xff00ff) * (256 - f) + (b & 0xff00ff) * f) >>> 8;
        int g = ((a & 0xff00) * (256 - f) + (b & 0xff00) * f) >>> 8;
        return (rb & 0xff00ff) | (g & 0xff00);
    }

    void start(int[] buffer, float[] distances, boolean sunset) {
        dusk = sunset;
        pixels = buffer;
        depth = distances;
        for (int row = 0; row < HEIGHT; row++) {
            int sky = mix(dusk ? 0x0a1936 : 0x357695, dusk ? 0xae7580 : 0xc6e3e5, Math.min(255, 255 * row / HORIZON));
            double d = EYE * ground[row];
            for (int col = 0; col < WIDTH; col++) {
                int index = row * WIDTH + col;
                int rgb = sky;
                if (row >= HORIZON) {
                    double u = x + rayX[col] * d, v = z + rayZ[col] * d;
                    boolean seam = u - Math.floor(u) < .028 || v - Math.floor(v) < .028;
                    rgb = seam && d < 18 ? 0x263f50 : 0x436070;
                    if (dusk) rgb = mix(rgb, 0x101a36, 180);
                    rgb = mix(rgb, dusk ? 0x494359 : 0x95b6c4, (int) Math.min(255, 3 * d));
                }
                pixels[index] = rgb;
                depth[index] = Float.POSITIVE_INFINITY;
            }
        }
    }

    // Shallow contact shadow on the illustrative pavement. It is never part of the room or its bill.
    void pavement(CampusLayout.Part room) {
        for (int row = HORIZON; row < HEIGHT; row++) {
            double d = EYE * ground[row];
            for (int col = 0; col < WIDTH; col++) {
                double u = x + rayX[col] * d - room.x, v = z + rayZ[col] * d - room.z;
                double gap = Math.max(Math.max(-u, u - room.width), Math.max(-v, v - room.depth));
                if (gap > 1.5) continue;
                int i = row * WIDTH + col;
                pixels[i] = mix(pixels[i], 0x071424, (int) (150 - 96 * Math.max(0, gap)));
            }
        }
    }

    // The plan origin is an exact chunk corner. Each depth sample maps back into local plan coordinates.
    private boolean boundary(int i, double d) {
        if (d > 48) return false;
        double u = x + rayX[i % WIDTH] * d, v = z + rayZ[i % WIDTH] * d;
        if (u < 0 || u > 144 || v < 0 || v > 144) return false;
        double width = Math.max(.045, d / FOCAL);
        return Math.abs(u - 16 * Math.rint(u / 16)) < width || Math.abs(v - 16 * Math.rint(v / 16)) < width;
    }

    void finish() {
        for (int i = 0; i < pixels.length; i++) {
            int rgb = pixels[i];
            if (!Float.isInfinite(depth[i])) {
                if (dusk && (rgb & EMISSION) == 0) rgb = mix(rgb, 0x0b1733, 153);
                if ((rgb & WINDOW) != 0) rgb = mix(rgb, 0x488caa, dusk ? 42 : 72);
                int mist = (int) Math.min(110, Math.max(0, depth[i] - 9) * 2);
                rgb = mix(rgb, dusk ? 0x594861 : 0xb0d9dd, mist);
            }
            if (sectors) {
                int row = i / WIDTH;
                if (Float.isFinite(depth[i]) ? boundary(i, depth[i]) : row >= HORIZON && boundary(i, EYE * ground[row]))
                    rgb = mix(rgb, GalleryScene.CYAN, 182);
            }
            pixels[i] = 0xff000000 | rgb;
        }
        pixels = null;
        depth = null;
    }

    private int column(double u, double v) {
        double d = forward(u, v);
        if (d < NEAR) return -1;
        return (int) Math.ceil(WIDTH * .5 + FOCAL * across(u, v) / d - .5);
    }

    // Intersect the actual facade plane. Never click through an opaque wall or a nearer pane.
    int panel(CampusLayout.Part room, double u, double v, float[] distances) {
        if (distances == null || !CampusPanels.eligible(room) || u < 0 || u >= WIDTH / 2 || v < 0 || v >= HEIGHT / 2)
            return -1;
        int col = (int) (2 * u), row = (int) (2 * v);
        double offset = CampusAvenue.wall(room) - x;
        if (room.bay.id == 30 ? offset >= 0 : offset <= 0) return -1;
        double d = offset / rayX[col];
        if (!Double.isFinite(d) || d < NEAR || d > distances[row * WIDTH + col] + .02) return -1;
        double rise = EYE - (row + .5 - HORIZON) * d / FOCAL;
        double j = z + rayZ[col] * d - room.z;
        if (rise < 0 || rise >= Math.min(room.height, 6) || j < 0 || j >= room.depth) return -1;
        return CampusFacade.panel((int) j, room.depth);
    }

    private static int row(double y, double d) {
        return (int) Math.ceil(HORIZON + FOCAL * (EYE - y) / d - .5);
    }

    // Project the doorway only when its centre is visible at eye level, including through the cut.
    int opening(double px, double pz) {
        double d = forward(px - x, pz - z);
        int col = column(px - x, pz - z);
        return col >= 0 && col < WIDTH && d <= depth[HORIZON * WIDTH + col] + .12 ? col : -1;
    }

    int lintel(double px, double pz) {
        return row(2.35, forward(px - x, pz - z));
    }

    void box(Box b, double ox, double oz, boolean glass) {
        double x0 = b.x0 + ox - x, x1 = b.x1 + ox - x;
        double z0 = b.z0 + oz - z, z1 = b.z1 + oz - z;
        double front = forward(dx > 0 ? x0 : x1, dz > 0 ? z0 : z1);
        if (forward(dx > 0 ? x1 : x0, dz > 0 ? z1 : z0) < NEAR) return;
        int left = 0, right = WIDTH;
        if (front >= NEAR) {
            int a = column(x0, z0), c = column(x1, z0), e = column(x0, z1), f = column(x1, z1);
            left = Math.max(0, Math.min(Math.min(a, c), Math.min(e, f)));
            right = Math.min(WIDTH, Math.max(Math.max(a, c), Math.max(e, f)));
        }
        if (left >= right) return;
        boolean lit = b.color == lamp || b.color == GalleryScene.LIGHT
            || b.color == GalleryScene.CYAN
            || b.color == GalleryScene.GOLD;
        int sideX = lit ? b.color : mix(b.color, 0x0d2334, 60);
        int sideZ = lit ? b.color : mix(b.color, 0x132c3d, 19);
        int cap = b.y0 > EYE && !lit ? mix(b.color, 0x152c40, 89) : b.color;
        for (int col = left; col < right; col++) {
            double rx = rayX[col], rz = rayZ[col];
            double nx = (rx > 0 ? x0 : x1) / rx, nz = (rz > 0 ? z0 : z1) / rz;
            double near = Math.max(NEAR, Math.max(nx, nz));
            double far = Math.min((rx > 0 ? x1 : x0) / rx, (rz > 0 ? z1 : z0) / rz);
            if (near >= far) continue;
            int first = Math.max(0, row(b.y1, b.y1 < EYE ? far : near));
            int last = Math.min(HEIGHT, row(b.y0, b.y0 > EYE ? far : near));
            int side = nx > nz ? sideX : sideZ;
            double delta = EYE - (b.y1 < EYE ? b.y1 : b.y0 > EYE ? b.y0 : EYE);
            for (int k = first; k < last; k++) {
                double roof = delta * ground[k];
                float distance = (float) Math.max(near, roof);
                int i = k * WIDTH + col;
                if (distance > depth[i]) continue;
                int rgb = roof > near ? cap : side;
                if (lit) rgb |= EMISSION;
                // Flag the closest glass in front of the opaque pass. Tint only once even through two walls.
                if (glass) rgb = pixels[i] | WINDOW;
                depth[i] = distance;
                pixels[i] = rgb;
            }
        }
    }
}
