package com.gtie.forge;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Full stack on demand, plus at most one eye-level view. No live world reference. */
@SideOnly(Side.CLIENT)
final class CampusPreview {

    static final int POOLS = 4, FOUNDRY = 5, GREENHOUSE = 6;
    final CampusCamera camera;
    private Part foundry, greenhouse;
    private CampusAvenue entrance;
    private GalleryRenderer detail;
    private int last = -1;

    CampusPreview(CampusLayout source, CampusFloors choice) {
        camera = new CampusCamera(source.expand(choice), choice.get(0).y, CampusPlan.CENTER);
        for (Part part : camera.layout.parts) {
            if (part.low) continue;
            if (part.room() && part.bay != null
                && part.bay.id == 15
                && part.slot == 0
                && part.height >= 3
                && part.width >= 8
                && part.depth >= 8) foundry = part;
            // Same upper garden as CampusWalk. Choose the lowest suitable gallery.
            if (greenhouse == null && part.kind == Kind.GARDEN
                && part.district == 5
                && part.z == 76
                && choice.get(part.level).height >= 3) greenhouse = part;
        }
    }

    boolean available(int stop) {
        if (stop == FOUNDRY) return foundry != null;
        if (stop == GREENHOUSE) return greenhouse != null;
        return stop >= 0 && stop <= POOLS;
    }

    int next(int stop) {
        do {
            stop = (stop + 1) % (GREENHOUSE + 1);
        } while (!available(stop));
        return stop;
    }

    int elevation(int stop) {
        return camera.layout.floors.get(stop == GREENHOUSE ? greenhouse.level : 0).y;
    }

    double eyeX(int stop) {
        // Keep the column at X=72 out of the sightline between the two rails.
        if (stop == 1) return 70.35;
        if (stop == FOUNDRY) return foundry.x + foundry.width * .5;
        if (stop == GREENHOUSE) return greenhouse.x + 9;
        return 24.5;
    }

    double eyeZ(int stop) {
        if (stop == 1) return 85.5;
        if (stop == FOUNDRY) return foundry.z + 1.25;
        if (stop == GREENHOUSE) return greenhouse.z + 3.5;
        return 35.5;
    }

    int direction(int stop, int heading) {
        return stop >= FOUNDRY ? (heading + CampusWalk.SOUTH) % 4 : heading;
    }

    void turn() {
        camera.turn = (camera.turn + 1) % 4;
        camera.project();
    }

    CampusAvenue gate() {
        if (entrance == null) {
            entrance = new CampusAvenue(camera.layout);
            entrance.move(CampusAvenue.GATE + 10);
        }
        return entrance;
    }

    GalleryRenderer eye(int stop) {
        if (last != stop) {
            if (stop == 2 || stop == 3)
                detail = new GalleryRenderer(new DistrictScene(camera.layout, stop == 2 ? 3 : 5, 0));
            else {
                boolean upper = stop == GREENHOUSE;
                detail = new GalleryRenderer(new CampusWalk(camera.layout, upper ? greenhouse.level : 0, upper));
            }
            last = stop;
        }
        return detail;
    }

    void draw(CampusRenderer renderer, int x, int y, int stop, int heading) {
        if (stop < 0) renderer.render(camera, x, y, null, null);
        else if (stop == 0 || stop == POOLS) {
            CampusAvenue road = gate();
            int row = stop == 0 ? CampusAvenue.GATE + 10 : CampusAvenue.SOUTH - 1;
            if (road.z != Math.max(row, road.limit())) road.move(row);
            renderer.render(camera, x, y, null, road);
        } else eye(stop).render(eyeX(stop), eyeZ(stop), direction(stop, heading));
    }
}
