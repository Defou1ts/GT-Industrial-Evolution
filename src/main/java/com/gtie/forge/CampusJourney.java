package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

/** Two door-to-door routes. Join the stairs to the gallery at the turn before the open hatch. */
final class CampusJourney {

    static final int NORTH = 0, WEST = 1, GREENHOUSE = 2;
    static final int FLOOR = 4, LIMIT = 1024;
    final CampusService street;
    final int level, destination;
    final Path[] paths = new Path[2];
    volatile Result[] readings;
    // Client-side handoff from a storey. Keep only the route identity, never its old quote.
    CampusTrace supplyHint;
    boolean reverse, floor;

    static boolean walkable(Cell actual) {
        return CampusDeck.support(actual) || actual == Cell.GLOW || actual == Cell.BLUE_GLASS || actual == Cell.GLASS;
    }

    static final class Path {

        final CampusService rise;
        final CampusWalk walk;
        final int joint, end;

        private Path(CampusService rise, CampusWalk walk, int joint) {
            this.rise = rise;
            this.walk = walk;
            this.joint = joint;
            end = joint + walk.route.door;
        }

        static Path join(CampusService rise, int destination) {
            if (rise == null || !rise.route.arrived()) return null;
            Entry core = rise.route.entry;
            boolean garden = destination == GREENHOUSE;
            CampusWalk walk = new CampusWalk(rise.layout, rise.level, garden, destination == WEST, core, true);
            if (garden ? walk.garden == null : walk.entrance == null || walk.sideDoor() != (destination == WEST))
                return null;
            // Stay on this side or take the north arc. Neither path backtracks across E6.
            walk.select(garden == (core == Entry.F6) ? walk.direct : walk.detour);
            if (walk.route.end() < walk.route.door) return null;
            Part start = walk.current();
            for (int i = rise.route.top; i >= 0 && i < rise.route.path.size(); i++) {
                Part at = rise.route.path.get(i).part;
                if (at.x == start.x && at.y == start.y && at.z == start.z && at.width == 2 && at.depth == 2)
                    return new Path(rise, walk, i);
            }
            return null;
        }

        Step step(int i) {
            return i < joint ? rise.route.path.get(i) : walk.route.path.get(i - joint);
        }

        boolean anchored() {
            if (CampusAscent.anchor(rise) != null) return true;
            for (int i = 0; i <= end; i++) if (!step(i).unknown && !step(i).blocked) return true;
            return false;
        }

        boolean contains(int i, Pos pos, boolean floor) {
            if (i < 0 || i > end) return false;
            Part p = step(i).part;
            CampusPlan plan = rise.layout.plan;
            return pos.dimension == plan.dimension && (floor ? pos.y == p.y : pos.y > p.y && pos.y <= p.y + 2)
                && p.meets(pos.x - plan.west, pos.z - plan.north, 1, 1);
        }

        int landmark(int index, int direction) {
            if (direction != 1 && direction != -1) return -1;
            for (int i = index + direction; i >= 0 && i <= end; i += direction) {
                if (i == 0 || i == joint || i == end || step(i).landing) return i;
            }
            return -1;
        }

        // Index order always ascends, including during a reverse check. The first row of a rise
        // needs an upright stair in the direction of ascent. Flat rows use the deck palette.
        Cell tread(int i) {
            Part p = step(i).part;
            if (i == 0 || p.depth != 1) return null;
            Part before = step(i - 1).part;
            if (before.y == p.y) return null;
            return p.z > before.z ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH;
        }

        private Result surface(int x, int z, int i, Samples sample) {
            CampusPlan plan = rise.layout.plan;
            Pos pos = new Pos(plan.dimension, plan.west + x, step(i).part.y, plan.north + z);
            Cell actual = Survey.type(sample.applyAsInt(pos));
            if (CampusPassage.gap(actual)) return new Result(State.GAP, i, pos);
            Cell stair = tread(i);
            boolean fits = stair != null ? actual == stair : walkable(actual);
            return fits ? null : new Result(State.BLOCKED, i, pos);
        }

        private Result inspect(boolean reverse, boolean floor, Samples sample) {
            Machine gt = CampusAscent.anchor(rise);
            if (gt != null) {
                int code = sample.applyAsInt(rise.position(gt));
                if (!MachineFaces.present(code) || (code & ~1) != (gt.code & ~1)) return CampusPassage.RESCAN;
            }
            for (int n = 0; n <= end; n++) {
                int i = reverse ? end - n : n;
                Part p = step(i).part;
                for (int z = p.z; z < p.z + p.depth; z++) for (int x = p.x; x < p.x + p.width; x++) {
                    Result stop = floor ? surface(x, z, i, sample)
                        : CampusPassage.column(rise.layout.plan, x, p.y, z, i, sample);
                    if (stop != null) return stop;
                }
            }
            return new Result(State.CLEAR, reverse ? 0 : end, null);
        }
    }

    // Never carry samples across ticks. The selected route gets first use of this one grant.
    private static final class Samples implements ToIntFunction<Pos> {

        private final ToIntFunction<Pos> read;
        private final Map<Pos, Integer> cells = new HashMap<>();
        boolean exhausted;

        Samples(ToIntFunction<Pos> read) {
            this.read = read;
        }

        @Override
        public int applyAsInt(Pos pos) {
            Integer known = cells.get(pos);
            if (known != null) return known;
            if (cells.size() >= LIMIT) {
                exhausted = true;
                return Cell.UNKNOWN.ordinal();
            }
            int code = read.applyAsInt(pos);
            cells.put(pos, code);
            return code;
        }
    }

    static CampusJourney select(CampusService street, int level, int destination) {
        if (street == null || street.approach == null
            || !street.approach.pinned()
            || !CampusAscent.supported(street.layout, level)
            || destination < NORTH
            || destination > GREENHOUSE) return null;
        return new CampusJourney(street, level, destination);
    }

    private CampusJourney(CampusService street, int level, int destination) {
        this.street = street;
        this.level = level;
        this.destination = destination;
        paths[0] = Path.join(street.climb(level, Entry.D6), destination);
        paths[1] = Path.join(street.climb(level, Entry.F6), destination);
    }

    Result[] inspect(int flags, ToIntFunction<Pos> read) {
        Samples sample = new Samples(read);
        Result[] results = new Result[2];
        for (int n = 0; n < 2; n++) {
            int i = n ^ (flags & 1);
            if (paths[i] == null || !paths[i].anchored()) continue;
            Result result = paths[i].inspect((flags & 2) != 0, floor, sample);
            if (sample.exhausted) break;
            if (result == CampusPassage.RESCAN) return null;
            results[i] = result;
        }
        return results;
    }

    static void write(PacketBuffer out, Result[] results) {
        if (results == null) return;
        for (Result result : results) {
            if (result == null) {
                out.writeByte(-1);
                continue;
            }
            out.writeByte(result.state.ordinal());
            out.writeShort(result.step);
            if (result.point != null) {
                out.writeInt(result.point.x);
                out.writeByte(result.point.y);
                out.writeInt(result.point.z);
            }
        }
    }

    void receive(PacketBuffer in) {
        readings = new Result[] { CampusPassage.RESCAN, CampusPassage.RESCAN };
        Result[] next = new Result[2];
        for (int i = 0; i < 2; i++) {
            if (!in.isReadable()) return;
            int code = in.readByte();
            if (code == -1) continue;
            Path path = paths[i];
            if (path == null || in.readableBytes() < 2) return;
            int step = in.readUnsignedShort();
            if (code == State.CLEAR.ordinal()) {
                if (step != (reverse ? 0 : path.end)) return;
                next[i] = new Result(State.CLEAR, step, null);
            } else {
                if ((code != State.BLOCKED.ordinal() && code != State.GAP.ordinal()) || in.readableBytes() < 9) return;
                Pos p = new Pos(street.layout.plan.dimension, in.readInt(), in.readUnsignedByte(), in.readInt());
                if (!path.contains(step, p, floor)) return;
                next[i] = new Result(State.values()[code], step, p);
            }
        }
        if (!in.isReadable()) readings = next;
    }
}
