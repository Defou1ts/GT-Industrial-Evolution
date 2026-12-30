package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Inspection never selects a new editor target until the player explicitly chooses one. */
@SideOnly(Side.CLIENT)
final class CampusPairView {

    private static final String[] DIRECTIONS = { "northView", "east", "south", "west" };
    private final CampusPairLedger ledger;
    private CampusLayout layout;
    private CampusPair pair;

    private final CampusPaneView panes;

    CampusPairView(CampusPairLedger ledger, CampusPaneView panes) {
        this.panes = panes;
        this.ledger = ledger;
    }

    private Part focus;
    private Walls walls;
    private CampusSection section;
    private GalleryRenderer renderer;
    private CampusInterior eye;
    private CampusStreetView street;
    private int heading;
    private boolean list;
    private int sector = -1;
    private int edits;
    private String warning;

    boolean open() {
        return pair != null;
    }

    Part selected() {
        return street == null ? focus : street.selected();
    }

    boolean show(CampusCamera camera, CampusInterior from) {
        CampusPair selection = new CampusPair(camera.layout, camera.selected);
        if (selection.other() == null) return false;
        pair = selection;
        layout = camera.layout;
        focus = pair.anchor;
        walls = Walls.OPEN;
        heading = (CampusPair.inward(focus) + from.offset()) % 4;
        return true;
    }

    boolean close() {
        ledger.close();
        layout = null;
        pair = null;
        warning = null;
        edits = 0;
        focus = null;
        street = null;
        section = null;
        renderer = null;
        eye = null;
        list = false;
        sector = -1;
        return true;
    }

    private boolean focus(Part room) {
        warning = null;
        focus = room;
        section = null;
        renderer = null;
        if (eye != null) {
            eye = new CampusInterior();
            heading = CampusPair.inward(room);
        }
        return true;
    }

    boolean pick(double x, double y) {
        if (x < 0 || y < 0 || x >= CampusCamera.WIDTH || y >= CampusCamera.HEIGHT) return false;
        if (list) {
            if (ledger.mapping()) {
                int selected = ledger.pick(x, y);
                if (selected < 0) return false;
                sector = selected;
                return true;
            }
            if (ledger.detail() || sector >= 0 || y < 32) return false;
            int row = (int) (y - 32) / 13;
            int current = -1;
            do {
                current = pair.schedule()
                    .step(current, 1);
                if (current < 0) return false;
            } while (row-- > 0);
            sector = current;
            return true;
        }
        if (street != null) return street.pick(x, y, layout, panes);
        if (eye != null || section == null) return false;
        Part hit = section.pick((int) (x * 2), (int) (y * 2));
        return hit != null && focus(hit);
    }

    private boolean turn(int delta) {
        if (list) {
            sector = pair.schedule()
                .step(sector, delta);
            return true;
        }
        if (street != null) return street.turn(delta);
        heading = (heading + delta + 4) % 4;
        if (eye != null) eye.turn(delta);
        return true;
    }

    CampusInterior viewpoint() {
        if (street != null) return street.viewpoint();
        CampusInterior view = new CampusInterior();
        view.turn(heading - CampusPair.inward(focus));
        return view;
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action) {
        button(panel, x, y, width, text, enabled, primary, action, () -> true);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier primary, BooleanSupplier action, BooleanSupplier show) {
        BooleanSupplier visible = () -> open() && !panes.open() && show.getAsBoolean();
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? Scada.fit(text.get(), width - 6) : "",
                    () -> visible.getAsBoolean() && enabled.getAsBoolean(),
                    primary,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    CampusFloors pinned(CampusFloors levels) {
        return pair.pin(levels);
    }

    void warn(String key) {
        warning = key;
    }

    boolean refresh(CampusLayout layout, Part anchor, boolean undo) {
        CampusPair next = pair.rebound(layout, anchor);
        if (next == null) return false;
        Part target = selected() == pair.anchor ? next.anchor : next.other();
        focus = focus == pair.anchor ? next.anchor : next.other();
        pair = next;
        this.layout = layout;
        if (street != null) street = street.rebind(pair, target);
        if (list) ledger.show(pair, layout);
        edits = undo ? edits - 1 : Math.min(edits + 1, 32);
        warning = null;
        section = null;
        renderer = null;
        return true;
    }

    private boolean cutaway() {
        return !list && eye == null && street == null;
    }

    private boolean outdoors() {
        return !list && street != null;
    }

    private boolean glazing() {
        return outdoors() && street.glazing();
    }

    private boolean inspect() {
        return outdoors() && street.canInspect();
    }

    private boolean endVisit() {
        street = null;
        return true;
    }

    private boolean restore() {
        return cutaway() && focus.bay.canRestore(focus.slot);
    }

    private boolean bothPinned() {
        return pair.anchor.roomData()
            .pinned()
            && pair.other()
                .roomData()
                .pinned();
    }

    void attach(ModularPanel panel, BooleanSupplier ready, BooleanSupplier pin, Function<Action, Boolean> edit,
        BooleanSupplier undo, BooleanSupplier choose) {
        Action[] moves = { Action.WEST, Action.EAST, Action.NORTH, Action.SOUTH };
        String[] axis = { "X-", "X+", "Z-", "Z+" };
        for (int i = 0; i < moves.length; i++) {
            int index = i;
            button(
                panel,
                58 + 22 * i,
                193,
                20,
                () -> axis[index],
                () -> ready.getAsBoolean() && !focus.roomData()
                    .pinned(),
                () -> false,
                () -> edit.apply(moves[index]),
                this::cutaway);
        }
        button(
            panel,
            146,
            193,
            56,
            () -> label("cutUndo"),
            () -> edits > 0 && ready.getAsBoolean(),
            () -> false,
            undo,
            this::cutaway);
        button(
            panel,
            206,
            156,
            96,
            () -> label("cutRestore") + " " + focus.bay.template.symbol,
            ready,
            () -> false,
            () -> edit.apply(Action.RESTORE),
            this::restore);
        button(
            panel,
            76,
            2,
            60,
            () -> label(pair.canPin() ? "cutPins" : bothPinned() ? "cutLocked" : "cutNoDoor"),
            () -> ready.getAsBoolean() && pair.canPin(),
            () -> false,
            pin);
        for (int i = 0; i < 2; i++) {
            boolean first = i == 0;
            Supplier<Part> item = () -> first ? pair.anchor : pair.other();
            button(
                panel,
                206,
                20 + 19 * i,
                96,
                () -> name(item.get()),
                () -> true,
                () -> open() && !list && selected() == item.get(),
                () -> street != null ? street.approach(item.get()) : focus(item.get()));
        }
        button(
            panel,
            206,
            58,
            96,
            () -> label("cutNext") + " " + (pair.index() + 1) + "/" + pair.neighbours.size() + " >",
            () -> pair.neighbours.size() > 1,
            () -> false,
            () -> {
                sector = -1;
                edits = 0;
                if (!pair.next()) return false;
                if (list) ledger.show(pair, layout);
                if (street != null) street = new CampusStreetView(pair, pair.other());
                return focus(pair.other());
            });
        button(
            panel,
            206,
            81,
            96,
            () -> label(
                list ? "cutAll"
                    : outdoors() ? street.opening()
                        : walls == Walls.OPEN ? "cutOne" : walls == Walls.ONE ? "cutClose" : "cutBoth"),
            () -> list ? sector >= 0 && !ledger.bounds : outdoors() ? street.wide() : eye == null,
            () -> false,
            () -> {
                if (list) {
                    sector = -1;
                    return true;
                }
                if (outdoors()) return street.uncover();
                walls = walls == Walls.OPEN ? Walls.ONE : walls == Walls.ONE ? Walls.CLOSED : Walls.OPEN;
                section = null;
                renderer = null;
                return true;
            });
        button(panel, 206, 100, 46, () -> label("streetInside"), () -> true, () -> false, () -> {
            eye = viewpoint();
            return true;
        }, this::cutaway);
        button(panel, 254, 100, 48, () -> label("street"), () -> true, () -> false, () -> {
            street = new CampusStreetView(pair, focus);
            return true;
        }, this::cutaway);
        button(
            panel,
            206,
            100,
            96,
            () -> list ? I18n.format("gtie.deck.quote") : label(outdoors() ? "streetSection" : "cutPair"),
            () -> !list || ledger.ready(false),
            () -> list && !ledger.canGuide(sector),
            () -> {
                if (list) return ledger.request(false, -1);
                if (outdoors()) return endVisit();
                eye = null;
                return true;
            },
            () -> !cutaway() && !inspect());
        button(panel, 206, 100, 46, () -> label("paneCut"), () -> true, () -> false, this::endVisit, this::inspect);
        button(
            panel,
            254,
            100,
            48,
            () -> label("panes"),
            () -> true,
            () -> false,
            () -> panes.show(layout, selected(), -1, selected() == pair.anchor ? pair.other() : pair.anchor),
            this::inspect);
        button(
            panel,
            58,
            193,
            70,
            () -> label(street.dusk() ? "streetDay" : "streetDusk"),
            () -> true,
            () -> false,
            () -> street.light(),
            () -> outdoors() && !street.inside());
        button(
            panel,
            130,
            193,
            72,
            () -> label("streetSectors"),
            () -> true,
            () -> outdoors() && street.sectors(),
            () -> street.toggleSectors(),
            () -> outdoors() && !street.inside());
        button(
            panel,
            206,
            119,
            96,
            () -> list ? label(ledger.bounds ? "cutList" : "pairSurvey")
                : outdoors() ? label(street.action())
                    : I18n.format(
                        CampusAvenue.entrance(focus)
                            .pinned() ? "gtie.district.atDoor" : "gtie.district.noEntry"),
            () -> list || (outdoors() ? street.hasDoor()
                : CampusAvenue.entrance(focus)
                    .pinned()),
            () -> outdoors() && street.hasDoor(),
            () -> {
                if (list) {
                    ledger.bounds = !ledger.bounds;
                    ledger.mapVisible = false;
                    return true;
                }
                if (outdoors()) return street.step();
                heading = CampusPair.inward(focus);
                eye = new CampusInterior();
                return true;
            });
        button(panel, 206, 138, 96, () -> label(list ? "cutBack" : "cutList"), () -> true, () -> false, () -> {
            warning = null;
            list = !list;
            if (list) ledger.show(pair, layout);
            else ledger.close();
            return true;
        });
        button(
            panel,
            206,
            156,
            96,
            () -> sector < 0 ? label("pairGuide") : CampusPlan.label(sector) + " 1:1",
            () -> !ledger.bounds && ledger.canGuide(sector),
            () -> true,
            () -> ledger.request(true, sector),
            () -> list);
        button(
            panel,
            58,
            193,
            144,
            () -> label(ledger.mapping() ? "pairTable" : "pairMap"),
            () -> true,
            () -> false,
            () -> {
                ledger.mapVisible = !ledger.mapVisible;
                return true;
            },
            () -> list && ledger.checked());
        button(
            panel,
            206,
            156,
            44,
            () -> label("streetGlass"),
            ready,
            () -> selected().roomData()
                .glass(),
            () -> edit.apply(Action.GLASS),
            this::glazing);
        button(
            panel,
            252,
            156,
            50,
            () -> label("cutUndo"),
            () -> edits > 0 && ready.getAsBoolean(),
            () -> false,
            undo,
            this::glazing);
        button(panel, 206, 174, 96, () -> label("cutSelect"), () -> true, () -> false, choose);
        button(
            panel,
            206,
            193,
            96,
            () -> label("cutCancel"),
            () -> true,
            () -> false,
            () -> outdoors() ? street.back() || endVisit() : close());
        for (int delta : new int[] { -1, 1 }) button(
            panel,
            delta < 0 ? 6 : 32,
            193,
            24,
            () -> delta < 0 ? "<" : ">",
            () -> outdoors() ? street.wide() || street.inside()
                : !list || !ledger.bounds && pair.schedule()
                    .hasLedges(),
            () -> false,
            () -> turn(delta));
    }

    private String name(Part p) {
        int sector = p.centerX() / 16 + 9 * (p.centerZ() / 16);
        return CampusPlan.label(sector) + "  "
            + label(
                p.kind.name()
                    .toLowerCase(java.util.Locale.ROOT))
            + " "
            + p.number;
    }

    void draw(CampusPlan plan) {
        if (list) {
            if (!ledger.detail()) schedule(plan);
            ledger.draw(sector);
            return;
        } else if (outdoors()) {
            street.draw(plan);
            if (warning != null) Scada.text(Scada.fit(label(warning), 188), 4, 3, Scada.BLOCKED);
            return;
        } else if (eye != null) eye.draw(focus);
        else {
            if (section == null) {
                section = new CampusSection(pair.anchor, pair.other(), focus, walls);
                renderer = new GalleryRenderer(section);
            }
            renderer.render(0, 0, heading);
        }
        boolean pinned = focus.roomData()
            .pinned();
        if (!restore()) Scada.text(
            Scada.fit(label(pinned ? "cutPinned" : "concept"), 92),
            202,
            142,
            pinned ? Scada.ACTION : Scada.MUTED);
        Scada.text(
            Scada.fit(
                "X " + (plan.west + focus.centerX()) + "   Z " + (plan.north + focus.centerZ()) + "   Y " + focus.y,
                192),
            2,
            160,
            Scada.TEXT);
        String info = label("fitting" + focus.bay.interior(focus.slot).code) + "   "
            + focus.width
            + "×"
            + focus.depth
            + "   "
            + label(DIRECTIONS[heading]);
        if (warning != null) {
            GuiDraw.drawRect(1, 1, 194, 12, Scada.CANVAS);
            Scada.text(Scada.fit(label(warning), 188), 4, 3, Scada.BLOCKED);
        }
        if (!cutaway()) Scada.text(Scada.fit(info, 138), 55, 180, Scada.INCOMING);
        else {
            GuiDraw.drawRect(1, 140, Scada.width(info) + 6, 12, Scada.CANVAS);
            Scada.text(info, 4, 142, Scada.INCOMING);
        }
    }

    private static String material(Finish finish) {
        return I18n.format("gtie.plan." + WorkshopBay.key(finish.cell));
    }

    private void schedule(CampusPlan plan) {
        CampusPair.Schedule bill = pair.schedule();
        Scada
            .text(sector < 0 ? label("cutList") : CampusPlan.label(sector) + "   Y " + (focus.y + 1), 4, 4, Scada.TEXT);
        if (sector < 0) Scada.alignRight(
            bill.rooms[0] + " + " + bill.rooms[1] + " = " + (bill.rooms[0] + bill.rooms[1]),
            192,
            4,
            Scada.ACTION);
        Scada.alignRight(material(bill.first), 73, 20, Scada.TEXT);
        if (bill.second != null) Scada.alignRight(material(bill.second), 134, 20, Scada.TEXT);
        Scada.alignRight(I18n.format("gtie.plan.glow"), 192, 20, Scada.TEXT);
        if (sector >= 0) {
            partRow(pair.anchor, 0, 39, bill);
            partRow(pair.other(), 1, 70, bill);
            int x = plan.west + 16 * (sector % CampusPlan.SIDE), z = plan.north + 16 * (sector / CampusPlan.SIDE);
            Scada.text("X  " + x + " … " + (x + 15), 4, 106, Scada.MUTED);
            Scada.text("Z  " + z + " … " + (z + 15), 4, 119, Scada.MUTED);
            row(label("trimAllBlocks"), 141, bill.quantities[sector], bill, Scada.ACTION);
            return;
        }
        int y = 34;
        for (int s = 0; s < bill.quantities.length; s++) {
            int[] counts = bill.quantities[s];
            if (counts[0] + counts[1] + counts[2] == 0) continue;
            GuiDraw.drawRect(0, y - 2, 196, 12, Scada.SURFACE);
            row(CampusPlan.label(s) + " >", y, counts, bill, Scada.TEXT);
            y += 13;
        }
        if (bill.rooms[0] == 0 || bill.rooms[1] == 0)
            Scada.text(Scada.fit(label("cutNone"), 188), 4, y + 2, Scada.WARN);
        row(label("trimAllBlocks"), 141, bill.total, bill, Scada.ACTION);
    }

    private void partRow(Part room, int index, int y, CampusPair.Schedule bill) {
        Scada.text(name(room), 4, y, room == focus ? Scada.ACTION : Scada.TEXT);
        GuiDraw.drawRect(0, y + 10, 196, 13, Scada.SURFACE);
        row("", y + 12, bill.byRoom[index][sector], bill, Scada.TEXT);
    }

    private static void row(String name, int y, int[] amounts, CampusPair.Schedule bill, int color) {
        Scada.text(name, 4, y, color);
        for (int i = 0; i < 3; i++) if (i != 1 || bill.second != null) Scada
            .alignRight("" + amounts[i], i == 0 ? 73 : i == 1 ? 134 : 192, y, amounts[i] == 0 ? Scada.MUTED : color);
    }
}
