package com.gtie.forge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.resources.I18n;

import org.lwjgl.opengl.GL11;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Orthographic projection of the received page. All camera and section controls are local. */
@SideOnly(Side.CLIENT)
final class SurveyView extends Widget<SurveyView> implements Interactable {

    private static final int INK = Scada.TEXT, TEXT = 0xffd5e6eb, CYAN = 0xff71e7ef;
    private static final double TILT = 0.5, UP = Math.sqrt(1 - TILT * TILT);
    private static final Cell[] LEGEND = { Cell.ACTIVE, Cell.IDLE, Cell.NETWORK, Cell.BLOCK, Cell.UNSUPPORTED,
        Cell.PRIVATE, Cell.UNKNOWN };
    private final Survey page;
    private final List<Voxel> visible = new ArrayList<>();
    private final int[] counts = new int[Cell.values().length];
    private double sin, cos, unit;
    private int angle = 45, layers;
    private PlatformDraft draft;
    private PlatformDraft.Quote quote;
    private boolean planning;
    private final List<Pos> machines = new ArrayList<>();
    private CapacityView capacity;
    private CampusView campus;
    private final Deque<PlatformDraft> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private Pos pin;
    private PlatformSync sync;
    private boolean comparing, library, reserving, sections;
    private WorkshopBay.Bill bill;
    private boolean staged;
    private GalleryRoute route;
    private final TextFieldWidget name = new TextFieldWidget().setMaxLength(PlatformBook.LIMIT)
        .setPattern(java.util.regex.Pattern.compile("[\\p{L}\\p{Nd} _-]*"));
    private PlatformGrade lower, upper;

    private SurveyView(Survey page) {
        this.page = page;
        layers = page.height;
        project();
    }

    static void populate(ModularPanel panel, Survey page, PlatformSync sync, CapacitySync process, CampusSync map,
        CampusDeckSync deck) {
        panel.background(new Rectangle().color(Scada.CANVAS));
        panel.child(ButtonWidget.panelCloseButton());
        if (page == null) {
            panel.child(TerminalView.label(IKey.lang("gtie.survey.failed"), 8, 8, 278, INK));
            return;
        }
        SurveyView view = new SurveyView(page);
        view.sync = sync;
        view.capacity = new CapacityView(process, view.machines);
        view.campus = new CampusView(page, map, sync, view.capacity, deck, () -> !view.planning);
        panel.child(
            Scada.button(() -> I18n.format("gtie.campus.open"), () -> true, () -> false, view::showMap)
                .pos(7, 2)
                .size(73, 16)
                .setEnabledIf(w -> !view.planning && view.local()));
        panel.child(
            TerminalView
                .label(
                    IKey.dynamic(
                        () -> view.machineSelected() ? ""
                            : "3D   " + page.width + " × " + page.height + " × " + page.depth),
                    86,
                    6,
                    110,
                    INK)
                .setEnabledIf(w -> !view.planning && view.local()));
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(5, 19)
                .size(298, 167));
        panel.child(
            new Rectangle().color(0xff172f3b)
                .asWidget()
                .pos(199, 19)
                .size(104, 167));
        panel.child(
            view.pos(6, 20)
                .size(192, 125)
                .setEnabledIf(w -> view.local()));
        panel.child(
            TerminalView.label(IKey.dynamic(view::coordinates), 11, 172, 184, TEXT)
                .setEnabledIf(w -> view.local()));
        panel.child(
            TerminalView.label(IKey.lang("gtie.survey.visible"), 205, 26, 93, CYAN)
                .setEnabledIf(w -> !view.planning && view.local()));
        for (int i = 0; i < LEGEND.length; i++) {
            Cell type = LEGEND[i];
            int y = 44 + i * 17;
            panel.child(
                new Rectangle().color(0xff000000 | color(type))
                    .asWidget()
                    .pos(205, y + 1)
                    .size(7, 7)
                    .setEnabledIf(w -> !view.planning && view.local()));
            panel.child(
                TerminalView.label(
                    IKey.lang(
                        "gtie.survey." + type.name()
                            .toLowerCase(Locale.ROOT)),
                    216,
                    y,
                    60,
                    TEXT)
                    .setEnabledIf(w -> !view.planning && view.local()));
            panel.child(
                TerminalView.label(IKey.dynamic(() -> String.valueOf(view.counts[type.ordinal()])), 277, y, 24, TEXT)
                    .setEnabledIf(w -> !view.planning && view.local()));
        }
        panel.child(
            TerminalView
                .label(
                    IKey.dynamic(() -> "Y " + page.origin.y + " .. " + (page.origin.y + view.layers - 1)),
                    205,
                    170,
                    92,
                    CYAN)
                .setEnabledIf(w -> !view.planning && view.local()));
        panel.child(
            TerminalView.label(IKey.dynamic(view::selection), 11, 151, 183, Scada.ACTION)
                .setEnabledIf(w -> !view.planning && view.local()));
        view.editor(panel, sync);
        view.versions(panel);
        view.reservations(panel);
        view.bays(panel);
        panel.child(
            view.control(8, "<", -15, 0)
                .setEnabledIf(w -> view.local() && !view.stageControl() && !view.routeControl()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> view.angle + "°"), 40, 196, 40, INK)
                .setEnabledIf(w -> view.local() && !view.stageControl() && !view.routeControl()));
        panel.child(
            view.control(80, ">", 15, 0)
                .setEnabledIf(w -> view.local() && !view.stageControl() && !view.routeControl()));
        panel.child(
            view.control(190, "-", 0, -1)
                .setEnabledIf(w -> view.local()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> "Y " + view.layers + "/" + page.height), 220, 196, 53, INK)
                .setEnabledIf(w -> view.local()));
        panel.child(
            view.control(275, "+", 0, 1)
                .setEnabledIf(w -> view.local()));
        panel.child(
            Scada.button(() -> I18n.format("gtie.capacity.next"), view::hasMachines, () -> false, view::nextMachine)
                .pos(109, 191)
                .size(77, 19)
                .setEnabledIf(w -> !view.planning && view.local()));
        panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.capacity.open"),
                    () -> !process.waiting(),
                    () -> true,
                    () -> view.capacity.show(view.pin))
                .pos(119, 2)
                .size(77, 16)
                .setEnabledIf(w -> !view.planning && view.local() && view.machineSelected()));
        view.capacity.attach(panel);
        view.campus.attach(panel);
    }

    private boolean local() {
        return !capacity.open() && !campus.open();
    }

    private boolean showMap() {
        return campus.show(page.origin.y + layers - 1);
    }

    private boolean machineSelected() {
        Pos o = page.origin;
        return pin != null && pin.y - o.y < layers
            && MachineFaces.present(page.code(pin.x - o.x, pin.y - o.y, pin.z - o.z));
    }

    private boolean hasMachines() {
        return !machines.isEmpty();
    }

    // Pick even an occluded machine without changing the cut or the camera.
    private boolean nextMachine() {
        if (machines.isEmpty()) return false;
        pin = machines.get((machines.indexOf(pin) + 1) % machines.size());
        return true;
    }

    private String coordinates() {
        Pos pos = planning ? draft.corner : pin == null ? page.origin : pin;
        return (planning ? "+ " : "") + "X " + pos.x + "   Y " + pos.y + "   Z " + pos.z;
    }

    private String selection() {
        if (pin == null) return I18n.format(
            sync.sites()
                .size() > 0 ? "gtie.plan.site_legend" : "gtie.plan.pin");
        int code = page.code(pin.x - page.origin.x, pin.y - page.origin.y, pin.z - page.origin.z);
        if (MachineFaces.present(code)) return I18n.format(
            "gtie.plan.sides",
            MachineFaces.axis(MachineFaces.main(code)),
            MachineFaces.axis(MachineFaces.output(code)));
        Cell type = Survey.type(code);
        return I18n.format("gtie.plan.pinned") + " "
            + I18n.format(
                "gtie.survey." + category(type).name()
                    .toLowerCase(Locale.ROOT));
    }

    private static Cell category(Cell type) {
        if (type == Cell.TERMINAL || type == Cell.CABLE) return Cell.NETWORK;
        return type.ordinal() >= Cell.PAVING.ordinal() ? Cell.BLOCK : type;
    }

    @Override
    public Result onMousePressed(int button) {
        if (planning || button != 0) return Result.IGNORE;
        double mx = getContext().getAbsMouseX() - getArea().x;
        double my = getContext().getAbsMouseY() - getArea().y;
        for (int i = visible.size() - 1; i >= 0; i--) {
            Voxel v = visible.get(i);
            if (Math.hypot(mx - v.x, my - v.y) > Math.max(2, unit * .68)) continue;
            Pos selected = new Pos(
                page.origin.dimension,
                page.origin.x + v.col,
                page.origin.y + v.level,
                page.origin.z + v.row);
            pin = selected.equals(pin) ? null : selected;
            comparing = false;
            return Result.SUCCESS;
        }
        pin = null;
        comparing = false;
        return Result.SUCCESS;
    }

    private boolean move(PlatformDraft value, Deque<PlatformDraft> history) {
        if (value == null || draft.same(value)) return false;
        if (history.size() == 32) history.removeLast();
        history.push(draft);
        draft = value;
        route = null;
        staged = false;
        comparing = false;
        layers = page.height;
        project();
        return true;
    }

    private boolean edit(PlatformDraft value) {
        if (!move(value, undo)) return false;
        redo.clear();
        return true;
    }

    private void versions(ModularPanel panel) {
        panel.child(
            Scada.button(
                () -> I18n.format(library ? "gtie.plan.model" : "gtie.plan.versions"),
                () -> sync.book() != null,
                () -> false,
                () -> {
                    sections = reserving = false;
                    library = !library;
                    comparing = false;
                    return true;
                })
                .pos(59, 2)
                .size(57, 16)
                .setEnabledIf(w -> !campus.open() && planning));
        panel.child(
            TerminalView.label(IKey.lang("gtie.plan.name"), 11, 29, 57, Scada.TEXT)
                .setEnabledIf(w -> !campus.open() && library));
        panel.child(
            name.pos(71, 24)
                .size(122, 18)
                .setEnabledIf(w -> !campus.open() && library));
        for (int i = 0; i < PlatformBook.SIZE; i++) {
            int slot = i, row = 47 + 22 * i;
            panel.child(Scada.button(() -> {
                PlatformBook book = sync.book();
                String title = book == null || book.name(slot) == null ? "—" : book.name(slot);
                return (slot + 1) + "  " + Scada.fit(title, 89);
            },
                () -> sync.book() != null && sync.book()
                    .plan(slot) != null
                    && sync.book()
                        .plan(slot)
                        .fits(page),
                () -> false,
                () -> {
                    edit(sync.recall(slot));
                    library = false;
                    return true;
                })
                .pos(11, row)
                .size(110, 19)
                .setEnabledIf(w -> !campus.open() && library));
            panel.child(
                Scada.button(
                    () -> I18n.format(
                        sync.book() != null && sync.book()
                            .plan(slot) != null ? "gtie.plan.replace" : "gtie.plan.copy"),
                    () -> library && safe()
                        && !locked()
                        && "saved".equals(sync.label(draft))
                        && PlatformBook.valid(name.getText()),
                    () -> false,
                    () -> sync.store(draft, slot, name.getText()))
                    .pos(124, row)
                    .size(69, 19)
                    .setEnabledIf(w -> !campus.open() && library));
        }
        panel.child(
            TerminalView.label(IKey.lang("gtie.plan.recall"), 11, 116, 183, Scada.ACTION)
                .setEnabledIf(w -> !campus.open() && library));
        panel.child(
            TerminalView.label(IKey.lang("gtie.plan.copy_hint"), 11, 130, 183, Scada.MUTED)
                .setEnabledIf(w -> !campus.open() && library));
    }

    private boolean locked() {
        return sync.sites()
            .intersecting(draft) != null
            || pin != null && pin.x >= draft.corner.x
                && pin.x < draft.corner.x + draft.width
                && pin.z >= draft.corner.z
                && pin.z < draft.corner.z + draft.depth;
    }

    private String siteAction() {
        if (draft == null || sync.saved() == null || "wait".equals(sync.label(draft))) return "wait";
        PlatformDraft site = sync.sites()
            .intersecting(draft);
        if (site != null) return site.fits(page) ? "release" : "wider";
        if (sync.sites()
            .size() == SiteReservations.LIMIT) return "limit";
        return SiteReservations.visible(page, draft, null) ? "protect" : "unseen";
    }

    private void reservations(ModularPanel panel) {
        panel.child(
            Scada.button(
                () -> I18n.format(reserving ? "gtie.plan.model" : "gtie.plan.sites"),
                () -> sync.saved() != null,
                () -> false,
                () -> {
                    sections = library = comparing = false;
                    reserving = !reserving;
                    return true;
                })
                .pos(7, 2)
                .size(49, 16)
                .setEnabledIf(w -> !campus.open() && planning));
        panel.child(
            Scada.button(
                () -> I18n.format("gtie.plan." + siteAction()),
                () -> reserving && ("protect".equals(siteAction()) || "release".equals(siteAction())),
                () -> true,
                () -> {
                    PlatformDraft site = sync.sites()
                        .intersecting(draft);
                    if (!sync.changeSite(site == null ? draft : site, site != null)) return false;
                    reserving = false;
                    return true;
                })
                .pos(12, 116)
                .size(180, 20)
                .setEnabledIf(w -> !campus.open() && reserving));
    }

    private void reservationDetails() {
        SiteReservations sites = sync.sites();
        PlatformDraft site = sites.intersecting(draft);
        PlatformDraft area = site == null ? draft : site;
        Scada.text(
            I18n.format("gtie.plan.personal") + "   " + sites.size() + "/" + SiteReservations.LIMIT,
            6,
            5,
            Scada.TEXT);
        Scada.text(
            I18n.format(site == null ? "gtie.plan.new_zone" : "gtie.plan.in_zone") + "   "
                + area.width
                + " × "
                + area.depth,
            6,
            21,
            site == null ? Scada.ACTION : Scada.WARN);
        Scada.text("X " + area.corner.x + "    Z " + area.corner.z, 6, 36, Scada.TEXT);
        Scada.text("Y " + area.corner.y + "   " + I18n.format("gtie.plan.columns"), 6, 50, Scada.MUTED);
        Scada.text(I18n.format(site == null ? "gtie.plan.size_hint" : "gtie.plan.release_hint"), 6, 67, Scada.TEXT);
        Scada.text(I18n.format("gtie.plan.no_claim"), 6, 80, Scada.MUTED);
    }

    private boolean room() {
        return page.width >= 5 && page.depth >= 4 && page.height >= 4;
    }

    private PlatformDraft firstBay() {
        int[] d = dimensions();
        int x = Math.max(1, Math.min(d[0], page.width - 4));
        int y = Math.min(d[1], page.height - 4);
        int z = Math.max(1, Math.min(d[2], page.depth - 3));
        return PlatformDraft.local(page, x, y, z, 3, 2)
            .withFinish(draft.finish)
            .withStyle(1);
    }

    private boolean galleryRoom() {
        return room() && page.width >= 8 && page.depth >= 5;
    }

    private boolean controlRoom() {
        return galleryRoom() && page.depth >= 6;
    }

    private PlatformDraft crossing(boolean control) {
        int[] d = dimensions();
        int x = Math.max(1, Math.min(d[0], page.width - 7));
        int y = Math.min(d[1], page.height - 4);
        int depth = control ? 4 : 3;
        int z = Math.max(1, Math.min(d[2], page.depth - depth - 1));
        return PlatformDraft.local(page, x, y, z, 6, depth)
            .withFinish(draft.finish)
            .withStyle(control ? ControlWalk.FIRST : Gallery.FIRST);
    }

    private boolean serviceFits() {
        if (draft == null || draft.bay == null || !draft.bay.gallery() || draft.bay.option(WorkshopBay.FACE))
            return true;
        return draft.corner.z + draft.depth + 1 < page.origin.z + page.depth;
    }

    private boolean toggle(int flag) {
        int next = 1 + ((draft.style() - 1) ^ flag);
        if (!draft.bay.gallery() || flag != WorkshopBay.FACE) return edit(draft.withStyle(next));
        if (!serviceFits()) return false;
        int[] d = dimensions();
        int depth = draft.depth + (draft.bay.option(flag) ? -1 : 1);
        return edit(
            PlatformDraft.local(page, d[0], d[1], d[2], draft.width, depth)
                .withFinish(draft.finish)
                .withStyle(next));
    }

    private boolean stageControl() {
        return sections && bill != null && bill.stages != null;
    }

    private boolean staging() {
        return staged && stageControl();
    }

    private boolean canProject() {
        if (!planning || reserving || !safe() || locked() || !"saved".equals(sync.label(draft))) return false;
        if (routing()) return sync.checked(draft) && route.problem == null;
        if (!staging()) return true;
        int next = bill.nextStage();
        return sync.checked(draft) && next >= 0 && next < bill.stages.missing.length;
    }

    private boolean routeControl() {
        return sections && GalleryRoute.supports(draft);
    }

    private boolean routing() {
        return route != null && routeControl();
    }

    private boolean requestRoute(GalleryRoute.Kind kind, boolean leftTop, boolean rightTop) {
        if (!routeControl() || !safe() || locked() || !"saved".equals(sync.label(draft)) || !sync.checkBill(draft))
            return false;
        route = new GalleryRoute(page, draft, bill, kind, leftTop, rightTop);
        return true;
    }

    private void routeControls(ModularPanel panel) {
        panel.child(
            Scada.button(
                () -> I18n.format(routing() ? "gtie.cable.back" : "gtie.cable.choose"),
                () -> routing() || canProject(),
                () -> false,
                () -> {
                    if (!routing()) return requestRoute(GalleryRoute.Kind.MV, true, true);
                    route = null;
                    return true;
                })
                .pos(8, 191)
                .size(97, 19)
                .setEnabledIf(w -> !campus.open() && routeControl()));
        for (GalleryRoute.Kind kind : GalleryRoute.Kind.values()) {
            panel.child(
                Scada
                    .button(
                        () -> I18n.format(kind.label),
                        () -> routing() && sync.checked(draft) && route.kind != kind,
                        () -> routing() && route.kind == kind,
                        () -> requestRoute(kind, route.leftTop, route.rightTop))
                    .pos(10 + kind.ordinal() * 47, 24)
                    .size(45, 17)
                    .setEnabledIf(w -> !campus.open() && routing()));
        }
        for (int i = 0; i < 2; i++) {
            boolean second = i == 1;
            int x = 10 + i * 94;
            panel.child(
                Scada
                    .button(
                        () -> !routing() ? ""
                            : (second ? "B  " : "A  ") + "Y "
                                + (draft.corner.y + ((second ? route.rightTop : route.leftTop) ? 4 : -1))
                                + " >",
                        () -> routing() && sync.checked(draft),
                        () -> false,
                        () -> requestRoute(
                            route.kind,
                            second ? route.leftTop : !route.leftTop,
                            second ? !route.rightTop : route.rightTop))
                    .pos(x, 44)
                    .size(90, 17)
                    .setEnabledIf(w -> !campus.open() && routing()));
        }
    }

    private static String contact(GalleryRoute.Contact contact) {
        return I18n.format(
            "gtie.cable." + contact.name()
                .toLowerCase(Locale.ROOT));
    }

    private void routeDetails() {
        if (!sync.checked(draft)) {
            Scada.text(I18n.format("gtie.plan." + sync.label(draft)), 6, 49, Scada.WARN);
            return;
        }
        Scada.text(contact(route.left), 6, 46, TEXT);
        Scada.text(contact(route.right), 100, 46, TEXT);
        if (route.problem != null) {
            Scada.text(I18n.format("gtie.cable." + route.problem), 6, 64, Scada.BLOCKED);
            return;
        }
        Scada.text(I18n.format(route.kind.material) + " × " + route.remaining(), 6, 60, CYAN);
        if (route.kind == GalleryRoute.Kind.WATER) {
            Scada.text(
                I18n.format("gtie.cable.rating") + " " + GalleryWater.RATE + " " + I18n.format("gtie.cable.lps"),
                6,
                73,
                TEXT);
            Scada.text(I18n.format("gtie.cable.unknown_flow"), 6, 99, TEXT);
        } else if (route.kind == GalleryRoute.Kind.ITEMS) {
            String direction = route.left == GalleryRoute.Contact.SEND ? "A > B" : "B > A";
            Scada.text(direction + "   " + I18n.format("gtie.cable.batch", GalleryItems.TICKS), 6, 73, TEXT);
            Scada.text(I18n.format("gtie.cable.unknown_items"), 6, 99, TEXT);
        } else if (route.kind == GalleryRoute.Kind.MV) {
            Scada.text(
                GalleryRoute.VOLTAGE + " V / "
                    + GalleryRoute.AMPS
                    + " A   -"
                    + route.loss()
                    + " EU/"
                    + I18n.format("gtie.cable.packet"),
                6,
                73,
                TEXT);
        } else Scada.text(I18n.format("gtie.cable.channels"), 6, 73, TEXT);
        Scada.text(
            I18n.format("gtie.cable.laid") + " " + (route.length - route.remaining()) + "/" + route.length,
            6,
            86,
            TEXT);
        if (route.repairs() > 0)
            Scada.text(I18n.format("gtie.cable.repair") + " " + route.repairs(), 6, 99, Scada.BLOCKED);
        else if (route.kind == GalleryRoute.Kind.MV) Scada.text(I18n.format("gtie.cable.nominal"), 6, 99, TEXT);
        Scada.text(I18n.format("gtie.cable.unverified"), 6, 112, Scada.WARN);
    }

    private void bays(ModularPanel panel) {
        routeControls(panel);
        panel.child(
            Scada.button(
                () -> I18n.format(staging() ? "gtie.plan.whole" : "gtie.plan.phases"),
                () -> staging() || canProject(),
                this::staging,
                () -> {
                    if (!staging() && !sync.checkBill(draft)) return false;
                    staged = !staged;
                    return true;
                })
                .pos(8, 191)
                .size(97, 19)
                .setEnabledIf(w -> !campus.open() && stageControl()));
        panel.child(
            Scada.button(
                () -> I18n.format(sections ? "gtie.plan.model" : "gtie.plan.bays"),
                () -> true,
                () -> false,
                () -> {
                    comparing = library = reserving = false;
                    sections = !sections;
                    route = null;
                    staged = false;
                    return true;
                })
                .pos(109, 191)
                .size(77, 19)
                .setEnabledIf(w -> !campus.open() && planning));
        panel.child(
            Scada
                .button(
                    () -> I18n.format(draft.bay == null ? "gtie.plan.make" : "gtie.plan.flat"),
                    () -> draft.bay != null || room(),
                    () -> draft.bay == null,
                    () -> edit(draft.bay == null ? firstBay() : draft.withStyle(0)))
                .pos(10, 24)
                .size(184, 17)
                .setEnabledIf(w -> !campus.open() && sections && !routing() && !staging()));
        panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.plan.bridge"),
                    this::galleryRoom,
                    () -> false,
                    () -> edit(crossing(false)))
                .pos(10, 45)
                .size(184, 18)
                .setEnabledIf(w -> !campus.open() && sections && draft.bay == null));
        panel.child(
            Scada
                .button(() -> I18n.format("gtie.plan.walk"), this::controlRoom, () -> false, () -> edit(crossing(true)))
                .pos(10, 66)
                .size(184, 18)
                .setEnabledIf(w -> !campus.open() && sections && draft.bay == null));
        panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.plan.check"),
                    () -> sync.saved() != null && !"wait".equals(sync.label(draft)) && !locked(),
                    () -> false,
                    () -> sync.checkBill(draft))
                .pos(10, 104)
                .size(184, 20)
                .setEnabledIf(
                    w -> !campus.open() && sections
                        && !routing()
                        && !staging()
                        && bill != null
                        && safe()
                        && !sync.checked(draft)));
        for (int i = 0; i < 4; i++) {
            int flag = 1 << i;
            panel.child(
                Scada
                    .button(
                        () -> optionLabel(flag),
                        () -> flag != WorkshopBay.FACE || serviceFits(),
                        () -> false,
                        () -> toggle(flag))
                    .pos(10 + i % 2 * 94, 43 + i / 2 * 19)
                    .size(90, 17)
                    .setEnabledIf(w -> !campus.open() && sections && !routing() && !staging() && draft.bay != null));
        }
    }

    private String optionLabel(int flag) {
        WorkshopBay bay = draft.bay;
        if (bay == null) return "";
        switch (flag) {
            case WorkshopBay.FRAME:
                return I18n.format(bay.option(flag) ? "gtie.plan.industrial" : "gtie.plan.clean");
            case WorkshopBay.WINDOW:
                return material(bay.window);
            case WorkshopBay.LIGHT:
                return I18n.format("gtie.plan.light") + " ×" + (bay.option(flag) ? 2 : 1);
            default:
                if (bay.control()) return "MK I " + (ControlWalk.panelZ(draft) == 0 ? "-Z" : "+Z");
                if (bay.gallery()) return I18n.format(
                    bay.option(flag) ? "gtie.plan.no_duct"
                        : serviceFits() ? "gtie.plan.with_duct" : "gtie.plan.need_z");
                return I18n.format("gtie.plan.front") + (bay.option(flag) ? " +Z" : " -Z");
        }
    }

    private static String material(Cell type) {
        return I18n.format("gtie.plan." + WorkshopBay.key(type));
    }

    private void stageDetails() {
        if (!sync.checked(draft)) {
            Scada.text(I18n.format("gtie.plan." + sync.label(draft)), 6, 12, Scada.WARN);
            return;
        }
        int next = bill.nextStage();
        int count = bill.stages.missing.length;
        if (next < 0 || next == count) {
            Scada.text(I18n.format(next < 0 ? "gtie.plan.refused" : "gtie.plan.ready"), 6, 12, TEXT);
            return;
        }
        int x = draft.corner.x + next * 3;
        int add = bill.stages.missing[next];
        Scada.text(I18n.format("gtie.plan.phase", next + 1, count, add), 6, 8, CYAN);
        Scada.text("X " + x + " .. " + (x + 2), 6, 23, TEXT);
        materials(bill.stages.needs[next], 43);
        Scada.text(I18n.format("gtie.plan.later", bill.add - add), 6, 92, TEXT);
        Scada.text(I18n.format("gtie.plan.resurvey"), 6, 108, Scada.WARN);
    }

    private void bayDetails() {
        if (routing()) {
            routeDetails();
            return;
        }
        if (staging()) {
            stageDetails();
            return;
        }
        if (bill == null) {
            Scada.text(I18n.format(room() ? "gtie.plan.start" : "gtie.plan.space"), 6, 74, room() ? TEXT : Scada.WARN);
            Scada.text(I18n.format("gtie.plan.bridge_size"), 6, 88, galleryRoom() ? TEXT : Scada.WARN);
            Scada.text(I18n.format("gtie.plan.walk_size"), 6, 102, controlRoom() ? TEXT : Scada.WARN);
            Scada.text(I18n.format("gtie.plan.threshold"), 6, 116, CYAN);
            return;
        }
        boolean gallery = draft.bay.gallery();
        boolean control = draft.bay.control();
        String size = gallery || control ? draft.width + " × " + draft.depth + " × 4"
            : draft.width / 3 + " × 3 × " + draft.depth + " × 4";
        Scada.text(size, 6, 64, CYAN);
        if (bill.conflict != null) {
            Pos pos = bill.conflict;
            Scada.text(
                I18n.format(bill.outlet ? "gtie.plan.outlet" : "gtie.plan.service", MachineFaces.axis(bill.face)),
                6,
                81,
                Scada.BLOCKED);
            Scada.text("GT  " + pos.x + " / " + pos.y + " / " + pos.z, 6, 95, TEXT);
            Scada.text(I18n.format("gtie.plan.move"), 6, 109, Scada.WARN);
            return;
        }
        if (bill.problem != null) {
            Pos pos = bill.problem;
            Scada.text(I18n.format("gtie.plan." + bill.reason), 6, 81, Scada.BLOCKED);
            Scada.text(pos.x + " / " + pos.y + " / " + pos.z, 6, 95, TEXT);
            Scada.text(
                I18n.format("gtie.plan." + ("closer".equals(bill.reason) ? "refused" : "shift")),
                6,
                109,
                Scada.WARN);
            return;
        }
        if (!bill.clear()) {
            String message = !bill.outside ? "gtie.plan.shift"
                : control ? "gtie.plan.walk_size" : gallery ? "gtie.plan.bridge_size" : "gtie.plan.space";
            Scada.text(I18n.format(message), 6, 82, Scada.WARN);
            Scada.text(I18n.format("gtie.plan.border1"), 6, 100, TEXT);
            return;
        }
        if (control) {
            boolean pending = bill.needs[Cell.TERMINAL.ordinal()] > 0;
            Scada.text(
                I18n.format(pending ? "gtie.plan.future" : "gtie.plan.inspect"),
                86,
                64,
                pending ? Scada.WARN : TEXT);
        } else if (gallery) Scada.text(
            I18n.format(draft.bay.option(WorkshopBay.FACE) ? "gtie.plan.risers" : "gtie.plan.gallery"),
            86,
            64,
            TEXT);
        else Scada.text(I18n.format("gtie.plan.estimate", draft.bay.aisleLight(draft)), 86, 64, TEXT);
        if (!sync.checked(draft)) return;
        materials(bill.needs, 79);
    }

    private void materials(int[] needs, int top) {
        int index = 0;
        for (Cell cell : Cell.values()) {
            if (cell == Cell.STEPS_WEST) continue;
            int count = needs[cell.ordinal()];
            if (cell == Cell.STEPS_EAST) count += needs[Cell.STEPS_WEST.ordinal()];
            if (count == 0) continue;
            int x = 6 + (index % 2) * 94, y = top + index / 2 * 13;
            Scada.text(Gallery.stair(cell) ? I18n.format("gtie.plan.steps") : material(cell), x, y, TEXT);
            String n = String.valueOf(count);
            Scada.text(n, x + 86 - Scada.width(n), y, Scada.ACTION);
            index++;
        }
    }

    private boolean toggleEditor() {
        if (draft == null) {
            PlatformDraft saved = sync.saved();
            if (saved == null && !"refused".equals(sync.label(PlatformDraft.EMPTY))) return false;
            draft = saved != null && saved.fits(page) ? saved
                : PlatformDraft.local(page, 0, 0, 0, Math.min(2, page.width), Math.min(2, page.depth));
        }
        sections = reserving = false;
        planning = !planning;
        library = false;
        comparing = false;
        layers = page.height;
        project();
        return true;
    }

    private void editor(ModularPanel panel, PlatformSync sync) {
        panel.child(
            Scada.button(() -> "9×9", () -> true, () -> false, this::showMap)
                .pos(244, 2)
                .size(41, 16)
                .setEnabledIf(w -> planning && local()));
        panel.child(
            Scada.button(() -> "3D", () -> true, () -> false, this::toggleEditor)
                .pos(199, 2)
                .size(42, 16)
                .setEnabledIf(w -> planning && local()));
        panel.child(
            Scada.button(() -> I18n.format("gtie.plan.edit"), () -> true, () -> !machineSelected(), this::toggleEditor)
                .pos(199, 2)
                .size(86, 16)
                .setEnabledIf(w -> !planning && local()));
        panel.child(
            Scada.button(
                () -> I18n.format(
                    comparing ? "gtie.plan.model"
                        : draft != null && !draft.canGrade(page) ? "gtie.plan.smaller" : "gtie.plan.grade"),
                () -> planning && (comparing || sync.sites()
                    .intersecting(draft) == null && safe()
                    && draft.canGrade(page)
                    && sync.saved() != null),
                () -> false,
                () -> {
                    if (comparing) {
                        comparing = false;
                        return true;
                    }
                    if (!sync.compare(draft)) return false;
                    sections = false;
                    reserving = false;
                    library = false;
                    comparing = true;
                    lower = upper = null;
                    return true;
                })
                .pos(119, 2)
                .size(77, 16)
                .setEnabledIf(w -> !campus.open() && planning));
        panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.plan.undo"),
                    () -> !undo.isEmpty(),
                    () -> false,
                    () -> move(undo.pop(), redo))
                .pos(9, 148)
                .size(52, 18)
                .setEnabledIf(w -> !campus.open() && planning));
        panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.plan.redo"),
                    () -> !redo.isEmpty(),
                    () -> false,
                    () -> move(redo.pop(), undo))
                .pos(64, 148)
                .size(52, 18)
                .setEnabledIf(w -> !campus.open() && planning));
        panel
            .child(
                Scada
                    .button(
                        () -> I18n.format(
                            routing() ? "gtie.cable.show" : staging() ? "gtie.plan.send_phase" : "gtie.plan.world"),
                        this::canProject,
                        () -> true,
                        () -> sync.project(draft, staging(), routing() ? route : null))
                    .pos(119, 148)
                    .size(77, 18)
                    .setEnabledIf(w -> !campus.open() && planning));
        String[] axes = { "X", "Y", "Z", "X ×", "Z ×" };
        for (int index = 0; index < 5; index++) {
            final int field = index;
            int row = 23 + index * 17;
            panel.child(change(field, row, -1));
            panel.child(change(field, row, 1));
            panel.child(
                TerminalView
                    .label(
                        IKey.dynamic(() -> draft == null ? "" : axes[field] + "  " + dimensions()[field]),
                        226,
                        row + 3,
                        49,
                        TEXT)
                    .setEnabledIf(w -> !campus.open() && planning));
        }
        int[] colors = { CYAN, 0xffff8585, 0xffffc964, 0xffeeeeee };
        String[] names = { "stone", "collision", "low", "unknown" };
        panel.child(
            Scada
                .button(
                    () -> quote == null ? ""
                        : I18n.format("gtie.plan." + draft.finish.key) + " +"
                            + (bill == null ? quote.add
                                : bill.clear() ? String.valueOf(bill.needs[draft.finish.cell.ordinal()]) : "?")
                            + " >",
                    () -> planning,
                    () -> false,
                    () -> edit(draft.withFinish(draft.finish.next())))
                .pos(203, 106)
                .size(96, 15)
                .setEnabledIf(w -> !campus.open() && planning && !routing() && !staging()));
        for (int i = 1; i < 4; i++) {
            final int row = i;
            panel.child(
                TerminalView
                    .label(
                        IKey.dynamic(() -> quote == null ? "" : rightLine(names[row], row)),
                        205,
                        111 + i * 12,
                        93,
                        colors[i])
                    .setEnabledIf(w -> !campus.open() && planning));
        }
        panel.child(
            Scada
                .button(
                    () -> I18n.format(
                        "gtie.plan." + (draft != null && locked() ? "locked"
                            : !safe() ? "fix" : sync.label(draft == null ? PlatformDraft.EMPTY : draft))),
                    () -> planning && !reserving
                        && safe()
                        && !locked()
                        && ("save".equals(sync.label(draft)) || "replace".equals(sync.label(draft))),
                    () -> true,
                    () -> sync.request(draft))
                .pos(204, 162)
                .size(94, 19)
                .setEnabledIf(w -> !campus.open() && planning));
    }

    private boolean safe() {
        return bill == null || bill.clear();
    }

    private String rightLine(String label, int row) {
        if (bill == null) return I18n.format("gtie.plan." + label) + "  " + quantity(row);
        if (bill.outside) return I18n.format("gtie.plan.border" + row);
        if (row == 1) return I18n.format("gtie.plan.collision") + "  " + bill.blocked;
        if (row == 2 && bill.ports > 0) return I18n.format("gtie.plan.ports") + "  " + bill.ports;
        if (row == 2) return I18n.format("gtie.plan.aisle") + "  " + (bill.aisle + bill.edge);
        return I18n.format("gtie.plan.unknown") + "  " + bill.unknown;
    }

    private String quantity(int row) {
        return String.valueOf(row == 1 ? quote.conflict : row == 2 ? quote.low : quote.unknown);
    }

    private int[] dimensions() {
        return new int[] { draft.corner.x - page.origin.x, draft.corner.y - page.origin.y,
            draft.corner.z - page.origin.z, draft.width, draft.depth };
    }

    private ButtonWidget<?> change(int field, int row, int delta) {
        IKey sign = IKey.str(delta < 0 ? "§0-" : "§0+");
        return new ButtonWidget<>().pos(delta < 0 ? 204 : 280, row)
            .size(18, 16)
            .overlay(new Rectangle().color(0xff96b9ca), sign)
            .hoverOverlay(new Rectangle().color(0xffdcffff), sign)
            .setEnabledIf(w -> !campus.open() && planning)
            .onMousePressed(button -> {
                if (button != 0 || draft == null) return false;
                int[] values = dimensions();
                values[field] += field == 3 && draft.bay != null ? 3 * delta : delta;
                PlatformDraft moved = PlatformDraft.local(page, values[0], values[1], values[2], values[3], values[4]);
                if (moved != null) edit(
                    moved.withFinish(draft.finish)
                        .withStyle(draft.style()));
                return true;
            });
    }

    private ButtonWidget<?> control(int x, String key, int turn, int delta) {
        return new ButtonWidget<>().background(new Rectangle().color(Scada.RULE))
            .pos(x, 191)
            .size(25, 19)
            .overlay(IKey.str(key))
            .onMousePressed(button -> {
                if (button != 0) return false;
                angle = (angle + turn + 360) % 360;
                layers = Math.max(1, Math.min(page.height, layers + delta));
                project();
                return true;
            });
    }

    private static int color(Cell type) {
        switch (type) {
            case ACTIVE:
                return 0x64ff97;
            case IDLE:
                return 0x51b7ff;
            case NETWORK:
                return 0xffb543;
            case UNSUPPORTED:
                return 0xc3a1e4;
            case PRIVATE:
                return 0xff7378;
            case UNKNOWN:
                return 0xe5e9ed;
            default:
                return 0x829bac;
        }
    }

    private final class Voxel {

        final int col, row, level;
        final Cell type;
        final double x, y, distance;

        Voxel(int col, int row, int level, Cell type) {
            this.col = col;
            this.row = row;
            this.level = level;
            this.type = type;
            double dx = col - (page.width - 1) * .5, dz = row - (page.depth - 1) * .5,
                dy = level - (page.height - 1) * .5;
            double away = dx * sin + dz * cos;
            x = 96 + unit * (dx * cos - dz * sin);
            y = 62 + unit * (away * TILT - dy * UP);
            distance = away * UP + dy * TILT;
        }

        int preview;

        void draw(Tessellator mesh) {
            int rgb = preview == 0 ? color(type) : preview;
            double h = unit * (type == Cell.UNKNOWN ? .18 : .47);
            double ax = h * cos, az = h * sin * TILT, bx = -h * sin, bz = h * cos * TILT, top = y - h * UP;
            face(mesh, rgb, x, top, ax, az, bx, bz);
            face(mesh, shade(rgb, .76), x + Math.copySign(1, sin) * ax, y + Math.abs(az), bx, bz, 0, h * UP);
            face(mesh, shade(rgb, .53), x + Math.copySign(1, cos) * bx, y + Math.abs(bz), ax, az, 0, h * UP);
        }
    }

    private void project() {
        visible.clear();
        machines.clear();
        quote = planning ? new PlatformDraft.Quote(page, draft) : null;
        bill = planning && draft.bay != null ? new WorkshopBay.Bill(page, draft, null) : null;
        java.util.Arrays.fill(counts, 0);
        sin = Math.sin(Math.toRadians(angle));
        cos = Math.cos(Math.toRadians(angle));
        double span = Math.hypot(page.width, page.depth);
        unit = Math.min(36, Math.min(180 / span, 112 / (span * TILT + page.height * UP)));
        for (int y = 0; y < layers; y++) {
            for (int z = 0; z < page.depth; z++) {
                for (int x = 0; x < page.width; x++) {
                    Cell type = page.at(x, y, z);
                    if (bill != null && x >= quote.x
                        && x < quote.x + draft.width
                        && z >= quote.z
                        && z < quote.z + draft.depth
                        && y >= quote.y
                        && y < quote.y + 4) {
                        Cell target = draft.bay.target(draft, x - quote.x, y - quote.y, z - quote.z);
                        if (target != Cell.AIR || type != Cell.AIR) {
                            Voxel voxel = new Voxel(x, z, y, type);
                            voxel.preview = type == Cell.UNKNOWN || type == Cell.UNSUPPORTED || type == Cell.PRIVATE
                                ? 0xe5e9ed
                                : type == target ? 0x60da96 : type == Cell.AIR ? WorkshopBay.color(target) : 0xf75c56;
                            visible.add(voxel);
                        }
                    } else if (type != Cell.AIR) {
                        counts[category(type).ordinal()]++;
                        visible.add(new Voxel(x, z, y, type));
                    }
                }
            }
        }
        visible.sort(Comparator.comparingDouble(v -> v.distance));
        Pos o = page.origin;
        for (Voxel v : visible) {
            if (MachineFaces.present(page.code(v.col, v.level, v.row)))
                machines.add(new Pos(o.dimension, o.x + v.col, o.y + v.level, o.z + v.row));
        }
    }

    private static int shade(int rgb, double factor) {
        return (int) ((rgb >> 16) * factor) << 16 | (int) ((rgb >> 8 & 255) * factor) << 8
            | (int) ((rgb & 255) * factor);
    }

    private static void face(Tessellator mesh, int rgb, double x, double y, double ax, double ay, double bx,
        double by) {
        mesh.setColorOpaque_I(rgb);
        mesh.addVertex(x - ax - bx, y - ay - by, 0);
        mesh.addVertex(x + ax - bx, y + ay - by, 0);
        mesh.addVertex(x + ax + bx, y + ay + by, 0);
        mesh.addVertex(x - ax + bx, y - ay + by, 0);
    }

    private void overlay(Tessellator mesh) {
        if (bill != null || quote == null || quote.y >= layers) return;
        for (int i = 0; i < draft.width; i++) {
            for (int j = 0; j < draft.depth; j++) {
                Voxel cell = new Voxel(quote.x + i, quote.z + j, quote.y, Cell.AIR);
                PlatformDraft.Mark mark = quote.marks[i][j];
                int rgb;
                switch (mark) {
                    case COLLISION:
                        rgb = 0xff6666;
                        break;
                    case LOW:
                        rgb = 0xffbf55;
                        break;
                    case UNKNOWN:
                        rgb = 0xeeeeee;
                        break;
                    case KEEP:
                        rgb = 0x87aaaf;
                        break;
                    default:
                        rgb = 0x55eeff;
                }
                double r = unit * .46;
                face(mesh, rgb, cell.x, cell.y, r * cos, r * sin * TILT, -r * sin, r * cos * TILT);
                r *= .57;
                face(mesh, 0x1e4659, cell.x, cell.y, r * cos, r * sin * TILT, -r * sin, r * cos * TILT);
            }
        }
    }

    private void reservationMarks(Tessellator mesh) {
        SiteReservations sites = sync.sites();
        if (sites.size() == 0) return;
        for (int x = 0; x < page.width; x++) {
            for (int z = 0; z < page.depth; z++) {
                if (!sites.contains(page.origin.dimension, page.origin.x + x, page.origin.z + z)) continue;
                int level = layers - 1;
                while (level > 0 && page.at(x, level, z) == Cell.AIR) level--;
                if (quote != null && quote.y < layers
                    && x >= quote.x
                    && z >= quote.z
                    && x < quote.x + draft.width
                    && z < quote.z + draft.depth) level = quote.y;
                Voxel v = new Voxel(x, z, level, Cell.AIR);
                double r = Math.max(1.5, unit * .22);
                face(mesh, 0xffc34f, v.x, v.y, r, 0, 0, r);
                face(mesh, 0x312719, v.x, v.y, r * .65, 0, 0, r * .25);
            }
        }
    }

    private void comparison() {
        if (!sync.graded(draft)) {
            Scada.text(I18n.format("gtie.plan." + sync.label(draft)), 8, 12, Scada.WARN);
            return;
        }
        if (lower == null) {
            lower = new PlatformGrade(page, draft, draft.corner.y, pin);
            upper = new PlatformGrade(page, draft, draft.corner.y + 1, pin);
        }
        Scada.text(I18n.format("gtie.plan.terrain"), 6, 5, Scada.ACTION);
        Scada.text("Y " + draft.corner.y, 98, 22, Scada.TEXT);
        Scada.text("Y " + (draft.corner.y + 1), 147, 22, Scada.TEXT);
        String[] labels = { "cut", "fill", "blocked", "unknown" };
        for (int i = 0; i < 4; i++) Scada.text(I18n.format("gtie.plan." + labels[i]), 6, 38 + i * 15, Scada.TEXT);
        numbers(lower, 98);
        numbers(upper, 147);
        Scada.text(I18n.format("gtie.plan.gross"), 6, 101, Scada.MUTED);
        Scada.text(I18n.format("gtie.plan.clear"), 6, 114, Scada.MUTED);
    }

    private static void numbers(PlatformGrade grade, int x) {
        Scada.text(grade.complete() ? String.valueOf(grade.cut) : "—", x, 38, Scada.TEXT);
        Scada.text(grade.complete() ? String.valueOf(grade.fill) : "—", x, 53, Scada.TEXT);
        Scada.text(String.valueOf(grade.blocked), x, 68, grade.blocked > 0 ? Scada.BLOCKED : Scada.GOOD);
        Scada.text(String.valueOf(grade.unknown), x, 83, grade.unknown > 0 ? Scada.WARN : Scada.GOOD);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (library) return;
        if (sections) {
            bayDetails();
            return;
        }
        if (reserving) {
            reservationDetails();
            return;
        }
        if (planning && comparing) {
            comparison();
            return;
        }
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT);
        try {
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_DEPTH_TEST);
            GL11.glDisable(GL11.GL_CULL_FACE);
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawingQuads();
            for (int z = 0; z < page.depth; z++) {
                for (int x = 0; x < page.width; x++) {
                    double dx = x - (page.width - 1) * .5, dz = z - (page.depth - 1) * .5, r = unit * .48;
                    face(
                        mesh,
                        (x + z) % 2 == 0 ? 0x284754 : 0x203d4b,
                        96 + unit * (dx * cos - dz * sin),
                        62 + unit * ((dx * sin + dz * cos) * TILT + page.height * .5 * UP),
                        r * cos,
                        r * sin * TILT,
                        -r * sin,
                        r * cos * TILT);
                }
            }
            for (Voxel v : visible) v.draw(mesh);
            overlay(mesh);
            reservationMarks(mesh);
            // Keep running machine markers visible even behind walls.
            for (Voxel v : visible) {
                if (pin != null && v.col == pin.x - page.origin.x
                    && v.row == pin.z - page.origin.z
                    && v.level == pin.y - page.origin.y) {
                    double extent = Math.max(3, unit * .38);
                    face(mesh, 0xffda62, v.x, v.y, extent, 0, 0, extent);
                    face(mesh, 0x21363c, v.x, v.y, extent * .55, 0, 0, extent * .55);
                    continue;
                }
                if (bill != null && bill.conflict != null
                    && v.col == bill.conflict.x - page.origin.x
                    && v.row == bill.conflict.z - page.origin.z
                    && v.level == bill.conflict.y - page.origin.y) {
                    double size = Math.max(3, unit * .35);
                    face(mesh, Scada.BLOCKED, v.x, v.y, size, 0, 0, size);
                    face(mesh, 0x21363c, v.x, v.y, size * .6, 0, 0, size * .6);
                    continue;
                }
                if (v.type != Cell.ACTIVE) continue;
                double r = Math.max(1.5, unit * .12);
                face(mesh, 0x11252a, v.x, v.y, r + .75, 0, 0, r + .75);
                face(mesh, color(Cell.ACTIVE), v.x, v.y, r, 0, 0, r);
            }
            mesh.draw();
        } finally {
            GL11.glPopAttrib();
        }
    }
}
