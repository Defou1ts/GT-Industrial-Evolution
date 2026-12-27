package com.gtie.forge;

import java.util.function.IntConsumer;
import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.CampusFloors.Floor;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Edits stay in the window until the server accepts the scan and levels together. */
@SideOnly(Side.CLIENT)
final class CampusFloorView {

    private final CampusSync sync;
    private final IntConsumer jump;
    private final TextFieldWidget name = new TextFieldWidget().setMaxLength(PlatformBook.LIMIT)
        .setPattern(Pattern.compile("[\\p{L}\\p{Nd} _-]*"))
        .value(new StringValue(""));
    private CampusFloors draft;
    private int index, base, height, cursor;
    private boolean open;

    CampusFloorView(CampusSync sync, IntConsumer jump) {
        this.sync = sync;
        this.jump = jump;
    }

    private static String label(String key) {
        return I18n.format("gtie.campus." + key);
    }

    CampusFloors levels() {
        return draft == null ? sync.plan().floors : draft;
    }

    void apply(CampusFloors levels) {
        draft = levels;
    }

    boolean changed() {
        return draft != null;
    }

    boolean open() {
        return open && sync.plan() != null;
    }

    boolean show(int y) {
        if (open) {
            open = false;
            return true;
        }
        cursor = y;
        int at = levels().at(y);
        open = true;
        return choose(at >= 0 ? at : Math.min(levels().size(), CampusFloors.LIMIT - 1));
    }

    private boolean choose(int slot) {
        index = slot;
        Floor f = levels().get(slot);
        base = f == null ? cursor : f.y;
        height = f == null ? 1 : f.height;
        String text = f == null ? "" : f.name;
        name.getStringValue()
            .setStringValue(text);
        name.setText(text);
        return true;
    }

    private CampusFloors candidate() {
        return levels().edit(
            index,
            name.getText()
                .trim(),
            base,
            height);
    }

    private boolean go(boolean apply) {
        if (apply) {
            CampusFloors value = candidate();
            if (value == null || !sync.ready()) return false;
            draft = value;
        }
        Floor floor = levels().get(index);
        if (floor == null) return false;
        jump.accept(floor.y);
        open = false;
        return true;
    }

    private boolean adjust(boolean size, int delta) {
        if (size) height += delta;
        else base += delta;
        return true;
    }

    private boolean allowed(boolean size, int delta) {
        return (size ? height + delta > 0 && height + delta <= CampusFloors.MAX_HEIGHT : base + delta >= 0)
            && base + height + delta <= 256;
    }

    private static String band(Floor f) {
        return "Y " + f.y + " … " + f.top();
    }

    void attach(ModularPanel panel) {
        for (int i = 0; i < CampusFloors.LIMIT; i++) {
            int slot = i;
            panel.child(Scada.button(() -> {
                Floor f = levels().get(slot);
                return f == null ? "+ " + label("newFloor") : Scada.fit(f.name, 88) + "   " + band(f);
            }, () -> true, () -> false, () -> choose(slot))
                .pos(12, 39 + i * 19)
                .size(165, 17)
                .setEnabledIf(w -> open() && (slot < levels().size() || slot == levels().size() && sync.ready())));
        }
        panel.child(
            name.pos(186, 39)
                .size(114, 18)
                .setEnabledIf(w -> open() && sync.ready()));
        for (boolean size : new boolean[] { false, true }) for (int delta : new int[] { -1, 1 }) {
            panel.child(
                Scada
                    .button(
                        () -> delta < 0 ? "-" : "+",
                        () -> allowed(size, delta),
                        () -> false,
                        () -> adjust(size, delta))
                    .pos(delta < 0 ? 186 : 274, size ? 113 : 78)
                    .size(26, 18)
                    .setEnabledIf(w -> open() && sync.ready()));
        }
        panel.child(
            Scada.button(() -> label("apply"), () -> candidate() != null, () -> true, () -> go(true))
                .pos(186, 149)
                .size(114, 18)
                .setEnabledIf(w -> open() && sync.ready()));
        panel.child(
            Scada.button(() -> label("jump"), () -> levels().get(index) != null, () -> false, () -> go(false))
                .pos(186, 172)
                .size(114, 18)
                .setEnabledIf(w -> open() && levels().get(index) != null));
    }

    private static void center(String text, int y, int color) {
        Scada.text(text, 243 - Scada.width(text) / 2, y, color);
    }

    void draw() {
        Scada.text(label("floors") + "   " + levels().size() + " / " + CampusFloors.LIMIT, 12, 5, Scada.TEXT);
        GuiDraw.drawRect(6, 21 + index * 19, 3, 15, Scada.ACTION);
        Floor f = levels().get(index);
        if (sync.ready()) {
            center(label("floorName"), 5, Scada.TEXT);
            center(label("base"), 47, Scada.MUTED);
            center("Y " + base, 64, Scada.TEXT);
            center(label("height"), 82, Scada.MUTED);
            center(String.valueOf(height), 99, Scada.TEXT);
            if (candidate() == null) center(
                !PlatformBook.valid(
                    name.getText()
                        .trim()) ? label("invalid")
                            : levels().rooms.pinned(index) ? I18n.format("gtie.model.floorPin") : label("overlapFloor"),
                117,
                Scada.WARN);
            else center("Y " + base + " … " + (base + height - 1), 117, Scada.ACTION);
            Scada.text(label("floorSave"), 8, 181, Scada.MUTED);
        } else if (f != null) {
            center(Scada.fit(f.name, 110), 30, Scada.TEXT);
            center(band(f), 50, Scada.ACTION);
        }
    }
}
