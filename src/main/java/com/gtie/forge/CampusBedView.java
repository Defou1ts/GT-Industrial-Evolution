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
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A reversible room proposal. Only the saved, centred entrance can lead to an approved guide. */
@SideOnly(Side.CLIENT)
final class CampusBedView {

    private final CampusDeckSync guide;
    private final BooleanSupplier saved, canLeave;
    private CampusLayout layout;
    private Part room, preview, neighbour;
    private CampusBed bed;
    private Change proposal;
    private CampusFacade wall;
    private GalleryRenderer renderer;
    private boolean street, sheet, before;
    private String reason, sectors, originalSectors;
    private int side, cascade;
    private boolean terraceMode, lookout, crossing;
    private TerraceWalk walk;

    CampusBedView(CampusDeckSync guide, BooleanSupplier saved, BooleanSupplier canLeave) {
        this.guide = guide;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    boolean open() {
        return room != null;
    }

    boolean show(CampusLayout layout, Part selected) {
        this.layout = layout;
        room = selected;
        originalSectors = null;
        neighbour = new CampusPair(layout, room).other();
        street = sheet = terraceMode = lookout = false;
        cascade = room.roomData().terrace;
        return choose(Math.max(1, room.roomData().bed));
    }

    boolean resume(CampusLayout layout, Part selected, Section section) {
        show(layout, selected);
        if (section == Section.TERRACE || section == Section.GARDEN_STAIR
            || section == Section.GARDEN_BRIDGE
            || section == Section.GARDEN_LOOP) switchPhase();
        sheet = true;
        return ready();
    }

    boolean close() {
        if (open()) guide.cancel();
        layout = null;
        room = preview = neighbour = null;
        bed = null;
        walk = null;
        proposal = null;
        wall = null;
        renderer = null;
        return true;
    }

    private boolean canFit() {
        return (CampusBed.fits(room) || room.bay.setback() != 0 && room.width >= 8
            && room.depth >= 8
            && layout.floors.get(0).height >= 4
            && CampusBed.terrace(room.bay.id)) && CampusBed.headroom(layout.floors);
    }

    private boolean switchPhase() {
        terraceMode = !terraceMode;
        if (terraceMode && cascade == 0) cascade = 1;
        if (!terraceMode) cascade = room.roomData().terrace;
        street = lookout = false;
        return choose(Math.max(1, side));
    }

    private boolean choose(int value) {
        guide.cancel();
        renderer = null;
        walk = null;
        side = value;
        sheet = false;
        if (side == 0) cascade = 0;
        before = false;
        reason = null;
        preview = room;
        proposal = null;
        wall = null;
        if (!canFit()) reason = "bedSize";
        else if (side == room.roomData().bed && cascade == room.roomData().terrace
            && CampusBed.central(CampusAvenue.entrance(room))) {
                Choice choice = new Choice(
                    room.bay.id,
                    room.slot,
                    (terraceMode ? room.roomData()
                        .cascade() : side) - 1,
                    CampusFacade.finish(room.bay, room.slot),
                    terraceMode ? room.roomData()
                        .gardenSection() : Section.BED);
                if (saved.getAsBoolean()) wall = CampusFacade.select(layout.plan, layout.page, choice);
            } else if (room.roomData()
                .pinned()) reason = "bedUnlock";
        else {
            Change candidate = terraceMode ? room.bay.terrace(room.slot, side, cascade, room.height < 4)
                : room.bay.bed(room.slot, side, room.height < 4);
            if (candidate.error != null) reason = candidate.error;
            else {
                preview = candidate.bay.part(layout.floors, room.slot, false);
                CampusFloors next = layout.floors.patch(room.bay.id, candidate.bay);
                CampusRooms.Bay old = layout.plan.floors.rooms.find(room.bay.id);
                if (old != null && !old.preservesBenches(candidate.bay)) reason = "bedUnlock";
                else if (next == null && preview.roomData()
                    .stepped())
                    reason = preview.roomData()
                        .bridged() ? "bridgeCeiling" : "stairCeiling";
                else if (!layout.canEdit(next)) reason = "bedClash";
                else proposal = candidate;
                if (reason != null) preview = room;
            }
        }
        bed = new CampusBed(preview);
        sectors = bed.terrace == null ? "" : bed.terrace.sectors(layout.plan, preview);
        return true;
    }

    private boolean ascent() {
        return terraceMode && !sheet
            && !street
            && !before
            && preview.roomData()
                .stepped();
    }

    private boolean changeFlight() {
        return terraceMode && !sheet
            && !before
            && cascade != 0
            && !room.roomData()
                .pinned();
    }

    private boolean treadButton() {
        if (walk != null) {
            walk.switchLane();
            return true;
        }
        if (changeFlight()) {
            cascade += cascade > 6 ? -6 : 2;
            street = lookout = false;
            return choose(side);
        }
        sheet = true;
        return wall.bed.selected(wall, guide.result(wall), true) != null;
    }

    private String walkAction() {
        if (walk == null) return label(
            ascent() ? "climb" : terraceMode && !street && !sheet ? (lookout ? "cascade" : "lookout") : "eyeLevel");
        return label(
            walk.street() ? "streetStep" : walk.crossing() ? "crossBridge" : walk.downhill() ? "goDown" : "goUp");
    }

    private boolean walkStep() {
        if (walk != null) return walk.move();
        if (ascent()) {
            walk = new TerraceWalk(bed.terrace);
            renderer = null;
            return true;
        }
        lookout = terraceMode && !sheet && !street && !lookout;
        return view(false);
    }

    private boolean secondEntry() {
        return walk != null && bed.terrace.through;
    }

    private boolean leaveWalk() {
        walk = null;
        lookout = false;
        return view(false);
    }

    private Point nextSector(boolean advance) {
        return sheet && terraceMode && ready() ? wall.bed.nextSector(wall, guide.result(wall), advance) : null;
    }

    private String sectorName(Point point) {
        return CampusPlan.label(layout.plan.sector(point.pos.x, point.pos.z));
    }

    private boolean ready() {
        return wall != null && wall.frame != null && saved.getAsBoolean();
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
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
                    () -> open() && primary.getAsBoolean(),
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open()));
    }

    void attach(ModularPanel panel, Function<Change, Boolean> change) {
        button(
            panel,
            206,
            20,
            96,
            () -> label(terraceMode ? "bedPhase" : "terracePhase") + " >",
            () -> true,
            () -> false,
            this::switchPhase);
        button(
            panel,
            206,
            39,
            96,
            () -> label(
                terraceMode ? ((cascade & 1) == 1 ? "fallSouth" : "fallNorth")
                    : side == 1 ? "benchSouth" : "benchNorth"),
            () -> !room.roomData()
                .pinned() && canFit(),
            () -> false,
            () -> {
                if (!terraceMode) return choose(side == 1 ? 2 : 1);
                cascade = (cascade & 1) == 1 ? cascade + 1 : Math.max(1, cascade - 1);
                lookout = false;
                return choose(side);
            });
        button(panel, 206, 58, 96, () -> {
            if (walk != null && ready()) return label("startTread");
            Point other = nextSector(false);
            return other != null ? label("terraceFirst") + " " + sectorName(other) + " >"
                : label(before ? "trimAfter" : "trimBefore");
        },
            () -> walk != null && ready() ? guide.canProject(wall) && walk.missing(wall, guide.result(wall)) > 0
                : !sheet && preview != room || nextSector(false) != null,
            () -> false,
            () -> {
                if (walk != null && ready()) {
                    if (!wall.bed.startUnderfoot(wall, guide.result(wall), walk)) return false;
                    leaveWalk();
                    sheet = true;
                    return true;
                }
                if (sheet) return nextSector(true) != null;
                walk = null;
                before = !before;
                renderer = null;
                return true;
            });
        button(
            panel,
            206,
            77,
            96,
            () -> label(
                secondEntry() ? (walk.nearRoom() ? "farEntry" : "nearEntry")
                    : terraceMode ? "terraceRemove" : "bedRemove"),
            () -> secondEntry() || !room.roomData()
                .pinned()
                && (terraceMode ? room.roomData().terrace != 0 && cascade != 0 : room.roomData().bed != 0 && side != 0),
            () -> false,
            () -> {
                if (secondEntry()) {
                    walk.otherEntry();
                    renderer = null;
                    return true;
                }
                if (!terraceMode) return choose(0);
                cascade = 0;
                return choose(side);
            });
        button(
            panel,
            206,
            96,
            96,
            () -> terraceMode
                ? label(
                    cascade == 0 ? "apply"
                        : cascade > 6 ? "loopFit" : cascade > 4 ? "bridgeFit" : cascade > 2 ? "stairFit" : "terraceFit")
                : side != 0 && preview.height > room.height ? I18n.format("gtie.model.bedLift", preview.height)
                    : label(side == 0 ? "apply" : "bedFit"),
            () -> !before && proposal != null,
            () -> !before && proposal != null,
            () -> {
                Change next = proposal;
                close();
                return change.apply(next);
            });
        button(
            panel,
            206,
            115,
            96,
            () -> walk != null
                ? label(walk.crossing() || secondEntry() ? "changeLane" : walk.lane == 0 ? "laneEast" : "laneWest")
                : changeFlight()
                    ? label(
                        cascade > 6 ? "flatDeck" : cascade > 4 ? "addExit" : cascade > 2 ? "addBridge" : "addFlight")
                    : label("nextGap"),
            () -> walk != null || changeFlight()
                || ready() && guide.canProject(wall) && guide.result(wall).missing.size() > 1,
            () -> false,
            this::treadButton);
        button(panel, 206, 134, 96, () -> label("doorBounds"), () -> !sheet, () -> false, () -> {
            leaveWalk();
            sheet = true;
            before = false;
            return true;
        });
        button(
            panel,
            206,
            153,
            96,
            () -> deck("quote"),
            this::ready,
            () -> ready() && guide.result(wall) == null,
            () -> {
                leaveWalk();
                sheet = true;
                return guide.request(wall, false);
            });
        button(
            panel,
            206,
            172,
            96,
            () -> deck("guide"),
            () -> ready() && canLeave.getAsBoolean() && guide.canProject(wall),
            () -> ready() && canLeave.getAsBoolean() && guide.canProject(wall),
            () -> guide.request(wall, true));
        button(
            panel,
            206,
            191,
            96,
            () -> label(CampusPaneReview.fixtureMarked(wall) ? "paneForget" : "paneRemember"),
            () -> wall != null && saved.getAsBoolean(),
            () -> wall != null && !ready() && !CampusPaneReview.fixtureMarked(wall),
            () -> {
                leaveWalk();
                sheet = true;
                return CampusPaneReview.markFixture(wall);
            });
        button(
            panel,
            6,
            193,
            65,
            () -> label(walk == null ? "trimBack" : "cascade"),
            () -> true,
            () -> false,
            () -> walk == null ? close() : leaveWalk());
        button(
            panel,
            73,
            193,
            63,
            this::walkAction,
            () -> walk != null ? !walk.end() : sheet || street || terraceMode,
            () -> false,
            this::walkStep);
        button(
            panel,
            138,
            193,
            64,
            () -> label(walk == null ? "street" : "turnBack"),
            () -> walk != null || neighbour != null && (sheet || !street),
            () -> false,
            () -> {
                if (walk == null) return view(true);
                walk.descending = !walk.descending;
                renderer = null;
                return true;
            });
    }

    private boolean view(boolean outside) {
        sheet = false;
        street = outside;
        if (outside) lookout = false;
        renderer = null;
        return true;
    }

    private void scene(Part shown) {
        if (walk != null) {
            boolean horizontal = walk.crossing() || walk.street();
            if (renderer == null || crossing != horizontal) {
                crossing = horizontal;
                renderer = new GalleryRenderer(new DistrictTapScene(shown, shown.bay.interior(shown.slot)), walk);
            }
            renderer.render(walk);
            String heading = label(
                walk.heading() == CampusWalk.SOUTH ? "south"
                    : walk.heading() == CampusWalk.NORTH ? "northView"
                        : walk.heading() == CampusWalk.EAST ? "east" : "west");
            line(
                "#" + shown.number + "   " + heading + "   " + label("step") + " " + (walk.at + 1) + "/" + walk.stops(),
                3,
                Scada.ACTION);
            line(
                label(
                    secondEntry()
                        ? walk.street() ? "streetReturn"
                            : walk.crossing() ? "crossBridge" : walk.nearRoom() ? "nearEntry" : "farEntry"
                        : "terraceDry"),
                121,
                Scada.TEXT);
            return;
        }
        if (street) {
            int bearing = CampusPair.inward(shown) * 2;
            if (renderer == null)
                renderer = new GalleryRenderer(new CampusStreet(shown, neighbour, shown, Walls.CLOSED, bearing, false));
            renderer.render(0, 0, bearing);
        } else {
            if (renderer == null)
                renderer = new GalleryRenderer(new DistrictTapScene(shown, shown.bay.interior(shown.slot)));
            if (terraceMode) {
                boolean north = ((cascade & 1) == 1) != lookout;
                double x = (shown.bay.q & 1) == 0 ? shown.width + 2 : -2;
                renderer.render(x, room.depth / 2 + (north ? .78 : -.78), north ? CampusWalk.NORTH : CampusWalk.SOUTH);
            } else {
                int facing = side == 2 ? CampusWalk.SOUTH : CampusWalk.NORTH;
                double distance = Math.min(3.4, room.depth - 5.5);
                renderer.render(room.width * .5, side == 2 ? room.depth - 2.5 - distance : 2.5 + distance, facing);
            }
        }
        String id = "#" + shown.number + (street ? " + #" + neighbour.number : "");
        String state = preview == room ? "" : "   " + label(before ? "trimBefore" : "trimAfter");
        int direction = terraceMode ? shown.roomData()
            .cascade() : shown.roomData().bed;
        String title = direction == 0 ? ""
            : label(
                terraceMode ? (direction == 1 ? "fallNorth" : "fallSouth")
                    : (direction == 1 ? "benchNorth" : "benchSouth"));
        line(id + state + "   " + title, 3, Scada.ACTION);
        if (shown.roomData().bed != 0) line(label(terraceMode ? "terraceDry" : "bedDecor"), 121, Scada.TEXT);
    }

    private static void line(String text, int y, int color) {
        GuiDraw.drawRect(1, y - 2, 194, 12, Scada.CANVAS);
        Scada.text(Scada.fit(text, 188), 4, y, color);
    }

    private void bounds(Bill bill) {
        int x = layout.plan.west + room.x, z = layout.plan.north + room.z;
        boolean stairs = terraceMode && bed.terrace != null && bed.terrace.stepped;
        int height = stairs ? 5 : 4;
        int first = bed.firstRow(terraceMode), last = bed.lastRow(terraceMode);
        line(label("doorBounds") + "   " + ((bed.east - bed.west + 1) * (last - first + 1) * height), 3, Scada.ACTION);
        line("X  " + (x + bed.west) + " … " + (x + bed.east), 18, Scada.TEXT);
        line("Y  " + room.y + " … " + (room.y + height - 1), 31, Scada.TEXT);
        line("Z  " + (z + first) + " … " + (z + last), 44, Scada.TEXT);
        if (preview.roomData().bed == 0 || terraceMode && bed.terrace == null) return;
        boolean checked = bill != null && bill.issue == Issue.CLEAR;
        line(
            label(terraceMode ? "terraceCost" : "bedCost") + "   "
                + (checked ? bill.done : "?")
                + "/"
                + (terraceMode ? bed.terrace.total() : bed.span * 2),
            61,
            Scada.ACTION);
        int y = stairs ? 73 : 75;
        Cell[] materials = stairs
            ? new Cell[] { bed.material.cell, Cell.HEDGE, Cell.GLASS, Cell.GLOW, bed.terrace.stair() }
            : new Cell[] { bed.material.cell, Cell.HEDGE, Cell.GLASS, Cell.GLOW };
        for (Cell cell : materials) {
            int total = cell == Cell.HEDGE || cell == Cell.GLASS ? bed.span - 2 : 2;
            if (terraceMode) total = bed.terrace.count(cell);
            int need = 0;
            if (checked) for (Point point : bill.missing) if (point.target == cell) need++;
            String item = stairs && cell == bed.terrace.stair() ? label("stoneSteps")
                : I18n.format("gtie.plan." + WorkshopBay.key(cell));
            Scada.text(Scada.fit(item, 123), 4, y, WorkshopBay.color(cell));
            Scada.alignRight(
                (checked ? (total - need) + "/" + total + "   +" + need : "?/" + total),
                191,
                y,
                Scada.TEXT);
            y += stairs ? 10 : 13;
        }
        if (bill != null && bill.problem != null)
            line(bill.problem.x + " / " + bill.problem.y + " / " + bill.problem.z, 128, Scada.BLOCKED);
    }

    void draw() {
        Bill bill = ready() ? guide.result(wall) : null;
        Part shown = before ? room : preview;
        int selected = shown.roomData().bed;
        if (sheet) bounds(bill);
        else scene(shown);
        String hint;
        if (guide.waiting()) hint = I18n.format("gtie.campus.checking");
        else if (reason != null) hint = label(reason);
        else if (walk != null) {
            if (bill != null && bill.issue != Issue.CLEAR) hint = CampusDeckView.problem(bill.issue);
            else if (bill == null) hint = label("flightDraft");
            else {
                int missing = walk.missing(wall, bill);
                hint = missing == 0 ? label("treadClear") : label("treadShort") + "  +" + missing;
            }
        } else if (proposal != null && !before && preview.width != room.width)
            hint = I18n.format("gtie.model.terraceInset", room.width, preview.width, preview.height);
        else if (proposal != null) hint = label(
            before ? "trimBefore"
                : terraceMode
                    ? (cascade == 0 ? "terraceKeep"
                        : cascade > 6 ? "loopPin"
                            : cascade > 4 ? "bridgePin" : cascade > 2 ? "flightPin" : "terracePin")
                    : side == 0 ? "bedKeep" : "bedPin");
        else if (!saved.getAsBoolean()) hint = label("savePath");
        else if (sheet && bill == null && CampusPaneReview.fixtureMarked(wall)) hint = label("paneRescan");
        else if (!ready()) hint = deck("margin");
        else if (bill == null) hint = deck("unverified");
        else if (bill.issue != Issue.CLEAR) hint = CampusDeckView.problem(bill.issue);
        else hint = deck(bill.missing.isEmpty() ? "complete" : canLeave.getAsBoolean() ? "manual" : "local");
        line(hint, 141, reason != null || bill != null && bill.issue != Issue.CLEAR ? Scada.WARN : Scada.TEXT);
        Point next = bill == null ? null : wall.bed.selected(wall, bill, false);
        if (sheet && next != null) {
            String sector = sectorName(next);
            int pending = 0;
            if (terraceMode) for (Point point : bill.missing) if (sectorName(point).equals(sector)) pending++;
            String target = sector + (terraceMode ? "  +" + pending : "")
                + "   "
                + (next.stair() ? label("stairs") + " " + label(next.target == Cell.STEPS_SOUTH ? "south" : "northView")
                    : I18n.format("gtie.plan." + WorkshopBay.key(next.target)));
            line(target, 128, Scada.ACTION);
            Scada.text(next.pos.x + " / " + next.pos.y + " / " + next.pos.z, 3, 159, Scada.TEXT);
        } else if (walk != null) {
            int x = layout.plan.west + shown.x + (int) Math.floor(walk.x());
            int z = layout.plan.north + shown.z + (int) Math.floor(walk.z());
            String feet = Double.toString(shown.y + 1 + walk.rise());
            Scada.text(
                Scada.fit(CampusPlan.label(layout.plan.sector(x, z)) + "   " + x + " / " + feet + " / " + z, 191),
                3,
                159,
                Scada.TEXT);
        } else if (terraceMode && shown.roomData().terrace != 0) {
            Part footprint = CampusTerrace.footprint(shown);
            int x = layout.plan.west + footprint.x, z = layout.plan.north + footprint.z;
            if (shown != preview && originalSectors == null)
                originalSectors = new CampusTerrace(shown).sectors(layout.plan, shown);
            String area = shown == preview ? sectors : originalSectors;
            String address = "X " + x + "   Y " + (room.y + 1) + "   Z " + z;
            if (Scada.width(area + "   " + address) > 191) {
                line(area, 121, Scada.MUTED);
                Scada.text(address, 3, 159, Scada.TEXT);
            } else Scada.text(area + "   " + address, 3, 159, Scada.TEXT);
        } else if (selected != 0 && !terraceMode) {
            int x = layout.plan.west + room.x + bed.left, z = layout.plan.north + room.z + bed.row;
            int a = layout.plan.sector(x, z), b = layout.plan.sector(x + bed.span - 1, z);
            String sectors = CampusPlan.label(a) + (a == b ? "" : "–" + CampusPlan.label(b));
            String coordinates = "X " + x + "   Y " + (room.y + 1) + "   Z " + z;
            if (Scada.width(sectors + "   " + coordinates) > 191) {
                line(sectors, 121, Scada.MUTED);
                Scada.text(coordinates, 3, 159, Scada.MUTED);
            } else Scada.text(sectors + "   " + coordinates, 3, 159, Scada.MUTED);
        }
    }
}
