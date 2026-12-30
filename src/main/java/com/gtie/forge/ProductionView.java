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

/** One upstream load for several separately approved downstream orders. */
@SideOnly(Side.CLIENT)
final class ProductionView extends ParentWidget<ProductionView> {

    private final FabricationPlan route;
    private final FabricationUI.Sync sync;
    private final MaterialList materials;
    private final FabricationUI.InventoryTransfer transfer;
    private final RefillPowerView forecast;
    private MaterialList refill;
    private final int first, limit;
    private FabricationPlan load;
    private int count;
    boolean open;

    ProductionView(FabricationPlan route, FabricationUI.Sync sync) {
        this(route, sync, null, null, sync.power);
    }

    ProductionView(MaterialList list, FabricationUI.InventoryTransfer transfer, BatchPower power) {
        this(null, null, list, transfer, power);
    }

    private ProductionView(FabricationPlan route, FabricationUI.Sync sync, MaterialList materials,
        FabricationUI.InventoryTransfer transfer, BatchPower power) {
        this.route = route;
        this.sync = sync;
        this.materials = materials;
        this.transfer = transfer;
        forecast = materials == null ? new RefillPowerView(route.lanes, route.supply.processing, power)
            : new RefillPowerView(materials.recipes, materials.stock.processing, power);
        if (materials == null) {
            int last = 2;
            while (last < 64 && route.supply.production(route, last + 1) != null) last++;
            limit = last;
        } else limit = materials.groupLimit(false);
        first = materials == null ? 2 : materials.firstGroup();
        choose(first);
        size(308, FabricationUI.PAIR_HEIGHT);
        setEnabledIf(w -> open);
        child(forecast.pos(0, 0));
        ParentWidget<?> controls = new ParentWidget<>().pos(0, 0)
            .size(308, FabricationUI.PAIR_HEIGHT)
            .setEnabledIf(w -> !forecast.open);
        child(controls);
        controls.child(button(() -> "EU", () -> open, () -> false, () -> {
            forecast.project(
                materials == null ? load.lanes[0].cycles : refill.cycles(0),
                materials == null ? load.lanes[1].cycles : refill.cycles(1),
                count);
            forecast.open = true;
            return true;
        }).pos(174, 4)
            .size(32, 18));
        if (materials != null && materials.transferCount() == 0) open = true;
        else controls.child(button(() -> I18n.format("gtie.power.back"), () -> open, () -> !allowed(), () -> {
            open = false;
            return true;
        }).pos(212, 4)
            .size(68, 18));
        if (limit > first) {
            controls.child(
                button(() -> "-", () -> open && count > first, () -> false, () -> choose(count - 1)).pos(8, 184)
                    .size(22, 21));
            controls.child(
                button(() -> "+", () -> open && count < limit, () -> false, () -> choose(count + 1)).pos(34, 184)
                    .size(22, 21));
            int max = materials == null ? limit : materials.batchLimit;
            if (max >= 2) controls.child(
                button(
                    () -> materials == null ? I18n.format("gtie.repeat.max") : I18n.format("gtie.series.max", max),
                    () -> open && count != max,
                    () -> false,
                    () -> choose(max)).pos(60, 184)
                        .size(44, 21));
        }
        controls.child(
            button(
                () -> materials == null ? I18n.format("gtie.batch.approveTotals", load.inputs())
                    : !allowed() ? I18n.format("gtie.series.blocked")
                        : I18n.format("gtie.repeat.move") + "   " + refill.transferCount(),
                () -> open && allowed(),
                () -> true,
                () -> materials == null ? sync.submit(false, load, false) : transfer.deposit(count, false))
                    .pos(110, 184)
                    .size(190, 21));
        for (int i = 0; i < 2; i++) {
            int lane = i;
            controls.child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .tooltipDynamic(t -> {
                        if (materials != null) {
                            t.addLine(IKey.str(BatchReview.name(materials.recipes[lane].forecast)));
                            t.addLine(IKey.str(BatchReview.name(materials.recipes[lane].feed)));
                            return;
                        }
                        t.addLine(IKey.str(BatchReview.name(route.lanes[lane].forecast)));
                        if (load.includes(lane)) t.addLine(IKey.str(BatchReview.name(load.lanes[lane].feed)));
                    }));
        }
    }

    boolean preview() {
        open = choose(first);
        return open;
    }

    private boolean allowed() {
        return materials == null || transfer != null && refill != null && refill.deposit;
    }

    private boolean choose(int next) {
        if (next < first || next > limit) return false;
        if (materials == null) load = route.supply.production(route, next);
        else {
            refill = materials.batches(next);
            if (refill == null) refill = materials.estimate(next);
        }
        count = next;
        return materials == null ? load != null : refill != null;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (forecast.open) return;
        drawRect(0, 0, 308, FabricationUI.PAIR_HEIGHT, CANVAS);
        text(I18n.format("gtie.series.load"), 8, 9, TEXT);
        alignRight(materials == null ? count + " / " + limit : "× " + count, 168, 9, ACTION);
        drawRect(8, 25, 292, 1, RULE);
        if (materials != null) {
            if (refill.shared()) BatchReview.commonMaterial(refill, 29);
            for (int i = 0; i < 2; i++) BatchReview.materialsLine(refill, i, 29 + i * FabricationUI.ROW_HEIGHT, null);
            String hint = allowed() ? materials.transferCount() == 0 ? "extend" : "depositHint"
                : refill.bring(0) + refill.bring(1) > 0 ? "restock" : "checkRoom";
            text(I18n.format("gtie.batch." + hint), 8, 155, allowed() ? INCOMING : WARN);
            text(I18n.format("gtie.batch.cycles", refill.cycles(0), refill.cycles(1)), 8, 169, TEXT);
            alignRight((refill.energy(0) + refill.energy(1)) + " EU", 298, 169, TEXT);
            return;
        }
        for (int i = 0; i < 2; i++) {
            BatchReview.supplyLine(route, i, 29 + i * FabricationUI.ROW_HEIGHT, load.lanes[i], load.supply, sync.power);
        }
        text(I18n.format("gtie.series.hint"), 8, 155, INCOMING);
        text(I18n.format("gtie.batch.cycles", load.lanes[0].cycles, load.lanes[1].cycles), 8, 169, TEXT);
        alignRight((BatchReview.energy(load.lanes[0]) + BatchReview.energy(load.lanes[1])) + " EU", 298, 169, TEXT);
    }
}
