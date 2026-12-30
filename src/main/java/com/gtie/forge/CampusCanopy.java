package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.GalleryScene.Box;

/** A light well above the clear 24 x 24 void. A single outline drives both scales of the sketch. */
final class CampusCanopy {

    private static final int TEAL = 0x64dce3, WHITE = 0xd5e8ef, SLATE = 0x41566b, AMBER = 0xfab04a, GLASS = 0x5ca1bc,
        LEAF = 0x509651, COPPER = 0xca7443;

    final List<Part> beams = new ArrayList<>(48);
    private final CampusLayout layout;
    private final int level, height, floor;

    CampusCanopy(CampusLayout layout, int level, int height) {
        this.layout = layout;
        this.level = level;
        this.height = height;
        floor = layout.floors.get(level).y;
        if (height < 4 || floor < layout.floors.get(0).y) return;
        switch (layout.floors.base) {
            case ATRIUM:
                // Four glazed arms, open between the nested steps.
                for (int i : new int[] { 0, 3, 6, 9 }) {
                    frame(i, i < 6 ? 1 : 0, i % 2 == 0 ? WHITE : TEAL);
                }
                for (int edge : new int[] { 60, 75 }) {
                    strip(71, edge, 2, 9, 0, GLASS);
                    strip(edge, 71, 9, 2, 0, GLASS);
                }
                break;
            case BOULEVARD:
                for (int x : new int[] { 60, 63, 80, 83 }) strip(x, 60, 1, 24, 0, SLATE);
                for (int z : new int[] { 62, 72, 81 }) strip(60, z, 24, 2, 1, AMBER);
                for (int x : new int[] { 65, 67, 76 }) strip(x, 60, 1, 24, 0, COPPER);
                break;
            case TERRACES:
                for (int i = 0; i < 4; i++) {
                    for (int x : new int[] { 60 + i * 2, 82 - i * 2 }) {
                        strip(x, 60 + i * 2, 2, 24 - i * 4, i < 2 ? 1 : 0, (i & 1) == 0 ? LEAF : GLASS);
                    }
                    int z = 60 + 2 * i;
                    strip(62 + 2 * i, z, 20 - 4 * i, 1, i < 2 ? 1 : 0, WHITE);
                }
                break;
            case ORBITAL:
                // Chamfered hull rings around an open observation oculus.
                for (int i : new int[] { 0, 4, 8 }) {
                    int min = 60 + i, max = 83 - i, drop = i == 0 ? 1 : 0;
                    for (int edge : new int[] { min, max }) {
                        strip(min + 3, edge, max - min - 5, 1, drop, WHITE);
                        strip(edge, min + 3, 1, max - min - 5, drop, WHITE);
                    }
                    for (int x : new int[] { min + 1, max - 2 })
                        for (int z : new int[] { min + 1, max - 2 }) strip(x, z, 2, 2, drop, i == 4 ? AMBER : GLASS);
                }
                break;
            default:
                for (int i = 60; i < 84; i += 4) {
                    strip(i, 60, 1, 24, 0, WHITE);
                    strip(60, i, 24, 1, 0, TEAL);
                }
        }
    }

    private void frame(int inset, int drop, int color) {
        int near = 60 + inset, far = 83 - inset;
        for (int edge : new int[] { near, far }) {
            strip(near, edge, far - near + 1, 1, drop, color);
            strip(edge, near + 1, 1, far - near - 1, drop, color);
        }
    }

    private void strip(int x, int z, int w, int d, int drop, int color) {
        if (drop > 0 && height == 4
            && layout.floors.lookout != 0
            && layout.floors.lookout >> 1 == level
            && new CampusLookout(layout.floors, layout.floors.lookout).area.meets(x, z, w, d)) drop = 0;
        Part beam = new Part(Kind.CANOPY, 4, level, color, x, z, w, d, floor + height - 1 - drop, 1);
        if (!layout.protectedArea(beam)) beams.add(beam);
    }

    void detail(List<Box> boxes, int eyeFloor) {
        for (Part p : beams) {
            double top = p.y - eyeFloor + .96;
            double right = p.x + p.width, far = p.z + p.depth;
            boxes.add(new Box(p.number, p.x, top - .32, p.z, right, top, far));
            if (p.number == LEAF) {
                for (int z = p.z; z < far; z += 3)
                    boxes.add(new Box(GalleryScene.LIME, p.x + .3, top - .81, z, right - .3, top - .32, z + .88));
            } else if (p.number != GLASS) {
                double ix = p.width < p.depth ? .34 : .12, iz = p.width < p.depth ? .12 : .34;
                boxes.add(
                    new Box(
                        p.number == AMBER ? GalleryScene.LIGHT : GalleryScene.CYAN,
                        p.x + ix,
                        top - .4,
                        p.z + iz,
                        right - ix,
                        top - .32,
                        far - iz));
            }
        }
    }
}
