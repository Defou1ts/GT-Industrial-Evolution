package com.gtie.forge;

import java.util.BitSet;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusProjection.Phase;

/** Bounded copy of one inspected path. No world reference, saved pin, bill or projection authority. */
final class CampusWiring {

    final Pos[] cells;
    final Pos[] stops = new Pos[CampusPlan.COUNT];
    final int[] order = new int[CampusPlan.COUNT];
    final int[] installed = new int[CampusPlan.COUNT], needed = new int[CampusPlan.COUNT];
    private final BitSet gaps = new BitSet();
    private final int[] sectors;
    private final Phase[] phases;
    private final BitSet seams = new BitSet();
    int count, next;

    static CampusWiring snapshot(CampusPlan plan, CampusFeed branch) {
        if (branch == null || branch.sheet() == null
            || branch.service.layout.plan != plan
            || branch.selected().cells.size() > 255) return null;
        CampusWiring path = new CampusWiring(plan, branch.selected(), branch.sheet());
        return path.count > 0 ? path : null;
    }

    // Prefer the longest stretch at a single elevation in each crossed chunk over a short riser.
    private CampusWiring(CampusPlan plan, CampusFeed.Branch branch, CampusRunSheet sheet) {
        cells = branch.cells.toArray(new Pos[0]);
        sectors = new int[cells.length];
        phases = new Phase[cells.length];
        int[] longest = new int[CampusPlan.COUNT];
        int start = 0, last = -1;
        for (int i = 0; i < cells.length; i++) {
            Pos p = cells[i];
            int sector = plan.sector(p.x, p.z);
            if (sector < 0 || p.dimension != plan.dimension || p.y < 0 || p.y >= 256) {
                count = 0;
                return;
            }
            sectors[i] = sector;
            phases[i] = branch.phase(i);
            if (i > 0 && sector != last) seams.set(i);
            if (sheet.missing(i)) {
                gaps.set(i);
                needed[sector]++;
            } else installed[sector]++;
            if (last != sector || cells[start].y != p.y) start = i;
            last = sector;
            if (stops[sector] == null) order[count++] = sector;
            int length = i - start + 1;
            if (length <= longest[sector]) continue;
            longest[sector] = length;
            stops[sector] = cells[start + length / 2];
        }
    }

    int index(int sector, int y, int local) {
        if (local < 0 || local >= 256) return -1;
        for (int i = 0; i < cells.length; i++) {
            Pos p = cells[i];
            if (sectors[i] == sector && p.y == y && (p.x & 15) + 16 * (p.z & 15) == local) return i;
        }
        return -1;
    }

    boolean missing(int i) {
        return gaps.get(i);
    }

    int nextGap(int sector, int after) {
        return nextGap(sector, Phase.ALL, after);
    }

    int nextGap(int sector, Phase phase, int after) {
        int first = -1;
        for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) {
            if (!matches(i, sector, phase)) continue;
            if (i > after) return i;
            if (first < 0) first = i;
        }
        return first;
    }

    private boolean matches(int i, int sector, Phase phase) {
        return (sector == -1 || sectors[i] == sector) && (phase == Phase.ALL || phases[i] == phase);
    }

    int start(int sector, Phase phase) {
        int gap = nextGap(sector, phase, -1);
        if (gap >= 0) return gap;
        for (int i = 0; i < cells.length; i++) if (matches(i, sector, phase)) return i;
        return -1;
    }

    Phase phase(int index) {
        return phases[index];
    }

    // Index of the first cell on the far side. A riser in one chunk is not a seam.
    int nextSeam(int after) {
        int next = seams.nextSetBit(after + 1);
        return next < 0 ? seams.nextSetBit(0) : next;
    }

    int from(int i) {
        return seams.get(i) ? sectors[i - 1] : -1;
    }

    int sector(int i) {
        return sectors[i];
    }
}
