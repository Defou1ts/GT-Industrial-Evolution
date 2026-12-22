package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Local comparison of the two actual loads, never an ETA or a reservation. */
@SideOnly(Side.CLIENT)
final class BatchTimeView extends ParentWidget<BatchTimeView> {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,12}");
    private final TextFieldWidget budget;
    private FabricationPlan order, candidate;
    private long limit = -1;

    BatchTimeView(ParentWidget<?> parent, Supplier<FabricationPlan> current) {
        this(parent, current, null);
    }

    BatchTimeView(ParentWidget<?> parent, Supplier<FabricationPlan> current, Consumer<FabricationPlan> apply) {
        budget = apply == null ? null
            : new TextFieldWidget().setMaxLength(13)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(""));
        parent.child(
            pos(0, 0).size(308, FabricationUI.PAIR_HEIGHT)
                .setEnabledIf(w -> open()));
        parent.child(
            button(
                () -> open() ? I18n.format("gtie.power.back") : label(current.get()),
                () -> open() || paired(current.get()),
                () -> open() && budget == null,
                () -> {
                    if (open()) closeView();
                    else {
                        FabricationPlan quote = current.get();
                        if (!paired(quote)) return false;
                        order = quote;
                        if (budget != null) {
                            budget.getStringValue()
                                .setStringValue("");
                            budget.setText("");
                        }
                    }
                    return true;
                }).pos(122, 4)
                    .size(66, 18)
                    .setEnabledIf(w -> open() || paired(current.get())));
        if (budget != null) {
            budget.setTextColor(TEXT);
            child(
                budget.pos(207, 154)
                    .size(87, 17));
            // Applying only edits cycle fields. Keep this away from loading, saving and the Back control.
            child(button(() -> tr("apply"), () -> open() && preview() != null, () -> true, () -> {
                FabricationPlan next = preview();
                if (next == null) return false;
                apply.accept(next);
                closeView();
                return true;
            }).pos(192, 4)
                .size(88, 18));
        }
        for (int i = 0; i < 2; i++) {
            int index = i;
            child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .tooltipDynamic(
                        t -> { if (open()) t.addLine(IKey.str(BatchReview.name(order.lanes[index].forecast))); }));
        }
    }

    private void closeView() {
        if (budget != null && budget.isFocused()) getContext().removeFocus();
        order = candidate = null;
        limit = -1;
    }

    private FabricationPlan preview() {
        if (budget == null || !open()) return null;
        String value = budget.getText();
        // Up to 64 cycles times a positive signed int. A thirteenth digit is never a valid limit.
        long ticks = DIGITS.matcher(value)
            .matches() ? Long.parseLong(value) : 0;
        if (ticks != limit) {
            limit = ticks;
            candidate = order.within(ticks);
        }
        return candidate;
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
        FabricationPlan proposal = preview();
        FabricationPlan shown = proposal == null ? order : proposal;
        for (int i = 0; i < 2; i++) row(shown, i);
        if (budget == null) {
            text(tr("work"), 8, 155, TEXT);
            alignRight(ticks(shown.parallelTicks()), 298, 155, ACTION);
            text(tr("start"), 8, 170, MUTED);
        } else {
            drawRect(206, 153, 89, 19, budget.isFocused() ? ACTION : MUTED);
            drawRect(207, 154, 87, 17, CANVAS);
            text(tr("budget"), 8, 158, TEXT);
            alignRight(ticks(shown.parallelTicks()), 191, 158, ACTION);
            if (proposal != null) text(tr("edit"), 8, 177, GOOD);
            else if (budget.getText()
                .isEmpty()) text(tr("enter"), 8, 177, MUTED);
            else if (budget.getText()
                .length() > 12) text(tr("digits"), 8, 177, WARN);
            else if (limit >= order.parallelTicks()) text(tr("covered"), 8, 177, MUTED);
            else text(tr("minimum") + " " + ticks(Math.max(order.lanes[0].ticks, order.lanes[1].ticks)), 8, 177, WARN);
        }
        text(tr("exclude"), 8, 193, MUTED);
    }

    private void row(FabricationPlan shown, int index) {
        int y = 29 + index * FabricationUI.ROW_HEIGHT;
        Lane lane = shown.lanes[index];
        long duration = shown.workTicks(index);
        long longest = shown.parallelTicks();
        int slow = shown.limitingLane();
        int color = index == slow ? WARN : slow < 0 ? GOOD : INCOMING;
        drawRect(199, y, 101, 54, SURFACE);
        text(I18n.format(index == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 9, y + 3, TEXT);
        alignRight(ticks(duration), 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        drawRect(9, y + 15, (int) Math.max(1, 182 * duration / longest), 4, color);
        text(lane.cycles + " × " + ticks(lane.ticks), 9, y + 25, MUTED);
        String count = "× " + lane.forecast.stackSize;
        text(fit(BatchReview.name(lane.forecast), 177 - Scada.width(count)), 9, y + 40, TEXT);
        alignRight(count, 191, y + 40, TEXT);
        text(tr(slow < 0 ? "tie" : index == slow ? "limit" : "slack"), 204, y + 7, color);
        alignRight(ticks(index == slow || slow < 0 ? duration : longest - duration), 295, y + 22, TEXT);
        String cost = Long.toString(BatchReview.energy(lane));
        alignRight(Scada.width(cost + " EU") <= 91 ? cost + " EU" : cost, 295, y + 38, MUTED);
        drawRect(8, y + 56, 292, 1, RULE);
    }
}
