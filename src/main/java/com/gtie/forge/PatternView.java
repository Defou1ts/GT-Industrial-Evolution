package com.gtie.forge;

import java.util.Locale;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class PatternView {

    private static final int INK = 0xff192936, CYAN = 0xff71e7ef, TEXT = 0xffe1edf3;

    private PatternView() {}

    private static String name(ItemStack stack) {
        return stack.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    static void populate(ModularPanel panel, PatternPage page, PatternUI.Sync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        if (page == null) return;
        panel.child(TerminalView.label(IKey.lang("gtie.pattern.title", page.selector), 9, 7, 275, INK));
        panel.child(
            TerminalView.label(IKey.lang("gtie.pattern.target", page.pos.x, page.pos.y, page.pos.z), 9, 21, 292, INK));
        for (int i = 0; i < page.rows.length; i++) {
            Row row = page.rows[i];
            int y = 36 + i * 34;
            panel.child(
                new Rectangle().color(i % 2 == 0 ? 0xff0c1c25 : 0xff172f3b)
                    .asWidget()
                    .pos(6, y)
                    .size(298, 34));
            panel.child(TerminalView.label(IKey.str("#" + (i + 1)), 11, y + 6, 20, CYAN));
            if (row.output == null) {
                panel.child(TerminalView.label(IKey.lang(key(row)), 34, y + 6, 263, TEXT));
                continue;
            }
            panel.child(TerminalView.label(IKey.str(name(row.input)), 34, y + 6, 119, TEXT));
            panel.child(TerminalView.label(IKey.str("→"), 156, y + 6, 13, CYAN));
            panel.child(TerminalView.label(IKey.str(name(row.output)), 171, y + 6, 126, TEXT));
            panel.child(
                TerminalView.label(
                    IKey.str(row.rate + " EU/t × " + row.ticks + " t = " + (long) row.rate * row.ticks + " EU"),
                    11,
                    y + 20,
                    169,
                    CYAN));
            boolean ready = row.state == State.READY;
            panel.child(
                TerminalView.label(
                    ready ? IKey.lang(key(row), row.slot + 1) : IKey.lang(key(row)),
                    182,
                    y + 20,
                    115,
                    ready ? 0xff9debab : 0xffffce78));
        }
        panel.child(TerminalView.label(IKey.lang("gtie.pattern.help"), 9, 144, 291, INK));
        panel.child(TerminalView.label(IKey.lang("gtie.pattern.blanks", page.blanks), 9, 159, 292, INK));
        panel.child(
            new ButtonWidget<>().pos(8, 172)
                .size(294, 17)
                .overlay(
                    IKey.str(
                        page.count() > 0 ? "§0" + I18n.format("gtie.pattern.confirm", page.count())
                            : "§8" + I18n.format("gtie.pattern.none")))
                .onMousePressed(button -> button == 0 && page.count() > 0 && sync.confirm()));
    }

    private static String key(Row row) {
        return "gtie.pattern." + row.state.name()
            .toLowerCase(Locale.ROOT);
    }
}
