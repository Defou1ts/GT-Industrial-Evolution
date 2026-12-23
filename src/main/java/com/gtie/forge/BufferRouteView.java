package com.gtie.forge;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.BufferOffer.Row;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class BufferRouteView {

    private static final int INK = Scada.TEXT;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,2}");
    private final BufferOffer page;
    private final TextFieldWidget field;
    private final BufferRouteView first;
    private boolean paired, sharing, usingPreset;
    private InletReview inletReview;
    private SeriesTransferView series;
    private int index;
    private int machine = -1;
    private final TextFieldWidget goal = goalField(), pairGoal = goalField();

    static TextFieldWidget goalField() {
        return new TextFieldWidget().setMaxLength(6)
            .setPattern(Pattern.compile("[0-9]*"))
            .value(new StringValue(""));
    }

    private BufferRouteView(BufferOffer page, BufferRouteView first) {
        this.first = first;
        this.page = page;
        field = new TextFieldWidget().setMaxLength(2)
            .setPattern(Pattern.compile("[0-9]*"))
            .value(new StringValue(Integer.toString(row().limit())));
    }

    private boolean presetMode() {
        return first == null ? usingPreset : first.usingPreset;
    }

    private Row row() {
        if (!presetMode()) return page.rows.get(index);
        return first == null || page.preset.shared() ? page.preset.row : page.preset.second;
    }

    private int nextRow() {
        for (int n = 1; n <= page.rows.size(); n++) {
            int candidate = (index + n) % page.rows.size();
            if (first == null || page.secondSlot(first.row(), page.rows.get(candidate)) >= 0) return candidate;
        }
        return -1;
    }

    private boolean visible() {
        return first == null || first.paired;
    }

    private boolean cycle() {
        int next = nextRow();
        if (next < 0) return false;
        index = next;
        return set(row().limit());
    }

    private boolean planning() {
        return machine >= 0;
    }

    private boolean joint() {
        return planning() && (paired || first != null);
    }

    private int wanted() {
        if (presetMode()) return first == null ? page.preset.wanted : page.preset.otherWanted;
        String value = (joint() ? pairGoal : goal).getText();
        return NUMBER.matcher(value)
            .matches() ? Integer.parseInt(value) : 0;
    }

    private int count() {
        if (planning()) return Math.max(0, row().shortfall(machine, wanted()));
        String text = field.getText();
        int value = NUMBER.matcher(text)
            .matches() ? Integer.parseInt(text) : 0;
        return value > row().limit() ? 0 : value;
    }

    private boolean set(int amount) {
        if (amount < 1) return false;
        String value = Integer.toString(amount);
        field.getStringValue()
            .setStringValue(value);
        field.setText(value);
        return true;
    }

    private String balance(boolean source, BufferRouteView other) {
        int moved = sharing ? Math.max(0, row().combined(wanted(), other.wanted())) : count();
        Row row = row();
        int current = source ? row.stack.stackSize : row.stored;
        return I18n.format(
            source ? "gtie.route.from" : "gtie.route.to",
            (source ? row.from : first == null ? row.to : page.secondSlot(first.row(), row)) + 1,
            current,
            current + (source ? -moved : moved));
    }

    private BufferOffer.Selection selection(BufferRouteView other) {
        if (usingPreset) return page.preset;
        if (sharing) return BufferOffer.Selection.shared(row(), wanted(), other.wanted());
        if (joint()) return BufferOffer.Selection.supply(row(), machine, wanted(), other.row(), other.wanted());
        if (planning()) return BufferOffer.Selection.supply(row(), machine, wanted());
        return paired ? new BufferOffer.Selection(row(), count(), other.row(), other.count())
            : new BufferOffer.Selection(row(), count());
    }

    private String caption(BufferRouteView other) {
        BufferOffer.Selection order = selection(other);
        if (joint()) {
            if (order.count < 0 || order.extra < 0) return I18n.format("gtie.route.invalid");
            if (!order.fits(row().recipes[machine], other.row().recipes[other.machine]))
                return I18n.format("gtie.supply.room");
        }
        if (planning() && order.total() == 0) return I18n.format("gtie.supply.enough");
        if (order.total() > BufferOffer.BATCH) return I18n.format("gtie.route.over");
        if (!page.accepts(order)) return I18n.format("gtie.route.invalid");
        if (usingPreset && order.joint()) return I18n.format("gtie.supply.preset.both", order.count, order.extra);
        if (usingPreset) return I18n.format("gtie.supply.preset.confirm", order.count);
        if (order.joint()) return I18n.format("gtie.supply.both", order.count, order.extra);
        return I18n.format(paired && !sharing ? "gtie.route.both" : "gtie.route.confirm", order.total());
    }

    static void populate(ModularPanel root, BufferOffer page, BufferRouteUI.Sync sync) {
        if (page.pool != null) {
            root.background(new Rectangle().color(Scada.CANVAS));
            root.child(new InletReview(page, sync).pos(0, 0));
            root.child(ButtonWidget.panelCloseButton());
            return;
        }
        BufferRouteView main = new BufferRouteView(page, null);
        BufferRouteView other = new BufferRouteView(page, main);
        ParentWidget<?> ordinary = new BufferSplitView.Modes().attach(root, page, sync);
        ParentWidget<?> panel = ordinary;
        root.background(new Rectangle().color(Scada.CANVAS));
        if (page.usesInletStock() || page.held() != null) {
            main.inletReview = new InletReview(page, sync);
            ordinary.child(main.inletReview.pos(0, 0));
        }
        if (page.seriesLimit() > 1) {
            main.series = new SeriesTransferView(page, sync);
            ordinary.child(main.series.pos(0, 0));
        }
        if (main.inletReview != null || main.series != null) {
            panel = new ParentWidget<>().pos(0, 0)
                .size(308, 209)
                .setEnabledIf(w -> main.editing());
            ordinary.child(panel);
        }
        root.child(ButtonWidget.panelCloseButton());
        panel.child(
            TerminalView
                .label(IKey.lang("gtie.route.title", page.target.x, page.target.y, page.target.z), 8, 10, 277, INK));
        main.line(panel, 22, other);
        boolean multiple = page.rows.size() > 1;
        boolean recipes = page.hasRecipes();
        if (multiple || recipes) other.line(panel, 100, main);
        if (recipes) {
            main.supply(panel);
            main.supplyPair(panel, other);
        }
        if (multiple) {
            panel.child(
                new ButtonWidget<>().pos(8, 106)
                    .size(recipes ? 144 : 292, 22)
                    .setEnabledIf(w -> !main.paired && !main.planning())
                    .overlay(
                        IKey.dynamic(() -> I18n.format(other.nextRow() < 0 ? "gtie.route.unpaired" : "gtie.route.add")))
                    .onMousePressed(button -> {
                        if (button != 0 || main.paired || main.planning() || !other.cycle()) return false;
                        main.paired = true;
                        return true;
                    }));
            panel.child(
                TerminalView.label(IKey.lang("gtie.route.cap"), 12, 142, 284, INK)
                    .setEnabledIf(
                        w -> !main.paired && !main.planning()
                            && !page.shareable(main.row())
                            && page.withHeld(main.row()) < 0));
            panel.child(
                new ButtonWidget<>().pos(8, 179)
                    .size(96, 21)
                    .setEnabledIf(w -> main.paired && !main.planning())
                    .overlay(IKey.lang("gtie.route.remove"))
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        main.paired = false;
                        return true;
                    }));
        }
        panel.child(
            main.approval(other, sync)
                .pos(8, multiple || recipes ? 179 : 101)
                .size(292, 21)
                .setEnabledIf(w -> !main.paired && !main.planning()));
        if (multiple || recipes) panel.child(
            main.approval(other, sync)
                .pos(110, 179)
                .size(190, 21)
                .setEnabledIf(w -> main.paired || main.planning()));
    }

    private boolean editing() {
        return (inletReview == null || !inletReview.open) && (series == null || !series.open);
    }

    private ButtonWidget<?> approval(BufferRouteView other, BufferRouteUI.Sync sync) {
        return Scada.button(
            () -> EnumChatFormatting.getTextWithoutFormattingCodes(caption(other)),
            () -> editing() && page.accepts(selection(other)),
            () -> true,
            () -> submit(other, sync));
    }

    private boolean submit(BufferRouteView other, BufferRouteUI.Sync sync) {
        BufferOffer.Selection choice = selection(other);
        return page.accepts(choice) && sync.confirm(choice);
    }

    private boolean choose(int lane) {
        if (lane < 0 || row().recipes[lane] == null) return false;
        machine = lane;
        TextFieldWidget target = joint() ? pairGoal : goal;
        target.getStringValue()
            .setStringValue("");
        target.setText("");
        return true;
    }

    private FabricationPlan.Lane recipe() {
        return row().recipes[machine].lanes[machine];
    }

    private String machineLabel(boolean alternative) {
        if (!planning()) return "";
        String name = I18n.format(machine == 0 ? "gtie.pair.bend" : "gtie.pair.wire", recipe().selector);
        return "§0" + name + (alternative ? "  >" : "");
    }

    private String forecast(boolean input) {
        if (!planning()) return "";
        FabricationPlan.Lane lane = recipe();
        int cycles = lane.cyclesFor(wanted());
        if (cycles == 0) return "";
        int made = lane.forecast.stackSize / lane.cycles * cycles;
        return input
            ? I18n.format(
                "gtie.supply.feed",
                lane.feed.stackSize / lane.cycles * cycles,
                row().stored,
                (long) lane.rate * lane.ticks * cycles)
            : I18n.format("gtie.supply.plan", cycles, made, made - wanted());
    }

    private boolean sharing() {
        return first == null ? sharing : first.sharing;
    }

    private boolean assignment(int lane, BufferRouteView other) {
        if ((sharing() || presetMode()) && lane != (first == null ? 0 : 1)) return false;
        return row().recipes[lane] != null && other.row().recipes[1 - lane] != null;
    }

    private boolean assign(int lane, BufferRouteView other) {
        return assignment(lane, other) && choose(lane) && other.choose(1 - lane);
    }

    private String sharedInputs(BufferRouteView other) {
        if (!sharing) return "";
        int bend = row().required(0, wanted()), wire = row().required(1, other.wanted());
        if (bend < 0 || wire < 0)
            return EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format("gtie.supply.shared"));
        return I18n.format("gtie.supply.shared.inputs", bend, wire, bend + wire);
    }

    private void supplyPair(ParentWidget<?> panel, BufferRouteView other) {
        if (page.held() != null) panel.child(
            Scada
                .button(
                    () -> I18n.format("gtie.inlet.plan"),
                    () -> !inletReview.open,
                    () -> false,
                    () -> inletReview.begin(row()))
                .pos(8, 136)
                .size(292, 20)
                .setEnabledIf(w -> !paired && !planning() && page.withHeld(row()) >= 0));
        if (series != null) {
            panel.child(
                Scada
                    .button(
                        () -> I18n.format("gtie.series.single") + "   "
                            + page.preset.cycles(0)
                            + " + "
                            + page.preset.cycles(1),
                        this::editing,
                        () -> false,
                        () -> series.begin(1))
                    .pos(8, 158)
                    .size(144, 18)
                    .setEnabledIf(w -> !paired && !planning()));
            panel.child(
                Scada.button(() -> I18n.format("gtie.series.open"), this::editing, () -> false, () -> series.begin(2))
                    .pos(156, 158)
                    .size(144, 18)
                    .setEnabledIf(w -> !paired && !planning()));
        } else if (page.preset != null) panel.child(
            new ButtonWidget<>().pos(8, 158)
                .size(292, 18)
                .setEnabledIf(w -> !paired && !planning())
                .overlay(IKey.lang("gtie.supply.preset", page.preset.cycles(0), page.preset.cycles(1)))
                .onMousePressed(button -> {
                    if (button != 0 || paired || planning()) return false;
                    if (page.usesInletStock()) {
                        inletReview.showPreset();
                        return true;
                    }
                    paired = usingPreset = true;
                    sharing = page.preset.shared();
                    return assign(0, other);
                }));
        panel.child(
            new ButtonWidget<>().pos(8, 136)
                .size(292, 21)
                .setEnabledIf(w -> !paired && !planning() && page.shareable(row()))
                .overlay(IKey.lang("gtie.supply.shared"))
                .onMousePressed(button -> {
                    if (button != 0 || paired || planning() || !page.shareable(row())) return false;
                    other.index = index;
                    paired = sharing = true;
                    return assign(0, other);
                }));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> sharedInputs(other)), 11, 107, 285, 0xffe1edf3)
                .setEnabledIf(w -> sharing));
        panel.child(
            TerminalView.label(IKey.lang("gtie.supply.hint"), 11, 125, 285, 0xff9debab)
                .setEnabledIf(w -> sharing));
        panel.child(
            new ButtonWidget<>().pos(185, 70)
                .size(115, 17)
                .setEnabledIf(w -> paired && !planning() && (assignment(0, other) || assignment(1, other)))
                .overlay(IKey.lang("gtie.supply.open"))
                .onMousePressed(
                    button -> button == 0 && paired && !planning() && (assign(0, other) || assign(1, other))));
        pairLine(panel, 22, other);
        other.pairLine(panel, 100, this);
        panel.child(
            new ButtonWidget<>().pos(8, 179)
                .size(96, 21)
                .setEnabledIf(w -> joint())
                .overlay(IKey.lang("gtie.supply.back"))
                .onMousePressed(button -> {
                    if (button != 0 || !joint()) return false;
                    if (sharing || usingPreset) paired = sharing = usingPreset = false;
                    machine = other.machine = -1;
                    return true;
                }));
    }

    private String cycleSummary() {
        if (!joint()) return "";
        FabricationPlan.Lane lane = recipe();
        int n = lane.cyclesFor(wanted());
        if (n == 0) return "";
        int made = lane.forecast.stackSize / lane.cycles * n;
        return I18n.format("gtie.supply.cycles", n, made, made - wanted());
    }

    private String energy() {
        if (!joint()) return "";
        FabricationPlan.Lane lane = recipe();
        int cycles = lane.cyclesFor(wanted());
        return cycles == 0 ? "" : (long) lane.rate * lane.ticks * cycles + " EU";
    }

    private String maximum(BufferRouteView other) {
        if (!joint()) return "";
        FabricationPlan.Lane lane = recipe();
        if (!sharing()) return "/ " + lane.forecast.stackSize;
        FabricationPlan.Lane opposite = other.recipe();
        int reserved = Math.max(1, opposite.cyclesFor(other.wanted()));
        int max = FabricationPlan.sharedLimit(
            row().stored + row().limit(),
            lane.cycles,
            lane.feed.stackSize / lane.cycles,
            reserved,
            opposite.feed.stackSize / opposite.cycles);
        FabricationPlan own = row().recipes[machine], partner = row().recipes[other.machine];
        if (own.outputSlot == partner.outputSlot && reserved > partner.spareCycles)
            max = Math.min(max, own.spareCycles);
        return "/ " + max * (lane.forecast.stackSize / lane.cycles);
    }

    private void pairLine(ParentWidget<?> panel, int y, BufferRouteView other) {
        panel.child(
            TerminalView.label(IKey.dynamic(this::energy), 246, y + 47, 52, INK)
                .setEnabledIf(w -> joint()));
        panel.child(
            new ButtonWidget<>().pos(8, y + 43)
                .size(113, 17)
                .setEnabledIf(w -> joint())
                .overlay(IKey.dynamic(() -> joint() ? machineLabel(assignment(1 - machine, other)) : ""))
                .onMousePressed(button -> button == 0 && joint() && assign(1 - machine, other)));
        panel.child(
            TerminalView.label(IKey.lang("gtie.pair.wanted"), 128, y + 47, 58, INK)
                .setEnabledIf(w -> joint()));
        panel.child(
            pairGoal.pos(188, y + 43)
                .size(34, 17)
                .setEnabledIf(w -> joint() && !presetMode()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> Integer.toString(wanted())), 188, y + 47, 34, INK)
                .setEnabledIf(w -> joint() && presetMode()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> maximum(other)), 224, y + 47, 22, INK)
                .setEnabledIf(w -> joint()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> joint() ? product() : ""), 11, y + 63, 175, INK)
                .setEnabledIf(w -> joint()));
        panel.child(
            TerminalView.label(IKey.dynamic(this::cycleSummary), 188, y + 63, 112, INK)
                .setEnabledIf(w -> joint()));
    }

    private String product() {
        return EnumChatFormatting.getTextWithoutFormattingCodes(recipe().forecast.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    private void supply(ParentWidget<?> panel) {
        panel.child(
            new ButtonWidget<>().pos(156, 106)
                .size(144, 22)
                .setEnabledIf(w -> !paired && !planning() && row().firstMachine() >= 0)
                .overlay(IKey.lang("gtie.supply.open"))
                .onMousePressed(button -> button == 0 && !paired && !planning() && choose(row().firstMachine())));
        panel.child(
            new ButtonWidget<>().pos(8, 70)
                .size(125, 17)
                .setEnabledIf(w -> planning() && !paired)
                .overlay(IKey.dynamic(() -> planning() ? machineLabel(row().recipes[1 - machine] != null) : ""))
                .onMousePressed(button -> button == 0 && planning() && !paired && choose(1 - machine)));
        panel.child(
            TerminalView.label(IKey.lang("gtie.pair.wanted"), 148, 74, 65, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            goal.pos(215, 70)
                .size(34, 17)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            TerminalView
                .label(IKey.dynamic(() -> planning() ? "/ " + recipe().forecast.stackSize : ""), 253, 74, 45, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> planning() ? product() : ""), 11, 97, 285, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> forecast(false)), 11, 116, 285, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> forecast(true)), 11, 134, 285, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            TerminalView.label(IKey.lang("gtie.supply.hint"), 11, 154, 285, INK)
                .setEnabledIf(w -> planning() && !paired));
        panel.child(
            new ButtonWidget<>().pos(8, 179)
                .size(96, 21)
                .setEnabledIf(w -> planning() && !paired)
                .overlay(IKey.lang("gtie.supply.back"))
                .onMousePressed(button -> {
                    if (button != 0 || !planning()) return false;
                    machine = -1;
                    return true;
                }));
    }

    private boolean showStock() {
        return visible() && (first == null || !first.sharing);
    }

    private void line(ParentWidget<?> panel, int y, BufferRouteView other) {
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(6, y)
                .size(296, 41)
                .setEnabledIf(w -> visible()));
        panel.child(
            TerminalView
                .label(
                    IKey.dynamic(
                        () -> EnumChatFormatting.getTextWithoutFormattingCodes(row().stack.getDisplayName())
                            .replace('\n', ' ')
                            .replace('\r', ' ')),
                    11,
                    y + 7,
                    285,
                    0xffe1edf3)
                .setEnabledIf(w -> showStock()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> balance(true, other)), 11, y + 25, 139, 0xff71e6fa)
                .setEnabledIf(w -> showStock()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> balance(false, other)), 157, y + 25, 140, 0xff9debab)
                .setEnabledIf(w -> showStock()));
        int controls = y + 48;
        panel.child(
            TerminalView.label(IKey.lang("gtie.route.amount"), 10, controls + 4, 45, INK)
                .setEnabledIf(w -> visible() && !planning()));
        panel.child(
            field.pos(58, controls)
                .size(26, 17)
                .setEnabledIf(w -> visible() && !planning()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> "/ " + row().limit()), 87, controls + 4, 27, INK)
                .setEnabledIf(w -> visible() && !planning()));
        panel.child(
            new ButtonWidget<>().pos(117, controls)
                .size(28, 17)
                .setEnabledIf(w -> visible() && !planning())
                .overlay(IKey.str("§01/2"))
                .onMousePressed(button -> button == 0 && set(row().limit() / 2)));
        panel.child(
            new ButtonWidget<>().pos(147, controls)
                .size(32, 17)
                .setEnabledIf(w -> visible() && !planning())
                .overlay(IKey.lang("gtie.pair.max"))
                .onMousePressed(button -> button == 0 && set(row().limit())));
        if (page.rows.size() > 1) panel.child(
            new ButtonWidget<>().pos(185, controls)
                .size(115, 17)
                .setEnabledIf(w -> visible() && !planning() && !paired && nextRow() != index)
                .overlay(IKey.dynamic(() -> I18n.format("gtie.route.next", index + 1, page.rows.size())))
                .onMousePressed(button -> button == 0 && !paired && cycle()));
    }
}
