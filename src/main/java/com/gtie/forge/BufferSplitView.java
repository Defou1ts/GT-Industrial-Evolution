package com.gtie.forge;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One source, two server-selected addresses. Editing the quantities never moves items. */
@SideOnly(Side.CLIENT)
final class BufferSplitView {

    private static final int INK = 0xff192936;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,2}");
    private final BufferOffer page;
    private final TextFieldWidget[] amounts = new TextFieldWidget[2];
    private int index;

    private BufferSplitView(BufferOffer page) {
        this.page = page;
        for (int i = 0; i < amounts.length; i++) {
            amounts[i] = new TextFieldWidget().setMaxLength(2)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(Integer.toString(equalShare())));
        }
    }

    private Row source() {
        return page.rows.get(index);
    }

    private Row destination(int i) {
        return i == 0 ? source() : source().branch;
    }

    private int equalShare() {
        Row row = source();
        return Math.min(row.stack.stackSize / 2, Math.min(row.limit(), row.branch.limit()));
    }

    private boolean balance() {
        String value = Integer.toString(equalShare());
        for (TextFieldWidget field : amounts) {
            field.getStringValue()
                .setStringValue(value);
            field.setText(value);
        }
        return true;
    }

    private int count(int i) {
        String value = amounts[i].getText();
        return NUMBER.matcher(value)
            .matches() ? Integer.parseInt(value) : 0;
    }

    private Selection choice() {
        return new Selection(source(), count(0), source().branch, count(1));
    }

    private String remaining() {
        Selection order = choice();
        Row row = source();
        return page.accepts(order)
            ? I18n.format("gtie.route.from", row.from + 1, row.stack.stackSize, row.stack.stackSize - order.total())
            : I18n.format("gtie.split.invalid");
    }

    private void inlet(ModularPanel panel, int i, Pos pos, int y) {
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(6, y)
                .size(296, 42));
        panel.child(TerminalView.label(IKey.lang("gtie.split.inlet", pos.x, pos.y, pos.z), 11, y + 6, 282, 0xff9debab));
        panel.child(TerminalView.label(IKey.dynamic(() -> {
            Row row = destination(i);
            int next = page.accepts(choice()) ? row.stored + count(i) : row.stored;
            return I18n.format("gtie.route.to", row.to + 1, row.stored, next);
        }), 11, y + 24, 143, 0xffe1edf3));
        panel.child(TerminalView.label(IKey.lang("gtie.route.amount"), 164, y + 24, 49, 0xffe1edf3));
        panel.child(
            amounts[i].pos(217, y + 20)
                .size(30, 17));
        panel.child(
            TerminalView.label(
                IKey.dynamic(() -> "/ " + Math.min(destination(i).limit(), source().stack.stackSize - 1)),
                252,
                y + 24,
                44,
                0xff71e6fa));
    }

    static void populate(ModularPanel panel, BufferOffer page, BufferRouteUI.Sync sync) {
        BufferSplitView view = new BufferSplitView(page);
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(TerminalView.label(IKey.lang("gtie.split.title"), 9, 9, 275, INK));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(view.source().stack.getDisplayName())
                        .replace('\n', ' ')
                        .replace('\r', ' ')),
                10,
                28,
                286,
                INK));
        panel.child(TerminalView.label(IKey.dynamic(view::remaining), 10, 46, 176, INK));
        if (page.rows.size() > 1) panel.child(
            new ButtonWidget<>().pos(185, 42)
                .size(115, 17)
                .overlay(IKey.dynamic(() -> I18n.format("gtie.route.next", view.index + 1, page.rows.size())))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    view.index = (view.index + 1) % page.rows.size();
                    return view.balance();
                }));
        view.inlet(panel, 0, page.target, 65);
        view.inlet(panel, 1, page.branch, 113);
        panel.child(
            new ButtonWidget<>().pos(8, 170)
                .size(91, 21)
                .overlay(IKey.lang("gtie.split.equal"))
                .onMousePressed(button -> button == 0 && view.balance()));
        panel.child(
            new ButtonWidget<>().pos(105, 170)
                .size(195, 21)
                .overlay(IKey.dynamic(() -> {
                    Selection order = view.choice();
                    return page.accepts(order) ? I18n.format("gtie.split.confirm", order.count, order.extra)
                        : I18n.format("gtie.route.invalid");
                }))
                .onMousePressed(button -> {
                    Selection order = view.choice();
                    return button == 0 && page.accepts(order) && sync.confirm(order);
                }));
    }
}
