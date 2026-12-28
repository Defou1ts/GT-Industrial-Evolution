package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusStair.Step;
import com.gtie.forge.CampusWalk.Entry;

/** Street to the upper gallery. Walk the two outer skirts of the service opening, never across the open hatch. */
final class CampusAscent {

    private CampusAscent() {}

    static int level(CampusLayout layout) {
        int main = layout.floors.get(0).y;
        for (int i : layout.order) if (layout.floors.get(i).y > main) return i;
        return -1;
    }

    static boolean supported(CampusLayout layout, int level) {
        if (level <= 0 || level != level(layout)) return false;
        CampusFloors.Floor lower = layout.floors.get(0), upper = layout.floors.get(level);
        int rise = upper.y - lower.y;
        return rise >= 3 && rise <= 16 && lower.height >= 3 && upper.height >= 3;
    }

    static int foot(boolean east) {
        return east ? 83 : 59;
    }

    static boolean core(Part p) {
        return p.meets(51, 85, 8, 8) || p.meets(85, 85, 8, 8);
    }

    // Same switchbacks and two-wide approaches as CampusFlight. Retain the real tread depth
    // so inspecting a riser never counts the next higher stair block as a low ceiling.
    static List<Step> steps(CampusLayout layout, int level, boolean east) {
        List<Step> path = new ArrayList<>();
        if (!supported(layout, level)) return path;
        int base = layout.floors.get(0).y, top = layout.floors.get(level).y;
        CampusStair.Path add = (x, z, w, d, y, landing) -> {
            Part p = new Part(Kind.WALK, 4, y == top ? level : 0, 0, x, z, w, d, y, 1);
            path.add(new Step(layout, p, landing));
        };
        int start = foot(east), sign = east ? 1 : -1, inner = start + 4 * sign;
        for (int z = 84; z >= 83; z--) add.add(start, z, 2, 2, base, false);
        for (int i = 1; i <= 4; i++) add.add(start + i * sign, 83, 2, 2, base, false);
        add.add(inner, 84, 2, 2, base, false);
        add.add(inner, 85, 2, 2, base, true);
        CampusStair.flights(east, base, top - base, add);
        add.add(inner, 84, 2, 2, top, false);
        add.add(inner, 83, 2, 2, top, false);
        for (int i = 1; i <= 4; i++) add.add(inner - i * sign, 83, 2, 2, top, false);
        add.add(start, 84, 2, 2, top, false);
        for (int x = start; x != 72; x -= sign) add.add(x, 85, 2, 2, top, false);
        add.add(72, 85, 2, 2, top, true);
        // Do not route over a guarded line below E6. The last safe side exit on the bridge
        // joins the northbound gallery before the opening, without crossing either hatch.
        int turn = -1;
        for (int i = 0; i < path.size(); i++) {
            Step step = path.get(i);
            Part p = step.part;
            if (step.blocked) {
                if (turn < 0) break;
                path.subList(turn + 1, path.size())
                    .clear();
                path.set(turn, new Step(layout, path.get(turn).part, true));
                break;
            }
            if (p.y == top && p.x == start + 2 * sign && p.z == 83) turn = i;
        }
        return path;
    }

    // A resurvey at the door, landing or stairs must contain the whole headroom of one stride.
    // The alternative anchor is a surveyed live GT machine in E6 directly below the destination.
    static boolean anchored(CampusService service, Route route) {
        if (!route.arrived() || !service.approach.pinned()) return false;
        if (anchor(service) != null) return true;
        for (Step step : route.path) if (!step.unknown && !step.blocked) return true;
        return false;
    }

    private static Machine anchor(CampusService service) {
        for (Machine machine : service.machines) {
            if (machine.x >> 4 == 4 && machine.z >> 4 == 5) return machine;
        }
        return null;
    }

    // Single live pass. Only skip columns that were just sampled at the same elevation.
    static Result inspect(CampusService service, ToIntFunction<Pos> sample) {
        Route route = service.route;
        if (!anchored(service, route) || route.path.size() > CampusService.MAX_STEPS) return CampusPassage.RESCAN;
        Machine machine = anchor(service);
        int remaining = 1024;
        if (machine != null) {
            int code = sample.applyAsInt(service.position(machine));
            if (!MachineFaces.present(code) || (code & ~1) != (machine.code & ~1)) return CampusPassage.RESCAN;
            remaining--;
        }
        Part previous = null;
        int last = route.path.size() - 1;
        for (int n = 0; n <= last; n++) {
            int i = route.inspectDown ? last - n : n;
            Part p = route.path.get(i).part;
            for (int z = p.z; z < p.z + p.depth; z++) for (int x = p.x; x < p.x + p.width; x++) {
                if (previous != null && previous.y == p.y && previous.meets(x, z, 1, 1)) continue;
                if ((remaining -= 2) < 0) return CampusPassage.RESCAN;
                Result stop = CampusPassage.column(service.layout.plan, x, p.y, z, i, sample);
                if (stop != null) return stop;
            }
            previous = p;
        }
        return new Result(State.CLEAR, route.inspectDown ? 0 : last, null);
    }

    static CampusService select(CampusPlan plan, Survey page, SiteReservations sites, int bay, int slot, int level,
        Entry entry) {
        if (entry != Entry.D6 && entry != Entry.F6) return null;
        CampusService street = CampusPassage.street(plan, page, sites, bay, slot);
        if (street == null || !supported(street.layout, level)) return null;
        return street.climb(level, entry);
    }
}
