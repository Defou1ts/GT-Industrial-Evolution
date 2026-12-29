package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPair.Schedule;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read-only context for one proposed finish. Inspecting a neighbour never retargets Apply. */
@SideOnly(Side.CLIENT)
final class CampusFinishView {

    final CampusPair pair;
    boolean open, guides, sheet;
    Walls walls = Walls.OPEN;
    int sector = -1;
    private boolean peer;
    private CampusInterior eye;
    private Part displayed, quoted;
    private CampusSection section;
    private GalleryRenderer renderer;
    private Schedule revised;

    CampusFinishView(CampusFinishCopy copy) {
        pair = new CampusPair(copy.layout, copy.before);
    }

    boolean available() {
        return pair.anchor.height >= 3 && pair.other() != null;
    }

    boolean toggle() {
        if (!available()) return false;
        open = !open;
        eye = null;
        sheet = false;
        sector = -1;
        invalidate();
        return true;
    }

    private void invalidate() {
        section = null;
        renderer = null;
        revised = null;
    }

    boolean next() {
        if (!pair.next()) return false;
        eye = null;
        invalidate();
        return true;
    }

    boolean walls() {
        walls = walls == Walls.OPEN ? Walls.ONE : walls == Walls.ONE ? Walls.CLOSED : Walls.OPEN;
        invalidate();
        return true;
    }

    boolean guides() {
        guides = !guides;
        invalidate();
        return true;
    }

    boolean sheet() {
        sheet = !sheet;
        sector = -1;
        return true;
    }

    boolean step(int delta) {
        // Finish edits cannot move a ledge, so both versions have the same occupied sectors.
        sector = pair.schedule()
            .step(sector, delta);
        return true;
    }

    boolean inside() {
        return eye != null;
    }

    boolean entrance() {
        return CampusAvenue.entrance(peer ? pair.other() : pair.anchor)
            .pinned();
    }

    boolean doorway() {
        if (eye == null && !entrance()) return false;
        eye = eye == null ? new CampusInterior() : null;
        return true;
    }

    boolean turn(CampusInterior target) {
        return (eye == null ? target : eye).turn(1);
    }

    boolean select(boolean neighbour) {
        peer = neighbour;
        if (eye != null) eye = entrance() ? new CampusInterior() : null;
        invalidate();
        return true;
    }

    boolean pick(double x, double y) {
        if (section == null || sheet || eye != null || x < 0 || y < 0) return false;
        Part hit = section.pick((int) (2 * x), (int) (2 * y));
        return hit != null && select(hit == pair.other());
    }

    String row(boolean neighbour) {
        Part room = neighbour ? pair.other() : pair.anchor;
        return (peer == neighbour ? "> " : "") + CampusDirectoryView.address(room)
            + (room.roomData()
                .pinned() ? " *" : "")
            + "  "
            + room.width
            + "×"
            + room.depth;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    void draw(CampusFinishCopy copy, Part room, int offset) {
        if (sheet && copy.after != null) {
            drawBill(copy, room == copy.before);
            return;
        }
        Part focus = peer ? pair.other() : room;
        if (eye != null) {
            eye.draw(focus);
            String name = CampusDirectoryView.address(focus) + "  Y " + focus.y;
            GuiDraw.drawRect(1, 1, Scada.width(name) + 6, 12, Scada.CANVAS);
            Scada.text(name, 4, 3, Scada.ACTION);
            return;
        }
        if (section == null || displayed != room) {
            displayed = room;
            section = new CampusSection(room, pair.other(), focus, walls, guides);
            renderer = new GalleryRenderer(section);
        }
        renderer.render(0, 0, (CampusPair.inward(room) + offset) % 4);
        if (guides) drawDoor(copy.layout.plan, focus);
        else {
            GuiDraw.drawRect(1, 140, 194, 12, Scada.CANVAS);
            Scada.text(
                CampusDirectoryView.address(focus) + "   " + label("fitting" + focus.bay.interior(focus.slot).code),
                4,
                142,
                Scada.ACTION);
            Scada.alignRight(
                label("cutNext") + " " + (pair.index() + 1) + "/" + pair.neighbours.size(),
                192,
                142,
                Scada.TEXT);
        }
    }

    private void drawDoor(CampusPlan plan, Part p) {
        CampusSection.Door entry = section.door(p);
        int start = plan.sector(plan.west + p.x, plan.north + p.z);
        int end = plan.sector(plan.west + p.x + p.width - 1, plan.north + p.z + p.depth - 1);
        GuiDraw.drawRect(1, 1, 194, 12, Scada.CANVAS);
        Scada.text(CampusDirectoryView.address(p) + "  Y " + p.y, 4, 3, Scada.TEXT);
        Scada.alignRight(
            label("dressSeams") + " " + CampusPlan.label(start) + (start == end ? "" : "–" + CampusPlan.label(end)),
            192,
            3,
            Scada.ACTION);
        GuiDraw.drawRect(1, 140, 194, 12, Scada.CANVAS);
        if (entry == null) Scada.text(label("cutNoDoor"), 4, 142, Scada.WARN);
        else {
            String x = range(plan.west, entry.x, entry.lastX), z = range(plan.north, entry.z, entry.lastZ);
            String gap = Scada.width("X " + x + "   Z " + z) <= 188 ? " " : "";
            Scada.text("X" + gap + x, 4, 142, Scada.WARN);
            Scada.alignRight("Z" + gap + z, 192, 142, Scada.WARN);
        }
    }

    private static String range(int origin, int start, int end) {
        return Integer.toString(origin + start) + (start == end ? "" : "…" + (origin + end));
    }

    private void drawBill(CampusFinishCopy copy, boolean before) {
        if (revised == null || quoted != copy.after) {
            quoted = copy.after;
            revised = new Schedule(quoted, pair.other());
        }
        Schedule original = pair.schedule();
        Scada.text(
            label("cutList") + "   "
                + CampusDirectoryView.address(pair.anchor)
                + " + "
                + CampusDirectoryView.address(pair.other()),
            4,
            4,
            Scada.TEXT);
        String scope = sector < 0 ? label("cutAll") : CampusPlan.label(sector);
        Scada.text(scope + "   Y " + (pair.anchor.y + 1), 4, 18, Scada.INCOMING);
        Scada.alignRight(label("trimBefore"), 111, 36, before ? Scada.ACTION : Scada.MUTED);
        Scada.alignRight(label("trimAfter"), 159, 36, before ? Scada.MUTED : Scada.ACTION);
        Scada.alignRight("+/-", 192, 36, Scada.MUTED);
        for (Finish material : Finish.values()) line(original, material, 50 + 15 * material.code);
        line(original, null, 95);
        if (original.rooms[0] == 0 || original.rooms[1] == 0) Scada.text(label("cutNone"), 4, 116, Scada.WARN);
        Scada.text(label("cutEstimate"), 4, 140, Scada.MUTED);
    }

    private void line(Schedule original, Finish material, int y) {
        String key = material == null ? "glow" : WorkshopBay.key(material.cell);
        int old = original.amount(sector, material), next = revised.amount(sector, material);
        int delta = next - old;
        GuiDraw.drawRect(1, y - 2, 194, 13, Scada.SURFACE);
        Scada.text(I18n.format("gtie.plan." + key), 4, y, Scada.TEXT);
        Scada.alignRight("" + old, 111, y, Scada.TEXT);
        Scada.alignRight("" + next, 159, y, Scada.TEXT);
        Scada.alignRight(
            (delta > 0 ? "+" : "") + delta,
            192,
            y,
            delta == 0 ? Scada.MUTED : delta > 0 ? Scada.WARN : Scada.INCOMING);
    }
}
