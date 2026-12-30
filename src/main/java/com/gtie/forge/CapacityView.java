package com.gtie.forge;

import java.util.Arrays;
import java.util.List;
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
    private final List<Pos> slice;
    private List<Pos> machines;
    private Pos selected, other;
    private int[] reviewed;
    private boolean limits, replay;
    private CycleTrace trace;
    private int cursor;

    CapacityView(CapacitySync sync, List<Pos> machines) {
        this.slice = machines;
        this.machines = slice;
        this.sync = sync;
    }

    boolean open() {
        return selected != null;
    }

    boolean available() {
        return !sync.waiting();
    }

    boolean show(Pos pin) {
        return show(pin, slice);
    }

    boolean inspect(CampusService service) {
        if (!available() || service.target() == null) return false;
        // SurveyView's slice may hide this floor. Keep pair selection on the workshop page.
        List<Pos> workshop = new java.util.ArrayList<>();
        for (CampusService.Machine machine : service.machines) workshop.add(service.position(machine));
        return show(workshop.get(service.selected), workshop);
    }

    private boolean show(Pos pin, List<Pos> group) {
        machines = group;
        limits = false;
        replay = false;
        trace = null;
        reviewed = null;
        other = null;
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
        return calculate(other);
    }

    private boolean nextPair() {
        if (!open() || machines.size() < 2) return false;
        int i = machines.indexOf(other == null ? selected : other);
        Pos next = machines.get((i + 1) % machines.size());
        if (next.equals(selected)) next = machines.get((i + 2) % machines.size());
        return calculate(next);
    }

    private boolean calculate(Pos partner) {
        int[] values = values();
        if (!open() || values == null || !sync.refresh(selected, partner)) return false;
        trace = null;
        other = partner;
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
                .setEnabledIf(w -> open() && other == null && !limits && !replay));
        panel.child(
            Scada.button(
                () -> label(other != null ? "edit" : machines.size() < 2 ? "two_needed" : "pair"),
                () -> !sync.waiting() && values() != null && machines.size() >= 2,
                () -> false,
                () -> {
                    boolean refreshed = other == null ? nextPair() : calculate(null);
                    if (refreshed) limits = false;
                    return refreshed;
                })
                .pos(8, 2)
                .size(108, 16)
                .setEnabledIf(w -> open() && !replay));
        panel.child(
            Scada.button(() -> label("partner"), () -> !sync.waiting(), () -> false, this::nextPair)
                .pos(8, 191)
                .size(101, 19)
                .setEnabledIf(w -> open() && !replay && other != null && machines.size() > 2));
        playback(panel);
        String[] defaults = { "100", "100", "1", "0" };
        int[] lengths = { 5, 3, 2, 3 };
        for (int i = 0; i < fields.length; i++) {
            fields[i] = new TextFieldWidget().setMaxLength(lengths[i])
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(defaults[i]));
            panel.child(
                fields[i].pos(104 + (i % 2) * 148, 88 + (i / 2) * 21)
                    .size(44, 18)
                    .setEnabledIf(w -> open() && !replay && !limits && other == null));
        }
        panel.child(
            Scada.button(
                () -> label(limits ? "edit" : "gates"),
                () -> limits || !sync.waiting() && values() != null,
                () -> false,
                () -> {
                    if (!limits && !calculate(null)) return false;
                    limits = !limits;
                    return true;
                })
                .pos(119, 2)
                .size(77, 16)
                .setEnabledIf(w -> open() && !replay));
        panel.child(
            Scada.button(
                () -> I18n.format(machines == slice ? "gtie.plan.back" : "gtie.model.service"),
                () -> true,
                () -> false,
                () -> {
                    replay = false;
                    trace = null;
                    selected = null;
                    other = null;
                    reviewed = null;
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

    private void playback(ModularPanel panel) {
        panel
            .child(Scada.button(() -> label("simulate"), () -> !sync.waiting() && values() != null, () -> false, () -> {
                if (!calculate()) return false;
                replay = true;
                return true;
            })
                .pos(112, 191)
                .size(69, 19)
                .setEnabledIf(w -> open() && !replay && (limits || other != null)));
        panel.child(Scada.button(() -> label("summary"), () -> true, () -> false, () -> {
            replay = false;
            trace = null;
            return true;
        })
            .pos(8, 2)
            .size(108, 16)
            .setEnabledIf(w -> open() && replay));
        String[] steps = { "|<", "<", ">", ">|" };
        for (int i = 0; i < steps.length; i++) {
            int step = i;
            panel.child(
                Scada.button(
                    () -> steps[step],
                    () -> trace != null && (step < 2 ? cursor > 0 : cursor < trace.last()),
                    () -> false,
                    () -> {
                        cursor = step == 0 ? 0 : step == 1 ? cursor - 1 : step == 2 ? cursor + 1 : trace.last();
                        return true;
                    })
                    .pos(8 + 44 * i, 191)
                    .size(41, 19)
                    .setEnabledIf(w -> open() && replay));
        }
    }

    private static void traceValue(String key, int y, int a, int b, boolean paired) {
        Scada.text(label(key), 6, y, Scada.MUTED);
        Scada.alignRight(String.valueOf(a), 216, y, Scada.TEXT);
        if (paired) Scada.alignRight(String.valueOf(b), 292, y, Scada.TEXT);
    }

    private static void status(CycleTrace.Lane lane, int right) {
        Scada.alignRight(
            label(
                "state_" + lane.state.name()
                    .toLowerCase(Locale.ROOT)),
            right,
            109,
            lane.state == CycleTrace.State.RUNNING ? Scada.GOOD : Scada.WARN);
    }

    private void playback(ProcessProfile profile) {
        if (trace == null) {
            trace = new CycleTrace(profile.now, profile.second);
            cursor = trace.last();
        }
        CycleTrace.Frame frame = trace.at(cursor);
        CycleTrace.Lane a = frame.a, b = frame.b;
        line(label("isolated"), 4, Scada.ACTION);
        line("→ " + item(profile.output), 19, Scada.TEXT);
        Scada.text(label("tick") + " " + frame.tick + " / " + MachineRunway.HORIZON, 6, 38, Scada.INCOMING);
        Scada.alignRight("A", 216, 38, Scada.INCOMING);
        if (b != null) Scada.alignRight("B", 292, 38, Scada.INCOMING);
        traceValue("made", 53, a.made, b == null ? 0 : b.made, b != null);
        traceValue("paid", 67, a.paid, b == null ? 0 : b.paid, b != null);
        traceValue("left", 81, profile.now.stored - a.paid, b == null ? 0 : profile.second.stored - b.paid, b != null);
        traceValue("worked", 95, a.paid / profile.eut, b == null ? 0 : b.paid / profile.eut, b != null);
        Scada.text(label("condition"), 6, 109, Scada.MUTED);
        status(a, 216);
        if (b != null) status(b, 292);
        pair("result", String.valueOf(frame.total()), 132, Scada.INCOMING);
        line(label("estimate"), 148, Scada.WARN);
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

    private static String position(String name, Pos pos) {
        return name + "    X " + pos.x + "   Y " + pos.y + "   Z " + pos.z;
    }

    private static void comparison(String key, int y, String first, String second) {
        Scada.text(Scada.fit(label(key), 190), 6, y, Scada.MUTED);
        Scada.alignRight(first, 244, y, Scada.TEXT);
        Scada.alignRight(second, 292, y, Scada.TEXT);
    }

    private void compare(ProcessProfile profile, int target) {
        MachineRunway a = profile.now, b = profile.second;
        int total = a.units() + b.units();
        line("→ " + item(profile.output), 4, Scada.ACTION);
        line(position("A", selected), 19, Scada.TEXT);
        line(position("B", other), 34, Scada.TEXT);
        comparison("independent", 51, "A", "B");
        comparison("power", 66, String.valueOf(a.energy), String.valueOf(b.energy));
        comparison("material", 81, String.valueOf(a.feed), String.valueOf(b.feed));
        comparison("space", 96, String.valueOf(a.space), String.valueOf(b.space));
        comparison("time", 111, String.valueOf(a.time), String.valueOf(b.time));
        pair("combined", a.units() + " + " + b.units() + " = " + total, 130, Scada.INCOMING);
        int gap = Math.max(0, target - total);
        pair("remaining", gap + " / " + target, 147, gap > 0 ? Scada.WARN : Scada.TEXT);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        // ModularUI may draw once after Back, before reevaluating the enabled predicate.
        if (!open()) return;
        GuiDraw.drawRect(0, 0, 298, 167, Scada.CANVAS);
        if (replay) GuiDraw.drawRect(0, 34, 298, 89, Scada.SURFACE);
        else if (other != null) GuiDraw.drawRect(0, 48, 298, 76, Scada.SURFACE);
        else {
            GuiDraw.drawRect(0, limits ? 32 : 67, 298, limits ? 78 : 43, Scada.SURFACE);
            GuiDraw.drawRect(0, 110, 298, 1, Scada.RULE);
        }
        if (!replay && !limits && other == null) for (int i = 0; i < fields.length; i++)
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
            if (other != null) {
                line(position("A", selected), 70, Scada.TEXT);
                line(position("B", other), 89, Scada.TEXT);
            }
            line(label("limits"), 119, Scada.MUTED);
            line(label("future"), 138, Scada.WARN);
            return;
        }

        if (replay) {
            playback(profile);
            return;
        }
        LanePlan plan = LanePlan
            .size(profile.output.stackSize, profile.ticks, profile.eut, values[0], values[1], values[2], values[3]);
        if (other != null) {
            compare(profile, values[0]);
            return;
        }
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
