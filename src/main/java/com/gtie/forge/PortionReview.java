package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The two machines at each stage have independent charge. Freeze all four counts before approval. */
@SideOnly(Side.CLIENT)
final class PortionReview extends ParentWidget<PortionReview> {

    private final FabricationPlan route;
    private final BatchPower power;
    private FabricationPlan load;
    boolean open;

    PortionReview(FabricationPlan route, FabricationUI.Sync sync) {
        this.route = route;
        power = sync.power;
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        child(button(() -> tr("power.back"), () -> open, () -> !ready(), () -> {
            open = false;
            load = null;
            return true;
        }).pos(232, 184)
            .size(68, 21));
        child(
            button(
                () -> tr("batch.approveTotals", load == null ? 0 : load.inputs()),
                this::ready,
                () -> true,
                () -> sync.submit(false, load, false, true)).pos(8, 184)
                    .size(218, 21)
                    .setEnabledIf(w -> load != null));
        for (int i = 0; i < 2; i++) {
            int index = i;
            child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .setEnabledIf(w -> load != null)
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(BatchReview.name(route.lanes[index].forecast)));
                        t.addLine(IKey.str(BatchReview.name(route.lanes[index].feed)));
                    }));
        }
    }

    boolean preview() {
        if (open) return false;
        load = route.supply.fit(route, power.current(), power.receiver());
        open = true;
        return true;
    }

    private boolean ready() {
        BatchPower.Sample first = power.current(), second = power.receiver();
        return open && load != null
            && first != null
            && second != null
            && first.covers(load)
            && load.supply.processing.coveredBy(second);
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie." + key, args);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!open) return;
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        text(tr("charge.title"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        StageWork job = route.supply.processing;
        BatchPower.Sample first = power.current(), second = power.receiver();
        boolean unknown = first == null || second == null;
        if (load == null) {
            FabricationPlan full = route.supply.order(route);
            boolean enough = full != null && !unknown && first.covers(full) && job.coveredBy(second);
            text(
                tr(unknown ? "charge.offline" : enough ? "charge.all" : "portion.blocked"),
                8,
                45,
                unknown || !enough ? WARN : GOOD);
            text(tr(enough ? "portion.full" : "portion.retry"), 8, 65, MUTED);
            return;
        }
        StageWork part = load.supply.processing;
        alignRight(tr("portion.run", part.bends, part.draws), 280, 9, INCOMING);
        for (int i = 0; i < 2; i++)
            BatchReview.supplyLine(route, i, 29 + i * FabricationUI.ROW_HEIGHT, load.lanes[i], load.supply, power);
        text(tr("portion.left", job.bends - part.bends, job.draws - part.draws), 8, 155, MUTED);
        boolean funded = ready();
        text(tr(unknown ? "charge.offline" : funded ? "portion.next" : "charge.dropped"), 8, 169, funded ? GOOD : WARN);
    }
}
