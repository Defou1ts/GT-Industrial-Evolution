package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One inset course at floor + 1. The same ownership rule drives the editor, quote and live guide. */
final class CampusTrim {

    static final int NORTH = 0, EAST = 1, SOUTH = 2, WEST = 3, ALL = 4;
    static final int LIT = 4;

    enum Pass {

        ALL("trimAllBlocks"),
        LIGHTS("trimLamps"),
        BLOCKS("trimSolids");

        final String key;

        Pass(String key) {
            this.key = key;
        }

        Pass next() {
            return this == ALL ? LIGHTS : this == LIGHTS ? BLOCKS : ALL;
        }
    }

    final Part room;
    private final CampusGantry crane;
    final Finish material;
    final int[] lamps = new int[ALL + 1];
    final int[] count = new int[ALL + 1];
    final int door, edge;

    CampusTrim(Part room) {
        this.room = room;
        crane = room.roomData().gantry == 0 ? null : new CampusGantry(room);
        int code = room.roomData().trim & 3;
        material = code == 0 ? CampusFacade.finish(room.bay, room.slot)
            : code == 1 ? Finish.BRICK : code == 2 ? Finish.QUARTZ : Finish.COBBLE;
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
                if (lamp(i, j)) {
                    lamps[side]++;
                    lamps[ALL]++;
                }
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
        if (crane != null && crane.contains(i, j)) return -1;
        if (i < 1 || j < 1 || i >= room.width - 1 || j >= room.depth - 1 || threshold(i, j)) return -1;
        // At a corner entrance leave room to turn into the central aisle.
        if (threshold(i - 1, j) || threshold(i + 1, j) || threshold(i, j - 1) || threshold(i, j + 1)) return -1;
        if (j == 1) return NORTH;
        if (j == room.depth - 2) return SOUTH;
        return i == 1 ? WEST : i == room.width - 2 ? EAST : -1;
    }

    // Keep the rhythm relative to the room, including when only one side is requested.
    boolean lamp(int i, int j) {
        if ((room.roomData().trim & LIT) == 0) return false;
        int wall = side(i, j);
        if (wall < 0) return false;
        boolean across = wall == NORTH || wall == SOUTH;
        int offset = across ? i - (room.width - 1) / 2 : j - (room.depth - 1) / 2;
        return offset % 5 == 0;
    }

    static int code(Finish material) {
        return material == Finish.BRICK ? 1 : material == Finish.QUARTZ ? 2 : 3;
    }

    // Only narrow the visible list. Every check still inspects the entire approved side or room.
    Bill visible(Bill full, int side, Pass pass) {
        return visible(full, pass, lamps[side], count[side]);
    }

    static Bill visible(Bill full, Pass pass, int lightsTotal, int total) {
        if (pass == Pass.ALL || full.issue != Issue.CLEAR) return full;
        boolean lights = pass == Pass.LIGHTS;
        Bill shown = new Bill();
        for (Point p : full.missing) if ((p.target == Cell.GLOW) == lights) shown.missing.add(p);
        shown.lamps = lights ? shown.missing.size() : 0;
        shown.done = (lights ? lightsTotal : total - lightsTotal) - shown.missing.size();
        return shown;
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
                    lamp(i, j) ? Cell.GLOW : material.cell,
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
                    else if (cell == Cell.AIR) {
                        bill.missing.add(point);
                        if (point.target == Cell.GLOW) bill.lamps++;
                    } else return bill.fail(Issue.FLOOR, p);
                }
            }
        }
        return bill;
    }
}
