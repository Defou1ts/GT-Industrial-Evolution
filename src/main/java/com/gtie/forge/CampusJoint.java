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

    private static final int LANDING = 20;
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
    CampusSpan.Bill lowerStop;
    // Local cursor only. The server checks the requested pad against its own reconstruction.
    int returnPad = -1;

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
        partner = through && approach.pair != null ? approach.pair.address() : -1;
        seam = shared.size();
    }

    static CampusJoint design(CampusSpan span, boolean whole) {
        return design(span, whole, false);
    }

    static CampusJoint design(CampusSpan span, boolean whole, boolean through) {
        return design(span, whole, through, -1);
    }

    static CampusJoint design(CampusSpan span, boolean whole, boolean through, int partner) {
        return design(span, whole, through, partner, null);
    }

    static CampusJoint link(CampusSpan workshops) {
        if (workshops == null || workshops.rim == null || Integer.bitCount(workshops.rim.group.mask) < 2) return null;
        CampusSpan upper = CampusSpan.design(workshops.journey, workshops.side, workshops.finish);
        return design(upper, true, true, workshops.pair.address(), workshops);
    }

    boolean linked() {
        return approach != null && approach.rim != null;
    }

    private static CampusJoint design(CampusSpan span, boolean whole, boolean through, int partner,
        CampusSpan workshops) {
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
            street = workshops != null ? workshops
                : partner < 0 ? CampusSpan.design(span.journey, span.side, span.finish, true)
                    : CampusFork.design(span.journey, span.side, span.finish, partner);
            if (street == null) return null;
            // Prefer one page, then a split at the first upper sector. If the approaches
            // alone would overflow that first page, give them their own bill up to the landing.
            if (workshops != null) separate = true;
            else if (partner >= 0 && unique.size() + 3 * (street.pads.size() - LANDING) >= CampusJourney.LIMIT) {
                if (whole) {
                    int first = unique.size() + 3 * (street.pads.size() - LANDING);
                    for (Pad pad : span.pads) if (pad.sector != span.pads.get(0).sector) first -= 3;
                    if (first < CampusJourney.LIMIT) return null;
                }
                separate = true;
                street.branch = CampusFork.Branch.BEFORE;
            }
            // Keep the door first. Shared landing tiles retain the stricter flight and ring rules.
            Map<Pos, Point> route = new LinkedHashMap<>();
            for (int i = 0; i < street.pads.size(); i++) {
                Pad pad = street.pads.get(i);
                Point existing = unique.get(pad.pos);
                if (workshops != null && i >= workshops.paving.walk) {
                    // Floors, walls and roof have no headroom rule, but may not
                    // occupy a flight, clearance, support or gallery position.
                    if (existing != null) return null;
                    continue;
                }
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
            if (shared.size() != 4 + LANDING) return null;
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
        final CampusRim.Totals before;
        private final int[] first = { -1, -1, -1 }, counts = new int[3];

        private Report(CampusJoint joint, byte[] observed) {
            this.observed = observed;
            before = joint.linked() ? new CampusRim.Totals(joint.approach, -1, CampusRim.Phase.ALL, true) : null;
            int paid = 0, shared = 0;
            for (int i = 0; i < observed.length; i++) {
                Point p = joint.checks.get(i);
                Cell c = TYPES[observed[i]];
                if (fits(p, c)) {
                    if (joint.priced(p)) paid++;
                    if (joint.common(p)) shared++;
                } else if (c == Cell.AIR && joint.priced(p) && p.conflict != Issue.ANCHOR) {
                    gaps.set(i);
                    int phase = JointBatch.phase(joint, p);
                    if (counts[phase]++ == 0) first[phase] = i;
                    quantities[p.target.ordinal()]++;
                } else faults.set(i);
            }
            installed = paid;
            seamDone = shared;
        }

        int need(Cell c) {
            return faults.isEmpty() ? quantities[c.ordinal()] : -1;
        }

        int first(int phase) {
            return faults.isEmpty() ? first[phase] : -1;
        }

        int count(int phase) {
            return faults.isEmpty() ? counts[phase] : -1;
        }

        int combined(Cell c) {
            return before == null || !faults.isEmpty() ? -1 : before.need[c.ordinal()] + need(c);
        }

        int remaining() {
            return before == null || !faults.isEmpty() ? -1 : before.missing + gaps.cardinality();
        }

        BitSet actions() {
            return faults.isEmpty() ? gaps : faults;
        }

        boolean same(Report other) {
            return !actions().isEmpty() && unchanged(other);
        }

        // A completed walking stage can still have missing cable.
        boolean unchanged(Report other) {
            return other != null && Arrays.equals(observed, other.observed)
                && (before == null ? other.before == null
                    : other.before != null && before.bill.same(other.before.bill));
        }

        void write(PacketBuffer out) {
            out.writeBytes(observed);
            if (before != null) before.bill.write(out);
        }
    }

    // A location-only refusal cannot be used as a review for a price, save or projection.
    void readLowerStop(PacketBuffer in) {
        lowerStop = null;
        if (!linked() || in.readableBytes() != 3) return;
        CampusSpan.Bill stop = approach.read(in);
        if (stop.state == CampusPassage.State.BLOCKED) lowerStop = stop;
    }

    Report read(PacketBuffer in) {
        if (in.readableBytes() < checks.size()) return null;
        byte[] observations = new byte[checks.size()];
        in.readBytes(observations);
        for (byte code : observations)
            if (code < 0 || code >= TYPES.length || CampusLayout.protectedCell(TYPES[code])) return null;
        if (linked()) approach.bill = approach.read(in);
        if (in.isReadable()) return null;
        return checked(observations);
    }

    private Report checked(byte[] observations) {
        if (linked()) {
            if (approach.bill == null || approach.bill.state != CampusPassage.State.CLEAR) return null;
            // The first twenty triples are in street order. Require the same
            // surface and both clear heights across the two granted pages.
            int at = 0;
            for (int i = 0; i < approach.paving.walk; i++) {
                Pad pad = approach.pads.get(i);
                if (!pad.shared) continue;
                if (!checks.get(at).pos.equals(pad.pos) || !approach.bill.observed(i, TYPES[observations[at]])
                    || TYPES[observations[at + 1]] != Cell.AIR
                    || TYPES[observations[at + 2]] != Cell.AIR) return null;
                at += 3;
            }
            if (at != 3 * LANDING) return null;
        }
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
        return checked(observations);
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

        int pages() {
            return joint.linked() ? 3 + joint.approach.rim.group.pages() : 1;
        }

        boolean refreshPage(Function<Pos, Cell> read, int page) {
            if (page == 0) return refresh(read);
            return joint.linked() && approved.before.bill.fixedPage(joint.approach, page - 1, read);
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
