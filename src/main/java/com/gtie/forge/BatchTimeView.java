package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Local comparison of the two actual loads, never an ETA or a reservation. */
@SideOnly(Side.CLIENT)
final class BatchTimeView extends ParentWidget<BatchTimeView> {

    private FabricationPlan order;

    BatchTimeView(ParentWidget<?> parent, Supplier<FabricationPlan> current) {
        parent.child(
            pos(0, 0).size(308, FabricationUI.PAIR_HEIGHT)
                .setEnabledIf(w -> open()));
        parent.child(
            button(
                () -> open() ? I18n.format("gtie.power.back") : label(current.get()),
                () -> open() || paired(current.get()),
                this::open,
                () -> {
                    if (open()) order = null;
                    else {
                        FabricationPlan quote = current.get();
                        if (!paired(quote)) return false;
                        order = quote;
                    }
                    return true;
                }).pos(122, 4)
                    .size(66, 18)
                    .setEnabledIf(w -> open() || paired(current.get())));
        for (int i = 0; i < 2; i++) {
            int index = i;
            child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .tooltipDynamic(
                        t -> { if (open()) t.addLine(IKey.str(BatchReview.name(order.lanes[index].forecast))); }));
        }
    }

    private static boolean paired(FabricationPlan plan) {
        return plan != null && plan.single < 0;
    }

    boolean open() {
        return order != null;
    }

    private static String tr(String key) {
        return I18n.format("gtie.timing." + key);
    }

    private static String label(FabricationPlan plan) {
        String shortLabel = tr("button");
        if (!paired(plan)) return shortLabel;
        String value = shortLabel + "  " + ticks(plan.parallelTicks());
        return Scada.width(value) <= 60 ? value : shortLabel;
    }

    private static String ticks(long count) {
        return count + " " + tr("unit");
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!open()) return;
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        text(tr("title"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) row(i);
        text(tr("work"), 8, 155, TEXT);
        alignRight(ticks(order.parallelTicks()), 298, 155, ACTION);
        text(tr("start"), 8, 170, MUTED);
        text(tr("exclude"), 8, 186, MUTED);
    }

    private void row(int index) {
        int y = 29 + index * FabricationUI.ROW_HEIGHT;
        Lane lane = order.lanes[index];
        long duration = order.workTicks(index);
        long longest = order.parallelTicks();
        int limit = order.limitingLane();
        int color = index == limit ? WARN : limit < 0 ? GOOD : INCOMING;
        drawRect(199, y, 101, 54, SURFACE);
        text(I18n.format(index == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 9, y + 3, TEXT);
        alignRight(ticks(duration), 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        drawRect(9, y + 15, (int) Math.max(1, 182 * duration / longest), 4, color);
        text(lane.cycles + " × " + ticks(lane.ticks), 9, y + 25, MUTED);
        String count = "× " + lane.forecast.stackSize;
        text(fit(BatchReview.name(lane.forecast), 177 - Scada.width(count)), 9, y + 40, TEXT);
        alignRight(count, 191, y + 40, TEXT);
        text(tr(limit < 0 ? "tie" : index == limit ? "limit" : "slack"), 204, y + 7, color);
        alignRight(ticks(index == limit || limit < 0 ? duration : longest - duration), 295, y + 22, TEXT);
        alignRight(BatchReview.energy(lane) + " EU", 295, y + 38, MUTED);
        drawRect(8, y + 56, 292, 1, RULE);
    }
}
