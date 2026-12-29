package com.gtie.forge;

import java.util.EnumSet;

import com.gtie.forge.CampusFinishCopy.Layer;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Bay;

/** A floor address is independent of the 3D camera and of the order of the room slots. */
final class CampusDirectory {

    final CampusLayout layout;
    final Part source, focus;
    private final EnumSet<Layer> repeat;
    private final int[] differences = new int[36];
    private int differentRooms;
    final Bay[] parcels;
    int rank;
    int cell = -1;
    Part selected;
    Review review;

    CampusDirectory(CampusLayout layout, int level, Part focus, boolean arranging) {
        this(layout, level, focus, arranging ? focus : null, null);
    }

    private CampusDirectory(CampusLayout layout, int level, Part focus, Part source, EnumSet<Layer> repeat) {
        this.focus = focus;
        this.repeat = repeat;
        this.layout = layout;
        parcels = index(layout);
        for (int i = 0; i < layout.order.length; i++) if (layout.order[i] == level) rank = i;
        this.source = source;
        compareFloor();
        if (focus != null && focus.bay != null && focus.level == level) {
            cell = CampusCopy.cell(focus.bay);
            select(focus.slot);
        }
    }

    // Only the accepted proposal may seed another preview. Rebind both doors to the new layout,
    // including the case where refitting a sibling replaced the donor's bay.
    static CampusDirectory resume(CampusFinishCopy accepted, CampusLayout next, Part last) {
        if (next.plan != accepted.layout.plan || next.page != accepted.layout.page
            || next.floors != accepted.proposal
            || last == null
            || last.bay == null
            || last.bay.id != accepted.before.bay.id
            || last.slot != accepted.before.slot
            || !next.parts.contains(last)) return null;
        Part donor = accepted.source;
        for (Part p : next.parts) {
            if (!p.room() || p.bay == null || p.bay.id != donor.bay.id || p.slot != donor.slot) continue;
            if (p.number != donor.number || !p.roomData()
                .same(donor.roomData())
                || p.bay.interior(p.slot) != donor.bay.interior(donor.slot)
                || !next.clearSlot(p.bay, p.slot)) return null;
            CampusDirectory result = new CampusDirectory(next, last.level, last, p, accepted.selection());
            return result.selected == last && result.parcels[36 * p.level + CampusCopy.cell(p.bay)] == p.bay ? result
                : null;
        }
        return null;
    }

    boolean repeating() {
        return repeat != null;
    }

    EnumSet<Layer> selection(EnumSet<Layer> differences) {
        return (repeating() ? repeat : differences).clone();
    }

    // A partial parcel could disclose hidden rooms through its other slots. Only publish complete parcels.
    static Bay[] index(CampusLayout layout) {
        Bay[] entries = new Bay[36 * layout.floors.size()];
        int[] visible = new int[entries.length];
        for (Part part : layout.parts) {
            if (!part.room() || part.bay == null) continue;
            int i = part.level * 36 + CampusCopy.cell(part.bay);
            visible[i] |= 1 << part.slot;
            if (visible[i] == (1 << part.bay.size()) - 1) entries[i] = part.bay;
        }
        return entries;
    }

    int level() {
        return layout.order[rank];
    }

    Bay parcel(int address) {
        return address < 0 || address >= 36 ? null : parcels[36 * level() + address];
    }

    boolean browse(int delta) {
        if (rank + delta < 0 || rank + delta >= layout.order.length) return false;
        int number = selected == null ? -1 : selected.number;
        rank += delta;
        compareFloor();
        Bay bay = parcel(cell);
        if (bay != null) for (int slot = 0; slot < bay.size(); slot++) {
            if (bay.part(layout.floors, slot, false).number == number) return select(slot);
        }
        // Never substitute an unrelated room at the same slot when the previous door is absent.
        clear();
        return true;
    }

    boolean pick(int address) {
        if (address < 0 || address >= 36) return false;
        cell = address;
        select(0);
        return true;
    }

    private void clear() {
        selected = null;
        review = null;
    }

    // Coordinates are local to a single 20 by 20 parcel, with half-open room edges.
    boolean footprint(int x, int z) {
        Bay bay = parcel(cell);
        if (bay == null || x < 0 || z < 0 || x >= 20 || z >= 20) return false;
        for (int i = 0; i < bay.size(); i++) {
            CampusRooms.Room r = bay.room(i);
            if (x >= r.x && x < r.x + r.w && z >= r.z && z < r.z + r.d) return select(i);
        }
        return false;
    }

    boolean select(int slot) {
        clear();
        Bay bay = parcel(cell);
        if (bay == null || slot < 0 || slot >= bay.size() || !layout.clearSlot(bay, slot)) return false;
        for (Part p : layout.parts) if (p.room() && p.bay == bay && p.slot == slot) {
            selected = p;
            review = layout.review(p);
            return true;
        }
        return false;
    }

    String issue() {
        if (cell < 0) return "copyChoose";
        if (selected == null) return parcel(cell) == null ? "roomClosed" : "pickDoor";
        if (source == null) return null;
        if (repeating()) {
            if (source == selected) return "dressSource";
            if (selected.roomData()
                .pinned()) return "swapPinned";
            return null;
        }
        if (source.roomData()
            .pinned()) return "movePinned";
        if (source.bay.id == selected.bay.id) return "movePick";
        if (selected.roomData()
            .pinned()) return "swapPinned";
        if (parcels[36 * source.level + CampusCopy.cell(source.bay)] != source.bay) return "guard";
        return null;
    }

    boolean canCopyFinish() {
        return source != null && selected != null
            && (source.bay != selected.bay || source.slot != selected.slot)
            && !selected.roomData()
                .pinned()
            && parcels[36 * source.level + CampusCopy.cell(source.bay)] == source.bay
            && parcel(cell) == selected.bay;
    }

    CampusFinishCopy copyFinish() {
        return canCopyFinish() ? new CampusFinishCopy(this, selected) : null;
    }

    // One bit per door on the current floor. Differences are design hints only. Check the
    // actual proposal (frontage, restrictions, limits) on demand, never in the render loop.
    private void compareFloor() {
        if (!repeating()) return;
        differentRooms = 0;
        for (int i = 0; i < differences.length; i++) {
            differences[i] = 0;
            Bay bay = parcel(i);
            if (bay == null) continue;
            for (int slot = 0; slot < bay.size(); slot++) {
                if (bay.room(slot)
                    .pinned() || !layout.clearSlot(bay, slot)) continue;
                for (Layer layer : repeat) if (CampusFinishCopy.differs(source, bay, slot, layer)) {
                    differences[i] |= 1 << slot;
                    differentRooms++;
                    break;
                }
            }
        }
    }

    int differentRooms() {
        return differentRooms;
    }

    int differentSlots(int address) {
        return address < 0 || address >= differences.length ? 0 : differences[address];
    }

    CampusFinishCopy nextDifference() {
        if (differentRooms == 0) return null;
        int size = CampusRooms.CAPACITY;
        int start = cell * size + (selected == null ? -1 : selected.slot);
        int count = differences.length * size;
        for (int i = 1; i <= count; i++) {
            int next = (start + i) % count;
            int slot = next % size;
            if ((differences[next / size] & 1 << slot) == 0) continue;
            cell = next / size;
            return select(slot) ? copyFinish() : null;
        }
        return null;
    }

    // User-triggered only. Walk at most seven other floors in elevation order. Never substitute
    // a different door or change the directory selection on a miss.
    CampusFinishCopy matchingDoor(int direction) {
        if (!repeating() || selected == null || (direction != -1 && direction != 1)) return null;
        for (int i = rank + direction; i >= 0 && i < layout.order.length; i += direction) {
            Bay bay = parcels[36 * layout.order[i] + cell];
            if (bay == null) continue;
            for (Part candidate : layout.parts) {
                if (candidate.bay != bay || !candidate.room()
                    || candidate.number != selected.number
                    || candidate == source
                    || candidate.roomData()
                        .pinned()
                    || !layout.clearSlot(bay, candidate.slot)) continue;
                CampusFinishCopy copy = new CampusFinishCopy(this, candidate);
                if (copy.proposal == null) break;
                rank = i;
                compareFloor();
                selected = candidate;
                review = layout.review(candidate);
                return copy;
            }
        }
        return null;
    }

    CampusExchange exchange(boolean refit) {
        if (repeating() || source == null || issue() != null) return null;
        return new CampusExchange(new CampusCopy(this), selected.slot, refit);
    }
}
