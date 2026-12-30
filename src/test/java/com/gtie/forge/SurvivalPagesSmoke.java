package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalClientSmoke.translated;
import static com.gtie.forge.SurvivalFilterSmoke.button;
import static com.gtie.forge.SurvivalFilterSmoke.press;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.text.RichText;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.forge.TerminalUI.PageSync;

/** Exercise both navigation buttons and a server-side search outside the visible page. */
final class SurvivalPagesSmoke {

    // Only opt in on a disposable display. Never overwrite the developer's clipboard in a normal test run.
    private static final boolean CLIPBOARD = Boolean.getBoolean("gtie.smokeClipboard");
    private final Row first;
    private long nextAction;
    private int sequence;
    volatile boolean withholding, readyForPower, sawDisabled, sawEnabled, readyForRefill;
    private Interactable stoppedStatus;
    private boolean checkedRefill;
    private boolean turned, sawShrink, northTurn;
    private boolean sawSpace, clearedSpace;
    private String target;
    private TextFieldWidget search;
    private boolean focused, restored, returning;

    SurvivalPagesSmoke(Row first) {
        this.first = first;
    }

    boolean observe(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, boolean depleted) {
        if (!sawSpace && message.power.stored > 8064) {
            sawSpace = true;
            System.out.println(
                "GTIE PASS: MK I " + I18n.format("gtie.power.reserve", message.power.stored / 16)
                    + " "
                    + I18n.format("gtie.power.space", 128, message.power.stored - 8064));
        }
        if (sawSpace && message.power.stored <= 8064) clearedSpace = true;
        if (restored) return checkReturn(window, sync, message);
        if (message.sequence < 3) {
            observeRecovery(window, sync, message);
            return false;
        }
        if (message.sequence < 5) {
            observeNearest(window, message);
            return false;
        }
        if (message.sequence < 7 || message.sequence == 9 || message.sequence == 12) {
            observeCharge(window, sync, message);
            return false;
        }
        if (message.sequence < 12) {
            observeEmptyShortcut(window, sync, message);
            return false;
        }
        if (message.sequence == 16 || message.sequence == 17) {
            observeChargeShortcut(window, sync, message);
            return false;
        }
        // A page turn keeps the last confirmed page visible until the server replies.
        if ((sequence == 1 || sequence == 2) && message.sequence == sequence + 12) return false;
        check(message.sequence == sequence + (sequence < 3 ? 13 : 15), "page sequence " + sequence);
        TerminalPage page = message.page;
        if (sequence == 0) {
            // Wait through construction and the first round of two GT reads per tick.
            if (page.total < 17) return false;
            for (Row row : page.rows) if (row.state != State.IDLE) return false;
        }
        boolean cold = sequence >= 4 && page.rows.get(0).state == State.NO_POWER;
        String footer = verify(window, page, cold);

        // Respect the client request interval without blocking the render thread.
        if (PageSync.now() < nextAction) return false;
        button(window, translated("all"));
        if (sequence <= 1 || sequence == 4) {
            if (!checkMachineHint(window, sequence != 0, cold)) return false;
        }
        if (CLIPBOARD && sequence <= 1) {
            TextWidget<?> cell = positionCell(window, 0);
            if (hint(cell).isEmpty()) return false; // First frame with the new address has not drawn yet.
            Row row = page.rows.get(0);
            check(row.x < 0 && row.z < 0, "signed clipboard fixture");
            String expected = row.x + " " + row.y + " " + row.z;
            check(hint(cell).equals(translated("copy")), "copy prompt");
            check(
                ((Interactable) cell).onMousePressed(0) == Interactable.Result.SUCCESS
                    && expected.equals(GuiScreen.getClipboardString())
                    && hint(cell).equals(translated("copied")),
                "copy visible address " + expected);
            System.out.println("GTIE PASS: copied " + expected + " on page " + (sequence + 1) + ", " + hint(cell));
            if (sequence == 1) checkBlocked(window, 1);
        }
        if (!focused || sequence != 4) System.out.println("GTIE Survival: sequence " + sequence + ", " + footer);
        if (sequence == 0) {
            press(button(window, ">"), 0);
            checkController(window, message, null);
            checkStateHint(window);
            checkEnergy(window, -1);
            checkBlocked(window, 0);
        } else if (sequence == 1) {
            target = Integer.toString(page.rows.get(0).x);
            press(button(window, "<"), 0);
        } else if (sequence == 2) {
            search = SurvivalFilterSmoke.typeCoordinates(window, sync, target);
            check(search.onKeyPressed('\r', Keyboard.KEY_RETURN) == Interactable.Result.SUCCESS, "submit X");
            check(sync.display() == null, "hide first page during search");
            checkController(window, null, null);
            checkEnergy(window, -1);
            checkBlocked(window, 0);
        } else if (sequence == 3) {
            check(
                sync.feed.query()
                    .equals(TerminalQuery.of(target, null))
                    && search.getText()
                        .equals(target)
                    && !search.isFocused(),
                "page-two X query");
            if (!follow(window, sync, 0, "focus")) return false;
            target = page.rows.get(0)
                .coordinates();
        } else if (sequence == 4) {
            check(
                target.equals(search.getText()) && sync.feed.query()
                    .equals(TerminalQuery.of(target, null))
                    && target.equals(
                        page.rows.get(0)
                            .coordinates()),
                "keep exact address across power loss");
            if (!cold) focused = true;
            if (!cold || !depleted) return false;
            check(focused, "focused before power loss");
            System.out.println("GTIE PASS: focused " + target + " from IDLE to NO_POWER with blank EU");
            SurvivalFilterSmoke.reset(window, sync);
        } else {
            check(
                search.getText()
                    .isEmpty()
                    && sync.feed.query()
                        .equals(TerminalQuery.ALL),
                "reset search");
            restored = true;
            System.out.println(
                "GTIE Survival: page 1 -> 2 -> 1, unique X " + (first.x + 1) + ", reset to 16 of 17, same window");
            return false;
        }
        sequence++;
        nextAction = PageSync.now() + 250;
        return false;
    }

    private boolean checkReturn(GuiContainerWrapper window, PageSync sync, TerminalProtocol message) {
        long step = message.sequence - 20;
        if (step == 0) {
            if (!returning) {
                press(button(window, ">"), 0);
                returning = true;
            }
        } else if (step == 1) {
            check(message.page.index == 1 && message.page.total == 17, "second page before focus");
            follow(window, sync, 0, "focus");
        } else if (step == 2) {
            check(message.page.total == 1 && target.equals(search.getText()), "focus from page two");
            back(window, sync);
        } else if (step == 4 || step == 9) {
            check(
                message.page.index == 1 && message.page.total == 17
                    && target.equals(
                        message.page.rows.get(0)
                            .coordinates())
                    && search.getText()
                        .isEmpty()
                    && sync.feed.query()
                        .equals(TerminalQuery.ALL)
                    && !sync.feed.canReturn(PageSync.now()),
                "only show page two after restoring the original query");
            checkEnergy(window, -1);
            if (step == 4) {
                System.out
                    .println("GTIE PASS: restored page two after machine focus without exposing the intermediate page");
                Interactable status = powerHint(window, message, true, false);
                check(
                    status.onMousePressed(1) == Interactable.Result.SUCCESS && sync.display() == null
                        && status.onMousePressed(1) == Interactable.Result.IGNORE,
                    "one state search from page two");
                SurvivalFilterSmoke.blank(window, "updating");
                return false;
            }
            System.out.println(
                "GTIE PASS: page two -> NO_POWER -> machine -> NO_POWER -> page two, " + translated("focus_state"));
            press(button(window, translated("all")), 1);
            press(button(window, translated("no_reading")), 1);
            SurvivalFilterSmoke.blank(window, "updating");
        } else if (step == 5 || step == 7 || step == 11) {
            check(
                sync.feed.query()
                    .equals(TerminalQuery.of("", State.NO_POWER))
                    && search.getText()
                        .isEmpty()
                    && message.page.index == 0
                    && message.page.total == 17
                    && message.page.rows.stream()
                        .allMatch(r -> r.state == State.NO_POWER && !r.hasReading()),
                "network-wide state results without EU");
            button(window, translated("no_power"));
            Interactable status = powerHint(window, message, false, false);
            check(status.onMousePressed(1) == Interactable.Result.IGNORE, "no recursive state search");
            if (step == 5) follow(window, sync, 0, "focus");
            else back(window, sync);
        } else if (step == 6) {
            check(
                message.page.total == 1 && search.getText()
                    .equals(first.coordinates())
                    && message.page.rows.get(0)
                        .coordinates()
                        .equals(first.coordinates()),
                "machine inside state search");
            back(window, sync);
        } else {
            check(
                (step == 10 || step == 12) && message.page.total == 0
                    && message.power.status == ControllerPower.Status.LOW_POWER,
                "no empty matches after MK I stops");
            button(window, translated("empty_buffer"));
            SurvivalFilterSmoke.blank(window, "no_matches");
            checkEnergy(window, -1);
            check(sawSpace && clearedSpace, "show then clear MV space hint on the open terminal");
            if (step == 10) {
                System.out.println("GTIE PASS: no empty buffers reported without controller power");
                Interactable header = (Interactable) checkController(window, message, message);
                check(
                    header.onMousePressed(1) == Interactable.Result.SUCCESS && sync.display() == null
                        && header.onMousePressed(1) == Interactable.Result.IGNORE,
                    "one outage search from the MK I");
                SurvivalFilterSmoke.blank(window, "updating");
                return false;
            }
            check(!sync.feed.canReturn(PageSync.now()), "restored empty filter without a loop");
            System.out
                .println("GTIE PASS: empty filter -> 17 NO_POWER -> empty filter, " + translated("find_unpowered"));
            return true;
        }
        return false;
    }

    static void back(GuiContainerWrapper window, PageSync sync) {
        RichTooltip tooltip = button(window, "x").getTooltip();
        tooltip.buildTooltip();
        check(
            ((RichText) tooltip.getRichText()).getAsStrings()
                .contains(translated("back")),
            "return hint");
        press(button(window, "x"), 1);
        check(!sync.feed.canReturn(PageSync.now()) && sync.display() == null, "pending return");
        SurvivalFilterSmoke.blank(window, "updating");
    }

    private void observeRecovery(GuiContainerWrapper window, PageSync sync, TerminalProtocol message) {
        TerminalPage page = message.page;
        if (message.sequence == 0) {
            if (page.total < 17) return;
            press(button(window, translated("all")), 1);
            SurvivalFilterSmoke.blank(window, "updating");
            return;
        }
        button(window, translated("no_reading"));
        checkEnergy(window, -1);
        for (Row row : page.rows) check(!row.hasReading() && row.stored == -1 && row.capacity == -1, "no live EU");
        if (message.sequence == 1) {
            check(page.total == 17 && page.index == 0, "all missing on page one");
            if (!turned) {
                // Click on the first confirmed frame, even inside the request cooldown.
                press(button(window, ">"), 0);
                checkStateHint(window);
                turned = true;
            }
        } else if (page.total == 17) {
            check(page.index == 1 && page.rows.get(0).state == State.NO_POWER, "unpowered last row");
            if (!readyForPower) {
                check(message.power.status == ControllerPower.Status.LOW_POWER, "initial shortage");
                if (stoppedStatus == null) {
                    stoppedStatus = powerHint(window, message, true, true);
                    withholding = true;
                }
                if (withholding) return;
                stoppedStatus = powerHint(window, message, true, false);
                readyForPower = true;
            } else if (message.power.status == ControllerPower.Status.DISABLED && !sawDisabled) {
                rejectOldCopy();
                stoppedStatus = powerHint(window, message, true, true);
                System.out.println("GTIE PASS: disabled MK I, " + translated("controller_disabled"));
                sawDisabled = true;
            } else if (message.power.status == ControllerPower.Status.LOW_POWER && sawDisabled && !sawEnabled) {
                rejectOldCopy();
                stoppedStatus = powerHint(window, message, true, false);
                sawEnabled = true;
            }
        } else {
            check(readyForPower && checkedRefill && page.index == 0 && page.total <= 16, "clamp during recovery");
            if (page.total > 0) {
                sawShrink = true;
                return;
            }
            check(sawShrink, "missing partial recovery");
            SurvivalFilterSmoke.blank(window, "no_matches");
            System.out.println("GTIE PASS: " + translated("no_reading") + ", 17 -> partial page one -> 0");
            press(button(window, translated("no_reading")), 1);
            press(button(window, translated("empty_buffer")), 1);
            press(button(window, translated("lowest_charge")), 1);
            SurvivalFilterSmoke.blank(window, "updating");
        }
    }

    private void rejectOldCopy() {
        if (CLIPBOARD) GuiScreen.setClipboardString("untouched");
        check(
            stoppedStatus.onMousePressed(0) == Interactable.Result.IGNORE
                && (!CLIPBOARD || "untouched".equals(GuiScreen.getClipboardString())),
            "old MK I hint after power change");
    }

    void checkInterrupted(GuiContainerWrapper window, PageSync sync) {
        check(sync != null && sync.feed.interrupted(PageSync.now()), "lost updates during shortage");
        rejectOldCopy();
        checkStateHint(window);
        SurvivalFilterSmoke.blank(window, "interrupted");
        System.out.println("GTIE PASS: interrupted NO_POWER hid MK I and blocked copy");
        withholding = false;
    }

    void checkRefilled() {
        check(sawEnabled, "shortage before first MV packet");
        rejectOldCopy();
        checkedRefill = true;
        System.out.println("GTIE PASS: READY stopped old controller copy");
    }

    private static Interactable powerHint(GuiContainerWrapper window, TerminalProtocol message, boolean filter,
        boolean copy) {
        String address = message.controller.coordinates();
        check(
            !address.equals(
                message.page.rows.get(0)
                    .coordinates()),
            "controller differs from machine");
        List<String> lines = new ArrayList<>();
        lines.add(
            message.power.status == ControllerPower.Status.DISABLED ? translated("controller_disabled")
                : I18n.format("gtie.terminal.shortfall", 16 - message.power.stored));
        lines.add(I18n.format("gtie.terminal.controller_at", address));
        lines.add(expectedOffset(true));
        lines.add(translated("copy_controller"));
        if (filter) lines.add(translated("focus_state"));
        Interactable cell = (Interactable) checkStateHint(window, lines.toArray(new String[0]));
        if (copy && CLIPBOARD) {
            GuiScreen.setClipboardString("untouched");
            check(
                cell.onMousePressed(0) == Interactable.Result.SUCCESS && address.equals(GuiScreen.getClipboardString()),
                "copy stopped MK I from the machine status");
            lines.set(3, translated("copied"));
            checkStateHint(window, lines.toArray(new String[0]));
            System.out.println("GTIE PASS: NO_POWER copied MK I " + address + ", " + lines.get(0));
        }
        return cell;
    }

    private boolean nearestTurn;

    private void observeNearest(GuiContainerWrapper window, TerminalProtocol message) {
        if (message.sequence == 3 && nearestTurn) return;
        RichTooltip tooltip = button(window, translated("nearest")).getTooltip();
        tooltip.buildTooltip();
        check(
            tooltip.isAutoUpdate() && ((RichText) tooltip.getRichText()).getAsStrings()
                .contains(translated("nearest_help")),
            "nearest filter hint");
        TerminalPage page = message.page;
        boolean tail = message.sequence == 4;
        check(
            page.total == 17 && page.index == (tail ? 1 : 0) && page.rows.size() == (tail ? 1 : 16),
            "nearest page size");
        for (int i = 0; i < page.rows.size(); i++) {
            Row row = page.rows.get(i);
            // Distances squared start at 2, 2, 3, 3. Ties retain the original binding order.
            int dx = tail ? 15 : i < 2 ? i : i == 2 ? 0 : i - 1;
            boolean lower = !tail && i == 0;
            check(
                row.x == first.x + dx && row.y == first.y + (lower ? 0 : 1)
                    && row.z == first.z
                    && row.state == State.IDLE
                    && row.stored == (!tail && i < 2 ? 0 : 128),
                "nearest 3D order at " + i);
        }
        if (!tail) {
            press(button(window, ">"), 0);
            checkBlocked(window, 0);
            nearestTurn = true;
        } else {
            System.out.println(
                "GTIE PASS: " + translated("nearest")
                    + " 17, host "
                    + (first.x + 1)
                    + " from page two to row two, farthest "
                    + page.rows.get(0)
                        .coordinates());
            press(button(window, translated("nearest")), 0);
            SurvivalFilterSmoke.blank(window, "updating");
        }
    }

    private static boolean checkMachineHint(GuiContainerWrapper window, boolean upper, boolean cold) {
        TextWidget<?> cell = positionCell(window, 0);
        if (hint(cell).isEmpty()) return false;
        List<String> lines = ((RichText) cell.getTooltip()
            .getRichText()).getAsStrings();
        String side = I18n.format("gtie.terminal.cover_side", I18n.format("gtie.tool.face.2"));
        String south = I18n.format("gtie.terminal.offset.3", 3);
        String position = upper
            ? I18n.format("gtie.terminal.offset.5", 1) + " · "
                + south
                + " · "
                + I18n.format("gtie.terminal.offset.1", 1)
            : south;
        String offset = I18n.format("gtie.terminal.offset", position);
        check(
            lines.size() == (cold ? 2 : 4) && lines.contains(offset) == !cold && lines.contains(side) == !cold,
            "live host guidance " + lines);
        return true;
    }

    private void observeCharge(GuiContainerWrapper window, PageSync sync, TerminalProtocol message) {
        boolean ranked = message.sequence == 5;
        String filter = ranked ? "lowest_charge" : "empty_buffer";
        RichTooltip tooltip = button(window, translated(filter)).getTooltip();
        tooltip.buildTooltip();
        check(
            tooltip.isAutoUpdate() && ((RichText) tooltip.getRichText()).getAsStrings()
                .contains(translated(filter + "_help")),
            "localized charge hint");
        TerminalPage page = message.page;
        check(
            page.index == 0 && page.total > 0
                && page.rows.get(0)
                    .coordinates()
                    .equals(first.coordinates()),
            "original empty machine first");
        checkEnergy(window, 0, 0, ranked);
        for (int i = 0; i < page.rows.size(); i++) {
            Row row = page.rows.get(i);
            check(
                row.state == State.IDLE && row.stored == (i < 2 ? 0 : 128) && row.capacity == 8192,
                "current charge order " + i);
            if (i == 1) check(
                row.x == first.x + 1 && row.y == first.y + 1 && row.z == first.z,
                "empty machine moved from the second page");
        }
        if (ranked) {
            check(page.total == 17 && page.rows.size() == 16, "rank all live machines before pagination");
            press(button(window, translated(filter)), 0);
            SurvivalFilterSmoke.blank(window, "updating");
            checkEnergy(window, -1);
        } else if (message.sequence == 6) {
            check(page.total == 2, "both empty before navigation");
            SurvivalFilterSmoke.reset(window, sync);
            press(button(window, translated("all_faces")), 0);
            press(button(window, translated("face.0")), 0);
            press(button(window, translated("face.1")), 0);
        } else if (message.sequence == 9) {
            check(page.total == 2, "empty shortcut found both machines");
            button(window, translated("all_faces"));
            back(window, sync);
        } else if (page.total == 2) {
            readyForRefill = true;
        } else {
            check(readyForRefill && page.total == 1, "drop the charged host after a fresh sample");
            System.out.println(
                "GTIE PASS: " + translated("lowest_charge") + " 17, " + translated(filter) + " 2 -> 1 after 128 EU");
            SurvivalFilterSmoke.reset(window, sync);
            nextAction = PageSync.now() + 250;
        }
    }

    private void observeEmptyShortcut(GuiContainerWrapper window, PageSync sync, TerminalProtocol message) {
        TerminalPage page = message.page;
        button(window, translated("face.2"));
        button(window, translated("all"));
        check(page.total == 17 && !sync.feed.canReturn(PageSync.now()), "original NORTH query");
        if (message.sequence == 7) {
            if (!northTurn) {
                press(button(window, ">"), 0);
                northTurn = true;
            }
            return;
        }
        Row last = page.rows.get(0);
        check(
            (message.sequence == 8 || message.sequence == 11) && page.index == 1
                && page.rows.size() == 1
                && last.x == first.x + 1
                && last.y == first.y + 1
                && last.z == first.z
                && last.stored == 0,
            "only page two after returning to NORTH");
        if (message.sequence == 11)
            System.out.println("GTIE PASS: page two NORTH -> two empty buffers -> page two NORTH");
        followEnergy(window, sync, 0);
    }

    private void observeChargeShortcut(GuiContainerWrapper window, PageSync sync, TerminalProtocol message) {
        if (message.sequence == 16) {
            check(
                message.page.total == 1 && search.getText()
                    .equals(target) && message.page.rows.get(0).stored == 128,
                "positive buffer in the address search");
            followEnergy(window, sync, 128);
            return;
        }
        button(window, translated("lowest_charge"));
        check(
            search.getText()
                .isEmpty() && message.page.total == 17
                && message.page.index == 0
                && message.page.rows.size() == 16,
            "network ranking from one reading");
        for (int i = 0; i < 16; i++) {
            Row row = message.page.rows.get(i);
            check(row.stored == (i == 0 ? 0 : 128) && row.capacity == 8192, "lowest charge first");
        }
        checkEnergy(window, 1, 128, false);
        back(window, sync);
        check(target.equals(search.getText()), "return to X from charge ranking");
        System.out.println("GTIE PASS: address -> 17 machines by charge -> original address field");
    }

    private static void followEnergy(GuiContainerWrapper window, PageSync sync, int stored) {
        Interactable cell = checkEnergy(window, stored);
        check(
            cell.onMousePressed(0) == Interactable.Result.IGNORE
                && cell.onMousePressed(1) == Interactable.Result.SUCCESS
                && sync.display() == null
                && cell.onMousePressed(1) == Interactable.Result.IGNORE,
            "one search per energy shortcut");
        SurvivalFilterSmoke.blank(window, "updating");
        checkEnergy(window, -1);
    }

    static boolean follow(GuiContainerWrapper window, PageSync sync, int slot, String action) {
        TextWidget<?> cell = positionCell(window, slot);
        if (hint(cell).isEmpty()) return false; // Wait for the new position to be drawn.
        check(
            ((RichText) cell.getTooltip()
                .getRichText()).getAsStrings()
                    .contains(translated(action))
                && ((Interactable) cell).onMousePressed(1) == Interactable.Result.SUCCESS
                && sync.display() == null,
            "right-click position " + action);
        checkBlocked(window, slot);
        return true;
    }

    private static TextWidget<?> positionCell(GuiContainerWrapper window, int slot) {
        for (IWidget widget : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (widget instanceof TextWidget<?> && widget instanceof Interactable
                && widget.getArea().rx == 10
                && widget.getArea().ry == 50 + slot * 10) return (TextWidget<?>) widget;
        }
        throw new AssertionError("Missing position cell " + slot);
    }

    private static String hint(TextWidget<?> cell) {
        RichTooltip tooltip = cell.getTooltip();
        tooltip.buildTooltip();
        return tooltip.isEmpty() ? ""
            : ((RichText) tooltip.getRichText()).getAsStrings()
                .get(0);
    }

    static TextWidget<?> checkStateHint(GuiContainerWrapper window, String... expected) {
        for (IWidget widget : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (!(widget instanceof TextWidget<?>) || widget.getArea().rx != 145 || widget.getArea().ry != 50) continue;
            TextWidget<?> cell = (TextWidget<?>) widget;
            check(
                cell.getTooltip() != null && cell.getTooltip()
                    .isAutoUpdate(),
                "dynamic state hint");
            RichTooltip tooltip = cell.getTooltip();
            tooltip.buildTooltip();
            if (expected.length == 0) check(tooltip.isEmpty(), "old state hint");
            else {
                List<String> actual = ((RichText) tooltip.getRichText()).getAsStrings();
                check(
                    actual.equals(Arrays.asList(expected)),
                    "expected " + Arrays.toString(expected) + ", got " + actual);
            }
            return cell;
        }
        throw new AssertionError("Missing first state cell");
    }

    // The test player stands two blocks north of the cable. The controller is one block farther west.
    static String expectedOffset(boolean controller) {
        String west = I18n.format("gtie.terminal.offset.4", 1);
        String south = I18n.format("gtie.terminal.offset.3", 2);
        return I18n.format("gtie.terminal.offset", controller ? west + " · " + south : south);
    }

    static void focusBreak(GuiContainerWrapper window, PageSync sync, Row row, String hint) {
        if (CLIPBOARD) checkRepairCopy(window, sync, row, hint);
        Interactable cell = (Interactable) checkStateHint(
            window,
            hint,
            expectedOffset(false),
            translated("copy_break"),
            translated("focus_break"));
        check(
            cell.onMousePressed(1) == Interactable.Result.SUCCESS && sync.display() == null
                && cell.onMousePressed(1) == Interactable.Result.IGNORE
                && cell.onMousePressed(0) == Interactable.Result.IGNORE,
            "focus once and block pending clicks");
        if (CLIPBOARD) check("untouched".equals(GuiScreen.getClipboardString()), "focus changed clipboard");
        SurvivalFilterSmoke.blank(window, "updating");
    }

    static void returnFromBreak(GuiContainerWrapper window, PageSync sync, Row row, String hint) {
        button(window, translated("at_break"));
        check(
            sync.feed.query()
                .equals(TerminalQuery.select(row.removedCable.coordinates(), TerminalQuery.Filter.AT_BREAK, null)),
            "search by cable instead of machine");
        checkStateHint(window, hint, expectedOffset(false), translated("copy_break"));
        back(window, sync);
    }

    private static void checkRepairCopy(GuiContainerWrapper window, PageSync sync, Row row, String hint) {
        Interactable cell = (Interactable) checkStateHint(
            window,
            hint,
            expectedOffset(false),
            translated("copy_break"),
            translated("focus_break"));
        String cable = row.removedCable.coordinates();
        check(
            !row.coordinates()
                .equals(cable)
                && ((Interactable) positionCell(window, 0)).onMousePressed(0) == Interactable.Result.SUCCESS
                && row.coordinates()
                    .equals(GuiScreen.getClipboardString()),
            "host coordinate copy");
        check(
            cell.onMousePressed(2) == Interactable.Result.IGNORE && row.coordinates()
                .equals(GuiScreen.getClipboardString())
                && cell.onMousePressed(0) == Interactable.Result.SUCCESS
                && cable.equals(GuiScreen.getClipboardString()),
            "copy the visible repair position only on left click");
        checkStateHint(window, hint, expectedOffset(false), translated("copied"), translated("focus_break"));

        // Change the local filter between tooltip and click, before another request or draw.
        TerminalQuery original = sync.feed.query();
        sync.feed.select(TerminalQuery.of("", State.IDLE));
        checkNoRepairCopy(cell);
        sync.feed.select(original);
        System.out
            .println("GTIE PASS: copied host " + row.coordinates() + " and break " + cable + ", blocked after filter");
    }

    static void checkRepairedState(GuiContainerWrapper window) {
        Interactable status = (Interactable) checkStateHint(window, translated("help.idle"), translated("focus_state"));
        checkNoCableAddress(status);
    }

    static void checkNoRepairCopy(Interactable cell) {
        check(cell.onMousePressed(1) == Interactable.Result.IGNORE, "old break selected");
        checkNoCableAddress(cell);
    }

    private static void checkNoCableAddress(Interactable cell) {
        if (CLIPBOARD) GuiScreen.setClipboardString("untouched");
        check(
            cell.onMousePressed(0) == Interactable.Result.IGNORE
                && (!CLIPBOARD || "untouched".equals(GuiScreen.getClipboardString())),
            "old repair location copied");
    }

    static void checkBlocked(GuiContainerWrapper window, int slot) {
        TextWidget<?> cell = positionCell(window, slot);
        if (CLIPBOARD) GuiScreen.setClipboardString("untouched");
        check(
            ((Interactable) cell).onMousePressed(1) == Interactable.Result.IGNORE && hint(cell).isEmpty(),
            "stale focus in slot " + slot);
        if (CLIPBOARD) check(
            ((Interactable) cell).onMousePressed(0) == Interactable.Result.IGNORE
                && "untouched".equals(GuiScreen.getClipboardString()),
            "stale copy in slot " + slot);
    }

    static void copyController(GuiContainerWrapper window, TerminalProtocol message, String address) {
        TextWidget<?> cell = checkController(window, message, message);
        if (!CLIPBOARD) return;
        GuiScreen.setClipboardString("untouched");
        Interactable header = (Interactable) cell;
        check(
            header.onMousePressed(1) == Interactable.Result.IGNORE
                && "untouched".equals(GuiScreen.getClipboardString()),
            "wrong button copied MK I");
        check(
            header.onMousePressed(0) == Interactable.Result.SUCCESS && address.equals(GuiScreen.getClipboardString()),
            "copy MK I with no sensors");
        RichTooltip tooltip = cell.getTooltip();
        tooltip.buildTooltip();
        check(
            ((RichText) tooltip.getRichText()).getAsStrings()
                .contains(translated("copied")),
            "MK I copy feedback");
        System.out.println(
            "GTIE PASS: copied MK I " + address
                + " without sensors, "
                + translated("copied")
                + ", "
                + expectedOffset(true));
    }

    static TextWidget<?> checkController(GuiContainerWrapper window, TerminalProtocol message,
        TerminalProtocol target) {
        return checkController(window, message, target, false);
    }

    static TextWidget<?> checkController(GuiContainerWrapper window, TerminalProtocol message, TerminalProtocol target,
        boolean listingUnloaded) {
        String expected = "";
        List<String> details = new ArrayList<>();
        if (message != null) {
            ControllerPower power = message.power;
            check(power != ControllerPower.UNAVAILABLE, "missing MK I reading");
            String status = power.status.name()
                .toLowerCase(Locale.ROOT);
            expected = I18n.format("gtie.terminal.mk1." + status, power.stored);
            String detail = I18n.format("gtie.diagnostic.mk1." + status, power.stored, 8192, 16);
            details.add(detail);
            String reserve = I18n.format("gtie.power.reserve", power.stored / 16);
            check(!reserve.equals("gtie.power.reserve"), "localized MK I reserve");
            details.add(reserve);
            if (power.hasFlow()) {
                String flow = I18n.format("gtie.power.flow", power.receivedEU, power.spentEU);
                check(!flow.equals("gtie.power.flow"), "localized MK I meter");
                details.add(flow);
            }
            if (power.stored > 8064) {
                String space = I18n.format("gtie.power.space", 128, power.stored - 8064);
                check(!space.equals("gtie.power.space"), "localized MV space");
                details.add(space);
            }
            if (target != null) {
                check(target == message && target.slots != null, "same page with MK I counts");
                String counts = I18n.format(
                    "gtie.terminal.free_slots",
                    target.slots.cables,
                    target.slots.sensors,
                    target.slots.terminals);
                check(counts.contains(Integer.toString(target.slots.cables)), "localized slot counts");
                details.add(counts);
                if (target.slots.unloadedSensors > 0 && !listingUnloaded) {
                    String prompt = I18n.format("gtie.terminal.show_unloaded", target.slots.unloadedSensors);
                    check(
                        prompt.contains(Integer.toString(target.slots.unloadedSensors)),
                        "localized reservation hint");
                    details.add(prompt);
                } else if (target.page.total == 0 && target.slots.sensors < 32
                    && target.slots.unloadedSensors == 0
                    && (power.status == ControllerPower.Status.DISABLED
                        || power.status == ControllerPower.Status.LOW_POWER)
                    && !SurvivalClientSmoke.labels(window)
                        .contains(translated("empty"))) {
                            details.add(translated("find_unpowered"));
                        }
                String address = target.controller.coordinates();
                String location = I18n.format("gtie.terminal.controller_at", address);
                check(location.contains(address), "localized MK I address");
                details.add(location);
                details.add(expectedOffset(true));
                details.add(translated("copy"));
            }
            check(
                expected.contains(power.stored + " EU") && detail.contains(power.stored + " / 8192 EU"),
                "localized MK I buffer");
        }
        for (IWidget widget : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (!(widget instanceof TextWidget<?>) || widget.getArea().rx != 156 || widget.getArea().ry != 5) continue;
            TextWidget<?> cell = (TextWidget<?>) widget;
            if (target == null) check(
                ((Interactable) cell).onMousePressed(1) == Interactable.Result.IGNORE,
                "old reservation shortcut");
            if (target == null && CLIPBOARD) {
                // Try the previously drawn address before rebuilding the tooltip.
                GuiScreen.setClipboardString("untouched");
                check(
                    ((Interactable) cell).onMousePressed(0) == Interactable.Result.IGNORE
                        && "untouched".equals(GuiScreen.getClipboardString()),
                    "old MK I location copied");
            }
            RichTooltip tooltip = cell.getTooltip();
            tooltip.buildTooltip();
            check(
                SurvivalClientSmoke.labels(window)
                    .get(1)
                    .equals(expected) && tooltip.isAutoUpdate()
                    && (details.isEmpty() ? tooltip.isEmpty()
                        : details.equals(((RichText) tooltip.getRichText()).getAsStrings())),
                "MK I header and tooltip " + expected + " " + details);
            return cell;
        }
        throw new AssertionError("Missing MK I header");
    }

    static Interactable checkEnergy(GuiContainerWrapper window, int stored) {
        return checkEnergy(window, 0, stored, stored >= 0);
    }

    private static Interactable checkEnergy(GuiContainerWrapper window, int slot, int stored, boolean prompt) {
        for (IWidget widget : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (!(widget instanceof TextWidget<?>) || widget.getArea().rx != 219
                || widget.getArea().ry != 50 + slot * 10) continue;
            RichTooltip tooltip = ((TextWidget<?>) widget).getTooltip();
            check(tooltip != null && tooltip.isAutoUpdate(), "dynamic energy tooltip");
            tooltip.buildTooltip();
            if (stored < 0) check(tooltip.isEmpty(), "old energy tooltip");
            else {
                Locale locale = Locale.forLanguageTag(Minecraft.getMinecraft().gameSettings.language.replace('_', '-'));
                NumberFormat eu = NumberFormat.getIntegerInstance(locale);
                List<String> lines = ((RichText) tooltip.getRichText()).getAsStrings();
                List<String> expected = new ArrayList<>(
                    Arrays.asList(
                        I18n.format("gtie.terminal.stored", eu.format(stored)),
                        I18n.format("gtie.terminal.capacity", eu.format(8192)),
                        I18n.format("gtie.terminal.fill", TerminalView.fill(stored, 8192, locale))));
                if (prompt) expected.add(translated(stored == 0 ? "focus_empty" : "focus_charge"));
                check(lines.equals(expected), "energy tooltip " + lines);
            }
            Interactable cell = (Interactable) widget;
            if (!prompt)
                check(cell.onMousePressed(1) == Interactable.Result.IGNORE, "no hidden or recursive EU action");
            return cell;
        }
        throw new AssertionError("Missing energy cell " + slot);
    }

    private String verify(GuiContainerWrapper window, TerminalPage page, boolean cold) {
        int index = sequence == 1 ? 1 : 0;
        int total = sequence == 3 || sequence == 4 ? 1 : 17;
        int count = sequence == 1 || total == 1 ? 1 : 16;
        check(page.index == index && page.total == total && page.rows.size() == count, "page bounds at " + sequence);
        List<String> labels = SurvivalClientSmoke.labels(window);
        String footer = I18n.format("gtie.terminal.page", index + 1, total == 1 ? 1 : 2, total);
        int header = labels.indexOf(translated("energy"));
        check(header >= 0 && labels.contains(footer) && !footer.equals("gtie.terminal.page"), "page footer " + footer);
        checkEnergy(window, cold ? -1 : count == 1 ? 128 : 0);
        for (int i = 0; i < 16; i++) {
            int cell = header + 1 + i * 3;
            if (i >= count) {
                for (int j = 0; j < 3; j++) check(
                    labels.get(cell + j)
                        .isEmpty(),
                    "stale row " + i);
                continue;
            }
            // First the player's uncharged machine, then sixteen charged machines on the upper level.
            int ordinal = count == 1 ? 16 : i;
            // Upper x+1 was bound last, after x and x+2 through x+15.
            int dx = ordinal == 16 ? 1 : ordinal < 2 ? 0 : ordinal;
            int dy = ordinal == 0 ? 0 : 1;
            int eu = ordinal == 0 ? 0 : 128;
            Row row = page.rows.get(i);
            check(
                row.x == first.x + dx && row.y == first.y + dy && row.z == first.z && row.face == first.face,
                "host " + ordinal);
            check(
                row.state == (cold ? State.NO_POWER : State.IDLE) && row.stored == (cold ? -1 : eu)
                    && row.capacity == (cold ? -1 : 8192),
                "reading " + ordinal);
            String position = row.x + " " + row.y + " " + row.z + " " + translated("face.2");
            check(
                labels.get(cell)
                    .trim()
                    .replaceAll(" +", " ")
                    .equals(position)
                    && labels.get(cell + 1)
                        .equals(translated(cold ? "no_power" : "idle"))
                    && labels.get(cell + 2)
                        .equals(cold ? "" : eu + " / 8192"),
                "visible row " + ordinal);
        }
        return footer;
    }
}
