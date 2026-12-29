package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusTrimPair.Bounds;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A design sheet can show coverage instructions even before either room has been surveyed. */
@SideOnly(Side.CLIENT)
final class CampusPairLedger {

    private final CampusDeckSync guide;
    private final BooleanSupplier saved, canLeave;
    private CampusPair pair;
    private CampusTrimPair courses;
    private Bounds first, second, both;
    private Bill counted;
    private int[][] gaps;
    boolean bounds;

    CampusPairLedger(CampusDeckSync guide, BooleanSupplier saved, BooleanSupplier canLeave) {
        this.guide = guide;
        this.saved = saved;
        this.canLeave = canLeave;
    }

    void close() {
        if (courses != null) guide.cancel();
        pair = null;
        courses = null;
        counted = null;
        gaps = null;
        bounds = false;
    }

    void show(CampusPair selection, CampusLayout layout) {
        close();
        pair = selection;
        Part a = pair.anchor, b = pair.other();
        first = new Bounds(layout.plan, a);
        second = new Bounds(layout.plan, b);
        both = new Bounds(first, second);
        if (saved.getAsBoolean() && both.fits()) courses = CampusTrimPair
            .select(layout.plan, layout.page, CampusTrimPair.choice(a), CampusTrimPair.choice(b));
    }

    private Bill result() {
        return courses != null && saved.getAsBoolean() ? guide.result(courses) : null;
    }

    boolean detail() {
        return bounds || guide.waiting() || result() != null;
    }

    boolean ready(boolean project) {
        return !guide.waiting() && courses != null
            && saved.getAsBoolean()
            && (!project || canLeave.getAsBoolean() && guide.canProject(courses));
    }

    boolean request(boolean project) {
        if (!ready(project) || !guide.request(courses, project)) return false;
        bounds = false;
        return true;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private static String deck(String key) {
        return I18n.format("gtie.deck." + key);
    }

    private boolean eligible() {
        return pair.schedule().rooms[0] > 0 && pair.schedule().rooms[1] > 0;
    }

    private String hint() {
        if (!eligible()) return label("cutNone");
        if (!saved.getAsBoolean()) return label("savePath");
        if (!both.fits()) return label("pairSeparate");
        return courses == null ? deck("margin") : label("cutEstimate");
    }

    private static void line(String text, int y, int color) {
        Scada.text(Scada.fit(text, 188), 4, y, color);
    }

    private static void area(String name, Bounds box, int y) {
        GuiDraw.drawRect(0, y - 2, 196, 13, Scada.SURFACE);
        Scada.text(name, 4, y, Scada.ACTION);
        Scada.alignRight("Y " + box.y + " … " + (box.y + 2), 192, y, Scada.TEXT);
        line("X  " + box.x + " … " + box.east, y + 14, Scada.TEXT);
        line("Z  " + box.z + " … " + box.south, y + 26, Scada.TEXT);
    }

    void draw(int sector) {
        Bill bill = result();
        if (bounds) {
            if (both.fits()) area(label("pairBoth"), both, 4);
            else line(label("pairSeparate"), 12, Scada.WARN);
            area(CampusDirectoryView.address(pair.anchor), first, 50);
            area(CampusDirectoryView.address(pair.other()), second, 96);
            line(hint(), 143, Scada.INCOMING);
        } else if (guide.waiting()) line(I18n.format("gtie.campus.checking"), 69, Scada.INCOMING);
        else if (bill != null && bill.issue == Issue.CLEAR) {
            if (bill != counted) {
                counted = bill;
                gaps = missing(courses, bill);
            }
            table(sector);
        } else if (bill != null) {
            line(label("pairRefused"), 9, Scada.BLOCKED);
            line(CampusDeckView.problem(bill.issue), 37, Scada.WARN);
            if (bill.problem != null)
                line(bill.problem.x + " / " + bill.problem.y + " / " + bill.problem.z, 53, Scada.TEXT);
            line(deck("retry"), 93, Scada.TEXT);
            line(label("pairSurvey"), 114, Scada.INCOMING);
        }
        String status = bounds ? label("pairSurvey")
            : bill == null ? hint()
                : bill.issue != Issue.CLEAR ? deck("unverified")
                    : bill.missing.isEmpty() ? deck("complete")
                        : canLeave.getAsBoolean() ? deck("manual") : deck("local");
        line(status, 160, Scada.INCOMING);
        if (!bounds) Scada.text(Scada.fit(label("pairScope"), 138), 55, 180, Scada.MUTED);
    }

    // Columns 0..2 are finishes, 3 is glowstone and 4..5 contain missing totals by room.
    static int[][] missing(CampusTrimPair courses, Bill bill) {
        if (bill.issue != Issue.CLEAR) return null;
        int[][] rows = new int[CampusPlan.COUNT + 1][6];
        CampusPlan plan = courses.first.plan;
        Part room = courses.first.room;
        for (Point point : bill.missing) {
            int x = point.pos.x, z = point.pos.z;
            boolean first = room.meets(x - plan.west, z - plan.north, 1, 1);
            int material = point.target == Cell.GLOW ? 3 : (first ? courses.first : courses.second).trim.material.code;
            int[] row = rows[plan.sector(x, z) + 1];
            row[material]++;
            row[first ? 4 : 5]++;
            rows[0][material]++;
            rows[0][first ? 4 : 5]++;
        }
        return rows;
    }

    private void table(int sector) {
        CampusPair.Schedule plan = pair.schedule();
        int[] row = gaps[sector + 1];
        line((sector < 0 ? label("cutAll") : CampusPlan.label(sector)) + "   Y " + courses.first.y, 4, Scada.ACTION);
        Scada.alignRight(label("pairPlan"), 89, 22, Scada.MUTED);
        Scada.alignRight(deck("done"), 148, 22, Scada.GOOD);
        Scada.alignRight(label("pairNeed"), 192, 22, Scada.INCOMING);
        for (Finish f : Finish.values()) material(39 + 15 * f.code, f, plan.amount(sector, f), row[f.code]);
        material(84, null, plan.amount(sector, null), row[3]);
        line(CampusDirectoryView.address(pair.anchor) + "   +" + row[4], 105, Scada.TEXT);
        Scada.alignRight(CampusDirectoryView.address(pair.other()) + "   +" + row[5], 192, 105, Scada.TEXT);
        int total = 0;
        for (int n : sector < 0 ? plan.total : plan.quantities[sector]) total += n;
        totals(label("trimAllBlocks"), 132, total, row[4] + row[5]);
    }

    private static void material(int y, Finish material, int total, int gap) {
        totals(I18n.format("gtie.plan." + (material == null ? "glow" : WorkshopBay.key(material.cell))), y, total, gap);
    }

    private static void totals(String name, int y, int total, int gap) {
        GuiDraw.drawRect(0, y - 2, 196, 13, Scada.SURFACE);
        Scada.text(Scada.fit(name, 64), 4, y, Scada.TEXT);
        Scada.alignRight("" + total, 89, y, Scada.TEXT);
        Scada.alignRight("" + (total - gap), 148, y, Scada.GOOD);
        Scada.alignRight("" + gap, 192, y, gap == 0 ? Scada.MUTED : Scada.INCOMING);
    }
}
