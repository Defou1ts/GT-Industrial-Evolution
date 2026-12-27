package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusWalk.Route;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class GalleryView {

    private static final String[] DIRECTIONS = { "northView", "east", "south", "west" };
    CampusWalk walk;
    private GalleryRenderer renderer;
    private boolean plan, fromStair, side;
    boolean undoPin;
    String error;

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    void open(CampusLayout layout, int level, boolean stair) {
        fromStair = stair;
        plan = false;
        side = false;
        undoPin = false;
        show(new CampusWalk(layout, level, false));
    }

    void show(CampusWalk next) {
        walk = next;
        if (!walk.terrace) side = walk.sideDoor();
        error = null;
        renderer = new GalleryRenderer(walk);
    }

    boolean close() {
        walk = null;
        renderer = null;
        return true;
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier ready) {
        BooleanSupplier visible = () -> walk != null;
        host.viewButton(panel, 87, 2, 49, () -> fromStair ? label("stairs") : "3D", () -> true, this::close, visible);
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label(walk.terrace ? "greenhouse" : "foundry") + " >",
            () -> true,
            () -> {
                show(new CampusWalk(walk.layout, walk.level, !walk.terrace, side));
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> label(walk.route == walk.direct ? "shortWay" : "roundWay") + " "
                + (walk.route.path.size() - 1)
                + " >",
            () -> true,
            () -> {
                walk.select(walk.route == walk.direct ? walk.detour : walk.direct);
                error = null;
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> label(plan ? "eyeView" : "pathMap"),
            () -> walk.route.end() >= 0,
            () -> {
                plan = !plan;
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> label(walk.route.obstruction < 0 ? "toDoor" : "toStop"),
            () -> walk.index < walk.route.end(),
            () -> {
                walk.go(walk.route.end());
                return true;
            },
            visible);
        host.viewButton(panel, 206, 114, 96, () -> label("toStart"), () -> walk.index > 0, () -> {
            walk.go(0);
            return true;
        }, visible);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(undoPin ? "undo" : "pin"),
            ready,
            host::pinPassage,
            () -> walk != null && !walk.terrace && (undoPin || walk.canPin()));
        host.viewButton(
            panel,
            206,
            152,
            96,
            () -> label("exit") + " " + label(walk.sideDoor() ? "west" : "northView") + " >",
            () -> true,
            () -> {
                show(walk.switchDoor());
                return true;
            },
            () -> walk != null && !walk.terrace && walk.alternative != null);
        for (int d : new int[] { -1, 1 }) {
            BooleanSupplier move = () -> d < 0 ? walk.index > 0 : walk.index < walk.route.end();
            host.viewButton(
                panel,
                d < 0 ? 6 : 36,
                193,
                28,
                () -> d < 0 ? "-1" : "+1",
                move,
                () -> walk.move(d, false),
                visible);
            host.viewButton(
                panel,
                d < 0 ? 66 : 135,
                193,
                67,
                () -> (d < 0 ? "< " : "") + label("turnPoint") + (d > 0 ? " >" : ""),
                move,
                () -> walk.move(d, true),
                visible);
            host.viewButton(
                panel,
                d < 0 ? 206 : 255,
                171,
                47,
                () -> d < 0 ? "< 90°" : "90° >",
                () -> !plan && walk.route.end() >= 0,
                () -> {
                    walk.heading = Math.floorMod(walk.heading + d, 4);
                    return true;
                },
                visible);
        }
    }

    private static void text(String value, int x, int y, int rgb) {
        GuiDraw.drawRect(x - 2, y - 2, Scada.width(value) + 4, 11, Scada.CANVAS);
        Scada.text(value, x, y, rgb);
    }

    private static int mx(int x) {
        return 5 + (x - 12) * 3 / 2;
    }

    private static int mz(int z) {
        return 17 + (z - 45) * 2;
    }

    private void map() {
        for (int x = 16; x < 144; x += 16) GuiDraw.drawRect(mx(x), 16, 1, 109, Scada.RULE);
        for (int z = 48; z < 100; z += 16) GuiDraw.drawRect(4, mz(z), 188, 1, Scada.RULE);
        for (Part p : walk.layout.parts) {
            if (p.level != walk.level || p.z < 48
                || p.z >= 96
                || p.x < 14
                || p.kind == CampusLayout.Kind.WAY
                || p.kind == CampusLayout.Kind.WALK) continue;
            int color = p == walk.foundry ? 0xffbc6a43 : p == walk.garden ? 0xff4b8b4a : Scada.SURFACE;
            GuiDraw.drawRect(mx(p.x), mz(p.z), p.width * 3 / 2, p.depth * 2, color);
        }
        Route r = walk.route, other = r == walk.direct ? walk.detour : walk.direct;
        drawPath(other, false);
        drawPath(r, true);
        Part p = walk.current();
        GuiDraw.drawRect(mx(p.x) - 2, mz(p.z) - 2, 7, 7, Scada.CANVAS);
        GuiDraw.drawRect(mx(p.x) - 1, mz(p.z) - 1, 5, 5, Scada.TEXT);
        String alt = label(other == walk.direct ? "shortWay" : "roundWay") + " " + (other.path.size() - 1);
        text(alt + (other.obstruction < 0 ? "" : " !"), 7, 116, other.obstruction < 0 ? Scada.MUTED : Scada.BLOCKED);
    }

    private void drawPath(Route route, boolean selected) {
        for (int i = 0; i < route.path.size(); i++) {
            CampusStair.Step step = route.path.get(i);
            int rgb = step.blocked || i == route.obstruction ? Scada.BLOCKED
                : !selected ? Scada.MUTED : step.unknown ? Scada.WARN : Scada.ACTION;
            GuiDraw.drawRect(mx(step.part.x), mz(step.part.z), selected ? 3 : 2, selected ? 4 : 2, rgb);
        }
    }

    void draw() {
        Route r = walk.route;
        boolean overhead = plan || r.end() < 0;
        if (overhead) map();
        else renderer.render(walk);
        Part p = walk.current();
        String name = CampusPlan.label(
            p.x / 16 + 9 * (p.z / 16)) + "   " + label("preview") + "   " + walk.index + "/" + (r.path.size() - 1);
        text(name, 4, 4, Scada.TEXT);
        String dir = label(DIRECTIONS[overhead ? 0 : walk.heading]);
        text(dir, 192 - Scada.width(dir), 4, Scada.TEXT);
        String floor = Scada.fit(walk.layout.floors.get(walk.level).name, 92);
        Scada.text(floor, 248 - Scada.width(floor) / 2, 4, Scada.TEXT);
        boolean blocked = r.obstruction >= 0;
        Part at = blocked ? r.path.get(r.obstruction).part : p;
        String position = "X " + (walk.layout.plan.west + at.x)
            + "  Y "
            + at.y
            + "  Z "
            + (walk.layout.plan.north + at.z);
        String status = blocked ? label("obstacle") + "  " + r.obstruction
            : walk.arrived() ? label(walk.terrace ? "greenhouse" : "foundry") : label("walk");
        if (error != null) status = label(error);
        else if (!walk.terrace && walk.arrived()
            && walk.foundry.roomData()
                .pinned())
            status = label("pinned");
        text(Scada.fit(status, 187), 4, 129, blocked || error != null ? Scada.BLOCKED : Scada.ACTION);
        text(Scada.fit(position, 187), 4, 142, blocked ? Scada.BLOCKED : Scada.TEXT);
        String missing = label("unseen") + " " + r.missing + "/" + r.path.size();
        Scada.text(Scada.fit(missing, 108), 2, 160, r.missing > 0 ? Scada.WARN : Scada.TEXT);
        for (int i = 0; i < r.path.size(); i++) {
            int start = 112 + i * 82 / r.path.size();
            int rgb = i == r.obstruction ? Scada.BLOCKED : r.path.get(i).unknown ? Scada.WARN : Scada.ACTION;
            GuiDraw.drawRect(start, 162, 1 + 82 / r.path.size(), 3, rgb);
        }
        GuiDraw.drawRect(112 + walk.index * 82 / r.path.size(), 160, 2, 7, Scada.TEXT);
    }
}
