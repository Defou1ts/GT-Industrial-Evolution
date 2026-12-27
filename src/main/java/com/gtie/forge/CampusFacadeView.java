package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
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
    private int layer;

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
        layer = next.y;
        return true;
    }

    private boolean change(int phase, Finish finish) {
        return choose(
            CampusFacade.select(
                wall.plan,
                page,
                new Choice(wall.choice.bay, wall.choice.slot, phase, finish, wall.choice.section)));
    }

    private boolean section() {
        Section[] choices = Section.values();
        Section next = choices[(wall.choice.section.ordinal() + 1) % choices.length];
        return choose(
            CampusFacade
                .select(wall.plan, page, new Choice(wall.choice.bay, wall.choice.slot, 0, wall.choice.material, next)));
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
        button(panel, 108, () -> label(wall.choice.section.key) + " >", () -> true, this::section);
        button(
            panel,
            129,
            () -> wall.shell == null ? "Y " + wall.y + " .. " + (wall.y + wall.height - 1)
                : label("layer") + " " + layer + (wall.height > 1 ? " >" : ""),
            () -> wall.shell != null && wall.height > 1,
            () -> {
                layer = layer + 1 == wall.y + wall.height ? wall.y : layer + 1;
                return true;
            });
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

    private void footprint(Bill bill) {
        CampusShell shell = wall.shell;
        int pitch = Math.min(10, 100 / Math.max(shell.width, shell.depth));
        int left = 58 - shell.width * pitch / 2, north = 56 - shell.depth * pitch / 2;
        GuiDraw.drawRect(left, north, pitch * shell.width, pitch * shell.depth, Scada.CANVAS);
        for (int i = 1; i < shell.width; i++) if ((shell.left + i) % 16 == 0)
            GuiDraw.drawRect(left + pitch * i - 1, north, 1, pitch * shell.depth, Scada.MUTED);
        for (int j = 1; j < shell.depth; j++) if ((wall.z + j) % 16 == 0)
            GuiDraw.drawRect(left, north + pitch * j - 1, pitch * shell.width, 1, Scada.MUTED);
        int[] remaining = new int[CampusPlan.COUNT];
        java.util.Arrays.fill(remaining, -1);
        Point next = bill == null || bill.missing.isEmpty() ? null : bill.missing.get(0);
        for (Point point : wall.points) {
            int sector = wall.plan.sector(point.pos.x, point.pos.z);
            if (remaining[sector] < 0) remaining[sector] = 0;
            boolean done = bill != null && Survey.type(wall.snapshot(point.pos)) == point.target;
            if (!done) remaining[sector]++;
            if (point.pos.y != layer) continue;
            int x = left + pitch * (point.pos.x - shell.left), z = north + pitch * (point.pos.z - wall.z);
            int color = point.target == Cell.GLASS ? Scada.INCOMING
                : point.target == Cell.GLOW ? Scada.WARN : Scada.TEXT;
            GuiDraw.drawRect(x, z, pitch - 1, pitch - 1, done ? Scada.GOOD : point == next ? Scada.ACTION : color);
            if (!done && point != next) GuiDraw.drawRect(x + 1, z + 1, pitch - 3, pitch - 3, Scada.CANVAS);
        }
        Scada.text(shell.width + " × " + shell.depth, 115, 10, Scada.TEXT);
        Scada.text("Y " + layer, 115, 24, Scada.INCOMING);
        int row = 42;
        for (int sector = 0; sector < remaining.length; sector++) if (remaining[sector] >= 0) {
            Scada.text(CampusPlan.label(sector), 115, row, Scada.TEXT);
            if (bill != null) Scada.alignRight("+" + remaining[sector], 177, row, Scada.ACTION);
            row += 14;
        }
    }

    void draw() {
        Bill bill = sync.result(wall);
        boolean clear = bill != null && bill.issue == Issue.CLEAR;
        GuiDraw.drawRect(5, 4, 179, 105, Scada.SURFACE);
        GuiDraw.drawRect(5, 113, 179, 80, Scada.SURFACE);
        int top = wall.y + wall.height - 1, end = wall.z + wall.room.depth - 1;
        if (wall.shell == null) {
            line(label("open") + "   X " + wall.x, 9, Scada.TEXT);
            line("Z " + wall.z + " .. " + end, 22, Scada.INCOMING);
            elevation(clear ? bill : null);
        } else footprint(clear ? bill : null);
        detail(
            wall.shell != null ? deck("manual") : wall.door > 0 ? label("door") + " 2×2" : label("solid"),
            135,
            Scada.INCOMING);
        if (sync.waiting()) line(I18n.format("gtie.campus.checking"), 121, Scada.WARN);
        else if (wall.room.height < 3) line(label("low"), 121, Scada.WARN);
        else if (wall.shell != null && !wall.shell.available()) {
            line(label(wall.room.height < 4 ? "short" : "pin"), 121, Scada.WARN);
            line(I18n.format("gtie.model.street"), 141, Scada.TEXT);
        } else if (wall.frame == null) {
            line(deck("margin"), 121, Scada.WARN);
            line("X " + (wall.minX() - 1) + " .. " + (wall.maxX() + 1), 138, Scada.TEXT);
            line("Y " + (wall.y - 1) + " .. " + top, 154, Scada.TEXT);
            line("Z " + (wall.z - 1) + " .. " + (end + 1), 170, Scada.TEXT);
        } else if (bill == null) {
            line(deck("unverified"), 121, Scada.WARN);
            line(
                wall.choice.section == Section.ROOF ? label("rim")
                    : wall.choice.phase == 0 ? deck("base") : label("course"),
                139,
                Scada.TEXT);
            line(label("passage"), 155, Scada.TEXT);
            line(deck("check"), 175, Scada.MUTED);
        } else if (!clear) {
            line(
                bill.issue == Issue.FLOOR ? label("occupied")
                    : bill.issue == Issue.ANCHOR ? label("rim") : CampusDeckView.problem(bill.issue),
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
                String coords = next.pos.x + " / " + next.pos.y + " / " + next.pos.z;
                line(canLeave.getAsBoolean() ? coords : deck("local"), 175, Scada.ACTION);
            } else line(deck("complete"), 175, Scada.GOOD);
        }
    }
}
