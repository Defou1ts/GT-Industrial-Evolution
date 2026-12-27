package com.gtie.forge;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.CampusCamera.Mode;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Change;
import com.gtie.forge.CampusRooms.Room;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One transient concept at a time. Only Apply copies the proposal back into the map draft. */
@SideOnly(Side.CLIENT)
final class CampusModelView extends Widget<CampusModelView> implements Interactable {

    private final CampusView map;
    private final Survey page;
    private final PlatformSync platform;
    private final CampusSync sync;
    private final CampusFloorView floors;
    private final CampusRenderer renderer = new CampusRenderer();
    private final Deque<CampusFloors> undo = new ArrayDeque<>();
    private CampusCamera camera;
    private int originalSector;
    private boolean editing, arranging;
    private String warning;
    private boolean pressed, dragged;
    private double anchorX, anchorY, startX, startY;

    CampusModelView(CampusView map, Survey page, PlatformSync platform, CampusSync sync, CampusFloorView floors) {
        this.map = map;
        this.page = page;
        this.platform = platform;
        this.sync = sync;
        this.floors = floors;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String key(Enum<?> value) {
        return value.name()
            .toLowerCase(Locale.ROOT);
    }

    boolean open() {
        return camera != null;
    }

    String title() {
        return Scada.fit(label("title") + " " + camera.layout.rooms + " " + label("rooms"), 78);
    }

    // The first user-defined level is the working floor. Suggested bands stop at the world limits.
    static CampusFloors proposal(int main, String[] names) {
        CampusFloors result = CampusFloors.EMPTY;
        int[] offsets = { 0, 12, 20, -8, -16 }, heights = { 12, 8, 8, 8, 8 };
        for (int i = 0; i < offsets.length; i++) {
            int y = main + offsets[i];
            if (y < 0 || y >= 256) continue;
            result = result.edit(result.size(), names[i], y, Math.min(heights[i], 256 - y));
            if (result == null) return null;
        }
        return result;
    }

    boolean show(int sector, int y) {
        if (sync.plan() == null || platform.saved() == null || sync.checking()) return false;
        CampusFloors levels = floors.levels();
        if (levels.size() == 0) {
            String[] names = new String[5];
            for (int i = 0; i < names.length; i++) names[i] = label("level" + i);
            levels = proposal(y, names);
            if (levels == null) return false;
        }
        originalSector = sector;
        arranging = false;
        warning = null;
        editing = false;
        undo.clear();
        camera = new CampusCamera(new CampusLayout(sync.plan(), levels, page, platform.sites()), y, sector);
        pressed = false;
        return true;
    }

    void close() {
        camera = null;
        pressed = false;
        undo.clear();
    }

    private boolean changed() {
        return floors.levels()
            .size() != camera.layout.floors.size() || floors.levels().wings != camera.layout.floors.wings
            || !floors.levels()
                .samePost(camera.layout.floors)
            || floors.levels().rooms != camera.layout.floors.rooms;
    }

    boolean finish(boolean apply) {
        if (apply && changed() && sync.ready()) {
            floors.apply(camera.layout.floors);
        }
        if (apply) map.locate(sector(), current().y);
        close();
        return true;
    }

    private Floor current() {
        return camera.layout.floors.get(camera.level);
    }

    private int sector() {
        Part p = camera.selected;
        return p == null ? originalSector : p.centerX() / 16 + 9 * (p.centerZ() / 16);
    }

    private int district() {
        int s = sector();
        return camera.selected != null ? camera.selected.district : s % 9 / 3 + s / 27 * 3;
    }

    private Part office() {
        for (Part p : camera.layout.parts) if (p.kind == Kind.POST && p.number == 1) return p;
        return null;
    }

    private boolean toggleOffice() {
        if (editing) {
            editing = false;
            camera.reset();
            return true;
        }
        Part post = office();
        if (post == null) return false;
        editing = true;
        camera.focus = false;
        camera.select(post);
        camera.mode = Mode.SOLO;
        camera.project();
        camera.zoom(3 - camera.zoom);
        return true;
    }

    private enum Edit {
        WEST,
        EAST,
        TURN,
        MIRROR,
        COPY
    }

    private CampusFloors edit(Edit edit) {
        CampusFloors current = camera.layout.floors;
        int pose = current.post, twin = current.copy;
        switch (edit) {
            case WEST:
            case EAST:
                int position = pose / 8;
                int shift = (position == 0 ? 0 : position == 1 ? -1 : 1) + (edit == Edit.WEST ? -1 : 1);
                if (Math.abs(shift) > 1) return null;
                pose = (pose & 7) + (shift == 0 ? 0 : shift < 0 ? 8 : 16);
                break;
            case TURN:
                pose = (pose & ~3) | ((pose + 1) & 3);
                break;
            case MIRROR:
                pose ^= 4;
                break;
            case COPY:
                twin = twin < 0 ? pose : -1;
                break;
        }
        return current.place(pose, twin);
    }

    private boolean can(Edit edit) {
        return sync.ready() && camera.layout.canEdit(edit(edit));
    }

    private boolean editable() {
        if (editing) return can(Edit.COPY);
        int bit = CampusFloors.bit(district());
        return sync.ready() && bit != 0 && (camera.layout.locked & bit) == 0;
    }

    private String variantLabel() {
        if (!sync.ready()) return label("preview");
        if (editing) return label(!editable() ? "locked" : camera.layout.floors.copy < 0 ? "duplicate" : "remove");
        if (district() == 4) return label("fixed");
        if (!editable()) return label("locked");
        return label("wing") + ((camera.layout.floors.wings & CampusFloors.bit(district())) != 0 ? " B > A" : " A > B");
    }

    private boolean change(CampusFloors levels, boolean restore) {
        return change(levels, restore, arranging ? camera.selected.slot : 0);
    }

    private boolean change(CampusFloors levels, boolean restore, int slot) {
        if (!sync.ready() || !camera.layout.canEdit(levels)) return false;
        CampusFloors previous = camera.layout.floors;
        if (restore) undo.pop();
        if (!restore) {
            if (undo.size() == 32) undo.removeLast();
            undo.push(previous);
        }
        CampusCamera next = new CampusCamera(
            new CampusLayout(sync.plan(), levels, page, platform.sites()),
            current().y,
            sector());
        next.turn = camera.turn;
        next.mode = camera.mode;
        next.zoom = camera.zoom;
        next.panX = camera.panX;
        next.panY = camera.panY;
        Part old = camera.selected;
        warning = null;
        if (arranging) {
            Part replacement = room(next, old.bay.id, slot);
            if (replacement == null) replacement = room(next, old.bay.id, 0);
            if (replacement == null) arranging = false;
            else {
                next.select(replacement);
                next.focus = camera.focus;
                next.facade = camera.facade;
            }
        } else if (editing) {
            for (Part p : next.layout.parts) if (p.kind == Kind.POST && p.number == 1) next.select(p);
            next.focus = camera.focus;
        } else if (old != null) for (Part p : next.layout.parts) {
            if (p.level == old.level && p.district == old.district && p.meets(old.centerX(), old.centerZ(), 1, 1)) {
                next.select(p);
                break;
            }
        }
        next.project();
        camera = next;
        if ((editing || arranging) && !camera.focus) camera.zoom(0);
        return true;
    }

    private static Part room(CampusCamera view, int id, int slot) {
        for (Part p : view.layout.parts) if (p.room() && p.bay != null && p.bay.id == id && p.slot == slot) return p;
        return null;
    }

    private boolean inBay() {
        return open() && camera.selected != null && camera.selected.bay != null;
    }

    private boolean toggleRoom() {
        if (!inBay()) return false;
        warning = null;
        if (arranging) {
            arranging = false;
            camera.focus = false;
            camera.zoom = 0;
            camera.drag(0, 0);
            camera.project();
            return true;
        }
        Part choice = room(camera, camera.selected.bay.id, camera.selected.slot);
        if (choice == null) return false;
        camera.select(choice);
        arranging = true;
        editing = false;
        camera.mode = Mode.SOLO;
        camera.project();
        if (!camera.focus) camera.zoom(3 - camera.zoom);
        return true;
    }

    private boolean sibling() {
        if (!arranging || !inBay()) return false;
        Part old = camera.selected;
        for (int i = 1; i < old.bay.size(); i++) {
            Part next = room(camera, old.bay.id, (old.slot + i) % old.bay.size());
            if (next != null) {
                camera.select(next);
                camera.project();
                if (!camera.focus) camera.zoom(0);
                warning = null;
                return true;
            }
        }
        warning = "single";
        return true;
    }

    private boolean roomAction(Action action) {
        if (!arranging || !inBay() || !sync.ready()) return false;
        Part part = camera.selected;
        Change result = camera.layout.editRoom(part, action);
        if (result.error != null) warning = result.error;
        else {
            CampusFloors next = camera.layout.floors.patch(part.bay.id, result.bay);
            if (next == null) warning = "limit";
            else if (!change(next, false, result.slot)) warning = "guard";
            else if (action == Action.REROUTE) {
                camera.facade = true;
                showEntrance();
            } else if (action == Action.PIN && camera.facade) showEntrance();
        }
        return true;
    }

    private boolean nextWing() {
        for (int offset = 1; offset <= 9; offset++) {
            int d = (district() + offset) % 9;
            for (Part p : camera.layout.parts)
                if (p.district == d && p.level == camera.level && (p.room() || p.kind == Kind.CORE)) {
                    camera.select(p);
                    camera.focus = false;
                    camera.zoom = 0;
                    camera.drag(0, 0);
                    camera.project();
                    return true;
                }
        }
        return false;
    }

    private boolean rotate(int delta) {
        camera.turn = (camera.turn + delta + 4) % 4;
        camera.project();
        if (!camera.focus && camera.zoom > 0) camera.zoom(0);
        return true;
    }

    private void showEntrance() {
        if (!decorating() || !detail().pinned()) return;
        int q = camera.selected.bay.q;
        camera.turn = detail().alongX() ? ((q & 1) == 0 ? 1 : 3) : ((q & 2) == 0 ? 0 : 2);
        camera.project();
    }

    private boolean toggleFocus() {
        camera.facade = false;
        camera.focus = !camera.focus;
        camera.panX = camera.panY = 0;
        camera.zoom = 0;
        camera.project();
        if (arranging && !camera.focus) camera.zoom(3);
        return true;
    }

    private boolean mode() {
        camera.focus = false;
        camera.mode = camera.mode == Mode.STACK ? Mode.CUT : camera.mode == Mode.CUT ? Mode.SOLO : Mode.STACK;
        camera.project();
        return true;
    }

    private void control(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action) {
        boolean normal = x >= 206 && y < 171;
        control(panel, x, y, width, title, enabled, action, () -> !normal || !arranging);
    }

    private void control(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier visible) {
        panel.child(
            // ModularUI may draw these buttons once more after the camera was closed.
            Scada
                .button(
                    () -> open() && visible.getAsBoolean() ? title.get() : "",
                    () -> open() && visible.getAsBoolean() && enabled.getAsBoolean(),
                    () -> false,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> open() && visible.getAsBoolean()));
    }

    private void roomButton(ModularPanel panel, int x, int y, int width, Supplier<String> text, Action action) {
        control(
            panel,
            x,
            y,
            width,
            text,
            sync::ready,
            () -> roomAction(action),
            () -> arranging && inBay() && (!camera.focus || action == Action.PIN));
    }

    private void finishes(ModularPanel panel, int y, Supplier<String> text, Action action) {
        control(panel, 206, y, 96, text, sync::ready, () -> roomAction(action), this::decorating);
    }

    private boolean decorating() {
        return arranging && inBay() && camera.focus;
    }

    private Room detail() {
        return camera.selected.roomData();
    }

    private void finishControls(ModularPanel panel) {
        finishes(panel, 34, () -> label("wall" + detail().wall()) + " >", Action.WALL);
        finishes(panel, 54, () -> label(detail().glass() ? "glazed" : "windows") + " >", Action.GLASS);
        finishes(panel, 74, () -> label("light" + detail().light()) + " >", Action.LIGHT);
        finishes(panel, 94, () -> label(detail().planted() ? "plants" : "plain") + " >", Action.PLANTS);
        control(panel, 206, 114, 96, () -> label(camera.facade ? "insideView" : "facade"), () -> true, () -> {
            camera.facade = !camera.facade;
            if (camera.facade) showEntrance();
            warning = null;
            return true;
        }, this::decorating);
        control(
            panel,
            206,
            134,
            96,
            () -> label("exit") + (detail().alongX() ? " X > Z" : " Z > X"),
            sync::ready,
            () -> roomAction(Action.REROUTE),
            () -> decorating() && detail().pinned());
    }

    private void roomControls(ModularPanel panel) {
        control(
            panel,
            151,
            174,
            51,
            () -> label(arranging ? "done" : "adjust"),
            sync::ready,
            this::toggleRoom,
            () -> !editing && inBay());
        Action[] minus = { Action.WEST, Action.NORTH, Action.NARROW, Action.SHORTEN };
        Action[] plus = { Action.EAST, Action.SOUTH, Action.WIDEN, Action.LENGTHEN };
        for (int i = 0; i < 4; i++) {
            roomButton(panel, 206, 34 + 20 * i, 22, () -> "-", minus[i]);
            roomButton(panel, 280, 34 + 20 * i, 22, () -> "+", plus[i]);
        }
        roomButton(panel, 206, 114, 42, () -> "90°", Action.TURN);
        roomButton(panel, 250, 114, 52, () -> label("mirror"), Action.MIRROR);
        roomButton(panel, 206, 134, 46, () -> label("clone"), Action.COPY);
        roomButton(panel, 254, 134, 48, () -> label("erase"), Action.REMOVE);
        roomButton(
            panel,
            206,
            154,
            96,
            () -> label(
                camera.selected.roomData()
                    .pinned() ? "unpin" : "pin"),
            Action.PIN);
    }

    void attach(ModularPanel panel) {
        panel.child(
            pos(6, 19).size(296, 198)
                .setEnabledIf(w -> open()));
        control(
            panel,
            87,
            2,
            49,
            () -> label(arranging ? "auto" : editing ? "done" : office() == null ? "blocked" : "post"),
            () -> arranging ? sync.ready() : editing || office() != null,
            () -> arranging ? roomAction(Action.RESET) : toggleOffice());
        roomControls(panel);
        finishControls(panel);
        for (int delta : new int[] { -1, 1 }) {
            Edit shift = delta < 0 ? Edit.WEST : Edit.EAST;
            control(panel, delta < 0 ? 6 : 30, 193, 22, () -> delta < 0 ? "<" : ">", () -> true, () -> rotate(delta));
            control(
                panel,
                delta < 0 ? 55 : 79,
                193,
                22,
                () -> delta < 0 ? "-" : "+",
                () -> !camera.focus && camera.zoom + delta >= 0 && camera.zoom + delta < CampusCamera.SCALE.length,
                () -> {
                    camera.zoom(delta);
                    return true;
                });
            control(
                panel,
                delta < 0 ? 206 : 280,
                34,
                22,
                () -> delta < 0 ? "-" : "+",
                () -> editing ? can(shift)
                    : camera.rank() + delta >= 0 && camera.rank() + delta < camera.layout.order.length,
                () -> {
                    if (editing) return change(edit(shift), false);
                    camera.step(delta);
                    return true;
                });
        }
        control(panel, 104, 193, 44, () -> label(arranging ? "sibling" : "reset"), () -> true, () -> {
            if (arranging) return sibling();
            editing = false;
            camera.reset();
            return true;
        });
        control(
            panel,
            151,
            193,
            51,
            () -> label(camera.focus ? "outside" : "inside"),
            () -> camera.selected != null && camera.selected.kind != Kind.LINE && camera.selected.kind != Kind.LOCK,
            this::toggleFocus);
        control(
            panel,
            206,
            54,
            96,
            () -> editing ? label("turn") + " 90°" : label(key(camera.mode)) + " >",
            () -> !editing || can(Edit.TURN),
            () -> editing ? change(edit(Edit.TURN), false) : mode());
        control(
            panel,
            206,
            74,
            96,
            () -> editing ? label("mirror") : label("district" + district()) + " >",
            () -> !editing || can(Edit.MIRROR),
            () -> editing ? change(edit(Edit.MIRROR), false) : nextWing());
        control(
            panel,
            206,
            151,
            96,
            this::variantLabel,
            this::editable,
            () -> change(editing ? edit(Edit.COPY) : camera.layout.floors.swap(district()), false));
        control(panel, 206, 171, 96, () -> label("undo"), () -> !undo.isEmpty(), () -> change(undo.peek(), true));
        panel.child(
            Scada
                .button(
                    () -> open() ? label(changed() && sync.ready() ? "apply" : "slice") : "",
                    this::open,
                    () -> true,
                    () -> finish(true))
                .pos(206, 193)
                .size(96, 17)
                .setEnabledIf(w -> open()));
    }

    private double mouseX() {
        return getContext().getAbsMouseX() - getArea().x;
    }

    private double mouseY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    @Override
    public Result onMousePressed(int button) {
        if (!open() || button != 0
            || mouseX() < 0
            || mouseX() >= CampusCamera.WIDTH
            || mouseY() < 0
            || mouseY() >= CampusCamera.HEIGHT) return Result.IGNORE;
        pressed = true;
        dragged = false;
        anchorX = mouseX();
        anchorY = mouseY();
        startX = camera.panX;
        startY = camera.panY;
        return Result.SUCCESS;
    }

    @Override
    public void onMouseDrag(int button, long time) {
        if (!open() || !pressed || button != 0) return;
        double dx = mouseX() - anchorX, dy = mouseY() - anchorY;
        if (Math.abs(dx) + Math.abs(dy) > 2) dragged = true;
        if (dragged) camera.drag(startX + dx, startY + dy);
    }

    @Override
    public boolean onMouseRelease(int button) {
        if (!open() || button != 0 || !pressed) return false;
        onMouseDrag(button, 0);
        pressed = false;
        if (!dragged && !camera.focus) {
            Part hit = camera.pick(mouseX(), mouseY());
            if (hit != null) {
                int previous = camera.level;
                if (hit != camera.selected) {
                    editing = false;
                    warning = null;
                    if (arranging && hit.bay != null) hit = room(camera, hit.bay.id, hit.slot);
                    if (hit == null) return true;
                    if (hit.bay == null) arranging = false;
                }
                camera.select(hit);
                if (previous != camera.level) camera.project();
            }
        }
        return true;
    }

    private static void center(String text, int y, int color) {
        Scada.text(text, 248 - Scada.width(text) / 2, y, color);
    }

    private void details() {
        Floor floor = current();
        if (arranging) {
            Part selected = camera.selected;
            Room r = selected.roomData();
            center(Scada.fit(label(key(selected.kind)) + " " + selected.number, 94), 4, Scada.TEXT);
            if (camera.focus) {
                if (!r.pinned()) center(label("concept"), 120, Scada.WARN);
                return;
            }
            center("X +" + selected.x, 20, Scada.ACTION);
            center("Z +" + selected.z, 40, Scada.ACTION);
            center("× X " + r.w, 60, Scada.TEXT);
            center("× Z " + r.d, 80, Scada.TEXT);
            return;
        }
        center(Scada.fit(floor.name, 93), 4, Scada.TEXT);
        center(
            editing
                ? "X " + ((camera.layout.floors.post / 8) == 1 ? "-3" : camera.layout.floors.post / 8 == 2 ? "+3" : "0")
                : (camera.rank() + 1) + " / " + camera.layout.order.length,
            20,
            Scada.ACTION);
        Part p = camera.selected;
        if (p == null) {
            center(label("empty"), 84, Scada.WARN);
            return;
        }
        String id = p.number > 0 ? " " + p.number : "";
        center(Scada.fit((p.low ? "! " : "") + label(key(p.kind)) + id, 94), 76, p.low ? Scada.WARN : Scada.ACTION);
        center(p.width + " × " + p.depth + " × " + p.height, 88, Scada.TEXT);
        center("Y " + p.y + " … " + (p.y + p.height - 1), 99, Scada.TEXT);
        if (camera.review != null) {
            center(
                label("solid") + " " + camera.review.solid,
                110,
                camera.review.solid > 0 ? Scada.BLOCKED : Scada.MUTED);
            center(
                label("missing") + " " + camera.review.missing,
                121,
                camera.review.missing > 0 ? Scada.WARN : Scada.MUTED);
        } else center(label("locked"), 115, Scada.BLOCKED);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        if (!open()) return;
        GuiDraw.drawRect(0, 0, 196, 154, 0xff0f2830);
        GuiDraw.drawRect(200, 0, 96, 130, Scada.SURFACE);
        renderer.render(camera, getArea().x, getArea().y, camera.focus ? null : camera.pick(mouseX(), mouseY()));
        details();
        Part p = camera.selected;
        String pos = CampusPlan.label(sector()) + "  " + label("drag");
        if (p != null) pos = CampusPlan.label(sector()) + "  X "
            + (camera.layout.plan.west + p.centerX())
            + "  Z "
            + (camera.layout.plan.north + p.centerZ());
        if (editing) {
            int pose = camera.layout.floors.post;
            pos = CampusPlan.label(p.x / 16 + 9 * (p.z / 16)) + " … "
                + CampusPlan.label((p.x + p.width - 1) / 16 + 9 * ((p.z + p.depth - 1) / 16))
                + "   "
                + (90 * (pose & 3))
                + "°"
                + ((pose & 4) == 0 ? "" : "  " + label("mirror"));
        }
        if (arranging) {
            int start = p.x / 16 + 9 * (p.z / 16), end = (p.x + p.width - 1) / 16 + 9 * ((p.z + p.depth - 1) / 16);
            int pose = p.roomData().pose;
            pos = CampusPlan.label(start) + (start == end ? "" : "–" + CampusPlan.label(end))
                + "  "
                + p.width
                + "×"
                + p.depth
                + "  "
                + (90 * (pose & 3))
                + "°"
                + ((pose & 4) == 0 ? "" : "  " + label("mirror"));
        }
        Scada.text(Scada.fit(pos, inBay() ? 140 : 192), 2, 160, Scada.TEXT);
        if (arranging) {
            String hint = warning != null ? label(warning)
                : p.roomData()
                    .pinned()
                        ? label("pinned")
                        : label("solid") + " "
                            + camera.review.solid
                            + "   "
                            + label("missing")
                            + " "
                            + camera.review.missing;
            GuiDraw.drawRect(1, 1, Scada.width(hint) + 6, 11, Scada.CANVAS);
            Scada.text(
                hint,
                4,
                3,
                warning != null ? Scada.BLOCKED
                    : p.roomData()
                        .pinned() ? Scada.ACTION : Scada.WARN);
            if (p.low) Scada.text(label("low") + " !", 4, 15, Scada.WARN);
            return;
        }
        if (!camera.focus || p.low) {
            int low = camera.layout.low[camera.level];
            String hint = low == 0 ? label("drag") : label("low") + " " + low;
            GuiDraw.drawRect(1, 1, Scada.width(hint) + 6, 11, Scada.CANVAS);
            Scada.text(hint, 4, 3, low == 0 ? Scada.MUTED : Scada.WARN);
        }
    }
}
