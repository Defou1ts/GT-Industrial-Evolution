package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Size a direct refill on stored EU. A live change never rewrites the selection being approved. */
@SideOnly(Side.CLIENT)
final class InletPowerView extends ParentWidget<InletPowerView> {

    private final MaterialList list;
    private final RepeatView review;
    private final BatchPower power;
    boolean open;
    boolean guarded;

    InletPowerView(MaterialList list, RepeatView review, BatchPower power) {
        this.list = list;
        this.review = review;
        this.power = power;
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        child(button(() -> tr("inlet.eu.fit") + "   " + amount(), this::canFit, () -> true, () -> {
            int count = ready();
            if (count < list.firstDeposit()) return false;
            open = review.open = false;
            if (count != review.count && !review.choose(count)) return false;
            guarded = true;
            return true;
        }).pos(110, 184)
            .size(190, 21));
    }

    private static String tr(String key) {
        return I18n.format("gtie." + key);
    }

    private int ready() {
        BatchPower.Sample sample = power.current();
        return sample == null ? -1 : Math.min(review.count, sample.batches(list));
    }

    private String amount() {
        int value = ready();
        return value < 0 ? "?" : Integer.toString(value);
    }

    String label() {
        return "EU  " + amount() + " / " + review.count;
    }

    private boolean canFit() {
        return open && list.deposit && ready() >= list.firstDeposit();
    }

    boolean canDeposit() {
        return !review.open && review.selected.deposit && (!guarded || ready() == review.count);
    }

    void hint() {
        int count = ready();
        String key = count < 0 ? "charge.offline" : count < review.count ? "inlet.eu.fell" : "inlet.eu.active";
        text(tr(key), 8, 169, count < 0 ? MUTED : count < review.count ? WARN : GOOD);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        BatchPower.Sample sample = power.current();
        text(tr("inlet.eu.title"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        int count = sample == null ? -1 : Math.min(review.count, sample.batches(list));
        for (int i = 0; i < 2; i++) {
            int y = 29 + i * FabricationUI.ROW_HEIGHT;
            drawRect(199, y, 101, 54, SURFACE);
            drawRect(8, y + 56, 292, 1, RULE);
            text(tr(i == 0 ? "batch.press" : "batch.mill"), 9, y + 3, TEXT);
            text(fit(BatchReview.name(list.recipes[i].forecast), 91), 204, y + 5, TEXT);
            if (sample == null) {
                text(tr("power.unknown"), 9, y + 25, MUTED);
                continue;
            }
            BatchPower.Charge charge = i == 0 ? sample.press : sample.mill;
            int lane = Math.min(review.count, list.funded(i, charge));
            int color = lane == review.count ? GOOD : WARN;
            alignRight(tr("repeat.lots") + "  " + lane + " / " + review.count, 191, y + 3, color);
            drawRect(9, y + 15, 182, 4, RULE);
            drawRect(9, y + 15, 182 * lane / review.count, 4, ACTION);
            long required = charge
                .required(review.selected.cycles(i), (long) list.recipes[i].rate * list.recipes[i].ticks);
            text(charge.stored + " / " + required + " EU", 9, y + 25, MUTED);
            if (required > charge.stored) {
                text(tr(required > charge.capacity ? "power.feed" : "power.recharge"), 9, y + 41, WARN);
                alignRight("+" + (required - charge.stored) + " EU", 191, y + 41, WARN);
            } else text(tr("power.enough"), 9, y + 41, GOOD);
            int output = list.stock.required[i] * count;
            text(tr("charge.after"), 204, y + 21, INCOMING);
            alignRight("× " + output, 295, y + 21, INCOMING);
            text(tr("charge.later"), 204, y + 37, MUTED);
            alignRight("× " + (review.selected.stock.required[i] - output), 295, y + 37, MUTED);
        }
        text(tr("inlet.eu.balance"), 8, 153, MUTED);
        String hint = sample == null ? "power.reopen"
            : count == 0 ? "power.hint" : count < list.firstDeposit() ? "repeat.staged" : "inlet.eu.check";
        text(tr(hint), 8, 169, sample == null ? MUTED : count < list.firstDeposit() ? WARN : INCOMING);
        text(tr("repeat.lots") + "  " + review.count, 8, 190, TEXT);
    }
}
