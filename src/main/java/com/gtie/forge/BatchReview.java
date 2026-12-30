package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.FabricationUI.PAIR_HEIGHT;
import static com.gtie.forge.FabricationUI.ROW_HEIGHT;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read-only loading review for transfers and upstream production. Editing and loading are separate actions. */
@SideOnly(Side.CLIENT)
final class BatchReview extends ParentWidget<BatchReview> {

    private final FabricationPlan route, order;
    private final BatchPower power;
    private final BatchPowerView details;
    private final StageWork processing;
    private final ChargeBatchView charge;
    private final PortionReview portion;
    private final ProductionView production;
    private final BatchTimeView time;
    boolean open = true;

    BatchReview(FabricationPlan route, FabricationPlan order, boolean alternate, FabricationUI.Sync sync) {
        this(route, order, alternate, sync, false);
    }

    BatchReview(FabricationPlan route, FabricationPlan order, boolean alternate, FabricationUI.Sync sync,
        boolean guarded) {
        this.route = route;
        this.order = order;
        this.power = sync.power;
        boolean single = route.single >= 0 && route.supply == null;
        boolean topUp = !single && order.single >= 0;
        int height = single ? PAIR_HEIGHT - ROW_HEIGHT : PAIR_HEIGHT;
        size(308, height);
        setEnabledIf(w -> open);
        charge = route.recalled ? new ChargeBatchView(sync, false) : null;
        if (charge != null) child(charge.pos(0, 0));
        processing = route.supply == null ? null : route.supply.processing;
        portion = processing != null && route.single < 0 && !route.shared() ? new PortionReview(route, sync) : null;
        if (portion != null) child(portion.pos(0, 0));
        production = processing != null && route.supply.production(route, 2) != null ? new ProductionView(route, sync)
            : null;
        if (production != null) child(production.pos(0, 0));
        details = new BatchPowerView(
            this,
            single ? route.single : -1,
            processing == null ? 232 : 158,
            this::mainReview,
            charge == null ? null : () -> charge.preview(order, false, route.supply),
            processing,
            portion == null ? null : portion::preview);
        time = new BatchTimeView(this, () -> details.open() || otherView() ? null : order, null, processing);
        if (production != null) child(
            button(
                () -> I18n.format("gtie.series.open"),
                () -> mainReview() && !details.open(),
                () -> false,
                production::preview).pos(8, 4)
                    .size(106, 18)
                    .setEnabledIf(w -> mainReview() && !details.open()));
        if (route.single < 0 || single || route.regular != null) child(
            button(
                () -> tr(route.recalled ? "newOrder" : topUp ? "manualPair" : "edit"),
                () -> mainReview() && !details.open(),
                () -> false,
                () -> {
                    open = false;
                    return true;
                }).pos(198, 4)
                    .size(82, 18)
                    .setEnabledIf(w -> mainReview() && !details.open()));
        child(
            button(
                () -> guarded ? chargeLabel()
                    : processing != null ? tr("approveTotals", order.inputs())
                        : topUp ? tr(order.single == 0 ? "onlyPress" : "onlyMill", order.inputs())
                            : single
                                ? EnumChatFormatting.getTextWithoutFormattingCodes(
                                    I18n.format("gtie.pair.feed", order.inputs()))
                                : tr("load", order.inputs()),
                () -> mainReview() && !details.open() && (!guarded || funded()),
                () -> true,
                () -> sync.submit(alternate, order, false, guarded)).pos(8, height - 29)
                    .size(processing == null ? 218 : 144, 21)
                    .setEnabledIf(w -> mainReview() && !details.open()));
        for (int i = 0; i < 2; i++) {
            if (!route.includes(i) && route.supply == null) continue;
            int index = i;
            boolean idle = !order.includes(i);
            Lane lane = idle ? route.lanes[i] : order.lanes[i];
            child(
                new Widget<>().pos(8, rowY(i))
                    .size(292, 58)
                    .setEnabledIf(w -> mainReview() && !details.open())
                    .tooltipDynamic(t -> {
                        if (idle) {
                            t.addLine(IKey.str(name(route.supply.product(route, index))));
                            t.addLine(IKey.str(tr("idle")));
                            return;
                        }
                        t.addLine(IKey.str(name(lane.feed)));
                        t.addLine(IKey.str(name(lane.forecast)));
                        t.addLine(IKey.lang("gtie.pair.cost", lane.rate, lane.ticks));
                    }));
        }
    }

    private boolean funded() {
        BatchPower.Sample sample = power.current();
        return sample != null && sample.covers(order);
    }

    private String chargeLabel() {
        if (power.current() == null) return I18n.format("gtie.power.unknown");
        if (!funded()) return I18n.format("gtie.inlet.eu.wait");
        return I18n.format("gtie.charge.load") + "  × " + order.inputs();
    }

    private boolean mainReview() {
        return open && !otherView() && !time.open();
    }

    private boolean otherView() {
        return charge != null && charge.open() || portion != null && portion.open
            || production != null && production.open;
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie.batch." + key, args);
    }

    static String name(ItemStack item) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    static long energy(Lane lane) {
        return (long) lane.cycles * lane.rate * lane.ticks;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!mainReview()) return;
        int lane = route.supply == null ? route.single : -1;
        int offset = lane < 0 ? 0 : ROW_HEIGHT;
        if (details.open()) {
            details.draw(order, power);
            return;
        }
        drawRect(0, 0, 308, PAIR_HEIGHT - offset, CANVAS);
        String heading = order.shared()
            ? tr(
                "split",
                order.lanes[0].feed.stackSize,
                order.lanes[1].feed.stackSize,
                order.remaining(0, false).stackSize)
            : tr(route.recalled ? "previousTotals" : route.supply == null ? "title" : "supply");
        if (production == null) text(fit(heading, order.single < 0 || route.supply != null ? 110 : 184), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        for (int i = 0; i < 2; i++) if (route.includes(i) || route.supply != null) line(i);
        String source = tr("source", order.pos.x, order.pos.y, order.pos.z);
        if (route.supply != null) {
            Pos dest = route.supply.destination;
            source = tr("destination", dest.x, dest.y, dest.z);
        }
        String summary = lane < 0 ? tr("cycles", order.lanes[0].cycles, order.lanes[1].cycles)
            : tr("single", order.slot(lane) + 1, order.lanes[lane].cycles);
        if (order.shared()) {
            // Each lane consumes part of one physical stack. Report its remainder exactly once.
            String rest = tr("remaining", order.remaining(0, false).stackSize - order.inputs());
            // The stock rows already show cycles. Keep the entire receiving address on its own line.
            if (route.splitSupply()) summary = rest;
            else {
                alignRight(rest, 298, 155, GOOD);
                source = fit(source, 284 - Scada.width(rest));
            }
        }
        text(source, 8, 155 - offset, MUTED);
        String cost = (energy(order.lanes[0]) + energy(order.lanes[1])) + " EU";
        text(summary, 8, 169 - offset, route.splitSupply() ? GOOD : TEXT);
        alignRight(cost, 298, 169 - offset, TEXT);
        if (processing != null) {
            BatchPower.Sample second = power.receiver();
            boolean ready = second != null && processing.coveredBy(second);
            String status = second == null ? "unknown" : ready ? "enough" : "low";
            String state = " · " + I18n.format("gtie.power." + status);
            String label = I18n.format("gtie.timing.process") + state;
            int left = 8 + Scada.width(summary), space = 298 - Scada.width(cost) - left;
            if (Scada.width(label) + 10 > space) label = "2" + state;
            text(label, left + (space - Scada.width(label)) / 2, 169, second == null ? MUTED : ready ? GOOD : WARN);
        }
    }

    private int rowY(int lane) {
        return route.single >= 0 && route.supply == null ? 29 : 29 + lane * ROW_HEIGHT;
    }

    static void powerLine(BatchPower.Charge charge, Lane lane, int x, int y) {
        if (charge == null) {
            alignRight(I18n.format("gtie.power.unknown"), x, y, MUTED);
            return;
        }
        long gap = charge.gap(lane);
        if (gap == 0) alignRight(I18n.format("gtie.power.enough"), x, y, GOOD);
        else if (charge.required(lane) > charge.capacity) alignRight(I18n.format("gtie.power.feed"), x, y, WARN);
        else alignRight(I18n.format("gtie.power.add") + " " + gap + " EU", x, y, WARN);
    }

    static void supplyLine(FabricationPlan route, int i, int y, Lane lane, SupplyPlan supply, BatchPower power) {
        supplyLine(supply.product(route, i), i, y, lane, supply, null, null);
        if (supply.missing(i) != 0) powerLine(power.current(i), lane, 295, y + 42);
    }

    // At the receiving inlet, the carried items themselves are the inputs. Never credit finished stock here.
    // One balance and two physical consumers, with a separate product card for each machine.
    static void split(MaterialList list, int batches, int y) {
        int bend = list.quantity(0) * batches, wire = list.quantity(1) * batches;
        text(tr("sharedFeed"), 9, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        if (batches > 0) {
            int width = 181 * bend / (bend + wire);
            drawRect(9, y + 15, width, 4, ACTION);
            drawRect(10 + width, y + 15, 181 - width, 4, INCOMING);
        }
        text(tr("press"), 9, y + 25, TEXT);
        alignRight("× " + bend, 191, y + 25, ACTION);
        text(tr("mill"), 9, y + 41, TEXT);
        alignRight("× " + wire, 191, y + 41, INCOMING);
    }

    private static void localStock(MaterialList list, int i, int y) {
        Lane recipe = list.recipes[i];
        int held = list.staged(i), target = list.inletAmount(i), add = list.toDeposit(i);
        String balance = held + " / " + target;
        text(fit(name(recipe.feed), 177 - Scada.width(balance)), 9, y + 3, TEXT);
        alignRight(balance, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        drawRect(9, y + 15, 182 * Math.min(held, target) / target, 4, ACTION);
        text(add == 0 ? tr("enough") : tr("short", add), 9, y + 25, add == 0 ? GOOD : WARN);
        alignRight(tr("pocket", list.pocket[i]), 191, y + 25, list.bring(i) > 0 ? WARN : INCOMING);
        text(tr("fromBag") + "  × " + add, 9, y + 41, MUTED);
        if (list.bring(i) > 0) alignRight(tr("bring", list.bring(i)), 191, y + 41, BLOCKED);
    }

    static void localLine(MaterialList list, int i, int y) {
        Lane recipe = list.recipes[i];
        if (i == 1 && list.shared()) split(list, 1, y);
        else localStock(list, i, y);
        drawRect(199, y, 101, 54, SURFACE);
        text(fit(name(recipe.forecast), 91), 204, y + 5, TEXT);
        text(tr("make", list.stock.required[i]), 204, y + 21, INCOMING);
        String cost = Long.toString(list.energy(i));
        alignRight(Scada.width(cost + " EU") <= 91 ? cost + " EU" : cost, 295, y + 37, TEXT);
        drawRect(8, y + 56, 292, 1, RULE);
    }

    static void materialsLine(MaterialList list, int i, int y, BatchPickup pickup) {
        Lane recipe = list.recipes[i];
        supplyLine(recipe.forecast, i, y, recipe, list.stock, list, pickup);
    }

    static void commonMaterial(MaterialList list, int y) {
        drawRect(199, y, 101, ROW_HEIGHT + 54, SURFACE);
        String amount = "× " + list.total();
        text(fit(name(list.recipes[0].feed), 87 - Scada.width(amount)), 204, y + 5, TEXT);
        alignRight(amount, 295, y + 5, TEXT);
        if (list.fromPreset) text(tr("inletStock", list.staged(0)), 204, y + 16, MUTED);
        text(tr("pocket", list.pocket[0]), 204, y + (list.fromPreset ? 27 : 20), MUTED);
        text(tr("bring", list.bring(0)), 204, y + (list.fromPreset ? 38 : 34), list.bring(0) > 0 ? WARN : GOOD);
        for (int i = 0; i < 2; i++) {
            int top = y + 49 + i * 32;
            drawRect(204, top, 91, 1, RULE);
            String share = "× " + list.quantity(i);
            text(fit(tr(i == 0 ? "press" : "mill"), 87 - Scada.width(share)), 204, top + 5, MUTED);
            alignRight(share, 295, top + 5, TEXT);
            if (list.cycles(i) == 0) text(tr("idle"), 204, top + 18, MUTED);
            else {
                String cost = Long.toString(list.energy(i));
                alignRight(Scada.width(cost + " EU") <= 91 ? cost + " EU" : cost, 295, top + 18, TEXT);
            }
        }
    }

    static void stockLine(ItemStack product, int i, int y, SupplyPlan supply) {
        int stock = supply.held[i] + supply.buffered[i], need = supply.required[i];
        String amounts = stock + " / " + need;
        text(fit(name(product), 177 - Scada.width(amounts)), 9, y + 3, TEXT);
        alignRight(amounts, 191, y + 3, TEXT);
        drawRect(9, y + 15, 182, 4, RULE);
        drawRect(9, y + 15, 182 * Math.min(stock, need) / need, 4, ACTION);
        text(tr("stock", supply.buffered[i], supply.held[i]), 9, y + 24, MUTED);
    }

    private static void supplyLine(ItemStack product, int i, int y, Lane lane, SupplyPlan supply, MaterialList list,
        BatchPickup pickup) {
        int stock = supply.held[i] + supply.buffered[i], need = supply.required[i];
        int missing = supply.missing(i);
        stockLine(product, i, y, supply);
        if (pickup != null) {
            int taken = pickup.counts[i];
            String status = stock > need ? tr("excess", stock - need) : tr("enough");
            text(status, 9, y + 40, GOOD);
            if (!list.shared() && list.staged() > 0) {
                String amount = " × " + list.staged(i);
                int width = 176 - Scada.width(status) - Scada.width(amount);
                alignRight(fit(name(list.recipes[i].feed), width) + amount, 191, y + 40, MUTED);
            }
            drawRect(8, y + 56, 292, 1, RULE);
            drawRect(199, y, 101, 54, SURFACE);
            text(tr("toBag"), 204, y + 5, MUTED);
            alignRight("× " + taken, 295, y + 19, ACTION);
            text(tr("afterPickup", supply.buffered[i] - taken), 204, y + 37, TEXT);
            return;
        }
        boolean common = list != null && list.shared();
        drawRect(8, y + 56, common ? 183 : 292, 1, RULE);
        if (missing == 0) text(tr("enough"), 9, y + 40, GOOD);
        else {
            int made = lane.forecast.stackSize * (list == null ? 1 : list.cycles(i));
            text(tr("short", missing), 9, y + 40, WARN);
            alignRight(
                tr("make", made) + (made > missing ? " (+" + (made - missing) + ")" : ""),
                191,
                y + 40,
                INCOMING);
        }
        if (common) return;
        drawRect(199, y, 101, 54, SURFACE);
        if (missing == 0) {
            text(tr(i == 0 ? "press" : "mill"), 204, y + 5, TEXT);
            text(tr("idle"), 204, y + 20, MUTED);
            alignRight("0 EU", 295, y + 36, MUTED);
            return;
        }
        boolean refill = list != null && list.staged() > 0;
        String used = "× " + (list == null ? lane.feed.stackSize : list.toDeposit(i));
        text(fit(name(lane.feed), 87 - Scada.width(used)), 204, y + 5, TEXT);
        alignRight(used, 295, y + 5, TEXT);
        if (list != null && list.fromPreset) {
            text(tr("inletStock", list.staged(i)), 204, y + 17, MUTED);
            text(tr("pocket", list.pocket[i]), 204, y + 29, MUTED);
            text(tr("bring", list.bring(i)), 204, y + 41, list.bring(i) > 0 ? WARN : GOOD);
            return;
        }
        if (list == null) {
            text(tr(i == 0 ? "press" : "mill"), 204, y + 16, MUTED);
            alignRight("× " + lane.cycles, 295, y + 16, MUTED);
        } else {
            text(refill ? tr("inletStock", list.staged(i)) : tr("pocket", list.pocket[i]), 204, y + 17, MUTED);
            text(tr("bring", list.bring(i)), 204, y + 29, list.bring(i) > 0 ? WARN : GOOD);
        }
        String cost = Long.toString(list == null ? energy(lane) : list.energy(i));
        alignRight(Scada.width(cost + " EU") <= 91 ? cost + " EU" : cost, 295, y + (list == null ? 29 : 41), TEXT);
    }

    private void line(int i) {
        int y = rowY(i);
        Lane lane = order.lanes[i];
        if (route.supply != null) {
            supplyLine(route, i, y, lane, route.supply, power);
            return;
        }
        int available = order.remaining(i, false).stackSize;
        int used = lane.feed.stackSize;
        text(I18n.format(i == 0 ? "gtie.pair.bend" : "gtie.pair.wire", lane.selector), 9, y + 3, MUTED);
        alignRight(tr("used"), 191, y + 3, MUTED);
        String amounts = used + " / " + available;
        text(fit(name(lane.feed), 177 - Scada.width(amounts)), 9, y + 16, TEXT);
        alignRight(amounts, 191, y + 16, TEXT);
        drawRect(9, y + 28, 182, 4, RULE);
        drawRect(9, y + 28, 182 * used / available, 4, ACTION);
        int goal = route.target(i);
        int made = lane.forecast.stackSize;
        String result = "× " + made;
        if (goal > 0 && made > goal) result += " (+" + (made - goal) + ")";
        text(fit(name(lane.forecast), 177 - Scada.width(result)), 9, y + 40, INCOMING);
        alignRight(result, 191, y + 40, INCOMING);
        drawRect(199, y, 101, 54, SURFACE);
        if (goal > 0) text(tr("goal", goal, made), 204, y + 5, made > goal ? WARN : INCOMING);
        else text(tr("left", order.slot(i) + 1), 204, y + 5, MUTED);
        if (order.shared()) alignRight(tr("left", order.slot(i) + 1), 295, y + 19, MUTED);
        else alignRight(tr("remaining", available - used), 295, y + 19, GOOD);
        String cost = Long.toString(energy(lane));
        alignRight(Scada.width(cost + " EU") <= 91 ? cost + " EU" : cost, 295, y + 30, TEXT);
        powerLine(power.current(i), lane, 295, y + 42);
        drawRect(8, y + 56, 292, 1, RULE);
    }
}
