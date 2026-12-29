package com.gtie.forge;

import java.util.EnumSet;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Room;

/** One existing door receives selected settings. The donor is read-only, even in the same parcel. */
final class CampusFinishCopy {

    enum Layer {

        FITTINGS("copyFit", 192),
        WALL("wallShort", 3),
        LIGHT("trimLight", 12),
        WINDOWS("dressGlass", 16),
        PLANTS("plants", 32),
        LEDGE("dressTrim", 0);

        final String key;
        final int mask;

        Layer(String key, int mask) {
            this.key = key;
            this.mask = mask;
        }
    }

    final CampusLayout layout;
    final Part source, before;
    private final EnumSet<Layer> layers = EnumSet.allOf(Layer.class);
    private final EnumSet<Layer> differences = EnumSet.noneOf(Layer.class);
    Part after;
    CampusFloors proposal;
    String error;

    CampusFinishCopy(CampusDirectory directory) {
        layout = directory.layout;
        source = directory.source;
        before = directory.selected;
        Room from = source.roomData(), to = before.roomData();
        for (Layer layer : Layer.values()) {
            if (layer == Layer.FITTINGS ? source.bay.interior(source.slot) != before.bay.interior(before.slot)
                : ((from.finish ^ to.finish) & layer.mask) != 0 || layer == Layer.WINDOWS && from.panes != to.panes
                    || layer == Layer.LEDGE && from.trim != to.trim)
                differences.add(layer);
        }
        layers.retainAll(differences);
        update();
    }

    boolean differs(Layer layer) {
        return differences.contains(layer);
    }

    boolean includes(Layer layer) {
        return layers.contains(layer);
    }

    boolean empty() {
        return layers.isEmpty();
    }

    boolean toggle(Layer layer) {
        if (!differs(layer)) return false;
        if (!layers.remove(layer)) layers.add(layer);
        update();
        return true;
    }

    boolean toggleAll() {
        if (empty()) layers.addAll(differences);
        else layers.clear();
        update();
        return true;
    }

    // Rebuild from the unchanged destination every time, including after an incompatible choice.
    private void update() {
        proposal = null;
        after = null;
        error = prepare();
    }

    private String prepare() {
        if (differences.isEmpty()) return "swapSame";
        if (empty()) return "dressChoose";
        Room old = before.roomData(), donor = source.roomData();
        if (old.pinned()) return "swapPinned";
        int finish = old.finish;
        for (Layer layer : layers) {
            if (layer == Layer.FITTINGS) {
                CampusStyle style = source.bay.interior(source.slot);
                // Auto means the destination default. Orbital cannot be stored in a two-bit override.
                if (style == before.bay.standard()) finish &= 63;
                else if (style == CampusStyle.ORBITAL) return "copyOrbital";
                else finish = (finish & 63) | (style.code << 6);
            } else finish = (finish & ~layer.mask) | (donor.finish & layer.mask);
        }
        int panes = includes(Layer.WINDOWS) ? donor.panes : old.panes;
        if (panes != 0 && !before.bay.frontage()) return "copyWindows";
        Room pattern = old.decorate(finish)
            .windows(panes)
            .withTrim(includes(Layer.LEDGE) ? donor.trim : old.trim);
        Bay changed = before.bay.refit(before.slot, pattern);
        if (changed == null || !layout.clearSlot(changed, before.slot)) return "guard";
        if (changed.part(layout.floors, before.slot, true) == null) return "swapDoor";
        CampusFloors next = layout.floors.patch(changed.id, changed);
        if (next == null) return "limit";
        if (!layout.canEdit(next)) return "guard";
        after = changed.part(next, before.slot, false);
        proposal = next;
        return null;
    }
}
