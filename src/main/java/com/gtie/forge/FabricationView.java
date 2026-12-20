package com.gtie.forge;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class FabricationView {

    private static final int INK = 0xff192936;

    private FabricationView() {}

    private static String stack(ItemStack item) {
        if (item == null) return "–";
        return item.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private static final class Editor {

        private static final Pattern DIGITS = Pattern.compile("[0-9]{1,2}");
        private final TextFieldWidget[] fields = new TextFieldWidget[2];
        private FabricationPlan route, order;
        private int bend = -1, wire = -1;

        Editor(FabricationPlan plan) {
            route = order = plan;
        }

        void choose(FabricationPlan next, int bendCount, int wireCount) {
            route = next;
            bend = wire = -1;
            order = null;
            if (route.includes(0)) set(0, bendCount);
            if (route.includes(1)) set(1, wireCount);
        }

        private void set(int lane, int count) {
            String text = Integer.toString(count);
            fields[lane].getStringValue()
                .setStringValue(text);
            fields[lane].setText(text);
        }

        private int count(int lane) {
            if (!route.includes(lane)) return 0;
            String text = fields[lane].getText();
            return DIGITS.matcher(text)
                .matches() ? Integer.parseInt(text) : 0;
        }

        private int limit(int lane) {
            return route.maximum(lane, fields[1 - lane] == null ? 1 : count(1 - lane));
        }

        FabricationPlan order() {
            if (!route.section()) return route;
            int a = count(0), b = count(1);
            if (a != bend || b != wire) {
                bend = a;
                wire = b;
                order = route.select(bend, wire);
            }
            return order;
        }

        String amount(int lane, boolean input) {
            FabricationPlan current = order();
            if (current == null) return "–";
            Lane row = current.lanes[lane];
            return stack(input ? row.feed : row.forecast);
        }

        String balance(int lane) {
            FabricationPlan current = order();
            if (current == null) return "";
            ItemStack spare = current.remaining(lane, true);
            Lane row = current.lanes[lane];
            return I18n.format(
                "gtie.pair.balance",
                current.slot(lane) + 1,
                spare == null ? 0 : spare.stackSize,
                (long) row.cycles * row.rate * row.ticks);
        }

        void controls(ModularPanel panel, int lane, int y) {
            panel.child(TerminalView.label(IKey.lang("gtie.pair.cycles"), 11, y + 4, 38, INK));
            fields[lane] = new TextFieldWidget().setMaxLength(2)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(Integer.toString(route.shared() ? 1 : route.lanes[lane].cycles)));
            panel.child(
                fields[lane].pos(50, y)
                    .size(25, 17));
            panel.child(TerminalView.label(IKey.dynamic(() -> "/ " + limit(lane)), 78, y + 4, 25, INK));
            panel.child(
                new ButtonWidget<>().pos(104, y)
                    .size(24, 17)
                    .overlay(IKey.str("§01/2"))
                    .onMousePressed(button -> {
                        if (button != 0 || limit(lane) < 2) return false;
                        set(lane, limit(lane) / 2);
                        return true;
                    }));
            panel.child(
                new ButtonWidget<>().pos(130, y)
                    .size(28, 17)
                    .overlay(IKey.lang("gtie.pair.max"))
                    .onMousePressed(button -> {
                        if (button != 0 || limit(lane) < 1) return false;
                        set(lane, limit(lane));
                        return true;
                    }));
            panel.child(TerminalView.label(IKey.dynamic(() -> balance(lane)), 162, y + 4, 135, INK));
        }
    }

    private static void presets(ModularPanel panel, FabricationPlan plan, FabricationPreset preset, Editor editor,
        FabricationUI.Sync sync) {
        if (preset == FabricationPreset.INVALID) {
            panel.child(TerminalView.label(IKey.lang("gtie.preset.invalid"), 9, 190, 290, INK));
            return;
        }
        panel.child(
            new ButtonWidget<>().pos(8, 186)
                .size(143, 19)
                .overlay(IKey.lang(preset == FabricationPreset.EMPTY ? "gtie.preset.save" : "gtie.preset.replace"))
                .onMousePressed(button -> {
                    FabricationPlan order = editor.order();
                    return button == 0 && order != null && sync.submit(editor.route != plan, order, true);
                }));
        FabricationPlan route = preset.route(plan);
        if (route == null) {
            panel.child(
                TerminalView.label(
                    IKey.lang(preset == FabricationPreset.EMPTY ? "gtie.preset.empty" : "gtie.preset.blocked"),
                    158,
                    191,
                    141,
                    INK));
            return;
        }
        panel.child(
            new ButtonWidget<>().pos(157, 186)
                .size(143, 19)
                .overlay(IKey.lang("gtie.preset.apply", preset.bend, preset.wire))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    editor.choose(route, preset.bend, preset.wire);
                    return true;
                }));
    }

    static void populate(ModularPanel panel, FabricationPlan plan, FabricationPreset preset, FabricationUI.Sync sync) {
        panel.child(ButtonWidget.panelCloseButton());
        if (plan == null) return;
        boolean single = plan.single >= 0;
        int buttons = single ? 97 : 162;
        panel.child(
            TerminalView.label(
                plan.shared() ? IKey.lang("gtie.pair.shared", plan.slot(0) + 1, plan.remaining(0, false).stackSize)
                    : IKey.lang(
                        single ? "gtie.pair.single" : plan.section() ? "gtie.pair.section" : "gtie.pair.title",
                        plan.pos.x,
                        plan.pos.y,
                        plan.pos.z),
                9,
                8,
                275,
                INK));
        Editor editor = new Editor(plan);
        if (plan.alternate != null) panel.child(
            new ButtonWidget<>().pos(8, buttons)
                .size(98, 19)
                .overlay(IKey.lang(single ? "gtie.pair.source" : "gtie.pair.swap"))
                .onMousePressed(button -> {
                    if (button != 0) return false;
                    FabricationPlan next = editor.route == plan ? plan.alternate : plan;
                    editor.choose(next, next.lanes[0].cycles, next.lanes[1].cycles);
                    return true;
                }));
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            int index = i;
            Lane lane = plan.lanes[i];
            int y = single ? 23 : 23 + i * 65;
            // ModularUI draws widget backgrounds before this rectangle. Leave the input strip clear.
            panel.child(
                new Rectangle().color(0xff0c1c25)
                    .asWidget()
                    .pos(6, y)
                    .size(296, plan.section() ? 36 : 62));
            panel.child(
                TerminalView.label(
                    IKey.lang(i == 0 ? "gtie.pair.bend" : "gtie.pair.wire", lane.selector),
                    11,
                    y + 5,
                    155,
                    0xff71e7ef));
            if (lane.feed != null) panel.child(TerminalView.label(IKey.dynamic(() -> {
                Lane current = editor.route.lanes[index];
                return I18n.format("gtie.pair.cost", current.rate, current.ticks);
            }), 166, y + 5, 130, 0xff71e7ef));
            panel
                .child(TerminalView.label(IKey.dynamic(() -> editor.amount(index, true)), 11, y + 24, 128, 0xffe1edf3));
            panel.child(TerminalView.label(IKey.str("→"), 145, y + 24, 12, 0xffe1edf3));
            panel.child(
                TerminalView.label(IKey.dynamic(() -> editor.amount(index, false)), 160, y + 24, 137, 0xffe1edf3));
            if (plan.section()) editor.controls(panel, index, y + 39);
            else panel.child(
                TerminalView
                    .label(IKey.lang("gtie.pair.return", i + 3, stack(lane.finished)), 11, y + 43, 285, 0xff9debab));
        }
        panel.child(
            new ButtonWidget<>().pos(plan.alternate == null ? 8 : 110, buttons)
                .size(plan.alternate == null ? 292 : 190, 19)
                .overlay(plan.section() ? IKey.dynamic(() -> {
                    FabricationPlan order = editor.order();
                    return order == null ? I18n.format("gtie.pair.invalid")
                        : I18n.format("gtie.pair.feed", order.inputs());
                }) : IKey.lang("gtie.pair.confirm", plan.returns(), plan.inputs()))
                .onMousePressed(button -> {
                    FabricationPlan order = editor.order();
                    return button == 0 && order != null && sync.submit(editor.route != plan, order, false);
                }));
        if (plan.section() && !single) presets(panel, plan, preset, editor, sync);
    }
}
