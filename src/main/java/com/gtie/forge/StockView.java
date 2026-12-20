package com.gtie.forge;

import java.util.Locale;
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
        final String[][] cells;
        final boolean freeCpu;
        final int rows;
        int ready;
        private boolean canPlan, calculating;

        boolean enabled(boolean confirm) {
            return !calculating && (confirm ? ready > 0 : ready == 0 && canPlan && freeCpu);
        }

        private final long received = System.nanoTime();

        private Page(PacketBuffer in, boolean me) {
            cells = new String[StockTargets.LIMIT][me ? 5 : 4];
            revision = in.readLong();
            x = in.readInt();
            y = in.readInt();
            z = in.readInt();
            rows = in.readUnsignedByte();
            freeCpu = me && in.readBoolean();
        }

        static Page read(PacketBuffer in, boolean me) {
            if (in.readableBytes() < (me ? 22 : 21)) return null;
            Page page = new Page(in, me);
            int rows = page.rows;
            if (rows > StockTargets.LIMIT || in.readableBytes() != rows * (me ? 40 : 19)) return null;
            for (int i = 0; i < rows; i++) {
                Item item = Item.getItemById(in.readInt());
                int damage = in.readInt();
                boolean tagged = in.readBoolean();
                int goal = in.readInt();
                StockPlan plan = me ? new StockPlan(in.readLong(), in.readLong(), in.readLong())
                    : new StockPlan(in.readInt(), 0, 0);
                int state = me ? in.readUnsignedByte() : 0;
                if (state >= StockUI.Line.values().length) return null;
                StockUI.Line line = StockUI.Line.values()[state];
                int mask = in.readUnsignedShort();
                if (item == null || goal < 1
                    || goal > StockTargets.MAX_GOAL
                    || plan.held < (me ? -1 : 0)
                    || plan.incoming < -1
                    || plan.batch < -1
                    || mask > 511) return null;
                String slot = mask == 0 ? "" : "[" + (Integer.numberOfTrailingZeros(mask) + 1) + "] ";
                String name = slot + name(new ItemStack(item, 1, damage)) + (tagged ? " *" : "");
                String[] row = page.cells[i];
                row[0] = name;
                row[1] = amount(plan.held);
                row[2] = String.valueOf(goal);
                row[3] = amount(plan.shortage(goal));
                if (me) {
                    String batch = plan.batch <= 0
                        ? I18n.format(plan.batch == 0 ? "gtie.stock.no_pattern" : "gtie.stock.no_batch")
                        : I18n.format("gtie.stock.batch", plan.batch, amount(plan.rounded(goal)));
                    row[4] = I18n.format("gtie.stock.delivery", amount(plan.incoming), batch);
                    if (line != StockUI.Line.NONE) row[4] += "  /  " + I18n.format(
                        "gtie.stock.state." + line.name()
                            .toLowerCase(Locale.ROOT));
                    if (line == StockUI.Line.READY) {
                        if (!page.freeCpu || plan.rounded(goal) <= 0) return null;
                        page.ready++;
                    }
                    page.canPlan |= line.canPlan();
                    page.calculating |= line == StockUI.Line.CALCULATING;
                }
            }
            return page.calculating && page.ready > 0 ? null : page;
        }

        private static String amount(long value) {
            return value < 0 ? "?" : Long.toString(value);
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
        return page == null ? I18n.format(sync.me ? "gtie.stock.denied" : "gtie.stock.unknown")
            : I18n.format(sync.me ? "gtie.stock.me" : "gtie.stock.scope", page.x, page.y, page.z);
    }

    static void populate(ModularPanel panel, Sync sync) {
        int extra = sync.me ? 42 : 0;
        int stride = sync.me ? 33 : 19;
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(TerminalView.label(IKey.dynamic(() -> scope(sync)), 8, 6, 274, INK));
        panel.child(
            new Rectangle().color(0xff10212b)
                .asWidget()
                .pos(5, 19)
                .size(296, 74 + extra));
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
                    38 + stride * r,
                    widths[c],
                    c == 3 ? 0xffffce78 : TEXT);
                panel.child(cell);
            }
        }
        for (int i = 0; i < StockTargets.LIMIT; i++) {
            int row = i;
            if (sync.me) panel
                .child(TerminalView.label(IKey.dynamic(() -> value(sync, row, 4)), 9, 51 + stride * row, 269, CYAN));
            panel.child(
                new ButtonWidget<>().pos(280, 34 + stride * i)
                    .size(17, 17)
                    .overlay(IKey.str("x"))
                    .tooltipDynamic(t -> t.addLine(IKey.lang("gtie.stock.remove")))
                    .onMousePressed(button -> button == 0 && !value(sync, row, 0).isEmpty() && sync.request(row, 0)));
        }
        panel.child(TerminalView.label(IKey.lang("gtie.stock.help"), 8, 97 + extra, 290, INK));
        TextFieldWidget goal = new TextFieldWidget().setMaxLength(6)
            .setPattern(Pattern.compile("[0-9]*"));
        goal.hintText(I18n.format("gtie.stock.goal"));
        int[] selected = { -1 };
        for (int i = 0; i < 9; i++) {
            int slot = i;
            panel.child(
                new ButtonWidget<>().pos(8 + 20 * i, 111 + extra)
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
            goal.pos(191, 111 + extra)
                .size(49, 18));
        panel.child(
            new ButtonWidget<>().pos(243, 111 + extra)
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
                134 + extra,
                290,
                INK));
        panel.child(
            TerminalView.label(
                sync.me ? IKey.dynamic(() -> cpu(sync)) : IKey.lang("gtie.stock.local"),
                8,
                154 + extra,
                sync.me ? 94 : 290,
                INK));
        if (sync.me) {
            panel.child(orderButton(sync, false, 106, 77));
            panel.child(orderButton(sync, true, 186, 112));
        }
    }

    private static ButtonWidget<?> orderButton(Sync sync, boolean confirm, int x, int width) {
        return new ButtonWidget<>().pos(x, 191)
            .size(width, 18)
            .overlay(IKey.dynamic(() -> {
                Page page = sync.visible();
                String color = page != null && page.enabled(confirm) ? "§0" : "§8";
                return color + (confirm ? I18n.format("gtie.stock.confirm", page == null ? 0 : page.ready)
                    : I18n.format("gtie.stock.plan"));
            }))
            .onMousePressed(button -> button == 0 && sync.order(confirm));
    }

    private static String cpu(Sync sync) {
        Page page = sync.visible();
        return page == null ? "" : I18n.format(page.freeCpu ? "gtie.stock.cpu_free" : "gtie.stock.cpu_busy");
    }

    private static String sample(int slot) {
        return name(Minecraft.getMinecraft().thePlayer.inventory.mainInventory[slot]);
    }
}
