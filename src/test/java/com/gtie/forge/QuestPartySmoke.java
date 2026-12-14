package com.gtie.forge;

import static com.gtie.forge.NetworkMilestone.CONNECT;
import static com.gtie.forge.NetworkMilestone.POWER;
import static com.gtie.forge.QuestWorldSmoke.CABLE;
import static com.gtie.forge.QuestWorldSmoke.CONTROLLER;
import static com.gtie.forge.QuestWorldSmoke.COVER;
import static com.gtie.forge.QuestWorldSmoke.PROCESSOR;
import static com.gtie.forge.QuestWorldSmoke.SAVED;
import static com.gtie.forge.QuestWorldSmoke.TOOL;
import static com.gtie.forge.QuestWorldSmoke.TRANSCEIVER;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.mojang.authlib.GameProfile;

import betterquesting.api.enums.EnumPartyStatus;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.party.IParty;
import betterquesting.api2.cache.QuestCache;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.party.PartyManager;
import betterquesting.storage.QuestSettings;
import gregtech.api.GregTechAPI;

/** Separate, disposable world. The BQ party leader deliberately does not own the machine. */
final class QuestPartySmoke {

    private static final UUID LEADER = new UUID(4, 2);

    private final QuestDatabase quests = QuestDatabase.INSTANCE;
    private final UUID owner;
    private final EntityPlayerMP builder, leader;
    private final IParty party;
    private final boolean restore;

    QuestPartySmoke(FakePlayer placer, boolean restore) {
        this.restore = restore;
        owner = placer.getUniqueID();
        WorldServer world = (WorldServer) placer.worldObj;
        builder = player(world, owner, "GTIEBuilder");
        leader = player(world, LEADER, "GTIELeader");
        require(QuestSettings.INSTANCE.getProperty(NativeProps.PARTY_ENABLE), "parties disabled");
        PartyManager parties = PartyManager.INSTANCE;
        if (restore) {
            require(parties.size() == 1, "missing party");
            party = parties.getValue(0);
        } else {
            require(parties.size() == 0, "existing parties");
            party = parties.createNew(0);
            party.setStatus(LEADER, EnumPartyStatus.OWNER);
            party.setStatus(owner, EnumPartyStatus.MEMBER);
            SaveLoadHandler.INSTANCE.markDirty();
        }
        require(
            party != null && party.getMembers()
                .size() == 2
                && party.getStatus(owner) == EnumPartyStatus.MEMBER
                && party.getStatus(LEADER) == EnumPartyStatus.OWNER,
            "roles");
        checkProgress(restore);
    }

    private static EntityPlayerMP player(WorldServer world, UUID id, String name) {
        EntityPlayerMP player = new EntityPlayerMP(
            MinecraftServer.getServer(),
            world,
            new GameProfile(id, name),
            new ItemInWorldManager(world));
        String cache = QuestCache.LOC_QUEST_CACHE.toString();
        if (player.getExtendedProperties(cache) == null) player.registerExtendedProperties(cache, new QuestCache());
        require(id.equals(player.getUniqueID()), "player identity");
        return player;
    }

    void tick(int step, MTEIndustrialController controller) {
        if (step == 1) {
            checkAccess(controller);
            if (restore) {
                checkEvent(CONNECT, controller);
                System.out.println("GTIE PASS: BQ party restored roles, shared quest and owner-only cable task");
            } else {
                checkProgress(false);
                sharedRetrievals();
            }
        } else if (!restore && step == 2) {
            checkEvent(POWER, controller);
            require(
                quests.get(CONNECT.quest)
                    .isUnlocked(owner)
                    && !quests.get(CONNECT.quest)
                        .isUnlocked(LEADER),
                "premature shared power");
            System.out.println("GTIE PASS: BQ party owner-only paid power before sync");
            // BQ runs this asynchronously on login. Verify the result at the existing save boundary.
            PartyManager.SyncPartyQuests(party, false);
        } else if (!restore && step == 86) {
            checkAccess(controller);
            checkProgress(true);
            System.out.println("GTIE PASS: BQ party sync shared the quest without copying the power task or access");
        }
    }

    private void checkAccess(MTEIndustrialController controller) {
        require(
            controller.isAccessAllowed(builder) && controller.canConfigure(owner)
                && !controller.isAccessAllowed(leader)
                && !controller.canConfigure(LEADER),
            "controller access");
    }

    private void sharedRetrievals() {
        // ParticipantInfo skips FakePlayer and looks up active inventories in this list.
        // Expose synthetic players only inside this synchronous block, never across server ticks.
        List<EntityPlayerMP> online = MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList;
        require(online.isEmpty(), "expected no connections");
        try {
            online.add(builder);
            online.add(leader);
            ParticipantInfo info = new ParticipantInfo(builder);
            require(
                info.PARTY_INSTANCE.getValue() == party && info.ALL_UUIDS.size() == 2
                    && info.ACTIVE_PLAYERS.contains(builder)
                    && info.ACTIVE_PLAYERS.contains(leader),
                "active party");
            retrieve(TRANSCEIVER, new ItemStack(GtieMod.dataTransceiver, 2));
            retrieve(TOOL, new ItemStack(GtieMod.configurationTool));
            retrieve(PROCESSOR, new ItemStack(GtieMod.controlProcessor, 2));
            retrieve(CONTROLLER, GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1));
            retrieve(COVER, new ItemStack(GtieMod.monitoringCover));
            retrieve(CABLE, new ItemStack(GtieMod.dataCable, 8));
            quests.get(POWER.quest)
                .detect(leader);
            require(!task(quests.get(POWER.quest), LEADER), "manual power");
        } finally {
            online.remove(leader);
            online.remove(builder);
        }
        require(online.isEmpty(), "synthetic players leaked");
        System.out.println("GTIE PASS: BQ party six shared non-consuming retrievals");
    }

    private void retrieve(UUID id, ItemStack stack) {
        IQuest quest = quests.get(id);
        require(
            quest.isUnlocked(owner) && quest.isUnlocked(LEADER)
                && builder.inventory.getStackInSlot(0) == null
                && leader.inventory.getStackInSlot(0) == null,
            "retrieval setup " + id);
        leader.inventory.setInventorySlotContents(0, stack.copy());
        quest.detect(builder);
        require(ItemStack.areItemStacksEqual(stack, leader.inventory.getStackInSlot(0)), "lost items");
        leader.inventory.setInventorySlotContents(0, null);
        require(task(quest, owner) && task(quest, LEADER), "shared retrieval " + id);
        quest.update(builder);
        quest.update(leader);
        require(quest.isComplete(owner) && quest.isComplete(LEADER), "shared completion " + id);
    }

    private void checkEvent(NetworkMilestone event, MTEIndustrialController controller) {
        IQuest quest = quests.get(event.quest);
        require(
            quest.isUnlocked(owner) && quest.isUnlocked(LEADER)
                && quest.canSubmit(builder)
                && quest.canSubmit(leader)
                && task(quest, owner)
                && !task(quest, LEADER),
            "live task " + event);
        // Both players have the prerequisites. Try a forged owner argument as well as Detect.
        event.listener.accept(controller, LEADER);
        quest.detect(leader);
        quest.update(leader);
        quest.update(builder);
        require(
            quest.isComplete(owner) && !quest.isComplete(LEADER)
                && !task(quest, LEADER)
                && !quest.canClaim(leader)
                && !quest.canClaim(builder),
            "personal event " + event);
    }

    private void checkProgress(boolean saved) {
        for (Map.Entry<UUID, IQuest> entry : quests.entrySet()) {
            UUID id = entry.getKey();
            IQuest q = entry.getValue();
            boolean done = saved && SAVED.contains(id);
            require(
                q.isComplete(owner) == done && q.isComplete(LEADER) == done
                    && task(q, owner) == done
                    && task(q, LEADER) == (done && !POWER.quest.equals(id)),
                "saved progress " + id);
        }
        if (saved) {
            IQuest power = quests.get(POWER.quest);
            require(
                power.getCompletionInfo(owner)
                    .getLong("timestamp")
                    == power.getCompletionInfo(LEADER)
                        .getLong("timestamp")
                    && !power.canSubmit(leader)
                    && !power.canClaim(leader)
                    && quests.get(CONNECT.quest)
                        .isUnlocked(LEADER),
                "synchronized quest");
        }
    }

    private static boolean task(IQuest quest, UUID player) {
        return quest.getTasks()
            .getValue(0)
            .isComplete(player);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE BQ party: " + reason);
    }
}
