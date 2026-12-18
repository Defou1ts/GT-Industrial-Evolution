package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalClientSmoke.labels;
import static com.gtie.forge.SurvivalClientSmoke.translated;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Defer sampling on one fully connected network. The terminal keeps sending pages at its normal rate. */
final class SurvivalStaleSmoke {

    // Let the quartz recipe start, then leave four page intervals beyond the 100-tick boundary.
    private static final int START = 44, LIMIT = 100, PAUSE = LIMIT + 4 * TerminalSession.INTERVAL;

    // Integrated server only.
    private IndustrialNetwork network;
    private Snapshot saved;
    private int age;

    void attach(IndustrialNetwork network) {
        this.network = network;
    }

    void beforePolling() {
        if (saved == null || age == PAUSE) return;
        GtieMod.TELEMETRY.cancel(network);
        age++;
    }

    boolean deferred() {
        return saved != null && age > 0 && age <= PAUSE;
    }

    void afterFresh(int paid, Snapshot sample) {
        if (paid == START) {
            check(sample.state == State.ACTIVE, "running before polling pause");
            saved = sample;
        }
        if (paid == START + PAUSE + 1) {
            check(age == PAUSE && sample.state == State.ACTIVE, "fresh active sample on first resumed tick");
            System.out.println(
                "GTIE Survival: resumed polling at age " + (PAUSE + 1) + ", " + sample.reading.storedEU + " EU");
        }
    }

    void checkDeferred(Snapshot sample, BaseMetaTileEntity machine) {
        check(
            sample != null && sample.tick == saved.tick && GtieMod.TELEMETRY.tick() == saved.tick + age,
            "keep original sample timestamp at age " + age);
        check(
            machine.isActive() && saved.reading.storedEU - machine.getStoredEU() == age * SurvivalRecipeSmoke.COST,
            "real recipe debits during polling pause");
        if (age <= LIMIT) {
            check(sample.state == State.ACTIVE && sample.reading == saved.reading, "cached ACTIVE through age 100");
        } else {
            check(sample.state == State.STALE && sample.reading == null, "expired sample after age 100");
        }
        if (age == LIMIT || age == LIMIT + 1) {
            System.out.println(
                "GTIE Survival: sample age " + age + " " + sample.state + ", machine " + machine.getStoredEU() + " EU");
        }
        if (age == PAUSE) saved = null;
    }

    // Client only. Count decoded pages, not frames. The normal recipe observer retains the last distinct balance.
    private TerminalProtocol counted;
    private Interactable energy;
    private int repeated, expired;
    private long lastAge = LIMIT;
    private boolean recovered;

    boolean observe(GuiContainerWrapper window, TerminalProtocol page, TerminalProtocol previous) {
        if (previous == null || recovered) return false;
        if (page == counted) return true;
        Row row = page.page.rows.get(0);
        Row last = previous.page.rows.get(0);
        check(page.sequence == 0 && !labels(window).contains(translated("interrupted")), "continuous terminal feed");
        if (row.state == State.ACTIVE && row.stored == last.stored) {
            check(expired == 0 && last.state == State.ACTIVE && row.capacity == last.capacity, "unchanged active page");
            energy = SurvivalPagesSmoke.checkEnergy(window, (int) row.stored);
            repeated++;
        } else if (row.state == State.STALE) {
            check(
                repeated >= 2 && !row.hasReading() && row.stored == -1 && row.capacity == -1,
                "blank stale reading after cached pages");
            // The last due page can precede the resumed poll at server tick END.
            check(
                row.staleTicks > lastAge && row.staleTicks <= PAUSE + 1
                    && row.removedCable == null
                    && (expired == 0 || (row.staleTicks - lastAge) % TerminalSession.INTERVAL == 0),
                "stale page age " + lastAge + " -> " + row.staleTicks);
            lastAge = row.staleTicks;
            String hint = I18n.format("gtie.terminal.sample_age", lastAge);
            SurvivalPagesSmoke.checkStateHint(window, hint, translated("help.stale"), translated("focus_state"));
            check(energy.onMousePressed(1) == Interactable.Result.IGNORE, "expired charge search");
            SurvivalPagesSmoke.checkEnergy(window, -1);
            System.out.println("GTIE PASS: stale tooltip " + hint);
            SurvivalPagesSmoke.checkBlocked(window, 0);
            expired++;
        } else {
            if (repeated > 0) {
                check(
                    expired >= 2 && row.state == State.ACTIVE
                        && last.stored - row.stored >= (PAUSE + 1) * SurvivalRecipeSmoke.COST,
                    "fresh EU after stale pages");
                check(row.staleTicks == -1, "age cleared on first fresh sample");
                SurvivalPagesSmoke.checkStateHint(window, translated("help.active"), translated("focus_state"));
                recovered = true;
                System.out.println(
                    "GTIE Survival: " + repeated
                        + " repeated ACTIVE, "
                        + expired
                        + " STALE ("
                        + translated("stale")
                        + "), same window "
                        + last.stored
                        + " -> "
                        + row.stored
                        + " EU");
            }
            return false;
        }
        counted = page;
        return true;
    }

    boolean recovered() {
        return recovered;
    }
}
