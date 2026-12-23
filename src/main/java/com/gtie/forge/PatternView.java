package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.Locale;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The scope switch only changes the local review. Both quotes originate on the server. */
@SideOnly(Side.CLIENT)
final class PatternView extends Widget<PatternView> {

    private final PatternUI.Display display;
    private PatternPage page;
    private boolean sent;

    private PatternView(PatternUI.Display display) {
        this.display = display;
        page = display.page;
        size(308, 226);
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie.pattern." + key, args);
    }

    private static String name(ItemStack stack) {
        return stack.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    static void populate(ModularPanel panel, PatternUI.Display display, PatternUI.Sync sync) {
        PatternView view = new PatternView(display);
        panel.child(view);
        panel.child(button(() -> "×", () -> true, () -> false, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(281, 3)
            .size(19, 17));
        if (view.page == null) return;
        for (int i = 0; i < 3; i++) {
            int index = i;
            panel.child(
                new Widget<>().pos(8, 58 + 39 * i)
                    .size(292, 36)
                    .tooltipDynamic(t -> {
                        Row row = view.page.rows[index];
                        if (row.output != null) {
                            t.addLine(IKey.str(name(row.input)));
                            t.addLine(IKey.str(name(row.output)));
                            t.addLine(IKey.str(cost(row)));
                        }
                        t.addLine(IKey.str(status(row)));
                    })
                    .tooltipAutoUpdate(true));
        }
        boolean choice = display.pair != null;
        // Keep the lower-left inventory controls clear at 320 x 240 GUI units.
        if (choice) panel.child(
            button(() -> fit(tr(view.page == display.page ? "add" : "solo"), 74), () -> !view.sent, () -> false, () -> {
                view.page = view.page == display.page ? display.pair : display.page;
                return true;
            }).pos(42, 198)
                .size(82, 21));
        int width = choice ? 170 : 292;
        panel.child(
            button(
                () -> fit(view.page.count() > 0 ? tr("confirm", view.page.count()) : tr("none"), width - 8),
                () -> !view.sent && view.page.count() > 0,
                () -> true,
                () -> view.sent = sync.confirm(view.page.second != null)).pos(300 - width, 198)
                    .size(width, 21));
    }

    private static String cost(Row row) {
        return row.rate + " EU/t × " + row.ticks + " t = " + (long) row.rate * row.ticks + " EU";
    }

    private static String status(Row row) {
        return row.state == State.READY ? tr("ready", row.slot + 1)
            : tr(
                row.state.name()
                    .toLowerCase(Locale.ROOT));
    }

    private static void site(String id, Pos pos, boolean wiremill, int selector, int blanks, int y, boolean active) {
        text(id, 10, y, active ? ACTION : MUTED);
        text(fit(tr(wiremill ? "wiremill" : "bender"), 60), 22, y, active ? TEXT : MUTED);
        text("#" + selector, 86, y, active ? INCOMING : MUTED);
        text(pos.x + " " + pos.y + " " + pos.z, 110, y, active ? TEXT : MUTED);
        alignRight(fit(tr("stock", blanks), 56), 298, y, !active ? MUTED : blanks == 0 ? WARN : TEXT);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 226, CANVAS);
        if (page == null) {
            text(fit(tr("stale"), 265), 8, 8, WARN);
            return;
        }
        text(fit(tr("heading"), 219), 8, 7, TEXT);
        alignRight(page.second == null ? "A" : "A + B", 272, 7, ACTION);
        drawRect(8, 21, 292, 1, RULE);
        site("A", page.pos, page.wiremill, page.selector, page.blanks, 26, true);
        PatternPage pair = display.pair;
        if (pair != null)
            site("B", pair.second, pair.secondWiremill, pair.secondSelector, pair.secondBlanks, 41, page == pair);
        else text(fit(tr("blanks", page.blanks), 289), 10, 41, MUTED);
        for (int i = 0; i < page.rows.length; i++) {
            Row row = page.rows[i];
            int y = 58 + i * 39;
            int tone = row.state == State.READY ? GOOD : row.state == State.EMPTY ? MUTED : WARN;
            drawRect(8, y, 292, 36, SURFACE);
            drawRect(8, y, 2, 36, tone);
            text("" + (i + 1), 14, y + 6, MUTED);
            if (row.output == null) {
                text(fit(status(row), 264), 26, y + 6, tone);
                continue;
            }
            text(fit(name(row.input), 168), 26, y + 3, TEXT);
            text(fit("→ " + name(row.output), 168), 26, y + 14, TEXT);
            text(fit(cost(row), 168), 26, y + 25, INCOMING);
            drawRect(199, y + 4, 1, 28, RULE);
            text(page.toSecond(i) ? "B" : "A", 207, y + 7, ACTION);
            text(fit(status(row), 89), 207, y + 21, tone);
        }
        boolean mixed = page.second != null && page.wiremill != page.secondWiremill;
        text(fit(tr(mixed ? "mixed" : "help"), 292), 8, 181, MUTED);
    }
}
