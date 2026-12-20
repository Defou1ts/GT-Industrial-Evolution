package com.gtie.forge;

import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.StockUI.Sync;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class StockView {

    private static final int INK = 0xff192936, TEXT = 0xffdae8ed, CYAN = 0xff75deed;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,6}");

    static final class Page {

        final long revision;
        final int x, y, z;
        final String[][] cells = new String[StockTargets.LIMIT][4];
        private final long received = System.nanoTime();

        private Page(PacketBuffer in) {
            revision = in.readLong();
            x = in.readInt();
            y = in.readInt();
            z = in.readInt();
        }

        static Page read(PacketBuffer in) {
            if (in.readableBytes() < 21) return null;
            Page page = new Page(in);
            int rows = in.readUnsignedByte();
            if (rows > StockTargets.LIMIT || in.readableBytes() != rows * 19) return null;
            for (int i = 0; i < rows; i++) {
                Item item = Item.getItemById(in.readInt());
                int damage = in.readInt();
                boolean tagged = in.readBoolean();
                int goal = in.readInt(), held = in.readInt(), mask = in.readUnsignedShort();
                if (item == null || goal < 1 || goal > StockTargets.MAX_GOAL || held < 0 || mask > 511) return null;
                String slot = mask == 0 ? "" : "[" + (Integer.numberOfTrailingZeros(mask) + 1) + "] ";
                String name = slot + name(new ItemStack(item, 1, damage)) + (tagged ? " *" : "");
                page.cells[i] = new String[] { name, String.valueOf(held), String.valueOf(goal),
                    String.valueOf(Math.max(0, goal - held)) };
            }
            return page;
        }

        boolean fresh() {
            return System.nanoTime() - received < 2000000000L;
        }
    }

    private static String name(ItemStack stack) {
        return stack == null ? "-"
            : EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private static String value(Sync sync, int row, int col) {
        Page page = sync.visible();
        return page == null || page.cells[row][col] == null ? "" : page.cells[row][col];
    }

    private static String scope(Sync sync) {
        Page page = sync.visible();
        return page == null ? I18n.format("gtie.stock.unknown")
            : I18n.format("gtie.stock.scope", page.x, page.y, page.z);
    }

    static void populate(ModularPanel panel, Sync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(TerminalView.label(IKey.dynamic(() -> scope(sync)), 8, 6, 274, INK));
        panel.child(
            new Rectangle().color(0xff10212b)
                .asWidget()
                .pos(5, 19)
                .size(296, 74));
        String[] keys = { "sample", "held", "goal", "gap" };
        int[] x = { 9, 142, 188, 233 };
        int[] widths = { 130, 43, 42, 45 };
        for (int col = 0; col < keys.length; col++) {
            int c = col;
            panel.child(TerminalView.label(IKey.lang("gtie.stock." + keys[c]), x[c], 22, widths[c], CYAN));
            for (int i = 0; i < StockTargets.LIMIT; i++) {
                int r = i;
                TextWidget<?> cell = TerminalView.label(
                    IKey.dynamic(() -> value(sync, r, c)),
                    x[c],
                    38 + 19 * r,
                    widths[c],
                    c == 3 ? 0xffffce78 : TEXT);
                panel.child(cell);
            }
        }
        for (int i = 0; i < StockTargets.LIMIT; i++) {
            int row = i;
            panel.child(
                new ButtonWidget<>().pos(280, 34 + 19 * i)
                    .size(17, 17)
                    .overlay(IKey.str("x"))
                    .tooltipDynamic(t -> t.addLine(IKey.lang("gtie.stock.remove")))
                    .onMousePressed(button -> button == 0 && !value(sync, row, 0).isEmpty() && sync.request(row, 0)));
        }
        panel.child(TerminalView.label(IKey.lang("gtie.stock.help"), 8, 97, 290, INK));
        TextFieldWidget goal = new TextFieldWidget().setMaxLength(6)
            .setPattern(Pattern.compile("[0-9]*"));
        goal.hintText(I18n.format("gtie.stock.goal"));
        int[] selected = { -1 };
        for (int i = 0; i < 9; i++) {
            int slot = i;
            panel.child(
                new ButtonWidget<>().pos(8 + 20 * i, 111)
                    .size(19, 18)
                    .overlay(IKey.dynamic(() -> (selected[0] == slot ? "§a" : "") + (slot + 1)))
                    .tooltipDynamic(t -> t.addLine(IKey.str(sample(slot))))
                    .tooltipAutoUpdate(true)
                    .onMousePressed(button -> {
                        if (button != 0) return false;
                        selected[0] = slot;
                        return true;
                    }));
        }
        panel.child(
            goal.pos(191, 111)
                .size(49, 18));
        panel.child(
            new ButtonWidget<>().pos(243, 111)
                .size(55, 18)
                .overlay(IKey.lang("gtie.stock.save"))
                .onMousePressed(button -> {
                    String text = goal.getText();
                    return button == 0 && selected[0] >= 0
                        && NUMBER.matcher(text)
                            .matches()
                        && Integer.parseInt(text) > 0
                        && sync.request(selected[0], Integer.parseInt(text));
                }));
        panel.child(
            TerminalView.label(
                IKey.dynamic(
                    () -> selected[0] < 0 ? I18n.format("gtie.stock.choose")
                        : "[" + (selected[0] + 1) + "] " + sample(selected[0])),
                8,
                134,
                290,
                INK));
        panel.child(TerminalView.label(IKey.lang("gtie.stock.local"), 8, 154, 290, INK));
    }

    private static String sample(int slot) {
        return name(Minecraft.getMinecraft().thePlayer.inventory.mainInventory[slot]);
    }
}
