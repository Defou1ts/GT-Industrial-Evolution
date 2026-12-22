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

/** Local inspection of a frozen quote. The only action on this page is return. */
@SideOnly(Side.CLIENT)
final class BatchPowerView {

    private final int single;
    private boolean open;

    BatchPowerView(ParentWidget<?> review, int single, int x, BooleanSupplier available) {
        this(review, single, x, available, null);
    }

    BatchPowerView(ParentWidget<?> review, int single, int x, BooleanSupplier available, BooleanSupplier fit) {
        this.single = single;
        if (fit != null) review.child(
            button(() -> I18n.format("gtie.charge.plan"), () -> open && available.getAsBoolean(), () -> true, fit)
                .pos(192, 4)
                .size(88, 18)
                .setEnabledIf(w -> open && available.getAsBoolean()));
        // Return at the same position. A double click can never approve the order.
        review.child(
            button(
                () -> I18n.format(open ? "gtie.power.back" : "gtie.line.reserve"),
                available,
                () -> open && fit == null,
                () -> {
                    open = !open;
                    return true;
                }).pos(x, PAIR_HEIGHT - (single < 0 ? 0 : ROW_HEIGHT) - 29)
                    .size(68, 21)
                    .setEnabledIf(w -> available.getAsBoolean()));
    }

    boolean open() {
        return open;
    }

    void draw(FabricationPlan order, BatchPower power) {
        int offset = single < 0 ? 0 : ROW_HEIGHT;
        drawRect(0, 0, 308, PAIR_HEIGHT - offset, CANVAS);
        text(I18n.format("gtie.power.preview"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            if (single >= 0 && single != i) continue;
            row(i, 29 + (single < 0 ? i * ROW_HEIGHT : 0), order.lanes[i], power.current(i));
        }
        text(I18n.format("gtie.power.check"), 8, 155 - offset, MUTED);
        text(I18n.format("gtie.power.hint"), 8, 169 - offset, TEXT);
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
