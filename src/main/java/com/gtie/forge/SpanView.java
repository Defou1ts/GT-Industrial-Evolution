package com.gtie.forge;

import java.util.function.IntPredicate;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusSpan.Bill;
import com.gtie.forge.CampusSpan.Pad;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Select a sector or a single gap on the street or gallery. Returning keeps the same journey and view. */
@SideOnly(Side.CLIENT)
final class SpanView {

    private final Cell[] materials = { Cell.PAVING, Cell.CYAN, Cell.GLOW };
    private final JointView joint = new JointView();
    private CampusModelView host;
    private CampusSpan span;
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
        span = next;
        scope = cursor = -1;
        int east = Integer.MIN_VALUE, south = Integer.MIN_VALUE;
        west = north = Integer.MAX_VALUE;
        for (Pad pad : span.pads) {
            west = Math.min(west, pad.pos.x);
            north = Math.min(north, pad.pos.z);
            east = Math.max(east, pad.pos.x);
            south = Math.max(south, pad.pos.z);
        }
        int w = east - west + 1, h = south - north + 1;
        scale = Math.min(182 / w, 72 / h);
        left = (196 - w * scale) / 2;
        top = 55 - h * scale / 2;
        return true;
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
        return clear() && host.passage()
            .requestSpan(
                selected,
                sector,
                start,
                () -> span == selected && scope == sector && focus() == start && host.open() && host.passage() != null);
    }

    void attach(CampusModelView host, ModularPanel panel, IntPredicate jump) {
        this.host = host;
        joint.attach(host, panel, () -> {
            if (!idle() || !host.passage()
                .requestSpan(span, -1, -1, null)) return false;
            joint.close();
            cursor = -1;
            return true;
        }, source -> {
            CampusSpan tail = CampusSpan.design(source.journey, source.side, source.finish, false, true);
            if (tail == null || !idle()
                || !host.passage()
                    .requestSpan(tail, -1, -1, null))
                return false;
            joint.close();
            return select(tail);
        });
        host.viewButton(panel, 87, 2, 49, () -> label("outside"), () -> true, this::close, this::controls);
        host.viewButton(
            panel,
            206,
            94,
            96,
            () -> JointView.label(span.lower ? "upper" : "lower") + " >",
            this::idle,
            () -> {
                CampusSpan next = CampusSpan.design(span.journey, span.side, span.finish, !span.lower);
                return next != null && host.passage()
                    .requestSpan(next, -1, -1, null) && select(next);
            },
            this::controls);
        host.viewButton(
            panel,
            206,
            114,
            96,
            () -> I18n.format("gtie.plan." + span.finish.key) + " >",
            this::idle,
            () -> {
                if (!idle()) return false;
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
        host.viewButton(panel, 206, 174, 96, () -> label("nextSector"), this::clear, () -> {
            int at = span.sectors.indexOf(scope);
            return select(span.sectors.get((at + 1) % span.sectors.size()));
        }, this::controls);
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
            () -> JointView.label(span.tail ? "first" : span.lower ? "through" : "joint") + " >",
            this::idle,
            () -> span.lower || span.tail
                ? joint.show(CampusSpan.design(span.journey, span.side, span.finish), span.lower, true)
                : joint.show(span, false),
            this::controls);
        host.viewButton(panel, 6, 193, 96, () -> label("eyeView"), () -> idle() && focus() >= 0, () -> {
            if (!jump.test(span.pads.get(focus()).step)) return false;
            return close();
        }, this::controls);
    }

    private int x(Pos pos) {
        return left + (pos.x - west) * scale;
    }

    private int z(Pos pos) {
        return top + (pos.z - north) * scale;
    }

    boolean pick(double x, double y) {
        if (joint.open()) return joint.pick(x, y);
        if (!clear() || y < 14 || y > 95) return false;
        int hit = -1;
        double best = 25;
        for (int i = 0; i < span.pads.size(); i++) {
            Pos p = span.pads.get(i).pos;
            double dx = x - x(p) - scale * .5, dz = y - z(p) - scale * .5;
            double dist = dx * dx + dz * dz;
            if (dist < best && !span.pads.get(i).previous) {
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
        CampusJourney journey = span.journey;
        String to = label(journey.destination == CampusJourney.GREENHOUSE ? "greenhouse" : "foundry");
        String side = span.side == 0 ? "D6" : "F6";
        String title = (span.tail ? "2/2 " : "")
            + (span.lower ? label("street") + " " + journey.street.approach.room.number + " > " + side
                : side + " > " + to)
            + "   Y "
            + span.pads.get(0).pos.y;
        Scada.text(Scada.fit(title, 188), 4, 4, Scada.TEXT);
        String name = scope < 0 ? label("floorAll") : CampusPlan.label(scope);
        Scada.text(name, 248 - Scada.width(name) / 2, 4, Scada.TEXT);
        GuiDraw.drawRect(2, 15, 192, 81, Scada.CANVAS);
        int size = scale * 16;
        for (int sector : span.sectors) {
            CampusPlan plan = journey.street.layout.plan;
            int a = left + (plan.x(sector) - west) * scale, b = top + (plan.z(sector) - north) * scale;
            int x = Math.max(2, a), z = Math.max(15, b);
            int w = Math.min(194, a + size) - x, h = Math.min(96, b + size) - z;
            GuiDraw.drawRect(x, z, w - 1, h - 1, sector == scope ? Scada.RULE : Scada.SURFACE);
            if (w > 15 && h > 10) {
                // Put the sector name inside a free corner of the band, never on top of tiles.
                for (int k = 0; k < 4; k++) {
                    int u = k % 2 == 0 ? x + 2 : x + w - 15;
                    int v = k < 2 ? z + 1 : z + h - 11;
                    if (!free(u, v, sector)) continue;
                    Scada.text(CampusPlan.label(sector), u, v, Scada.MUTED);
                    break;
                }
            }
        }
        int total = 0, missing = 0, shared = 0, kept = 0;
        materials[0] = span.finish.cell;
        boolean mixed = false;
        int[] amounts = new int[materials.length];
        boolean clear = ready && bill != null && bill.state == State.CLEAR;
        for (int i = 0; i < span.pads.size(); i++) {
            Pad pad = span.pads.get(i);
            boolean in = pad.in(scope);
            if (in) {
                total++;
                if (clear && span.lower && pad.shared) {
                    shared++;
                    if (!bill.missing(i)) kept++;
                }
                if (clear && span.mixed(i)) mixed = true;
                if (clear && bill.missing(i)) {
                    missing++;
                    for (int j = 0; j < materials.length; j++) if (materials[j] == pad.target) amounts[j]++;
                }
            }
            int rgb = !clear || !in ? Scada.MUTED : bill.missing(i) ? color(pad.target) : Scada.GOOD;
            GuiDraw.drawRect(x(pad.pos), z(pad.pos), scale, scale, rgb);
        }
        if (clear) {
            line(label("spanKept"), total - missing, 16, Scada.GOOD);
            line(label("feedCost"), missing, 27, Scada.TEXT);
            GuiDraw.drawRect(204, 38, 88, 1, Scada.RULE);
            for (int j = 0; j < materials.length; j++) {
                Cell item = materials[j];
                line(I18n.format("gtie.plan." + WorkshopBay.key(item)), amounts[j], 42 + 11 * j, color(item));
            }
        } else Scada.text(label("runBill") + "   —", 204, 23, Scada.MUTED);
        String detail = host.passage() == null ? "savePath"
            : !idle() || bill == null ? "checkWait"
                : bill.state == State.RESCAN ? "roomRetry"
                    : bill.state == State.GAP ? "roomLocked"
                        : bill.state == State.BLOCKED ? bill.height == 0 ? "floorGap" : "airBlocked"
                            : missing == 0 ? "spanDone" : "pickDeck";
        Scada.text(Scada.fit(label(detail), 188), 4, 101, clear || !idle() ? Scada.TEXT : Scada.WARN);
        int i = focus();
        if (i >= 0 && ready && bill != null) {
            Pad pad = span.pads.get(i);
            Pos p = pad.at(bill.height);
            int px = x(p) + scale / 2, pz = z(p) + scale / 2;
            GuiDraw.drawRect(px - 3, pz - 3, 7, 7, clear ? Scada.TEXT : Scada.BLOCKED);
            GuiDraw.drawRect(px - 1, pz - 1, 3, 3, Scada.CANVAS);
            String point = CampusPlan.label(pad.sector) + "   X " + p.x + "  Y " + p.y + "  Z " + p.z;
            Scada.text(Scada.fit(point, 188), 4, 111, clear ? Scada.TEXT : Scada.BLOCKED);
            if (clear) Scada.text(I18n.format("gtie.plan." + WorkshopBay.key(pad.target)), 4, 121, color(pad.target));
        }
        if (shared > 0)
            Scada.text(Scada.fit(JointView.label("credited") + " " + kept + "/" + shared, 188), 4, 143, Scada.INCOMING);
        Scada.text(
            Scada.fit(
                joint.message() != null ? joint.message()
                    : mixed ? label("spanMixed")
                        : span.tail ? JointView.label("secondScope")
                            : span.lower ? JointView.label("lowerOnly") : label("spanOnly"),
                188),
            4,
            132,
            mixed || joint.message() != null ? Scada.WARN : Scada.MUTED);
    }
}
