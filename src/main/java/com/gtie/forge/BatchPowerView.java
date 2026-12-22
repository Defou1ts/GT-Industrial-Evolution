package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.FabricationUI.PAIR_HEIGHT;
import static com.gtie.forge.FabricationUI.ROW_HEIGHT;
import static com.gtie.forge.Scada.*;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.widget.ParentWidget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Inspect a frozen quote and optionally review a smaller load before confirming. */
@SideOnly(Side.CLIENT)
final class BatchPowerView {

    private final int single;
    private final StageWork processing;
    private boolean open, second;

    BatchPowerView(ParentWidget<?> review, int single, int x, BooleanSupplier available, BooleanSupplier fit) {
        this(review, single, x, available, fit, null, null);
    }

    BatchPowerView(ParentWidget<?> review, int single, int x, BooleanSupplier available, BooleanSupplier fit,
        StageWork processing, BooleanSupplier portion) {
        this.single = single;
        this.processing = processing;
        if (fit != null) review.child(
            button(() -> I18n.format("gtie.charge.plan"), () -> open && available.getAsBoolean(), () -> true, fit)
                .pos(192, 4)
                .size(88, 18)
                .setEnabledIf(w -> open && available.getAsBoolean()));
        if (portion != null) review.child(
            button(() -> I18n.format("gtie.charge.plan"), () -> second && available.getAsBoolean(), () -> true, portion)
                .pos(192, 4)
                .size(88, 18)
                .setEnabledIf(w -> second && available.getAsBoolean()));
        if (processing != null) review.child(
            button(
                () -> I18n.format(second ? "gtie.power.back" : "gtie.power.second"),
                () -> !open && available.getAsBoolean(),
                () -> second && portion == null,
                () -> {
                    second = !second;
                    return true;
                }).pos(232, PAIR_HEIGHT - 29)
                    .size(68, 21)
                    .setEnabledIf(w -> !open && available.getAsBoolean()));
        // Return at the same position. A double click can never approve the order.
        review.child(
            button(
                () -> I18n
                    .format(open ? "gtie.power.back" : processing == null ? "gtie.line.reserve" : "gtie.power.first"),
                () -> !second && available.getAsBoolean(),
                () -> open && fit == null,
                () -> {
                    open = !open;
                    return true;
                }).pos(x, PAIR_HEIGHT - (single < 0 ? 0 : ROW_HEIGHT) - 29)
                    .size(68, 21)
                    .setEnabledIf(w -> !second && available.getAsBoolean()));
    }

    boolean open() {
        return open || second;
    }

    void draw(FabricationPlan order, BatchPower power) {
        int offset = single < 0 ? 0 : ROW_HEIGHT;
        drawRect(0, 0, 308, PAIR_HEIGHT - offset, CANVAS);
        if (second) {
            receiving(power.receiver());
            return;
        }
        String title = I18n.format("gtie.power.preview");
        text(processing == null ? title : "1 · " + title, 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            if (single >= 0 && single != i) continue;
            row(i, 29 + (single < 0 ? i * ROW_HEIGHT : 0), order.lanes[i], power.current(i));
        }
        text(I18n.format("gtie.power.check"), 8, 155 - offset, MUTED);
        text(I18n.format("gtie.power.hint"), 8, 169 - offset, TEXT);
    }

    private void receiving(BatchPower.Sample sample) {
        text(fit("2 · " + I18n.format("gtie.power.preview"), 180), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            int y = 29 + i * ROW_HEIGHT;
            drawRect(199, y, 101, 54, SURFACE);
            drawRect(8, y + 56, 292, 1, RULE);
            text(I18n.format(i == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 9, y + 3, TEXT);
            if (sample == null) {
                text(I18n.format("gtie.power.unknown"), 204, y + 22, MUTED);
                continue;
            }
            BatchPower.Charge charge = i == 0 ? sample.press : sample.mill;
            int cycles = i == 0 ? processing.bends : processing.draws;
            long cost = processing.perCycle(i);
            long required = charge.required(cycles, cost);
            long gap = Math.max(0, required - charge.stored);
            int funded = charge.fundedCycles(cycles, cost);
            int color = gap == 0 ? GOOD : WARN;
            alignRight(I18n.format("gtie.power.cycles") + "  " + funded + " / " + cycles, 191, y + 3, color);
            drawRect(9, y + 14, 182, 3, RULE);
            drawRect(9, y + 14, 182 * funded / cycles, 3, ACTION);
            metric("stored", charge.stored + " / " + charge.capacity + " EU", y + 20);
            metric("threshold", charge.threshold + " EU", y + 32);
            metric("required", required + " EU", y + 44);
            text(I18n.format("gtie.power.missing"), 204, y + 5, MUTED);
            alignRight(Long.toString(gap), 295, y + 20, color);
            drawRect(204, y + 34, 91, 1, RULE);
            String state = gap == 0 ? "enough" : required > charge.capacity ? "feed" : "recharge";
            alignRight(I18n.format("gtie.power." + state), 295, y + 41, color);
        }
        text(I18n.format("gtie.power.check"), 8, 155, MUTED);
        text(I18n.format(sample == null ? "gtie.power.reopen" : "gtie.power.hint"), 8, 169, TEXT);
    }

    private static void row(int index, int y, Lane lane, BatchPower.Charge charge) {
        drawRect(199, y, 101, 54, SURFACE);
        drawRect(8, y + 56, 292, 1, RULE);
        String machine = I18n.format(index == 0 ? "gtie.batch.press" : "gtie.batch.mill");
        if (lane.cycles == 0) {
            text(machine, 9, y + 3, MUTED);
            text(I18n.format("gtie.batch.idle"), 204, y + 5, MUTED);
            return;
        }
        text(fit(machine + " · " + BatchReview.name(lane.forecast), 182), 9, y + 3, TEXT);
        BatchReview.powerLine(charge, lane, 295, y + 41);
        if (charge == null) return;
        int cycles = charge.fundedCycles(lane);
        int color = cycles == lane.cycles ? GOOD : WARN;
        drawRect(9, y + 14, 182, 3, RULE);
        drawRect(9, y + 14, 182 * cycles / lane.cycles, 3, ACTION);
        metric("stored", charge.stored + " / " + charge.capacity + " EU", y + 20);
        metric("threshold", charge.threshold + " EU", y + 32);
        metric("required", charge.required(lane) + " EU", y + 44);
        text(I18n.format("gtie.power.cycles"), 204, y + 5, MUTED);
        alignRight(cycles + " / " + lane.cycles, 295, y + 5, color);
        text(I18n.format("gtie.power.items"), 204, y + 20, MUTED);
        alignRight(charge.fundedItems(lane) + " / " + lane.forecast.stackSize, 295, y + 20, color);
        drawRect(204, y + 34, 91, 1, RULE);
    }

    private static void metric(String key, String value, int y) {
        text(I18n.format("gtie.power." + key), 9, y, MUTED);
        alignRight(value, 191, y, TEXT);
    }
}
