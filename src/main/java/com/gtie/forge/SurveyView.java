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
    private PlatformDraft draft;
    private PlatformDraft.Quote quote;
    private boolean planning;

    private SurveyView(Survey page) {
        this.page = page;
        layers = page.height;
        project();
    }

    static void populate(ModularPanel panel, Survey page, PlatformSync sync) {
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
                185,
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
        panel.child(TerminalView.label(IKey.dynamic(view::coordinates), 11, 172, 184, TEXT));
        panel.child(
            TerminalView.label(IKey.lang("gtie.survey.visible"), 205, 26, 93, CYAN)
                .setEnabledIf(w -> !view.planning));
        for (int i = 0; i < LEGEND.length; i++) {
            Cell type = LEGEND[i];
            int y = 44 + i * 17;
            panel.child(
                new Rectangle().color(0xff000000 | color(type))
                    .asWidget()
                    .pos(205, y + 1)
                    .size(7, 7)
                    .setEnabledIf(w -> !view.planning));
            panel.child(
                TerminalView.label(
                    IKey.lang(
                        "gtie.survey." + type.name()
                            .toLowerCase(Locale.ROOT)),
                    216,
                    y,
                    60,
                    TEXT)
                    .setEnabledIf(w -> !view.planning));
            panel.child(
                TerminalView.label(IKey.dynamic(() -> String.valueOf(view.counts[type.ordinal()])), 277, y, 24, TEXT)
                    .setEnabledIf(w -> !view.planning));
        }
        panel.child(
            TerminalView
                .label(
                    IKey.dynamic(() -> "Y " + page.origin.y + " .. " + (page.origin.y + view.layers - 1)),
                    205,
                    170,
                    92,
                    CYAN)
                .setEnabledIf(w -> !view.planning));
        view.editor(panel, sync);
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

    private String coordinates() {
        com.gtie.domain.IndustrialNetwork.Pos pos = planning ? draft.corner : page.origin;
        return (planning ? "+ " : "") + "X " + pos.x + "   Y " + pos.y + "   Z " + pos.z;
    }

    private void editor(ModularPanel panel, PlatformSync sync) {
        panel.child(
            new ButtonWidget<>().pos(199, 2)
                .size(86, 16)
                .overlay(IKey.dynamic(() -> "§0" + I18n.format(planning ? "gtie.plan.back" : "gtie.plan.edit")))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    if (draft == null) {
                        PlatformDraft saved = sync.saved();
                        if (saved == null && !"refused".equals(sync.label(PlatformDraft.EMPTY))) return false;
                        draft = saved != null && saved.fits(page) ? saved
                            : PlatformDraft.local(page, 0, 0, 0, Math.min(2, page.width), Math.min(2, page.depth));
                    }
                    planning = !planning;
                    layers = page.height;
                    project();
                    return true;
                }));
        String[] axes = { "X", "Y", "Z", "X ×", "Z ×" };
        for (int index = 0; index < 5; index++) {
            final int field = index;
            int row = 23 + index * 17;
            panel.child(change(field, row, -1));
            panel.child(change(field, row, 1));
            panel.child(
                TerminalView
                    .label(
                        IKey.dynamic(() -> draft == null ? "" : axes[field] + "  " + dimensions()[field]),
                        226,
                        row + 3,
                        49,
                        TEXT)
                    .setEnabledIf(w -> planning));
        }
        int[] colors = { CYAN, 0xffff8585, 0xffffc964, 0xffeeeeee };
        String[] names = { "stone", "collision", "low", "unknown" };
        for (int i = 0; i < 4; i++) {
            final int row = i;
            panel
                .child(
                    TerminalView
                        .label(
                            IKey.dynamic(
                                () -> quote == null ? ""
                                    : I18n.format("gtie.plan." + names[row]) + "  " + quantity(row)),
                            205,
                            111 + i * 12,
                            93,
                            colors[i])
                        .setEnabledIf(w -> planning));
        }
        IKey caption = IKey
            .dynamic(() -> "§0" + I18n.format("gtie.plan." + sync.label(draft == null ? PlatformDraft.EMPTY : draft)));
        panel.child(
            new ButtonWidget<>().pos(204, 162)
                .size(94, 19)
                .overlay(new Rectangle().color(0xff97e6e9), caption)
                .hoverOverlay(new Rectangle().color(0xffdcffff), caption)
                .setEnabledIf(w -> planning)
                .onMousePressed(button -> button == 0 && sync.request(draft)));
    }

    private String quantity(int row) {
        if (row == 0) return "+" + quote.add;
        return String.valueOf(row == 1 ? quote.conflict : row == 2 ? quote.low : quote.unknown);
    }

    private int[] dimensions() {
        return new int[] { draft.corner.x - page.origin.x, draft.corner.y - page.origin.y,
            draft.corner.z - page.origin.z, draft.width, draft.depth };
    }

    private ButtonWidget<?> change(int field, int row, int delta) {
        IKey sign = IKey.str(delta < 0 ? "§0-" : "§0+");
        return new ButtonWidget<>().pos(delta < 0 ? 204 : 280, row)
            .size(18, 16)
            .overlay(new Rectangle().color(0xff96b9ca), sign)
            .hoverOverlay(new Rectangle().color(0xffdcffff), sign)
            .setEnabledIf(w -> planning)
            .onMousePressed(button -> {
                if (button != 0 || draft == null) return false;
                int[] values = dimensions();
                values[field] += delta;
                PlatformDraft moved = PlatformDraft.local(page, values[0], values[1], values[2], values[3], values[4]);
                if (moved != null) {
                    draft = moved;
                    layers = page.height;
                    project();
                }
                return true;
            });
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
        quote = planning ? new PlatformDraft.Quote(page, draft) : null;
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
                        counts[(type == Cell.PAVING ? Cell.BLOCK : type).ordinal()]++;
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

    private void overlay(Tessellator mesh) {
        if (quote == null || quote.y >= layers) return;
        for (int i = 0; i < draft.width; i++) {
            for (int j = 0; j < draft.depth; j++) {
                Voxel cell = new Voxel(quote.x + i, quote.z + j, quote.y, Cell.AIR);
                PlatformDraft.Mark mark = quote.marks[i][j];
                int rgb;
                switch (mark) {
                    case COLLISION:
                        rgb = 0xff6666;
                        break;
                    case LOW:
                        rgb = 0xffbf55;
                        break;
                    case UNKNOWN:
                        rgb = 0xeeeeee;
                        break;
                    case KEEP:
                        rgb = 0x87aaaf;
                        break;
                    default:
                        rgb = 0x55eeff;
                }
                double r = unit * .46;
                face(mesh, rgb, cell.x, cell.y, r * cos, r * sin * TILT, -r * sin, r * cos * TILT);
                r *= .57;
                face(mesh, 0x1e4659, cell.x, cell.y, r * cos, r * sin * TILT, -r * sin, r * cos * TILT);
            }
        }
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
            overlay(mesh);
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
