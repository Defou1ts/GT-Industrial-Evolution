package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.BufferOffer.Row;
import com.gtie.forge.BufferOffer.Selection;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two output targets supplied from the inlet and one or two physical buffers. */
@SideOnly(Side.CLIENT)
final class InletReview extends ParentWidget<InletReview> {

    private final BufferOffer page;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,2}");
    private final TextFieldWidget[] goals = { BufferRouteView.goalField(), BufferRouteView.goalField() };
    private Selection order;
    final GatherTimeView timing;
    final GatherPowerView power;
    private boolean guarded;
    private boolean editing;
    private final int[] lotIndex = new int[2];
    boolean open;

    InletReview(BufferOffer page, BufferRouteUI.Sync sync) {
        this.page = page;
        if (page.usesInletStock()
            || (page.gathering() || page.sharedPool() || page.pairedLots()) && page.preset != null) showPreset();
        else if (page.pairedLots()) begin(page.rows.get(0), page.rows.get(1));
        else if (page.sharedPool()) {
            order = Selection.shared(page.rows.get(0), 0, 0);
            editing = open = true;
        } else if (page.pool != null) begin(page.rows.get(0));
        else if (page.gathering() && page.rows.size() == 1 && page.branchRows.size() == 1)
            begin(page.rows.get(0), page.branchRows.get(0));
        size(308, 209);
        timing = page.gathering() && page.seriesLimit() > 1 ? new GatherTimeView(page, this::batches) : null;
        power = page.gathering() && page.preset != null ? new GatherPowerView(page.preset, sync, count -> {
            if (!batches(count)) return false;
            guarded = true;
            return true;
        }) : null;
        setEnabledIf(w -> open && (timing == null || !timing.open) && (power == null || !power.open));
        if (power != null) {
            child(
                button(
                    () -> "EU " + power.amount(order.orders),
                    this::savedOrder,
                    () -> false,
                    () -> power.show(order.orders)).pos(142, 2)
                        .size(62, 18)
                        .setEnabledIf(w -> savedOrder()));
        }
        if (page.pool != null) {
            child(button(() -> editing ? tr("saved") : plain("gtie.batch.edit"), () -> open, () -> false, () -> {
                if (editing) showPreset();
                else if (order == page.preset) editPreset();
                else editing = true;
                return true;
            }).pos(8, 149)
                .size(96, 20)
                .setEnabledIf(w -> !editing || page.preset != null));
        } else child(
            button(
                () -> guarded ? tr("eu.manual")
                    : editing ? (page.gathering() ? tr("manual") : plain("gtie.supply.back"))
                        : savedOrder() ? tr("manual") : plain("gtie.batch.edit"),
                () -> open,
                () -> false,
                () -> {
                    if (guarded) guarded = false;
                    else if (editing || savedOrder()) open = false;
                    else editing = true;
                    return true;
                }).pos(8, 149)
                    .size(96, 20));
        if (timing != null) {
            child(
                button(() -> timing.label(order.orders), this::savedOrder, () -> false, timing::show).pos(207, 2)
                    .size(73, 18)
                    .setEnabledIf(w -> savedOrder()));
            child(
                button(() -> "-", () -> order.orders > 1, () -> false, () -> batches(order.orders - 1)).pos(8, 179)
                    .size(22, 21)
                    .setEnabledIf(w -> savedOrder()));
            child(
                button(() -> "+", () -> order.orders < page.seriesLimit(), () -> false, () -> batches(order.orders + 1))
                    .pos(34, 179)
                    .size(22, 21)
                    .setEnabledIf(w -> savedOrder()));
            child(
                button(
                    () -> plain("gtie.repeat.max"),
                    () -> order.orders < page.seriesLimit(),
                    () -> false,
                    () -> batches(page.seriesLimit())).pos(60, 179)
                        .size(44, 21)
                        .setEnabledIf(w -> savedOrder()));
        }
        // Reviewing, changing lanes and sending must never share the same click position.
        child(button(() -> tr("review"), () -> editing && ready(), () -> true, () -> {
            lotIndex[0] = lotIndex[1] = 0;
            editing = false;
            return true;
        }).pos(110, 149)
            .size(190, 20)
            .setEnabledIf(w -> editing));
        child(
            button(
                () -> plain("gtie.pair.swap"),
                () -> open && editing && canSwap(),
                () -> false,
                () -> assign(order.row, order.second, 1 - order.machine)).pos(8, 180)
                    .size(96, 20)
                    .setEnabledIf(w -> editing && canSwap()));
        child(
            button(
                () -> guarded && !ready() ? plain("gtie.charge.plan")
                    : ready() ? tr("move") + " " + order.total() : tr("covered"),
                () -> !editing && ready(),
                () -> true,
                () -> ready() && sync.confirm(order, guarded)).pos(110, 179)
                    .size(190, 21)
                    .setEnabledIf(w -> !editing));
        for (int i = 0; i < 2; i++) {
            final int lane = i;
            if (page.pool != null && page.pool.local()
                && (page.pool.lots.size() > 2 || page.pairedLots() && page.secondPool.lots.size() > 2)) {
                child(
                    button(
                        () -> EnumChatFormatting.getTextWithoutFormattingCodes(
                            I18n.format("gtie.route.next", lotIndex[lane] + 1, lotCount(lane))),
                        () -> true,
                        () -> false,
                        () -> {
                            lotIndex[lane] = (lotIndex[lane] + 1) % lotCount(lane);
                            return true;
                        }).pos(204, 54 + i * 60)
                            .size(91, 20)
                            .setEnabledIf(
                                w -> !editing && lotCount(lane) > 2
                                    && (page.sharedPool() ? lane == 1 : !row(lane).inletOnly())));
            }
            child(
                new Widget<>().pos(8, 24 + i * 60)
                    .size(186, 56)
                    .tooltipDynamic(t -> {
                        Row row = row(lane);
                        if (page.pool != null && !row.inletOnly()) {
                            Pos pos = page.pool.first;
                            t.addLine(IKey.lang("gtie.gather.source", pos.x, pos.y, pos.z));
                            if (!page.pool.local()) {
                                pos = page.pool.second;
                                t.addLine(IKey.lang("gtie.gather.source", pos.x, pos.y, pos.z));
                            }
                        } else if (page.gathering()) {
                            Pos pos = origin(row);
                            t.addLine(IKey.lang("gtie.gather.source", pos.x, pos.y, pos.z));
                        }
                        t.addLine(IKey.str(name(row.stack)));
                        t.addLine(IKey.str(name(row.recipes[lane].lanes[lane].forecast)));
                    }));
            child(
                goals[i].pos(208, 59 + i * 60)
                    .size(36, 17)
                    .setEnabledIf(w -> editing));
        }
    }

    private int lotCount(int lane) {
        return page.sourcePool(row(lane)).lots.size();
    }

    private static String plain(String key) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format(key));
    }

    private boolean savedOrder() {
        return !editing && order != null && (order == page.preset || order.orders > 1);
    }

    private boolean batches(int count) {
        Selection next = count == 1 ? page.preset : page.series(count);
        if (!savedOrder() || next == null || !page.accepts(next)) return false;
        order = next;
        return true;
    }

    void showPreset() {
        order = page.preset;
        lotIndex[0] = lotIndex[1] = 0;
        editing = false;
        open = true;
    }

    private void editPreset() {
        Selection saved = page.preset;
        int machine = saved.row.inletOnly() ? 1 : 0;
        if (page.pairedLots()) assign(saved.row, saved.second, saved.machine);
        else if (page.sharedPool()) editing = true;
        else assign(page.rows.get(0), page.held(), machine);
        for (int i = 0; i < 2; i++) {
            String value = Integer.toString(saved.target(i));
            goals[i].getStringValue()
                .setStringValue(value);
            goals[i].setText(value);
        }
    }

    boolean begin(Row source) {
        return assign(source, page.held(), page.withHeld(source));
    }

    boolean begin(Row first, Row second) {
        return assign(first, second, page.gatherMachine(first, second));
    }

    private boolean canSwap() {
        return page.gathering() || page.pairedLots() ? page.canGather(order.row, order.second, 1 - order.machine)
            : page.canUseHeld(order.row, 1 - order.machine);
    }

    private boolean assign(Row source, Row second, int machine) {
        if (machine < 0) return false;
        if (order != null) for (TextFieldWidget field : goals) {
            field.getStringValue()
                .setStringValue("");
            field.setText("");
        }
        order = Selection.supply(source, machine, 0, second, 0);
        editing = open = true;
        return true;
    }

    private Row row(int lane) {
        return page.sharedPool() || order.machine == lane ? order.row : order.second;
    }

    private Pos origin(Row source) {
        return source == order.row ? page.firstSource : page.branch;
    }

    private String sourceLabel(Row row) {
        if (!page.gathering()) return row.inletOnly() ? tr("chest") : tr("total");
        return direction(origin(row));
    }

    private String direction(Pos pos) {
        if (pos.x != page.target.x) return tr(pos.x < page.target.x ? "west" : "east");
        return tr(pos.z < page.target.z ? "north" : "south");
    }

    private int goal(int lane) {
        String input = goals[lane].getText();
        return NUMBER.matcher(input)
            .matches() ? Integer.parseInt(input) : 0;
    }

    private boolean ready() {
        return open && page.accepts(order) && (!guarded || power.ready(order.orders) == order.orders);
    }

    private static String tr(String key) {
        return I18n.format("gtie.inlet." + key);
    }

    private static String name(ItemStack stack) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
            .replace('\n', ' ')
            .replace('\r', ' ');
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 209, CANVAS);
        String heading = page.pool != null
            ? (order == page.preset ? tr("saved") + "   /   " : "") + tr(page.pool.local() ? "slots" : "pool")
                + "   "
                + I18n.format("gtie.batch.source", page.target.x, page.target.y, page.target.z)
            : page.gathering() && savedOrder()
                ? tr("saved") + "   /   "
                    + I18n.format("gtie.batch.source", page.target.x, page.target.y, page.target.z)
                : I18n.format(
                    page.gathering() ? "gtie.gather.title" : "gtie.route.title",
                    page.target.x,
                    page.target.y,
                    page.target.z);
        if (power != null && savedOrder()) {
            String source = I18n.format("gtie.batch.source", page.target.x, page.target.y, page.target.z);
            if (Scada.width(heading) > 129) heading = Scada.width(source) <= 129 ? source
                : page.target.x + "  " + page.target.y + "  " + page.target.z;
        }
        text(fit(heading, power != null && savedOrder() ? 129 : 270), 8, 8, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        if (editing) order = page.sharedPool() ? Selection.shared(order.row, goal(0), goal(1))
            : Selection.supply(order.row, order.machine, goal(order.machine), order.second, goal(1 - order.machine));
        for (int i = 0; i < 2; i++) line(i, row(i), order.target(i), order.machine == i ? order.count : order.extra);
        boolean ready = ready();
        if (editing) {
            String hint = ready ? tr("load")
                : order.count < 0 || order.extra < 0 ? tr("enter") : order.total() == 0 ? tr("enough") : tr("room");
            if (page.sharedPool()) {
                int stored = order.row.stored, available = stored + order.row.limit();
                hint = order.wanted <= 0 || order.otherWanted <= 0 ? tr("enter")
                    : order.count < 0 ? I18n.format("gtie.inlet.limit", available)
                        : order.count == 0 ? tr("enough")
                            : !ready ? tr("room")
                                : I18n.format("gtie.inlet.sum", stored, stored + order.count, order.count);
            }
            int x = canSwap() ? 110 : 8;
            text(fit(hint, 300 - x), x, 185, ready ? MUTED : WARN);
            return;
        }
        String cycles = order.cycles(0) + " + " + order.cycles(1) + " " + tr("cycles");
        if (timing != null && savedOrder()) {
            text(plain("gtie.repeat.lots") + "   " + order.orders + " / " + page.seriesLimit(), 110, 153, ACTION);
            alignRight(cycles, 298, 153, TEXT);
        } else {
            text(page.gathering() || page.pool != null ? tr("combined") : tr("total"), 110, 154, MUTED);
            alignRight("+" + order.total(), 298, 154, ready ? ACTION : GOOD);
            text("HV", 8, 182, MUTED);
            text(cycles, 8, 193, TEXT);
        }
        if (guarded) {
            String key = ready ? "guard" : power.ready(order.orders) < 0 ? "unknown" : "low";
            text(plain("gtie.gather.eu." + key), 110, 166, ready ? GOOD : WARN);
        } else text(tr("load"), 110, 166, MUTED);
    }

    private void lot(Pos pos, Row lot, int debit, int y) {
        text(page.pool.local() ? I18n.format("gtie.batch.left", lot.from + 1) : direction(pos), 204, y, MUTED);
        alignRight("+" + debit, 295, y, debit > 0 ? ACTION : TEXT);
        text(tr("source") + " " + lot.stack.stackSize + " → " + (lot.stack.stackSize - debit), 204, y + 11, TEXT);
    }

    private void balance(Pos pos, int stock, int debit, int y) {
        text(direction(pos), 204, y, MUTED);
        alignRight("+" + debit, 295, y, debit > 0 ? ACTION : TEXT);
        text(stock + " → " + (stock - debit), 204, y + 11, TEXT);
    }

    private void line(int lane, Row row, int wanted, int move) {
        int y = 24 + lane * 60;
        FabricationPlan.Lane recipe = row.recipes[lane].lanes[lane];
        int need = row.required(lane, wanted);
        int held = row.stored;
        if (page.sharedPool()) {
            // Draw existing stock only once, allocating it in machine order.
            int prior = lane == 0 ? 0 : Math.max(0, row.required(0, order.wanted));
            held = Math.min(Math.max(0, held - prior), Math.max(0, need));
            move = need < 0 ? -1 : need - held;
        }
        String amounts = held + " / " + (need > 0 ? Integer.toString(need) : "—");
        text(I18n.format(lane == 0 ? "gtie.pair.bend" : "gtie.pair.wire", recipe.selector), 9, y + 3, MUTED);
        alignRight(tr("held"), 192, y + 3, MUTED);
        text(fit(name(row.stack), 178 - Scada.width(amounts)), 9, y + 16, TEXT);
        alignRight(amounts, 192, y + 16, TEXT);
        drawRect(9, y + 28, 183, 4, RULE);
        int fill = need > 0 ? Math.min(held, need) * 183 / need : 0;
        if (fill > 0) drawRect(9, y + 28, fill, 4, ACTION);
        if (timing != null && savedOrder() && move > 0) {
            for (int x = fill; x < 183; x += 4) drawRect(9 + x, y + 28, Math.min(2, 183 - x), 4, INCOMING);
        }
        int output = order.cycles(lane) * (recipe.forecast.stackSize / recipe.cycles);
        String product = output == 0 ? "—"
            : output == wanted ? "× " + wanted : wanted + " → " + output + " (+" + (output - wanted) + ")";
        text(fit(name(recipe.forecast), 178 - Scada.width(product)), 9, y + 40, TEXT);
        alignRight(product, 192, y + 40, TEXT);
        drawRect(199, y, 101, 54, SURFACE);
        if (editing) {
            text(sourceLabel(row), 204, y + 5, MUTED);
            alignRight(move < 0 ? "—" : "+" + move, 295, y + 5, move > 0 ? ACTION : TEXT);
            text(plain("gtie.pair.wanted"), 207, y + 21, TEXT);
            text("/ " + recipe.forecast.stackSize, 250, y + 39, MUTED);
        } else if (page.sharedPool() && lane == 0) {
            text(tr("common"), 204, y + 5, TEXT);
            text(tr("held"), 204, y + 21, MUTED);
            alignRight(row.stored + " / " + (row.stored + order.count), 295, y + 37, ACTION);
        } else if (page.pool != null && !row.inletOnly()) {
            if (page.sharedPool()) move = order.count;
            BufferOffer.Pool pool = page.sourcePool(row);
            if (page.pairedLots() && !pool.local()) {
                int first = pool.stock(true);
                int debit = Math.min(move, first);
                balance(pool.first, first, debit, y + 3);
                drawRect(204, y + 26, 91, 1, RULE);
                balance(pool.second, pool.stock(false), move - debit, y + 30);
            } else if (pool.lots.size() > 2) {
                int index = lotIndex[lane];
                lot(pool.first, pool.lots.get(index), pool.debit(index, move), y + 3);
            } else {
                int first = pool.firstDebit(move);
                lot(pool.first, pool.a, first, y + 3);
                if (pool.b != null) {
                    drawRect(204, y + 26, 91, 1, RULE);
                    lot(pool.second, pool.b, move - first, y + 30);
                }
            }
        } else {
            text(
                page.gathering() ? sourceLabel(row) : move == 0 ? tr("covered") : tr("move"),
                204,
                y + 6,
                move == 0 ? GOOD : WARN);
            alignRight("+" + move, 295, y + 20, move == 0 ? GOOD : ACTION);
            text(
                move == 0 ? tr("keep")
                    : tr("source") + " " + row.stack.stackSize + " → " + (row.stack.stackSize - move),
                204,
                y + 36,
                MUTED);
        }
        drawRect(8, y + 56, 292, 1, RULE);
    }
}
