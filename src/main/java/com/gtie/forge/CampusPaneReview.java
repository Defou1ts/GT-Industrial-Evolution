package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Stay on the selected wall, even when this local page is too small to check it. */
@SideOnly(Side.CLIENT)
final class CampusPaneReview {

    private static WeakReference<EntityPlayer> owner;
    private static CampusPaneBookmark bookmark;
    private final CampusDeckSync sync;
    private final Survey page;
    private final BooleanSupplier saved, canLeave;
    private CampusPanels sheet;
    private CampusFacade wall;
    private CampusPaneScope scope;
    private CampusThresholdView eye;
    private boolean bounds;
    private Bill full, shown;
    private int column, y, gap;

    CampusPaneReview(CampusDeckSync sync, Survey page, BooleanSupplier saved, BooleanSupplier canLeave) {
        this.sync = sync;
        this.page = page;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    static CampusPaneBookmark take(Survey page) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        CampusPaneBookmark target = bookmark;
        bookmark = null;
        boolean match = player != null && owner != null && owner.get() == player;
        owner = null;
        return match && target != null && target.active(player.ticksExisted) && target.fits(page) ? target : null;
    }

    static boolean fixtureMarked(CampusFacade wall) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        return player != null && owner != null
            && owner.get() == player
            && bookmark != null
            && bookmark.active(player.ticksExisted)
            && bookmark.matches(wall, -1);
    }

    static boolean markFixture(CampusFacade wall) {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player == null || wall == null || wall.bed == null && wall.crane == null && wall.lookout == null)
            return false;
        if (fixtureMarked(wall)) {
            bookmark = null;
            owner = null;
        } else {
            owner = new WeakReference<>(player);
            bookmark = new CampusPaneBookmark(wall, player.ticksExisted);
        }
        return true;
    }

    private boolean marked() {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        return scope != null && bookmark != null
            && player != null
            && owner.get() == player
            && bookmark.active(player.ticksExisted)
            && bookmark.deskSide == (desk == null ? -1 : desk.side())
            && bookmark.rack == (desk != null && desk.wall.desk.rack)
            && bookmark.bothDesks == (desk != null && desk.wall.desk.both)
            && (desk == null || bookmark.deskLane == bench.lane)
            && bookmark.doorway == (eye == null ? -1 : eye.door.state())
            && (walk() == null ? bookmark.step == null
                : walk().here().floor.equals(bookmark.step) && bookmark.bearing == walk().bearing)
            && bookmark.matches(wall, scope.section());
    }

    private boolean remember() {
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return false;
        if (marked()) {
            bookmark = null;
            owner = null;
        } else {
            owner = new WeakReference<>(player);
            bookmark = new CampusPaneBookmark(
                scope,
                player.ticksExisted,
                eye == null ? -1 : eye.door.state(),
                walk(),
                desk == null ? -1 : desk.side(),
                desk == null ? 0 : bench.lane,
                desk != null && desk.wall.desk.both,
                desk != null && desk.wall.desk.rack);
            if (desk != null) desk.bounds = true;
            if (walk() == null) bounds = true;
        }
        return true;
    }

    boolean saved() {
        return saved.getAsBoolean();
    }

    boolean open() {
        return wall != null || eye != null;
    }

    boolean close() {
        if (open()) sync.cancel();
        desk = null;
        backToStreet = null;
        bench = null;
        comparison = null;
        benchEdits = 0;
        unpinned = null;
        eye = null;
        sheet = null;
        wall = null;
        scope = null;
        full = shown = null;
        return true;
    }

    boolean show(CampusPanels source) {
        return show(source, source.phase());
    }

    boolean show(CampusPanels source, int phase) {
        if (!saved() || sync.waiting()) return false;
        CampusFacade band = source.course(page, phase);
        if (band == null) return false;
        sheet = source;
        band(band, sheet.selected);
        column = sheet.column;
        y = sheet.room.y + sheet.rise;
        return true;
    }

    boolean enter(CampusPanels source, int state) {
        if (!CampusThreshold.available(source.room) || source.mask != 0 || sync.waiting()) return false;
        CampusThreshold door = new CampusThreshold(source);
        if (state >= 0 && !door.restore(state)) return false;
        if (wall == null && saved() && !show(source, 0)) return false;
        if (wall != null && (wall.choice.phase != 0 || source != sheet)) return false;
        sheet = source;
        eye = new CampusThresholdView(door);
        bounds = false;
        return focus(door.site);
    }

    private boolean focus(int site) {
        CampusThreshold door = eye.door;
        door.site = site;
        if (wall != null) {
            select(sheet.panel(door.column(site)));
            column = door.column(site);
            y = wall.y;
        }
        return true;
    }

    private boolean detail(int j, int rise) {
        int section = sheet.panel(j);
        int phase = (rise - 1) / CampusFacade.BAND;
        if (wall == null) {
            sheet.select(section);
            sheet.column = j;
            sheet.rise = rise;
            return close();
        }
        if (wall.choice.phase != phase) {
            CampusFacade next = sheet.course(page, phase);
            if (next == null || !saved()) return false;
            band(next, section);
        } else select(section);
        column = j;
        y = sheet.room.y + rise;
        eye = null;
        return true;
    }

    private boolean pickDoor(double u, double v) {
        if (sync.waiting() || v < 13 || v >= 115) return false;
        int hit = eye.scene.pick(u, v);
        if (hit < 0) return false;
        int j = hit % sheet.room.depth, rise = 1 + hit / sheet.room.depth;
        if (rise <= 2 && j >= eye.door.first && j <= eye.door.first + 1) return focus(2 + j - eye.door.first);
        return detail(j, rise);
    }

    private boolean inspectDoor() {
        Bill bill = result();
        if (bill != null && bill.problem != null) {
            int site = eye.door.index(bill.problem);
            if (site >= 0) return focus(site);
            eye = null;
            return locate();
        }
        return detail(eye.door.column(eye.door.site), 1);
    }

    private boolean canCheck() {
        return wall != null && saved();
    }

    private boolean atDoor() {
        return eye != null && !bounds;
    }

    private void band(CampusFacade next, int section) {
        eye = null;
        sync.cancel();
        wall = next;
        bounds = wall.frame == null;
        select(section);
    }

    private boolean select(int section) {
        scope = new CampusPaneScope(wall, section);
        column = gap = -1;
        full = shown = null;
        return true;
    }

    // A section switch can reuse the same confirmed band. Changing bands invalidates the quote.
    private Bill result() {
        Bill answer = canCheck() ? sync.result(wall) : null;
        if (full != answer) {
            full = answer;
            shown = scope.visible(full);
            gap = -1;
        }
        return shown;
    }

    private boolean pending() {
        Bill b = result();
        return b != null && b.issue == Issue.CLEAR && !b.missing.isEmpty();
    }

    private boolean locate() {
        Bill b = result();
        if (b == null) return false;
        Pos pos = b.problem;
        if (pos == null) {
            if (!pending()) return false;
            gap = (gap + 1) % b.missing.size();
            pos = b.missing.get(gap).pos;
        }
        int i = scope.index(pos);
        if (i >= 0 && i != scope.section()) select(i);
        bounds = false;
        column = pos.z - wall.z;
        y = pos.y;
        return true;
    }

    boolean pick(double u, double v) {
        if (desk != null) return !sync.waiting()
            && (desk.rackHit(u, v) ? openDesk(false, true) : desk.pick(u, v, sync.result(desk.wall)));
        if (fitting()) {
            if (!bench.map) return false;
            comparison.scene.walk = bench.path();
            comparison.scene.walk.map = true;
            if (!comparison.pickStep(u, v)) return false;
            return bench.move(bench.path().index);
        }
        if (walk() != null) {
            if (walk().map) return eye.pickStep(u, v);
            if (walk().bounds || !canFit.getAsBoolean() || !CampusBench.fits(sheet.room)) return false;
            int side = eye.scene.pickWall(u, v);
            return side >= 0 && fit(side & 1, walk().lane, false, side >= 2);
        }
        if (atDoor()) return pickDoor(u, v);
        if (bounds || u < 6 || u >= 190 || v < 23 || v >= 96 || sync.waiting()) return false;
        int col = 0;
        while (col + 1 < wall.room.depth && sheet.left(col + 1) <= u) col++;
        int j = sheet.order(col, wall.room.depth);
        select(sheet.panel(j));
        if (v >= 36) {
            column = j;
            y = wall.y + wall.height - 1 - (int) ((v - 36) * wall.height / 60);
        }
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> name, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action) {
        control(panel, x, y, width, name, enabled, primary, action, () -> open() && !atDoor());
    }

    private void control(ModularPanel panel, int x, int y, int width, Supplier<String> name, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action, BooleanSupplier visible) {
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? Scada.fit(name.get(), width - 6) : "",
                    () -> visible.getAsBoolean() && !sync.waiting() && enabled.getAsBoolean(),
                    primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    boolean resumeDoor(CampusPanels source, CampusPaneBookmark target) {
        if (!enter(source, target.doorway)) return false;
        if (target.step != null) {
            startWalk();
            walk().restore(target.step, target.bearing);
            if (target.deskSide >= 0)
                return fit(target.deskSide, target.deskLane, false, target.rack) && openDesk(target.bothDesks);
        }
        return true;
    }

    private CampusWorkshopWalk walk() {
        return eye == null ? null : eye.scene.walk;
    }

    private boolean startWalk() {
        result();
        int lane = eye.door.site % 2;
        eye.scene.walk = new CampusWorkshopWalk(eye.door, lane, full);
        eye.alternative = new CampusWorkshopWalk(eye.door, 1 - lane, full);
        return true;
    }

    private boolean switchLane() {
        CampusWorkshopWalk old = walk();
        focus(eye.door.site ^ 1);
        result();
        if (eye.alternative.bill != full) return startWalk();
        eye.scene.walk = eye.alternative;
        eye.alternative = old;
        walk().map = old.map;
        return true;
    }

    private BooleanSupplier canFit;
    private CampusBench bench;
    private CampusDeskView desk;
    private BooleanSupplier backToStreet;
    private CampusThresholdView comparison;
    private int benchEdits;
    private CampusPanels unpinned;

    boolean furnish(CampusPanels source, CampusPanels temporary) {
        if (sync.waiting() || open()) return false;
        sheet = temporary;
        unpinned = source;
        eye = new CampusThresholdView(new CampusThreshold(sheet));
        bounds = false;
        startWalk();
        return fit(0, walk().lane);
    }

    boolean fitting() {
        return bench != null;
    }

    CampusFloors fittingChange(CampusLayout layout) {
        return bench.apply(layout);
    }

    // The existing model owns the undo stack. Re-enter only the replaced room, never carry a quote forward.
    void rebound(CampusPanels source, boolean undo) {
        boolean shelving = bench.shelving;
        int count = benchEdits;
        int state = eye.door.state(), side = bench.side, lane = bench.lane;
        Pos position = walk().here().floor;
        int bearing = walk().bearing;
        close();
        if (!enter(source, state)) return;
        startWalk();
        walk().restore(position, bearing);
        benchEdits = undo ? count - 1 : Math.min(32, count + 1);
        fit(side, lane, false, shelving);
        bench.preview = false;
    }

    private boolean fit(int side, int lane) {
        return fit(side, lane, false, false);
    }

    private boolean fit(int side, int lane, boolean both, boolean shelving) {
        bench = new CampusBench(eye.door, lane, side, full, unpinned == null ? sheet : unpinned, both, shelving);
        comparison = new CampusThresholdView(eye.door, bench.mask, bench.rack);
        return true;
    }

    private void benchButton(ModularPanel panel, int x, int y, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action) {
        control(panel, x, y, 96, title, enabled, () -> false, action, () -> fitting() && desk == null);
    }

    private boolean canPair() {
        return sheet.room.roomData().benches == 0 && (bench.newDoor || !sheet.room.roomData()
            .pinned());
    }

    private String nextFitting() {
        if (bench.shelving) return bench.both ? "rackOnly" : "benchTable";
        if (bench.both) return CampusRack.fits(sheet.room) ? "rackAdd" : "deskSingle";
        return canPair() ? "deskBoth" : "rack";
    }

    private boolean cycleFitting() {
        boolean both = !bench.shelving && canPair() && (!bench.both || CampusRack.fits(sheet.room));
        boolean rack = CampusRack.fits(sheet.room) && (bench.both || !bench.shelving && !both);
        return fit(bench.side, bench.lane, both, rack);
    }

    private void benchControls(ModularPanel panel, BooleanSupplier ready, BooleanSupplier apply, BooleanSupplier undo) {
        walkButton(
            panel,
            206,
            153,
            () -> label(CampusBench.fits(sheet.room) ? "benchOpen" : "benchSmall"),
            () -> ready.getAsBoolean() && CampusBench.fits(sheet.room),
            () -> fit(walk().bearing == 4 ? 1 : 0, walk().lane));
        benchButton(
            panel,
            206,
            20,
            () -> label(bench.side == 0 ? "benchSouth" : "benchNorth"),
            () -> true,
            () -> fit(1 - bench.side, bench.lane, bench.both, bench.shelving));
        control(
            panel,
            206,
            153,
            96,
            () -> label(nextFitting()),
            ready,
            () -> false,
            this::cycleFitting,
            () -> fitting() && desk == null && (canPair() || CampusRack.fits(sheet.room)));
        benchButton(panel, 206, 39, () -> label(bench.preview ? "trimBefore" : "trimAfter"), () -> true, () -> {
            bench.preview = !bench.preview;
            return true;
        });
        benchButton(panel, 206, 58, () -> label(bench.map ? "walkEye" : "walkMap"), () -> true, () -> {
            bench.map = !bench.map;
            return true;
        });
        benchButton(panel, 206, 77, () -> label("walkLane") + " " + (2 - bench.lane), () -> true, () -> {
            bench.lane ^= 1;
            return true;
        });
        benchButton(panel, 206, 96, () -> label("walkStreet"), () -> bench.path().index > 0, () -> bench.move(0));
        benchButton(
            panel,
            206,
            115,
            () -> label(
                bench.path()
                    .reached() ? "benchHere" : "paneLocate"),
            () -> bench.path()
                .here()
                != bench.path()
                    .last(),
            () -> bench.move(bench.path().path.size() - 1));
        benchButton(panel, 206, 134, () -> label(eye.door.dusk ? "streetDay" : "streetDusk"), () -> !bench.map, () -> {
            eye.door.dusk = !eye.door.dusk;
            return true;
        });
        benchButton(
            panel,
            6,
            174,
            () -> "< " + label("step"),
            () -> bench.path().index > 0,
            () -> bench.move(bench.path().index - 1));
        benchButton(
            panel,
            104,
            174,
            () -> label("step") + " >",
            () -> bench.path()
                .here()
                != bench.path()
                    .last(),
            () -> bench.move(bench.path().index + 1));
        benchButton(panel, 206, 174, () -> label("cutCancel"), () -> true, () -> {
            if (unpinned != null) return close();
            bench = null;
            comparison = null;
            return true;
        });
        deskControls(panel);
        benchButton(
            panel,
            6,
            193,
            () -> label(canOpenDesk() ? (bench.shelving ? "rackOpen" : "deskOpen") : "cutUndo"),
            () -> canOpenDesk() || ready.getAsBoolean() && benchEdits > 0,
            () -> canOpenDesk() ? openDesk(false) : undo.getAsBoolean());
        control(
            panel,
            104,
            193,
            96,
            () -> label(bench.newDoor ? "benchPin" : "apply"),
            () -> ready.getAsBoolean() && bench.preview && bench.proposal != null,
            () -> true,
            apply,
            () -> fitting() && desk == null);
        benchButton(
            panel,
            206,
            193,
            () -> label("benchTurn"),
            () -> !bench.map,
            () -> bench.path()
                .turn(4));
    }

    // Use the same saved wall and movement context as the longer threshold walk.
    boolean desks(CampusPanels source, BooleanSupplier back) {
        int mask = source.room.roomData().benches;
        int rack = source.room.roomData().rack;
        if (mask == 0 && rack == 0 || !saved() || !enter(source, -1)) return false;
        startWalk();
        fit(mask == 0 ? rack - 1 : mask == 2 ? 1 : 0, walk().lane, false, mask == 0);
        if (!openDesk(mask == 3)) return false;
        backToStreet = back;
        return true;
    }

    private boolean canOpenDesk() {
        return benchEdits == 0 && unpinned == null
            && canCheck()
            && (bench.shelving ? CampusRack.available(sheet.room, bench.side)
                : CampusDesk.available(sheet.room, bench.side));
    }

    private boolean openDesk(boolean both) {
        return openDesk(both, bench.shelving);
    }

    private boolean openDesk(boolean both, boolean shelving) {
        if (!canOpenDesk()) return false;
        int side = shelving ? sheet.room.roomData().rack - 1
            : desk == null ? bench.side
                : desk.wall.desk.rack ? (sheet.room.roomData().benches == 2 ? 1 : 0) : desk.side();
        CampusFacade.Choice choice = new CampusFacade.Choice(
            sheet.room.bay.id,
            sheet.room.slot,
            both ? 0 : side,
            sheet.material,
            shelving ? CampusFacade.Section.RACK : both ? CampusFacade.Section.DESKS : CampusFacade.Section.DESK);
        CampusFacade selected = CampusFacade.select(sheet.layout.plan, page, choice);
        if (selected == null) return false;
        if (desk != null && sync.result(desk.wall) != null) sync.cancel();
        desk = new CampusDeskView(selected);
        if (both) desk.cursor = side * 2 * selected.desk.span;
        bench.preview = false;
        return true;
    }

    private boolean leaveDesk() {
        if (backToStreet != null) return backToStreet.getAsBoolean();
        if (sync.result(desk.wall) != null) sync.cancel();
        int side = desk.side();
        boolean shelving = desk.wall.desk.rack;
        desk = null;
        // A new construction quote replaces the entrance check, including any verified waypoints.
        result();
        if (walk().bill != full) {
            Pos position = walk().here().floor;
            int bearing = walk().bearing;
            startWalk();
            walk().restore(position, bearing);
        }
        fit(side, bench.lane, false, shelving);
        bench.preview = false;
        return true;
    }

    private void deskControls(ModularPanel panel) {
        BooleanSupplier visible = () -> desk != null;
        control(
            panel,
            6,
            153,
            96,
            () -> label(desk.wall.desk.both ? "deskSingle" : "deskBoth"),
            () -> saved(),
            () -> false,
            () -> openDesk(!desk.wall.desk.both, false),
            () -> desk != null && !desk.wall.desk.rack && sheet.room.roomData().benches == 3);
        control(
            panel,
            104,
            153,
            96,
            () -> label(
                desk.wall.desk.rack ? (sheet.room.roomData().benches == 3 ? "deskBoth" : "deskOpen") : "rackOpen"),
            this::saved,
            () -> false,
            () -> desk.wall.desk.rack ? openDesk(sheet.room.roomData().benches == 3, false) : openDesk(false, true),
            () -> desk != null && !desk.wall.desk.both
                && sheet.room.roomData().rack != 0
                && sheet.room.roomData().benches != 0);
        control(
            panel,
            104,
            153,
            96,
            () -> label(desk.list ? "benchTable" : "deskList"),
            () -> !desk.bounds,
            () -> false,
            () -> desk.toggleList(),
            () -> desk != null && desk.wall.desk.both);
        control(panel, 206, 153, 96, () -> desk.pathButton(), () -> {
            Bill bill = sync.result(desk.wall);
            return bill != null && bill.issue == Issue.CLEAR;
        }, () -> false, () -> desk.cycle(), visible);
        control(
            panel,
            6,
            174,
            96,
            () -> deck("quote"),
            () -> saved() && desk.wall.frame != null,
            () -> desk != null && sync.result(desk.wall) == null,
            () -> {
                desk.bounds = false;
                desk.wall.desk.first = 0;
                if (!desk.wall.desk.both) desk.cursor = 0;
                desk.lane = -1;
                return sync.request(desk.wall, false);
            },
            visible);
        control(
            panel,
            104,
            174,
            96,
            () -> label(
                !desk.bounds ? "doorBounds" : desk.list ? "deskList" : desk.wall.desk.rack ? "rack" : "benchTable"),
            () -> true,
            () -> false,
            () -> {
                desk.lane = -1;
                desk.bounds = !desk.bounds;
                return true;
            },
            visible);
        control(
            panel,
            206,
            174,
            96,
            () -> label(marked() ? "paneForget" : "paneRemember"),
            () -> saved() && canLeave.getAsBoolean(),
            () -> desk != null && desk.wall.frame == null && !marked(),
            this::remember,
            visible);
        control(
            panel,
            6,
            193,
            96,
            () -> label("nextGap"),
            () -> sync.canProject(desk.wall),
            () -> false,
            () -> desk.next(sync.result(desk.wall)),
            visible);
        control(
            panel,
            104,
            193,
            96,
            () -> deck("guide"),
            () -> saved() && canLeave.getAsBoolean() && sync.canProject(desk.wall),
            () -> desk != null && sync.canProject(desk.wall),
            () -> {
                Bill bill = sync.result(desk.wall);
                desk.wall.desk.first = desk.start(bill);
                return sync.request(desk.wall, true);
            },
            visible);
        control(panel, 206, 193, 96, () -> label("cutCancel"), () -> true, () -> false, this::leaveDesk, visible);
    }

    private boolean front() {
        return atDoor() && walk() == null;
    }

    private void walkButton(ModularPanel panel, int x, int y, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action) {
        control(
            panel,
            x,
            y,
            96,
            title,
            enabled,
            () -> false,
            action,
            () -> walk() != null && !fitting() && !walk().bounds);
    }

    private void walkControls(ModularPanel panel) {
        walkButton(panel, 206, 20, () -> label(walk().map ? "walkEye" : "walkMap"), () -> true, () -> {
            walk().map = !walk().map;
            return true;
        });
        walkButton(panel, 206, 39, () -> label("walkStreet"), () -> walk().index > 0, () -> walk().move(0));
        walkButton(
            panel,
            206,
            58,
            () -> label(walk().reached() ? "walkDesk" : "paneLocate"),
            () -> walk().here() != walk().last(),
            () -> walk().move(walk().path.size() - 1));
        walkButton(
            panel,
            206,
            77,
            () -> label("walkLimit"),
            () -> walk().boundary < walk().path.size() && walk().index != walk().boundary,
            () -> walk().move(walk().boundary));
        walkButton(panel, 206, 96, () -> eye.otherLane(), () -> true, this::switchLane);
        walkButton(panel, 206, 115, () -> label(eye.door.dusk ? "streetDay" : "streetDusk"), () -> !walk().map, () -> {
            eye.door.dusk = !eye.door.dusk;
            return true;
        });
        walkButton(panel, 206, 134, () -> label("pairSurvey"), () -> true, () -> walk().bounds = true);
        walkButton(
            panel,
            6,
            174,
            () -> "< " + label("step"),
            () -> walk().index > 0,
            () -> walk().move(walk().index - 1));
        control(
            panel,
            104,
            174,
            96,
            () -> label("step") + " >",
            () -> walk().here() != walk().last(),
            () -> walk() != null && walk().here() != walk().last(),
            () -> walk().move(walk().index + 1),
            () -> walk() != null && !fitting() && !walk().bounds);
        walkButton(panel, 206, 174, () -> label("threshold"), () -> true, () -> {
            eye.scene.walk = null;
            return true;
        });
        walkButton(panel, 6, 193, () -> "< " + label("turn"), () -> !walk().map, () -> walk().turn(-2));
        walkButton(panel, 104, 193, () -> label("turn") + " >", () -> !walk().map, () -> walk().turn(2));
        walkButton(panel, 206, 193, () -> label("walkFollow"), () -> !walk().map, () -> walk().move(walk().index));
        BooleanSupplier measuring = () -> walk() != null && walk().bounds;
        control(
            panel,
            206,
            174,
            96,
            () -> label(marked() ? "paneForget" : "paneRemember"),
            () -> canCheck() && canLeave.getAsBoolean(),
            () -> !marked(),
            this::remember,
            measuring);
        control(panel, 206, 193, 96, () -> label("cutCancel"), () -> true, () -> false, () -> {
            walk().bounds = false;
            return true;
        }, measuring);
    }

    private void doorwayControls(ModularPanel panel) {
        walkControls(panel);
        for (int i = 0; i < CampusThreshold.SITES; i++) {
            int n = i;
            control(
                panel,
                206 + (i % 2) * 49,
                33 + (i / 2) * 32,
                47,
                () -> eye.tile(n, result()),
                () -> true,
                () -> false,
                () -> focus(eye.door.order(n)),
                this::front);
        }
        control(
            panel,
            206,
            116,
            96,
            () -> label(eye.door.inside ? "doorIn" : "doorOut"),
            () -> true,
            () -> false,
            () -> {
                eye.door.inside = !eye.door.inside;
                return true;
            },
            this::front);
        control(
            panel,
            206,
            135,
            96,
            () -> label(eye.door.dusk ? "streetDay" : "streetDusk"),
            () -> true,
            () -> false,
            () -> {
                eye.door.dusk = !eye.door.dusk;
                return true;
            },
            this::front);
        control(
            panel,
            6,
            174,
            96,
            () -> deck("quote"),
            () -> canCheck() && wall.frame != null,
            () -> result() == null,
            () -> sync.request(wall, false),
            this::front);
        control(
            panel,
            104,
            174,
            96,
            () -> label(result() != null && full.problem != null ? "paneLocate" : "panes"),
            () -> true,
            () -> full != null && full.problem != null,
            this::inspectDoor,
            this::front);
        control(
            panel,
            206,
            174,
            96,
            () -> label(marked() ? "paneForget" : "paneRemember"),
            () -> canCheck() && canLeave.getAsBoolean(),
            () -> wall.frame == null && !marked(),
            this::remember,
            this::front);
        control(
            panel,
            6,
            193,
            96,
            () -> label("pairSurvey"),
            this::canCheck,
            () -> false,
            () -> bounds = true,
            this::front);
        for (int i = 0; i < 2; i++) {
            int side = i;
            control(
                panel,
                104 + 49 * i,
                193,
                47,
                () -> label("doorLamp") + " " + (side + 1),
                () -> eye.door.light(side) >= 0,
                () -> false,
                () -> detail(eye.door.light(side), sheet.room.height - 1),
                this::front);
        }
        control(panel, 206, 193, 47, () -> label("cutCancel"), () -> true, () -> false, this::close, this::front);
        control(panel, 255, 193, 47, () -> label("walkEnter"), () -> true, () -> false, this::startWalk, this::front);
    }

    void attach(ModularPanel panel, BooleanSupplier ready, BooleanSupplier apply, BooleanSupplier undo) {
        doorwayControls(panel);
        canFit = ready;
        benchControls(panel, ready, apply, undo);
        button(
            panel,
            206,
            174,
            96,
            () -> label(marked() ? "paneForget" : "paneRemember"),
            () -> saved() && canLeave.getAsBoolean(),
            () -> wall.frame == null && !marked(),
            this::remember);
        button(
            panel,
            206,
            20,
            96,
            () -> deck("phase") + " " + (wall.choice.phase + 1) + "/" + wall.phases + (wall.phases > 1 ? " >" : ""),
            () -> saved() && wall.phases > 1,
            () -> false,
            () -> {
                CampusFacade next = sheet.course(page, (wall.choice.phase + 1) % wall.phases);
                if (next == null) return false;
                band(next, scope.section());
                return true;
            });
        button(
            panel,
            206,
            39,
            96,
            () -> deck("quote"),
            () -> saved() && wall.frame != null,
            () -> result() == null,
            () -> {
                bounds = false;
                return sync.request(wall, false);
            });
        button(
            panel,
            206,
            58,
            96,
            () -> deck("guide"),
            () -> pending() && canLeave.getAsBoolean(),
            () -> true,
            () -> sync.request(wall, true, scope.section()));
        BooleanSupplier threshold = () -> wall != null && !atDoor()
            && !bounds
            && wall.choice.phase == 0
            && CampusThreshold.available(sheet.room);
        control(panel, 6, 174, 47, () -> label("doorBounds"), () -> true, () -> false, () -> bounds = true, threshold);
        control(
            panel,
            55,
            174,
            47,
            () -> label("threshold"),
            () -> true,
            () -> false,
            () -> enter(sheet, -1),
            threshold);
        control(
            panel,
            6,
            174,
            96,
            () -> bounds ? eye != null ? label("threshold") : I18n.format("gtie.facade.open") : label("pairSurvey"),
            () -> true,
            () -> false,
            () -> {
                bounds = !bounds;
                return true;
            },
            () -> wall != null && !atDoor() && !threshold.getAsBoolean());
        button(
            panel,
            104,
            174,
            96,
            () -> label(result() != null && shown.problem != null ? "paneLocate" : "nextGap"),
            () -> pending() || shown != null && shown.problem != null,
            () -> false,
            () -> {
                eye = null;
                return locate();
            });
        for (int col = 0; col < 4; col++) {
            int index = col;
            button(panel, 6 + 49 * col, 193, 47, () -> {
                int i = sheet.order(index, 4);
                return scope.section() == i ? "[" + (i + 1) + "]" : Integer.toString(i + 1);
            }, () -> true, () -> false, () -> {
                eye = null;
                return select(sheet.order(index, 4));
            });
        }
        button(panel, 206, 193, 96, () -> label("cutCancel"), () -> true, () -> false, this::close);
    }

    private static void line(String value, int y, int color) {
        Scada.text(Scada.fit(value, 188), 4, y, color);
    }

    private static String material(Cell cell) {
        return cell == Cell.AIR ? label("doorShift") : I18n.format("gtie.plan." + WorkshopBay.key(cell));
    }

    private void amount(Cell cell, int missing, int row, int color) {
        int total = scope.amount(cell);
        String value = (total - missing) + "/" + total;
        Scada.text(Scada.fit(material(cell), 89 - Scada.width(value)), 203, row, color);
        Scada.alignRight(value, 294, row, Scada.TEXT);
    }

    private boolean installed(int j, int k, Cell target) {
        Pos o = page.origin;
        return Survey.type(page.code(wall.x - o.x, k - o.y, wall.z + j - o.z)) == target;
    }

    private void elevation(boolean checked, Pos problem) {
        int depth = wall.room.depth;
        int row = 60 / wall.height;
        for (int col = 0; col < depth; col++) {
            int j = sheet.order(col, depth);
            int x = sheet.left(col), width = sheet.left(col + 1) - x;
            for (int r = 0; r < wall.height; r++) {
                int k = wall.y + wall.height - 1 - r, top = 36 + r * row;
                Cell target = wall.target(j, k);
                boolean blocked = problem != null && problem.z == wall.z + j && problem.y == k;
                boolean done = checked && target != Cell.AIR && installed(j, k, target);
                int tint = blocked ? Scada.BLOCKED
                    : done ? Scada.GOOD
                        : target == Cell.AIR ? Scada.RULE
                            : target == Cell.GLASS ? Scada.INCOMING : target == Cell.GLOW ? Scada.WARN : Scada.MUTED;
                GuiDraw.drawRect(x, top, width - 1, row - 1, column == j && y == k ? Scada.ACTION : Scada.CANVAS);
                GuiDraw.drawRect(x + 1, top + 1, width - 3, row - 3, tint);
                if (!done && !blocked) GuiDraw.drawRect(x + 2, top + 2, width - 5, row - 5, Scada.CANVAS);
            }
            if (j > 0 && (wall.z + j) % 16 == 0)
                GuiDraw.drawRect(wall.choice.bay == 30 ? x + width - 1 : x, 36, 1, 60, Scada.INCOMING);
        }
        for (int i = 0; i < 4; i++) {
            int a = sheet.order(sheet.first[i], depth), b = sheet.order(sheet.last[i], depth);
            int left = sheet.left(Math.min(a, b)), width = sheet.left(Math.max(a, b) + 1) - left;
            boolean active = scope.section() == i;
            GuiDraw.drawRect(left, 23, width - 1, 12, active ? Scada.ACTION : Scada.RULE);
            Scada.text("" + (i + 1), left + width / 2 - 3, 25, active ? Scada.CANVAS : Scada.TEXT);
        }
    }

    private String address(int j, int k) {
        return "Z " + (wall.z + j) + "   Y " + k + "   " + material(wall.target(j, k));
    }

    private void box() {
        line(deck("margin"), 28, Scada.WARN);
        line("X " + (wall.x - 1) + " … " + (wall.x + 1), 42, Scada.TEXT);
        line("Y " + (wall.y - 1) + " … " + (wall.y + wall.height - 1), 56, Scada.TEXT);
        line("Z " + (wall.z - 1) + " … " + (wall.z + wall.room.depth), 70, Scada.TEXT);
        int depth = wall.room.depth + 2, height = wall.height + 1;
        line("3 × " + height + " × " + depth + " = " + (3 * depth * height), 84, Scada.INCOMING);
    }

    void draw() {
        if (desk != null) {
            if (!saved()) close();
            else desk.draw(sync.result(desk.wall), sync.waiting(), marked());
            return;
        }
        if (atDoor()) {
            result();
            if (walk() != null && walk().bill != full) {
                eye.scene.walk = null;
                bench = null;
                comparison = null;
            }
            if (fitting()) {
                CampusWorkshopWalk original = eye.scene.walk;
                try {
                    (bench.preview ? comparison : eye).fittings(bench, benchEdits > 0);
                } finally {
                    eye.scene.walk = original;
                }
                return;
            }
            if (walk() != null) eye.tour(marked(), canCheck() && canLeave.getAsBoolean());
            else eye.draw(canCheck() ? wall : null, full, sync.waiting());
            return;
        }
        int i = scope.section();
        int first = wall.z + sheet.first[i], last = wall.z + sheet.last[i];
        String a = wall.sector(first), b = wall.sector(last);
        line("#" + wall.room.number + "   " + a + (a.equals(b) ? "" : " / " + b) + "   X " + wall.x, 1, Scada.TEXT);
        line("Z " + first + "…" + last + "   Y " + wall.y + "…" + (wall.y + wall.height - 1), 12, Scada.TEXT);
        Bill quote = result();
        boolean clear = quote != null && quote.issue == Issue.CLEAR;
        if (bounds) box();
        else elevation(clear, quote == null ? null : quote.problem);
        Scada.text(I18n.format("gtie.model.paneNumber", i + 1), 203, 61, Scada.TEXT);
        if (clear) {
            Scada.text(Scada.fit(label("paneRatio"), 92), 203, 74, Scada.MUTED);
            amount(Cell.GLASS, quote.glass, 87, Scada.INCOMING);
            amount(wall.choice.material.cell, quote.solids(), 100, Scada.TEXT);
            amount(Cell.GLOW, quote.lamps, 113, Scada.WARN);
            Scada.text("+" + quote.missing.size(), 203, 126, Scada.ACTION);
            Scada.text(Scada.fit(label("paneBand") + "  +" + full.missing.size(), 94), 203, 143, Scada.MUTED);
        }
        boolean picked = !bounds && column >= 0 && column < wall.room.depth && y >= wall.y && y < wall.y + wall.height;
        if (!saved()) line(label("savePath"), 106, Scada.WARN);
        else if (sync.waiting()) line(label("checkWait"), 106, Scada.WARN);
        else if (bounds && marked()) {
            line(label("paneRescan"), 106, Scada.ACTION);
            line(label("paneReturn"), 122, Scada.TEXT);
            line(deck("unverified"), 138, Scada.MUTED);
        } else if (wall.frame == null) {
            line(deck("unverified"), 106, Scada.WARN);
            line(bounds ? deck("retry") : label("pairSurvey"), 122, Scada.TEXT);
            if (picked) line(address(column, y), 138, Scada.TEXT);
        } else if (quote == null) {
            line(deck("unverified"), 106, Scada.WARN);
            line(picked ? address(column, y) : label("paneFull"), 122, Scada.TEXT);
            line(
                wall.choice.phase == 0 ? I18n.format("gtie.facade.passage") : I18n.format("gtie.facade.course"),
                138,
                Scada.MUTED);
        } else if (!clear) {
            line(CampusDeckView.problem(quote.issue), 104, Scada.BLOCKED);
            Pos p = quote.problem;
            if (p != null) line(p.x + " / " + p.y + " / " + p.z, 120, Scada.TEXT);
            line(deck("retry"), 138, Scada.WARN);
        } else {
            Pos next = quote.missing.isEmpty() ? null : quote.missing.get(0).pos;
            if (picked || next != null) {
                int j = picked ? column : next.z - wall.z, k = picked ? y : next.y;
                Cell cell = wall.target(j, k);
                line(address(j, k), 104, Scada.TEXT);
                boolean done = installed(j, k, cell);
                line(
                    cell == Cell.AIR ? label("paneFree") : done ? deck("done") : label("paneMissing"),
                    120,
                    done ? Scada.GOOD : Scada.INCOMING);
            }
            line(
                next == null ? deck("complete") : !canLeave.getAsBoolean() ? deck("local") : label("paneLive"),
                138,
                next == null ? Scada.GOOD : Scada.MUTED);
        }
    }
}
