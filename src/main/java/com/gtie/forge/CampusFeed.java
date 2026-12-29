package com.gtie.forge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.Survey.Cell;

/**
 * Underfloor runs from hatch stubs to a surveyed bottom input.
 * A stub is not a source. Counts describe materials only, never a connected or powered network.
 */
final class CampusFeed {

    // Six-bit masks for live checks only. Survey and bridge codes still fit in one byte.
    static final int GLASS = 256, TIN = 320, BRONZE = 384;

    enum Material {

        MV(4, GalleryCopper.BASE, "Cu", "mvBranch"),
        ME(6, GLASS, "ME", "meBranch"),
        ITEMS(8, TIN, "Sn", "itemBranch"),
        WATER(10, BRONZE, "H2O", "waterBranch");

        final int flag, base;
        final String symbol, label;

        Material(int flag, int base, String symbol, String label) {
            this.flag = flag;
            this.base = base;
            this.symbol = symbol;
            this.label = label;
        }

        boolean pipe() {
            return this == ITEMS || this == WATER;
        }
    }

    static Material portType(int code) {
        if (GalleryRoute.drive(code) && ((code - GalleryRoute.DRIVE) & 1) != 0) return Material.ME;
        if ((code & ~1) == GalleryItems.INLET) return Material.ITEMS;
        if (MachineFaces.bath(code)) return Material.WATER;
        return null;
    }

    enum State {
        RESCAN,
        GAP,
        BLOCKED,
        RESERVED,
        BRANCH,
        CLEAR,
        DISCONNECTED,
        SPARE
    }

    static final class Bill {

        final State state;
        final int index, installed, repairs;

        final byte[] pieces;

        Bill(State state, int index, int installed, int repairs) {
            this(state, index, installed, repairs, null);
        }

        private Bill(State state, int index, int installed, int repairs, byte[] pieces) {
            this.pieces = pieces;
            this.state = state;
            this.index = index;
            this.installed = installed;
            this.repairs = repairs;
        }

        // The server uses GAP for private and unknown samples. Never turn that index into a map pin.
        Pos obstruction(Branch branch) {
            if (state != State.BLOCKED && state != State.BRANCH && state != State.SPARE && state != State.RESERVED)
                return null;
            int length = branch.cells.size();
            if (index < 0 || index >= length + branch.spare.size()
                || state != State.RESERVED && (index >= length) != (state == State.SPARE)) return null;
            return branch.point(index);
        }

        boolean needsGuide(int length) {
            return state == State.CLEAR && (installed < length || repairs > 0);
        }

        void write(PacketBuffer out) {
            out.writeByte(state.ordinal());
            out.writeByte(index);
            out.writeByte(installed);
            out.writeByte(repairs);
        }
    }

    static final Bill RESCAN = new Bill(State.RESCAN, -1, 0, 0);
    final CampusService service;
    final CampusShaft shaft;
    final CampusHallCable hallCable;
    final Part room;

    boolean staged() {
        return shaft != null || hallCable != null;
    }

    final CampusSupply supply;
    final int sourceIndex;
    final boolean swap;
    final boolean zFirst;
    final Machine target;
    final int port;
    final Material material;
    final int shared;
    int cursor = -1;
    CampusFloorBill floorBill;

    CampusFloorBill floorBill() {
        return floorBill != null && floorBill.second == focusEast && sheet() != null ? floorBill : null;
    }

    void receiveFloor(PacketBuffer in, boolean second, int part) {
        receiveFloor(in, second, part, null);
    }

    void receiveFloor(PacketBuffer in, boolean second, int part, CampusBuild resume) {
        floorBill = null;
        CampusFloorBill result = CampusFloorBill.read(this, second, part, in);
        if (result == null || resume != null && (resume.part != part || resume.trace.revision != result.plan.revision
            || result.status == CampusFloorBill.Status.CLEAR
                && !result.containsWork(resume.zone, resume.sector, false))) {
            bills = new Bill[] { RESCAN, RESCAN };
            return;
        }
        if (result.status == CampusFloorBill.Status.CLEAR) result.resume = resume;
        receiveShaft(in, resume != null);
        if (sheet() != null && second == focusEast) floorBill = result;
    }

    final Branch west, east;
    volatile Bill[] bills;
    private CampusRunSheet[] sheets;
    boolean focusEast;

    private static boolean pinned(CampusService s) {
        return s != null && s.approach != null && s.approach.pinned() && s.floor > 0;
    }

    static boolean available(CampusService s) {
        return pinned(s) && s.target() != null && MachineFaces.verticalMv(s.target().code);
    }

    static boolean hasPorts(CampusService s) {
        return pinned(s) && !s.ports.isEmpty();
    }

    static CampusFeed toPort(CampusService s, boolean zFirst, int port) {
        if (!hasPorts(s) || port < 0 || port >= s.ports.size()) return null;
        return new CampusFeed(s, zFirst, port);
    }

    CampusFeed(CampusService s, boolean zFirst) {
        this(s, zFirst, -1);
    }

    private CampusFeed(CampusService s, boolean zFirst, int port) {
        this(s, zFirst, port, null, -1, false);
    }

    CampusFeed link(boolean east) {
        CampusShaft core = CampusShaft.find(service, material, east);
        return core == null ? null : new CampusFeed(service, zFirst, port, core, sourceIndex, swap);
    }

    CampusFeed connect(int index, boolean reverse) {
        if (shaft == null || material != Material.MV
            || index < -1
            || index >= service.supplies()
                .size()
            || index < 0 && reverse) return null;
        return new CampusFeed(service, zFirst, port, shaft, index, reverse);
    }

    int loss() {
        return west.cells.size() * GalleryRoute.LOSS;
    }

    boolean exhausted() {
        return supply != null && loss() >= GalleryRoute.VOLTAGE;
    }

    CampusFeed local() {
        CampusFeed run = new CampusFeed(service, zFirst, port);
        run.focusEast = shaft.east;
        return run;
    }

    private CampusFeed(CampusService s, boolean zFirst, int port, CampusShaft shaft, int index, boolean reverse) {
        this(s, zFirst, port, shaft, index, reverse, null, null);
    }

    CampusFeed(CampusService street, CampusHallCable cable, Part room) {
        this(street, false, cable.port, null, -1, false, cable, room);
    }

    private CampusFeed(CampusService s, boolean zFirst, int port, CampusShaft shaft, int index, boolean reverse,
        CampusHallCable cable, Part hall) {
        hallCable = cable;
        room = hall;
        sourceIndex = index;
        supply = index < 0 ? null
            : s.supplies()
                .get(index);
        swap = reverse;
        this.shaft = shaft;
        service = s;
        this.zFirst = zFirst;
        this.port = port;
        target = port < 0 ? s.target() : s.ports.get(port);
        material = port < 0 ? Material.MV : portType(target.code);
        west = new Branch(false);
        east = new Branch(true);
        // With equal bend order the two monotone L paths coincide only on a common suffix.
        int n = 0;
        int limit = Math.min(west.cells.size(), east.cells.size());
        while (n < limit) {
            Pos point = west.tail(n);
            if (!point.equals(east.tail(n))) break;
            n++;
        }
        shared = n;
    }

    CampusFeed turn() {
        CampusFeed other = new CampusFeed(service, !zFirst, port, shaft, sourceIndex, swap);
        Bill[] pair = bills;
        if (pair != null && pair.length == 4 && other.target == target) {
            other.bills = new Bill[] { pair[2], pair[3], pair[0], pair[1] };
        }
        other.focusEast = focusEast;
        return other;
    }

    boolean valid() {
        if (port < 0) return available(service) && target == service.target();
        return hasPorts(service) && port < service.ports.size() && target == service.ports.get(port);
    }

    Bill[] verify(ToIntFunction<Pos> sample) {
        if (!valid() || exhausted()) return null;
        if (supply != null && (sample.applyAsInt(supply.output) & ~1) != supply.code) return null;
        int code = sample.applyAsInt(service.position(target));
        if (material == Material.ME) {
            if (code != target.code) return null;
        } else if ((code & ~1) != (target.code & ~1)) return null;
        return new Bill[] { west.review(sample), east.review(sample) };
    }

    // Reserve the maximum live reads for both bends, shared clearance and the endpoints.
    int shaftSamples() {
        Set<Pos> points = new HashSet<>();
        for (Branch b : new Branch[] { west, east }) {
            points.addAll(b.cells);
            points.addAll(b.spare);
        }
        return points.size() + (supply == null ? 1 : 2);
    }

    // Across the central 48 x 48 district the two X distances sum to at most 48.
    // Two Z distances <= 74, plus four end cells. Both bend orders and one port cost <= 253 reads.
    Bill[] verifyAll(ToIntFunction<Pos> sample) {
        if (staged()) {
            // Both bays share the same downstream run. Sample once, including the spare clearance.
            if (shaftSamples() > 256) return null;
            Map<Pos, Integer> observed = new HashMap<>();
            return verify(p -> observed.computeIfAbsent(p, sample::applyAsInt));
        }
        if (2 * (west.cells.size() + east.cells.size()) + 1 > 256) return null;
        Bill[] pair = verify(sample);
        if (pair == null) return null;
        CampusFeed other = turn();
        return new Bill[] { pair[0], pair[1], other.west.review(sample), other.east.review(sample) };
    }

    void receive(PacketBuffer in) {
        int count = shaft == null ? 4 : 2;
        if (in.readableBytes() != count * 4) {
            bills = new Bill[] { RESCAN, RESCAN };
            return;
        }
        // Bends change positions, never lengths. Reject the entire quote on a malformed alternative.
        Bill[] all = new Bill[count];
        for (int i = 0; i < all.length; i++) {
            all[i] = (i % 2 == 0 ? west : east).read(in);
            if (all[i].state == State.RESCAN) {
                bills = new Bill[] { RESCAN, RESCAN };
                return;
            }
        }
        bills = all;
    }

    void receiveShaft(PacketBuffer in, boolean resume) {
        sheets = null;
        bills = new Bill[] { RESCAN, RESCAN };
        if (!staged() || in.readableBytes() < 8 || in.readableBytes() > 72) return;
        Bill[] pair = { west.read(in), east.read(in) };
        CampusRunSheet[] detail = new CampusRunSheet[2];
        for (int i = 0; i < 2; i++) {
            if (pair[i].state == State.RESCAN) return;
            if (pair[i].state != State.CLEAR) continue;
            detail[i] = CampusRunSheet.read(in, pair[i], service.layout.plan, i == 0 ? west : east);
            if (detail[i] == null) return;
        }
        if (in.isReadable()) return;
        sheets = detail;
        bills = pair;
        if (resume) {
            focusFirst(focusEast);
        }
    }

    void focusFirst(boolean second) {
        focus(second, true);
        CampusRunSheet sheet = sheet();
        if (sheet != null) step = Math.max(0, sheet.next(-1));
    }

    CampusRunSheet sheet() {
        int i = focusEast ? 1 : 0;
        CampusRunSheet value = sheets == null ? null : sheets[i];
        return !reserve && bills != null && value != null && value.bill == bills[i] ? value : null;
    }

    int sector() {
        return service.layout.plan.sector(here().x, here().z);
    }

    boolean focusGap(int sector, Phase phase) {
        CampusRunSheet sheet = sheet();
        int index = sheet == null ? -1 : sheet.first(sector, phase);
        if (index < 0) return false;
        step = index;
        return true;
    }

    int sectorNeed() {
        CampusRunSheet sheet = sheet();
        return sheet == null ? -1 : sheet.sectors[sector()].needed[Phase.ALL.ordinal()];
    }

    boolean nextSector() {
        CampusRunSheet sheet = sheet();
        if (sheet == null) return false;
        int index = sheet.next(sector());
        if (index < 0 || index == step) return false;
        step = index;
        return true;
    }

    // Compare only accepted runs. Break ties by open contacts, then X first and D6.
    int best() {
        Bill[] all = bills;
        if (all == null || all.length != (shaft == null ? 4 : 2)) return -1;
        int choice = -1, missing = Integer.MAX_VALUE;
        for (int rank = 0; rank < all.length; rank++) {
            int i = shaft == null && zFirst ? rank ^ 2 : rank;
            Bill bill = all[i];
            if (bill.state != State.CLEAR) continue;
            int need = (i % 2 == 0 ? west : east).cells.size() - bill.installed;
            if (choice < 0 || need < missing || need == missing && bill.repairs < all[choice].repairs) {
                choice = i;
                missing = need;
            }
        }
        return choice;
    }

    // Positive means F6 needs fewer new segments. A blocked or unchecked branch has no cost.
    Integer difference() {
        Bill[] pair = bills;
        if (pair == null || pair[0].state != State.CLEAR || pair[1].state != State.CLEAR) return null;
        return (west.cells.size() - pair[0].installed) - (east.cells.size() - pair[1].installed);
    }

    Pos common() {
        return cursor < 0 ? null : west.tail(shared - 1 - cursor);
    }

    boolean nextShared() {
        if (shared == 0) return false;
        cursor = (cursor + 1) % shared;
        return true;
    }

    // A guide is local to this view. An obstruction in the empty lane has its own XYZ.
    private boolean reserve;
    private int step;

    Branch selected() {
        return focusEast ? east : west;
    }

    boolean projectable() {
        Bill[] pair = bills;
        if (!staged() || exhausted() || reserve || pair == null || pair.length != 2) return false;
        Bill bill = pair[focusEast ? 1 : 0];
        return bill.needsGuide(selected().cells.size());
    }

    boolean spareLane() {
        return reserve;
    }

    List<Pos> lane() {
        return reserve ? selected().spare : selected().cells;
    }

    int step() {
        return step;
    }

    Pos here() {
        return lane().get(step);
    }

    void focus(boolean second, boolean obstruction) {
        floorBill = null;
        focusEast = second;
        Bill[] pair = bills;
        int hit = obstruction && pair != null ? pair[second ? 1 : 0].index : -1;
        reserve = hit >= selected().cells.size();
        step = reserve ? hit - selected().cells.size() : Math.max(0, hit);
    }

    boolean switchLane() {
        if (shaft == null) return false;
        floorBill = null;
        reserve = !reserve;
        step = 0;
        return true;
    }

    boolean advance(int delta) {
        int next = step + delta;
        if (next < 0 || next >= lane().size()) return false;
        step = next;
        return true;
    }

    boolean junction() {
        List<Pos> path = lane();
        CampusPlan plan = service.layout.plan;
        int sector = plan.sector(here().x, here().z);
        if (!advance(1)) return false;
        while (step + 1 < path.size()) {
            Pos a = path.get(step - 1), b = here(), c = path.get(step + 1);
            if (plan.sector(b.x, b.z) != sector || b.x - a.x != c.x - b.x
                || b.y - a.y != c.y - b.y
                || b.z - a.z != c.z - b.z) break;
            step++;
        }
        return true;
    }

    final class Branch {

        final List<Pos> cells = new ArrayList<>();

        final List<Pos> spare = new ArrayList<>();
        final int riserStart, branchStart;
        private final int collision;

        Branch(boolean second) {
            if (hallCable != null) {
                riserStart = 0;
                branchStart = 0;
                hallCable.trace(CampusFeed.this, cells, spare, second);
                collision = overlap();
                return;
            }
            CampusPlan plan = service.layout.plan;
            Machine m = target;
            Part hatch = CampusService.hatch(shaft == null ? second : shaft.east, service.floor);
            if (shaft != null) {
                shaft.trace(cells, hatch, second, false);
                shaft.trace(spare, hatch, second, true);
            }
            int trunk = cells.size();
            if (supply != null) supply.prepend(cells, spare, second ^ swap);
            riserStart = cells.size() - trunk;
            branchStart = cells.size();
            int x = hatch.x, z = hatch.z;
            while (true) {
                cells.add(new Pos(plan.dimension, plan.west + x, service.floor - 1, plan.north + z));
                if (x == m.x && z == m.z) break;
                if (z == m.z || !zFirst && x != m.x) x += Integer.signum(m.x - x);
                else z += Integer.signum(m.z - z);
            }
            cells.add(new Pos(plan.dimension, plan.west + m.x, service.floor, plan.north + m.z));
            collision = shaft == null ? -1 : overlap();
        }

        // The lower elbow belongs to the riser. The shelf ends at the last horizontal block.
        // The hatch ends just before the local branch. The bill and the ghost share these cuts.
        Phase phase(int i) {
            if (i < riserStart) return Phase.SUPPLY;
            if (i >= branchStart) return Phase.BRANCH;
            Pos p = cells.get(i), top = cells.get(riserStart);
            if (p.x == top.x && p.z == top.z) return Phase.RISER;
            return p.y == shaft.shelf ? Phase.SHELF : Phase.HATCH;
        }

        private int overlap() {
            Set<Pos> seen = new HashSet<>();
            for (int i = 0; i < cells.size() + spare.size(); i++) if (!seen.add(point(i))) return i;
            return -1;
        }

        Pos point(int i) {
            return i < cells.size() ? cells.get(i) : spare.get(i - cells.size());
        }

        private Pos tail(int index) {
            return cells.get(cells.size() - 1 - index);
        }

        private int bit(int i, int other) {
            if (other < 0) return GalleryCopper
                .bit(!staged() || supply != null && supply.up ? ForgeDirection.DOWN : ForgeDirection.UP);
            if (other == cells.size()) return GalleryCopper
                .bit(hallCable != null && hallCable.upper ? ForgeDirection.DOWN : ForgeDirection.UP);
            Pos a = cells.get(i), b = cells.get(other);
            if (a.y != b.y) return GalleryCopper.bit(a.y < b.y ? ForgeDirection.UP : ForgeDirection.DOWN);
            if (a.x != b.x) return GalleryCopper.bit(a.x < b.x ? ForgeDirection.EAST : ForgeDirection.WEST);
            return GalleryCopper.bit(a.z < b.z ? ForgeDirection.SOUTH : ForgeDirection.NORTH);
        }

        // One branch at a time. A side connection may already serve another machine. Do not count it as spare.
        Bill review(ToIntFunction<Pos> sample) {
            return review(sample, new ArrayList<>());
        }

        // Joint i sits just before cell i. Zero and size are the two machine contacts.
        Bill review(ToIntFunction<Pos> sample, List<Integer> joints) {
            CampusPlan plan = service.layout.plan;
            byte[] pieces = staged() ? new byte[cells.size()] : null;
            int installed = 0, previous = -1;
            for (int i = 0; i < cells.size() + spare.size(); i++) {
                Pos p = point(i);
                Part cell = new Part(Kind.UTILITY, 4, 0, 0, p.x - plan.west, p.z - plan.north, 1, 1, p.y, 1);
                if (i == collision || service.layout.reserved(cell)
                    || shaft != null && shaft.occupied(cell)
                    || hallCable != null && p.y >= service.floor && CampusSupply.obstructed(service.layout, cell)
                    || supply != null && p.y > service.floor + 1 && CampusSupply.obstructed(service.layout, cell))
                    return new Bill(State.RESERVED, i, 0, 0);
                int code = sample.applyAsInt(p);
                if (code == Cell.AIR.ordinal()) {
                    previous = -1;
                    continue;
                }
                if (i >= cells.size()) {
                    boolean gap = code < GLASS && !GalleryRoute.conduit(code) && CampusPassage.gap(Survey.type(code));
                    return new Bill(gap ? State.GAP : State.SPARE, i, 0, 0);
                }
                int mask = code - material.base;
                if (mask < 0 || mask >= 64) {
                    boolean other = code >= GLASS && code < BRONZE + 64;
                    if (other || GalleryRoute.conduit(code)) return new Bill(State.BLOCKED, i, 0, 0);
                    boolean gap = code >= GLASS || CampusPassage.gap(Survey.type(code));
                    return new Bill(gap ? State.GAP : State.BLOCKED, i, 0, 0);
                }
                int back = bit(i, i - 1), forward = bit(i, i + 1);
                if ((mask & ~(back | forward)) != 0) return new Bill(State.BRANCH, i, 0, 0);
                if (i == 0 && supply != null && (mask & back) == 0) joints.add(i);
                if (previous >= 0 && ((previous & bit(i - 1, i)) == 0 || (mask & back) == 0)) joints.add(i);
                if (i == cells.size() - 1 && (mask & forward) == 0) joints.add(i + 1);
                if (material.pipe() && !joints.isEmpty()) return new Bill(State.DISCONNECTED, i, 0, 0);
                if (pieces != null) pieces[i] = (byte) (1 + mask);
                previous = mask;
                installed++;
            }
            return new Bill(State.CLEAR, -1, installed, joints.size(), pieces);
        }

        Bill read(PacketBuffer in) {
            int code = in.readUnsignedByte(), index = in.readUnsignedByte();
            int installed = in.readUnsignedByte(), repairs = in.readUnsignedByte();
            if (code >= State.values().length) return RESCAN;
            State state = State.values()[code];
            if (state == State.CLEAR) {
                if (index != 255 || installed > cells.size()
                    || repairs > installed + (supply != null && installed == cells.size() ? 1 : 0)) return RESCAN;
                if (material.pipe() && repairs != 0) return RESCAN;
                return new Bill(state, -1, installed, repairs);
            }
            if (index >= cells.size() + spare.size() || installed != 0 || repairs != 0) return RESCAN;
            if (index >= cells.size()) {
                if (state != State.GAP && state != State.RESERVED && state != State.SPARE) return RESCAN;
            } else if (state == State.SPARE) return RESCAN;
            return new Bill(state, index, 0, 0);
        }
    }
}
