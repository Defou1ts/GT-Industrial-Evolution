package com.gtie.forge;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Full stack on demand, plus at most one eye-level view. No live world reference. */
@SideOnly(Side.CLIENT)
final class CampusPreview {

    final CampusCamera camera;
    private CampusAvenue entrance;
    private GalleryRenderer detail;
    private int last = -1;

    CampusPreview(CampusLayout source, CampusFloors choice) {
        camera = new CampusCamera(source.expand(choice), choice.get(0).y, CampusPlan.CENTER);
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
            detail = stop == 1 ? new GalleryRenderer(new CampusWalk(camera.layout, 0, false))
                : new GalleryRenderer(new DistrictScene(camera.layout, stop == 2 ? 3 : 5, 0));
            last = stop;
        }
        return detail;
    }

    void draw(CampusRenderer renderer, int x, int y, int stop, int heading) {
        if (stop < 0) renderer.render(camera, x, y, null, null);
        else if (stop == 0) renderer.render(camera, x, y, null, gate());
        else if (stop == 1) eye(stop).render(72.5, 85.5, heading);
        else eye(stop).render(24.5, 35.5, heading);
    }
}
