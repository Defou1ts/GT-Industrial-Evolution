package com.gtie.forge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.gtie.forge.CampusCamera.Box;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Batched, opaque concept geometry. Detailed fittings only for a single inspected room. */
@SideOnly(Side.CLIENT)
final class CampusRenderer {

    private static final int[] DISTRICT = { 0xb68862, 0x759fae, 0x68b4b1, 0xbb7950, 0x60dcdf, 0x71b796, 0x599a71,
        0x8cc3cb, 0x8c99bf };
    private static final int BEAM = 0xdce9e7, FRAME = 0x486573, WINDOW = 0x64cedb, GOLD = 0xffbc53;
    private final Tessellator mesh = Tessellator.instance;
    private final AvenueRenderer street = new AvenueRenderer();
    private double x, y, ax, ay, bx, by, h;
    private int pose, sx, sz;

    void render(CampusCamera camera, int screenX, int screenY, CampusLayout.Part hover, CampusAvenue avenue) {
        Minecraft mc = Minecraft.getMinecraft();
        int scale = new ScaledResolution(mc, mc.displayWidth, mc.displayHeight).getScaleFactor();
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT | GL11.GL_SCISSOR_BIT);
        try {
            GL11.glEnable(GL11.GL_SCISSOR_TEST);
            GL11.glScissor(
                screenX * scale,
                mc.displayHeight - (screenY + CampusCamera.HEIGHT) * scale,
                CampusCamera.WIDTH * scale,
                CampusCamera.HEIGHT * scale);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            mesh.startDrawingQuads();
            if (avenue != null && avenue.stairs != null) stairs(avenue.stairs);
            else if (avenue != null) street.render(avenue, mesh);
            else for (Box b : camera.visible) {
                double px = b.x + camera.panX, py = b.y + camera.panY;
                double rx = Math.abs(b.ax) + Math.abs(b.bx), rz = Math.abs(b.ay) + Math.abs(b.by);
                if (px + rx < 0 || px - rx > CampusCamera.WIDTH
                    || py + rz < 0
                    || py - rz - b.height > CampusCamera.HEIGHT) continue;
                x = px;
                y = py;
                h = b.height;
                ax = b.ay > 0 ? b.ax : -b.ax;
                ay = Math.abs(b.ay);
                bx = b.by > 0 ? b.bx : -b.bx;
                by = Math.abs(b.by);
                if (b.part.room()) {
                    pose = b.part.bay != null ? b.part.roomData().pose
                        : b.part.number == 1 ? camera.layout.floors.post : camera.layout.floors.copy;
                    sx = b.ay > 0 ? 1 : -1;
                    sz = b.by > 0 ? 1 : -1;
                }
                boolean apron = b.part.room() && b.part.bay != null && b.part.roomData().terrace != 0;
                boolean front = apron && ((b.part.bay.q & 1) == 0) == (sx > 0);
                if (apron && !front) terrace(b.part);
                if (camera.focus && camera.facade && b.part.bay != null && b.part.room()) facade(b);
                else if (camera.focus) inside(b);
                else draw(b, camera, hover == b.part);
                if (front) terrace(b.part);
            }
            mesh.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }

    // Mirror east and west so both cutaways read from the ring on the right to the stair on the left.
    // Coarse masses per landing. Only the local eye view expands the individual panels.
    private void terrace(Part room) {
        double du = 4.0 / room.width, dv = 1.0 / room.depth, rise = 1.0 / room.height;
        double u = ((room.bay.q & 1) == 0 ? 1 : -1) * sx * (1 + du);
        double mid = (room.depth % 2 == 0 ? 0 : -dv) * sz, fall = (room.roomData()
            .cascade() == 1 ? -1 : 1) * sz * dv;
        if (room.roomData()
            .stepped()) {
            block(0x47806a, u, mid - 3 * fall, du, dv, 0, rise);
            block(0x47806a, u, mid - 7 * fall, du, 3 * dv, 0, 2 * rise);
            if (room.roomData()
                .bridged()) {
                double dx = ((room.bay.q & 1) == 0 ? 1 : -1) * sx / room.width;
                block(0x47806a, u, mid - 9 * fall, du, dv, 0, 2 * rise);
                block(0x60bcd2, u + 8 * dx, mid - 8 * fall, du, 4 * dv, rise, 2 * rise);
                block(0x47806a, u + 15 * dx, mid - 8 * fall, .75 * du, 4 * dv, 0, 2 * rise);
                if (room.roomData()
                    .through()) {
                    block(0x99eadc, u + 7 * dx, mid - 5 * fall, .75 * du, dv, 2 * rise, 3 * rise);
                    block(0x47806a, u + 14 * dx, mid - 3 * fall, du, dv, 0, rise);
                    block(0x50e5c4, u + 7 * dx, mid, 2.75 * du, .25 * dv, 0, .08 * rise);
                } else block(0x99eadc, u + 10 * dx, mid - 5 * fall, 1.25 * du, dv, 2 * rise, 3 * rise);
                block(0x99eadc, u + 7 * dx, mid - 11 * fall, 2 * du, dv, 2 * rise, 3 * rise);
                block(0x79b576, u + 17 * dx, mid - 8 * fall, du / 4, 4 * dv, 2 * rise, 3 * rise);
            } else block(0x99eadc, u, mid - 9 * fall, du, dv, 2 * rise, 3 * rise);
        } else {
            block(0x47806a, u, mid - 5 * fall, du, 3 * dv, 0, rise);
            block(0x99eadc, u, mid - 7 * fall, du, dv, rise, rise * 2);
        }
        block(0x305866, u, mid + 5 * fall, du, 3 * dv, 0, rise);
        block(0x37cbde, u, mid + 7 * fall, du, dv, rise, rise * 3);
    }

    private void stairs(CampusStair route) {
        double unit = Math.min(7.7, 119 / (route.rise * .90 + 7.7));
        h = unit * .90;
        for (int i = 0; i < route.path.size(); i++) {
            CampusStair.Step step = route.path.get(i);
            project(route, step.part, unit);
            int color = i == route.obstacle ? 0xff7357 : step.landing ? WINDOW : i <= route.index ? BEAM : 0x829fae;
            if (route.obstacle >= 0 && i > route.obstacle) color = FRAME;
            boolean riser = i > 0 && step.part.y > route.path.get(i - 1).part.y;
            block(color, 0, 0, 1, 1, riser ? -1.35 : -.44, 0);
            if (step.part.width == 1) {
                block(FRAME, 0, -.96, .98, .045, 0, .9);
                block(WINDOW, 0, -.96, .98, .06, .9, 1);
                block(GOLD, 0, .85, .96, .08, 0, .03);
            } else if (step.part.depth == 1) block(GOLD, 0, .82, .96, .14, 0, .03);
            else if (step.landing) block(BEAM, 0, 0, .46, .46, 0, .04);
        }
        if (route.end() < 0) return;
        project(route, route.current().part, unit);
        double width = .58 / route.current().part.width, depth = .58 / route.current().part.depth;
        block(GOLD, 0, 0, width, depth, 0, 1.3);
        block(BEAM, 0, 0, width, depth, 1.3, 1.86);
        block(GOLD, 0, 0, width * 1.35, depth * 1.35, 2.4, 2.6);
    }

    private void project(CampusStair route, Part part, double unit) {
        double dx = (part.x + part.width * .5 - (route.east ? 82.5 : 62)) * (route.east ? -1 : 1);
        double dz = part.z + part.depth * .5 - 89;
        x = 98 + (dx * .9 - dz * .43) * unit;
        y = 79 + (dx * .19 + dz * .40 - (part.y - route.main - route.rise * .5) * .90) * unit;
        ax = unit * .45 * part.width;
        ay = .095 * unit * part.width;
        bx = -unit * .215 * part.depth;
        by = .20 * unit * part.depth;
    }

    private static int shade(int rgb, int weight) {
        return ((rgb & 0xff00ff) * weight >>> 8 & 0xff00ff) | ((rgb & 0xff00) * weight >>> 8 & 0xff00);
    }

    private void face(int color, double cx, double cy, double ux, double uy, double vx, double vy) {
        mesh.setColorOpaque_I(color);
        mesh.addVertex(cx - ux - vx, cy - uy - vy, 0);
        mesh.addVertex(cx + ux - vx, cy + uy - vy, 0);
        mesh.addVertex(cx + ux + vx, cy + uy + vy, 0);
        mesh.addVertex(cx - ux + vx, cy - uy + vy, 0);
    }

    // Horizontal coordinates from -1 to 1, elevation as a fraction of this room's height.
    private void block(int rgb, double u, double v, double du, double dv, double base, double top) {
        double cx = x + u * ax + v * bx, cy = y + u * ay + v * by;
        double side = cy - h * (top + base) * .5, half = h * (top - base) * .5;
        if (half > 0) {
            face(shade(rgb, 139), cx + du * ax, side + du * ay, dv * bx, dv * by, 0, half);
            face(shade(rgb, 193), cx + dv * bx, side + dv * by, du * ax, du * ay, 0, half);
        }
        face(rgb, cx, cy - h * top, du * ax, du * ay, dv * bx, dv * by);
    }

    // Rotate furniture in world space before converting to the two camera-facing axes.
    private void fitting(int rgb, double u, double v, double du, double dv, double base, double top) {
        if ((pose & 4) != 0) u = -u;
        for (int i = 0; i < (pose & 3); i++) {
            double old = u;
            u = -v;
            v = old;
            old = du;
            du = dv;
            dv = old;
        }
        block(rgb, u * sx, v * sz, du, dv, base, top);
    }

    private static final int[] WALL = { 0, 0xc96a49, 0xc6e3df, 0x596675 };
    private static final int[] LAMP = { 0, 0xffb03f, 0x4cf7fa, 0xb7ec65 };

    static int light(Part p) {
        if (p.bay != null && p.roomData()
            .light() != 0)
            return LAMP[p.roomData()
                .light()];
        if (p.bay != null && p.bay.frontage()) return p.bay.id == 30 ? GOLD : 0x5bfdff;
        return p.district == 3 ? GOLD : p.district == 5 ? 0x95d87a : BEAM;
    }

    static int color(Part p) {
        if (p.bay != null && p.roomData()
            .wall() != 0)
            return WALL[p.roomData()
                .wall()];
        if (p.bay != null && p.room() && p.bay.frontage()) return p.bay.id == 30 ? 0xaf6349 : 0xcfdfdc;
        switch (p.kind) {
            case CANOPY:
                return p.number;
            case ACCESS:
                return 0x7fe3bf;
            case WALK:
                return WINDOW;
            case WAY:
                return 0x517480;
            case CORE:
                return BEAM;
            case RISER:
                return GOLD;
            case RESERVE:
                return 0x546072;
            case GARDEN:
                return 0x7dc86f;
            case POND:
                return 0x50c1e5;
            case UTILITY:
                return 0x536e87;
            case LINE:
                return 0xff8375;
            case LOCK:
                return 0xffcb61;
            default:
                return DISTRICT[p.district];
        }
    }

    private void draw(Box b, CampusCamera camera, boolean hover) {
        Kind kind = b.part.kind;
        boolean selected = b.part == camera.selected;
        int rgb = color(b.part);
        boolean dim = b.part.level != camera.level;
        if (dim) rgb = shade(rgb, 166);
        if (hover) rgb = 0xffffff;
        else if (selected) rgb = 0x4ce5c0;
        if (b.part.low && !dim) {
            block(0xf0734b, 0, 0, 1, 1, 0, 1);
            block(rgb, 0, 0, .66, .66, 1, 1);
            return;
        }
        if (kind == Kind.LINE || kind == Kind.LOCK) {
            block(rgb, 0, 0, 1, 1, 0, 1);
            return;
        }
        if (kind == Kind.ACCESS) {
            block(rgb, 0, 0, 1, 1, 0, 1);
            block(FRAME, 0, 0, b.part.width == 2 ? .4 : 1, b.part.width == 2 ? 1 : .4, 1, 1);
            return;
        }
        if (kind == Kind.WAY || kind == Kind.WALK) {
            block(rgb, 0, 0, 1, 1, 0, 1);
            if (!dim) block(
                kind == Kind.WALK ? BEAM : GOLD,
                0,
                0,
                b.part.width > b.part.depth ? 1 : .10,
                b.part.width > b.part.depth ? .10 : 1,
                1,
                1);
            return;
        }
        if (kind == Kind.RESERVE || kind == Kind.POND) {
            block(rgb, 0, 0, 1, 1, 0, 1);
            block(kind == Kind.POND ? 0x28698c : 0x173137, 0, 0, .82, .82, 1, 1);
            return;
        }
        if (kind == Kind.GARDEN) {
            block(rgb, 0, 0, 1, 1, 0, .3);
            for (int i = -1; i <= 1; i++) block(shade(rgb, 210), i * .6, 0, .16, .87, .3, .92);
            return;
        }
        if (dim && camera.scale() < 1.5) {
            block(rgb, 0, 0, 1, 1, 0, 1);
            return;
        }
        block(rgb, 0, 0, 1, 1, 0, 1);
        if (h > 3 && b.part.room()) {
            double band = b.part.bay != null && b.part.roomData()
                .glass() ? .30 : .14;
            face(0x356374, x + ax, y + ay - h * .58, bx * .9, by * .9, 0, h * band);
            face(WINDOW, x + bx, y + by - h * .58, ax * .9, ay * .9, 0, h * band);
        }
        if (b.part.room() && camera.mode != CampusCamera.Mode.CUT) {
            block(shade(rgb, 181), 0, 0, .83, .83, 1, 1);
            int light = light(b.part);
            block(light, 0, 0, .67, .13, 1, 1);
            if (camera.scale() > 1.4) {
                block(light, 0, -.55, .67, .09, 1, 1);
                block(light, 0, .55, .67, .09, 1, 1);
            }
        } else if (b.part.room()) {
            block(0x1d3d4a, 0, 0, .78, .78, 1, 1);
            block(rgb, -.56, 0, .1, .57, 1, 1);
        }
        if (b.part.bay != null && b.part.roomData()
            .pinned()) {
            block(0x56ffbe, 0, 0, .98, .98, 1, 1);
            block(FRAME, 0, 0, .81, .81, 1, 1);
        }
        if (kind == Kind.POST || b.part.bay != null && (pose != 0 || selected)) {
            fitting(GOLD, -.46, .14, .14, .66, 1, 1);
            fitting(GOLD, -.14, .66, .32, .14, 1, 1);
        }
        if (selected || hover) block(hover ? 0xffffff : 0xffe083, 0, 0, .27, .27, 1, 1);
    }

    private void panel(boolean alongX, int color, double center, double offset, double width, double depth, double lo,
        double hi) {
        if (alongX) block(color, center, offset, width, depth, lo, hi);
        else block(color, offset, center, depth, width, lo, hi);
    }

    // Only the two visible faces of the selected room need individual mullions and lights.
    private void facade(Box b) {
        int wall = color(b.part), lamp = light(b.part);
        boolean glass = b.part.roomData()
            .glass();
        block(FRAME, 0, 0, 1, 1, 0, .12);
        block(wall, 0, 0, .98, .98, .12, .90);
        for (int side = 0; side < 2; side++) {
            boolean alongX = side == 0;
            boolean streetSide = !alongX && b.part.bay.frontage() && (sx > 0) == (b.part.bay.id == 30);
            int panels = streetSide ? 4 : (alongX ? b.part.width : b.part.depth) / 4 * 2 + 1;
            double radius = .93 / panels;
            for (int i = 0; i < panels; i++) {
                double c = radius * (2 * i + 1 - panels);
                boolean full = streetSide ? b.part.roomData()
                    .glass(sz > 0 ? i : 3 - i) : glass;
                double sill = full ? .16 : .40;
                panel(alongX, 0x234559, c, .982, radius * .92, .012, sill - .04, .82);
                panel(alongX, WINDOW, c, .997, radius * .78, .008, sill, .77);
                panel(alongX, 0xc4f3fc, c, 1.008, radius * .78, .006, .67, .72);
                panel(alongX, BEAM, c - radius, 1.0, .016, .026, .10, .9);
            }
            panel(alongX, BEAM, .93, 1, .016, .026, .1, .9);
            panel(alongX, lamp, 0, 1, .94, .018, .85, .89);
            CampusRooms.Room room = CampusAvenue.entrance(b.part);
            boolean eastOrSouth = (b.part.bay.q & (alongX ? 2 : 1)) == 0;
            boolean door = room.pinned() && room.alongX() != alongX && ((alongX ? sz : sx) > 0) == eastOrSouth;
            double entry = room.opening() * (alongX ? sx : sz);
            double half = 2.0 / (alongX ? room.w : room.d);
            if (door) {
                double lintel = Math.min(.76, 2.0 / b.part.height);
                panel(alongX, FRAME, entry, 1.036, half, .022, 0, lintel);
                panel(alongX, 0x102e39, entry, 1.06, half * .89, .012, 0, lintel * .94);
                for (int sign = -1; sign <= 1; sign += 2)
                    panel(alongX, lamp, entry + sign * half * .86, 1.08, half * .045, .01, .04, lintel * .95);
                panel(alongX, BEAM, entry, 1.07, half, .08, lintel, lintel + .045);
                panel(alongX, lamp, entry, 1.15, half, .01, lintel, lintel + .04);
                panel(alongX, GOLD, entry, 1.095, half, .05, 0, .022);
            }
            if (room.planted()) {
                for (int sign = -1; sign <= 1; sign += 2) {
                    if (door && Math.abs(sign * .59 - entry) < half + .25) continue;
                    panel(alongX, FRAME, sign * .59, 1.04, .24, .062, 0, .14);
                    panel(alongX, 0x7ab852, sign * .59, 1.04, .23, .055, .14, .24);
                }
            }
        }
        block(FRAME, 0, 0, 1.02, 1.02, .9, .97);
        block(wall, 0, 0, .95, .95, .97, 1);
        block(0x355060, 0, 0, .79, .78, 1, 1);
        for (int row = -1; row <= 1; row++) {
            block(BEAM, 0, row * .48, .66, .17, 1, 1.08);
            block(WINDOW, 0, row * .48, .62, .135, 1.08, 1.1);
            for (int i = -1; i <= 1; i++) block(FRAME, i * .32, row * .48, .015, .135, 1.1, 1.1);
        }
    }

    private void inside(Box b) {
        int rgb = color(b.part);
        block(FRAME, 0, 0, 1, 1, 0, .08);
        if (b.part.kind == Kind.CORE) {
            for (int step = 0; step < 10; step++)
                block(step % 2 == 0 ? BEAM : 0xaac6c9, 0, -.90 + .2 * step, .7, .1, .08, .14 + .086 * step);
            return;
        }
        if (!b.part.room()) {
            block(rgb, 0, 0, .95, .95, .08, .25);
            return;
        }
        int lamp = light(b.part);
        double sill = b.part.bay != null && b.part.roomData()
            .glass() ? .16 : .4;
        // Cut away the camera-facing walls. Fittings are decorative and excluded from bills.
        block(rgb, 0, -.96, 1, .04, .08, 1);
        block(rgb, -.96, 0, .04, 1, .08, 1);
        for (int i = 0; i < 4; i++) {
            double c = -.7 + .47 * i;
            block(WINDOW, c, -.90, .19, .02, sill, .79);
            boolean streetSide = b.part.bay != null && b.part.bay.frontage() && (sx < 0) == (b.part.bay.id == 30);
            double edge = streetSide ? (b.part.roomData()
                .glass(sz > 0 ? i : 3 - i) ? .16 : .4) : sill;
            block(WINDOW, -.9, c, .02, .19, edge, .79);
            block(lamp, c, -.87, .17, .025, .87, .92);
            block(lamp, -.87, c, .025, .17, .87, .92);
        }
        if (b.part.kind == Kind.POST) {
            fitting(GOLD, -.60, 0, .04, .86, .08, .08);
            fitting(FRAME, .26, -.28, .45, .26, .08, .28);
            fitting(BEAM, .26, -.28, .49, .30, .28, .33);
            fitting(BEAM, .58, .20, .17, .29, .08, .33);
            for (double c : new double[] { .04, .48 }) {
                fitting(FRAME, c, -.39, .16, .08, .33, .57);
                fitting(WINDOW, c, -.39, .13, .065, .57, .59);
            }
            fitting(0x537a67, -.72, -.61, .12, .17, .08, .29);
            fitting(0x91ce67, -.72, -.61, .16, .21, .29, .49);
            return;
        }
        for (int s : new int[] { -1, 1 }) {
            fitting(GOLD, s * .29, 0, .017, .89, .08, .08);
            fitting(GOLD, 0, s * .29, .89, .017, .08, .08);
        }
        for (int i = 0; i < 3; i++) {
            double c = -.61 + .56 * i;
            fitting(rgb, -.6, c, .19, .19, .08, .32);
            fitting(lamp, -.6, c, .22, .21, .32, .38);
            if (b.part.kind == Kind.LAB) {
                fitting(WINDOW, -.6, c, .135, .13, .38, .67);
                fitting(BEAM, -.6, c, .15, .15, .67, .72);
                continue;
            }
            if (b.part.kind == Kind.UTILITY) {
                for (int pipe = 0; pipe < 3; pipe++)
                    fitting(pipe == 1 ? GOLD : FRAME, -.73 + pipe * .13, c, .045, .19, .38, .56);
                continue;
            }
            fitting(FRAME, -.62, c, .13, .12, .38, .54);
            fitting(WINDOW, -.48, c, .015, .085, .41, .5);
        }
        fitting(rgb, .6, -.58, .27, .23, .08, .48);
        fitting(lamp, .6, -.58, .29, .26, .48, .54);
        if (b.part.bay != null ? b.part.roomData()
            .planted() : b.part.district == 5 || b.part.district == 6) {
            fitting(FRAME, .62, .57, .17, .22, .08, .3);
            fitting(0x87ce69, .62, .57, .2, .24, .3, .56);
        }
    }
}
