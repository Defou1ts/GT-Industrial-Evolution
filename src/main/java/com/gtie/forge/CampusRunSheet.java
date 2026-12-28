package com.gtie.forge;

import java.util.Arrays;
import java.util.List;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.State;

/** Per-sector totals for one checked shaft alternative. Never combines alternatives or charges the empty reserve. */
final class CampusRunSheet {

    final Bill bill;
    final int[] missing = new int[CampusPlan.COUNT];
    private final int[] first = new int[CampusPlan.COUNT];
    private final byte[] gaps;

    private CampusRunSheet(Bill bill, byte[] gaps) {
        this.bill = bill;
        this.gaps = gaps;
        Arrays.fill(first, -1);
    }

    // One bit per missing piece after the two bill headers. No masks or coordinates in the price response.
    static void write(PacketBuffer out, Bill bill) {
        if (bill.state != State.CLEAR) return;
        for (int base = 0; base < bill.pieces.length; base += 8) {
            int bits = 0;
            for (int bit = 0; bit < 8 && base + bit < bill.pieces.length; bit++)
                if (bill.pieces[base + bit] == 0) bits |= 1 << bit;
            out.writeByte(bits);
        }
    }

    static CampusRunSheet read(PacketBuffer in, Bill bill, CampusPlan plan, List<Pos> path) {
        int size = path.size(), n = (size + 7) / 8;
        if (bill.state != State.CLEAR || size == 0 || size > 255 || in.readableBytes() < n) return null;
        byte[] gaps = new byte[n];
        in.readBytes(gaps);
        CampusRunSheet sheet = new CampusRunSheet(bill, gaps);
        int total = 0;
        for (int i = 0; i < n * 8; i++) {
            if (!sheet.gap(i)) continue;
            if (i >= size) return null;
            Pos p = path.get(i);
            int sector = plan.sector(p.x, p.z);
            if (sector < 0) return null;
            if (sheet.missing[sector]++ == 0) sheet.first[sector] = i;
            total++;
        }
        return total + bill.installed == size ? sheet : null;
    }

    boolean gap(int i) {
        return (gaps[i / 8] & (1 << (i % 8))) != 0;
    }

    // Order sectors by their first gap. A route may revisit a sector at another height.
    int next(int sector) {
        int after = sector < 0 ? -1 : first[sector];
        int start = Integer.MAX_VALUE, next = Integer.MAX_VALUE;
        for (int i : first) {
            if (i < 0) continue;
            start = Math.min(start, i);
            if (i > after) next = Math.min(next, i);
        }
        if (next == Integer.MAX_VALUE) next = start;
        return next == Integer.MAX_VALUE ? -1 : next;
    }
}
