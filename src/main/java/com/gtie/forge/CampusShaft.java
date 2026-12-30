package com.gtie.forge;

import java.util.List;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

/** Two service bays behind the south stair. Only the first lane carries the selected material. */
final class CampusShaft {

    final CampusService service;
    final boolean east;
    final int shelf;
    private final Part riser;

    static CampusShaft find(CampusService service, CampusFeed.Material material, boolean east) {
        int shelf = service.floor - (material == CampusFeed.Material.WATER ? 12 : 4);
        if (shelf < 0) return null;
        for (Part p : service.layout.parts) {
            if (p.kind == Kind.RISER && p.level == 0 && p.district == 4 && p.number == (east ? 4 : 3) && p.height >= 2)
                return new CampusShaft(service, p, east, shelf);
        }
        return null;
    }

    private CampusShaft(CampusService service, Part riser, boolean east, int shelf) {
        this.service = service;
        this.riser = riser;
        this.east = east;
        this.shelf = shelf;
    }

    // Run down from the core, cross below the stairs and rise into the 2x2 hatch.
    // Mirror the offset at the elbow so the adjacent empty lane never cuts across the active lane.
    void trace(List<Pos> path, Part hatch, boolean second, boolean spare) {
        CampusPlan plan = service.layout.plan;
        int x = plan.west + riser.centerX() + (spare ? 1 : 0);
        int z = plan.north + riser.z + 2;
        int end = plan.west + hatch.x + (spare ? 1 : 0);
        int exit = plan.north + hatch.z;
        int cross = exit + (second ? 1 : 3) + (spare ? east ? -1 : 1 : 0);
        for (int y = service.floor + 1; y >= shelf; y--) path.add(new Pos(plan.dimension, x, y, z));
        while (z > cross) path.add(new Pos(plan.dimension, x, shelf, --z));
        while (x != end) {
            x += Integer.signum(end - x);
            path.add(new Pos(plan.dimension, x, shelf, z));
        }
        while (z > exit) path.add(new Pos(plan.dimension, x, shelf, --z));
        int top = service.floor - 2;
        for (int y = shelf + 1; y <= top; y++) path.add(new Pos(plan.dimension, x, y, z));
    }

    // A planned lower landing or stair can still be empty in the world.
    boolean occupied(Part cell) {
        for (Part p : service.layout.parts) {
            if (p.district != 4 || p.level == 0 || p.kind == Kind.RISER || p.y > cell.y) continue;
            int height = p.kind == Kind.WALK || p.kind == Kind.WAY || p.kind == Kind.ACCESS ? 3 : p.height;
            if (p.y + height > cell.y && p.meets(cell.x, cell.z, 1, 1)) return true;
        }
        return false;
    }
}
