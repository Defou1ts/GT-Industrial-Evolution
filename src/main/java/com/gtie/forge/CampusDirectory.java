package com.gtie.forge;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;
import com.gtie.forge.CampusRooms.Bay;

/** A floor address is independent of the 3D camera and of the order of the room slots. */
final class CampusDirectory {

    final CampusLayout layout;
    final Part source;
    final Bay[] parcels;
    int rank;
    int cell = -1;
    Part selected;
    Review review;

    CampusDirectory(CampusLayout layout, int level, Part focus, boolean arranging) {
        this.layout = layout;
        parcels = index(layout);
        for (int i = 0; i < layout.order.length; i++) if (layout.order[i] == level) rank = i;
        source = arranging ? focus : null;
        if (focus != null && focus.bay != null && focus.level == level) {
            cell = CampusCopy.cell(focus.bay);
            select(focus.slot);
        }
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
        return canCopyFinish() ? new CampusFinishCopy(this) : null;
    }

    CampusExchange exchange(boolean refit) {
        if (source == null || issue() != null) return null;
        return new CampusExchange(new CampusCopy(this), selected.slot, refit);
    }
}
