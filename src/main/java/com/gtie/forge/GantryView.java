package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.GantryBranch.Slot;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class GantryView {

    private final CampusDeckSync guide;
    private final BooleanSupplier saved, canLeave;
    private CampusWalk walk;
    private CampusGantry crane;
    private GalleryRenderer renderer;
    private CampusFacade wall;
    private int at, setting, branch;
    private boolean sideView, compare;
    private GantryBranch[] runs;
    private Pos conflict;
    private boolean service, reverse, measure;
    private String error;
    CampusFloors proposal;

    GantryView(CampusDeckSync guide, BooleanSupplier saved, BooleanSupplier canLeave) {
        this.guide = guide;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    boolean open() {
        return walk != null;
    }

    boolean close() {
        if (open()) guide.cancel();
        walk = null;
        proposal = null;
        crane = null;
        renderer = null;
        wall = null;
        return true;
    }

    boolean show(CampusWalk source) {
        walk = source;
        at = 0;
        reverse = service = measure = sideView = compare = false;
        branch = walk.foundry.roomData().branch;
        return preview(Math.max(1, walk.foundry.roomData().gantry));
    }

    boolean resume(CampusWalk source, CampusFacade expected) {
        show(source);
        measure = true;
        return ready() && wall.choice.same(expected.choice);
    }

    private boolean preview(int value) {
        guide.cancel();
        conflict = null;
        setting = value;
        proposal = null;
        wall = null;
        error = null;
        crane = null;
        Part shop = walk.foundry;
        CampusLayout layout = walk.layout;
        if (shop.roomData().gantry != 0 && branch == shop.roomData().branch) {
            if (saved.getAsBoolean()) wall = CampusFacade.select(
                layout.plan,
                layout.page,
                new CampusFacade.Choice(
                    shop.bay.id,
                    0,
                    shop.roomData()
                        .cranePhase(),
                    CampusFacade.finish(shop.bay, 0),
                    CampusFacade.Section.GANTRY));
        } else if (shop.roomData().gantry == 0 && shop.roomData()
            .pinned()) error = "craneUnlock";
        else if (!CampusGantry.level(layout.floors, walk.level)) error = "craneHeight";
        else {
            Change fit = shop.roomData().gantry == 0 ? walk.entrance.crane(value) : shop.bay.branch(branch);
            if (fit.error == null && fit.bay.room(0).branch != branch) fit = fit.bay.branch(branch);
            if (fit.error != null) error = fit.error;
            else {
                shop = fit.bay.part(layout.floors, 0, false);
                CampusFloors draft = layout.floors.patch(shop.bay.id, shop.bay);
                CampusRooms.Bay old = layout.plan.floors.rooms.find(shop.bay.id);
                if (old != null && !old.preservesBenches(fit.bay)) error = "craneUnlock";
                else if (!layout.canEdit(draft)) error = "guard";
                else proposal = draft;
            }
        }
        if (shop.roomData().gantry != 0) {
            crane = new CampusGantry(shop);
            runs = new GantryBranch[] { new GantryBranch(crane, 1), new GantryBranch(crane, 2) };
            conflict = crane.conflict(layout.plan, layout.page);
        }
        renderer = new GalleryRenderer(walk, shop);
        return true;
    }

    boolean editingBranch() {
        return open() && proposal != null && walk.arrived() && walk.foundry.roomData().gantry != 0;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private boolean ready() {
        return wall != null && wall.frame != null && saved.getAsBoolean() && !guide.waiting();
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier available) {
        BooleanSupplier eye = () -> open() && crane != null && !measure;
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> label(compare ? "eyeView" : "branchCompare"),
            () -> !guide.waiting(),
            () -> {
                measure = false;
                compare = !compare;
                if (compare) at = Math.max(2, Math.min(crane.length - 2, at));
                return true;
            },
            () -> open() && crane != null);
        host.viewButton(panel, 105, 174, 97, () -> label("branch" + branch) + " >", () -> !guide.waiting(), () -> {
            branch = (branch + 1) % 3;
            measure = false;
            return preview(setting);
        }, () -> open() && crane != null);
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> label(!compare && sideView ? "branchFront" : "branchSide"),
            () -> true,
            () -> {
                sideView = compare || !sideView;
                compare = false;
                if (sideView && (at < 2 || at >= crane.length - 1)) at = crane.length / 2;
                return true;
            },
            eye);
        host.viewButton(
            panel,
            206,
            25,
            96,
            () -> label(setting == 1 ? "craneNear" : "craneFar") + " >",
            () -> walk.foundry.roomData().gantry == 0 && !walk.foundry.roomData()
                .pinned(),
            () -> preview(3 - setting),
            this::open);
        host.viewButton(panel, 206, 45, 96, () -> label(service ? "craneAisle" : "craneService"), () -> true, () -> {
            compare = false;
            service = !service;
            return true;
        }, eye);
        host.viewButton(panel, 206, 65, 96, () -> label("turnBack"), () -> true, () -> {
            compare = sideView = false;
            reverse = !reverse;
            return true;
        }, eye);
        host.viewButton(
            panel,
            206,
            85,
            96,
            () -> label(measure ? "eyeView" : "doorBounds"),
            () -> crane != null,
            () -> {
                compare = false;
                measure = !measure;
                return true;
            },
            this::open);
        BooleanSupplier apply = () -> open() && proposal != null && available.getAsBoolean();
        host.viewButton(
            panel,
            206,
            105,
            96,
            () -> label(walk.foundry.roomData().gantry == 0 ? "craneFit" : "branchFit"),
            apply,
            () -> host.editGallery(Action.PIN),
            () -> open() && (walk.foundry.roomData().gantry == 0 || branch != walk.foundry.roomData().branch),
            apply);
        BooleanSupplier quote = () -> ready()
            && (guide.result(wall) == null || guide.result(wall).issue != Issue.CLEAR);
        host.viewButton(panel, 206, 125, 96, () -> deck("quote"), quote, () -> {
            compare = false;
            measure = true;
            return guide.request(wall, false);
        }, this::open, quote);
        BooleanSupplier project = () -> ready() && canLeave.getAsBoolean() && guide.canProject(wall);
        host.viewButton(
            panel,
            206,
            145,
            96,
            () -> deck("guide"),
            project,
            () -> guide.request(wall, true),
            this::open,
            project);
        host.viewButton(panel, 206, 171, 96, () -> label("done"), () -> !guide.waiting(), this::close, this::open);
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> label(CampusPaneReview.fixtureMarked(wall) ? "paneForget" : "paneRemember"),
            () -> saved.getAsBoolean() && !guide.waiting(),
            () -> CampusPaneReview.markFixture(wall),
            () -> open() && measure && wall != null);
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                d < 0 ? 6 : 73,
                193,
                64,
                () -> d < 0 ? "-1" : "+1",
                () -> compare ? at + d >= 2 && at + d <= crane.length - 2 : at + d >= 0 && at + d < crane.length,
                () -> {
                    at += d;
                    return true;
                },
                eye);
        }
        host.viewButton(panel, 138, 193, 64, () -> label("craneBeam"), () -> at != crane.beam, () -> {
            at = crane.beam;
            return true;
        }, eye);
    }

    private static void line(String text, int y, int rgb) {
        GuiDraw.drawRect(1, y - 2, 194, 12, Scada.CANVAS);
        Scada.text(Scada.fit(text, 188), 4, y, rgb);
    }

    private void bounds(Bill bill) {
        int x = walk.layout.plan.west + crane.room.x, z = walk.layout.plan.north + crane.room.z;
        int y = walk.y;
        line(label("doorBounds") + "   " + (8 * (crane.length + 2) * 4), 4, Scada.ACTION);
        line("X  " + (x + crane.x(-1, -1)) + " … " + (x + crane.x(6, crane.length)), 20, Scada.TEXT);
        line("Y  " + y + " … " + (y + 3), 34, Scada.TEXT);
        line("Z  " + (z + crane.z(-1, -1)) + " … " + (z + crane.z(6, crane.length)), 48, Scada.TEXT);
        if (wall == null) return;
        boolean valid = bill != null && bill.issue == Issue.CLEAR;
        line(deck("done") + "   " + (valid ? bill.done : "?") + " / " + wall.points.size(), 65, Scada.ACTION);
        int row = 79;
        for (Cell cell : new Cell[] { crane.masonry, Cell.GLASS, Cell.GLOW }) {
            int total = 0, need = 0;
            for (Point p : wall.points) if (p.target == cell) total++;
            if (valid) for (Point p : bill.missing) if (p.target == cell) need++;
            Scada.text(
                Scada.fit(I18n.format("gtie.plan." + WorkshopBay.key(cell)), 116),
                4,
                row,
                WorkshopBay.color(cell));
            Scada.alignRight(valid ? (total - need) + "/" + total + "  +" + need : "?/" + total, 191, row, Scada.TEXT);
            row += 11;
        }
        int count = crane.branch.size;
        if (count > 0) {
            Scada.text(Scada.fit(I18n.format("gtie.cable.copper"), 116), 4, row, Scada.INCOMING);
            Scada.alignRight(
                valid ? (count - bill.copper) + "/" + count + "  +" + bill.copper : "?/" + count,
                191,
                row,
                Scada.TEXT);
        }
    }

    private void profiles(Bill bill) {
        boolean checked = bill != null && bill.issue == Issue.CLEAR;
        int x = walk.layout.plan.west + crane.room.x + crane.x(GantryBranch.WALL, at);
        int z = walk.layout.plan.north + crane.room.z + crane.z(GantryBranch.WALL, at);
        line(CampusPlan.label(walk.layout.plan.sector(x, z)) + "    X " + x + "    Z " + z, 4, Scada.ACTION);
        int pitch = Math.min(32, 150 / (crane.length - 3));
        for (GantryBranch run : runs) {
            boolean selected = run.height == branch;
            int top = 17 + 47 * (run.height - 1);
            line(
                (selected ? "> " : "") + label("branch" + run.height) + "   × " + run.size,
                top,
                selected ? Scada.ACTION : Scada.TEXT);
            for (int k = 2; k >= 1; k--) {
                int y = top + 12 + 15 * (2 - k);
                Scada.text("Y " + (walk.y + k), 4, y + 2, Scada.MUTED);
                for (int b = 2; b <= crane.length - 2; b++) {
                    int left = 42 + (b - 2) * pitch;
                    Slot slot = run.slot(walk.layout.plan, walk.layout.page, b, k);
                    GuiDraw.drawRect(left, y, pitch - 1, 14, at == b ? Scada.ACTION : Scada.RULE);
                    GuiDraw
                        .drawRect(left + 1, y + 1, pitch - 3, 12, slot == Slot.UNUSED ? Scada.CANVAS : Scada.SURFACE);
                    if (slot == Slot.UNUSED) continue;
                    boolean verified = selected && checked;
                    String mark = slot == Slot.BLOCKED ? "!"
                        : slot == Slot.UNSEEN ? "?" : !verified ? "·" : slot == Slot.COPPER ? "=" : "+";
                    int color = slot == Slot.BLOCKED ? Scada.BLOCKED
                        : slot == Slot.UNSEEN ? Scada.WARN : verified && slot == Slot.COPPER ? Scada.GOOD : Scada.TEXT;
                    Scada.text(mark, left + (pitch - Scada.width(mark)) / 2, y + 3, color);
                }
            }
        }
        line(label(checked ? "branchVerified" : "branchLegend"), 112, Scada.MUTED);
    }

    void draw() {
        Bill bill = guide.result(wall);
        if (compare && crane != null) profiles(bill);
        else if (measure && crane != null) bounds(bill);
        else if (crane == null) renderer.render(walk);
        else {
            double across = crane.offset + (service ? 4.5 : 3), ahead = at + .5;
            int heading = crane.west ? CampusWalk.EAST : CampusWalk.SOUTH;
            int facing = sideView ? (crane.west ? CampusWalk.SOUTH : CampusWalk.EAST)
                : (heading + (reverse ? 2 : 0)) % 4;
            renderer.render(
                crane.room.x + (crane.west ? ahead : across),
                crane.room.z + (crane.west ? across : ahead),
                facing);
            line(
                label(service ? "craneService" : "craneAisle") + "   "
                    + (at + 1)
                    + "/"
                    + crane.length
                    + "   "
                    + label(GalleryView.DIRECTIONS[facing]),
                4,
                Scada.ACTION);
        }
        if (crane != null && !measure && !compare && branch != 0) {
            line(I18n.format("gtie.model.branchPlan", crane.branch.size, crane.branch.clearance()), 112, Scada.ACTION);
        }
        Pos problem = bill != null && bill.problem != null ? bill.problem : conflict;
        if (problem != null) line("!  " + problem.x + " / " + problem.y + " / " + problem.z, 126, Scada.WARN);
        else line(label(branch == 0 ? "craneStatic" : "branchStatic"), 126, Scada.MUTED);
        String hint = error;
        if (hint == null) hint = proposal != null ? (editingBranch() ? "branchPin" : "cranePin")
            : !saved.getAsBoolean() ? "savePath" : null;
        String status = hint != null ? label(hint)
            : guide.waiting() ? I18n.format("gtie.campus.checking")
                : !ready() ? deck("margin")
                    : bill == null ? deck("unverified")
                        : bill.issue != Issue.CLEAR ? CampusDeckView.problem(bill.issue)
                            : deck(bill.missing.isEmpty() ? "complete" : canLeave.getAsBoolean() ? "manual" : "local");
        line(status, 141, error != null || bill != null && bill.issue != Issue.CLEAR ? Scada.WARN : Scada.TEXT);
    }
}
