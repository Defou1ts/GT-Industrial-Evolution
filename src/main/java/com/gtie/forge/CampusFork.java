package com.gtie.forge;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;

/** Two pinned street approaches on the same storey, ending on a single landing. */
final class CampusFork {

    enum Branch {
        ALL,
        SECOND,
        COMMON,
        FIRST,
        BEFORE
    }

    static final int DOORS = 2 * CampusRooms.CAPACITY;
    final CampusJourney other;
    final int firstEnd;
    private final BitSet common;

    private CampusFork(CampusJourney other, int firstEnd, BitSet common) {
        this.other = other;
        this.firstEnd = firstEnd;
        this.common = common;
    }

    static int key(Part room) {
        return (room.bay.id - 30) * CampusRooms.CAPACITY + room.slot;
    }

    static Part door(CampusJourney journey, int key) {
        if (key < 0 || key >= DOORS || key(journey.street.approach.room) == key) return null;
        for (Part p : journey.street.layout.parts) {
            if (p.level == 0 && p.room()
                && p.bay != null
                && key(p) == key
                && CampusAvenue.entrance(p)
                    .pinned())
                return p;
        }
        return null;
    }

    // Derive both walks from one authorized layout. The same page gives them the same live E6 anchor.
    static CampusSpan design(CampusJourney journey, int side, Finish finish, int key) {
        if (journey == null) return null;
        Part second = door(journey, key);
        if (second == null) return null;
        CampusSpan base = CampusSpan.design(journey, side, finish, true);
        if (base == null) return null;
        CampusService street = CampusService.street(journey.street.layout, second);
        CampusJourney other = CampusJourney.select(street, journey.level, journey.destination);
        CampusSpan addition = CampusSpan.design(other, side, finish, true);
        return combine(base, addition);
    }

    static CampusSpan combine(CampusSpan base, CampusSpan addition) {
        if (base == null || addition == null
            || !base.lower
            || !addition.lower
            || base.pair != null
            || addition.pair != null
            || base.side != addition.side
            || base.journey.street.layout != addition.journey.street.layout
            || base.journey.level != addition.journey.level
            || key(base.journey.street.approach.room) == key(addition.journey.street.approach.room)) return null;

        CampusSpan result = new CampusSpan(base.journey, base.side, base.finish, true, false);
        result.pads.addAll(base.pads);
        result.sectors.addAll(base.sectors);
        Map<Pos, Integer> byPosition = new HashMap<>();
        for (int i = 0; i < base.pads.size(); i++) byPosition.put(base.pads.get(i).pos, i);
        BitSet overlap = new BitSet();
        int landing = 0;
        for (Pad pad : addition.pads) {
            Integer at = byPosition.get(pad.pos);
            if (at != null) {
                Pad old = base.pads.get(at);
                if (old.target != pad.target || old.shared != pad.shared) return null;
                if (old.shared) landing++;
                overlap.set(at);
            } else {
                if (pad.shared || result.pads.size() >= CampusSpan.LIMIT) return null;
                result.pads.add(pad);
                if (!result.sectors.contains(pad.sector)) result.sectors.add(pad.sector);
            }
        }
        if (landing != 20) return null;
        result.pair = new CampusFork(addition.journey, base.pads.size(), overlap);
        return result;
    }

    Branch branch(int index) {
        return index >= firstEnd ? Branch.SECOND : common.get(index) ? Branch.COMMON : Branch.FIRST;
    }
}
