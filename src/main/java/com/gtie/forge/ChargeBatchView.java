package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Freeze the proposed quantities on entry. A later update can block the load, never change it. */
@SideOnly(Side.CLIENT)
final class ChargeBatchView extends ParentWidget<ChargeBatchView> {

    private final FabricationUI.Sync sync;
    private final boolean compact;
    private final BatchTimeView time;
    private FabricationPlan requested, selected;
    private boolean alternate;
    private SupplyPlan stock;

    ChargeBatchView(FabricationUI.Sync sync, boolean compact) {
        this.sync = sync;
        this.compact = compact;
        int height = compact ? FabricationUI.SINGLE_HEIGHT : FabricationUI.PAIR_HEIGHT;
        size(308, height);
        setEnabledIf(w -> open());
        time = new BatchTimeView(this, () -> compact ? null : selected);
        child(button(() -> I18n.format("gtie.power.back"), () -> open() && !time.open(), () -> !ready(), () -> {
            requested = selected = null;
            stock = null;
            return true;
        }).pos(192, 4)
            .size(88, 18)
            .setEnabledIf(w -> !time.open()));
        child(
            button(
                () -> tr("load") + "  × " + (selected == null ? 0 : selected.inputs()),
                () -> !time.open() && ready(),
                () -> true,
                () -> sync.submit(alternate, selected, false, true)).pos(8, height - 29)
                    .size(292, 21)
                    .setEnabledIf(w -> selected != null && !time.open()));
        for (int i = 0; i < (compact ? 1 : 2); i++) {
            int row = i;
            child(
                new Widget<>().pos(8, rowY(i))
                    .size(292, 54)
                    .setEnabledIf(w -> !time.open())
                    .tooltipDynamic(t -> {
                        if (!open()) return;
                        Lane lane = requested.lanes[compact ? requested.single : row];
                        if (lane.cycles == 0) {
                            if (stock != null && stock.covered != null)
                                t.addLine(IKey.str(BatchReview.name(stock.covered)));
                            return;
                        }
                        t.addLine(IKey.str(BatchReview.name(lane.feed)));
                        t.addLine(IKey.str(BatchReview.name(lane.forecast)));
                        t.addLine(IKey.lang("gtie.pair.cost", lane.rate, lane.ticks));
                    }));
        }
    }

    private static String tr(String key) {
        return I18n.format("gtie.charge." + key);
    }

    boolean open() {
        return requested != null;
    }

    boolean preview(FabricationPlan order, boolean alternate) {
        return preview(order, alternate, order == null ? null : order.stock);
    }

    boolean preview(FabricationPlan order, boolean alternate, SupplyPlan stock) {
        if (open() || order == null) return false;
        this.stock = stock;
        BatchPower.Sample sample = sync.power.current();
        this.alternate = alternate;
        requested = order;
        selected = sample == null ? null : sample.fit(order);
        return true;
    }

    private boolean ready() {
        BatchPower.Sample sample = sync.power.current();
        return selected != null && sample != null && sample.covers(selected);
    }

    private int rowY(int row) {
        return compact ? 25 : 29 + row * FabricationUI.ROW_HEIGHT;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        // ModularUI may draw once after Back, before it refreshes the enabled state.
        if (!open() || time.open()) return;
        drawRect(0, 0, 308, compact ? FabricationUI.SINGLE_HEIGHT : FabricationUI.PAIR_HEIGHT, CANVAS);
        text(tr("title"), 8, 9, TEXT);
        drawRect(8, 23, 292, 1, RULE);
        for (int i = 0; i < 2; i++) {
            if (requested.includes(i)) row(i);
            else if (stock != null && stock.covered != null) {
                BatchReview.supplyLine(requested, i, rowY(i), requested.lanes[i], stock, sync.power);
            } else if (!compact) {
                text(I18n.format(i == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 9, rowY(i) + 3, MUTED);
                text(I18n.format("gtie.batch.enough"), 9, rowY(i) + 24, GOOD);
            }
        }
        String state = sync.power.current() == null ? "offline"
            : selected == null ? "none"
                : !ready() ? "dropped" : selected.inputs() < requested.inputs() ? "partial" : "all";
        text(tr(state), 8, compact ? 84 : 169, ready() ? TEXT : WARN);
        if (!compact && selected != null) {
            text(I18n.format("gtie.batch.cycles", selected.lanes[0].cycles, selected.lanes[1].cycles), 8, 155, MUTED);
            alignRight(
                (BatchReview.energy(selected.lanes[0]) + BatchReview.energy(selected.lanes[1])) + " EU",
                298,
                155,
                TEXT);
        }
    }

    private void row(int index) {
        Lane want = requested.lanes[index];
        int y = rowY(index);
        BatchPower.Charge charge = sync.power.current(index);
        Lane load = selected == null ? null : selected.lanes[index];
        String machine = I18n.format(index == 0 ? "gtie.batch.press" : "gtie.batch.mill");
        drawRect(199, y, 101, 54, SURFACE);
        drawRect(8, y + 56, 292, 1, RULE);
        int made = load == null ? 0 : load.forecast.stackSize;
        String items = (load == null && charge == null ? "–" : Integer.toString(made)) + " / "
            + want.forecast.stackSize;
        text(fit(BatchReview.name(want.forecast), 177 - Scada.width(items)), 9, y + 3, TEXT);
        alignRight(items, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        if (made > 0) drawRect(9, y + 15, 182 * made / want.forecast.stackSize, 4, ACTION);
        text(machine, 204, y + 5, TEXT);
        if (load == null) {
            text(I18n.format("gtie.batch.idle"), 9, y + 25, MUTED);
            BatchReview.powerLine(charge, want.withCycles(1), 295, y + 35);
            return;
        }
        String feed = "× " + load.feed.stackSize;
        text(fit(BatchReview.name(load.feed), 177 - Scada.width(feed)), 9, y + 24, MUTED);
        alignRight(feed, 191, y + 24, TEXT);
        int deferred = want.forecast.stackSize - made;
        if (stock == null) text(tr("later") + "  " + deferred, 9, y + 40, deferred == 0 ? GOOD : WARN);
        else {
            int after = stock.held[index] + stock.buffered[index] + made;
            int missing = Math.max(0, stock.required[index] - after);
            text(tr("after") + "  " + after + " / " + stock.required[index], 9, y + 40, INCOMING);
            alignRight(I18n.format("gtie.batch.short", missing), 191, y + 40, missing == 0 ? GOOD : WARN);
        }
        alignRight("× " + load.cycles, 295, y + 5, MUTED);
        alignRight(BatchReview.energy(load) + " EU", 295, y + 20, TEXT);
        BatchReview.powerLine(charge, load, 295, y + 38);
    }
}
