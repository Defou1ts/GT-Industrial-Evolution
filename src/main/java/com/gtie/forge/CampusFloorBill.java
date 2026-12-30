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

/** Main-floor street rooms plus its selected service run. The foundations are not part of this takeoff. */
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

        final int[] stock = new int[CampusStorey.SIZE], missing = new int[CampusStorey.SIZE];
        final int[] present = new int[CampusCrossing.FOURTH + 1], pending = new int[CampusCrossing.FOURTH + 1];
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        int nextSector = -1;
        Pos nextGap;

        // Advance in atlas order, skipping completed and cable-only sectors. Wrap once, never to ourselves.
        private void offer(int sector, int candidate, Pos p) {
            if (sector == candidate) return;
            if (nextSector < 0 || distance(sector, candidate) < distance(sector, nextSector)) {
                nextSector = candidate;
                nextGap = p;
            }
        }

        private static int distance(int sector, int candidate) {
            return sector < 0 ? candidate : Math.floorMod(candidate - sector, CampusPlan.COUNT);
        }

        private void include(Pos p) {
            minX = Math.min(minX, p.x);
            maxX = Math.max(maxX, p.x);
            minZ = Math.min(minZ, p.z);
            maxZ = Math.max(maxZ, p.z);
        }

        void add(int row, int done, int missing) {
            installed[row] += done;
            needed[row] += missing;
            installed[TOTAL] += done;
            needed[TOTAL] += missing;
        }
    }

    final CampusCrossing pair;
    final CampusPlan plan;
    final int floor, part, bands, low, high, firstSize;
    private final int roomBudget;
    final boolean second;
    final Cell masonry;
    final List<Pos> points = new ArrayList<>();
    final List<Cell> targets = new ArrayList<>();
    private final Map<Pos, Cell> roles = new LinkedHashMap<>();
    private final byte[] installed;
    // Client starting filter only, never part of the quote or its validation.
    CampusBuild resume;
    CampusStorey storey;
    Status status = Status.CLEAR;
    Pos conflict;

    private CampusFloorBill(CampusFeed feed, boolean second, CampusFacade wall, int part, CampusCrossing pair) {
        this.pair = pair;
        this.part = part;
        roomBudget = LIMIT - feed.shaftSamples();
        this.second = second;
        plan = wall.plan;
        floor = wall.room.y;
        masonry = wall.choice.material.cell;
        Part room = wall.room;
        boolean staged = CampusStorey.valid(part);
        bands = staged ? CampusStorey.bands(pair) : bands(room);
        int top = floor + room.height - 1;
        if (staged && !includesBase()) {
            int ceiling = floor + Math.max(pair.west.height, pair.east.height) - 1;
            if (CampusStorey.roof(this)) {
                low = CampusStorey.covers(pair.west) && CampusStorey.covers(pair.east)
                    ? floor + Math.min(pair.west.height, pair.east.height) - 1
                    : ceiling;
                high = ceiling;
            } else {
                low = floor + 1 + (CampusStorey.page(part) - 1) * CampusShell.BAND;
                high = Math.min(ceiling, low + CampusShell.BAND - 1);
            }
        } else {
            low = pair != null ? floor
                : part == ROOF ? top : part >= WALLS ? floor + 1 + (part - WALLS) * CampusShell.BAND : floor;
            high = pair != null || part == BASE ? floor
                : part >= WALLS ? Math.min(top, low + CampusShell.BAND - 1) : top;
        }
        if (pair == null) {
            if (includesBase()) deck(room);
            single(wall, feed.service.approach, top);
        } else {
            crossing(feed.service.layout, false);
        }
        // LinkedHashMap preserves the primary pair's prefix even where the second approach overlaps.
        firstSize = roles.size();
        if (status == Status.CLEAR && pair != null && pair.extra != null) crossing(feed.service.layout, true);
        // The route has already been checked for self-intersections, including its own reserve.
        Branch branch = second ? feed.east : feed.west;
        for (Pos p : branch.cells) if (roles.containsKey(p)) clash(p);
        for (Pos p : branch.spare) if (roles.containsKey(p) && roles.get(p) != Cell.AIR) clash(p);
        points.addAll(roles.keySet());
        targets.addAll(roles.values());
        installed = new byte[(points.size() + 3) / 4];
    }

    private void crossing(CampusLayout layout, boolean added) {
        Status result = pair
            .generate(layout, (p, cell) -> { if (cell == Cell.AIR || includesBase()) require(p, cell); }, added);
        if (result != Status.CLEAR) status = result;
        if (status != Status.CLEAR) return;
        Part a = added ? pair.extra : pair.west, b = added ? pair.fourth : pair.east;
        if (includesBase()) {
            deck(a);
            if (b != null) deck(b);
        } else {
            envelope(layout, a);
            if (b != null) envelope(layout, b);
        }
    }

    private void envelope(CampusLayout layout, Part room) {
        if (status != Status.CLEAR) return;
        CampusFacade facade = facade(layout, room);
        if (facade == null) {
            status = Status.UNKNOWN;
            return;
        }
        CampusShell shell = new CampusShell(facade);
        if (CampusStorey.roof(this)) {
            if (CampusStorey.covers(room)) shell.roof(this::require);
        } else {
            for (int y = low; y <= Math.min(high, shell.top); y++) shell.walls(y, this::require);
        }
    }

    private void deck(Part room) {
        for (int z = 0; z < room.depth && status == Status.CLEAR; z++) for (int x = 0; x < room.width; x++)
            require(new Pos(plan.dimension, plan.west + room.x + x, floor, plan.north + room.z + z), Cell.PAVING);
    }

    private void single(CampusFacade wall, CampusApproach approach, int top) {
        Part room = wall.room;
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
    }

    static boolean validPart(int part) {
        return part >= FRONT && part <= LAST || CampusCrossing.valid(part) || CampusStorey.valid(part);
    }

    boolean includesBase() {
        if (CampusStorey.valid(part)) return CampusStorey.page(part) == 0;
        return pair != null || part == FRONT || part == WHOLE || part == BASE;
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
        CampusCrossing pair = CampusCrossing.select(feed, CampusStorey.crossing(part));
        if (CampusStorey.valid(part) && (pair == null || CampusStorey.page(part) >= CampusStorey.pages(pair)))
            return null;
        if (pair == null
            && (part < FRONT || part > LAST || part >= WALLS + bands(room) || part != FRONT && room.height < 4))
            return null;
        CampusFacade wall = facade(layout, room);
        return wall == null ? null : new CampusFloorBill(feed, second, wall, part, pair);
    }

    static CampusFacade facade(CampusLayout layout, Part room) {
        return CampusFacade.select(
            layout.plan,
            layout.page,
            new CampusFacade.Choice(room.bay.id, room.slot, 0, CampusFacade.finish(room.bay, room.slot)));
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
            boolean keep = p.y == floor && targets.get(i) == Cell.PAVING && actual == Cell.EARTH;
            if (!keep && actual != targets.get(i)) {
                clash(p);
                return;
            }
            installed[i / 4] |= (keep ? 2 : 1) << (2 * (i % 4));
        }
    }

    byte[] credits() {
        return installed.clone();
    }

    boolean same(CampusFloorBill other) {
        return status == Status.CLEAR && other != null
            && other.status == Status.CLEAR
            && part == other.part
            && second == other.second
            && plan.revision == other.plan.revision
            && (!CampusStorey.valid(part) || storey != null && storey.matches(other.storey))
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
        return missing(i, sector, CampusCrossing.ALL);
    }

    boolean missing(int i, int sector, int zone) {
        Pos p = points.get(i);
        return targets.get(i) != Cell.AIR && !done(i)
            && matches(zone, p)
            && (sector < 0 || plan.sector(p.x, p.z) == sector);
    }

    private boolean matches(int zone, Pos p) {
        return zone == CampusCrossing.ALL || pair != null && pair.zone(plan, p) == zone;
    }

    // A completed sector remains inspectable on return. A new projection needs at least one gap.
    boolean containsWork(int zone, int sector, boolean unfinished) {
        if (status != Status.CLEAR) return false;
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            if (targets.get(i) != Cell.AIR && (!unfinished || !done(i))
                && matches(zone, p)
                && (sector == -1 || plan.sector(p.x, p.z) == sector)) return true;
        }
        return false;
    }

    private int row(Cell target) {
        return target == Cell.PAVING ? DECK : target == Cell.GLASS ? GLASS : target == Cell.GLOW ? LAMPS : WALL;
    }

    // Keep the existing verified shaft breakdown. Never add the alternative or the spare to the purchase list.
    Count count(CampusRunSheet run, int sector) {
        return count(run, sector, CampusCrossing.ALL);
    }

    Count count(CampusRunSheet run, int sector, int zone) {
        if (!CampusBuild.valid(part, zone, sector)) return null;
        if (status != Status.CLEAR || run == null) return null;
        Count c = new Count();
        CampusRunSheet.Tally line = sector < 0 ? run.total : run.sectors[sector];
        if (zone == CampusCrossing.ALL && includesBase() && line != null) c.add(RUN, line.installed[0], line.needed[0]);
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            Cell cell = targets.get(i);
            if (!matches(zone, p) || cell == Cell.AIR) continue;
            int id = plan.sector(p.x, p.z);
            if (!done(i)) c.offer(sector, id, p);
            if (sector >= 0 && id != sector) continue;
            if (pair != null) {
                c.include(p);
                int section = pair.zone(plan, p);
                if (done(i)) c.present[section]++;
                else c.pending[section]++;
            }
            if (storey != null) {
                int material = credit(i) == 2 ? CampusStorey.KEEP : CampusStorey.material(cell);
                if (done(i)) c.stock[material]++;
                else c.missing[material]++;
            }
            c.add(credit(i) == 2 ? KEEP : row(cell), done(i) ? 1 : 0, done(i) ? 0 : 1);
        }
        return c;
    }

    // Only leave a zone when its entire deck is complete. Another zone can share this same sector.
    Pos onward(Count current, int zone) {
        if (current == null || status != Status.CLEAR) return null;
        if (current.nextGap != null || pair == null || zone == CampusCrossing.ALL || current.needed[TOTAL] != 0)
            return current.nextGap;
        Count other = new Count();
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            if (targets.get(i) != Cell.AIR && !done(i)) other.offer(-1, plan.sector(p.x, p.z), p);
        }
        return other.nextGap;
    }

    List<Integer> sectors(CampusRunSheet run) {
        return sectors(run, CampusCrossing.ALL);
    }

    List<Integer> sectors(CampusRunSheet run, int zone) {
        boolean[] used = new boolean[CampusPlan.COUNT];
        for (int i = 0; i < points.size(); i++) {
            Pos p = points.get(i);
            if (matches(zone, p) && targets.get(i) != Cell.AIR) used[plan.sector(p.x, p.z)] = true;
        }
        List<Integer> choices = new ArrayList<>();
        choices.add(-1);
        for (int i = 0; i < used.length; i++)
            if (used[i] || zone == CampusCrossing.ALL && includesBase() && run.sectors[i] != null) choices.add(i);
        return choices;
    }

    // Geometry and material identities are deterministic. Two bits per position distinguish a retained surface from the
    // specified finish.
    void write(PacketBuffer out) {
        // A refused page may be outside the requested band. Never transmit an unverified total.
        if (CampusStorey.valid(part)) CampusStorey.writePart(out, part);
        out.writeByte(status.ordinal());
        if (status == Status.CLEAR) {
            out.writeBytes(installed);
            if (CampusStorey.valid(part)) storey.write(out);
        } else if (status == Status.CLASH) out.writeShort(conflict == null ? -1 : points.indexOf(conflict));
    }

    static CampusFloorBill read(CampusFeed feed, boolean second, int part, PacketBuffer in) {
        int requested = part;
        if (CampusStorey.valid(part)) {
            if (in.readableBytes() < 2) return null;
            part = CampusStorey.readPart(in);
            if (!CampusStorey.valid(part) || CampusStorey.crossing(part) != CampusStorey.crossing(requested))
                return null;
        }
        if (!in.isReadable()) return null;
        int code = in.readUnsignedByte();
        if (part != requested && code == Status.CLEAR.ordinal()) return null;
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
                    || credit == 2 && (bill.targets.get(i) != Cell.PAVING || bill.points.get(i).y != bill.floor))
                    return null;
            }
            if (CampusStorey.valid(part)) {
                bill.storey = CampusStorey.read(bill, in);
                if (bill.storey == null) return null;
            }
        }
        return bill;
    }
}
