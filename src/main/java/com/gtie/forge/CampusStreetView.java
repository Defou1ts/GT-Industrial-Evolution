package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.CampusStreet.Entrance;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A temporary visit. Keep the editor selection, cutaway direction and undo history outside it. */
@SideOnly(Side.CLIENT)
final class CampusStreetView {

    private final Part a, b;
    private Part focus;
    private Walls walls = Walls.CLOSED;
    private int orbit;
    private boolean near, dusk, sectors;
    private CampusStreet scene;
    private GalleryRenderer renderer;
    private CampusInterior eye;

    CampusStreetView(CampusPair pair, Part focus) {
        a = pair.anchor;
        b = pair.other();
        this.focus = focus;
        orbit = CampusStreet.initial(focus, focus == a ? b : a);
    }

    CampusStreetView rebind(CampusPair pair, Part target) {
        CampusStreetView next = new CampusStreetView(pair, target);
        next.orbit = orbit;
        next.walls = walls;
        next.dusk = dusk;
        next.sectors = sectors;
        return next;
    }

    boolean glazing() {
        return wide() && walls == Walls.CLOSED
            && !focus.roomData()
                .pinned();
    }

    Part selected() {
        return focus;
    }

    boolean wide() {
        return !near;
    }

    boolean inside() {
        return eye != null;
    }

    boolean hasDoor() {
        return CampusAvenue.entrance(focus)
            .pinned();
    }

    String action() {
        return !hasDoor() ? "cutNoDoor" : inside() ? "streetExit" : near ? "enter" : "toDoor";
    }

    boolean approach(Part room) {
        if (room != a && room != b) return false;
        focus = room;
        near = hasDoor();
        eye = null;
        scene = null;
        return true;
    }

    boolean step() {
        if (!hasDoor()) return false;
        if (!near) return approach(focus);
        eye = inside() ? null : new CampusInterior();
        return true;
    }

    boolean back() {
        if (inside()) return step();
        if (!near) return false;
        near = false;
        scene = null;
        return true;
    }

    boolean canInspect() {
        return wide() && walls == Walls.CLOSED && CampusPanels.eligible(focus);
    }

    boolean pick(double x, double y, CampusLayout layout, CampusPaneView panes) {
        if (inside() || scene == null) return false;
        Part room = scene.pick(x, y);
        if (room != null) return near && focus == room ? step() : approach(room);
        if (!wide() || walls != Walls.CLOSED || y >= 139 || sectors && y < 14) return false;
        for (Part part : new Part[] { a, b }) {
            int section = scene.panel(part, x, y);
            if (section >= 0) return panes.show(layout, part, section, part == a ? b : a);
        }
        return false;
    }

    boolean turn(int delta) {
        if (inside()) return eye.turn(delta);
        if (near) return false;
        orbit = (orbit + delta + 8) % 8;
        scene = null;
        return true;
    }

    CampusInterior viewpoint() {
        return inside() ? eye : new CampusInterior();
    }

    String opening() {
        return walls == Walls.CLOSED ? "cutOne" : walls == Walls.ONE ? "cutBoth" : "cutClose";
    }

    boolean uncover() {
        if (!wide()) return false;
        walls = walls == Walls.CLOSED ? Walls.ONE : walls == Walls.ONE ? Walls.OPEN : Walls.CLOSED;
        scene = null;
        return true;
    }

    boolean dusk() {
        return dusk;
    }

    boolean light() {
        dusk = !dusk;
        return true;
    }

    boolean sectors() {
        return sectors;
    }

    boolean toggleSectors() {
        sectors = !sectors;
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String span(int start, int last) {
        return start == last ? "" + start : start + "…" + last;
    }

    private static String sector(CampusPlan plan, Entrance e) {
        CampusSection.Door door = e.door;
        String room = "#" + e.room.number + " ";
        if (door == null) return room + "–";
        int first = plan.sector(plan.west + door.x, plan.north + door.z);
        int last = plan.sector(plan.west + door.lastX, plan.north + door.lastZ);
        return room + CampusPlan.label(first) + (first == last ? "" : "/" + CampusPlan.label(last));
    }

    private void tag(Entrance e) {
        if (!e.shown()) return;
        int x = e.left, y = e.top;
        int color = e.room == focus ? Scada.ACTION : Scada.TEXT;
        GuiDraw.drawRect(x, y, CampusStreet.LABEL_W, CampusStreet.LABEL_H, Scada.CANVAS);
        GuiDraw.drawRect(x, y + CampusStreet.LABEL_H - 1, CampusStreet.LABEL_W, 1, color);
        GuiDraw.drawRect(x + 10, y + CampusStreet.LABEL_H, 2, 3, color);
        String title = "#" + e.room.number;
        Scada.text(title, x + (CampusStreet.LABEL_W - Scada.width(title)) / 2, y + 2, color);
    }

    void draw(CampusPlan plan) {
        if (scene == null) {
            scene = new CampusStreet(a, b, focus, walls, orbit, near);
            renderer = new GalleryRenderer(scene);
        }
        if (inside()) eye.draw(focus);
        else {
            scene.dusk = dusk;
            scene.sectors = sectors;
            renderer.render(0, 0, scene.bearing);
            tag(scene.first);
            tag(scene.second);
            String caption = label(dusk ? "streetDusk" : "streetDay") + "   "
                + (near ? label("streetAhead") : label("streetPick"));
            GuiDraw.drawRect(1, 139, 194, 13, Scada.CANVAS);
            Scada.text(Scada.fit(caption, 188), 4, 141, Scada.TEXT);
        }
        CampusSection.Door door = scene.entrance(focus).door;
        if (door == null) Scada.text(label("cutNoDoor"), 2, 160, Scada.MUTED);
        else {
            String id = sector(plan, scene.entrance(focus)) + "  Y " + (focus.y + 1);
            String x = "X " + span(plan.west + door.x, plan.west + door.lastX);
            String z = "Z " + span(plan.north + door.z, plan.north + door.lastZ);
            String info = id + "   " + x + "   " + z;
            if (Scada.width(info) > 192) {
                String wide = door.x == door.lastX ? z : x;
                GuiDraw.drawRect(1, 126, 194, 13, Scada.CANVAS);
                Scada.text(wide, 4, 128, Scada.TEXT);
                info = id + "   " + (door.x == door.lastX ? x : z);
            }
            Scada.text(info, 2, 160, Scada.TEXT);
        }
        if (sectors && !inside()) {
            String ids = sector(plan, scene.first) + "    " + sector(plan, scene.second);
            GuiDraw.drawRect(1, 1, Scada.width(ids) + 6, 13, Scada.CANVAS);
            Scada.text(ids, 4, 3, Scada.ACTION);
        }
        if (!glazing()) Scada.text(
            Scada.fit(
                label(
                    focus.roomData()
                        .pinned() ? "cutPinned" : "concept"),
                92),
            202,
            142,
            Scada.MUTED);
    }
}
