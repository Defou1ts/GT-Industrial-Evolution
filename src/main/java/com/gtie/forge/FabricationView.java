package com.gtie.forge;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class FabricationView {

    private FabricationView() {}

    private static String stack(ItemStack item) {
        if (item == null) return "–";
        return item.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    static void populate(ModularPanel panel, FabricationPlan plan, FabricationUI.Sync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        if (plan == null) return;
        panel.child(
            TerminalView
                .label(IKey.lang("gtie.pair.title", plan.pos.x, plan.pos.y, plan.pos.z), 9, 8, 275, 0xff192936));
        FabricationPlan[] selection = { plan };
        if (plan.alternate != null) panel.child(
            new ButtonWidget<>().pos(8, 162)
                .size(98, 19)
                .overlay(IKey.lang("gtie.pair.swap"))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    selection[0] = selection[0] == plan ? plan.alternate : plan;
                    return true;
                }));
        for (int i = 0; i < 2; i++) {
            int index = i;
            Lane lane = plan.lanes[i];
            int y = 23 + i * 65;
            panel.child(
                new Rectangle().color(0xff0c1c25)
                    .asWidget()
                    .pos(6, y)
                    .size(296, 62));
            panel.child(
                TerminalView.label(
                    IKey.lang(i == 0 ? "gtie.pair.bend" : "gtie.pair.wire", lane.selector),
                    11,
                    y + 5,
                    155,
                    0xff71e7ef));
            if (lane.feed != null) panel.child(TerminalView.label(IKey.dynamic(() -> {
                Lane current = selection[0].lanes[index];
                return I18n.format("gtie.pair.cost", current.rate, current.ticks);
            }), 166, y + 5, 130, 0xff71e7ef));
            panel.child(
                TerminalView
                    .label(IKey.dynamic(() -> stack(selection[0].lanes[index].feed)), 11, y + 24, 128, 0xffe1edf3));
            panel.child(TerminalView.label(IKey.str("→"), 145, y + 24, 12, 0xffe1edf3));
            panel.child(
                TerminalView.label(
                    IKey.dynamic(() -> stack(selection[0].lanes[index].forecast)),
                    160,
                    y + 24,
                    137,
                    0xffe1edf3));
            panel.child(
                TerminalView.label(
                    plan.section() ? IKey.dynamic(() -> I18n.format("gtie.pair.outlet", selection[0].slot(index) + 1))
                        : IKey.lang("gtie.pair.return", i + 3, stack(lane.finished)),
                    11,
                    y + 43,
                    285,
                    0xff9debab));
        }
        panel.child(
            new ButtonWidget<>().pos(plan.alternate == null ? 8 : 110, 162)
                .size(plan.alternate == null ? 292 : 190, 19)
                .overlay(
                    plan.section() ? IKey.dynamic(() -> I18n.format("gtie.pair.feed", selection[0].inputs()))
                        : IKey.lang("gtie.pair.confirm", plan.returns(), plan.inputs()))
                .onMousePressed(button -> button == 0 && sync.confirm(selection[0] != plan)));
    }
}
