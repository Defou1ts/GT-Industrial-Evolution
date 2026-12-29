package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusProjection.Phase;

/** A wall return address and a surveyed branch, never a saved bill or permission to display a guide. */
final class CampusPowerPin {

    static final String KEY = "lastPowerV1";
    static final int WORDS = CampusTrace.WORDS + CampusJointPin.WORDS + 2;
    final CampusTrace trace;
    final CampusJointPin wall;
    final int sector;
    final Phase phase;

    private CampusPowerPin(CampusTrace trace, CampusJointPin wall, int sector, Phase phase) {
        this.trace = trace;
        this.wall = wall;
        this.sector = sector;
        this.phase = phase;
    }

    static CampusPowerPin accepted(CampusJoint joint, CampusFeed run, boolean second, byte[] confirmed, int sector,
        Phase phase) {
        if (!CampusPowerStage.eligible(joint) || joint.report == null
            || joint.report.remaining() < 0
            || CampusPowerStage.of(run) == null
            || joint.span.journey.street.layout != run.service.layout
            || confirmed == null
            || sector < 0
            || sector >= CampusPlan.COUNT
            || phase == null) return null;
        CampusFeed.Branch branch = second ? run.east : run.west;
        if (confirmed.length != branch.cells.size()) return null;
        CampusPlan plan = run.service.layout.plan;
        for (int i = 0; i < confirmed.length; i++) {
            Pos pos = branch.cells.get(i);
            if (confirmed[i] != 0 || plan.sector(pos.x, pos.z) != sector
                || phase != Phase.ALL && branch.phase(i) != phase) continue;
            return address(joint, run, second, sector, phase);
        }
        return null;
    }

    static CampusPowerPin address(CampusJoint joint, CampusFeed run, boolean second, int sector, Phase phase) {
        CampusJointPin wall = CampusJointPin.pad(joint.approach, joint.returnPad);
        return create(CampusTrace.of(run, second), wall, sector, phase.ordinal());
    }

    static CampusPowerPin cursor(CampusJoint joint, CampusFeed run, boolean second, int sector) {
        return create(
            CampusTrace.of(run, second),
            CampusJointPin.cursorPad(joint.approach, joint.returnPad),
            sector,
            Phase.ALL.ordinal());
    }

    // Local selection only. Saving still requires a fresh server-side accepted() result.
    CampusPowerPin section(int sector, Phase phase) {
        return phase == null ? null : create(trace, wall, sector, phase.ordinal());
    }

    private static CampusPowerPin create(CampusTrace trace, CampusJointPin wall, int sector, int phase) {
        if (trace == null || trace.face == 0
            || wall == null
            || wall.mask != 15
            || wall.bay != trace.bay
            || wall.slot != trace.slot
            || sector < 0
            || sector >= CampusPlan.COUNT
            || phase < 0
            || phase >= Phase.values().length) return null;
        return new CampusPowerPin(trace, wall, sector, Phase.values()[phase]);
    }

    int[] encode() {
        int[] words = Arrays.copyOf(trace.encode(), WORDS);
        System.arraycopy(wall.encode(), 0, words, CampusTrace.WORDS, CampusJointPin.WORDS);
        words[WORDS - 2] = sector;
        words[WORDS - 1] = phase.ordinal();
        return words;
    }

    static CampusPowerPin decode(CampusPlan plan, int[] words) {
        if (words == null || words.length != WORDS) return null;
        CampusTrace trace = CampusTrace.decode(plan, Arrays.copyOf(words, CampusTrace.WORDS));
        CampusJointPin wall = CampusJointPin.decode(plan, Arrays.copyOfRange(words, CampusTrace.WORDS, WORDS - 2));
        return create(trace, wall, words[WORDS - 2], words[WORDS - 1]);
    }

    static CampusPowerPin read(CampusPlan plan, NBTTagCompound owner) {
        NBTTagCompound record = CampusTrace.record(owner);
        return record.hasKey(KEY, 11) ? decode(plan, record.getIntArray(KEY)) : null;
    }

    boolean remember(CampusPlan plan, NBTTagCompound owner) {
        if (plan == null || plan.revision != trace.revision || !plan.current(owner)) return false;
        CampusTrace.record(owner)
            .setIntArray(KEY, encode());
        return true;
    }

    void write(PacketBuffer out) {
        for (int n : encode()) out.writeInt(n);
    }

    // Reopening has no bill yet. Match the geometric pad without creating a new pin.
    boolean matches(CampusJoint joint, CampusFeed run) {
        CampusTrace current = CampusTrace.of(run, run.focusEast);
        return current != null && Arrays.equals(current.encode(), trace.encode())
            && joint.returnPad >= 0
            && wall.pavingIndex(joint.approach) == joint.returnPad;
    }

    CampusJoint reopen(CampusService street) {
        if (street == null || street.approach == null || street.layout.plan.revision != trace.revision) return null;
        CampusJourney journey = CampusJourney.select(street, wall.level, wall.door);
        if (journey == null) return null;
        CampusSpan lower = CampusRim
            .design(journey, wall.side, wall.finish, wall.partner, wall.paving, wall.layer, wall.mask);
        int pad = wall.pavingIndex(lower);
        if (pad < 0) return null;
        CampusJoint joint = CampusJoint.link(lower);
        if (joint == null) return null;
        joint.returnPad = pad;
        journey.supplyHint = trace;
        return joint;
    }
}
