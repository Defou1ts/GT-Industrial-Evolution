package com.gtie.forge;

import java.util.Arrays;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFloorBill.Status;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.Survey.Cell;

/**
 * One or two main-storey crossings, with shared or independent entrances. Deck owns the passage, walls own the rim,
 * roofs own only their infill.
 */
final class CampusStorey {

    private static final int FIRST = 64;
    // One unsigned byte on the existing wire. Each group has one canonical slot order, even on resume.
    private static final int GROUP = 128;
    private static final int[][] SLOTS = { { 0, 1 }, { 0, 2 }, { 0, 3 }, { 1, 2 }, { 1, 3 }, { 2, 3 } };
    private static final int PAGES = 3 + (CampusFloors.MAX_HEIGHT - 2) / CampusShell.BAND;
    // 256+ addresses name the two opposite slots in travel order, a second origin and a page.
    // Older selections retain their one-byte encoding, including saved three-hall stages.
    private static final int EXTENDED = 254, DUAL = 256, SLOTS_PER_SIDE = CampusRooms.CAPACITY;
    private static final int COMBINATIONS = SLOTS_PER_SIDE * SLOTS_PER_SIDE * SLOTS_PER_SIDE;
    static final int STONE = 0, BRICK = 1, QUARTZ = 2, GLASS = 3, GLOW = 4, KEEP = 5, SIZE = 6;

    static boolean valid(int part) {
        return part >= FIRST && part < FIRST + PAGES * CampusRooms.CAPACITY || grouped(part);
    }

    static boolean grouped(int part) {
        return part >= GROUP && part < GROUP + PAGES * SLOTS.length || dual(part);
    }

    static boolean dual(int part) {
        if (part < DUAL || part >= DUAL + COMBINATIONS * PAGES) return false;
        int doors = (part - DUAL) % COMBINATIONS / SLOTS_PER_SIDE;
        return doors / SLOTS_PER_SIDE != doors % SLOTS_PER_SIDE;
    }

    static int combine(int first, int second, int fourthSlot) {
        if (!CampusCrossing.valid(first) || !CampusCrossing.valid(second)
            || first == second
            || fourthSlot < 0
            || fourthSlot >= SLOTS_PER_SIDE) return -1;
        int doors = (first - CampusCrossing.FIRST) * SLOTS_PER_SIDE + second - CampusCrossing.FIRST;
        return DUAL + doors * SLOTS_PER_SIDE + fourthSlot;
    }

    static int fourth(int part) {
        return dual(part) ? (part - DUAL) % SLOTS_PER_SIDE : -1;
    }

    static void writePart(PacketBuffer out, int part) {
        if (dual(part)) {
            out.writeByte(EXTENDED);
            out.writeShort(part);
        } else out.writeByte(part);
    }

    static int readPart(PacketBuffer in) {
        if (!in.isReadable()) return -1;
        int part = in.readUnsignedByte();
        if (part != EXTENDED) return part;
        if (in.readableBytes() < 2) return -1;
        int extended = in.readUnsignedShort();
        return dual(extended) ? extended : -1;
    }

    static int group(int a, int b) {
        if (!CampusCrossing.valid(a) || !CampusCrossing.valid(b)) return -1;
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i][0] == Math.min(a, b) - CampusCrossing.FIRST
                && SLOTS[i][1] == Math.max(a, b) - CampusCrossing.FIRST) return GROUP + i;
        }
        return -1;
    }

    static int primary(int part) {
        if (dual(part)) return CampusCrossing.FIRST + (part - DUAL) % COMBINATIONS / (SLOTS_PER_SIDE * SLOTS_PER_SIDE);
        return grouped(part) ? CampusCrossing.FIRST + SLOTS[(part - GROUP) % SLOTS.length][0] : crossing(part);
    }

    static int added(int part) {
        if (dual(part)) return CampusCrossing.FIRST + (part - DUAL) / SLOTS_PER_SIDE % SLOTS_PER_SIDE;
        return grouped(part) ? CampusCrossing.FIRST + SLOTS[(part - GROUP) % SLOTS.length][1] : -1;
    }

    static int crossing(int part) {
        if (dual(part)) return DUAL + (part - DUAL) % COMBINATIONS;
        if (grouped(part)) return GROUP + (part - GROUP) % SLOTS.length;
        return valid(part) ? CampusCrossing.FIRST + (part - FIRST) % CampusRooms.CAPACITY : part;
    }

    static int code(int part, int page) {
        if (dual(part)) return crossing(part) + page * COMBINATIONS;
        if (grouped(part)) return crossing(part) + page * SLOTS.length;
        return FIRST + page * CampusRooms.CAPACITY + crossing(part) - CampusCrossing.FIRST;
    }

    static int page(int part) {
        if (dual(part)) return (part - DUAL) / COMBINATIONS;
        if (grouped(part)) return (part - GROUP) / SLOTS.length;
        return (part - FIRST) / CampusRooms.CAPACITY;
    }

    static int bands(CampusCrossing pair) {
        return 1 + (Math.max(pair.west.height, pair.east.height) - 2) / CampusShell.BAND;
    }

    static int pages(CampusCrossing pair) {
        return bands(pair) + 1 + (Math.max(pair.west.height, pair.east.height) >= 4 ? 1 : 0);
    }

    static boolean roof(CampusFloorBill bill) {
        return page(bill.part) > bill.bands;
    }

    static boolean covers(Part room) {
        // A floor plus two walkable blocks must not become a one-block-high tunnel.
        return room.height >= 4;
    }

    static int material(Cell cell) {
        switch (cell) {
            case PAVING:
                return STONE;
            case BRICK:
                return BRICK;
            case QUARTZ:
                return QUARTZ;
            case GLASS:
                return GLASS;
            case GLOW:
                return GLOW;
            default:
                throw new IllegalArgumentException();
        }
    }

    final int[] installed = new int[SIZE], needed = new int[SIZE];
    // Missing blocks introduced by the second crossing. No earth or second shaft charge.
    final int[] additional = new int[KEEP];
    private final boolean combined;
    private int gaps;
    // Server only. The first pass retains two bits per position, never another room model.
    private final byte[][] snapshots;
    private final int selected;
    private int step;

    private CampusStorey(boolean combined) {
        this.combined = combined;
        snapshots = null;
        selected = -1;
    }

    CampusStorey(CampusCrossing pair, int part) {
        combined = pair.extra != null;
        snapshots = new byte[pages(pair)][];
        selected = page(part);
    }

    int next(int current, int count) {
        for (int offset = 1; offset <= count; offset++) {
            int page = (current + offset) % count;
            if ((gaps & 1 << page) != 0) return page;
        }
        return -1;
    }

    int total(boolean present) {
        int sum = 0;
        for (int n : present ? installed : needed) sum += n;
        return sum;
    }

    private void add(CampusFloorBill bill, int page) {
        for (int i = 0; i < bill.points.size(); i++) {
            Cell cell = bill.targets.get(i);
            if (cell == Cell.AIR) continue;
            if (bill.done(i)) installed[bill.expected(i) == Cell.EARTH ? KEEP : material(cell)]++;
            else {
                needed[material(cell)]++;
                if (combined && i >= bill.firstSize) additional[material(cell)]++;
                gaps |= 1 << page;
            }
        }
    }

    boolean invalid() {
        return step < 0;
    }

    // One page per check tick. Verify all pages a second time, ending on the requested one.
    // A missing layout invalidates the request. A refused page never carries any partial totals.
    CampusFloorBill advance(CampusFeed feed, boolean second, int part, SiteReservations sites,
        ToIntFunction<Pos> read) {
        int size = snapshots.length;
        int page = (selected + 1 + step) % size;
        CampusFloorBill bill = CampusFloorBill.design(feed, second, code(part, page));
        if (bill == null) {
            step = -1;
            return null;
        }
        bill.check(sites, read);
        if (bill.status != Status.CLEAR) return bill;
        if (step < size) {
            snapshots[page] = bill.credits();
            add(bill, page);
        } else if (!Arrays.equals(snapshots[page], bill.credits())) {
            bill.status = Status.UNKNOWN;
            return bill;
        }
        if (++step != 2 * size) return null;
        bill.storey = this;
        return bill;
    }

    boolean matches(CampusStorey other) {
        return other != null && snapshots != null
            && step == 2 * snapshots.length
            && step == other.step
            && selected == other.selected
            && Arrays.deepEquals(snapshots, other.snapshots);
    }

    void write(PacketBuffer out) {
        if (combined) for (int n : additional) out.writeShort(n);
        out.writeShort(gaps);
        for (int i = 0; i < SIZE; i++) {
            out.writeShort(installed[i]);
            out.writeShort(needed[i]);
        }
    }

    static CampusStorey read(CampusFloorBill bill, PacketBuffer in) {
        boolean combined = grouped(bill.part);
        if (in.readableBytes() < 2 + 4 * SIZE + (combined ? 2 * KEEP : 0)) return null;
        CampusStorey result = new CampusStorey(combined);
        if (combined) for (int i = 0; i < KEEP; i++) result.additional[i] = in.readUnsignedShort();
        result.gaps = in.readUnsignedShort();
        int count = pages(bill.pair);
        if (result.gaps >>> count != 0) return null;
        CampusStorey active = new CampusStorey(combined);
        active.add(bill, page(bill.part));
        if ((result.gaps & 1 << page(bill.part)) != active.gaps) return null;
        for (int i = 0; i < SIZE; i++) {
            result.installed[i] = in.readUnsignedShort();
            result.needed[i] = in.readUnsignedShort();
            if (combined && i < KEEP
                && (result.additional[i] < active.additional[i]
                    || result.needed[i] - result.additional[i] < active.needed[i] - active.additional[i]))
                return null;
            if (active.installed[i] > result.installed[i] || active.needed[i] > result.needed[i]) return null;
        }
        if (result.needed[KEEP] != 0 || result.installed[KEEP] > CampusFloorBill.LIMIT
            || (result.total(false) == 0) != (result.gaps == 0)
            || result.total(true) + result.total(false) > count * CampusFloorBill.LIMIT) return null;
        return result;
    }
}
