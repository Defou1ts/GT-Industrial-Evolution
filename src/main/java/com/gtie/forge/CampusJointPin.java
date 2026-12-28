package com.gtie.forge;

import java.util.BitSet;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.PlatformDraft.Finish;

/** Personal return address only. No observations, prices, permissions or list indices survive a restart. */
final class CampusJointPin {

    static final String KEY = "lastJointV1";
    static final int WORDS = 11;
    final int revision, bay, slot, level, door, side, x, y, z, partner;
    final Finish finish;
    final boolean whole, through;

    private CampusJointPin(int[] a) {
        revision = a[0];
        bay = a[1];
        slot = a[2];
        level = a[3];
        door = a[4];
        side = a[5];
        finish = Finish.byCode(a[6]);
        // 0/1 retain the old upper-only addresses. Even scopes from 2 are complete routes.
        partner = a[7] < 4 ? -1 : (a[7] - 4) / 2;
        whole = a[7] == 1 || a[7] >= 2 && (a[7] & 1) == 0;
        through = a[7] >= 2;
        x = a[8];
        y = a[9];
        z = a[10];
    }

    // Scopes 2/3 name one door. Each additional door key has a full and a first-part address.
    private static int scope(boolean through, boolean whole, int partner) {
        if (!through) return whole ? 1 : 0;
        return 4 + 2 * partner + (whole ? 0 : 1);
    }

    private int[] encode() {
        return new int[] { revision, bay, slot, level, door, side, finish.code, scope(through, whole, partner), x, y,
            z };
    }

    static CampusJointPin decode(CampusPlan plan, int[] a) {
        if (plan == null || a == null || a.length != WORDS || a[7] < 0 || a[7] >= 4 + 2 * CampusFork.DOORS) return null;
        CampusJointPin p = new CampusJointPin(a);
        if (p.revision <= 0 || p.revision != plan.revision
            || p.bay < 30
            || p.bay > 31
            || p.slot < 0
            || p.slot >= CampusRooms.CAPACITY
            || p.partner == (p.bay - 30) * CampusRooms.CAPACITY + p.slot
            || p.level <= 0
            || p.level >= plan.floors.size()
            || p.door < CampusJourney.NORTH
            || p.door > CampusJourney.GREENHOUSE
            || p.side < 0
            || p.side > 1
            || p.finish == null
            || plan.sector(p.x, p.z) < 0
            || p.y < 0
            || p.y > 255) return null;
        int low = plan.floors.get(0).y, high = plan.floors.get(p.level).y;
        if (high - low < 3 || high - low > 16 || p.y < low - 1 || p.y > high + 2) return null;
        for (int i = 1; i < plan.floors.size(); i++) {
            int floor = plan.floors.get(i).y;
            if (floor > low && floor < high) return null;
        }
        return p;
    }

    static CampusJointPin of(CampusJoint joint, int index) {
        if (joint == null || index < 0
            || index >= joint.checks.size()
            || joint.report == null
            || !joint.report.actions()
                .get(index))
            return null;
        CampusJourney journey = joint.span.journey;
        Part room = journey.street.approach.room;
        CampusPlan plan = journey.street.layout.plan;
        Pos at = joint.checks.get(index).pos;
        return decode(
            plan,
            new int[] { plan.revision, room.bay.id, room.slot, journey.level, journey.destination, joint.span.side,
                joint.span.finish.code, scope(joint.through, joint.whole, joint.partner), at.x, at.y, at.z });
    }

    int index(CampusJoint joint) {
        if (joint == null || joint.whole != whole
            || joint.partner != partner
            || joint.through != through
            || joint.span.side != side
            || joint.span.finish != finish) return -1;
        CampusJourney journey = joint.span.journey;
        Part room = journey.street.approach.room;
        CampusPlan plan = journey.street.layout.plan;
        if (plan.revision != revision || journey.level != level
            || journey.destination != door
            || room.bay.id != bay
            || room.slot != slot) return -1;
        Pos target = new Pos(plan.dimension, x, y, z);
        for (int i = 0; i < joint.checks.size(); i++) if (target.equals(joint.checks.get(i).pos)) return i;
        return -1;
    }

    int next(CampusJoint joint) {
        int start = index(joint);
        if (start < 0 || joint.report == null) return -1;
        BitSet actions = joint.report.actions();
        int next = actions.nextSetBit(start);
        return next < 0 ? actions.nextSetBit(0) : next;
    }

    boolean remember(CampusPlan plan, NBTTagCompound owner) {
        if (plan == null || revision != plan.revision || !plan.current(owner)) return false;
        CampusTrace.record(owner)
            .setIntArray(KEY, encode());
        return true;
    }

    static CampusJointPin read(CampusPlan plan, NBTTagCompound owner) {
        NBTTagCompound record = CampusTrace.record(owner);
        return record.hasKey(KEY, 11) ? decode(plan, record.getIntArray(KEY)) : null;
    }

    void write(PacketBuffer out) {
        for (int word : encode()) out.writeInt(word);
    }

    static int[] readWords(PacketBuffer in) {
        if (in.readableBytes() < WORDS * 4) return null;
        int[] words = new int[WORDS];
        for (int i = 0; i < WORDS; i++) words[i] = in.readInt();
        return words;
    }
}
