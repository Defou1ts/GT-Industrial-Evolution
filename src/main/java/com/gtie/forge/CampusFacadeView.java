package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Elevation runs north to south. Keep one Z scale across chunk boundaries. */
@SideOnly(Side.CLIENT)
final class CampusFacadeView {

    private final Survey page;
    private final CampusDeckSync sync;
    private final BooleanSupplier canLeave, open;
    CampusFacade wall;

    CampusFacadeView(Survey page, CampusDeckSync sync, BooleanSupplier canLeave, BooleanSupplier open) {
        this.page = page;
        this.sync = sync;
        this.canLeave = canLeave;
        this.open = open;
    }

    private static String label(String key) {
        return I18n.format("gtie.facade." + key);
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private static String material(Cell cell) {
        return I18n.format("gtie.plan." + WorkshopBay.key(cell));
    }

    void show(CampusPlan plan) {
        sync.cancel();
        wall = null;
        for (int id = 30; id <= 31; id++) {
            Bay bay = CampusRooms.layout(plan.floors, id);
            for (int i = 0; i < bay.size(); i++) {
                CampusFacade next = room(plan, bay, i);
                if (wall == null || wall.room.height < 3) wall = next;
                if (next.frame != null) {
                    wall = next;
                    return;
                }
            }
        }
    }

    boolean select(CampusPlan plan, CampusLayout.Part part) {
        if (part == null || !part.bay.frontage() || plan.floors.size() == 0) return false;
        Bay bay = CampusRooms.layout(plan.floors, part.bay.id);
        if (!part.bay.same(bay)) return false;
        return choose(room(plan, bay, part.slot));
    }

    private CampusFacade room(CampusPlan plan, Bay bay, int slot) {
        Finish finish = Finish.byCode(
            bay.room(slot)
                .wall());
        // Match the warm west and pale east default walls. Graphite uses the labelled cobble substitute.
        if (finish == Finish.COBBLE) finish = bay.id == 30 ? Finish.BRICK : Finish.QUARTZ;
        return CampusFacade.select(plan, page, new Choice(bay.id, slot, 0, finish == null ? Finish.COBBLE : finish));
    }

    private boolean choose(CampusFacade next) {
        if (next == null) return false;
        sync.cancel();
        wall = next;
        return true;
    }

    private boolean change(int phase, Finish finish) {
        return choose(
            CampusFacade.select(wall.plan, page, new Choice(wall.choice.bay, wall.choice.slot, phase, finish)));
    }

    private boolean visible() {
        return wall != null && open.getAsBoolean();
    }

    private void button(ModularPanel panel, int y, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> visible() ? Scada.fit(text.get(), 106) : "",
                    () -> visible() && !sync.waiting() && enabled.getAsBoolean(),
                    () -> visible() && (y == 171 && sync.result(wall) == null || y == 192 && sync.canProject(wall)),
                    action)
                .pos(191, y)
                .size(110, 17)
                .setEnabledIf(w -> visible()));
    }

    private String side() {
        return I18n.format(wall.choice.bay == 30 ? "gtie.model.west" : "gtie.model.east");
    }

    void attach(ModularPanel panel) {
        button(
            panel,
            24,
            () -> side() + "  <>",
            () -> true,
            () -> choose(room(wall.plan, CampusRooms.layout(wall.plan.floors, 61 - wall.choice.bay), 0)));
        button(
            panel,
            45,
            () -> label("room") + " " + wall.room.number + (wall.room.bay.size() > 1 ? " >" : ""),
            () -> wall.room.bay.size() > 1,
            () -> choose(room(wall.plan, wall.room.bay, (wall.choice.slot + 1) % wall.room.bay.size())));
        button(
            panel,
            66,
            () -> deck("phase") + " " + (wall.choice.phase + 1) + "/" + wall.phases + " >",
            () -> wall.phases > 1,
            () -> change((wall.choice.phase + 1) % wall.phases, wall.choice.material));
        button(
            panel,
            87,
            () -> material(wall.choice.material.cell) + " >",
            () -> true,
            () -> change(wall.choice.phase, wall.choice.material.next()));
        button(panel, 171, () -> deck("quote"), () -> wall.frame != null, () -> sync.request(wall, false));
        button(
            panel,
            192,
            () -> deck("guide"),
            () -> canLeave.getAsBoolean() && sync.canProject(wall),
            () -> sync.request(wall, true));
    }

    private static void line(String value, int y, int color) {
        Scada.text(Scada.fit(value, 167), 11, y, color);
    }

    private static void detail(String value, int y, int color) {
        Scada.text(Scada.fit(value, 108), 192, y, color);
    }

    private void elevation(Bill bill) {
        int pitch = Math.min(11, 160 / wall.room.depth);
        int left = 94 - wall.room.depth * pitch / 2;
        String subtotal = "";
        int missing = 0;
        for (int j = 0; j < wall.room.depth; j++) {
            int px = left + pitch * j;
            if (j > 0 && (wall.z + j) % 16 == 0) GuiDraw.drawRect(px - 1, 34, 1, 54, Scada.TEXT);
            for (int row = 0; row < wall.height; row++) {
                int py = 86 - (row + 1) * 10;
                Cell target = wall.target(j, wall.y + row);
                if (target == Cell.AIR) continue;
                boolean done = bill != null && Survey.type(
                    wall.page.code(wall.x - page.origin.x, wall.y + row - page.origin.y, wall.z + j - page.origin.z))
                    == target;
                int color = target == Cell.GLASS ? Scada.INCOMING : target == Cell.GLOW ? Scada.WARN : Scada.TEXT;
                GuiDraw.drawRect(px, py, pitch - 2, 8, done ? Scada.GOOD : color);
                if (!done) {
                    GuiDraw.drawRect(px + 1, py + 1, pitch - 4, 6, Scada.CANVAS);
                    missing++;
                }
            }
            if (j == wall.room.depth - 1 || (wall.z + j + 1) % 16 == 0) {
                subtotal += wall.sector(wall.z + j) + (bill == null ? "" : " +" + missing) + "   ";
                missing = 0;
            }
        }
        line(subtotal, 94, Scada.TEXT);
    }

    void draw() {
        Bill bill = sync.result(wall);
        boolean clear = bill != null && bill.issue == Issue.CLEAR;
        GuiDraw.drawRect(5, 4, 179, 105, Scada.SURFACE);
        GuiDraw.drawRect(5, 113, 179, 80, Scada.SURFACE);
        int top = wall.y + wall.height - 1, end = wall.z + wall.room.depth - 1;
        line(label("open") + "   X " + wall.x, 9, Scada.TEXT);
        line("Z " + wall.z + " .. " + end, 22, Scada.INCOMING);
        elevation(clear ? bill : null);
        detail(
            I18n.format(
                "gtie.model.wall" + wall.room.roomData()
                    .wall()),
            96,
            Scada.MUTED);
        detail("Y " + wall.y + " .. " + top, 111, Scada.TEXT);
        detail(wall.door > 0 ? label("door") + " 2×2" : label("solid"), 126, Scada.INCOMING);
        detail(deck("manual"), 140, Scada.TEXT);
        if (sync.waiting()) line(I18n.format("gtie.campus.checking"), 121, Scada.WARN);
        else if (wall.room.height < 3) line(label("low"), 121, Scada.WARN);
        else if (wall.frame == null) {
            line(deck("margin"), 121, Scada.WARN);
            line("X " + (wall.x - 1) + " .. " + (wall.x + 1), 138, Scada.TEXT);
            line("Y " + (wall.y - 1) + " .. " + top, 154, Scada.TEXT);
            line("Z " + (wall.z - 1) + " .. " + (end + 1), 170, Scada.TEXT);
        } else if (bill == null) {
            line(deck("unverified"), 121, Scada.WARN);
            line(wall.choice.phase == 0 ? deck("base") : label("course"), 139, Scada.TEXT);
            line(label("passage"), 155, Scada.TEXT);
            line(deck("check"), 175, Scada.MUTED);
        } else if (!clear) {
            line(
                bill.issue == Issue.FLOOR ? label("occupied") : CampusDeckView.problem(bill.issue),
                121,
                Scada.BLOCKED);
            if (bill.problem != null)
                line(bill.problem.x + " / " + bill.problem.y + " / " + bill.problem.z, 141, Scada.TEXT);
            line(deck("retry"), 171, Scada.WARN);
        } else {
            line(deck("done") + "  " + bill.done + " / " + wall.points.size(), 118, Scada.GOOD);
            line(material(wall.choice.material.cell) + "  +" + bill.solids(), 131, Scada.TEXT);
            line(material(Cell.GLASS) + "  +" + bill.glass, 144, Scada.INCOMING);
            line(material(Cell.GLOW) + "  +" + bill.lamps, 157, Scada.WARN);
            if (!bill.missing.isEmpty()) {
                Point next = bill.missing.get(0);
                line(
                    canLeave.getAsBoolean() ? label("next") + "  " + next.pos.y + " / " + next.pos.z : deck("local"),
                    175,
                    Scada.ACTION);
            } else line(deck("complete"), 175, Scada.GOOD);
        }
    }
}
