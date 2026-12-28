package com.gtie.forge;

import java.util.BitSet;
import java.util.function.BooleanSupplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusJoint.Report;
import com.gtie.forge.JointBatch.Axis;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A slice through the selected fault or placement, looking north. */
@SideOnly(Side.CLIENT)
final class JointView {

    private static final String[] STAGES = { "joint", "flight", "upper" };
    private static final Issue[] FILTERS = { Issue.SUPPORT, Issue.ANCHOR, Issue.STEP };
    private CampusModelView host;
    private CampusJoint joint;
    private final JointPowerView power = new JointPowerView();
    private CampusJointPin resumed;
    private JointBatch batch;
    private int cursor = -1;
    private String refused;
    private static final Cell[] PARTS = { Cell.PAVING, Cell.BRICK, Cell.QUARTZ, Cell.CYAN, Cell.GLASS, Cell.GLOW,
        Cell.STEPS_NORTH };
    private boolean eye, summary, restoring;
    private int heading;
    private JointScene scene;
    private GalleryRenderer renderer;

    static String label(String key) {
        return I18n.format("gtie.joint." + key);
    }

    private static String model(String key) {
        return I18n.format("gtie.model." + key);
    }

    static String problem(Point p) {
        return CampusDeckView.problem(p.conflict == Issue.CLEAR ? Issue.FLOOR : p.conflict);
    }

    static String target(Point p) {
        if (p.target == null) return label("support");
        if (p.target == Cell.AIR) return label("open");
        if (p.stair()) return label("step") + (p.target == Cell.STEPS_SOUTH ? " +Z" : " -Z");
        return I18n.format("gtie.plan." + WorkshopBay.key(p.target));
    }

    boolean open() {
        return joint != null;
    }

    boolean linked() {
        return open() && joint.linked();
    }

    private boolean separate() {
        return open() && !linked();
    }

    private boolean detail() {
        return open() && !power.open() && !summary && joint.lowerStop == null;
    }

    void close() {
        eye = false;
        heading = CampusWalk.EAST;
        scene = null;
        renderer = null;
        power.bind(null, null);
        joint = null;
        resumed = null;
        batch = null;
        refused = null;
    }

    private boolean idle() {
        return host.passage() != null && !host.passage()
            .busy();
    }

    boolean show(CampusSpan span, boolean whole) {
        return show(span, whole, false, -1);
    }

    CampusSpan pairedApproach() {
        return joint.partner >= 0 ? joint.approach : null;
    }

    boolean show(CampusSpan span, boolean whole, boolean through, int partner) {
        if (!idle()) return false;
        CampusJoint next = CampusJoint.design(span, whole, through, partner);
        if (next == null && whole && through) next = CampusJoint.design(span, false, true, partner);
        if (next == null) {
            refused = span != null && whole && CampusJoint.design(span, false) != null ? "limit" : "unavailable";
            return false;
        }
        return resume(next, null);
    }

    boolean resume(CampusJoint next, CampusJointPin pin) {
        if (!idle()) return false;
        CampusPassageSync sync = host.passage();
        if (!(pin == null ? sync.requestJoint(next, -1, null) : sync.resumeJoint(next, pin))) return false;
        power.bind(next, sync.lastRoute());
        return select(next, pin);
    }

    boolean resumePower(CampusJoint next, CampusPowerPin saved) {
        if (!idle()) return false;
        power.bind(next, saved.trace);
        if (power.restore(saved)) return select(next, null);
        power.bind(null, null);
        return false;
    }

    private boolean select(CampusJoint next, CampusJointPin pin) {
        restoring = next.linked() && pin != null;
        summary = next.linked() && !restoring;
        resumed = pin;
        batch = null;
        if (joint == null) heading = next.span.side == 0 ? CampusWalk.EAST : CampusWalk.WEST;
        scene = null;
        renderer = null;
        joint = next;
        refused = null;
        cursor = -1;
        return true;
    }

    private boolean change(int side, Finish finish) {
        return show(CampusSpan.design(joint.span.journey, side, finish), joint.whole, joint.through, joint.partner);
    }

    String message() {
        return refused == null ? null : label(refused);
    }

    private BitSet actions() {
        return batch == null ? joint.report.actions() : batch.gaps;
    }

    private boolean canGroup() {
        return detail() && joint.report != null && joint.report.faults.isEmpty() && !joint.report.gaps.isEmpty();
    }

    static String batchName(JointBatch batch) {
        if (batch.axis == Axis.PHASE) return label(batch.key == 0 ? "lower" : batch.key == 1 ? "flight" : "upper");
        return batch.axis == Axis.LAYER ? "Y " + batch.key : CampusPlan.label(batch.key);
    }

    private boolean group(Axis axis) {
        int at = focus();
        JointBatch next = JointBatch.select(joint, at, axis, batch);
        if (next == null) return false;
        batch = next;
        cursor = batch.gaps.get(at) ? at : batch.gaps.nextSetBit(0);
        refused = null;
        return true;
    }

    private boolean jump(int phase) {
        int at = joint.report.first(phase);
        JointBatch next = JointBatch.select(joint, at, Axis.PHASE, null);
        if (next == null) return false;
        batch = next;
        cursor = at;
        summary = eye = false;
        return true;
    }

    private int need(Cell type) {
        return batch == null ? joint.report.need(type) : batch.need(type);
    }

    private int find(int direction, Issue type) {
        if (!idle() || joint.report == null) return -1;
        BitSet actions = actions();
        int start = focus();
        if (start < 0) return -1;
        int i = start;
        do {
            if (direction > 0) {
                i = actions.nextSetBit(i + 1);
                if (i < 0) i = actions.nextSetBit(0);
            } else {
                i = actions.previousSetBit(i - 1);
                if (i < 0) i = actions.length() - 1;
            }
            if (type == null || joint.checks.get(i).conflict == type) return i;
        } while (i != start);
        return -1;
    }

    private int focus() {
        if (!idle() || joint.report == null) return -1;
        if (restoring) {
            restoring = false;
            cursor = resumed.next(joint);
            if (joint.report.faults.isEmpty()) {
                batch = JointBatch.select(joint, cursor, Axis.PHASE, null);
                // A finished stage has no successor in another stage. Let the player choose.
                if (batch == null) summary = true;
            }
        }
        if (cursor >= 0) return cursor;
        if (resumed != null && !linked()) return resumed.next(joint);
        return actions().nextSetBit(0);
    }

    private boolean move(int direction, Issue type) {
        int i = find(direction, type);
        if (i < 0) return false;
        refused = null;
        cursor = i;
        return true;
    }

    private String pinLabel() {
        CampusJointPin saved = host.passage() == null ? null
            : linked() ? host.passage()
                .lastLink()
                : host.passage()
                    .lastJoint();
        if (saved == null) return "pin";
        int i = focus();
        return i >= 0 && saved.index(joint) == i
            && (!linked() || saved.wall.pavingIndex(joint.approach) == joint.returnPad) ? "saved" : "replace";
    }

    private boolean canSave() {
        return refused == null && host.passage() != null
            && host.passage()
                .canLocate(joint)
            && focus() >= 0
            && !"saved".equals(pinLabel());
    }

    private boolean save() {
        if (!canSave()) return false;
        cursor = focus();
        return host.passage()
            .requestJoint(joint, cursor, null);
    }

    private boolean project() {
        CampusJoint selected = joint;
        int start = focus();
        JointBatch selection = batch;
        return refused == null && start >= 0
            && host.passage()
                .projectJoint(
                    selected,
                    start,
                    selection,
                    () -> joint == selected && batch == selection && host.open() && focus() == start);
    }

    void attach(CampusModelView host, ModularPanel panel, BooleanSupplier back,
        java.util.function.Predicate<CampusJoint> continueWalk) {
        this.host = host;
        power.attach(host, panel, () -> summary, () -> resume(joint, null));
        host.viewButton(panel, 206, 94, 96, () -> label(pinLabel()), this::canSave, this::save, this::separate);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> summary ? label("details") + " >" : label("total"),
            () -> idle() && joint.report != null,
            () -> {
                summary = !summary;
                return true;
            },
            () -> linked() && !power.open(),
            () -> summary);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> label(pinLabel()),
            this::canSave,
            this::save,
            () -> linked() && detail());
        host.viewButton(panel, 206, 174, 96, () -> label("back"), this::idle, back, this::linked);
        for (int n = 0; n < STAGES.length; n++) {
            int phase = n;
            host.viewButton(
                panel,
                n == 0 ? 6 : n == 1 ? 104 : 206,
                154,
                n == 1 ? 98 : 96,
                () -> label(STAGES[phase]) + "  " + joint.report.count(phase) + " >",
                () -> idle() && joint.report.first(phase) >= 0,
                () -> jump(phase),
                () -> linked() && !power.open() && summary && joint.report != null && joint.report.faults.isEmpty());
        }
        host.viewButton(panel, 87, 2, 49, () -> model("outside"), this::idle, back, this::open);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> I18n.format("gtie.plan." + joint.span.finish.key) + " >",
            this::idle,
            () -> change(joint.span.side, joint.span.finish.next()),
            this::separate);
        host.viewButton(
            panel,
            206,
            134,
            96,
            () -> model("spanRefresh"),
            this::idle,
            () -> linked() ? resume(
                joint,
                host.passage()
                    .lastLink() == resumed ? resumed : null)
                : show(joint.span, joint.whole, joint.through, joint.partner),
            () -> open() && !power.open());
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> joint.span.side == 0 ? "F6 >" : "D6 >",
            this::idle,
            () -> change(1 - joint.span.side, joint.span.finish),
            this::separate);
        host.viewButton(
            panel,
            206,
            174,
            96,
            () -> label(
                joint.through ? joint.whole ? "full" : joint.separateStreet ? "upper" : "second"
                    : joint.whole ? "local" : "full")
                + " >",
            this::idle,
            () -> joint.through && !joint.whole ? continueWalk.test(joint)
                : show(joint.span, joint.through || !joint.whole),
            this::separate);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> joint.report != null && !joint.report.faults.isEmpty() ? label("locate") : model("sectionShow"),
            () -> refused == null && host.passage() != null
                && host.passage()
                    .canLocate(joint),
            this::project,
            this::detail,
            () -> true);
        host.viewButton(panel, 72, 174, 64, () -> model(eye ? "slice" : "eyeView"), () -> focus() >= 0, () -> {
            if (focus() < 0) return false;
            eye = !eye;
            return true;
        }, this::detail);
        for (int d : new int[] { -1, 1 }) host.viewButton(
            panel,
            d < 0 ? 6 : 138,
            174,
            64,
            () -> label(d < 0 ? "prev" : "next"),
            () -> find(d, null) >= 0 && actions().cardinality() > 1,
            () -> move(d, null),
            this::detail);
        host.viewButton(panel, 6, 193, 34, () -> label("all"), () -> idle() && batch != null, () -> {
            batch = null;
            return true;
        }, this::canGroup);
        host.viewButton(
            panel,
            6,
            154,
            196,
            () -> label("phase") + (batch != null && batch.axis == Axis.PHASE ? "   " + batchName(batch) : "") + " >",
            this::idle,
            () -> group(Axis.PHASE),
            this::canGroup);
        for (boolean layer : new boolean[] { true, false }) host.viewButton(
            panel,
            layer ? 42 : 93,
            193,
            layer ? 49 : 43,
            () -> (batch != null && batch.axis == (layer ? Axis.LAYER : Axis.SECTOR) ? batchName(batch)
                : label(layer ? "layer" : "sector")) + " >",
            this::idle,
            () -> group(layer ? Axis.LAYER : Axis.SECTOR),
            this::canGroup);
        for (int n = 0; n < FILTERS.length; n++) {
            Issue type = FILTERS[n];
            host.viewButton(
                panel,
                6 + 66 * n,
                193,
                64,
                () -> label(
                    type.name()
                        .toLowerCase(java.util.Locale.ROOT)),
                () -> find(1, type) >= 0,
                () -> move(1, type),
                () -> detail() && (type == Issue.STEP || !canGroup()));
        }
    }

    private int left(int i) {
        return joint.checks.get(i).pos.x - 8;
    }

    private int north(int i) {
        return joint.checks.get(i).pos.z - 6;
    }

    boolean pick(double x, double y) {
        if (summary || power.open()) return false;
        int i = focus();
        if (eye) {
            if (i < 0 || x < 0 || x >= 196 || y < 15 || y >= 97) return false;
            heading = (heading + 1) % 4;
            return true;
        }
        if (i < 0 || x < 4 || x >= 106 || y < 16 || y >= 94) return false;
        int u = left(i) + ((int) x - 4) / 6, v = north(i) + ((int) y - 16) / 6;
        BitSet set = actions();
        for (int k = set.nextSetBit(0); k >= 0; k = set.nextSetBit(k + 1)) {
            Pos p = joint.checks.get(k).pos;
            if (p.x == u && p.z == v && p.y == joint.checks.get(i).pos.y) {
                cursor = k;
                refused = null;
                return true;
            }
        }
        return false;
    }

    private void preview(int i, Report report) {
        if (scene == null || scene.index != i || scene.heading != heading) {
            scene = new JointScene(joint, i, heading);
            renderer = new GalleryRenderer(scene);
        }
        renderer.render(scene.x, scene.z, heading);
        GuiDraw.drawRect(0, 0, 196, 15, Scada.CANVAS);
        GuiDraw.drawRect(0, 97, 196, 57, Scada.CANVAS);
        String compass = model(GalleryView.DIRECTIONS[heading]);
        String caption = model("preview") + "   " + compass + "   " + label("turn");
        GuiDraw.drawRect(0, 15, 196, 12, Scada.CANVAS);
        Scada.text(Scada.fit(caption, 188), 4, 17, Scada.TEXT);
        Pos at = joint.checks.get(i).pos;
        String sector = CampusPlan.label(joint.span.journey.street.layout.plan.sector(at.x, at.z));
        String count = sector + "   "
            + (actions().get(0, i)
                .cardinality() + 1)
            + "/"
            + actions().cardinality();
        GuiDraw.drawRect(0, 85, Scada.width(count) + 8, 12, Scada.CANVAS);
        Scada.text(count, 4, 87, report.faults.isEmpty() ? Scada.ACTION : Scada.BLOCKED);
    }

    private void slice(int i, Report report) {
        Pos at = joint.checks.get(i).pos;
        int west = left(i), north = north(i);
        GuiDraw.drawRect(3, 15, 104, 80, Scada.CANVAS);
        for (int k = 0; k < joint.checks.size(); k++) {
            Point check = joint.checks.get(k);
            Pos p = check.pos;
            if (p.y != at.y || p.x < west || p.z < north || p.x >= west + 17 || p.z >= north + 13) continue;
            if (batch != null && report.gaps.get(k) && !batch.gaps.get(k)) continue;
            if (check.target == Cell.AIR && !report.faults.get(k)) continue;
            int x = 4 + 6 * (p.x - west), z = 16 + 6 * (p.z - north);
            int tint = report.faults.get(k) ? Scada.BLOCKED : report.gaps.get(k) ? Scada.ACTION : Scada.GOOD;
            if (k == i) GuiDraw.drawRect(x - 1, z - 1, 7, 7, Scada.TEXT);
            GuiDraw.drawRect(x, z, 5, 5, tint);
            if (check.stair())
                GuiDraw.drawRect(x + 1, z + (check.target == Cell.STEPS_SOUTH ? 3 : 1), 3, 1, Scada.CANVAS);
        }
        CampusPlan plan = joint.span.journey.street.layout.plan;
        Scada.text(CampusPlan.label(plan.sector(at.x, at.z)) + "    Y " + at.y, 112, 18, Scada.TEXT);
        Scada.text(label("joint") + " " + report.seamDone + "/" + joint.seam, 112, 35, Scada.INCOMING);
        boolean trouble = !report.faults.isEmpty();
        Scada.text(label(trouble ? "faults" : "gaps"), 112, 55, trouble ? Scada.BLOCKED : Scada.ACTION);
        Scada.text(
            (actions().get(0, i)
                .cardinality() + 1) + " / " + actions().cardinality(),
            112,
            71,
            Scada.TEXT);
    }

    private void amount(String key, int value, int y) {
        Scada.text(Scada.fit(key, 62), 204, y, Scada.TEXT);
        Scada.alignRight(Integer.toString(value), 293, y, Scada.ACTION);
    }

    private void summary(Report r, int i) {
        CampusRim.Totals before = r.before;
        boolean blocked = !r.faults.isEmpty();
        amount(label("before"), before.missing, 16);
        if (blocked) {
            amount(label("faults"), r.faults.cardinality(), 29);
            Scada.text(model("feedCost") + "   —", 204, 45, Scada.WARN);
        } else {
            amount(label("link"), r.gaps.cardinality(), 28);
            GuiDraw.drawRect(204, 39, 88, 1, Scada.RULE);
            amount(model("feedCost"), r.remaining(), 43);
            amount(model("spanKept"), before.total - before.missing + r.installed, 55);
        }
        GuiDraw.drawRect(2, 15, 192, 81, Scada.CANVAS);
        if (blocked) {
            Point p = joint.checks.get(i);
            Scada.text(Scada.fit(label("hold"), 182), 6, 20, Scada.WARN);
            Scada.text(Scada.fit(problem(p), 182), 6, 39, Scada.BLOCKED);
            Scada.text(Scada.fit("X " + p.pos.x + "   Y " + p.pos.y + "   Z " + p.pos.z, 182), 6, 54, Scada.TEXT);
            Scada.text(Scada.fit(target(p), 182), 6, 70, Scada.INCOMING);
        } else {
            int y = 18;
            if (r.remaining() == 0) Scada.text(Scada.fit(model("spanDone"), 180), 6, y, Scada.GOOD);
            for (Cell part : PARTS) {
                boolean step = part == Cell.STEPS_NORTH;
                int needed = r.combined(part) + (step ? r.combined(Cell.STEPS_SOUTH) : 0);
                if (needed == 0) continue;
                String name = step ? label("steps") : I18n.format("gtie.plan." + WorkshopBay.key(part));
                Scada.text(Scada.fit(name, 145), 6, y, Scada.INCOMING);
                Scada.alignRight(Integer.toString(needed), 189, y, Scada.TEXT);
                y += 11;
            }
        }
        Scada.text(Scada.fit(label("landing"), 188), 4, 99, Scada.INCOMING);
        Scada.text(Scada.fit(label("excludes"), 188), 4, 110, Scada.WARN);
        Scada.text(Scada.fit(power.message() == null ? label("scopeAll") : power.message(), 188), 4, 122, Scada.MUTED);
    }

    private void lowerStop(CampusSpan span, CampusSpan.Bill stop) {
        CampusSpan.Pad pad = span.pads.get(stop.stop);
        CampusRim owner = span.rim.group.owner(stop.stop);
        Pos at = pad.at(stop.height);
        String issue = owner != null ? "rimBlocked" : stop.height == 0 ? "floorGap" : "airBlocked";
        Scada.text(model("runBill") + "  —", 204, 19, Scada.MUTED);
        // North up. Only design positions on this slice are drawn. Empty pixels give no world information.
        GuiDraw.drawRect(4, 18, 97, 97, Scada.CANVAS);
        for (int i = 0; i <= 16; i += 4) {
            GuiDraw.drawRect(4 + 6 * i, 18, 1, 97, Scada.RULE);
            GuiDraw.drawRect(4, 18 + 6 * i, 97, 1, Scada.RULE);
        }
        for (CampusSpan.Pad p : span.pads) {
            if (p.sector == pad.sector && p.pos.y == pad.pos.y)
                GuiDraw.drawRect(5 + 6 * (p.pos.x & 15), 19 + 6 * (p.pos.z & 15), 5, 5, Scada.MUTED);
        }
        int x = 4 + 6 * (at.x & 15), z = 18 + 6 * (at.z & 15);
        GuiDraw.drawRect(x - 1, z - 1, 9, 9, Scada.CANVAS);
        GuiDraw.drawRect(x, z, 7, 7, Scada.BLOCKED);
        Scada.text(Scada.fit(model(issue), 88), 107, 21, Scada.BLOCKED);
        Scada.text(
            CampusPlan.label(pad.sector) + (owner == null ? "" : "  " + model("hall") + " " + owner.room.number),
            107,
            36,
            Scada.INCOMING);
        Scada.text("X " + at.x, 107, 55, Scada.TEXT);
        Scada.text("Y " + at.y, 107, 68, Scada.TEXT);
        Scada.text("Z " + at.z, 107, 81, Scada.TEXT);
        Scada.text(Scada.fit(model("roomRetry"), 188), 4, 122, Scada.WARN);
    }

    void draw() {
        if (power.open()) {
            power.draw();
            return;
        }
        CampusSpan span = joint.span;
        int i = focus();
        if (!summary && eye && i >= 0) preview(i, joint.report);
        String side = span.side == 0 ? "D6" : "F6";
        Scada
            .text(
                Scada
                    .fit(
                        side + "  "
                            + (linked() ? model("wallShort") + " " + SpanView.halls(joint.approach)
                                : joint.partner < 0 ? label(
                                    joint.through ? joint.whole ? "through" : "first" : joint.whole ? "full" : "local")
                                    : model(CampusFork.connected(joint.partner) ? "linkShort" : "hall") + " "
                                        + joint.approach.pair.numbers(joint.approach)
                                        + (joint.separateStreet ? joint.whole ? "  2/2" : "  2/3"
                                            : joint.whole ? "" : "  1/2"))
                            + "   "
                            + joint.flight.bottom.y
                            + " > "
                            + joint.flight.top.y,
                        188),
                4,
                4,
                Scada.TEXT);
        Scada
            .text(
                Scada
                    .fit(
                        summary ? label("total")
                            : batch != null && joint.report != null
                                ? batch.axis == Axis.PHASE ? batchName(batch) : label("batch") + " " + batchName(batch)
                                : model(
                                    span.journey.destination == CampusJourney.GREENHOUSE ? "greenhouse" : "foundry"),
                        90),
                204,
                4,
                Scada.TEXT);
        Report r = joint.report;
        if (idle() && joint.lowerStop != null) {
            lowerStop(joint.approach, joint.lowerStop);
            return;
        }
        if (!idle() || r == null) {
            Scada.text(Scada.fit(model(idle() ? "roomRetry" : "checkWait"), 188), 4, 45, Scada.WARN);
            return;
        }
        if (summary) {
            summary(r, i);
            return;
        }
        boolean faults = !r.faults.isEmpty();
        if (!faults) {
            amount(model("spanKept"), batch == null ? r.installed : batch.installed, 14);
            amount(I18n.format("gtie.plan." + span.finish.key), need(span.finish.cell), 24);
            amount(label("steps"), need(Cell.STEPS_NORTH) + need(Cell.STEPS_SOUTH), 34);
            amount(I18n.format("gtie.plan.glass"), need(Cell.GLASS), 44);
            amount(I18n.format("gtie.plan.cyan"), need(Cell.CYAN), 54);
            amount(I18n.format("gtie.plan.glow"), need(Cell.GLOW), 64);
        } else {
            Scada.text(model("runBill") + "  —", 204, 19, Scada.WARN);
            for (int n = 0; n < FILTERS.length; n++) {
                int count = 0;
                for (int k = r.faults.nextSetBit(0); k >= 0; k = r.faults.nextSetBit(k + 1))
                    if (joint.checks.get(k).conflict == FILTERS[n]) count++;
                amount(
                    label(
                        FILTERS[n].name()
                            .toLowerCase(java.util.Locale.ROOT)),
                    count,
                    34 + n * 12);
            }
        }
        if (i >= 0) {
            if (!eye) slice(i, r);
            Point p = joint.checks.get(i);
            String status = faults ? problem(p) : label("place");
            Scada.text(Scada.fit(status, 188), 4, 97, faults ? Scada.WARN : Scada.TEXT);
            Scada.text(Scada.fit("X " + p.pos.x + "   Y " + p.pos.y + "   Z " + p.pos.z, 188), 4, 106, Scada.TEXT);
            Scada.text(Scada.fit(target(p), 188), 4, 115, Scada.INCOMING);
        } else Scada.text(model("spanDone"), 4, 48, Scada.GOOD);
        Scada
            .text(
                Scada
                    .fit(
                        refused != null ? message()
                            : batch != null ? label("subset")
                                : resumed != null && cursor < 0 && i >= 0 && i != resumed.index(joint)
                                    ? label("advanced")
                                    : linked() ? label("scope")
                                        : joint.separateStreet ? model("pairLanding")
                                            : label(
                                                joint.through ? joint.whole ? "routeScope" : "firstScope" : "scope"),
                        188),
                4,
                124,
                refused == null ? Scada.MUTED : Scada.WARN);
    }
}
