package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

/** Only for owned, readable GT basic machines. No port inventory, covers or inferred connectivity. */
final class MachineFaces {

    private static final int BASE = 32;
    // A second disjoint range preserves both faces for a verified pair of vertical MV inputs.
    static final int MV_OFFSET = 64;

    private static int pairCode(int code) {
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
