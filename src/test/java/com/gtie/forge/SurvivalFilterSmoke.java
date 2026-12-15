package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.translated;

import java.util.List;

import net.minecraft.util.EnumChatFormatting;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.forge.TerminalUI.PageSync;

/** Exercise the live client buttons. Search.onUpdate and the server handle all requests and responses. */
final class SurvivalFilterSmoke {

    private int sequence;
    private TerminalProtocol firstEmpty;
    private boolean restored;

    void selectIdle(GuiContainerWrapper window, PageSync sync) {
        // Cycle in both directions in one client tick. Only the final selection should be sent.
        ButtonWidget<?> state = button(window, translated("all"));
        press(state, 0);
        check(sync.feed.query().state == State.UNLOADED, "forward cycle");
        press(state, 1);
        check(
            sync.feed.query()
                .equals(TerminalQuery.ALL),
            "reverse cycle");
        for (int i = 0; i < State.values().length && sync.feed.query().state != State.IDLE; i++) press(state, 1);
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
        if (sequence == 1) {
            check(page.page.total == 0 && page.page.rows.isEmpty(), "no idle machines");
            blank(window, "no_matches");
            if (firstEmpty == null) firstEmpty = page;
            if (page == firstEmpty) return true;
            System.out.println("GTIE Survival: IDLE filter, two empty pages, " + translated("no_matches"));
            press(button(window, "x"), 0);
            check(
                sync.feed.query()
                    .equals(TerminalQuery.ALL) && sync.display() == null,
                "reset pending");
            blank(window, "updating");
            sequence = 2;
            return true;
        }
        if (sequence == 2 && !restored) {
            check(page.page.rows.size() == 1 && page.page.rows.get(0).state == State.ACTIVE, "reset while active");
            button(window, translated("all"));
            check(
                !SurvivalClientSmoke.labels(window)
                    .contains(translated("no_matches")),
                "clear filter message");
            restored = true;
            System.out.println("GTIE Survival: reset restored ACTIVE, same window, sequence 0 -> 1 -> 2");
        }
        return false;
    }

    boolean restored() {
        return restored;
    }

    private static void blank(GuiContainerWrapper window, String message) {
        List<String> labels = SurvivalClientSmoke.labels(window);
        check(labels.contains(translated(message)) && !labels.contains(translated("empty")), message);
        int header = labels.indexOf(translated("energy"));
        check(header >= 0 && labels.size() > header + 3 * TerminalPage.SIZE, "sensor cells");
        for (int i = 1; i <= 3 * TerminalPage.SIZE; i++) {
            check(
                labels.get(header + i)
                    .isEmpty(),
                "stale sensor cell " + i);
        }
    }

    private static ButtonWidget<?> button(GuiContainerWrapper window, String caption) {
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

    private static void press(ButtonWidget<?> button, int mouse) {
        check(button.onMousePressed(mouse) == Interactable.Result.SUCCESS, "button press");
        button.onMouseRelease(mouse);
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival filter: " + message);
    }
}
