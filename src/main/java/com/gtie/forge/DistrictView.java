package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Reversible style audition. Only the chosen district enters the model's ordinary undo stack. */
@SideOnly(Side.CLIENT)
final class DistrictView {

    private static final double[] STOPS = { 46.5, 35.5, 24.5, 12.5 };
    private DistrictScene original, preview;
    private GalleryRenderer view;
    private int stop, heading;
    private boolean eyes, comparing;
    private final DistrictScene[] columns = new DistrictScene[3];

    private static String label(String key) {
        return I18n.format("gtie.district." + key);
    }

    boolean open() {
        return preview != null;
    }

    boolean close() {
        preview = original = null;
        java.util.Arrays.fill(columns, null);
        view = null;
        return true;
    }

    boolean show(CampusCamera camera, int district) {
        int mask = CampusFloors.bit(district);
        if (mask == 0 || (camera.layout.locked & mask) != 0) return false;
        close();
        CampusLayout layout = camera.layout;
        int level = camera.level;
        if (layout.floors.get(level).y < layout.floors.get(0).y) level = 0;
        preview = original = new DistrictScene(layout, district, level);
        stop = heading = 0;
        comparing = eyes = false;
        view = null;
        return true;
    }

    private DistrictScene candidate(CampusStyle style) {
        if (style == original.style) return original;
        if (style == preview.style) return preview;
        CampusLayout variant = new CampusLayout(original.layout, original.district, original.level, style);
        return new DistrictScene(variant, original.district, original.level);
    }

    private int column(CampusStyle style) {
        for (int i = 0; i < columns.length; i++) if (columns[i] != null && columns[i].style == style) return i;
        return -1;
    }

    boolean compare() {
        comparing = !comparing;
        if (comparing && columns[0] == null) {
            columns[0] = candidate(CampusStyle.ATRIUM);
            columns[1] = candidate(CampusStyle.BOULEVARD);
            columns[2] = candidate(CampusStyle.TERRACES);
        }
        if (comparing && preview != original && column(preview.style) < 0) columns[2] = preview;
        return true;
    }

    DistrictScene option(int slot) {
        return columns[slot];
    }

    boolean cycle(int slot) {
        CampusStyle[] all = CampusStyle.values();
        int index = columns[slot].style.code;
        do {
            index = (index + 1) % all.length;
        } while (column(all[index]) >= 0);
        columns[slot] = candidate(all[index]);
        return choose(all[index]);
    }

    boolean choose(CampusStyle style) {
        int index = column(style);
        preview = index < 0 ? candidate(style) : columns[index];
        if (index < 0 && comparing) columns[2] = preview;
        view = null;
        return true;
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        boolean primary, BooleanSupplier action) {
        BooleanSupplier visible = () -> open() && (y != 193 || x >= 206 || !comparing);
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? title.get() : "",
                    () -> visible.getAsBoolean() && enabled.getAsBoolean(),
                    () -> primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    void attach(ModularPanel panel, BooleanSupplier ready, Predicate<CampusFloors> commit) {
        button(panel, 87, 2, 49, () -> label(comparing ? "single" : "compare"), () -> true, false, this::compare);
        for (int i = 0; i < 3; i++) {
            int slot = i;
            panel.child(
                Scada
                    .button(
                        () -> open() && comparing ? columns[slot].style.symbol + " >" : "",
                        () -> open() && comparing && ready.getAsBoolean(),
                        () -> false,
                        () -> cycle(slot))
                    .pos(6 + 66 * i, 193)
                    .size(63, 17)
                    .setEnabledIf(w -> open() && comparing));
        }
        for (CampusStyle style : CampusStyle.values()) {
            button(
                panel,
                206,
                35 + 20 * style.code,
                96,
                () -> (style == preview.style ? "> " : "") + style.symbol + " " + label(style.symbol),
                () -> style != preview.style && ready.getAsBoolean(),
                false,
                () -> choose(style));
        }
        button(panel, 206, 171, 96, () -> label("cancel"), () -> true, false, this::close);
        button(
            panel,
            206,
            193,
            96,
            () -> label("use"),
            () -> preview != original && ready.getAsBoolean(),
            true,
            () -> commit.test(preview.layout.floors) && close());
        button(panel, 6, 193, 83, () -> label(eyes ? "plan" : "eyes"), () -> preview.height >= 3, false, () -> {
            eyes = !eyes;
            return true;
        });
        button(
            panel,
            92,
            193,
            64,
            () -> label("point") + " " + (stop + 1) + " >",
            () -> preview.height >= 3,
            false,
            () -> {
                stop = (stop + 1) % STOPS.length;
                eyes = true;
                return true;
            });
        button(panel, 159, 193, 43, () -> "90° >", () -> preview.height >= 3, false, () -> {
            heading = (heading + 1) % 4;
            eyes = true;
            return true;
        });
    }

    private void chart() {
        for (int i = 0; i < 3; i++) {
            DistrictScene scene = columns[i];
            int x = i * 66, color = preview == scene ? Scada.ACTION : Scada.TEXT;
            GuiDraw.drawRect(x, 0, 63, 154, Scada.SURFACE);
            GuiDraw.drawRect(x, 0, 63, 2, color);
            String name = label(scene.style.symbol);
            Scada.text(name, x + (63 - Scada.width(name)) / 2, 6, color);
            GuiDraw.drawRect(x + 7, 20, 48, 48, Scada.CANVAS);
            for (Part p : scene.parts) {
                GuiDraw.drawRect(
                    x + 7 + p.x - scene.left,
                    20 + p.z - scene.north,
                    p.width,
                    p.depth,
                    p.kind == Kind.ACCESS || p.kind == Kind.WALK ? Scada.ACTION : 0xff000000 | CampusRenderer.color(p));
            }
            Scada.text(label("rooms") + " " + scene.count, x + 3, 76, Scada.TEXT);
            Scada.text(scene.area + " " + label("area"), x + 3, 90, Scada.INCOMING);
            GuiDraw.drawRect(x + 3, 104, 57, 1, Scada.RULE);
            Scada.text(label("lanes"), x + 3, 111, Scada.MUTED);
            Scada.text(scene.approaches + " / " + scene.count, x + 3, 124, Scada.ACTION);
            Scada.text(scene.approaches == 0 ? "—" : scene.length + " m", x + 3, 138, Scada.TEXT);
        }
    }

    private void diagram() {
        GuiDraw.drawRect(26, 5, 144, 144, Scada.CANVAS);
        for (int i = 0; i < 3; i++) {
            GuiDraw.drawRect(26 + 48 * i, 5, 1, 144, Scada.RULE);
            GuiDraw.drawRect(26, 5 + 48 * i, 144, 1, Scada.RULE);
        }
        for (Part p : preview.parts) {
            int x = 26 + 3 * (p.x - preview.left), z = 5 + 3 * (p.z - preview.north);
            int w = 3 * p.width, d = 3 * p.depth;
            if (p.room()) {
                GuiDraw.drawRect(x, z, w, d, 0xff000000 | CampusRenderer.color(p));
                GuiDraw.drawRect(x + 1, z + 1, w - 2, d - 2, Scada.SURFACE);
                GuiDraw.drawRect(x + 1, z + 1, w - 2, 2, 0xff000000 | CampusRenderer.light(p));
                if (p.roomData()
                    .pinned()) Scada.text("*", x + 3, z + 3, Scada.TEXT);
            } else {
                GuiDraw.drawRect(
                    x,
                    z,
                    w,
                    d,
                    p.kind == Kind.WALK || p.kind == Kind.ACCESS ? Scada.ACTION : 0xff000000 | CampusRenderer.color(p));
            }
        }
        int y = 5 + (int) (STOPS[stop] * 3);
        GuiDraw.drawRect(97, y - 2, 5, 5, Scada.TEXT);
        GuiDraw.drawRect(98, y - 1, 3, 3, Scada.CANVAS);
        Scada.text("N", 9, 5, Scada.MUTED);
        Scada.text(preview.style.symbol, 178, 5, Scada.ACTION);
    }

    void draw() {
        if (comparing) chart();
        else if (eyes) {
            if (view == null) view = new GalleryRenderer(preview);
            view.render(24.5, STOPS[stop], heading);
        } else diagram();
        int d = preview.district;
        String name = I18n.format("gtie.model.district" + d);
        Scada.text(Scada.fit(name, 92), 202, 4, Scada.TEXT);
        Scada.text(label("rooms") + "  " + original.count + " > " + preview.count, 202, 119, Scada.TEXT);
        Scada.text(label("area") + "  " + original.area + " > " + preview.area, 202, 133, Scada.INCOMING);
        Scada.text(
            "Y " + preview.layout.floors.get(preview.level).y + "   " + label(preview.height < 3 ? "low" : "sketch"),
            1,
            159,
            Scada.WARN);
    }
}
