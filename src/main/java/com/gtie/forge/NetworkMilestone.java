package com.gtie.forge;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.util.ResourceLocation;

import org.apache.logging.log4j.LogManager;

/** Server evidence for the staged quest IDs. No BetterQuesting types may be loaded on the ordinary GT path. */
enum NetworkMilestone {

    POWER("controller_powered", "fa12b7d3-71df-53de-9561-979929cf128b", "a42d25ad-ebd5-53e8-8609-29fb00307d35"),
    CONNECT("sensors_connected", "4620ae9a-8822-5beb-a49c-2b3101de322c", "fa12b7d3-71df-53de-9561-979929cf128b",
        "30087614-1369-5d05-b48d-b27fc7e1f147", "a85e73b3-fc02-5f8f-8c1f-8d515f695a8e"),
    TELEMETRY("telemetry_seen", "7136a535-ef0b-5b0f-a462-ef16eca712c1", "4620ae9a-8822-5beb-a49c-2b3101de322c",
        "233390d5-d4fa-5c84-ab8d-7a9416cef1f8"),
    DIAGNOSE("disconnect_recovered", "40ba83c8-a233-5fa4-b283-c937c19e6af4", "7136a535-ef0b-5b0f-a462-ef16eca712c1"),
    EXPAND("eight_machines_connected", "34a33d8a-67ae-53be-9458-d6b039b84fa6", "40ba83c8-a233-5fa4-b283-c937c19e6af4");

    final ResourceLocation task;
    final UUID quest;
    final Set<UUID> parents;
    BiConsumer<MTEIndustrialController, UUID> listener;

    NetworkMilestone(String task, String quest, String... prerequisites) {
        this.task = new ResourceLocation(GtieMod.ID, task);
        this.quest = UUID.fromString(quest);
        Set<UUID> ids = new HashSet<>();
        for (String id : prerequisites) ids.add(UUID.fromString(id));
        parents = Collections.unmodifiableSet(ids);
    }

    void fire(MTEIndustrialController machine, UUID owner) {
        if (listener == null) return;
        try {
            listener.accept(machine, owner);
        } catch (RuntimeException | LinkageError failure) {
            // Keep GT running and isolate a broken task from the other milestones.
            listener = null;
            LogManager.getLogger(GtieMod.ID)
                .error("Disabled BetterQuesting listener " + task + " until restart", failure);
        }
    }
}
