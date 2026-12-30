package com.gtie.forge;

import com.gtie.forge.Survey.Cell;

/** A planted access road ending in a glazed, through-running control room. No network operations. */
final class ControlWalk {

    static final int FIRST = 65, LAST = 80;

    private ControlWalk() {}

    static boolean valid(int style, int width, int depth, int y) {
        return style >= FIRST && style <= LAST && WorkshopBay.valid(width, depth, y) && width >= 6 && depth >= 4;
    }

    static int panelZ(PlatformDraft plan) {
        return plan.bay.option(WorkshopBay.FACE) ? 0 : plan.depth - 1;
    }

    static boolean margin(PlatformDraft plan, int x, int y, int z, Cell actual) {
        // Only the socket directly behind the terminal can contain an existing owned data cable.
        if (actual == Cell.CABLE) {
            int rear = panelZ(plan) == 0 ? -1 : plan.depth;
            return x == plan.width - 2 && y == 1 && z == rear;
        }
        if (!WorkshopBay.margin(actual, y)) return false;
        boolean entrance = (x < 0 || x == plan.width) && z > 0 && z < plan.depth - 1;
        return !entrance || y != 0 || actual != Cell.AIR;
    }

    static Cell target(PlatformDraft plan, int x, int y, int z) {
        WorkshopBay bay = plan.bay;
        boolean edge = z == 0 || z == plan.depth - 1;
        boolean room = x >= plan.width - 3;
        boolean center = x == plan.width - 2;
        if (y == 0) {
            if (edge) return bay.frame;
            if (!room && x % 3 == 1 && z == 1) return bay.band;
            return plan.finish.cell;
        }
        if (!room) {
            if (y != 1 || !edge) return Cell.AIR;
            // Permanent player-placed foliage. No soil, saplings or growth into access paths.
            if (x % 3 != 1) return Cell.HEDGE;
            return z == panelZ(plan) || bay.option(WorkshopBay.LIGHT) ? Cell.GLOW : bay.band;
        }
        if (y == 3) {
            if (edge) return center ? bay.band : bay.frame;
            if (center && (z == 1 || z == plan.depth - 2 && bay.option(WorkshopBay.LIGHT))) return Cell.GLOW;
            return bay.frame;
        }
        if (!edge) return Cell.AIR;
        if (center && y == 1 && z == panelZ(plan)) return Cell.TERMINAL;
        if (z != panelZ(plan) || y == 2) return bay.window;
        return bay.frame;
    }
}
