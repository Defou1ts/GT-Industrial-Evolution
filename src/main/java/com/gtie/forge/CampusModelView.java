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
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusCamera.Mode;
import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusProjection.Phase;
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

    private static final class Undo {

        final CampusFloors floors;
        final int origin, slot;

        Undo(CampusFloors floors, Part from) {
            this.floors = floors;
            origin = from == null ? -1 : from.bay.id;
            slot = from == null ? -1 : from.slot;
        }
    }

    private final Deque<Undo> undo = new ArrayDeque<>();
    private final CampusTrimView trim;
    private final CampusBedView bed;
    private final CampusCopyView copies = new CampusCopyView();
    private final CampusPairView pair;
    private final CampusPaneView panes;
    private final DistrictView styles = new DistrictView();
    private Runnable afterWiringCheck;
    private CampusCamera camera;
    private CampusInterior interior;
    private CampusAvenue avenue;
    private final GalleryView gallery;
    private int originalSector;
    private boolean editing, arranging;
    private String warning;
    private boolean pressed, dragged;
    private double anchorX, anchorY, startX, startY;

    CampusModelView(CampusView map, Survey page, PlatformSync platform, CampusSync sync, CampusFloorView floors,
        CampusDeckSync guide, BooleanSupplier canLeave) {
        BooleanSupplier saved = () -> sync.ready() && camera.layout.plan == sync.plan()
            && sync.plan().revision > 0
            && !changed()
            && !floors.changed();
        gallery = new GalleryView(new GantryView(guide, saved, canLeave), new LookoutView(guide, saved, canLeave));
        panes = new CampusPaneView(new CampusPaneReview(guide, page, saved, canLeave));
        pair = new CampusPairView(new CampusPairLedger(guide, saved, canLeave), panes);
        bed = new CampusBedView(guide, saved, canLeave);
        trim = new CampusTrimView(guide, page, this::open, saved, canLeave);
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
        return camera != null && map.visible();
    }

    CapacityView capacity() {
        return map.capacity;
    }

    String title() {
        if (copies.open()) return copies.title();
        if (panes.open()) return label("panes");
        if (pair.open()) return label("cutPair");
        if (bed.open()) return label("greenhouse");
        if (bedAvailable()) return "";
        if (trim.open()) return I18n.format("gtie.facade.trim");
        if (styles.open()) return I18n.format(styles.campus() ? "gtie.district.campus" : "gtie.district.title");
        if (gallery.active()) return gallery.title();
        if (deskShortcut()) return "";
        if (avenue != null) return label(avenue.stairs == null ? "street" : "stairs");
        if (canBrowseRooms()) return "";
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

    boolean resume(CampusTrace trace, CampusBuild build) {
        CampusService street = reopen(trace.bay, trace.slot, trace.floor);
        if (street == null) return false;
        CampusFeed run = trace.reopen(street);
        if (run != null && passage() != null && passage().quote(run, true, build)) {
            gallery.resume(run);
            return true;
        }
        close();
        return false;
    }

    boolean obstruction(CampusJoint joint, CampusFeed run, int sector, Phase phase) {
        if (passage() == null || !passage().reviewedPower(joint, run)) return false;
        CampusFeed.Bill bill = run.bills[run.focusEast ? 1 : 0];
        Pos point = bill.obstruction(run.selected());
        if (point == null) return false;
        int cell = sync.plan()
            .sector(point.x, point.z);
        if (cell < 0) return false;
        int scope = sector < 0 ? cell : sector;
        CampusPowerPin target = CampusPowerPin.cursor(joint, run, run.focusEast, scope);
        CampusPowerPin other = CampusPowerPin.cursor(joint, run, !run.focusEast, scope);
        if (target == null || other == null) return false;
        boolean spare = bill.index >= run.selected().cells.size();
        close();
        map.inspectStop(
            target.section(scope, phase),
            other.section(scope, phase),
            sector < 0,
            point,
            bill.state,
            spare);
        return true;
    }

    boolean wiring(CampusJoint joint, CampusFeed run, int sector, Phase phase) {
        if (passage() == null || !passage().inspectedPower(joint, run) || floors.changed()) return false;
        CampusWiring route = CampusWiring.snapshot(sync.plan(), run);
        if (route == null) return false;
        int start = route.start(sector, phase);
        // If the selected stage no longer crosses this sector, retain the bill scope on return.
        if (start < 0) start = route.start(sector, Phase.ALL);
        if (start < 0) return false;
        CampusPowerPin target = CampusPowerPin.cursor(joint, run, run.focusEast, route.sector(start));
        if (target == null) return false;
        close();
        map.inspectPower(target.section(target.sector, phase), sector < 0, route, start);
        return true;
    }

    int powerScope(CampusPowerPin pin) {
        return map.wholePower(pin) ? -1 : pin.sector;
    }

    boolean meObstruction(CampusJoint joint, CampusFeed mv, CampusFeed line, int sector) {
        if (passage() == null || !passage().reviewedMe(joint, mv, line)) return false;
        CampusFeed.Bill bill = line.bills[line.focusEast ? 1 : 0];
        Pos point = bill.obstruction(line.selected());
        if (point == null || sync.plan()
            .sector(point.x, point.z) < 0) return false;
        CampusMePin target = CampusMePin.cursor(joint, mv, line, line.focusEast, sector);
        if (target == null) return false;
        // Only offer the other bend if it also traverses the requested sector.
        CampusMePin other = CampusMePin.cursor(joint, mv, line, !line.focusEast, sector);
        boolean spare = bill.index >= line.selected().cells.size();
        close();
        map.inspectMeStop(target, other, sector < 0, point, bill.state, spare);
        return true;
    }

    boolean ports(CampusJoint joint, CampusFeed mv, CampusFeed line, int sector) {
        CampusMePin target = CampusMePin.cursor(joint, mv, line, line.focusEast, sector);
        if (target == null || passage() == null) return false;
        boolean checked = passage().inspectedMe(joint, mv, line);
        close();
        map.inspect(target, sector < 0, checked ? mv : null, checked ? line : null);
        return true;
    }

    // Map picks are temporary addresses. Rebuild from the current survey, then use the normal server quote.
    boolean resumeSection(int sector, boolean mv) {
        CampusMePin origin = sync.cursor;
        if (origin == null || sector < 0 || sector >= CampusPlan.COUNT) return false;
        CampusTrace trace = origin.address.trace;
        CampusService street = reopen(trace.bay, trace.slot, trace.floor);
        if (street == null) return false;
        CampusJoint joint = origin.address.reopen(street);
        CampusPowerPin target = origin.section(joint, sector, mv);
        if (target != null) {
            boolean all = sync.cursorAll;
            if (!mv) {
                sync.cursor = origin.at(target);
                sync.cursorAll = false;
            }
            if (gallery.resume(joint, null, target)) return true;
            sync.cursor = origin;
            sync.cursorAll = all;
        }
        close();
        return false;
    }

    boolean resume(CampusPowerPin pin) {
        if (pin == null || pin != sync.lastPower && (sync.lastMe == null || pin != sync.lastMe.address)
            && (sync.cursor == null || pin != sync.cursor.address)) return false;
        return resumeBill(pin);
    }

    boolean resumeWire(int sector, Phase phase) {
        CampusPowerPin origin = map.powerOrigin();
        if (origin == null) return false;
        CampusPowerPin target = sector < 0 ? origin : origin.section(sector, phase);
        return target != null && resumeBill(target);
    }

    boolean resumeAlternate() {
        CampusPowerPin other = map.alternateOrigin();
        return other != null && resumeBill(other);
    }

    private boolean resumeBill(CampusPowerPin pin) {
        CampusService street = reopen(pin.trace.bay, pin.trace.slot, pin.trace.floor);
        if (street == null) return false;
        CampusJoint joint = pin.reopen(street);
        if (joint != null && gallery.resume(joint, null, pin)) return true;
        close();
        return false;
    }

    boolean resume(CampusJointPin pin) {
        CampusService street = reopen(pin.bay, pin.slot, sync.plan().floors.get(0).y);
        if (street == null) return false;
        CampusJourney journey = CampusJourney.select(street, pin.level, pin.door);
        if (pin.wall != null) {
            CampusJointPin w = pin.wall;
            CampusJoint link = CampusJoint
                .link(CampusRim.design(journey, w.side, w.finish, w.partner, w.paving, w.layer, w.mask));
            if (link != null && gallery.resume(link, pin)) return true;
            close();
            return false;
        }
        if (pin.paving != null) {
            CampusSpan span = pin.layer > 0
                ? CampusRim.design(journey, pin.side, pin.finish, pin.partner, pin.paving, pin.layer, pin.mask)
                : CampusPaving.design(journey, pin.side, pin.finish, pin.partner);
            if (span != null && gallery.resumeFloor(span, pin)) return true;
            close();
            return false;
        }
        CampusJoint joint = CampusJoint
            .design(CampusSpan.design(journey, pin.side, pin.finish), pin.whole, pin.through, pin.partner);
        if (joint != null && gallery.resume(joint, pin)) return true;
        close();
        return false;
    }

    boolean resume(CampusPaneBookmark target) {
        CampusFacade wall = target.resolve(sync.plan(), page);
        if (wall == null || floors.changed() || !show(wall.plan.sector(wall.x, wall.z), wall.y)) return false;
        if (wall.lookout != null) {
            gallery.open(camera.layout, wall.room.level, null);
            if (gallery.lookout.resume(gallery.walk, wall)) return true;
            close();
            return false;
        }
        if (wall.crane != null) {
            CampusWalk walk = CampusWalk.toCrane(camera.layout, wall.room.level);
            if (walk != null && walk.foundry.bay.id == wall.choice.bay) {
                gallery.open(walk, false);
                if (gallery.crane.resume(walk, wall)) return true;
            }
            close();
            return false;
        }
        if (wall.bed != null) {
            Part selected = room(camera, wall.choice.bay, wall.choice.slot);
            if (selected != null && editAddress(selected)
                && toggleFocus()
                && bed.resume(camera.layout, selected, wall.choice.section)) return true;
            close();
            return false;
        }
        avenue = new CampusAvenue(camera.layout);
        for (int i = 0; i < avenue.fronts.size(); i++) {
            Part room = avenue.fronts.get(i);
            if (room.bay.id != wall.choice.bay || room.slot != wall.choice.slot) continue;
            if (!avenue.available(room, target.section)) break;
            avenue.selected = i;
            avenue.section = target.section;
            avenue.closeUp = true;
            camera.select(room);
            if (panes.resume(camera.layout, room, target, wall.choice.phase)) return true;
            break;
        }
        close();
        return false;
    }

    private CampusService reopen(int bay, int slot, int floor) {
        if (!sync.ready() || floors.changed() || !show(CampusPlan.CENTER, floor)) return null;
        avenue = new CampusAvenue(camera.layout);
        for (int i = 0; i < avenue.fronts.size(); i++) {
            Part room = avenue.fronts.get(i);
            if (room.bay.id != bay || room.slot != slot) continue;
            int panel = 0;
            while (panel < 4 && !avenue.available(room, panel)) panel++;
            if (panel == 4) break;
            CampusService street = CampusService.street(camera.layout, room);
            if (street == null) break;
            avenue.selected = i;
            avenue.section = panel;
            camera.select(room);
            return street;
        }
        close();
        return null;
    }

    void close() {
        copies.close();
        panes.close();
        pair.close();
        interior = null;
        afterWiringCheck = null;
        bed.close();
        trim.close();
        styles.close();
        gallery.close();
        camera = null;
        avenue = null;
        pressed = false;
        undo.clear();
    }

    CampusPassageSync passage() {
        return sync.ready() && sync.plan().revision > 0 && !changed() && !floors.changed() ? sync.passage : null;
    }

    private boolean changed() {
        return floors.levels()
            .size() != camera.layout.floors.size()
            || !floors.levels()
                .sameDesign(camera.layout.floors)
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
        return (camera.layout.floors.wings & CampusFloors.bit(district())) != 0 ? "2 > 1" : "1 > 2";
    }

    private boolean change(CampusFloors levels, boolean restore) {
        return change(levels, restore, arranging ? camera.selected.slot : 0);
    }

    private boolean change(CampusFloors levels, boolean restore, int slot) {
        Undo back = restore ? undo.peek() : null;
        if (arranging && back != null && back.origin >= 0 && !pair.open())
            return change(levels, true, back.slot, back.origin);
        return change(levels, restore, slot, arranging ? camera.selected.bay.id : -1);
    }

    private boolean change(CampusFloors levels, boolean restore, int slot, int parcel) {
        if (!sync.ready() || !camera.layout.canEdit(levels)) {
            if (pair.open()) pair.warn("guard");
            return false;
        }
        CampusFloors previous = camera.layout.floors;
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
            Part replacement = room(next, parcel, slot);
            if (parcel != old.bay.id && replacement == null) return false;
            if (pair.open() && !pair.refresh(next.layout, replacement, restore)) {
                pair.warn("cutRange");
                return false;
            }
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
        // A replacement can leave the old room centre in a courtyard. Keep the same district selected.
        if (old != null && next.selected == null && previous.changedWings(levels) != 0) {
            for (Part candidate : next.layout.parts) {
                if (candidate.district == old.district && candidate.level == old.level && candidate.room()) {
                    next.select(candidate);
                    break;
                }
            }
        }
        if (restore) undo.pop();
        else {
            if (undo.size() == 32) undo.removeLast();
            undo.push(new Undo(previous, arranging && (old.bay.id != parcel || old.slot != slot) ? old : null));
        }
        next.project();
        camera = next;
        if (avenue != null) {
            CampusAvenue updated = new CampusAvenue(camera.layout);
            updated.restore(avenue);
            avenue = updated;
        }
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

    private boolean canBrowseRooms() {
        return !editing && !camera.focus;
    }

    private boolean editAddress(Part target) {
        if (!sync.ready() || sync.plan() != camera.layout.plan
            || target.bay == null
            || room(camera, target.bay.id, target.slot) != target
            || !camera.layout.clearSlot(target.bay, target.slot)) return false;
        camera.select(target);
        camera.focus = camera.facade = false;
        camera.zoom = 0;
        arranging = false;
        return toggleRoom();
    }

    private boolean toggleRoom() {
        if (!inBay()) return false;
        interior = null;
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
        boolean clearDefault = action == Action.INTERIOR
            || action != Action.RESET && part.bay.template != CampusStyle.HYBRID;
        if (applyRoom(camera.layout.editRoom(part, action), clearDefault)) {
            if (action == Action.REROUTE) {
                camera.facade = true;
                showEntrance();
            } else if (camera.facade
                && (action == Action.PIN || action == Action.DOOR_MINUS || action == Action.DOOR_PLUS)) showEntrance();
        }
        return true;
    }

    private boolean applyRoom(Change result, boolean clearDefault) {
        if (result.error != null) warning = result.error;
        else {
            int id = camera.selected.bay.id;
            CampusFloors levels = camera.layout.floors;
            boolean reset = clearDefault && result.bay.same(CampusRooms.generated(levels, id));
            CampusFloors next = levels.patch(id, reset ? null : result.bay);
            if (next == null) warning = "limit";
            else if (!change(next, false, result.slot)) warning = "guard";
            else return true;
        }
        return false;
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
        if (inspecting()) return interior.turn(delta);
        camera.turn = (camera.turn + delta + 4) % 4;
        camera.project();
        if (!camera.focus && camera.zoom > 0) camera.zoom(0);
        return true;
    }

    private void showEntrance() {
        if (!decorating()) return;
        Room door = CampusAvenue.entrance(camera.selected);
        if (!door.pinned()) return;
        int q = camera.selected.bay.q;
        camera.turn = door.alongX() ? ((q & 1) == 0 ? 1 : 3) : ((q & 2) == 0 ? 0 : 2);
        camera.project();
    }

    private boolean toggleFocus() {
        interior = null;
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
        button(panel, x, y, width, title, enabled, action, () -> avenue == null && visible.getAsBoolean());
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier visible) {
        viewButton(panel, x, y, width, title, enabled, action, () -> !gallery.active() && visible.getAsBoolean());
    }

    void viewButton(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier show) {
        viewButton(panel, x, y, width, title, enabled, action, show, () -> false);
    }

    void viewButton(ModularPanel panel, int x, int y, int width, Supplier<String> title, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier show, BooleanSupplier primary) {
        BooleanSupplier visible = () -> !panes.open() && !copies.open()
            && !pair.open()
            && !bed.open()
            && !trim.open()
            && !styles.open()
            && show.getAsBoolean();
        panel.child(
            // ModularUI may draw these buttons once more after the camera was closed.
            Scada
                .button(
                    () -> open() && visible.getAsBoolean() ? title.get() : "",
                    () -> open() && visible.getAsBoolean() && enabled.getAsBoolean(),
                    primary,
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

    private boolean inspecting() {
        return interior != null && decorating() && camera.selected.height >= 3;
    }

    private boolean movingDoor() {
        return decorating() && camera.facade && detail().pinned();
    }

    private String doorPosition(Part p) {
        Room r = p.roomData();
        int first = r.alongX() ? camera.layout.plan.north + p.bay.north + r.access - 1
            : camera.layout.plan.west + p.bay.left + r.access - 21;
        return label("doorShift") + (r.alongX() ? " Z " : " X ") + first + " … " + (first + 1);
    }

    private boolean pinPair() {
        CampusFloors next = pair.pinned(camera.layout.floors);
        if (next == null) pair.warn("limit");
        else change(next, false);
        return true;
    }

    private boolean editPair(Action action) {
        if (!sync.ready() || !pair.open()) return false;
        Part target = pair.selected();
        Change result = camera.layout.editRoom(target, action);
        if (result.error != null) pair.warn(result.error);
        else {
            int id = target.bay.id;
            CampusFloors floors = camera.layout.floors;
            boolean original = result.bay.same(CampusRooms.generated(floors, id));
            CampusFloors next = floors.patch(id, original ? null : result.bay);
            if (next == null) pair.warn("limit");
            else change(next, false);
        }
        return true;
    }

    private boolean undoPair() {
        if (undo.isEmpty() || !pair.open()) return false;
        change(undo.peek().floors, true);
        return true;
    }

    private boolean paneChange(boolean restore) {
        CampusPanels sheet = panes.sheet;
        if (sheet == null || !sync.ready() || sheet.layout != camera.layout || camera.layout.plan != sync.plan())
            return false;
        if (restore && undo.isEmpty()) return false;
        CampusFloors levels = restore ? undo.peek().floors : panes.proposal(camera.layout);
        if (levels == null) panes.warn("limit");
        else if (!change(levels, restore)) panes.warn("guard");
        else {
            Part target = room(camera, sheet.room.bay.id, sheet.room.slot);
            if (avenue != null && target == avenue.current() && avenue.available(target, sheet.selected))
                avenue.section = sheet.selected;
            panes.rebound(camera.layout, target, restore);
        }
        return true;
    }

    private boolean bedAvailable() {
        return decorating() && !trim.open() && CampusBed.terrace(camera.selected.bay.id);
    }

    private void finishControls(ModularPanel panel) {
        bed.attach(panel, result -> arranging && inBay() && sync.ready() && applyRoom(result, true));
        control(panel, 6, 2, 78, () -> label("greenhouse") + " >", sync::ready, () -> {
            pressed = false;
            return bed.show(camera.layout, camera.selected);
        }, this::bedAvailable);
        panes.attach(panel, sync::ready, () -> paneChange(false), () -> paneChange(true));
        pair.attach(panel, sync::ready, this::pinPair, this::editPair, this::undoPair, () -> {
            interior = pair.viewpoint();
            camera.select(pair.selected());
            camera.project();
            warning = null;
            return pair.close();
        });
        trim.attach(panel, result -> arranging && inBay() && sync.ready() && applyRoom(result, true));
        BooleanSupplier showTrim = () -> {
            pressed = false;
            return trim.show(camera.layout, camera.selected);
        };
        control(
            panel,
            206,
            134,
            96,
            () -> I18n.format("gtie.facade.trim"),
            sync::ready,
            showTrim,
            () -> decorating() && !detail().pinned());
        control(
            panel,
            82,
            174,
            66,
            () -> I18n.format("gtie.facade.trim"),
            sync::ready,
            showTrim,
            () -> decorating() && detail().pinned() && !inspecting());
        control(
            panel,
            6,
            174,
            74,
            () -> inspecting() ? "3D" : label("eyeLevel"),
            () -> camera.selected.height >= 3,
            () -> {
                camera.facade = false;
                interior = inspecting() ? null : new CampusInterior();
                warning = null;
                return true;
            },
            this::decorating);
        control(
            panel,
            82,
            174,
            66,
            () -> label("fitting" + detail().interior()) + " >",
            () -> sync.ready() && !detail().pinned(),
            () -> roomAction(Action.INTERIOR),
            this::inspecting);
        control(
            panel,
            55,
            193,
            46,
            () -> label(interior.standard() ? "customFit" : "defaultFit"),
            () -> detail().interior() != 0,
            () -> interior.compare(camera.selected),
            this::inspecting);
        finishes(panel, 34, () -> label("wall" + detail().wall()) + " >", Action.WALL);
        finishes(panel, 54, () -> label(detail().glass() ? "glazed" : "windows") + " >", Action.GLASS);
        finishes(panel, 74, () -> label("light" + detail().light()) + " >", Action.LIGHT);
        finishes(panel, 94, () -> label(detail().planted() ? "plants" : "plain") + " >", Action.PLANTS);
        control(
            panel,
            206,
            114,
            96,
            () -> label(inspecting() ? "cutPair" : camera.facade ? "insideView" : "facade"),
            () -> true,
            () -> {
                if (inspecting()) {
                    pressed = false;
                    warning = pair.show(camera, interior) ? null : "single";
                    return true;
                }
                interior = null;
                camera.facade = !camera.facade;
                if (camera.facade) showEntrance();
                warning = null;
                return true;
            },
            this::decorating);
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

    private boolean restoreRoom() {
        return arranging && inBay() && !camera.focus && camera.selected.bay.canRestore(camera.selected.slot);
    }

    private void roomControls(ModularPanel panel) {
        control(
            panel,
            6,
            174,
            142,
            () -> label("cutRestore") + " " + camera.selected.bay.template.symbol,
            sync::ready,
            () -> roomAction(Action.RESTORE),
            this::restoreRoom);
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
        control(panel, 206, 134, 46, () -> label("clone"), sync::ready, () -> {
            pressed = false;
            warning = null;
            copies.show(camera.layout, camera.selected);
            return true;
        }, () -> arranging && inBay() && !camera.focus);
        control(
            panel,
            6,
            2,
            78,
            () -> Scada.fit(label("copyRooms") + " " + camera.layout.rooms + " >", 72),
            () -> sync.ready() && sync.plan() == camera.layout.plan,
            () -> {
                pressed = false;
                copies.directory.show(camera.layout, camera.level, camera.selected, arranging);
                return true;
            },
            this::canBrowseRooms);
        copies.attach(
            panel,
            () -> open() && sync.ready() && sync.plan() == camera.layout.plan,
            this::editAddress,
            finish -> {
                if (!arranging || finish.layout != camera.layout
                    || finish.focus != camera.selected
                    || !CampusLayout.allowed(sync.plan(), page, platform.sites(), finish.proposal)
                    || !change(finish.proposal, false, finish.before.slot, finish.before.bay.id)) return null;
                return camera;
            },
            (copy, proposal) -> copy.layout == camera.layout && copy.source == camera.selected
                && CampusLayout.allowed(sync.plan(), page, platform.sites(), proposal)
                && change(proposal, false, copy.slot, copy.destination.id));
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

    private boolean streetAvailable() {
        return !editing && !arranging && !camera.focus;
    }

    private boolean visit(int row) {
        warning = null;
        return avenue.move(row);
    }

    private boolean streetEdit(Change result) {
        Part p = avenue.current();
        if (p == null || !sync.ready()) return false;
        if (result.error != null) warning = result.error;
        else {
            CampusFloors next = camera.layout.floors.patch(p.bay.id, result.bay);
            if (next == null) warning = "limit";
            else if (!change(next, false)) warning = "guard";
        }
        return true;
    }

    private void streetButton(ModularPanel panel, int x, int y, int width, Supplier<String> title,
        BooleanSupplier enabled, BooleanSupplier action) {
        button(
            panel,
            x,
            y,
            width,
            title,
            enabled,
            action,
            () -> avenue != null && avenue.stairs == null && avenue.interior == null);
    }

    private void stairButton(ModularPanel panel, int x, int y, int width, Supplier<String> title,
        BooleanSupplier enabled, BooleanSupplier action) {
        button(panel, x, y, width, title, enabled, action, () -> avenue != null && avenue.stairs != null);
    }

    private boolean upperView() {
        return streetAvailable() && current().y > camera.layout.floors.get(0).y;
    }

    boolean editLookout(int code, boolean restore) {
        CampusWalk walk = gallery.walk;
        if (walk == null || !gallery.lookout.open() || restore && undo.isEmpty()) return false;
        CampusFloors next = restore ? undo.peek().floors : walk.layout.floors.overlook(code);
        if (next == null || !change(next, restore)) return false;
        CampusWalk updated = new CampusWalk(
            camera.layout,
            walk.level,
            walk.terrace,
            walk.sideDoor(),
            walk.entry,
            walk.bridge);
        updated.select(walk.route == walk.direct ? updated.direct : updated.detour);
        updated.go(walk.index);
        updated.heading = walk.heading;
        gallery.show(updated);
        gallery.undoPin = false;
        return gallery.lookout.show(updated, !restore);
    }

    boolean editGallery(Action action) {
        CampusWalk walk = gallery.walk;
        if (walk == null || !sync.ready() || walk.terrace) return false;
        boolean restore = action == null;
        if (restore ? undo.isEmpty() || !gallery.canUndo()
            : !walk.canPin() && !(action == Action.PIN && gallery.crane.editingBranch())) return false;
        CampusFloors next;
        if (restore) next = undo.peek().floors;
        else if (action == Action.PIN) next = gallery.crane.open() ? gallery.crane.proposal
            : camera.layout.floors.patch(walk.entrance.id, walk.entrance);
        else {
            Part shop = walk.foundry;
            Change finish = shop.bay.edit(shop.slot, action);
            if (finish.error != null) return false;
            next = camera.layout.floors.patch(shop.bay.id, finish.bay);
        }
        CampusStair stairs = avenue == null ? null : avenue.stairs;
        if (next == null || !change(next, restore)) {
            gallery.error = next == null ? "limit" : "guard";
            return true;
        }
        if (stairs != null) {
            avenue.stairs = new CampusStair(camera.layout, stairs.east);
            avenue.stairs.index = Math.max(0, Math.min(stairs.index, avenue.stairs.end()));
        }
        CampusWalk updated = new CampusWalk(camera.layout, walk.level, false, walk.sideDoor(), walk.entry, walk.bridge);
        updated.select(walk.route == walk.direct ? updated.direct : updated.detour);
        updated.go(walk.index);
        updated.heading = walk.heading;
        gallery.show(updated);
        gallery.changed(action, undo.size());
        return true;
    }

    private void stairControls(ModularPanel panel) {
        gallery.attach(this, panel, sync::ready);
        control(panel, 62, 174, 61, () -> label("walk"), () -> true, () -> {
            pressed = false;
            gallery.open(camera.layout, camera.level, null);
            return true;
        }, this::upperView);
        button(panel, 132, 174, 70, () -> label("walk") + " >", () -> true, () -> {
            CampusWalk.Entry exit = avenue.stairs.exit();
            if (exit == null) return false;
            gallery.open(camera.layout, avenue.stairs.upper, exit);
            return true;
        }, () -> avenue != null && avenue.stairs != null && avenue.stairs.exit() != null);
        streetButton(panel, 141, 174, 61, () -> label("stairs"), () -> true, () -> {
            warning = null;
            return avenue.climb();
        });
        stairButton(panel, 87, 2, 49, () -> label("street"), () -> true, () -> visit(CampusAvenue.NORTH));
        stairButton(panel, 206, 34, 96, () -> avenue.stairs.east ? "F6  >  D6" : "D6  >  F6", () -> true, () -> {
            avenue.stairs = new CampusStair(camera.layout, !avenue.stairs.east);
            return true;
        });
        for (int step : new int[] { -1, 1 }) {
            BooleanSupplier can = () -> step < 0 ? avenue.stairs.index > 0 : avenue.stairs.index < avenue.stairs.end();
            stairButton(
                panel,
                step < 0 ? 6 : 106,
                193,
                96,
                () -> (step < 0 ? "-  " : "+  ") + label("step"),
                can,
                () -> avenue.stairs.advance(step, false));
            stairButton(
                panel,
                206,
                step < 0 ? 74 : 54,
                96,
                () -> (step < 0 ? "-  " : "+  ") + label("landing"),
                can,
                () -> avenue.stairs.advance(step, true));
        }
    }

    private void stairDetails() {
        CampusStair s = avenue.stairs;
        CampusFloors levels = camera.layout.floors;
        center(Scada.fit(levels.get(0).name, 93), 4, Scada.TEXT);
        center(s.upper < 0 ? "—" : Scada.fit("> " + levels.get(s.upper).name, 93), 78, Scada.ACTION);
        center("Y " + s.main + (s.upper < 0 ? "" : " > " + (s.main + s.rise)), 91, Scada.TEXT);
        if (s.path.isEmpty()) {
            Scada.text(label(s.upper < 0 ? "noUpper" : "rise"), 5, 70, Scada.WARN);
            return;
        }
        boolean blocked = s.obstacle >= 0;
        Scada.text(
            (s.east ? "F6" : "D6") + "   " + label("preview") + "   " + (s.index + 1) + "/" + s.path.size(),
            4,
            3,
            Scada.TEXT);
        center(
            blocked ? label("obstacle") + " " + (s.obstacle + 1) : label("step") + " " + (s.index + 1),
            105,
            blocked ? Scada.BLOCKED : Scada.ACTION);
        Part at = s.path.get(blocked && s.index >= s.end() ? s.obstacle : s.index).part;
        int color = blocked && s.index >= s.end() ? Scada.BLOCKED : Scada.TEXT;
        center("X " + (camera.layout.plan.west + at.x), 119, color);
        center("Y " + at.y, 133, color);
        center("Z " + (camera.layout.plan.north + at.z), 147, color);
        for (int i = 0; i < s.path.size(); i++) {
            int x = 6 + 184 * i / s.path.size(), next = 6 + 184 * (i + 1) / s.path.size();
            int rgb = i == s.obstacle ? Scada.BLOCKED : s.path.get(i).unknown ? Scada.WARN : Scada.ACTION;
            GuiDraw.drawRect(x, 148, next - x, 3, rgb);
            if (i == s.index) GuiDraw.drawRect(x, 146, next - x, 7, Scada.TEXT);
        }
        Scada.text(
            label("unseen") + " " + s.unknown + "/" + s.path.size(),
            2,
            160,
            s.unknown > 0 ? Scada.WARN : Scada.TEXT);
    }

    private boolean door() {
        return avenue != null && avenue.stairs == null
            && avenue.interior == null
            && avenue.current() != null
            && CampusAvenue.door(avenue.current()) >= 0;
    }

    private void entryControls(ModularPanel panel) {
        button(panel, 6, 174, 55, () -> label("enter"), () -> true, () -> {
            warning = avenue.enter() || avenue.stop >= CampusAvenue.door(avenue.current()) - 1 ? null : "path";
            return true;
        }, this::door);
        button(
            panel,
            64,
            174,
            74,
            () -> label("service") + " >",
            () -> true,
            () -> gallery.fromStreet(avenue),
            () -> avenue != null && avenue.stairs == null
                && (!avenue.closeUp || avenue.interior != null)
                && avenue.current() != null);
        BooleanSupplier inside = () -> avenue != null && avenue.interior != null;
        button(panel, 87, 2, 49, () -> label("street"), () -> true, () -> visit(avenue.z), inside);
        for (int delta : new int[] { -1, 1 })
            button(panel, delta < 0 ? 6 : 106, 193, 96, () -> delta < 0 ? "< 90°" : "90° >", () -> true, () -> {
                avenue.interior.turn = Math.floorMod(avenue.interior.turn + delta, 4);
                avenue.interior.project();
                return true;
            }, inside);
        button(panel, 206, 134, 96, () -> label(avenue.interior.facade ? "insideView" : "facade"), () -> true, () -> {
            avenue.interior.facade = !avenue.interior.facade;
            return true;
        }, inside);
    }

    private void entryDetails() {
        Part p = avenue.current();
        center(Scada.fit(label(p.bay.id == 30 ? "west" : "east") + " " + p.number, 93), 5, Scada.TEXT);
        center(label("access") + " 2 × " + CampusAvenue.doorWidth(p), 21, Scada.ACTION);
        center("X " + (camera.layout.plan.west + CampusAvenue.insideX(p)), 40, Scada.TEXT);
        center("Y " + p.y, 56, Scada.TEXT);
        center("Z " + (camera.layout.plan.north + CampusAvenue.door(p)), 72, Scada.TEXT);
        center(label("preview"), 95, Scada.WARN);
        String count = label("unseen") + " " + avenue.unverified + "/" + avenue.entryLength;
        GuiDraw.drawRect(1, 131, Scada.width(count) + 6, 11, Scada.CANVAS);
        Scada.text(count, 4, 133, avenue.unverified > 0 ? Scada.WARN : Scada.TEXT);
    }

    private boolean deskShortcut() {
        if (avenue == null || avenue.stairs != null || avenue.interior != null) return false;
        Part room = avenue.current();
        return room != null && (room.roomData().benches != 0 || room.roomData().rack != 0)
            && CampusThreshold.available(room)
            && avenue.available(room, avenue.section)
            && panes.saved();
    }

    private void streetControls(ModularPanel panel) {
        button(panel, 6, 2, 78, () -> {
            Part room = avenue.current();
            String key = room.roomData().benches == 0 ? "rack" : room.roomData().benches == 3 ? "desks" : "desk";
            return Scada.fit(I18n.format("gtie.facade." + key) + " #" + room.number + " >", 72);
        }, sync::ready, () -> deskShortcut() && panes.desks(avenue), this::deskShortcut);
        entryControls(panel);
        stairControls(panel);
        control(panel, 6, 174, 53, () -> label("street"), () -> true, () -> {
            avenue = new CampusAvenue(camera.layout);
            warning = null;
            pressed = false;
            return true;
        }, this::streetAvailable);
        streetButton(panel, 87, 2, 49, () -> "3D", () -> true, () -> {
            avenue = null;
            warning = null;
            return true;
        });
        button(
            panel,
            6,
            174,
            55,
            () -> label(avenue.canDivide() ? "divideHall" : "twinDoors"),
            sync::ready,
            () -> streetEdit(avenue.canDivide() ? avenue.divide() : avenue.faceBoth()),
            () -> avenue != null && avenue.stairs == null
                && avenue.interior == null
                && (avenue.canFaceBoth() || avenue.canDivide()));
        BooleanSupplier present = () -> avenue.current() != null;
        BooleanSupplier edit = () -> present.getAsBoolean() && sync.ready();
        for (int step : new int[] { -1, 1 }) {
            streetButton(panel, step < 0 ? 206 : 280, 34, 22, () -> step < 0 ? "<" : ">", present, () -> {
                warning = null;
                avenue.next(step);
                if (!avenue.closeUp) avenue.move(CampusAvenue.SOUTH);
                return true;
            });
        }
        streetButton(
            panel,
            206,
            54,
            96,
            () -> !present.getAsBoolean() ? label("locked")
                : label(
                    avenue.current()
                        .roomData()
                        .glass(avenue.section) ? "glazed" : "windows")
                    + " >",
            edit,
            () -> streetEdit(avenue.current().bay.window(avenue.current().slot, avenue.section)));
        streetButton(
            panel,
            206,
            74,
            96,
            () -> !present.getAsBoolean() ? ""
                : label(
                    "wall" + avenue.current()
                        .roomData()
                        .wall())
                    + " >",
            edit,
            () -> streetEdit(camera.layout.editRoom(avenue.current(), Action.WALL)));
        streetButton(
            panel,
            206,
            94,
            96,
            () -> !present.getAsBoolean() ? ""
                : label(
                    "light" + avenue.current()
                        .roomData()
                        .light())
                    + " >",
            edit,
            () -> streetEdit(camera.layout.editRoom(avenue.current(), Action.LIGHT)));
        streetButton(
            panel,
            206,
            114,
            96,
            () -> !present.getAsBoolean() ? ""
                : label(
                    avenue.current()
                        .roomData()
                        .planted() ? "plants" : "plain")
                    + " >",
            edit,
            () -> streetEdit(camera.layout.editRoom(avenue.current(), Action.PLANTS)));
        streetButton(
            panel,
            206,
            134,
            96,
            () -> !present.getAsBoolean() ? ""
                : label(
                    avenue.current()
                        .roomData()
                        .pinned() ? "unpin" : "streetPin"),
            edit,
            () -> streetEdit(avenue.pin()));
        BooleanSupplier detail = () -> avenue != null && avenue.closeUp
            && avenue.stairs == null
            && avenue.interior == null
            && CampusPanels.eligible(avenue.current());
        button(
            panel,
            254,
            152,
            48,
            () -> label("panes"),
            present,
            () -> panes.show(camera.layout, avenue.current(), avenue.section),
            detail);
        button(panel, 206, 152, 46, () -> label("street"), present, () -> visit(CampusAvenue.SOUTH), detail);
        button(panel, 206, 152, 96, () -> label(avenue.closeUp ? "street" : "elevation"), present, () -> {
            warning = null;
            avenue.closeUp = !avenue.closeUp;
            if (!avenue.closeUp) avenue.move(CampusAvenue.SOUTH);
            return true;
        }, () -> avenue != null && avenue.stairs == null && avenue.interior == null && !detail.getAsBoolean());
        streetButton(
            panel,
            206,
            171,
            96,
            () -> label("undo"),
            () -> !undo.isEmpty() && sync.ready(),
            () -> change(undo.peek().floors, true));
        button(
            panel,
            64,
            174,
            74,
            () -> I18n.format("gtie.facade.open"),
            () -> sync.ready() && !changed() && !floors.changed() && sync.plan().revision > 0,
            () -> map.facade(avenue.current()),
            () -> avenue != null && avenue.closeUp
                && avenue.stairs == null
                && avenue.interior == null
                && avenue.current() != null);
        BooleanSupplier threshold = () -> detail.getAsBoolean()
            && (CampusThreshold.available(avenue.current()) || avenue.canFurnish());
        button(panel, 6, 193, 48, () -> label(avenue.canFurnish() ? "benchTable" : "threshold"), present, () -> {
            if (!avenue.canFurnish()) return panes.entrance(camera.layout, avenue.current(), avenue.section);
            warning = panes.furnish(avenue) ? null : "blockedDoor";
            return true;
        }, threshold);
        BooleanSupplier walk = () -> avenue != null && avenue.stairs == null
            && avenue.interior == null
            && !threshold.getAsBoolean();
        button(panel, 6, 193, 23, () -> "-", () -> avenue.z < CampusAvenue.SOUTH, () -> visit(avenue.z + 1), walk);
        button(panel, 31, 193, 23, () -> "+", () -> avenue.z > avenue.limit(), () -> visit(avenue.z - 1), walk);
        streetButton(panel, 56, 193, 39, () -> label("south"), () -> true, () -> visit(CampusAvenue.SOUTH));
        streetButton(panel, 97, 193, 38, () -> label("pools"), () -> true, () -> visit(CampusAvenue.POOLS));
        streetButton(panel, 137, 193, 31, () -> label("gate"), () -> true, () -> visit(CampusAvenue.GATE + 9));
        streetButton(panel, 170, 193, 32, () -> label("lobby"), () -> true, () -> visit(CampusAvenue.NORTH));
    }

    private void streetDetails() {
        Part p = avenue.current();
        if (p != null) {
            String name = label(p.bay.id == 30 ? "west" : "east") + " " + p.number;
            center(Scada.fit(name, 93), 4, Scada.TEXT);
            center((avenue.section + 1) + " / 4", 20, Scada.ACTION);
        } else center(label("locked"), 4, Scada.BLOCKED);
        String hint = warning != null ? label(warning)
            : avenue.canDivide() ? label("divideHint")
                : avenue.canFaceBoth() ? label("faceBoth")
                    : avenue.closeUp ? label("concept") + "   " + p.depth + " × " + p.height
                        : avenue.stop != -1 ? label("obstacle") + " Z " + (camera.layout.plan.north + avenue.stop)
                            : !avenue.arch ? label("noArch") : label("approach");
        hint = Scada.fit(hint, avenue.closeUp ? 188 : 183 - Scada.width("Z " + (camera.layout.plan.north + avenue.z)));
        GuiDraw.drawRect(1, 1, Scada.width(hint) + 6, 11, Scada.CANVAS);
        Scada.text(hint, 4, 3, warning != null || !avenue.closeUp && avenue.stop != -1 ? Scada.BLOCKED : Scada.TEXT);
        if (!avenue.closeUp) {
            GuiDraw.drawRect(6, 145, 184, 9, Scada.CANVAS);
            for (int i = 0; i < avenue.unseen.length; i++) {
                int color = avenue.blocked[i] ? Scada.BLOCKED : avenue.unseen[i] ? Scada.WARN : Scada.ACTION;
                GuiDraw.drawRect(8 + 3 * i, 148, 3, 3, color);
            }
            GuiDraw.drawRect(8 + 3 * (CampusAvenue.SOUTH - avenue.z), 146, 3, 7, Scada.TEXT);
        }
        if (!avenue.closeUp && p != null) {
            String count = label("unseen") + " " + avenue.missing + "/60";
            GuiDraw.drawRect(1, 131, Scada.width(count) + 6, 11, Scada.CANVAS);
            Scada.text(count, 4, 133, avenue.missing > 0 ? Scada.WARN : Scada.TEXT);
            return;
        }
        if (avenue.closeUp && (door() || avenue.canFaceBoth() || avenue.canDivide())) return;
        String report = avenue.closeUp
            ? (door() ? "" : label("preview") + "   ") + CampusPlan.label(p.centerX() / 16 + 9 * (p.centerZ() / 16))
            : (door() ? "?" : label("unseen")) + " " + avenue.missing + "/60";
        if (!avenue.closeUp) {
            String position = "Z " + (camera.layout.plan.north + avenue.z);
            int start = 192 - Scada.width(position);
            GuiDraw.drawRect(start - 3, 1, 196 - start + 2, 11, Scada.CANVAS);
            Scada.text(position, start, 3, Scada.TEXT);
        }
        Scada.text(
            Scada.fit(report, avenue.closeUp ? 56 : door() ? 72 : 131),
            door() ? 61 : 2,
            160,
            avenue.closeUp || avenue.missing > 0 ? Scada.WARN : Scada.TEXT);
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
        streetControls(panel);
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
                },
                () -> !inspecting() && !movingDoor());
            control(
                panel,
                delta < 0 ? 55 : 79,
                193,
                22,
                () -> (detail().alongX() ? "Z" : "X") + (delta < 0 ? "-" : "+"),
                sync::ready,
                () -> roomAction(delta < 0 ? Action.DOOR_MINUS : Action.DOOR_PLUS),
                this::movingDoor);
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
            () -> change(edit(Edit.COPY), false),
            () -> !arranging && (editing || !editable()));
        control(
            panel,
            206,
            151,
            40,
            this::variantLabel,
            this::editable,
            () -> change(camera.layout.floors.swap(district()), false),
            () -> !arranging && !editing && editable());
        control(
            panel,
            248,
            151,
            54,
            () -> I18n.format("gtie.district.style") + " " + camera.layout.floors.style(district()).symbol,
            this::editable,
            () -> {
                pressed = false;
                return styles.show(camera, district());
            },
            () -> !arranging && !editing && editable());
        styles.attach(panel, sync::ready, next -> change(next, false));
        control(
            panel,
            206,
            171,
            96,
            () -> label("undo"),
            () -> !undo.isEmpty(),
            () -> change(undo.peek().floors, true),
            () -> arranging || editing);
        control(
            panel,
            206,
            171,
            48,
            () -> I18n.format("gtie.district.undo"),
            () -> !undo.isEmpty(),
            () -> change(undo.peek().floors, true),
            () -> !arranging && !editing);
        control(
            panel,
            256,
            171,
            46,
            () -> I18n.format("gtie.district.base") + " " + camera.layout.floors.base.symbol,
            sync::ready,
            () -> {
                pressed = false;
                return styles.showCampus(camera);
            },
            () -> !arranging && !editing);
        BooleanSupplier finishVisible = () -> open() && !panes.open()
            && !copies.open()
            && !pair.open()
            && !bed.open()
            && !trim.open()
            && !styles.open()
            && !gallery.usesActionSlot();
        panel.child(
            Scada
                .button(
                    () -> finishVisible.getAsBoolean() ? label(changed() && sync.ready() ? "apply" : "slice") : "",
                    finishVisible,
                    () -> true,
                    () -> finish(true))
                .pos(206, 193)
                .size(96, 17)
                .setEnabledIf(w -> finishVisible.getAsBoolean()));
    }

    // Dispatch on the UI tick, once the new quote has arrived. Closing the model cancels navigation.
    void afterWiringCheck(Runnable action) {
        afterWiringCheck = action;
    }

    @Override
    public void onUpdate() {
        super.onUpdate();
        styles.update();
        if (afterWiringCheck != null && (!open() || passage() == null || !passage().busy())) {
            Runnable action = afterWiringCheck;
            afterWiringCheck = null;
            if (open() && passage() != null) action.run();
        }
    }

    private double mouseX() {
        return getContext().getAbsMouseX() - getArea().x;
    }

    private double mouseY() {
        return getContext().getAbsMouseY() - getArea().y;
    }

    @Override
    public Result onMousePressed(int button) {
        if (!open() || button != 0) return Result.IGNORE;
        if (panes.open()) return panes.pick(mouseX(), mouseY()) ? Result.SUCCESS : Result.IGNORE;
        if (avenue != null && avenue.closeUp && avenue.stairs == null && avenue.interior == null && !gallery.active()) {
            Part room = avenue.current();
            int part = CampusPanels.elevation(room, mouseX(), mouseY());
            return part >= 0 && panes.show(camera.layout, room, part) ? Result.SUCCESS : Result.IGNORE;
        }
        if (copies.open()) return copies.pick(mouseX(), mouseY()) ? Result.SUCCESS : Result.IGNORE;
        if (pair.open()) return pair.pick(mouseX(), mouseY()) ? Result.SUCCESS : Result.IGNORE;
        if (trim.open() || bed.open()) return Result.IGNORE;
        if (styles.open()) return styles.pick(mouseX(), mouseY()) ? Result.SUCCESS : Result.IGNORE;
        if (gallery.active()) return gallery.pick(mouseX(), mouseY()) ? Result.SUCCESS : Result.IGNORE;
        if (avenue != null || mouseX() < 0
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
        if (panes.open()) {
            panes.draw(sync.ready());
            return;
        }
        if (copies.open()) {
            copies.draw();
            return;
        }
        if (pair.open()) {
            pair.draw(camera.layout.plan);
            return;
        }
        if (bed.open()) {
            bed.draw();
            return;
        }
        if (trim.open()) {
            trim.draw();
            return;
        }
        if (styles.open()) {
            styles.draw(renderer, getArea().x, getArea().y);
            return;
        }
        if (gallery.active()) {
            gallery.draw();
            return;
        }
        if (avenue != null && avenue.interior != null) {
            renderer.render(avenue.interior, getArea().x, getArea().y, null, null);
            entryDetails();
            return;
        }
        if (inspecting()) interior.draw(camera.selected);
        else renderer.render(
            camera,
            getArea().x,
            getArea().y,
            camera.focus || avenue != null ? null : camera.pick(mouseX(), mouseY()),
            avenue);
        if (avenue != null) {
            if (avenue.stairs != null) stairDetails();
            else streetDetails();
            return;
        }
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
        int inset = upperView() ? 120 : streetAvailable() ? 56 : 0;
        if (upperView() && inBay()) pos = CampusPlan.label(sector());
        if (restoreRoom()) {
            GuiDraw.drawRect(1, 140, Scada.width(pos) + 6, 12, Scada.CANVAS);
            Scada.text(pos, 4, 142, Scada.TEXT);
        } else Scada.text(Scada.fit(pos, (inBay() ? 140 : 192) - inset), 2 + inset, 160, Scada.TEXT);
        if (arranging) {
            String hint = warning != null ? label(warning)
                : movingDoor() ? doorPosition(p)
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
