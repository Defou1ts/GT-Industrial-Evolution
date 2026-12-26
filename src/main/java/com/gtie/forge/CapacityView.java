package com.gtie.forge;

import java.util.Arrays;
import java.util.Locale;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Ephemeral what-if inputs. Only an explicit fresh profile may price a changed scenario. */
@SideOnly(Side.CLIENT)
final class CapacityView extends Widget<CapacityView> {

    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,5}");
    private static final String[] FIELDS = { "target", "load", "sections", "utilities" };
    private final TextFieldWidget[] fields = new TextFieldWidget[4];
    private final CapacitySync sync;
    private Pos selected;
    private int[] reviewed;
    private boolean limits;

    CapacityView(CapacitySync sync) {
        this.sync = sync;
    }

    boolean open() {
        return selected != null;
    }

    boolean show(Pos pin) {
        limits = false;
        reviewed = null;
        selected = pin;
        if (values() == null || calculate()) return true;
        selected = null;
        return false;
    }

    private int[] values() {
        int[] values = new int[fields.length];
        for (int i = 0; i < fields.length; i++) {
            String text = fields[i].getText();
            if (!NUMBER.matcher(text)
                .matches()) return null;
            values[i] = Integer.parseInt(text);
        }
        return LanePlan.valid(values[0], values[1], values[2], values[3]) ? values : null;
    }

    private boolean calculate() {
        int[] values = values();
        if (values == null || !sync.refresh(selected)) return false;
        reviewed = values;
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.capacity." + key);
    }

    void attach(ModularPanel panel) {
        panel.child(
            pos(5, 19).size(298, 167)
                .setEnabledIf(w -> open()));
        panel.child(
            TerminalView.label(IKey.dynamic(this::balance), 10, 196, 170, Scada.WARN)
                .setEnabledIf(w -> open()));
        String[] defaults = { "100", "100", "1", "0" };
        int[] lengths = { 5, 3, 2, 3 };
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new TextFieldWidget().setMaxLength(lengths[i])
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(defaults[i]));
            panel.child(
                fields[i].pos(104 + (i % 2) * 148, 88 + (i / 2) * 21)
                    .size(44, 18)
                    .setEnabledIf(w -> open() && !limits));
        }
        panel.child(
            Scada.button(
                () -> label(limits ? "edit" : "gates"),
                () -> limits || !sync.waiting() && values() != null,
                () -> false,
                () -> {
                    if (!limits && !calculate()) return false;
                    limits = !limits;
                    return true;
                })
                .pos(119, 2)
                .size(77, 16)
                .setEnabledIf(w -> open()));
        panel.child(Scada.button(() -> I18n.format("gtie.plan.back"), () -> true, () -> false, () -> {
            selected = null;
            return true;
        })
            .pos(199, 2)
            .size(86, 16)
            .setEnabledIf(w -> open()));
        panel.child(
            Scada.button(() -> label("refresh"), () -> !sync.waiting() && values() != null, () -> true, this::calculate)
                .pos(185, 191)
                .size(115, 19)
                .setEnabledIf(w -> open()));
    }

    private String balance() {
        int[] values = values();
        ProcessProfile profile = sync.result();
        if (values == null || !Arrays.equals(reviewed, values)
            || sync.waiting()
            || profile == null
            || profile.status != ProcessProfile.Status.READY) return "";
        LanePlan plan = LanePlan
            .size(profile.output.stackSize, profile.ticks, profile.eut, values[0], values[1], values[2], values[3]);
        if (plan.gap > 0) return label("gap") + " " + plan.gap;
        return label("peak") + " " + plan.peak + " EU/t";
    }

    private static String item(ItemStack stack) {
        return stack.stackSize + " × " + EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName());
    }

    private static void line(String text, int y, int color) {
        Scada.text(Scada.fit(text, 286), 6, y, color);
    }

    private static void pair(String key, String value, int y, int color) {
        Scada.text(Scada.fit(label(key), 280 - Scada.width(value)), 6, y, Scada.MUTED);
        Scada.alignRight(value, 292, y, color);
    }

    private void conditions(ProcessProfile profile, LanePlan plan) {
        MachineRunway now = profile.now;
        line(item(profile.input), 4, Scada.MUTED);
        line("→ " + item(profile.output), 19, Scada.TEXT);
        pair("local", String.valueOf(now.units()), 36, Scada.INCOMING);
        pair("power", String.valueOf(now.energy), 52, now.energy == now.units() ? Scada.WARN : Scada.TEXT);
        pair("material", String.valueOf(now.feed), 68, now.feed == now.units() ? Scada.WARN : Scada.TEXT);
        pair("space", String.valueOf(now.space), 84, now.space == now.units() ? Scada.WARN : Scada.TEXT);
        pair("time", String.valueOf(now.time), 100, now.time == now.units() ? Scada.WARN : Scada.TEXT);
        String tier = LanePlan.tier(plan.sections);
        if (tier == null) line(label("overflow"), 118, Scada.WARN);
        else pair("shell", tier + " · " + plan.lanes + " × " + (profile.voltage == 128 ? "MV" : "HV"), 118, Scada.TEXT);
        line(label("gated"), 134, Scada.WARN);
        line(label("future"), 149, Scada.WARN);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        GuiDraw.drawRect(0, 0, 298, 167, Scada.CANVAS);
        GuiDraw.drawRect(0, limits ? 32 : 67, 298, limits ? 78 : 43, Scada.SURFACE);
        GuiDraw.drawRect(0, 110, 298, 1, Scada.RULE);
        if (!limits) for (int i = 0; i < fields.length; i++)
            Scada.text(label(FIELDS[i]), 6 + (i % 2) * 148, 74 + (i / 2) * 21, Scada.TEXT);
        int[] values = values();
        ProcessProfile profile = sync.result();
        if (values == null || !Arrays.equals(reviewed, values)
            || sync.waiting()
            || profile == null
            || profile.status != ProcessProfile.Status.READY) {
            String key = values == null ? "invalid"
                : !Arrays.equals(reviewed, values) ? "changed"
                    : sync.waiting() ? "waiting"
                        : profile == null ? "rescan"
                            : profile.status.name()
                                .toLowerCase(Locale.ROOT);
            line(label("unknown"), 9, Scada.WARN);
            line(label(key), 28, Scada.TEXT);
            line(label("support"), 46, Scada.MUTED);
            line(label("limits"), 119, Scada.MUTED);
            line(label("future"), 138, Scada.WARN);
            return;
        }

        LanePlan plan = LanePlan
            .size(profile.output.stackSize, profile.ticks, profile.eut, values[0], values[1], values[2], values[3]);
        if (limits) {
            conditions(profile, plan);
            return;
        }
        String machine = label(profile.wire ? "wire" : "bend") + " "
            + (profile.voltage == 128 ? "MV" : "HV")
            + " · "
            + label("circuit")
            + " "
            + profile.selector;
        line(machine, 4, Scada.ACTION);
        String recipe = item(profile.input) + " → " + item(profile.output);
        line(Scada.width(recipe) <= 286 ? recipe : "→ " + item(profile.output), 19, Scada.TEXT);
        pair(
            "cycle",
            profile.ticks + " t × " + profile.eut + " EU/t = " + (long) profile.ticks * profile.eut + " EU",
            35,
            Scada.TEXT);
        pair("single", plan.rate(1), 51, Scada.INCOMING);
        pair("need", plan.lanes + " / " + plan.sections, 116, Scada.TEXT);
        pair(
            "plan",
            plan.productive + " × " + profile.eut + " EU/t   ·   " + plan.rate(plan.productive),
            132,
            Scada.ACTION);
        line(label("future"), 149, Scada.WARN);
    }
}
