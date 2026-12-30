package com.gtie.forge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.State;
import com.gtie.forge.CampusProjection.Phase;

/** Per-sector totals for one checked shaft alternative. Never combines alternatives or charges the empty reserve. */
final class CampusRunSheet {

    final Bill bill;
    // Preserve the existing compact reply for the local wiring inspector only.
    private final BitSet missing = new BitSet();

    boolean missing(int index) {
        return missing.get(index);
    }

    final List<Integer> order = new ArrayList<>();
    final Tally[] sectors = new Tally[CampusPlan.COUNT];
    final Tally total = new Tally();

    // Only allocate rows for sectors crossed by the checked branch.
    static final class Tally {

        final int[] needed = new int[Phase.values().length];
        final int[] installed = new int[needed.length];

        private final int[] first = new int[needed.length];

        Tally() {
            Arrays.fill(first, -1);
        }

        void add(Phase phase, boolean gap, int index) {
            int[] count = gap ? needed : installed;
            count[Phase.ALL.ordinal()]++;
            count[phase.ordinal()]++;
            if (gap) {
                if (first[0] < 0) first[0] = index;
                if (first[phase.ordinal()] < 0) first[phase.ordinal()] = index;
            }
        }
    }

    private CampusRunSheet(Bill bill) {
        this.bill = bill;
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

    static CampusRunSheet read(PacketBuffer in, Bill bill, CampusPlan plan, CampusFeed.Branch branch) {
        int size = branch.cells.size(), n = (size + 7) / 8;
        if (bill.state != State.CLEAR || size == 0 || size > 255 || in.readableBytes() < n) return null;
        CampusRunSheet sheet = new CampusRunSheet(bill);
        int bits = 0;
        for (int i = 0; i < size; i++) {
            if (i % 8 == 0) bits = in.readUnsignedByte();
            boolean gap = (bits & 1) != 0;
            bits >>>= 1;
            Pos p = branch.cells.get(i);
            int sector = plan.sector(p.x, p.z);
            if (sector < 0) return null;
            if (sheet.sectors[sector] == null) {
                sheet.sectors[sector] = new Tally();
                sheet.order.add(sector);
            }
            Phase phase = branch.phase(i);
            if (gap) sheet.missing.set(i);
            sheet.sectors[sector].add(phase, gap, i);
            sheet.total.add(phase, gap, i);
        }
        return bits == 0 && sheet.total.installed[Phase.ALL.ordinal()] == bill.installed ? sheet : null;
    }

    String balance(CampusRunSheet before, int sector) {
        Tally now = sector < 0 ? total : sectors[sector];
        if (now == null) return "?";
        Tally old = before == null ? null : sector < 0 ? before.total : before.sectors[sector];
        int count = now.needed[0];
        return old == null || old.needed[0] == count ? Integer.toString(count) : old.needed[0] + ">" + count;
    }

    // Order sectors by their first gap. A route may revisit a sector at another height.
    int next(int sector) {
        return next(sector, Phase.ALL);
    }

    int first(int sector, Phase phase) {
        Tally row = sector < 0 ? total : sectors[sector];
        return row == null ? -1 : row.first[phase.ordinal()];
    }

    int next(int sector, Phase phase) {
        int after = sector < 0 ? -1 : first(sector, phase);
        int start = Integer.MAX_VALUE, next = Integer.MAX_VALUE;
        for (Tally row : sectors) {
            if (row == null) continue;
            int i = row.first[phase.ordinal()];
            if (i < 0) continue;
            start = Math.min(start, i);
            if (i > after) next = Math.min(next, i);
        }
        if (next == Integer.MAX_VALUE) next = start;
        return next == Integer.MAX_VALUE ? -1 : next;
    }
}
