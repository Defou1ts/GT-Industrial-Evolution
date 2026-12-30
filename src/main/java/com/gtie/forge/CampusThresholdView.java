package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only draw verified support and free height on a successful whole-band result. */
@SideOnly(Side.CLIENT)
final class CampusThresholdView {

    final CampusThreshold door;
    final ThresholdScene scene;
    private final GalleryRenderer renderer;
    CampusWorkshopWalk alternative;

    CampusThresholdView(CampusThreshold door) {
        this(door, door.sheet.room.roomData().benches);
    }

    CampusThresholdView(CampusThreshold door, int benches) {
        this(door, benches, door.sheet.room.roomData().rack);
    }

    CampusThresholdView(CampusThreshold door, int benches, int rack) {
        this.door = door;
        scene = new ThresholdScene(door, benches, rack);
        renderer = new GalleryRenderer(scene);
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static void ribbon(String value, int y, int tint) {
        value = Scada.fit(value, 188);
        GuiDraw.drawRect(0, y - 2, Scada.width(value) + 8, 12, Scada.CANVAS);
        Scada.text(value, 4, y, tint);
    }

    private String sector(Pos p) {
        return CampusPlan.label(door.sheet.layout.plan.sector(p.x, p.z));
    }

    String tile(int button, Bill bill) {
        int site = door.order(button);
        String value = sector(door.floor(site)) + " " + door.mark(site, bill);
        return site == door.site ? "[" + value + "]" : value;
    }

    String otherLane() {
        String length = alternative.reached() ? Integer.toString(alternative.path.size() - 1) : label("walkHalt");
        return label("walkLane") + " " + (alternative.lane + 1) + " · " + length;
    }

    private int tileSize() {
        CampusWorkshopWalk walk = scene.walk;
        return Math.min(17, Math.min(180 / walk.width, 98 / walk.depth));
    }

    private int left(Pos p) {
        CampusWorkshopWalk walk = scene.walk;
        int origin = door.inward == 1 ? door.sheet.x - 1 : door.sheet.x + 2 - walk.width;
        return (196 - tileSize() * walk.width) / 2 + tileSize() * (p.x - origin);
    }

    private int top(Pos p) {
        return 15 + (98 - tileSize() * scene.walk.depth) / 2 + tileSize() * (p.z - door.sheet.z);
    }

    boolean pickStep(double u, double v) {
        CampusWorkshopWalk walk = scene.walk;
        if (!walk.map || walk.bounds) return false;
        for (int i = 0; i < walk.path.size(); i++) {
            Pos p = walk.path.get(i).floor;
            if (u >= left(p) && u < left(p) + tileSize() && v >= top(p) && v < top(p) + tileSize()) return walk.move(i);
        }
        return false;
    }

    private void map() {
        CampusWorkshopWalk walk = scene.walk;
        int size = tileSize();
        GuiDraw.drawRect(0, 0, 196, 154, Scada.CANVAS);
        for (CampusWorkshopWalk.Step step : walk.grid) {
            if (step == null) continue;
            int color = step.blocked() ? 0xff66383b : step.issue == Issue.MARGIN ? 0xff26343d : 0xff245261;
            GuiDraw.drawRect(left(step.floor), top(step.floor), size - 1, size - 1, color);
        }
        for (CampusWorkshopWalk.Step step : walk.path) {
            Pos p = step.floor;
            int color = step.blocked() ? Scada.BLOCKED
                : step.checked ? Scada.GOOD : step.issue == Issue.MARGIN ? Scada.WARN : Scada.INCOMING;
            GuiDraw.drawRect(left(p), top(p), size - 1, size - 1, color);
            if (step == walk.here()) {
                GuiDraw.drawRect(left(p) - 1, top(p) - 1, size + 1, size + 1, Scada.TEXT);
                GuiDraw.drawRect(left(p) + 1, top(p) + 1, size - 3, size - 3, Scada.CANVAS);
            }
        }
    }

    private String length(CampusWorkshopWalk path) {
        return path.reached() ? Integer.toString(path.path.size() - 1) : label("walkHalt");
    }

    void fittings(CampusBench bench, boolean edited) {
        CampusWorkshopWalk walk = bench.path();
        scene.walk = walk;
        walk.map = bench.map;
        if (bench.map) {
            map();
            Part room = door.sheet.room;
            int z = door.sheet.z + (bench.side == 0 ? 2 : room.depth - 3);
            int start = bench.shelving ? CampusRack.left(room) : CampusBench.left(room);
            int count = bench.shelving ? CampusRack.span(room) : CampusBench.span(room);
            for (int i = start; i < start + count; i++) {
                Pos floor = walk.grid[walk.index(i, z - door.sheet.z)].floor;
                GuiDraw.drawRect(left(floor), top(floor), tileSize() - 1, 2, Scada.ACTION);
            }
        } else renderer.render(0, 0, scene.revision(walk.bill));
        String side = label(bench.side == 0 ? "benchNorth" : "benchSouth");
        String state = label(bench.preview ? "trimAfter" : "trimBefore");
        ribbon("#" + door.sheet.room.number + "   " + side + "   " + state, 3, Scada.TEXT);
        boolean deployed = bench.shelving ? walk.rack == bench.side + 1 : (walk.benches & (1 << bench.side)) != 0;
        Scada.text(
            Scada.fit(
                label(
                    bench.shelving ? (deployed ? "rack" : "rackEmpty")
                        : walk.benches == 3 ? "deskBoth" : deployed ? "benchTable" : "benchEmpty"),
                92),
            203,
            2,
            Scada.TEXT);
        String progress = label(
            "walkLane") + " " + (bench.lane + 1) + "   " + walk.index + "/" + (walk.path.size() - 1);
        if (CampusRack.fits(door.sheet.room)
            || door.sheet.room.roomData().benches == 0 && (bench.newDoor || !door.sheet.room.roomData()
                .pinned()))
            ribbon(progress, 30, Scada.MUTED);
        else Scada.text(Scada.fit(progress, 92), 203, 135, Scada.MUTED);
        int old = door.sheet.room.roomData().benches;
        String width = label("benchWidth") + " " + bench.width(old) + " > " + bench.width(bench.mask);
        if (bench.shelving) {
            width = label("rack") + " " + (deployed ? CampusRack.span(door.sheet.room) * 2 : 0);
            if (bench.both) width += " + " + label("deskBoth");
        }
        String steps = label("benchRoute") + " "
            + length(bench.before[bench.lane])
            + " > "
            + length(bench.after[bench.lane]);
        ribbon(bench.shelving && bench.both ? width : width + "   " + steps, 117, Scada.TEXT);
        CampusWorkshopWalk.Step focus = bench.conflict != null && bench.preview ? bench.conflict : walk.here();
        Pos p = focus.floor;
        ribbon(
            sector(p) + " X" + p.x + " Y" + (p.y + focus.rise) + " Z" + p.z,
            129,
            focus.blocked() ? Scada.BLOCKED : Scada.TEXT);
        String hint = edited && !bench.preview ? "benchUndo"
            : bench.reason != null ? bench.reason
                : !bench.preview ? "paneReview" : bench.partial ? "walkDraft" : "walkSample";
        ribbon(label(hint), 141, bench.reason != null ? Scada.WARN : Scada.INCOMING);
        if (focus.blocked()) ribbon(CampusDeckView.problem(focus.issue), 17, Scada.BLOCKED);
        else if (bench.shelving && bench.preview && !bench.newDoor) ribbon(
            label(bench.rack == 0 ? "rackRemove" : door.sheet.room.roomData().rack == 0 ? "rackTools" : "rackMove"),
            17,
            Scada.MUTED);
        else if (bench.newDoor) ribbon(label("benchNewDoor"), 17, Scada.WARN);
        else if (!bench.map && walk.here() == walk.last())
            ribbon(label(bench.shelving ? "rackTools" : "benchStation"), 17, Scada.MUTED);
    }

    private void survey(boolean marked, boolean saved) {
        CampusWorkshopWalk walk = scene.walk;
        int first = door.sheet.z - 1, last = door.sheet.z + walk.depth;
        int count = (walk.east() - walk.west() + 1) * (walk.top() - walk.desk.y + 1) * (last - first + 1);
        ribbon(label("walkSurvey") + "   #" + door.sheet.room.number, 3, Scada.TEXT);
        ribbon("X " + walk.west() + " … " + walk.east(), 25, Scada.TEXT);
        ribbon("Y " + walk.desk.y + " … " + walk.top(), 41, Scada.TEXT);
        ribbon("Z " + first + " … " + last, 57, Scada.TEXT);
        ribbon(
            (walk.east() - walk.west() + 1) + " × "
                + (walk.top() - walk.desk.y + 1)
                + " × "
                + (last - first + 1)
                + " = "
                + count,
            73,
            Scada.INCOMING);
        ribbon(label(!saved ? "savePath" : marked ? "paneRescan" : "walkRemember"), 104, Scada.WARN);
        ribbon(label("walkRefresh"), 120, Scada.TEXT);
        ribbon(I18n.format("gtie.deck.unverified"), 138, Scada.MUTED);
    }

    void tour(boolean marked, boolean saved) {
        CampusWorkshopWalk walk = scene.walk;
        if (walk.bounds) {
            survey(marked, saved);
            return;
        }
        if (walk.map) map();
        else renderer.render(0, 0, scene.revision(walk.bill));
        CampusWorkshopWalk.Step step = walk.here();
        Pos p = step.floor;
        String heading = label("step") + " " + walk.index + "/" + (walk.path.size() - 1);
        ribbon("#" + door.sheet.room.number + "   " + heading + "   " + sector(p), 3, Scada.TEXT);
        String fitting = label("fitting" + door.sheet.room.bay.interior(door.sheet.room.slot).code);
        Scada.text(Scada.fit(fitting, 92), 203, 2, Scada.TEXT);
        if (walk.map) ribbon(label("walkNorth"), 17, Scada.MUTED);
        else if (step.blocked()) ribbon(label("walkStop"), 17, Scada.BLOCKED);
        else if (step == walk.last()) ribbon(label("walkDeskHere"), 17, Scada.ACTION);
        else if (walk.index >= 2 && CampusBench.fits(door.sheet.room)) ribbon(label("benchHint"), 17, Scada.TEXT);
        ribbon("X " + p.x + "   Y " + (p.y + step.rise) + "   Z " + p.z, 117, Scada.TEXT);
        String status = step.blocked() ? CampusDeckView.problem(step.issue)
            : label(step.checked ? "walkChecked" : step.issue == Issue.MARGIN ? "walkDraft" : "walkSample");
        ribbon(status, 129, step.blocked() ? Scada.BLOCKED : step.checked ? Scada.GOOD : Scada.WARN);
        String end = label(walk.reached() ? "walkLength" : "walkBlocked") + " " + (walk.path.size() - 1);
        ribbon(
            label("walkLane") + " " + (walk.lane + 1) + "   " + end,
            141,
            walk.reached() ? Scada.TEXT : Scada.BLOCKED);
    }

    void draw(CampusFacade wall, Bill full, boolean waiting) {
        renderer.render(0, 0, scene.revision(full));
        for (int i = 0; i < 3; i++) {
            String key = i == 0 ? "street" : i == 1 ? "threshold" : "streetInside";
            Scada.text(Scada.fit(label(key), 92), 203, 2 + 32 * i, Scada.MUTED);
        }
        Pos p = door.floor(door.site);
        String title = "#" + door.sheet.room.number
            + "   "
            + label(door.inside ? "doorOut" : "doorIn")
            + "   "
            + sector(p);
        ribbon(title, 3, Scada.TEXT);
        ribbon("X " + p.x + "   Z " + p.z, 117, Scada.TEXT);
        ribbon(
            label("doorFloor") + " " + p.y + "   " + label("doorGap") + " " + (p.y + 1) + "…" + (p.y + 2),
            129,
            Scada.TEXT);
        if (waiting) ribbon(label("checkWait"), 141, Scada.WARN);
        else if (wall == null) ribbon(label("savePath"), 141, Scada.WARN);
        else if (full == null) {
            ribbon(wall.frame == null ? label("pairSurvey") : label("paneFull"), 141, Scada.WARN);
        } else if (full.issue != Issue.CLEAR) {
            Pos hit = full.problem;
            if (hit != null) ribbon(hit.x + " / " + hit.y + " / " + hit.z, 15, Scada.BLOCKED);
            ribbon(CampusDeckView.problem(full.issue), 141, Scada.BLOCKED);
        } else {
            Cell cell = Survey.type(wall.snapshot(p));
            String base = cell == Cell.EARTH ? label("doorGround") : I18n.format("gtie.plan." + WorkshopBay.key(cell));
            ribbon(base + "   " + label("doorClear"), 141, Scada.GOOD);
        }
        String hint = full != null && full.issue == Issue.CLEAR ? label("doorSix")
            : full == null ? I18n.format("gtie.deck.unverified") : label("doorHold");
        Scada.text(Scada.fit(hint, 92), 203, 141, full != null && full.issue == Issue.CLEAR ? Scada.GOOD : Scada.WARN);
    }
}
