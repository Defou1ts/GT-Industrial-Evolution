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
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class LookoutView {

    private final CampusDeckSync guide;
    private final BooleanSupplier saved, canLeave;
    private CampusWalk walk;
    private CampusLookout deck;
    private CampusLookout.Walk route;
    private GalleryRenderer renderer;
    private CampusFacade wall;
    private Pos conflict;
    private boolean bounds, south, undo, allowed, remove;
    private int index, heading;

    LookoutView(CampusDeckSync guide, BooleanSupplier saved, BooleanSupplier canLeave) {
        this.guide = guide;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String text(String key) {
        return I18n.format("gtie.deck." + key);
    }

    boolean open() {
        return walk != null;
    }

    void close() {
        walk = null;
        renderer = null;
        route = null;
        deck = null;
        wall = null;
    }

    boolean show(CampusWalk source, boolean reversible) {
        walk = source;
        undo = reversible;
        bounds = false;
        south = true;
        int code = source.layout.floors.lookout;
        return choose(code == 0 ? source.terrace : (code & 1) != 0);
    }

    boolean resume(CampusWalk source, CampusFacade expected) {
        show(source, false);
        bounds = true;
        return wall != null && wall.frame != null && wall.choice.same(expected.choice);
    }

    private boolean choose(boolean east) {
        guide.cancel();
        CampusLayout layout = walk.layout;
        CampusFloors levels = layout.floors;
        int code = walk.level * 2 + (east ? 1 : 0);
        if (!CampusLookout.valid(levels, code)) {
            deck = null;
            return true;
        }
        deck = new CampusLookout(levels, code);
        route = deck.new Walk(layout);
        index = 0;
        heading = east ? CampusWalk.WEST : CampusWalk.EAST;
        conflict = deck.conflict(layout.plan, layout.page);
        allowed = levels.lookout != code && route.blocked < 0 && layout.canEdit(levels.overlook(code));
        remove = levels.lookout == code && layout.canEdit(levels.overlook(0));
        wall = levels.lookout == code && saved.getAsBoolean()
            ? CampusFacade.select(layout.plan, layout.page, deck.choice())
            : null;
        renderScene();
        return true;
    }

    private void renderScene() {
        renderer = new GalleryRenderer(walk, deck, south);
    }

    private boolean go(int step) {
        if (step < 0 || step > route.end()) return false;
        if (south) {
            south = false;
            renderScene();
        }
        bounds = false;
        index = step;
        Part pad = route.path.get(index);
        heading = pad.x == deck.gate ? CampusWalk.NORTH : deck.east ? CampusWalk.WEST : CampusWalk.EAST;
        return true;
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier ready, BooleanSupplier back) {
        BooleanSupplier available = () -> open() && deck != null;
        BooleanSupplier idle = () -> !guide.waiting() && ready.getAsBoolean();
        BooleanSupplier install = () -> idle.getAsBoolean() && allowed;
        BooleanSupplier quote = () -> idle.getAsBoolean() && wall != null
            && wall.frame != null
            && saved.getAsBoolean()
            && (guide.result(wall) == null || guide.result(wall).issue != Issue.CLEAR);
        BooleanSupplier project = () -> idle.getAsBoolean() && wall != null
            && canLeave.getAsBoolean()
            && saved.getAsBoolean()
            && guide.canProject(wall);
        host.viewButton(panel, 87, 2, 49, () -> "3D", idle, back, this::open);
        host.viewButton(
            panel,
            206,
            15,
            96,
            () -> label(deck.east ? "east" : "west") + " >",
            idle,
            () -> choose(!deck.east),
            available);
        host.viewButton(panel, 206, 35, 96, () -> label("lookSouth"), () -> !south || bounds, () -> {
            bounds = false;
            south = true;
            renderScene();
            return true;
        }, available);
        host.viewButton(panel, 206, 55, 96, () -> label("toStart"), () -> route.end() >= 0, () -> go(0), available);
        host.viewButton(
            panel,
            206,
            75,
            96,
            () -> label(route.blocked < 0 ? "lookEdge" : "lookStop"),
            () -> route.end() >= 0,
            () -> go(route.end()),
            available);
        host.viewButton(panel, 206, 95, 96, () -> label(bounds ? "eyeView" : "doorBounds"), idle, () -> {
            bounds = !bounds;
            return true;
        }, available);
        host.viewButton(panel, 206, 115, 96, () -> text("quote"), quote, () -> {
            bounds = true;
            return guide.request(wall, false);
        }, available, quote);
        host.viewButton(
            panel,
            206,
            135,
            96,
            () -> text("guide"),
            project,
            () -> guide.request(wall, true),
            available,
            project);
        host.viewButton(
            panel,
            206,
            155,
            96,
            () -> label("lookFit"),
            install,
            () -> host.editLookout(deck.code, false),
            available,
            install);
        host.viewButton(panel, 206, 193, 96, () -> label("done"), idle, () -> {
            close();
            return true;
        }, this::open);
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> label(CampusPaneReview.fixtureMarked(wall) ? "paneForget" : "paneRemember"),
            () -> idle.getAsBoolean() && wall != null && saved.getAsBoolean(),
            () -> CampusPaneReview.markFixture(wall),
            available);
        host.viewButton(
            panel,
            105,
            174,
            97,
            () -> label(undo ? "undo" : "lookRemove"),
            () -> idle.getAsBoolean() && (undo || remove),
            () -> host.editLookout(0, undo),
            available);
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                d < 0 ? 6 : 55,
                193,
                47,
                () -> d < 0 ? "-1" : "+1",
                () -> route.end() >= 0 && (south ? d > 0 : d < 0 ? index > 0 : index < route.end()),
                () -> go(south ? 0 : index + d),
                available);
            host.viewButton(
                panel,
                d < 0 ? 105 : 154,
                193,
                47,
                () -> d < 0 ? "< 90°" : "90° >",
                () -> !south && !bounds && route.end() >= 0,
                () -> {
                    heading = Math.floorMod(heading + d, 4);
                    return true;
                },
                available);
        }
    }

    private static void line(String s, int y, int color) {
        GuiDraw.drawRect(1, y - 2, 194, 12, Scada.CANVAS);
        Scada.text(Scada.fit(s, 188), 4, y, color);
    }

    private void measure(Bill bill) {
        int x = walk.layout.plan.west + deck.area.x, z = walk.layout.plan.north + deck.area.z;
        boolean checked = bill != null && bill.issue == Issue.CLEAR;
        line(label("doorBounds") + "   " + (deck.area.width + 2) * (deck.area.depth + 2) * 3, 4, Scada.ACTION);
        line("X  " + (x - 1) + " … " + (x + deck.area.width), 18, Scada.TEXT);
        line("Y  " + walk.y + " … " + (walk.y + 2), 31, Scada.TEXT);
        line("Z  " + (z - 1) + " … " + (z + deck.area.depth), 44, Scada.TEXT);
        if (wall == null) return;
        line(text("done") + "   " + (checked ? bill.done : "?") + " / " + wall.points.size(), 59, Scada.ACTION);
        int y = 73;
        for (Cell cell : new Cell[] { Cell.QUARTZ, Cell.GLASS, Cell.GLOW }) {
            int total = 0, need = 0;
            for (Point p : wall.points) if (p.target == cell) total++;
            if (checked) for (Point p : bill.missing) if (p.target == cell) need++;
            Scada
                .text(Scada.fit(I18n.format("gtie.plan." + WorkshopBay.key(cell)), 111), 4, y, WorkshopBay.color(cell));
            Scada.alignRight(checked ? (total - need) + "/" + total + "   +" + need : "?/" + total, 191, y, Scada.TEXT);
            y += 13;
        }
    }

    void draw() {
        if (deck == null) {
            line(label("lookHeight"), 60, Scada.WARN);
            return;
        }
        Bill bill = guide.result(wall);
        if (bounds) measure(bill);
        else {
            if (south) renderer.render(72.5, 94.5, CampusWalk.NORTH);
            else renderer.render(route.path.get(index).x + 1, route.path.get(index).z + 1, heading);
            String view = south ? label("lookSouth") : label(GalleryView.DIRECTIONS[heading]);
            line(view + "   " + deck.platform.width + "×" + deck.platform.depth + "   Y " + walk.y, 4, Scada.ACTION);
        }
        boolean blocked = route.blocked >= 0;
        if (!bounds || wall == null) {
            String start = deck.east ? "F6" : "D6";
            line(
                start + "   "
                    + (south ? "–" : index)
                    + "/"
                    + (route.path.size() - 1)
                    + "   "
                    + label("lookUnseen")
                    + " "
                    + route.unseen,
                111,
                Scada.TEXT);
        }
        Pos pos = blocked ? route.problem : conflict;
        if (bill != null && bill.problem != null) pos = bill.problem;
        if (pos != null) line("!  " + pos.x + " / " + pos.y + " / " + pos.z, 125, Scada.WARN);
        else line(label("lookSketch"), 125, Scada.MUTED);
        boolean retained = walk.layout.floors.lookout == deck.code;
        String status = guide.waiting() ? I18n.format("gtie.campus.checking")
            : bill != null && bill.issue != Issue.CLEAR
                ? bill.issue == Issue.ANCHOR ? label("lookAnchor") : CampusDeckView.problem(bill.issue)
                : blocked ? label("lookBlocked") + " " + route.blocked
                    : conflict != null ? text("floor")
                        : !retained ? label(allowed ? "lookFit" : "guard")
                            : wall == null ? label("savePath")
                                : wall.frame == null ? text("margin")
                                    : bill == null ? text("unverified")
                                        : text(
                                            bill.missing.isEmpty() ? "complete"
                                                : canLeave.getAsBoolean() ? "manual" : "local");
        line(status, 140, pos != null || bill != null && bill.issue != Issue.CLEAR ? Scada.WARN : Scada.TEXT);
    }
}
