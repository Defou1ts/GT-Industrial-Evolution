package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Inspection never selects a new editor target until the player explicitly chooses one. */
@SideOnly(Side.CLIENT)
final class CampusPairView {

    private static final String[] DIRECTIONS = { "northView", "east", "south", "west" };
    private CampusPair pair;
    private Part focus;
    private Walls walls;
    private CampusSection section;
    private GalleryRenderer renderer;
    private CampusInterior eye;
    private int heading;
    private boolean list;
    private int sector = -1;

    boolean open() {
        return pair != null;
    }

    Part selected() {
        return focus;
    }

    boolean show(CampusCamera camera, CampusInterior from) {
        CampusPair selection = new CampusPair(camera.layout, camera.selected);
        if (selection.other() == null) return false;
        pair = selection;
        focus = pair.anchor;
        walls = Walls.OPEN;
        heading = (CampusPair.inward(focus) + from.offset()) % 4;
        return true;
    }

    boolean close() {
        pair = null;
        focus = null;
        section = null;
        renderer = null;
        eye = null;
        list = false;
        sector = -1;
        return true;
    }

    private boolean focus(Part room) {
        focus = room;
        section = null;
        renderer = null;
        if (eye != null) {
            eye = new CampusInterior();
            heading = CampusPair.inward(room);
        }
        return true;
    }

    boolean pick(double x, double y) {
        if (x < 0 || y < 0 || x >= CampusCamera.WIDTH || y >= CampusCamera.HEIGHT) return false;
        if (list) {
            if (sector >= 0 || y < 32) return false;
            int row = (int) (y - 32) / 13;
            int current = -1;
            do {
                current = pair.schedule()
                    .step(current, 1);
                if (current < 0) return false;
            } while (row-- > 0);
            sector = current;
            return true;
        }
        if (eye != null || section == null) return false;
        Part hit = section.pick((int) (x * 2), (int) (y * 2));
        return hit != null && focus(hit);
    }

    private boolean turn(int delta) {
        if (list) {
            sector = pair.schedule()
                .step(sector, delta);
            return true;
        }
        heading = (heading + delta + 4) % 4;
        if (eye != null) eye.turn(delta);
        return true;
    }

    CampusInterior viewpoint() {
        CampusInterior view = new CampusInterior();
        view.turn(heading - CampusPair.inward(focus));
        return view;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> open() ? Scada.fit(text.get(), width - 6) : "",
                    () -> open() && enabled.getAsBoolean(),
                    primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open()));
    }

    CampusFloors pinned(CampusFloors levels) {
        return pair.pin(levels);
    }

    void refresh(CampusCamera camera) {
        boolean first = focus == pair.anchor;
        int index = pair.index();
        pair = new CampusPair(camera.layout, camera.selected);
        for (int i = 0; i < index; i++) pair.next();
        focus = first ? pair.anchor : pair.other();
        section = null;
        renderer = null;
    }

    private boolean bothPinned() {
        return pair.anchor.roomData()
            .pinned()
            && pair.other()
                .roomData()
                .pinned();
    }

    void attach(ModularPanel panel, BooleanSupplier ready, BooleanSupplier pin, BooleanSupplier choose) {
        button(
            panel,
            76,
            2,
            60,
            () -> label(pair.canPin() ? "cutPins" : bothPinned() ? "cutLocked" : "cutNoDoor"),
            () -> ready.getAsBoolean() && pair.canPin(),
            () -> false,
            pin);
        for (int i = 0; i < 2; i++) {
            boolean first = i == 0;
            Supplier<Part> item = () -> first ? pair.anchor : pair.other();
            button(
                panel,
                206,
                20 + 19 * i,
                96,
                () -> name(item.get()),
                () -> true,
                () -> open() && focus == item.get(),
                () -> focus(item.get()));
        }
        button(
            panel,
            206,
            58,
            96,
            () -> label("cutNext") + " " + (pair.index() + 1) + "/" + pair.neighbours.size() + " >",
            () -> pair.neighbours.size() > 1,
            () -> false,
            () -> {
                sector = -1;
                return pair.next() && focus(pair.other());
            });
        button(
            panel,
            206,
            81,
            96,
            () -> label(list ? "cutAll" : walls == Walls.OPEN ? "cutOne" : walls == Walls.ONE ? "cutClose" : "cutBoth"),
            () -> list ? sector >= 0 : eye == null,
            () -> false,
            () -> {
                if (list) {
                    sector = -1;
                    return true;
                }
                walls = walls == Walls.OPEN ? Walls.ONE : walls == Walls.ONE ? Walls.CLOSED : Walls.OPEN;
                section = null;
                renderer = null;
                return true;
            });
        button(panel, 206, 100, 96, () -> label(eye == null ? "eyeLevel" : "cutPair"), () -> !list, () -> false, () -> {
            eye = eye == null ? viewpoint() : null;
            return true;
        });
        button(
            panel,
            206,
            119,
            96,
            () -> I18n.format(
                CampusAvenue.entrance(focus)
                    .pinned() ? "gtie.district.atDoor" : "gtie.district.noEntry"),
            () -> !list && CampusAvenue.entrance(focus)
                .pinned(),
            () -> false,
            () -> {
                heading = CampusPair.inward(focus);
                eye = new CampusInterior();
                return true;
            });
        button(panel, 206, 138, 96, () -> label(list ? "cutBack" : "cutList"), () -> true, () -> false, () -> {
            list = !list;
            return true;
        });
        button(panel, 206, 174, 96, () -> label("cutSelect"), () -> true, () -> false, choose);
        button(panel, 206, 193, 96, () -> label("cutCancel"), () -> true, () -> false, this::close);
        for (int delta : new int[] { -1, 1 }) button(
            panel,
            delta < 0 ? 6 : 32,
            193,
            24,
            () -> delta < 0 ? "<" : ">",
            () -> true,
            () -> false,
            () -> turn(delta));
    }

    private String name(Part p) {
        int sector = p.centerX() / 16 + 9 * (p.centerZ() / 16);
        return CampusPlan.label(sector) + "  "
            + label(
                p.kind.name()
                    .toLowerCase(java.util.Locale.ROOT))
            + " "
            + p.number;
    }

    void draw(CampusPlan plan, String warning) {
        if (list) schedule(plan);
        else if (eye != null) eye.draw(focus);
        else {
            if (section == null) {
                section = new CampusSection(pair.anchor, pair.other(), focus, walls);
                renderer = new GalleryRenderer(section);
            }
            renderer.render(0, 0, heading);
        }
        boolean pinned = focus.roomData()
            .pinned();
        Scada.text(
            Scada.fit(label(pinned ? "cutPinned" : "concept"), 92),
            202,
            142,
            pinned ? Scada.ACTION : Scada.MUTED);
        Scada.text(
            Scada.fit(
                "X " + (plan.west + focus.centerX()) + "   Z " + (plan.north + focus.centerZ()) + "   Y " + focus.y,
                192),
            2,
            160,
            Scada.TEXT);
        String info = list ? label("cutEstimate")
            : label("fitting" + focus.bay.interior(focus.slot).code) + "   "
                + focus.width
                + "×"
                + focus.depth
                + "   "
                + label(DIRECTIONS[heading]);
        Scada.text(
            Scada.fit(warning == null ? info : label(warning), 138),
            55,
            180,
            warning != null ? Scada.BLOCKED : list ? Scada.WARN : Scada.INCOMING);
    }

    private static String material(Finish finish) {
        return I18n.format("gtie.plan." + WorkshopBay.key(finish.cell));
    }

    private void schedule(CampusPlan plan) {
        CampusPair.Schedule bill = pair.schedule();
        Scada
            .text(sector < 0 ? label("cutList") : CampusPlan.label(sector) + "   Y " + (focus.y + 1), 4, 4, Scada.TEXT);
        if (sector < 0) Scada.alignRight(
            bill.rooms[0] + " + " + bill.rooms[1] + " = " + (bill.rooms[0] + bill.rooms[1]),
            192,
            4,
            Scada.ACTION);
        Scada.alignRight(material(bill.first), 73, 20, Scada.TEXT);
        if (bill.second != null) Scada.alignRight(material(bill.second), 134, 20, Scada.TEXT);
        Scada.alignRight(I18n.format("gtie.plan.glow"), 192, 20, Scada.TEXT);
        if (sector >= 0) {
            partRow(pair.anchor, 0, 39, bill);
            partRow(pair.other(), 1, 70, bill);
            int x = plan.west + 16 * (sector % CampusPlan.SIDE), z = plan.north + 16 * (sector / CampusPlan.SIDE);
            Scada.text("X  " + x + " … " + (x + 15), 4, 106, Scada.MUTED);
            Scada.text("Z  " + z + " … " + (z + 15), 4, 119, Scada.MUTED);
            row(label("trimAllBlocks"), 141, bill.quantities[sector], bill, Scada.ACTION);
            return;
        }
        int y = 34;
        for (int s = 0; s < bill.quantities.length; s++) {
            int[] counts = bill.quantities[s];
            if (counts[0] + counts[1] + counts[2] == 0) continue;
            GuiDraw.drawRect(0, y - 2, 196, 12, Scada.SURFACE);
            row(CampusPlan.label(s) + " >", y, counts, bill, Scada.TEXT);
            y += 13;
        }
        if (bill.rooms[0] == 0 || bill.rooms[1] == 0)
            Scada.text(Scada.fit(label("cutNone"), 188), 4, y + 2, Scada.WARN);
        row(label("trimAllBlocks"), 141, bill.total, bill, Scada.ACTION);
    }

    private void partRow(Part room, int index, int y, CampusPair.Schedule bill) {
        Scada.text(name(room), 4, y, room == focus ? Scada.ACTION : Scada.TEXT);
        GuiDraw.drawRect(0, y + 10, 196, 13, Scada.SURFACE);
        row("", y + 12, bill.byRoom[index][sector], bill, Scada.TEXT);
    }

    private static void row(String name, int y, int[] amounts, CampusPair.Schedule bill, int color) {
        Scada.text(name, 4, y, color);
        for (int i = 0; i < 3; i++) if (i != 1 || bill.second != null) Scada
            .alignRight("" + amounts[i], i == 0 ? 73 : i == 1 ? 134 : 192, y, amounts[i] == 0 ? Scada.MUTED : color);
    }
}
