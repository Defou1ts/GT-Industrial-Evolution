package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusJourney.Path;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One two-wide approach or gallery, ending at a landing or doorway. Each column belongs to its first stride. */
final class CampusSpan {

    static final int LIMIT = (CampusJourney.LIMIT - 1) / 3;
    private static final Cell[] TYPES = Cell.values();
    final List<Pad> pads = new ArrayList<>();
    final List<Integer> sectors = new ArrayList<>();
    final int side;
    final boolean lower, tail;
    final Finish finish;
    final CampusJourney journey;
    volatile Bill bill;
    CampusFork pair;
    CampusPaving paving;
    CampusRim rim;
    Branch branch = Branch.ALL;

    boolean includes(int index, int scope) {
        Pad pad = pads.get(index);
        if (!pad.in(scope)) return false;
        if (rim != null) return rim.selected(index);
        if (branch == Branch.ALL) return true;
        if (paving != null) return branch == Branch.BEFORE ? !pad.shared : paving.includes(index, branch);
        if (branch == Branch.CROSSING || branch == Branch.STREET) {
            return pair != null && pair.joined()
                && pair.branch(index) != (branch == Branch.CROSSING ? Branch.ROAD : Branch.LINK);
        }
        // Any two halls need every shared pad. Only the deferred entrance's
        // exclusive leg and the stair's landing are outside the first stage.
        if (branch.deferred != null)
            return pair != null && pair.third != null && !pad.shared && pair.branch(index) != branch.deferred;
        return pair != null && (branch == Branch.BEFORE ? !pad.shared : pair.branch(index) == branch);
    }

    CampusJourney journeyAt(int index) {
        if (pair != null && pair.fourth != null && index >= pair.thirdEnd) return pair.fourth;
        if (pair != null && pair.third != null && index >= pair.secondEnd) return pair.third;
        return pair != null && index >= pair.firstEnd ? pair.other : journey;
    }

    static final class Pad {

        final Pos pos;
        final int step, sector;
        final Cell target;
        final boolean shared, previous;

        Pad(CampusPlan plan, Pos p, Cell material) {
            step = -1;
            pos = p;
            sector = plan.sector(p.x, p.z);
            shared = previous = false;
            target = material;
        }

        // A crossing-only column has no street stride to visit in the walking camera.
        Pad(CampusPlan plan, Pos p, int step) {
            this.step = step;
            pos = p;
            sector = plan.sector(p.x, p.z);
            shared = previous = false;
            target = Cell.PAVING;
        }

        Pad(CampusPlan plan, int x, int y, int z, int step, Finish finish, boolean lower, boolean landing,
            int exclude) {
            this.step = step;
            pos = new Pos(plan.dimension, plan.west + x, y, plan.north + z);
            sector = plan.sector(pos.x, pos.z);
            previous = sector == exclude;
            if (lower) {
                shared = landing;
                // Preserve the stair and ring palette. Guide lights mark the centre gate.
                target = !shared && x == 72 && z >= 94 ? (z % 8 == 0 ? Cell.GLOW : Cell.CYAN) : finish.cell;
                return;
            }
            // Keep the CampusDeck bands and both CampusFlight approaches free of inlays.
            shared = ((x >= 57 && x <= 58 || x >= 85 && x <= 86) && z >= 60 && z <= 84)
                || x >= 57 && x <= 86 && z >= 57 && z <= 58;
            // A continuous inlay along one edge. Fixed at campus coordinates so a shared
            // section gets the same lights and markings from either side.
            boolean vertical = x == 57 || x == 85 || x == 132 || x == 23;
            boolean horizontal = z == 57 || z == 71 || z == 83;
            target = shared ? finish.cell
                : vertical && z % 8 == 0 || horizontal && x % 8 == 0 ? Cell.GLOW
                    : vertical || horizontal ? Cell.CYAN : finish.cell;
        }

        Pos at(int height) {
            return height == 0 ? pos : new Pos(pos.dimension, pos.x, pos.y + height, pos.z);
        }

        boolean in(int scope) {
            return !previous && (scope == -1 || sector == scope);
        }
    }

    static CampusSpan design(CampusJourney journey, int side) {
        return design(journey, side, Finish.COBBLE);
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish) {
        return design(journey, side, finish, false);
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, boolean lower) {
        return design(journey, side, finish, lower, false);
    }

    static CampusSpan design(CampusJourney journey, int side, Finish finish, boolean lower, boolean tail) {
        if (lower && tail) return null;
        if (journey == null || finish == null || side < 0 || side > 1) return null;
        Path path = journey.paths[side];
        if (path == null || !path.anchored()) return null;
        CampusSpan span = new CampusSpan(journey, side, finish, lower, tail);
        CampusLayout layout = journey.street.layout;
        CampusService.Route rise = path.rise.route;
        int end = lower ? rise.bottom : path.end;
        int y = lower ? path.rise.floor : path.walk.y;
        if (lower && (rise.cover < 0 || end <= rise.cover || end >= path.joint)) return null;
        // In part two, recheck the entire upper walk but never bill its first sector twice.
        Part start = path.step(path.joint).part;
        int exclude = tail ? layout.plan.sector(layout.plan.west + start.x, layout.plan.north + start.z) : -1;
        Set<Pos> used = new HashSet<>();
        for (int i = lower ? 0 : path.joint; i <= end; i++) {
            Part p = path.step(i).part;
            if (p.width != 2 || p.depth != 2
                || p.y != y
                || p.y > 253
                || path.step(i).blocked
                || layout.protectedArea(p)
                || p.meets(57, 85, 2, 2)
                || p.meets(85, 85, 2, 2)) return null;
            for (int z = p.z; z <= p.z + 1; z++) for (int x = p.x; x <= p.x + 1; x++) {
                // A turn can touch the first stair pad before its own stride.
                boolean landing = false;
                if (lower) for (int n = rise.cover; n <= end; n++) {
                    if (path.step(n).part.meets(x, z, 1, 1)) {
                        landing = true;
                        break;
                    }
                }
                Pad pad = new Pad(layout.plan, x, y, z, i, finish, lower, landing, exclude);
                if (!used.add(pad.pos)) continue;
                if (pad.sector < 0 || span.pads.size() >= LIMIT) return null;
                span.pads.add(pad);
                if (!pad.previous && !span.sectors.contains(pad.sector)) span.sectors.add(pad.sector);
            }
        }
        return span.sectors.isEmpty() ? null : span;
    }

    CampusSpan(CampusJourney journey, int side, Finish finish, boolean lower, boolean tail) {
        this.lower = lower;
        this.tail = tail;
        this.finish = finish;
        this.journey = journey;
        this.side = side;
    }

    static final class Bill {

        final State state;
        final int stop, height;
        private final byte[] floors;

        private final int raw;

        Bill(State state, int stop, int height, byte[] floors) {
            this(state, stop, height, floors, floors == null ? 0 : floors.length);
        }

        Bill(State state, int stop, int height, byte[] floors, int raw) {
            this.raw = raw;
            this.state = state;
            this.stop = stop;
            this.height = height;
            this.floors = floors;
        }

        boolean missing(int i) {
            return state == State.CLEAR && floors[i] == Cell.AIR.ordinal();
        }

        boolean observed(int i, Cell c) {
            return state == State.CLEAR && floors[i] == c.ordinal();
        }

        // While guiding the stair, freeze every companion except the landing.
        // Its tiles and clearance belong to the flight and may advance there.
        boolean fixedPage(CampusSpan span, int page, Function<Pos, Cell> read) {
            CampusRim.Group group = span.rim.group;
            if (page < 0 || page >= 2 + group.pages()) return false;
            int begin = page == 0 ? 0 : page == 1 ? raw : group.pageStart(page - 2);
            int end = page == 0 ? raw : page == 1 ? group.start : group.pageEnd(page - 2);
            for (int i = begin; i < end; i++) {
                Pad pad = span.pads.get(i);
                if (pad.shared) continue;
                if (!observed(i, read.apply(pad.pos))) return false;
                if (page == 0 && (read.apply(pad.at(1)) != Cell.AIR || read.apply(pad.at(2)) != Cell.AIR)) return false;
            }
            return true;
        }

        boolean same(Bill other) {
            return state == State.CLEAR && other != null
                && other.state == State.CLEAR
                && raw == other.raw
                && Arrays.equals(floors, other.floors);
        }

        void write(PacketBuffer out) {
            out.writeByte(state.ordinal());
            if (state == State.CLEAR) {
                out.writeBytes(floors, 0, raw);
                // Two bits for each additional tile. Keep existing street replies byte-for-byte.
                for (int i = raw; i < floors.length; i += 4) {
                    int packed = 0;
                    for (int j = 0; j < 4 && i + j < floors.length; j++) {
                        int c = floors[i + j];
                        packed |= (c == Cell.AIR.ordinal() ? 0 : c == Cell.EARTH.ordinal() ? 2 : 1) << (2 * j);
                    }
                    out.writeByte(packed);
                }
            } else if (stop >= 0) out.writeShort(3 * stop + height);
        }
    }

    static final Bill RESCAN = new Bill(State.RESCAN, -1, 0, null);

    Bill read(PacketBuffer in) {
        if (!in.isReadable()) return RESCAN;
        int state = in.readUnsignedByte();
        int raw = paving == null ? pads.size() : paving.walk;
        if (state == State.CLEAR.ordinal() && in.readableBytes() == raw + (pads.size() - raw + 3) / 4) {
            byte[] cells = new byte[pads.size()];
            in.readBytes(cells, 0, raw);
            for (int i = 0; i < raw; i++) {
                int c = cells[i];
                if (c < 0 || c >= TYPES.length || TYPES[c] != Cell.AIR && !CampusJourney.walkable(TYPES[c]))
                    return RESCAN;
            }
            for (int i = raw; i < cells.length; i += 4) {
                int packed = in.readUnsignedByte();
                for (int j = 0; j < 4 && i + j < cells.length; j++, packed >>>= 2) {
                    int code = packed & 3;
                    if (code == 3 || code == 2 && rim != null && i + j >= rim.group.start) return RESCAN;
                    cells[i + j] = (byte) (code == 0 ? Cell.AIR : code == 1 ? pads.get(i + j).target : Cell.EARTH)
                        .ordinal();
                }
                if (packed != 0) return RESCAN;
            }
            return new Bill(State.CLEAR, -1, 0, cells, raw);
        }
        if ((state == State.GAP.ordinal() || state == State.BLOCKED.ordinal()) && in.readableBytes() == 2) {
            int hit = in.readUnsignedShort();
            if (hit / 3 < pads.size() && (hit / 3 < raw || hit % 3 == 0))
                return new Bill(State.values()[state], hit / 3, hit % 3, null);
        }
        return RESCAN;
    }

    boolean anchored(ToIntFunction<Pos> sample) {
        CampusService rise = journey.paths[side].rise;
        Machine gt = CampusAscent.anchor(rise);
        if (gt != null) {
            int code = sample.applyAsInt(rise.position(gt));
            return MachineFaces.present(code) && (code & ~1) == (gt.code & ~1);
        }
        return true;
    }

    // One granted tick, at most 341 * 3 cells plus the optional live machine anchor.
    Bill inspect(ToIntFunction<Pos> sample) {
        if (paving != null || !anchored(sample)) return RESCAN;
        byte[] floors = new byte[pads.size()];
        for (int i = 0; i < pads.size(); i++) {
            Pad pad = pads.get(i);
            for (int dy = 0; dy <= 2; dy++) {
                Cell c = Survey.type(sample.applyAsInt(pad.at(dy)));
                if (CampusPassage.gap(c)) return new Bill(State.GAP, i, dy, null);
                if (c != Cell.AIR && (dy != 0 || !CampusJourney.walkable(c)))
                    return new Bill(State.BLOCKED, i, dy, null);
                if (dy == 0) floors[i] = (byte) c.ordinal();
            }
        }
        return new Bill(State.CLEAR, -1, 0, floors);
    }

    // Walkable flooring still counts toward this route, even if it would not match the
    // separate ring or stair finish. Never advise replacing a credited world block.
    boolean mixed(int i) {
        Pad pad = pads.get(i);
        return bill != null && bill.state == State.CLEAR
            && pad.shared
            && !bill.missing(i)
            && bill.floors[i] != finish.cell.ordinal();
    }

    int next(int scope, int after) {
        Bill checked = bill;
        if (checked == null || checked.state != State.CLEAR) return -1;
        for (int n = 1; n <= pads.size(); n++) {
            int i = (after + n) % pads.size();
            if (includes(i, scope) && checked.missing(i)) return i;
        }
        return -1;
    }

    boolean approved(Bill prior, int scope) {
        return bill != null && bill.same(prior) && (scope == -1 || sectors.contains(scope)) && next(scope, -1) >= 0;
    }

    /** Short-lived client view. Only the prescribed floor in the chosen scope may fill a gap. */
    static final class Guide {

        final List<Pad> pads;
        final boolean lower, tail, joined, paving;
        final CampusRim rim;
        final int layer;
        private final Bill checked;
        final Branch branch;
        final int first, second, third, fourth;
        private final BitSet selected = new BitSet();
        final BitSet gaps = new BitSet();
        final int start;
        final BitSet edges = new BitSet();
        private final int[] neighbors;

        Guide(CampusSpan span, int scope, int start) {
            paving = span.paving != null;
            rim = span.rim;
            layer = rim == null ? 0 : rim.layer;
            joined = span.pair != null && span.pair.joined();
            lower = span.lower;
            tail = span.tail;
            pads = span.pads;
            checked = span.bill;
            branch = span.branch;
            first = span.journey.street.approach.room.number;
            second = span.pair == null ? -1 : span.pair.other.street.approach.room.number;
            third = span.pair == null ? -1 : span.pair.thirdNumber();
            fourth = span.pair == null ? -1 : span.pair.fourthNumber();
            this.start = start;
            HashMap<Pos, Integer> index = new HashMap<>();
            for (int i = 0; i < pads.size(); i++) {
                Pad pad = pads.get(i);
                index.put(pad.pos, i);
                if (span.includes(i, scope)) {
                    selected.set(i);
                    if (checked.missing(i)) gaps.set(i);
                }
            }
            neighbors = new int[5 * pads.size()];
            for (int i = 0; i < pads.size(); i++) {
                Pos p = pads.get(i).pos;
                neighbors[5 * i] = index.getOrDefault(
                    pads.get(i)
                        .at(-1),
                    -1);
                neighbors[5 * i + 1] = index.getOrDefault(new Pos(p.dimension, p.x - 1, p.y, p.z), -1);
                neighbors[5 * i + 2] = index.getOrDefault(new Pos(p.dimension, p.x + 1, p.y, p.z), -1);
                neighbors[5 * i + 3] = index.getOrDefault(new Pos(p.dimension, p.x, p.y, p.z - 1), -1);
                neighbors[5 * i + 4] = index.getOrDefault(new Pos(p.dimension, p.x, p.y, p.z + 1), -1);
            }
        }

        // Never infer a floor from a gap outside the selected sector. Only a reviewed
        // neighbor or a matching new pad in this guide can extend the edge.
        int contact(int i) {
            for (int n = 5 * i; n < 5 * i + 5; n++) {
                int j = neighbors[n];
                if (j >= 0 && (!checked.missing(j) || selected.get(j) && !gaps.get(j))) return j;
            }
            return -1;
        }

        boolean refresh(Function<Pos, Cell> read) {
            return refresh(read, false);
        }

        boolean refresh(Function<Pos, Cell> read, boolean rooms) {
            return refreshPage(read, rooms ? 1 : 0);
        }

        int pages() {
            return rim != null ? 2 + rim.group.pages() : paving ? 2 : 1;
        }

        boolean refreshPage(Function<Pos, Cell> read, int page) {
            if (page < 0 || page >= pages()) return false;
            int begin = page == 0 ? 0 : page == 1 ? checked.raw : rim.group.pageStart(page - 2);
            int end = page == 0 ? checked.raw
                : page == 1 ? (rim == null ? pads.size() : rim.group.start) : rim.group.pageEnd(page - 2);
            for (int i = begin; i < end; i++) {
                Pad pad = pads.get(i);
                Cell floor = read.apply(pad.pos);
                if (page == 0 && (read.apply(pad.at(1)) != Cell.AIR || read.apply(pad.at(2)) != Cell.AIR)) return false;
                if (checked.missing(i) && selected.get(i)) {
                    if (floor == pad.target) gaps.clear(i);
                    else if (floor != Cell.AIR || !gaps.get(i)) return false;
                } else if (floor.ordinal() != checked.floors[i]) return false;
            }
            edges.clear();
            for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) {
                if (contact(i) >= 0) edges.set(i);
            }
            return true;
        }
    }
}
