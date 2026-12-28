package com.gtie.forge;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** North-up horizontal courses of one quoted room. Only material positions have a hit target. */
@SideOnly(Side.CLIENT)
final class CampusRoomMap {

    private static final int SCALE = 4;
    private final CampusFloorBill bill;
    private final List<List<Integer>> rows = new ArrayList<>();
    private final Map<Cell, Integer> materials = new EnumMap<>(Cell.class);
    private int sector, zone;
    final int west, north, left, top;
    int y, next, done, needed, mark;

    CampusRoomMap(CampusFloorBill bill, int sector) {
        this(bill, sector, CampusCrossing.ALL);
    }

    CampusRoomMap(CampusFloorBill bill, int sector, int zone) {
        this.bill = bill;
        this.zone = zone;
        int minX = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (int i = bill.low; i <= bill.high; i++) rows.add(new ArrayList<>());
        for (int i = 0; i < bill.points.size(); i++) {
            if (bill.targets.get(i) == Cell.AIR) continue;
            Pos p = bill.points.get(i);
            minX = Math.min(minX, p.x);
            maxX = Math.max(maxX, p.x);
            minZ = Math.min(minZ, p.z);
            maxZ = Math.max(maxZ, p.z);
            rows.get(p.y - bill.low)
                .add(i);
        }
        west = minX;
        north = minZ;
        left = (bill.pair == null ? 51 : 98) - (maxX - minX + 1) * SCALE / 2;
        top = (bill.pair == null ? 71 : 60) - (maxZ - minZ + 1) * SCALE / 2;
        this.sector = sector;
        y = bill.low;
        select(sector);
        if (needed == 0 && next >= 0) show(next);
    }

    private boolean matches(int index) {
        Pos p = bill.points.get(index);
        return (zone == CampusCrossing.ALL || zone == bill.pair.zone(bill.plan, p))
            && (sector < 0 || bill.plan.sector(p.x, p.z) == sector);
    }

    private List<Integer> row() {
        return rows.get(y - bill.low);
    }

    void select(int sector) {
        select(sector, zone);
    }

    void select(int sector, int zone) {
        this.zone = zone;
        this.sector = sector;
        show(y);
    }

    boolean show(int elevation) {
        if (elevation < bill.low || elevation > bill.high) return false;
        y = elevation;
        next = mark = -1;
        done = needed = 0;
        materials.clear();
        for (int i : row()) {
            if (!matches(i)) continue;
            if (bill.done(i)) done++;
            else {
                needed++;
                materials.merge(bill.targets.get(i), 1, Integer::sum);
            }
        }
        for (int d = 1; d < rows.size(); d++) {
            int band = (y - bill.low + d) % rows.size();
            for (int i : rows.get(band)) if (matches(i) && !bill.done(i)) {
                next = bill.low + band;
                return true;
            }
        }
        return true;
    }

    int pick(double x, double z) {
        if (!(x >= left && z >= top && x < (bill.pair == null ? 101 : 195) && z < (bill.pair == null ? 120 : 102)))
            return -1;
        int dx = ((int) x - left) / SCALE, dz = ((int) z - top) / SCALE;
        for (int i : row()) {
            Pos p = bill.points.get(i);
            if (p.x == west + dx && p.z == north + dz) return i;
        }
        return -1;
    }

    private static int color(Cell type) {
        return type == Cell.GLASS ? Scada.INCOMING : type == Cell.GLOW ? Scada.TEXT : Scada.ACTION;
    }

    private static String material(Cell type) {
        return I18n.format("gtie.plan." + WorkshopBay.key(type));
    }

    void draw(String scope) {
        GuiDraw.drawRect(1, 20, bill.pair == null ? 100 : 194, bill.pair == null ? 101 : 81, Scada.CANVAS);
        for (int i : row()) {
            Pos p = bill.points.get(i);
            int x = left + (p.x - west) * SCALE, z = top + (p.z - north) * SCALE;
            int fill = !matches(i) ? Scada.RULE : bill.done(i) ? Scada.MUTED : color(bill.targets.get(i));
            int dx = (p.x & 15) == 0 ? 1 : 0, dz = (p.z & 15) == 0 ? 1 : 0;
            GuiDraw.drawRect(x + dx, z + dz, SCALE - dx, SCALE - dz, i == mark ? Scada.WARN : fill);
        }
        if (bill.pair == null) {
            Scada.text("Y " + y, 105, 22, Scada.INCOMING);
            Scada.text(Scada.fit(scope, 89), 105, 34, Scada.TEXT);
            Scada.text(I18n.format("gtie.model.mvMissing"), 105, 50, Scada.MUTED);
            Scada.alignRight(Integer.toString(needed), 194, 50, Scada.ACTION);
            int line = 63;
            for (Map.Entry<Cell, Integer> e : materials.entrySet()) {
                String quantity = Integer.toString(e.getValue());
                Scada.text(Scada.fit(material(e.getKey()), 86 - Scada.width(quantity)), 105, line, color(e.getKey()));
                Scada.alignRight(quantity, 194, line, Scada.TEXT);
                line += 12;
            }
            Scada.text(I18n.format("gtie.model.mvInstalled"), 105, 110, Scada.MUTED);
            Scada.alignRight(Integer.toString(done), 194, 110, Scada.TEXT);
        } else {
            String side = zone == CampusCrossing.ALL ? scope : ServiceView.zoneName(bill.pair, zone) + "  " + scope;
            Scada.text("Y " + y + "   " + Scada.fit(side, 145), 2, 103, Scada.INCOMING);
            Scada.text(I18n.format("gtie.model.mvInstalled") + "  " + done, 2, 114, Scada.MUTED);
            Scada.alignRight(I18n.format("gtie.model.mvMissing") + "  " + needed, 194, 114, Scada.ACTION);
        }
        if (mark < 0) Scada.text(I18n.format("gtie.model.pickLayer"), 2, 126, Scada.TEXT);
        else {
            Pos p = bill.points.get(mark);
            String coords = "X " + p.x + "  Z " + p.z;
            Scada.text(coords, 2, 126, Scada.WARN);
            String name = bill.expected(mark) == Cell.EARTH ? I18n.format("gtie.model.keepDeck")
                : material(bill.targets.get(mark));
            if (bill.pair != null && !bill.done(mark)) name += " × " + materials.get(bill.targets.get(mark));
            Scada.alignRight(
                (bill.done(mark) ? "= " : "+ ") + Scada.fit(name, 176 - Scada.width(coords)),
                194,
                126,
                Scada.TEXT);
        }
        Scada.text(I18n.format(needed == 0 ? "gtie.model.layerDone" : "gtie.model.startLayer"), 2, 140, Scada.INCOMING);
    }
}
