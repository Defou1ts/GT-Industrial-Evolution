package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Separate the physical stock from the amount this approval would move. */
@SideOnly(Side.CLIENT)
final class BathView extends Widget<BathView> {

    private final BathQuote quote;
    private final BathUI.Sync sync;
    private boolean submitted;

    private BathView(BathQuote quote, BathUI.Sync sync) {
        this.quote = quote;
        this.sync = sync;
        size(308, 220);
    }

    private static String name(ItemStack item) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie.bath." + key, args);
    }

    static void populate(ModularPanel panel, BathQuote q, BathUI.Sync sync) {
        BathView view = new BathView(q, sync);
        panel.child(view);
        panel.child(button(() -> "×", () -> true, () -> false, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(281, 3)
            .size(19, 17));
        if (q == null) return;
        panel.child(
            new Widget<>().pos(8, 24)
                .size(292, 31)
                .tooltipDynamic(t -> {
                    t.addLine(IKey.str(name(q.input)));
                    t.addLine(IKey.str(name(q.output)));
                    t.addLine(IKey.str(q.stock.getLocalizedName()));
                }));
        if (q.canSplit()) panel.child(
            button(() -> fit(tr("allow", q.available()), 246), () -> !sync.partial(), () -> true, () -> sync.send(true))
                .pos(42, 163)
                .size(258, 20)
                .setEnabledIf(w -> !sync.partial()));
        panel.child(
            button(
                view::action,
                () -> !view.submitted && q.dispatch(sync.partial()) > 0,
                () -> true,
                () -> view.submitted = sync.send(false)).pos(42, 189)
                    .size(258, 22));
    }

    private String action() {
        int count = quote.dispatch(sync.partial());
        if (count > 0) return fit(tr("confirm", count, quote.draw(count)), 246);
        return fit(tr(quote.toRemove() > 0 ? "clear" : "wait"), 246);
    }

    private static void stock(String key, int amount, int y, int color) {
        String value = amount + " mB";
        text(fit(tr(key), 153 - Scada.width(value)), 14, y, color);
        alignRight(value, 172, y, TEXT);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 220, CANVAS);
        BathQuote q = quote;
        if (q == null) {
            text(fit(tr("stale"), 265), 8, 8, WARN);
            return;
        }
        text(fit(tr("title", q.tank.x, q.tank.y + 1, q.tank.z), 266), 8, 7, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        text(fit(name(q.input), 134), 8, 27, TEXT);
        text("→", 149, 27, ACTION);
        alignRight(fit(name(q.output), 135), 300, 27, TEXT);
        text(fit(q.stock.getLocalizedName(), 118), 8, 43, INCOMING);
        alignRight(q.input.stackSize + " × " + q.perItem + " mB = " + q.required() + " mB", 300, 43, MUTED);

        drawRect(8, 58, 171, 66, SURFACE);
        stock("held", q.inBath, 65, GOOD);
        stock("tank", q.stock.amount, 81, INCOMING);
        int held = Math.min(q.inBath, q.required()) * 158 / q.required();
        int covered = (q.required() - q.shortage()) * 158 / q.required();
        drawRect(14, 100, 158, 5, RULE);
        if (held > 0) drawRect(14, 100, held, 5, GOOD);
        if (covered > held) drawRect(14 + held, 100, covered - held, 5, INCOMING);
        stock("missing", q.shortage(), 110, q.shortage() == 0 ? GOOD : WARN);

        int count = sync.partial() ? q.available() : q.input.stackSize;
        drawRect(185, 58, 115, 66, SURFACE);
        text(fit(tr("draw"), 103), 191, 65, MUTED);
        alignRight(q.draw(count) + " mB", 294, 79, q.shortage() > 0 && !sync.partial() ? WARN : TEXT);
        text(fit(tr("batch"), 103), 191, 96, MUTED);
        alignRight(count + " × " + q.perItem + " mB", 294, 110, TEXT);
        text(
            fit(tr("balance", q.available(), q.input.stackSize, q.shortage()), 292),
            8,
            131,
            q.available() == q.input.stackSize ? GOOD : WARN);
        boolean blocked = !sync.partial() && q.toRemove() > 0;
        String status = blocked ? tr("free", q.produced, q.capacity, q.toRemove())
            : tr("output", q.produced, count, q.capacity);
        text(fit(status, 292), 8, 146, blocked ? WARN : MUTED);
        if (sync.partial()) text(fit(tr("allowed", q.input.stackSize - count), 258), 42, 169, GOOD);
        else if (!q.canSplit()) text(fit(tr("full"), 258), 42, 169, TEXT);
    }
}
