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
import com.gtie.forge.BufferOffer.Row;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class BufferRouteView {

    private static final int INK = 0xff192936;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,2}");
    private final BufferOffer page;
    private final TextFieldWidget field;
    private int index;

    private BufferRouteView(BufferOffer page) {
        this.page = page;
        field = new TextFieldWidget().setMaxLength(2)
            .setPattern(Pattern.compile("[0-9]*"))
            .value(new StringValue(Integer.toString(row().limit())));
    }

    private Row row() {
        return page.rows.get(index);
    }

    private int count() {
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

    private String balance(boolean source) {
        Row row = row();
        int current = source ? row.stack.stackSize : row.stored;
        return I18n.format(
            source ? "gtie.route.from" : "gtie.route.to",
            (source ? row.from : row.to) + 1,
            current,
            current + (source ? -count() : count()));
    }

    static void populate(ModularPanel panel, BufferOffer page, BufferRouteUI.Sync sync) {
        BufferRouteView view = new BufferRouteView(page);
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(
            TerminalView
                .label(IKey.lang("gtie.route.title", page.target.x, page.target.y, page.target.z), 8, 10, 277, INK));
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(6, 22)
                .size(296, 41));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> EnumChatFormatting.getTextWithoutFormattingCodes(view.row().stack.getDisplayName())
                        .replace('\n', ' ')
                        .replace('\r', ' ')),
                11,
                29,
                285,
                0xffe1edf3));
        panel.child(TerminalView.label(IKey.dynamic(() -> view.balance(true)), 11, 47, 139, 0xff71e6fa));
        panel.child(TerminalView.label(IKey.dynamic(() -> view.balance(false)), 157, 47, 140, 0xff9debab));
        panel.child(TerminalView.label(IKey.lang("gtie.route.amount"), 10, 74, 45, INK));
        panel.child(
            view.field.pos(58, 70)
                .size(26, 17));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> "/ " + view.row()
                        .limit()),
                87,
                74,
                27,
                INK));
        panel.child(
            new ButtonWidget<>().pos(117, 70)
                .size(28, 17)
                .overlay(IKey.str("§01/2"))
                .onMousePressed(
                    button -> button == 0 && view.set(
                        view.row()
                            .limit() / 2)));
        panel.child(
            new ButtonWidget<>().pos(147, 70)
                .size(32, 17)
                .overlay(IKey.lang("gtie.pair.max"))
                .onMousePressed(
                    button -> button == 0 && view.set(
                        view.row()
                            .limit())));
        if (page.rows.size() > 1) panel.child(
            new ButtonWidget<>().pos(185, 70)
                .size(115, 17)
                .overlay(IKey.dynamic(() -> I18n.format("gtie.route.next", view.index + 1, page.rows.size())))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    view.index = (view.index + 1) % page.rows.size();
                    return view.set(
                        view.row()
                            .limit());
                }));
        panel.child(
            new ButtonWidget<>().pos(8, 101)
                .size(292, 21)
                .overlay(
                    IKey.dynamic(
                        () -> view.count() == 0 ? I18n.format("gtie.route.invalid")
                            : I18n.format("gtie.route.confirm", view.count())))
                .onMousePressed(button -> button == 0 && view.count() > 0 && sync.confirm(view.index, view.count())));
    }
}
