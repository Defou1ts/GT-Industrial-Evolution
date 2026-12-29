package com.gtie.forge;

import java.util.BitSet;
import java.util.Locale;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.DistrictWiring.Tap;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One cell of the six-route comparison. A release is a reversible preview local to this card. */
@SideOnly(Side.CLIENT)
final class DistrictInspection {

    final DistrictScene scene;
    DistrictWiring original;
    private final int reserve;
    private DistrictWiring released, otherReleased;
    private DistrictTapScene room;
    private GalleryRenderer view;
    private Tap selected;
    private DistrictWiring.Trace trace;
    private int heading;
    boolean free, eyes, entry;

    DistrictInspection(DistrictScene scene, DistrictWiring original, int reserve) {
        this.scene = scene;
        this.original = original;
        this.reserve = reserve;
        selected = original.losses.isEmpty() ? original.taps.get(0) : original.losses.get(0);
        aim();
    }

    Tap current() {
        return selected;
    }

    private void aim() {
        Part p = current().room;
        trace = null;
        entry = false;
        heading = p.width > p.depth ? CampusWalk.EAST : CampusWalk.SOUTH;
        room = null;
    }

    boolean advance() {
        if (original.losses.isEmpty()) return false;
        int next = (original.losses.indexOf(selected) + 1) % original.losses.size();
        selected = original.losses.get(next);
        aim();
        return true;
    }

    boolean pick(int x, int z) {
        if (eyes || x < 0 || z < 0 || x >= DistrictWiring.SIDE || z >= DistrictWiring.SIDE) return false;
        for (Tap tap : original.taps) {
            Part p = tap.room;
            if (x < p.x || x >= p.x + p.width || z < p.z || z >= p.z + p.depth) continue;
            selected = tap;
            aim();
            return true;
        }
        return false;
    }

    boolean nextRoom() {
        selected = original.taps.get((original.taps.indexOf(selected) + 1) % original.taps.size());
        aim();
        return true;
    }

    DistrictWiring.Trace path() {
        if (trace == null && route().outlets.get(selected.tap)) trace = route().trace(selected.room);
        return trace;
    }

    DistrictWiring route() {
        return free ? released : original;
    }

    private void resolveRelease() {
        if (released != null) return;
        DistrictWiring direct = scene.wiring(original.zFirst);
        released = direct.blocked.isEmpty() ? direct : direct.bypass(scene, -1);
    }

    // Both table rows use the same room instances. Never substitute a different room at the same coordinates.
    boolean changeBend(DistrictWiring other) {
        if (other == null || original.zFirst == other.zFirst) return false;
        for (Tap tap : other.taps) {
            if (tap.room != selected.room) continue;
            selected = tap;
            original = other;
            DistrictWiring cached = released;
            released = otherReleased;
            otherReleased = cached;
            if (free) resolveRelease();
            room = null;
            trace = null;
            return true;
        }
        return false;
    }

    boolean release() {
        if (reserve < 0) return false;
        resolveRelease();
        free = !free;
        trace = null;
        room = null;
        return true;
    }

    boolean canEnter() {
        return eyes && room != null && room.inward >= 0;
    }

    boolean step() {
        if (!eyes) return advance();
        if (!canEnter()) return false;
        entry = !entry;
        return true;
    }

    boolean turn() {
        if (!eyes || entry) return false;
        heading = (heading + 1) % 4;
        return true;
    }

    boolean switchView() {
        if (current().room.height < 3) return false;
        entry = false;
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

    // Draw at most two shelf widths of route cells. Use a wider stroke for the common trunk.
    private static void highlight(BitSet cells, int size, int color) {
        int offset = size / 2;
        for (int i = cells.nextSetBit(0); i >= 0; i = cells.nextSetBit(i + 1))
            GuiDraw.drawRect(2 + i % 144 - offset, 5 + i / 144 - offset, size, size, color);
    }

    private void map(DistrictWiring wire, Tap tap, int color) {
        DistrictWiring.Trace line = path();
        DistrictView.drawMap(scene, wire, free ? -1 : reserve, line != null);
        Part p = tap.room;
        int x = 2 + p.x, z = 5 + p.z;
        GuiDraw.drawRect(x, z, p.width, 1, color);
        GuiDraw.drawRect(x, z, 1, p.depth, color);
        GuiDraw.drawRect(x, z + p.depth - 1, p.width, 1, color);
        GuiDraw.drawRect(x + p.width - 1, z, 1, p.depth, color);
        if (line != null) {
            highlight(line.cells, 3, Scada.CANVAS);
            highlight(line.shared, 3, Scada.INCOMING);
            highlight(line.cells, 1, Scada.TEXT);
        }
        if (tap.source >= 0) target(tap.source, Scada.TEXT);
        target(tap.tap, color);
        Scada.alignRight(scene.style.symbol + (wire.zFirst ? " Z > X" : " X > Z"), 193, 6, Scada.TEXT);
        Scada.alignRight(wire.outlets.cardinality() + "/" + scene.count, 193, 22, color);
        if (line != null) {
            Scada.alignRight(
                CampusPlan.label(tap.shaftSector) + " > " + CampusPlan.label(DistrictWiring.sector(tap.tap)),
                193,
                37,
                Scada.TEXT);
            Scada.alignRight("Y " + wire.y, 193, 50, Scada.MUTED);
            Scada.alignRight(label("length"), 193, 67, Scada.TEXT);
            Scada.alignRight(line.cells.cardinality() + " m", 193, 78, Scada.TEXT);
            Scada.alignRight(label("shared"), 193, 94, Scada.INCOMING);
            Scada.alignRight(line.shared.cardinality() + " m", 193, 105, Scada.INCOMING);
            Scada.alignRight(label("unseenShort"), 193, 121, Scada.WARN);
            Scada.alignRight(Integer.toString(line.unseen), 193, 132, Scada.WARN);
            return;
        }
        Scada.alignRight(label("shaft"), 193, 40, Scada.TEXT);
        Scada.alignRight(CampusPlan.label(tap.shaftSector), 193, 52, Scada.TEXT);
        Scada.alignRight(label("tap"), 193, 70, color);
        Scada.alignRight(CampusPlan.label(DistrictWiring.sector(tap.tap)), 193, 82, color);
        Scada.alignRight("Y " + wire.y, 193, 101, Scada.WARN);
        Scada.alignRight(label("unseenShort"), 193, 116, Scada.WARN);
        Scada.alignRight("—", 193, 130, Scada.WARN);
    }

    String stepLabel() {
        if (eyes) return label(entry ? "backToTap" : canEnter() ? "atDoor" : "noEntry");
        int count = original.losses.size();
        if (count == 0) return label("pickRoom");
        int index = original.losses.indexOf(selected);
        if (index < 0) return label("lost") + " " + count + " >";
        if (count == 1) return label("pickRoom");
        return label("lost") + " " + (index + 1) + "/" + count + "  >";
    }

    void draw() {
        DistrictWiring wire = route();
        Tap tap = current();
        Part p = tap.room;
        boolean connected = wire.outlets.get(tap.tap);
        int color = connected ? Scada.ACTION : Scada.BLOCKED;
        int x = p.centerX(), z = p.centerZ();
        if (eyes) {
            if (room == null) {
                room = new DistrictTapScene(p, connected);
                view = new GalleryRenderer(room);
            }
            if (entry && canEnter()) {
                x = p.x + room.doorX;
                z = p.z + room.doorZ;
                view.render(room.entryX(), room.entryZ(), room.inward);
            } else view.render(room.eyeX(heading), room.eyeZ(heading), heading);
            GuiDraw.drawRect(0, 0, 196, 13, Scada.CANVAS);
            Scada.text(
                CampusPlan.label(DistrictWiring.sector(z * DistrictWiring.SIDE + x)) + "   Y " + p.y,
                3,
                3,
                Scada.TEXT);
            Scada
                .text((wire.zFirst ? "Z>X  " : "X>Z  ") + wire.outlets.cardinality() + "/" + scene.count, 66, 3, color);
            Scada.alignRight(label("shaft") + " " + CampusPlan.label(tap.shaftSector), 193, 3, Scada.TEXT);
        } else map(wire, tap, color);
        GuiDraw.drawRect(200, 114, 96, 40, Scada.SURFACE);
        String name = I18n.format(
            "gtie.model." + p.kind.name()
                .toLowerCase(Locale.ROOT));
        Scada.text(Scada.fit(name + " " + p.number, 90), 202, 114, Scada.TEXT);
        Scada.text("X " + (scene.layout.plan.west + x) + (entry && !room.alongX ? "  +1" : ""), 202, 124, Scada.TEXT);
        Scada.text("Z " + (scene.layout.plan.north + z) + (entry && room.alongX ? "  +1" : ""), 202, 134, Scada.TEXT);
        String status = connected ? tap.reason == null ? "draftTap" : "restored" : free ? "stillLost" : tap.reason;
        Scada.text(label(entry ? "doorPair" : status), 202, 144, entry ? Scada.INCOMING : color);
    }
}
