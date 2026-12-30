package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusLayout.Review;

/** One continuous two-wide route from the south ring to the next gallery via D6 or F6. */
final class CampusStair {

    static final class Step {

        final Part part;
        final boolean landing, unknown, blocked;

        Step(CampusLayout layout, Part part, boolean landing) {
            this(layout, part, landing, false);
        }

        Step(CampusLayout layout, Part part, boolean landing, boolean closed) {
            this.part = part;
            this.landing = landing;
            Part head = new Part(Kind.WALK, 4, 0, 0, part.x, part.z, part.width, part.depth, part.y + 1, 2);
            Review scan = layout.review(head);
            unknown = scan.missing != 0;
            blocked = closed || part.y > 253 || layout.protectedArea(head) || scan.solid > 0;
        }
    }

    final CampusLayout layout;
    final boolean east;
    final boolean closed;
    final int main, upper, rise;
    final List<Step> path = new ArrayList<>(64);
    int index, obstacle = -1, unknown;
    int bottom = -1, top = -1;

    CampusStair(CampusLayout layout, boolean east) {
        this.layout = layout;
        this.east = east;
        main = layout.floors.get(0).y;
        int next = -1;
        for (int i : layout.order) if (layout.floors.get(i).y > main) {
            next = i;
            break;
        }
        upper = next;
        rise = upper < 0 ? 0 : layout.floors.get(upper).y - main;
        closed = layout.protectedArea(new Part(Kind.CORE, 4, 0, east ? 4 : 3, east ? 87 : 51, 87, 6, 6, main, 1));
        if (rise < 3 || rise > 16) return;
        // The middle landing crosses above the lower one on a double switchback.
        int inner = east ? 87 : 55, direction = east ? 1 : -1;
        for (int x = 72; east ? x < inner : x > inner + 1; x += direction) add(x, 85, 1, 2, main, false);
        bottom = path.size();
        add(inner, 85, 2, 2, main, true);
        flights(east, main, rise, this::add);
        top = path.size() - 1;
        for (int x = inner + (east ? -1 : 2); east ? x >= 72 : x <= 72; x -= direction)
            add(x, 85, 1, 2, main + rise, x == 72);
    }

    interface Path {

        void add(int x, int z, int width, int depth, int y, boolean landing);
    }

    // Preview and the manual guide must agree on the turn, tread heights and exit.
    static void flights(boolean east, int main, int rise, Path path) {
        int inner = east ? 87 : 55, direction = east ? 1 : -1;
        int flights = rise <= 8 ? 2 : 4;
        int y = main;
        for (int flight = 0; flight < flights; flight++) {
            int steps = rise / flights + (flight < rise % flights ? 1 : 0);
            boolean outward = flight % 2 == 0;
            int edge = inner + (outward ? 0 : 4 * direction);
            for (int i = 1; i <= 4; i++)
                path.add(edge, outward ? 86 + i : 91 - i, 2, 1, y + (i * steps + 3) / 4, false);
            y += steps;
            for (int i = 0; i < 3; i++) path.add(
                edge + (outward ? 1 : -1) * direction * i * 2,
                outward ? 91 : 85,
                2,
                2,
                y,
                i == 1 || flight == flights - 1 && i == 2);
        }
    }

    private void add(int x, int z, int w, int d, int y, boolean landing) {
        Part part = new Part(Kind.WALK, 4, 0, 0, x, z, w, d, y, 1);
        boolean low = false;
        for (int i : layout.order) {
            Floor floor = layout.floors.get(i);
            // The core itself is open between the served levels. Check the arrival band too.
            if (floor.y > main + rise && floor.y <= y + 2) low = true;
        }
        Step step = new Step(layout, part, landing, low || closed && z >= 87);
        if (step.unknown) unknown++;
        if (obstacle < 0 && step.blocked) obstacle = path.size();
        path.add(step);
    }

    CampusWalk.Entry exit() {
        if (top < 0 || index > end()) return null;
        if (index == top) return east ? CampusWalk.Entry.F6 : CampusWalk.Entry.D6;
        return index == path.size() - 1 ? CampusWalk.Entry.E6 : null;
    }

    int end() {
        return obstacle < 0 ? path.size() - 1 : obstacle - 1;
    }

    boolean advance(int delta, boolean landing) {
        if (delta != -1 && delta != 1) return false;
        int next = index + delta;
        while (landing && next > 0 && next < end() && !path.get(next).landing) next += delta;
        if (next < 0 || next > end()) return false;
        index = next;
        return true;
    }

    Step current() {
        return path.isEmpty() ? null : path.get(index);
    }
}
