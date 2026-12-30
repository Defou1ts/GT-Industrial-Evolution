package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

/** Last accepted construction guide. A cable-only projection can change the route shortcut independently. */
final class CampusBuild {

    static final String KEY = "lastBuildV1";
    static final int BYTES = CampusTrace.WORDS * 4 + 3;
    final CampusTrace trace;
    final int part, zone, sector;

    private CampusBuild(CampusTrace trace, int part, int zone, int sector) {
        this.trace = trace;
        this.part = part;
        this.zone = zone;
        this.sector = sector;
    }

    static boolean valid(int part, int zone, int sector) {
        return CampusFloorBill.validPart(part) && sector >= -1
            && sector < CampusPlan.COUNT
            && zone >= CampusCrossing.ALL
            && zone <= (CampusStorey.dual(part) ? CampusCrossing.FOURTH
                : CampusStorey.grouped(part) ? CampusCrossing.EXTRA : CampusCrossing.EAST)
            && (zone == CampusCrossing.ALL || CampusCrossing.valid(part)
                || CampusStorey.valid(part) && (zone != CampusCrossing.LINK || CampusStorey.page(part) == 0));
    }

    // The projection has already matched the reviewed bill. Only save a filter with real work in that bill.
    static CampusBuild accepted(CampusTrace trace, CampusFloorBill bill, int zone, int sector) {
        if (trace == null || bill == null
            || trace.revision != bill.plan.revision
            || !valid(bill.part, zone, sector)
            || !bill.containsWork(zone, sector, true)) return null;
        return new CampusBuild(trace, bill.part, zone, sector);
    }

    boolean remember(CampusPlan plan, NBTTagCompound owner) {
        if (!trace.remember(plan, owner)) return false;
        int n = CampusTrace.WORDS;
        int[] words = Arrays.copyOf(trace.encode(), n + 3);
        words[n] = part;
        words[n + 1] = zone;
        words[n + 2] = sector;
        CampusTrace.record(owner)
            .setIntArray(KEY, words);
        return true;
    }

    static CampusBuild read(CampusPlan plan, NBTTagCompound owner) {
        NBTTagCompound record = CampusTrace.record(owner);
        return record.hasKey(KEY, 11) ? decode(plan, record.getIntArray(KEY)) : null;
    }

    static CampusBuild decode(CampusPlan plan, int[] words) {
        int n = CampusTrace.WORDS;
        if (words == null || words.length != n + 3 || !valid(words[n], words[n + 1], words[n + 2])) return null;
        CampusTrace trace = CampusTrace.decode(plan, Arrays.copyOf(words, n));
        return trace == null ? null : new CampusBuild(trace, words[n], words[n + 1], words[n + 2]);
    }

    void write(PacketBuffer out) {
        trace.write(out);
        CampusStorey.writePart(out, part);
        out.writeByte(zone);
        out.writeByte(sector);
    }

    static int[] readWords(PacketBuffer in) {
        if (in.readableBytes() < BYTES) return null;
        int n = CampusTrace.WORDS;
        int[] data = Arrays.copyOf(CampusTrace.readWords(in), n + 3);
        data[n] = CampusStorey.readPart(in);
        if (in.readableBytes() < 2) return null;
        data[n + 1] = in.readUnsignedByte();
        data[n + 2] = in.readByte();
        return data;
    }
}
