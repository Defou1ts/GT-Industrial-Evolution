package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.function.IntPredicate;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.BufferOffer.Selection;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Size a two-buffer transfer by parallel work at the receiving chest. Never submits a transfer. */
@SideOnly(Side.CLIENT)
final class GatherTimeView extends ParentWidget<GatherTimeView> {

    private static final Pattern DIGITS = Pattern.compile("[0-9]{1,12}");
    private final TextFieldWidget budget = new TextFieldWidget().setMaxLength(13)
        .setPattern(Pattern.compile("[0-9]*"))
        .value(new StringValue(""));
    private final Selection preset;
    private final int limit;
    private final long duration;
    boolean open;

    GatherTimeView(BufferOffer page, IntPredicate select) {
        preset = page.preset;
        limit = page.seriesLimit();
        duration = Math.max(work(0), work(1));
        size(308, 209);
        setEnabledIf(w -> open);
        budget.setTextColor(TEXT);
        child(
            budget.pos(207, 154)
                .size(87, 17));
        child(
            button(() -> tr("power.back"), () -> open, () -> false, this::closeView).pos(122, 4)
                .size(66, 18));
        child(button(() -> tr("timing.apply"), () -> open && batches() > 0, () -> true, () -> {
            int count = batches();
            return count > 0 && select.test(count) && closeView();
        }).pos(192, 4)
            .size(88, 18));
        for (int i = 0; i < 2; i++) {
            int index = i;
            child(
                new Widget<>().pos(8, 29 + i * 60)
                    .size(292, 54)
                    .tooltipDynamic(t -> t.addLine(IKey.str(BatchReview.name(lane(index).forecast)))));
        }
    }

    private Lane lane(int i) {
        return (preset.machine == i ? preset.row : preset.second).recipes[i].lanes[i];
    }

    private long work(int i) {
        return (long) lane(i).ticks * preset.cycles(i);
    }

    private static String tr(String key) {
        return I18n.format("gtie." + key);
    }

    private static String ticks(long value) {
        return value + " " + tr("timing.unit");
    }

    String label(int count) {
        String name = tr("timing.button");
        String full = name + "  " + ticks(duration * count);
        return Scada.width(full) <= 67 ? full : name;
    }

    boolean show() {
        budget.getStringValue()
            .setStringValue("");
        budget.setText("");
        open = true;
        return true;
    }

    private boolean closeView() {
        if (budget.isFocused()) getContext().removeFocus();
        open = false;
        return true;
    }

    int batches() {
        String value = budget.getText();
        if (!DIGITS.matcher(value)
            .matches() || duration <= 0) return 0;
        return (int) Math.min(limit, Long.parseLong(value) / duration);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 209, CANVAS);
        text(tr("timing.title"), 8, 9, TEXT);
        drawRect(8, 25, 292, 1, RULE);
        int count = batches();
        for (int i = 0; i < 2; i++) {
            int y = 29 + i * 60;
            long time = work(i) * count;
            text(tr(i == 0 ? "batch.press" : "batch.mill"), 9, y + 3, TEXT);
            alignRight(ticks(time), 191, y + 3, TEXT);
            drawRect(9, y + 15, 182, 4, RULE);
            if (count > 0) drawRect(9, y + 15, (int) (182 * work(i) / duration), 4, ACTION);
            text(tr("power.cycles"), 9, y + 25, MUTED);
            alignRight(Integer.toString(count * preset.cycles(i)), 191, y + 25, TEXT);
            text(tr("timing.cost"), 9, y + 41, MUTED);
            alignRight(Long.toString(time * lane(i).rate), 191, y + 41, TEXT);
            drawRect(199, y, 101, 54, SURFACE);
            text(fit(BatchReview.name(lane(i).forecast), 91), 204, y + 5, TEXT);
            alignRight("× " + count * preset.target(i), 295, y + 21, INCOMING);
            text(tr("repeat.lots"), 204, y + 37, MUTED);
            alignRight(Integer.toString(count), 295, y + 37, ACTION);
            drawRect(8, y + 56, 292, 1, RULE);
        }
        drawRect(206, 153, 89, 19, budget.isFocused() ? ACTION : MUTED);
        drawRect(207, 154, 87, 17, CANVAS);
        text(tr("timing.budget"), 8, 158, TEXT);
        alignRight(ticks(duration * count), 191, 158, ACTION);
        String value = budget.getText();
        String message = value.isEmpty() ? tr("timing.enter")
            : value.length() > 12 ? tr("timing.digits")
                : count == 0 ? tr("timing.minimum") + " " + ticks(duration) : tr("timing.start");
        text(message, 8, 176, count > 0 ? GOOD : value.isEmpty() ? MUTED : WARN);
        text(tr("timing.exclude"), 8, 192, MUTED);
    }
}
