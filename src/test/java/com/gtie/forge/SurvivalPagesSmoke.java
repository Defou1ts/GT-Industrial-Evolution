package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalClientSmoke.translated;
import static com.gtie.forge.SurvivalFilterSmoke.button;
import static com.gtie.forge.SurvivalFilterSmoke.press;

import java.util.List;

import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.forge.TerminalUI.PageSync;

/** Exercise both navigation buttons and a server-side search outside the visible page. */
final class SurvivalPagesSmoke {

    private final Row first;
    private long nextAction;
    private int sequence;
    private String target;
    private TextFieldWidget search;
    private boolean restored;

    SurvivalPagesSmoke(Row first) {
        this.first = first;
    }

    boolean observe(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, boolean depleted) {
        // A page turn keeps the last confirmed page visible until the server replies.
        if ((sequence == 1 || sequence == 2) && message.sequence == sequence - 1) return false;
        check(message.sequence == sequence, "page sequence " + sequence);
        TerminalPage page = message.page;
        if (sequence == 0) {
            // Wait through construction and the first round of two GT reads per tick.
            if (page.total < 17) return false;
            for (Row row : page.rows) if (row.state != State.IDLE) return false;
        }
        boolean cold = restored && page.rows.get(0).state == State.NO_POWER;
        String footer = verify(window, page, cold);
        if (restored) return cold && depleted;

        // Respect the client request interval without blocking the render thread.
        if (PageSync.now() < nextAction) return false;
        button(window, translated("all"));
        System.out.println("GTIE Survival: sequence " + sequence + ", " + footer + ", " + translated("idle"));
        if (sequence == 0) {
            press(button(window, ">"), 0);
        } else if (sequence == 1) {
            target = Integer.toString(page.rows.get(0).x);
            press(button(window, "<"), 0);
        } else if (sequence == 2) {
            search = SurvivalFilterSmoke.typeCoordinates(window, sync, target);
            check(search.onKeyPressed('\r', Keyboard.KEY_RETURN) == Interactable.Result.SUCCESS, "submit X");
            check(sync.display() == null, "hide first page during search");
        } else if (sequence == 3) {
            check(
                sync.feed.query()
                    .equals(TerminalQuery.of(target, null))
                    && search.getText()
                        .equals(target)
                    && !search.isFocused(),
                "page-two X query");
            SurvivalFilterSmoke.reset(window, sync);
        } else {
            check(
                search.getText()
                    .isEmpty()
                    && sync.feed.query()
                        .equals(TerminalQuery.ALL),
                "reset search");
            restored = true;
            System.out
                .println("GTIE Survival: page 1 -> 2 -> 1, unique X " + target + ", reset to 16 of 17, same window");
            return false;
        }
        sequence++;
        nextAction = PageSync.now() + 250;
        return false;
    }

    private String verify(GuiContainerWrapper window, TerminalPage page, boolean cold) {
        int index = sequence == 1 ? 1 : 0;
        int total = sequence == 3 ? 1 : 17;
        int count = sequence == 1 || sequence == 3 ? 1 : 16;
        check(page.index == index && page.total == total && page.rows.size() == count, "page bounds at " + sequence);
        List<String> labels = SurvivalClientSmoke.labels(window);
        String footer = I18n.format("gtie.terminal.page", index + 1, total == 1 ? 1 : 2, total);
        int header = labels.indexOf(translated("energy"));
        check(header >= 0 && labels.contains(footer) && !footer.equals("gtie.terminal.page"), "page footer " + footer);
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
            int dx = ordinal == 0 ? 0 : ordinal - 1;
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
