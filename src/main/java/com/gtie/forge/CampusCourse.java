package com.gtie.forge;

import java.util.Arrays;
import java.util.BitSet;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** Client-only progress inside one checked guide. Never edits the approved snapshot or an inventory. */
final class CampusCourse {

    static final int VISIBLE = 128;
    final CampusFloorBill floor;
    final int sector, zone;
    final BitSet visible = new BitSet();
    private final BitSet nearby = new BitSet();
    int page, pages;
    Cell focus;

    // Lock onto the material under the crosshair (or the suggested gap). Keep the full row subtotal.
    void isolate(int index) {
        if (focus != null) focus = null;
        else if (index >= 0 && visible.get(index)) focus = floor.targets.get(index);
        else return;
        page = 0;
    }

    private final BitSet filled = new BitSet();
    private final int[] material = new int[Cell.values().length];
    int y, first = -1, next = -1, remaining;

    CampusCourse(CampusFloorBill floor, int sector) {
        this(floor, sector, CampusCrossing.ALL);
    }

    CampusCourse(CampusFloorBill floor, int sector, int zone) {
        this.zone = zone;
        this.floor = floor;
        this.sector = sector;
        y = floor.floor;
    }

    // A local starting height never narrows the server check or grants credit for hidden rows.
    boolean startAt(int row) {
        if (floor.pair != null && floor.includesBase() || row < floor.low || row > floor.high) return false;
        for (int i = 0; i < floor.points.size(); i++) {
            if (floor.points.get(i).y == row && floor.missing(i, sector, zone)) {
                y = row;
                return true;
            }
        }
        return false;
    }

    // Only a rendered gap on the active row can take focus from the automatic guide.
    int at(int x, int y, int z) {
        if (this.y != y) return -1;
        for (int i = visible.nextSetBit(0); i >= 0; i = visible.nextSetBit(i + 1)) {
            Pos p = floor.points.get(i);
            if (p.x == x && p.z == z) return i;
        }
        return -1;
    }

    int needed(Cell target) {
        return material[target.ordinal()];
    }

    // Accept only the exact block at a currently shown gap. Old credit, guards and hidden cells must stay intact.
    boolean refresh(IntFunction<Cell> read, IntPredicate near, boolean cycle) {
        return refresh(read, near, cycle, false);
    }

    boolean refresh(IntFunction<Cell> read, IntPredicate near, boolean cycle, boolean turn) {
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
            if (!floor.missing(i, sector, zone)) continue;
            int row = floor.points.get(i).y;
            lowest = Math.min(lowest, row);
            if (row > y || !cycle && row == y) selected = Math.min(selected, row);
        }
        nearby.clear();
        visible.clear();
        Arrays.fill(material, 0);
        remaining = 0;
        next = first = -1;
        pages = 0;
        if (lowest == Integer.MAX_VALUE) return true;
        int previous = y;
        y = selected == Integer.MAX_VALUE ? lowest : selected;
        if (previous != y || cycle) {
            focus = null;
            page = 0;
        }
        for (int i = 0; i < floor.points.size(); i++) {
            if (floor.points.get(i).y != y || filled.get(i) || !floor.missing(i, sector, zone)) continue;
            remaining++;
            material[floor.targets.get(i)
                .ordinal()]++;
            if (near.test(i)) nearby.set(i);
        }
        if (focus != null && needed(focus) == 0) {
            focus = null;
            page = 0;
        }
        for (int i = 0; i < floor.points.size(); i++) {
            if (floor.points.get(i).y != y || filled.get(i) || !floor.missing(i, sector, zone)) continue;
            if (focus != null && floor.targets.get(i) != focus) nearby.clear(i);
            else if (first < 0) first = i;
        }
        // Avoid starving the far half of a broad skylight. Page only the nearby gaps, never the checks.
        pages = (nearby.cardinality() + VISIBLE - 1) / VISIBLE;
        page = pages == 0 ? 0 : (page + (turn ? 1 : 0)) % pages;
        int index = 0;
        for (int i = nearby.nextSetBit(0); i >= 0; i = nearby.nextSetBit(i + 1)) {
            if (index++ / VISIBLE != page) continue;
            if (next < 0) next = i;
            visible.set(i);
        }
        return true;
    }
}
