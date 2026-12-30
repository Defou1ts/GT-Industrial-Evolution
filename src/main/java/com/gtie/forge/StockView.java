package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.List;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IDrawable;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.GuiDraw;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.sizer.Unit;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.forge.StockReview.Row;
import com.gtie.forge.StockUI.Line;
import com.gtie.forge.StockUI.Sync;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class StockView extends Widget<StockView> {

    private static final int COMPACT = 306, WIDE = 404, HEIGHT = 220, STRIDE = 38;
    private static final Pattern NUMBER = Pattern.compile("[0-9]{1,6}");

    static final class Page {

        final long revision;
        final int x, y, z;
        final StockReview review;
        final ItemStack[] icons;
        final String[] names;
        final int[] masks;
        StockInput[] refill;
        StockDelivery[] deliveries = new StockDelivery[0];
        private final long received = System.nanoTime();

        private Page(PacketBuffer in, boolean me) {
            revision = in.readLong();
            x = in.readInt();
            y = in.readInt();
            z = in.readInt();
            int count = in.readUnsignedByte();
            review = new StockReview(count, me && in.readBoolean());
            names = new String[count];
            icons = new ItemStack[count];
            masks = new int[count];
        }

        static Page read(PacketBuffer in, boolean me) {
            if (in.readableBytes() < (me ? 22 : 21)) return null;
            Page page = new Page(in, me);
            int count = page.names.length;
            if (count > StockTargets.LIMIT) return null;
            for (int i = 0; i < count; i++) {
                if (in.readableBytes() < (me ? 40 : 19)) return null;
                Item item = Item.getItemById(in.readInt());
                int damage = in.readInt();
                boolean tagged = in.readBoolean();
                int goal = in.readInt();
                StockPlan plan = me ? new StockPlan(in.readLong(), in.readLong(), in.readLong())
                    : new StockPlan(in.readInt(), 0, 0);
                int state = me ? in.readUnsignedByte() : 0;
                int mask = in.readUnsignedShort();
                if (state >= Line.values().length || item == null
                    || goal < 1
                    || goal > StockTargets.MAX_GOAL
                    || plan.held < (me ? -1 : 0)
                    || plan.incoming < -1
                    || plan.batch < StockPlan.VARIABLE
                    || mask > 511) return null;
                Line line = Line.values()[state];
                StockInput[] inputs = line.hasInput() ? StockInput.readAll(in, line.multiple()) : null;
                StockCapacity capacity = line == Line.CPU_SMALL ? StockCapacity.read(in) : null;
                int production = 0;
                if (plan.batch == StockPlan.VARIABLE && line == Line.READY) {
                    if (in.readableBytes() < Integer.BYTES) return null;
                    production = in.readInt();
                }
                if (!page.review.add(i, new Row(plan, goal, line, inputs, capacity, production))) return null;
                page.masks[i] = mask;
                // The wire format deliberately omits NBT. Do not invent an icon for a tagged variant.
                ItemStack stack = new ItemStack(item, 1, damage);
                if (!tagged) page.icons[i] = stack;
                String slot = mask == 0 ? "" : "[" + (Integer.numberOfTrailingZeros(mask) + 1) + "] ";
                page.names[i] = slot + name(stack) + (tagged ? " *" : "");
            }
            if (me && in.isReadable() && in.getUnsignedByte(in.readerIndex()) == StockReview.DEBITS) {
                in.skipBytes(1);
                if (!page.review.readDebits(in)) return null;
            }
            if (me && in.isReadable() && in.getUnsignedByte(in.readerIndex()) == 0) {
                in.skipBytes(1);
                if (!page.review.canRefill()) return null;
                page.refill = StockInput.readList(in, 1);
                if (page.refill == null) return null;
            }
            if (in.readableBytes() > 0) {
                int size = in.readUnsignedByte();
                if (!me || size == 0 || size > StockLedger.LIMIT || in.readableBytes() != size * StockDelivery.BYTES)
                    return null;
                page.deliveries = new StockDelivery[size];
                for (int i = 0; i < size; i++) {
                    page.deliveries[i] = StockDelivery.read(in);
                    if (page.deliveries[i] == null) return null;
                }
            }
            return page;
        }

        boolean fresh() {
            return System.nanoTime() - received < 2000000000L;
        }
    }

    private static String name(ItemStack stack) {
        return stack == null ? "-"
            : EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private static String tr(String key, Object... args) {
        return I18n.format("gtie.stock." + key, args);
    }

    private static String amount(long value) {
        return value < 0 ? "?" : Long.toString(value);
    }

    private enum Step {
        LIST,
        EDIT,
        REVIEW,
        DELIVERIES
    }

    private final Sync sync;
    private final TextFieldWidget goal = new TextFieldWidget().setMaxLength(6)
        .setPattern(Pattern.compile("[0-9]*"));
    private Step step;
    private int deliveryIndex, inputPage, refillIndex;
    private int selected = -1, detail = -1;
    private Page drawn, waiting;

    private StockView(Sync sync) {
        this.sync = sync;
        step = sync.me ? Step.LIST : Step.EDIT;
    }

    static void populate(ModularPanel panel, Sync sync) {
        StockView view = new StockView(sync);
        panel.width(
            () -> panel.getScreen()
                .getScreenArea()
                .w() >= WIDE + 8 ? WIDE : COMPACT,
            Unit.Measure.PIXEL)
            .height(HEIGHT)
            // Keep the hotbar controls above NEI's bottom buttons at 320 × 240.
            .topRel(0.5f, -6, 0.5f)
            .background(new Rectangle().color(CANVAS));
        panel.child(
            view.pos(0, 0)
                .widthRel(1)
                .height(HEIGHT));
        panel.child(ButtonWidget.panelCloseButton());
        view.controls(panel);
    }

    private boolean editing() {
        return detail < 0 && step == Step.EDIT;
    }

    private boolean wide() {
        return getArea().w() >= WIDE;
    }

    private boolean editingRow(int i) {
        return editing() && drawn != null && i < drawn.names.length;
    }

    private boolean current() {
        Page live = sync.visible();
        return drawn != null && live != null && drawn.revision == live.revision && waiting == null;
    }

    private boolean change(Step next) {
        if (goal.isFocused()) getContext().removeFocus();
        detail = -1;
        selected = -1;
        goal.getStringValue()
            .setStringValue("");
        goal.setText("");
        deliveryIndex = 0;
        refillIndex = 0;
        step = next;
        return true;
    }

    private ItemStack sample() {
        return selected < 0 ? null : Minecraft.getMinecraft().thePlayer.inventory.mainInventory[selected];
    }

    private String editHint() {
        ItemStack stack = sample();
        if (selected < 0) return "help";
        if (stack == null || stack.getItem() == GtieMod.configurationTool) return "pick";
        if (drawn != null && drawn.names.length == StockTargets.LIMIT) {
            boolean matches = false;
            for (int mask : drawn.masks) matches |= (mask & 1 << selected) != 0;
            if (!matches) return "full";
        }
        if (!NUMBER.matcher(goal.getText())
            .matches() || Integer.parseInt(goal.getText()) == 0) return "enter";
        return "save_hint";
    }

    private boolean edit(int slot, int units) {
        if (!current() || !sync.request(drawn, slot, units)) return false;
        waiting = drawn;
        return change(Step.EDIT);
    }

    private boolean review() {
        if (!current()) return false;
        if (drawn.review.enabled(false)) {
            if (!sync.order(drawn, false)) return false;
            waiting = drawn;
        }
        return change(Step.REVIEW);
    }

    private boolean canSelect() {
        return step != Step.EDIT && drawn != null && drawn.review.selectable(detail);
    }

    private boolean reviewOne() {
        if (!current() || !canSelect() || !sync.single(drawn, detail)) return false;
        waiting = drawn;
        return change(Step.REVIEW);
    }

    private boolean confirm() {
        if (step != Step.REVIEW || detail >= 0 || !current() || !drawn.review.enabled(true) || !sync.order(drawn, true))
            return false;
        waiting = drawn;
        return change(Step.LIST);
    }

    private boolean hasDeliveries() {
        return drawn != null && drawn.deliveries.length > 0;
    }

    private StockDelivery delivery() {
        return hasDeliveries() && deliveryIndex < drawn.deliveries.length ? drawn.deliveries[deliveryIndex] : null;
    }

    private boolean acknowledge() {
        if (!current() || step != Step.DELIVERIES || !sync.acknowledge(drawn, deliveryIndex)) return false;
        waiting = drawn;
        // A second click must not clear the next receipt when rows shift.
        return drawn.deliveries.length == 1 || change(Step.LIST);
    }

    private void controls(ModularPanel panel) {
        for (int i = 0; i < StockTargets.LIMIT; i++) {
            int row = i, y = 34 + STRIDE * row;
            panel.child(
                new ButtonWidget<>().pos(6, y)
                    .height(36)
                    .width(() -> getArea().w() - (wide() && sync.me ? 165 : 38), Unit.Measure.PIXEL)
                    .background(IDrawable.NONE)
                    .hoverBackground((context, x, y1, w, h, theme) -> drawRect(x, y1, 2, h, ACTION))
                    .setEnabledIf(
                        w -> step != Step.DELIVERIES && detail < 0 && drawn != null && row < drawn.names.length)
                    .tooltipDynamic(t -> {
                        if (drawn != null && row < drawn.names.length
                            && Scada.width(drawn.names[row]) > nameWidth(row)) {
                            t.addLine(IKey.str(drawn.names[row]));
                        }
                        if (drawn != null && row < drawn.names.length) {
                            StockInput[] inputs = drawn.review.rows[row].inputs;
                            if (inputs != null) for (int slot = 0; slot < Math.min(2, inputs.length); slot++)
                                t.addLine(IKey.str(inputName(inputs[slot])));
                            if (inputs != null && inputs.length > 2)
                                t.addLine(IKey.str(tr("more_inputs", inputs.length)));
                        }
                    })
                    .tooltipAutoUpdate(true)
                    .onMousePressed(key -> {
                        if (key != 0 || !current() || row >= drawn.names.length) return false;
                        if (goal.isFocused()) getContext().removeFocus();
                        inputPage = 0;
                        detail = row;
                        return true;
                    }));
            panel.child(
                button(() -> "×", this::current, () -> false, () -> edit(row, 0)).right(8)
                    .top(y + 8)
                    .size(20, 20)
                    .setEnabledIf(w -> editingRow(row))
                    .tooltipDynamic(t -> t.addLine(IKey.lang("gtie.stock.remove"))));
        }
        for (int i = 0; i < 9; i++) {
            int slot = i;
            panel.child(
                button(
                    () -> (selected == slot ? "[" + (slot + 1) + "]" : String.valueOf(slot + 1)),
                    this::current,
                    () -> false,
                    () -> {
                        selected = slot;
                        return true;
                    }).pos(7 + 20 * i, 194)
                        .size(19, 19)
                        .setEnabledIf(w -> editing())
                        .tooltipDynamic(
                            t -> t.addLine(
                                IKey.str(name(Minecraft.getMinecraft().thePlayer.inventory.mainInventory[slot]))))
                        .tooltipAutoUpdate(true));
        }
        goal.hintText(tr("goal"))
            .hintColor(MUTED)
            .setTextColor(TEXT);
        goal.background((context, x, y, w, h, theme) -> {
            drawRect(x, y, w, h, goal.isFocused() ? ACTION : MUTED);
            drawRect(x + 1, y + 1, w - 2, h - 2, CANVAS);
        });
        panel.child(
            goal.pos(189, 194)
                .size(48, 19)
                .setEnabledIf(w -> editing()));
        panel.child(
            button(
                () -> tr("save"),
                () -> current() && editHint().equals("save_hint"),
                () -> true,
                () -> edit(selected, Integer.parseInt(goal.getText()))).pos(240, 194)
                    .widthRelOffset(1, -247)
                    .height(19)
                    .setEnabledIf(w -> editing()));
        panel.child(button(() -> tr("back"), () -> true, () -> false, () -> {
            if (detail < 0) return change(Step.LIST);
            detail = -1;
            return true;
        }).pos(7, 194)
            .size(88, 19)
            .setEnabledIf(w -> detail >= 0 || step == Step.REVIEW || step == Step.DELIVERIES));
        if (!sync.me) return;
        panel.child(
            button(() -> tr("plan_one"), this::current, () -> true, this::reviewOne).pos(100, 194)
                .size(90, 19)
                .setEnabledIf(w -> canSelect()));
        panel.child(
            new ButtonWidget<>().pos(8, 173)
                .widthRelOffset(1, -106)
                .height(18)
                .background(IDrawable.NONE)
                .hoverBackground(IDrawable.NONE)
                .setEnabledIf(w -> refillCount() > 0)
                .tooltipDynamic(
                    t -> {
                        if (refillIndex < refillCount()) t.addLine(IKey.str(inputName(drawn.refill[refillIndex])));
                    })
                .tooltipAutoUpdate(true));
        for (int direction : new int[] { -1, 1 }) {
            panel.child(
                button(
                    () -> direction < 0 ? "<" : ">",
                    () -> current() && refillIndex + direction >= 0 && refillIndex + direction < refillCount(),
                    () -> false,
                    () -> {
                        refillIndex += direction;
                        return true;
                    }).right(direction < 0 ? 71 : 7)
                        .top(173)
                        .size(25, 18)
                        .setEnabledIf(w -> refillCount() > 1));
        }
        for (int i = 0; i < 2; i++) {
            int slot = i;
            panel.child(
                new ButtonWidget<>().pos(8, 160 + 17 * slot)
                    .widthRelOffset(1, -16)
                    .height(16)
                    .background(IDrawable.NONE)
                    .hoverBackground(IDrawable.NONE)
                    .setEnabledIf(w -> detailInput(slot) != null)
                    .tooltipDynamic(t -> {
                        StockInput item = detailInput(slot);
                        if (item != null) t.addLine(IKey.str(inputName(item)));
                    })
                    .tooltipAutoUpdate(true));
        }
        for (int direction : new int[] { -1, 1 }) {
            panel.child(
                button(
                    () -> direction < 0 ? "<" : ">",
                    () -> current() && inputPage + direction >= 0 && inputPage + direction < inputPages(),
                    () -> false,
                    () -> {
                        inputPage += direction;
                        return true;
                    }).right(direction < 0 ? 79 : 7)
                        .top(194)
                        .size(26, 19)
                        .setEnabledIf(w -> inputPages() > 1));
        }
        panel.child(
            button(
                () -> tr("deliveries") + "  " + (drawn == null ? 0 : drawn.deliveries.length),
                this::current,
                () -> false,
                () -> change(Step.DELIVERIES)).right(7)
                    .top(151)
                    .size(96, 19)
                    .setEnabledIf(w -> step == Step.LIST && detail < 0 && hasDeliveries()));
        for (int direction : new int[] { -1, 1 }) {
            panel.child(
                button(
                    () -> direction < 0 ? "<" : ">",
                    () -> current() && deliveryIndex + direction >= 0
                        && deliveryIndex + direction < drawn.deliveries.length,
                    () -> false,
                    () -> {
                        deliveryIndex += direction;
                        return true;
                    }).right(direction < 0 ? 79 : 7)
                        .top(194)
                        .size(26, 19)
                        .setEnabledIf(w -> step == Step.DELIVERIES && hasDeliveries() && drawn.deliveries.length > 1));
        }
        panel.child(
            button(
                () -> tr("dismiss"),
                () -> current() && delivery() != null && delivery().canClear(),
                () -> true,
                this::acknowledge).pos(7, 168)
                    .size(146, 19)
                    .setEnabledIf(w -> step == Step.DELIVERIES && delivery() != null && delivery().canClear()));
        panel.child(
            new ButtonWidget<>().pos(8, 42)
                .widthRelOffset(1, -16)
                .height(26)
                .background(IDrawable.NONE)
                .hoverBackground(IDrawable.NONE)
                .setEnabledIf(w -> step == Step.DELIVERIES && delivery() != null)
                .tooltipDynamic(t -> {
                    StockDelivery d = delivery();
                    if (d != null) t.addLine(IKey.str(deliveryName(d)));
                })
                .tooltipAutoUpdate(true));
        panel.child(
            button(() -> tr("back"), () -> true, () -> false, () -> change(Step.LIST)).right(7)
                .top(152)
                .size(70, 18)
                .setEnabledIf(w -> editing()));
        panel.child(
            button(
                () -> tr("edit"),
                this::current,
                () -> drawn != null && drawn.names.length == 0,
                () -> change(Step.EDIT)).pos(7, 194)
                    .size(112, 19)
                    .setEnabledIf(w -> step == Step.LIST && detail < 0));
        panel.child(
            button(
                this::reviewLabel,
                () -> current() && drawn.names.length > 0,
                () -> drawn != null && (drawn.review.enabled(false) || drawn.review.enabled(true)),
                this::review).right(7)
                    .top(194)
                    .size(164, 19)
                    .setEnabledIf(
                        w -> detail < 0 && (step == Step.LIST || step == Step.REVIEW && drawn != null
                            && drawn.review.enabled(false)
                            && !drawn.review.enabled(true))));
        // Deliberately different hit boxes: a second click on review cannot approve an order.
        panel.child(
            button(this::confirmLabel, () -> current() && drawn.review.enabled(true), () -> true, this::confirm)
                .right(7)
                .top(151)
                .size(164, 20)
                .setEnabledIf(w -> step == Step.REVIEW && detail < 0));
    }

    private String confirmLabel() {
        if (drawn == null) return tr("offline");
        if (waiting != null) return tr("refresh");
        if (!drawn.review.enabled(true)) return tr(drawn.review.calculating ? "state.calculating" : "no_ready");
        return tr("confirm", drawn.review.total());
    }

    private String reviewLabel() {
        if (drawn == null || drawn.names.length == 0) return tr("order");
        StockReview review = drawn.review;
        if (review.deferred) return tr("plan_all");
        String label = tr(review.refusedOnly() ? "plan_refused" : review.enabled(false) ? "plan" : "order");
        return review.total() > 0 ? label + "  ·  " + review.total() : label;
    }

    private int rowEnd() {
        if (step == Step.EDIT) return getArea().w() - 32;
        return getArea().w() - (wide() && sync.me ? 159 : 8);
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawn = sync.visible();
        if (waiting != null && (drawn == null || drawn.revision != waiting.revision || !waiting.fresh()))
            waiting = null;
        int w = getArea().w();
        String source = tr(sync.me ? "drive" : "chest");
        String status = tr(drawn == null ? "offline" : "online");
        if (drawn != null) source += "   " + drawn.x + "  " + drawn.y + "  " + drawn.z;
        text(fit(source, w - 46 - Scada.width(status)), 8, 8, TEXT);
        alignRight(status, w - 28, 8, drawn == null ? BLOCKED : GOOD);
        drawRect(7, 21, w - 14, 1, RULE);
        if (drawn == null) {
            text(tr("unread"), 10, 43, WARN);
            wrapped(tr(sync.me ? "denied" : "unknown"), 10, 61, w - 20, MUTED);
            return;
        }
        if (step == Step.DELIVERIES) {
            deliveries(context, w);
            return;
        }
        if (detail >= drawn.names.length) detail = -1;
        if (detail >= 0) {
            details(context, w);
            return;
        }
        StockReview review = drawn.review;
        if (review.rows.length == 0) {
            text(tr("empty"), 11, 46, TEXT);
            wrapped(tr("start"), 11, 65, w - 22, MUTED);
            text(tr("limit"), 11, 112, ACTION);
        } else {
            text(tr(step == Step.REVIEW && !wide() ? "order" : "sample"), 9, 25, MUTED);
            alignRight(tr("held") + " / " + tr("goal"), rowEnd() - 4, 25, MUTED);
            for (int i = 0; i < review.rows.length; i++) row(context, i);
            if (wide() && sync.me && !editing()) summary(context, w);
        }
        drawRect(7, 148, w - 14, 1, RULE);
        if (editing()) {
            String picked = selected < 0 ? tr("choose") : "[" + (selected + 1) + "] " + name(sample());
            text(fit(picked, w - (sync.me ? 90 : 16)), 8, 157, TEXT);
            wrapped(tr(editHint()), 8, 175, w - 16, MUTED);
        } else if (review.rows.length > 0) {
            boolean quoted = review.ready > 0;
            String total = tr(quoted ? "ready" : "estimate") + "  " + review.total();
            int right = w - (hasDeliveries() ? 109 : 8);
            String cpu = tr(review.freeCpu ? "cpu_free" : "cpu_busy");
            if (step == Step.LIST) {
                if (Scada.width(total) + Scada.width(cpu) + 14 > right) total = "Σ " + review.total();
                alignRight(cpu, right, 156, review.freeCpu ? MUTED : WARN);
            }
            text(total, 8, 156, quoted ? GOOD : TEXT);
            if (refillCount() > 0) refill(context, w);
            else wrapped(tr(waiting == null ? review.advice() : "refresh"), 8, 173, w - 16, MUTED);
            if (step == Step.REVIEW && (!review.enabled(false) || review.enabled(true)))
                alignRight(tr(review.freeCpu ? "cpu_free" : "cpu_busy"), w - 8, 199, review.freeCpu ? MUTED : WARN);
        }
    }

    private int refillCount() {
        return step == Step.REVIEW && detail < 0 && waiting == null && drawn != null && drawn.refill != null
            ? drawn.refill.length
            : 0;
    }

    private void refill(ModularGuiContext context, int w) {
        int count = refillCount();
        refillIndex = Math.min(refillIndex, count - 1);
        String label = tr("refill_all");
        int start = 15 + Scada.width(label);
        text(label, 8, 178, TEXT);
        ingredient(context, drawn.refill[refillIndex], start, 174, w - start - (count > 1 ? 100 : 8));
        if (count > 1) text((refillIndex + 1) + "/" + count, w - 67, 178, TEXT);
    }

    private static void wrapped(String message, int x, int y, int w, int color) {
        List<String> lines = font().listFormattedStringToWidth(message, w);
        for (String line : lines) {
            text(line, x, y, color);
            y += 10;
        }
    }

    private String count(int index) {
        Row row = drawn.review.rows[index];
        return amount(row.plan.held) + " / " + row.goal;
    }

    private int nameWidth(int index) {
        return rowEnd() - 4 - 32 - 6 - Scada.width(count(index));
    }

    private void row(ModularGuiContext context, int index) {
        Row row = drawn.review.rows[index];
        int y = 34 + STRIDE * index, end = rowEnd() - 4;
        int start = 32;
        if (drawn.icons[index] != null) {
            GuiDraw.drawItem(drawn.icons[index], 10, y + 8, 16, 16, context.getCurrentDrawingZ());
        } else text("*", 14, y + 12, MUTED);
        alignRight(count(index), end, y + 3, TEXT);
        text(fit(drawn.names[index], nameWidth(index)), start, y + 3, TEXT);
        int width = end - start;
        bar(row, start, y + 15, width);
        String shortage = tr("gap") + " " + amount(row.missing);
        int color = row.missing < 0 ? BLOCKED : row.missing > 0 ? WARN : GOOD;
        if (step == Step.REVIEW && !wide()) {
            String item = result(row);
            alignRight(item, end, y + 23, tint(row));
            int space = width - Scada.width(item) - 6;
            if (row.debit > 0) text(spendEffect(row), start, y + 23, tint(row));
            else if (row.inputs != null) inputLine(context, row.inputs, start, y + 19, space);
            else text(fit(remedy(row), space), start, y + 23, MUTED);
        } else {
            alignRight(shortage, end, y + 23, color);
            if (sync.me) {
                String incoming = tr("inbound") + " " + amount(row.plan.incoming);
                String state = tr(row.status());
                if (Scada.width(incoming + "   " + state + "   " + shortage) <= width) incoming += "   " + state;
                text(incoming, start, y + 23, row.plan.incoming < 0 || row.line == Line.REJECTED ? BLOCKED : INCOMING);
            } else text(tr("chest_only"), start, y + 23, MUTED);
        }
        drawRect(8, y + 36, end - 8, 1, RULE);
    }

    private static void bar(Row row, int start, int y, int width) {
        int held = row.heldWidth(width), covered = row.coveredWidth(width);
        if (held >= 0) {
            drawRect(start, y, width, 4, RULE);
            if (held > 0) drawRect(start, y, held, 4, ACTION);
            for (int pos = held; pos < covered; pos += 5)
                drawRect(start + pos, y, Math.min(3, covered - pos), 4, INCOMING);
        }
    }

    private static String inputName(StockInput input) {
        return input.missing + " × " + (input.tagged() ? "NBT · " : "") + name(input.sample);
    }

    // The public stack cannot render a private variant. Show the exact hotbar slot if available.
    private static void inputIcon(ModularGuiContext context, StockInput input, int x, int y) {
        if (!input.tagged()) GuiDraw.drawItem(input.sample, x, y, 16, 16, context.getCurrentDrawingZ());
        else text(input.hotbarSlot() == 0 ? "*" : "[" + input.hotbarSlot() + "]", x, y + 4, WARN);
    }

    private static void inputLine(ModularGuiContext context, StockInput[] inputs, int x, int y, int width) {
        if (inputs.length == 1) {
            ingredient(context, inputs[0], x, y, width);
            return;
        }
        // Show both counts in the review whenever they fit. Never truncate an amount.
        int total = 0;
        for (int i = 0; i < 2; i++) total += 28 + Scada.width(Long.toString(inputs[i].missing));
        String more = inputs.length > 2 ? "+" + (inputs.length - 2) : "";
        if (total + Scada.width(more) > width) {
            text(fit(tr("more_inputs", inputs.length), width), x, y + 4, WARN);
            return;
        }
        for (int i = 0; i < 2; i++) {
            inputIcon(context, inputs[i], x, y);
            String count = Long.toString(inputs[i].missing);
            text(count, x + 20, y + 4, WARN);
            x += 28 + Scada.width(count);
        }
        if (!more.isEmpty()) text(more, x, y + 4, WARN);
    }

    private static void ingredient(ModularGuiContext context, StockInput input, int x, int y, int width) {
        inputIcon(context, input, x, y);
        String count = Long.toString(input.missing);
        int space = width - 20;
        String label = Scada.width(count + " × …") <= space ? fit(inputName(input), space) : count;
        text(label, x + 20, y + 4, WARN);
    }

    private static String remedy(Row row) {
        if (row.inputs != null) return inputName(row.inputs[0]);
        if (row.capacity != null) return tr("cpu_bytes", row.capacity.available, row.capacity.required);
        if ("yield".equals(row.remedy())) return tr("yield", row.missing, row.rounded - row.missing);
        return row.remedy()
            .equals("batch") ? tr("batch", row.plan.batch, amount(row.rounded)) : tr(row.remedy());
    }

    private static String spendEffect(Row row) {
        return row.afterGap() > 0 ? tr("after_gap", row.afterGap()) : tr("still_covered");
    }

    private String result(Row row) {
        if (row.debit > 0) return "-" + row.debit;
        if (drawn.review.refusedOnly()) return tr(row.status());
        long units = row.units(drawn.review.ready > 0);
        return units > 0 ? "+" + units : tr(row.status());
    }

    private static int tint(Row row) {
        if (row.debit > 0) return row.afterGap() > 0 ? WARN : GOOD;
        if (row.line == Line.DEFERRED) return MUTED;
        if (row.line == Line.TRACKED || row.line == Line.CALCULATING) return INCOMING;
        if (row.line == Line.COMPLETE_SHORT || row.line == Line.DEPENDENT
            || row.line.shared()
            || row.capacity != null
            || row.line == Line.EXPIRED) return WARN;
        if (row.line == Line.CHECK || row.line == Line.CANCELLED) return BLOCKED;
        if (row.missing == 0) return GOOD;
        return row.units(false) > 0 || row.line == Line.READY ? ACTION : BLOCKED;
    }

    private void summary(ModularGuiContext context, int w) {
        int x = w - 149, end = w - 12;
        drawRect(x - 5, 24, end - x + 10, 122, SURFACE);
        text(tr("order"), x, 28, MUTED);
        alignRight("Σ " + drawn.review.total(), end, 28, ACTION);
        for (int i = 0; i < drawn.names.length; i++) {
            Row row = drawn.review.rows[i];
            int y = 44 + 34 * i;
            String result = result(row);
            text(fit(drawn.names[i], end - x - Scada.width(result) - 5), x, y, TEXT);
            alignRight(result, end, y, tint(row));
            if (row.debit > 0) text(spendEffect(row), x, y + 11, tint(row));
            else if (row.inputs != null) inputLine(context, row.inputs, x, y + 10, end - x);
            else if (row.capacity != null) text(fit(remedy(row), end - x), x, y + 11, WARN);
            else wrapped(remedy(row), x, y + 11, end - x, MUTED);
        }
    }

    private static String deliveryName(StockDelivery d) {
        return name(d.sample) + (d.tagged ? " *" : "");
    }

    private void deliveries(ModularGuiContext context, int w) {
        if (!hasDeliveries()) {
            text(tr("unlisted"), 9, 28, TEXT);
            text(tr("no_deliveries"), 9, 56, GOOD);
            return;
        }
        deliveryIndex = Math.min(deliveryIndex, drawn.deliveries.length - 1);
        StockDelivery d = delivery();
        if (d.ordered > 0) {
            text(tr(d.state == Line.CANCELLED ? "last_report" : "job_report"), 9, 28, TEXT);
            alignRight(amount(d.reported) + " / " + d.ordered, w - 9, 28, d.reported < 0 ? WARN : INCOMING);
        } else text(tr("unlisted"), 9, 28, TEXT);
        if (drawn.deliveries.length > 1)
            alignRight((deliveryIndex + 1) + "/" + drawn.deliveries.length, w - 36, 199, MUTED);
        drawRect(7, 42, w - 14, 27, SURFACE);
        if (!d.tagged) GuiDraw.drawItem(d.sample, 11, 47, 16, 16, context.getCurrentDrawingZ());
        else text("*", 15, 51, MUTED);
        text(fit(deliveryName(d), w - 46), 33, 51, TEXT);
        int width = w - 18;
        Row row = new Row(new StockPlan(d.held, d.incoming, 0), (int) d.expected, d.state);
        bar(row, 9, 71, width);
        metric("expected", d.expected, 81, w);
        metric("held", d.held, 94, w);
        metric("network_incoming", d.incoming, 107, w);
        drawRect(7, 120, w - 14, 1, RULE);
        if (d.state == Line.CANCELLED || d.state == Line.COMPLETE_SHORT) {
            text(tr(row.status()), 9, 127, WARN);
            wrapped(tr(d.state == Line.CANCELLED ? "cancel_hint" : "return_hint"), 9, 141, width, MUTED);
            return;
        }
        boolean filled = d.state == Line.FILLED, active = d.state == Line.TRACKED;
        text(
            tr(filled ? "stock_seen" : active ? "state.tracked" : "state.check"),
            9,
            127,
            filled ? GOOD : active ? INCOMING : WARN);
        wrapped(tr(filled ? "dismiss_hint" : active ? "delivery_wait" : "delivery_check"), 9, 141, width, MUTED);
    }

    private int inputPages() {
        if (drawn == null || detail < 0 || detail >= drawn.names.length) return 0;
        StockInput[] inputs = drawn.review.rows[detail].inputs;
        return inputs == null ? 0 : (inputs.length + 1) / 2;
    }

    private StockInput detailInput(int slot) {
        if (inputPages() == 0) return null;
        StockInput[] inputs = drawn.review.rows[detail].inputs;
        int index = inputPage * 2 + slot;
        return index < inputs.length ? inputs[index] : null;
    }

    private void details(ModularGuiContext context, int w) {
        Row row = drawn.review.rows[detail];
        wrapped(drawn.names[detail], 9, 30, w - 18, TEXT);
        metric("held", row.plan.held, 70, w);
        metric("goal", row.goal, 83, w);
        metric("gap", row.missing, 96, w);
        if (sync.me) {
            metric("inbound", row.plan.incoming, 109, w);
            if (row.plan.batch == StockPlan.VARIABLE) text(tr("mixed"), 9, 122, INCOMING);
            else metric("lot", row.plan.batch, 122, w);
            metric("rounded", row.rounded, 135, w);
            if (row.debit > 0) {
                metric("spent", row.debit, 151, w);
                metric("after_stock", row.plan.held - row.debit, 164, w);
                metric("after_short", row.afterGap(), 177, w);
            } else if (row.capacity != null) {
                metric("cpu_required", row.capacity.required, 151, w);
                metric("cpu_available", row.capacity.available, 164, w);
                text(tr("cpu_expand"), 9, 179, WARN);
            } else if (row.inputs != null) {
                boolean tagged = false;
                for (StockInput item : row.inputs) tagged |= item.tagged();
                text(
                    tr(tagged ? "match_variant" : row.line.shared() ? "shared_at_review" : "input_at_review"),
                    9,
                    150,
                    WARN);
                inputPage = Math.min(inputPage, inputPages() - 1);
                if (row.inputs.length > 1) {
                    for (int slot = 0; slot < 2; slot++) {
                        StockInput item = detailInput(slot);
                        if (item != null) ingredient(context, item, 9, 160 + 17 * slot, w - 18);
                    }
                    if (inputPages() > 1) text((inputPage + 1) + " / " + inputPages(), w - 74, 199, TEXT);
                    return;
                }
                inputIcon(context, row.inputs[0], 9, 164);
                List<String> lines = font().listFormattedStringToWidth(remedy(row), w - 38);
                for (int i = 0; i < Math.min(3, lines.size()); i++) {
                    String part = lines.get(i);
                    if (i == 2 && lines.size() > 3) part = fit(part, w - 50) + "...";
                    text(part, 29, 165 + i * 10, TEXT);
                }
            } else {
                text(tr(row.status()), 9, 151, tint(row));
                wrapped(remedy(row), 9, 165, w - 18, MUTED);
            }
        } else wrapped(tr("local"), 9, 126, w - 18, MUTED);
        if (!canSelect()) alignRight(tr("choose"), w - 9, 199, MUTED);
    }

    private static void metric(String key, long value, int y, int w) {
        text(tr(key), 9, y, MUTED);
        alignRight(amount(value), w - 9, y, TEXT);
    }
}
