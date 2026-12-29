package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.CopyDoor;
import com.gtie.forge.CampusRooms.Room;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** North-up parcel, two-room section and eye-level view of the same proposed copy. */
@SideOnly(Side.CLIENT)
final class CampusCopyView {

    private static final int LEFT = 14, TOP = 17, UNIT = 6;
    private CampusCopy copy;
    private GalleryRenderer section;
    private CampusInterior eye;
    private int heading;
    private boolean cut;
    private BooleanSupplier current;

    boolean open() {
        return copy != null;
    }

    void show(CampusLayout layout, Part source) {
        copy = new CampusCopy(layout, source);
        heading = 0;
        plan();
    }

    boolean close() {
        copy = null;
        return plan();
    }

    private boolean plan() {
        section = null;
        eye = null;
        cut = false;
        return true;
    }

    private boolean change(Runnable edit) {
        edit.run();
        section = null;
        if (copy.target == null) plan();
        return true;
    }

    boolean pick(double x, double y) {
        if (cut || eye != null
            || x < LEFT
            || x >= LEFT + 20 * UNIT
            || y < TOP
            || y >= TOP + 20 * UNIT
            || copy.count() == 0) return false;
        return change(() -> copy.nearest((int) (x - LEFT) / UNIT, (int) (y - TOP) / UNIT));
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private String door() {
        if (copy.door == CopyDoor.DEFAULT)
            return label(copy.source.bay.template == CampusStyle.HYBRID ? "copyFree" : "copyAuto");
        boolean x = copy.door == CopyDoor.X;
        boolean positive = (copy.source.bay.q & (x ? 1 : 2)) == 0;
        return label("copyPin") + (positive ? " +" : " -") + (x ? "X" : "Z");
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action) {
        panel.child(
            Scada
                .button(
                    () -> open() ? Scada.fit(title.get(), width - 6) : "",
                    () -> open() && enabled.getAsBoolean(),
                    () -> y == 193,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open()));
    }

    void attach(ModularPanel panel, BooleanSupplier ready, Predicate<CampusCopy> accept) {
        current = ready;
        for (int delta : new int[] { -1, 1 }) {
            button(
                panel,
                delta < 0 ? 206 : 282,
                20,
                20,
                () -> delta < 0 ? "<" : ">",
                () -> copy.count() > 1,
                () -> change(() -> copy.step(delta)));
        }
        button(panel, 206, 40, 96, this::door, () -> true, () -> change(copy::cycleDoor));
        button(
            panel,
            206,
            60,
            96,
            () -> label("turn") + " " + 90 * copy.turns + "°",
            () -> true,
            () -> change(copy::turn));
        BooleanSupplier tall = () -> copy.target != null && copy.target.height >= 3;
        button(panel, 206, 80, 96, () -> label(cut ? "copyPlan" : "cutPair"), tall, () -> {
            if (cut) return plan();
            eye = null;
            cut = true;
            return true;
        });
        button(panel, 206, 100, 96, () -> label(eye != null ? "copyPlan" : "eyeLevel"), tall, () -> {
            if (eye != null) return plan();
            plan();
            eye = new CampusInterior();
            return true;
        });
        button(panel, 206, 120, 96, () -> label("copyView"), () -> cut || eye != null, () -> {
            if (eye != null) return eye.turn(1);
            heading = (heading + 1) & 3;
            return true;
        });
        button(panel, 206, 174, 96, () -> label("cutCancel"), () -> true, this::close);
        button(
            panel,
            206,
            193,
            96,
            () -> label("copyApply"),
            () -> current.getAsBoolean() && copy.proposal != null,
            () -> {
                if (accept.test(copy)) return close();
                copy.error = "guard";
                copy.proposal = null;
                return true;
            });
    }

    void draw() {
        Part target = copy.target;
        if (cut) {
            if (section == null)
                section = new GalleryRenderer(new CampusSection(copy.source, target, target, CampusSection.Walls.OPEN));
            section.render(0, 0, heading);
        } else if (eye != null) eye.draw(target);
        else grid();
        String count = (target == null ? 0 : copy.index() + 1) + "/" + copy.count();
        Scada.text(count, 248 - Scada.width(count) / 2, 5, Scada.TEXT);
        if (target != null) {
            Scada.text(copy.bounds(true), 2, 158, Scada.TEXT);
            Scada.text(copy.bounds(false), 2, 169, Scada.TEXT);
            Scada.alignRight(copy.sectors() + "   Y " + target.y, 194, 158, Scada.ACTION);
            Scada.alignRight(target.width + "×" + target.depth, 194, 169, Scada.MUTED);
            Scada.text(label("solid"), 202, 123, Scada.MUTED);
            Scada.alignRight("" + copy.solid, 293, 123, copy.solid == 0 ? Scada.TEXT : Scada.WARN);
            Scada.text(label("missing"), 202, 136, Scada.MUTED);
            Scada.alignRight("" + copy.missing, 293, 136, copy.missing == 0 ? Scada.TEXT : Scada.WARN);
        }
        String error = current.getAsBoolean() ? copy.error : "guard";
        String hint = error != null ? error
            : target.height < 3 ? "copyLow" : cut || eye != null ? "copyDraft" : "copyPick";
        Scada.text(Scada.fit(label(hint), 192), 2, 181, error != null ? Scada.BLOCKED : Scada.INCOMING);
    }

    private void grid() {
        Bay bay = copy.source.bay;
        GuiDraw.drawRect(LEFT, TOP, 120, 120, Scada.SURFACE);
        for (int i = 0; i <= 20; i++) {
            GuiDraw.drawRect(LEFT + UNIT * i, TOP, 1, 120, Scada.RULE);
            GuiDraw.drawRect(LEFT, TOP + UNIT * i, 120, 1, Scada.RULE);
        }
        for (int i = 0; i < bay.size(); i++) {
            Part room = bay.part(copy.layout.floors, i, false);
            plot(room, i == copy.source.slot ? Scada.INCOMING : Scada.MUTED);
        }
        if (copy.target != null) plot(copy.target, Scada.ACTION);
        for (int i = 1; i < 20; i++) {
            if ((bay.left + i) % 16 == 0) GuiDraw.drawRect(LEFT + i * UNIT, TOP, 1, 120, Scada.TEXT);
            if ((bay.north + i) % 16 == 0) GuiDraw.drawRect(LEFT, TOP + i * UNIT, 120, 1, Scada.TEXT);
        }
        for (int i = 0; i < copy.count(); i++) {
            Room r = copy.option(i);
            int x = LEFT + UNIT * (r.x + r.w / 2) + 3, z = TOP + UNIT * (r.z + r.d / 2) + 3;
            boolean active = i == copy.index();
            GuiDraw.drawRect(x - 2, z - 2, 5, 5, Scada.CANVAS);
            GuiDraw.drawRect(x - 1, z - 1, 3, 3, active ? Scada.WARN : Scada.TEXT);
            if (active) {
                GuiDraw.drawRect(x - 3, z, 7, 1, Scada.WARN);
                GuiDraw.drawRect(x, z - 3, 1, 7, Scada.WARN);
            }
        }
        Scada.text("Z-", 66, 3, Scada.MUTED);
        Scada.text("Z+", 66, 142, Scada.MUTED);
        Scada.text("X-", 1, 71, Scada.MUTED);
        Scada.text("X+", 136, 71, Scada.MUTED);
        Scada.text(label("copyFrom"), 151, 15, Scada.INCOMING);
        Scada.text("#" + copy.source.number, 151, 27, Scada.TEXT);
        Scada.text(label("clone"), 151, 51, Scada.ACTION);
        if (copy.target != null) Scada.text("#" + copy.target.number, 151, 63, Scada.TEXT);
        Scada.text(label("access"), 151, 87, Scada.GOOD);
        if (copy.lane != null) Scada.text(copy.lane.width + "×" + copy.lane.depth, 151, 99, Scada.TEXT);
        else Scada.text("—", 151, 99, Scada.MUTED);
        Scada.text(label("copySeam"), 151, 123, Scada.TEXT);
        GuiDraw.drawRect(151, 137, 34, 1, Scada.TEXT);
    }

    private static void plot(Part part, int color) {
        Bay bay = part.bay;
        Room r = part.roomData();
        Room lane = bay.entrance(part.slot)
            .lane(bay.q, bay.curb());
        if (lane != null) {
            GuiDraw.drawRect(LEFT + lane.x * UNIT, TOP + lane.z * UNIT, lane.w * UNIT, lane.d * UNIT, 0xff276054);
            boolean alongX = bay.entrance(part.slot)
                .alongX();
            GuiDraw.drawRect(
                LEFT + lane.x * UNIT + (alongX ? 0 : 5),
                TOP + lane.z * UNIT + (alongX ? 5 : 0),
                alongX ? lane.w * UNIT : 2,
                alongX ? 2 : lane.d * UNIT,
                Scada.GOOD);
        }
        int x = LEFT + r.x * UNIT, y = TOP + r.z * UNIT;
        GuiDraw.drawRect(x + 1, y + 1, r.w * UNIT - 1, r.d * UNIT - 1, color);
        GuiDraw.drawRect(
            x + 3,
            y + 3,
            r.w * UNIT - 5,
            r.d * UNIT - 5,
            color == Scada.ACTION ? 0xff156456 : color == Scada.INCOMING ? 0xff25465e : Scada.RULE);
        Scada.text("" + part.number, x + 5, y + 5, Scada.TEXT);
        if (r.pinned()) Scada.alignRight("*", x + r.w * UNIT - 3, y + 5, Scada.WARN);
    }
}
