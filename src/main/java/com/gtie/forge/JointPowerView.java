package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusProjection.Refusal;
import com.gtie.forge.CampusRunSheet.Tally;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One checked cable branch beside the unchanged walking total. Sectors and phases narrow only the guide. */
@SideOnly(Side.CLIENT)
final class JointPowerView {

    private final JointMeView me = new JointMeView();
    private CampusModelView host;
    private CampusJoint joint;
    private CampusTrace hint;
    private CampusFeed run;
    private boolean unavailable;
    private int sector = -1;
    private CampusPowerPin compared;
    private CampusFeed comparedRun;
    private boolean comparedEast, sameAddress;
    private Phase phase = Phase.ALL;
    private int priorNeed;

    private static String model(String key) {
        return I18n.format("gtie.model." + key);
    }

    void bind(CampusJoint next, CampusTrace saved) {
        me.close();
        joint = CampusPowerStage.eligible(next) ? next : null;
        hint = joint == null ? null : joint.span.journey.supplyHint;
        if (hint == null && joint != null) hint = saved;
        run = null;
        comparedRun = null;
        unavailable = false;
    }

    boolean open() {
        return run != null && joint.lowerStop == null;
    }

    String message() {
        return unavailable ? JointView.label("retry") : null;
    }

    private boolean idle() {
        return host.passage() != null && !host.passage()
            .busy();
    }

    private boolean powerOnly() {
        return open() && !me.open();
    }

    private boolean quoted() {
        return powerOnly() && idle() && joint.report != null && run.bills != null;
    }

    private boolean locatable() {
        return quoted() && joint.returnPad >= 0
            && host.passage()
                .reviewedPower(joint, run)
            && run.bills[run.focusEast ? 1 : 0].obstruction(run.selected()) != null;
    }

    private boolean clear() {
        return quoted() && run.sheet() != null && table() != null;
    }

    private Tally table() {
        return sector < 0 ? run.sheet().total : run.sheet().sectors[sector];
    }

    private Refusal refusal() {
        return powerOnly() && host.open() && idle() ? host.passage()
            .refusedGuide(run) : null;
    }

    // Stay on the reviewed sector and phase. An old count is only a label, never a grant.
    private boolean recheck() {
        if (refusal() == null) return request();
        CampusFeed selected = run;
        int scope = sector;
        Phase start = phase;
        if (!host.passage()
            .requestPower(joint, selected, scope, start, false, null)) return false;
        int serial = host.passage()
            .wiringRevision();
        host.afterWiringCheck(() -> {
            if (run == selected && scope == sector
                && phase == start
                && host.passage()
                    .wiringRevision() == serial
                && locatable()) host.obstruction(joint, run, sector, phase);
        });
        return true;
    }

    private boolean request() {
        if (!idle()) return false;
        return price(run == null ? CampusPowerStage.reopen(joint, hint) : run);
    }

    private boolean bend() {
        if (!quoted()) return false;
        CampusFeed next = run.connect(run.sourceIndex, !run.swap);
        if (next == null) return false;
        next.focus(run.focusEast, false);
        return price(next);
    }

    private boolean price(CampusFeed next) {
        unavailable = next == null;
        if (next == null || !host.passage()
            .requestPower(joint, next, -1, Phase.ALL, false, null)) return false;
        if (run != next) {
            sector = -1;
            phase = Phase.ALL;
        }
        run = next;
        return true;
    }

    boolean restore(CampusPowerPin saved) {
        CampusMePin glass = host.passage()
            .glassFor(saved);
        if (glass != null && saved == glass.address) {
            CampusFeed power = CampusPowerStage.reopen(joint, saved.trace);
            if (power == null || !me.restore(joint, power, glass)) return false;
            run = power;
            sector = -1;
            phase = Phase.ALL;
            return true;
        }
        CampusFeed power = CampusPowerStage.reopen(joint, saved.trace);
        int scope = host.powerScope(saved);
        if (power == null || !host.passage()
            .requestPower(joint, power, scope, saved.phase, false, null)) return false;
        run = power;
        sector = scope;
        phase = saved.phase;
        return true;
    }

    private boolean ready() {
        return clear() && host.passage()
            .canPower(joint, run) && (sector < 0 && phase == Phase.ALL || table().needed[phase.ordinal()] > 0);
    }

    private boolean saved() {
        CampusPowerPin pin = host.passage()
            .lastPower();
        if (pin == null || run == null || pin.sector != sector || pin.phase != phase) return false;
        if (pin != compared || run != comparedRun || comparedEast != run.focusEast) {
            compared = pin;
            comparedRun = run;
            comparedEast = run.focusEast;
            sameAddress = pin.matches(joint, run);
        }
        return sameAddress;
    }

    private boolean project() {
        if (!ready()) return false;
        CampusFeed selected = run;
        Phase start = phase;
        priorNeed = table().needed[start.ordinal()];
        boolean second = run.focusEast;
        int scope = sector;
        return host.passage()
            .requestPower(
                joint,
                selected,
                scope,
                start,
                false,
                () -> host.open() && open()
                    && run == selected
                    && phase == start
                    && selected.focusEast == second
                    && sector == scope);
    }

    private int nextSector() {
        if (!clear()) return -1;
        int i = run.sheet()
            .next(sector, phase);
        if (i < 0) return -1;
        Pos p = run.selected().cells.get(i);
        int next = run.service.layout.plan.sector(p.x, p.z);
        return next == sector ? -1 : next;
    }

    private boolean advance() {
        int next = nextSector();
        if (next < 0 || !run.focusGap(next, phase)) return false;
        sector = next;
        return true;
    }

    private boolean switchRun() {
        if (!quoted()) return false;
        run.focusFirst(!run.focusEast);
        sector = -1;
        phase = Phase.ALL;
        return true;
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier summary, BooleanSupplier back) {
        this.host = host;
        me.attach(host, panel, this::request);
        host.viewButton(
            panel,
            6,
            94,
            194,
            () -> model("mvLocate"),
            this::locatable,
            () -> locatable() && host.obstruction(joint, run, sector, phase),
            this::locatable,
            () -> true);
        host.viewButton(
            panel,
            6,
            193,
            60,
            () -> CampusHallCable.next(run.service, -1) < 0 ? model("meScan") : "+ ME >",
            () -> CampusHallCable.next(run.service, -1) >= 0,
            () -> clear() && me.start(joint, run),
            this::clear);
        host.viewButton(
            panel,
            68,
            193,
            34,
            () -> "9×9",
            () -> joint.returnPad >= 0 && host.passage()
                .inspectedPower(joint, run),
            () -> host.wiring(joint, run, sector, phase),
            this::clear);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> "MV " + hint.name() + " >",
            this::idle,
            this::request,
            () -> summary.getAsBoolean() && joint != null
                && run == null
                && hint != null
                && hint.face != 0
                && joint.report != null
                && joint.report.remaining() >= 0);
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> run.focusEast ? "A >" : "B >",
            this::quoted,
            this::switchRun,
            this::powerOnly);
        host.viewButton(panel, 206, 94, 96, () -> JointView.label("total") + " >", this::idle, back, this::powerOnly);
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> I18n.format(Phase.SUPPLY.key) + (run.focusEast ^ run.swap ? " Z>X" : " X>Z"),
            this::quoted,
            this::bend,
            this::powerOnly);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> model(refusal() == null ? "spanRefresh" : "meCheckPath"),
            this::idle,
            this::recheck,
            this::powerOnly,
            () -> refusal() != null);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> model("sectionShow"),
            this::ready,
            this::project,
            this::powerOnly,
            () -> refusal() == null);
        host.viewButton(panel, 6, 174, 96, () -> model("floorAll"), () -> sector >= 0 || phase != Phase.ALL, () -> {
            sector = -1;
            phase = Phase.ALL;
            return true;
        }, this::clear);
        host.viewButton(panel, 104, 174, 98, () -> {
            int next = nextSector();
            return next < 0 ? model("nextSector") : CampusPlan.label(next) + " >";
        }, () -> nextSector() >= 0, this::advance, this::clear);
        host.viewButton(
            panel,
            104,
            193,
            98,
            () -> JointView.label(
                saved() ? "saved"
                    : host.passage()
                        .lastPower() == null ? "pin" : "replace"),
            () -> ready() && !saved() && joint.returnPad >= 0,
            () -> ready() && !saved()
                && host.passage()
                    .requestPower(joint, run, sector, phase, true, null),
            () -> clear() && sector >= 0);
        for (Phase p : Phase.values()) {
            host.viewButton(
                panel,
                6,
                p == Phase.ALL ? 154 : 53 + (p.ordinal() - 1) * 19,
                94,
                () -> (phase == p ? "> " : "") + I18n.format(p.key),
                () -> p == Phase.ALL || table().needed[p.ordinal()] > 0,
                () -> {
                    phase = p;
                    return true;
                },
                this::clear);
        }
    }

    private static void amount(String label, int n, int y) {
        Scada.text(Scada.fit(label, 62), 204, y, Scada.TEXT);
        Scada.alignRight(Integer.toString(n), 293, y, Scada.ACTION);
    }

    static void drawRefusal(Refusal reason, String scope, int sector, String previous) {
        Scada.text(model("meNoGuide"), 3, 23, Scada.BLOCKED);
        Scada.text(Scada.fit(model(reason.label), 190), 3, 37, Scada.WARN);
        GuiDraw.drawRect(3, 53, 190, 1, Scada.RULE);
        Scada.text(Scada.fit(scope, 113), 3, 62, Scada.TEXT);
        Scada.alignRight(sector < 0 ? model("floorAll") : CampusPlan.label(sector), 193, 62, Scada.TEXT);
        if (previous != null) {
            Scada.text(model("meOldNeed"), 3, 80, Scada.MUTED);
            Scada.alignRight(previous, 193, 80, Scada.MUTED);
        }
        Scada.text(model("meCheckHint"), 3, 113, Scada.TEXT);
        Scada.text(model("meCheckPath") + "  >", 3, 128, Scada.ACTION);
        Scada.text(I18n.format("gtie.cable.unverified"), 3, 145, Scada.WARN);
    }

    void draw() {
        if (me.open()) {
            me.draw();
            return;
        }
        String route = (run.shaft.east ? "F6 " : "D6 ") + (run.focusEast ? "B" : "A");
        Scada.text(
            Scada.fit(
                route + "   Cu 1×   " + (sector >= 0 ? CampusPlan.label(sector) : model("floorAll")) + "   128 V · 1 A",
                191),
            3,
            3,
            Scada.TEXT);
        Scada.text(Scada.fit(JointView.label("withPower"), 91), 204, 3, Scada.INCOMING);
        if (!quoted()) {
            Refusal reason = refusal();
            if (reason != null) {
                drawRefusal(reason, I18n.format(phase.key), sector, Integer.toString(priorNeed));
                return;
            }
            Scada.text(Scada.fit(model(idle() ? "roomRetry" : "checkWait"), 191), 3, 43, Scada.WARN);
            return;
        }
        int walk = joint.report.remaining();
        amount(JointView.label("walk"), walk, 16);
        if (!clear()) {
            CampusFeed.Bill blocked = run.bills[run.focusEast ? 1 : 0];
            Scada.text(Scada.fit(model(ServiceView.problem(blocked.state)), 190), 3, 27, Scada.BLOCKED);
            Scada.text(Scada.fit(model("roomRetry"), 190), 3, 46, Scada.WARN);
            Scada.text(model("runBill") + "  —", 204, 32, Scada.MUTED);
            return;
        }
        int missing = run.sheet().total.needed[0];
        amount("Cu 1×", missing, 28);
        GuiDraw.drawRect(204, 40, 88, 1, Scada.RULE);
        amount(model("feedCost"), walk + missing, 44);
        Scada.text(Scada.fit(model("mvNoSource"), 88), 3, 19, Scada.WARN);
        Scada.alignRight(model("mvInstalled"), 142, 19, Scada.MUTED);
        Scada.alignRight(model("mvMissing"), 193, 19, Scada.ACTION);
        Tally counts = table();
        for (int n = 0; n < counts.needed.length; n++) {
            int y = n == 0 ? 138 : 37 + (n - 1) * 19;
            int color = phase.ordinal() == n ? Scada.ACTION : Scada.TEXT;
            Scada.alignRight(Integer.toString(counts.installed[n]), 142, y, Scada.MUTED);
            Scada.alignRight(Integer.toString(counts.needed[n]), 193, y, color);
        }
        GuiDraw.drawRect(2, 129, 192, 1, Scada.RULE);
        Scada.text(Scada.fit(model("mvRepairs") + " " + run.sheet().bill.repairs, 93), 204, 94, Scada.WARN);
        Scada.text(Scada.fit(model("lossMV") + " " + run.loss() + " EU", 94), 204, 104, Scada.INCOMING);
    }
}
