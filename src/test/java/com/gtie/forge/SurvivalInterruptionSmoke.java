package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalClientSmoke.labels;
import static com.gtie.forge.SurvivalClientSmoke.translated;

import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalFeed;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.forge.TerminalUI.PageSync;

/** Withhold only the owner's due pages. The recipe, polling, game clock and client clock keep running. */
final class SurvivalInterruptionSmoke {

    private EntityPlayerMP player;
    private TerminalSession session;
    private long lastTick;
    private int dropped;
    // The client requests the gap. The server publishes the last withheld balance for comparison.
    private volatile boolean withholding;
    private volatile long hiddenEU = -1;
    private long lastVisibleEU, lastSeen;
    private int warnings;
    private boolean recovered;
    private Interactable status, energy;

    void attach(EntityPlayerMP owner) {
        player = owner;
        session = ((TerminalUI.Opening) ((ModularContainer) owner.openContainer).getGuiData()).session;
    }

    void beforePlayers() {
        if (!withholding) return;
        long tick = GtieMod.TELEMETRY.tick();
        if (!session.due(tick)) return;
        // Consume this four-tick slot locally, before ModularUI's normal detectAndSendChanges.
        session.send(player, tick, null, bytes -> {
            TerminalProtocol page = TerminalProtocol.decode(bytes);
            check(page != null && page.sequence == 0 && page.page.total == 1, "withheld page");
            Row row = page.page.rows.get(0);
            check(
                row.state == State.ACTIVE && row.capacity == SurvivalPowerSmoke.MACHINE_CAPACITY,
                "running server host");
            if (dropped > 0) check(
                tick - lastTick == TerminalSession.INTERVAL
                    && hiddenEU - row.stored == TerminalSession.INTERVAL * SurvivalRecipeSmoke.COST,
                "uninterrupted server sampling and debits");
            lastTick = tick;
            dropped++;
            hiddenEU = row.stored;
        });
        check(!session.due(tick) && lastTick == tick, "captured due page");
    }

    void reading(GuiContainerWrapper window, TerminalProtocol page, int activePages) {
        if (recovered || activePages < 2) return;
        Row row = page.page.rows.get(0);
        check(row.state == State.ACTIVE && page.sequence == 0, "same running recipe");
        if (warnings == 0) {
            // Include any page already in flight when the second active reading arrived.
            lastSeen = PageSync.now();
            lastVisibleEU = row.stored;
            status = (Interactable) SurvivalPagesSmoke
                .checkStateHint(window, translated("help.active"), translated("focus_state"));
            energy = SurvivalPagesSmoke.checkEnergy(window, (int) row.stored);
            withholding = true;
            return;
        }
        check(
            !withholding && hiddenEU > 0 && row.stored < hiddenEU && hiddenEU < lastVisibleEU,
            "fresh reading after the withheld pages");
        List<String> text = labels(window);
        check(!text.contains(translated("interrupted")) && !text.contains("..."), "connection restored");
        recovered = true;
        System.out.println(
            "GTIE Survival: withheld " + dropped
                + " pages, same window ACTIVE "
                + lastVisibleEU
                + " -> "
                + row.stored
                + " EU, last withheld "
                + hiddenEU);
    }

    void missing(GuiContainerWrapper window, PageSync sync) {
        long now = PageSync.now();
        check(sync != null && !recovered && hiddenEU > 0 && sync.feed.interrupted(now), "connection timeout");
        check(status.onMousePressed(1) == Interactable.Result.IGNORE, "interrupted status search");
        check(energy.onMousePressed(1) == Interactable.Result.IGNORE, "interrupted charge search");
        SurvivalPagesSmoke.checkEnergy(window, -1);
        SurvivalPagesSmoke.checkStateHint(window);
        SurvivalFilterSmoke.blank(window, "interrupted");
        List<String> text = labels(window);
        check(
            text.contains("...") && !text.contains(translated("updating")) && !text.contains(translated("no_matches")),
            "interrupted footer and warning");
        // Keep the warning visible for several client ticks before releasing the server.
        if (++warnings >= 3 && withholding && now - lastSeen > TerminalFeed.TIMEOUT_MS) {
            System.out.println(
                "GTIE Survival: no updates for " + (now - lastSeen)
                    + " ms, 48 blank cells, "
                    + translated("interrupted"));
            withholding = false;
        }
    }

    boolean recovered() {
        return recovered;
    }
}
