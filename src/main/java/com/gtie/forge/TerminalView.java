package com.gtie.forge;

import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.forge.TerminalUI.PageSync;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class TerminalView {

    private static final int INK = 0xff192936, TEXT = 0xffdae8ed, CYAN = 0xff75deed;

    private TerminalView() {}

    static void populate(ModularPanel panel, PageSync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        panel.child(label(IKey.lang("tile.gtie.industrial_terminal.name"), 8, 5, 265, INK));
        panel.child(
            new Rectangle().color(0xff10212b)
                .asWidget()
                .pos(5, 18)
                .size(300, 176));
        panel.child(label(IKey.lang("gtie.terminal.position"), 10, 20, 132, CYAN));
        panel.child(label(IKey.lang("gtie.terminal.state"), 145, 20, 76, CYAN));
        panel.child(label(IKey.lang("gtie.terminal.energy"), 218, 20, 82, CYAN).textAlign(Alignment.CenterRight));
        for (int i = 0; i < TerminalPage.SIZE; i++) {
            final int slot = i;
            int y = 32 + i * 10;
            if (i % 2 == 0) panel.child(
                new Rectangle().color(0xff1c3440)
                    .asWidget()
                    .pos(6, y)
                    .size(298, 10));
            panel.child(label(IKey.dynamic(() -> position(row(sync, slot))), 10, y, 133, TEXT));
            panel.child(
                label(IKey.dynamic(() -> status(row(sync, slot))), 145, y, 75, TEXT)
                    .color(() -> color(row(sync, slot))));
            panel.child(
                label(IKey.dynamic(() -> energy(row(sync, slot))), 219, y, 81, TEXT).textAlign(Alignment.CenterRight));
        }
        panel.child(
            label(
                IKey.dynamic(
                    () -> sync.display != null && sync.display.page.total == 0 ? I18n.format("gtie.terminal.empty")
                        : ""),
                10,
                102,
                290,
                TEXT).textAlign(Alignment.Center));
        panel.child(label(IKey.dynamic(() -> page(sync.display)), 36, 198, 238, INK).textAlign(Alignment.Center));
        panel.child(
            new ButtonWidget<>().pos(6, 197)
                .size(26, 16)
                .overlay(IKey.str("<"))
                .onMousePressed(button -> button == 0 && sync.navigate(-1)));
        panel.child(
            new ButtonWidget<>().pos(278, 197)
                .size(26, 16)
                .overlay(IKey.str(">"))
                .onMousePressed(button -> button == 0 && sync.navigate(1)));
    }

    // Long negative coordinates and translated headings must never wrap into the next sensor row.
    private static final class Cell extends TextWidget<Cell> {

        private final int width;

        Cell(IKey key, int width) {
            super(key);
            this.width = width;
        }

        @Override
        protected void onTextChanged(String text) {
            int pixels = Minecraft.getMinecraft().fontRenderer.getStringWidth(text);
            scale(pixels > width ? (float) width / pixels : 1F);
            super.onTextChanged(text);
        }
    }

    private static TextWidget<?> label(IKey key, int x, int y, int width, int color) {
        return new Cell(key, width).pos(x, y)
            .size(width, 10)
            .color(color)
            .shadow(false);
    }

    private static Row row(PageSync sync, int slot) {
        TerminalProtocol current = sync.display;
        return current == null || slot >= current.page.rows.size() ? null : current.page.rows.get(slot);
    }

    private static String position(Row row) {
        return row == null ? ""
            : row.x + "  " + row.y + "  " + row.z + "  " + I18n.format("gtie.terminal.face." + row.face);
    }

    private static String status(Row row) {
        return row == null ? ""
            : I18n.format(
                "gtie.terminal." + row.state.name()
                    .toLowerCase(Locale.ROOT));
    }

    private static int color(Row row) {
        if (row == null || row.state == State.IDLE) return TEXT;
        return row.state == State.ACTIVE ? 0xff85ebb1 : 0xffffc172;
    }

    private static String energy(Row row) {
        return row == null || !row.hasReading() ? "" : compact(row.stored) + " / " + compact(row.capacity);
    }

    private static String compact(long eu) {
        if (eu < 100000) return Long.toString(eu);
        int group = 0;
        for (; eu >= 1000; eu /= 1000) group++;
        return Long.toString(eu) + " kMGTPE".charAt(group);
    }

    private static String page(TerminalProtocol current) {
        if (current == null) return "...";
        TerminalPage page = current.page;
        return I18n.format("gtie.terminal.page", page.index + 1, TerminalPage.pages(page.total), page.total);
    }
}
