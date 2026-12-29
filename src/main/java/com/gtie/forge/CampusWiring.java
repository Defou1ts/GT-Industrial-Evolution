package com.gtie.forge;

import java.util.BitSet;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Bounded copy of one inspected path. No world reference, saved pin, bill or projection authority. */
final class CampusWiring {

    final Pos[] cells;
    final Pos[] stops = new Pos[CampusPlan.COUNT];
    final int[] order = new int[CampusPlan.COUNT];
    final int[] installed = new int[CampusPlan.COUNT], needed = new int[CampusPlan.COUNT];
    private final BitSet gaps = new BitSet();
    private final int[] sectors;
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
        int first = -1;
        for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) {
            if (sectors[i] != sector) continue;
            if (i > after) return i;
            if (first < 0) first = i;
        }
        return first;
    }
}
