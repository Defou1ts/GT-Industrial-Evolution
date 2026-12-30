package com.gtie.forge;

import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;

/** Two independently positioned arrivals, validated and applied as one draft. */
final class CampusExchange {

    final CampusCopy base;
    final CampusCopy forward, back;
    final Part partner;
    final boolean refit;
    CampusFloors proposal;
    String error;

    CampusExchange(CampusCopy base, int slot, boolean refit) {
        this.base = base;
        this.refit = refit;
        partner = base.neighbor(slot);
        forward = new CampusCopy(base, base.source, partner, refit);
        back = new CampusCopy(base, partner, base.source, refit);
        check();
    }

    CampusExchange next() {
        return new CampusExchange(base, (partner.slot + 1) % base.destination.size(), refit);
    }

    CampusCopy other(CampusCopy active) {
        return active == forward ? back : forward;
    }

    void check() {
        proposal = null;
        error = forward.error != null ? forward.error : back.error;
        if (error != null) return;
        Bay a = forward.target.bay, b = back.target.bay;
        CampusFloors initial = base.layout.floors;
        CampusFloors next = initial.patch(a.id, a);
        if (next != null) next = next.patch(b.id, b);
        if (next == null) error = "limit";
        else if (!base.layout.canEdit(next)) error = "guard";
        else if (a.same(forward.destination) && b.same(back.destination)) error = "swapSame";
        else proposal = next;
    }
}
