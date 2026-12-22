package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two local stock totals. Freeze the reviewed quantities until the player explicitly returns to editing. */
@SideOnly(Side.CLIENT)
final class SupplyTargetsView extends ParentWidget<SupplyTargetsView> {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,2}");
    private final FabricationPlan page;
    private final BatchPower power;
    private final BatchPowerView details;
    private final BatchTimeView time;
    private final ChargeBatchView charge;
    private final TextFieldWidget[] fields = new TextFieldWidget[2];
    private FabricationPlan draft, review;
    private int bend = -1, wire = -1;
    boolean manual;

    SupplyTargetsView(FabricationPlan page, FabricationUI.Sync sync) {
        this.page = page;
        power = sync.power;
        int[] previous = page.previousTotals;
        if (previous != null) review = page.stock.topUp(page, previous[0], previous[1]);
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> !manual);
        charge = new ChargeBatchView(sync, false);
        child(charge.pos(0, 0));
        details = new BatchPowerView(this, -1, 157, this::mainReview, () -> charge.preview(review, false));
        time = new BatchTimeView(this, () -> details.open() || charge.open() ? null : review);
        for (int i = 0; i < 2; i++) {
            int index = i;
            int y = 29 + i * FabricationUI.ROW_HEIGHT;
            fields[i] = new TextFieldWidget().setMaxLength(6)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(previous == null ? "" : Integer.toString(previous[i])));
            fields[i].setTextColor(TEXT);
            child(
                fields[i].pos(249, y + 17)
                    .size(42, 19)
                    .setEnabledIf(w -> review == null));
            child(
                new Widget<>().pos(8, y)
                    .size(184, 54)
                    .setEnabledIf(w -> !details.open() && !time.open())
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(BatchReview.name(page.lanes[index].forecast)));
                        t.addLine(IKey.str(BatchReview.name(page.lanes[index].feed)));
                        t.addLine(IKey.lang("gtie.pair.cost", page.lanes[index].rate, page.lanes[index].ticks));
                    }));
        }
        if (!page.oneAtATime()) child(button(() -> tr("cyclesMode"), () -> review == null, () -> false, () -> {
            manual = true;
            return true;
        }).pos(8, 184)
            .size(143, 21)
            .setEnabledIf(w -> review == null));
        child(button(() -> tr("reviewTotals"), () -> review == null && calculate() != null, () -> true, () -> {
            review = calculate();
            return review != null;
        }).pos(157, 184)
            .size(143, 21)
            .setEnabledIf(w -> review == null));
        child(
            button(
                () -> tr("approveTotals", review == null ? 0 : review.inputs()),
                () -> mainReview() && !details.open(),
                () -> true,
                () -> sync.submit(false, review, false)).pos(8, 184)
                    .size(143, 21)
                    .setEnabledIf(w -> mainReview() && !details.open()));
        child(button(() -> tr("edit"), () -> mainReview() && !details.open(), () -> false, () -> {
            review = null;
            return true;
        }).pos(230, 184)
            .size(70, 21)
            .setEnabledIf(w -> mainReview() && !details.open()));
    }

    private boolean mainReview() {
        return review != null && !charge.open() && !time.open();
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie.batch." + key, args);
    }

    private int number(int i) {
        String value = fields[i].getText();
        if (!DIGITS.matcher(value)
            .matches()) return 0;
        int n = Integer.parseInt(value);
        return n > 64 ? 0 : n;
    }

    private FabricationPlan calculate() {
        int a = number(0), b = number(1);
        if (a != bend || b != wire) {
            bend = a;
            wire = b;
            draft = page.stock.topUp(page, a, b);
        }
        return draft;
    }

    private int held(int i) {
        return page.stock.buffered[i] + page.stock.held[i];
    }

    private void showPrevious(int first, int second) {
        int[] previous = page.previousTotals;
        if (previous != null && first == previous[0] && second == previous[1])
            alignRight(tr("previousTotals"), 274, 9, INCOMING);
    }

    private void editRow(int i, int y, int goal) {
        int stock = held(i);
        String count = Integer.toString(stock);
        text(fit(BatchReview.name(page.lanes[i].forecast), 177 - Scada.width(count)), 9, y + 3, TEXT);
        alignRight(count, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        if (goal > 0) drawRect(9, y + 15, 182 * Math.min(goal, stock) / goal, 4, ACTION);
        text(tr("stock", page.stock.buffered[i], page.stock.held[i]), 9, y + 24, MUTED);
        if (goal > 0)
            text(stock >= goal ? tr("enough") : tr("short", goal - stock), 9, y + 40, stock >= goal ? GOOD : WARN);
        drawRect(199, y, 101, 54, SURFACE);
        drawRect(249, y + 17, 42, 19, fields[i].isFocused() ? ACTION : MUTED);
        drawRect(250, y + 18, 40, 17, CANVAS);
        text(tr("totalTarget"), 204, y + 4, TEXT);
        text("1–64", 204, y + 22, MUTED);
        if (draft != null)
            text(draft.includes(i) ? tr("make", draft.lanes[i].forecast.stackSize) : tr("idle"), 204, y + 41, INCOMING);
        drawRect(8, y + 56, 292, 1, RULE);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (charge.open() || time.open()) return;
        if (details.open()) {
            details.draw(review, power);
            return;
        }
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        drawRect(8, 25, 292, 1, RULE);
        SupplyPlan stock = page.stock;
        text(tr("destination", stock.destination.x, stock.destination.y, stock.destination.z), 8, 155, MUTED);
        if (review == null) {
            calculate();
            text(tr("totals"), 8, 9, TEXT);
            showPrevious(bend, wire);
            editRow(0, 29, bend);
            editRow(1, 29 + FabricationUI.ROW_HEIGHT, wire);
            String hint = bend == 0 || wire == 0 ? "enterTotals"
                : draft != null ? "checkTotals" : bend <= held(0) && wire <= held(1) ? "fullTotals" : "reduceTotals";
            if (page.oneAtATime() && bend > held(0) && wire > held(1)) hint = "needBoth";
            text(tr(hint), 8, 169, draft != null ? GOOD : WARN);
            return;
        }
        String header = page.shared()
            ? tr(
                "split",
                review.lanes[0].feed == null ? 0 : review.lanes[0].feed.stackSize,
                review.lanes[1].feed == null ? 0 : review.lanes[1].feed.stackSize,
                page.remaining(0, false).stackSize)
            : tr("reviewTotals");
        text(header, 8, 9, TEXT);
        showPrevious(review.stock.required[0], review.stock.required[1]);
        for (int i = 0; i < 2; i++)
            BatchReview.supplyLine(page, i, 29 + i * FabricationUI.ROW_HEIGHT, review.lanes[i], review.stock, power);
        if (page.shared()) text(tr("remaining", page.remaining(0, false).stackSize - review.inputs()), 8, 169, GOOD);
        else text(tr("cycles", review.lanes[0].cycles, review.lanes[1].cycles), 8, 169, TEXT);
        alignRight((BatchReview.energy(review.lanes[0]) + BatchReview.energy(review.lanes[1])) + " EU", 298, 169, TEXT);
    }
}
