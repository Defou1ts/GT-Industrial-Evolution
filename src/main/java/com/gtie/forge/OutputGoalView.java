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
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Both targets describe new products. Only a whole, feasible selection can go back to the deposit review. */
@SideOnly(Side.CLIENT)
final class OutputGoalView extends ParentWidget<OutputGoalView> {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{0,4}");
    private final TextFieldWidget[] fields = new TextFieldWidget[2];
    private final MaterialList list;
    boolean open;

    OutputGoalView(MaterialList list, RepeatView review) {
        this.list = list;
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        for (int i = 0; i < fields.length; i++) {
            int lane = i;
            fields[i] = new TextFieldWidget().setMaxLength(4)
                .setPattern(DIGITS)
                .value(new StringValue(""));
            child(
                fields[i].pos(248, row(i) + 17)
                    .size(47, 17)
                    .tooltipDynamic(t -> t.addLine(IKey.str(BatchReview.name(list.recipes[lane].forecast)))));
        }
        child(button(() -> tr("repeat.review"), this::fits, () -> true, () -> {
            if (!fits()) return false;
            int amount = batches();
            open = review.open = false;
            return amount == review.count || review.choose(amount);
        }).pos(8, 184)
            .size(96, 21));
    }

    private static int row(int i) {
        return 29 + i * FabricationUI.ROW_HEIGHT;
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie." + key, args);
    }

    private int target(int i) {
        String value = fields[i].getText();
        if (value.isEmpty()) return 0;
        return DIGITS.matcher(value)
            .matches() ? Integer.parseInt(value) : -1;
    }

    int batches() {
        int a = target(0), b = target(1);
        if (a < 0 || b < 0) return 0;
        return Math.max(MaterialList.runs(a, list.stock.required[0]), MaterialList.runs(b, list.stock.required[1]));
    }

    private boolean fits() {
        int count = batches();
        return open && list.deposit && count >= list.firstDeposit() && count <= list.batchLimit;
    }

    int shortage(int i, int count) {
        return list.shortage(i, count);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        int count = batches();
        text(tr("repeat.goal"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            int y = row(i);
            int made = count * list.stock.required[i];
            if (i == 1 && list.shared()) {
                text(tr("batch.surplus"), 9, y + 3, TEXT);
                for (int lane = 0; lane < 2; lane++) {
                    int extra = count * list.stock.required[lane] - target(lane);
                    int line = y + 22 + 17 * lane;
                    text(tr(lane == 0 ? "batch.press" : "batch.mill"), 9, line, MUTED);
                    alignRight(count == 0 ? "–" : "+" + extra, 191, line, INCOMING);
                }
            } else stock(i, y, count);
            drawRect(199, y, 101, 54, SURFACE);
            text(fit(BatchReview.name(list.recipes[i].forecast), 91), 204, y + 4, TEXT);
            text(tr("repeat.want"), 204, y + 21, TEXT);
            text(tr("batch.make", made), 204, y + 39, INCOMING);
            drawRect(8, y + 56, 292, 1, RULE);
        }
        text(tr("repeat.lots") + "   " + count, 8, 153, TEXT);
        alignRight(count * (list.energy(0) + list.energy(1)) + " EU", 299, 153, TEXT);
        String hint = count == 0 ? "repeat.enter"
            : count < list.firstDeposit() ? "repeat.staged"
                : shortage(0, count) + shortage(1, count) > 0 ? "batch.restock"
                    : !list.deposit ? "batch.checkRoom" : count > list.batchLimit ? "repeat.reduce" : "repeat.preview";
        text(tr(hint), 8, 169, fits() ? INCOMING : WARN);
        alignRight(tr("repeat.limit") + "   " + (list.deposit ? list.batchLimit : 0), 299, 190, MUTED);
    }

    private void stock(int i, int y, int count) {
        int need = count * list.inletAmount(i), held = list.available(i);
        int made = count * list.stock.required[i], extra = made - target(i);
        String balance = held + " / " + need;
        text(fit(BatchReview.name(list.recipes[i].feed), 177 - Scada.width(balance)), 9, y + 3, TEXT);
        alignRight(balance, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        if (need > 0) {
            drawRect(9, y + 15, 182 * Math.min(held, need) / need, 4, ACTION);
            int gap = shortage(i, count);
            text(gap == 0 ? tr("batch.enough") : tr("batch.bring", gap), 9, y + 25, gap == 0 ? GOOD : WARN);
            if (!list.shared()) text(tr("batch.excess", extra), 9, y + 41, extra == 0 ? MUTED : INCOMING);
        }
    }
}
