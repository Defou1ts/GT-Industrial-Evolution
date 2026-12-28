package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusRunSheet.Tally;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One checked cable branch beside the unchanged walking total. Sectors and phases narrow only the guide. */
@SideOnly(Side.CLIENT)
final class JointPowerView {

    private CampusModelView host;
    private CampusJoint joint;
    private CampusTrace hint;
    private CampusFeed run;
    private boolean local, unavailable;
    private Phase phase = Phase.ALL;

    private static String model(String key) {
        return I18n.format("gtie.model." + key);
    }

    void bind(CampusJoint next, CampusTrace saved) {
        joint = CampusPowerStage.eligible(next) ? next : null;
        hint = joint == null ? null : joint.span.journey.supplyHint;
        if (hint == null && joint != null) hint = saved;
        run = null;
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

    private boolean quoted() {
        return open() && idle() && joint.report != null && run.bills != null;
    }

    private boolean clear() {
        return quoted() && run.sheet() != null;
    }

    private Tally table() {
        return local ? run.sheet().sectors[run.sector()] : run.sheet().total;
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
            .requestPower(joint, next, false, Phase.ALL, null)) return false;
        run = next;
        phase = Phase.ALL;
        local = false;
        return true;
    }

    private boolean project() {
        if (!clear()) return false;
        CampusFeed selected = run;
        Phase start = phase;
        boolean second = run.focusEast;
        int scope = local ? run.sector() : -1;
        return host.passage()
            .requestPower(
                joint,
                selected,
                local,
                start,
                () -> host.open() && open()
                    && run == selected
                    && phase == start
                    && selected.focusEast == second
                    && (local ? selected.sector() : -1) == scope);
    }

    private boolean sector() {
        if (!clear() || run.sheet().total.needed[0] == 0) return false;
        if (local && !run.nextSector()) return false;
        local = true;
        phase = Phase.ALL;
        return true;
    }

    private boolean switchRun() {
        if (!quoted()) return false;
        run.focusFirst(!run.focusEast);
        local = false;
        phase = Phase.ALL;
        return true;
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier summary, BooleanSupplier back) {
        this.host = host;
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
            this::open);
        host.viewButton(panel, 206, 94, 96, () -> JointView.label("total") + " >", this::idle, back, this::open);
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> I18n.format(Phase.SUPPLY.key) + (run.focusEast ^ run.swap ? " Z>X" : " X>Z"),
            this::quoted,
            this::bend,
            this::open);
        host.viewButton(panel, 206, 134, 96, () -> model("spanRefresh"), this::idle, this::request, this::open);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> model("sectionShow"),
            () -> clear() && host.passage()
                .canPower(joint, run) && (!local || run.sectorNeed() > 0),
            this::project,
            this::open,
            () -> true);
        host.viewButton(panel, 6, 174, 96, () -> model("floorAll"), () -> local || phase != Phase.ALL, () -> {
            local = false;
            phase = Phase.ALL;
            return true;
        }, this::clear);
        host.viewButton(
            panel,
            104,
            174,
            98,
            () -> model("nextSector"),
            () -> run.sheet().total.needed[0] > 0 && (!local || run.sheet()
                .next(run.sector()) != run.step()),
            this::sector,
            this::clear);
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

    void draw() {
        String route = (run.shaft.east ? "F6 " : "D6 ") + (run.focusEast ? "B" : "A");
        Scada.text(
            route + "   Cu 1×   " + (local ? CampusPlan.label(run.sector()) : model("floorAll")),
            3,
            3,
            Scada.TEXT);
        Scada.text(Scada.fit(JointView.label("withPower"), 91), 204, 3, Scada.INCOMING);
        if (!quoted()) {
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
        Scada.text(Scada.fit(model("mvBranch"), 85), 3, 19, Scada.INCOMING);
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
        Scada.text(Scada.fit("128 V  ·  1 A   " + model("mvNoSource"), 192), 3, 179, Scada.WARN);
    }
}
