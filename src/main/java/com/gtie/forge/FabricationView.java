package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.regex.Pattern;

import net.minecraft.client.resources.I18n;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.drawable.Rectangle;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
final class FabricationView {

    private static String caption(String key, Object... args) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(I18n.format(key, args));
    }

    private FabricationView() {}

    // Keep every digit of both the destination and cost even at the world border.
    static String inletLabel(Pos inlet, String source, String cost) {
        return Scada.width(source) + 6 + Scada.width(cost) <= 291 ? source : inlet.x + " " + inlet.y + " " + inlet.z;
    }

    private static String stack(ItemStack item) {
        if (item == null) return "–";
        return item.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(item.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private static final class Editor {

        private static final Pattern DIGITS = Pattern.compile("[0-9]{1,2}");
        private final TextFieldWidget[] fields = new TextFieldWidget[2];
        private final TextFieldWidget[] targets = new TextFieldWidget[2];
        private FabricationPlan route, order;
        private int bend = -1, wire = -1;

        Editor(FabricationPlan plan, FabricationPlan initial) {
            route = plan;
            order = initial;
        }

        void choose(FabricationPlan next, int bendCount, int wireCount) {
            route = next;
            bend = wire = -1;
            order = null;
            if (route.includes(0)) set(0, bendCount);
            if (route.includes(1)) set(1, wireCount);
        }

        // TextFieldWidget.setText updates the display without firing a user edit. Update its backing value too.
        private static void write(TextFieldWidget field, int amount) {
            String text = amount == 0 ? "" : Integer.toString(amount);
            field.getStringValue()
                .setStringValue(text);
            field.setText(text);
        }

        private void set(int lane, int count) {
            write(targets[lane], 0);
            write(fields[lane], count);
        }

        private static int number(TextFieldWidget field) {
            String text = field.getText();
            return DIGITS.matcher(text)
                .matches() ? Integer.parseInt(text) : 0;
        }

        private TextFieldWidget quantity(int lane, boolean output, String initial) {
            return new TextFieldWidget() {

                @Override
                protected void onTextChanged() {
                    super.onTextChanged();
                    if (!isFocused()) return;
                    if (output) write(fields[lane], route.lanes[lane].cyclesFor(number(this)));
                    else write(targets[lane], 0);
                }
            }.setMaxLength(6)
                .setPattern(Pattern.compile("[0-9]*"))
                .value(new StringValue(initial));
        }

        private int count(int lane) {
            if (!route.includes(lane)) return 0;
            int value = number(fields[lane]);
            // Refuse stale or mismatched edits even if focus changes before the next frame.
            if (!targets[lane].getText()
                .isEmpty() && value != route.lanes[lane].cyclesFor(number(targets[lane]))) return 0;
            return value;
        }

        private int limit(int lane) {
            return route.maximum(lane, fields[1 - lane] == null ? 1 : count(1 - lane));
        }

        FabricationPlan order() {
            if (!route.section()) return route;
            int a = count(0), b = count(1);
            if (a != bend || b != wire) {
                bend = a;
                wire = b;
                order = route.select(bend, wire);
            }
            return order;
        }

        String amount(int lane, boolean input) {
            FabricationPlan current = order();
            if (current == null) return "–";
            Lane row = current.lanes[lane];
            return stack(input ? row.feed : row.forecast);
        }

        String balance(int lane) {
            FabricationPlan current = order();
            if (current == null) return "";
            ItemStack spare = current.remaining(lane, true);
            Lane row = current.lanes[lane];
            return I18n.format(
                "gtie.pair.balance",
                current.slot(lane) + 1,
                spare == null ? 0 : spare.stackSize,
                (long) row.cycles * row.rate * row.ticks);
        }

        String surplus(int lane) {
            FabricationPlan current = order();
            if (current == null || targets[lane].getText()
                .isEmpty()) return "";
            int extra = current.lanes[lane].forecast.stackSize - number(targets[lane]);
            String label = I18n.format("gtie.pair.surplus", extra);
            return Scada.width(label) <= 35 ? label : "+" + extra;
        }

        void controls(ParentWidget<?> panel, int lane, int y) {
            panel.child(TerminalView.label(IKey.lang("gtie.pair.cycles"), 11, y + 4, 38, TEXT));
            // A reviewed selection has exact cycles but no display targets. Only a fresh quote uses defaults.
            int cycles = order == route ? route.initialCycles(lane) : order.lanes[lane].cycles;
            fields[lane] = quantity(lane, false, Integer.toString(cycles));
            int target = order == route && route.supply != null ? 0 : route.target(lane);
            targets[lane] = quantity(lane, true, target == 0 ? "" : Integer.toString(target));
            panel.child(
                fields[lane].pos(50, y)
                    .size(25, 17));
            panel.child(TerminalView.label(IKey.dynamic(() -> "/ " + limit(lane)), 78, y + 4, 25, TEXT));
            panel.child(button(() -> "1/2", () -> limit(lane) >= 2, () -> false, () -> {
                set(lane, limit(lane) / 2);
                return true;
            }).pos(104, y)
                .size(24, 17));
            panel.child(button(() -> caption("gtie.pair.max"), () -> limit(lane) >= 1, () -> false, () -> {
                set(lane, limit(lane));
                return true;
            }).pos(130, y)
                .size(28, 17));
            panel.child(TerminalView.label(IKey.lang("gtie.pair.wanted"), 165, y + 4, 62, TEXT));
            panel.child(
                targets[lane].pos(229, y)
                    .size(31, 17));
            panel.child(TerminalView.label(IKey.dynamic(() -> {
                Lane row = route.lanes[lane];
                return "/ " + limit(lane) * (row.forecast.stackSize / row.cycles);
            }), 264, y + 4, 33, TEXT));
        }
    }

    private static void presets(ParentWidget<?> panel, FabricationPlan plan, FabricationPreset preset, Editor editor,
        FabricationUI.Sync sync, SupplyTargetsView totals) {
        if (preset == FabricationPreset.INVALID) {
            panel.child(TerminalView.label(IKey.lang("gtie.preset.invalid"), 9, 190, 290, TEXT));
            return;
        }
        panel.child(
            button(
                () -> caption(preset == FabricationPreset.EMPTY ? "gtie.preset.save" : "gtie.preset.replace"),
                () -> editor.order() != null,
                () -> false,
                () -> sync.submit(editor.route != plan, editor.order(), true)).pos(8, 186)
                    .size(143, 19));
        if (totals != null) {
            panel.child(button(() -> caption("gtie.batch.totals"), () -> true, () -> false, () -> {
                totals.manual = false;
                return true;
            }).pos(157, 186)
                .size(143, 19));
            return;
        }
        FabricationPlan route = preset.route(plan);
        if (route == null) {
            panel.child(
                TerminalView.label(
                    IKey.lang(preset == FabricationPreset.EMPTY ? "gtie.preset.empty" : "gtie.preset.blocked"),
                    158,
                    191,
                    141,
                    TEXT));
            return;
        }
        panel
            .child(button(() -> caption("gtie.preset.apply", preset.bend, preset.wire), () -> true, () -> false, () -> {
                editor.choose(route, preset.bend, preset.wire);
                return true;
            }).pos(157, 186)
                .size(143, 19));
    }

    static void populate(ModularPanel root, FabricationPlan plan, FabricationPreset preset, FabricationUI.Sync sync,
        FabricationUI.InventoryTransfer transfer) {
        if (plan == null) {
            root.child(ButtonWidget.panelCloseButton());
            return;
        }
        root.background(new Rectangle().color(CANVAS));
        if (plan.refill != null && !plan.refill.fromPreset) {
            class Refill extends ParentWidget<Refill> {

                boolean open = true;
            }
            Refill view = new Refill();
            root.child(
                view.pos(0, 0)
                    .size(308, FabricationUI.PAIR_HEIGHT)
                    .setEnabledIf(w -> view.open));
            checklist(view, plan.refill, transfer, root, sync.power, false);
            view.child(button(() -> caption("gtie.batch.edit"), () -> view.open, () -> false, () -> {
                view.open = false;
                return true;
            }).pos(198, 4)
                .size(82, 18));
            ParentWidget<?> other = new ParentWidget<>().pos(0, 0)
                .size(308, FabricationUI.PAIR_HEIGHT)
                .setEnabledIf(w -> !view.open);
            root.child(other);
            controls(other, plan, preset, sync, null);
        } else if (plan.recalled) {
            BatchReview review = new BatchReview(plan, plan.supply.order(plan), false, sync);
            root.child(review.pos(0, 0));
            if (plan.regular != null) {
                ParentWidget<?> other = new ParentWidget<>().pos(0, 0)
                    .size(308, FabricationUI.PAIR_HEIGHT)
                    .setEnabledIf(w -> !review.open);
                root.child(other);
                controls(other, plan.regular, preset, sync, null);
            }
        } else controls(root, plan, preset, sync, transfer);
        root.child(ButtonWidget.panelCloseButton());
    }

    /** Conditional on delivery, never a change to available stock or the next load. */
    static final class Projection {

        final int ready, pending, missing;

        Projection(SectionStatus.Snapshot snapshot, int index) {
            ItemStack product = snapshot.totals.products[index];
            ready = matching(snapshot.press, snapshot.mill, product, false);
            pending = matching(snapshot.press, snapshot.mill, product, true);
            int gap = snapshot.totals.stock.missing(index);
            missing = gap == 0 ? 0 : ready < 0 || pending < 0 ? -1 : Math.max(0, gap - ready - pending);
        }

        private static int matching(SectionStatus.Row press, SectionStatus.Row mill, ItemStack target, boolean cycle) {
            int a = count(press, target, cycle), b = count(mill, target, cycle);
            return a < 0 || b < 0 ? -1 : a + b;
        }

        private static int count(SectionStatus.Row row, ItemStack target, boolean cycle) {
            if ((cycle ? row.duration : row.output) == 0) return 0;
            ItemStack stack = cycle ? row.pending : row.delivery.product;
            if (stack == null) return -1;
            return stack.isItemEqual(target) ? stack.stackSize : 0;
        }
    }

    private enum MonitorPage {

        MACHINES("machines"),
        RESERVE("reserve"),
        OUTPUT("dispatch"),
        GOALS("goals");

        final String key;

        MonitorPage(String key) {
            this.key = "gtie.line." + key;
        }
    }

    static void monitor(ModularPanel panel, SectionStatus status) {
        panel.background(new Rectangle().color(CANVAS));
        class Monitor extends Widget<Monitor> {

            MonitorPage page = MonitorPage.MACHINES;

            boolean available(MonitorPage target) {
                SectionStatus.Snapshot snapshot = status.current();
                return target != MonitorPage.GOALS || page == target || snapshot != null && snapshot.totals != null;
            }

            MonitorPage primary() {
                if (page != MonitorPage.MACHINES) return page;
                SectionStatus.Snapshot snapshot = status.current();
                if (snapshot != null && snapshot.checkRoute()) return MonitorPage.OUTPUT;
                return available(MonitorPage.GOALS) ? MonitorPage.GOALS : MonitorPage.RESERVE;
            }

            void tab(MonitorPage target, int x, int width) {
                panel.child(
                    button(
                        () -> caption(page == target ? MonitorPage.MACHINES.key : target.key),
                        () -> available(target),
                        () -> primary() == target,
                        () -> {
                            page = page == target ? MonitorPage.MACHINES : target;
                            return true;
                        }).pos(x, 184)
                            .size(width, 21));
            }

            @Override
            public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
                SectionStatus.Snapshot snapshot = status.current();
                text(caption(page == MonitorPage.MACHINES ? "gtie.line.title" : page.key), 8, 9, TEXT);
                if (snapshot == null) {
                    text(caption("gtie.line.unknown"), 8, 38, WARN);
                    return;
                }
                alignRight(caption("gtie.line.live"), 281, 9, GOOD);
                if (page == MonitorPage.RESERVE) {
                    reserve(snapshot.press, "press", 27);
                    reserve(snapshot.mill, "mill", 95);
                    text(caption("gtie.line.localOnly"), 8, 167, MUTED);
                    return;
                }
                if (page == MonitorPage.OUTPUT) {
                    delivery(snapshot.press, "press", 27, snapshot.conflict);
                    delivery(snapshot.mill, "mill", 95, snapshot.conflict);
                    boolean scheduled = snapshot.press.outputCheck(snapshot.conflict) > 0
                        || snapshot.mill.outputCheck(snapshot.conflict) > 0;
                    text(
                        caption(
                            snapshot.conflict ? "gtie.line.capacity.clear"
                                : scheduled ? "gtie.line.early" : "gtie.line.dispatch.scope"),
                        8,
                        167,
                        snapshot.conflict ? WARN : MUTED);
                    return;
                }
                if (page == MonitorPage.GOALS) {
                    targets(snapshot);
                    return;
                }
                row(snapshot.press, "press", 27);
                row(snapshot.mill, "mill", 95);
                if (snapshot.checkRoute()) {
                    String warning = snapshot.conflict ? "gtie.line.capacity.check"
                        : snapshot.hasOutput() ? "gtie.line.dispatch.check" : "gtie.line.preview.check";
                    text(caption(warning), 8, 167, WARN);
                    return;
                }
                text(
                    caption(
                        snapshot.totals == null ? "gtie.line.noOrder"
                            : snapshot.idle() ? "gtie.line.again" : "gtie.line.readOnly"),
                    8,
                    167,
                    snapshot.idle() ? GOOD : MUTED);
            }

            private void delivery(SectionStatus.Row row, String machine, int y, boolean conflict) {
                SectionOutput delivery = row.route;
                String key = "gtie.line.dispatch." + delivery.path.name()
                    .toLowerCase(java.util.Locale.ROOT);
                if (row.preview() && delivery.path == SectionOutput.Path.OPEN) key = "gtie.line.preview.open";
                int color = conflict ? WARN
                    : delivery.path == SectionOutput.Path.OPEN ? GOOD
                        : delivery.path == SectionOutput.Path.EMPTY ? MUTED : WARN;
                drawRect(8, y - 3, 292, 1, RULE);
                text(caption("gtie.batch." + machine), 9, y + 4, TEXT);
                alignRight(caption(conflict ? "gtie.line.capacity.shared" : key), 295, y + 4, color);
                if (delivery.path == SectionOutput.Path.EMPTY) return;
                String item = delivery.product == null ? caption("gtie.line.unidentified") : stack(delivery.product);
                if (row.preview()) item = caption("gtie.line.preview") + " " + item;
                text(fit(item, 177), 9, y + 19, row.preview() ? INCOMING : TEXT);
                drawRect(198, y + 15, 102, 26, SURFACE);
                text(caption(conflict ? "gtie.line.capacity.alone" : "gtie.line.dispatch.fits"), 203, y + 18, MUTED);
                boolean known = delivery.path != SectionOutput.Path.UNKNOWN;
                alignRight((known ? delivery.fits : "?") + " / " + row.routeCount(), 295, y + 30, color);
                drawRect(9, y + 34, 181, 4, RULE);
                if (known) drawRect(9, y + 34, 181 * delivery.fits / row.routeCount(), 4, color);
                text(caption(conflict ? "gtie.line.capacity.hint" : key + ".hint"), 9, y + 47, TEXT);
                int ticks = row.outputCheck(conflict);
                if (ticks > 0) alignRight(Integer.toString(ticks), 295, y + 47, INCOMING);
            }

            private void reserve(SectionStatus.Row row, String machine, int y) {
                long need = row.requiredEU(), gap = row.missingEU();
                drawRect(8, y - 3, 292, 1, RULE);
                text(caption("gtie.batch." + machine), 9, y + 4, TEXT);
                String state = "gtie.line." + row.state.name()
                    .toLowerCase(java.util.Locale.ROOT);
                if (row.retryTicks > 0) {
                    alignRight(
                        caption("gtie.line.retryDelay") + " " + row.retryTicks,
                        295,
                        y + 4,
                        row.canRetry() ? INCOMING : WARN);
                } else alignRight(caption(state), 295, y + 4, statusColor(row.state));
                drawRect(151, y + 15, 149, need < 0 ? 14 : 40, SURFACE);
                text(caption("gtie.line.stored"), 9, y + 18, MUTED);
                alignRight(row.stored + " EU", 295, y + 18, TEXT);
                if (need < 0) {
                    text(
                        caption(row.duration == 0 ? "gtie.line.noCycle" : "gtie.line.unknownCost"),
                        9,
                        y + 31,
                        row.duration == 0 ? MUTED : WARN);
                    text(caption(state + ".hint"), 9, y + 45, TEXT);
                    return;
                }
                text(caption(row.startEU > 0 ? "gtie.line.threshold" : "gtie.line.remaining"), 9, y + 31, MUTED);
                alignRight(need + " EU", 295, y + 31, TEXT);
                int color = gap > 0 ? WARN : GOOD;
                text(caption(gap > 0 ? "gtie.line.gap" : "gtie.line.covered"), 9, y + 44, color);
                if (gap > 0) alignRight(gap + " EU", 295, y + 44, color);
                drawRect(9, y + 56, 291, 4, RULE);
                drawRect(9, y + 56, need == 0 ? 291 : (int) (291 * (need - gap) / need), 4, color);
            }

            private void targets(SectionStatus.Snapshot snapshot) {
                SectionStatus.Totals totals = snapshot.totals;
                if (totals == null) {
                    text(caption("gtie.line.lost"), 8, 38, WARN);
                    text(caption("gtie.line.reconnect"), 8, 54, TEXT);
                    return;
                }
                boolean forecast = snapshot.hasOutput() || snapshot.press.duration > 0 || snapshot.mill.duration > 0;
                SupplyPlan stock = totals.stock;
                for (int i = 0; i < 2; i++) {
                    int y = 27 + i * FabricationUI.ROW_HEIGHT;
                    int count = stock.held[i] + stock.buffered[i], goal = stock.required[i];
                    int missing = stock.missing(i);
                    BatchReview.stockLine(totals.products[i], i, y, stock);
                    drawRect(199, y, 101, 54, SURFACE);
                    String label = missing > 0 ? caption("gtie.batch.short", missing)
                        : count > goal ? caption("gtie.line.extra", count - goal) : caption("gtie.batch.enough");
                    alignRight(label, 295, y + (forecast ? 4 : 20), missing > 0 ? WARN : GOOD);
                    if (forecast) {
                        Projection view = new Projection(snapshot, i);
                        text(caption("gtie.line.readyCount", view.ready < 0 ? "?" : view.ready), 9, y + 40, INCOMING);
                        alignRight(
                            caption("gtie.line.pendingCount", view.pending < 0 ? "?" : view.pending),
                            191,
                            y + 40,
                            INCOMING);
                        alignRight(caption("gtie.line.after"), 295, y + 22, MUTED);
                        String estimate = view.missing < 0 ? "?"
                            : view.missing == 0 ? caption("gtie.line.reached")
                                : caption("gtie.batch.short", view.missing);
                        alignRight(estimate, 295, y + 38, INCOMING);
                    } else {
                        text(caption(i == 0 ? "gtie.batch.press" : "gtie.batch.mill"), 9, y + 40, MUTED);
                    }
                    drawRect(8, y + 56, 292, 1, RULE);
                }
                text(
                    caption("gtie.batch.source", stock.destination.x, stock.destination.y, stock.destination.z),
                    8,
                    151,
                    MUTED);
                text(caption(forecast ? "gtie.line.ifDelivered" : "gtie.line.physical"), 8, 167, INCOMING);
            }

            private int statusColor(SectionStatus.State state) {
                switch (state) {
                    case RUNNING:
                        return INCOMING;
                    case IDLE:
                        return GOOD;
                    case STALL:
                    case DISABLED:
                        return BLOCKED;
                    default:
                        return WARN;
                }
            }

            private void row(SectionStatus.Row row, String name, int y) {
                String key = "gtie.line." + row.state.name()
                    .toLowerCase(java.util.Locale.ROOT);
                int color = row.canRetry() ? INCOMING : statusColor(row.state);
                if (row.retryTicks > 0) key = row.canRetry() ? "gtie.line.retry" : "gtie.line.stall.action";
                drawRect(8, y - 3, 292, 1, RULE);
                text(caption("gtie.batch." + name), 9, y + 4, TEXT);
                alignRight(caption(key), 160, y + 4, color);
                String energy = row.stored + " EU";
                int split = Math.min(166, 290 - Scada.width(energy));
                int bar = split - 15;
                long value = row.startEU > 0 ? row.stored : row.progress;
                int limit = row.startEU > 0 ? row.startEU : row.duration;
                if (limit > 0) {
                    if (row.retryTicks > 0) {
                        text(caption("gtie.line.retryDelay"), 9, y + 18, MUTED);
                        alignRight(Integer.toString(row.retryTicks), split - 6, y + 18, color);
                        limit = SectionStatus.Row.RETRY_WINDOW;
                        value = limit - row.retryTicks;
                    } else if (row.state == SectionStatus.State.DISABLED) {
                        text(caption(key + ".action"), 9, y + 18, WARN);
                    } else {
                        String counts = value + " / " + limit;
                        String label = counts + (row.startEU > 0 ? " EU" : " " + caption("gtie.line.ticks"));
                        text(Scada.width(label) <= 151 ? label : counts, 9, y + 18, TEXT);
                    }
                    drawRect(9, y + 32, bar, 4, RULE);
                    drawRect(9, y + 32, (int) (bar * value / limit), 4, color);
                }
                drawRect(split, y, 300 - split, 41, SURFACE);
                text(caption("gtie.line.input"), split + 5, y + 4, MUTED);
                alignRight(Integer.toString(row.input), 295, y + 4, TEXT);
                text(caption("gtie.line.outlet"), split + 5, y + 16, MUTED);
                alignRight(Integer.toString(row.output), 295, y + 16, TEXT);
                alignRight(energy, 295, y + 28, INCOMING);
                if (row.duration > 0) {
                    String rate = caption("gtie.line.rate") + " " + (row.rate == 0 ? "?" : row.rate) + " EU/t";
                    String product = row.pending == null ? caption("gtie.line.unidentified") : stack(row.pending);
                    text(fit(caption("gtie.line.cycle") + " " + product, 280 - Scada.width(rate)), 9, y + 47, INCOMING);
                    alignRight(rate, 295, y + 47, TEXT);
                } else {
                    text(caption(key + ".hint"), 9, y + 47, TEXT);
                }
            }

            ItemStack detail(int index) {
                SectionStatus.Snapshot snapshot = status.current();
                if (snapshot == null) return null;
                if (page == MonitorPage.RESERVE) return null;
                if (page == MonitorPage.GOALS) return snapshot.totals == null ? null : snapshot.totals.products[index];
                SectionStatus.Row row = index == 0 ? snapshot.press : snapshot.mill;
                return page == MonitorPage.OUTPUT ? row.route.product : row.pending;
            }
        }
        Monitor monitor = new Monitor();
        panel.child(monitor.size(308, 180));
        for (int i = 0; i < 2; i++) {
            int row = i;
            panel.child(
                new Widget<>().pos(8, 27 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 56 + i * (68 - FabricationUI.ROW_HEIGHT))
                    .setEnabledIf(widget -> monitor.detail(row) != null)
                    .tooltipDynamic(t -> {
                        ItemStack product = monitor.detail(row);
                        if (product != null) t.addLine(IKey.str(BatchReview.name(product)));
                    }));
        }
        panel.child(button(() -> caption("gtie.line.close"), () -> true, () -> false, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(8, 184)
            .size(61, 21));
        monitor.tab(MonitorPage.RESERVE, 73, 67);
        monitor.tab(MonitorPage.OUTPUT, 144, 66);
        monitor.tab(MonitorPage.GOALS, 214, 86);
        panel.child(ButtonWidget.panelCloseButton());
    }

    static void materials(ModularPanel root, MaterialList list, FabricationUI.InventoryTransfer transfer,
        BatchPower power) {
        root.background(new Rectangle().color(CANVAS));
        ParentWidget<?> review = root;
        boolean grouped = list.estimate(2) != null;
        if (list.fromPreset) {
            ProductionView production = grouped ? new ProductionView(list, transfer, power) : null;
            if (production != null) root.child(production.pos(0, 0));
            if (production != null && production.open) {
                root.child(ButtonWidget.panelCloseButton());
                return;
            }
            RefillPowerView forecast = new RefillPowerView(list, power);
            root.child(forecast.pos(0, 0));
            review = new ParentWidget<>().pos(0, 0)
                .size(308, FabricationUI.PAIR_HEIGHT)
                .setEnabledIf(w -> !forecast.open && (production == null || !production.open));
            root.child(review);
            if (production != null) review.child(
                button(
                    () -> caption("gtie.series.open"),
                    () -> !production.open && !forecast.open,
                    () -> false,
                    production::preview).pos(134, 4)
                        .size(106, 18));
            review.child(button(() -> "EU", () -> !forecast.open, () -> false, () -> {
                forecast.open = true;
                return true;
            }).pos(248, 4)
                .size(32, 18));
        }
        checklist(review, list, transfer, root, power, grouped);
        root.child(ButtonWidget.panelCloseButton());
    }

    private static void checklist(ParentWidget<?> root, MaterialList list, FabricationUI.InventoryTransfer transfer,
        ModularPanel panel, BatchPower power, boolean grouped) {
        RepeatView repeat = list.local() ? new RepeatView(list, power) : null;
        if (repeat != null) {
            root.child(repeat.pos(0, 0));
            root.child(repeat.goals.pos(0, 0));
            root.child(repeat.charge.pos(0, 0));
            if (list.deposit) {
                root.child(button(repeat.charge::label, () -> !repeat.open, () -> false, () -> {
                    repeat.open = repeat.charge.open = true;
                    return true;
                }).pos(125, 4)
                    .size(61, 18)
                    .setEnabledIf(w -> !repeat.open));
                root.child(button(() -> caption("gtie.inlet.eu.manual"), () -> true, () -> false, () -> {
                    repeat.charge.guarded = false;
                    return true;
                }).pos(8, 184)
                    .size(96, 21)
                    .setEnabledIf(w -> !repeat.open && repeat.charge.guarded));
            }
            root.child(
                button(
                    () -> caption("gtie.repeat.goal"),
                    () -> repeat.open && !repeat.goals.open && !repeat.charge.open,
                    () -> true,
                    () -> {
                        repeat.goals.open = true;
                        return true;
                    }).pos(110, 184)
                        .size(190, 21)
                        .setEnabledIf(w -> repeat.open && !repeat.goals.open && !repeat.charge.open));
            root.child(
                button(
                    () -> caption(repeat.open ? "gtie.power.back" : "gtie.repeat.view"),
                    () -> true,
                    () -> false,
                    () -> {
                        if (repeat.goals.open) repeat.goals.open = false;
                        else {
                            repeat.charge.open = false;
                            repeat.open = !repeat.open;
                        }
                        return true;
                    }).pos(190, 4)
                        .size(90, 18));
        }
        class Checklist extends Widget<Checklist> {

            boolean exact;
            final MaterialList full = list.pickup == null ? null : list.projection(list.pickup.counts);
            final MaterialList limited = list.exact == null ? null : list.projection(list.exact.counts);

            MaterialList next() {
                return exact ? limited : full;
            }

            BatchPickup selected() {
                return list.choice(exact);
            }

            boolean ready() {
                return selected() == null || selected().ready;
            }

            boolean exchange() {
                return selected() != null && selected().exchange != null;
            }

            String exchangeLabel() {
                if (!exchange()) return caption("gtie.batch.noExchange");
                return caption("gtie.batch.exchange", selected().total(), selected().exchange.refill.transferCount());
            }

            void raw(int lane, int amount, int x, int right) {
                String count = "× " + amount;
                text(fit(BatchReview.name(list.recipes[lane].feed), right - x - Scada.width(count) - 4), x, 169, TEXT);
                alignRight(count, right, 169, exchange() ? ACTION : WARN);
            }

            private String materialTitle() {
                if (grouped) return caption("gtie.series.chest");
                if (list.fromPreset)
                    return list.shared() ? caption("gtie.batch.sharedPreset", list.staged(), list.total())
                        : caption("gtie.batch.presetFeed");
                if (list.staged() == 0)
                    return caption(list.shared() ? "gtie.batch.commonMaterial" : "gtie.batch.shopping");
                return list.shared() ? caption("gtie.batch.refill", list.staged(), list.total())
                    : caption("gtie.batch.fromBag");
            }

            void materials(boolean missing) {
                MaterialList next = next();
                int first = missing ? next.bring(0) : next.toDeposit(0);
                int second = missing ? next.bring(1) : next.toDeposit(1);
                text(caption(missing ? "gtie.batch.forSwap" : "gtie.batch.fromBag"), 8, 169, MUTED);
                if (first > 0) raw(0, first, 87, second > 0 ? 189 : 300);
                if (second > 0) raw(1, second, first > 0 ? 198 : 87, 300);
            }

            @Override
            public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
                if (repeat != null) {
                    if (repeat.open) return;
                    MaterialList selected = repeat.selected;
                    String title = caption("gtie.repeat.inlet");
                    if (list.deposit) {
                        String ratio = "  " + repeat.count + " / " + list.batchLimit;
                        title = fit(title, 112 - Scada.width(ratio)) + ratio;
                    }
                    text(title, 8, 9, TEXT);
                    drawRect(8, 25, 292, 1, RULE);
                    for (int i = 0; i < 2; i++) BatchReview.localLine(selected, i, 29 + i * FabricationUI.ROW_HEIGHT);
                    String cost = (selected.energy(0) + selected.energy(1)) + " EU";
                    String source = caption("gtie.batch.source", list.inlet.x, list.inlet.y, list.inlet.z);
                    text(inletLabel(list.inlet, source, cost), 8, 153, MUTED);
                    alignRight(cost, 299, 153, TEXT);
                    if (repeat.charge.guarded) {
                        repeat.charge.hint();
                        return;
                    }
                    String hint = list.deposit ? "depositHint" : list.complete() ? "checkRoom" : "restock";
                    text(caption("gtie.batch." + hint), 8, 169, list.deposit ? INCOMING : WARN);
                    return;
                }
                if (list.pickup != null) {
                    String title = list.staged() == 0 ? caption("gtie.batch.pickup")
                        : list.shared() ? caption("gtie.batch.inletStock", list.staged())
                            : caption("gtie.batch.mixedInlet");
                    text(title, 8, 9, TEXT);
                    BatchReview.materialsLine(list, 0, 29, selected());
                    BatchReview.materialsLine(list, 1, 29 + FabricationUI.ROW_HEIGHT, selected());
                    String source = caption("gtie.batch.source", list.inlet.x, list.inlet.y, list.inlet.z);
                    if (exchange()) {
                        String hint = caption(ready() ? "gtie.batch.loadLater" : "gtie.batch.freesSpace");
                        text(fit(source, 286 - Scada.width(hint)), 8, 153, MUTED);
                        alignRight(hint, 300, 153, ready() ? INCOMING : WARN);
                        materials(false);
                    } else {
                        String hint = !ready()
                            ? !exact && list.exact != null && (list.exact.ready || list.exact.exchange != null)
                                ? "onlyExact"
                                : "bagFull"
                            : list.canExchange() ? "changeAmount" : exact ? "leaveHint" : "pickupHint";
                        if (ready() && next() != null && list.staged() > 0 && next().transferCount() == 0) {
                            text(caption("gtie.batch.prefilled"), 8, 153, INCOMING);
                            text(source, 8, 169, MUTED);
                        } else if (next() != null && (next().bring(0) > 0 || next().bring(1) > 0)) {
                            if (ready() && !list.canExchange()) hint = "restock";
                            text(caption("gtie.batch." + hint), 8, 153, WARN);
                            materials(true);
                        } else {
                            text(
                                caption("gtie.batch." + hint),
                                8,
                                155,
                                !ready() || list.canExchange() ? WARN : INCOMING);
                            text(source, 8, 169, MUTED);
                        }
                    }
                    return;
                }
                text(materialTitle(), 8, 9, TEXT);
                if (list.shared()) BatchReview.commonMaterial(list, 29);
                BatchReview.materialsLine(list, 0, 29, selected());
                BatchReview.materialsLine(list, 1, 29 + FabricationUI.ROW_HEIGHT, selected());
                boolean enough = list.cycles(0) + list.cycles(1) == 0;
                String hint = enough ? "satisfied"
                    : transfer != null ? "depositHint"
                        : list.exceedsStack() ? "layoutLimit" : list.complete() ? "checkRoom" : "restock";
                text(caption("gtie.batch." + hint), 8, 155, enough ? GOOD : transfer != null ? INCOMING : WARN);
                text(caption("gtie.batch.cycles", list.cycles(0), list.cycles(1)), 8, 169, TEXT);
                alignRight((list.energy(0) + list.energy(1)) + " EU", 298, 169, TEXT);
            }
        }
        Checklist review = new Checklist();
        root.child(review.size(308, 180));
        if (list.exact != null) root.child(
            button(
                () -> caption(review.exact ? "gtie.batch.takeAll" : "gtie.batch.leaveExtra"),
                () -> true,
                () -> false,
                () -> {
                    review.exact = !review.exact;
                    return true;
                }).pos(list.staged() > 0 ? 92 : 183, 4)
                    .size(101, 18));
        for (int i = 0; i < 2; i++) {
            int row = i;
            Lane recipe = list.recipes[row];
            root.child(
                new Widget<>().pos(8, 29 + i * FabricationUI.ROW_HEIGHT)
                    .size(292, 54)
                    .setEnabledIf(w -> repeat == null || !repeat.goals.open && !repeat.charge.open)
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(BatchReview.name(recipe.feed)));
                        if (list.pickup == null && !list.shared() && list.staged() > 0)
                            t.addLine(IKey.lang("gtie.batch.pocket", list.pocket[row]));
                        if (review.next() != null && (!list.shared() || row == 0)) {
                            if (list.staged() > 0) t.addLine(IKey.lang("gtie.batch.inletStock", list.staged(row)));
                            t.addLine(IKey.lang("gtie.batch.pocket", review.next().pocket[row]));
                            t.addLine(
                                IKey.lang(
                                    "gtie.batch.bring",
                                    review.next()
                                        .bring(row)));
                        }
                        if (list.pickup != null)
                            t.addLine(IKey.lang("gtie.batch.source", list.inlet.x, list.inlet.y, list.inlet.z));
                        t.addLine(IKey.str(BatchReview.name(recipe.forecast)));
                        if (list.pickup == null) t.addLine(IKey.lang("gtie.pair.cost", recipe.rate, recipe.ticks));
                        t.addLine(
                            IKey.lang(
                                "gtie.batch.source",
                                list.stock.destination.x,
                                list.stock.destination.y,
                                list.stock.destination.z));
                    }));
        }
        if (list.canExchange()) {
            root.child(
                button(
                    () -> caption("gtie.batch.pickupOnly"),
                    review::ready,
                    () -> !review.exchange(),
                    () -> transfer.confirm(review.exact, false)).pos(8, 184)
                        .size(98, 21));
            root.child(
                button(review::exchangeLabel, review::exchange, () -> true, () -> transfer.confirm(review.exact, true))
                    .pos(111, 184)
                    .size(189, 21));
        } else if (repeat != null && transfer != null) {
            root.child(
                button(
                    () -> "-",
                    () -> repeat.count > list.firstDeposit(),
                    () -> false,
                    () -> repeat.choose(repeat.count - 1)).pos(8, 184)
                        .size(22, 21)
                        .setEnabledIf(w -> !repeat.open && list.batchLimit > 1 && !repeat.charge.guarded));
            root.child(
                button(
                    () -> "+",
                    () -> repeat.count < list.batchLimit,
                    () -> false,
                    () -> repeat.choose(repeat.count + 1)).pos(34, 184)
                        .size(22, 21)
                        .setEnabledIf(w -> !repeat.open && list.batchLimit > 1 && !repeat.charge.guarded));
            root.child(
                button(
                    () -> caption("gtie.repeat.max"),
                    () -> repeat.count < list.batchLimit,
                    () -> false,
                    () -> repeat.choose(list.batchLimit)).pos(60, 184)
                        .size(44, 21)
                        .setEnabledIf(w -> !repeat.open && list.batchLimit > 1 && !repeat.charge.guarded));
            root.child(
                button(
                    () -> caption("gtie.repeat.move") + "   " + repeat.selected.transferCount(),
                    repeat.charge::canDeposit,
                    () -> true,
                    () -> transfer.deposit(repeat.count, repeat.charge.guarded)).pos(110, 184)
                        .size(190, 21)
                        .setEnabledIf(w -> !repeat.open));
        } else if (transfer != null || list.local()) root.child(
            button(
                () -> list.pickup != null ? caption(
                    "gtie.batch.collect",
                    review.selected()
                        .total())
                    : caption("gtie.batch.deposit", list.transferCount()),
                () -> transfer != null && (repeat == null || !repeat.open) && review.ready(),
                () -> true,
                () -> transfer != null && transfer.confirm(review.exact, false)).pos(8, 184)
                    .size(292, 21)
                    .setEnabledIf(w -> repeat == null || !repeat.open));
        else root.child(button(() -> caption("gtie.batch.dismiss"), () -> true, () -> true, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(8, 184)
            .size(292, 21));
    }

    private static void controls(ParentWidget<?> root, FabricationPlan plan, FabricationPreset preset,
        FabricationUI.Sync sync, FabricationUI.InventoryTransfer transfer) {
        boolean single = plan.single >= 0;
        ParentWidget<?> panel = root;
        SupplyTargetsView totals = plan.stock == null ? null : new SupplyTargetsView(plan, sync);
        if (totals != null) {
            root.child(totals.pos(0, 0));
            if (plan.oneAtATime()) return;
            panel = new ParentWidget<>().pos(0, 0)
                .size(308, FabricationUI.PAIR_HEIGHT)
                .setEnabledIf(w -> totals.manual);
            root.child(panel);
        }
        Editor editor;
        boolean transferred = plan.shared() && plan.supply == null && plan.target(0) > 0;
        FabricationPlan goals = transferred ? plan : plan.goalRoute();
        if (preset.fromTransfer() || goals != null) {
            FabricationPlan route = goals != null ? goals : preset.route(plan);
            FabricationPlan order = goals == null ? route.select(preset.bend, preset.wire)
                : route.supply != null ? route.supply.order(route)
                    : route
                        .select(route.lanes[0].cyclesFor(route.target(0)), route.lanes[1].cyclesFor(route.target(1)));
            panel = new ParentWidget<>().pos(0, 0)
                .size(308, single ? FabricationUI.SINGLE_HEIGHT : FabricationUI.PAIR_HEIGHT);
            if (order == null) {
                // There is no full order to approve. Keep an independent manual editor with no impossible targets.
                ShortSupplyView shortage = new ShortSupplyView(route, sync, plan.refill, transfer);
                root.child(shortage.pos(0, 0));
                panel.setEnabledIf(w -> !shortage.open);
                order = route;
            } else {
                BatchReview review = new BatchReview(route, order, route != plan, sync, preset.guarded());
                root.child(review.pos(0, 0));
                if (single && route.supply != null) return;
                panel.setEnabledIf(w -> !review.open);
            }
            root.child(panel);
            // The separate manual editor still controls both machines. Start the covered lane at one cycle.
            if (!single && order.single >= 0) order = route.shared() ? route.select(1, 1)
                : route.select(Math.max(1, order.lanes[0].cycles), Math.max(1, order.lanes[1].cycles));
            editor = new Editor(route, order);
        } else editor = new Editor(plan, plan);
        int buttons = single ? 97 : 162;
        if (plan.section()) {
            int height = single ? FabricationUI.SINGLE_HEIGHT : FabricationUI.PAIR_HEIGHT;
            ChargeBatchView review = new ChargeBatchView(sync, single);
            panel.child(review.pos(0, 0));
            BatchTimeView timing = single ? null
                : new BatchTimeView(
                    panel,
                    () -> review.open() ? null : editor.order(),
                    selected -> editor.choose(editor.route, selected.lanes[0].cycles, selected.lanes[1].cycles));
            ParentWidget<?> manual = new ParentWidget<>().pos(0, 0)
                .size(308, height)
                .setEnabledIf(w -> !review.open() && (timing == null || !timing.open()));
            panel.child(manual);
            panel = manual;
            panel.child(
                button(
                    () -> caption("gtie.charge.plan"),
                    () -> editor.order() != null,
                    () -> false,
                    () -> review.preview(editor.order(), editor.route != plan)).pos(192, 4)
                        .size(88, 18));
        }
        IKey title = plan.shared()
            ? IKey.lang(
                transferred ? "gtie.pair.transferred" : "gtie.pair.shared",
                plan.slot(0) + 1,
                plan.remaining(0, false).stackSize)
            : IKey.lang(
                single ? "gtie.pair.single" : plan.section() ? "gtie.pair.section" : "gtie.pair.title",
                plan.pos.x,
                plan.pos.y,
                plan.pos.z);
        if (plan.section() && !single) {
            String heading = plan.shared()
                ? caption("gtie.timing.stack", plan.slot(0) + 1, plan.remaining(0, false).stackSize)
                : "HV   " + plan.pos.x + "  " + plan.pos.y + "  " + plan.pos.z;
            panel.child(
                TerminalView.label(IKey.str(fit(heading, 109)), 9, 8, 109, TEXT)
                    .tooltipDynamic(t -> t.addLine(title)));
        } else panel.child(TerminalView.label(title, 9, 8, plan.section() ? 178 : 275, TEXT));
        if (plan.alternate != null) panel.child(
            button(() -> caption(single ? "gtie.pair.source" : "gtie.pair.swap"), () -> true, () -> false, () -> {
                FabricationPlan next = editor.route == plan ? plan.alternate : plan;
                editor.choose(next, next.lanes[0].cycles, next.lanes[1].cycles);
                return true;
            }).pos(8, buttons)
                .size(98, 19));
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            int index = i;
            Lane lane = plan.lanes[i];
            int y = single ? 23 : 23 + i * 65;
            // ModularUI draws widget backgrounds before this rectangle. Leave the input strip clear.
            panel.child(
                new Rectangle().color(SURFACE)
                    .asWidget()
                    .pos(6, y)
                    .size(296, plan.section() ? 39 : 62));
            panel.child(
                TerminalView.label(
                    IKey.lang(i == 0 ? "gtie.pair.bend" : "gtie.pair.wire", lane.selector),
                    11,
                    y + 5,
                    155,
                    INCOMING));
            if (lane.feed != null) panel.child(TerminalView.label(IKey.dynamic(() -> {
                Lane current = editor.route.lanes[index];
                return I18n.format("gtie.pair.cost", current.rate, current.ticks);
            }), 166, y + 5, 130, INCOMING));
            int itemsY = y + (plan.section() ? 16 : 24);
            panel.child(TerminalView.label(IKey.dynamic(() -> editor.amount(index, true)), 11, itemsY, 128, TEXT));
            panel.child(TerminalView.label(IKey.str("→"), 145, itemsY, 12, TEXT));
            panel.child(TerminalView.label(IKey.dynamic(() -> editor.amount(index, false)), 160, itemsY, 137, TEXT));
            if (plan.section()) {
                panel.child(TerminalView.label(IKey.dynamic(() -> editor.balance(index)), 11, y + 28, 151, GOOD));
                class Estimate extends Widget<Estimate> {

                    @Override
                    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
                        FabricationPlan order = editor.order();
                        if (order == null) return;
                        text(editor.surplus(index), 0, 0, WARN);
                        BatchReview.powerLine(sync.power.current(index), order.lanes[index], 131, 0);
                    }
                }
                panel.child(
                    new Estimate().pos(166, y + 28)
                        .size(131, 10));
                editor.controls(panel, index, y + 42);
            } else panel.child(
                TerminalView.label(IKey.lang("gtie.pair.return", i + 3, stack(lane.finished)), 11, y + 43, 285, GOOD));
        }
        panel.child(button(() -> {
            if (!plan.section()) return caption("gtie.pair.confirm", plan.returns(), plan.inputs());
            FabricationPlan order = editor.order();
            return order == null ? caption("gtie.pair.invalid") : caption("gtie.pair.feed", order.inputs());
        }, () -> editor.order() != null, () -> true, () -> sync.submit(editor.route != plan, editor.order(), false))
            .pos(plan.alternate == null ? 8 : 110, buttons)
            .size(plan.alternate == null ? 292 : 190, 19));
        if (plan.section() && !single) presets(panel, plan, preset, editor, sync, totals);
    }
}
