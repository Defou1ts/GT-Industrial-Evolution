package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.translated;

import java.util.List;

import net.minecraft.util.EnumChatFormatting;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.domain.TerminalQuery.Filter;
import com.gtie.forge.TerminalUI.PageSync;

/** Exercise the live client controls. Search.onUpdate and the server handle all requests and responses. */
final class SurvivalFilterSmoke {

    private int sequence;
    private TerminalProtocol firstEmpty;
    private TextFieldWidget search;
    private String coordinates;
    private boolean restored;

    // Only edit after the normal checks have verified the active row and its decreasing EU.
    void afterReading(GuiContainerWrapper window, PageSync sync, TerminalPage.Row row, int activePages) {
        if (sequence == 0 && activePages == 2) {
            selectIdle(window, sync);
        } else if (sequence == 2) {
            System.out.println("GTIE Survival: reset restored ACTIVE, same window, sequence 0 -> 1 -> 2");
            coordinates = row.x + " " + row.y + " " + row.z;
            // An extra digit makes the complete XYZ string longer than the only possible match.
            search = typeCoordinates(window, sync, coordinates + "9");
            sequence = 3;
        } else if (sequence == 4) {
            check(
                sync.feed.query()
                    .equals(TerminalQuery.of(coordinates, State.ACTIVE)),
                "combined filter");
            check(
                search.getText()
                    .equals(coordinates) && !search.isFocused(),
                "retained search after Enter");
            button(window, translated("active"));
            System.out.println("GTIE Survival: coordinates matched ACTIVE at " + coordinates);
            reset(window, sync);
            sequence = 5;
        } else if (sequence == 5 && !restored) {
            check(
                search.getText()
                    .isEmpty()
                    && search.getStringValue()
                        .getStringValue()
                        .isEmpty(),
                "cleared search");
            restored = true;
            System.out.println("GTIE Survival: search reset restored ACTIVE, same window, sequence 3 -> 4 -> 5");
        }
    }

    private void selectIdle(GuiContainerWrapper window, PageSync sync) {
        // Cycle in both directions in one client tick. Only the final selection should be sent.
        ButtonWidget<?> state = button(window, translated("all"));
        press(state, 0);
        check(sync.feed.query().filter == Filter.UNLOADED, "forward cycle");
        press(state, 1);
        check(
            sync.feed.query()
                .equals(TerminalQuery.ALL),
            "reverse cycle");
        for (int i = 0; i < Filter.values().length && sync.feed.query().filter != Filter.IDLE; i++) press(state, 1);
        check(
            sync.feed.query()
                .equals(TerminalQuery.of("", State.IDLE)),
            "idle filter");
        check(button(window, translated("idle")) == state && sync.display() == null, "hide old result immediately");
        blank(window, "updating");
        sequence = 1;
    }

    /** Only the filtered pages should bypass the normal single-sensor assertions. */
    boolean observe(GuiContainerWrapper window, PageSync sync, TerminalProtocol page) {
        check(page.sequence == sequence, "expected sequence " + sequence + ", got " + page.sequence);
        if (sequence == 1 || sequence == 3) {
            check(page.page.total == 0 && page.page.rows.isEmpty(), "unexpected match");
            blank(window, "no_matches");
            if (firstEmpty == null) firstEmpty = page;
            if (page == firstEmpty) return true;
            firstEmpty = null;
            if (sequence == 1) {
                System.out.println("GTIE Survival: IDLE filter, two empty pages, " + translated("no_matches"));
                reset(window, sync);
                sequence = 2;
            } else {
                check(
                    sync.feed.query()
                        .equals(TerminalQuery.of(coordinates + "9", null)),
                    "missing coordinate query");
                System.out.println("GTIE Survival: coordinate miss, two empty pages, " + translated("no_matches"));
                check(
                    search.onKeyPressed('\b', Keyboard.KEY_BACK) == Interactable.Result.SUCCESS,
                    "correct coordinate");
                check(
                    sync.display() == null && sync.feed.query()
                        .equals(TerminalQuery.of(coordinates, null)),
                    "hide no-match result on Backspace");
                blank(window, "updating");
                check(search.onKeyPressed('\r', Keyboard.KEY_RETURN) == Interactable.Result.SUCCESS, "submit search");
                ButtonWidget<?> state = button(window, translated("all"));
                for (int i = 0; i < Filter.values().length && sync.feed.query().filter != Filter.ACTIVE; i++)
                    press(state, 0);
                check(sync.display() == null, "hide prior result while matching");
                blank(window, "updating");
                sequence = 4;
            }
            return true;
        }
        if (sequence >= 2 && !restored) {
            check(page.page.rows.size() == 1 && page.page.rows.get(0).state == State.ACTIVE, "still processing");
            if (sequence != 4) button(window, translated("all"));
            check(
                !SurvivalClientSmoke.labels(window)
                    .contains(translated("no_matches")),
                "clear filter message");
        }
        return false;
    }

    static TextFieldWidget typeCoordinates(GuiContainerWrapper window, PageSync sync, String text) {
        TextFieldWidget search = field(window);
        search.getContext()
            .focus(search);
        check(
            search.isFocused() && search.getText()
                .isEmpty(),
            "focus empty coordinate field");
        for (char c : text.toCharArray()) {
            int key = c == '-' ? Keyboard.KEY_MINUS
                : c == ' ' ? Keyboard.KEY_SPACE : Keyboard.getKeyIndex(String.valueOf(c));
            check(search.onKeyPressed(c, key) == Interactable.Result.SUCCESS, "coordinate input");
            check(sync.display() == null, "old reading visible after typing coordinates");
        }
        check(
            search.getText()
                .equals(text),
            "typed coordinates");
        blank(window, "updating");
        return search;
    }

    static void reset(GuiContainerWrapper window, PageSync sync) {
        press(button(window, "x"), 0);
        check(
            sync.feed.query()
                .equals(TerminalQuery.ALL) && sync.display() == null,
            "reset pending");
        blank(window, "updating");
    }

    private static TextFieldWidget field(GuiContainerWrapper window) {
        for (IWidget child : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (child instanceof TextFieldWidget && child.isValid() && child.isEnabled())
                return (TextFieldWidget) child;
        }
        throw new AssertionError("Missing terminal search field");
    }

    boolean restored() {
        return restored;
    }

    static void blank(GuiContainerWrapper window, String message) {
        List<String> labels = SurvivalClientSmoke.labels(window);
        check(labels.contains(translated(message)) && !labels.contains(translated("empty")), message);
        if (!"no_matches".equals(message)) SurvivalPagesSmoke.checkController(window, null, null);
        int header = labels.indexOf(translated("energy"));
        check(header >= 0 && labels.size() > header + 3 * TerminalPage.SIZE, "sensor cells");
        for (int i = 1; i <= 3 * TerminalPage.SIZE; i++) {
            check(
                labels.get(header + i)
                    .isEmpty(),
                "stale sensor cell " + i);
        }
    }

    static ButtonWidget<?> button(GuiContainerWrapper window, String caption) {
        for (IWidget child : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (!(child instanceof ButtonWidget<?>) || !child.isValid() || !child.isEnabled()) continue;
            ButtonWidget<?> button = (ButtonWidget<?>) child;
            if (button.getOverlay() instanceof IKey) {
                String text = ((IKey) button.getOverlay()).getFormatted();
                if (caption.equals(EnumChatFormatting.getTextWithoutFormattingCodes(text))) return button;
            }
        }
        throw new AssertionError("Missing terminal button " + caption);
    }

    static void press(ButtonWidget<?> button, int mouse) {
        check(button.onMousePressed(mouse) == Interactable.Result.SUCCESS, "button press");
        button.onMouseRelease(mouse);
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival filter: " + message);
    }
}
