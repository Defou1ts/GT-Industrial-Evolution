package com.gtie.forge;

import java.util.HashSet;
import java.util.Set;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.State;

/** Optional MV leg of a linked workshop bill. All indices refer to the current local survey. */
final class CampusPowerStage {

    private static final int EAST = 1, Z_FIRST = 2, SWAP = 4;
    final int machine, source, mode;

    private CampusPowerStage(int machine, int source, int mode) {
        this.machine = machine;
        this.source = source;
        this.mode = mode;
    }

    static CampusPowerStage of(CampusFeed run) {
        if (run == null || run.shaft == null || run.supply == null || !run.valid() || run.exhausted()) return null;
        int flags = (run.shaft.east ? EAST : 0) | (run.zFirst ? Z_FIRST : 0) | (run.swap ? SWAP : 0);
        return new CampusPowerStage(run.service.selected, run.sourceIndex, flags);
    }

    static CampusPowerStage read(PacketBuffer in) {
        if (in.readableBytes() < 5) return null;
        int machine = in.readUnsignedShort(), source = in.readUnsignedShort(), mode = in.readUnsignedByte();
        return machine >= 1024 || source >= 2048 || mode > 7 ? null : new CampusPowerStage(machine, source, mode);
    }

    void write(PacketBuffer out) {
        out.writeShort(machine);
        out.writeShort(source);
        out.writeByte(mode);
    }

    boolean same(CampusPowerStage other) {
        return other != null && machine == other.machine && source == other.source && mode == other.mode;
    }

    static boolean eligible(CampusJoint joint) {
        return joint != null && joint.linked() && joint.approach.rim.group.mask == 15;
    }

    // Recreate the line on its own service cursor. Choosing F6 must not move a D6 staircase.
    private static CampusService service(CampusJoint joint) {
        CampusService street = joint.span.journey.street;
        return CampusService.street(street.layout, street.approach.room);
    }

    static CampusFeed reopen(CampusJoint joint, CampusTrace trace) {
        if (!eligible(joint) || trace == null || trace.face == 0) return null;
        return trace.reopen(service(joint));
    }

    CampusFeed resolve(CampusJoint joint) {
        if (!eligible(joint)) return null;
        CampusService street = service(joint);
        if (street == null || !street.passage(null, machine, false, null) || !CampusFeed.available(street)) return null;
        CampusFeed trunk = new CampusFeed(street, (mode & Z_FIRST) != 0).link((mode & EAST) != 0);
        return trunk == null ? null : trunk.connect(source, (mode & SWAP) != 0);
    }

    // The live world may still be empty where a planned wall, landing or access lane will go.
    // Keep only the two bounded cable footprints in memory while traversing the existing design.
    static Bill[] inspect(CampusJoint joint, CampusFeed run, ToIntFunction<Pos> read) {
        if (!eligible(joint) || of(run) == null || run.service.layout != joint.span.journey.street.layout) return null;
        return protect(joint, run, run.verifyAll(read), null);
    }

    static Bill[] protect(CampusJoint joint, CampusFeed run, Bill[] pair, CampusFeed.Branch power) {
        if (pair == null) return null;
        Set<Pos> footprint = new HashSet<>(), blocked = new HashSet<>();
        for (CampusFeed.Branch b : new CampusFeed.Branch[] { run.west, run.east }) {
            footprint.addAll(b.cells);
            footprint.addAll(b.spare);
        }
        if (power != null) {
            blocked.addAll(power.cells);
            blocked.addAll(power.spare);
        }
        for (CampusFlight.Point point : joint.checks) if (footprint.contains(point.pos)) blocked.add(point.pos);
        CampusSpan lower = joint.approach;
        for (int i = 0; i < lower.pads.size(); i++) {
            CampusSpan.Pad pad = lower.pads.get(i);
            for (int dy = 0; dy <= (i < lower.paving.walk ? 2 : 0); dy++) {
                Pos pos = pad.at(dy);
                if (footprint.contains(pos)) blocked.add(pos);
            }
        }
        for (int n = 0; n < pair.length; n++) {
            if (power == null && pair[n].state != State.CLEAR) continue;
            CampusFeed.Branch branch = n == 0 ? run.west : run.east;
            for (int i = 0; i < branch.cells.size() + branch.spare.size(); i++) {
                if (pair[n].index >= 0 && (i > pair[n].index || i == pair[n].index && pair[n].state == State.GAP))
                    break;
                if (blocked.contains(branch.point(i))) {
                    pair[n] = new Bill(State.RESERVED, i, 0, 0);
                    break;
                }
            }
        }
        return pair;
    }

    static void writeBills(PacketBuffer out, Bill[] bills) {
        int at = out.writerIndex();
        out.writeByte(0);
        for (Bill bill : bills) bill.write(out);
        for (Bill bill : bills) CampusRunSheet.write(out, bill);
        out.setByte(at, out.writerIndex() - at - 1);
    }

    static boolean readPair(PacketBuffer in, CampusFeed run) {
        run.bills = null;
        if (!in.isReadable()) return false;
        int size = in.readUnsignedByte();
        if (size < 8 || size > 72 || size > in.readableBytes()) return false;
        run.receiveShaft(new PacketBuffer(in.readSlice(size)), true);
        return run.bills[0] != CampusFeed.RESCAN;
    }

    static CampusJoint.Report readBills(PacketBuffer in, CampusJoint joint, CampusFeed run) {
        if (!readPair(in, run)) return null;
        CampusJoint.Report report = joint.read(in);
        if (report != null && report.remaining() >= 0) return report;
        run.bills = null;
        return null;
    }
}
