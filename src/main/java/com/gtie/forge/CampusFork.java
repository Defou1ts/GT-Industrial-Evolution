package com.gtie.forge;

import java.util.BitSet;
import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.PlatformDraft.Finish;

/** Two or three pinned street approaches on the same storey, ending on a single landing. */
final class CampusFork {

    enum Branch {

        ALL,
        SECOND,
        COMMON,
        FIRST,
        BEFORE,
        THIRD,
        FIRST_SECOND(THIRD),
        FIRST_THIRD(SECOND),
        SECOND_THIRD(FIRST);

        final Branch deferred;

        Branch() {
            this(null);
        }

        Branch(Branch deferred) {
            this.deferred = deferred;
        }
    }

    static final int DOORS = 2 * CampusRooms.CAPACITY;
    // Legacy keys 0..7 identify a single additional door. Bit 6 tags two ordered
    // three-bit keys in the same byte. Keep the order for the staged bill and resume.
    private static final int TRIPLE = 64;
    final CampusJourney other, third;
    final int firstEnd, secondEnd;
    private final BitSet common;

    private CampusFork(CampusSpan base, CampusJourney addition, BitSet common) {
        CampusFork previous = base.pair;
        other = previous == null ? addition : previous.other;
        third = previous == null ? null : addition;
        firstEnd = previous == null ? base.pads.size() : previous.firstEnd;
        secondEnd = base.pads.size();
        this.common = common;
    }

    static int pack(int second, int third) {
        if (second < 0 || second >= DOORS || third < 0 || third >= DOORS || second == third) return -1;
        return TRIPLE | second << 3 | third;
    }

    static boolean triple(int address) {
        return address >= TRIPLE && address < 2 * TRIPLE;
    }

    static boolean valid(int first, int address) {
        if (!triple(address)) return address >= 0 && address < DOORS && address != first;
        int second = (address >> 3) & 7, third = address & 7;
        return first != second && first != third && second != third;
    }

    int address() {
        int second = key(other.street.approach.room);
        return third == null ? second : pack(second, key(third.street.approach.room));
    }

    int thirdNumber() {
        return third == null ? -1 : third.street.approach.room.number;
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

    // Use one authorized layout, including the same E6 anchor, for every walk.
    static CampusSpan design(CampusJourney journey, int side, Finish finish, int address) {
        if (journey == null || !valid(key(journey.street.approach.room), address)) return null;
        CampusSpan base = CampusSpan.design(journey, side, finish, true);
        if (triple(address)) base = extend(base, (address >> 3) & 7);
        return extend(base, address & 7);
    }

    private static CampusSpan extend(CampusSpan base, int key) {
        if (base == null) return null;
        CampusJourney journey = base.journey;
        Part room = door(journey, key);
        if (room == null) return null;
        CampusService street = CampusService.street(journey.street.layout, room);
        CampusJourney other = CampusJourney.select(street, journey.level, journey.destination);
        return combine(base, CampusSpan.design(other, base.side, base.finish, true));
    }

    static CampusSpan combine(CampusSpan base, CampusSpan addition) {
        if (base == null || addition == null
            || !base.lower
            || !addition.lower
            || base.pair != null && (base.pair.third != null
                || key(base.pair.other.street.approach.room) == key(addition.journey.street.approach.room))
            || base.finish != addition.finish
            || base.journey.destination != addition.journey.destination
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
        BitSet overlap = base.pair == null ? new BitSet() : (BitSet) base.pair.common.clone();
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
        result.pair = new CampusFork(base, addition.journey, overlap);
        return result;
    }

    Branch branch(int index) {
        if (common.get(index)) return Branch.COMMON;
        if (third != null && index >= secondEnd) return Branch.THIRD;
        return index >= firstEnd ? Branch.SECOND : Branch.FIRST;
    }
}
