package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntPredicate;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.Branch;
import com.gtie.forge.CampusFeed.Material;
import com.gtie.forge.CampusFeed.State;

/** Single-use, server-reviewed construction reference. No blueprint, inventory or placement data. */
final class CampusProjection {

    // A failed 1:1 request may carry one reason, never a position or a new bill.
    // Bytes above 64 cannot be part of a valid projection, even for an older reader.
    enum Refusal {

        UNVERIFIED(0, "meUnverified"),
        CHANGED(128, "meChanged"),
        BLOCKED(129, "airBlocked"),
        SPARE(130, "spareBusy"),
        BRANCH(131, "mvTee"),
        RESERVED(132, "mvReserved");

        private final int code;
        final String label;

        Refusal(int code, String label) {
            this.code = code;
            this.label = label;
        }

        static Refusal from(Bill prior, Bill fresh) {
            if (prior == null || prior.pieces == null || !prior.needsGuide(prior.pieces.length) || fresh == null)
                return UNVERIFIED;
            switch (fresh.state) {
                case CLEAR:
                    return CHANGED;
                case BLOCKED:
                    return BLOCKED;
                case SPARE:
                    return SPARE;
                case BRANCH:
                    return BRANCH;
                case RESERVED:
                    return RESERVED;
                default:
                    return UNVERIFIED;
            }
        }

        void write(PacketBuffer out) {
            if (this != UNVERIFIED) out.writeByte(code);
        }

        static Refusal read(PacketBuffer in) {
            if (in.readableBytes() != 1) return UNVERIFIED;
            int code = in.readUnsignedByte();
            for (Refusal reason : values()) if (reason.code == code) return reason;
            return UNVERIFIED;
        }
    }

    enum Phase {

        ALL("gtie.cable.fullRun"),
        SUPPLY("gtie.cable.source"),
        RISER("gtie.model.riser"),
        SHELF("gtie.cable.crossing"),
        HATCH("gtie.model.hatch"),
        BRANCH("gtie.cable.toPort");

        final String key;

        Phase(String key) {
            this.key = key;
        }
    }

    private final Phase[] sections;
    private final byte[] sectors;
    private final int[] needed = new int[Phase.values().length];
    final List<Pos> path, spare;
    final Pos input;
    final CampusSupply supply;
    final Material material;
    final String name;
    final int missing, repairs;
    private final byte[] pieces;
    private final List<Integer> joints;

    // Encoded as 0 for verified air, 1..64 for a compatible segment and its connection mask.
    static byte[] confirm(Bill before, Bill after) {
        return confirm(before, after, false);
    }

    static byte[] confirm(Bill before, Bill after, boolean building) {
        if (before == null || after == null
            || after.state != State.CLEAR
            || before.pieces == null
            || before.state != State.CLEAR
            || !building && !before.needsGuide(before.pieces.length)
            || !Arrays.equals(before.pieces, after.pieces)) return null;
        return after.pieces;
    }

    static CampusProjection read(CampusFeed feed, boolean second, PacketBuffer in) {
        return read(feed, second, in, -1);
    }

    static CampusProjection read(CampusFeed feed, boolean second, PacketBuffer in, int sector) {
        return read(feed, second, in, sector, false);
    }

    static CampusProjection read(CampusFeed feed, boolean second, PacketBuffer in, int sector, boolean building) {
        if (sector < -1 || sector >= CampusPlan.COUNT) return null;
        Bill[] pair = feed.bills;
        if (!feed.staged() || feed.exhausted() || pair == null || pair.length != 2) return null;
        Branch branch = second ? feed.east : feed.west;
        Bill bill = pair[second ? 1 : 0];
        int size = branch.cells.size();
        if (bill.state != State.CLEAR || !building && !bill.needsGuide(size) || in.readableBytes() != size) return null;
        byte[] pieces = new byte[size];
        in.readBytes(pieces);
        for (byte item : pieces) if (item < 0 || item > 64) return null;
        // Validate masks, direction, joints and both counts against the reviewed branch.
        int[] cursor = { 0 };
        List<Integer> joints = new ArrayList<>();
        Bill decoded = branch.review(p -> {
            int piece = cursor[0] < size ? pieces[cursor[0]++] : 0;
            return piece == 0 ? 0 : feed.material.base + piece - 1;
        }, joints);
        if (decoded.state != State.CLEAR || decoded.installed != bill.installed || decoded.repairs != bill.repairs)
            return null;
        CampusProjection result = new CampusProjection(feed, second, branch, pieces, joints, sector);
        return !building && result.missing == 0 && result.repairs == 0 ? null : result;
    }

    private CampusProjection(CampusFeed feed, boolean second, Branch branch, byte[] pieces, List<Integer> joints,
        int sector) {
        path = new ArrayList<>(branch.cells);
        spare = new ArrayList<>(branch.spare);
        input = feed.service.position(feed.target);
        supply = feed.supply;
        material = feed.material;
        name = (feed.hallCable != null ? "ME " + feed.room.number : feed.shaft.east ? "F6" : "D6")
            + (second ? " B" : " A")
            + (sector < 0 ? "" : " / " + CampusPlan.label(sector));
        CampusPlan plan = feed.service.layout.plan;
        // Assign a seam to its downstream segment. The receiver contact belongs to the final segment.
        if (sector >= 0) joints.removeIf(i -> {
            Pos p = path.get(Math.min(i, path.size() - 1));
            return plan.sector(p.x, p.z) != sector;
        });
        this.joints = joints;
        repairs = joints.size();
        this.pieces = pieces;
        sections = new Phase[path.size()];
        sectors = new byte[path.size()];
        int count = 0;
        for (int i = 0; i < sections.length; i++) {
            Pos p = path.get(i);
            // Only the visible gaps change. The full mask array and reserve still invalidate stale guides.
            sectors[i] = (byte) plan.sector(p.x, p.z);
            if (sector >= 0 && sectors[i] != sector) continue;
            Phase phase = branch.phase(i);
            sections[i] = phase;
            if (pieces[i] == 0) {
                needed[phase.ordinal()]++;
                count++;
            }
        }
        missing = count;
    }

    // A complete run with open contacts has no missing-piece view to return to.
    int nextJoint(int current) {
        if (current + 1 < repairs) return current + 1;
        return missing == 0 ? 0 : -1;
    }

    Pos endpoint(int joint, boolean downstream) {
        int index = joints.get(joint) - (downstream ? 0 : 1);
        if (index < 0) return supply.output;
        return index == path.size() ? input : path.get(index);
    }

    // One ordered pair per crossing, even if the branch returns at a different elevation.
    // The outside endpoint is context only. It never enters sections or the material count.
    int nextSeam(int current, Phase phase) {
        for (int i = Math.max(1, current + 1); i < sectors.length; i++) {
            if (sectors[i - 1] < 0 || sectors[i] < 0 || sectors[i - 1] == sectors[i]) continue;
            if (!includes(i - 1, phase) && !includes(i, phase)) continue;
            Pos a = path.get(i - 1), b = path.get(i);
            if (a.y == b.y && Math.abs(a.x - b.x) + Math.abs(a.z - b.z) == 1) return i;
        }
        return -1;
    }

    String sectorName(int i) {
        return CampusPlan.label(sectors[i]);
    }

    private boolean includes(int index, Phase phase) {
        return sections[index] != null && (phase == Phase.ALL || sections[index] == phase);
    }

    int missing(Phase phase) {
        return phase == Phase.ALL ? missing : needed[phase.ordinal()];
    }

    Phase advance(Phase phase) {
        Phase[] order = Phase.values();
        for (int i = phase.ordinal() + 1; i < order.length; i++) if (needed[i] > 0) return order[i];
        return Phase.ALL;
    }

    boolean gap(int index, Phase phase) {
        return pieces[index] == 0 && includes(index, phase);
    }

    int mask(int i) {
        return pieces[i] - 1;
    }

    int next(int start, Phase phase, IntPredicate nearby) {
        for (int i = 0; i < pieces.length; i++) {
            int index = (start + i) % pieces.length;
            if (gap(index, phase) && nearby.test(index)) return index;
        }
        return -1;
    }
}
