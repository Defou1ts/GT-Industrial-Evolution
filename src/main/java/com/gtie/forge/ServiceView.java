package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusApproach.Patch;
import com.gtie.forge.CampusFeed.Material;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusRunSheet.Tally;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Central workshop overview and a bounded plan detail. North is up in both panes. */
@SideOnly(Side.CLIENT)
final class ServiceView {

    private static final Map STREET = new Map(24, 48, 1, 96, 0);
    private final List<Part> markers = new ArrayList<>();
    CampusService service;
    private CampusService downstairs;
    private CampusModelView host;
    private CampusFeed feed;
    private boolean follow, comparing;
    private CampusRunSheet ledger;
    private CampusFloorBill table;
    private CampusDeckMap deckMap;
    private CampusRoomMap roomMap;
    private boolean totals;
    private int storeyBand;
    private CampusFloorBill offered, breakdown;
    private final List<Integer> alternatives = new ArrayList<>();
    private CampusFeed tableFeed;
    private List<Integer> scopes;
    private int scope, zone;
    private CampusFeed crossingFeed;
    private int firstPair, followingPair, fromPart;
    private CampusFloorBill.Count amounts;
    private Pos onward;
    private List<Patch> patches;
    private int patch;
    private ServiceScene scene;
    private GalleryRenderer renderer;

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean open() {
        return service != null;
    }

    void show(CampusWalk walk) {
        follow = false;
        service = new CampusService(walk.layout, walk.level, walk.entry);
        walk.layout.markers(markers, 0);
    }

    void resume(CampusFeed run) {
        follow = true;
        comparing = true;
        service = run.service;
        feed = run;
        service.layout.markers(markers, 0);
    }

    void show(CampusAvenue source) {
        follow = true;
        service = new CampusService(source.layout, source.current());
        source.layout.markers(markers, 0);
    }

    private boolean street() {
        return service != null && service.approach != null;
    }

    boolean close() {
        overhead();
        comparing = false;
        markers.clear();
        service = downstairs = null;
        return true;
    }

    private void overhead() {
        ledger = null;
        table = null;
        deckMap = null;
        roomMap = null;
        crossingFeed = null;
        offered = null;
        totals = false;
        storeyBand = 0;
        tableFeed = null;
        patches = null;
        feed = null;
        scene = null;
        renderer = null;
    }

    private boolean go(int i) {
        patches = null;
        follow = true;
        if (!service.route.jump(i)) return false;
        if (scene != null) {
            if (ServiceScene.onFloor(service.route)) scene.update();
            else overhead();
        }
        return true;
    }

    boolean pick(double x, double y) {
        if (readyFloor() && roomMap != null && idle()) {
            int hit = roomMap.pick(x, y);
            if (hit < 0) return false;
            Pos p = table.points.get(hit);
            int sector = table.plan.sector(p.x, p.z);
            if (table.pair != null) selectZone(table.pair.zone(table.plan, p), sector);
            else selectScope(scopes.indexOf(sector));
            roomMap.mark = hit;
            return true;
        }
        if (pairOpen() && readyFloor() && deckMap != null && idle()) {
            int hit = deckMap.pick(x, y);
            if (hit < 0) return false;
            Pos p = table.points.get(hit);
            selectZone(table.pair.zone(table.plan, p), table.plan.sector(p.x, p.z));
            deckMap.mark = hit;
            return true;
        }
        if (!street() || feed != null || scene != null || y < 16 || y >= 112) return false;
        if (climbing() && x >= 103 && x < 196) {
            int last = service.route.path.size() - 1;
            return last >= 0 && go((int) Math.round((x - 103) * last / 92.0));
        }
        int left = comparing && x >= 100 ? 100 : 0;
        if (x < left || x >= left + 96) return false;
        Route r = comparing ? service.option(left == 0 ? Entry.D6 : Entry.F6) : service.route;
        int hit = r.nearest(STREET.x + x - left, STREET.z + y - 16);
        if (hit < 0) return false;
        if (!climbing()) service.choose(r.entry);
        comparing = false;
        go(hit);
        return true;
    }

    private boolean toggleEye() {
        patches = null;
        Route r = service.route;
        if (scene != null) overhead();
        else {
            if (r.cover < 0) return false;
            if (!ServiceScene.onFloor(r)) go(r.firstFloorStep());
            follow = true;
            scene = new ServiceScene(service);
            scene.update();
            renderer = new GalleryRenderer(scene);
        }
        return true;
    }

    private boolean climbing() {
        return downstairs != null;
    }

    private boolean canClimb() {
        return street() && !climbing()
            && service.approach.pinned()
            && CampusAscent.supported(service.layout, CampusAscent.level(service.layout));
    }

    private boolean climb(Entry entry) {
        CampusService next = service.climb(CampusAscent.level(service.layout), entry);
        if (next == null) return false;
        boolean eye = scene != null;
        overhead();
        if (!climbing()) downstairs = service;
        service = next;
        follow = true;
        if (eye && service.route.cover >= 0) toggleEye();
        return true;
    }

    private boolean back() {
        if (!climbing()) return close();
        overhead();
        service = downstairs;
        downstairs = null;
        follow = true;
        return true;
    }

    private boolean checkStairs(boolean down) {
        CampusPassageSync sync = host.passage();
        if (sync == null || sync.busy()) return false;
        service.route.inspectDown = down;
        return sync.request(service, service.route);
    }

    private void stairButtons(ModularPanel panel, GalleryView gallery) {
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                d < 0 ? 80 : 142,
                193,
                60,
                () -> d < 0 ? "< " + label("landing") : label("landing") + " >",
                () -> service.route.landing(d) >= 0,
                () -> go(service.route.landing(d)),
                this::climbing);
            host.viewButton(
                panel,
                206,
                d > 0 ? 54 : 74,
                96,
                () -> label(d > 0 ? "checkUp" : "checkDown"),
                () -> idle() && CampusPassage.anchored(service, service.route),
                () -> checkStairs(d < 0),
                this::climbing);
        }
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> label("toStop"),
            () -> service.route.inspection != null && service.route.inspection.point != null,
            () -> go(service.route.inspection.step),
            this::climbing);
        host.viewButton(
            panel,
            206,
            174,
            96,
            () -> label("walk") + " >",
            () -> service.route.arrived() && service.route.index == service.route.path.size() - 1
                && (service.route.inspection == null || service.route.inspection.state != State.BLOCKED),
            () -> {
                CampusService rise = service;
                close();
                gallery.fromAscent(rise);
                return true;
            },
            this::climbing);
    }

    void attach(CampusModelView host, ModularPanel panel, GalleryView gallery) {
        this.host = host;
        stairButtons(panel, gallery);
        BooleanSupplier machine = () -> service.target() != null;
        host.viewButton(
            panel,
            87,
            2,
            49,
            () -> label(climbing() ? "service" : street() ? "street" : "walk"),
            () -> true,
            this::back,
            this::open);
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> service.route.entry == Entry.D6 ? "D6  >  F6" : "F6  >  D6",
            () -> true,
            () -> {
                Entry next = service.route.entry == Entry.D6 ? Entry.F6 : Entry.D6;
                if (climbing()) return climb(next);
                overhead();
                service.choose(next);
                return true;
            },
            () -> open() && !comparing);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> "GT  " + (machine.getAsBoolean() ? service.selected + 1 : 0) + "/" + service.machines.size() + "  >",
            () -> service.machines.size() > 1,
            () -> {
                overhead();
                service.next(1);
                follow = false;
                return true;
            },
            () -> open() && !climbing() && (feed == null || feed.shaft == null && feed.port < 0));
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> machine.getAsBoolean() ? face() + " >" : label("port"),
            machine,
            () -> {
                overhead();
                service.switchFace();
                follow = false;
                return true;
            },
            () -> open() && !climbing() && feed == null);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> label(climbing() ? "toStart" : "hatch"),
            () -> climbing() ? service.route.bottom >= 0 && service.route.index != service.route.bottom
                : service.route.cover >= 0 && service.route.index != service.route.cover,
            () -> go(climbing() ? service.route.bottom : service.route.cover),
            () -> open() && !comparing);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> climbing() ? service.route.exit()
                .name() + "  " + label("walk") : label("toMachine"),
            () -> (climbing() ? service.route.arrived() : service.route.reached)
                && service.route.index < service.route.path.size() - 1,
            () -> go(service.route.path.size() - 1),
            () -> open() && !comparing);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(street() ? "toThreshold" : "toStart"),
            () -> service.route.index > 0,
            () -> go(0),
            () -> open() && !comparing);
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> "GT  " + I18n.format("gtie.capacity.open"),
            () -> machine.getAsBoolean() && host.capacity()
                .available(),
            () -> host.capacity()
                .inspect(service),
            () -> open() && !climbing() && feed == null);
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> label(scene == null ? "eyeView" : "pathMap"),
            () -> service.route.cover >= 0,
            this::toggleEye,
            () -> open() && !comparing);
        host.viewButton(panel, 206, 174, 96, () -> label(comparing ? "pathMap" : "comparePaths"), () -> true, () -> {
            overhead();
            comparing = !comparing;
            return true;
        }, () -> street() && !climbing() && (feed == null || feed.shaft == null));
        host.viewButton(
            panel,
            206,
            174,
            64,
            () -> I18n.format("gtie.cable.show") + " " + (feed.focusEast ? "B" : "A"),
            () -> host.passage() != null && host.passage()
                .canProject(feed),
            () -> {
                CampusFeed selected = feed;
                return host.passage()
                    .project(selected, false, () -> feed == selected && comparing && open());
            },
            () -> feed != null && feed.shaft != null && !floorOpen());
        host.viewButton(
            panel,
            272,
            174,
            30,
            () -> CampusPlan.label(feed.sector()),
            () -> feed.sectorNeed() > 0 && host.passage() != null
                && host.passage()
                    .canProject(feed),
            () -> {
                CampusFeed selected = feed;
                return host.passage()
                    .project(selected, true, () -> feed == selected && comparing && open());
            },
            () -> feed != null && feed.shaft != null && !floorOpen());
        feedButtons(host, panel, gallery);
        for (Entry entry : new Entry[] { Entry.D6, Entry.F6 }) {
            host.viewButton(
                panel,
                206,
                entry == Entry.D6 ? 94 : 114,
                96,
                () -> label("checkPath") + " " + entry.name(),
                () -> host.passage() != null && !host.passage()
                    .busy() && CampusPassage.anchored(service, service.option(entry)),
                () -> host.passage() != null && host.passage()
                    .request(service, service.option(entry)),
                () -> comparing && feed == null);
            host.viewButton(
                panel,
                entry == Entry.D6 ? 6 : 104,
                193,
                96,
                () -> detourLabel(service.option(entry)),
                () -> host.passage() != null && !host.passage()
                    .busy() && !service.option(entry).noDetour,
                () -> detour(entry),
                () -> comparing && feed == null
                    && (service.option(entry).direct != null || service.option(entry)
                        .canDetour()));
            host.viewButton(panel, entry == Entry.D6 ? 6 : 104, 174, 96, () -> entry.name() + "  >", () -> true, () -> {
                service.choose(entry);
                comparing = false;
                follow = true;
                Result result = service.route.inspection;
                if (result != null && result.step >= 0) go(result.step);
                return true;
            }, () -> comparing && feed == null);
        }
        BooleanSupplier navigation = () -> street() && scene == null && !comparing && !climbing();
        host.viewButton(
            panel,
            104,
            174,
            48,
            () -> label(patches == null ? "firstGap" : "nextScan"),
            () -> service.route.cover >= 0 && service.route.firstGap() >= 0,
            this::nextScan,
            navigation);
        host.viewButton(
            panel,
            154,
            174,
            48,
            () -> label("nextSector"),
            () -> service.route.nextSector() >= 0,
            () -> go(service.route.nextSector()),
            navigation);
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(panel, d < 0 ? 104 : 154, 174, 48, () -> d < 0 ? "< 90°" : "90° >", () -> true, () -> {
                scene.heading = Math.floorMod(scene.heading + d, 4);
                return true;
            }, () -> scene != null);
            host.viewButton(
                panel,
                d < 0 ? 6 : 43,
                193,
                35,
                () -> d < 0 ? "-1" : "+1",
                () -> d < 0 ? service.route.index > 0 : service.route.index + 1 < service.route.path.size(),
                () -> go(service.route.index + d),
                () -> open() && !comparing);
        }
        BooleanSupplier focus = () -> machine.getAsBoolean() && service.route.current() != null;
        host.viewButton(
            panel,
            80,
            193,
            122,
            () -> label(follow ? "focusGT" : "followStep"),
            focus,
            this::toggleFocus,
            () -> open() && !comparing && !climbing() && !canClimb());
        BooleanSupplier offer = () -> !comparing && canClimb();
        host.viewButton(panel, 80, 193, 54, () -> follow ? "GT" : label("step"), focus, this::toggleFocus, offer);
        host.viewButton(panel, 136, 193, 66, () -> label("climb"), () -> true, () -> climb(service.route.entry), offer);
    }

    private boolean toggleFocus() {
        overhead();
        follow = !follow;
        return true;
    }

    private String winner() {
        int best = feed.best();
        if (best < 0) return "";
        if (feed.shaft != null) {
            Integer delta = feed.difference();
            String saving = feed.supply != null && delta != null && delta != 0 ? " -" + Math.abs(delta) : "";
            return label("feedBest") + (best == 0 ? " A" : " B") + saving;
        }
        boolean z = best < 2 ? feed.zFirst : !feed.zFirst;
        return label("feedBest") + (best % 2 == 0 ? " D6 " : " F6 ") + (z ? "Z>X" : "X>Z");
    }

    private String portLabel() {
        if (!CampusFeed.hasPorts(service)) return label("meScan");
        if (service.ports.size() > 1) return label("allPorts");
        Machine first = service.ports.get(0);
        return label(CampusFeed.portType(first.code).label);
    }

    private void feedButtons(CampusModelView host, ModularPanel panel, GalleryView gallery) {
        BooleanSupplier trunk = () -> feed != null && feed.shaft != null;
        BooleanSupplier local = () -> feed != null && feed.shaft == null;
        BooleanSupplier power = () -> trunk.getAsBoolean() && feed.material == Material.MV;
        BooleanSupplier roomOffer = () -> pairOpen()
            || (showingLedger() || floorOpen()) && feed.service.approach.room.height >= 4;
        BooleanSupplier crossing = () -> pairOpen() || showingLedger() && firstPair() >= 0;
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label("pairBill"),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, firstPair()),
            () -> !pairOpen() && crossing.getAsBoolean());
        storeyButtons(panel);
        host.viewButton(
            panel,
            226,
            174,
            75,
            () -> JointView.label("link") + " >",
            this::idle,
            () -> gallery.showPairs(feed.floorBill().pair.toGallery(feed.service, feed.shaft.east ? 1 : 0)),
            () -> combinedSummary() && feed.floorBill().pair.fourth != null
                && !offer(2)
                && CampusAscent.supported(feed.service.layout, CampusAscent.level(feed.service.layout)));
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label(trunk.getAsBoolean() ? "toBranches" : feed == null ? "mvBranch" : "airCheck"),
            () -> true,
            () -> {
                if (feed != null && feed.shaft != null) {
                    feed = feed.local();
                    return true;
                }
                feed = feed == null ? new CampusFeed(service, false) : null;
                return true;
            },
            () -> comparing && !crossing.getAsBoolean() && (feed != null || CampusFeed.available(service)));
        host.viewButton(panel, 206, 134, 96, this::portLabel, () -> CampusFeed.hasPorts(service), () -> {
            feed = CampusFeed.toPort(service, false, 0);
            return feed != null;
        }, () -> comparing && feed == null);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> feed.material.symbol + " " + (feed.port + 1) + "/" + service.ports.size() + " >",
            () -> service.ports.size() > 1,
            () -> {
                int next = (feed.port + 1) % service.ports.size();
                feed = CampusFeed.toPort(service, feed.zFirst, next);
                return feed != null;
            },
            () -> local.getAsBoolean() && feed.port >= 0);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> feed.shaft.east ? "F6  >  D6" : "D6  >  F6",
            () -> canLink(!feed.shaft.east),
            () -> link(!feed.shaft.east),
            () -> trunk.getAsBoolean() && !power.getAsBoolean() && !shellOpen());
        host.viewButton(panel, 206, 54, 60, () -> {
            if (feed.supply == null) return service.supplies()
                .isEmpty() ? label("scanMV") : label("sourceMV");
            return "MV " + (feed.sourceIndex + 1) + (feed.supply.up ? " ^" : " v") + " >";
        },
            () -> !service.supplies()
                .isEmpty(),
            () -> {
                int next = feed.sourceIndex + 1;
                feed = feed.connect(
                    next == service.supplies()
                        .size() ? -1 : next,
                    false);
                return true;
            },
            () -> power.getAsBoolean() && !shellOpen());
        host.viewButton(
            panel,
            268,
            54,
            34,
            () -> feed.shaft.east ? "> D6" : "> F6",
            () -> canLink(!feed.shaft.east),
            () -> link(!feed.shaft.east),
            () -> power.getAsBoolean() && !shellOpen());
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(feed.spareLane() ? "mainLane" : "spareLane"),
            () -> true,
            () -> feed.switchLane(),
            () -> trunk.getAsBoolean() && !roomOffer.getAsBoolean());
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(
                storeyOpen() ? "pairBill" : hasOtherPair() ? "otherPair" : shellOpen() ? "frontBill" : "wholeBill"),
            this::idle,
            () -> host.passage()
                .quoteFloor(
                    feed,
                    storeyOpen() ? CampusStorey.primary(feed.floorBill().part)
                        : hasOtherPair() ? followingPair : shellOpen() ? CampusFloorBill.FRONT : CampusFloorBill.WHOLE),
            () -> roomOffer.getAsBoolean() && nextStage() < 0 && !combinedSummary());
        sectionButtons(panel);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label("sharedRun") + " " + feed.shared + " >",
            () -> feed.shared > 0,
            () -> feed.nextShared(),
            local);
        host.viewButton(panel, 206, 114, 96, this::winner, () -> true, () -> {
            int best = feed.best();
            if (best < 0) return false;
            if (best >= 2) feed = feed.turn();
            feed.focus(best % 2 == 1, false);
            feed.cursor = -1;
            return true;
        }, () -> feed != null && feed.best() >= 0 && !showingLedger() && !floorOpen());
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> label("roomBill"),
            () -> host.passage() != null && !host.passage()
                .busy(),
            () -> host.passage()
                .quoteFloor(feed, CampusFloorBill.FRONT),
            () -> showingLedger() || floorOpen() && !shellOpen());
        host.viewButton(
            panel,
            206,
            174,
            96,
            () -> label(shellOpen() ? "sectionShow" : "roomShow"),
            this::canBuild,
            () -> {
                CampusFeed selected = feed;
                int index = scope, selectedZone = zone;
                CampusRoomMap slice = roomMap;
                int row = slice == null ? -1 : slice.y;
                return host.passage()
                    .build(
                        selected,
                        scopes.get(index),
                        selectedZone,
                        row,
                        () -> feed == selected && scope == index
                            && zone == selectedZone
                            && open()
                            && comparing
                            && roomMap == slice
                            && (slice == null || slice.y == row));
            },
            () -> floorOpen() && !overview());
        host.viewButton(panel, 6, 174, 64, () -> label("runBill"), this::idle, () -> {
            ledger = feed.sheet();
            feed.floorBill = null;
            tableFeed = null;
            return true;
        }, this::floorOpen);
        for (int delta : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                delta < 0 ? 72 : 176,
                174,
                26,
                () -> delta < 0 ? "<" : ">",
                () -> readyFloor() && idle(),
                () -> {
                    selectScope(Math.floorMod(scope + delta, scopes.size()));
                    return true;
                },
                () -> floorOpen() && !overview());
        }
        host.viewButton(panel, 100, 174, 74, this::scopeLabel, () -> readyFloor() && scope != 0 && idle(), () -> {
            selectScope(0);
            return true;
        }, () -> floorOpen() && !overview());
        host.viewButton(panel, 206, 74, 96, () -> {
            if (feed.supply != null) return feed.swap ? "A Z>X   B X>Z" : "A X>Z   B Z>X";
            return feed.zFirst ? "Z > X   |   Y+" : "X > Z   |   Y+";
        }, () -> true, () -> {
            feed = feed.supply == null ? feed.turn() : feed.connect(feed.sourceIndex, !feed.swap);
            return true;
        }, () -> feed != null && !shellOpen());
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> label(trunk.getAsBoolean() ? "checkPair" : "checkFour"),
            () -> !feed.exhausted() && host.passage() != null
                && !host.passage()
                    .busy(),
            () -> host.passage() != null && host.passage()
                .quote(feed),
            () -> feed != null && !shellOpen());
        BooleanSupplier path = () -> trunk.getAsBoolean() && !floorOpen();
        for (boolean east : new boolean[] { false, true }) {
            int left = east ? 106 : 6;
            host.viewButton(panel, left, 174, 39, () -> east ? "F6 >" : "D6 >", () -> true, () -> {
                feed.focus(east, true);
                feed.cursor = -1;
                return true;
            }, local);
            host.viewButton(
                panel,
                left + 41,
                174,
                55,
                () -> label(canLink(east) ? "shaft" : "noShaft"),
                () -> canLink(east),
                () -> link(east),
                local);
            host.viewButton(panel, east ? 184 : 164, 174, 18, () -> east ? "B" : "A", () -> true, () -> {
                feed.focus(east, true);
                return true;
            }, path);
        }
        host.viewButton(panel, 6, 174, 18, () -> "<", () -> feed.step() > 0, () -> feed.advance(-1), path);
        host.viewButton(
            panel,
            26,
            174,
            18,
            () -> ">",
            () -> feed.step() + 1 < feed.lane()
                .size(),
            () -> feed.advance(1),
            path);
        host.viewButton(
            panel,
            46,
            174,
            32,
            () -> label("turnRun"),
            () -> feed.step() + 1 < feed.lane()
                .size(),
            () -> feed.junction(),
            path);
        host.viewButton(panel, 80, 174, 46, () -> {
            int need = feed.sectorNeed();
            return CampusPlan.label(feed.sector()) + (need < 0 ? " ?" : " +" + need + ">");
        }, this::hasNextSector, () -> feed.nextSector(), path);
        host.viewButton(
            panel,
            128,
            174,
            34,
            () -> label(showingLedger() ? "runMaps" : "runBill"),
            () -> feed.sheet() != null,
            () -> {
                ledger = showingLedger() ? null : feed.sheet();
                return true;
            },
            path);
        for (Phase phase : Phase.values()) {
            if (phase == Phase.ALL) continue;
            host.viewButton(
                panel,
                6,
                49 + (phase.ordinal() - 1) * 19,
                86,
                () -> I18n.format(phase.key),
                () -> ledger.sectors[feed.sector()].needed[phase.ordinal()] > 0 && host.passage() != null
                    && host.passage()
                        .canProject(feed),
                () -> {
                    CampusFeed selected = feed;
                    CampusRunSheet quoted = ledger;
                    return host.passage()
                        .project(
                            selected,
                            true,
                            phase,
                            () -> feed == selected && comparing && open() && ledger == quoted);
                },
                this::showingLedger);
        }
    }

    private boolean hasNextSector() {
        CampusRunSheet sheet = feed.sheet();
        if (sheet == null) return false;
        int next = sheet.next(feed.sector());
        return next >= 0 && next != feed.step();
    }

    private boolean showingLedger() {
        return !floorOpen() && ledger != null && open() && comparing && feed != null && ledger == feed.sheet();
    }

    private boolean canLink(boolean east) {
        return CampusShaft.find(service, feed.material, east) != null;
    }

    private boolean link(boolean east) {
        CampusFeed run = feed.link(east);
        if (run == null) return false;
        feed = run;
        return true;
    }

    private static String detourLabel(Route r) {
        if (r.noDetour) return label("noDetour");
        return label(r.direct != null ? "directPath" : "detour") + " " + r.entry.name();
    }

    private boolean detour(Entry entry) {
        CampusPassageSync sync = host.passage();
        if (sync == null || sync.busy() || !service.detour(entry)) return false;
        Route route = service.option(entry);
        if (route.direct == null || sync.request(service, route)) return true;
        service.detour(entry);
        return false;
    }

    private boolean nextScan() {
        if (patches == null) {
            patches = CampusApproach.patches(service.route, service.layout.plan);
            if (patches.isEmpty()) {
                patches = null;
                return false;
            }
            patch = 0;
        } else if (++patch == patches.size()) {
            patches = null;
            return true;
        }
        service.route.jump(patches.get(patch).first);
        follow = true;
        return true;
    }

    private String face() {
        return label(service.outlet ? "outFace" : "panelFace") + " " + MachineFaces.axis(service.face());
    }

    private static final class Map {

        final int x, z, scale, size, left;

        Map(int x, int z, int scale, int size, int left) {
            this.x = x;
            this.z = z;
            this.scale = scale;
            this.size = size;
            this.left = left;
        }

        void fill(int a, int b, int w, int d, int color) {
            int x0 = Math.max(a, x), z0 = Math.max(b, z);
            int width = Math.min(a + w, x + size) - x0, depth = Math.min(b + d, z + size) - z0;
            if (width > 0 && depth > 0)
                GuiDraw.drawRect(left + (x0 - x) * scale, 16 + (z0 - z) * scale, width * scale, depth * scale, color);
        }

        void mark(Part p, int color) {
            fill(p.x, p.z, p.width, p.depth, color);
        }
    }

    private void drawMap(Map map, boolean detail, Route r) {
        CampusLayout layout = service.layout;
        map.fill(map.x, map.z, map.size, map.size, Scada.CANVAS);
        map.fill(48, 48, 48, street() ? 96 : 48, Scada.SURFACE);
        map.fill(60, 60, 24, 24, Scada.CANVAS);
        for (Part p : layout.parts) if (p.level == 0 && (p.district == 4 || street() && p.district == 7)) {
            if (p.kind == Kind.POND) map.mark(p, 0xff275c80);
            if (p.room() || p.kind == Kind.CORE || p.kind == Kind.RISER) map.mark(p, 0xff355763);
            if (p.kind == Kind.WAY || p.kind == Kind.WALK) map.mark(p, 0xff23444d);
        }
        Survey s = layout.page;
        int ox = s.origin.x - layout.plan.west, oz = s.origin.z - layout.plan.north;
        if (detail) {
            int y = service.floor + 1 - s.origin.y;
            if (y >= 0 && y < s.height) {
                for (int z = Math.max(0, map.z - oz); z < Math.min(s.depth, map.z + map.size - oz); z++)
                    for (int x = Math.max(0, map.x - ox); x < Math.min(s.width, map.x + map.size - ox); x++) {
                        Cell c = s.at(x, y, z);
                        int color = c == Cell.AIR ? 0xff375a5e
                            : CampusLayout.protectedCell(c) ? 0xff925b56 : 0xff6a7072;
                        map.fill(ox + x, oz + z, 1, 1, color);
                    }
            }
        }
        if (street()) map.mark(service.approach.room, 0xff467787);
        for (int i = 48; i <= (street() ? 144 : 96); i += 16) {
            int x = i - map.x, z = i - map.z;
            int pixels = map.size * map.scale;
            if (x >= 0 && x < map.size) GuiDraw.drawRect(map.left + x * map.scale, 16, 1, pixels, Scada.RULE);
            if (z >= 0 && z < map.size) GuiDraw.drawRect(map.left, 16 + z * map.scale, pixels, 1, Scada.RULE);
        }
        for (Part p : markers) map.mark(p, p.kind == Kind.LOCK ? 0xffb27a57 : 0xff976057);
        for (Step step : r.path) map.mark(step.part, step.unknown ? Scada.WARN : Scada.ACTION);
        if (r.cover >= 0) map.mark(r.hatch, Scada.INCOMING);
        for (Machine m : service.machines) map.fill(m.x, m.z, 1, 1, Scada.MUTED);
        Machine m = service.target();
        if (m != null) {
            ForgeDirection d = service.face();
            if (d.offsetY == 0) map.fill(
                m.x + d.offsetX,
                m.z + d.offsetZ,
                1,
                1,
                r.faceBlocked ? Scada.BLOCKED : r.faceMissing || !r.reached ? Scada.WARN : Scada.GOOD);
            map.fill(m.x, m.z, 1, 1, 0xff36cafd);
        }
        if (r.stop != null) map.mark(r.stop, Scada.BLOCKED);
        if (r.current() != null) map.mark(r.current(), Scada.TEXT);
        if (r.direct != null) {
            Pos avoided = r.direct.inspection.point;
            map.fill(avoided.x - layout.plan.west, avoided.z - layout.plan.north, 1, 1, Scada.BLOCKED);
        }
        Result result = r.inspection;
        if (result != null && result.point != null) {
            int x = result.point.x - layout.plan.west, z = result.point.z - layout.plan.north;
            map.fill(x, z, 1, 1, resultColor(result));
        }
    }

    private static void center(String value, int y, int color) {
        String fit = Scada.fit(value, 94);
        Scada.text(fit, 248 - Scada.width(fit) / 2, y, color);
    }

    private String position(int x, int y, int z) {
        return "X " + (service.layout.plan.west + x) + "  Y " + y + "  Z " + (service.layout.plan.north + z);
    }

    private int color(Route r) {
        if (r.issue != null && !"scanShop".equals(r.issue)) return Scada.BLOCKED;
        return r.tentative() || !r.reached ? Scada.WARN : Scada.GOOD;
    }

    private void compare(Entry entry, int left) {
        Route r = service.option(entry);
        drawMap(new Map(STREET.x, STREET.z, STREET.scale, STREET.size, left), false, r);
        Scada.text(
            entry.name() + (r.direct == null ? "   " : " + ")
                + (r.cover < 0 ? "×" : r.reached ? "> GT" : "> " + label("hatch")),
            left + 2,
            3,
            color(r));
        String steps = Integer.toString(r.path.size());
        String gaps = Integer.toString(r.missing);
        Scada.text(Scada.fit(label("moves"), 88 - Scada.width(steps)), left + 2, 116, Scada.MUTED);
        Scada.text(steps, left + 92 - Scada.width(steps), 116, Scada.TEXT);
        Scada.text(Scada.fit(label("unseen"), 88 - Scada.width(gaps)), left + 2, 129, Scada.MUTED);
        Scada.text(gaps, left + 92 - Scada.width(gaps), 129, r.missing > 0 ? Scada.WARN : Scada.TEXT);
        String state = color(r) == Scada.BLOCKED ? "blocked" : r.tentative() ? "preview" : "seenGap";
        Result result = r.inspection;
        if (result == null) Scada.text(Scada.fit(label(state), 94), left + 2, 142, color(r));
        else Scada.text(Scada.fit(resultText(result), 94), left + 2, 142, resultColor(result));
    }

    private static int resultColor(Result result) {
        return result.state == State.CLEAR ? Scada.GOOD : result.state == State.BLOCKED ? Scada.BLOCKED : Scada.WARN;
    }

    private static String resultText(Result result) {
        if (result.state == State.CLEAR) return label("airClear");
        if (result.state == State.BLOCKED) return label("airBlocked");
        return label(result.state == State.GAP ? "airGap" : "airStale");
    }

    private void drawInspection(Route r, Result result) {
        int color = resultColor(result);
        if (scene == null) Scada.text(label("airSnapshot"), 2, 116, Scada.MUTED);
        Scada.text(
            (r.direct == null ? "" : label("detour") + " ") + r.entry.name() + "   " + resultText(result),
            2,
            129,
            color);
        if (result.point != null) coordinate("!", result.point, 142, color);
        else Scada.text(label(result.state == State.CLEAR ? "airOnly" : "scanAgain"), 2, 142, Scada.INCOMING);
    }

    private void drawScan(Route r) {
        Patch strip = patches.get(patch);
        Pos gap = r.gap();
        CampusPlan plan = service.layout.plan;
        // Like the path itself, pass plan coordinates to the overview for clipping and projection.
        int x = strip.from.x - plan.west, z = strip.from.z - plan.north;
        int width = strip.to.x - strip.from.x + 1, depth = strip.to.z - strip.from.z + 1;
        STREET.fill(x - 1, z - 1, width + 2, 1, Scada.INCOMING);
        STREET.fill(x - 1, z + depth, width + 2, 1, Scada.INCOMING);
        STREET.fill(x - 1, z, 1, depth, Scada.INCOMING);
        STREET.fill(x + width, z, 1, depth, Scada.INCOMING);
        center(label("scanArea") + " " + (patch + 1) + "/" + patches.size(), 4, Scada.INCOMING);
        Scada.text(Scada.fit(width + " × 3 × " + depth, 92), 104, 3, Scada.TEXT);
        coordinate("? " + CampusPlan.label(plan.sector(gap.x, gap.z)), gap, 116, Scada.WARN);
        coordinate("A", strip.from, 129, Scada.INCOMING);
        coordinate("B", strip.to, 142, Scada.INCOMING);
    }

    private static void coordinate(String prefix, Pos point, int y, int color) {
        Scada.text(Scada.fit(prefix + "  " + point.x + " / " + point.y + " / " + point.z, 192), 2, y, color);
    }

    private void feedBranch(CampusFeed.Branch branch, int left, String hatch, CampusFeed.Bill bill) {
        CampusPlan plan = service.layout.plan;
        boolean shaft = feed.shaft != null;
        int sector = shaft ? plan.sector(feed.here().x, feed.here().z) : -1;
        Map map = shaft ? new Map(plan.x(sector) - plan.west, plan.z(sector) - plan.north, 6, 16, left)
            : new Map(48, 48, 2, 48, left);
        map.fill(48, 48, 48, 48, Scada.SURFACE);
        for (int i = 48; i < 96; i += 16) {
            map.fill(i, 48, 1, 48, Scada.RULE);
            map.fill(48, i, 48, 1, Scada.RULE);
        }
        for (Part p : markers) map.mark(p, Scada.MUTED);
        for (Pos point : branch.spare) map.fill(point.x - plan.west, point.z - plan.north, 1, 1, Scada.INCOMING);
        for (Pos point : branch.cells) map.fill(point.x - plan.west, point.z - plan.north, 1, 1, Scada.ACTION);
        Pos start = branch.cells.get(0);
        int r = shaft ? 0 : 1;
        map.fill(start.x - plan.west - r, start.z - plan.north - r, 1 + 2 * r, 1 + 2 * r, Scada.INCOMING);
        Machine m = feed.target;
        map.fill(m.x - r, m.z - r, 1 + 2 * r, 1 + 2 * r, Scada.TEXT);
        Pos common = feed.common();
        if (common != null) map.fill(common.x - plan.west - 1, common.z - plan.north - 1, 3, 3, Scada.WARN);
        if (shaft && branch == feed.selected()) {
            Pos p = feed.here();
            map.fill(p.x - plan.west, p.z - plan.north, 1, 1, Scada.WARN);
        }
        String material = " × " + feed.material.symbol;
        if (shaft) hatch = (left == 0 ? "A " : "B ") + CampusPlan.label(sector);
        Scada.text(hatch + "   " + branch.cells.size() + material, left + 2, 3, Scada.TEXT);
        if (bill == null) {
            Scada.text(label("preview"), left + 2, 116, Scada.WARN);
            return;
        }
        if (bill.state != CampusFeed.State.CLEAR) {
            if (bill.index >= 0) {
                Pos p = branch.point(bill.index);
                map.fill(p.x - plan.west - r, p.z - plan.north - r, 1 + 2 * r, 1 + 2 * r, Scada.BLOCKED);
            }
            String key;
            switch (bill.state) {
                case GAP:
                    key = "airGap";
                    break;
                case BLOCKED:
                    key = "airBlocked";
                    break;
                case RESERVED:
                    key = "mvReserved";
                    break;
                case SPARE:
                    key = "spareBusy";
                    break;
                case DISCONNECTED:
                    key = "pipeGap";
                    break;
                case BRANCH:
                    key = "mvTee";
                    break;
                default:
                    key = "airStale";
            }
            Scada.text(label(key), left + 2, 116, bill.state == CampusFeed.State.GAP ? Scada.WARN : Scada.BLOCKED);
            return;
        }
        count(left, 116, "mvInstalled", bill.installed, Scada.TEXT);
        count(left, 129, "mvMissing", branch.cells.size() - bill.installed, Scada.ACTION);
        count(left, 142, "mvRepairs", bill.repairs, bill.repairs == 0 ? Scada.TEXT : Scada.WARN);
    }

    private static void count(int left, int y, String key, int n, int color) {
        Scada.text(label(key), left + 2, y, Scada.MUTED);
        String number = Integer.toString(n);
        Scada.text(number, left + 92 - Scada.width(number), y, color);
    }

    private boolean idle() {
        return host.passage() != null && !host.passage()
            .busy();
    }

    private boolean floorOpen() {
        return feed != null && feed.floorBill() != null;
    }

    private boolean shellOpen() {
        return floorOpen() && feed.floorBill().part != CampusFloorBill.FRONT;
    }

    private boolean pairOpen() {
        return floorOpen() && feed.floorBill().pair != null;
    }

    private boolean storeyOpen() {
        return pairOpen() && CampusStorey.valid(feed.floorBill().part);
    }

    private boolean overview() {
        return storeyOpen() && (totals || feed.floorBill().status != CampusFloorBill.Status.CLEAR);
    }

    private boolean storey(int page, boolean summary) {
        return storey(feed.floorBill().part, page, summary);
    }

    private boolean storey(int part, int page, boolean summary) {
        CampusFloorBill bill = feed.floorBill();
        if (page < 0 || page >= CampusStorey.pages(bill.pair)
            || !host.passage()
                .quoteFloor(feed, CampusStorey.code(part, page)))
            return false;
        totals = summary;
        // A failed roof check also shows the stage picker. Never offer the roof as another wall band.
        if (page > 0 && page <= bill.bands) storeyBand = page - 1;
        else if (storeyBand >= bill.bands) storeyBand = 0;
        return true;
    }

    private int firstWork() {
        if (!readyFloor() || table.storey == null) return -1;
        return table.storey.next(-1, CampusStorey.pages(table.pair));
    }

    private int nextStage() {
        if (!storeyOpen() || overview() || !readyFloor()) return -1;
        int current = CampusStorey.page(table.part);
        int next = table.storey.next(current, CampusStorey.pages(table.pair));
        return next == current ? -1 : next;
    }

    private boolean combinedSummary() {
        return overview() && feed.floorBill().pair.extra != null && readyFloor();
    }

    // Keep the chosen opposite doors. Cycle only through other pinned entrances on this side.
    private void offerFourth(int first, int second) {
        Part origin = feed.service.approach.room;
        Part current = offered.pair.fourth;
        int start = current == null ? origin.slot : current.slot;
        for (int i = 1; i < origin.bay.size(); i++) {
            int slot = (start + i) % origin.bay.size();
            int part = CampusStorey.combine(first, second, slot);
            if (CampusCrossing.select(feed, part) != null) {
                alternatives.add(part);
                return;
            }
        }
    }

    // Each alternative names a complete selection. Recheck it before displaying any price.
    private boolean offer(int index) {
        if (!overview()) return false;
        if (offered != feed.floorBill()) {
            offered = feed.floorBill();
            alternatives.clear();
            int first = CampusStorey.primary(offered.part);
            if (offered.pair.extra != null) {
                int second = CampusStorey.added(offered.part);
                if (offered.pair.fourth == null) {
                    alternatives.add(first);
                    alternatives.add(second);
                } else {
                    alternatives.add(CampusStorey.group(first, second));
                    alternatives.add(CampusStorey.combine(second, first, offered.pair.fourth.slot));
                }
                offerFourth(first, second);
            } else {
                for (int slot = 0; slot < CampusRooms.CAPACITY; slot++) {
                    int other = CampusCrossing.FIRST + slot;
                    if (other != first && CampusCrossing.select(feed, other) != null)
                        alternatives.add(CampusStorey.group(first, other));
                }
                // With a free button, go straight to four rooms without quoting a shared entrance first.
                int groups = alternatives.size();
                for (int i = 0; i < groups && alternatives.size() < CampusRooms.CAPACITY - 1; i++) {
                    offerFourth(first, otherDoor(alternatives.get(i)));
                }
            }
        }
        return index < alternatives.size();
    }

    private int otherDoor(int group) {
        return CampusStorey.primary(group) == CampusStorey.primary(offered.part) ? CampusStorey.added(group)
            : CampusStorey.primary(group);
    }

    private String offerLabel(int index) {
        int part = alternatives.get(index);
        CampusCrossing pair = offered.pair;
        if (CampusStorey.dual(part)) {
            if (pair.fourth != null && index == 1) return label("swapDoors");
            return "+ (" + CampusCrossing.select(feed, part)
                .secondNumbers() + ")";
        }
        if (pair.fourth != null) return label("threeRooms");
        Part origin = feed.service.approach.room;
        Part opposite = origin.bay.id == 30 ? pair.east : pair.west;
        int slot = pair.extra == null ? otherDoor(part) : part;
        int number = opposite.bay.part(offered.plan.floors, slot - CampusCrossing.FIRST, false).number;
        return pair.extra == null ? "+ " + I18n.format("gtie.facade.room") + " " + number
            : origin.number + " + " + number;
    }

    private void storeyButtons(ModularPanel panel) {
        for (int i = 0; i < CampusRooms.CAPACITY - 1; i++) {
            int index = i;
            host.viewButton(panel, 72 + index * 77, 174, 75, () -> offerLabel(index), this::idle, () -> {
                if (!offer(index)) return false;
                return storey(alternatives.get(index), 0, true);
            }, () -> offer(index));
        }
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> label(breakdown == table ? "storeyTotal" : "extraCost"),
            this::idle,
            () -> {
                breakdown = breakdown == table ? null : table;
                return true;
            },
            this::combinedSummary);
        BooleanSupplier decks = () -> pairOpen() && !storeyOpen();
        host.viewButton(
            panel,
            206,
            34,
            46,
            () -> label("recheckPair"),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, feed.floorBill().part),
            decks);
        host.viewButton(panel, 254, 34, 48, () -> label("storey"), this::idle, () -> storey(0, true), decks);
        host.viewButton(
            panel,
            206,
            34,
            96,
            () -> label(overview() ? "pairReview" : "storeyTotal"),
            this::idle,
            () -> storey(0, true),
            this::storeyOpen);
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> label("stageDeck"),
            this::idle,
            () -> storey(0, false),
            this::overview);
        for (int d : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                d < 0 ? 206 : 284,
                74,
                18,
                () -> d < 0 ? "<" : ">",
                () -> idle() && feed.floorBill().bands > 1,
                () -> {
                    storeyBand = Math.floorMod(storeyBand + d, feed.floorBill().bands);
                    return true;
                },
                this::overview);
        }
        host.viewButton(
            panel,
            226,
            74,
            56,
            () -> I18n.format("gtie.facade.walls") + " " + (storeyBand + 1),
            this::idle,
            () -> storey(1 + storeyBand, false),
            this::overview);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> label("stageRoof"),
            () -> idle() && CampusStorey.pages(feed.floorBill().pair) > feed.floorBill().bands + 1,
            () -> storey(feed.floorBill().bands + 1, false),
            this::overview);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> label("firstWork"),
            () -> idle() && firstWork() >= 0,
            () -> storey(firstWork(), false),
            this::overview);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> "> " + stageName(table, nextStage()),
            this::idle,
            () -> storey(nextStage(), false),
            () -> nextStage() >= 0);
    }

    private int firstPair() {
        if (feed != crossingFeed) {
            crossingFeed = feed;
            firstPair = CampusCrossing.next(feed, -1);
            fromPart = -1;
        }
        return firstPair;
    }

    private boolean hasOtherPair() {
        if (!pairOpen()) return false;
        firstPair();
        if (fromPart != feed.floorBill().part) {
            fromPart = feed.floorBill().part;
            followingPair = CampusCrossing.next(feed, fromPart);
        }
        return followingPair >= 0 && followingPair != fromPart;
    }

    static String zoneName(CampusCrossing pair, int choice) {
        if (choice == CampusCrossing.ALL)
            return label(pair.fourth != null ? "fourRooms" : pair.extra == null ? "pairBill" : "threeRooms");
        if (choice == CampusCrossing.LINK) return label("pairWalk");
        return I18n.format("gtie.facade.room") + " " + pair.room(choice).number;
    }

    private boolean singleRoom() {
        return shellOpen() && !pairOpen();
    }

    private int band() {
        return Math.max(0, feed.floorBill().part - CampusFloorBill.WALLS);
    }

    private String wallLabel() {
        return I18n.format("gtie.facade.walls") + " " + (band() + 1) + "/" + feed.floorBill().bands;
    }

    // Each stage is checked independently from the same saved room. The route is billed with the base only.
    private boolean hasNextWork() {
        return !overview() && readyFloor() && roomMap == null && onward != null;
    }

    private int nextZone() {
        return zone == CampusCrossing.ALL ? zone : table.pair.zone(table.plan, onward);
    }

    private String nextWorkLabel() {
        String title = zone == nextZone() ? label("firstGap") : zoneName(table.pair, nextZone());
        String sector = CampusPlan.label(table.plan.sector(onward.x, onward.z));
        String pos = "X " + onward.x + (table.pair == null ? "  Y " + onward.y : "") + "  Z " + onward.z;
        return Scada.fit((table.pair == null ? ">" : title + " > ") + sector + "  " + pos, 126);
    }

    private void sectionButtons(ModularPanel panel) {
        host.viewButton(panel, 6, 193, 132, this::nextWorkLabel, this::idle, () -> {
            selectZone(nextZone(), table.plan.sector(onward.x, onward.z));
            return true;
        }, this::hasNextWork);
        host.viewButton(
            panel,
            140,
            193,
            62,
            () -> label(deckMap == null && roomMap == null ? "deckMap" : "deckList"),
            this::idle,
            () -> {
                if (table.pair == null || !table.includesBase()) {
                    roomMap = roomMap == null ? new CampusRoomMap(table, scopes.get(scope), zone) : null;
                } else deckMap = deckMap == null ? new CampusDeckMap(table) : null;
                return true;
            },
            () -> !overview() && readyFloor());
        BooleanSupplier sliced = () -> readyFloor() && roomMap != null;
        for (int delta : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                delta < 0 ? 6 : 108,
                193,
                30,
                () -> delta < 0 ? "- Y" : "+ Y",
                () -> idle() && (delta < 0 ? roomMap.y > table.low : roomMap.y < table.high),
                () -> roomMap.show(roomMap.y + delta),
                sliced);
        }
        host.viewButton(
            panel,
            38,
            193,
            68,
            () -> roomMap.next < 0 ? "—" : label("firstGap") + " Y " + roomMap.next,
            () -> idle() && roomMap.next >= 0,
            () -> roomMap.show(roomMap.next),
            sliced);
        for (int i = CampusCrossing.ALL; i <= CampusCrossing.EAST; i++) {
            int side = i;
            int y = 54 + 20 * side;
            BooleanSupplier visible = () -> pairOpen() && !overview();
            zoneButton(panel, side, 206, y, 96, () -> visible.getAsBoolean() && !feed.floorBill().pair.split(side));
            if (side == CampusCrossing.WEST || side == CampusCrossing.EAST) {
                BooleanSupplier split = () -> visible.getAsBoolean() && feed.floorBill().pair.split(side);
                zoneButton(panel, side, 206, y, 47, split);
                for (int other = CampusCrossing.EXTRA; other <= CampusCrossing.FOURTH; other++) {
                    int choice = other;
                    zoneButton(
                        panel,
                        choice,
                        255,
                        y,
                        47,
                        () -> split.getAsBoolean() && feed.floorBill().pair.splitZone(side) == choice);
                }
            }
        }
        host.viewButton(
            panel,
            206,
            54,
            96,
            () -> label("wholeBill"),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, CampusFloorBill.WHOLE),
            this::singleRoom);
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> label("baseBill"),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, CampusFloorBill.BASE),
            this::singleRoom);
        for (int direction : new int[] { -1, 1 }) {
            host.viewButton(
                panel,
                direction < 0 ? 206 : 284,
                94,
                18,
                () -> direction < 0 ? "<" : ">",
                () -> idle() && feed.floorBill().bands > 1,
                () -> host.passage()
                    .quoteFloor(
                        feed,
                        CampusFloorBill.WALLS + Math.floorMod(band() + direction, feed.floorBill().bands)),
                this::singleRoom);
        }
        host.viewButton(
            panel,
            226,
            94,
            56,
            () -> I18n.format("gtie.facade.walls") + " " + (band() + 1),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, CampusFloorBill.WALLS + band()),
            this::singleRoom);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> I18n.format("gtie.facade.roof"),
            this::idle,
            () -> host.passage()
                .quoteFloor(feed, CampusFloorBill.ROOF),
            this::singleRoom);
    }

    private void zoneButton(ModularPanel panel, int choice, int x, int y, int width, BooleanSupplier visible) {
        host.viewButton(
            panel,
            x,
            y,
            width,
            () -> choice == CampusCrossing.ALL && storeyOpen() ? label("stageAll")
                : zoneName(feed.floorBill().pair, choice),
            () -> readyFloor() && idle()
                && zone != choice
                && (choice == CampusCrossing.ALL || table.containsWork(choice, -1, false)),
            () -> {
                selectZone(choice, scopes.get(scope));
                return true;
            },
            visible);
    }

    private boolean readyFloor() {
        if (!floorOpen() || feed.floorBill().status != CampusFloorBill.Status.CLEAR) return false;
        if (table != feed.floorBill()) {
            // E9 can be sixth in the combined list and fourth on the roof. Keep its sector ID, never its index.
            boolean sameRun = tableFeed == feed && table != null && table.second == feed.focusEast;
            int sector = sameRun ? scopes.get(scope) : -1;
            boolean retain = sameRun && table.part == feed.floorBill().part;
            boolean following = sameRun && !totals
                && table.storey != null
                && CampusStorey.crossing(table.part) == CampusStorey.crossing(feed.floorBill().part);
            tableFeed = feed;
            table = feed.floorBill();
            deckMap = null;
            roomMap = null;
            if (table.resume != null) {
                totals = false;
                selectZone(table.resume.zone, table.resume.sector);
            } else if (table.storey != null) {
                // Keep an unfinished work area when moving up the same build. A low room can have no roof.
                if (following && table.containsWork(zone, sector, true)) selectZone(zone, sector);
                else selectZone(CampusCrossing.ALL, -1);
            } else selectZone(retain ? zone : CampusCrossing.ALL, sector);
        }
        return true;
    }

    private void selectZone(int choice, int sector) {
        zone = choice;
        scopes = table.sectors(feed.sheet(), zone);
        selectScope(Math.max(0, scopes.indexOf(sector)));
    }

    private void selectScope(int index) {
        if (deckMap != null) deckMap.mark = -1;
        scope = index;
        if (roomMap != null) roomMap.select(scopes.get(index), zone);
        amounts = table.count(feed.sheet(), scopes.get(index), zone);
        onward = table.onward(amounts, zone);
    }

    private String scopeLabel() {
        return !readyFloor() || scope == 0 ? label("floorAll") : CampusPlan.label(scopes.get(scope));
    }

    private boolean canBuild() {
        return readyFloor() && (roomMap == null || roomMap.needed > 0)
            && amounts.needed[CampusFloorBill.TOTAL] > amounts.needed[CampusFloorBill.RUN]
            && host.passage() != null
            && host.passage()
                .canBuild(feed);
    }

    private void drawFloor() {
        CampusFloorBill bill = feed.floorBill();
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        String room = I18n.format("gtie.facade.room") + " " + service.approach.room.number;
        String route = (feed.shaft.east ? "F6 " : "D6 ") + (bill.second ? "B" : "A");
        String height = bill.low == bill.high ? Integer.toString(bill.low) : bill.low + "-" + bill.high;
        boolean ready = readyFloor();
        if (bill.pair != null) room = bill.pair.numbers();
        if (storeyOpen() && overview() && ready)
            height = bill.floor + "-" + (bill.floor + Math.max(bill.pair.west.height, bill.pair.east.height) - 1);
        String stage = bill.pair != null ? zoneName(bill.pair, ready ? zone : CampusCrossing.ALL)
            : bill.part == CampusFloorBill.ROOF ? I18n.format("gtie.facade.roof")
                : bill.part >= CampusFloorBill.WALLS ? wallLabel()
                    : bill.part == CampusFloorBill.WHOLE ? label("wholeBill")
                        : bill.part == CampusFloorBill.BASE ? label("baseBill") : route;
        if (storeyOpen())
            stage = overview() && ready ? label("storeyTotal") : stageName(bill, CampusStorey.page(bill.part));
        if (overview() && breakdown == bill) stage = label("extraCost");
        String elevation = bill.pair != null && bill.pair.fourth != null ? " Y" : "   Y ";
        Scada.text(Scada.fit(room + elevation + height, 188 - Scada.width(stage)), 2, 3, Scada.TEXT);
        Scada.alignRight(stage, 194, 3, Scada.INCOMING);
        if (!ready) {
            String reason = bill.status == CampusFloorBill.Status.UNKNOWN ? "roomLocked"
                : bill.status == CampusFloorBill.Status.LARGE ? "roomLarge" : "roomBusy";
            Scada.text(label(reason), 2, 40, Scada.BLOCKED);
            if (bill.conflict != null) {
                Pos at = bill.conflict;
                Scada.text(CampusPlan.label(bill.plan.sector(at.x, at.z)) + "   Y " + at.y, 2, 60, Scada.TEXT);
                Scada.text("X " + at.x + "    Z " + at.z, 2, 75, Scada.TEXT);
            }
            Scada.text(
                label(bill.status == CampusFloorBill.Status.LARGE && singleRoom() ? "splitBill" : "roomRetry"),
                2,
                112,
                Scada.WARN);
            return;
        }
        if (roomMap != null) {
            roomMap.draw(scopeLabel());
            return;
        }
        if (deckMap != null) {
            deckMap.draw(amounts, zone, scopes.get(scope));
            return;
        }
        if (bill.storey != null) {
            drawStorey(bill, route);
            return;
        }
        Scada.text(scopeLabel(), 2, 19, Scada.INCOMING);
        Scada.alignRight(label("mvInstalled"), 143, 19, Scada.MUTED);
        Scada.alignRight(label("mvMissing"), 194, 19, Scada.ACTION);
        if (bill.pair != null) {
            drawPair(bill.pair, route);
            return;
        }
        String[] rows = { I18n.format("gtie.plan.stone"), I18n.format("gtie.plan." + WorkshopBay.key(bill.masonry)),
            I18n.format("gtie.plan.glass"), I18n.format("gtie.plan.glow"), feed.material.symbol + "   " + route,
            label("keepDeck"), label("runBill") };
        for (int i = 0; i < rows.length; i++) {
            if (!bill.includesBase()
                && (i == CampusFloorBill.RUN || i == CampusFloorBill.KEEP || i == CampusFloorBill.DECK)) continue;
            int y = 32 + 12 * i + (i == CampusFloorBill.TOTAL ? 4 : 0);
            if (i == CampusFloorBill.TOTAL) GuiDraw.drawRect(0, y - 5, 196, 1, Scada.RULE);
            Scada.text(rows[i], 2, y, Scada.TEXT);
            Scada.alignRight(Integer.toString(amounts.installed[i]), 143, y, Scada.TEXT);
            Scada.alignRight(
                Integer.toString(amounts.needed[i]),
                194,
                y,
                amounts.needed[i] == 0 ? Scada.MUTED : Scada.ACTION);
        }
        if (!bill.includesBase()) Scada.text(label("baseExcluded"), 2, 88, Scada.MUTED);
        Scada.text(label("noFooting"), 2, 124, Scada.WARN);
        Scada.text(
            label(
                amounts.needed[CampusFloorBill.TOTAL] == amounts.needed[CampusFloorBill.RUN] ? "roomEmpty"
                    : shellOpen() ? "sectionHint" : "roomHint"),
            2,
            139,
            Scada.INCOMING);
    }

    private String stageName(CampusFloorBill bill, int page) {
        if (page == 0) return label("stageDeck");
        if (page > bill.bands) return label("stageRoof");
        return I18n.format("gtie.facade.walls") + " " + page + "/" + bill.bands;
    }

    private void drawStorey(CampusFloorBill bill, String route) {
        boolean all = overview();
        int[] stored = all ? bill.storey.installed : amounts.stock;
        int[] want = all ? bill.storey.needed : amounts.missing;
        String area = zone == CampusCrossing.ALL ? scopeLabel()
            : zoneName(bill.pair, zone) + (scope == 0 ? "" : "  " + scopeLabel());
        boolean delta = all && breakdown == bill;
        String heading = delta ? bill.pair.firstNumbers() + " + " + bill.pair.secondNumbers()
            : all ? zoneName(bill.pair, CampusCrossing.ALL) : area;
        Scada.text(Scada.fit(heading, 88), 2, 19, Scada.INCOMING);
        Scada.alignRight(label(delta ? "mvMissing" : "mvInstalled"), 143, 19, Scada.MUTED);
        Scada.alignRight(label(delta ? "addedCost" : "mvMissing"), 194, 19, Scada.ACTION);
        String[] keys = { "stone", "brick", "quartz", "glass", "glow" };
        int done = 0, needed = 0;
        for (int i = 0; i < CampusStorey.SIZE; i++) {
            String name = i == CampusStorey.KEEP ? label("keepDeck") : I18n.format("gtie.plan." + keys[i]);
            int left = delta ? want[i] : stored[i];
            int right = delta ? i == CampusStorey.KEEP ? 0 : bill.storey.additional[i] : want[i];
            pairRow(name, 32 + i * 11, left, right);
            done += left;
            needed += right;
        }
        if (all || bill.includesBase() && zone == CampusCrossing.ALL) {
            int haveRun = amounts.installed[CampusFloorBill.RUN], needRun = amounts.needed[CampusFloorBill.RUN];
            if (delta) {
                haveRun = needRun;
                needRun = 0;
            }
            pairRow(feed.material.symbol + "   " + route, 98, haveRun, needRun);
            done += haveRun;
            needed += needRun;
        }
        GuiDraw.drawRect(0, 110, 196, 1, Scada.RULE);
        pairRow(label("runBill"), 114, done, needed);
        String low = "";
        for (CampusLayout.Part side : new CampusLayout.Part[] { bill.pair.west, bill.pair.east, bill.pair.extra,
            bill.pair.fourth }) if (side != null && !CampusStorey.covers(side)) low += " " + side.number;
        Scada.text(Scada.fit(low.isEmpty() ? label("noFooting") : label("openTop") + low, 192), 2, 128, Scada.WARN);
        String hint = delta ? label("costHint")
            : all ? firstWork() < 0 ? label("roomEmpty") : label("firstGap") + " > " + stageName(bill, firstWork())
                : amounts.needed[CampusFloorBill.TOTAL] == amounts.needed[CampusFloorBill.RUN] ? label("roomEmpty")
                    : label("sectionHint");
        Scada.text(Scada.fit(hint, 192), 2, 141, Scada.INCOMING);
    }

    private void drawPair(CampusCrossing pair, String route) {
        if (zone == CampusCrossing.ALL) {
            for (int i = CampusCrossing.WEST; i <= CampusCrossing.EAST; i++)
                pairRow(zoneName(pair, i), 20 + i * 13, amounts.present[i], amounts.pending[i]);
            pairRow(
                feed.material.symbol + "   " + route,
                72,
                amounts.installed[CampusFloorBill.RUN],
                amounts.needed[CampusFloorBill.RUN]);
        } else {
            pairRow(zoneName(pair, zone), 33, amounts.present[zone], amounts.pending[zone]);
            Scada.text("X  " + amounts.minX + " .. " + amounts.maxX, 2, 51, Scada.INCOMING);
            Scada.text("Z  " + amounts.minZ + " .. " + amounts.maxZ, 2, 65, Scada.INCOMING);
        }
        GuiDraw.drawRect(0, 85, 196, 1, Scada.RULE);
        pairRow(label("runBill"), 90, amounts.installed[CampusFloorBill.TOTAL], amounts.needed[CampusFloorBill.TOTAL]);
        Scada.text(label("keepDeck") + "  " + amounts.installed[CampusFloorBill.KEEP], 2, 105, Scada.MUTED);
        Scada.alignRight(
            I18n.format("gtie.plan.stone") + "  " + amounts.needed[CampusFloorBill.DECK],
            194,
            105,
            Scada.ACTION);
        Scada.text(label("noFooting"), 2, 124, Scada.WARN);
        Scada.text(label(amounts.needed[CampusFloorBill.DECK] == 0 ? "roomEmpty" : "pairHint"), 2, 139, Scada.INCOMING);
    }

    private static void pairRow(String name, int y, int installed, int needed) {
        Scada.text(name, 2, y, Scada.TEXT);
        Scada.alignRight(Integer.toString(installed), 143, y, Scada.TEXT);
        Scada.alignRight(Integer.toString(needed), 194, y, needed == 0 ? Scada.MUTED : Scada.ACTION);
    }

    private void drawLedger() {
        String sector = CampusPlan.label(feed.sector());
        String branch = feed.focusEast ? "B" : "A";
        Tally local = ledger.sectors[feed.sector()];
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        Scada.text(sector + "   " + feed.material.symbol + "   Y " + service.floor, 2, 3, Scada.TEXT);
        Scada.alignRight(
            (feed.shaft.east ? "F6 " : "D6 ") + branch + "   " + label("mvRepairs") + " " + ledger.bill.repairs,
            194,
            3,
            Scada.WARN);
        Scada.text(I18n.format("gtie.cable.show") + "   " + sector, 2, 18, Scada.ACTION);
        Scada.alignRight(label("mvInstalled"), 132, 18, Scada.MUTED);
        Scada.alignRight(label("mvMissing"), 168, 18, Scada.ACTION);
        Scada.alignRight("Σ " + branch, 194, 18, Scada.INCOMING);
        GuiDraw.drawRect(0, 126, 196, 1, Scada.RULE);
        Scada.text(sector + "   " + label("runBill"), 2, 132, Scada.TEXT);
        for (int i = 0; i < local.needed.length; i++) {
            int y = i == 0 ? 132 : 34 + (i - 1) * 19;
            Scada.alignRight(Integer.toString(local.installed[i]), 132, y, Scada.TEXT);
            Scada.alignRight(
                Integer.toString(local.needed[i]),
                168,
                y,
                local.needed[i] > 0 ? Scada.ACTION : Scada.MUTED);
            Scada.alignRight(Integer.toString(ledger.total.needed[i]), 194, y, Scada.INCOMING);
        }
        Scada.text(
            I18n.format(
                "gtie.cable.fullRun") + "   " + branch + "   " + label("mvMissing") + " " + ledger.total.needed[0],
            2,
            144,
            Scada.INCOMING);
    }

    private void drawFeed() {
        CampusFeed.Bill[] pair = feed.bills;
        if (floorOpen()) drawFloor();
        else if (showingLedger()) drawLedger();
        else {
            feedBranch(feed.west, 0, "D6", pair == null ? null : pair[0]);
            feedBranch(feed.east, 100, "F6", pair == null ? null : pair[1]);
        }
        Material material = feed.material;
        String type = material == Material.MV ? "Cu 1×" : material.symbol;
        center(type + "  ·  Y " + (feed.shaft == null ? service.floor - 1 : feed.shaft.shelf), -2, Scada.TEXT);
        CampusPassageSync sync = host.passage();
        String spec = material == Material.ME ? label("meGlass") : "128 V  ·  1 A";
        if (material == Material.ITEMS) spec = label("itemRate");
        if (material == Material.WATER) spec = label("waterRate");
        center(spec, 6, Scada.INCOMING);
        if (feed.best() < 0) {
            String status = pair == null ? "preview" : "noRun";
            if (sync == null) status = "savePath";
            else if (sync.busy()) status = "checkWait";
            else if (feed.exhausted()) status = "shortenMV";
            center(label(status), 101, feed.exhausted() ? Scada.BLOCKED : Scada.WARN);
        }
        String risk = material == Material.ME ? "meNoGrid" : "mvNoSource";
        center(label(material.pipe() ? "pipeFlow" : risk), 135, Scada.WARN);
        Integer diff = feed.difference();
        if (feed.supply != null) {
            center(label("lossMV") + " " + feed.loss() + " EU", 146, feed.exhausted() ? Scada.BLOCKED : Scada.INCOMING);
            if (pair == null) {
                coordinate(
                    I18n.format("gtie.cable.source") + (feed.supply.up ? " ^" : " v"),
                    feed.supply.output,
                    129,
                    Scada.INCOMING);
                Scada.text(label("overheadMV") + " Y " + (service.floor + 3), 2, 142, Scada.TEXT);
            }
        } else if (diff != null) {
            String delta = diff == 0 ? "D6 = F6" : (diff > 0 ? "F6 -" : "D6 -") + Math.abs(diff);
            if (feed.shaft != null) delta = delta.replace("F6", "B")
                .replace("D6", "A");
            center(label("feedCost") + " " + delta, 148, Scada.ACTION);
        }
        if (feed.shaft != null) {
            if (material == Material.MV && pair == null
                && service.supplies()
                    .isEmpty()) {
                boolean low = service.layout.floors.get(0).height < 4;
                Scada.text(label(low ? "raiseMV" : "findMV"), 2, 129, Scada.WARN);
                if (!low) Scada.text(
                    "MV 1×1    ^ Y " + (service.floor + 1) + "    v Y " + (service.floor + 4),
                    2,
                    142,
                    Scada.INCOMING);
            }
            if (floorOpen()) {
                if (overview()) {
                    if (readyFloor()) Scada.text(label(offer(0) ? "chooseStage" : "needDoors"), 2, 179, Scada.INCOMING);
                } else if (!hasNextWork() && roomMap == null)
                    Scada.text(Scada.fit(label("roomSector"), readyFloor() ? 128 : 192), 2, 179, Scada.MUTED);
                return;
            }
            String lane = feed.spareLane() ? label("spareTag") : feed.material.symbol;
            coordinate(
                (feed.focusEast ? "B " : "A ") + lane
                    + " "
                    + (feed.step() + 1)
                    + "/"
                    + feed.lane()
                        .size(),
                feed.here(),
                179,
                Scada.WARN);
            return;
        }
        if (feed.common() != null) {
            coordinate((feed.cursor + 1) + "/" + feed.shared, feed.common(), 179, Scada.WARN);
            return;
        }
        CampusFeed.Branch branch = feed.focusEast ? feed.east : feed.west;
        CampusFeed.Bill bill = pair == null ? null : pair[feed.focusEast ? 1 : 0];
        boolean hit = bill != null && bill.index >= 0;
        Pos at = hit ? branch.cells.get(bill.index) : branch.cells.get(branch.cells.size() - 1);
        coordinate((feed.focusEast ? "F6" : "D6") + (hit ? " !" : " >"), at, 179, hit ? Scada.BLOCKED : Scada.INCOMING);
    }

    private void drawStairs() {
        Route r = service.route;
        Part p = r.current();
        int last = r.path.size() - 1;
        CampusFloors.Floor upper = service.layout.floors.get(service.level);
        boolean bypass = r.exit() != Entry.E6;
        String floor = upper.name + "  Y " + upper.y;
        center(floor, 4, Scada.TEXT);
        if (scene == null) {
            drawMap(STREET, false, r);
            Scada.text(
                Scada.fit(
                    I18n.format("gtie.facade.room") + " " + service.approach.room.number + " > " + r.entry.name(),
                    94),
                2,
                3,
                Scada.TEXT);
            Scada.text(
                Scada.fit(label(bypass ? "sideExit" : "walkProfile"), 92),
                104,
                3,
                bypass ? Scada.WARN : Scada.INCOMING);
            for (int y : new int[] { service.floor, upper.y }) {
                int row = y == service.floor ? 99 : 38;
                GuiDraw.drawRect(103, row, 93, 1, Scada.RULE);
                Scada.text("Y " + y, 104, row - 12, Scada.MUTED);
            }
            for (int i = 0; i <= last; i++) {
                Step step = r.path.get(i);
                int left = 103 + i * 92 / Math.max(1, last);
                int at = 99 - 61 * (step.part.y - service.floor) / (upper.y - service.floor);
                GuiDraw
                    .drawRect(left, at, Math.max(1, 92 / (last + 1) + 1), 3, step.unknown ? Scada.WARN : Scada.ACTION);
                if (step.landing) GuiDraw.drawRect(left, at - 4, 2, 4, Scada.INCOMING);
                if (r.inspection != null && r.inspection.point != null && r.inspection.step == i)
                    GuiDraw.drawRect(left, at - 8, 2, 8, resultColor(r.inspection));
            }
            if (p != null) GuiDraw.drawRect(103 + r.index * 92 / Math.max(1, last), 18, 1, 91, Scada.TEXT);
        } else {
            scene.update();
            renderer.render(scene.x, scene.z, scene.heading);
            GuiDraw.drawRect(0, 0, 196, 14, Scada.CANVAS);
            GuiDraw.drawRect(0, 116, 196, 38, Scada.CANVAS);
            Scada.text(label(GalleryView.DIRECTIONS[scene.heading]), 2, 3, Scada.TEXT);
            Scada.alignRight(
                bypass ? label("sideExit") : r.entry.name() + " > E6",
                194,
                3,
                bypass ? Scada.WARN : Scada.INCOMING);
        }
        if (p != null) {
            String step = label(r.path.get(r.index).landing ? "landing" : p.depth == 1 ? "tread" : "step");
            Scada.text(step + " " + (r.index + 1) + "/" + (last + 1), 2, 116, Scada.TEXT);
            Scada.alignRight(CampusPlan.label(r.sector(r.index)) + "  Y " + p.y, 194, 116, Scada.INCOMING);
        }
        CampusPassageSync sync = host.passage();
        Result result = r.inspection;
        if (r.issue != null) {
            Scada.text(Scada.fit(label(r.issue), 192), 2, 129, Scada.BLOCKED);
            if (r.stop != null)
                Scada.text(Scada.fit(position(r.stop.x, r.stop.y + 1, r.stop.z), 192), 2, 142, Scada.BLOCKED);
        } else if (result != null) {
            Scada.text(
                label(r.inspectDown ? "checkDown" : "checkUp") + "   " + resultText(result),
                2,
                129,
                resultColor(result));
            if (result.point != null) coordinate("!", result.point, 142, resultColor(result));
            else Scada.text(label(result.state == State.CLEAR ? "airOnly" : "scanAgain"), 2, 142, Scada.INCOMING);
        } else {
            String status = sync == null ? "savePath"
                : sync.busy() ? "checkWait" : !CampusPassage.anchored(service, r) ? "airStale" : "airCheck";
            Scada.text(Scada.fit(label(status), 192), 2, 129, Scada.WARN);
            Scada.text(
                Scada.fit(label("preview") + "   " + label("unseen") + " " + r.missing + "/" + r.path.size(), 192),
                2,
                142,
                Scada.MUTED);
        }
    }

    void draw() {
        if (climbing()) {
            drawStairs();
            return;
        }
        if (feed != null) {
            drawFeed();
            return;
        }
        Route r = service.route;
        if (comparing) {
            compare(Entry.D6, 0);
            compare(Entry.F6, 100);
            String room = I18n.format("gtie.facade.room") + " " + service.approach.room.number;
            CampusPassageSync sync = host.passage();
            boolean checked = service.option(Entry.D6).direct != null || service.option(Entry.F6).direct != null
                || service.option(Entry.D6).inspection != null
                || service.option(Entry.F6).inspection != null;
            if (!CampusFeed.available(service)) center(label("airCheck"), 21, Scada.INCOMING);
            if (sync == null || sync.busy()) center(label(sync == null ? "savePath" : "checkWait"), 4, Scada.WARN);
            else if (!CampusPassage.anchored(service, service.option(Entry.D6))
                && !CampusPassage.anchored(service, service.option(Entry.F6))) center(label("airStale"), 4, Scada.WARN);
            else center(room, 4, Scada.TEXT);
            for (Entry entry : new Entry[] { Entry.D6, Entry.F6 }) {
                Route path = service.option(entry);
                if (path.direct == null && !path.canDetour() && checked) Scada.text(
                    label(path.inspection == null ? "preview" : "openResult"),
                    entry == Entry.D6 ? 2 : 101,
                    179,
                    Scada.INCOMING);
            }
            if (!checked) Scada.text(label("pickPath"), 2, 179, Scada.INCOMING);
            return;
        }
        Machine m = service.target();
        Part p = r.current();
        boolean focus = m != null && (!follow || p == null);
        Part cursor = p != null ? p : r.hatch;
        int x = focus ? m.x : cursor.x, z = focus ? m.z : cursor.z;
        if (scene == null) {
            drawMap(street() ? STREET : new Map(48, 48, 2, 48, 0), false, r);
            drawMap(new Map(x - 6, z - 6, 7, 13, 103), true, r);
            Scada.text((street() ? "D4 - F9   " : "D4 - F6   ") + label("northView"), 2, 3, Scada.MUTED);
        } else {
            scene.update();
            renderer.render(scene.x, scene.z, scene.heading);
            GuiDraw.drawRect(0, 0, 196, 14, Scada.CANVAS);
            GuiDraw.drawRect(0, 126, 196, 28, Scada.CANVAS);
            Scada.text(Scada.fit(label(GalleryView.DIRECTIONS[scene.heading]), 94), 2, 3, Scada.TEXT);
        }
        if (patches != null) {
            drawScan(r);
            return;
        }
        String title = focus ? face()
            : p == null || r.index == r.cover ? label("hatch") : label("step") + " " + (r.index + 1);
        if (street() && p != null && !focus) title = CampusPlan.label(r.sector(r.index)) + "  "
            + (r.index == r.cover ? label("hatch") : (r.index + 1) + "/" + r.path.size());
        if (scene == null) Scada.text(Scada.fit(title, 92), 104, 3, Scada.TEXT);
        Result result = r.inspection;
        if (result != null && !focus && (result.step == r.index || result.state == State.RESCAN)) {
            center(label("airCheck"), 4, Scada.INCOMING);
            if (scene != null) Scada.text(Scada.fit(title, 92), 104, 3, Scada.TEXT);
            drawInspection(r, result);
            return;
        }
        int color = color(r);
        String status = r.issue != null ? r.issue : r.tentative() ? "serviceSketch" : "seenGap";
        Scada.text(Scada.fit(label(status), 192), 2, scene == null ? 116 : 129, color);
        Pos gap = street() && !focus ? r.gap() : null;
        if (scene == null && gap != null) Scada.text(label("gapPoint"), 2, 129, Scada.WARN);
        else if (m != null && scene == null)
            Scada.text(Scada.fit("GT  " + position(m.x, service.floor + 1, m.z), 192), 2, 129, Scada.INCOMING);
        Part at = r.stop != null && (!follow || p == null || street() && r.cover < 0) ? r.stop : p;
        if (gap != null && at != r.stop) {
            int sector = service.layout.plan.sector(gap.x, gap.z);
            coordinate("? " + CampusPlan.label(sector), gap, 142, Scada.WARN);
        } else if (at != null) Scada.text(
            Scada.fit((at == r.stop ? "!  " : ">  ") + position(at.x, at.y, at.z), 192),
            2,
            142,
            at == r.stop ? Scada.BLOCKED : Scada.TEXT);
        String name = service.layout.floors.get(0).name;
        center(
            street() ? I18n.format("gtie.facade.room") + " " + service.approach.room.number + "  " + name : name,
            4,
            Scada.TEXT);
        if (!street())
            center(r.entry.name() + "  " + (p == null ? 0 : r.index + 1) + "/" + r.path.size(), 160, Scada.INCOMING);
        if (street()) {
            if (scene != null) Scada.text(Scada.fit(title, 92), 104, 3, Scada.TEXT);
        } else {
            String count = " " + r.missing + "/" + r.path.size();
            String unseen = Scada.fit(label("unseen"), 92 - Scada.width(count)) + count;
            Scada.text(unseen, 104, scene == null ? 160 : 3, r.missing > 0 ? Scada.WARN : Scada.TEXT);
        }
    }
}
