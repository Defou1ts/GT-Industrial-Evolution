package com.gtie.forge;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widgets.ButtonWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class BathView {

    private static final int INK = 0xff192936, TEXT = 0xffe1edf3, CYAN = 0xff71e7ef;

    private BathView() {}

    private static String name(ItemStack item) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    static void populate(ModularPanel panel, BathQuote q, BathUI.Sync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        if (q == null) return;
        panel.child(TerminalView.label(IKey.lang("gtie.bath.title", q.tank.x, q.tank.y + 1, q.tank.z), 9, 8, 275, INK));
        panel.child(
            new Rectangle().color(0xff0c1c25)
                .asWidget()
                .pos(6, 24)
                .size(294, 69));
        panel.child(TerminalView.label(IKey.str(name(q.input)), 11, 30, 129, TEXT));
        panel.child(TerminalView.label(IKey.str("→"), 147, 30, 14, CYAN));
        panel.child(TerminalView.label(IKey.str(name(q.output)), 164, 30, 132, TEXT));
        panel.child(
            TerminalView
                .label(IKey.str(q.stock.getLocalizedName() + "   " + q.stock.amount + " mB"), 11, 46, 283, CYAN));
        panel.child(
            TerminalView.label(
                IKey.str(q.input.stackSize + " × " + q.perItem + " mB = " + q.required() + " mB"),
                11,
                62,
                283,
                TEXT));
        int deficit = Math.max(0, q.required() - q.stock.amount);
        panel.child(
            TerminalView.label(
                IKey.lang("gtie.bath.balance", q.available(), q.input.stackSize, deficit),
                11,
                78,
                283,
                deficit > 0 ? 0xffffce78 : 0xff9debab));
        panel.child(TerminalView.label(IKey.lang("gtie.bath.scope"), 9, 99, 288, INK));
        if (q.canSplit()) {
            panel.child(
                new ButtonWidget<>().pos(8, 115)
                    .size(290, 18)
                    .overlay(
                        IKey.dynamic(
                            () -> sync.partial()
                                ? "§0" + I18n.format("gtie.bath.allowed", q.input.stackSize - q.available())
                                : "§0" + I18n.format("gtie.bath.allow", q.available())))
                    .onMousePressed(button -> button == 0 && sync.send(true)));
        } else panel.child(TerminalView.label(IKey.lang("gtie.bath.full"), 9, 120, 288, INK));
        panel.child(
            new ButtonWidget<>().pos(8, 138)
                .size(290, 18)
                .overlay(IKey.dynamic(() -> {
                    int n = q.dispatch(sync.partial());
                    return n > 0 ? "§0" + I18n.format("gtie.bath.confirm", n, n * q.perItem)
                        : "§8" + I18n.format("gtie.bath.wait");
                }))
                .onMousePressed(button -> button == 0 && sync.send(false)));
    }
}
