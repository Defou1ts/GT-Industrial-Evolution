package com.gtie.forge;

import java.util.Collections;
import java.util.List;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.CopyDoor;
import com.gtie.forge.CampusRooms.Room;

/**
 * On-demand alternatives for one destination on the selected floor. The model and undo stack only change on explicit
 * acceptance.
 */
final class CampusCopy {

    final CampusLayout layout;
    final Part source;
    // Existing floor parts only. A partially hidden parcel cannot accept a layout change.
    private final Bay[] parcels = new Bay[36];
    Bay destination;
    int slot;
    private List<Bay> options;
    private int index;
    private boolean localFittings;
    int turns;
    CopyDoor door = CopyDoor.DEFAULT;
    Part target, lane;
    CampusFloors proposal;
    String error;
    int solid, missing;

    CampusCopy(CampusLayout layout, Part source) {
        this.layout = layout;
        this.source = source;
        int[] visible = new int[parcels.length];
        for (Part part : layout.parts) {
            if (!part.room() || part.bay == null || part.level != source.level) continue;
            int i = cell(part.bay);
            if (++visible[i] == part.bay.size()) parcels[i] = part.bay;
        }
        destination = source.bay;
        recalculate();
    }

    // Two columns and rows of parcels in each 48-block district. The label is the center chunk.
    static int cell(Bay bay) {
        return (bay.district / 3 * 2 + bay.q / 2) * 6 + bay.district % 3 * 2 + bay.q % 2;
    }

    static String address(int cell) {
        int x = cell % 6, z = cell / 6;
        return CampusPlan.label((z / 2 * 3 + z % 2 * 2) * 9 + x / 2 * 3 + x % 2 * 2);
    }

    Bay parcel(int cell) {
        return cell >= 0 && cell < parcels.length ? parcels[cell] : null;
    }

    boolean choose(int cell) {
        Bay next = parcel(cell);
        if (next == null) return false;
        if (next != destination) {
            destination = next;
            localFittings = false;
            target = null;
            recalculate();
        }
        return true;
    }

    Part neighbor(int i) {
        return destination.part(layout.floors, i, false);
    }

    boolean canAdapt() {
        return source.bay.interior(source.slot) != destination.standard() && destination.id != source.bay.id;
    }

    void switchFittings() {
        if (!canAdapt()) return;
        localFittings = !localFittings;
        recalculate();
    }

    int count() {
        return options.size();
    }

    int index() {
        return index;
    }

    Room option(int i) {
        return options.get(i)
            .room(slot);
    }

    void turn() {
        turns = (turns + 1) & 3;
        recalculate();
    }

    void cycleDoor() {
        door = door == CopyDoor.DEFAULT ? CopyDoor.X : door == CopyDoor.X ? CopyDoor.Z : CopyDoor.DEFAULT;
        recalculate();
    }

    private void recalculate() {
        slot = destination.size();
        Room pattern = source.roomData();
        CampusStyle fittings = source.bay.interior(source.slot);
        if (slot == CampusRooms.CAPACITY) {
            refuse("full");
            return;
        }
        if (pattern.panes != 0 && !destination.frontage()) {
            refuse("copyWindows");
            return;
        }
        if (localFittings) pattern = pattern.decorate(pattern.finish & 63);
        else if (pattern.interior() == 0 && fittings != destination.standard()) {
            // Only A, B and C fit the existing two-bit override. Never silently change an orbital room.
            if (fittings == CampusStyle.ORBITAL) {
                refuse("copyOrbital");
                return;
            }
            pattern = pattern.decorate(pattern.finish | fittings.code << 6);
        }
        options = destination.copies(pattern, turns, door, layout::copyClear);
        // Keep the same center when possible, even if changing the entrance reorders the options.
        if (target == null || options.isEmpty()) select(0);
        else nearest(target.centerX() - destination.left, target.centerZ() - destination.north);
    }

    private void refuse(String reason) {
        options = Collections.emptyList();
        select(0);
        error = reason;
    }

    void nearest(int x, int z) {
        int best = 0, distance = Integer.MAX_VALUE;
        for (int i = 0; i < count(); i++) {
            Room r = option(i);
            int dx = r.x + r.w / 2 - x, dz = r.z + r.d / 2 - z;
            int cost = dx * dx + dz * dz;
            if (cost < distance) {
                best = i;
                distance = cost;
            }
        }
        select(best);
    }

    void step(int delta) {
        if (count() > 0) select(Math.floorMod(index + delta, count()));
    }

    private void select(int at) {
        index = at;
        target = lane = null;
        proposal = null;
        solid = missing = 0;
        if (options.isEmpty()) {
            error = "copySpace";
            return;
        }
        Bay bay = options.get(at);
        target = bay.part(layout.floors, slot, false);
        lane = bay.part(layout.floors, slot, true);
        review(target);
        if (lane != null) review(lane);
        CampusFloors next = layout.floors.patch(bay.id, bay);
        error = next == null ? "limit" : !layout.canEdit(next) ? "guard" : null;
        if (error == null) proposal = next;
    }

    private void review(Part part) {
        Review data = layout.review(part);
        missing += data.missing;
        solid += data.solid;
    }

    String bounds(boolean alongX) {
        CampusPlan plan = layout.plan;
        int start = alongX ? plan.west + target.x : plan.north + target.z;
        return (alongX ? "X " : "Z ") + start + " … " + (start + (alongX ? target.width : target.depth) - 1);
    }

    String sectors() {
        CampusPlan p = layout.plan;
        int x = p.west + target.x, z = p.north + target.z;
        int first = p.sector(x, z), last = p.sector(x + target.width - 1, z + target.depth - 1);
        return CampusPlan.label(first) + (last == first ? "" : "–" + CampusPlan.label(last));
    }
}
