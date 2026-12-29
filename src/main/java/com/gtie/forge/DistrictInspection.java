package com.gtie.forge;

import java.util.Locale;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.DistrictWiring.Loss;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One cell of the six-route comparison. A release is a reversible preview local to this card. */
@SideOnly(Side.CLIENT)
final class DistrictInspection {

    final DistrictScene scene;
    final DistrictWiring original;
    private final int reserve;
    private DistrictWiring released;
    private DistrictTapScene room;
    private GalleryRenderer view;
    private int index, heading;
    boolean free, eyes;

    DistrictInspection(DistrictScene scene, DistrictWiring original, int reserve) {
        this.scene = scene;
        this.original = original;
        this.reserve = reserve;
        aim();
    }

    Loss current() {
        return original.losses.get(index);
    }

    private void aim() {
        Part p = current().room;
        heading = p.width > p.depth ? CampusWalk.EAST : CampusWalk.SOUTH;
        room = null;
    }

    boolean advance() {
        index = (index + 1) % original.losses.size();
        aim();
        return true;
    }

    DistrictWiring route() {
        return free ? released : original;
    }

    boolean release() {
        if (reserve < 0) return false;
        if (released == null) {
            DistrictWiring direct = scene.wiring(original.zFirst);
            released = direct.blocked.isEmpty() ? direct : direct.bypass(scene, -1);
        }
        free = !free;
        room = null;
        return true;
    }

    boolean turn() {
        if (!eyes) return false;
        heading = (heading + 1) % 4;
        return true;
    }

    boolean switchView() {
        if (current().room.height < 3) return false;
        eyes = !eyes;
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.district." + key);
    }

    private static void target(int cell, int color) {
        int x = 2 + cell % 144, z = 5 + cell / 144;
        GuiDraw.drawRect(x - 4, z, 9, 1, color);
        GuiDraw.drawRect(x, z - 4, 1, 9, color);
        GuiDraw.drawRect(x - 1, z - 1, 3, 3, Scada.CANVAS);
        GuiDraw.drawRect(x, z, 1, 1, color);
    }

    private void map(DistrictWiring wire, Loss loss, int color) {
        DistrictView.drawMap(scene, wire, free ? -1 : reserve);
        Part p = loss.room;
        int x = 2 + p.x, z = 5 + p.z;
        GuiDraw.drawRect(x, z, p.width, 1, color);
        GuiDraw.drawRect(x, z, 1, p.depth, color);
        GuiDraw.drawRect(x, z + p.depth - 1, p.width, 1, color);
        GuiDraw.drawRect(x + p.width - 1, z, 1, p.depth, color);
        if (loss.source >= 0) target(loss.source, Scada.TEXT);
        target(loss.tap, color);
        Scada.alignRight(scene.style.symbol + (wire.zFirst ? " Z > X" : " X > Z"), 193, 6, Scada.TEXT);
        Scada.alignRight(wire.outlets.cardinality() + "/" + scene.count, 193, 22, color);
        Scada.alignRight(label("shaft"), 193, 40, Scada.TEXT);
        Scada.alignRight(CampusPlan.label(loss.shaftSector), 193, 52, Scada.TEXT);
        Scada.alignRight(label("tap"), 193, 70, color);
        Scada.alignRight(CampusPlan.label(DistrictWiring.sector(loss.tap)), 193, 82, color);
        Scada.alignRight("Y " + wire.y, 193, 101, Scada.WARN);
        Scada.alignRight(label("unseenShort"), 193, 116, Scada.WARN);
        Scada.alignRight(Integer.toString(wire.unseen.cardinality()), 193, 130, Scada.WARN);
    }

    String stepLabel() {
        int count = original.losses.size();
        if (count == 1) return label("traysOnly");
        return label("draft") + " " + (index + 1) + "/" + count + "  " + label("nextRoom");
    }

    void draw() {
        DistrictWiring wire = route();
        Loss loss = current();
        Part p = loss.room;
        boolean connected = wire.outlets.get(loss.tap);
        int color = connected ? Scada.ACTION : Scada.BLOCKED;
        if (eyes) {
            if (room == null) {
                room = new DistrictTapScene(p, connected);
                view = new GalleryRenderer(room);
            }
            view.render(room.eyeX(heading), room.eyeZ(heading), heading);
            GuiDraw.drawRect(0, 0, 196, 13, Scada.CANVAS);
            Scada.text(CampusPlan.label(DistrictWiring.sector(loss.tap)) + "   Y " + p.y, 3, 3, Scada.TEXT);
            Scada.text(wire.outlets.cardinality() + "/" + scene.count, 79, 3, color);
            Scada.alignRight(label("shaft") + " " + CampusPlan.label(loss.shaftSector), 193, 3, Scada.TEXT);
        } else map(wire, loss, color);
        GuiDraw.drawRect(200, 114, 96, 40, Scada.SURFACE);
        String name = I18n.format(
            "gtie.model." + p.kind.name()
                .toLowerCase(Locale.ROOT));
        Scada.text(Scada.fit(name + " " + p.number, 90), 202, 114, Scada.TEXT);
        Scada.text("X " + (scene.layout.plan.west + p.centerX()), 202, 124, Scada.TEXT);
        Scada.text("Z " + (scene.layout.plan.north + p.centerZ()), 202, 134, Scada.TEXT);
        String status = connected ? "restored" : free ? "stillLost" : loss.reason;
        Scada.text(label(status), 202, 144, color);
    }
}
