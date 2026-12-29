package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;

/** Two whole, disjoint inset courses on a single saved floor. No client coordinates. */
final class CampusTrimPair {

    static final class Bounds {

        final int x, y, z, east, south;
        final int reads;

        Bounds(CampusPlan plan, Part room) {
            x = plan.west + room.x - 1;
            y = room.y;
            z = plan.north + room.z - 1;
            east = x + room.width + 1;
            south = z + room.depth + 1;
            // Two layers including the margin + at most six extra headroom samples.
            reads = (east - x + 1) * (south - z + 1) * 2 + 6;
        }

        Bounds(Bounds a, Bounds b) {
            x = Math.min(a.x, b.x);
            y = a.y;
            z = Math.min(a.z, b.z);
            east = Math.max(a.east, b.east);
            south = Math.max(a.south, b.south);
            int overlapX = Math.max(0, Math.min(a.east, b.east) - Math.max(a.x, b.x) + 1);
            int overlapZ = Math.max(0, Math.min(a.south, b.south) - Math.max(a.z, b.z) + 1);
            reads = a.reads + b.reads - 2 * overlapX * overlapZ;
        }

        boolean fits() {
            return reads <= 4 * 256 && Survey.valid(x, y, z, east - x + 1, 3, south - z + 1);
        }
    }

    final CampusFacade first, second;
    final int lamps, total;

    private CampusTrimPair(CampusFacade first, CampusFacade second) {
        this.first = first;
        this.second = second;
        lamps = first.trim.lamps[CampusTrim.ALL] + second.trim.lamps[CampusTrim.ALL];
        total = first.points.size() + second.points.size();
    }

    static Choice choice(Part room) {
        return new Choice(room.bay.id, room.slot, CampusTrim.ALL, new CampusTrim(room).material, Section.TRIM);
    }

    static boolean valid(Choice a, Choice b) {
        return a != null && b != null
            && a.valid()
            && b.valid()
            && a.section == Section.TRIM
            && b.section == Section.TRIM
            && a.phase == CampusTrim.ALL
            && b.phase == CampusTrim.ALL
            && a.bay / 36 == b.bay / 36
            && (a.bay != b.bay || a.slot != b.slot);
    }

    static CampusTrimPair select(CampusPlan plan, Survey page, Choice a, Choice b) {
        if (!valid(a, b)) return null;
        CampusFacade left = CampusFacade.select(plan, page, a);
        CampusFacade right = CampusFacade.select(plan, page, b);
        if (left == null || right == null || left.frame == null || right.frame == null || left.y != right.y)
            return null;
        Part p = left.room, q = right.room;
        if (p.meets(q.x, q.z, q.width, q.depth) || !new Bounds(new Bounds(plan, p), new Bounds(plan, q)).fits())
            return null;
        return new CampusTrimPair(left, right);
    }

    int sector(Point point) {
        return first.plan.sector(point.pos.x, point.pos.z);
    }

    CampusFacade owner(Point point) {
        CampusPlan plan = first.plan;
        return first.room.meets(point.pos.x - plan.west, point.pos.z - plan.north, 1, 1) ? first : second;
    }

    Bill review(SiteReservations sites, ToIntFunction<Pos> read) {
        if (sites == null) return new Bill().fail(Issue.LOCK, null);
        return inspect(sites, read);
    }

    Bill snapshot() {
        return inspect(null, first::snapshot);
    }

    // The client uses the same geometry to stop a live guide if either doorway is obstructed.
    Bill inspect(SiteReservations sites, ToIntFunction<Pos> read) {
        Map<Pos, Integer> shared = new HashMap<>();
        ToIntFunction<Pos> once = p -> {
            if (p.x < second.x - 1 || p.x > second.x + second.room.width
                || p.z < second.z - 1
                || p.z > second.z + second.room.depth
                || p.x < first.x - 1
                || p.x > first.x + first.room.width
                || p.z < first.z - 1
                || p.z > first.z + first.room.depth) return read.applyAsInt(p);
            return shared.computeIfAbsent(p, read::applyAsInt);
        };
        Bill a = sites == null ? first.inspect(once, false) : first.review(sites, once);
        if (a.issue != Issue.CLEAR) return a;
        Bill b = sites == null ? second.inspect(once, false) : second.review(sites, once);
        if (b.issue != Issue.CLEAR) return b;
        a.done += b.done;
        a.lamps += b.lamps;
        a.missing.addAll(b.missing);
        return a;
    }
}
