package com.gtie.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Orthographic projection of the received page. All camera and section controls are local. */
@SideOnly(Side.CLIENT)
final class SurveyView extends Widget<SurveyView> {

    private static final int INK = 0xff192936, TEXT = 0xffd5e6eb, CYAN = 0xff71e7ef;
    private static final double TILT = 0.5, UP = Math.sqrt(1 - TILT * TILT);
    private static final Cell[] LEGEND = { Cell.ACTIVE, Cell.IDLE, Cell.NETWORK, Cell.BLOCK, Cell.UNSUPPORTED,
        Cell.PRIVATE, Cell.UNKNOWN };
    private final Survey page;
    private final List<Voxel> visible = new ArrayList<>();
    private final int[] counts = new int[Cell.values().length];
    private double sin, cos, unit;
    private int angle = 45, layers;

    private SurveyView(Survey page) {
        this.page = page;
        layers = page.height;
        project();
    }

    static void populate(ModularPanel panel, Survey page) {
        panel.child(ButtonWidget.panelCloseButton());
        if (page == null) {
            panel.child(TerminalView.label(IKey.lang("gtie.survey.failed"), 8, 8, 278, INK));
            return;
        }
        SurveyView view = new SurveyView(page);
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> I18n.format(
                        "gtie.survey.title") + "   " + page.width + " x " + page.height + " x " + page.depth),
                9,
                6,
                277,
                INK));
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(5, 19)
                .size(298, 167));
        panel.child(
            new Rectangle().color(0xff172f3b)
                .asWidget()
                .pos(199, 19)
                .size(104, 167));
        panel.child(
            view.pos(6, 20)
                .size(192, 149));
        panel.child(
            TerminalView.label(
                IKey.dynamic(() -> "X " + page.origin.x + "   Y " + page.origin.y + "   Z " + page.origin.z),
                11,
                172,
                184,
                TEXT));
        panel.child(TerminalView.label(IKey.lang("gtie.survey.visible"), 205, 26, 93, CYAN));
        for (int i = 0; i < LEGEND.length; i++) {
            Cell type = LEGEND[i];
            int y = 44 + i * 17;
            panel.child(
                new Rectangle().color(0xff000000 | color(type))
                    .asWidget()
                    .pos(205, y + 1)
                    .size(7, 7));
            panel.child(
                TerminalView.label(
                    IKey.lang(
                        "gtie.survey." + type.name()
                            .toLowerCase(Locale.ROOT)),
                    216,
                    y,
                    60,
                    TEXT));
            panel.child(
                TerminalView.label(IKey.dynamic(() -> String.valueOf(view.counts[type.ordinal()])), 277, y, 24, TEXT));
        }
        panel.child(
            TerminalView.label(
                IKey.dynamic(() -> "Y " + page.origin.y + " .. " + (page.origin.y + view.layers - 1)),
                205,
                170,
                92,
                CYAN));
        panel.child(view.control(8, "<", -15, 0));
        panel.child(
            TerminalView
                .label(IKey.dynamic(() -> I18n.format("gtie.survey.turn") + " " + view.angle + "°"), 39, 196, 79, INK));
        panel.child(view.control(119, ">", 15, 0));
        panel.child(view.control(163, "-", 0, -1));
        panel.child(
            TerminalView.label(
                IKey.dynamic(() -> I18n.format("gtie.survey.layers") + " " + view.layers + "/" + page.height),
                194,
                196,
                80,
                INK));
        panel.child(view.control(275, "+", 0, 1));
    }

    private ButtonWidget<?> control(int x, String key, int turn, int delta) {
        return new ButtonWidget<>().pos(x, 191)
            .size(25, 19)
            .overlay(IKey.str("§0" + key))
            .onMousePressed(button -> {
                if (button != 0) return false;
                angle = (angle + turn + 360) % 360;
                layers = Math.max(1, Math.min(page.height, layers + delta));
                project();
                return true;
            });
    }

    private static int color(Cell type) {
        switch (type) {
            case ACTIVE:
                return 0x64ff97;
            case IDLE:
                return 0x51b7ff;
            case NETWORK:
                return 0xffb543;
            case UNSUPPORTED:
                return 0xc3a1e4;
            case PRIVATE:
                return 0xff7378;
            case UNKNOWN:
                return 0xe5e9ed;
            default:
                return 0x829bac;
        }
    }

    private final class Voxel {

        final Cell type;
        final double x, y, distance;

        Voxel(int col, int row, int level, Cell type) {
            this.type = type;
            double dx = col - (page.width - 1) * .5, dz = row - (page.depth - 1) * .5,
                dy = level - (page.height - 1) * .5;
            double away = dx * sin + dz * cos;
            x = 96 + unit * (dx * cos - dz * sin);
            y = 74 + unit * (away * TILT - dy * UP);
            distance = away * UP + dy * TILT;
        }

        void draw(Tessellator mesh) {
            int rgb = color(type);
            double h = unit * (type == Cell.UNKNOWN ? .18 : .47);
            double ax = h * cos, az = h * sin * TILT, bx = -h * sin, bz = h * cos * TILT, top = y - h * UP;
            face(mesh, rgb, x, top, ax, az, bx, bz);
            face(mesh, shade(rgb, .76), x + Math.copySign(1, sin) * ax, y + Math.abs(az), bx, bz, 0, h * UP);
            face(mesh, shade(rgb, .53), x + Math.copySign(1, cos) * bx, y + Math.abs(bz), ax, az, 0, h * UP);
        }
    }

    private void project() {
        visible.clear();
        java.util.Arrays.fill(counts, 0);
        sin = Math.sin(Math.toRadians(angle));
        cos = Math.cos(Math.toRadians(angle));
        double span = Math.hypot(page.width, page.depth);
        unit = Math.min(36, Math.min(180 / span, 136 / (span * TILT + page.height * UP)));
        for (int y = 0; y < layers; y++) {
            for (int z = 0; z < page.depth; z++) {
                for (int x = 0; x < page.width; x++) {
                    Cell type = page.at(x, y, z);
                    if (type != Cell.AIR) {
                        counts[type.ordinal()]++;
                        visible.add(new Voxel(x, z, y, type));
                    }
                }
            }
        }
        visible.sort(Comparator.comparingDouble(v -> v.distance));
    }

    private static int shade(int rgb, double factor) {
        return (int) ((rgb >> 16) * factor) << 16 | (int) ((rgb >> 8 & 255) * factor) << 8
            | (int) ((rgb & 255) * factor);
    }

    private static void face(Tessellator mesh, int rgb, double x, double y, double ax, double ay, double bx,
        double by) {
        mesh.setColorOpaque_I(rgb);
        mesh.addVertex(x - ax - bx, y - ay - by, 0);
        mesh.addVertex(x + ax - bx, y + ay - by, 0);
        mesh.addVertex(x + ax + bx, y + ay + by, 0);
        mesh.addVertex(x - ax + bx, y - ay + by, 0);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            for (int z = 0; z < page.depth; z++) {
                for (int x = 0; x < page.width; x++) {
                    double dx = x - (page.width - 1) * .5, dz = z - (page.depth - 1) * .5, r = unit * .48;
                    face(
                        mesh,
                        (x + z) % 2 == 0 ? 0x284754 : 0x203d4b,
                        96 + unit * (dx * cos - dz * sin),
                        74 + unit * ((dx * sin + dz * cos) * TILT + page.height * .5 * UP),
                        r * cos,
                        r * sin * TILT,
                        -r * sin,
                        r * cos * TILT);
                }
            }
            for (Voxel v : visible) v.draw(mesh);
            // Keep running machine markers visible even behind walls.
            for (Voxel v : visible) {
                if (v.type != Cell.ACTIVE) continue;
                double r = Math.max(1.5, unit * .12);
                face(mesh, 0x11252a, v.x, v.y, r + .75, 0, 0, r + .75);
                face(mesh, color(Cell.ACTIVE), v.x, v.y, r, 0, 0, r);
            }
            mesh.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }
}
