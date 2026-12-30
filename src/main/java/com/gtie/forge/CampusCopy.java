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
    // Index the small set of visible parcels, never the blocks within a floor.
    private final Bay[] parcels;
    int mapRank;
    boolean moving;
    private boolean fullHeight;
    private final int replacement;
    final boolean refit;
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
        replacement = -1;
        refit = false;
        this.layout = layout;
        this.source = source;
        parcels = CampusDirectory.index(layout);
        fullHeight = source.roomData().tall;
        destination = source.bay;
        locate();
        recalculate();
    }

    // An exact room address bypasses the append/copy search. Only the paired proposal is actionable.
    CampusCopy(CampusDirectory directory) {
        layout = directory.layout;
        source = directory.source;
        parcels = directory.parcels;
        destination = directory.selected.bay;
        mapRank = directory.rank;
        options = Collections.emptyList();
        replacement = -1;
        refit = false;
    }

    // The parcel index is immutable for the life of this preview. Neither half may be accepted alone.
    CampusCopy(CampusCopy base, Part from, Part to, boolean refit) {
        layout = base.layout;
        parcels = base.parcels;
        source = from;
        destination = to.bay;
        this.refit = refit;
        replacement = to.slot;
        fullHeight = from.roomData().tall;
        if (!refit && destination.template == CampusStyle.HYBRID) door = CopyDoor.X;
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

    void locate() {
        for (int i = 0; i < layout.order.length; i++) if (layout.order[i] == destination.level) mapRank = i;
    }

    int mapLevel() {
        return layout.order[mapRank];
    }

    boolean browse(int step) {
        int next = mapRank + step;
        if (next < 0 || next >= layout.order.length) return false;
        mapRank = next;
        return true;
    }

    Bay parcel(int cell) {
        return cell >= 0 && cell < 36 ? parcels[36 * mapLevel() + cell] : null;
    }

    private String sourceIssue() {
        if (source.roomData()
            .pinned()) return "movePinned";
        Bay original = parcels[36 * source.level + cell(source.bay)];
        return original == null || !original.same(source.bay) ? "guard" : null;
    }

    String moveIssue() {
        String issue = sourceIssue();
        return issue != null ? issue : source.bay.size() == 1 ? "moveLast" : null;
    }

    void toggleMove() {
        moving = !moving;
        recalculate();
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

    boolean canRaise() {
        return destination.setback() > 0 && layout.floors.get(destination.level).height > 1;
    }

    int height() {
        int height = layout.floors.get(destination.level).height;
        return fullHeight ? height : Math.max(1, height - destination.setback());
    }

    void toggleHeight() {
        if (!canRaise()) return;
        fullHeight = !fullHeight;
        recalculate();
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
        slot = replacement < 0 ? destination.size() : replacement;
        if (replacement >= 0) {
            String issue = sourceIssue();
            if (issue != null || destination.id == source.bay.id || destination.room(slot) == null) {
                refuse(issue != null ? issue : "movePick");
                return;
            }
            if (destination.room(slot)
                .pinned()) {
                refuse("swapPinned");
                return;
            }
        }
        if (moving) {
            String issue = moveIssue();
            if (issue != null || destination.id == source.bay.id) {
                refuse(issue != null ? issue : "movePick");
                return;
            }
        }
        Room pattern = source.roomData()
            .fullHeight(fullHeight && canRaise());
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
        if (refit) {
            Bay dressed = destination.refit(slot, pattern);
            if (dressed == null || !layout.clearSlot(dressed, slot)) {
                refuse("guard");
                return;
            }
            options = Collections.singletonList(dressed);
        } else {
            options = destination
                .placements(slot, pattern, turns, door, candidate -> layout.clearSlot(candidate, slot));
        }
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
        if (replacement >= 0) {
            error = lane == null ? "swapDoor" : null;
            return;
        }
        CampusFloors next = layout.floors.patch(bay.id, bay);
        if (moving && next != null) {
            // Both edits must survive the same validation and one undo. Never publish the intermediate copy.
            Bay kept = source.bay.without(source.slot);
            next = kept == null ? null : next.patch(source.bay.id, kept);
        }
        error = next == null ? "limit" : !layout.canEdit(next) ? "guard" : null;
        if (error == null) proposal = next;
    }

    private void review(Part part) {
        Review data = layout.review(part);
        missing += data.missing;
        solid += data.solid;
    }

    String bounds(boolean alongX) {
        return bounds(layout.plan, target, alongX);
    }

    static String bounds(CampusPlan plan, Part target, boolean alongX) {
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
