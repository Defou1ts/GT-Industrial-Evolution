package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

/** Only for owned, readable GT basic machines. No port inventory, covers or inferred connectivity. */
final class MachineFaces {

    private static final int BASE = 32;
    // A second disjoint range preserves both faces for a verified pair of vertical MV inputs.
    static final int MV_OFFSET = 64;

    // Horizontal panel and output give 4 x 3 pairs. Keep the low activity bit
    // and the previous face ranges intact. The last pair lives above ME glass.
    static boolean bath(int code) {
        return code >= 34 && code <= 55 || code == 248 || code == 249;
    }

    static int encodeBath(int mv) {
        if (!verticalMv(mv)) throw new IllegalArgumentException();
        int panel = main(mv).ordinal() - 2, outlet = output(mv).ordinal() - 2;
        int pair = panel * 3 + outlet - (outlet > panel ? 1 : 0);
        return (pair == 11 ? 248 : 34 + pair * 2) + (mv & 1);
    }

    private static int pairCode(int code) {
        if (bath(code)) {
            int pair = code >= 248 ? 11 : (code - 34) / 2;
            int panel = pair / 3 + 2, outlet = pair % 3 + 2;
            if (outlet >= panel) outlet++;
            return BASE + (panel * 6 + outlet) * 2 + (code & 1);
        }
        return code >= BASE + 24 + MV_OFFSET ? code - MV_OFFSET : code;
    }

    private MachineFaces() {}

    // One survey byte per cell, including the active bit. Forge's first six directions are D U N S W E.
    static int encode(Cell state, ForgeDirection main, ForgeDirection output) {
        if ((state != Cell.ACTIVE && state != Cell.IDLE) || main == null
            || output == null
            || main == ForgeDirection.UNKNOWN
            || output == ForgeDirection.UNKNOWN
            || main.offsetY != 0
            || main == output) return state.ordinal();
        return BASE + (main.ordinal() * 6 + output.ordinal()) * 2 + (state == Cell.ACTIVE ? 1 : 0);
    }

    static boolean present(int code) {
        boolean qualified = code != pairCode(code);
        code = pairCode(code);
        if (code < BASE + 24 || code >= BASE + 72) return false;
        int pair = (code - BASE) / 2;
        return pair / 6 != pair % 6 && (!qualified || pair % 6 >= 2);
    }

    static boolean verticalMv(int code) {
        return present(code) && pairCode(code) != code;
    }

    static ForgeDirection main(int code) {
        return ForgeDirection.getOrientation((pairCode(code) - BASE) / 12);
    }

    static ForgeDirection output(int code) {
        return ForgeDirection.getOrientation((pairCode(code) - BASE) / 2 % 6);
    }

    static String axis(ForgeDirection face) {
        if (face.offsetY != 0) return face.offsetY > 0 ? "+Y" : "-Y";
        if (face.offsetX != 0) return face.offsetX > 0 ? "+X" : "-X";
        return face.offsetZ > 0 ? "+Z" : "-Z";
    }

    // Beyond the required one-cell perimeter, protect two steps in front of surveyed machines.
    // Vertical outlets need the adjacent cell above/below. Never inspect beyond the selection.
    static int budget(Survey page, PlatformDraft plan) {
        int x = plan.corner.x - page.origin.x, y = plan.corner.y - page.origin.y, z = plan.corner.z - page.origin.z;
        return strips(x, plan.width, page.width, 2) * plan.depth * 4
            + strips(z, plan.depth, page.depth, 2) * plan.width * 4
            + strips(y, 4, page.height, 1) * plan.width * plan.depth;
    }

    private static int strips(int start, int length, int limit, int reach) {
        return (start >= reach ? 1 : 0) + (start + length + reach <= limit ? 1 : 0);
    }
}
