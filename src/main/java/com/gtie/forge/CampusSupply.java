package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

/** MV outputs on this page only. Keep two blocks of headroom under the horizontal run. */
final class CampusSupply {

    final Pos output;
    final boolean up;
    final int code;

    private CampusSupply(Pos output, int code) {
        this.output = output;
        this.code = code & ~1;
        up = this.code == GalleryRoute.FEED + 2;
    }

    static List<CampusSupply> find(CampusService service) {
        List<CampusSupply> result = new ArrayList<>();
        CampusLayout layout = service.layout;
        Survey page = layout.page;
        if (service.approach == null || page.origin.dimension != layout.plan.dimension
            || layout.floors.get(0).height < 4) return result;
        for (boolean up : new boolean[] { true, false }) {
            int y = service.floor + (up ? 1 : 4), dy = y - page.origin.y;
            if (dy < 0 || dy >= page.height) continue;
            for (int z = 0; z < page.depth; z++) for (int x = 0; x < page.width; x++) {
                int code = page.code(x, dy, z);
                if ((code & ~1) != GalleryRoute.FEED + (up ? 2 : 0)) continue;
                int wx = page.origin.x + x, wz = page.origin.z + z;
                if (CampusLayout.district(wx - layout.plan.west, wz - layout.plan.north) == 4)
                    result.add(new CampusSupply(new Pos(page.origin.dimension, wx, y, wz), code));
            }
        }
        return result;
    }

    // Prepend up to, but never including, the first riser cell. The adjacent column stays free.
    void prepend(List<Pos> path, List<Pos> spare, boolean zFirst) {
        Pos top = path.get(0), reserve = spare.get(0);
        List<Pos> lead = new ArrayList<>();
        int x = output.x, z = output.z, y = top.y + 2;
        if (up) lead.add(new Pos(top.dimension, x, y - 1, z));
        lead.add(new Pos(top.dimension, x, y, z));
        while (x != top.x || z != top.z) {
            if (z == top.z || !zFirst && x != top.x) x += Integer.signum(top.x - x);
            else z += Integer.signum(top.z - z);
            lead.add(new Pos(top.dimension, x, y, z));
        }
        lead.add(new Pos(top.dimension, top.x, y - 1, top.z));
        path.addAll(0, lead);
        spare.add(0, new Pos(top.dimension, reserve.x, y - 1, reserve.z));
        spare.add(0, new Pos(top.dimension, reserve.x, y, reserve.z));
    }

    // Empty space can still be a staircase, an access lane, a room or an upper deck.
    static boolean obstructed(CampusLayout layout, Part cell) {
        for (Part p : layout.parts) {
            if (p.district != 4 || p.y > cell.y || p.kind == Kind.RISER) continue;
            int height = p.kind == Kind.WALK || p.kind == Kind.WAY || p.kind == Kind.ACCESS ? 3 : p.height;
            if (cell.y < p.y + height && p.meets(cell.x, cell.z, 1, 1)) return true;
        }
        return false;
    }
}
