package com.gtie.forge;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.screen.ModularPanel;
import com.gtie.forge.CampusFinishCopy.Layer;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusSection.Walls;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Pick an address on a single floor without moving the camera or accepting a draft. */
@SideOnly(Side.CLIENT)
final class CampusDirectoryView {

    private CampusDirectory list;
    private CampusInterior eye;
    private CampusFinishCopy finish;
    private CampusInterior comparison;
    private CampusFinishView context;
    private boolean before;
    private boolean detail, noMatch;
    private BooleanSupplier current;

    boolean open() {
        return list != null;
    }

    void show(CampusLayout layout, int level, Part focus, boolean arranging) {
        noMatch = detail = false;
        list = new CampusDirectory(layout, level, focus, arranging);
        eye = null;
    }

    boolean close() {
        list = null;
        finish = null;
        comparison = null;
        context = null;
        eye = null;
        return true;
    }

    boolean pick(double x, double y) {
        if (eye != null || !current.getAsBoolean()) return false;
        if (finish != null) return context.open && context.pick(x, y);
        noMatch = false;
        if (!detail) return list.pick(CampusCopyView.addressAt(x, y));
        return list.footprint(
            (int) Math.floor((x - CampusCopyView.LEFT) / CampusCopyView.UNIT),
            (int) Math.floor((y - CampusCopyView.TOP) / CampusCopyView.UNIT));
    }

    private static String label(String key) {
        return I18n.format("gtie.model." + key);
    }

    private void button(ModularPanel panel, int x, int y, int width, Supplier<String> text, BooleanSupplier enabled,
        BooleanSupplier action, BooleanSupplier show) {
        BooleanSupplier visible = () -> open() && show.getAsBoolean();
        panel.child(
            Scada
                .button(
                    () -> visible.getAsBoolean() ? Scada.fit(text.get(), width - 6) : "",
                    () -> visible.getAsBoolean() && enabled.getAsBoolean(),
                    () -> x == 206 && y == 193,
                    action)
                .pos(x, y)
                .size(width, 17)
                .setEnabledIf(w -> visible.getAsBoolean()));
    }

    private boolean tall() {
        return list.selected != null && list.selected.height >= 3;
    }

    private boolean refresh(boolean changed) {
        noMatch = false;
        if (list.parcel(list.cell) == null) detail = false;
        if (eye != null) eye = tall() ? new CampusInterior() : null;
        return changed;
    }

    private String row(int slot) {
        Bay bay = list.parcel(list.cell);
        Part p = bay.part(list.layout.floors, slot, false);
        return (list.selected != null && list.selected.slot == slot ? "> " : "") + "#"
            + p.number
            + (p.roomData()
                .pinned() ? "* " : (list.differentSlots(list.cell) & 1 << slot) != 0 ? "+ " : "  ")
            + bay.interior(slot).symbol
            + "  "
            + p.width
            + "×"
            + p.depth
            + "×"
            + p.height;
    }

    String title() {
        return label(finish != null ? "dressCopy" : list != null && list.repeating() ? "dressSeries" : "copyRooms");
    }

    private boolean previewFinish(CampusFinishCopy copy) {
        if (copy == null) return false;
        noMatch = before = false;
        finish = copy;
        comparison = new CampusInterior();
        context = new CampusFinishView(copy);
        return true;
    }

    private boolean seek(int direction) {
        if (!current.getAsBoolean()) return false;
        CampusFinishCopy match = direction == 0 ? list.nextDifference() : list.matchingDoor(direction);
        noMatch = match == null;
        if (match != null) {
            refresh(true);
            previewFinish(match);
        }
        return true;
    }

    private boolean canApply() {
        return current.getAsBoolean() && finish != null
            && !before
            && finish.proposal != null
            && list.selected == finish.before
            && list.layout == finish.layout;
    }

    private boolean commit(Function<CampusFinishCopy, CampusCamera> apply, boolean more) {
        if (!canApply()) return false;
        CampusCamera next = apply.apply(finish);
        if (next == null) {
            context.open = context.sheet = false;
            finish.error = "guard";
            finish.proposal = null;
            finish.after = null;
            return true;
        }
        CampusDirectory resume = more ? CampusDirectory.resume(finish, next.layout, next.selected) : null;
        close();
        if (resume != null) {
            list = resume;
            detail = noMatch = false;
        }
        return true;
    }

    private void contextButtons(ModularPanel panel) {
        BooleanSupplier paired = () -> finish != null && context.open;
        BooleanSupplier rooms = () -> paired.getAsBoolean() && !context.sheet;
        BooleanSupplier cut = () -> rooms.getAsBoolean() && !context.inside();
        BooleanSupplier bill = () -> paired.getAsBoolean() && context.sheet;
        button(
            panel,
            206,
            154,
            96,
            () -> label(context.open ? "dressSettings" : "cutPair"),
            current,
            () -> context.toggle(),
            () -> finish != null && context.available());
        for (boolean peer : new boolean[] { false, true }) {
            button(panel, 206, peer ? 43 : 23, 96, () -> context.row(peer), current, () -> context.select(peer), rooms);
        }
        button(
            panel,
            206,
            63,
            96,
            () -> label("cutNext") + " >",
            () -> current.getAsBoolean() && context.pair.neighbours.size() > 1,
            () -> context.next(),
            cut);
        button(
            panel,
            206,
            81,
            96,
            () -> label(context.walls == Walls.OPEN ? "cutOne" : context.walls == Walls.ONE ? "cutClose" : "cutBoth"),
            current,
            () -> context.walls(),
            cut);
        button(
            panel,
            206,
            99,
            96,
            () -> label(context.guides ? "dressHide" : "dressDoors"),
            current,
            () -> context.guides(),
            cut);
        button(
            panel,
            206,
            117,
            96,
            () -> label(context.sheet ? "cutBack" : "dressBill"),
            () -> current.getAsBoolean() && finish.after != null,
            () -> context.sheet(),
            () -> paired.getAsBoolean() && !context.inside());
        button(
            panel,
            206,
            135,
            96,
            () -> context.inside() ? label("cutBack")
                : I18n.format(context.entrance() ? "gtie.district.atDoor" : "gtie.district.noEntry"),
            () -> current.getAsBoolean() && (context.inside() || context.entrance()),
            () -> context.doorway(),
            rooms);
        for (int step : new int[] { -1, 1 }) {
            button(
                panel,
                206,
                step < 0 ? 23 : 43,
                96,
                () -> label(step < 0 ? "dressPrev" : "dressNextSector"),
                () -> current.getAsBoolean() && context.pair.schedule()
                    .hasLedges(),
                () -> context.step(step),
                bill);
        }
        button(panel, 206, 63, 96, () -> label("cutAll"), () -> current.getAsBoolean() && context.sector >= 0, () -> {
            context.sector = -1;
            return true;
        }, bill);
    }

    private void finishButtons(ModularPanel panel, Function<CampusFinishCopy, CampusCamera> apply) {
        BooleanSupplier showing = () -> finish != null;
        BooleanSupplier layers = () -> finish != null && !context.open;
        contextButtons(panel);
        button(
            panel,
            87,
            2,
            49,
            () -> "90° >",
            current,
            () -> context.turn(comparison),
            () -> finish != null && tall() && !context.sheet);
        button(
            panel,
            206,
            23,
            96,
            () -> label(finish.empty() ? "dressAll" : "dressNone"),
            () -> current.getAsBoolean() && !"swapSame".equals(finish.error),
            () -> {
                before = false;
                return finish.toggleAll();
            },
            layers);
        for (Layer layer : Layer.values()) {
            button(
                panel,
                206,
                43 + layer.ordinal() * 18,
                96,
                () -> (!finish.differs(layer) ? "= " : finish.includes(layer) ? "+ " : "- ") + label(layer.key),
                () -> current.getAsBoolean() && finish.differs(layer),
                () -> {
                    before = false;
                    return finish.toggle(layer);
                },
                layers);
        }
        for (boolean prior : new boolean[] { true, false }) {
            button(
                panel,
                prior ? 6 : 60,
                193,
                prior ? 51 : 57,
                () -> (prior == (before || finish.after == null) ? "> " : "")
                    + label(prior ? "trimBefore" : "trimAfter"),
                () -> current.getAsBoolean() && finish.after != null,
                () -> {
                    before = prior;
                    return true;
                },
                showing);
        }
        button(panel, 206, 174, 96, () -> label("cutCancel"), () -> true, () -> {
            finish = null;
            comparison = null;
            context = null;
            return true;
        }, showing);
        button(panel, 120, 193, 82, () -> label("dressMore"), this::canApply, () -> commit(apply, true), showing);
        button(panel, 206, 193, 96, () -> label("dressApply"), this::canApply, () -> commit(apply, false), showing);
    }

    private void drawFinish() {
        Part room = before || finish.after == null ? finish.before : finish.after;
        if (!current.getAsBoolean()) {
            Scada.text(label("guard"), 2, 165, Scada.WARN);
            return;
        }
        if (context.open) context.draw(finish, room, comparison.offset());
        else if (tall()) comparison.draw(room);
        else {
            CampusCopyView.drawGrid();
            CampusCopyView.plot(room, Scada.ACTION);
            CampusCopyView.seams(room.bay);
            Scada.text(label("copyLow"), 2, 142, Scada.MUTED);
        }
        Scada.text(
            address(finish.source) + " Y " + finish.source.y + "  >  " + address(room) + " Y " + room.y,
            2,
            155,
            Scada.TEXT);
        String error = current.getAsBoolean() ? finish.error : "guard";
        String hint = error != null ? error : before ? "dressReview" : "dressKeep";
        boolean small = finish.includes(Layer.LEDGE) && (room.width < 6 || room.depth < 6 || room.height < 4);
        if (small && error == null && !before) hint = "dressSmall";
        Scada.text(Scada.fit(label(hint), 192), 2, 165, error == null && !small ? Scada.INCOMING : Scada.WARN);
    }

    void attach(ModularPanel panel, BooleanSupplier active, BooleanSupplier ready, Predicate<Part> jump,
        Consumer<CampusExchange> preview, Function<CampusFinishCopy, CampusCamera> apply) {
        current = ready;
        BooleanSupplier visible = () -> active.getAsBoolean() && finish == null;
        finishButtons(panel, apply);
        BooleanSupplier series = () -> visible.getAsBoolean() && list.repeating();
        for (int direction : new int[] { -1, 1 }) {
            button(
                panel,
                direction < 0 ? 6 : 106,
                193,
                96,
                () -> label(direction < 0 ? "dressBelow" : "dressAbove"),
                () -> ready.getAsBoolean() && list.selected != null
                    && list.rank + direction >= 0
                    && list.rank + direction < list.layout.order.length,
                () -> seek(direction),
                series);
        }
        button(
            panel,
            206,
            193,
            96,
            () -> label("dressPreview"),
            () -> ready.getAsBoolean() && list.canCopyFinish(),
            () -> previewFinish(list.copyFinish()),
            series);
        button(
            panel,
            206,
            156,
            96,
            () -> label("dressDiff") + " " + list.differentRooms() + " >",
            () -> ready.getAsBoolean() && list.differentRooms() > 0,
            () -> seek(0),
            series);
        button(
            panel,
            206,
            156,
            96,
            () -> label("dressCopy"),
            () -> ready.getAsBoolean() && list.canCopyFinish(),
            () -> previewFinish(list.copyFinish()),
            () -> visible.getAsBoolean() && list.source != null && !list.repeating());
        for (int i = 0; i < CampusRooms.CAPACITY; i++) {
            int slot = i;
            button(
                panel,
                206,
                34 + 20 * i,
                96,
                () -> row(slot),
                ready,
                () -> refresh(list.select(slot)),
                () -> visible.getAsBoolean() && list.parcel(list.cell) != null
                    && slot < list.parcel(list.cell)
                        .size());
        }
        for (int step : new int[] { -1, 1 }) {
            button(
                panel,
                step < 0 ? 206 : 280,
                120,
                22,
                () -> step < 0 ? "<" : ">",
                () -> ready.getAsBoolean() && list.rank + step >= 0 && list.rank + step < list.layout.order.length,
                () -> refresh(list.browse(step)),
                visible);
        }
        button(
            panel,
            87,
            2,
            49,
            () -> label(detail ? "roomMap" : "roomZoom"),
            () -> ready.getAsBoolean() && list.parcel(list.cell) != null,
            () -> {
                detail = !detail;
                return true;
            },
            () -> visible.getAsBoolean() && eye == null && list.parcel(list.cell) != null);
        button(panel, 87, 2, 49, () -> "90° >", ready, () -> eye.turn(1), () -> visible.getAsBoolean() && eye != null);
        button(
            panel,
            206,
            138,
            96,
            () -> label(eye == null ? "eyeLevel" : "copyPlan"),
            () -> ready.getAsBoolean() && tall(),
            () -> {
                eye = eye == null ? new CampusInterior() : null;
                return true;
            },
            visible);
        button(
            panel,
            206,
            174,
            96,
            () -> label(list.repeating() ? "done" : "cutCancel"),
            () -> true,
            this::close,
            visible);
        button(
            panel,
            206,
            193,
            96,
            () -> label("adjust"),
            () -> ready.getAsBoolean() && list.selected != null,
            () -> ready.getAsBoolean() && list.selected != null && jump.test(list.selected) && close(),
            () -> visible.getAsBoolean() && !list.repeating());
        for (boolean refit : new boolean[] { false, true }) {
            button(
                panel,
                refit ? 106 : 6,
                193,
                96,
                () -> label(refit ? "swapFinish" : "swapRooms"),
                () -> ready.getAsBoolean() && list.issue() == null,
                () -> {
                    if (!ready.getAsBoolean()) return false;
                    CampusExchange swap = list.exchange(refit);
                    if (swap == null) return false;
                    preview.accept(swap);
                    return true;
                },
                () -> visible.getAsBoolean() && list.source != null && !list.repeating());
        }
    }

    static String address(Part room) {
        return CampusCopy.address(CampusCopy.cell(room.bay)) + " #" + room.number;
    }

    void draw() {
        if (finish != null) {
            drawFinish();
            return;
        }
        int level = list.level();
        CampusFloors.Floor floor = list.layout.floors.get(level);
        Part target = list.selected;
        if (eye != null) eye.draw(target);
        else {
            Part source = list.source;
            int from = source != null && source.level == level ? CampusCopy.cell(source.bay) : -1;
            if (detail) {
                Bay bay = list.parcel(list.cell);
                CampusCopyView.drawGrid();
                for (int i = 0; i < bay.size(); i++) {
                    Part room = bay.part(list.layout.floors, i, false);
                    CampusCopyView.plot(room, target != null && i == target.slot ? Scada.ACTION : Scada.MUTED);
                }
                CampusCopyView.seams(bay);
            } else
                CampusCopyView.drawMap(list::parcel, from, list.cell, list.repeating() ? list::differentSlots : null);
            Scada.text("Y " + floor.y, 152, 6, Scada.TEXT);
            if (source != null) {
                Scada.text(label("copyFrom"), 152, 30, Scada.INCOMING);
                Scada.text(address(source), 152, 42, Scada.TEXT);
                Scada.text("Y " + source.y, 152, 53, Scada.MUTED);
            }
            if (target != null) {
                Scada.text(label("moveTo"), 152, 74, Scada.ACTION);
                Scada.text(address(target), 152, 86, Scada.TEXT);
                Scada.text(Scada.fit(label("solid"), 44), 152, 101, Scada.MUTED);
                Scada.text("" + list.review.solid, 152, 112, list.review.solid == 0 ? Scada.TEXT : Scada.WARN);
                Scada.text(Scada.fit(label("missing"), 44), 152, 126, Scada.MUTED);
                Scada.text("" + list.review.missing, 152, 137, list.review.missing == 0 ? Scada.TEXT : Scada.WARN);
            }
        }
        Scada.text(Scada.fit(floor.name, 92), 202, 4, Scada.TEXT);
        String rank = (list.rank + 1) + "/" + list.layout.order.length;
        Scada.text(rank, 248 - Scada.width(rank) / 2, 105, Scada.ACTION);
        String issue = current.getAsBoolean() ? list.issue() : "guard";
        if (list.repeating()) {
            if (current.getAsBoolean() && noMatch) issue = "dressNotFound";
            Scada
                .text(label("dressApplied") + " " + address(list.focus) + " Y " + list.focus.y, 2, 155, Scada.INCOMING);
            if (target != null && target != list.focus)
                Scada.alignRight("> " + address(target) + " Y " + target.y, 194, 155, Scada.ACTION);
            String hint = list.differentRooms() == 0 ? "dressMatch" : "dressNext";
            Scada.text(
                Scada.fit(label(issue == null ? hint : issue), 192),
                2,
                165,
                issue == null ? Scada.TEXT : Scada.WARN);
            return;
        }
        if (current.getAsBoolean() && issue != null && list.canCopyFinish()) issue = "dressOnly";
        if (target != null) {
            Scada.text(address(target) + "  Y " + target.y, 2, 155, Scada.ACTION);
            boolean pin = target.roomData()
                .pinned();
            Scada.alignRight(label(pin ? "cutPinned" : "doorFree"), 194, 155, pin ? Scada.WARN : Scada.TEXT);
        } else Scada.text(
            list.cell < 0 ? label("copyArea") : CampusCopy.address(list.cell) + "  Y " + floor.y,
            2,
            155,
            Scada.TEXT);
        String hint = issue != null ? issue : !tall() ? "copyLow" : list.source == null ? "doorEdit" : "doorSwap";
        Scada.text(Scada.fit(label(hint), 192), 2, 165, issue == null || list.cell < 0 ? Scada.MUTED : Scada.WARN);
        if (list.source == null) {
            if (detail && target != null) {
                // Keep both coordinates clear of the compact inventory buttons at the lower left.
                Scada.alignRight(CampusCopy.bounds(list.layout.plan, target, true), 194, 176, Scada.TEXT);
                Scada.alignRight(CampusCopy.bounds(list.layout.plan, target, false), 194, 187, Scada.TEXT);
            } else Scada
                .text(Scada.fit(label(target == null ? "doorLegend" : "roomIndexHint"), 192), 2, 181, Scada.INCOMING);
        }
    }
}
