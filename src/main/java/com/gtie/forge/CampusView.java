package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusPlan.Mark;
import com.gtie.forge.CampusPlan.Slice;
import com.gtie.forge.CampusProjection.Phase;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** North-up coverage atlas. No world lookup, projection or terrain edit, even in the block inset. */
@SideOnly(Side.CLIENT)
final class CampusView extends Widget<CampusView> implements Interactable {

    private static final int GRID_X = 17, GRID_Y = 14, PITCH = 18, INSET = 10;
    private static final int[] COLORS = { 0xff253e46, Scada.MUTED, Scada.ACTION, Scada.INCOMING, Scada.BLOCKED,
        Scada.WARN };
    private final Survey page;
    private final CampusSync sync;
    private final CampusFloorView floors;
    private final CampusModelView model;
    private final CampusDeckView deck;
    private final PlatformSync platform;
    final CapacityView capacity;
    private final TextFieldWidget name = new TextFieldWidget().setMaxLength(PlatformBook.LIMIT)
        .setPattern(java.util.regex.Pattern.compile("[\\p{L}\\p{Nd} _-]*"))
        .value(new StringValue(label("default")));
    private int selected = CampusPlan.CENTER, y = -1;
    private Slice slice;
    private final Mark[] detail = new Mark[256];
    private boolean open, zoom;
    private final CampusPaneBookmark paneReturn;
    private CampusTrace traceHelp;
    private Pos port;
    private boolean inspecting;
    private static final int COPPER = 0xfff0ab77;
    private CampusWiring copper, glassRun, active;
    private CampusPowerPin supply, alternate;
    private CampusMePin alternateMe;
    private CampusFeed.State obstruction;
    private boolean spare;
    private boolean allSupply;
    private Phase filter = Phase.ALL;
    private int segment = -1, wiringRevision;

    private static void drawRoute(CampusWiring path, CampusPlan plan, int selected, int y, boolean zoom, int color) {
        for (int i = 0; i < path.cells.length; i++) {
            Pos p = path.cells[i];
            int sector = plan.sector(p.x, p.z);
            if (zoom) {
                if (sector != selected || p.y != y) continue;
                int left = GRID_X + (p.x & 15) * INSET, top = GRID_Y + (p.z & 15) * INSET;
                GuiDraw.drawRect(left + 1, top + 1, 7, 7, Scada.CANVAS);
                GuiDraw.drawRect(left + 2, top + 2, 5, 5, color);
                if (path.missing(i)) GuiDraw.drawRect(left + 3, top + 3, 3, 3, Scada.CANVAS);
            } else {
                int left = GRID_X + sector % 9 * PITCH + (p.x & 15);
                int top = GRID_Y + sector / 9 * PITCH + (p.z & 15);
                GuiDraw.drawRect(left, top, 2, 2, color);
            }
        }
    }

    private CampusJointPin card;
    private boolean retry, returning;

    CampusView(Survey page, CampusSync sync, PlatformSync platform, CapacityView capacity, CampusDeckSync guide,
        BooleanSupplier canLeave) {
        this.capacity = capacity;
        this.page = page;
        this.sync = sync;
        this.platform = platform;
        this.floors = new CampusFloorView(sync, elevation -> level(elevation - y));
        this.deck = new CampusDeckView(page, sync, guide, canLeave);
        this.model = new CampusModelView(this, page, platform, sync, floors, guide, canLeave);
        paneReturn = CampusPaneReview.take(page);
        if (sync.returning() || paneReturn != null) {
            open = returning = true;
            y = page.origin.y + page.height - 1;
        }
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        if (!returning || !map()) return;
        sync.open();
        if (!sync.ready() || platform.saved() == null) return;
        returning = false;
        if (!sync.returning() && paneReturn != null) {
            if (!model.resume(paneReturn)) open = false;
            return;
        }
        CampusMePin target = sync.cursor;
        if (target == null) return;
        locate(target.address.sector, target.address.trace.floor);
        if (!model.resume(target.address)) traceHelp = target.address.trace;
    }

    private static String label(String key) {
        return I18n.format("gtie.campus." + key);
    }

    boolean open() {
        return open;
    }

    boolean visible() {
        return open && !capacity.open();
    }

    boolean show(int elevation) {
        open = true;
        clearWiring();
        zoom = false;
        card = null;
        y = elevation;
        slice = null;
        sync.open();
        return true;
    }

    private boolean level(int delta) {
        card = null;
        y += delta;
        slice = null;
        return true;
    }

    void locate(int sector, int elevation) {
        selected = sector;
        zoom = false;
        level(elevation - y);
    }

    private String title() {
        if (model.open()) return model.title();
        if (deck.open()) return Scada.fit(sync.plan().name, 70);
        CampusPlan plan = sync.plan();
        if (plan == null) return label("title");
        String world = Minecraft.getMinecraft().theWorld.provider.getDimensionName();
        CampusFloors.Floor floor = floors.levels()
            .get(
                floors.levels()
                    .at(y));
        String dim = " [" + plan.dimension + "]";
        String prefix = (floor == null ? label("title") : floor.name) + "  " + world;
        return Scada.fit(prefix, (floors.open() ? 129 : 92) - Scada.width(dim)) + dim;
    }

    private String project() {
        CampusPlan plan = sync.plan();
        return plan == null ? "" : plan.revision == 0 ? name.getText() : plan.name;
    }

    private boolean map() {
        return visible() && !floors.open() && !model.open() && !deck.open();
    }

    boolean facade(CampusLayout.Part selected) {
        if (!sync.ready() || floors.changed() || !deck.showFacade(selected)) return false;
        model.close();
        return true;
    }

    private boolean hasDeck() {
        return map() && sync.ready()
            && sync.plan().revision > 0
            && !floors.changed()
            && floors.levels()
                .size() > 0;
    }

    private CampusJointPin primary() {
        return sync.lastLink != null ? sync.lastLink : sync.lastJoint;
    }

    private boolean hasJoint() {
        return hasDeck() && primary() != null && sync.passage != null;
    }

    private boolean activeCard() {
        return hasJoint() && card != null && (card == sync.lastJoint || card == sync.lastLink);
    }

    private CampusJointPin otherCard() {
        return card == sync.lastLink ? sync.lastJoint : sync.lastLink;
    }

    private String pinTitle(CampusJointPin p) {
        if (p == null) return "";
        String title = p.wall != null ? JointView.label("stage")
            : p.paving != null ? I18n.format(p.layer > 0 ? "gtie.model.wallShort" : "gtie.model.floorShort")
                : JointView.label("shortcut");
        if (card != null && sync.plan() != null) return title + " "
            + CampusPlan.label(
                sync.plan()
                    .sector(p.x, p.z));
        return title + (p.side == 0 ? " D6" : " F6");
    }

    private boolean showPin() {
        if (!hasJoint()) return false;
        if (card != null) {
            card = null;
            return true;
        }
        return showCard(primary());
    }

    private boolean showCard(CampusJointPin saved) {
        if (saved == null) return false;
        traceHelp = null;
        locate(
            sync.plan()
                .sector(saved.x, saved.z),
            saved.y);
        zoom = true;
        retry = false;
        card = saved;
        return true;
    }

    private boolean resumePin() {
        if (!activeCard()) return false;
        retry = !model.resume(card);
        if (!retry) card = null;
        return true;
    }

    private boolean hasTrace() {
        return hasDeck() && sync.lastRoute != null && sync.passage != null;
    }

    private boolean hasPower() {
        return hasDeck() && sync.lastPower != null && sync.passage != null;
    }

    private boolean hasGlass() {
        return hasDeck() && sync.lastMe != null && sync.passage != null;
    }

    private void clearWiring() {
        inspecting = false;
        active = copper = glassRun = null;
        supply = alternate = null;
        alternateMe = null;
        obstruction = null;
        segment = -1;
        filter = Phase.ALL;
        traceHelp = null;
    }

    void inspectPower(CampusPowerPin target, boolean all, CampusWiring route, int start) {
        inspectSupply(target, all);
        copper = route;
        select(copper, start);
    }

    void inspectStop(CampusPowerPin target, CampusPowerPin other, boolean all, Pos point, CampusFeed.State state,
        boolean spareLane) {
        inspectSupply(target, all);
        alternate = other;
        obstruction = state;
        spare = spareLane;
        focus(point);
    }

    private void inspectSupply(CampusPowerPin target, boolean all) {
        clearWiring();
        supply = target;
        allSupply = all;
        wiringRevision = sync.passage.wiringRevision();
        card = null;
        inspecting = true;
        traceHelp = target.trace;
        filter = target.phase;
    }

    // Keep the original scope for both branches, never for a new sector pick.
    boolean wholePower(CampusPowerPin pin) {
        return pin != null && (pin == supply || pin == alternate) && allSupply;
    }

    CampusPowerPin powerOrigin() {
        return canReturn() && !sync.passage.busy() ? supply : null;
    }

    CampusPowerPin alternateOrigin() {
        return powerOrigin() != null ? alternate : null;
    }

    private boolean blocked() {
        return obstruction != null && canReturn();
    }

    private boolean tracing() {
        return wiring() || blocked();
    }

    private void inspectGlass(CampusMePin target, boolean all) {
        clearWiring();
        wiringRevision = sync.passage.wiringRevision();
        sync.cursor = target;
        sync.cursorAll = all;
        card = null;
        inspecting = true;
        traceHelp = target.address.trace;
    }

    void inspectMeStop(CampusMePin target, CampusMePin other, boolean all, Pos point, CampusFeed.State state,
        boolean spareLane) {
        inspectGlass(target, all);
        alternateMe = other;
        obstruction = state;
        spare = spareLane;
        focus(point);
    }

    void inspect(CampusMePin target, boolean all, CampusFeed mv, CampusFeed line) {
        inspectGlass(target, all);
        copper = CampusWiring.snapshot(sync.plan(), mv);
        glassRun = CampusWiring.snapshot(sync.plan(), line);
        if (all || !wiring() || !stop(glassRun, target.address.sector)) focusPort(2);
    }

    private boolean wiring() {
        return copper != null && (supply != null || glassRun != null)
            && canReturn()
            && sync.passage.wiringRevision() == wiringRevision;
    }

    private boolean details() {
        return zoom && active != null && wiring();
    }

    private boolean jump(CampusWiring route) {
        if (!wiring() || route == null) return false;
        int sector = route.order[route.next];
        route.next = (route.next + 1) % route.count;
        return stop(route, sector);
    }

    private boolean stop(CampusWiring route, int sector) {
        if (route == null) return false;
        Pos p = route.stops[sector];
        return p != null && select(route, route.index(sector, p.y, (p.x & 15) + 16 * (p.z & 15)));
    }

    private boolean select(CampusWiring route, int i) {
        if (!wiring() || route == null || i < 0 || i >= route.cells.length) return false;
        if (filter != Phase.ALL && route.phase(i) != filter) filter = Phase.ALL;
        active = route;
        segment = i;
        return focus(route.cells[i]);
    }

    private boolean pick(int local) {
        if (!wiring()) return false;
        int glass = glassRun == null ? -1 : glassRun.index(selected, y, local);
        return glass >= 0 ? select(glassRun, glass) : select(copper, copper.index(selected, y, local));
    }

    private boolean quote(boolean mv) {
        CampusWiring route = mv ? copper : glassRun;
        if (!details() || sync.passage.busy() || route == null || route.stops[selected] == null) return false;
        if (!(supply != null ? model.resumeWire(selected, filter) : model.resumeSection(selected, mv))) return false;
        clearWiring();
        return true;
    }

    private boolean switchBill() {
        if (!blocked() || sync.passage.busy()) return false;
        if (supply != null) return model.resumeAlternate();
        if (alternateMe == null) return false;
        CampusMePin origin = sync.cursor;
        sync.cursor = alternateMe;
        if (!model.resume(alternateMe.address)) {
            sync.cursor = origin;
            return false;
        }
        clearWiring();
        return true;
    }

    private boolean returnBill() {
        if (!canReturn() || sync.passage.busy()) return false;
        if (!(supply != null ? model.resumeWire(-1, supply.phase) : model.resume(sync.cursor.address))) return false;
        clearWiring();
        return true;
    }

    private boolean gap(CampusWiring route) {
        if (!details() || route == null) return false;
        int after = route == active && segment >= 0 && route.missing(segment) ? segment : -1;
        return select(route, route.nextGap(filter == Phase.ALL ? selected : -1, filter, after));
    }

    private boolean cyclePhase() {
        if (!details() || supply == null) return false;
        Phase[] phases = Phase.values();
        for (int offset = 1; offset <= phases.length; offset++) {
            Phase next = phases[(filter.ordinal() + offset) % phases.length];
            int start = copper.start(-1, next);
            if (start < 0) continue;
            filter = next;
            return select(copper, start);
        }
        return false;
    }

    private boolean hasEndpoint(int row) {
        return hasDeck() && !blocked() && (ports() != null || supply != null && row < 2 && wiring());
    }

    private Pos endpoint(int row) {
        CampusPlan plan = sync.plan();
        if (supply == null) return ports().endpoint(plan, row);
        CampusTrace t = supply.trace;
        return row == 0 ? new Pos(plan.dimension, plan.west + t.x, t.floor + 1, plan.north + t.z)
            : new Pos(plan.dimension, plan.west + t.sx, t.sourceY(), plan.north + t.sz);
    }

    private CampusMePin ports() {
        if (traceHelp == null) return null;
        if (sync.cursor != null && traceHelp == sync.cursor.address.trace) return sync.cursor;
        return sync.lastMe != null && traceHelp == sync.lastMe.address.trace ? sync.lastMe : null;
    }

    private boolean focusPort(int row) {
        if (!hasEndpoint(row)) return false;
        active = null;
        filter = Phase.ALL;
        segment = -1;
        return focus(endpoint(row));
    }

    private boolean focus(Pos point) {
        port = point;
        locate(
            sync.plan()
                .sector(port.x, port.z),
            port.y);
        zoom = true;
        return true;
    }

    private boolean canReturn() {
        if (!inspecting || !hasDeck()) return false;
        if (supply != null) return traceHelp == supply.trace && supply.trace.revision == sync.plan().revision
            && sync.passage.wiringRevision() == wiringRevision;
        return ports() != null && ports() == sync.cursor
            && traceHelp.revision == sync.plan().revision
            && sync.passage.wiringRevision() == wiringRevision;
    }

    private boolean resumeGlass() {
        card = null;
        CampusMePin pin = sync.lastMe;
        port = null;
        boolean dismiss = traceHelp != null;
        clearWiring();
        traceHelp = dismiss || model.resume(pin.address) ? null : pin.address.trace;
        return true;
    }

    private boolean resumePower() {
        card = null;
        traceHelp = traceHelp != null || model.resume(sync.lastPower) ? null : sync.lastPower.trace;
        return true;
    }

    private boolean toggleZoom() {
        if (!tracing()) traceHelp = null;
        zoom = !zoom;
        return true;
    }

    private boolean hasBuild() {
        return hasTrace() && sync.lastBuild != null && !tracing();
    }

    private String buildLabel() {
        CampusBuild build = sync.lastBuild;
        return label("build") + (build == null || build.sector < 0 ? "" : " " + CampusPlan.label(build.sector));
    }

    private boolean resume(CampusBuild build) {
        card = null;
        CampusTrace trace = build == null ? sync.lastRoute : build.trace;
        if (traceHelp != null) traceHelp = null;
        else if (!model.resume(trace, build)) traceHelp = trace;
        return true;
    }

    private String saveLabel() {
        if (!sync.ready()) return label(sync.status());
        if (!PlatformBook.valid(project())) return label("invalid");
        return label(floors.changed() ? "savePlan" : sync.status());
    }

    void attach(ModularPanel panel) {
        panel.child(
            TerminalView.label(IKey.dynamic(this::title), 7, 6, 129, Scada.TEXT)
                .setEnabledIf(w -> visible()));
        panel.child(
            Scada.button(() -> "3D", () -> platform.saved() != null, () -> false, () -> model.show(selected, y))
                .pos(102, 2)
                .size(34, 16)
                .setEnabledIf(w -> map() && sync.plan() != null && !sync.checking()));
        panel.child(
            Scada.button(() -> label("map"), () -> true, () -> false, () -> model.finish(false))
                .pos(139, 2)
                .size(65, 16)
                .setEnabledIf(w -> model.open()));
        panel.child(
            Scada.button(() -> label(floors.open() ? "map" : "floors"), () -> true, () -> false, () -> floors.show(y))
                .pos(139, 2)
                .size(65, 16)
                .setEnabledIf(
                    w -> visible() && !model.open()
                        && !deck.open()
                        && sync.plan() != null
                        && !sync.checking()
                        && (sync.ready() || floors.levels()
                            .size() > 0)));
        panel.child(Scada.button(() -> label("back"), () -> !deck.waiting(), () -> false, () -> {
            deck.close();
            if (floors.open()) floors.show(y);
            model.close();
            returning = false;
            open = false;
            return true;
        })
            .pos(208, 2)
            .size(77, 16)
            .setEnabledIf(w -> visible()));
        panel.child(
            pos(0, 19).size(308, 199)
                .setEnabledIf(w -> visible()));
        panel.child(
            Scada.button(() -> label(zoom ? "all" : "detail"), () -> true, () -> false, this::toggleZoom)
                .pos(187, 131)
                .size(114, 18)
                .setEnabledIf(
                    w -> map() && sync.plan() != null && !hasTrace() && !hasPower() && !hasGlass() && !tracing()));
        panel.child(
            Scada.button(() -> zoom ? "9×9" : "16×16", () -> true, () -> false, this::toggleZoom)
                .pos(187, 131)
                .size(39, 18)
                .setEnabledIf(w -> hasTrace() && !hasPower() && !hasGlass() && !tracing()));
        panel.child(
            Scada
                .button(
                    () -> !hasTrace() || traceHelp != null ? label("map")
                        : label("resume") + " " + sync.lastRoute.name(),
                    () -> hasTrace() && platform.saved() != null && !sync.passage.busy(),
                    () -> false,
                    () -> resume(null))
                .pos(228, 131)
                .size(73, 18)
                .setEnabledIf(w -> hasTrace() && !hasPower() && !hasGlass() && !tracing()));
        panel.child(
            Scada.button(() -> zoom ? "9×9" : "16×16", () -> true, () -> false, this::toggleZoom)
                .pos(187, 131)
                .size(34, 18)
                .setEnabledIf(w -> hasPower() && !hasGlass() && !tracing()));
        panel.child(
            Scada
                .button(
                    () -> !hasTrace() || traceHelp != null ? label("map") : sync.lastRoute.name(),
                    () -> hasTrace() && platform.saved() != null && !sync.passage.busy(),
                    () -> false,
                    () -> resume(null))
                .pos(223, 131)
                .size(35, 18)
                .setEnabledIf(w -> hasPower() && hasTrace() && !hasGlass() && !tracing()));
        panel.child(
            Scada
                .button(
                    () -> !hasPower() || traceHelp != null ? label("map")
                        : "MV " + CampusPlan.label(sync.lastPower.sector),
                    () -> hasPower() && platform.saved() != null && !sync.passage.busy(),
                    () -> false,
                    this::resumePower)
                .pos(260, 131)
                .size(41, 18)
                .setEnabledIf(w -> hasPower() && !hasGlass() && !tracing()));
        panel.child(
            Scada.button(() -> zoom ? "9×9" : "16×16", () -> true, () -> false, this::toggleZoom)
                .pos(187, 131)
                .size(30, 18)
                .setEnabledIf(w -> hasGlass() && !tracing()));
        panel.child(
            Scada.button(
                () -> !hasTrace() || traceHelp != null ? "<"
                    : sync.lastRoute.name()
                        .replace(" ", ""),
                () -> hasTrace() && platform.saved() != null && !sync.passage.busy(),
                () -> false,
                () -> resume(null))
                .pos(219, 131)
                .size(22, 18)
                .setEnabledIf(w -> hasGlass() && hasTrace() && !tracing()));
        panel.child(
            Scada
                .button(
                    () -> !hasPower() || traceHelp != null ? "<" : "MV" + CampusPlan.label(sync.lastPower.sector),
                    () -> hasPower() && platform.saved() != null && !sync.passage.busy(),
                    () -> false,
                    this::resumePower)
                .pos(243, 131)
                .size(28, 18)
                .setEnabledIf(w -> hasGlass() && hasPower() && !tracing()));
        panel
            .child(
                Scada
                    .button(
                        () -> !hasGlass() || traceHelp != null ? "<"
                            : "ME" + CampusPlan.label(sync.lastMe.address.sector),
                        () -> hasGlass() && platform.saved() != null && !sync.passage.busy(),
                        () -> false,
                        this::resumeGlass)
                    .pos(273, 131)
                    .size(28, 18)
                    .setEnabledIf(w -> hasGlass() && !tracing()));
        for (int i = 0; i < 3; i++) {
            int row = i;
            panel.child(Scada.button(() -> {
                if (!hasEndpoint(row)) return "";
                Pos pos = endpoint(row);
                return "> " + CampusPlan.label(
                    sync.plan()
                        .sector(pos.x, pos.z));
            }, this::hasDeck, () -> false, () -> focusPort(row))
                .pos(269, 45 + 32 * row)
                .size(32, 17)
                .setEnabledIf(w -> hasEndpoint(row) && !details()));
        }
        panel.child(
            Scada
                .button(
                    () -> modelText(supply == null ? "meReturn" : "mvReturn"),
                    () -> canReturn() && !sync.passage.busy(),
                    () -> !details(),
                    this::returnBill)
                .pos(187, 194)
                .size(114, 18)
                .setEnabledIf(w -> canReturn()));
        for (int dy : new int[] { -1, 1 }) {
            for (boolean compact : new boolean[] { false, true }) {
                panel.child(
                    Scada
                        .button(
                            () -> dy < 0 ? "-" : "+",
                            () -> y + dy >= 0 && y + dy <= 255,
                            () -> false,
                            () -> level(dy))
                        .pos(dy < 0 ? 187 : compact ? 237 : 275, 152)
                        .size(compact ? 17 : 26, 18)
                        .setEnabledIf(w -> map() && sync.plan() != null && (hasBuild() || details()) == compact));
            }
        }
        panel.child(
            Scada
                .button(
                    this::buildLabel,
                    () -> hasBuild() && traceHelp == null && platform.saved() != null && !sync.passage.busy(),
                    () -> false,
                    () -> resume(sync.lastBuild))
                .pos(256, 152)
                .size(45, 18)
                .setEnabledIf(w -> hasBuild()));
        panel.child(
            name.pos(187, 173)
                .size(114, 18)
                .setEnabledIf(w -> map() && sync.ready() && sync.plan().revision == 0));
        for (boolean compact : new boolean[] { false, true }) panel.child(
            Scada
                .button(
                    () -> compact ? JointView.label("scan") : saveLabel(),
                    () -> sync.ready() && PlatformBook.valid(project()),
                    () -> card == null,
                    () -> sync.attach(project(), floors.levels()))
                .pos(187, 194)
                .size(compact ? 56 : 114, 18)
                .setEnabledIf(w -> map() && sync.plan() != null && !canReturn() && hasJoint() == compact));
        panel.child(
            Scada
                .button(
                    () -> card != null ? label("map") : pinTitle(primary()),
                    this::hasJoint,
                    () -> false,
                    this::showPin)
                .pos(245, 194)
                .size(56, 18)
                .setEnabledIf(w -> hasJoint() && !canReturn()));
        panel.child(
            Scada.button(() -> pinTitle(otherCard()) + " >", this::activeCard, () -> false, () -> showCard(otherCard()))
                .pos(187, 86)
                .size(114, 18)
                .setEnabledIf(w -> activeCard() && otherCard() != null));
        panel.child(
            Scada
                .button(
                    () -> card != null && card.wall != null ? JointView.label("resumeStage")
                        : card != null && card.paving != null
                            ? I18n.format(card.layer > 0 ? "gtie.model.wallResume" : "gtie.model.floorResume")
                            : JointView.label("resume"),
                    () -> hasJoint() && platform.saved() != null && !sync.passage.busy(),
                    () -> true,
                    this::resumePin)
                .pos(187, 106)
                .size(114, 18)
                .setEnabledIf(w -> activeCard()));
        for (boolean mv : new boolean[] { true, false }) {
            panel.child(Scada.button(() -> {
                CampusWiring route = mv ? copper : glassRun;
                if (!wiring() || route == null) return "";
                return (mv ? "MV " : "ME ") + CampusPlan.label(route.order[route.next]) + " >";
            }, this::wiring, () -> false, () -> jump(mv ? copper : glassRun))
                .pos(mv ? 187 : 245, 173)
                .size(56, 18)
                .setEnabledIf(w -> wiring() && (mv || glassRun != null)));
        }
        panel.child(
            Scada.button(() -> I18n.format("gtie.flight.back"), () -> true, () -> false, () -> deck.show(y))
                .pos(187, 173)
                .size(56, 18)
                .setEnabledIf(w -> hasDeck() && !tracing()));
        panel.child(
            Scada.button(() -> I18n.format("gtie.facade.open"), () -> true, () -> false, () -> deck.showFacade(y))
                .pos(245, 173)
                .size(56, 18)
                .setEnabledIf(w -> hasDeck() && !tracing()));
        deck.attach(panel);
        floors.attach(panel);
        attachWiring(panel);
        model.attach(panel);
    }

    private static String modelText(String key) {
        return I18n.format("gtie.model." + key);
    }

    private void attachWiring(ModularPanel panel) {
        panel.child(
            Scada.button(() -> modelText("mvRefocus"), this::blocked, () -> false, () -> blocked() && focus(port))
                .pos(187, 173)
                .size(56, 18)
                .setEnabledIf(w -> blocked()));
        panel.child(
            Scada
                .button(
                    () -> !blocked() || alternate == null && alternateMe == null ? ""
                        : modelText("runBill") + " "
                            + (alternateMe == null ? alternate.trace.branch() : alternateMe.bend()),
                    () -> blocked() && !sync.passage.busy(),
                    () -> false,
                    this::switchBill)
                .pos(245, 173)
                .size(56, 18)
                .setEnabledIf(w -> blocked() && (alternate != null || alternateMe != null)));
        panel.child(
            Scada.button(() -> zoom ? "9×9" : "16×16", this::tracing, () -> false, this::toggleZoom)
                .pos(187, 131)
                .size(32, 18)
                .setEnabledIf(w -> tracing()));
        panel.child(
            Scada.button(() -> details() ? modelText("mePorts") : label("map"), this::tracing, () -> false, () -> {
                if (details()) return focusPort(supply == null ? 2 : 1);
                clearWiring();
                return true;
            })
                .pos(221, 131)
                .size(80, 18)
                .setEnabledIf(w -> tracing()));
        for (int delta : new int[] { -1, 1 }) {
            panel.child(
                Scada
                    .button(
                        () -> delta < 0 ? "<" : ">",
                        () -> details() && segment + delta >= 0 && segment + delta < active.cells.length,
                        () -> false,
                        () -> select(active, segment + delta))
                    .pos(delta < 0 ? 257 : 280, 152)
                    .size(21, 18)
                    .setEnabledIf(w -> details()));
        }
        panel.child(
            Scada
                .button(
                    () -> I18n.format(filter.key) + " >",
                    () -> details() && supply != null,
                    () -> false,
                    this::cyclePhase)
                .pos(187, 84)
                .size(114, 18)
                .setEnabledIf(w -> details() && supply != null));
        panel.child(
            Scada
                .button(
                    () -> modelText("wireSeam"),
                    () -> wiring() && supply != null && copper.nextSeam(-1) >= 0,
                    () -> false,
                    () -> wiring() && supply != null && select(copper, copper.nextSeam(segment)))
                .pos(245, 173)
                .size(56, 18)
                .setEnabledIf(w -> wiring() && supply != null));
        for (boolean mv : new boolean[] { true, false }) {
            int top = mv ? 48 : 84;
            BooleanSupplier crossed = () -> details() && (mv || glassRun != null)
                && (mv ? copper : glassRun).stops[selected] != null;
            panel.child(
                Scada
                    .button(
                        () -> modelText("runBill") + (mv ? " MV" : " ME"),
                        () -> crossed.getAsBoolean() && !sync.passage.busy(),
                        () -> active == (mv ? copper : glassRun),
                        () -> quote(mv))
                    .pos(187, top)
                    .size(56, 18)
                    .setEnabledIf(w -> crossed.getAsBoolean()));
            panel.child(
                Scada.button(
                    () -> modelText("nextGap"),
                    () -> crossed.getAsBoolean() && (filter == Phase.ALL ? (mv ? copper : glassRun).needed[selected] > 0
                        : copper.nextGap(-1, filter, -1) >= 0),
                    () -> false,
                    () -> gap(mv ? copper : glassRun))
                    .pos(245, top)
                    .size(56, 18)
                    .setEnabledIf(w -> crossed.getAsBoolean()));
        }
    }

    private void drawStop() {
        GuiDraw.drawRect(184, 0, 120, 110, Scada.SURFACE);
        boolean me = supply == null;
        if (me) Scada.text("ME " + sync.cursor.bend(), 189, 3, Scada.INCOMING);
        else Scada.text("MV " + supply.trace.name(), 189, 3, COPPER);
        Scada.alignRight(CampusPlan.label(selected), 299, 3, Scada.ACTION);
        Scada.text(Scada.fit(modelText(ServiceView.problem(obstruction)), 110), 189, 17, Scada.BLOCKED);
        Scada.text(modelText(spare ? "mvSpare" : me ? "meGlass" : "mvBranch"), 189, 29, Scada.TEXT);
        GuiDraw.drawRect(189, 41, 110, 1, Scada.RULE);
        Scada.text("X " + port.x, 189, 46, Scada.TEXT);
        Scada.text("Y " + port.y, 189, 58, port.y == y ? Scada.ACTION : Scada.WARN);
        Scada.text("Z " + port.z, 189, 70, Scada.TEXT);
        boolean whole = me ? sync.cursorAll : allSupply;
        String scope = whole ? modelText("floorAll")
            : CampusPlan.label(me ? sync.cursor.address.sector : supply.sector);
        Scada.text(scope, 189, 85, Scada.MUTED);
        String detail = me ? modelText("hall") + " " + sync.cursor.roomNumber() : I18n.format(supply.phase.key);
        Scada.text(Scada.fit(detail, 110), 189, 97, Scada.INCOMING);
        if (port.y != y) return;
        if (zoom) outline(port.x, port.z);
        int x = GRID_X + (zoom ? (port.x & 15) * INSET + 4 : selected % 9 * PITCH + 8);
        int z = GRID_Y + (zoom ? (port.z & 15) * INSET + 4 : selected / 9 * PITCH + 8);
        GuiDraw.drawRect(x - 3, z - 3, 7, 7, Scada.CANVAS);
        for (int d = -2; d <= 2; d++) {
            GuiDraw.drawRect(x + d, z + d, 1, 1, Scada.BLOCKED);
            GuiDraw.drawRect(x - d, z + d, 1, 1, Scada.BLOCKED);
        }
    }

    private void drawWiring() {
        GuiDraw.drawRect(184, 0, 120, 110, Scada.SURFACE);
        Scada.text(CampusPlan.label(selected), 188, 3, Scada.TEXT);
        Scada.alignRight(modelText("mvInstalled"), 255, 3, Scada.MUTED);
        Scada.alignRight(modelText("mvMissing"), 300, 3, Scada.TEXT);
        drawCounts(copper, "MV", 17, COPPER);
        if (glassRun != null) drawCounts(glassRun, "ME", 53, Scada.ACTION);
        else {
            int from = copper.from(segment);
            String crossing = from < 0 ? "" : CampusPlan.label(from) + " > " + CampusPlan.label(selected);
            Scada.text(
                Scada.fit(I18n.format(copper.phase(segment).key), 110 - Scada.width(crossing)),
                188,
                53,
                Scada.TEXT);
            Scada.alignRight(crossing, 300, 53, Scada.INCOMING);
        }
        GuiDraw.drawRect(188, 86, 112, 1, Scada.RULE);
        if (port.y != y) {
            Scada.text(modelText("wirePick"), 188, 94, Scada.MUTED);
            return;
        }
        outline(port.x, port.z);
        String part = (active == copper ? "MV " : "ME ") + (segment + 1) + "/" + active.cells.length;
        Scada.text(part, 188, 94, Scada.TEXT);
        boolean missing = active.missing(segment);
        Scada.alignRight(modelText(missing ? "mvMissing" : "mvInstalled"), 300, 94, missing ? Scada.WARN : Scada.GOOD);
    }

    private void drawCounts(CampusWiring route, String name, int top, int color) {
        Scada.text((active == route ? "> " : "") + name, 188, top, color);
        if (route.stops[selected] == null) {
            Scada.alignRight(modelText("wireAbsent"), 300, top, Scada.MUTED);
            return;
        }
        Scada.alignRight(Integer.toString(route.installed[selected]), 255, top, Scada.MUTED);
        Scada.alignRight(Integer.toString(route.needed[selected]), 300, top, Scada.TEXT);
    }

    static int hit(int x, int z, boolean zoom) {
        int pitch = zoom ? INSET : PITCH, n = zoom ? 16 : CampusPlan.SIDE;
        x -= GRID_X;
        z -= GRID_Y;
        return x < 0 || z < 0 || x >= pitch * n || z >= pitch * n ? -1 : z / pitch * n + x / pitch;
    }

    private int hovered() {
        return hit(
            (int) Math.floor(getContext().getAbsMouseX() - getArea().x),
            (int) Math.floor(getContext().getAbsMouseY() - getArea().y),
            zoom);
    }

    @Override
    public Result onMousePressed(int button) {
        if (!map() || button != 0 || sync.plan() == null) return Result.IGNORE;
        int cell = hovered();
        if (cell < 0) return Result.IGNORE;
        if (zoom) return pick(cell) ? Result.SUCCESS : Result.IGNORE;
        if (blocked() && cell == selected) return focus(port) ? Result.SUCCESS : Result.IGNORE;
        if (wiring() && (stop(glassRun, cell) || stop(copper, cell))) return Result.SUCCESS;
        clearWiring();
        card = null;
        selected = cell;
        slice = null;
        return Result.SUCCESS;
    }

    private void refresh(CampusPlan plan) {
        if (slice != null) return;
        slice = plan.slice(page, y);
        for (int i = 0; i < detail.length; i++) {
            detail[i] = plan.mark(page, plan.x(selected) + i % 16, y, plan.z(selected) + i / 16);
        }
    }

    private static void center(String s, int x, int y, int color) {
        Scada.text(s, x - Scada.width(s) / 2, y, color);
    }

    private static void marker(int x, int z) {
        GuiDraw.drawRect(x - 3, z - 3, 7, 7, Scada.CANVAS);
        GuiDraw.drawRect(x - 2, z - 2, 5, 5, Scada.TEXT);
    }

    private void overview(int player, int hover) {
        for (int i = 0; i < 9; i++) {
            center(String.valueOf((char) ('A' + i)), GRID_X + PITCH * i + 8, 2, Scada.MUTED);
            center(String.valueOf(i + 1), 8, GRID_Y + PITCH * i + 4, Scada.MUTED);
        }
        for (int i = 0; i < CampusPlan.COUNT; i++) {
            int col = i % 9, row = i / 9;
            int x = GRID_X + col * PITCH, z = GRID_Y + row * PITCH;
            int bg = (col / 3 + row / 3) % 2 == 0 ? COLORS[0] : Scada.SURFACE;
            int border = i == hover ? Scada.TEXT : selected == i ? Scada.ACTION : bg;
            GuiDraw.drawRect(x, z, 17, 17, border);
            if (i == hover || selected == i) GuiDraw.drawRect(x + 1, z + 1, 15, 15, bg);
            if (slice.old[i] > 0) GuiDraw.drawRect(x + 2, z + 2, 13, 2, Scada.MUTED);
            if (slice.current[i] > 0) {
                int width = Math.max(1, slice.current[i] * 13 / 256);
                GuiDraw.drawRect(x + 2, z + 13, width, 2, slice.overlap[i] > 0 ? Scada.INCOMING : Scada.ACTION);
            }
            if (slice.restricted[i] > 0 || slice.unknown[i] > 0)
                GuiDraw.drawRect(x + 12, z + 5, 3, 5, slice.restricted[i] > 0 ? Scada.BLOCKED : Scada.WARN);
            if (player == i) marker(x + 8, z + 8);
        }
        for (int i = 3; i <= 6; i += 3) {
            GuiDraw.drawRect(GRID_X + i * PITCH - 1, GRID_Y, 1, 161, Scada.MUTED);
            GuiDraw.drawRect(GRID_X, GRID_Y + i * PITCH - 1, 161, 1, Scada.MUTED);
        }
        Scada.text(label("level") + " " + slice.total + " / 20736", 8, 182, Scada.ACTION);
        if (slice.saved > 0) Scada.alignRight(label("history") + " " + slice.saved, 177, 182, Scada.MUTED);
    }

    private void blocks(CampusPlan plan, int px, int pz, int player, int hover) {
        Scada.text(CampusPlan.label(selected) + "   16 × 16", GRID_X, 2, Scada.TEXT);
        for (int i = 0; i < 256; i++) {
            int x = GRID_X + i % 16 * INSET, z = GRID_Y + i / 16 * INSET;
            GuiDraw.drawRect(x, z, 9, 9, i == hover ? Scada.TEXT : COLORS[detail[i].ordinal()]);
        }
        if (selected == player) marker(GRID_X + (px & 15) * INSET + 4, GRID_Y + (pz & 15) * INSET + 4);
        if (hover < 0 && details() && port.y == y) {
            Scada.text("X " + port.x + "  Z " + port.z, 8, 176, Scada.TEXT);
        } else if (hover < 0) Scada.text(label("inspect"), 8, 176, Scada.MUTED);
        else {
            String pos = "X " + (plan.x(selected) + hover % 16) + "  Z " + (plan.z(selected) + hover / 16);
            Scada.text(pos, 8, 176, Scada.TEXT);
            Scada.alignRight(
                label(key(detail[hover])),
                177,
                2,
                COLORS[detail[hover].ordinal()] == COLORS[0] ? Scada.MUTED : COLORS[detail[hover].ordinal()]);
        }
    }

    private static void outline(int worldX, int worldZ) {
        int x = GRID_X + (worldX & 15) * INSET, z = GRID_Y + (worldZ & 15) * INSET;
        for (int offset : new int[] { -1, 9 }) {
            GuiDraw.drawRect(x - 1, z + offset, 11, 1, Scada.ACTION);
            GuiDraw.drawRect(x + offset, z - 1, 1, 11, Scada.ACTION);
        }
    }

    private void drawPin(CampusJointPin p, int here) {
        if (zoom) outline(p.x, p.z);
        GuiDraw.drawRect(184, 0, 120, 110, Scada.SURFACE);
        String side = p.side == 0 ? "D6" : "F6";
        String door = p.door == CampusJourney.GREENHOUSE ? "greenhouse" : "foundry";
        String direction = p.door == CampusJourney.GREENHOUSE ? ""
            : " " + I18n.format("gtie.model." + (p.door == CampusJourney.WEST ? "west" : "northView"));
        // Leave the last line above the alternate bookmark button at panel Y 86.
        int pitch = otherCard() == null ? 12 : 9;
        Scada.text(Scada.fit(side + "   " + I18n.format("gtie.model." + door) + direction, 110), 189, 2, Scada.ACTION);
        Scada
            .text(
                Scada.fit(
                    p.wall != null
                        ? JointView.label(p.phase == 0 ? "joint" : p.phase == 1 ? "flight" : "upper") + " "
                            + p.wall.halls()
                        : p.layer > 0 ? I18n.format("gtie.model.wallShort") + " " + p.halls()
                            : (p.paving != null ? I18n.format("gtie.model.pavingAll")
                                : p.partner >= 0
                                    ? I18n.format(
                                        CampusFork.connected(p.partner) ? "gtie.model.linkAll"
                                            : CampusFork.triple(p.partner) ? "gtie.model.tripleAll"
                                                : "gtie.model.pairAll")
                                    : JointView
                                        .label(p.through ? p.whole ? "through" : "first" : p.whole ? "full" : "local"))
                                + " · "
                                + I18n.format("gtie.plan." + p.finish.key),
                    110),
                189,
                2 + pitch,
                Scada.TEXT);
        Scada.alignRight(CampusPlan.label(selected), 299, 2 + 2 * pitch, Scada.ACTION);
        Scada.alignRight(label("you") + " " + CampusPlan.label(here), 299, 2 + 3 * pitch, Scada.TEXT);
        Scada.text("X " + p.x, 189, 2 + 2 * pitch, Scada.TEXT);
        Scada.text("Y " + p.y, 189, 2 + 3 * pitch, Scada.TEXT);
        Scada.text("Z " + p.z, 189, 2 + 4 * pitch, Scada.TEXT);
        Mark mark = detail[(p.x & 15) + 16 * (p.z & 15)];
        Scada.text(Scada.fit(label(key(mark)), 110), 189, 2 + 5 * pitch, Scada.INCOMING);
        Scada.text(Scada.fit(JointView.label(retry ? "retry" : "hint"), 110), 189, 2 + 6 * pitch, Scada.WARN);
    }

    private static String key(Mark mark) {
        return mark.name()
            .toLowerCase(java.util.Locale.ROOT);
    }

    private static void compactEndpoint(String name, int x, int y, int z, int top) {
        Scada.text(name + "   Y " + y, 189, top, Scada.INCOMING);
        Scada.text("X " + x, 189, top + 10, Scada.TEXT);
        Scada.text("Z " + z, 189, top + 20, Scada.TEXT);
    }

    private static void endpoint(String key, int x, int y, int z, int top) {
        Scada.text(label(key), 189, top, Scada.INCOMING);
        Scada.text("X " + x, 189, top + 11, Scada.TEXT);
        Scada.text("Y " + y, 189, top + 21, Scada.TEXT);
        Scada.text("Z " + z, 189, top + 31, Scada.TEXT);
    }

    private static void count(Mark mark, int z, int value) {
        int color = COLORS[mark.ordinal()];
        GuiDraw.drawRect(189, z + 1, 6, 6, color);
        Scada.text(label(key(mark)), 199, z, Scada.TEXT);
        Scada.alignRight(String.valueOf(value), 299, z, mark == Mark.UNSEEN ? Scada.MUTED : color);
    }

    private static String range(String axis, int start) {
        return axis + " " + start + " … " + (start + 15);
    }

    private static void splitRange(String axis, int start, int z) {
        Scada.text(axis + " " + start, 189, z, Scada.TEXT);
        Scada.alignRight("… " + (start + 15), 299, z + 9, Scada.TEXT);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        GuiDraw.drawRect(0, 0, 308, 199, Scada.CANVAS);
        CampusPlan plan = sync.plan();
        if (plan == null) {
            center(label(sync.status()), 154, 90, Scada.WARN);
            return;
        }
        if (model.open()) return;
        if (deck.open()) {
            deck.draw();
            return;
        }
        if (floors.open()) {
            floors.draw();
            return;
        }
        refresh(plan);
        EntityPlayer player = Minecraft.getMinecraft().thePlayer;
        int px = (int) Math.floor(player.posX), pz = (int) Math.floor(player.posZ);
        int here = player.dimension == plan.dimension ? plan.sector(px, pz) : -1;
        if (zoom) blocks(plan, px, pz, here, hovered());
        else overview(here, hovered());
        if (wiring()) {
            drawRoute(copper, plan, selected, y, zoom, COPPER);
            if (glassRun != null) drawRoute(glassRun, plan, selected, y, zoom, Scada.ACTION);
        }
        GuiDraw.drawRect(184, 0, 120, 110, Scada.SURFACE);
        int x = plan.x(selected), z = plan.z(selected);
        boolean split = Scada.width(range("X", x)) > 110 || Scada.width(range("Z", z)) > 110;
        int top = split ? 1 : 4;
        Scada.text(CampusPlan.label(selected), 189, top, Scada.ACTION);
        Scada.alignRight(label("you") + " " + CampusPlan.label(here), 299, top, Scada.TEXT);
        if (split) {
            splitRange("X", x, 11);
            splitRange("Z", z, 29);
        } else {
            Scada.text(range("X", x), 189, 17, Scada.TEXT);
            Scada.text(range("Z", z), 189, 29, Scada.TEXT);
        }
        int pitch = split ? 10 : 11;
        GuiDraw.drawRect(189, 97 - 5 * pitch, 110, 1, Scada.RULE);
        count(Mark.PAGE, 99 - 5 * pitch, slice.current[selected] - slice.overlap[selected]);
        count(Mark.OVERLAP, 99 - 4 * pitch, slice.overlap[selected]);
        count(Mark.HISTORY, 99 - 3 * pitch, slice.old[selected]);
        count(Mark.PRIVATE, 99 - 2 * pitch, slice.restricted[selected]);
        count(Mark.UNKNOWN, 99 - pitch, slice.unknown[selected]);
        count(
            Mark.UNSEEN,
            99,
            256 - slice.current[selected] - slice.old[selected] - slice.restricted[selected] - slice.unknown[selected]);
        CampusMePin glass = ports();
        if (blocked()) drawStop();
        else if (details()) drawWiring();
        else if (traceHelp != null && (hasTrace() || hasPower() || glass != null || canReturn())) {
            CampusTrace trace = traceHelp;
            GuiDraw.drawRect(184, 0, 120, 110, Scada.SURFACE);
            boolean showPorts = canReturn();
            Scada.text(
                showPorts ? I18n.format(wiring() ? "gtie.model.preview" : "gtie.model.mePorts") : label("scanEnds"),
                189,
                3,
                showPorts ? Scada.TEXT : Scada.WARN);
            if (wiring()) {
                Scada.text("MV", 266, 3, COPPER);
                if (glassRun != null) Scada.text("ME", 285, 3, Scada.ACTION);
            }
            if ((glass != null || canReturn()) && zoom
                && port != null
                && port.y == y
                && plan.sector(port.x, port.z) == selected) outline(port.x, port.z);
            if (supply != null && canReturn() || glass != null && trace == glass.address.trace) {
                compactEndpoint("MV", plan.west + trace.x, trace.floor + 1, plan.north + trace.z, 16);
                compactEndpoint("MV 1×1", plan.west + trace.sx, trace.sourceY(), plan.north + trace.sz, 48);
                if (glass != null)
                    compactEndpoint("ME Drive", plan.west + glass.x, trace.floor + 1, plan.north + glass.z, 80);
            } else {
                endpoint("routeIn", plan.west + trace.x, trace.floor + 1, plan.north + trace.z, 18);
                if (trace.face != 0)
                    endpoint("routeOut", plan.west + trace.sx, trace.sourceY(), plan.north + trace.sz, 64);
            }
        }
        if (activeCard()) drawPin(card, here);
        center("Y " + y, hasBuild() || details() ? 220 : 244, 138, Scada.TEXT);
        if (!hasDeck() && (plan.revision != 0 || !sync.ready()))
            center(Scada.fit(project(), 112), 244, 159, Scada.TEXT);
    }
}
