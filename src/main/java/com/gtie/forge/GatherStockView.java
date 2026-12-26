package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.Locale;

import net.minecraft.client.resources.I18n;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A live bill of materials. Opening the transfer editor always asks for a separate server quote. */
@SideOnly(Side.CLIENT)
final class GatherStockView extends Widget<GatherStockView> {

    private final BufferRouteUI.Sync sync;

    private GatherStockView(BufferRouteUI.Sync sync) {
        this.sync = sync;
        size(308, 212);
    }

    private static String tr(String key, Object... values) {
        return I18n.format("gtie.gather.stock." + key, values);
    }

    static void populate(ModularPanel panel, BufferRouteUI.Sync sync) {
        panel.background(new Rectangle().color(CANVAS));
        panel.child(new GatherStockView(sync));
        for (int i = 0; i < 2; i++) {
            int lane = i;
            panel.child(
                new Widget<>().pos(8, 26 + i * 60)
                    .size(292, 56)
                    .tooltipDynamic(t -> {
                        GatherStock stock = sync.stock();
                        if (stock != null) t.addLine(IKey.str(BatchReview.name(stock.inputs[lane])));
                    }));
        }
        panel.child(button(() -> tr("close"), () -> true, () -> false, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(8, 183)
            .size(80, 21));
        // Keep the transition away from the next panel's confirmation button.
        panel.child(button(() -> {
            GatherStock stock = sync.stock();
            return tr(stock != null && stock.shortOfStock() ? "manual" : "review");
        }, () -> {
            GatherStock stock = sync.stock();
            return stock != null && (stock.manual || !stock.shortOfStock() && !stock.staged());
        }, () -> true, sync::review).pos(128, 3)
            .size(148, 18));
        panel.child(ButtonWidget.panelCloseButton());
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        text(tr("title"), 8, 8, TEXT);
        drawRect(8, 24, 292, 1, RULE);
        GatherStock stock = sync.stock();
        if (stock == null) {
            text(tr("unknown"), 8, 42, BLOCKED);
            text(tr("check"), 8, 60, TEXT);
            return;
        }
        for (int i = 0; i < 2; i++) {
            int y = 28 + 60 * i;
            int need = stock.inputs[i].stackSize;
            int missing = stock.missing(i);
            text(fit(BatchReview.name(stock.inputs[i]), 178), 9, y + 3, TEXT);
            drawRect(9, y + 17, 178, 3, RULE);
            drawRect(9, y + 17, 178 * (need - missing) / need, 3, ACTION);
            text(tr("total", stock.total(i), need), 9, y + 26, MUTED);
            text(missing == 0 ? tr("enough") : tr("make", missing), 9, y + 40, missing == 0 ? GOOD : WARN);
            drawRect(194, y, 106, 54, SURFACE);
            for (int j = 0; j < 2; j++) {
                ForgeDirection side = ForgeDirection.getOrientation(stock.sides[j])
                    .getOpposite();
                String source = I18n.format(
                    "gtie.inlet." + side.name()
                        .toLowerCase(Locale.ROOT));
                text(source, 199, y + 6 + j * 16, INCOMING);
                alignRight(Integer.toString(j == 0 ? stock.first[i] : stock.second[i]), 294, y + 6 + j * 16, TEXT);
            }
            text(tr("inlet"), 199, y + 38, MUTED);
            alignRight(Integer.toString(stock.held[i]), 294, y + 38, TEXT);
        }
        drawRect(8, 146, 292, 1, RULE);
        text(
            tr(stock.staged() ? "staged" : stock.shortOfStock() ? "wait" : "ready"),
            9,
            155,
            stock.shortOfStock() ? WARN : GOOD);
        text(tr(stock.shortOfStock() && !stock.manual ? "restock" : "hint"), 9, 168, MUTED);
        alignRight(tr("live"), 298, 190, INCOMING);
    }
}
