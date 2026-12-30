package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusJourney.Path;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusWalk.Entry;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The two lines share the street door and the selected upper door. Distances count strides, not time. */
@SideOnly(Side.CLIENT)
final class JourneyView {

    private final SpanView span = new SpanView();
    private CampusModelView host;
    private CampusJourney journey;
    private int selected, index, heading, foundry;
    private boolean eye;
    private ServiceScene scene;
    private GalleryRenderer lower, upper;

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean open() {
        return journey != null;
    }

    String titleKey() {
        return span.walls() ? "wallShort" : span.open() ? "span" : "journey";
    }

    private boolean controls() {
        return open() && !span.open();
    }

    boolean close() {
        span.close();
        journey = null;
        scene = null;
        lower = upper = null;
        return true;
    }

    boolean show(CampusService ascent, CampusWalk walk) {
        foundry = walk.sideDoor() ? CampusJourney.WEST : CampusJourney.NORTH;
        return start(ascent, walk.terrace ? CampusJourney.GREENHOUSE : foundry, ascent.route.entry == Entry.F6 ? 1 : 0);
    }

    boolean showPairs(CampusSpan floor) {
        if (!span.showPairs(floor)) return false;
        journey = floor.journey;
        foundry = journey.destination;
        eye = false;
        return choose(floor.side);
    }

    boolean resumeFloor(CampusSpan floor, CampusJointPin pin) {
        journey = floor.journey;
        foundry = journey.destination == CampusJourney.WEST ? CampusJourney.WEST : CampusJourney.NORTH;
        eye = false;
        return choose(floor.side) && span.resumeFloor(floor, pin);
    }

    boolean resume(CampusJoint joint, CampusJointPin pin, CampusPowerPin power) {
        journey = joint.span.journey;
        foundry = journey.destination == CampusJourney.WEST ? CampusJourney.WEST : CampusJourney.NORTH;
        eye = false;
        return choose(joint.span.side) && span.resume(joint, pin, power);
    }

    private boolean start(CampusService rise, int destination, int preferred) {
        CampusJourney next = CampusJourney.select(rise, rise.level, destination);
        if (next == null) return false;
        next.floor = journey != null && journey.floor;
        journey = next;
        eye = false;
        return choose(next.paths[preferred] != null ? preferred : 1 - preferred);
    }

    private boolean choose(int side) {
        selected = side;
        lower = upper = null;
        scene = null;
        return path() == null || go(0);
    }

    private Path path() {
        return journey.paths[selected];
    }

    private Result result(int side) {
        Result[] pair = journey.readings;
        return pair == null ? null : pair[side];
    }

    private boolean go(int at) {
        Path path = path();
        if (path == null || at < 0 || at > path.end) return false;
        int dir = at == 0 ? 1 : at == path.end || at < index ? -1 : 1;
        index = at;
        Part a = path.step(at).part, b = path.step(at + dir).part;
        int sign = at == path.end ? -1 : 1;
        heading = b.x != a.x ? (b.x - a.x) * sign > 0 ? CampusWalk.EAST : CampusWalk.WEST
            : (b.z - a.z) * sign > 0 ? CampusWalk.SOUTH : CampusWalk.NORTH;
        return true;
    }

    private String caption(int side) {
        String name = (selected == side ? "> " : "") + (side == 0 ? "D6" : "F6");
        Path path = journey.paths[side];
        if (path == null) return name + "  —";
        Result check = result(side);
        String mark = check == null ? "?"
            : check.state == State.CLEAR ? "OK"
                : check.state == State.BLOCKED ? "!" : check.state == State.GAP ? "?" : "×";
        return name + "   " + path.end + "   " + mark;
    }

    private boolean idle() {
        CampusPassageSync sync = host.passage();
        return sync != null && !sync.busy();
    }

    void attach(CampusModelView host, ModularPanel panel) {
        this.host = host;
        span.attach(host, panel, (walk, tile) -> {
            CampusJourney route = walk.journeyAt(tile);
            if (journey != route || selected != walk.side) {
                journey = route;
                if (!choose(walk.side)) return false;
            }
            if (!go(walk.pads.get(tile).step)) return false;
            eye = true;
            return true;
        });
        host.viewButton(panel, 87, 2, 49, () -> label("walk"), () -> true, this::close, this::controls);
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label(journey.destination == CampusJourney.GREENHOUSE ? "greenhouse" : "foundry") + " >",
            () -> true,
            () -> start(
                journey.street,
                journey.destination == CampusJourney.GREENHOUSE ? foundry : CampusJourney.GREENHOUSE,
                selected),
            this::controls);
        for (int side : new int[] { 0, 1 }) {
            host.viewButton(
                panel,
                206,
                54 + 20 * side,
                96,
                () -> caption(side),
                () -> selected != side && journey.paths[side] != null,
                () -> choose(side),
                this::controls);
            host.viewButton(
                panel,
                206,
                94 + 20 * side,
                96,
                () -> label(side == 0 ? "checkOut" : "checkBack"),
                () -> idle() && path() != null && path().anchored(),
                () -> idle() && host.passage()
                    .request(journey, selected, side == 1),
                this::controls);
        }
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(journey.floor ? "toFault" : "toStop"),
            () -> result(selected) != null && result(selected).point != null,
            () -> go(result(selected).step),
            this::controls);
        host.viewButton(
            panel,
            206,
            154,
            50,
            () -> label("landing"),
            () -> path() != null && index != path().joint,
            () -> go(path().joint),
            this::controls);
        host.viewButton(
            panel,
            258,
            154,
            44,
            () -> label("runBill") + " >",
            () -> idle() && path() != null && path().anchored(),
            () -> span.show(journey, selected),
            this::controls);
        host.viewButton(
            panel,
            206,
            174,
            96,
            () -> label("toDoor"),
            () -> path() != null && index != path().end,
            () -> go(path().end),
            this::controls);
        host.viewButton(
            panel,
            206,
            193,
            50,
            () -> label("street"),
            () -> path() != null && index > 0,
            () -> go(0),
            this::controls);
        host.viewButton(
            panel,
            258,
            193,
            44,
            () -> label("runBill") + " >",
            () -> idle() && path() != null && path().anchored(),
            () -> span.show(journey, selected, true),
            this::controls);
        host.viewButton(panel, 6, 174, 96, () -> label(eye ? "pathMap" : "eyeView"), () -> path() != null, () -> {
            eye = !eye;
            return true;
        }, this::controls);
        host.viewButton(
            panel,
            104,
            174,
            98,
            () -> label(journey.floor ? "floorTest" : "airCheck") + " >",
            this::idle,
            () -> {
                if (!idle()) return false;
                journey.readings = null;
                journey.floor = !journey.floor;
                return true;
            },
            () -> controls() && !eye);
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(panel, d < 0 ? 104 : 154, 174, 48, () -> d < 0 ? "< 90°" : "90° >", () -> eye, () -> {
                heading = Math.floorMod(heading + d, 4);
                return true;
            }, () -> controls() && eye);
            host.viewButton(
                panel,
                d < 0 ? 6 : 43,
                193,
                35,
                () -> d < 0 ? "-1" : "+1",
                () -> path() != null && (d < 0 ? index > 0 : index < path().end),
                () -> go(index + d),
                this::controls);
            host.viewButton(
                panel,
                d < 0 ? 80 : 142,
                193,
                60,
                () -> (d < 0 ? "< " : "") + label("turnPoint") + (d > 0 ? " >" : ""),
                () -> path() != null && path().landmark(index, d) >= 0,
                () -> go(path().landmark(index, d)),
                this::controls);
        }
    }

    private static int mx(int x) {
        return 4 + (x - 12) * 7 / 5;
    }

    private static int mz(int z) {
        return z - 34;
    }

    boolean pick(double x, double y) {
        if (span.open()) return span.pick(x, y);
        if (eye || y < 15 || y >= 115) return false;
        double closest = 25;
        int hit = -1, side = selected;
        for (int n = 0; n < 2; n++) {
            int option = selected ^ n;
            Path path = journey.paths[option];
            if (path == null) continue;
            for (int i = 0; i <= path.end; i++) {
                Part p = path.step(i).part;
                double dx = x - mx(p.x), dz = y - mz(p.z);
                double distance = dx * dx + dz * dz;
                if (distance >= closest) continue;
                closest = distance;
                side = option;
                hit = i;
            }
        }
        if (hit < 0) return false;
        if (side != selected) choose(side);
        return go(hit);
    }

    private static int color(Result r) {
        if (r == null) return Scada.WARN;
        return r.state == State.CLEAR ? Scada.GOOD : r.state == State.BLOCKED ? Scada.BLOCKED : Scada.WARN;
    }

    private void trace(int side) {
        Path path = journey.paths[side];
        if (path == null) return;
        Result check = result(side);
        for (int i = 0; i <= path.end; i++) {
            Part p = path.step(i).part;
            boolean verified = check != null && (check.state == State.CLEAR
                || check.point != null && (journey.reverse ? i > check.step : i < check.step));
            int rgb = side != selected ? Scada.MUTED
                : !verified ? Scada.WARN : i < path.joint ? Scada.INCOMING : Scada.ACTION;
            GuiDraw.drawRect(mx(p.x) - 1, mz(p.z) - 1, 3, 3, rgb);
        }
    }

    private void map(Part current) {
        for (int x = 16; x < 144; x += 16) GuiDraw.drawRect(mx(x), 16, 1, 96, Scada.RULE);
        for (int z = 64; z < 144; z += 16) GuiDraw.drawRect(3, mz(z), 190, 1, Scada.RULE);
        Part room = journey.street.approach.room;
        GuiDraw.drawRect(mx(room.x), mz(room.z), room.width * 7 / 5, room.depth, Scada.SURFACE);
        Path active = path();
        Part goal = journey.destination == CampusJourney.GREENHOUSE ? active.walk.garden : active.walk.foundry;
        GuiDraw.drawRect(
            mx(goal.x),
            mz(goal.z),
            goal.width * 7 / 5,
            goal.depth,
            active.walk.terrace ? 0xff356447 : 0xff85472d);
        trace(1 - selected);
        trace(selected);
        for (int side : new int[] { 0, 1 }) {
            Path path = journey.paths[side];
            if (path == null) continue;
            Part joint = path.step(path.joint).part;
            Scada.text(
                side == 0 ? "D6" : "F6",
                mx(joint.x) - 5,
                mz(joint.z) + 8,
                side == selected ? Scada.TEXT : Scada.MUTED);
            Result check = result(side);
            if (check != null && check.point != null) {
                Part p = path.step(check.step).part;
                GuiDraw.drawRect(mx(p.x) - 4, mz(p.z) - 4, 9, 9, color(check));
                GuiDraw.drawRect(mx(p.x) - 2, mz(p.z) - 2, 5, 5, Scada.CANVAS);
            }
        }
        GuiDraw.drawRect(mx(current.x) - 2, mz(current.z) - 2, 5, 5, Scada.TEXT);
    }

    private void preview(Part p) {
        Path path = path();
        if (index < path.joint) {
            if (lower == null) {
                scene = new ServiceScene(path.rise);
                lower = new GalleryRenderer(scene);
            }
            path.rise.route.jump(index);
            scene.update();
            lower.render(scene.x, scene.z, heading);
        } else {
            if (upper == null) upper = new GalleryRenderer(path.walk);
            upper.render(p.x + 1, p.z + 1, heading);
        }
    }

    private String status(Result r) {
        if (host.passage() == null) return label("savePath");
        if (!idle()) return label("checkWait");
        if (!path().anchored()) return label("scanAgain");
        if (r == null) return label(journey.readings == null ? journey.floor ? "floorTest" : "airCheck" : "checkAlone");
        String direction = label(journey.reverse ? "street" : "toDoor");
        if (journey.floor && r.state == State.CLEAR) return direction + "   " + label("floorFits");
        if (journey.floor && r.state == State.BLOCKED) {
            Survey.Cell stair = path().tread(r.step);
            return direction + "   "
                + (stair == null ? label("floorGap")
                    : label("stairs") + " " + label(stair == Survey.Cell.STEPS_SOUTH ? "south" : "northView"));
        }
        return direction + "   "
            + label(
                r.state == State.CLEAR ? "airClear"
                    : r.state == State.BLOCKED ? "airBlocked" : r.state == State.GAP ? "airGap" : "airStale");
    }

    void draw() {
        if (span.open()) {
            span.draw();
            return;
        }
        Path path = path();
        if (path == null) {
            Scada.text(label("blockedDoor"), 4, 60, Scada.BLOCKED);
            return;
        }
        Part p = path.step(index).part;
        CampusLayout layout = journey.street.layout;
        if (eye) preview(p);
        else map(p);
        GuiDraw.drawRect(0, 0, 196, 15, Scada.CANVAS);
        GuiDraw.drawRect(0, 115, 196, 39, Scada.CANVAS);
        String floor = Scada.fit(layout.floors.get(p.level).name, 92);
        Scada.text(floor, 248 - Scada.width(floor) / 2, 4, Scada.TEXT);
        String title = CampusPlan.label(
            p.x / 16 + 9 * (p.z / 16)) + "   " + label("preview") + "   " + index + "/" + path.end;
        String compass = label(GalleryView.DIRECTIONS[eye ? heading : 0]);
        Scada.text(Scada.fit(title, 184 - Scada.width(compass)), 4, 4, Scada.TEXT);
        Scada.alignRight(compass, 192, 4, Scada.TEXT);
        Result r = result(selected);
        Pos stop = r == null ? null : r.point;
        String where = stop == null
            ? "X " + (layout.plan.west + p.x) + "  Y " + p.y + "  Z " + (layout.plan.north + p.z)
            : "! X " + stop.x + "  Y " + stop.y + "  Z " + stop.z;
        Scada.text(Scada.fit(status(r), 188), 4, 117, color(r));
        Scada.text(Scada.fit(where, 188), 4, 130, stop == null ? Scada.TEXT : color(r));
        Scada.text(Scada.fit(label(journey.floor ? "floorOnly" : "airOnly"), 188), 4, 143, Scada.MUTED);
    }
}
