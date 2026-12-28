package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.Branch;
import com.gtie.forge.CampusFeed.State;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A single selected hall stub. Never sum the two candidate routes. */
@SideOnly(Side.CLIENT)
final class JointMeView {

    private CampusModelView host;
    private CampusJoint joint;
    private CampusFeed mv, line;
    private int sector = -1;

    private static String model(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean open() {
        return line != null && joint.lowerStop == null;
    }

    void close() {
        line = null;
        mv = null;
        joint = null;
    }

    private boolean idle() {
        return host.passage() != null && !host.passage()
            .busy();
    }

    private boolean quoted() {
        return open() && idle() && joint.report != null && line.bills != null && mv.sheet() != null;
    }

    boolean start(CampusJoint link, CampusFeed power) {
        if (!idle()) return false;
        CampusService street = link.span.journey.street;
        int port = CampusHallCable.next(street, -1);
        if (port < 0) return false;
        joint = link;
        mv = power;
        return price(0, port, street.floor <= 252 && CampusHallCable.top(street.ports.get(port).code), false);
    }

    private boolean price(int hall, int port, boolean upper, boolean deep) {
        if (!idle()) return false;
        CampusFeed next = new CampusHallCable(hall, port, upper, deep, mv.focusEast).resolve(joint);
        if (next == null || !host.passage()
            .requestMe(joint, mv, next, -1, null)) return false;
        next.focus(line != null && line.focusEast, false);
        sector = -1;
        line = next;
        return true;
    }

    private boolean select(int y) {
        if (!open() || !idle()) return false;
        CampusHallCable c = line.hallCable;
        int p = y == 114 ? CampusHallCable.next(line.service, c.port) : c.port;
        return price(
            y == 54 ? (c.hall + 1) % 4 : c.hall,
            p,
            y == 74 ? !c.upper : c.upper && CampusHallCable.top(line.service.ports.get(p).code),
            y == 94 ? !c.deep : c.deep);
    }

    private boolean ready() {
        return quoted() && host.passage()
            .canMe(joint, mv, line);
    }

    private boolean project() {
        if (!ready()) return false;
        CampusFeed selected = line;
        boolean second = line.focusEast;
        int scope = sector;
        return host.passage()
            .requestMe(
                joint,
                mv,
                line,
                scope,
                () -> host.open() && open() && line == selected && line.focusEast == second && sector == scope);
    }

    private int nextSector() {
        if (!quoted() || line.sheet() == null) return -1;
        int i = line.sheet()
            .next(sector);
        if (i < 0) return -1;
        Pos p = line.selected().cells.get(i);
        int next = line.service.layout.plan.sector(p.x, p.z);
        return next == sector ? -1 : next;
    }

    private String hall() {
        return model("hall") + " " + line.room.number;
    }

    private String title(int y) {
        CampusHallCable c = line.hallCable;
        switch (y) {
            case 54:
                return hall() + " >";
            case 74:
                return model(c.upper ? "driveAbove" : "driveBelow");
            case 94:
                return "Y " + (line.service.floor - (c.deep ? 6 : 4)) + " >";
            case 114:
                return "Drive " + (c.port + 1) + " >";
            default:
                return model("spanRefresh");
        }
    }

    private boolean enabled(int y) {
        if (!idle()) return false;
        if (y == 74) return line.service.floor <= 252 && CampusHallCable.top(line.target.code);
        if (y == 94) return line.service.floor >= 6;
        return y != 114 || CampusHallCable.next(line.service, line.port) != line.port;
    }

    void attach(CampusModelView modelView, ModularPanel panel, BooleanSupplier back) {
        host = modelView;
        host.viewButton(panel, 206, 34, 96, () -> "< MV", this::idle, () -> {
            if (!back.getAsBoolean()) return false;
            close();
            return true;
        }, this::open);
        for (int y : new int[] { 54, 74, 94, 114, 134 })
            host.viewButton(panel, 206, y, 96, () -> title(y), () -> enabled(y), () -> select(y), this::open);
        host.viewButton(panel, 206, 154, 96, () -> line.focusEast ? "A  X>Z" : "B  Z>X", this::quoted, () -> {
            if (!quoted()) return false;
            sector = -1;
            line.focusFirst(!line.focusEast);
            return true;
        }, this::open);
        host.viewButton(panel, 6, 193, 96, () -> model("floorAll"), () -> quoted() && sector >= 0, () -> {
            if (!quoted()) return false;
            line.focusFirst(line.focusEast);
            sector = -1;
            return true;
        }, this::open);
        host.viewButton(panel, 104, 193, 98, () -> {
            int next = nextSector();
            return next < 0 ? model("nextSector") : CampusPlan.label(next) + " >";
        }, () -> nextSector() >= 0, () -> {
            int next = nextSector();
            if (next < 0 || !line.focusGap(next, CampusProjection.Phase.ALL)) return false;
            sector = next;
            return true;
        }, this::open);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> model("sectionShow"),
            this::ready,
            this::project,
            this::open,
            () -> true);
    }

    private static String xyz(Pos p) {
        return p.x + "  " + p.y + "  " + p.z;
    }

    private void row(boolean second, int y) {
        Branch b = second ? line.east : line.west;
        Bill bill = line.bills[second ? 1 : 0];
        boolean selected = line.focusEast == second;
        int color = selected ? Scada.ACTION : Scada.TEXT;
        Scada.text((selected ? "> " : "  ") + (second ? "B   Z>X" : "A   X>Z"), 3, y, color);
        if (bill.state == State.CLEAR) {
            Scada.alignRight(Integer.toString(bill.installed), 138, y, Scada.MUTED);
            Scada.alignRight(Integer.toString(b.cells.size() - bill.installed), 193, y, color);
            Scada.text(Scada.fit(model("mvRepairs") + " " + bill.repairs, 188), 14, y + 12, Scada.MUTED);
        } else {
            Pos p = b.point(bill.index);
            String reason = model(ServiceView.problem(bill.state));
            if (bill.state == State.RESERVED) {
                if (mv.selected().cells.contains(p)) reason = model("mvBranch");
                if (mv.selected().spare.contains(p)) reason = "MV · " + model("mvReserved");
            }
            Scada.alignRight(Scada.fit(reason, 126), 193, y, Scada.BLOCKED);
            if (bill.state != State.GAP) Scada.text(Scada.fit(xyz(p), 175), 14, y + 12, Scada.WARN);
        }
    }

    void draw() {
        Scada.text(Scada.fit(hall() + "  /  " + model("meGlass"), 192), 3, 3, Scada.TEXT);
        Scada.text(mv.shaft.east ? "F6" : "D6", 205, 3, Scada.INCOMING);
        Scada.alignRight("MV " + (mv.focusEast ? "B" : "A"), 293, 3, Scada.INCOMING);
        Scada.text(Scada.fit("Drive   " + xyz(line.service.position(line.target)), 192), 3, 18, Scada.MUTED);
        if (!quoted()) {
            Scada.text(Scada.fit(model(idle() ? "roomRetry" : "checkWait"), 192), 3, 46, Scada.WARN);
            return;
        }
        Scada.text("ME", 3, 36, Scada.INCOMING);
        Scada.alignRight(Scada.fit(model("mvInstalled"), 75), 138, 36, Scada.MUTED);
        Scada.alignRight(Scada.fit(model("mvMissing"), 50), 193, 36, Scada.ACTION);
        row(false, 51);
        row(true, 80);
        GuiDraw.drawRect(3, 106, 190, 1, Scada.RULE);
        int walk = joint.report.remaining(), copper = mv.sheet().total.needed[0];
        Scada.text(Scada.fit(JointView.label("walk") + "  " + walk, 114), 3, 114, Scada.TEXT);
        Scada.alignRight("Cu 1×  " + copper, 193, 114, Scada.TEXT);
        if (line.sheet() != null) {
            int glass = line.sheet().total.needed[0];
            Scada.text("ME " + (line.focusEast ? "B" : "A") + "  +" + glass, 3, 130, Scada.ACTION);
            Scada
                .alignRight(Scada.fit(model("feedCost") + "  " + (walk + copper + glass), 101), 193, 130, Scada.ACTION);
        }
        Scada.text(Scada.fit(model("meStub"), 192), 3, 145, Scada.MUTED);
        if (sector >= 0 && line.sheet() != null)
            Scada.alignRight(CampusPlan.label(sector) + " × " + line.sectorNeed(), 193, 162, Scada.ACTION);
        Scada.text(Scada.fit(I18n.format("gtie.cable.unverified"), sector >= 0 ? 128 : 192), 3, 162, Scada.WARN);
    }
}
