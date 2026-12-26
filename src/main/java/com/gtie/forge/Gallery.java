package com.gtie.forge;

import com.gtie.forge.Survey.Cell;

/** Raised X crossing. End platforms are one block below the span. The service strip is outside the guard. */
final class Gallery {

    static final int FIRST = 33, LAST = 48;

    private Gallery() {}

    static boolean valid(int style, int width, int depth, int y) {
        if (style < FIRST || style > LAST || width < 6 || !WorkshopBay.valid(width, depth, y)) return false;
        int deck = depth - (((style - FIRST) & WorkshopBay.FACE) != 0 ? 1 : 0);
        return deck >= 3 && deck <= 5;
    }

    static int rail(PlatformDraft plan) {
        return plan.depth - (plan.bay.option(WorkshopBay.FACE) ? 2 : 1);
    }

    static boolean shaft(PlatformDraft plan, int x, int z) {
        return z > rail(plan) && (x == 1 || x == plan.width - 2);
    }

    static Cell target(PlatformDraft plan, int x, int y, int z) {
        WorkshopBay bay = plan.bay;
        int end = Math.min(x, plan.width - 1 - x);
        // Leave a continuous one-block conduit way below the covers and two full-height risers.
        if (z > rail(plan)) return y == 1 && !shaft(plan, x, z) ? bay.frame : Cell.AIR;
        boolean edge = z == 0 || z == rail(plan);
        if (y == 0) {
            if (end > 1) return Cell.AIR;
            return edge ? bay.frame : plan.finish.cell;
        }
        if (edge) {
            if (end == 0) return y == 3 ? Cell.AIR : bay.window;
            if (y > 1) return bay.window;
            return end == 1 || end == 2 && bay.option(WorkshopBay.LIGHT) ? Cell.GLOW : bay.frame;
        }
        if (end == 0 || y > 1) return Cell.AIR;
        if (end == 1) return x == 1 ? Cell.STEPS_EAST : Cell.STEPS_WEST;
        return bay.window;
    }

    // A walkable threshold must already exist at both ends, plus outside the optional service covers.
    static boolean needsSupport(PlatformDraft plan, int x, int z) {
        if (x < 0 || x == plan.width) return z > 0 && z < rail(plan);
        return z == plan.depth && plan.bay.option(WorkshopBay.FACE);
    }

    static boolean stair(Cell cell) {
        return cell == Cell.STEPS_EAST || cell == Cell.STEPS_WEST;
    }
}
