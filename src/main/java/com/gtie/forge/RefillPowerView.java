package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Cost of the full request after refill. This projection never creates a load or reserves charge. */
@SideOnly(Side.CLIENT)
final class RefillPowerView extends ParentWidget<RefillPowerView> {

    private final BatchPower power;
    private final int[] cycles;
    private final long[] perCycle;
    boolean open;

    RefillPowerView(MaterialList list, BatchPower power) {
        this.power = power;
        StageWork job = list.stock.processing;
        cycles = new int[] { list.cycles(0), list.cycles(1), job.bends, job.draws };
        perCycle = new long[] { (long) list.recipes[0].rate * list.recipes[0].ticks,
            (long) list.recipes[1].rate * list.recipes[1].ticks, job.perCycle(0), job.perCycle(1) };
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        child(button(() -> tr("power.back"), () -> open, () -> true, () -> {
            open = false;
            return true;
        }).pos(212, 4)
            .size(68, 18));
    }

    private static String tr(String key) {
        return I18n.format("gtie." + key);
    }

    long consumption() {
        long total = 0;
        for (int i = 0; i < cycles.length; i++) total += cycles[i] * perCycle[i];
        return total;
    }

    long gap(int i, BatchPower.Charge charge) {
        return Math.max(0, charge.required(cycles[i], perCycle[i]) - charge.stored);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!open) return;
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        text(tr("short.reserve"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        boolean unknown = false, shortfall = false;
        BatchPower.Sample first = power.current(), second = power.receiver();
        for (int i = 0; i < cycles.length; i++) {
            int y = 29 + i * 35;
            boolean press = i % 2 == 0;
            BatchPower.Sample sample = i < 2 ? first : second;
            drawRect(199, y, 101, 31, SURFACE);
            drawRect(8, y + 32, 292, 1, RULE);
            text((i < 2 ? "1" : "2") + " · " + tr(press ? "batch.press" : "batch.mill"), 9, y + 2, TEXT);
            if (cycles[i] == 0 || sample == null) {
                unknown |= cycles[i] != 0;
                text(tr(cycles[i] == 0 ? "batch.idle" : "power.unknown"), 204, y + 11, MUTED);
                continue;
            }
            BatchPower.Charge charge = press ? sample.press : sample.mill;
            long missing = gap(i, charge);
            shortfall |= missing > 0;
            int funded = charge.fundedCycles(cycles[i], perCycle[i]);
            int color = missing == 0 ? GOOD : WARN;
            alignRight(tr("power.cycles") + "  " + funded + " / " + cycles[i], 191, y + 2, color);
            drawRect(9, y + 13, 182, 3, RULE);
            drawRect(9, y + 13, 182 * funded / cycles[i], 3, ACTION);
            text(charge.stored + " / " + charge.required(cycles[i], perCycle[i]) + " EU", 9, y + 20, MUTED);
            String state = missing == 0 ? "power.enough"
                : missing + charge.stored > charge.capacity ? "power.feed" : "power.recharge";
            text(tr(state), 204, y + (missing == 0 ? 11 : 4), color);
            if (missing > 0) {
                String amount = "+" + missing;
                alignRight(Scada.width(amount + " EU") <= 91 ? amount + " EU" : amount, 295, y + 18, color);
            }
        }
        text(tr("timing.cost"), 8, 174, MUTED);
        alignRight(Long.toString(consumption()), 295, 174, TEXT);
        text(
            tr(unknown ? "power.reopen" : shortfall ? "power.hint" : "charge.all"),
            8,
            194,
            unknown ? MUTED : shortfall ? WARN : GOOD);
    }
}
