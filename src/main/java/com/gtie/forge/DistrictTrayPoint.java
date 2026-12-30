package com.gtie.forge;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

import com.gtie.forge.DistrictWiring.Stroke;
import com.gtie.forge.DistrictWiring.Tap;

/** One shelf position in a draft. Room objects are shared by all routes of the same scene. */
final class DistrictTrayPoint {

    final int cell;
    final List<Tap> rooms = new ArrayList<>();
    final List<Tap> departed = new ArrayList<>();
    final List<Tap> joined = new ArrayList<>();
    final boolean compared;
    private int index;

    DistrictTrayPoint(DistrictWiring wire, int cell, DistrictTrayPoint previous) {
        this.cell = cell;
        compared = previous != null && previous.cell == cell;
        if (compared) departed.addAll(previous.rooms);
        if (cell < 0 || cell >= DistrictWiring.SIDE * DistrictWiring.SIDE) return;
        for (Tap tap : wire.taps) {
            if (!uses(wire, tap, cell)) continue;
            if (compared) {
                if (!departed.removeIf(old -> old.room == tap.room)) joined.add(tap);
                if (previous.current() != null && previous.current().room == tap.room) index = rooms.size();
            }
            rooms.add(tap);
        }
    }

    private static boolean uses(DistrictWiring wire, Tap tap, int cell) {
        int x = cell % DistrictWiring.SIDE, z = cell / DistrictWiring.SIDE;
        for (int i = tap.first; i < tap.end; i++) {
            Stroke s = wire.strokes.get(i);
            if (x >= s.x && x < s.x + s.width && z >= s.z && z < s.z + s.depth) return true;
        }
        return false;
    }

    // At most two shelf widths, only on opening the point inspector. Count a room once even at its elbow.
    static int busiest(DistrictWiring wire, BitSet shared) {
        int best = -1, peak = 1;
        for (int cell = shared.nextSetBit(0); cell >= 0; cell = shared.nextSetBit(cell + 1)) {
            int count = 0;
            for (Tap tap : wire.taps) if (uses(wire, tap, cell)) count++;
            if (count > peak) {
                peak = count;
                best = cell;
            }
        }
        return best;
    }

    static int near(BitSet shared, int x, int z) {
        int best = -1, distance = 10;
        for (int i = shared.nextSetBit(0); i >= 0; i = shared.nextSetBit(i + 1)) {
            int dx = i % DistrictWiring.SIDE - x, dz = i / DistrictWiring.SIDE - z;
            int d = dx * dx + dz * dz;
            if (d < distance) {
                best = i;
                distance = d;
            }
        }
        return best;
    }

    Tap current() {
        return rooms.isEmpty() ? null : rooms.get(index);
    }

    String position() {
        return (rooms.isEmpty() ? 0 : index + 1) + "/" + rooms.size();
    }

    boolean next() {
        if (rooms.size() < 2) return false;
        index = (index + 1) % rooms.size();
        return true;
    }
}
