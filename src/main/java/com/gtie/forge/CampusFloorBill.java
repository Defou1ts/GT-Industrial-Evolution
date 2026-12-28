package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/** One main-floor street room plus its selected service run. The foundations are not part of this takeoff. */
final class CampusFloorBill {

    // Four shared slices, including both alternatives, endpoints and spare lanes.
    static final int LIMIT = 4 * 256;
    static final int FRONT = 0, WHOLE = 1, BASE = 2, ROOF = 3, WALLS = 4;
    static final int LAST = WALLS + (CampusFloors.MAX_HEIGHT - 2) / CampusShell.BAND;
    static final int DECK = 0, WALL = 1, GLASS = 2, LAMPS = 3, RUN = 4, KEEP = 5, TOTAL = 6;

    enum Status {
        CLEAR,
        UNKNOWN,
        CLASH,
        LARGE
    }

    static final class Count {

        final int[] installed = new int[TOTAL + 1], needed = new int[TOTAL + 1];

        void add(int row, int done, int missing) {
            installed[row] += done;
            needed[row] += missing;
            installed[TOTAL] += done;
            needed[TOTAL] += missing;
        }
    }

    final CampusPlan plan;
    final int floor, part, bands, low, high;
    private final int roomBudget;
    final boolean second;
    final Cell masonry;
    final List<Pos> points = new ArrayList<>();
    final List<Cell> targets = new ArrayList<>();
    private final Map<Pos, Cell> roles = new LinkedHashMap<>();
    private final byte[] installed;
    Status status = Status.CLEAR;
    Pos conflict;

    private CampusFloorBill(CampusFeed feed, boolean second, CampusFacade wall, int part) {
        this.part = part;
        roomBudget = LIMIT - feed.shaftSamples();
        this.second = second;
        plan = wall.plan;
        floor = wall.room.y;
        masonry = wall.choice.material.cell;
        Part room = wall.room;
        CampusApproach approach = feed.service.approach;
        bands = bands(room);
        int top = floor + room.height - 1;
        low = part == ROOF ? top : part >= WALLS ? floor + 1 + (part - WALLS) * CampusShell.BAND : floor;
        high = part == BASE ? floor : part >= WALLS ? Math.min(top, low + CampusShell.BAND - 1) : top;
        if (includesBase()) {
            for (int z = 0; z < room.depth; z++) for (int x = 0; x < room.width; x++)
                require(new Pos(plan.dimension, plan.west + room.x + x, floor, wall.z + z), Cell.PAVING);
        }
        // Keep the two-wide approach clear in every request, including a separate roof.
        for (int offset = 0; offset < 3; offset++) {
            Part pad = approach.threshold(offset);
            if (approach.occupied(pad, true)) status = Status.CLASH;
            for (int x = 0; x < 2; x++)
                for (int z = 0; z < 2; z++) for (int h = includesBase() ? 0 : 1; h <= 2; h++) require(
                    new Pos(plan.dimension, plan.west + pad.x + x, floor + h, plan.north + pad.z + z),
                    h == 0 ? Cell.PAVING : Cell.AIR);
        }
        if (part == FRONT) {
            for (int y = floor + 1; y <= top; y++) for (int j = 0; j < room.depth; j++)
                require(new Pos(plan.dimension, wall.x, y, wall.z + j), wall.target(j, y));
        } else {
            CampusShell shell = new CampusShell(wall);
            if (part == WHOLE || part >= WALLS) {
                for (int y = Math.max(floor + 1, low); y <= high && status == Status.CLEAR; y++)
                    shell.walls(y, this::require);
            }
            if (status == Status.CLEAR && (part == WHOLE || part == ROOF)) shell.roof(this::require);
        }
        // The route has already been checked for self-intersections, including its own reserve.
        Branch branch = second ? feed.east : feed.west;
        for (Pos p : branch.cells) if (roles.containsKey(p)) clash(p);
        for (Pos p : branch.spare) if (roles.containsKey(p) && roles.get(p) != Cell.AIR) clash(p);
        points.addAll(roles.keySet());
        targets.addAll(roles.values());
        installed = new byte[(points.size() + 3) / 4];
    }

    boolean includesBase() {
        return part == FRONT || part == WHOLE || part == BASE;
    }

    private static int bands(Part room) {
        return 1 + (room.height - 2) / CampusShell.BAND;
    }

    static CampusFloorBill design(CampusFeed feed, boolean second) {
        return design(feed, second, FRONT);
    }

    static CampusFloorBill design(CampusFeed feed, boolean second, int part) {
        if (feed == null || feed.shaft == null || feed.service.approach == null || !feed.service.approach.pinned())
            return null;
        Part room = feed.service.approach.room;
        CampusLayout layout = feed.service.layout;
        if (room.height < 3 || room.level != 0 || room.bay == null || !room.bay.frontage()) return null;
        if (part < FRONT || part > LAST || part >= WALLS + bands(room) || part != FRONT && room.height < 4) return null;
        CampusFacade wall = CampusFacade.select(
            layout.plan,
            layout.page,
            new CampusFacade.Choice(room.bay.id, room.slot, 0, CampusFacade.finish(room.bay, room.slot)));
        return wall == null ? null : new CampusFloorBill(feed, second, wall, part);
    }

    private void require(Pos p, Cell cell) {
        if (status != Status.CLEAR) return;
        if (roles.size() >= roomBudget && !roles.containsKey(p)) {
            status = Status.LARGE;
            return;
        }
        Cell previous = roles.putIfAbsent(p, cell);
        if (plan.sector(p.x, p.z) < 0 || previous != null && previous != cell) clash(p);
    }

    private void clash(Pos p) {
        if (status == Status.CLEAR) {
            conflict = p;
            status = Status.CLASH;
        }
    }

    // Live reads even for positions outside the port survey. No archived coverage implies free space.
    void check(SiteReservations sites, ToIntFunction<Pos> sample) {
        if (status != Status.CLEAR) return;
        Arrays.fill(installed, (byte) 0);
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            if (sites == null || sites.contains(p.dimension, p.x, p.z)) {
                status = Status.UNKNOWN;
                return;
            }
            Cell actual = Survey.type(sample.applyAsInt(p));
            if (CampusLayout.protectedCell(actual)) {
                status = Status.UNKNOWN;
                return;
            }
            if (actual == Cell.AIR) continue;
            // Retain an existing stone, dirt or grass surface. Never credit it as purchased cobble.
            boolean keep = targets.get(i) == Cell.PAVING && actual == Cell.EARTH;
            if (!keep && actual != targets.get(i)) {
                clash(p);
                return;
            }
            installed[i / 4] |= (keep ? 2 : 1) << (2 * (i % 4));
        }
    }

    boolean same(CampusFloorBill other) {
        return status == Status.CLEAR && other != null
            && other.status == Status.CLEAR
            && part == other.part
            && second == other.second
            && plan.revision == other.plan.revision
            && roles.equals(other.roles)
            && Arrays.equals(installed, other.installed);
    }

    private int credit(int i) {
        return installed[i / 4] >>> (2 * (i % 4)) & 3;
    }

    boolean done(int i) {
        return credit(i) != 0;
    }

    Cell expected(int i) {
        return credit(i) == 2 ? Cell.EARTH : done(i) ? targets.get(i) : Cell.AIR;
    }

    boolean missing(int i, int sector) {
        Pos p = points.get(i);
        return targets.get(i) != Cell.AIR && !done(i) && (sector < 0 || plan.sector(p.x, p.z) == sector);
    }

    private int row(Cell target) {
        return target == Cell.PAVING ? DECK : target == Cell.GLASS ? GLASS : target == Cell.GLOW ? LAMPS : WALL;
    }

    // Keep the existing verified shaft breakdown. Never add the alternative or the spare to the purchase list.
    Count count(CampusRunSheet run, int sector) {
        if (status != Status.CLEAR || run == null || sector < -1 || sector >= CampusPlan.COUNT) return null;
        Count c = new Count();
        CampusRunSheet.Tally line = sector < 0 ? run.total : run.sectors[sector];
        if (includesBase() && line != null) c.add(RUN, line.installed[0], line.needed[0]);
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            Cell cell = targets.get(i);
            if (cell == Cell.AIR || sector >= 0 && plan.sector(p.x, p.z) != sector) continue;
            c.add(credit(i) == 2 ? KEEP : row(cell), done(i) ? 1 : 0, done(i) ? 0 : 1);
        }
        return c;
    }

    List<Integer> sectors(CampusRunSheet run) {
        boolean[] used = new boolean[CampusPlan.COUNT];
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            if (targets.get(i) != Cell.AIR) used[plan.sector(p.x, p.z)] = true;
        }
        List<Integer> choices = new ArrayList<>();
        choices.add(-1);
        for (int i = 0; i < used.length; i++) if (used[i] || includesBase() && run.sectors[i] != null) choices.add(i);
        return choices;
    }

    // Geometry and material identities are deterministic. Two bits per position distinguish a retained surface from the
    // specified finish.
    void write(PacketBuffer out) {
        out.writeByte(status.ordinal());
        if (status == Status.CLEAR) out.writeBytes(installed);
        else if (status == Status.CLASH) out.writeShort(conflict == null ? -1 : points.indexOf(conflict));
    }

    static CampusFloorBill read(CampusFeed feed, boolean second, int part, PacketBuffer in) {
        if (!in.isReadable()) return null;
        int code = in.readUnsignedByte();
        CampusFloorBill bill = design(feed, second, part);
        if (bill == null || code >= Status.values().length) return null;
        if (bill.status != Status.CLEAR && bill.status.ordinal() != code) return null;
        bill.status = Status.values()[code];
        if (bill.status == Status.CLASH) {
            if (in.readableBytes() < 2) return null;
            int i = in.readShort();
            if (i < -1 || i >= bill.points.size()) return null;
            bill.conflict = i < 0 ? null : bill.points.get(i);
        } else if (bill.status == Status.CLEAR) {
            if (in.readableBytes() < bill.installed.length) return null;
            in.readBytes(bill.installed);
            for (int i = 0; i < bill.installed.length * 4; i++) {
                int credit = bill.credit(i);
                if (credit == 0) continue;
                if (credit == 3 || i >= bill.points.size()
                    || bill.targets.get(i) == Cell.AIR
                    || credit == 2 && bill.targets.get(i) != Cell.PAVING) return null;
            }
        }
        return bill;
    }
}
