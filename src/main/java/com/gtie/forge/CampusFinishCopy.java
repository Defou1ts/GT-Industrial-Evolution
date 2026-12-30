package com.gtie.forge;

import java.util.Collections;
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
    final Part source, before, focus;
    private final EnumSet<Layer> layers;
    private final EnumSet<Layer> differences = EnumSet.noneOf(Layer.class);
    Part after;
    CampusFloors proposal;
    String error;

    CampusFinishCopy(CampusDirectory directory, Part target) {
        layout = directory.layout;
        source = directory.source;
        before = target;
        focus = directory.focus;
        for (Layer layer : Layer.values()) if (differs(source, before.bay, before.slot, layer)) differences.add(layer);
        // Preserve a previously chosen setting across rooms where it happens to match.
        layers = directory.selection(differences);
        update();
    }

    static boolean differs(Part source, Bay bay, int slot, Layer layer) {
        if (layer == Layer.FITTINGS) return source.bay.interior(source.slot) != bay.interior(slot);
        Room from = source.roomData(), to = bay.room(slot);
        return ((from.finish ^ to.finish) & layer.mask) != 0 || layer == Layer.WINDOWS && from.panes != to.panes
            || layer == Layer.LEDGE && from.trim != to.trim;
    }

    EnumSet<Layer> selection() {
        return layers.clone();
    }

    boolean differs(Layer layer) {
        return differences.contains(layer);
    }

    boolean includes(Layer layer) {
        return differs(layer) && layers.contains(layer);
    }

    boolean empty() {
        return Collections.disjoint(layers, differences);
    }

    boolean toggle(Layer layer) {
        if (!differs(layer)) return false;
        if (!layers.remove(layer)) layers.add(layer);
        update();
        return true;
    }

    boolean toggleAll() {
        boolean select = empty();
        layers.clear();
        if (select) layers.addAll(differences);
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
            if (!differs(layer)) continue;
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
