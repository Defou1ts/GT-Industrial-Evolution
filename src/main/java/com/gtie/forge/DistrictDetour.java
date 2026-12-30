package com.gtie.forge;

import static com.gtie.forge.DistrictWiring.SIDE;

import java.util.Arrays;
import java.util.BitSet;

/** At most one flood per affected shaft, confined to its own quarter of the draft shelf. */
final class DistrictDetour {

    private static final int SPAN = SIDE / 2;
    private final int[] queue = new int[SPAN * SPAN];
    private final short[] previous = new short[SIDE * SIDE];
    private final BitSet tried = new BitSet();
    private final int reserve;
    private final DistrictScene scene;
    private final DistrictWiring result;
    private final int[] steps;

    DistrictDetour(DistrictScene scene, DistrictWiring result, int reserve) {
        this.scene = scene;
        this.result = result;
        this.reserve = reserve;
        steps = result.zFirst ? new int[] { -SIDE, SIDE, -1, 1 } : new int[] { -1, 1, -SIDE, SIDE };
        Arrays.fill(previous, (short) -1);
    }

    private boolean denied(int cell) {
        return DistrictWiring.sector(cell) == reserve || result.blocked(scene, cell);
    }

    private void search(int source) {
        tried.set(source);
        if (denied(source)) return;
        int x0 = source % SIDE / SPAN * SPAN, z0 = source / SIDE / SPAN * SPAN;
        previous[source] = (short) source;
        queue[0] = source;
        int end = 1;
        for (int head = 0; head < end; head++) {
            int cell = queue[head];
            for (int step : steps) {
                int next = cell + step;
                int x = next % SIDE, z = next / SIDE;
                if (next < 0 || x < x0 || x >= x0 + SPAN || z < z0 || z >= z0 + SPAN || previous[next] != -1) continue;
                if (denied(next)) {
                    previous[next] = -2;
                    continue;
                }
                previous[next] = (short) cell;
                queue[end++] = next;
            }
        }
    }

    // Keep the original bend unless it actually crosses a conflict. Bound strokes before emitting any part.
    boolean connect(int source, int tap) {
        if (!tried.get(source)) search(source);
        int n = 1, turns = 0, direction = 0;
        for (int i = tap; i != source; i = previous[i]) {
            if (previous[i] < 0 || ++n > SIDE * 2) return false;
            int step = previous[i] - i;
            if (direction != step && ++turns > 12) return false;
            direction = step;
        }
        result.longest = Math.max(result.longest, n);
        int start = tap;
        for (int i = tap; i != source;) {
            int step = previous[i] - i;
            i = previous[i];
            if (i == source || previous[i] - i != step) {
                result.stroke(start, i);
                start = i;
            }
        }
        return true;
    }
}
