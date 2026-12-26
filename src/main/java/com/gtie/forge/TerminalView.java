package com.gtie.forge;

import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;
import java.util.function.BiFunction;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityClientPlayerMP;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.FreeSlots;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalPage.Location;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.domain.TerminalQuery.Filter;
import com.gtie.forge.TerminalUI.PageSync;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.TierEU;

@SideOnly(Side.CLIENT)
final class TerminalView {

    private static final int TEXT = Scada.TEXT, CYAN = Scada.INCOMING;

    // Group both split filters in the UI without renumbering wire selectors or changing the No reading shortcut.
    private static final List<Filter> FILTERS = Arrays.asList(
        Filter.ALL,
        Filter.UNLOADED,
        Filter.DISCONNECTED,
        Filter.AT_BREAK,
        Filter.NO_POWER,
        Filter.WAITING,
        Filter.ACTIVE,
        Filter.IDLE,
        Filter.UNAVAILABLE,
        Filter.ERROR,
        Filter.STALE,
        Filter.MULTI_COVER,
        Filter.NEAREST,
        Filter.LOWEST_CHARGE,
        Filter.EMPTY_BUFFER,
        Filter.NO_READING);
    private static final Face[] FACES = Face.values();

    private TerminalView() {}

    static boolean currentWindow(PageSync sync) {
        EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
        return sync.isValid() && player != null
            && player.openContainer == sync.getSyncManager()
                .getContainer();
    }

    private static final class Search extends TextFieldWidget {

        private final PageSync sync;
        private String previous = "";
        private String language;

        Search(PageSync sync) {
            this.sync = sync;
            setMaxLength(TerminalQuery.MAX_LENGTH);
            setPattern(Pattern.compile("[0-9 -]*"));
            autoUpdateOnChange(true);
            refreshHint();
            tooltipDynamic(
                t -> t.addLine(
                    IKey.lang(
                        sync.feed.query().filter == Filter.AT_BREAK ? "gtie.terminal.break_search"
                            : "gtie.terminal.search_help"))).tooltipAutoUpdate(true);
        }

        private void refreshHint() {
            language = Minecraft.getMinecraft().gameSettings.language;
            hintText(I18n.format("gtie.terminal.search"));
        }

        @Override
        public void onUpdate() {
            super.onUpdate();
            if (!language.equals(Minecraft.getMinecraft().gameSettings.language)) refreshHint();
            // Also catch value changes applied by ModularUI on focus loss.
            selectCoordinates();
            sync.sendSelection();
        }

        @Override
        protected void onTextChanged() {
            super.onTextChanged();
            // Hide the old rows before the next frame. Only onUpdate may send the search.
            selectCoordinates();
        }

        private void selectCoordinates() {
            String text = getText();
            if (!previous.equals(text)) {
                previous = text;
                TerminalQuery q = sync.feed.query();
                sync.feed.select(TerminalQuery.select(text, q.filter, q.face));
            }
        }

        private void showQuery() {
            String coordinates = sync.feed.query().coordinates;
            previous = coordinates;
            setText(coordinates);
            handler.setCursor(0, 0, false);
            getStringValue().setStringValue(coordinates);
        }

        boolean focus(TerminalQuery query) {
            if (!currentWindow(sync) || !sync.feed.focus(query, PageSync.now())) return false;
            showQuery();
            return true;
        }

        boolean focusState(int slot, Row shown) {
            if (!currentWindow(sync) || !sync.feed.focusState(slot, shown, PageSync.now())) return false;
            showQuery();
            return true;
        }

        boolean focusUnpowered(TerminalProtocol shown) {
            if (!currentWindow(sync) || !sync.feed.focusUnpowered(shown, PageSync.now())) return false;
            showQuery();
            return true;
        }

        boolean reset(int button) {
            if (!currentWindow(sync)) return false;
            if (button == 0) sync.feed.select(TerminalQuery.ALL);
            else if (button != 1 || !sync.feed.back(PageSync.now())) return false;
            showQuery();
            return true;
        }
    }

    private static boolean cycle(PageSync sync, int button, boolean byFace) {
        if (button != 0 && button != 1) return false;
        TerminalQuery q = sync.feed.query();
        int step = button == 0 ? 1 : -1;
        if (byFace) {
            int old = q.face == null ? 0 : q.face.ordinal() + 1;
            int next = Math.floorMod(old + step, FACES.length + 1);
            sync.feed.select(TerminalQuery.select(q.coordinates, q.filter, next == 0 ? null : FACES[next - 1]));
        } else {
            int next = Math.floorMod(FILTERS.indexOf(q.filter) + step, FILTERS.size());
            sync.feed.select(TerminalQuery.select(q.coordinates, FILTERS.get(next), q.face));
        }
        return true;
    }

    private static String filter(PageSync sync) {
        return I18n.format(
            "gtie.terminal." + sync.feed.query().filter.name()
                .toLowerCase(Locale.ROOT));
    }

    private static String faceFilter(PageSync sync) {
        Face face = sync.feed.query().face;
        return I18n.format("gtie.terminal." + (face == null ? "all_faces" : "face." + face.ordinal()));
    }

    private static String message(PageSync sync) {
        if (sync.feed.interrupted(PageSync.now())) return I18n.format("gtie.terminal.interrupted");
        TerminalProtocol current = sync.display();
        if (current == null) return I18n.format("gtie.terminal.updating");
        if (current.page.total != 0) return "";
        return I18n
            .format(TerminalQuery.ALL.equals(sync.feed.query()) ? "gtie.terminal.empty" : "gtie.terminal.no_matches");
    }

    private static ControllerPower power(PageSync sync) {
        TerminalProtocol current = sync.display();
        return current == null ? ControllerPower.UNAVAILABLE : current.power;
    }

    private static String controller(ControllerPower power) {
        if (power == ControllerPower.UNAVAILABLE) return "";
        return I18n.format(
            "gtie.terminal.mk1." + power.status.name()
                .toLowerCase(Locale.ROOT),
            power.stored);
    }

    private static ButtonWidget<?> secondary() {
        return new ButtonWidget<>().background(new Rectangle().color(Scada.RULE))
            .hoverBackground(new Rectangle().color(Scada.SURFACE));
    }

    static void populate(ModularPanel panel, PageSync sync) {
        panel.background(new Rectangle().color(Scada.CANVAS));
        TerminalPowerView power = new TerminalPowerView(sync);
        panel.child(label(IKey.lang("tile.gtie.industrial_terminal.name"), 8, 5, 144, TEXT));
        Search search = new Search(sync);
        panel.child(
            new ControllerCell(sync, search).pos(156, 5)
                .size(132, 10)
                .color(TEXT)
                .shadow(false)
                .textAlign(Alignment.CenterRight));
        panel.child(
            search.pos(6, 17)
                .size(136, 16));
        panel.child(
            secondary().pos(145, 17)
                .size(92, 16)
                .overlay(
                    IKey.dynamic(() -> filter(sync))
                        .color(Scada.TEXT))
                .tooltipDynamic(t -> {
                    Filter selected = sync.feed.query().filter;
                    if (selected == Filter.EMPTY_BUFFER) t.addLine(IKey.lang("gtie.terminal.empty_buffer_help"));
                    if (selected == Filter.LOWEST_CHARGE) t.addLine(IKey.lang("gtie.terminal.lowest_charge_help"));
                    if (selected == Filter.NEAREST) t.addLine(IKey.lang("gtie.terminal.nearest_help"));
                    if (selected == Filter.MULTI_COVER) t.addLine(IKey.lang("gtie.terminal.multi_cover_help"));
                    t.addLine(IKey.lang("gtie.terminal.filter_help"));
                })
                .tooltipAutoUpdate(true)
                .onMousePressed(button -> cycle(sync, button, false)));
        panel.child(
            secondary().pos(239, 17)
                .size(38, 16)
                .overlay(
                    IKey.dynamic(() -> faceFilter(sync))
                        .color(Scada.TEXT))
                .tooltipDynamic(t -> t.addLine(IKey.lang("gtie.terminal.face_help")))
                .onMousePressed(button -> cycle(sync, button, true)));
        panel.child(
            secondary().pos(279, 17)
                .size(25, 16)
                .overlay(
                    IKey.str("x")
                        .color(Scada.TEXT))
                .tooltipDynamic(t -> {
                    t.addLine(IKey.lang("gtie.terminal.reset"));
                    if (sync.feed.canReturn(PageSync.now())) t.addLine(IKey.lang("gtie.terminal.back"));
                })
                .tooltipAutoUpdate(true)
                .onMousePressed(search::reset));
        panel.child(
            new Rectangle().color(Scada.CANVAS)
                .asWidget()
                .pos(5, 36)
                .size(300, 176));
        panel.child(label(IKey.lang("gtie.terminal.position"), 10, 38, 132, CYAN));
        panel.child(label(IKey.lang("gtie.terminal.state"), 145, 38, 76, CYAN));
        panel.child(label(IKey.lang("gtie.terminal.energy"), 218, 38, 82, CYAN).textAlign(Alignment.CenterRight));
        for (int i = 0; i < TerminalPage.SIZE; i++) {
            final int slot = i;
            int y = 50 + i * 10;
            if (i % 2 == 0) panel.child(
                new Rectangle().color(Scada.SURFACE)
                    .asWidget()
                    .pos(6, y)
                    .size(298, 10));
            panel.child(
                new PositionCell(sync, slot, search).pos(10, y)
                    .size(133, 10)
                    .color(TEXT)
                    .shadow(false));
            panel.child(
                new StatusCell(sync, slot, search).pos(145, y)
                    .size(75, 10)
                    .color(() -> color(row(sync, slot)))
                    .shadow(false));
            panel.child(
                new EnergyCell(sync, slot, search).pos(219, y)
                    .size(81, 10)
                    .color(TEXT)
                    .shadow(false)
                    .textAlign(Alignment.CenterRight));
        }
        panel.child(label(IKey.dynamic(() -> message(sync)), 10, 120, 290, TEXT).textAlign(Alignment.Center));
        // At 320 x 240, NEI places two buttons over the first 39 pixels of the footer.
        panel.child(label(IKey.dynamic(() -> page(sync.display())), 66, 218, 138, TEXT).textAlign(Alignment.Center));
        panel.child(
            secondary().pos(44, 215)
                .size(20, 16)
                .overlay(
                    IKey.str("<")
                        .color(Scada.TEXT))
                .onMousePressed(button -> button == 0 && sync.feed.turn(-1, PageSync.now())));
        panel.child(
            secondary().pos(278, 215)
                .size(26, 16)
                .overlay(
                    IKey.str(">")
                        .color(Scada.TEXT))
                .onMousePressed(button -> button == 0 && sync.feed.turn(1, PageSync.now())));
        // Keep the original sensor cells, search and navigation in place across the two views.
        for (IWidget child : panel.getChildren()) {
            if (child instanceof Widget<?>) ((Widget<?>) child).setEnabledIf(w -> !power.open);
        }
        panel.child(power.pos(0, 0));
        panel.child(Scada.button(() -> I18n.format("gtie.supply_mv.open"), () -> true, () -> true, () -> {
            if (search.isFocused()) search.getContext()
                .removeFocus();
            power.open = true;
            return true;
        })
            .pos(208, 215)
            .size(66, 16)
            .setEnabledIf(w -> !power.open));
        panel.child(Scada.button(() -> I18n.format("gtie.supply_mv.back"), () -> true, () -> true, () -> {
            power.open = false;
            return true;
        })
            .pos(44, 212)
            .size(222, 18)
            .setEnabledIf(w -> power.open));
        panel.child(ButtonWidget.panelCloseButton());
    }

    // Long negative coordinates and translated headings must never wrap into the next sensor row.
    private static class Cell extends TextWidget<Cell> {

        private final int width;

        Cell(IKey key, int width) {
            super(key);
            this.width = width;
        }

        @Override
        protected void onTextChanged(String text) {
            int pixels = Minecraft.getMinecraft().fontRenderer.getStringWidth(text);
            scale(pixels > width ? (float) width / pixels : 1F);
            super.onTextChanged(text);
        }
    }

    private abstract static class CopyCell extends Cell implements Interactable {

        final PageSync sync;
        private long feedbackUntil;
        String feedback;

        CopyCell(PageSync sync, IKey text, int width) {
            super(text, width);
            this.sync = sync;
        }

        IKey prompt(long now, String action) {
            return IKey.lang(feedback != null && now < feedbackUntil ? feedback : action);
        }

        Result copy(String coordinates) {
            try {
                // GuiScreen.setClipboardString swallows failures. Never read the player's clipboard.
                Toolkit.getDefaultToolkit()
                    .getSystemClipboard()
                    .setContents(new StringSelection(coordinates), null);
                feedback = "gtie.terminal.copied";
            } catch (RuntimeException unavailable) {
                feedback = "gtie.terminal.copy_failed";
            }
            feedbackUntil = PageSync.now() + 1800;
            return Result.SUCCESS;
        }
    }

    private static final class ControllerCell extends CopyCell {

        private static final TerminalQuery UNLOADED = TerminalQuery.of("", State.UNLOADED);
        private final Search search;
        private String shown;
        private int shownUnloaded;
        private TerminalProtocol shownStop;

        ControllerCell(PageSync sync, Search search) {
            super(sync, IKey.dynamic(() -> controller(power(sync))), 132);
            this.search = search;
            tooltipDynamic(t -> {
                long now = PageSync.now();
                TerminalProtocol view = target(now);
                Location location = view == null ? null : view.controller;
                String current = location == null ? null : location.coordinates();
                if (current == null || !current.equals(shown)) feedback = null;
                shown = current;
                shownUnloaded = 0;
                shownStop = null;
                ControllerPower power = view == null ? power(sync) : view.power;
                if (power == ControllerPower.UNAVAILABLE) return;
                t.addLine(
                    IKey.lang(
                        "gtie.diagnostic.mk1." + power.status.name()
                            .toLowerCase(Locale.ROOT),
                        power.stored,
                        ControllerPower.CAPACITY,
                        ControllerPower.COST));
                t.addLine(IKey.lang("gtie.power.reserve", power.reserveTicks()));
                if (power.hasFlow()) t.addLine(IKey.lang("gtie.power.flow", power.receivedEU, power.spentEU));
                long needed = power.spaceNeeded(TierEU.MV);
                if (needed > 0) t.addLine(IKey.lang("gtie.power.space", TierEU.MV, needed));
                if (shown != null) {
                    FreeSlots slots = view.slots;
                    if (slots != null) {
                        t.addLine(IKey.lang("gtie.terminal.free_slots", slots.cables, slots.sensors, slots.terminals));
                        if (slots.unloadedSensors > 0 && !UNLOADED.equals(sync.feed.query())) {
                            shownUnloaded = slots.unloadedSensors;
                            t.addLine(IKey.lang("gtie.terminal.show_unloaded", shownUnloaded));
                        } else if (sync.feed.powerSearchTarget(now) == view) {
                            shownStop = view;
                            t.addLine(IKey.lang("gtie.terminal.find_unpowered"));
                        }
                    }
                    t.addLine(IKey.lang("gtie.terminal.controller_at", shown));
                    addOffset(t, location);
                    t.addLine(prompt(now, "gtie.terminal.copy"));
                }
            }).tooltipAutoUpdate(true);
        }

        private TerminalProtocol target(long now) {
            return currentWindow(sync) ? sync.feed.controllerDetails(now) : null;
        }

        @Override
        public Result onMousePressed(int button) {
            // Never substitute a new address between drawing the tooltip and receiving the click.
            TerminalProtocol current = target(PageSync.now());
            if (current != null && current.controller.coordinates()
                .equals(shown)) {
                if (button == 0) return copy(shown);
                if (button == 1 && shownUnloaded > 0
                    && current.slots != null
                    && current.slots.unloadedSensors == shownUnloaded
                    && search.focus(UNLOADED)) return Result.SUCCESS;
                if (button == 1 && shownStop != null && search.focusUnpowered(shownStop)) {
                    shownStop = null;
                    return Result.SUCCESS;
                }
                return Result.IGNORE;
            }
            shown = null;
            feedback = null;
            return Result.IGNORE;
        }
    }

    private static final class EnergyCell extends Cell implements Interactable {

        private final PageSync sync;
        private final int slot;
        private final Search search;
        private Row shown;

        EnergyCell(PageSync sync, int slot, Search search) {
            super(IKey.dynamic(() -> energy(row(sync, slot))), 81);
            this.sync = sync;
            this.slot = slot;
            this.search = search;
            tooltipDynamic(t -> {
                shown = null;
                Row current = currentWindow(sync) ? sync.feed.detailTarget(slot, PageSync.now()) : null;
                if (current == null || !current.hasReading()) return;
                Locale locale = Locale.forLanguageTag(Minecraft.getMinecraft().gameSettings.language.replace('_', '-'));
                NumberFormat eu = NumberFormat.getIntegerInstance(locale);
                t.addLine(IKey.lang("gtie.terminal.stored", eu.format(current.stored)));
                t.addLine(IKey.lang("gtie.terminal.capacity", eu.format(current.capacity)));
                if (current.capacity == 0) t.addLine(IKey.lang("gtie.terminal.no_capacity"));
                else t.addLine(IKey.lang("gtie.terminal.fill", fill(current.stored, current.capacity, locale)));
                TerminalQuery target = sync.feed.chargeTarget(current);
                if (target != null) {
                    shown = current;
                    t.addLine(
                        IKey.lang(
                            target.filter == Filter.EMPTY_BUFFER ? "gtie.terminal.focus_empty"
                                : "gtie.terminal.focus_charge"));
                }
            }).tooltipAutoUpdate(true);
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 1) return Result.IGNORE;
            Row selected = shown;
            shown = null;
            if (!currentWindow(sync) || !sync.feed.focusCharge(slot, selected, PageSync.now())) return Result.IGNORE;
            search.showQuery();
            return Result.SUCCESS;
        }
    }

    private static final class StatusCell extends CopyCell {

        private final int slot;
        private final Search search;
        private Row shown;
        private TerminalProtocol shownStop;

        StatusCell(PageSync sync, int slot, Search search) {
            super(sync, IKey.dynamic(() -> status(row(sync, slot))), 75);
            this.slot = slot;
            this.search = search;
            tooltipDynamic(t -> {
                long now = PageSync.now();
                Row current = currentWindow(sync) ? sync.feed.detailTarget(slot, now) : null;
                if (!sameBreak(current)
                    && (current == null || shownStop == null || !sync.feed.canCopyController(slot, shownStop, now)))
                    feedback = null;
                shown = null;
                shownStop = null;
                if (current == null) return;
                // A packet can arrive after the controller tick, before the first paid sample.
                if (current.state == State.NO_POWER && power(sync).status == ControllerPower.Status.READY) {
                    t.addLine(IKey.lang("gtie.terminal.help.waiting"));
                    return;
                }
                if (current.state == State.DISCONNECTED && current.removedCable != null) {
                    shown = current;
                    t.addLine(IKey.lang("gtie.terminal.break_at", current.removedCable.coordinates()));
                    addOffset(t, current.removedCable);
                    t.addLine(prompt(now, "gtie.terminal.copy_break"));
                    if (!focused(current)) t.addLine(IKey.lang("gtie.terminal.focus_break"));
                    return;
                }
                if (current.state == State.NO_POWER) shownStop = sync.feed.stoppedController(slot, now);
                if (shownStop != null) {
                    ControllerPower power = shownStop.power;
                    if (power.status == ControllerPower.Status.DISABLED)
                        t.addLine(IKey.lang("gtie.terminal.controller_disabled"));
                    else t.addLine(IKey.lang("gtie.terminal.shortfall", ControllerPower.COST - power.stored));
                    t.addLine(IKey.lang("gtie.terminal.controller_at", shownStop.controller.coordinates()));
                    addOffset(t, shownStop.controller);
                    t.addLine(prompt(now, "gtie.terminal.copy_controller"));
                } else {
                    if (current.staleTicks >= 0) t.addLine(IKey.lang("gtie.terminal.sample_age", current.staleTicks));
                    if (current.recipeCheckEU > 0) t.addLine(
                        IKey.lang(
                            "gtie.terminal.help.precharge",
                            current.recipeCheckEU - current.stored,
                            current.recipeCheckEU));
                    else t.addLine(IKey.lang("gtie.terminal.help." + statusKey(current)));
                }
                if (!sync.feed.query()
                    .equals(TerminalQuery.of("", current.state))) {
                    shown = current;
                    t.addLine(
                        IKey.lang(
                            current.energyStall || current.recipeCheckEU > 0 ? "gtie.terminal.focus_idle"
                                : "gtie.terminal.focus_state"));
                }
            }).tooltipAutoUpdate(true);
        }

        private boolean focused(Row current) {
            TerminalQuery q = sync.feed.query();
            return q.filter == Filter.AT_BREAK && q.face == null
                && q.coordinates.equals(current.removedCable.coordinates());
        }

        // The slot may have been refreshed, filtered or repaired since the tooltip was drawn.
        private boolean sameBreak(Row current) {
            return shown != null && shown.removedCable != null
                && current != null
                && current.state == State.DISCONNECTED
                && current.removedCable != null
                && current.face == shown.face
                && current.x == shown.x
                && current.y == shown.y
                && current.z == shown.z
                && current.removedCable.x == shown.removedCable.x
                && current.removedCable.y == shown.removedCable.y
                && current.removedCable.z == shown.removedCable.z;
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0 && button != 1) return Result.IGNORE;
            Row current = currentWindow(sync) ? sync.feed.detailTarget(slot, PageSync.now()) : null;
            if (sameBreak(current)) {
                String cable = current.removedCable.coordinates();
                if (button == 0) return copy(cable);
                if (search.focus(TerminalQuery.select(cable, Filter.AT_BREAK, null))) {
                    shown = null;
                    feedback = null;
                    return Result.SUCCESS;
                }
                return Result.IGNORE;
            }
            if (button == 0 && current != null
                && shownStop != null
                && sync.feed.canCopyController(slot, shownStop, PageSync.now()))
                return copy(shownStop.controller.coordinates());
            shownStop = null;
            if (button == 1 && search.focusState(slot, shown)) {
                shown = null;
                return Result.SUCCESS;
            }
            shown = null;
            feedback = null;
            return Result.IGNORE;
        }
    }

    private static final class PositionCell extends CopyCell {

        private final int slot;
        private final Search search;
        private String drawn = "";

        PositionCell(PageSync sync, int slot, Search search) {
            super(sync, IKey.dynamic(() -> position(row(sync, slot))), 133);
            this.slot = slot;
            this.search = search;
            tooltipDynamic(t -> {
                long now = PageSync.now();
                Row current = target(now);
                if (current != null) {
                    t.addLine(prompt(now, "gtie.terminal.copy"));
                    t.addLine(IKey.lang(focusFace(current) ? "gtie.terminal.focus_face" : "gtie.terminal.focus"));
                    if (current.hasReading()) {
                        addOffset(t, new Location(current));
                        t.addLine(IKey.lang("gtie.terminal.cover_side", I18n.format("gtie.tool.face." + current.face)));
                    }
                }
            }).tooltipAutoUpdate(true);
        }

        @Override
        protected String checkString() {
            String text = super.checkString();
            String plain = EnumChatFormatting.getTextWithoutFormattingCodes(text);
            if (!plain.equals(drawn)) feedback = null;
            drawn = plain;
            return text;
        }

        // An exact host query already shows all its covers. Narrow that view on the next click.
        private boolean focusFace(Row current) {
            TerminalQuery query = sync.feed.query();
            return query.face == null && query.filter == Filter.ALL && query.coordinates.equals(current.coordinates());
        }

        private Row target(long now) {
            Row current = sync.feed.copyTarget(slot, now);
            // A packet can replace this slot between rendering the label and handling the click.
            if (current != null && drawn.equals(position(current))) return current;
            feedback = null;
            return null;
        }

        @Override
        public Result onMousePressed(int button) {
            if (button != 0 && button != 1) return Result.IGNORE;
            Row current = target(PageSync.now());
            if (current == null) return Result.IGNORE;
            if (button == 1) {
                Face face = focusFace(current) ? FACES[current.face] : null;
                return search.focus(TerminalQuery.select(current.coordinates(), Filter.ALL, face)) ? Result.SUCCESS
                    : Result.IGNORE;
            }
            return copy(current.coordinates());
        }
    }

    private static void addOffset(RichTooltip tooltip, Location target) {
        EntityClientPlayerMP player = Minecraft.getMinecraft().thePlayer;
        if (player == null) return;
        // In 1.7.10 the local player's posY is eye height. Count blocks from the feet.
        String blocks = offset(
            target,
            player.posX,
            player.boundingBox.minY,
            player.posZ,
            (face, count) -> I18n.format("gtie.terminal.offset." + face.ordinal(), count));
        tooltip.addLine(IKey.lang("gtie.terminal.offset", blocks));
    }

    static String offset(Location target, double x, double feet, double z, BiFunction<Face, Long, String> format) {
        long dx = target.x - (long) Math.floor(x);
        long dz = target.z - (long) Math.floor(z);
        long dy = target.y - (long) Math.floor(feet);
        StringJoiner result = new StringJoiner(" · ").setEmptyValue("0");
        if (dx != 0) result.add(format.apply(dx < 0 ? Face.WEST : Face.EAST, Math.abs(dx)));
        if (dz != 0) result.add(format.apply(dz < 0 ? Face.NORTH : Face.SOUTH, Math.abs(dz)));
        if (dy != 0) result.add(format.apply(dy < 0 ? Face.DOWN : Face.UP, Math.abs(dy)));
        return result.toString();
    }

    static TextWidget<?> label(IKey key, int x, int y, int width, int color) {
        return new Cell(key, width).pos(x, y)
            .size(width, 10)
            .color(color)
            .shadow(false);
    }

    private static Row row(PageSync sync, int slot) {
        TerminalProtocol current = sync.display();
        return current == null || slot >= current.page.rows.size() ? null : current.page.rows.get(slot);
    }

    private static String position(Row row) {
        return row == null ? ""
            : row.x + "  " + row.y + "  " + row.z + "  " + I18n.format("gtie.terminal.face." + row.face);
    }

    private static String statusKey(Row row) {
        if (row.recipeCheckEU > 0) return "precharge";
        return row.energyStall ? "energy_stall"
            : row.state.name()
                .toLowerCase(Locale.ROOT);
    }

    private static String status(Row row) {
        return row == null ? "" : I18n.format("gtie.terminal." + statusKey(row));
    }

    private static int color(Row row) {
        if (row == null || row.state == State.IDLE && !row.energyStall && row.recipeCheckEU == 0) return TEXT;
        return row.state == State.ACTIVE ? Scada.GOOD : Scada.WARN;
    }

    private static String energy(Row row) {
        return row == null || !row.hasReading() ? "" : compact(row.stored) + " / " + compact(row.capacity);
    }

    // All live rows satisfy 0 <= stored <= capacity. Never round a partly filled buffer up to 100%.
    static String fill(long stored, long capacity, Locale locale) {
        BigDecimal fraction = BigDecimal.valueOf(stored)
            .divide(BigDecimal.valueOf(capacity), 4, RoundingMode.DOWN);
        NumberFormat percent = NumberFormat.getPercentInstance(locale);
        percent.setMaximumFractionDigits(2);
        return percent.format(fraction);
    }

    static String compact(long eu) {
        if (eu < 100000) return Long.toString(eu);
        int group = 0;
        for (; eu >= 1000; eu /= 1000) group++;
        return Long.toString(eu) + " kMGTPE".charAt(group);
    }

    private static String page(TerminalProtocol current) {
        if (current == null) return "...";
        TerminalPage page = current.page;
        return I18n.format("gtie.terminal.page", page.index + 1, TerminalPage.pages(page.total), page.total);
    }
}
