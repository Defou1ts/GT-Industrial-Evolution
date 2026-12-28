package com.gtie.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** North-up inset of the two saved street bays. Only priced deck cells can be picked. */
@SideOnly(Side.CLIENT)
final class CampusDeckMap {

    private static final int LEFT = 2, TOP = 32, SCALE = 4, WIDTH = 48, DEPTH = 20;
    private final CampusFloorBill bill;
    private final int west, north;
    private final List<Strip> strips = new ArrayList<>();
    int mark = -1;

    private static final class Strip {

        final int x, z, sector, zone;
        final boolean present;
        int length = 1;

        Strip(int x, int z, int sector, int zone, boolean present) {
            this.x = x;
            this.z = z;
            this.sector = sector;
            this.zone = zone;
            this.present = present;
        }
    }

    CampusDeckMap(CampusFloorBill bill) {
        this.bill = bill;
        west = bill.plan.west + 48;
        north = bill.plan.north + 124;
        // The crossing comes first in the bill. Merge contiguous cells once, independent of that order.
        List<Integer> deck = new ArrayList<>();
        for (int i = 0; i < bill.points.size(); i++) if (bill.targets.get(i) == Cell.PAVING) deck.add(i);
        deck.sort(Comparator.comparingInt(i -> {
            Pos p = bill.points.get(i);
            return (p.z - north) * WIDTH + p.x - west;
        }));
        Strip last = null;
        for (int i : deck) {
            Pos p = bill.points.get(i);
            int sector = bill.plan.sector(p.x, p.z), zone = bill.pair.zone(bill.plan, p);
            if (last != null && last.z == p.z
                && last.x + last.length == p.x
                && last.sector == sector
                && last.zone == zone
                && last.present == bill.done(i)) {
                last.length++;
            } else {
                last = new Strip(p.x, p.z, sector, zone, bill.done(i));
                strips.add(last);
            }
        }
    }

    int pick(double x, double y) {
        if (x < LEFT || y < TOP || x >= LEFT + WIDTH * SCALE || y >= TOP + DEPTH * SCALE) return -1;
        Pos p = new Pos(
            bill.plan.dimension,
            west + ((int) x - LEFT) / SCALE,
            bill.floor,
            north + ((int) y - TOP) / SCALE);
        int i = bill.points.indexOf(p);
        if (i < 0 || bill.targets.get(i) != Cell.PAVING) return -1;
        return i;
    }

    void draw(CampusFloorBill.Count count, int zone, int sector) {
        GuiDraw.drawRect(LEFT, TOP, WIDTH * SCALE, DEPTH * SCALE, Scada.CANVAS);
        for (Strip s : strips) {
            boolean selected = (zone == CampusCrossing.ALL || zone == s.zone) && (sector < 0 || sector == s.sector);
            int color = !selected ? Scada.RULE : s.present ? Scada.MUTED : Scada.ACTION;
            int x = LEFT + (s.x - west) * SCALE, y = TOP + (s.z - north) * SCALE;
            int dx = (s.x & 15) == 0 ? 1 : 0, dz = (s.z & 15) == 0 ? 1 : 0;
            GuiDraw.drawRect(x + dx, y + dz, s.length * SCALE - dx, SCALE - dz, color);
        }
        for (int col = 0; col < 3; col++) for (int row = 0; row < 2; row++) {
            int id = bill.plan.sector(west + 16 * col, north + row * 4);
            String text = CampusPlan.label(id);
            Scada.text(
                text,
                LEFT + 32 + 64 * col - Scada.width(text) / 2,
                row == 0 ? 19 : 115,
                sector == id ? Scada.WARN : Scada.TEXT);
        }
        int done = count.installed[CampusFloorBill.DECK] + count.installed[CampusFloorBill.KEEP];
        Scada.text(I18n.format("gtie.model.mvInstalled") + "  " + done, 2, 128, Scada.MUTED);
        Scada.alignRight(
            I18n.format("gtie.model.mvMissing") + "  " + count.needed[CampusFloorBill.DECK],
            194,
            128,
            Scada.ACTION);
        if (mark < 0) Scada.text(I18n.format("gtie.model.pickDeck"), 2, 142, Scada.TEXT);
        else {
            Pos p = bill.points.get(mark);
            GuiDraw.drawRect(LEFT + (p.x - west) * SCALE, TOP + (p.z - north) * SCALE, SCALE, SCALE, Scada.WARN);
            Scada.text("X " + p.x + "  Z " + p.z, 2, 142, Scada.WARN);
            Scada.alignRight(
                I18n.format("gtie.model." + (bill.done(mark) ? "mvInstalled" : "mvMissing")),
                194,
                142,
                Scada.TEXT);
        }
    }
}
