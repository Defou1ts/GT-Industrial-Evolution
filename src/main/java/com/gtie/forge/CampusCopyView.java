package com.gtie.forge;

import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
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

    static final int LEFT = 14, TOP = 17, UNIT = 6;
    final CampusDirectoryView directory = new CampusDirectoryView();
    private CampusCopy copy;
    private CampusExchange exchange;
    private GalleryRenderer section;
    private CampusInterior eye;
    private int heading;
    private boolean cut, atlas, denied;
    private int neighbor;
    private BooleanSupplier current;

    boolean open() {
        return copy != null || directory.open();
    }

    void show(CampusLayout layout, Part source) {
        exchange = null;
        copy = new CampusCopy(layout, source);
        heading = neighbor = 0;
        plan();
    }

    boolean close() {
        directory.close();
        exchange = null;
        copy = null;
        return plan();
    }

    private boolean plan() {
        section = null;
        eye = null;
        cut = atlas = denied = false;
        return true;
    }

    private boolean change(Runnable edit) {
        edit.run();
        if (exchange != null) exchange.check();
        section = null;
        if (copy.target == null || cut && !canCut()) plan();
        return true;
    }

    static int addressAt(double x, double y) {
        if (!(x >= 4 && x < 148 && y >= 5 && y < 149)) return -1;
        return ((int) y - 5) / 24 * 6 + ((int) x - 4) / 24;
    }

    boolean pick(double x, double y) {
        if (copy == null) return directory.pick(x, y);
        if (atlas) {
            int cell = addressAt(x, y);
            if (cell < 0) return false;
            if (!copy.choose(cell)) {
                denied = true;
                return true;
            }
            neighbor = 0;
            return plan();
        }
        if (copy.refit || cut
            || eye != null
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

    String title() {
        if (copy == null) return directory.title();
        if (exchange != null) return label(copy.refit ? "swapFinish" : "swapRooms");
        return label(copy.moving ? "moveSite" : "copySite");
    }

    private String targetLabel() {
        return label(exchange != null || copy.moving ? "moveTo" : "clone");
    }

    private String door() {
        if (copy.door == CopyDoor.DEFAULT)
            return label(copy.destination.template == CampusStyle.HYBRID ? "copyFree" : "copyAuto");
        boolean x = copy.door == CopyDoor.X;
        boolean positive = (copy.destination.q & (x ? 1 : 2)) == 0;
        return label("copyPin") + (positive ? " +" : " -") + (x ? "X" : "Z");
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action) {
        button(panel, x, y, width, title, enabled, action, () -> !atlas);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier show) {
        BooleanSupplier visible = () -> copy != null && show.getAsBoolean();
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? Scada.fit(title.get(), width - 6) : "",
                    () -> visible.getAsBoolean() && enabled.getAsBoolean(),
                    () -> y == 193 && x == 206,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    void attach(ModularPanel panel, BooleanSupplier ready, Predicate<Part> jump,
        Function<CampusFinishCopy, CampusCamera> applyFinish, BiPredicate<CampusCopy, CampusFloors> accept) {
        current = ready;
        directory.attach(panel, () -> copy == null, ready, jump, this::start, applyFinish);
        button(panel, 80, 2, 57, () -> label(atlas ? "copyPlan" : "copyArea"), () -> true, () -> {
            boolean show = !atlas;
            plan();
            if (show) copy.locate();
            atlas = show;
            return true;
        }, () -> exchange == null);
        button(
            panel,
            80,
            2,
            57,
            () -> label("swapPair") + " " + (exchange.partner.slot + 1) + "/" + exchange.base.destination.size() + ">",
            () -> exchange.base.destination.size() > 1,
            () -> start(exchange.next()),
            () -> exchange != null);
        for (boolean returning : new boolean[] { false, true }) {
            button(
                panel,
                returning ? 106 : 6,
                193,
                96,
                () -> direction(returning ? exchange.back : exchange.forward),
                () -> true,
                () -> showArrival(returning ? exchange.back : exchange.forward),
                () -> exchange != null);
        }
        for (int step : new int[] { -1, 1 }) {
            button(
                panel,
                step < 0 ? 206 : 282,
                120,
                20,
                () -> step < 0 ? "<" : ">",
                () -> copy.mapRank + step >= 0 && copy.mapRank + step < copy.layout.order.length,
                () -> {
                    denied = false;
                    return copy.browse(step);
                },
                () -> atlas);
        }
        button(panel, 206, 149, 96, this::switchTitle, () -> true, this::switchMode, () -> atlas);
        button(
            panel,
            206,
            120,
            96,
            this::switchTitle,
            () -> true,
            this::switchMode,
            () -> !atlas && !cut && eye == null && exchange == null && !away());
        BooleanSupplier remote = () -> !atlas && !cut && eye == null && exchange == null && away();
        button(
            panel,
            206,
            120,
            50,
            () -> label(copy.moving ? "clone" : "swapMove"),
            () -> true,
            this::switchMode,
            remote);
        button(
            panel,
            258,
            120,
            44,
            () -> label("swapOpen"),
            () -> true,
            () -> start(new CampusExchange(copy, 0, false)),
            remote);
        button(
            panel,
            206,
            120,
            96,
            () -> label(copy.refit ? "swapSize" : "swapDress"),
            () -> true,
            () -> start(new CampusExchange(exchange.base, exchange.partner.slot, !copy.refit)),
            () -> exchange != null && !cut && eye == null);
        button(panel, 6, 193, 196, () -> {
            if (eye != null) {
                CampusStyle active = copy.target.bay.interior(copy.slot);
                CampusStyle other = active == copy.destination.standard() ? copy.source.bay.interior(copy.source.slot)
                    : copy.destination.standard();
                return label("copyFit") + " " + active.symbol + " > " + other.symbol;
            }
            Part beside = copy.neighbor(neighbor);
            return label("cutNext") + " #"
                + beside.number
                + (beside.roomData()
                    .pinned() ? " *" : "")
                + "    "
                + (neighbor + 1)
                + "/"
                + copy.slot
                + " >";
        }, () -> eye != null || copy.slot > 1, () -> change(() -> {
            if (eye != null) copy.switchFittings();
            else neighbor = (neighbor + 1) % copy.slot;
        }), this::comparing);
        for (int delta : new int[] { -1, 1 }) {
            button(
                panel,
                delta < 0 ? 206 : 282,
                20,
                20,
                () -> delta < 0 ? "<" : ">",
                () -> copy.count() > 1,
                () -> change(() -> copy.step(delta)),
                () -> !atlas && !copy.refit);
        }
        button(panel, 206, 40, 96, this::door, () -> true, () -> change(copy::cycleDoor), () -> !atlas && !copy.refit);
        button(
            panel,
            206,
            60,
            96,
            () -> label("turn") + " " + 90 * copy.turns + "°",
            () -> true,
            () -> change(copy::turn),
            () -> !atlas && !copy.refit && !copy.canRaise());
        button(
            panel,
            206,
            60,
            49,
            () -> 90 * copy.turns + "° >",
            () -> true,
            () -> change(copy::turn),
            () -> !atlas && !copy.refit && copy.canRaise());
        button(
            panel,
            257,
            60,
            45,
            () -> label("roomHeight") + " " + copy.height() + " >",
            () -> true,
            () -> change(copy::toggleHeight),
            () -> !atlas && !copy.refit && copy.canRaise());
        BooleanSupplier tall = () -> copy.target != null && copy.target.height >= 3;
        button(panel, 206, 80, 96, () -> label(cut ? "copyPlan" : "cutPair"), this::canCut, () -> {
            if (cut) return plan();
            eye = null;
            cut = true;
            return true;
        }, () -> !atlas && (exchange == null || canCut()));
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
        }, () -> !atlas && (cut || eye != null));
        button(panel, 206, 174, 96, () -> label("cutCancel"), () -> true, this::cancel, () -> true);
        button(
            panel,
            206,
            193,
            96,
            () -> label(exchange != null ? "swapApply" : copy.moving ? "moveApply" : "copyApply"),
            () -> current.getAsBoolean() && proposal() != null,
            () -> {
                CampusFloors draft = proposal();
                if (draft != null && current.getAsBoolean()
                    && accept.test(exchange == null ? copy : exchange.forward, draft)) return close();
                if (exchange != null) {
                    exchange.error = "guard";
                    exchange.proposal = null;
                } else {
                    copy.error = "guard";
                    copy.proposal = null;
                }
                return true;
            });
    }

    private CampusFloors proposal() {
        return exchange == null ? copy.proposal : exchange.proposal;
    }

    private boolean canCut() {
        if (copy.target == null || copy.target.height < 3) return false;
        if (exchange == null) return true;
        Part other = exchange.other(copy).target;
        return other != null && other.height >= 3 && other.y == copy.target.y;
    }

    private boolean start(CampusExchange next) {
        exchange = next;
        heading = 0;
        plan();
        return showArrival(next.forward);
    }

    private boolean showArrival(CampusCopy arrival) {
        copy = arrival;
        section = null;
        if (copy.target == null || copy.target.height < 3) plan();
        else if (eye != null) eye = new CampusInterior();
        return true;
    }

    private String direction(CampusCopy leg) {
        Part to = leg == exchange.forward ? exchange.partner : exchange.base.source;
        return (leg == copy ? "> " : "") + (leg.error != null ? "! " : "")
            + CampusCopy.address(CampusCopy.cell(to.bay))
            + " #"
            + to.number
            + "  Y "
            + to.y;
    }

    private boolean cancel() {
        if (exchange == null) return atlas ? plan() : close();
        copy = directory.open() ? null : exchange.base;
        exchange = null;
        return plan();
    }

    private String switchTitle() {
        return label(copy.moving ? "useCopy" : "useMove");
    }

    private boolean switchMode() {
        denied = false;
        copy.toggleMove();
        if (copy.moving && !away() && copy.moveIssue() == null && !atlas) {
            copy.locate();
            atlas = true;
        }
        return true;
    }

    private boolean away() {
        return copy.destination.id != copy.source.bay.id;
    }

    private boolean comparing() {
        return exchange == null && !atlas
            && away()
            && current.getAsBoolean()
            && copy.error == null
            && (cut || eye != null && copy.canAdapt());
    }

    void draw() {
        if (copy == null) {
            directory.draw();
            return;
        }
        if (atlas) {
            parcels();
            return;
        }
        Part target = copy.target;
        if (cut) {
            if (section == null) section = new GalleryRenderer(
                new CampusSection(
                    exchange != null ? exchange.other(copy).target : away() ? copy.neighbor(neighbor) : copy.source,
                    target,
                    target,
                    CampusSection.Walls.OPEN));
            section.render(0, 0, heading);
        } else if (eye != null) eye.draw(target);
        else grid();
        String count = (target == null ? 0 : copy.index() + 1) + "/" + copy.count();
        if (!copy.refit) Scada.text(count, 248 - Scada.width(count) / 2, 5, Scada.TEXT);
        else {
            Scada.text(label("swapFixed"), 202, 6, Scada.MUTED);
            if (target != null) {
                Scada.text(label("copyFit"), 202, 26, Scada.TEXT);
                Scada.text(
                    copy.destination.interior(copy.slot).symbol + " > " + target.bay.interior(copy.slot).symbol,
                    202,
                    40,
                    Scada.ACTION);
            }
        }
        // The comparison button begins at local y=174, directly below the two rows of coordinates.
        boolean compare = comparing() || exchange != null;
        if (exchange != null) {
            String issue = current.getAsBoolean() ? exchange.error : "guard";
            if (issue != null) {
                Scada.text(Scada.fit(label(issue), 192), 2, 155, Scada.BLOCKED);
                Scada.text(
                    Scada.fit(
                        label(exchange.other(copy).error != null && copy.error == null ? "swapOther" : "swapTip"),
                        192),
                    2,
                    165,
                    Scada.MUTED);
                return;
            }
        }
        if (target != null) {
            int xRow = compare ? 155 : 158, zRow = compare ? 165 : 169;
            Scada.text(copy.bounds(true), 2, xRow, Scada.TEXT);
            Scada.text(copy.bounds(false), 2, zRow, Scada.TEXT);
            Scada.alignRight(copy.sectors() + "   Y " + target.y, 194, xRow, Scada.ACTION);
            Scada.alignRight(target.width + "×" + target.depth + "×" + target.height, 194, zRow, Scada.MUTED);
            Scada.text(label("solid"), 202, 123, Scada.MUTED);
            Scada.alignRight("" + copy.solid, 293, 123, copy.solid == 0 ? Scada.TEXT : Scada.WARN);
            Scada.text(label("missing"), 202, 136, Scada.MUTED);
            Scada.alignRight("" + copy.missing, 293, 136, copy.missing == 0 ? Scada.TEXT : Scada.WARN);
        }
        if (compare) return;
        String error = current.getAsBoolean() ? copy.error : "guard";
        String hint = error != null ? error
            : target.height < 3 ? "copyLow" : cut || eye != null ? "copyDraft" : "copyPick";
        Scada.text(Scada.fit(label(hint), 192), 2, 181, error != null ? Scada.BLOCKED : Scada.INCOMING);
    }

    private void parcels() {
        int level = copy.mapLevel();
        CampusFloors.Floor floor = copy.layout.floors.get(level);
        int from = level == copy.source.level ? CampusCopy.cell(copy.source.bay) : -1;
        int to = level == copy.destination.level ? CampusCopy.cell(copy.destination) : -1;
        drawMap(copy::parcel, from, to);
        Scada.text("Y " + floor.y, 152, 6, Scada.TEXT);
        Scada.text(label("copyFrom"), 152, 32, Scada.INCOMING);
        Scada.text(CampusCopy.address(CampusCopy.cell(copy.source.bay)), 152, 44, Scada.TEXT);
        Scada.text("Y " + copy.source.y, 152, 55, Scada.MUTED);
        Scada.text(targetLabel(), 152, 77, Scada.ACTION);
        Scada.text(CampusCopy.address(CampusCopy.cell(copy.destination)), 152, 89, Scada.TEXT);
        Scada.text("Y " + copy.layout.floors.get(copy.destination.level).y, 152, 100, Scada.MUTED);
        Scada.text(label("copyArea"), 202, 6, Scada.TEXT);
        Scada.text(label("copyRooms"), 202, 30, Scada.INCOMING);
        Scada.text(label("cutPinned"), 202, 45, Scada.WARN);
        Scada.text(label("copyClosed"), 202, 60, Scada.BLOCKED);
        Scada.text("4 / 4", 202, 78, Scada.TEXT);
        Scada.text(label("copyFull"), 202, 90, Scada.MUTED);
        String rank = (copy.mapRank + 1) + "/" + copy.layout.order.length;
        Scada.text(rank, 248 - Scada.width(rank) / 2, 105, Scada.TEXT);
        Scada.text(Scada.fit(floor.name, 192), 2, 155, Scada.ACTION);
        Scada.text(label("copyCenter"), 2, 167, Scada.MUTED);
        String issue = denied ? "guard" : copy.moving ? copy.moveIssue() : null;
        String hint = issue != null ? issue : copy.moving ? "movePick" : "copyChoose";
        Scada.text(label(hint), 2, 180, issue != null ? Scada.BLOCKED : Scada.INCOMING);
    }

    static void drawMap(IntFunction<Bay> parcels, int from, int to) {
        drawMap(parcels, from, to, null);
    }

    static void drawMap(IntFunction<Bay> parcels, int from, int to, IntUnaryOperator differences) {
        for (int i = 0; i < 36; i++) {
            int x = 4 + i % 6 * 24, y = 5 + i / 6 * 24;
            Bay bay = parcels.apply(i);
            int changed = differences == null ? 0 : differences.applyAsInt(i);
            int color = i == to ? Scada.ACTION : i == from ? Scada.INCOMING : bay == null ? Scada.RULE : Scada.MUTED;
            GuiDraw.drawRect(x, y, 23, 23, color);
            GuiDraw.drawRect(x + 1, y + 1, 21, 21, bay == null ? Scada.CANVAS : Scada.SURFACE);
            String name = CampusCopy.address(i);
            Scada.text(name, x + (23 - Scada.width(name)) / 2, y + 3, bay == null ? Scada.MUTED : Scada.TEXT);
            if (bay == null) Scada.text("×", x + 9, y + 13, Scada.BLOCKED);
            else for (int j = 0; j < CampusRooms.CAPACITY; j++) {
                Room room = bay.room(j);
                if ((changed & 1 << j) != 0) {
                    GuiDraw.drawRect(x + 4 + j * 4, y + 16, 3, 1, Scada.ACTION);
                    GuiDraw.drawRect(x + 5 + j * 4, y + 15, 1, 3, Scada.ACTION);
                    continue;
                }
                GuiDraw.drawRect(
                    x + 4 + j * 4,
                    y + 15,
                    3,
                    4,
                    room == null ? Scada.RULE
                        : room.pinned() ? Scada.WARN : differences != null ? Scada.RULE : Scada.INCOMING);
            }
        }
    }

    static void drawGrid() {
        GuiDraw.drawRect(LEFT, TOP, 120, 120, Scada.SURFACE);
        for (int i = 0; i <= 20; i++) {
            GuiDraw.drawRect(LEFT + UNIT * i, TOP, 1, 120, Scada.RULE);
            GuiDraw.drawRect(LEFT, TOP + UNIT * i, 120, 1, Scada.RULE);
        }
    }

    private void grid() {
        Bay bay = copy.destination;
        drawGrid();
        for (int i = 0; i < bay.size(); i++) {
            if (exchange != null && i == copy.slot && copy.target != null) continue;
            Part room = bay.part(copy.layout.floors, i, false);
            plot(
                room,
                (exchange != null && i == copy.slot || !away() && i == copy.source.slot) ? Scada.INCOMING
                    : Scada.MUTED);
        }
        if (copy.target != null) plot(copy.target, Scada.ACTION);
        seams(bay);
        for (int i = 0; !copy.refit && i < copy.count(); i++) {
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
        Scada.text(label("copyFrom"), 151, 15, Scada.INCOMING);
        Scada.text(
            CampusCopy.address(CampusCopy.cell(copy.source.bay)) + " #" + copy.source.number,
            151,
            27,
            Scada.TEXT);
        Scada.text(targetLabel(), 151, 51, Scada.ACTION);
        Scada.text(
            CampusCopy.address(CampusCopy.cell(bay)) + (copy.target == null ? "" : " #" + copy.target.number),
            151,
            63,
            Scada.TEXT);
        Scada.text("Y " + copy.source.y, 151, 38, Scada.MUTED);
        Scada.text(label("access"), 151, 87, Scada.GOOD);
        if (copy.lane != null) Scada.text(copy.lane.width + "×" + copy.lane.depth, 151, 99, Scada.TEXT);
        else Scada.text("—", 151, 99, Scada.MUTED);
        Scada.text(label("copySeam"), 151, 123, Scada.TEXT);
        GuiDraw.drawRect(151, 137, 34, 1, Scada.TEXT);
    }

    static void seams(Bay bay) {
        for (int i = 1; i < 20; i++) {
            if ((bay.left + i) % 16 == 0) GuiDraw.drawRect(LEFT + i * UNIT, TOP, 1, 120, Scada.TEXT);
            if ((bay.north + i) % 16 == 0) GuiDraw.drawRect(LEFT, TOP + i * UNIT, 120, 1, Scada.TEXT);
        }
        Scada.text("Z-", 66, 3, Scada.MUTED);
        Scada.text("Z+", 66, 142, Scada.MUTED);
        Scada.text("X-", 1, 71, Scada.MUTED);
        Scada.text("X+", 136, 71, Scada.MUTED);
    }

    static void plot(Part part, int color) {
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
