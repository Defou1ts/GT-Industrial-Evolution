package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.lang.ref.WeakReference;
import java.util.Locale;

import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;
import com.gtie.forge.PatternUI.Source;
import com.gtie.forge.PatternUI.WatchMode;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A staged NEI choice is local to this player. The actual review always comes from the server. */
@SideOnly(Side.CLIENT)
final class PatternView extends Widget<PatternView> {

    private static WeakReference<EntityPlayer> owner = new WeakReference<>(null);
    private static int pickedAt;
    private static PatternChoice staged;

    static void remember(EntityPlayer actor, PatternChoice choice) {
        owner = new WeakReference<>(actor);
        pickedAt = actor.ticksExisted;
        staged = choice;
    }

    private final PatternUI.Display display;
    private final PatternUI.Sync sync;
    private final PatternChoice candidate;
    private final PatternReceiptView receipt;
    private final PatternLayoutView layout;
    private boolean requested;
    private Source source = Source.ITEMS;
    private PatternPage page;
    private boolean sent;
    private int only = -1;
    private boolean atB;
    private final PatternComparison comparison = new PatternComparison();

    private PatternView(PatternUI.Display display, PatternUI.Sync sync) {
        this.sync = sync;
        receipt = new PatternReceiptView(display.receipt);
        layout = new PatternLayoutView(sync);
        int age = display.getPlayer().ticksExisted - pickedAt;
        if (owner.get() != display.getPlayer() || age < 0 || age > 1200) staged = null;
        candidate = staged;
        this.display = display;
        page = display.page;
        size(308, 226);
    }

    static String tr(String key, Object... args) {
        return I18n.format("gtie.pattern." + key, args);
    }

    static String name(ItemStack stack) {
        return stack.stackSize + " × "
            + EnumChatFormatting.getTextWithoutFormattingCodes(stack.getDisplayName())
                .replace('\n', ' ')
                .replace('\r', ' ');
    }

    private boolean pairedPlatesAvailable() {
        return display.pair != null && display.pair.canPairPlates();
    }

    private boolean newPlates() {
        return display.watch == WatchMode.NEW || display.pairWatch == WatchMode.NEW;
    }

    private boolean review(Source selection) {
        requested = true;
        source = selection;
        sync.requestReview(selection);
        return true;
    }

    static void populate(ModularPanel panel, PatternUI.Display display, PatternUI.Sync sync) {
        PatternView view = new PatternView(display, sync);
        panel.child(view);
        panel.child(button(() -> "×", () -> true, () -> false, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(281, 3)
            .size(19, 17));
        if (view.page == null) return;
        PatternComparison compare = view.comparison;
        compare.populate(panel);
        view.receipt.populate(
            panel,
            () -> !view.sent && !view.requested && view.main(),
            display.pair,
            () -> view.review(Source.REMAINDER));
        boolean discovery = view.page.canFindPlates();
        if (discovery) {
            boolean both = view.pairedPlatesAvailable();
            boolean compact = both && view.candidate != null;
            int widthA = both ? (compact ? 46 : 74) : 80;
            int widthPair = compact ? 59 : 85;
            int goalsX = both ? 8 + widthA + widthPair + 8 : 166;
            // Keep the destination suffix visible even with NEI staged or a wide resource-pack font.
            String scope = compact || Scada.width(tr("plate_scope", "A+B")) > widthPair - 4
                || Scada.width(tr("plate_scope", "A")) > widthA - 4 ? "me_scope" : "plate_scope";
            panel.child(
                button(
                    () -> fit(both ? tr(scope, "A") : tr("plates"), widthA - 4),
                    () -> !view.sent && !view.requested,
                    () -> !view.ready() && !view.newPlates() && !both,
                    () -> view.review(Source.INGOTS)).pos(both ? 8 : 82, 2)
                        .size(widthA, 18)
                        .setEnabledIf(w -> view.main() && !view.requested));
            if (both) panel.child(
                button(
                    () -> fit(tr(scope, "A+B"), widthPair - 4),
                    () -> !view.sent && !view.requested,
                    () -> !view.ready() && !view.newPlates(),
                    () -> view.review(Source.PAIRED_INGOTS)).pos(12 + widthA, 2)
                        .size(widthPair, 18)
                        .setEnabledIf(w -> view.main() && !view.requested));
            panel.child(
                button(
                    () -> fit(tr(both ? "targets_a" : "targets"), both ? 38 : 50),
                    () -> !view.sent && !view.requested,
                    () -> false,
                    () -> view.review(Source.TARGETS)).pos(goalsX, 2)
                        .size(both ? 42 : 57, 18)
                        .setEnabledIf(w -> view.main() && !view.requested));
            if (both) panel.child(
                button(
                    () -> fit(tr("targets_ab"), 52),
                    () -> !view.sent && !view.requested,
                    () -> false,
                    () -> view.review(Source.PAIRED_TARGETS)).pos(goalsX + 46, 2)
                        .size(56, 18)
                        .setEnabledIf(w -> view.main() && !view.requested));
        }
        boolean trackingPair = display.pairWatch.active();
        if (trackingPair) panel.child(
            button(
                () -> fit(tr(display.pairWatch == WatchMode.NEW ? "pair_unseen" : "pair_recent"), 108),
                () -> !view.sent && !view.requested,
                () -> display.pairWatch == WatchMode.NEW && !view.ready(),
                () -> view.review(Source.PAIRED_WATCHED)).pos(184, 177)
                    .size(116, 18)
                    .setEnabledIf(w -> view.main() && !view.requested));
        if (display.watch.active()) panel.child(
            button(
                () -> fit(
                    tr(
                        trackingPair ? (display.watch == WatchMode.NEW ? "a_unseen" : "a_recent")
                            : (display.watch == WatchMode.NEW ? "unseen" : "recent")),
                    94),
                () -> !view.sent && !view.requested,
                () -> display.watch == WatchMode.NEW && display.pairWatch != WatchMode.NEW && !view.ready(),
                () -> view.review(Source.WATCHED)).pos(trackingPair ? 76 : 198, 177)
                    .size(102, 18)
                    .setEnabledIf(w -> view.main() && !view.requested));
        if (display.watch != WatchMode.HIDDEN) panel.child(
            button(
                () -> fit(
                    tr(
                        display.watch.active() ? "stop_watch"
                            : display.watch == WatchMode.REPLACE ? "move_watch" : "start_watch"),
                    116),
                () -> !view.sent && sync.result() != null,
                () -> false,
                () -> view.sent = sync.toggleWatch()).pos(151, 2)
                    .size(124, 18)
                    .setEnabledIf(
                        w -> view.main() && view.only < 0 && view.source == Source.INGOTS && sync.result() != null));
        if (display.pairWatch != WatchMode.HIDDEN) panel.child(
            button(
                () -> fit(
                    tr(
                        trackingPair ? "pair_stop"
                            : display.pairWatch == WatchMode.REPLACE ? "pair_move" : "pair_start"),
                    76),
                () -> !view.sent && sync.result() != null,
                () -> false,
                () -> view.sent = sync.toggleWatch()).pos(42, 198)
                    .size(82, 21)
                    .setEnabledIf(
                        w -> view.main() && view.only < 0
                            && view.source == Source.PAIRED_INGOTS
                            && sync.result() != null));
        if (view.candidate != null)
            panel.child(button(() -> "NEI → A", () -> !view.sent && !view.requested, () -> false, () -> {
                view.requested = true;
                staged = null;
                sync.request(view.candidate);
                return true;
            }).pos(discovery ? 227 : 180, 2)
                .size(discovery ? 50 : 59, 18)
                .setEnabledIf(w -> view.main() && !view.requested));
        for (int i = 0; i < 3; i++) {
            int index = i;
            panel.child(
                new Widget<>().pos(8, 58 + 39 * i)
                    .size(292, 36)
                    .tooltipDynamic(t -> {
                        if (view.requested
                            && (view.page != sync.result() || view.page.rows[index].state == State.EMPTY)) return;
                        Row row = view.page.rows[index];
                        if (row.output != null) {
                            t.addLine(IKey.str(name(row.input)));
                            t.addLine(IKey.str(name(row.output)));
                            t.addLine(IKey.str(cost(row)));
                            if (row.state == State.ALTERNATIVE) {
                                t.addLine(IKey.str(existing(row)));
                                ItemStack output = row.output.copy();
                                output.stackSize = row.existingYield;
                                t.addLine(IKey.str("→ " + name(output)));
                            }
                        }
                        t.addLine(IKey.str(view.status(row)));
                    })
                    .tooltipAutoUpdate(true)
                    .setEnabledIf(w -> view.main() && view.only < 0));
            panel.child(button(() -> fit(tr("only"), 86), () -> view.canPick(index), () -> false, () -> {
                view.only = index;
                return true;
            }).pos(203, 74 + i * 39)
                .size(94, 19)
                .setEnabledIf(w -> view.canPick(index)));
            for (boolean second : new boolean[] { false, true }) {
                panel.child(
                    button(
                        () -> fit(tr("place_at", second ? "B" : "A"), 37),
                        () -> view.canPlace(index, second),
                        () -> false,
                        () -> {
                            view.only = index;
                            view.atB = second;
                            return true;
                        }).pos(second ? 252 : 203, 74 + i * 39)
                            .size(45, 19)
                            .setEnabledIf(w -> view.canPlace(index, second)));
            }
            panel.child(
                button(
                    () -> fit(tr("compare"), 86),
                    () -> view.comparable(index),
                    () -> false,
                    () -> compare.show(view.page.rows[index])).pos(203, 74 + i * 39)
                        .size(94, 19)
                        .setEnabledIf(w -> view.comparable(index)));
        }
        panel.child(button(() -> fit(tr("return_review"), 116), () -> !view.sent && view.only >= 0, () -> false, () -> {
            view.only = -1;
            view.atB = false;
            return true;
        }).pos(151, 2)
            .size(124, 18)
            .setEnabledIf(w -> view.only >= 0));
        panel.child(
            new Widget<>().pos(8, 58)
                .size(292, 80)
                .tooltipDynamic(t -> {
                    if (view.only < 0) return;
                    Row row = view.page.rows[view.only];
                    t.addLine(IKey.str(name(row.input)));
                    t.addLine(IKey.str(name(row.output)));
                })
                .tooltipAutoUpdate(true)
                .setEnabledIf(w -> view.only >= 0));
        boolean choice = display.pair != null;
        boolean canPlan = choice && !display.pair.wiremill && !display.pair.secondWiremill;
        if (canPlan) {
            view.layout.populate(panel);
            panel.child(
                button(
                    () -> fit(tr("layout"), 62),
                    () -> view.main() && !view.sent && !view.requested,
                    () -> false,
                    view.layout::request).pos(120, 198)
                        .size(68, 21)
                        .setEnabledIf(w -> view.main() && !view.requested));
        }
        // Keep the lower-left inventory controls clear at 320 x 240 GUI units.
        if (choice) panel.child(
            button(
                () -> fit(tr(view.page == display.page ? "add" : "solo"), canPlan ? 70 : 74),
                () -> view.main() && !view.sent && !view.requested,
                () -> false,
                () -> {
                    view.page = view.page == display.page ? display.pair : display.page;
                    return true;
                }).pos(42, 198)
                    .size(canPlan ? 74 : 82, 21)
                    .setEnabledIf(w -> view.main() && !view.requested));
        if (canPlan) panel.child(
            button(
                () -> fit(view.ready() ? tr("encode", view.page.count()) : tr("layout_none"), 102),
                () -> view.main() && !view.requested && !view.sent && view.ready(),
                () -> true,
                () -> view.sent = sync.confirm(view.page.second != null, -1, false)).pos(192, 198)
                    .size(108, 21)
                    .setEnabledIf(w -> view.main() && !view.requested));
        int width = choice ? 170 : 292;
        panel.child(
            button(
                () -> fit(view.ready() ? tr("confirm", view.only < 0 ? view.page.count() : 1) : tr("none"), width - 8),
                () -> view.main() && (!canPlan || view.requested) && !view.sent && view.ready(),
                () -> true,
                () -> view.sent = sync.confirm(view.page.second != null, view.only, view.atB)).pos(300 - width, 198)
                    .size(width, 21)
                    .setEnabledIf(w -> view.main() && (!canPlan || view.requested)));
    }

    private boolean main() {
        return !layout.open() && !comparison.open() && !receipt.open();
    }

    private boolean canPick(int index) {
        return only < 0 && !sent
            && main()
            && source.singleSitePlates()
            && page == sync.result()
            && page.only(index) != null;
    }

    private boolean canPlace(int index, boolean second) {
        return only < 0 && !sent
            && main()
            && source.pairedPlates()
            && page == sync.result()
            && page.atSite(index, second) != null;
    }

    private boolean comparable(int index) {
        return !sent && main()
            && only < 0
            && (!requested || page == sync.result())
            && page.rows[index].variants != null;
    }

    private boolean ready() {
        return (!requested || page == sync.result()) && page.count() > 0;
    }

    static String cost(Row row) {
        return row.rate + " EU/t × " + row.ticks + " t = " + (long) row.rate * row.ticks + " EU";
    }

    private static String existing(Row row) {
        return tr("me_input", name(row.existingInput));
    }

    private String comparisonHelp(String fallback) {
        String help = fallback;
        for (Row row : page.rows) {
            if (row.state == State.AMBIGUOUS) return "fix_ambiguous";
            if (row.variants != null) return "fix_variants";
            if (row.state == State.ALTERNATIVE) help = "fix_alternative";
        }
        return help;
    }

    private String status(Row row) {
        if (row.variants != null) return tr(row.hasMatch() ? "conflict" : "alternative");
        if ((source == Source.TARGETS || source == Source.PAIRED_TARGETS) && row.state == State.CONFLICT)
            return tr("installed");
        return row.state == State.READY ? tr("ready", row.slot + 1)
            : tr(
                row.state.name()
                    .toLowerCase(Locale.ROOT));
    }

    private static void site(String id, Pos pos, boolean wiremill, int selector, int blanks, int y, boolean active) {
        text(id, 10, y, active ? ACTION : MUTED);
        text(fit(tr(wiremill ? "wiremill" : "bender"), 60), 22, y, active ? TEXT : MUTED);
        text("#" + selector, 86, y, active ? INCOMING : MUTED);
        text(pos.x + " " + pos.y + " " + pos.z, 110, y, active ? TEXT : MUTED);
        alignRight(fit(tr("stock", blanks), 56), 298, y, !active ? MUTED : blanks == 0 ? WARN : TEXT);
    }

    private void drawSingle() {
        Row row = source.selection(page, only, atB);
        String id = atB ? "B" : "A";
        text(fit(tr("pick_title"), 135), 8, 7, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        if (atB) site(id, page.second, false, page.secondSelector, page.secondBlanks, 26, true);
        else site(id, page.pos, false, page.selector, page.blanks, 26, true);
        String payment = page.second == null ? tr("plate_cost", 1) : tr("pair_cost", atB ? 0 : 1, atB ? 1 : 0);
        text(fit(payment, 289), 10, 41, INCOMING);
        drawRect(8, 58, 292, 80, SURFACE);
        drawRect(8, 58, 2, 80, GOOD);
        text(fit(name(row.input), 276), 16, 65, TEXT);
        text(fit("→ " + name(row.output), 276), 16, 83, TEXT);
        text(fit(cost(row), 276), 16, 101, INCOMING);
        text(id + "   " + tr("ready", row.slot + 1), 16, 119, GOOD);
        text(fit(tr("pick_note"), 286), 10, 153, MUTED);
        if (page.second != null && page.atSite(only, !atB) == null) {
            boolean empty = (atB ? page.blanks : page.secondBlanks) == 0;
            text(fit(tr(empty ? "supply_site" : "check_site", atB ? "A" : "B"), 286), 10, 173, WARN);
        }
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 308, 226, CANVAS);
        if (page == null) {
            text(fit(tr("stale"), 265), 8, 8, WARN);
            return;
        }
        if (layout.open()) {
            layout.draw(display.pair);
            return;
        }
        if (receipt.open()) {
            receipt.draw();
            return;
        }
        if (comparison.open()) {
            comparison.draw();
            return;
        }
        boolean discovery = source == Source.INGOTS && display.watch != WatchMode.HIDDEN;
        boolean pairedDiscovery = source == Source.PAIRED_INGOTS && display.pairWatch != WatchMode.HIDDEN;
        boolean tracked = source.tracked();
        boolean remainder = source == Source.REMAINDER;
        boolean paired = source.pairedPlates();
        boolean goals = source == Source.TARGETS || source == Source.PAIRED_TARGETS;
        boolean plates = source != Source.ITEMS;
        String title = paired ? "pair_review" : goals ? "target_review" : "plate_review";
        if (source == Source.PAIRED_INGOTS) title = "paired_plates";
        if (remainder) title = "remainder";
        if (source == Source.WATCHED) title = display.watch == WatchMode.NEW ? "unseen" : "recent";
        if (source == Source.PAIRED_WATCHED) title = display.pairWatch == WatchMode.NEW ? "pair_unseen" : "pair_recent";
        if (requested) {
            if (sync.result() == null) {
                text(plates ? tr(title) : "NEI → A", 10, 7, ACTION);
                site(
                    "A",
                    display.page.pos,
                    display.page.wiremill,
                    display.page.selector,
                    display.page.blanks,
                    26,
                    true);
                if (paired) {
                    PatternPage pair = display.pair;
                    site("B", pair.second, false, pair.secondSelector, pair.secondBlanks, 41, true);
                }
                if (plates) {
                    text(
                        fit(
                            tr(
                                sync.answered()
                                    ? (remainder ? "remainder_stale"
                                        : goals ? "target_retry" : paired ? "paired_retry" : "plate_retry")
                                    : paired || remainder && display.receipt.second != null ? "checking_pair"
                                        : "checking"),
                            287),
                        10,
                        65,
                        WARN);
                    return;
                }
                text(fit(name(candidate.input), 287), 10, 63, TEXT);
                text(fit("→ " + name(candidate.output), 287), 10, 78, TEXT);
                text(
                    fit(tr(candidate.wiremill ? "wiremill" : "bender") + "  #" + candidate.selector, 287),
                    10,
                    93,
                    INCOMING);
                text(fit(tr(sync.answered() ? "invalid" : "checking"), 287), 10, 125, WARN);
                if (sync.answered()) text(fit(tr("retry"), 287), 10, 142, MUTED);
                return;
            }
            page = sync.result();
        }
        if (only >= 0) {
            drawSingle();
            return;
        }
        if (!requested && display.page.canFindPlates()) {
            if (!pairedPlatesAvailable()) text(fit(tr("plate_title"), 70), 8, 7, TEXT);
        } else if (discovery) {
            text(fit(tr("plates"), 136), 8, 7, TEXT);
        } else if (paired || remainder && page.second != null) {
            int right = 0;
            for (int i = 0; i < page.rows.length; i++)
                if (page.toSecond(i) && page.rows[i].state == State.READY) right++;
            text(fit(tr("pair_cost", page.count() - right, right), 219), 8, 7, TEXT);
        } else text(
            fit(requested ? tr(plates ? title : "review") : tr("heading"), !requested && candidate != null ? 168 : 219),
            8,
            7,
            TEXT);
        if (!discovery && (requested || candidate == null || !display.page.canFindPlates()))
            alignRight(page.second == null ? "A" : "A + B", 272, 7, ACTION);
        drawRect(8, 21, 292, 1, RULE);
        site("A", page.pos, page.wiremill, page.selector, page.blanks, 26, true);
        PatternPage pair = requested ? (page.second != null ? page : null) : display.pair;
        if (pair != null)
            site("B", pair.second, pair.secondWiremill, pair.secondSelector, pair.secondBlanks, 41, page == pair);
        else if (plates) text(fit(tr("plate_cost", page.count()), 289), 10, 41, INCOMING);
        else text(fit(tr("blanks", page.blanks), 289), 10, 41, MUTED);
        if (plates && page.rows[0].state == State.EMPTY) {
            drawRect(8, 58, 292, 50, SURFACE);
            text(fit(tr(tracked ? "recent_empty" : goals ? "target_empty" : "plate_empty"), 278), 14, 68, TEXT);
            String supply = goals ? "target_supply" : paired ? "paired_supply" : "plate_supply";
            text(fit(tr(supply), 278), 14, 86, MUTED);
            if (pairedDiscovery)
                text(fit(tr(display.pairWatch.active() ? "pair_on" : "watch_hint"), 286), 10, 181, MUTED);
            if (discovery) text(fit(tr(display.watch.active() ? "watch_on" : "watch_hint"), 286), 10, 181, MUTED);
            return;
        }
        for (int i = 0; i < (requested && !plates ? 1 : page.rows.length); i++) {
            Row row = page.rows[i];
            int y = 58 + i * 39;
            if (plates && row.state == State.EMPTY) break;
            int tone = row.state == State.READY ? GOOD : row.state == State.EMPTY ? MUTED : WARN;
            drawRect(8, y, 292, 36, SURFACE);
            drawRect(8, y, 2, 36, tone);
            text("" + (i + 1), 14, y + 6, MUTED);
            if (row.output == null) {
                text(fit(status(row), 264), 26, y + 6, tone);
                continue;
            }
            text(fit(name(row.input), 168), 26, y + 3, TEXT);
            text(fit("→ " + name(row.output), 168), 26, y + 14, TEXT);
            boolean compare = row.state == State.ALTERNATIVE;
            text(fit(compare ? existing(row) : cost(row), 168), 26, y + 25, INCOMING);
            drawRect(199, y + 4, 1, 28, RULE);
            String site = page.toSecond(i) ? "B" : "A";
            if (canPick(i) || canPlace(i, false) || canPlace(i, true)) {
                String target = paired ? site + "  " : "";
                text(fit(row.state == State.READY ? target + status(row) : tr("excluded"), 89), 207, y + 4, tone);
                continue;
            }
            if (row.variants != null) {
                text(fit(status(row), 89), 207, y + 4, tone);
                continue;
            }
            if (row.state == State.CONFLICT || compare) {
                String location = row.existingSlot < 0 ? tr("on_grid")
                    : tr("location", row.existingSlot < 36 ? "A" : "B", row.existingSlot % 36 + 1);
                text(fit(location, 89), 207, y + (compare ? 3 : 7), ACTION);
            } else text(site, 207, y + 7, ACTION);
            text(fit(status(row), 89), 207, y + (compare ? 14 : 21), tone);
            if (compare) text(fit(tr("me_yield", row.existingYield), 89), 207, y + 25, INCOMING);
        }
        if (plates) {
            String help = goals ? comparisonHelp(ready() ? "target_help" : "fix_conflict") : "plate_help";
            if (remainder) help = comparisonHelp(ready() ? "remainder_help" : "fix_conflict");
            if (paired && ready()) help = "place_help";
            if (tracked) help = source == Source.PAIRED_WATCHED ? "pair_reviewed" : "watch_review";
            if (pairedDiscovery) help = display.pairWatch.active() ? "pair_on" : "watch_hint";
            if (discovery) help = display.watch.active() ? "watch_on" : "watch_hint";
            for (Row row : page.rows) {
                if (row.state == State.NO_INGOT) help = "fix_no_ingot";
                if (paired && ready() && (row.state == State.MISSING || row.state == State.FULL)) continue;
                if (source.singleSitePlates() && (row.state == State.MISSING || row.state == State.FULL) && ready()) {
                    help = "pick_help";
                    break;
                }
                if (row.state == State.MISSING) help = "fix_missing";
                if (row.state == State.FULL)
                    help = remainder ? "remainder_full" : paired ? "fix_pair_full" : "fix_full";
            }
            text(fit(tr(help), 286), 10, 181, ready() ? MUTED : WARN);
            return;
        }
        if (requested) {
            Row row = page.rows[0];
            drawRect(8, 104, 292, 50, SURFACE);
            text(fit(tr("scope"), 270), 14, 111, MUTED);
            text(
                fit(
                    tr(
                        "fix_" + row.state.name()
                            .toLowerCase(Locale.ROOT)),
                    278),
                14,
                126,
                ready() ? GOOD : WARN);
            text(fit(tr(ready() ? "keep" : "retry"), 278), 14, 141, MUTED);
            text(fit(tr("isolated"), 286), 10, 181, MUTED);
            return;
        }
        int left = display.receipt == null ? 8 : 66;
        if (display.pairWatch.active()) {
            if (!display.watch.active()) text(fit(tr("pair_on"), 179 - left), left, 182, MUTED);
            return;
        }
        if (display.watch.active()) {
            text(
                fit(tr(display.watch == WatchMode.NEW ? "watch_found" : "watch_quiet"), 193 - left),
                left,
                182,
                display.watch == WatchMode.NEW ? INCOMING : MUTED);
            return;
        }
        boolean mixed = page.second != null && page.wiremill != page.secondWiremill;
        text(fit(tr(comparisonHelp(mixed ? "mixed" : "help")), 300 - left), left, 181, MUTED);
    }
}
