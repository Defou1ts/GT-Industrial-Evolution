package com.gtie.forge;

import java.util.Arrays;
import java.util.List;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.texture.DynamicTexture;

import org.lwjgl.opengl.GL11;

import com.gtie.forge.GalleryScene.Box;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Cardinal perspective with an independent depth buffer. The inventory GUI's depth is never cleared.
 * Rasterize only when the viewpoint changes. One reusable texture, no static reference to the session.
 */
@SideOnly(Side.CLIENT)
final class GalleryRenderer {

    static final int W = CampusCamera.WIDTH * 2, H = CampusCamera.HEIGHT * 2;
    private static final int CENTER = W / 2;
    private static final double NEAR = .08, EYE = 1.62;
    private static DynamicTexture texture;
    private static Object uploaded;
    private final Object key = new Object();
    private final float[] depth = new float[W * H];
    private final List<Box> boxes;
    private final int horizon, focal;
    private double eye = EYE;
    private double x, z;
    private int dir = -1;
    private int[] pixels;
    private ServiceScene service;
    private CampusSection section;
    private CampusStreet street;
    private ThresholdScene threshold;
    private int generation = -1;

    GalleryRenderer(ThresholdScene threshold) {
        this.threshold = threshold;
        boxes = java.util.Collections.emptyList();
        horizon = focal = 0;
    }

    GalleryRenderer(CampusStreet street) {
        this.street = street;
        boxes = java.util.Collections.emptyList();
        horizon = focal = 0;
    }

    GalleryRenderer(CampusSection section) {
        this.section = section;
        boxes = java.util.Collections.emptyList();
        horizon = focal = 0;
    }

    GalleryRenderer(CampusWalk walk, CampusLayout.Part shop) {
        boxes = new GalleryScene(walk, shop).boxes;
        horizon = 95;
        focal = 127;
    }

    GalleryRenderer(CampusWalk walk, CampusLookout deck, boolean south) {
        boxes = new GalleryScene(walk, null, deck).boxes;
        horizon = south ? H / 2 + 32 : 102;
        focal = south ? 145 : 161;
        if (south) eye -= Math.min(14, walk.y - walk.layout.floors.get(0).y);
    }

    GalleryRenderer(CampusWalk walk) {
        boxes = new GalleryScene(walk).boxes;
        horizon = H / 2;
        focal = 202;
    }

    GalleryRenderer(DistrictScene scene) {
        scene.detail();
        boxes = scene.boxes;
        horizon = H / 2 + 18;
        focal = 173;
    }

    GalleryRenderer(DistrictTapScene scene) {
        this(scene, null);
    }

    GalleryRenderer(DistrictTapScene scene, TerraceWalk walk) {
        boxes = scene.boxes;
        horizon = walk == null ? H / 2 - 20 : walk.crossing() || walk.street() ? 55 : walk.downhill() ? 44 : 102;
        focal = walk == null ? 167 : 136;
    }

    GalleryRenderer(JointScene scene) {
        boxes = scene.boxes;
        horizon = 82;
        focal = 166;
    }

    GalleryRenderer(ServiceScene scene) {
        service = scene;
        boxes = scene.boxes;
        // Leave more room below the player's eye line for the hatch and the lower half of a port.
        horizon = scene.shell ? H / 2 : scene.stairs() ? H / 2 - 10 : H / 4;
        focal = 148;
    }

    // A stop's local Z fixes the tread height. A change of lane or heading also invalidates the texture.
    void render(TerraceWalk walk) {
        eye = EYE + walk.rise();
        render(walk.x(), walk.z(), walk.heading());
    }

    void render(CampusWalk walk) {
        render(walk.current().x + 1, walk.current().z + 1, walk.heading);
    }

    void render(double cx, double cz, int facing) {
        render(cx, cz, facing, 0, H / 2, 0);
    }

    // Keep the existing projection and depth buffer, cropping to the street map viewport.
    void renderCrossing(ServiceScene scene) {
        render(scene.x, scene.z, scene.heading, 15, 96, 24);
    }

    private void render(double cx, double cz, int facing, int top, int bottom, int crop) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_TEXTURE_BIT | GL11.GL_CURRENT_BIT);
        try {
            if (texture == null) texture = new DynamicTexture(W, H);
            int revision = street != null ? (street.dusk ? 1 : 0) + (street.sectors ? 2 : 0)
                : service == null ? 0 : service.generation;
            if (uploaded != key || x != cx || z != cz || dir != facing || generation != revision) {
                generation = revision;
                paint(texture.getTextureData(), cx, cz, facing);
                texture.updateDynamicTexture();
                uploaded = key;
            }
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_TEXTURE_2D);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture.getGlTextureId());
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            mesh.setColorOpaque_I(0xffffff);
            double v0 = 2.0 * crop / H, v1 = 2.0 * (crop + bottom - top) / H;
            mesh.addVertexWithUV(0, top, 0, 0, v0);
            mesh.addVertexWithUV(W / 2, top, 0, 1, v0);
            mesh.addVertexWithUV(W / 2, bottom, 0, 1, v1);
            mesh.addVertexWithUV(0, bottom, 0, 0, v1);
            mesh.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }

    void paint(int[] buffer, double cx, double cz, int facing) {
        x = cx;
        z = cz;
        dir = facing;
        if (threshold != null) {
            threshold.paint(buffer, depth);
            return;
        }
        if (street != null) {
            street.paint(buffer, depth);
            return;
        }
        if (section != null) {
            section.paint(buffer, depth, facing);
            return;
        }
        pixels = buffer;
        Arrays.fill(depth, Float.POSITIVE_INFINITY);
        for (int row = 0; row < H; row++) {
            int sky = row < horizon ? mix(0x528ab3, 0xc4e5ec, row * 254 / horizon)
                : mix(0x70939c, 0x385566, (row - horizon) * 255 / (H - horizon));
            Arrays.fill(buffer, row * W, (row + 1) * W, 0xff000000 | sky);
        }
        for (Box b : boxes) {
            switch (dir) {
                case CampusWalk.NORTH:
                    draw(b, b.x0 - x, b.x1 - x, z - b.z1, z - b.z0);
                    break;
                case CampusWalk.EAST:
                    draw(b, b.z0 - z, b.z1 - z, b.x0 - x, b.x1 - x);
                    break;
                case CampusWalk.SOUTH:
                    draw(b, x - b.x1, x - b.x0, b.z0 - z, b.z1 - z);
                    break;
                case CampusWalk.WEST:
                    draw(b, z - b.z1, z - b.z0, x - b.x1, x - b.x0);
                    break;
                default:
                    throw new IllegalArgumentException("Heading");
            }
        }
        for (int i = 0; i < depth.length; i++) if (depth[i] < Float.POSITIVE_INFINITY) {
            int mist = (int) Math.min(148, Math.max(0, depth[i] - 6) * 2);
            buffer[i] = 0xff000000 | mix(pixels[i], 0xb8e0e9, mist);
        }
        pixels = null;
    }

    private static int mix(int a, int b, int f) {
        int rb = ((a & 0xff00ff) * (256 - f) + (b & 0xff00ff) * f) >>> 8;
        int g = ((a & 0xff00) * (256 - f) + (b & 0xff00) * f) >>> 8;
        return (rb & 0xff00ff) | (g & 0xff00);
    }

    private int px(double u, double d) {
        return Math.max(0, Math.min(W, (int) Math.ceil(CENTER + focal * u / d - .5)));
    }

    private int py(double h, double d) {
        return Math.max(0, Math.min(H, (int) Math.ceil(horizon + focal * (eye - h) / d - .5)));
    }

    private void span(int i, int end, int stride, double d, int rgb) {
        for (; i < end; i += stride) {
            if (d > depth[i]) continue;
            depth[i] = (float) d;
            pixels[i] = rgb;
        }
    }

    // In a cardinal view the visible faces have constant depth per row or per column.
    private void draw(Box b, double left, double right, double near, double far) {
        if (far < NEAR || left * focal >= CENTER * far || right * focal <= -CENTER * far) return;
        boolean lit = service != null && service.shell && b.color == JointScene.PLACEMENT
            || b.color == GalleryScene.CYAN
            || b.color == GalleryScene.LIGHT
            || b.color == ServiceScene.OUTPUT_LED;
        int face = lit ? b.color : mix(b.color, 0x122538, 24);
        if (near >= NEAR) {
            int start = px(left, near), end = px(right, near), bottom = py(b.y0, near);
            for (int y = py(b.y1, near); y < bottom; y++) span(y * W + start, y * W + end, 1, near, face);
        }
        near = Math.max(near, NEAR);
        if (left > 0 || right < 0) {
            double u = left > 0 ? left : right;
            int a = px(u, near), c = px(u, far), limit = Math.max(a, c);
            int side = lit ? face : mix(b.color, 0x0d2534, 61);
            for (int i = Math.min(a, c); i < limit; i++) {
                double d = focal * u / (i + .5 - CENTER);
                if (d >= near && d <= far) span(py(b.y1, d) * W + i, py(b.y0, d) * W + i, W, d, side);
            }
        }
        if (b.y0 <= eye && b.y1 >= eye) return;
        double h = b.y0 > eye ? b.y0 : b.y1;
        int a = py(h, near), c = py(h, far), limit = Math.max(a, c);
        int color = h < eye || lit ? b.color : mix(b.color, 0x112c3e, 84);
        for (int row = Math.min(a, c); row < limit; row++) {
            double d = focal * (eye - h) / (row + .5 - horizon);
            if (d >= near && d <= far) span(row * W + px(left, d), row * W + px(right, d), 1, d, color);
        }
    }
}
