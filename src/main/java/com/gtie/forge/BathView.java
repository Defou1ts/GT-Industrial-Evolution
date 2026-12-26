package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.function.IntSupplier;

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

    private BathQuote quote;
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
                .size(292, 28)
                .tooltipDynamic(t -> {
                    t.addLine(IKey.str(name(q.input)));
                    t.addLine(IKey.str(name(q.output)));
                    t.addLine(IKey.str(q.stock.getLocalizedName()));
                }));
        view.quantity(panel, 105, 22, "-", () -> view.quote.requested - 1);
        int x = 131;
        for (int count : new int[] { 1, 8, 16, 32 }) {
            view.quantity(panel, x, 22, Integer.toString(count), () -> count);
            x += 26;
        }
        view.quantity(panel, 235, 39, fit(tr("all"), 35), () -> q.input.stackSize);
        view.quantity(panel, 278, 22, "+", () -> view.quote.requested + 1);
        panel.child(
            button(
                () -> fit(
                    view.quote.oversized() ? tr("choose", BathQuote.bathLimit(view.quote.perItem))
                        : tr("allow", view.quote.available()),
                    246),
                () -> !view.submitted && view.alternative(),
                () -> true,
                view::selectOrAllow).pos(42, 163)
                    .size(258, 20)
                    .setEnabledIf(w -> view.alternative()));
        panel.child(
            button(
                view::action,
                () -> !view.submitted && view.quote.dispatch(sync.partial()) > 0,
                () -> true,
                () -> view.submitted = sync.send(view.quote.requested, false)).pos(42, 189)
                    .size(258, 22));
    }

    private void quantity(ModularPanel panel, int x, int width, String label, IntSupplier target) {
        panel.child(
            button(
                () -> label,
                () -> !submitted && !sync.partial()
                    && target.getAsInt() != quote.requested
                    && BathQuote.validCount(target.getAsInt(), quote.input.stackSize),
                () -> false,
                () -> {
                    quote = quote.select(target.getAsInt());
                    return true;
                }).pos(x, 54)
                    .size(width, 20));
    }

    private boolean alternative() {
        return !sync.partial() && (quote.oversized() || quote.canSplit());
    }

    private boolean selectOrAllow() {
        if (!quote.oversized()) return sync.send(quote.requested, true);
        // Editing never arms a partial transfer, even when the smaller lot is short on fluid.
        quote = quote.select(BathQuote.bathLimit(quote.perItem));
        return true;
    }

    private String action() {
        if (quote.oversized()) return fit(tr("reduce"), 246);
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
        alignRight(q.requested + " × " + q.perItem + " mB = " + q.required() + " mB", 300, 43, MUTED);

        text(fit(tr("batch"), 52), 8, 60, TEXT);
        alignRight(q.requested + " / " + q.input.stackSize, 99, 60, ACTION);
        drawRect(8, 78, 171, 51, SURFACE);
        stock("held", q.inBath, 82, GOOD);
        stock("tank", q.stock.amount, 95, INCOMING);
        int held = Math.min(q.inBath, q.required()) * 158 / q.required();
        int covered = (q.required() - q.shortage()) * 158 / q.required();
        drawRect(14, 108, 158, 4, RULE);
        if (held > 0) drawRect(14, 108, held, 4, GOOD);
        if (covered > held) drawRect(14 + held, 108, covered - held, 4, INCOMING);
        stock("missing", q.shortage(), 116, q.shortage() == 0 ? GOOD : WARN);

        int count = sync.partial() ? q.available() : q.requested;
        drawRect(185, 78, 115, 51, SURFACE);
        text(fit(tr("draw"), 103), 191, 82, MUTED);
        alignRight(q.draw(count) + " mB", 294, 93, q.shortage() > 0 && !sync.partial() ? WARN : TEXT);
        text(fit(tr("remain"), 103), 191, 105, MUTED);
        alignRight(Integer.toString(q.input.stackSize - count), 294, 116, TEXT);
        text(
            fit(
                q.oversized() ? tr("limit", BathQuote.MV_CAPACITY, BathQuote.bathLimit(q.perItem))
                    : tr("balance", q.available(), q.requested, q.shortage()),
                292),
            8,
            134,
            q.available() == q.requested ? GOOD : WARN);
        boolean blocked = !sync.partial() && q.toRemove() > 0;
        String status = blocked ? tr("free", q.produced, q.capacity, q.toRemove())
            : tr("output", q.produced, count, q.capacity);
        text(fit(status, 292), 8, 148, blocked ? WARN : MUTED);
        if (sync.partial()) text(fit(tr("allowed", q.input.stackSize - count), 258), 42, 169, GOOD);
        else if (!alternative()) text(fit(tr("full"), 258), 42, 169, TEXT);
    }
}
