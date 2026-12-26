package com.gtie.forge;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** Level natural ground, independently of the optional cobble deck. No drop or stock credit. */
final class PlatformGrade {

    int cut, fill, blocked, unknown;

    PlatformGrade(Survey page, PlatformDraft draft, int elevation, Pos pin) {
        int x = draft.corner.x - page.origin.x;
        int z = draft.corner.z - page.origin.z;
        for (int i = x; i < x + draft.width; i++) {
            for (int j = z; j < z + draft.depth; j++) {
                column(page, i, j, elevation - page.origin.y, pin);
            }
        }
    }

    private void column(Survey page, int x, int z, int target, Pos pin) {
        if (pin != null && pin.dimension == page.origin.dimension
            && pin.x == page.origin.x + x
            && pin.z == page.origin.z + z) {
            blocked++;
            return;
        }
        // Require a continuous, visible foundation and two surveyed cells above the finished surface.
        int top = -1;
        boolean gap = false, obstacle = false, missing = target < 1 || target + 2 >= page.height;
        for (int y = 0; y < page.height; y++) {
            Cell cell = page.at(x, y, z);
            if (cell == Cell.PRIVATE || cell == Cell.UNKNOWN || cell == Cell.UNSUPPORTED) missing = true;
            else if (cell == Cell.AIR) gap = true;
            else if (cell != Cell.EARTH && cell != Cell.PAVING || gap) obstacle = true;
            else top = y;
        }
        if (missing) unknown++;
        else if (obstacle || top < 0) blocked++;
        else if (top > target) cut += top - target;
        else fill += target - top;
    }

    boolean complete() {
        return blocked == 0 && unknown == 0;
    }
}
