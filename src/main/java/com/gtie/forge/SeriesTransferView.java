package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Review physical buffer debits separately from the later machine load. */
@SideOnly(Side.CLIENT)
final class SeriesTransferView extends ParentWidget<SeriesTransferView> {

    private final BufferOffer page;
    private Selection selected;
    boolean open;

    SeriesTransferView(BufferOffer page, BufferRouteUI.Sync sync) {
        this.page = page;
        selected = page.preset;
        size(308, 209);
        setEnabledIf(w -> open);
        child(button(() -> I18n.format("gtie.power.back"), () -> open, () -> false, () -> {
            open = false;
            return true;
        }).pos(212, 4)
            .size(68, 18));
        for (int i = 0; i < 2; i++) {
            int lane = i;
            child(
                new Widget<>().pos(8, 29 + 58 * lane)
                    .size(292, 54)
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(BatchReview.name(row(lane).stack)));
                        t.addLine(IKey.str(BatchReview.name(recipe(lane).forecast)));
                    }));
        }
        child(
            button(() -> "-", () -> open && selected.orders > 1, () -> false, () -> begin(selected.orders - 1))
                .pos(8, 179)
                .size(22, 21));
        child(
            button(
                () -> "+",
                () -> open && selected.orders < page.seriesLimit(),
                () -> false,
                () -> begin(selected.orders + 1)).pos(34, 179)
                    .size(22, 21));
        child(
            button(
                () -> I18n.format("gtie.repeat.max"),
                () -> open && selected.orders < page.seriesLimit(),
                () -> false,
                () -> begin(page.seriesLimit())).pos(60, 179)
                    .size(44, 21));
        child(
            button(
                () -> I18n.format("gtie.series.transfer") + "   " + selected.count + " + " + selected.extra,
                () -> open,
                () -> true,
                () -> sync.confirm(selected)).pos(110, 179)
                    .size(190, 21));
    }

    boolean begin(int orders) {
        Selection choice = orders == 1 ? page.preset : page.series(orders);
        if (choice == null || !page.accepts(choice)) return false;
        selected = choice;
        open = true;
        return true;
    }

    private Row row(int lane) {
        return lane == 0 ? selected.row : selected.second;
    }

    private Lane recipe(int lane) {
        return row(lane).recipes[lane].lanes[lane];
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!open) return;
        drawRect(0, 0, 308, 209, CANVAS);
        text(I18n.format("gtie.series.chest"), 8, 9, TEXT);
        alignRight(selected.orders + " / " + page.seriesLimit(), 201, 9, ACTION);
        drawRect(8, 25, 292, 1, RULE);
        long cost = 0;
        for (int i = 0; i < 2; i++) {
            int y = 29 + 58 * i;
            Row source = row(i);
            int move = i == 0 ? selected.count : selected.extra;
            int slot = i == 0 ? source.to : page.secondSlot(selected.row, source);
            int available = source.stack.stackSize;
            int required = source.required(i, selected.target(i));
            text(fit(BatchReview.name(source.stack), 180), 9, y + 3, TEXT);
            drawRect(9, y + 16, 182, 4, RULE);
            int held = Math.min(182, 182 * source.stored / required);
            drawRect(9, y + 16, held, 4, ACTION);
            for (int x = held; x < 182; x += 4) drawRect(9 + x, y + 16, Math.min(2, 182 - x), 4, INCOMING);
            text(I18n.format("gtie.route.from", source.from + 1, available, available - move), 9, y + 25, MUTED);
            text(I18n.format("gtie.route.to", slot + 1, source.stored, source.stored + move), 9, y + 39, INCOMING);
            drawRect(199, y, 101, 52, SURFACE);
            text(I18n.format("gtie.series.transfer"), 204, y + 5, MUTED);
            alignRight("× " + move, 295, y + 5, ACTION);
            text(I18n.format(i == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 204, y + 20, TEXT);
            alignRight("× " + selected.cycles(i), 295, y + 20, TEXT);
            String quantity = " × " + selected.target(i);
            text(fit(BatchReview.name(recipe(i).forecast), 90 - Scada.width(quantity)), 204, y + 36, INCOMING);
            alignRight(quantity, 295, y + 36, INCOMING);
            cost += (long) recipe(i).rate * recipe(i).ticks * selected.cycles(i);
            drawRect(8, y + 54, 292, 1, RULE);
        }
        text(page.target.x + "  " + page.target.y + "  " + page.target.z, 9, 149, MUTED);
        alignRight(cost + " EU", 298, 149, TEXT);
        text(I18n.format("gtie.series.next"), 9, 164, INCOMING);
    }
}
