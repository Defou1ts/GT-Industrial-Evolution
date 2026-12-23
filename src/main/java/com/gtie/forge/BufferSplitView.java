package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;

import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two server-selected sources or destinations. Editing the quantities never moves items. */
@SideOnly(Side.CLIENT)
final class BufferSplitView {

    private static final int INK = Scada.TEXT;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,2}");
    private final BufferOffer page;
    private final TextFieldWidget[] amounts = new TextFieldWidget[2];
    private final int[] index = new int[2];

    private BufferSplitView(BufferOffer page) {
        this.page = page;
        Selection initial = page.suggested();
        index[0] = page.rows.indexOf(initial.row);
        index[1] = page.branchRows.indexOf(initial.second);
        for (int i = 0; i < amounts.length; i++) {
            amounts[i] = new TextFieldWidget().setMaxLength(2)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(Integer.toString(i == 0 ? initial.count : initial.extra)));
        }
    }

    private List<Row> options(int i) {
        return i == 0 ? page.rows : page.branchRows;
    }

    private Row destination(int i) {
        return options(i).get(index[i]);
    }

    private boolean resetAmounts() {
        Selection suggested = page.quantities(destination(0), destination(1));
        for (int i = 0; i < amounts.length; i++) {
            String value = Integer.toString(i == 0 ? suggested.count : suggested.extra);
            amounts[i].getStringValue()
                .setStringValue(value);
            amounts[i].setText(value);
        }
        return true;
    }

    private int count(int i) {
        String value = amounts[i].getText();
        return NUMBER.matcher(value)
            .matches() ? Integer.parseInt(value) : 0;
    }

    private Selection choice() {
        return new Selection(destination(0), count(0), destination(1), count(1));
    }

    private String remaining(int i) {
        Selection order = choice();
        if (!page.accepts(order)) return I18n.format("gtie.split.invalid");
        Row row = destination(i);
        int debit = page.splitsStack(order) ? order.total() : count(i);
        return I18n.format("gtie.route.from", row.from + 1, row.stack.stackSize, row.stack.stackSize - debit);
    }

    private void inlet(ParentWidget<?> panel, int i, Pos pos, int y) {
        panel.child(
            new Widget<>().background(new Rectangle().color(Scada.SURFACE))
                .pos(6, y)
                .size(296, 74));
        panel.child(
            TerminalView.label(
                IKey.lang(page.gathering() ? "gtie.gather.source" : "gtie.split.inlet", pos.x, pos.y, pos.z),
                11,
                y + 8,
                172,
                Scada.INCOMING));
        if (options(i).size() > 1) panel.child(
            Scada.button(
                () -> EnumChatFormatting
                    .getTextWithoutFormattingCodes(I18n.format("gtie.route.next", index[i] + 1, options(i).size())),
                () -> true,
                () -> false,
                () -> {
                    index[i] = (index[i] + 1) % options(i).size();
                    return resetAmounts();
                })
                .pos(185, y + 4)
                .size(112, 17));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(destination(i).stack.getDisplayName())
                        .replace('\n', ' ')
                        .replace('\r', ' ')),
                11,
                y + 25,
                282,
                Scada.TEXT));
        panel.child(TerminalView.label(IKey.dynamic(() -> remaining(i)), 11, y + 40, 282, Scada.TEXT));
        panel.child(
            new Widget<>().pos(11, y + 52)
                .size(143, 2)
                .background((context, x, top, width, height, theme) -> {
                    drawRect(x, top, width, height, Scada.RULE);
                    Selection order = choice();
                    if (!page.accepts(order)) return;
                    int before = destination(i).stack.stackSize;
                    int used = page.splitsStack(order) ? order.total() : count(i);
                    drawRect(x, top, width * (before - used) / before, height, Scada.ACTION);
                }));
        panel.child(TerminalView.label(IKey.dynamic(() -> {
            Row row = destination(i);
            int next = page.accepts(choice()) ? row.stored + count(i) : row.stored;
            int slot = page.gathering() && i == 1 ? page.secondSlot(destination(0), row) : row.to;
            return slot < 0 ? "" : I18n.format("gtie.route.to", slot + 1, row.stored, next);
        }), 11, y + 57, 143, Scada.TEXT));
        panel.child(TerminalView.label(IKey.lang("gtie.route.amount"), 164, y + 57, 49, 0xffe1edf3));
        panel.child(
            amounts[i].pos(217, y + 53)
                .size(30, 17));
        panel.child(TerminalView.label(IKey.dynamic(() -> {
            Row row = destination(i);
            int reserve = page.splitsStack(choice()) ? 1 : 0;
            return "/ " + Math.min(row.limit(), row.stack.stackSize - reserve);
        }), 252, y + 57, 44, Scada.INCOMING));
    }

    private boolean plannable() {
        return page.gatherMachine(destination(0), destination(1)) >= 0;
    }

    private String caption() {
        Selection order = choice();
        String key = order.total() > BufferOffer.BATCH ? "gtie.route.over"
            : page.accepts(order) ? "gtie.split.confirm" : "gtie.route.invalid";
        return EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format(key, order.count, order.extra));
    }

    // Switching views is local. Each editor keeps its goals and all views share the same one-shot Sync.
    static final class Modes {

        private int combined = -1;

        ParentWidget<?> attach(ModularPanel root, BufferOffer page, BufferRouteUI.Sync sync) {
            if (page.combinations.isEmpty()) return root;
            int count = page.combinations.size();
            for (int i = 0; i < count; i++) {
                int slot = i;
                BufferOffer option = page.combinations.get(i);
                if (page.preset == null && option.preset != null && combined < 0) combined = i;
                root.child(
                    new InletReview(option, sync).pos(0, 0)
                        .setEnabledIf(w -> combined == slot));
            }
            ParentWidget<?> ordinary = new ParentWidget<>().pos(0, 0)
                .size(308, 209)
                .setEnabledIf(w -> combined < 0);
            root.child(ordinary);
            // Leave the bottom-left corner clear for both NEI controls at 320 x 240.
            root.child(
                Scada.button(
                    () -> I18n.format(page.gathering() ? "gtie.gather.distinct" : "gtie.gather.individual"),
                    () -> combined >= 0,
                    () -> false,
                    () -> {
                        combined = -1;
                        return true;
                    })
                    .pos(44, 210)
                    .size(108, 19));
            root.child(
                Scada.button(
                    () -> I18n.format("gtie.gather.combine")
                        + (combined >= 0 && count > 1 ? "  " + (combined + 1) + "/" + count + " >" : ""),
                    () -> combined < 0 || count > 1,
                    () -> false,
                    () -> {
                        combined = (combined + 1) % count;
                        return true;
                    })
                    .pos(156, 210)
                    .size(144, 19));
            return ordinary;
        }
    }

    static void populate(ModularPanel root, BufferOffer page, BufferRouteUI.Sync sync) {
        BufferSplitView view = new BufferSplitView(page);
        root.background(new Rectangle().color(Scada.CANVAS));
        ParentWidget<?> ordinary = new Modes().attach(root, page, sync);
        ParentWidget<?> panel = ordinary;
        InletReview review = page.gathering() ? new InletReview(page, sync) : null;
        if (review != null) {
            ordinary.child(review.pos(0, 0));
            if (review.timing != null) ordinary.child(review.timing.pos(0, 0));
            if (review.power != null) ordinary.child(review.power.pos(0, 0));
            panel = new ParentWidget<>().pos(0, 0)
                .size(308, 209)
                .setEnabledIf(w -> !review.open);
            ordinary.child(panel);
            if (page.preset != null)
                panel.child(Scada.button(() -> I18n.format("gtie.inlet.saved"), () -> !review.open, () -> false, () -> {
                    review.showPreset();
                    return true;
                })
                    .pos(174, 3)
                    .size(64, 17));
            panel.child(
                Scada
                    .button(
                        () -> EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format("gtie.supply.open")),
                        () -> view.plannable() && !review.open,
                        () -> false,
                        () -> review.begin(view.destination(0), view.destination(1)))
                    .pos(8, 183)
                    .size(91, 21)
                    .setEnabledIf(w -> view.plannable()));
        }
        root.child(ButtonWidget.panelCloseButton());
        panel.child(
            TerminalView.label(
                page.gathering() ? IKey.lang(
                    page.preset == null ? "gtie.gather.title" : "gtie.batch.source",
                    page.target.x,
                    page.target.y,
                    page.target.z) : IKey.lang("gtie.split.title"),
                9,
                9,
                page.gathering() ? page.preset == null ? 228 : 162 : 275,
                INK));
        view.inlet(panel, 0, page.gathering() ? page.firstSource : page.target, 23);
        view.inlet(panel, 1, page.branch, 102);
        panel.child(
            Scada
                .button(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(
                        I18n.format(page.splitsStack(view.choice()) ? "gtie.split.equal" : "gtie.split.max")),
                    () -> true,
                    () -> false,
                    view::resetAmounts)
                .pos(8, 183)
                .size(91, 21)
                .setEnabledIf(w -> !view.plannable()));
        if (review != null) panel.child(
            Scada
                .button(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format("gtie.pair.max")),
                    () -> true,
                    () -> false,
                    view::resetAmounts)
                .pos(242, 3)
                .size(38, 17)
                .setEnabledIf(w -> view.plannable()));
        panel.child(
            Scada
                .button(
                    view::caption,
                    () -> (review == null || !review.open) && page.accepts(view.choice()),
                    () -> true,
                    () -> sync.confirm(view.choice()))
                .pos(105, 183)
                .size(195, 21));
    }
}
