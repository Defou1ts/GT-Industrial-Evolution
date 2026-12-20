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
    private final BufferRouteView first;
    private boolean paired;
    private int index;

    private BufferRouteView(BufferOffer page, BufferRouteView first) {
        this.first = first;
        this.page = page;
        field = new TextFieldWidget().setMaxLength(2)
            .setPattern(Pattern.compile("[0-9]*"))
            .value(new StringValue(Integer.toString(row().limit())));
    }

    private Row row() {
        return page.rows.get(index);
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
            (source ? row.from : first == null ? row.to : page.secondSlot(first.row(), row)) + 1,
            current,
            current + (source ? -count() : count()));
    }

    private BufferOffer.Selection selection(BufferRouteView other) {
        return paired ? new BufferOffer.Selection(row(), count(), other.row(), other.count())
            : new BufferOffer.Selection(row(), count());
    }

    private String caption(BufferRouteView other) {
        BufferOffer.Selection order = selection(other);
        if (order.total() > BufferOffer.BATCH) return I18n.format("gtie.route.over");
        if (!page.accepts(order)) return I18n.format("gtie.route.invalid");
        return I18n.format(paired ? "gtie.route.both" : "gtie.route.confirm", order.total());
    }

    static void populate(ModularPanel panel, BufferOffer page, BufferRouteUI.Sync sync) {
        BufferRouteView main = new BufferRouteView(page, null);
        BufferRouteView other = new BufferRouteView(page, main);
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(
            TerminalView
                .label(IKey.lang("gtie.route.title", page.target.x, page.target.y, page.target.z), 8, 10, 277, INK));
        main.line(panel, 22);
        boolean multiple = page.rows.size() > 1;
        if (multiple) {
            other.line(panel, 100);
            panel.child(
                new ButtonWidget<>().pos(8, 106)
                    .size(292, 22)
                    .setEnabledIf(w -> !main.paired)
                    .overlay(
                        IKey.dynamic(() -> I18n.format(other.nextRow() < 0 ? "gtie.route.unpaired" : "gtie.route.add")))
                    .onMousePressed(button -> {
                        if (button != 0 || main.paired || !other.cycle()) return false;
                        main.paired = true;
                        return true;
                    }));
            panel.child(
                TerminalView.label(IKey.lang("gtie.route.cap"), 12, 142, 284, INK)
                    .setEnabledIf(w -> !main.paired));
            panel.child(
                new ButtonWidget<>().pos(8, 179)
                    .size(96, 21)
                    .setEnabledIf(w -> main.paired)
                    .overlay(IKey.lang("gtie.route.remove"))
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        main.paired = false;
                        return true;
                    }));
        }
        panel.child(
            new ButtonWidget<>().pos(8, multiple ? 179 : 101)
                .size(292, 21)
                .setEnabledIf(w -> !main.paired)
                .overlay(IKey.dynamic(() -> main.caption(other)))
                .onMousePressed(button -> button == 0 && !main.paired && main.submit(other, sync)));
        if (multiple) panel.child(
            new ButtonWidget<>().pos(110, 179)
                .size(190, 21)
                .setEnabledIf(w -> main.paired)
                .overlay(IKey.dynamic(() -> main.caption(other)))
                .onMousePressed(button -> button == 0 && main.paired && main.submit(other, sync)));
    }

    private boolean submit(BufferRouteView other, BufferRouteUI.Sync sync) {
        BufferOffer.Selection choice = selection(other);
        return page.accepts(choice) && sync.confirm(choice);
    }

    private void line(ModularPanel panel, int y) {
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
                .setEnabledIf(w -> visible()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> balance(true)), 11, y + 25, 139, 0xff71e6fa)
                .setEnabledIf(w -> visible()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> balance(false)), 157, y + 25, 140, 0xff9debab)
                .setEnabledIf(w -> visible()));
        int controls = y + 48;
        panel.child(
            TerminalView.label(IKey.lang("gtie.route.amount"), 10, controls + 4, 45, INK)
                .setEnabledIf(w -> visible()));
        panel.child(
            field.pos(58, controls)
                .size(26, 17)
                .setEnabledIf(w -> visible()));
        panel.child(
            TerminalView.label(IKey.dynamic(() -> "/ " + row().limit()), 87, controls + 4, 27, INK)
                .setEnabledIf(w -> visible()));
        panel.child(
            new ButtonWidget<>().pos(117, controls)
                .size(28, 17)
                .setEnabledIf(w -> visible())
                .overlay(IKey.str("§01/2"))
                .onMousePressed(button -> button == 0 && set(row().limit() / 2)));
        panel.child(
            new ButtonWidget<>().pos(147, controls)
                .size(32, 17)
                .setEnabledIf(w -> visible())
                .overlay(IKey.lang("gtie.pair.max"))
                .onMousePressed(button -> button == 0 && set(row().limit())));
        if (page.rows.size() > 1) panel.child(
            new ButtonWidget<>().pos(185, controls)
                .size(115, 17)
                .setEnabledIf(w -> visible() && !paired && nextRow() != index)
                .overlay(IKey.dynamic(() -> I18n.format("gtie.route.next", index + 1, page.rows.size())))
                .onMousePressed(button -> button == 0 && !paired && cycle()));
    }
}
