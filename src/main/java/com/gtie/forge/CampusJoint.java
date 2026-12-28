package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.Survey.Cell;

/** One switchback with optional street and either the first gallery sector or the full upper walk. */
final class CampusJoint {

    private static final Cell[] TYPES = Cell.values();
    final CampusSpan span;
    final boolean whole;
    final CampusFlight flight;
    final List<Point> checks;
    final int seam;
    final boolean through, separateStreet;
    final CampusSpan approach;
    final int partner;
    private final Set<Pos> shared;
    volatile Report report;

    private CampusJoint(CampusSpan span, boolean whole, CampusFlight flight, List<Point> checks, Set<Pos> shared,
        CampusSpan approach, boolean separateStreet) {
        this.span = span;
        this.whole = whole;
        this.flight = flight;
        this.checks = checks;
        this.shared = shared;
        this.approach = approach;
        this.separateStreet = separateStreet;
        through = approach != null;
        partner = through && approach.pair != null ? CampusFork.key(approach.pair.other.street.approach.room) : -1;
        seam = shared.size();
    }

    static CampusJoint design(CampusSpan span, boolean whole) {
        return design(span, whole, false);
    }

    static CampusJoint design(CampusSpan span, boolean whole, boolean through) {
        return design(span, whole, through, -1);
    }

    static CampusJoint design(CampusSpan span, boolean whole, boolean through, int partner) {
        if (span == null || span.lower || span.tail || partner < -1 || !through && partner >= 0) return null;
        CampusLayout layout = span.journey.street.layout;
        CampusPlan plan = layout.plan;
        CampusFlight flight = CampusFlight.template(plan, new CampusFlight.Choice(span.side == 1, span.finish));
        if (!flight.levels() || flight.top.y != span.pads.get(0).pos.y
            || layout.protectedArea(
                new Part(
                    Kind.CORE,
                    4,
                    0,
                    0,
                    flight.x - plan.west - 1,
                    82,
                    12,
                    13,
                    flight.bottom.y - 1,
                    flight.top.y - flight.bottom.y + 4)))
            return null;
        Map<Pos, Point> unique = new LinkedHashMap<>();
        for (Point p : flight.requirements()) if (!add(unique, p)) return null;
        for (Point p : flight.points) if (!add(unique, p)) return null;
        Set<Pos> shared = new HashSet<>();
        for (Pad pad : span.pads) {
            if (!whole && pad.sector != span.pads.get(0).sector) continue;
            Point existing = unique.get(pad.pos);
            if (existing != null) {
                // The two anchor tiles are prerequisites. The other two are flight placements.
                if (existing.target != pad.target
                    || existing.conflict != Issue.ANCHOR && existing.conflict != Issue.FLOOR) return null;
                shared.add(pad.pos);
            } else unique.put(pad.pos, new Point(pad.pos, pad.target, Issue.CLEAR));
            for (int dy = 1; dy <= 2; dy++)
                if (!add(unique, new Point(pad.at(dy), Cell.AIR, Issue.HEIGHT))) return null;
            if (unique.size() >= CampusJourney.LIMIT) return null;
        }
        if (shared.size() != 4) return null;
        CampusSpan street = null;
        boolean separate = false;
        if (through) {
            street = partner < 0 ? CampusSpan.design(span.journey, span.side, span.finish, true)
                : CampusFork.design(span.journey, span.side, span.finish, partner);
            if (street == null) return null;
            // Prefer one page, then a split at the first upper sector. If the two streets
            // alone would overflow that first page, give them their own bill up to the landing.
            if (partner >= 0 && unique.size() + 3 * (street.pads.size() - 20) >= CampusJourney.LIMIT) {
                if (whole) {
                    int first = unique.size() + 3 * (street.pads.size() - 20);
                    for (Pad pad : span.pads) if (pad.sector != span.pads.get(0).sector) first -= 3;
                    if (first < CampusJourney.LIMIT) return null;
                }
                separate = true;
                street.branch = CampusFork.Branch.BEFORE;
            }
            // Keep the door first. Shared landing tiles retain the stricter flight and ring rules.
            Map<Pos, Point> route = new LinkedHashMap<>();
            for (Pad pad : street.pads) {
                Point existing = unique.get(pad.pos);
                if (pad.shared) {
                    if (existing == null || existing.target != pad.target
                        || existing.conflict != Issue.ANCHOR && existing.conflict != Issue.FLOOR) return null;
                    shared.add(pad.pos);
                    route.put(pad.pos, existing);
                } else {
                    if (existing != null) return null;
                    if (separate) {
                        // Splitting the bills must not hide a collision with this flight.
                        for (int dy = 1; dy <= 2; dy++) {
                            Point above = unique.get(pad.at(dy));
                            if (above != null && (above.target != Cell.AIR || above.conflict != Issue.HEIGHT))
                                return null;
                        }
                        continue;
                    }
                    route.put(pad.pos, new Point(pad.pos, pad.target, Issue.CLEAR));
                }
                for (int dy = 1; dy <= 2; dy++) route.put(pad.at(dy), new Point(pad.at(dy), Cell.AIR, Issue.HEIGHT));
            }
            for (Point p : unique.values()) {
                if (!add(route, p) || route.size() >= CampusJourney.LIMIT) return null;
            }
            if (shared.size() != 24) return null;
            unique = route;
        }
        return new CampusJoint(span, whole, flight, new ArrayList<>(unique.values()), shared, street, separate);
    }

    private static boolean add(Map<Pos, Point> unique, Point p) {
        Point old = unique.putIfAbsent(p.pos, p);
        return old == null || old.conflict == p.conflict && old.target == p.target;
    }

    boolean common(Point p) {
        return shared.contains(p.pos);
    }

    // The ring bill owns anchors outside this walk. No price is inferred for missing footings.
    boolean priced(Point p) {
        return p.target != null && p.target != Cell.AIR && (p.conflict != Issue.ANCHOR || common(p));
    }

    private static boolean fits(Point p, Cell actual) {
        if (p.conflict == Issue.SUPPORT) return CampusDeck.support(actual);
        if (p.conflict == Issue.CLEAR) return CampusJourney.walkable(actual);
        return p.target == actual;
    }

    static final class Report {

        private final byte[] observed;
        final BitSet faults = new BitSet(), gaps = new BitSet();
        private final int[] quantities = new int[TYPES.length];
        final int installed, seamDone;

        private Report(CampusJoint joint, byte[] observed) {
            this.observed = observed;
            int paid = 0, shared = 0;
            for (int i = 0; i < observed.length; i++) {
                Point p = joint.checks.get(i);
                Cell c = TYPES[observed[i]];
                if (fits(p, c)) {
                    if (joint.priced(p)) paid++;
                    if (joint.common(p)) shared++;
                } else if (c == Cell.AIR && joint.priced(p) && p.conflict != Issue.ANCHOR) {
                    gaps.set(i);
                    quantities[p.target.ordinal()]++;
                } else faults.set(i);
            }
            installed = paid;
            seamDone = shared;
        }

        int need(Cell c) {
            return faults.isEmpty() ? quantities[c.ordinal()] : -1;
        }

        BitSet actions() {
            return faults.isEmpty() ? gaps : faults;
        }

        boolean same(Report other) {
            return other != null && !actions().isEmpty() && Arrays.equals(observed, other.observed);
        }

        void write(PacketBuffer out) {
            out.writeBytes(observed);
        }
    }

    Report read(PacketBuffer in) {
        if (in.readableBytes() != checks.size()) return null;
        byte[] observations = new byte[checks.size()];
        in.readBytes(observations);
        for (byte code : observations)
            if (code < 0 || code >= TYPES.length || CampusLayout.protectedCell(TYPES[code])) return null;
        return new Report(this, observations);
    }

    Report inspect(ToIntFunction<Pos> sample) {
        CampusService rise = span.journey.paths[span.side].rise;
        Machine gt = CampusAscent.anchor(rise);
        if (gt != null) {
            int code = sample.applyAsInt(rise.position(gt));
            if (!MachineFaces.present(code) || (code & ~1) != (gt.code & ~1)) return null;
        }
        byte[] observations = new byte[checks.size()];
        for (int i = 0; i < checks.size(); i++) {
            Cell c = Survey.type(sample.applyAsInt(checks.get(i).pos));
            if (CampusLayout.protectedCell(c)) return null;
            observations[i] = (byte) c.ordinal();
        }
        return new Report(this, observations);
    }

    /** A local diagnostic marker never turns into a placement instruction. */
    static final class Guide {

        final CampusJoint joint;
        final boolean diagnostic;
        final BitSet remaining;
        final Report approved;

        Guide(CampusJoint joint) {
            this.joint = joint;
            approved = joint.report;
            diagnostic = !approved.faults.isEmpty();
            remaining = (BitSet) approved.actions()
                .clone();
        }

        boolean refresh(Function<Pos, Cell> read) {
            for (int i = 0; i < joint.checks.size(); i++) {
                Point p = joint.checks.get(i);
                Cell c = read.apply(p.pos);
                if (!diagnostic && approved.gaps.get(i)) {
                    if (c == p.target) remaining.clear(i);
                    else if (c != Cell.AIR || !remaining.get(i)) return false;
                } else if (c.ordinal() != approved.observed[i]) return false;
            }
            return true;
        }
    }
}
