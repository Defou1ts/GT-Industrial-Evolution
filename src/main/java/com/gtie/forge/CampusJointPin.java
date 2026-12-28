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
    // Old stair scopes end at 515. A separate tag stores the course, paving filter and door byte.
    private static final int PAVING = 1 << 16;
    final CampusFork.Branch paving;
    // Bits 24..26 are nonzero only for a group. Retain every old single-hall address.
    final int layer, mask;
    private String halls;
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
        layer = a[7] < PAVING ? 0 : ((a[7] >>> 16) & 255) - 1;
        paving = a[7] < PAVING ? null : CampusFork.Branch.values()[(a[7] >>> 8) & 255];
        int group = a[7] >>> 24;
        mask = group != 0 ? group : layer > 0 ? CampusRim.bit(paving) : 0;
        partner = paving != null ? a[7] & 255 : a[7] < 4 ? -1 : (a[7] - 4) / 2;
        whole = paving == null && (a[7] == 1 || a[7] >= 2 && (a[7] & 1) == 0);
        through = paving == null && a[7] >= 2;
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
        return new int[] { revision, bay, slot, level, door, side, finish.code,
            paving == null ? scope(through, whole, partner) : pavingScope(paving, partner, layer, mask), x, y, z };
    }

    static CampusJointPin decode(CampusPlan plan, int[] a) {
        if (plan == null || a == null || a.length != WORDS || a[7] < 0) return null;
        if (a[7] >= PAVING && (((a[7] >>> 8) & 255) >= CampusFork.Branch.values().length
            || ((a[7] >>> 16) & 255) > CampusFloors.MAX_HEIGHT + 1
            || ((a[7] >>> 16) & 255) == 0
            || Integer.bitCount(a[7] >>> 24) == 1)) return null;
        CampusJointPin p = new CampusJointPin(a);
        if (p.revision <= 0 || p.revision != plan.revision
            || p.bay < 30
            || p.bay > 31
            || p.slot < 0
            || p.slot >= CampusRooms.CAPACITY
            || p.partner >= 0 && !CampusFork.valid((p.bay - 30) * CampusRooms.CAPACITY + p.slot, p.partner)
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
        if (p.paving != null) {
            if (!p.paving.validPaving(p.partner)) return null;
            if (p.layer == 0 ? p.mask != 0 || p.y != low : !p.wallAddress(plan) || p.y >= high) return null;
        }
        return p;
    }

    private boolean wallAddress(CampusPlan plan) {
        if (!CampusRim.validMask(paving, partner, mask)) return false;
        StringBuilder selected = new StringBuilder();
        Part room = null;
        for (CampusFork.Branch b : CampusPaving.HALLS) {
            if ((mask & CampusRim.bit(b)) == 0) continue;
            int key = b == CampusFork.Branch.HALL_ONE ? (bay - 30) * CampusRooms.CAPACITY + slot
                : b == CampusFork.Branch.HALL_TWO && CampusFork.triple(partner) ? (partner >> 3) & 7 : partner & 7;
            CampusRooms.Bay bank = CampusRooms.layout(plan.floors, 30 + key / CampusRooms.CAPACITY);
            int index = key % CampusRooms.CAPACITY;
            if (bank.room(index) == null || !bank.room(index)
                .pinned()) return false;
            Part part = bank.part(plan.floors, index, false);
            if (part.height < 3) return false;
            if (selected.length() > 0) selected.append('+');
            selected.append(part.number);
            if (b == paving) room = part;
        }
        halls = selected.toString();
        if (room == null || layer > CampusRim.layers(room)
            || y != room.y + Math.min(room.height - 1, layer)
            || !room.meets(x - plan.west, z - plan.north, 1, 1)) return false;
        int dx = x - plan.west - room.x, dz = z - plan.north - room.z;
        boolean inside = dx > 0 && dz > 0 && dx < room.width - 1 && dz < room.depth - 1;
        return inside == (layer == room.height);
    }

    String halls() {
        return halls;
    }

    private static int pavingScope(CampusFork.Branch branch, int address, int layer, int mask) {
        int multi = Integer.bitCount(mask) > 1 ? mask : 0;
        return (multi << 24) | PAVING * (1 + layer) | (branch.ordinal() << 8) | address;
    }

    static CampusJointPin floor(CampusSpan span, int index) {
        if (span.paving == null || index < 0
            || index >= span.pads.size()
            || span.bill == null
            || !span.bill.missing(index)
            || !span.includes(index, -1)) return null;
        CampusJourney j = span.journey;
        CampusPlan plan = j.street.layout.plan;
        Part room = j.street.approach.room;
        Pos at = span.pads.get(index).pos;
        return decode(
            plan,
            new int[] { plan.revision, room.bay.id, room.slot, j.level, j.destination, span.side, span.finish.code,
                pavingScope(
                    span.branch,
                    span.pair.address(),
                    span.rim == null ? 0 : span.rim.layer,
                    span.rim == null ? 0 : span.rim.group.mask),
                at.x, at.y, at.z });
    }

    int pavingIndex(CampusSpan span) {
        if (paving == null || span == null
            || span.paving == null
            || span.pair.address() != partner
            || layer != (span.rim == null ? 0 : span.rim.layer)
            || mask != (span.rim == null ? 0 : span.rim.group.mask)
            || span.branch != paving
            || span.side != side
            || span.finish != finish) return -1;
        CampusJourney j = span.journey;
        Part room = j.street.approach.room;
        if (j.street.layout.plan.revision != revision || j.destination != door
            || j.level != level
            || room.bay.id != bay
            || room.slot != slot) return -1;
        for (int i = 0; i < span.pads.size(); i++) {
            Pos at = span.pads.get(i).pos;
            if (at.x == x && at.y == y && at.z == z && span.includes(i, -1)) return i;
        }
        return -1;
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
        if (paving != null || joint == null
            || joint.whole != whole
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
