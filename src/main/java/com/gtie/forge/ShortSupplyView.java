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

/** Deposit only the raw deficit, or review a smaller load. Neither route starts a machine on opening. */
@SideOnly(Side.CLIENT)
final class ShortSupplyView extends ParentWidget<ShortSupplyView> {

    private final FabricationPlan route;
    private final BatchPower power;
    private final MaterialList refill;
    private final PortionReview review;
    private final RefillPowerView forecast;
    private final int[] available = new int[2], needed = new int[2];
    private BatchPower.Sample producer, receiver;
    private StageWork possible;
    boolean open = true;

    ShortSupplyView(FabricationPlan route, FabricationUI.Sync sync, MaterialList refill,
        FabricationUI.InventoryTransfer transfer) {
        this.refill = refill;
        this.route = route;
        power = sync.power;
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        review = new PortionReview(route, sync);
        child(review.pos(0, 0));
        forecast = refill == null ? null : new RefillPowerView(refill, power);
        if (forecast != null) {
            child(forecast.pos(0, 0));
            child(button(() -> "EU", this::overview, () -> false, () -> {
                forecast.open = true;
                return true;
            }).pos(127, 4)
                .size(41, 18)
                .setEnabledIf(w -> overview()));
        }
        for (int i = 0; i < 2; i++) {
            int index = i;
            available[i] = route.remaining(i, false).stackSize;
            needed[i] = route.supply.requiredFeed(route, i);
            child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .setEnabledIf(w -> overview())
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(BatchReview.name(route.lanes[index].feed)));
                        t.addLine(IKey.str(BatchReview.name(route.lanes[index].forecast)));
                    }));
        }
        // Keep the entry point away from the approval hitbox, including double clicks.
        child(
            button(() -> tr("short.review"), this::canReview, () -> transfer == null, review::preview).pos(174, 4)
                .size(106, 18)
                .setEnabledIf(w -> overview()));
        if (refill != null) child(
            button(
                () -> tr("batch.deposit", refill.transferCount()),
                () -> overview() && transfer != null,
                () -> true,
                () -> transfer.confirm(false, false)).pos(8, 184)
                    .size(218, 21)
                    .setEnabledIf(w -> overview()));
        child(button(() -> tr("batch.edit"), this::overview, () -> false, () -> {
            open = false;
            return true;
        }).pos(232, 184)
            .size(68, 21)
            .setEnabledIf(w -> overview()));
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie." + key, args);
    }

    private boolean overview() {
        return open && !review.open && (forecast == null || !forecast.open);
    }

    private boolean canReview() {
        if (!overview()) return false;
        BatchPower.Sample first = power.current(), second = power.receiver();
        if (producer != first || receiver != second) {
            producer = first;
            receiver = second;
            FabricationPlan load = route.supply.fit(route, first, second);
            possible = load == null ? null : load.supply.processing;
        }
        return possible != null;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!overview()) return;
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        StageWork job = route.supply.processing;
        text(tr("short.full", job.bends, job.draws), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            int y = 29 + i * FabricationUI.ROW_HEIGHT;
            String ratio = available[i] + " / " + needed[i];
            int gap = Math.max(0, needed[i] - available[i]);
            text(fit(BatchReview.name(route.lanes[i].feed), 177 - Scada.width(ratio)), 9, y + 3, TEXT);
            alignRight(ratio, 191, y + 3, TEXT);
            drawRect(9, y + 15, 182, 3, RULE);
            int fill = gap == 0 ? 182 : 182 * available[i] / needed[i];
            drawRect(9, y + 15, fill, 3, ACTION);
            text(gap == 0 ? tr("batch.enough") : tr("batch.short", gap), 9, y + 25, gap == 0 ? GOOD : WARN);
            if (refill != null)
                alignRight(tr("batch.pocket", refill.pocket[i]), 191, y + 25, refill.bring(i) > 0 ? WARN : INCOMING);
            text(tr("batch.stock", route.supply.buffered[i], route.supply.held[i]), 9, y + 41, MUTED);
            drawRect(199, y, 101, 54, SURFACE);
            text(fit(BatchReview.name(route.lanes[i].forecast), 91), 204, y + 5, TEXT);
            text(tr("short.target"), 204, y + 21, MUTED);
            alignRight(Integer.toString(route.supply.required[i]), 295, y + 21, TEXT);
            text(tr("short.need"), 204, y + 39, MUTED);
            alignRight(Integer.toString(route.supply.missing(i)), 295, y + 39, INCOMING);
            drawRect(8, y + 56, 292, 1, RULE);
        }
        if (canReview()) text(tr("short.funded", possible.bends, possible.draws), 8, 155, GOOD);
        else text(
            tr(
                !route.supply.hasPair(route) ? "short.minimum"
                    : producer == null || receiver == null ? "charge.offline" : "short.power"),
            8,
            155,
            WARN);
        if (refill == null) {
            text(tr("short.restore"), 8, 169, MUTED);
            return;
        }
        String hint = refill.deposit ? "batch.depositHint"
            : refill.exceedsStack() ? "batch.layoutLimit" : refill.complete() ? "batch.checkRoom" : "batch.restock";
        text(tr(hint), 8, 169, refill.deposit ? INCOMING : WARN);
    }
}
