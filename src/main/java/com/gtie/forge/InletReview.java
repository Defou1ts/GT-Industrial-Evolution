package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A saved pair with just one transferable material. The other stack belongs to the inlet. */
@SideOnly(Side.CLIENT)
final class InletReview extends ParentWidget<InletReview> {

    private final BufferOffer page;
    private final Selection order;
    private final boolean ready;
    boolean open = true;

    InletReview(BufferOffer page, BufferRouteUI.Sync sync) {
        this.page = page;
        order = page.preset;
        ready = page.accepts(order);
        size(308, 209);
        setEnabledIf(w -> open);
        // Switching to manual selection must not land on its approval button.
        child(button(() -> tr("manual"), () -> true, () -> false, () -> {
            open = false;
            return true;
        }).pos(8, 149)
            .size(96, 20));
        child(
            button(
                () -> ready ? tr("move") + " " + order.total() : tr("covered"),
                () -> open && ready,
                () -> true,
                () -> sync.confirm(order)).pos(110, 179)
                    .size(190, 21));
        for (int i = 0; i < 2; i++) {
            Row row = i == 0 ? order.row : order.second;
            ItemStack product = row.recipes[i].lanes[i].forecast;
            child(
                new Widget<>().pos(8, 24 + i * 60)
                    .size(292, 58)
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(name(row.stack)));
                        t.addLine(IKey.str(name(product)));
                    }));
        }
    }

    private static String tr(String key) {
        return I18n.format("gtie.inlet." + key);
    }

    private static String name(ItemStack stack) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 209, CANVAS);
        text(fit(I18n.format("gtie.route.title", page.target.x, page.target.y, page.target.z), 270), 8, 8, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        line(0, order.row, order.wanted, order.count);
        line(1, order.second, order.otherWanted, order.extra);
        text(tr("total"), 110, 154, MUTED);
        alignRight("+" + order.total(), 298, 154, ready ? ACTION : GOOD);
        text("HV", 8, 182, MUTED);
        text(order.cycles(0) + " + " + order.cycles(1) + " " + tr("cycles"), 8, 193, TEXT);
        text(tr("load"), 110, 166, MUTED);
    }

    private void line(int lane, Row row, int wanted, int move) {
        int y = 24 + lane * 60;
        FabricationPlan.Lane recipe = row.recipes[lane].lanes[lane];
        int need = row.required(lane, wanted);
        String amounts = row.stored + " / " + need;
        text(I18n.format(lane == 0 ? "gtie.pair.bend" : "gtie.pair.wire", recipe.selector), 9, y + 3, MUTED);
        alignRight(tr("held"), 192, y + 3, MUTED);
        text(fit(name(row.stack), 178 - Scada.width(amounts)), 9, y + 16, TEXT);
        alignRight(amounts, 192, y + 16, TEXT);
        drawRect(9, y + 28, 183, 4, RULE);
        int fill = Math.min(row.stored, need) * 183 / need;
        if (fill > 0) drawRect(9, y + 28, fill, 4, ACTION);
        String product = "× " + wanted;
        text(fit(name(recipe.forecast), 178 - Scada.width(product)), 9, y + 40, TEXT);
        alignRight(product, 192, y + 40, TEXT);
        drawRect(199, y, 101, 54, SURFACE);
        text(move == 0 ? tr("covered") : tr("move"), 204, y + 6, move == 0 ? GOOD : WARN);
        alignRight("+" + move, 295, y + 20, move == 0 ? GOOD : ACTION);
        text(
            move == 0 ? tr("keep") : tr("source") + " " + row.stack.stackSize + " → " + (row.stack.stackSize - move),
            204,
            y + 36,
            MUTED);
        drawRect(8, y + 56, 292, 1, RULE);
    }
}
