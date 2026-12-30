package com.gtie.forge;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDesk.Stage;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Elevation from inside the workshop. The south wall reads east to west. */
@SideOnly(Side.CLIENT)
final class CampusDeskView {

    final CampusFacade wall;
    boolean bounds, list;
    int cursor, lane = -1;
    private final int[] step = new int[6];

    CampusDeskView(CampusFacade wall) {
        this.wall = wall;
        bounds = wall.frame == null;
        list = wall.desk.both;
    }

    int side() {
        return wall.desk.both ? cursor / (2 * wall.desk.span) : wall.choice.phase;
    }

    private Stage selected() {
        return wall.desk.stage(wall.points.get(cursor));
    }

    private int route() {
        return !wall.desk.both ? lane : lane < 2 ? side() * 2 + lane : CampusDesk.REAR + lane - 2;
    }

    String pathButton() {
        if (lane < 0) return label("walkMap") + " 1";
        if (lane == 0) return label("walkLane") + " 2";
        if (wall.desk.both && lane < 3) return label("deskRear") + " " + lane;
        return label(wall.desk.rack ? "rack" : "benchTable");
    }

    boolean toggleList() {
        list = !list;
        lane = -1;
        return true;
    }

    int start(Bill bill) {
        if (bill.missing.contains(wall.points.get(cursor))) return cursor;
        if (!wall.desk.both) return 0;
        for (Point point : selected().points) if (bill.missing.contains(point)) return wall.points.indexOf(point);
        return cursor;
    }

    private boolean pickStage(double u, double v, Bill bill) {
        if (u < 4 || u >= 192 || v < 19) return false;
        int row = (int) (v - 19) / 20;
        if (row >= wall.desk.stages.size()) return false;
        Stage stage = wall.desk.stages.get(row);
        cursor = wall.points.indexOf(stage.points.get(0));
        if (bill != null && bill.issue == Issue.CLEAR) cursor = start(bill);
        list = false;
        return true;
    }

    private int left() {
        return 98 - wall.desk.span * 22;
    }

    private int index(int column, int row) {
        int n = wall.desk.span;
        return (wall.desk.both ? side() * 2 * n : 0) + (1 - row) * n + (side() == 0 ? column : n - 1 - column);
    }

    boolean pick(double u, double v, Bill bill) {
        if (bounds) return false;
        if (list) return pickStage(u, v, bill);
        if (lane >= 0) {
            int path = route();
            int size = tile();
            for (int i = 0; i <= wall.desk.steps(path); i++) {
                Pos pos = wall.desk.floor(path, i);
                int x = mapX(pos.x), y = mapY(pos.z);
                if (u >= x && u < x + size && v >= y && v < y + size) {
                    step[path] = i;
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
                list = false;
                lane = -1;
                bounds = false;
                return true;
            }
        }
        return false;
    }

    boolean cycle() {
        lane = lane == (wall.desk.both ? 3 : 1) ? -1 : lane + 1;
        list = false;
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
        int path = route();
        int size = tile();
        for (int x = desk.west; x <= desk.east; x++) for (int z = wall.z; z < wall.z + wall.room.depth; z++) {
            GuiDraw.drawRect(mapX(x), mapY(z), size - 1, size - 1, Scada.SURFACE);
        }
        for (int i = 0; i < wall.points.size(); i += 2 * desk.span) for (int j = 0; j < desk.span; j++) {
            Pos p = wall.points.get(i + j).pos;
            GuiDraw.drawRect(mapX(p.x), mapY(p.z), size - 1, size - 1, Scada.WARN);
        }
        for (int i = 0; i <= desk.steps(path); i++) {
            Pos p = desk.floor(path, i);
            GuiDraw.drawRect(mapX(p.x), mapY(p.z), size - 1, size - 1, Scada.GOOD);
        }
        Pos selected = desk.floor(path, step[path]);
        int x = mapX(selected.x), y = mapY(selected.z);
        GuiDraw.drawRect(x - 1, y - 1, size + 1, size + 1, Scada.TEXT);
        GuiDraw.drawRect(x + 1, y + 1, size - 3, size - 3, Scada.CANVAS);
        line(
            label("walkLane") + " "
                + (lane % 2 + 1)
                + "   "
                + label("step")
                + " "
                + step[path]
                + "/"
                + desk.steps(path)
                + "   "
                + CampusPlan.label(wall.plan.sector(selected.x, selected.z)),
            108,
            Scada.GOOD);
        line(coords(selected), 121, Scada.TEXT);
        if (!desk.both && wall.room.roomData().benches != 3)
            line(label(desk.rack ? "rackFloor" : "deskFloor"), 142, Scada.MUTED);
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

    private boolean rackLink() {
        return list && !bounds && lane < 0 && wall.desk.stages.size() <= 3 && wall.room.roomData().rack != 0;
    }

    boolean rackHit(double u, double v) {
        int y = 19 + 20 * wall.desk.stages.size();
        return rackLink() && u >= 4 && u < 192 && v >= y && v < y + 18;
    }

    private void breakdown(Bill bill, boolean clear) {
        int y = 19;
        for (Stage stage : wall.desk.stages) {
            boolean current = stage == selected();
            int total = stage.points.size(), missing = clear ? stage.pending(bill) : 0;
            int tint = current ? Scada.ACTION : Scada.RULE;
            GuiDraw.drawRect(4, y, 188, 19, tint);
            GuiDraw.drawRect(6, y + 2, 184, 15, Scada.CANVAS);
            String name = label(stage.side == 0 ? "northView" : "south") + "  " + CampusPlan.label(stage.sector);
            Scada.text(Scada.fit(name, 89), 10, y + 5, current ? tint : Scada.TEXT);
            Scada.alignRight((clear ? Integer.toString(total - missing) : "?") + "/" + total, 145, y + 5, Scada.TEXT);
            if (clear) Scada.alignRight("+" + missing, 184, y + 5, missing == 0 ? Scada.GOOD : Scada.INCOMING);
            y += 20;
        }
        if (rackLink()) {
            GuiDraw.drawRect(4, y, 188, 18, Scada.RULE);
            GuiDraw.drawRect(6, y + 2, 184, 14, Scada.CANVAS);
            Scada.text(label("rackOpen") + "  >", 10, y + 5, Scada.ACTION);
        }
    }

    private void materials(Bill bill, boolean clear) {
        boolean partial = wall.desk.both && !bounds && !list && lane < 2;
        info(
            partial ? label("deskArea") + " " + CampusPlan.label(selected().sector) : label("paneRatio"),
            3,
            Scada.MUTED);
        int blocks = 0, glass = 0, lights = 0, add = 0, panes = 0, lamps = 0;
        for (Point point : partial ? selected().points : wall.points) {
            boolean missing = clear && bill.missing.contains(point);
            if (point.target == Cell.GLASS) {
                glass++;
                if (missing) panes++;
            } else if (point.target == Cell.GLOW) {
                lights++;
                if (missing) lamps++;
            } else {
                blocks++;
                if (missing) add++;
            }
        }
        amount(wall.choice.material.cell, blocks, add, clear, 21, Scada.TEXT);
        amount(Cell.GLASS, glass, panes, clear, 49, Scada.INCOMING);
        amount(Cell.GLOW, lights, lamps, clear, 77, Scada.WARN);
        GuiDraw.drawRect(202, 104, 92, 1, Scada.RULE);
        int total = blocks + glass + lights, missing = add + panes + lamps;
        info((clear ? Integer.toString(total - missing) : "?") + "/" + total, 113, Scada.TEXT);
        if (clear) Scada.alignRight("+" + missing, 294, 113, Scada.ACTION);
    }

    void draw(Bill bill, boolean waiting, boolean marked) {
        CampusDesk desk = wall.desk;
        boolean clear = bill != null && bill.issue == Issue.CLEAR;
        if (!clear) lane = -1;
        String title = list || bounds && desk.both ? "deskBoth"
            : lane >= 2 ? "deskRear" : side() == 0 ? "benchNorth" : "benchSouth";
        line("#" + wall.room.number + "   " + (desk.rack ? label("rack") + "   " : "") + label(title), 3, Scada.TEXT);
        materials(bill, clear);
        if (bounds) {
            int volume = (desk.east - desk.west + 1) * (desk.top - wall.room.y + 1) * (wall.room.depth + 2);
            line(label("pairSurvey") + "   " + volume, 25, Scada.ACTION);
            line("X   " + desk.west + " … " + desk.east, 43, Scada.TEXT);
            line("Y   " + wall.room.y + " … " + desk.top, 59, Scada.TEXT);
            line("Z   " + (wall.z - 1) + " … " + (wall.z + wall.room.depth), 75, Scada.TEXT);
            line(marked ? label("paneRescan") : label("deskMark"), 107, Scada.WARN);
            line(
                marked ? label(desk.rack ? "rackReturn" : desk.both ? "deskBothReturn" : "deskReturn")
                    : wall.frame == null ? deck("margin") : deck("manual"),
                121,
                Scada.MUTED);
            return;
        }
        if (lane >= 0) {
            path();
            return;
        }
        if (list) breakdown(bill, clear);
        else elevation(bill, clear);
        if (waiting || bill == null) {
            line(waiting ? label("checkWait") : deck("unverified"), 107, Scada.WARN);
            line(
                wall.frame == null ? deck("margin")
                    : label(desk.rack ? "rackCheck" : desk.both ? "deskCheckBoth" : "deskCheck"),
                121,
                Scada.MUTED);
        } else if (!clear) {
            line(CampusDeckView.problem(bill.issue), 107, Scada.BLOCKED);
            line(bill.problem == null ? deck("retry") : coords(bill.problem), 121, Scada.WARN);
        } else {
            int route = desk.both ? side() * 2 : 0;
            line(
                list ? label("deskPick")
                    : label("deskPaths") + "   " + desk.steps(route) + " / " + desk.steps(route + 1),
                107,
                Scada.GOOD);
            line(
                bill.missing.isEmpty() ? deck("complete")
                    : desk.both ? label(selected().pending(bill) == 0 ? "deskNextArea" : "deskOrder")
                        : bill.missing.contains(wall.points.get(cursor)) ? label("deskFirst") : deck("manual"),
                121,
                Scada.MUTED);
        }
    }
}
