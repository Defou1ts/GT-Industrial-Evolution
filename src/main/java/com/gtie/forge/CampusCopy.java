package com.gtie.forge;

import java.util.List;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.CopyDoor;
import com.gtie.forge.CampusRooms.Room;

/** Local alternatives for a single parcel. The model and undo stack only change on explicit acceptance. */
final class CampusCopy {

    final CampusLayout layout;
    final Part source;
    final int slot;
    private List<Bay> options;
    private int index;
    int turns;
    CopyDoor door = CopyDoor.DEFAULT;
    Part target, lane;
    CampusFloors proposal;
    String error;
    int solid, missing;

    CampusCopy(CampusLayout layout, Part source) {
        this.layout = layout;
        this.source = source;
        slot = source.bay.size();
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
        options = source.bay.copies(source.slot, turns, door, layout::copyClear);
        // Keep the same center when possible, even if changing the entrance reorders the options.
        if (target == null || options.isEmpty()) select(0);
        else nearest(target.centerX() - source.bay.left, target.centerZ() - source.bay.north);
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
            error = slot == CampusRooms.CAPACITY ? "full" : "copySpace";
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
