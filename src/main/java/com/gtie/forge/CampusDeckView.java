package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Edge;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeck.Result;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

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
    private CampusFlight flight;
    private final CampusFacadeView facade;

    CampusDeckView(Survey page, CampusSync campus, CampusDeckSync sync, BooleanSupplier canLeave) {
        this.page = page;
        this.campus = campus;
        this.sync = sync;
        this.canLeave = canLeave;
        facade = new CampusFacadeView(page, sync, canLeave, this::open);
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
        facade.wall = null;
        flight = null;
        sync.cancel();
        return true;
    }

    boolean showFacade(CampusLayout.Part selected) {
        if (!facade.select(campus.plan(), selected)) return false;
        return show(selected.y);
    }

    boolean showFacade(int y) {
        show(y);
        facade.show(campus.plan());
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

    private void stairButton(ModularPanel panel, int y, Supplier<String> text, BooleanSupplier action) {
        button(panel, 191, y, 110, text, () -> true, () -> false, action, true);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enable,
        BooleanSupplier primary, BooleanSupplier action) {
        button(panel, x, y, width, text, enable, primary, action, false);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enable,
        BooleanSupplier primary, BooleanSupplier action, boolean stair) {
        panel.child(
            Scada
                .button(
                    () -> slot(y, stair) ? Scada.fit(text.get(), width - 4) : "",
                    () -> slot(y, stair) && !waiting() && enable.getAsBoolean(),
                    () -> slot(y, stair) && primary.getAsBoolean(),
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> slot(y, stair)));
    }

    private boolean stairs(boolean east, Finish material) {
        sync.cancel();
        flight = new CampusFlight(campus.plan(), page, new CampusFlight.Choice(east, material));
        return true;
    }

    private boolean toggle() {
        if (flight == null) return stairs(page.origin.x + page.width / 2 >= campus.plan().west + 72, strip.material);
        flight = null;
        sync.cancel();
        return true;
    }

    private boolean slot(int y, boolean stair) {
        return open() && facade.wall == null && (y == 2 || y >= 171 || stair == (flight != null));
    }

    void attach(ModularPanel panel) {
        facade.attach(panel);
        button(
            panel,
            82,
            2,
            54,
            () -> I18n.format(flight == null ? "gtie.flight.open" : "gtie.flight.back"),
            () -> true,
            () -> false,
            this::toggle);
        stairButton(
            panel,
            24,
            () -> flight.choice.east ? "F6   >   D6" : "D6   >   F6",
            () -> stairs(!flight.choice.east, flight.choice.material));
        stairButton(
            panel,
            45,
            () -> I18n.format("gtie.plan." + flight.choice.material.key) + "  >",
            () -> stairs(flight.choice.east, flight.choice.material.next()));
        panel.child(
            Scada.button(() -> I18n.format("gtie.campus.map"), () -> !waiting(), () -> false, this::close)
                .pos(139, 2)
                .size(65, 17)
                .setEnabledIf(w -> open()));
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
            () -> flight == null ? strip.draft(campus.plan(), page) != null : flight.frame != null,
            () -> flight == null ? sync.result(strip) == null : sync.result(flight) == null,
            () -> flight == null ? sync.request(strip, false) : sync.request(flight, false));
        button(
            panel,
            191,
            192,
            110,
            () -> label("guide"),
            () -> canLeave.getAsBoolean() && (flight == null ? sync.canProject(strip) : sync.canProject(flight)),
            () -> true,
            () -> flight == null ? sync.request(strip, true) : sync.request(flight, true));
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

    static String problem(Issue issue) {
        return label(
            issue.name()
                .toLowerCase(java.util.Locale.ROOT));
    }

    private static void detail(String key, int y, int color) {
        Scada.text(Scada.fit(key, 108), 192, y, color);
    }

    private void drawFlight() {
        CampusFlight.Bill b = sync.result(flight);
        boolean clear = b != null && b.issue == Issue.CLEAR;
        GuiDraw.drawRect(5, 4, 179, 105, Scada.SURFACE);
        GuiDraw.drawRect(5, 113, 179, 80, Scada.SURFACE);
        String side = flight.choice.east ? "F6" : "D6";
        line(side + "    " + I18n.format("gtie.flight.open"), 10, Scada.TEXT);
        if (flight.bottom == null) return;
        line("Y " + flight.bottom.y + "   " + flight.bottom.name, 25, Scada.INCOMING);
        if (flight.top != null) line("Y " + flight.top.y + "   " + flight.top.name, 38, Scada.INCOMING);
        if (!flight.levels()) {
            line(I18n.format("gtie.flight.rise"), 120, Scada.WARN);
            line(label("level"), 137, Scada.TEXT);
            return;
        }
        line("X " + (flight.x - 1) + " .. " + (flight.x + 10), 57, Scada.TEXT);
        line("Y " + (flight.bottom.y - 1) + " .. " + (flight.top.y + 2), 72, Scada.TEXT);
        line("Z " + (flight.z - 1) + " .. " + (flight.z + 11), 87, Scada.TEXT);
        if (flight.frame == null) {
            line(label("margin"), 121, Scada.WARN);
            return;
        }
        // Cross-section at the two outside lanes. Keep the ring and hatch out of this bill.
        GuiDraw.drawRect(191, 49, 110, 95, Scada.SURFACE);
        for (CampusFlight.Point p : flight.points) {
            int i = p.pos.x - flight.x;
            if (flight.choice.east) i = 9 - i;
            if (i != 0 && i != 4 || p.pos.z < flight.z + 2 || p.target == Cell.GLASS) continue;
            int j = p.pos.z - flight.z - 2;
            // The upper exit crosses the lower arrival. Show it only at the end of the unfolded profile.
            if (i == 4 && j < 2 && p.pos.y == flight.top.y) continue;
            int px = 198 + 6 * (i == 0 ? 15 - j : j);
            int py = 123 - (p.pos.y - flight.bottom.y) * 7;
            int color = p.stair() ? Scada.INCOMING : Scada.MUTED;
            if (clear && flight.snapshot(p.pos) == p.target.ordinal()) color = Scada.GOOD;
            if (b != null && p.pos.equals(b.problem)) color = Scada.BLOCKED;
            GuiDraw.drawRect(px, py, 5, 6, color);
            if (p.stair()) GuiDraw.drawRect(px, py, 2, 3, Scada.SURFACE);
        }
        detail(I18n.format("gtie.flight.profile"), 54, Scada.TEXT);
        detail(I18n.format("gtie.flight.bypass"), 132, Scada.INCOMING);
        if (waiting()) line(I18n.format("gtie.campus.checking"), 121, Scada.WARN);
        else if (b == null) {
            line(label("unverified"), 121, Scada.WARN);
            line(I18n.format("gtie.flight.ring"), 137, Scada.TEXT);
            line(label("space"), 153, Scada.TEXT);
            line(label("manual"), 173, Scada.MUTED);
        } else if (!clear) {
            line(problem(b.issue), 120, Scada.BLOCKED);
            Pos p = b.problem;
            if (p != null) {
                line("X " + p.x + "    Y " + p.y, 135, Scada.TEXT);
                line("Z " + p.z, 148, Scada.TEXT);
            }
            line(b.issue == Issue.ANCHOR ? I18n.format("gtie.flight.ring") : label("retry"), 172, Scada.WARN);
        } else {
            line(label("done") + "   " + b.done + " / " + flight.points.size(), 119, Scada.GOOD);
            line(I18n.format("gtie.plan." + flight.choice.material.key) + "   +" + b.solids(), 133, Scada.ACTION);
            line(I18n.format("gtie.flight.steps") + "   +" + b.steps, 146, Scada.ACTION);
            line(I18n.format("gtie.plan.glass") + "   +" + b.glass, 159, Scada.ACTION);
            line(
                b.missing.isEmpty() ? label("complete") : canLeave.getAsBoolean() ? label("manual") : label("local"),
                177,
                Scada.TEXT);
        }
    }

    void draw() {
        if (facade.wall != null) {
            facade.draw();
            return;
        }
        if (flight != null) {
            drawFlight();
            return;
        }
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
            line(problem(r.issue), 121, Scada.BLOCKED);
            if (r.row >= 0) line((strip.edge.vertical ? "Z " + (z + r.row) : "X " + (x + r.row)), 141, Scada.TEXT);
            line(label("retry"), 171, Scada.WARN);
        }
    }
}
