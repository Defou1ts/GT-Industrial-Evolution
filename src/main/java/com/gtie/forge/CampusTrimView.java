package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Design counts are local. Only a server-reviewed saved finish can report installed blocks. */
@SideOnly(Side.CLIENT)
final class CampusTrimView {

    private static final String[] SIDES = { "northView", "east", "south", "west", "trimAll" };
    private final CampusDeckSync guide;
    private final Survey page;
    private final BooleanSupplier openModel, saved, canLeave;
    private CampusTrim trim;
    private CampusFloors levels;
    private CampusInterior eye;
    private Part preview;
    private boolean before;
    private CampusPlan plan;
    private CampusFacade wall;
    private Finish original, material;
    private int phase, x, z;
    private final int[] sectors = new int[CampusPlan.COUNT];

    CampusTrimView(CampusDeckSync guide, Survey page, BooleanSupplier openModel, BooleanSupplier saved,
        BooleanSupplier canLeave) {
        this.guide = guide;
        this.page = page;
        this.openModel = openModel;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    boolean open() {
        return trim != null && openModel.getAsBoolean();
    }

    boolean show(CampusLayout layout, Part room) {
        plan = layout.plan;
        levels = layout.floors;
        trim = new CampusTrim(room);
        original = CampusFacade.finish(room.bay, room.slot);
        x = plan.west + room.x;
        z = plan.north + room.z;
        return select(CampusTrim.ALL, original);
    }

    boolean close() {
        if (trim != null) guide.cancel();
        trim = null;
        levels = null;
        plan = null;
        eye = null;
        preview = null;
        wall = null;
        return true;
    }

    private boolean select(int side, Finish finish) {
        if (phase != side) eye = null;
        phase = side;
        material = finish;
        guide.cancel();
        Part room = trim.room;
        before = false;
        preview = room;
        if (material != original) {
            CampusRooms.Change proposal = room.bay.edit(room.slot, finishAction());
            if (proposal.error == null) preview = proposal.bay.part(levels, room.slot, false);
            else material = original;
        }
        wall = reviewable()
            ? CampusFacade.select(plan, page, new Choice(room.bay.id, room.slot, phase, material, Section.TRIM))
            : null;
        java.util.Arrays.fill(sectors, 0);
        if (trim.count[phase] > 0) for (int j = 1; j < room.depth - 1; j++) for (int i = 1; i < room.width - 1; i++) {
            if (selected(trim.side(i, j))) sectors[plan.sector(x + i, z + j)]++;
        }
        return true;
    }

    private boolean selected(int side) {
        return side >= 0 && (phase == CampusTrim.ALL || phase == side);
    }

    private boolean reviewable() {
        return material == original && saved.getAsBoolean();
    }

    private boolean ready() {
        return wall != null && wall.frame != null && reviewable();
    }

    private Action finishAction() {
        return material == Finish.BRICK ? Action.BRICK : material == Finish.QUARTZ ? Action.QUARTZ : Action.GRAPHITE;
    }

    private boolean apply(Function<Action, Boolean> change) {
        Action action = finishAction();
        close();
        return change.apply(action);
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String block(Finish value) {
        return I18n.format("gtie.plan." + WorkshopBay.key(value.cell));
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> open() ? Scada.fit(text.get(), width - 6) : "",
                    () -> open() && !guide.waiting() && enabled.getAsBoolean(),
                    primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open()));
    }

    void attach(ModularPanel panel, Function<Action, Boolean> change) {
        for (int i = 0; i < SIDES.length; i++) {
            int side = i;
            button(
                panel,
                206,
                20 + i * 20,
                96,
                () -> (side == phase ? "> " : "") + label(SIDES[side]) + "  " + trim.count[side],
                () -> trim.count[side] > 0 && phase != side,
                () -> false,
                () -> select(side, material));
        }
        button(
            panel,
            206,
            123,
            96,
            () -> block(material) + " >",
            () -> trim.count[phase] > 0 && !trim.room.roomData()
                .pinned(),
            () -> false,
            () -> select(phase, material.next()));
        button(
            panel,
            206,
            143,
            96,
            () -> label("apply"),
            () -> material != original && !before,
            () -> true,
            () -> apply(change));
        button(
            panel,
            206,
            166,
            96,
            () -> deck("quote"),
            () -> eye == null && ready(),
            () -> guide.result(wall) == null,
            () -> guide.request(wall, false));
        button(
            panel,
            206,
            186,
            96,
            () -> deck("guide"),
            () -> eye == null && ready() && canLeave.getAsBoolean() && guide.canProject(wall),
            () -> true,
            () -> guide.request(wall, true));
        button(panel, 6, 193, 72, () -> label("trimBack"), () -> true, () -> false, this::close);
        button(
            panel,
            80,
            193,
            72,
            () -> label(eye == null ? "eyeLevel" : "trimSheet"),
            () -> trim.count[phase] > 0,
            () -> false,
            () -> {
                eye = eye == null ? new CampusInterior() : null;
                before = false;
                return true;
            });
        button(
            panel,
            154,
            193,
            48,
            () -> label(before ? "trimAfter" : "trimBefore"),
            () -> eye != null && material != original,
            () -> false,
            () -> {
                before = !before;
                return true;
            });
        button(panel, 87, 2, 49, () -> "90° >", () -> eye != null, () -> false, () -> eye.turn(1));
    }

    private void map(Bill bill) {
        Part room = trim.room;
        int pitch = Math.min(12, 100 / Math.max(room.width, room.depth));
        int left = 54 - room.width * pitch / 2, top = 54 - room.depth * pitch / 2;
        GuiDraw.drawRect(left, top, pitch * room.width, pitch * room.depth, Scada.SURFACE);
        GuiDraw.drawRect(left + pitch, top + pitch, pitch * (room.width - 2), pitch * (room.depth - 2), Scada.CANVAS);
        for (int i = 1; i < room.width; i++)
            if ((x + i) % 16 == 0) GuiDraw.drawRect(left + i * pitch - 1, top, 1, room.depth * pitch, Scada.TEXT);
        for (int j = 1; j < room.depth; j++)
            if ((z + j) % 16 == 0) GuiDraw.drawRect(left, top + j * pitch - 1, room.width * pitch, 1, Scada.TEXT);
        for (int j = 0; j < room.depth; j++) for (int i = 0; i < room.width; i++) {
            int side = trim.side(i, j), color = Scada.MUTED;
            if (trim.threshold(i, j)) color = Scada.WARN;
            else if (side < 0 || trim.count[phase] == 0) continue;
            else if (selected(side)) color = Scada.ACTION;
            int a = left + i * pitch, b = top + j * pitch;
            GuiDraw.drawRect(a, b, pitch - 1, pitch - 1, color);
            if (side >= 0) GuiDraw.drawRect(a + 1, b + 1, pitch - 3, pitch - 3, Scada.CANVAS);
        }
        if (bill != null) for (CampusFlight.Point point : wall.points) {
            if (Survey.type(wall.snapshot(point.pos)) == point.target) GuiDraw.drawRect(
                left + (point.pos.x - x) * pitch,
                top + (point.pos.z - z) * pitch,
                pitch - 1,
                pitch - 1,
                Scada.GOOD);
        }
        Scada.text(room.width + " × " + room.depth, 112, 7, Scada.TEXT);
        Scada.text("Y " + (room.y + 1), 112, 21, Scada.INCOMING);
        int row = 36;
        for (int s = 0; s < sectors.length; s++) if (sectors[s] > 0) {
            Scada.text(CampusPlan.label(s), 112, row, Scada.TEXT);
            Scada.alignRight("" + sectors[s], 185, row, Scada.ACTION);
            row += 13;
        }
        if (trim.door >= 0) Scada.text(I18n.format("gtie.facade.door") + " 2×2", 112, 91, Scada.WARN);
    }

    private static void line(String value, int y, int color) {
        Scada.text(Scada.fit(value, 188), 4, y, color);
    }

    void draw() {
        Part room = trim.room;
        if (eye != null) {
            eye.draw(before ? room : preview);
            line(block(before ? original : material) + "  × " + trim.count[CampusTrim.ALL], 157, Scada.TEXT);
            if (material != original)
                Scada.alignRight(label(before ? "trimBefore" : "trimAfter"), 193, 157, Scada.ACTION);
            return;
        }
        Bill bill = ready() ? guide.result(wall) : null;
        boolean clear = bill != null && bill.issue == Issue.CLEAR;
        map(clear ? bill : null);
        GuiDraw.drawRect(0, 108, 196, 46, Scada.SURFACE);
        int total = trim.count[CampusTrim.ALL];
        if (total == 0) {
            line(trim.door < 0 ? I18n.format("gtie.facade.pin") : label("trimSize"), 115, Scada.WARN);
            return;
        }
        if (guide.waiting()) line(I18n.format("gtie.campus.checking"), 115, Scada.TEXT);
        else if (material != original) {
            line(label("trimChange"), 113, Scada.INCOMING);
            line(block(original) + "  -" + total, 127, Scada.TEXT);
            line(block(material) + "  +" + total, 141, Scada.ACTION);
            line(label("trimCost"), 157, Scada.TEXT);
        } else if (bill != null) {
            if (clear) {
                line(deck("done") + "  " + bill.done + " / " + trim.count[phase], 113, Scada.GOOD);
                line(block(material) + "  +" + bill.solids(), 127, Scada.TEXT);
                line(
                    bill.missing.isEmpty() ? deck("complete")
                        : !canLeave.getAsBoolean() ? deck("local") : deck("manual"),
                    141,
                    Scada.INCOMING);
            } else {
                line(CampusDeckView.problem(bill.issue), 113, Scada.BLOCKED);
                if (bill.problem != null)
                    line(bill.problem.x + " / " + bill.problem.y + " / " + bill.problem.z, 127, Scada.TEXT);
                line(deck("retry"), 141, Scada.WARN);
            }
        } else {
            line(
                !reviewable() ? label("savePath") : !ready() ? deck("margin") : deck("unverified"),
                113,
                Scada.INCOMING);
            line("X " + (x - 1) + " .. " + (x + room.width), 127, Scada.TEXT);
            line("Z " + (z - 1) + " .. " + (z + room.depth), 141, Scada.TEXT);
            line("Y " + room.y + " .. " + (room.y + 2), 157, Scada.TEXT);
        }
        if (material == original && bill != null)
            Scada.alignRight(label(SIDES[phase]) + "  × " + trim.count[phase], 194, 157, Scada.ACTION);
    }
}
