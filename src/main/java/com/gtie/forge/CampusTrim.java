package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.Survey.Cell;

/** One inset course at floor + 1. The same ownership rule drives the editor, quote and live guide. */
final class CampusTrim {

    static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3, ALL = 4;
    final Part room;
    final int[] count = new int[ALL + 1];
    final int door, edge;

    CampusTrim(Part room) {
        this.room = room;
        Room entry = CampusAvenue.entrance(room);
        door = !entry.pinned() ? -1
            : entry.alongX() ? (room.bay.q & 1) == 0 ? EAST : WEST : room.bay.q < 2 ? SOUTH : NORTH;
        edge = entry.alongX() ? entry.access - entry.z : entry.access - 20 - entry.x;
        if (room.width < 6 || room.depth < 6 || room.height < 4 || door < 0) return;
        for (int i = 1; i < room.width - 1; i++) for (int j = 1; j < room.depth - 1; j++) {
            int side = side(i, j);
            if (side >= 0) {
                count[side]++;
                count[ALL]++;
            }
        }
    }

    boolean threshold(int i, int j) {
        boolean across = door == EAST || door == WEST;
        int u = across ? j : i;
        int v = across ? i : j;
        if (door == EAST) v = room.width - 1 - v;
        if (door == SOUTH) v = room.depth - 1 - v;
        return door >= 0 && (u == edge || u == edge - 1) && v >= -1 && v <= 1;
    }

    int side(int i, int j) {
        if (i < 1 || j < 1 || i >= room.width - 1 || j >= room.depth - 1 || threshold(i, j)) return -1;
        // At a corner entrance leave room to turn into the central aisle.
        if (threshold(i - 1, j) || threshold(i + 1, j) || threshold(i, j - 1) || threshold(i, j + 1)) return -1;
        if (j == 1) return NORTH;
        if (j == room.depth - 2) return SOUTH;
        return i == 1 ? WEST : i == room.width - 2 ? EAST : -1;
    }

    private boolean selected(int i, int j, int phase) {
        int side = side(i, j);
        return side >= 0 && (phase == ALL || phase == side);
    }

    void generate(CampusFacade wall) {
        for (int j = 1; j < room.depth - 1; j++) for (int i = 1; i < room.width - 1; i++) {
            if (selected(i, j, wall.choice.phase)) wall.points.add(
                new Point(
                    new Pos(wall.plan.dimension, wall.x + i, wall.y, wall.z + j),
                    wall.choice.material.cell,
                    Issue.FLOOR));
        }
    }

    // Recheck the footprint, margin and threshold. At most 2*22*22 + 6 = 974 samples.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        int index = 0;
        for (int j = -1; j <= room.depth; j++) for (int i = -1; i <= room.width; i++) {
            boolean entry = threshold(i, j);
            boolean target = selected(i, j, wall.choice.phase);
            for (int k = -1; k <= (entry ? 1 : 0); k++) {
                Pos p = new Pos(wall.plan.dimension, wall.x + i, wall.y + k, wall.z + j);
                int code = read.applyAsInt(p);
                if (compare && code != wall.snapshot(p)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, p);
                if (k < 0) {
                    if ((entry || target) && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, p);
                } else if (entry && cell != Cell.AIR) return bill.fail(Issue.HEIGHT, p);
                else if (target) {
                    Point point = wall.points.get(index++);
                    if (cell == point.target) bill.done++;
                    else if (cell == Cell.AIR) bill.missing.add(point);
                    else return bill.fail(Issue.FLOOR, p);
                }
            }
        }
        return bill;
    }
}
