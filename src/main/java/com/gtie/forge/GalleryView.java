package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.CampusWalk.Route;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class GalleryView {

    static final String[] DIRECTIONS = { "northView", "east", "south", "west" };
    final GantryView crane;
    final LookoutView lookout;
    CampusWalk walk;

    GalleryView(GantryView crane, LookoutView lookout) {
        this.lookout = lookout;
        this.crane = crane;
    }

    private GalleryRenderer renderer;
    private final JourneyView journey = new JourneyView();
    private CampusService ascent;
    private boolean plan, fromStair, side;
    private final ServiceView service = new ServiceView();
    private boolean editing;
    private int finishes;
    boolean undoPin;
    String error;

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean active() {
        return walk != null || service.open();
    }

    // The full-route shortcut and the return to the street share the model's bottom-right action.
    boolean usesActionSlot() {
        return lookout.open() || crane.open()
            || journey.open()
            || walk != null && ascent != null && !editing && !service.open();
    }

    boolean pick(double x, double y) {
        return journey.open() ? journey.pick(x, y) : service.pick(x, y);
    }

    void resume(CampusFeed run) {
        service.resume(run);
    }

    boolean showPairs(CampusSpan floor) {
        if (floor == null || !journey.showPairs(floor)) return false;
        service.close();
        CampusJourney.Path path = floor.journey.paths[floor.side];
        fromStair = plan = editing = undoPin = false;
        finishes = 0;
        ascent = path.rise;
        show(path.walk);
        return true;
    }

    boolean resumeFloor(CampusSpan floor, CampusJointPin pin) {
        CampusJourney.Path path = floor.journey.paths[floor.side];
        open(path.walk, false);
        ascent = path.rise;
        return journey.resumeFloor(floor, pin);
    }

    boolean resume(CampusJoint joint, CampusJointPin pin) {
        return resume(joint, pin, null);
    }

    boolean resume(CampusJoint joint, CampusJointPin pin, CampusPowerPin power) {
        CampusJourney.Path path = joint.span.journey.paths[joint.span.side];
        open(path.walk, false);
        ascent = path.rise;
        return journey.resume(joint, pin, power);
    }

    boolean fromStreet(CampusAvenue avenue) {
        if (avenue.current() == null) return false;
        service.show(avenue);
        return true;
    }

    String title() {
        if (lookout.open()) return label("lookDeck");
        return label(
            crane.open() ? "crane" : journey.open() ? journey.titleKey() : service.open() ? "service" : "walk");
    }

    void open(CampusLayout layout, int level, Entry stair) {
        open(new CampusWalk(layout, level, false, false, stair == null ? Entry.E6 : stair), stair != null);
    }

    void fromAscent(CampusService rise) {
        open(rise.route.gallery(), false);
        ascent = rise;
    }

    void open(CampusWalk next, boolean stairs) {
        ascent = null;
        journey.close();
        fromStair = stairs;
        plan = false;
        side = false;
        undoPin = false;
        editing = false;
        finishes = 0;
        show(next);
    }

    void show(CampusWalk next) {
        lookout.close();
        crane.close();
        if (ascent != null && ascent.layout != next.layout) ascent = null;
        walk = next;
        if (!walk.terrace) side = walk.sideDoor();
        error = null;
        renderer = new GalleryRenderer(walk);
    }

    boolean close() {
        lookout.close();
        crane.close();
        service.close();
        journey.close();
        ascent = null;
        walk = null;
        renderer = null;
        return true;
    }

    boolean canUndo() {
        return editing ? finishes > 0 : undoPin;
    }

    void changed(Action action, int history) {
        if (editing) finishes = Math.min(history, finishes + (action == null ? -1 : 1));
        else undoPin = action == Action.PIN;
    }

    private String option(Action action) {
        Room r = walk.foundry.roomData();
        switch (action) {
            case WALL:
                return label("wall" + r.wall());
            case LIGHT:
                return label("light" + r.light());
            case GLASS:
                return label(r.glass() ? "glazed" : "windows");
            default:
                return label(r.planted() ? "plants" : "plain");
        }
    }

    private void finishControls(CampusModelView host, ModularPanel panel, BooleanSupplier ready) {
        BooleanSupplier show = () -> walk != null && editing;
        int y = 34;
        for (Action action : new Action[] { Action.WALL, Action.LIGHT, Action.GLASS, Action.PLANTS }) {
            host.viewButton(
                panel,
                206,
                y,
                96,
                () -> option(action) + " >",
                ready,
                () -> host.editGallery(action),
                show);
            y += 20;
        }
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> label("undo"),
            () -> canUndo() && ready.getAsBoolean(),
            () -> host.editGallery(null),
            show);
        host.viewButton(panel, 206, 134, 96, () -> label("done"), () -> true, () -> {
            editing = false;
            return true;
        }, show);
    }

    private String destination() {
        if (walk.canPin()) return label("furnish");
        if (walk.nextStop() < walk.route.door) return label("toStop");
        if (walk.nextStop() == walk.route.door) return label("toDoor");
        return label(walk.route.obstruction < 0 ? "cascade" : "toStop");
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier ready) {
        BooleanSupplier visible = () -> walk != null && !editing
            && !service.open()
            && !journey.open()
            && !crane.open()
            && !lookout.open();
        lookout.attach(host, panel, ready, this::close);
        host.viewButton(
            panel,
            206,
            15,
            96,
            () -> label("lookDeck") + " >",
            ready,
            () -> lookout.show(walk, false),
            () -> visible.getAsBoolean() && (walk.terrace || walk.entrance == null || !walk.arrived()));
        crane.attach(host, panel, ready);
        host.viewButton(
            panel,
            206,
            15,
            96,
            () -> label("crane") + " >",
            ready,
            () -> crane.show(walk),
            () -> visible.getAsBoolean() && !walk.terrace && walk.entrance != null && walk.arrived());
        journey.attach(host, panel);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> label("journey") + " >",
            () -> true,
            () -> journey.show(ascent, walk),
            () -> visible.getAsBoolean() && ascent != null);
        service.attach(host, panel, this);
        for (Entry entry : Entry.values()) {
            host.viewButton(panel, 6 + entry.ordinal() * 32, 174, 30, entry::name, () -> walk.entry != entry, () -> {
                show(new CampusWalk(walk.layout, walk.level, walk.terrace, side, entry));
                return true;
            }, visible);
        }
        host.viewButton(panel, 103, 174, 99, () -> label("service") + " >", () -> true, () -> {
            service.show(walk);
            return true;
        }, visible);
        host.viewButton(
            panel,
            87,
            2,
            49,
            () -> fromStair ? label("stairs") : "3D",
            () -> true,
            this::close,
            () -> walk != null && !service.open() && !journey.open() && !crane.open() && !lookout.open());
        finishControls(host, panel, ready);
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label(walk.terrace ? "greenhouse" : "foundry") + " >",
            () -> true,
            () -> {
                show(new CampusWalk(walk.layout, walk.level, !walk.terrace, side, walk.entry, walk.bridge));
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> label(walk.route == walk.direct ? "shortWay" : "roundWay") + " "
                + (walk.route.path.size() - 1)
                + " >",
            () -> true,
            () -> {
                walk.select(walk.route == walk.direct ? walk.detour : walk.direct);
                error = null;
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> label(plan ? "eyeView" : "pathMap"),
            () -> walk.route.end() >= 0,
            () -> {
                plan = !plan;
                return true;
            },
            visible);
        host.viewButton(
            panel,
            206,
            94,
            96,
            this::destination,
            () -> walk.canPin() || walk.nextStop() >= 0 && walk.nextStop() != walk.index,
            () -> {
                if (walk.canPin()) {
                    editing = true;
                    plan = false;
                } else walk.go(walk.nextStop());
                return true;
            },
            visible);
        host.viewButton(panel, 206, 114, 96, () -> label("toStart"), () -> walk.index > 0, () -> {
            walk.go(0);
            return true;
        }, visible);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(undoPin ? "undo" : "pin"),
            ready,
            () -> host.editGallery(undoPin ? null : Action.PIN),
            () -> visible.getAsBoolean() && !walk.terrace && (undoPin || walk.canPin()));
        host.viewButton(
            panel,
            206,
            152,
            96,
            () -> label("exit") + " " + label(walk.sideDoor() ? "west" : "northView") + " >",
            () -> true,
            () -> {
                show(walk.switchDoor());
                return true;
            },
            () -> visible.getAsBoolean() && !walk.terrace && walk.alternative != null);
        for (int d : new int[] { -1, 1 }) {
            BooleanSupplier move = () -> d < 0 ? walk.index > 0 : walk.index < walk.route.end();
            host.viewButton(
                panel,
                d < 0 ? 6 : 36,
                193,
                28,
                () -> d < 0 ? "-1" : "+1",
                move,
                () -> walk.move(d, false),
                visible);
            host.viewButton(
                panel,
                d < 0 ? 66 : 135,
                193,
                67,
                () -> (d < 0 ? "< " : "") + label("turnPoint") + (d > 0 ? " >" : ""),
                move,
                () -> walk.move(d, true),
                visible);
            host.viewButton(
                panel,
                d < 0 ? 206 : 255,
                171,
                47,
                () -> d < 0 ? "< 90°" : "90° >",
                () -> !plan && walk.route.end() >= 0,
                () -> {
                    walk.heading = Math.floorMod(walk.heading + d, 4);
                    return true;
                },
                () -> walk != null && !service.open() && !journey.open() && !crane.open() && !lookout.open());
        }
    }

    private static void text(String value, int x, int y, int rgb) {
        GuiDraw.drawRect(x - 2, y - 2, Scada.width(value) + 4, 11, Scada.CANVAS);
        Scada.text(value, x, y, rgb);
    }

    private static int mx(int x) {
        return 5 + (x - 12) * 3 / 2;
    }

    private static int mz(int z) {
        return 17 + (z - 45) * 2;
    }

    private void map() {
        for (int x = 16; x < 144; x += 16) GuiDraw.drawRect(mx(x), 16, 1, 109, Scada.RULE);
        for (int z = 48; z < 100; z += 16) GuiDraw.drawRect(4, mz(z), 188, 1, Scada.RULE);
        for (Part p : walk.layout.parts) {
            if (p.level != walk.level || p.z < 48
                || p.z >= 96
                || p.x < 14
                || p.kind == CampusLayout.Kind.WAY
                || p.kind == CampusLayout.Kind.WALK) continue;
            int color = p == walk.foundry ? 0xffbc6a43 : p == walk.garden ? 0xff4b8b4a : Scada.SURFACE;
            GuiDraw.drawRect(mx(p.x), mz(p.z), p.width * 3 / 2, p.depth * 2, color);
        }
        Route r = walk.route, other = r == walk.direct ? walk.detour : walk.direct;
        drawPath(other, false);
        drawPath(r, true);
        Part p = walk.current();
        GuiDraw.drawRect(mx(p.x) - 2, mz(p.z) - 2, 7, 7, Scada.CANVAS);
        GuiDraw.drawRect(mx(p.x) - 1, mz(p.z) - 1, 5, 5, Scada.TEXT);
        String alt = label(other == walk.direct ? "shortWay" : "roundWay") + " " + (other.path.size() - 1);
        text(alt + (other.obstruction < 0 ? "" : " !"), 7, 116, other.obstruction < 0 ? Scada.MUTED : Scada.BLOCKED);
    }

    private void drawPath(Route route, boolean selected) {
        for (int i = 0; i < route.path.size(); i++) {
            CampusStair.Step step = route.path.get(i);
            int rgb = step.blocked || i == route.obstruction ? Scada.BLOCKED
                : !selected ? Scada.MUTED : step.unknown ? Scada.WARN : Scada.ACTION;
            GuiDraw.drawRect(mx(step.part.x), mz(step.part.z), selected ? 3 : 2, selected ? 4 : 2, rgb);
        }
    }

    void draw() {
        if (lookout.open()) {
            lookout.draw();
            return;
        }
        if (crane.open()) {
            crane.draw();
            return;
        }
        if (journey.open()) {
            journey.draw();
            return;
        }
        if (service.open()) {
            service.draw();
            return;
        }
        Route r = walk.route;
        boolean overhead = plan || r.end() < 0;
        if (overhead) map();
        else renderer.render(walk);
        Part p = walk.current();
        String name = CampusPlan.label(
            p.x / 16 + 9 * (p.z / 16)) + "   " + label("preview") + "   " + walk.index + "/" + (r.path.size() - 1);
        text(name, 4, 4, Scada.TEXT);
        String dir = label(DIRECTIONS[overhead ? 0 : walk.heading]);
        text(dir, 192 - Scada.width(dir), 4, Scada.TEXT);
        String floor = Scada.fit(walk.layout.floors.get(walk.level).name, 92);
        Scada.text(floor, 248 - Scada.width(floor) / 2, 4, Scada.TEXT);
        boolean blocked = r.obstruction >= 0;
        Part at = blocked ? r.path.get(r.obstruction).part : p;
        String position = "X " + (walk.layout.plan.west + at.x)
            + "  Y "
            + at.y
            + "  Z "
            + (walk.layout.plan.north + at.z);
        String status = blocked ? label("obstacle") + "  " + r.obstruction
            : walk.arrived() ? label(walk.terrace ? "cascade" : "foundry")
                : walk.index >= r.door ? label("greenhouse") : label("walk");
        if (error != null) status = label(error);
        else if (!walk.terrace && walk.arrived()
            && walk.foundry.roomData()
                .pinned())
            status = label("pinned");
        text(Scada.fit(status, 187), 4, 129, blocked || error != null ? Scada.BLOCKED : Scada.ACTION);
        text(Scada.fit(position, 187), 4, 142, blocked ? Scada.BLOCKED : Scada.TEXT);
        String missing = label("unseen") + " " + r.missing + "/" + r.path.size();
        String info = Scada.fit(missing, 106);
        text(info, 192 - Scada.width(info), 116, r.missing > 0 ? Scada.WARN : Scada.TEXT);
        for (int i = 0; i < r.path.size(); i++) {
            int start = 4 + i * 188 / r.path.size();
            int rgb = i == r.obstruction ? Scada.BLOCKED : r.path.get(i).unknown ? Scada.WARN : Scada.ACTION;
            GuiDraw.drawRect(start, 151, 1 + 188 / r.path.size(), 2, rgb);
        }
        GuiDraw.drawRect(4 + walk.index * 188 / r.path.size(), 150, 2, 4, Scada.TEXT);
    }
}
