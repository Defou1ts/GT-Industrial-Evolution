package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.Branch;
import com.gtie.forge.CampusFeed.State;
import com.gtie.forge.CampusHallCable.Refusal;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A single selected hall stub. Never sum the two candidate routes. */
@SideOnly(Side.CLIENT)
final class JointMeView {

    private CampusModelView host;
    private CampusJoint joint;
    private CampusFeed mv, line;
    private static final int ROWS = 5;
    private int sector = -1, page = -1;
    private CampusRunSheet previous;
    private CampusMePin checkedPin;
    private CampusFeed checkedLine;
    private int checkedSector;
    private boolean checkedBend, matches;

    private static String model(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean open() {
        return line != null && joint.lowerStop == null;
    }

    void close() {
        page = -1;
        previous = null;
        checkedLine = null;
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

    boolean restore(CampusJoint link, CampusFeed power, CampusMePin pin) {
        if (!idle()) return false;
        CampusFeed next = pin.reopen(link, power);
        int scope = host.passage()
            .allGlass(pin) ? -1 : pin.address.sector;
        if (next == null || !host.passage()
            .requestMe(link, power, next, scope, null)) return false;
        joint = link;
        mv = power;
        line = next;
        sector = scope;
        page = -1;
        return true;
    }

    private boolean price(int hall, int port, boolean upper, boolean deep) {
        if (!idle()) return false;
        CampusFeed next = new CampusHallCable(hall, port, upper, deep, mv.focusEast).resolve(joint);
        boolean refresh = line != null && next != null && line.hallCable.same(next.hallCable);
        int keep = refresh ? sector : -1;
        CampusRunSheet before = refresh && quoted() ? line.sheet() : null;
        if (next == null || !host.passage()
            .requestMe(joint, mv, next, keep, null)) return false;
        next.focus(line != null && line.focusEast, false);
        previous = before;
        sector = keep;
        page = -1;
        line = next;
        return true;
    }

    private Refusal refusal() {
        return open() && host.open() && idle() ? host.passage()
            .refusedGuide(line) : null;
    }

    private boolean checkRefusal() {
        CampusHallCable cable = line.hallCable;
        CampusRunSheet before = previous;
        if (!price(cable.hall, cable.port, cable.upper, cable.deep)) return false;
        previous = before;
        CampusFeed requested = line;
        int serial = host.passage()
            .wiringRevision();
        host.afterMeCheck(() -> {
            if (line == requested && host.passage()
                .wiringRevision() == serial && locatable()) host.meObstruction(joint, mv, line, sector);
        });
        return true;
    }

    private boolean select(int y) {
        if (!open() || !idle()) return false;
        if (y == 134 && refusal() != null) return checkRefusal();
        CampusHallCable c = line.hallCable;
        int p = y == 114 ? CampusHallCable.next(line.service, c.port) : c.port;
        return price(
            y == 54 ? (c.hall + 1) % 4 : c.hall,
            p,
            y == 74 ? !c.upper : c.upper && CampusHallCable.top(line.service.ports.get(p).code),
            y == 94 ? !c.deep : c.deep);
    }

    // A previous quote is display-only and belongs to exactly this hall, Drive, height and bend.
    private String balance(int scope) {
        CampusRunSheet now = line.sheet();
        return now.balance(previous, scope);
    }

    private int needed() {
        CampusRunSheet sheet = line.sheet();
        return sector < 0 || sheet == null || sheet.sectors[sector] == null ? 0 : sheet.sectors[sector].needed[0];
    }

    private boolean saved() {
        CampusMePin pin = host.passage()
            .lastMe();
        if (pin == null || sector < 0) return false;
        if (checkedPin != pin || checkedLine != line || checkedBend != line.focusEast || checkedSector != sector) {
            checkedPin = pin;
            checkedLine = line;
            checkedBend = line.focusEast;
            checkedSector = sector;
            matches = pin.matches(joint, mv, line, sector);
        }
        return matches;
    }

    private boolean canPin() {
        return sector >= 0 && ready() && joint.returnPad >= 0 && !saved();
    }

    private boolean ready() {
        return quoted() && (sector < 0 || needed() > 0)
            && host.passage()
                .canMe(joint, mv, line);
    }

    private boolean project() {
        if (!ready()) return false;
        CampusFeed selected = line;
        boolean second = line.focusEast;
        int scope = sector;
        CampusRunSheet before = line.sheet();
        boolean sent = host.passage()
            .requestMe(
                joint,
                mv,
                line,
                scope,
                () -> host.open() && open() && line == selected && line.focusEast == second && sector == scope);
        if (sent) previous = before;
        return sent;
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
                return model(refusal() == null ? "spanRefresh" : "meCheckPath");
        }
    }

    private boolean enabled(int y) {
        if (!idle()) return false;
        if (y == 74) return line.service.floor <= 252 && CampusHallCable.top(line.target.code);
        if (y == 94) return line.service.floor >= 6;
        return y != 114 || CampusHallCable.next(line.service, line.port) != line.port;
    }

    private boolean locatable() {
        return quoted() && joint.returnPad >= 0
            && host.passage()
                .reviewedMe(joint, mv, line)
            && line.bills[line.focusEast ? 1 : 0].obstruction(line.selected()) != null;
    }

    private boolean sheetOpen() {
        return quoted() && line.sheet() != null;
    }

    private int at(int row) {
        int index = page * ROWS + row;
        if (page < 0 || !sheetOpen() || index >= line.sheet().order.size()) return -1;
        return line.sheet().order.get(index);
    }

    private boolean pick(int row) {
        int number = at(row);
        if (number < 0) return false;
        sector = number;
        line.focusGap(number, CampusProjection.Phase.ALL);
        page = -1;
        return true;
    }

    private boolean canResurvey() {
        return open() && idle() && joint.returnPad >= 0 && (!quoted() || page >= 0 || sector < 0);
    }

    private void sections(ModularPanel panel) {
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> model("meLocate"),
            this::locatable,
            () -> locatable() && host.meObstruction(joint, mv, line, sector),
            this::locatable,
            () -> true);
        host.viewButton(
            panel,
            104,
            174,
            98,
            () -> model("meResurvey"),
            this::canResurvey,
            () -> canResurvey() && host.passage()
                .resurveyMe(joint, mv, line, sector),
            this::canResurvey,
            () -> !quoted() && refusal() == null);
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            host.viewButton(
                panel,
                6,
                60 + 19 * i,
                60,
                () -> (sector == at(row) ? "> " : "") + CampusPlan.label(at(row)),
                this::sheetOpen,
                () -> pick(row),
                () -> at(row) >= 0);
        }
        host.viewButton(panel, 6, 174, 96, () -> {
            if (page < 0 || !sheetOpen()) return model("meSectors");
            int count = (line.sheet().order.size() + ROWS - 1) / ROWS;
            return page + 1 < count ? (page + 2) + " / " + count + " >" : JointView.label("total");
        }, this::sheetOpen, () -> {
            if (!sheetOpen()) return false;
            page = (page + 1) * ROWS < line.sheet().order.size() ? page + 1 : -1;
            return true;
        }, () -> open() && !locatable());
        host.viewButton(
            panel,
            104,
            174,
            98,
            () -> JointView.label(
                saved() ? "saved"
                    : host.passage()
                        .lastMe() == null ? "pin" : "replace"),
            this::canPin,
            () -> canPin() && host.passage()
                .requestMe(joint, mv, line, sector, true, null),
            () -> quoted() && sector >= 0 && page < 0);
    }

    void attach(CampusModelView modelView, ModularPanel panel, BooleanSupplier back) {
        host = modelView;
        sections(panel);
        host.viewButton(panel, 206, 34, 96, () -> "< MV", this::idle, () -> {
            if (!back.getAsBoolean()) return false;
            close();
            return true;
        }, this::open);
        for (int y : new int[] { 54, 74, 94, 114, 134 }) host.viewButton(
            panel,
            206,
            y,
            96,
            () -> title(y),
            () -> enabled(y),
            () -> select(y),
            this::open,
            () -> y == 134 && refusal() != null);
        host.viewButton(panel, 206, 154, 96, () -> line.focusEast ? "A  X>Z" : "B  Z>X", this::quoted, () -> {
            if (!quoted()) return false;
            sector = -1;
            page = -1;
            previous = null;
            line.focusFirst(!line.focusEast);
            return true;
        }, this::open);
        host.viewButton(
            panel,
            6,
            193,
            96,
            () -> model("mePorts"),
            this::idle,
            () -> open() && idle() && host.ports(joint, mv, line, sector),
            () -> open() && joint.returnPad >= 0 && (sector < 0 || !quoted()));
        host.viewButton(panel, 6, 193, 60, () -> model("floorAll"), () -> quoted() && sector >= 0, () -> {
            if (!quoted()) return false;
            line.focusFirst(line.focusEast);
            sector = -1;
            page = -1;
            return true;
        }, () -> open() && (joint.returnPad < 0 || sector >= 0 && quoted()));
        host.viewButton(
            panel,
            68,
            193,
            34,
            () -> "9×9",
            () -> sheetOpen() && joint.returnPad >= 0,
            () -> sheetOpen() && host.ports(joint, mv, line, sector),
            () -> quoted() && sector >= 0 && joint.returnPad >= 0);
        host.viewButton(panel, 104, 193, 98, () -> {
            int next = nextSector();
            return next < 0 ? model("nextSector") : CampusPlan.label(next) + " >";
        }, () -> nextSector() >= 0, () -> {
            int next = nextSector();
            if (next < 0 || !line.focusGap(next, CampusProjection.Phase.ALL)) return false;
            sector = next;
            page = -1;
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

    private static void endpoint(String label, Pos pos, int y) {
        Scada.text(label, 3, y, Scada.INCOMING);
        Scada.text(xyz(pos), 3, y + 12, Scada.TEXT);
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
            if (bill.obstruction(b) != null) Scada.text(Scada.fit(xyz(p), 175), 14, y + 12, Scada.WARN);
        }
    }

    private void drawRefusal(Refusal reason) {
        Scada.text(model("meNoGuide"), 3, 23, Scada.BLOCKED);
        Scada.text(Scada.fit(model(reason.label), 190), 3, 37, Scada.WARN);
        GuiDraw.drawRect(3, 53, 190, 1, Scada.RULE);
        Scada.text(
            "ME " + (line.focusEast ? "B" : "A") + "   Y " + (line.service.floor - (line.hallCable.deep ? 6 : 4)),
            3,
            62,
            Scada.TEXT);
        Scada.alignRight(sector < 0 ? model("floorAll") : CampusPlan.label(sector), 193, 62, Scada.TEXT);
        if (previous != null) {
            Scada.text(model("meOldNeed"), 3, 80, Scada.MUTED);
            Scada.alignRight(previous.balance(null, sector), 193, 80, Scada.MUTED);
        }
        Scada.text(model("meCheckHint"), 3, 113, Scada.TEXT);
        Scada.text(model("meCheckPath") + "  >", 3, 128, Scada.ACTION);
        Scada.text(I18n.format("gtie.cable.unverified"), 3, 145, Scada.WARN);
    }

    void draw() {
        Scada.text(Scada.fit(hall() + "  /  " + model("meGlass"), 192), 3, 3, Scada.TEXT);
        Scada.text(mv.shaft.east ? "F6" : "D6", 205, 3, Scada.INCOMING);
        Scada.alignRight("MV " + (mv.focusEast ? "B" : "A"), 293, 3, Scada.INCOMING);
        if (!quoted()) {
            if (!idle()) {
                Scada.text(Scada.fit(model("checkWait"), 192), 3, 46, Scada.MUTED);
                return;
            }
            Refusal reason = refusal();
            if (reason != null) {
                drawRefusal(reason);
                return;
            }
            Scada.text(Scada.fit(I18n.format("gtie.campus.scanEnds"), 192), 3, 20, Scada.WARN);
            endpoint("MV", mv.service.position(mv.target), 38);
            endpoint("MV 1×1", mv.supply.output, 66);
            endpoint("ME Drive", line.service.position(line.target), 94);
            Scada.text(Scada.fit(model("meCorners"), 192), 3, 131, Scada.WARN);
            if (sector >= 0) Scada.alignRight(CampusPlan.label(sector), 193, 38, Scada.INCOMING);
            return;
        }
        Scada.text(Scada.fit("Drive   " + xyz(line.service.position(line.target)), 192), 3, 18, Scada.MUTED);
        boolean rows = page >= 0 && sheetOpen();
        int header = rows ? 30 : 36;
        Scada.text(rows ? line.focusEast ? "ME B" : "ME A" : "ME", 3, header, Scada.INCOMING);
        Scada.alignRight(Scada.fit(model("mvInstalled"), 75), 138, header, Scada.MUTED);
        Scada.alignRight(Scada.fit(model("mvMissing"), 50), 193, header, Scada.ACTION);
        if (rows) {
            for (int i = 0; i < ROWS && at(i) >= 0; i++) {
                CampusRunSheet.Tally tally = line.sheet().sectors[at(i)];
                int y = 45 + 19 * i;
                Scada.alignRight(Integer.toString(tally.installed[0]), 138, y, Scada.MUTED);
                Scada.alignRight(balance(at(i)), 193, y, Scada.ACTION);
            }
        } else {
            row(false, 49);
            row(true, 74);
            GuiDraw.drawRect(3, 97, 190, 1, Scada.RULE);
            int walk = joint.report.remaining(), copper = mv.sheet().total.needed[0];
            Scada.text(Scada.fit(JointView.label("walk") + "  " + walk, 114), 3, 102, Scada.TEXT);
            Scada.alignRight("Cu 1×  " + copper, 193, 102, Scada.TEXT);
            if (line.sheet() != null) {
                int glass = line.sheet().total.needed[0];
                Scada.text("ME " + (line.focusEast ? "B" : "A") + "  +" + balance(-1), 3, 115, Scada.ACTION);
                Scada.alignRight(
                    Scada.fit(model("feedCost") + "  " + (walk + copper + glass), 101),
                    193,
                    115,
                    Scada.ACTION);
            }
            Scada.text(Scada.fit(model("meStub"), 192), 3, 128, Scada.MUTED);
        }
        if (sector >= 0 && line.sheet() != null)
            Scada.alignRight(CampusPlan.label(sector) + " × " + balance(sector), 193, 145, Scada.ACTION);
        Scada.text(Scada.fit(I18n.format("gtie.cable.unverified"), sector >= 0 ? 118 : 192), 3, 145, Scada.WARN);
    }
}
