package com.gtie.forge;

import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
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

    private static final int INK = 0xff192936;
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

    private void inlet(ModularPanel panel, int i, Pos pos, int y) {
        panel.child(
            new Widget<>().background(new Rectangle().color(0xff0c1c25))
                .pos(6, y)
                .size(296, 74));
        panel.child(
            TerminalView.label(
                IKey.lang(page.gathering() ? "gtie.gather.source" : "gtie.split.inlet", pos.x, pos.y, pos.z),
                11,
                y + 8,
                172,
                0xff9debab));
        if (options(i).size() > 1) panel.child(
            new ButtonWidget<>().pos(185, y + 4)
                .size(112, 17)
                .overlay(IKey.dynamic(() -> I18n.format("gtie.route.next", index[i] + 1, options(i).size())))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    index[i] = (index[i] + 1) % options(i).size();
                    return resetAmounts();
                }));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(destination(i).stack.getDisplayName())
                        .replace('\n', ' ')
                        .replace('\r', ' ')),
                11,
                y + 25,
                282,
                0xfff7c978));
        panel.child(TerminalView.label(IKey.dynamic(() -> remaining(i)), 11, y + 40, 282, 0xffe1edf3));
        panel.child(TerminalView.label(IKey.dynamic(() -> {
            Row row = destination(i);
            int next = page.accepts(choice()) ? row.stored + count(i) : row.stored;
            int slot = page.gathering() && i == 1 ? page.secondSlot(destination(0), row) : row.to;
            return slot < 0 ? "" : I18n.format("gtie.route.to", slot + 1, row.stored, next);
        }), 11, y + 57, 143, 0xffe1edf3));
        panel.child(TerminalView.label(IKey.lang("gtie.route.amount"), 164, y + 57, 49, 0xffe1edf3));
        panel.child(
            amounts[i].pos(217, y + 53)
                .size(30, 17));
        panel.child(TerminalView.label(IKey.dynamic(() -> {
            Row row = destination(i);
            int reserve = page.splitsStack(choice()) ? 1 : 0;
            return "/ " + Math.min(row.limit(), row.stack.stackSize - reserve);
        }), 252, y + 57, 44, 0xff71e6fa));
    }

    static void populate(ModularPanel panel, BufferOffer page, BufferRouteUI.Sync sync) {
        BufferSplitView view = new BufferSplitView(page);
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(
            TerminalView.label(
                page.gathering() ? IKey.lang("gtie.gather.title", page.target.x, page.target.y, page.target.z)
                    : IKey.lang("gtie.split.title"),
                9,
                9,
                275,
                INK));
        view.inlet(panel, 0, page.gathering() ? page.firstSource : page.target, 23);
        view.inlet(panel, 1, page.branch, 102);
        panel.child(
            new ButtonWidget<>().pos(8, 183)
                .size(91, 21)
                .overlay(
                    IKey.dynamic(
                        () -> I18n.format(page.splitsStack(view.choice()) ? "gtie.split.equal" : "gtie.split.max")))
                .onMousePressed(button -> button == 0 && view.resetAmounts()));
        panel.child(
            new ButtonWidget<>().pos(105, 183)
                .size(195, 21)
                .overlay(IKey.dynamic(() -> {
                    Selection order = view.choice();
                    if (order.total() > BufferOffer.BATCH) return I18n.format("gtie.route.over");
                    return page.accepts(order) ? I18n.format("gtie.split.confirm", order.count, order.extra)
                        : I18n.format("gtie.route.invalid");
                }))
                .onMousePressed(button -> {
                    Selection order = view.choice();
                    return button == 0 && page.accepts(order) && sync.confirm(order);
                }));
    }
}
