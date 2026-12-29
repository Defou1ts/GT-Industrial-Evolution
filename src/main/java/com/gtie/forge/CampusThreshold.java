package com.gtie.forge;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** The two lanes through the three X columns already checked by the first frontage band. */
final class CampusThreshold {

    static final int SITES = 6;
    final CampusPanels sheet;
    final int first, inward;
    int site;
    boolean inside, dusk;

    static boolean available(Part room) {
        if (!CampusPanels.eligible(room)) return false;
        int door = CampusAvenue.opening(room) - room.z;
        return door > 0 && door < room.depth;
    }

    CampusThreshold(CampusPanels sheet) {
        if (!available(sheet.room) || sheet.mask != 0) throw new IllegalArgumentException("Missing street entrance");
        this.sheet = sheet;
        inward = sheet.room.bay.id == 30 ? -1 : 1;
        first = CampusAvenue.opening(sheet.room) - sheet.room.z - 1;
        site = sheet.selected == sheet.panel(first + 1) && sheet.selected != sheet.panel(first) ? 3 : 2;
    }

    // Screen order reverses with the camera, but the remembered world position must not.
    int order(int index) {
        return (inward < 0) != inside ? index ^ 1 : index;
    }

    int column(int index) {
        return first + index % 2;
    }

    Pos floor(int index) {
        return new Pos(
            sheet.layout.plan.dimension,
            sheet.x + (index / 2 - 1) * inward,
            sheet.room.y,
            sheet.z + column(index));
    }

    int index(Pos p) {
        if (p == null || p.dimension != sheet.layout.plan.dimension || p.y < sheet.room.y || p.y > sheet.room.y + 2)
            return -1;
        int lane = p.z - sheet.z - first;
        int step = (p.x - sheet.x) * inward + 1;
        return lane >= 0 && lane < 2 && step >= 0 && step < 3 ? step * 2 + lane : -1;
    }

    // Any failure leaves the other five positions unconfirmed. Do not infer a clear path from a partial page.
    char mark(int index, Bill result) {
        if (result == null) return '?';
        if (result.issue == Issue.CLEAR) return '+';
        return index(result.problem) == index ? '!' : '?';
    }

    int light(int lane) {
        int j = lane == 0 ? 1 : sheet.room.depth - 2;
        return sheet.cell(j, sheet.room.height - 1, 0) == Cell.GLOW ? j : -1;
    }

    int state() {
        return site + (inside ? 8 : 0) + (dusk ? 16 : 0);
    }

    boolean restore(int state) {
        if (state < 0 || state >= 32 || (state & 7) >= SITES) return false;
        site = state & 7;
        inside = (state & 8) != 0;
        dusk = (state & 16) != 0;
        return true;
    }
}
