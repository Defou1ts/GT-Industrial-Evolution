package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.Survey.Cell;

/**
 * Alternative 1x insulated copper branches from a hatch stub to the bottom of a surveyed MV load.
 * A stub is not a source. Counts describe materials only, never a connected or powered network.
 */
final class CampusFeed {

    enum State {
        RESCAN,
        GAP,
        BLOCKED,
        RESERVED,
        BRANCH,
        CLEAR
    }

    static final class Bill {

        final State state;
        final int index, installed, repairs;

        Bill(State state, int index, int installed, int repairs) {
            this.state = state;
            this.index = index;
            this.installed = installed;
            this.repairs = repairs;
        }

        void write(PacketBuffer out) {
            out.writeByte(state.ordinal());
            out.writeByte(index);
            out.writeByte(installed);
            out.writeByte(repairs);
        }
    }

    static final Bill RESCAN = new Bill(State.RESCAN, -1, 0, 0);
    final CampusService service;
    final boolean zFirst;
    final Branch west, east;
    volatile Bill[] bills;
    boolean focusEast;

    static boolean available(CampusService s) {
        return s.approach != null && s.approach.pinned()
            && s.floor > 0
            && s.target() != null
            && MachineFaces.verticalMv(s.target().code);
    }

    CampusFeed(CampusService s, boolean zFirst) {
        service = s;
        this.zFirst = zFirst;
        west = new Branch(false);
        east = new Branch(true);
    }

    Bill[] verify(ToIntFunction<Pos> sample) {
        if (!available(service)) return null;
        Machine m = service.target();
        int code = sample.applyAsInt(service.position(m));
        if (!MachineFaces.verticalMv(code) || (code & ~1) != (m.code & ~1)) return null;
        return new Bill[] { west.review(sample), east.review(sample) };
    }

    final class Branch {

        final List<Pos> cells = new ArrayList<>();

        Branch(boolean east) {
            CampusPlan plan = service.layout.plan;
            Machine m = service.target();
            int x = east ? 85 : 57, z = 85;
            while (true) {
                cells.add(new Pos(plan.dimension, plan.west + x, service.floor - 1, plan.north + z));
                if (x == m.x && z == m.z) break;
                if (z == m.z || !zFirst && x != m.x) x += Integer.signum(m.x - x);
                else z += Integer.signum(m.z - z);
            }
            cells.add(new Pos(plan.dimension, plan.west + m.x, service.floor, plan.north + m.z));
        }

        private int bit(int i, int other) {
            if (other < 0) return GalleryCopper.bit(ForgeDirection.DOWN);
            if (other == cells.size()) return GalleryCopper.bit(ForgeDirection.UP);
            Pos a = cells.get(i), b = cells.get(other);
            if (a.y != b.y) return GalleryCopper.bit(a.y < b.y ? ForgeDirection.UP : ForgeDirection.DOWN);
            if (a.x != b.x) return GalleryCopper.bit(a.x < b.x ? ForgeDirection.EAST : ForgeDirection.WEST);
            return GalleryCopper.bit(a.z < b.z ? ForgeDirection.SOUTH : ForgeDirection.NORTH);
        }

        // One branch at a time. A side connection may already serve another machine. Do not count it as spare.
        Bill review(ToIntFunction<Pos> sample) {
            CampusPlan plan = service.layout.plan;
            int installed = 0, repairs = 0, previous = -1;
            for (int i = 0; i < cells.size(); i++) {
                Pos p = cells.get(i);
                Part cell = new Part(Kind.UTILITY, 4, 0, 0, p.x - plan.west, p.z - plan.north, 1, 1, p.y, 1);
                if (service.layout.reserved(cell)) return new Bill(State.RESERVED, i, 0, 0);
                int code = sample.applyAsInt(p);
                if (code == Cell.AIR.ordinal()) {
                    previous = -1;
                    continue;
                }
                if (!GalleryCopper.present(code)) {
                    boolean gap = !GalleryRoute.conduit(code) && CampusPassage.gap(Survey.type(code));
                    return new Bill(gap ? State.GAP : State.BLOCKED, i, 0, 0);
                }
                int mask = GalleryRoute.connections(code);
                int back = bit(i, i - 1), forward = bit(i, i + 1);
                if ((mask & ~(back | forward)) != 0) return new Bill(State.BRANCH, i, 0, 0);
                if (previous >= 0 && ((previous & bit(i - 1, i)) == 0 || (mask & back) == 0)) repairs++;
                if (i == cells.size() - 1 && (mask & forward) == 0) repairs++;
                previous = mask;
                installed++;
            }
            return new Bill(State.CLEAR, -1, installed, repairs);
        }

        Bill read(PacketBuffer in) {
            int code = in.readUnsignedByte(), index = in.readUnsignedByte();
            int installed = in.readUnsignedByte(), repairs = in.readUnsignedByte();
            if (code >= State.values().length) return RESCAN;
            State state = State.values()[code];
            if (state == State.CLEAR) return index == 255 && installed <= cells.size() && repairs <= installed
                ? new Bill(state, -1, installed, repairs)
                : RESCAN;
            if (index >= cells.size() || installed != 0 || repairs != 0) return RESCAN;
            return new Bill(state, index, 0, 0);
        }
    }
}
