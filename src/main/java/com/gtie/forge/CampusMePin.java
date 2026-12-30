package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusService.Machine;

/** Independent workshop address. Survey list indices, prices and permissions cannot survive a rescan. */
final class CampusMePin {

    static final String KEY = "lastGlassV1";
    static final int WORDS = CampusPowerPin.WORDS + 4;
    private static final int TOP = 4, DEEP = 8, SECOND = 16;
    final CampusPowerPin address;
    final int x, z, code, selection;

    private CampusMePin(CampusPowerPin address, int x, int z, int code, int selection) {
        this.address = address;
        this.x = x;
        this.z = z;
        this.code = code;
        this.selection = selection;
    }

    private static int selection(CampusFeed line, boolean second) {
        CampusHallCable cable = line.hallCable;
        return line.room.number << 5 | cable.hall
            | (cable.upper ? TOP : 0)
            | (cable.deep ? DEEP : 0)
            | (second ? SECOND : 0);
    }

    static CampusMePin accepted(CampusJoint joint, CampusFeed mv, CampusFeed line, boolean second, byte[] confirmed,
        int sector) {
        if (!CampusPowerStage.eligible(joint) || joint.report == null
            || joint.report.remaining() < 0
            || CampusPowerStage.of(mv) == null
            || line == null
            || line.hallCable == null
            || !line.valid()
            || line.service != joint.span.journey.street
            || mv.service.layout != line.service.layout
            || confirmed == null) return null;
        CampusFeed.Branch branch = second ? line.east : line.west;
        if (confirmed.length != branch.cells.size()) return null;
        CampusPlan plan = line.service.layout.plan;
        for (int i = 0; i < confirmed.length; i++) {
            Pos p = branch.cells.get(i);
            if (confirmed[i] != 0 || plan.sector(p.x, p.z) != sector) continue;
            CampusPowerPin address = CampusPowerPin.address(joint, mv, line.hallCable.mvEast, sector, Phase.ALL);
            return address == null ? null
                : new CampusMePin(address, line.target.x, line.target.z, line.target.code, selection(line, second));
        }
        return null;
    }

    // A one-window return target, derived from the old page before its port indices can change.
    // No bill, save or guide authority. Reopening must resolve the three faces on the new page.
    static CampusMePin cursor(CampusJoint joint, CampusFeed mv, CampusFeed line, boolean second, int scope) {
        if (!CampusPowerStage.eligible(joint) || CampusPowerStage.of(mv) == null
            || line == null
            || line.hallCable == null
            || !line.valid()
            || line.service != joint.span.journey.street
            || mv.service.layout != line.service.layout) return null;
        CampusPlan plan = line.service.layout.plan;
        for (Pos p : (second ? line.east : line.west).cells) {
            int sector = plan.sector(p.x, p.z);
            if (scope != -1 && sector != scope) continue;
            CampusPowerPin address = CampusPowerPin.cursor(joint, mv, line.hallCable.mvEast, sector);
            return address == null ? null
                : new CampusMePin(address, line.target.x, line.target.z, line.target.code, selection(line, second));
        }
        return null;
    }

    // Only a crossed sector of the exact branch can become a short-lived map address.
    CampusPowerPin section(CampusJoint joint, int sector, boolean power) {
        if (sector < 0 || sector >= CampusPlan.COUNT) return null;
        CampusFeed mv = CampusPowerStage.reopen(joint, address.trace);
        CampusFeed line = reopen(joint, mv);
        if (line == null) return null;
        CampusPlan plan = line.service.layout.plan;
        for (Pos cell : (power ? mv : line).selected().cells) {
            if (plan.sector(cell.x, cell.z) != sector) continue;
            return CampusPowerPin.cursor(joint, mv, mv.focusEast, sector);
        }
        return null;
    }

    CampusMePin at(CampusPowerPin scoped) {
        return new CampusMePin(scoped, x, z, code, selection);
    }

    String bend() {
        return (selection & SECOND) != 0 ? "B" : "A";
    }

    int roomNumber() {
        return selection >>> 5;
    }

    Pos endpoint(CampusPlan plan, int row) {
        CampusTrace trace = address.trace;
        if (row == 0) return new Pos(plan.dimension, plan.west + trace.x, trace.floor + 1, plan.north + trace.z);
        if (row == 1) return new Pos(plan.dimension, plan.west + trace.sx, trace.sourceY(), plan.north + trace.sz);
        return new Pos(plan.dimension, plan.west + x, trace.floor + 1, plan.north + z);
    }

    int[] encode() {
        int[] words = Arrays.copyOf(address.encode(), WORDS);
        words[WORDS - 4] = x;
        words[WORDS - 3] = z;
        words[WORDS - 2] = code;
        words[WORDS - 1] = selection;
        return words;
    }

    static CampusMePin decode(CampusPlan plan, int[] words) {
        if (words == null || words.length != WORDS) return null;
        CampusPowerPin address = CampusPowerPin.decode(plan, Arrays.copyOf(words, CampusPowerPin.WORDS));
        int x = words[WORDS - 4], z = words[WORDS - 3], code = words[WORDS - 2], flags = words[WORDS - 1];
        if (address == null || address.phase != Phase.ALL
            || x < 48
            || x >= 96
            || z < 48
            || z >= 96
            || CampusFeed.portType(code) != CampusFeed.Material.ME
            || address.trace.floor < ((flags & DEEP) != 0 ? 6 : 4)
            || (flags & TOP) != 0 && (!CampusHallCable.top(code) || address.trace.floor > 252)
            || (flags >>> 5) < 5
            || (flags >>> 5) > 16
            || (flags >>> 5) > 8 && (flags >>> 5) < 13) return null;
        return new CampusMePin(address, x, z, code, flags);
    }

    void write(PacketBuffer out) {
        for (int n : encode()) out.writeInt(n);
    }

    static CampusMePin read(CampusPlan plan, NBTTagCompound owner) {
        NBTTagCompound record = CampusTrace.record(owner);
        return record.hasKey(KEY, 11) ? decode(plan, record.getIntArray(KEY)) : null;
    }

    boolean remember(CampusPlan plan, NBTTagCompound owner) {
        if (plan == null || plan.revision != address.trace.revision || !plan.current(owner)) return false;
        CampusTrace.record(owner)
            .setIntArray(KEY, encode());
        return true;
    }

    boolean matches(CampusJoint joint, CampusFeed mv, CampusFeed line, int sector) {
        if (sector != address.sector || selection != selection(line, line.focusEast)
            || line.target.x != x
            || line.target.z != z
            || line.target.code != code) return false;
        return address.matches(joint, mv);
    }

    CampusFeed reopen(CampusJoint joint, CampusFeed mv) {
        if (!CampusPowerStage.eligible(joint) || mv == null
            || mv.service.layout.plan.revision != address.trace.revision) return null;
        CampusService street = joint.span.journey.street;
        for (int i = 0; i < street.ports.size(); i++) {
            Machine drive = street.ports.get(i);
            if (drive.x != x || drive.z != z || drive.code != code) continue;
            CampusHallCable cable = new CampusHallCable(
                selection & 3,
                i,
                (selection & TOP) != 0,
                (selection & DEEP) != 0,
                mv.focusEast);
            CampusFeed line = cable.resolve(joint);
            if (line == null) return null;
            line.focus((selection & SECOND) != 0, false);
            if (!matches(joint, mv, line, address.sector)) return null;
            for (Pos p : line.selected().cells) if (street.layout.plan.sector(p.x, p.z) == address.sector) return line;
            return null;
        }
        return null;
    }
}
