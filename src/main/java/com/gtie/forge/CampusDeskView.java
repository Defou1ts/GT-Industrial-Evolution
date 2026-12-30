package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Elevation from inside the workshop. The south wall reads east to west. */
@SideOnly(Side.CLIENT)
final class CampusDeskView {

    final CampusFacade wall;
    boolean bounds;
    int cursor, lane = -1;
    private final int[] step = new int[2];

    CampusDeskView(CampusFacade wall) {
        this.wall = wall;
        bounds = wall.frame == null;
    }

    private int left() {
        return 98 - wall.desk.span * 22;
    }

    private int index(int column, int row) {
        int n = wall.desk.span;
        return (1 - row) * n + (wall.choice.phase == 0 ? column : n - 1 - column);
    }

    boolean pick(double u, double v) {
        if (bounds) return false;
        if (lane >= 0) {
            int size = tile();
            for (int i = 0; i <= wall.desk.steps(lane); i++) {
                Pos pos = wall.desk.floor(lane, i);
                int x = mapX(pos.x), y = mapY(pos.z);
                if (u >= x && u < x + size && v >= y && v < y + size) {
                    step[lane] = i;
                    return true;
                }
            }
            return false;
        }
        if (v < 23 || v >= 71 || u < left() || u >= left() + wall.desk.span * 44) return false;
        cursor = index((int) (u - left()) / 44, (int) (v - 23) / 24);
        return true;
    }

    boolean next(Bill bill) {
        if (bill == null || bill.issue != Issue.CLEAR) return false;
        for (int i = 1; i <= wall.points.size(); i++) {
            int at = (cursor + i) % wall.points.size();
            if (bill.missing.contains(wall.points.get(at))) {
                cursor = at;
                lane = -1;
                bounds = false;
                return true;
            }
        }
        return false;
    }

    boolean cycle() {
        lane = lane == 1 ? -1 : lane + 1;
        bounds = false;
        return true;
    }

    private int tile() {
        return Math.min(16, Math.min(180 / (wall.desk.east - wall.desk.west + 1), 90 / wall.room.depth));
    }

    private int mapX(int x) {
        return (196 - tile() * (wall.desk.east - wall.desk.west + 1)) / 2 + (x - wall.desk.west) * tile();
    }

    private int mapY(int z) {
        return 17 + (90 - tile() * wall.room.depth) / 2 + (z - wall.z) * tile();
    }

    private void path() {
        CampusDesk desk = wall.desk;
        int size = tile();
        for (int x = desk.west; x <= desk.east; x++) for (int z = wall.z; z < wall.z + wall.room.depth; z++) {
            GuiDraw.drawRect(mapX(x), mapY(z), size - 1, size - 1, Scada.SURFACE);
        }
        for (int i = 0; i < desk.span; i++) {
            Pos p = wall.points.get(i).pos;
            GuiDraw.drawRect(mapX(p.x), mapY(p.z), size - 1, size - 1, Scada.WARN);
        }
        for (int i = 0; i <= desk.steps(lane); i++) {
            Pos p = desk.floor(lane, i);
            GuiDraw.drawRect(mapX(p.x), mapY(p.z), size - 1, size - 1, Scada.GOOD);
        }
        Pos selected = desk.floor(lane, step[lane]);
        int x = mapX(selected.x), y = mapY(selected.z);
        GuiDraw.drawRect(x - 1, y - 1, size + 1, size + 1, Scada.TEXT);
        GuiDraw.drawRect(x + 1, y + 1, size - 3, size - 3, Scada.CANVAS);
        line(
            label("walkLane") + " "
                + (lane + 1)
                + "   "
                + label("step")
                + " "
                + step[lane]
                + "/"
                + desk.steps(lane)
                + "   "
                + CampusPlan.label(wall.plan.sector(selected.x, selected.z)),
            112,
            Scada.GOOD);
        line(coords(selected), 128, Scada.TEXT);
        line(label("deskFloor"), 142, Scada.MUTED);
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private static String material(Cell cell) {
        return I18n.format("gtie.plan." + WorkshopBay.key(cell));
    }

    private static void line(String text, int y, int color) {
        Scada.text(Scada.fit(text, 188), 4, y, color);
    }

    private static void info(String text, int y, int color) {
        Scada.text(Scada.fit(text, 94), 202, y, color);
    }

    private static void amount(Cell cell, int total, int missing, boolean clear, int y, int color) {
        info(material(cell), y, color);
        info((clear ? Integer.toString(total - missing) : "?") + "/" + total, y + 12, Scada.TEXT);
        if (clear) Scada.alignRight("+" + missing, 294, y + 12, missing > 0 ? Scada.INCOMING : Scada.GOOD);
    }

    private void elevation(Bill bill, boolean clear) {
        for (int row = 0; row < 2; row++) for (int col = 0; col < wall.desk.span; col++) {
            int i = index(col, row), x = left() + 44 * col, y = 23 + row * 24;
            Point point = wall.points.get(i);
            boolean done = clear && !bill.missing.contains(point);
            boolean blocked = bill != null && point.pos.equals(bill.problem);
            int tint = blocked ? Scada.BLOCKED
                : done ? Scada.GOOD
                    : point.target == Cell.GLOW ? Scada.WARN
                        : point.target == Cell.GLASS ? Scada.INCOMING : Scada.MUTED;
            GuiDraw.drawRect(x, y, 43, 23, i == cursor ? Scada.ACTION : Scada.RULE);
            GuiDraw.drawRect(x + 2, y + 2, 39, 19, Scada.CANVAS);
            GuiDraw.drawRect(x + 4, y + 4, 35, 3, tint);
            Scada.text(
                blocked ? "!" : !clear ? "?" : done ? "OK" : "+1",
                x + 16,
                y + 9,
                blocked || done ? tint : clear ? Scada.INCOMING : Scada.MUTED);
        }
        Point point = wall.points.get(cursor);
        Pos pos = point.pos;
        line(CampusPlan.label(wall.plan.sector(pos.x, pos.z)) + "   " + material(point.target), 78, Scada.ACTION);
        line(coords(pos), 91, Scada.TEXT);
    }

    private static String coords(Pos p) {
        return "X " + p.x + "  Y " + p.y + "  Z " + p.z;
    }

    void draw(Bill bill, boolean waiting, boolean marked) {
        CampusDesk desk = wall.desk;
        boolean clear = bill != null && bill.issue == Issue.CLEAR;
        line(
            "#" + wall.room.number + "   " + label(wall.choice.phase == 0 ? "benchNorth" : "benchSouth"),
            3,
            Scada.TEXT);
        info(label("paneRatio"), 3, Scada.MUTED);
        amount(wall.choice.material.cell, desk.span, clear ? bill.solids() : 0, clear, 21, Scada.TEXT);
        amount(Cell.GLASS, desk.span - 2, clear ? bill.glass : 0, clear, 49, Scada.INCOMING);
        amount(Cell.GLOW, 2, clear ? bill.lamps : 0, clear, 77, Scada.WARN);
        GuiDraw.drawRect(202, 104, 92, 1, Scada.RULE);
        info((clear ? Integer.toString(bill.done) : "?") + "/" + wall.points.size(), 113, Scada.TEXT);
        if (clear) Scada.alignRight("+" + bill.missing.size(), 294, 113, Scada.ACTION);
        if (!clear) lane = -1;
        if (bounds) {
            int volume = (desk.east - desk.west + 1) * (desk.top - wall.room.y + 1) * (wall.room.depth + 2);
            line(label("pairSurvey") + "   " + volume, 25, Scada.ACTION);
            line("X   " + desk.west + " … " + desk.east, 43, Scada.TEXT);
            line("Y   " + wall.room.y + " … " + desk.top, 59, Scada.TEXT);
            line("Z   " + (wall.z - 1) + " … " + (wall.z + wall.room.depth), 75, Scada.TEXT);
            line(marked ? label("paneRescan") : label("deskMark"), 110, Scada.WARN);
            line(marked ? label("deskReturn") : wall.frame == null ? deck("margin") : deck("manual"), 128, Scada.MUTED);
            return;
        }
        if (lane >= 0) {
            path();
            return;
        }
        elevation(bill, clear);
        if (waiting || bill == null) {
            line(waiting ? label("checkWait") : deck("unverified"), 110, Scada.WARN);
            line(wall.frame == null ? deck("margin") : label("deskCheck"), 128, Scada.MUTED);
        } else if (!clear) {
            line(CampusDeckView.problem(bill.issue), 110, Scada.BLOCKED);
            line(bill.problem == null ? deck("retry") : coords(bill.problem), 128, Scada.WARN);
        } else {
            line(label("deskPaths") + "   " + desk.steps(0) + " / " + desk.steps(1), 110, Scada.GOOD);
            line(
                bill.missing.isEmpty() ? deck("complete")
                    : bill.missing.contains(wall.points.get(cursor)) ? label("deskFirst") : deck("manual"),
                128,
                Scada.MUTED);
        }
    }
}
