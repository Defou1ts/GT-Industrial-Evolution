package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Block elevation and temporary selection for one street-facing wall. */
@SideOnly(Side.CLIENT)
final class CampusPaneView {

    private final CampusPaneReview review;
    CampusPanels sheet;
    private Part peer;
    private CampusPanels comparison;
    private String warning;
    private int edits;

    CampusPaneView(CampusPaneReview review) {
        this.review = review;
    }

    boolean open() {
        return sheet != null;
    }

    CampusFloors proposal(CampusLayout layout) {
        return review.fitting() ? review.fittingChange(layout) : sheet.proposal(layout);
    }

    private CampusPanels displayed() {
        return comparison == null ? sheet : comparison;
    }

    boolean resume(CampusLayout layout, Part room, CampusPaneBookmark target, int phase) {
        return show(layout, room, target.section) && review.show(sheet, phase)
            && (target.doorway < 0 || review.resumeDoor(sheet, target));
    }

    boolean saved() {
        return review.saved();
    }

    boolean desks(CampusAvenue street) {
        if (open() || !saved() || !show(street.layout, street.current(), street.section)) return false;
        if (review.desks(sheet, this::close)) return true;
        close();
        return false;
    }

    boolean furnish(CampusAvenue street) {
        CampusPanels door = street.previewEntrance();
        if (door == null || !show(street.layout, street.current(), street.section)) return false;
        if (review.furnish(sheet, door)) return true;
        close();
        return false;
    }

    boolean entrance(CampusLayout layout, Part room, int i) {
        return CampusThreshold.available(room) && show(layout, room, i) && review.enter(sheet, -1);
    }

    boolean show(CampusLayout layout, Part room, int i) {
        return show(layout, room, i, null);
    }

    boolean show(CampusLayout layout, Part room, int i, Part adjacent) {
        if (!CampusPanels.eligible(room) || !layout.parts.contains(room)) return false;
        sheet = new CampusPanels(layout, room, i);
        comparison = null;
        peer = sheet.neighbour(adjacent);
        edits = 0;
        warning = null;
        return true;
    }

    void rebound(CampusLayout layout, Part room, boolean undo) {
        if (room == null) {
            close();
            return;
        }
        sheet = new CampusPanels(layout, room, sheet.selected);
        if (peer != null) peer = sheet.neighbour(peer);
        if (review.fitting()) review.rebound(sheet, undo);
        edits = undo ? edits - 1 : Math.min(edits + 1, 32);
        warning = null;
    }

    void warn(String key) {
        warning = key;
    }

    boolean close() {
        review.close();
        comparison = null;
        peer = null;
        sheet = null;
        return true;
    }

    boolean pick(double u, double v) {
        if (review.open()) return review.pick(u, v);
        warning = null;
        return displayed().pick(u, v);
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private void button(ModularPanel panel, int x, int y, int w, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier active, BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> open() && !review.open() ? Scada.fit(title.get(), w - 6) : "",
                    () -> open() && !review.open() && enabled.getAsBoolean(),
                    active,
                    action)
                .pos(x, y)
                .size(w, 17)
                .setEnabledIf(widget -> open() && !review.open()));
    }

    void attach(ModularPanel panel, BooleanSupplier ready, BooleanSupplier apply, BooleanSupplier undo) {
        review.attach(panel, () -> ready.getAsBoolean() && comparison == null, apply, undo);
        button(
            panel,
            104,
            174,
            96,
            () -> label(sheet.mask != 0 ? "paneDraft" : review.saved() ? "paneCheck" : "savePath"),
            () -> sheet.mask == 0 && review.saved(),
            () -> false,
            () -> review.show(displayed()));
        for (int col = 0; col < 4; col++) {
            int index = col;
            button(panel, 6 + 49 * col, 193, 47, () -> {
                CampusPanels sheet = displayed();
                int i = sheet.order(index, 4);
                return (sheet.selected == i ? "[" : "") + (i + 1)
                    + (sheet.selected == i ? "]" : "")
                    + (sheet.marked(i) ? " *" : "");
            }, () -> true, () -> false, () -> {
                warning = null;
                return displayed().select(displayed().order(index, 4));
            });
        }
        button(
            panel,
            206,
            20,
            96,
            () -> label(sheet.marked(sheet.selected) ? "paneKeep" : "paneSwap"),
            () -> comparison == null && sheet.reason(sheet.selected) == null,
            () -> sheet.mask == 0,
            () -> {
                warning = null;
                return sheet.toggle();
            });
        button(
            panel,
            206,
            39,
            96,
            () -> label(sheet.after ? "trimBefore" : "trimAfter"),
            () -> comparison == null && sheet.mask != 0,
            () -> false,
            () -> {
                sheet.after = !sheet.after;
                return true;
            });
        button(
            panel,
            206,
            58,
            96,
            () -> label("apply") + " " + Integer.bitCount(sheet.mask),
            () -> comparison == null && ready.getAsBoolean() && sheet.after && sheet.mask != 0,
            () -> true,
            apply);
        button(
            panel,
            206,
            77,
            96,
            () -> label("reset"),
            () -> comparison == null && sheet.mask != 0,
            () -> false,
            () -> {
                sheet.mask = 0;
                sheet.after = false;
                warning = null;
                return true;
            });
        button(
            panel,
            206,
            96,
            96,
            () -> label("cutUndo"),
            () -> comparison == null && ready.getAsBoolean() && edits > 0 && sheet.mask == 0,
            () -> false,
            undo);
        button(
            panel,
            6,
            174,
            96,
            () -> peer == null ? label("panePeer")
                : comparison == null ? label("panePeer") + " #" + peer.number
                    : label("cutCancel") + " #" + sheet.room.number,
            () -> peer != null,
            () -> comparison != null,
            () -> {
                comparison = comparison == null ? new CampusPanels(sheet.layout, peer, sheet.selected) : null;
                return true;
            });
        button(
            panel,
            206,
            193,
            96,
            () -> label(sheet.mask == 0 ? "cutCancel" : "paneDiscard"),
            () -> true,
            () -> false,
            this::close);
    }

    private static void text(String s, int x, int y, int w, int color) {
        Scada.text(Scada.fit(s, w), x, y, color);
    }

    private void count(String key, int n, int y, int color) {
        String value = "" + n;
        int end = 293 - Scada.width(value);
        text(I18n.format("gtie.plan." + key), 203, y, end - 206, color);
        Scada.text(value, end, y, Scada.TEXT);
    }

    private int color(Cell c) {
        if (c == Cell.AIR) return Scada.CANVAS;
        if (c == Cell.GLASS) return 0xff478fb1;
        if (c == Cell.GLOW) return 0xffffc862;
        return c == Cell.BRICK ? 0xffae6246 : c == Cell.QUARTZ ? 0xffc6d7d7 : 0xff667f90;
    }

    private String material(Cell c) {
        if (c == Cell.AIR) return label("doorShift");
        return I18n
            .format("gtie.plan." + (c == Cell.GLASS ? "glass" : c == Cell.GLOW ? "glow" : displayed().material.key));
    }

    private static void rect(int x, int y, int w, int h, int color) {
        Tessellator mesh = Tessellator.instance;
        mesh.setColorRGBA_I(color, color >>> 24);
        mesh.addVertex(x, y, 0);
        mesh.addVertex(x + w, y, 0);
        mesh.addVertex(x + w, y + h, 0);
        mesh.addVertex(x, y + h, 0);
    }

    private void elevation(int mask) {
        CampusPanels p = displayed();
        Part room = p.room;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            Tessellator.instance.startDrawingQuads();
            for (int col = 0; col < room.depth; col++) {
                int j = p.order(col, room.depth), i = p.panel(j);
                int x = p.left(col), w = p.left(col + 1) - x;
                for (int k = 1; k < room.height; k++) {
                    Cell c = p.cell(j, k, mask);
                    int y = p.top(k), h = p.top(k - 1) - y;
                    boolean changed = p.cell(j, k, 0) != p.cell(j, k, p.mask);
                    int outline = p.column == j && p.rise == k ? Scada.TEXT : changed ? Scada.ACTION : Scada.CANVAS;
                    rect(x, y, w, h, outline);
                    int inset = h > 6 && changed ? 2 : 1;
                    rect(x + inset, y + inset, w - 2 * inset, Math.max(1, h - 2 * inset), color(c));
                    if (h > 7 && w >= 8) {
                        rect(x + inset, y + inset, w - 2 * inset, 1, c == Cell.GLASS ? 0xffa6e0f5 : 0x40ffffff);
                        if (c == Cell.GLASS) rect(x + w / 2, y + inset, 1, h - 2 * inset, 0xff346282);
                        if (c == Cell.GLOW) rect(x + 3, y + 3, w - 6, h - 6, 0xfffff1bd);
                    }
                }
                if ((p.z + j) % 16 == 0 && j > 0) rect(room.bay.id == 30 ? x + w - 1 : x, 38, 1, 82, Scada.INCOMING);
                rect(x, 120, w, 2, i == p.selected ? Scada.ACTION : p.marked(i) ? Scada.INCOMING : Scada.RULE);
            }
            Tessellator.instance.draw();
        } finally {
            GL11.glPopAttrib();
        }
        for (int i = 0; i < 4; i++) {
            int a = p.order(p.first[i], room.depth), b = p.order(p.last[i], room.depth);
            int x = p.left(Math.min(a, b)), w = p.left(Math.max(a, b) + 1) - x;
            String number = (i + 1) + (p.marked(i) ? "*" : "");
            GuiDraw.drawRect(x, 25, w - 1, 12, i == p.selected ? Scada.ACTION : Scada.RULE);
            text(number, x + (w - Scada.width(number)) / 2, 27, w, i == p.selected ? Scada.CANVAS : Scada.TEXT);
        }
    }

    void draw(boolean ready) {
        if (review.open()) {
            review.draw();
            return;
        }
        CampusPanels p = displayed();
        int i = p.selected, mask = p.after ? p.mask : 0;
        int first = p.z + p.first[i], last = p.z + p.last[i];
        CampusPlan plan = p.layout.plan;
        String a = CampusPlan.label(plan.sector(p.x, first)), b = CampusPlan.label(plan.sector(p.x, last));
        String id = a + (a.equals(b) ? "" : " / " + b);
        text("#" + p.room.number + "   " + id + "   X " + p.x, 4, 2, 188, Scada.TEXT);
        text(
            "Z " + first + "…" + last + "   Y " + (p.room.y + 1) + "…" + (p.room.y + p.room.height - 1),
            4,
            14,
            188,
            Scada.TEXT);
        text(label(p.after ? "trimAfter" : "trimBefore") + "   " + (i + 1) + " / 4", 204, 98, 90, Scada.TEXT);
        elevation(mask);
        String hint = comparison != null ? "paneView" : warning != null ? warning : !ready ? "paneWait" : p.reason(i);
        String status = hint != null ? label(hint) : p.mask != 0 && !p.after ? label("paneReview") : label("paneHint");
        text(status, 4, 142, 188, hint == null || comparison != null ? Scada.MUTED : Scada.WARN);
        if (p.column >= 0) {
            text(
                "Z " + (p.z + p.column)
                    + "   Y "
                    + (p.room.y + p.rise)
                    + "   "
                    + material(p.cell(p.column, p.rise, mask)),
                4,
                127,
                188,
                Scada.TEXT);
        } else {
            int change = p.marked(i) ? -p.delta[i] : p.delta[i];
            text(
                label("paneChange") + "  " + label("streetGlass") + " " + (change > 0 ? "+" : "") + change,
                4,
                127,
                188,
                Scada.TEXT);
        }
        int d = p.after ? p.difference() : 0;
        text(label("paneTotal"), 203, 110, 91, Scada.MUTED);
        count("glass", p.glass + d, 122, Scada.INCOMING);
        count(p.material.key, p.solids - d, 133, Scada.TEXT);
        count("glow", p.lamps, 144, Scada.WARN);
        text(
            label("streetGlass") + " "
                + sheet.glass
                + " → "
                + (comparison == null ? sheet.glass + sheet.difference() : p.glass),
            202,
            160,
            94,
            Scada.TEXT);
    }
}
