package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusLayout.Part;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One cached room at eye height. Comparison never writes a finish or pushes an undo entry. */
@SideOnly(Side.CLIENT)
final class CampusInterior {

    private Part selected;
    private DistrictTapScene scene;
    private GalleryRenderer renderer;
    private int offset;
    private boolean standard;

    boolean turn(int delta) {
        offset = (offset + delta + 4) % 4;
        return true;
    }

    int offset() {
        return offset;
    }

    boolean standard() {
        return standard;
    }

    boolean compare(Part room) {
        if (room.roomData()
            .interior() == 0) return false;
        standard = selected != room || !standard;
        selected = room;
        scene = null;
        return true;
    }

    void draw(Part room) {
        if (selected != room) {
            if (selected != null && (selected.bay.id != room.bay.id || selected.slot != room.slot)) offset = 0;
            selected = room;
            standard = false;
            scene = null;
        }
        CampusStyle style = standard ? room.bay.standard() : room.bay.interior(room.slot);
        if (scene == null) {
            scene = new DistrictTapScene(room, style);
            renderer = new GalleryRenderer(scene);
        }
        boolean entry = scene.inward >= 0 && offset == 0;
        if (entry) renderer.render(scene.entryX(), scene.entryZ(), scene.inward);
        else {
            int initial = scene.inward >= 0 ? scene.inward : room.bay.q % 2 == 0 ? CampusWalk.WEST : CampusWalk.EAST;
            int heading = (initial + offset) % 4;
            renderer.render(scene.eyeX(heading), scene.eyeZ(heading), heading);
        }
        String position = entry ? "district.atDoor" : scene.inward < 0 ? "district.noEntry" : "model.eyeLevel";
        String title = I18n.format("gtie." + position) + "   " + I18n.format("gtie.model.fitting" + style.code);
        if (standard) title += "   " + I18n.format("gtie.model.defaultFit");
        GuiDraw.drawRect(1, 139, Scada.width(title) + 6, 13, Scada.CANVAS);
        Scada.text(title, 4, 141, standard ? Scada.WARN : Scada.TEXT);
    }
}
