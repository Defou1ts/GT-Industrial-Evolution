package com.gtie.forge;

import static com.gtie.forge.QuestWorldSmoke.CABLE;
import static com.gtie.forge.QuestWorldSmoke.SAVED;
import static com.gtie.forge.QuestWorldSmoke.TRANSCEIVER;

import java.util.Collections;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import betterquesting.api.enums.EnumPartyStatus;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.party.IParty;
import betterquesting.api.utils.BigItemStack;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.network.handlers.NetQuestAction;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.party.PartyInvitations;
import betterquesting.questing.party.PartyManager;
import betterquesting.storage.QuestSettings;
import bq_standard.rewards.RewardItem;
import bq_standard.tasks.TaskRetrieval;

/** BQ invitation semantics on a fresh disposable server. The paper quest is outside the GTIE line. */
final class QuestInviteSmoke {

    private static final UUID GUEST = new UUID(4, 3);
    private static final UUID PAPER = new UUID(5, 1);
    private static final int PARTY = 0;

    private final PartyManager parties = PartyManager.INSTANCE;
    private final PartyInvitations invites = PartyInvitations.INSTANCE;
    private final QuestDatabase quests = QuestDatabase.INSTANCE;
    private final EntityPlayerMP owner, guest;
    private final IQuest paper;
    private final boolean restore;
    private IParty party;
    private boolean rejoined;

    QuestInviteSmoke(FakePlayer placer, boolean restore) {
        this.restore = restore;
        WorldServer world = (WorldServer) placer.worldObj;
        owner = QuestPartySmoke.player(world, placer.getUniqueID(), "GTIEBuilder");
        guest = QuestPartySmoke.player(world, GUEST, "GTIEGuest");
        require(QuestSettings.INSTANCE.getProperty(NativeProps.PARTY_ENABLE), "parties disabled");
        require(
            invites.getPartyInvites(GUEST)
                .isEmpty(),
            "unexpected pending invitation");
        if (restore) {
            paper = quests.get(PAPER);
            party = parties.getValue(PARTY);
            require(
                paper != null && paper.getRewards()
                    .getValue(0) instanceof RewardItem,
                "missing reward");
        } else {
            require(parties.size() == 0 && !quests.containsKey(PAPER), "unexpected existing content");
            paper = createPaperQuest(PAPER, new RewardItem());
        }
    }

    static IQuest createPaperQuest(UUID id, RewardItem reward) {
        IQuest quest = QuestDatabase.INSTANCE.createNew(id);
        quest.setProperty(NativeProps.NAME, "Invitation fixture");
        TaskRetrieval retrieval = new TaskRetrieval();
        retrieval.requiredItems.add(new BigItemStack(new ItemStack(Items.apple)));
        quest.getTasks()
            .add(0, retrieval);
        reward.items.add(new BigItemStack(new ItemStack(Items.paper)));
        quest.getRewards()
            .add(0, reward);
        SaveLoadHandler.INSTANCE.markDirty();
        return quest;
    }

    void tick(int step, MTEIndustrialController machine) {
        if (restore) {
            // Check the saved snapshot before the first powered poll earns a fresh connection task.
            if (step == 0) checkMember();
            if (step == 1) {
                checkAccess(machine);
                IQuest connection = quests.get(NetworkMilestone.CONNECT.quest);
                require(
                    connection.getTasks()
                        .getValue(0)
                        .isComplete(owner.getUniqueID())
                        && !connection.getTasks()
                            .getValue(0)
                            .isComplete(GUEST)
                        && !connection.isComplete(GUEST),
                    "post-restart connection ownership");
                System.out.println("GTIE PASS: BQ invite roles, timestamps and claims restored");
            }
            return;
        }
        if (step == 3) {
            require(!paper.canClaim(owner), "early claim");
            claim(owner, 0);
            submit(owner, PAPER, new ItemStack(Items.apple));
            require(paper.canClaim(owner), "missing claim");
            claim(owner, 1);
            // A previously earned task and partial progress must survive a rejected invite.
            submit(guest, TRANSCEIVER, new ItemStack(GtieMod.dataTransceiver, 2));
            submit(guest, CABLE, new ItemStack(GtieMod.dataCable));
            party = parties.createNew(PARTY);
            party.setStatus(owner.getUniqueID(), EnumPartyStatus.OWNER);
            invites.postInvite(GUEST, PARTY, 60000);
            invites.revokeInvites(GUEST, PARTY);
            require(
                !invites.acceptInvite(GUEST, PARTY) && quests.get(TRANSCEIVER)
                    .isComplete(GUEST)
                    && task(TRANSCEIVER).isComplete(GUEST)
                    && task(CABLE).getUsersProgress(GUEST)[0] == 1
                    && !quests.get(CABLE)
                        .isComplete(GUEST),
                "revoked invitation affected solo progress");
            join();
        } else if (step > 3 && step < 86 && !rejoined && synced()) {
            checkMember();
            party.kickUser(GUEST);
            require(parties.getParty(GUEST) == null && party.getStatus(GUEST) == null, "leave");
            checkCredit();
            join();
            rejoined = true;
            System.out.println("GTIE PASS: BQ invite reset solo tasks, preserved claims on leave and accepted rejoin");
        } else if (step == 86) {
            require(rejoined, "first sync timed out");
            checkMember();
            checkAccess(machine);
            System.out.println("GTIE PASS: BQ invite seven quests shared, one paper issued and no guest access");
        }
    }

    static void submit(EntityPlayerMP player, UUID id, ItemStack input) {
        IQuest quest = QuestDatabase.INSTANCE.get(id);
        int slot = player.inventory.getFirstEmptyStack();
        require(quest.isUnlocked(player.getUniqueID()) && quest.canSubmit(player) && slot >= 0, "submission gate");
        player.inventory.setInventorySlotContents(slot, input.copy());
        NetQuestAction.detectQuest(Collections.singleton(id), player);
        require(ItemStack.areItemStacksEqual(input, player.inventory.getStackInSlot(slot)), "consumed input");
        player.inventory.setInventorySlotContents(slot, null);
        quest.update(player);
    }

    private TaskRetrieval task(UUID id) {
        return (TaskRetrieval) quests.get(id)
            .getTasks()
            .getValue(0);
    }

    private void join() {
        require(parties.getParty(GUEST) == null, "already a member");
        invites.postInvite(GUEST, PARTY, 60000);
        require(
            invites.acceptInvite(GUEST, PARTY) && invites.getPartyInvites(GUEST)
                .isEmpty() && !invites.acceptInvite(GUEST, PARTY),
            "invitation replay");
        require(
            !task(TRANSCEIVER).isComplete(GUEST) && task(CABLE).getUsersProgress(GUEST)[0] == 0,
            "stale solo task data");
    }

    // PartyManager syncs on a worker. Wait for all copied claim flags within the normal save interval.
    private boolean synced() {
        for (IQuest quest : quests.values()) {
            NBTTagCompound source = quest.getCompletionInfo(owner.getUniqueID());
            if (source == null) continue;
            NBTTagCompound copy = quest.getCompletionInfo(GUEST);
            if (copy == null || !copy.getBoolean("claimed")) return false;
        }
        return true;
    }

    private void checkMember() {
        require(
            parties.size() == 1 && party != null
                && party.getMembers()
                    .size() == 2
                && party.getStatus(owner.getUniqueID()) == EnumPartyStatus.OWNER
                && party.getStatus(GUEST) == EnumPartyStatus.MEMBER
                && parties.getParty(GUEST)
                    .getValue() == party,
            "party roles");
        checkCredit();
    }

    private void checkCredit() {
        UUID builder = owner.getUniqueID();
        for (UUID id : quests.keySet()) {
            IQuest quest = quests.get(id);
            boolean earned = SAVED.contains(id) || PAPER.equals(id);
            require(
                quest.isComplete(builder) == earned && quest.isComplete(GUEST) == earned
                    && quest.getTasks()
                        .getValue(0)
                        .isComplete(builder) == earned
                    && !quest.getTasks()
                        .getValue(0)
                        .isComplete(GUEST),
                "task ownership " + id);
            if (earned) {
                NBTTagCompound original = quest.getCompletionInfo(builder);
                NBTTagCompound copy = quest.getCompletionInfo(GUEST);
                require(
                    original.getBoolean("claimed") == PAPER.equals(id) && copy.getBoolean("claimed")
                        && original.getLong("timestamp") > 0
                        && original.getLong("timestamp") == copy.getLong("timestamp"),
                    "claim metadata " + id);
            }
        }
        require(paper.hasClaimed(builder) && paper.hasClaimed(GUEST), "claim lost");
        // Synthetic player inventories are fresh on restore. A saved claim must still suppress delivery.
        claim(owner, restore ? 0 : 1);
        claim(guest, 0);
    }

    private void checkAccess(MTEIndustrialController machine) {
        require(
            machine.canConfigure(owner.getUniqueID()) && !machine.canConfigure(GUEST)
                && !machine.isAccessAllowed(guest),
            "membership granted controller access");
    }

    private void claim(EntityPlayerMP player, int expected) {
        NetQuestAction.claimQuest(Collections.singleton(PAPER), player);
        NetQuestAction.claimQuest(Collections.singleton(PAPER), player);
        NetQuestAction.claimQuestForceChoice(Collections.singleton(PAPER), player);
        int count = 0;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (stack != null && stack.getItem() == Items.paper) count += stack.stackSize;
        }
        require(count == expected && !paper.canClaim(player), "unexpected paper count " + count);
    }

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE BQ invite: " + reason);
    }
}
