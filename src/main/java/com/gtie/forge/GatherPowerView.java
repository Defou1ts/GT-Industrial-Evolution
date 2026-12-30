package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.function.IntPredicate;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.BufferOffer.Selection;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Review whole orders on the two receiving machines. Applying only edits the proposal. */
@SideOnly(Side.CLIENT)
final class GatherPowerView extends ParentWidget<GatherPowerView> {

    private final Selection preset;
    private final BufferRouteUI.Sync sync;
    private int requested;
    boolean open;

    GatherPowerView(Selection preset, BufferRouteUI.Sync sync, IntPredicate choose) {
        this.preset = preset;
        this.sync = sync;
        size(308, 209);
        setEnabledIf(w -> open);
        for (int i = 0; i < 2; i++) {
            int index = i;
            child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .tooltipDynamic(t -> t.addLine(IKey.str(BatchReview.name(recipe(index).forecast)))));
        }
        child(button(() -> tr("power.back"), () -> open, () -> false, () -> {
            open = false;
            return true;
        }).pos(8, 182)
            .size(96, 20));
        // Stay clear of the transfer button underneath the review.
        child(
            button(
                () -> tr("timing.apply") + "  " + amount(requested),
                () -> open && ready(requested) > 0,
                () -> true,
                () -> {
                    int count = ready(requested);
                    if (count <= 0 || !choose.test(count)) return false;
                    open = false;
                    return true;
                }).pos(174, 4)
                    .size(106, 18));
    }

    boolean show(int count) {
        requested = count;
        open = true;
        return true;
    }

    private static String tr(String key) {
        return I18n.format("gtie." + key);
    }

    private Lane recipe(int i) {
        return (preset.machine == i ? preset.row : preset.second).recipes[i].lanes[i];
    }

    private int funded(int i, BatchPower.Sample sample, int limit) {
        Lane recipe = recipe(i);
        BatchPower.Charge charge = i == 0 ? sample.press : sample.mill;
        return charge.batches(preset.cycles(i), (long) recipe.rate * recipe.ticks, limit);
    }

    int ready(int limit) {
        BatchPower.Sample sample = sync.current();
        return sample == null ? -1 : Math.min(funded(0, sample, limit), funded(1, sample, limit));
    }

    String amount(int limit) {
        int count = ready(limit);
        return (count < 0 ? "?" : Integer.toString(count)) + "/" + limit;
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 209, CANVAS);
        text(tr("gather.eu.title"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        BatchPower.Sample sample = sync.current();
        int a = sample == null ? 0 : funded(0, sample, requested);
        int b = sample == null ? 0 : funded(1, sample, requested);
        int count = Math.min(a, b);
        for (int i = 0; i < 2; i++) {
            InletPowerView.drawLane(
                i,
                sample,
                recipe(i),
                requested,
                requested * preset.cycles(i),
                i == 0 ? a : b,
                count * preset.target(i),
                requested * preset.target(i));
        }
        text(tr("inlet.eu.balance"), 8, 152, MUTED);
        String hint = sample == null ? "power.reopen" : count == 0 ? "power.hint" : "power.check";
        text(tr(hint), 8, 166, sample == null ? MUTED : count == 0 ? WARN : INCOMING);
        text(tr("inlet.load"), 111, 188, MUTED);
    }
}
