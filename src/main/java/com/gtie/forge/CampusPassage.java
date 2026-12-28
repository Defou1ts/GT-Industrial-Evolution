package com.gtie.forge;

import java.util.function.ToIntFunction;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusWalk.Entry;
import com.gtie.forge.Survey.Cell;

/** A read-only snapshot of headroom. Neither archived coverage nor an earlier check authorizes a read. */
final class CampusPassage {

    enum State {
        RESCAN,
        GAP,
        BLOCKED,
        CLEAR
    }

    static final class Result {

        final State state;
        final int step;
        final Pos point;

        Result(State state, int step, Pos point) {
            this.state = state;
            this.step = step;
            this.point = point;
        }
    }

    static final Result RESCAN = new Result(State.RESCAN, -1, null);

    private CampusPassage() {}

    static CampusService select(CampusPlan plan, Survey page, SiteReservations sites, int bay, int slot, Entry hatch,
        int machine, boolean outlet, Pos excluded) {
        if (hatch != null && hatch != Entry.D6 && hatch != Entry.F6) return null;
        CampusService service = street(plan, page, sites, bay, slot);
        if (service == null || !service.passage(hatch, machine, outlet, excluded)) return null;
        if (hatch == null) return CampusFeed.available(service) ? service : null;
        return anchored(service, service.route) ? service : null;
    }

    static CampusService street(CampusPlan plan, Survey page, SiteReservations sites, int bay, int slot) {
        if (plan == null || plan.revision <= 0
            || plan.floors.size() == 0
            || !plan.contains(page)
            || sites == null
            || bay < 30
            || bay > 31
            || slot < 0
            || slot >= CampusRooms.CAPACITY) return null;
        CampusLayout layout = new CampusLayout(plan, plan.floors, page, sites);
        for (Part part : layout.parts) {
            if (part.level != 0 || !part.room() || part.bay == null || part.bay.id != bay || part.slot != slot)
                continue;
            return CampusService.street(layout, part);
        }
        return null;
    }

    // Require a live local anchor. An unrelated scan elsewhere on the campus is insufficient.
    static boolean anchored(CampusService service, Route route) {
        if (service.climbing()) return CampusAscent.anchored(service, route);
        if (route.cover < 0 || service.approach == null || !service.approach.pinned()) return false;
        if (service.target() != null) return route.reached;
        Survey s = service.layout.page;
        int x = s.origin.x - service.layout.plan.west, z = s.origin.z - service.layout.plan.north;
        if (s.origin.y > service.floor + 1 || s.origin.y + s.height <= service.floor + 2) return false;
        for (CampusStair.Step step : route.path) {
            Part p = step.part;
            if (p.x >= x && p.x + 2 <= x + s.width && p.z >= z && p.z + 2 <= z + s.depth) return true;
        }
        return false;
    }

    // One tick, including every seam. Consecutive pads overlap by two columns, even on turns.
    // 8 + 191 * 4 + 2 at the face + 1 GT identity check = at most 775 samples.
    static Result inspect(CampusService service, ToIntFunction<Pos> sample) {
        if (service == null || !anchored(service, service.route)) return RESCAN;
        if (service.climbing()) return CampusAscent.inspect(service, sample);
        Route route = service.route;
        CampusPlan plan = service.layout.plan;
        int count = route.path.size();
        if (count > CampusService.MAX_STEPS) return RESCAN;
        if (route.reached) {
            int code = sample.applyAsInt(service.position(service.target()));
            if (!MachineFaces.present(code) || (code & ~1) != (service.target().code & ~1)) return RESCAN;
        }
        Part previous = null;
        for (int i = 0; i < count; i++) {
            Part p = route.path.get(i).part;
            if (p.y != service.floor || p.width != 2 || p.depth != 2) return RESCAN;
            if (previous != null && Math.abs(previous.x - p.x) + Math.abs(previous.z - p.z) != 1) return RESCAN;
            for (int z = p.z; z < p.z + 2; z++) for (int x = p.x; x < p.x + 2; x++) {
                if (previous != null && previous.meets(x, z, 1, 1)) continue;
                Result stop = column(plan, x, service.floor, z, i, sample);
                if (stop != null) return stop;
            }
            previous = p;
        }
        if (route.reached) {
            ForgeDirection face = service.face();
            int x = service.target().x + face.offsetX, z = service.target().z + face.offsetZ;
            Result stop = column(plan, x, service.floor, z, count - 1, sample);
            if (stop != null) return stop;
        }
        return new Result(State.CLEAR, count - 1, null);
    }

    static boolean gap(Cell cell) {
        return cell == Cell.PRIVATE || cell == Cell.UNKNOWN || cell == Cell.UNSUPPORTED;
    }

    static Result column(CampusPlan plan, int x, int floor, int z, int step, ToIntFunction<Pos> sample) {
        for (int dy = 1; dy <= 2; dy++) {
            Pos pos = new Pos(plan.dimension, plan.west + x, floor + dy, plan.north + z);
            Cell cell = Survey.type(sample.applyAsInt(pos));
            if (cell == Cell.AIR) continue;
            return new Result(gap(cell) ? State.GAP : State.BLOCKED, step, pos);
        }
        return null;
    }
}
