package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusDeck.Edge;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeck.Result;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One cross-chunk work section, read from the saved floor and the current survey only. */
@SideOnly(Side.CLIENT)
final class CampusDeckView {

    private final Survey page;
    private final CampusSync campus;
    private final CampusDeckSync sync;
    private final BooleanSupplier canLeave;
    private CampusDeck strip;

    CampusDeckView(Survey page, CampusSync campus, CampusDeckSync sync, BooleanSupplier canLeave) {
        this.page = page;
        this.campus = campus;
        this.sync = sync;
        this.canLeave = canLeave;
    }

    private static String label(String key) {
        return I18n.format("gtie.deck." + key);
    }

    boolean open() {
        return strip != null && campus.ready();
    }

    boolean waiting() {
        return sync.waiting();
    }

    boolean close() {
        if (waiting()) return false;
        strip = null;
        sync.cancel();
        return true;
    }

    boolean show(int y) {
        CampusPlan plan = campus.plan();
        int level = Math.max(0, plan.floors.at(y));
        strip = CampusDeck.fit(plan, page, level, null, Finish.COBBLE);
        if (strip.draft(plan, page) == null) {
            for (int i = 0; i < plan.floors.size(); i++) {
                Floor f = plan.floors.get(i);
                if (f.height >= 3 && f.y > page.origin.y && f.y + 2 < page.origin.y + page.height) {
                    strip = CampusDeck.fit(plan, page, i, null, Finish.COBBLE);
                    break;
                }
            }
        }
        return true;
    }

    private boolean change(CampusDeck selection) {
        if (!selection.valid()) return false;
        sync.cancel();
        strip = selection;
        return true;
    }

    private CampusDeck adjust(int offset, int length) {
        return new CampusDeck(strip.level, strip.edge, strip.start + offset, strip.length + length, strip.material);
    }

    private String direction() {
        switch (strip.edge) {
            case WEST:
                return I18n.format("gtie.model.west");
            case EAST:
                return I18n.format("gtie.model.east");
            case NORTH:
                return I18n.format("gtie.model.northView");
            default:
                return I18n.format("gtie.model.south");
        }
    }

    private Floor floor() {
        return campus.plan().floors.get(strip.level);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enable,
        BooleanSupplier primary, BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> open() ? Scada.fit(text.get(), width - 4) : "",
                    () -> open() && !waiting() && enable.getAsBoolean(),
                    primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open()));
    }

    void attach(ModularPanel panel) {
        button(panel, 139, 2, 65, () -> I18n.format("gtie.campus.map"), () -> true, () -> false, this::close);
        button(
            panel,
            191,
            24,
            110,
            () -> floor().name + "  >",
            () -> campus.plan().floors.size() > 1,
            () -> false,
            () -> change(
                new CampusDeck(
                    (strip.level + 1) % campus.plan().floors.size(),
                    strip.edge,
                    strip.start,
                    strip.length,
                    strip.material)));
        button(
            panel,
            191,
            45,
            110,
            () -> direction() + "  >",
            () -> true,
            () -> false,
            () -> change(
                CampusDeck.fit(
                    campus.plan(),
                    page,
                    strip.level,
                    Edge.values()[(strip.edge.ordinal() + 1) % Edge.values().length],
                    strip.material)));
        button(
            panel,
            191,
            66,
            110,
            () -> label("fit"),
            () -> true,
            () -> false,
            () -> change(CampusDeck.fit(campus.plan(), page, strip.level, null, strip.material)));
        for (int delta : new int[] { -1, 1 }) {
            int x = delta < 0 ? 191 : 279;
            button(
                panel,
                x,
                87,
                22,
                () -> delta < 0 ? "-" : "+",
                () -> adjust(delta, 0).valid(),
                () -> false,
                () -> change(adjust(delta, 0)));
            button(
                panel,
                x,
                108,
                22,
                () -> delta < 0 ? "-" : "+",
                () -> adjust(0, delta).valid(),
                () -> false,
                () -> change(adjust(0, delta)));
        }
        button(
            panel,
            191,
            129,
            110,
            () -> I18n.format("gtie.plan." + strip.material.key) + "  >",
            () -> true,
            () -> false,
            () -> change(new CampusDeck(strip.level, strip.edge, strip.start, strip.length, strip.material.next())));
        button(
            panel,
            191,
            150,
            110,
            () -> label(
                "phase") + " " + (strip.phase() < 0 ? "–" : strip.phase() + 1) + "/" + CampusDeck.PHASES + "  >",
            () -> true,
            () -> false,
            () -> change(strip.advance()));
        button(
            panel,
            191,
            171,
            110,
            () -> label("quote"),
            () -> strip.draft(campus.plan(), page) != null,
            () -> sync.result(strip) == null,
            () -> sync.request(strip, false));
        button(
            panel,
            191,
            192,
            110,
            () -> label("guide"),
            () -> canLeave.getAsBoolean() && sync.canProject(strip),
            () -> true,
            () -> sync.request(strip, true));
    }

    private static void line(String value, int y, int color) {
        Scada.text(Scada.fit(value, 167), 11, y, color);
    }

    private static void counter(String text, int y) {
        Scada.text(text, 246 - Scada.width(text) / 2, y, Scada.TEXT);
    }

    private void subtotal(Result result, int from, int until, int x) {
        String name = CampusPlan.label(strip.sector(from));
        if (result != null && result.issue == Issue.CLEAR) {
            int total = (until - from) * 2;
            int done = Integer.bitCount((result.installed >>> (from * 2)) & ((1 << total) - 1));
            name += "   +" + (total - done);
        }
        Scada.text(name, x, 93, Scada.TEXT);
    }

    void draw() {
        CampusPlan plan = campus.plan();
        Result r = sync.result(strip);
        boolean clear = r != null && r.issue == Issue.CLEAR;
        int end = strip.length - 1;
        int x = plan.west + strip.x(0), z = plan.north + strip.z(0), y = floor().y;
        int lastX = plan.west + strip.x(end) + (strip.edge.vertical ? 1 : 0);
        int lastZ = plan.north + strip.z(end) + (strip.edge.vertical ? 0 : 1);
        boolean frame = strip.draft(plan, page) != null;
        GuiDraw.drawRect(5, 4, 179, 105, Scada.SURFACE);
        line("Y " + y + "   /   " + plan.name, 10, Scada.TEXT);
        line("X " + x + " .. " + lastX, 24, Scada.INCOMING);
        line("Z " + z + " .. " + lastZ, 36, Scada.INCOMING);
        counter(label("start") + " " + (strip.start + 1), 73);
        counter(label("length") + " " + strip.length, 94);
        int split = strip.split();
        int left = 94 - strip.length * 7;
        for (int i = 0; i < strip.length; i++) {
            int px = left + 14 * i;
            if (split == i) GuiDraw.drawRect(px - 2, 50, 1, 36, Scada.TEXT);
            for (int lane = 0; lane < 2; lane++) {
                int bit = 1 << (2 * i + lane);
                int color = clear ? ((r.installed & bit) == 0 ? Scada.ACTION : Scada.GOOD)
                    : r != null && r.row == i ? Scada.BLOCKED : Scada.MUTED;
                int py = 54 + lane * 15;
                GuiDraw.drawRect(px, py, 12, 12, color);
                if (!clear || (r.installed & bit) == 0) GuiDraw.drawRect(px + 2, py + 2, 8, 8, Scada.SURFACE);
            }
        }
        subtotal(r, 0, split, 12);
        if (split < strip.length) subtotal(r, split, strip.length, 103);
        GuiDraw.drawRect(5, 113, 179, 80, Scada.SURFACE);
        if (waiting()) line(I18n.format("gtie.campus.checking"), 121, Scada.WARN);
        else if (!frame) {
            if (floor().height < 3 || y == 0) {
                line(label("level"), 121, Scada.WARN);
                return;
            }
            line(label("margin"), 121, Scada.WARN);
            line("X " + (x - 1) + " .. " + (lastX + 1), 138, Scada.TEXT);
            line("Y " + (y - 1) + " .. " + (y + 2), 154, Scada.TEXT);
            line("Z " + (z - 1) + " .. " + (lastZ + 1), 170, Scada.TEXT);
        } else if (r == null) {
            line(label("unverified"), 121, Scada.WARN);
            line(label("base"), 140, Scada.TEXT);
            line(label("space"), 155, Scada.TEXT);
            line(label("manual"), 175, Scada.MUTED);
        } else if (clear) {
            int total = strip.length * 2;
            line(label("done") + "   " + r.done() + " / " + total, 121, Scada.GOOD);
            line(I18n.format("gtie.plan." + strip.material.key) + "   +" + (total - r.done()), 139, Scada.ACTION);
            line(r.done() == total ? label("complete") : label("manual"), 156, Scada.TEXT);
            line(canLeave.getAsBoolean() ? label("check") : label("local"), 175, Scada.WARN);
        } else {
            line(
                label(
                    r.issue.name()
                        .toLowerCase(java.util.Locale.ROOT)),
                121,
                Scada.BLOCKED);
            if (r.row >= 0) line((strip.edge.vertical ? "Z " + (z + r.row) : "X " + (x + r.row)), 141, Scada.TEXT);
            line(label("retry"), 171, Scada.WARN);
        }
    }
}
