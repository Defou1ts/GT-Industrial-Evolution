package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Material coverage of identical, separately confirmed orders. A preview cannot issue a transfer. */
@SideOnly(Side.CLIENT)
final class RepeatView extends Widget<RepeatView> {

    private final MaterialList list;
    final int batches;
    boolean open;
    final OutputGoalView goals;
    final InletPowerView charge;
    int count;
    MaterialList selected;

    boolean choose(int value) {
        MaterialList next = list.batches(value);
        if (open || next == null || count == value) return false;
        count = value;
        selected = next;
        return true;
    }

    RepeatView(MaterialList list, BatchPower power) {
        this.list = list;
        count = list.firstDeposit();
        selected = list.batches(count);
        goals = new OutputGoalView(list, this);
        charge = new InletPowerView(list, this, power);
        batches = list.coverage();
        size(308, 180);
        setEnabledIf(w -> open && !goals.open && !charge.open);
    }

    int remaining(int lane) {
        return list.available(lane) - batches * list.inletAmount(lane);
    }

    int missing(int lane) {
        return list.shortage(lane, batches + 1);
    }

    int output(int lane) {
        return batches * list.stock.required[lane];
    }

    long cost() {
        return batches * (list.energy(0) + list.energy(1));
    }

    private static String tr(String key, Object... values) {
        return I18n.format("gtie." + key, values);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        text(tr("repeat.covered") + "   " + batches, 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            int y = 29 + i * FabricationUI.ROW_HEIGHT;
            if (i == 1 && list.shared()) BatchReview.split(list, batches, y);
            else stock(i, y);
            drawRect(199, y, 101, 54, SURFACE);
            text(fit(BatchReview.name(list.recipes[i].forecast), 91), 204, y + 5, TEXT);
            text(tr("batch.make", output(i)), 204, y + 21, INCOMING);
            alignRight(list.stock.required[i] + " × " + batches, 295, y + 37, MUTED);
            drawRect(8, y + 56, 292, 1, RULE);
        }
        text(tr("timing.cost"), 8, 153, MUTED);
        alignRight(Long.toString(cost()), 299, 153, TEXT);
        text(tr("repeat.hint"), 8, 169, INCOMING);
    }

    private void stock(int i, int y) {
        int need = (batches + 1) * list.inletAmount(i);
        String balance = list.available(i) + " / " + need;
        text(fit(BatchReview.name(list.recipes[i].feed), 177 - Scada.width(balance)), 9, y + 3, TEXT);
        alignRight(balance, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        drawRect(9, y + 15, 182 * Math.min(list.available(i), need) / need, 4, ACTION);
        text(tr("repeat.next") + " " + (batches + 1), 9, y + 25, MUTED);
        int shortfall = missing(i);
        alignRight(
            shortfall == 0 ? tr("batch.enough") : tr("batch.bring", shortfall),
            191,
            y + 25,
            shortfall == 0 ? GOOD : WARN);
        text(tr("batch.remaining", remaining(i)), 9, y + 41, MUTED);
    }
}
