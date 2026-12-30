package com.gtie.forge;

import java.util.BitSet;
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

/** Detached campus or wing previews. Commit the final selection as a single model edit. */
@SideOnly(Side.CLIENT)
final class DistrictView {

    private static final double[] STOPS = { 46.5, 35.5, 24.5, 12.5 };
    private DistrictScene original, preview;
    private GalleryRenderer view;
    private CampusPreview site;
    private CampusFloors painted;
    private int stop, heading;
    private boolean eyes, comparing;

    private enum Sheet {
        PLANS,
        PAVING,
        GALLERY,
        WIRING,
        X_FIRST,
        Z_FIRST,
        DETOURS
    }

    private Sheet sheet = Sheet.PLANS;
    private int reserve = -1, obstacle = -1;
    private boolean detour;
    private DistrictInspection inspection;
    private DistrictWiring direct, shown;
    private BitSet hits = new BitSet();
    private final DistrictWiring[] alternatives = new DistrictWiring[6];
    private final DistrictScene[] compared = new DistrictScene[3];

    // Amortize the six combinations across updates. A changed column invalidates only its own pair.
    void update() {
        if (!open() || !comparing || sheet != Sheet.DETOURS) return;
        for (int i = 0; i < alternatives.length; i++) {
            if (alternatives[i] != null) continue;
            DistrictScene candidate = columns[i % 3];
            DistrictWiring route = candidate.wiring(i >= 3);
            alternatives[i] = route.intersections(reserve)
                .isEmpty() ? route : route.bypass(candidate, reserve);
            return;
        }
    }

    private boolean trays() {
        return open() && comparing && (sheet == Sheet.X_FIRST || sheet == Sheet.Z_FIRST);
    }

    private void refresh() {
        inspection = null;
        if (sheet == Sheet.DETOURS) {
            for (int i = 0; i < columns.length; i++) {
                if (compared[i] == columns[i]) continue;
                compared[i] = columns[i];
                alternatives[i] = alternatives[i + 3] = null;
            }
        }
        if (!trays()) return;
        direct = preview.wiring(sheet == Sheet.Z_FIRST);
        hits = direct.intersections(reserve);
        obstacle = hits.nextSetBit(0);
        shown = detour && obstacle >= 0 ? direct.bypass(preview, reserve) : direct;
    }

    private boolean table() {
        return open() && comparing && sheet == Sheet.DETOURS;
    }

    private boolean visiting() {
        return inspection != null && inspection.eyes && inspection.point != null;
    }

    private DistrictWiring otherBend() {
        if (!table() || inspection == null) return null;
        int slot = column(inspection.scene.style);
        return slot < 0 ? null : alternatives[slot + (inspection.original.zFirst ? 0 : 3)];
    }

    private boolean inspect(double x, double y) {
        if (inspection != null) {
            if (inspection.eyes && x >= 0 && x < 196 && y >= 0 && y < 154) return inspection.toggleInterior();
            if (x >= 148 && x < 196 && y >= 90 && y < 117) return inspection.inspectShared();
            return inspection.pick((int) Math.floor(x) - 2, (int) Math.floor(y) - 5);
        }
        if (x < 80 || x >= 194) return false;
        int row = y >= 57 && y < 70 ? 0 : y >= 125 && y < 138 ? 1 : -1;
        if (row < 0) return false;
        int col = ((int) x - 80) / 38;
        DistrictWiring after = alternatives[row * 3 + col];
        if (after == null || after.taps.isEmpty()) return false;
        choose(columns[col].style);
        inspection = new DistrictInspection(preview, after, reserve);
        return true;
    }

    boolean pick(double mouseX, double mouseY) {
        if (table()) return inspect(mouseX, mouseY);
        if (!trays() || mouseX < 2 || mouseX >= 146 || mouseY < 5 || mouseY >= 149 || direct.y < 0) return false;
        int sector = ((int) mouseY - 5) / 16 * 9 + ((int) mouseX - 2) / 16;
        reserve = reserve == sector ? -1 : sector;
        java.util.Arrays.fill(alternatives, null);
        refresh();
        return true;
    }

    private boolean bypass() {
        if (!trays() || !detour && obstacle < 0) return false;
        detour = !detour;
        shown = detour && obstacle >= 0 ? direct.bypass(preview, reserve) : direct;
        return true;
    }

    private boolean nextObstacle() {
        if (!trays() || obstacle < 0) return false;
        int next = hits.nextSetBit(obstacle + 1);
        obstacle = next < 0 ? hits.nextSetBit(0) : next;
        return true;
    }

    private final DistrictScene[] columns = new DistrictScene[3];

    CampusFloors selection() {
        return preview.layout.floors;
    }

    boolean campus() {
        return open() && preview.campus();
    }

    boolean showCampus(CampusCamera camera) {
        return start(camera.layout, 4, 0);
    }

    private boolean follows() {
        return (original.layout.floors.overrides & CampusFloors.bit(original.district)) == 0;
    }

    // Drop a manual override even when its geometry currently coincides with the base.
    boolean follow() {
        if (!open() || campus() || follows()) return false;
        preview = new DistrictScene(
            new CampusLayout(original.layout, original.district, original.level, original.layout.floors.base),
            original.district,
            original.level);
        view = null;
        comparing = false;
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.district." + key);
    }

    boolean open() {
        return preview != null;
    }

    boolean close() {
        preview = original = null;
        inspection = null;
        shown = direct = null;
        java.util.Arrays.fill(alternatives, null);
        java.util.Arrays.fill(compared, null);
        hits.clear();
        reserve = obstacle = -1;
        detour = false;
        painted = null;
        java.util.Arrays.fill(columns, null);
        view = null;
        site = null;
        return true;
    }

    boolean show(CampusCamera camera, int district) {
        int mask = CampusFloors.bit(district);
        if (mask == 0 || (camera.layout.locked & mask) != 0) return false;
        CampusLayout layout = camera.layout;
        int level = camera.level;
        if (layout.floors.get(level).y < layout.floors.get(0).y) level = 0;
        return start(layout, district, level);
    }

    private boolean start(CampusLayout layout, int district, int level) {
        close();
        preview = original = new DistrictScene(layout, district, level);
        painted = layout.floors;
        stop = heading = 0;
        comparing = eyes = false;
        view = null;
        site = null;
        return true;
    }

    boolean paint() {
        if (!campus() || original.layout.locked == 255) return false;
        int locked = original.layout.locked;
        int current = painted.commonPalette(locked);
        painted = painted.paint(current == 4 ? 1 : (current + 1) % 4, locked);
        for (int i = 0; i < columns.length; i++) {
            if (columns[i] != null) columns[i] = candidate(columns[i].style);
        }
        return choose(preview.style);
    }

    private DistrictScene candidate(CampusStyle style) {
        if (campus()) {
            CampusFloors choice = painted.preset(style, original.layout.locked);
            if (choice.sameDesign(original.layout.floors)) return original;
            return new DistrictScene(new CampusLayout(original.layout, 4, 0, choice), 4, 0);
        }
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
        inspection = null;
        comparing = !comparing;
        sheet = Sheet.PLANS;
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
        refresh();
        view = null;
        site = null;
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

    private void inspectButton(ModularPanel panel, int x, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier action) {
        BooleanSupplier visible = () -> table() && inspection != null;
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? text.get() : "",
                    () -> visible.getAsBoolean() && enabled.getAsBoolean(),
                    () -> false,
                    () -> visible.getAsBoolean() && action.getAsBoolean())
                .pos(x, 193)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    void attach(ModularPanel panel, BooleanSupplier ready, Predicate<CampusFloors> commit) {
        inspectButton(
            panel,
            6,
            83,
            () -> label(inspection.eyes ? "plan" : "eyes"),
            () -> inspection.visibleRoom() != null && inspection.visibleRoom().room.height >= 3,
            () -> inspection.switchView());
        inspectButton(
            panel,
            92,
            64,
            () -> inspection.point == null ? label(inspection.free ? "hold" : "clear") + " " + CampusPlan.label(reserve)
                : inspection.eyes ? "90° >" : label("nextCell"),
            () -> inspection.point == null ? reserve >= 0 : inspection.eyes ? !inspection.entry : inspection.shared(),
            () -> inspection.point == null ? inspection.release()
                : inspection.eyes ? inspection.turn() : inspection.nextPoint());
        inspectButton(
            panel,
            159,
            43,
            () -> inspection.eyes && inspection.point == null ? "90° >" : label("nextRoom"),
            () -> inspection.point != null ? inspection.point.rooms.size() > 1
                : inspection.eyes ? !inspection.entry : inspection.original.taps.size() > 1,
            () -> inspection.point != null ? inspection.cycleUser()
                : inspection.eyes ? inspection.turn() : inspection.nextRoom());
        panel.child(
            Scada
                .button(
                    () -> inspection == null ? "" : inspection.stepLabel(),
                    () -> inspection != null && inspection.canStep(),
                    () -> false,
                    () -> inspection != null && inspection.step())
                .pos(6, 173)
                .size(85, 17)
                .setEnabledIf(w -> table() && inspection != null));
        panel.child(
            Scada
                .button(
                    () -> inspection == null ? ""
                        : visiting() ? label("followTap") : inspection.original.zFirst ? "X > Z" : "Z > X",
                    () -> visiting() || otherBend() != null,
                    () -> false,
                    () -> inspection != null && (visiting() ? inspection.follow() : inspection.changeBend(otherBend())))
                .pos(93, 173)
                .size(41, 17)
                .setEnabledIf(w -> table() && inspection != null));
        panel.child(
            Scada
                .button(
                    () -> open() ? label("inherit") + " " + original.layout.floors.base.symbol : "",
                    () -> open() && !campus() && !follows() && ready.getAsBoolean(),
                    () -> false,
                    this::follow)
                .pos(206, 19)
                .size(96, 15)
                .setEnabledIf(w -> open() && !campus() && !follows()));
        panel.child(
            Scada
                .button(
                    () -> campus() ? label("palette" + painted.commonPalette(original.layout.locked)) + " >" : "",
                    () -> campus() && original.layout.locked != 255 && ready.getAsBoolean(),
                    () -> false,
                    this::paint)
                .pos(206, 19)
                .size(96, 15)
                .setEnabledIf(w -> campus()));
        panel.child(
            Scada
                .button(
                    () -> label(detour ? "direct" : "bypass"),
                    () -> trays() && (detour || obstacle >= 0),
                    () -> false,
                    this::bypass)
                .pos(6, 173)
                .size(62, 17)
                .setEnabledIf(w -> trays()));
        panel.child(
            Scada
                .button(
                    () -> label("nextHit"),
                    () -> trays() && hits.cardinality() > 1,
                    () -> false,
                    this::nextObstacle)
                .pos(70, 173)
                .size(64, 17)
                .setEnabledIf(w -> trays()));
        panel.child(Scada.button(this::nextSheet, () -> open() && comparing, () -> false, () -> {
            if (inspection != null) {
                inspection = null;
                return true;
            }
            Sheet[] pages = Sheet.values();
            boolean end = sheet == Sheet.PAVING && !campus() || sheet == Sheet.Z_FIRST && reserve < 0;
            sheet = end ? Sheet.PLANS : pages[(sheet.ordinal() + 1) % pages.length];
            refresh();
            return true;
        })
            .pos(136, 173)
            .size(66, 17)
            .setEnabledIf(w -> open() && comparing));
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
                    .setEnabledIf(w -> open() && comparing && inspection == null));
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
            () -> commit.test(selection()) && close());
        button(
            panel,
            6,
            193,
            83,
            () -> eyes && campus() ? "3D" : label(eyes ? "plan" : "eyes"),
            () -> preview.height >= 3,
            false,
            () -> {
                eyes = !eyes;
                return true;
            });
        button(
            panel,
            92,
            193,
            64,
            () -> campus() ? label("view" + stop) + " >" : label("point") + " " + (stop + 1) + " >",
            () -> preview.height >= 3,
            false,
            () -> {
                stop = campus() ? overview().next(stop) : (stop + 1) % STOPS.length;
                if (campus()) heading = 0;
                eyes = true;
                return true;
            });
        button(
            panel,
            159,
            193,
            43,
            () -> "90° >",
            () -> campus() ? !eyes || stop != 0 && stop != CampusPreview.POOLS : preview.height >= 3,
            false,
            () -> {
                if (campus() && !eyes) {
                    overview().turn();
                    return true;
                }
                heading = (heading + 1) % 4;
                eyes = true;
                return true;
            });
    }

    private static void number(int right, int y, String value, int color) {
        Scada.text(value, right - Scada.width(value), y, color);
    }

    private String nextSheet() {
        if (inspection != null) return label("table");
        if (sheet == Sheet.PLANS) return label("paving");
        if (sheet == Sheet.PAVING && campus()) return I18n.format("gtie.model.walk");
        if (sheet == Sheet.GALLERY) return label("trays");
        if (sheet == Sheet.WIRING) return "X > Z";
        if (sheet == Sheet.X_FIRST) return "Z > X";
        if (sheet == Sheet.Z_FIRST && reserve >= 0) return label("bypass") + " " + CampusPlan.label(reserve);
        return label("shapes");
    }

    private void drawGallery() {
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        Scada.text("E6 > " + I18n.format("gtie.model.foundry"), 3, 5, Scada.TEXT);
        for (int row = 0; row < 2; row++) {
            int y = 22 + row * 66;
            GuiDraw.drawRect(3, y - 4, 190, 1, Scada.RULE);
            Scada.text(I18n.format(row == 0 ? "gtie.model.shortWay" : "gtie.model.roundWay"), 3, y, Scada.TEXT);
            Scada.text(label("toEntry"), 3, y + 15, Scada.MUTED);
            Scada.text(label("unseen"), 3, y + 30, Scada.WARN);
            Scada.text(label("firstStop"), 3, y + 45, Scada.BLOCKED);
            for (int i = 0; i < columns.length; i++) {
                DistrictScene scene = columns[i];
                int right = 116 + 38 * i, color = scene == preview ? Scada.ACTION : Scada.TEXT;
                DistrictScene.WalkSummary walk = scene.walk(row != 0);
                number(right, y, scene.style.symbol, color);
                number(right, y + 15, walk.distance < 0 ? "—" : walk.distance + " m", color);
                number(right, y + 30, Integer.toString(walk.unseen), walk.unseen == 0 ? Scada.MUTED : Scada.WARN);
                number(right, y + 45, CampusPlan.label(walk.sector), walk.stop < 0 ? Scada.MUTED : Scada.BLOCKED);
            }
        }
    }

    private void drawWiring() {
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        Scada.text(label("trays"), 3, 4, Scada.TEXT);
        Scada.text(label("served"), 3, 18, Scada.MUTED);
        Scada.text(label("longest"), 3, 32, Scada.MUTED);
        for (int i = 0; i < columns.length; i++) {
            DistrictScene scene = columns[i];
            DistrictWiring w = scene.wiring(false);
            int right = 116 + 38 * i, color = scene == preview ? Scada.ACTION : Scada.TEXT;
            GuiDraw.drawRect(right - 33, 0, 34, 2, color);
            number(right, 4, scene.style.symbol, color);
            number(right, 18, w.outlets.cardinality() + "/" + scene.count, w.isolated.isEmpty() ? color : Scada.WARN);
            number(right, 32, w.longest == 0 ? "—" : w.longest + " m", Scada.MUTED);
        }
        for (int row = 0; row < 2; row++) {
            int y = 51 + row * 52;
            GuiDraw.drawRect(3, y - 6, 190, 1, Scada.RULE);
            Scada.text(row == 0 ? "X > Z" : "Z > X", 3, y, Scada.TEXT);
            Scada.text(label("obstacles"), 3, y + 15, Scada.BLOCKED);
            Scada.text(label("unseen"), 3, y + 30, Scada.WARN);
            for (int i = 0; i < columns.length; i++) {
                DistrictScene scene = columns[i];
                DistrictWiring w = scene.wiring(row != 0);
                int right = 116 + 38 * i, color = scene == preview ? Scada.ACTION : Scada.TEXT;
                boolean routed = !w.path.isEmpty();
                number(right, y, routed ? w.path.cardinality() + " m" : "—", color);
                number(
                    right,
                    y + 15,
                    routed ? Integer.toString(w.blocked.cardinality()) : "—",
                    w.blocked.isEmpty() ? Scada.MUTED : Scada.BLOCKED);
                number(right, y + 30, routed ? Integer.toString(w.unseen.cardinality()) : "—", Scada.WARN);
            }
        }
    }

    private static void dots(java.util.BitSet cells, int color) {
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1)) {
            GuiDraw.drawRect(1 + i % DistrictWiring.SIDE, 4 + i / DistrictWiring.SIDE, 3, 3, color);
        }
    }

    private static void outline(int i, int color) {
        int x = 2 + i % 9 * 16, z = 5 + i / 9 * 16;
        GuiDraw.drawRect(x, z, 16, 1, color);
        GuiDraw.drawRect(x, z, 1, 16, color);
        GuiDraw.drawRect(x, z + 15, 16, 1, color);
        GuiDraw.drawRect(x + 15, z, 1, 16, color);
    }

    static void drawMap(DistrictScene preview, DistrictWiring wire, int reserve, boolean highlight) {
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        GuiDraw.drawRect(2, 5, 144, 144, Scada.CANVAS);
        for (Part p : preview.parts) {
            if (p.room() && p.bay != null) GuiDraw.drawRect(2 + p.x, 5 + p.z, p.width, p.depth, Scada.RULE);
        }
        for (int n = 48; n < 144; n += 48) {
            GuiDraw.drawRect(2 + n, 5, 1, 144, Scada.SURFACE);
            GuiDraw.drawRect(2, 5 + n, 144, 1, Scada.SURFACE);
        }
        for (DistrictWiring.Stroke s : wire.strokes)
            GuiDraw.drawRect(2 + s.x, 5 + s.z, s.width, s.depth, highlight ? Scada.RULE : Scada.INCOMING);
        dots(wire.outlets, highlight ? Scada.MUTED : Scada.ACTION);
        dots(wire.sources, Scada.TEXT);
        dots(wire.isolated, Scada.BLOCKED);
        for (int i = wire.conflicts.nextSetBit(0); i >= 0; i = wire.conflicts.nextSetBit(i + 1))
            outline(i, Scada.BLOCKED);
        if (reserve >= 0) outline(reserve, Scada.WARN);
    }

    private void drawTrays() {
        DistrictWiring wire = shown;
        drawMap(preview, wire, reserve, false);
        if (obstacle >= 0) {
            int x = 2 + obstacle % 144, z = 5 + obstacle / 144;
            GuiDraw.drawRect(x - 2, z, 5, 1, Scada.TEXT);
            GuiDraw.drawRect(x, z - 2, 1, 5, Scada.TEXT);
            GuiDraw.drawRect(x, z, 1, 1, Scada.BLOCKED);
        }
        number(193, 5, preview.style.symbol + "  " + (wire.zFirst ? "Z > X" : "X > Z"), Scada.TEXT);
        number(193, 18, wire.path.isEmpty() ? "—" : wire.path.cardinality() + " m", Scada.INCOMING);
        boolean lost = !wire.outlets.equals(direct.outlets);
        if (detour) {
            int delta = wire.path.cardinality() - direct.path.cardinality();
            number(
                193,
                31,
                lost ? label("lost") : (delta > 0 ? "+" : "") + delta + " m",
                lost ? Scada.BLOCKED : Scada.GOOD);
        }
        number(
            193,
            45,
            wire.outlets.cardinality() + "/" + preview.count,
            wire.isolated.isEmpty() ? Scada.ACTION : Scada.BLOCKED);
        number(193, 60, label("shaft"), Scada.TEXT);
        number(193, 73, label("tap"), Scada.ACTION);
        number(193, 86, label("conflict"), Scada.BLOCKED);
        number(193, 99, Integer.toString(hits.cardinality()), hits.isEmpty() ? Scada.MUTED : Scada.BLOCKED);
        number(193, 118, label("unseenShort"), Scada.WARN);
        number(193, 132, wire.path.isEmpty() ? "—" : Integer.toString(wire.unseen.cardinality()), Scada.WARN);

        GuiDraw.drawRect(200, 114, 96, 40, Scada.SURFACE);
        Scada.text(wire.y < 0 ? label("noShelf") : "Y " + wire.y + " " + label("draft"), 202, 114, Scada.WARN);
        Scada
            .text(reserve < 0 ? label("pick") : label("clear") + " " + CampusPlan.label(reserve), 202, 124, Scada.TEXT);
        if (obstacle >= 0) {
            CampusPlan plan = preview.layout.plan;
            Scada.text(
                CampusPlan.label(DistrictWiring.sector(obstacle)) + " X " + (plan.west + obstacle % 144),
                202,
                136,
                Scada.BLOCKED);
            Scada.text("     Z " + (plan.north + obstacle / 144), 202, 144, Scada.BLOCKED);
        }
    }

    private void drawDetours() {
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        Scada.text(label("bypass") + " " + CampusPlan.label(reserve), 3, 4, Scada.WARN);
        for (int col = 0; col < 3; col++) {
            number(116 + 38 * col, 4, columns[col].style.symbol, columns[col] == preview ? Scada.ACTION : Scada.TEXT);
        }
        for (int row = 0; row < 2; row++) {
            int y = 20 + row * 68;
            GuiDraw.drawRect(3, y - 4, 190, 1, Scada.RULE);
            Scada.text((row == 0 ? "X > Z" : "Z > X") + "  " + label("direct"), 3, y, Scada.MUTED);
            Scada.text(label("bypass"), 3, y + 13, Scada.INCOMING);
            Scada.text("+/- m", 3, y + 26, Scada.TEXT);
            Scada.text(label("served"), 3, y + 39, Scada.ACTION);
            Scada.text(label("unseen"), 3, y + 52, Scada.WARN);
            for (int col = 0; col < 3; col++) {
                DistrictWiring after = alternatives[row * 3 + col];
                int right = 116 + 38 * col;
                if (after == null) {
                    number(right, y, "...", Scada.MUTED);
                    continue;
                }
                DistrictScene choice = columns[col];
                DistrictWiring before = choice.wiring(row != 0);
                int length = after.path.cardinality(), start = before.path.cardinality(), delta = length - start;
                boolean lost = !before.outlets.equals(after.outlets);
                number(right, y, start == 0 ? "—" : start + " m", Scada.MUTED);
                number(right, y + 13, length == 0 ? "—" : length + " m", Scada.INCOMING);
                number(
                    right,
                    y + 26,
                    lost || start == 0 ? "—" : (delta > 0 ? "+" : "") + delta,
                    lost ? Scada.BLOCKED : Scada.TEXT);
                if (!after.taps.isEmpty()) {
                    GuiDraw.drawRect(right - 36, y + 37, 37, 13, Scada.RULE);
                    GuiDraw.drawRect(right - 36, y + 49, 37, 1, after.losses.isEmpty() ? Scada.ACTION : Scada.BLOCKED);
                }
                number(
                    right,
                    y + 39,
                    after.outlets.cardinality() + "/" + choice.count,
                    after.isolated.isEmpty() ? Scada.ACTION : Scada.BLOCKED);
                number(right, y + 52, length == 0 ? "—" : Integer.toString(after.unseen.cardinality()), Scada.WARN);
            }
        }
    }

    private void drawPaving() {
        GuiDraw.drawRect(0, 0, 196, 154, Scada.SURFACE);
        Scada.text(label("paving"), 3, 4, Scada.TEXT);
        Scada.text(label("rooms"), 3, 19, Scada.MUTED);
        Scada.text(label("paths"), 3, 32, Scada.MUTED);
        Scada.text(label("surface"), 3, 45, Scada.TEXT);
        Scada.text(label("difference"), 3, 58, Scada.INCOMING);
        GuiDraw.drawRect(3, 73, 190, 1, Scada.RULE);
        Scada.text(label("sampling") + "   Y " + original.layout.floors.get(original.level).y, 3, 78, Scada.TEXT);
        Scada.text(label("present"), 3, 93, Scada.ACTION);
        Scada.text(label("air"), 3, 107, Scada.TEXT);
        Scada.text(label("obstacles"), 3, 121, Scada.BLOCKED);
        Scada.text(label("unseen"), 3, 135, Scada.WARN);
        int baseline = original.footprint().total;
        for (int i = 0; i < columns.length; i++) {
            DistrictScene scene = columns[i];
            DistrictScene.Footprint p = scene.footprint();
            int right = 116 + 38 * i, change = p.total - baseline;
            int color = preview == scene ? Scada.ACTION : Scada.TEXT;
            GuiDraw.drawRect(right - 33, 0, 34, 2, color);
            number(right, 4, scene.style.symbol, color);
            number(right, 19, Integer.toString(p.rooms), Scada.MUTED);
            number(right, 32, Integer.toString(p.total - p.rooms), Scada.MUTED);
            number(right, 45, Integer.toString(p.total), color);
            number(right, 58, (change > 0 ? "+" : "") + change, Scada.INCOMING);
            boolean sampled = p.unseen() < p.total;
            number(right, 93, sampled ? Integer.toString(p.existing) : "—", Scada.ACTION);
            number(right, 107, sampled ? Integer.toString(p.air) : "—", Scada.TEXT);
            number(
                right,
                121,
                sampled ? Integer.toString(p.blocked) : "—",
                p.blocked > 0 ? Scada.BLOCKED : Scada.MUTED);
            number(right, 135, Integer.toString(p.unseen()), Scada.WARN);
        }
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
            int scale = scene.campus() ? 3 : 1;
            for (Part p : scene.parts) {
                GuiDraw.drawRect(
                    x + 7 + (p.x - scene.left) / scale,
                    20 + (p.z - scene.north) / scale,
                    Math.max(1, p.width / scale),
                    Math.max(1, p.depth / scale),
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

    private CampusPreview overview() {
        if (site == null) site = new CampusPreview(original.layout, preview.layout.floors);
        return site;
    }

    void draw(CampusRenderer renderer, int x, int y) {
        if (table() && inspection != null) {
            inspection.draw();
            return;
        }
        if (table()) drawDetours();
        else if (comparing && sheet == Sheet.WIRING) drawWiring();
        else if (trays()) {
            drawTrays();
            return;
        } else if (comparing && sheet == Sheet.GALLERY) drawGallery();
        else if (comparing && sheet == Sheet.PAVING) drawPaving();
        else if (comparing) chart();
        else if (campus()) {
            CampusPreview current = overview();
            if (!current.available(stop)) {
                stop = 0;
                heading = 0;
            }
            current.draw(renderer, x, y, eyes ? stop : -1, heading);
        } else if (eyes) {
            if (view == null) view = new GalleryRenderer(preview);
            view.render(24.5, STOPS[stop], heading);
        } else diagram();
        int d = preview.district;
        int fixed = preview.layout.locked | preview.layout.floors.overrides;
        if (!campus() && follows()) {
            Scada.text(Scada.fit(I18n.format("gtie.model.district" + d), 92), 202, 4, Scada.TEXT);
        }
        if (campus() && eyes && !comparing && stop == CampusPreview.GREENHOUSE) {
            Scada.text(label("view6"), 202, 119, Scada.TEXT);
            CampusFloors levels = preview.layout.floors;
            Scada.text(Scada.fit(levels.get(levels.at(site.elevation(stop))).name, 92), 202, 133, Scada.INCOMING);
        } else {
            Scada.text(label("rooms") + "  " + original.count + " > " + preview.count, 202, 119, Scada.TEXT);
            Scada.text(label("area") + "  " + original.area + " > " + preview.area, 202, 133, Scada.INCOMING);
        }
        if (comparing && (sheet == Sheet.WIRING || sheet == Sheet.DETOURS)) {
            if (table()) {
                for (DistrictWiring route : alternatives) {
                    if (route != null && !route.taps.isEmpty()) {
                        Scada.text(label("inspectTaps"), 1, 154, Scada.INCOMING);
                        Scada.text(label("traysOnly"), 1, 163, Scada.WARN);
                        return;
                    }
                }
            }
            int shelf = preview.wiring(false).y;
            Scada.text(shelf < 0 ? label("noShelf") : "Y " + shelf + "  " + label("traysOnly"), 1, 159, Scada.WARN);
            return;
        }
        Scada.text(
            "Y " + (campus() && eyes && !comparing ? site.elevation(stop) : preview.layout.floors.get(preview.level).y)
                + (comparing ? " " : "   ")
                + label(preview.height < 3 ? "low" : "sketch")
                + (campus() && !comparing ? "   " + label("linked") + " " + (8 - Integer.bitCount(fixed)) + "/8" : ""),
            1,
            159,
            Scada.WARN);
    }
}
