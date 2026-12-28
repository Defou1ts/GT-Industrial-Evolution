package com.gtie.forge;

import java.util.BitSet;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

import com.gtie.forge.Survey.Cell;

/** Client-only progress inside one checked guide. Never edits the approved snapshot or an inventory. */
final class CampusCourse {

    static final int VISIBLE = 128;
    final CampusFloorBill floor;
    final int sector;
    final BitSet visible = new BitSet();
    private final BitSet filled = new BitSet();
    int y, first = -1, next = -1, remaining;

    CampusCourse(CampusFloorBill floor, int sector) {
        this.floor = floor;
        this.sector = sector;
        y = floor.floor;
    }

    // Accept only the exact block at a currently shown gap. Old credit, guards and hidden cells must stay intact.
    boolean refresh(IntFunction<Cell> read, IntPredicate near, boolean cycle) {
        int selected = Integer.MAX_VALUE, lowest = Integer.MAX_VALUE;
        for (int i = 0; i < floor.points.size(); i++) {
            Cell now = read.apply(i);
            if (filled.get(i)) {
                if (now != floor.targets.get(i)) return false;
                continue;
            }
            if (now != floor.expected(i)) {
                if (!visible.get(i) || !near.test(i) || now != floor.targets.get(i)) return false;
                filled.set(i);
                continue;
            }
            if (!floor.missing(i, sector)) continue;
            int row = floor.points.get(i).y;
            lowest = Math.min(lowest, row);
            if (row > y || !cycle && row == y) selected = Math.min(selected, row);
        }
        visible.clear();
        remaining = 0;
        next = first = -1;
        if (lowest == Integer.MAX_VALUE) return true;
        y = selected == Integer.MAX_VALUE ? lowest : selected;
        int drawn = 0;
        for (int i = 0; i < floor.points.size(); i++) {
            if (floor.points.get(i).y != y || filled.get(i) || !floor.missing(i, sector)) continue;
            remaining++;
            if (first < 0) first = i;
            if (drawn < VISIBLE && near.test(i)) {
                if (next < 0) next = i;
                visible.set(i);
                drawn++;
            }
        }
        return true;
    }
}
