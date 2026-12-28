package com.gtie.forge;

import java.util.Arrays;
import java.util.function.BiPredicate;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFork.Branch;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusSpan.Bill;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Select a sector or a single gap on the street or gallery. Returning keeps the same journey and view. */
@SideOnly(Side.CLIENT)
final class SpanView {

    private static final Branch[] ROWS = { Branch.FIRST, Branch.COMMON, Branch.SECOND, Branch.THIRD };
    private static final Branch[] TWO = { Branch.ALL, Branch.SECOND, Branch.COMMON, Branch.FIRST, Branch.BEFORE };
    private static final Branch[] THREE = { Branch.ALL, Branch.THIRD, Branch.FIRST_SECOND, Branch.SECOND,
        Branch.FIRST_THIRD, Branch.COMMON, Branch.FIRST, Branch.SECOND_THIRD, Branch.BEFORE };
    private static final Branch[] LINKS = { Branch.ROAD, Branch.OVERLAP, Branch.LINK };
    private static final Branch[] JOINED = { Branch.ALL, Branch.LINK, Branch.OVERLAP, Branch.ROAD, Branch.BEFORE };
    private final Cell[] materials = { Cell.PAVING, Cell.CYAN, Cell.GLOW, Cell.PAVING };
    private final JointView joint = new JointView();
    private CampusModelView host;
    private CampusSpan span;
    private Part candidate, extraDoor;
    private String refusal;
    private int returnPartner = -1;
    private boolean third, detail;
    private ServiceScene scene;
    private GalleryRenderer preview;
    private int scope, cursor, left, top, scale, west, north;

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    boolean open() {
        return span != null;
    }

    private boolean controls() {
        return open() && !joint.open();
    }

    boolean close() {
        joint.close();
        hidePreview();
        span = null;
        return true;
    }

    boolean show(CampusJourney journey, int side) {
        return show(journey, side, false);
    }

    boolean show(CampusJourney journey, int side, boolean lower) {
        CampusSpan next = CampusSpan.design(journey, side, PlatformDraft.Finish.COBBLE, lower);
        if (next == null || !idle()
            || !host.passage()
                .requestSpan(next, -1, -1, null))
            return false;
        return select(next);
    }

    boolean resume(CampusJoint next, CampusJointPin pin) {
        return joint.resume(next, pin) && select(next.span);
    }

    private boolean select(CampusSpan next) {
        hidePreview();
        span = next;
        returnPartner = -1;
        third = false;
        refusal = null;
        candidate = null;
        extraDoor = null;
        if (span.lower && !triple() && !joined()) candidate = nextDoor(partner(), -1);
        if (span.pair != null && !joined())
            extraDoor = nextDoor(triple() ? CampusFork.key(span.pair.third.street.approach.room) : -1, secondKey());
        scope = cursor = -1;
        frame(false);
        return true;
    }

    private boolean joined() {
        return span.pair != null && span.pair.joined();
    }

    private boolean visible(int i) {
        return !detail || span.pair.branch(i) != Branch.ROAD;
    }

    // Fit just the crossing for tile selection. The bill and validation still cover the full street.
    private void frame(boolean zoom) {
        detail = zoom;
        int east = Integer.MIN_VALUE, south = Integer.MIN_VALUE;
        west = north = Integer.MAX_VALUE;
        for (int i = 0; i < span.pads.size(); i++) {
            if (!visible(i)) continue;
            Pad pad = span.pads.get(i);
            west = Math.min(west, pad.pos.x);
            north = Math.min(north, pad.pos.z);
            east = Math.max(east, pad.pos.x);
            south = Math.max(south, pad.pos.z);
        }
        int w = east - west + 1, h = south - north + 1;
        scale = Math.min((detail ? 116 : 182) / w, 72 / h);
        left = ((detail ? 262 : 196) - w * scale) / 2;
        top = 55 - h * scale / 2;
    }

    private int partner() {
        return span.pair == null ? -1 : span.pair.address();
    }

    private boolean triple() {
        return span.pair != null && span.pair.third != null;
    }

    private int secondKey() {
        return CampusFork.key(span.pair.other.street.approach.room);
    }

    private Part nextDoor(int after, int skip) {
        for (int i = after + 1; i < CampusFork.DOORS; i++) {
            if (i == skip) continue;
            Part door = CampusFork.door(span.journey, i);
            if (door != null) return door;
        }
        return null;
    }

    private boolean extend() {
        int key = extraDoor == null ? -1 : CampusFork.key(extraDoor);
        int address = key < 0 ? secondKey() : CampusFork.pack(secondKey(), key);
        CampusSpan next = CampusFork.design(span.journey, span.side, span.finish, address);
        if (next == null) extraDoor = nextDoor(key, secondKey());
        return quote(next);
    }

    private boolean quote(CampusSpan next) {
        if (next == null) {
            refusal = label("pairBlocked");
            return false;
        }
        return idle() && host.passage()
            .requestSpan(next, -1, -1, null) && select(next);
    }

    private boolean combine() {
        if (triple()) return quote(
            CampusFork
                .design(span.journey, span.side, span.finish, CampusFork.key(span.pair.third.street.approach.room)));
        if (candidate == null) return quote(CampusSpan.design(span.journey, span.side, span.finish, true));
        int key = CampusFork.key(candidate);
        CampusSpan next = CampusFork.design(span.journey, span.side, span.finish, key);
        if (next == null) {
            candidate = nextDoor(key, -1);
            if (candidate == null && span.pair == null) candidate = nextDoor(-1, -1);
        }
        return quote(next);
    }

    static String branchName(Branch branch, int first, int second, int third, boolean joined) {
        if (joined) {
            if (branch == Branch.ALL) return label("linkAll");
            if (branch == Branch.ROAD) return label("linkRoad");
            if (branch == Branch.LINK) return label("linkOnly");
            if (branch == Branch.OVERLAP) return label("linkShared");
            if (branch == Branch.CROSSING) return label("linkFirst");
            if (branch == Branch.STREET) return label("roadFirst");
        }
        if (branch.deferred != null) return label("streetBase") + " "
            + (branch.deferred == Branch.FIRST ? second : first)
            + "+"
            + (branch.deferred == Branch.THIRD ? second : third);
        if (branch == Branch.THIRD) return label("pairOnly") + " " + third;
        if (branch == Branch.BEFORE) return label("pairBefore");
        if (branch == Branch.ALL) return label(third >= 0 ? "tripleAll" : "pairAll");
        if (branch == Branch.COMMON) return label("pairCommon");
        return label("pairOnly") + " " + (branch == Branch.FIRST ? first : second);
    }

    private int first() {
        return span.journey.street.approach.room.number;
    }

    private int second() {
        return span.pair.other.street.approach.room.number;
    }

    private boolean cycleBranch() {
        Branch[] order = joined() ? JOINED : triple() ? THREE : TWO;
        int index = Arrays.asList(order)
            .indexOf(span.branch);
        if (span.branch == Branch.CROSSING) return change(Branch.ROAD);
        if (span.branch == Branch.STREET) return change(Branch.LINK);
        return change(order[(index + 1) % order.length]);
    }

    private boolean atCrossing() {
        int i = focus();
        return joined() && clear() && i >= 0 && span.pair.branch(i) != Branch.ROAD;
    }

    private void hidePreview() {
        scene = null;
        preview = null;
    }

    private boolean change(Branch next) {
        hidePreview();
        span.branch = span.branch == next ? Branch.ALL : next;
        refusal = null;
        return select(-1);
    }

    private boolean nextSector() {
        int at = span.sectors.indexOf(scope);
        for (int n = 0; n < span.sectors.size(); n++) {
            int sector = span.sectors.get((++at) % span.sectors.size());
            for (int i = 0; i < span.pads.size(); i++) if (span.includes(i, sector)) return select(sector);
        }
        return false;
    }

    private boolean idle() {
        return host.passage() != null && !host.passage()
            .busy();
    }

    private boolean clear() {
        return idle() && span.bill != null && span.bill.state == State.CLEAR;
    }

    private int focus() {
        Bill bill = span.bill;
        if (bill == null) return -1;
        if (bill.state != State.CLEAR) return bill.stop;
        return cursor < 0 ? span.next(scope, -1) : cursor;
    }

    private boolean select(int sector) {
        scope = sector;
        cursor = span.next(sector, -1);
        return true;
    }

    private boolean project() {
        CampusSpan selected = span;
        int sector = scope, start = focus();
        Branch branch = span.branch;
        return clear() && host.passage()
            .requestSpan(
                selected,
                sector,
                start,
                () -> span == selected && span.branch == branch
                    && scope == sector
                    && focus() == start
                    && host.open()
                    && host.passage() != null);
    }

    void attach(CampusModelView host, ModularPanel panel, BiPredicate<CampusSpan, Integer> jump) {
        this.host = host;
        joint.attach(host, panel, () -> {
            CampusSpan paired = joint.pairedApproach();
            if (paired != null) {
                if (!quote(paired)) return false;
                joint.close();
                return true;
            }
            if (!idle() || !host.passage()
                .requestSpan(span, -1, -1, null)) return false;
            joint.close();
            cursor = -1;
            return true;
        }, route -> {
            CampusSpan source = route.span;
            CampusSpan tail = CampusSpan.design(source.journey, source.side, source.finish, false, true);
            if (tail == null || !idle()
                || !host.passage()
                    .requestSpan(tail, -1, -1, null))
                return false;
            joint.close();
            select(tail);
            returnPartner = route.partner;
            third = route.separateStreet;
            return true;
        });
        host.viewButton(
            panel,
            240,
            94,
            62,
            () -> (joined() ? "- " : "+ ") + label("linkToggle"),
            this::idle,
            () -> quote(CampusFork.design(span.journey, span.side, span.finish, partner() ^ CampusFork.CONNECTION)),
            () -> controls() && span.pair != null
                && (joined() || CampusFork
                    .valid(CampusFork.key(span.journey.street.approach.room), partner() | CampusFork.CONNECTION)));
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> label("linkFirst"),
            this::clear,
            () -> change(Branch.CROSSING),
            () -> controls() && joined());
        host.viewButton(
            panel,
            6,
            154,
            96,
            () -> label("roadFirst"),
            this::clear,
            () -> change(Branch.STREET),
            () -> controls() && joined());
        host.viewButton(
            panel,
            6,
            154,
            96,
            () -> candidate != null
                ? (span.pair == null ? "+ " + label("hall") + " " + candidate.number + " >"
                    : label("hall") + " " + second() + " > " + candidate.number)
                : span.pair == null ? label("pairPin") : "- " + label("hall") + " " + second(),
            () -> idle() && (candidate != null || span.pair != null),
            this::combine,
            () -> controls() && span.lower && !joined());
        host.viewButton(
            panel,
            104,
            154,
            98,
            () -> branchName(span.branch, first(), second(), span.pair.thirdNumber(), joined()) + " >",
            this::clear,
            this::cycleBranch,
            () -> controls() && span.pair != null);
        host.viewButton(
            panel,
            206,
            74,
            96,
            () -> extraDoor == null ? "- " + label("hall") + " " + span.pair.thirdNumber()
                : !triple() ? "+ " + label("hall") + " " + extraDoor.number
                    : label("hall") + " " + span.pair.thirdNumber() + " > " + extraDoor.number,
            this::idle,
            this::extend,
            () -> controls() && span.pair != null && !joined() && (extraDoor != null || triple()));
        host.viewButton(panel, 87, 2, 49, () -> label("outside"), () -> true, this::close, this::controls);
        host.viewButton(
            panel,
            206,
            94,
            32,
            () -> span.side == 0 ? "F6 >" : "D6 >",
            this::idle,
            () -> quote(CampusFork.design(span.journey, 1 - span.side, span.finish, partner())),
            () -> controls() && span.pair != null);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> JointView.label(span.lower ? "upper" : "lower") + " >",
            this::idle,
            () -> {
                if (returnPartner >= 0)
                    return quote(CampusFork.design(span.journey, span.side, span.finish, returnPartner));
                return quote(CampusSpan.design(span.journey, span.side, span.finish, !span.lower));
            },
            () -> controls() && span.pair == null);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> I18n.format("gtie.plan." + span.finish.key) + " >",
            this::idle,
            () -> {
                if (!idle()) return false;
                if (span.pair != null)
                    return quote(CampusFork.design(span.journey, span.side, span.finish.next(), partner()));
                CampusSpan changed = CampusSpan
                    .design(span.journey, span.side, span.finish.next(), span.lower, span.tail);
                if (changed == null || !host.passage()
                    .requestSpan(changed, -1, -1, null)) return false;
                span = changed;
                cursor = -1;
                return true;
            },
            this::controls);
        host.viewButton(panel, 206, 134, 96, () -> label("spanRefresh"), this::idle, () -> {
            if (!idle() || !host.passage()
                .requestSpan(span, -1, -1, null)) return false;
            refusal = null;
            cursor = -1;
            return true;
        }, this::controls);
        host.viewButton(
            panel,
            206,
            154,
            96,
            () -> label("floorAll"),
            () -> clear() && scope >= 0,
            () -> select(-1),
            this::controls);
        host.viewButton(panel, 206, 174, 96, () -> label("nextSector"), this::clear, this::nextSector, this::controls);
        host.viewButton(
            panel,
            206,
            193,
            96,
            () -> label("sectionShow"),
            () -> clear() && host.passage()
                .canGuide(span, scope),
            this::project,
            this::controls,
            () -> true);
        host.viewButton(
            panel,
            6,
            174,
            96,
            () -> label("firstWork"),
            () -> clear() && span.next(-1, -1) >= 0,
            () -> select(span.pads.get(span.next(-1, -1)).sector),
            this::controls);
        host.viewButton(panel, 104, 174, 98, () -> label("spanNext"), () -> clear() && focus() >= 0, () -> {
            cursor = span.next(scope, focus());
            return true;
        }, this::controls);
        host.viewButton(
            panel,
            104,
            193,
            98,
            () -> span.pair != null ? label("pairRoute") + " >"
                : JointView.label(span.tail ? third ? "joint" : "first" : span.lower ? "through" : "joint") + " >",
            this::idle,
            () -> span.lower || span.tail ? joint.show(
                CampusSpan.design(span.journey, span.side, span.finish),
                span.lower,
                true,
                span.tail ? returnPartner : partner()) : joint.show(span, false),
            this::controls);
        host.viewButton(
            panel,
            6,
            193,
            96,
            () -> label(preview == null ? "eyeView" : "pathMap"),
            () -> idle() && focus() >= 0 && (span.pads.get(focus()).step >= 0 || atCrossing()),
            () -> {
                if (preview != null) {
                    hidePreview();
                    return true;
                }
                if (atCrossing()) {
                    scene = new ServiceScene(span.journey.street);
                    preview = new GalleryRenderer(scene);
                    return true;
                }
                if (span.pads.get(focus()).step < 0) return false;
                if (!jump.test(span, focus())) return false;
                return close();
            },
            this::controls);
    }

    private int x(Pos pos) {
        return left + (pos.x - west) * scale;
    }

    private int z(Pos pos) {
        return top + (pos.z - north) * scale;
    }

    private boolean breakdown() {
        return span.pair != null && left >= 70;
    }

    private boolean fourRows() {
        return triple() && !joined();
    }

    private void summary(int[] remaining) {
        GuiDraw.drawRect(3, 20, 63, fourRows() ? 74 : 68, Scada.CANVAS);
        Scada.text(Scada.fit(label("feedCost"), 59), 6, 22, Scada.MUTED);
        for (int i = 0; i < (fourRows() ? 4 : 3); i++) {
            Branch group = joined() ? LINKS[i] : ROWS[i];
            int y = fourRows() ? 33 + i * 15 : 34 + i * 17;
            boolean selected = span.branch == group || span.branch.deferred != null && span.branch.deferred != group
                || span.branch == Branch.STREET && group != Branch.LINK
                || span.branch == Branch.CROSSING && group != Branch.ROAD;
            int rgb = selected ? Scada.ACTION : Scada.TEXT;
            String key = joined()
                ? label(group == Branch.ROAD ? "street" : group == Branch.OVERLAP ? "pairLink" : "linkShort")
                : group == Branch.COMMON ? label(fourRows() ? "tripleLink" : "pairLink")
                    : label("hall") + " "
                        + (group == Branch.FIRST ? first()
                            : group == Branch.SECOND ? second() : span.pair.thirdNumber());
            GuiDraw.drawRect(4, y, 61, fourRows() ? 14 : 16, selected ? Scada.RULE : Scada.SURFACE);
            Scada.text(Scada.fit(key, 37), 6, y + 4, rgb);
            Scada.alignRight(Integer.toString(remaining[group.ordinal()]), 63, y + 4, rgb);
        }
    }

    boolean pick(double x, double y) {
        if (joint.open()) return joint.pick(x, y);
        if (preview != null || !clear() || y < 14 || y > 95) return false;
        if (breakdown() && x >= 4 && x < 65 && (fourRows() ? y >= 33 && y < 93 : y >= 34 && y < 85)) {
            Branch clicked = (joined() ? LINKS : ROWS)[fourRows() ? (int) (y - 33) / 15 : (int) (y - 34) / 17];
            return change(clicked);
        }
        int hit = -1;
        double best = 25;
        for (int i = 0; i < span.pads.size(); i++) {
            Pos p = span.pads.get(i).pos;
            double dx = x - x(p) - scale * .5, dz = y - z(p) - scale * .5;
            double dist = dx * dx + dz * dz;
            if (dist < best && span.includes(i, -1)) {
                hit = i;
                best = dist;
            }
        }
        if (hit < 0) return false;
        select(span.pads.get(hit).sector);
        if (span.bill.missing(hit)) cursor = hit;
        return true;
    }

    private boolean free(int u, int v, int sector) {
        for (Pad pad : span.pads) {
            if (pad.sector != sector) continue;
            int a = x(pad.pos), b = z(pad.pos);
            if (a < u + 15 && b < v + 12 && a + scale > u - 2 && b + scale > v - 2) return false;
        }
        return true;
    }

    private static int color(Cell c) {
        return c == Cell.GLOW ? Scada.WARN : c == Cell.CYAN ? Scada.INCOMING : Scada.ACTION;
    }

    private void line(String key, int value, int y, int rgb) {
        Scada.text(Scada.fit(key, 62), 204, y, rgb);
        Scada.alignRight(Integer.toString(value), 292, y, Scada.TEXT);
    }

    void draw() {
        if (joint.open()) {
            joint.draw();
            return;
        }
        boolean ready = idle();
        Bill bill = span.bill;
        boolean clear = ready && bill != null && bill.state == State.CLEAR;
        if (preview != null && !atCrossing()) hidePreview();
        boolean zoom = clear && joined()
            && (span.branch == Branch.CROSSING || span.branch == Branch.LINK || span.branch == Branch.OVERLAP);
        if (zoom != detail) frame(zoom);
        CampusJourney journey = span.journey;
        String to = label(journey.destination == CampusJourney.GREENHOUSE ? "greenhouse" : "foundry");
        String side = span.side == 0 ? "D6" : "F6";
        String title = (span.tail ? third ? "3/3 " : "2/2 " : "")
            + (span.lower
                ? label("street") + " "
                    + first()
                    + (span.pair == null ? ""
                        : triple() ? "+" + second() + "+" + span.pair.thirdNumber() : " + " + second())
                    + " > "
                    + side
                : side + " > " + to)
            + " Y "
            + span.pads.get(0).pos.y;
        String name = scope < 0 ? label("floorAll") : CampusPlan.label(scope);
        if (span.pair != null) {
            Scada.text(Scada.fit(title, 184 - Scada.width(name)), 4, 4, Scada.TEXT);
            Scada.alignRight(name, 192, 4, Scada.INCOMING);
        } else {
            Scada.text(Scada.fit(title, 188), 4, 4, Scada.TEXT);
            Scada.text(name, 248 - Scada.width(name) / 2, 4, Scada.TEXT);
        }
        GuiDraw.drawRect(2, 15, 192, 81, Scada.CANVAS);
        int size = scale * 16;
        for (int sector : span.sectors) {
            CampusPlan plan = journey.street.layout.plan;
            int a = left + (plan.x(sector) - west) * scale, b = top + (plan.z(sector) - north) * scale;
            int x = Math.max(2, a), z = Math.max(15, b);
            int w = Math.min(194, a + size) - x, h = Math.min(96, b + size) - z;
            if (w < 2 || h < 2) continue;
            GuiDraw.drawRect(x, z, w - 1, h - 1, sector == scope ? Scada.RULE : Scada.SURFACE);
            if (w > 15 && h > 10) {
                // Put the sector name inside a free corner of the band, never on top of tiles.
                for (int k = 0; k < 4; k++) {
                    int u = k % 2 == 0 ? x + 2 : x + w - 15;
                    int v = k < 2 ? z + 1 : z + h - 11;
                    if (breakdown() && u < 66 || !free(u, v, sector)) continue;
                    Scada.text(CampusPlan.label(sector), u, v, Scada.MUTED);
                    break;
                }
            }
        }
        int total = 0, missing = 0, shared = 0, kept = 0, common = 0, extra = 0;
        materials[0] = span.finish.cell;
        boolean mixed = false;
        int[] amounts = new int[joined() && materials[0] != Cell.PAVING ? 4 : 3];
        int[] remaining = breakdown() ? new int[Branch.values().length] : null;
        Branch later = span.branch.deferred;
        Branch extraBranch = joined() ? (span.branch == Branch.CROSSING ? Branch.ROAD : Branch.LINK)
            : later != null ? later : triple() ? Branch.THIRD : Branch.SECOND;
        for (int i = 0; i < span.pads.size(); i++) {
            Pad pad = span.pads.get(i);
            boolean in = span.includes(i, scope);
            if (clear && span.pair != null && pad.in(scope)) {
                Branch group = span.pair.branch(i);
                if (remaining != null && bill.missing(i)
                    && (!pad.shared || later == null && span.branch != Branch.BEFORE)) remaining[group.ordinal()]++;
                if (group == Branch.COMMON || group == Branch.OVERLAP) common++;
                if (group == extraBranch && bill.missing(i)) extra++;
            }
            if (in) {
                total++;
                if (clear && span.lower && pad.shared) {
                    shared++;
                    if (!bill.missing(i)) kept++;
                }
                if (clear && span.mixed(i)) mixed = true;
                if (clear && bill.missing(i)) {
                    missing++;
                    for (int j = 0; j < amounts.length; j++) if (materials[j] == pad.target) amounts[j]++;
                }
            }
            if (!visible(i)) continue;
            int rgb = !clear || !in ? Scada.MUTED : bill.missing(i) ? color(pad.target) : Scada.GOOD;
            GuiDraw.drawRect(x(pad.pos), z(pad.pos), scale, scale, rgb);
        }
        if (clear) {
            if (remaining != null) summary(remaining);
            // Paired controls start at panel Y 74, only 54 pixels below this widget's origin.
            // Omit empty material rows on those bills. Keep room for four different materials.
            boolean paired = span.pair != null;
            int rows = 0;
            for (int amount : amounts) if (amount > 0) rows++;
            int stride = paired && rows == 4 ? 9 : 11;
            int start = paired ? stride == 9 ? 0 : 1 : 16;
            line(label("spanKept"), total - missing, start, Scada.GOOD);
            line(label("feedCost"), missing, start + stride, Scada.TEXT);
            int y = paired ? start + 2 * stride : 42;
            if (!paired) GuiDraw.drawRect(204, 38, 88, 1, Scada.RULE);
            for (int j = 0; j < amounts.length; j++) {
                if (paired && amounts[j] == 0) continue;
                Cell item = materials[j];
                line(I18n.format("gtie.plan." + WorkshopBay.key(item)), amounts[j], y, color(item));
                y += stride;
            }
        } else Scada.text(label("runBill") + "   —", 204, 23, Scada.MUTED);
        String detail = host.passage() == null ? "savePath"
            : !idle() || bill == null ? "checkWait"
                : bill.state == State.RESCAN ? "roomRetry"
                    : bill.state == State.GAP ? "roomLocked"
                        : bill.state == State.BLOCKED ? bill.height == 0 ? "floorGap" : "airBlocked"
                            : missing == 0 ? "spanDone" : "pickDeck";
        int i = focus();
        if (preview != null) {
            scene.crossing(span, i);
            preview.renderCrossing(scene);
            String caption = label("preview") + "   "
                + label(GalleryView.DIRECTIONS[scene.heading])
                + "   "
                + label("linkTile");
            Scada.text(Scada.fit(caption, 188), 4, 97, Scada.TEXT);
        } else Scada.text(Scada.fit(label(detail), 188), 4, 97, clear || !idle() ? Scada.TEXT : Scada.WARN);
        if (i >= 0 && ready && bill != null) {
            Pad pad = span.pads.get(i);
            Pos p = pad.at(bill.height);
            if (preview == null) {
                int px = x(p) + scale / 2, pz = z(p) + scale / 2;
                GuiDraw.drawRect(px - 3, pz - 3, 7, 7, clear ? Scada.TEXT : Scada.BLOCKED);
                GuiDraw.drawRect(px - 1, pz - 1, 3, 3, Scada.CANVAS);
            }
            String point = CampusPlan.label(pad.sector) + "   X " + p.x + "  Y " + p.y + "  Z " + p.z;
            Scada.text(Scada.fit(point, 188), 4, 106, clear ? Scada.TEXT : Scada.BLOCKED);
            if (clear) Scada.text(I18n.format("gtie.plan." + WorkshopBay.key(pad.target)), 4, 115, color(pad.target));
        }
        if (shared > 0)
            Scada.alignRight(JointView.label("joint") + " " + kept + "/" + shared, 192, 115, Scada.INCOMING);
        if (refusal != null) {
            Scada.text(Scada.fit(refusal, 188), 4, 124, Scada.WARN);
            return;
        }
        if (span.pair != null && clear && joint.message() == null && !mixed) {
            if (later != null) {
                int number = later == Branch.FIRST ? first()
                    : later == Branch.SECOND ? second() : span.pair.thirdNumber();
                Scada
                    .text(Scada.fit(I18n.format("gtie.model.streetLater", number, extra), 188), 4, 124, Scada.INCOMING);
                return;
            }
            if (span.branch == Branch.BEFORE) {
                Scada.text(Scada.fit(label("pairStop"), 188), 4, 124, Scada.INCOMING);
                return;
            }
            if (joined()) {
                String delta = label("pairShared") + " "
                    + common
                    + "  "
                    + label(extraBranch == Branch.ROAD ? "street" : "pairWalk")
                    + " +"
                    + extra;
                Scada.text(Scada.fit(delta, 188), 4, 124, Scada.INCOMING);
                return;
            }
            String delta = label("pairShared") + " "
                + common
                + "    "
                + label("hall")
                + " "
                + (triple() ? span.pair.thirdNumber() : second())
                + " +"
                + extra;
            Scada.text(Scada.fit(delta, 188), 4, 124, Scada.INCOMING);
            return;
        }
        Scada.text(
            Scada.fit(
                joint.message() != null ? joint.message()
                    : mixed ? label("spanMixed")
                        : span.tail ? JointView.label("secondScope")
                            : span.lower ? JointView.label("lowerOnly") : label("spanOnly"),
                188),
            4,
            124,
            mixed || joint.message() != null ? Scada.WARN : Scada.MUTED);
    }
}
