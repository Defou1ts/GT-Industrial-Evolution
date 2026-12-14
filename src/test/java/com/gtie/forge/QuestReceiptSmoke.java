package com.gtie.forge;

import static com.gtie.forge.PaperReceipt.QUEST;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.IPlayerFileData;
import net.minecraftforge.common.util.FakePlayer;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.enums.EnumPartyStatus;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.party.IParty;
import betterquesting.api.questing.rewards.IReward;
import betterquesting.api.storage.BQ_Settings;
import betterquesting.api2.registry.IFactoryData;
import betterquesting.network.handlers.NetQuestAction;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.party.PartyInvitations;
import betterquesting.questing.party.PartyManager;
import bq_standard.rewards.RewardItem;
import bq_standard.tasks.TaskRetrieval;

/** Reproduce the guest-only claim reset on a synthetic quest outside the network line. */
final class QuestReceiptSmoke {

    private static final UUID GUEST = new UUID(4, 4);
    private static final ResourceLocation ID = new ResourceLocation("gtiesmoke", "paper");
    private final PartyManager parties = PartyManager.INSTANCE;
    private final WorldServer world;
    private final IPlayerFileData profiles;
    private final EntityPlayerMP guest;
    private final UUID owner;
    private final IQuest quest;
    private final boolean restore;

    static void register() {
        QuestingAPI.getAPI(ApiReference.REWARD_REG)
            .register(new Factory());
    }

    QuestReceiptSmoke(FakePlayer placer, boolean restore) {
        this.restore = restore;
        owner = placer.getUniqueID();
        world = (WorldServer) placer.worldObj;
        profiles = world.getSaveHandler()
            .getSaveHandler();
        guest = newGuest();
        if (restore) {
            quest = QuestDatabase.INSTANCE.get(QUEST);
            require(
                quest != null && quest.getRewards()
                    .getValue(0) instanceof PaperReward,
                "missing custom reward");
            require(profiles.readPlayerData(guest) != null && GUEST.equals(guest.getUniqueID()), "guest profile");
        } else {
            require(!QuestDatabase.INSTANCE.containsKey(QUEST) && parties.size() == 0, "unexpected existing data");
            quest = QuestInviteSmoke.createPaperQuest(QUEST, new PaperReward());
        }
    }

    private EntityPlayerMP newGuest() {
        return QuestPartySmoke.player(world, GUEST, "GTIEReceipt");
    }

    void tick(int step, MTEIndustrialController machine) {
        if (restore) {
            if (step != 0) return;
            checkReset(machine);
            require(
                parties.getParty(GUEST) == null && parties.getValue(0)
                    .getStatus(owner) == EnumPartyStatus.OWNER,
                "party membership after restart");
            rejectReplay(guest, 1);
            EntityPlayerMP respawn = newGuest();
            respawn.clonePlayer(guest, false);
            rejectReplay(respawn, 0);
            // A different profile must still be able to earn its own copy.
            EntityPlayerMP builder = QuestPartySmoke.player(world, owner, "GTIEBuilder");
            earn(builder);
            profiles.writePlayerData(builder);
            EntityPlayerMP loaded = QuestPartySmoke.player(world, owner, "GTIEBuilder");
            require(
                profiles.readPlayerData(loaded) != null && PaperReceipt.matches(loaded.getEntityData(), owner)
                    && count(loaded) == 1
                    && count(guest) == 1,
                "separate player saves");
            System.out.println("GTIE PASS: BQ receipt restored, respawn replay refused and second player paid once");
        } else if (step == 3) {
            earn(guest);
            require(!quest.isComplete(owner), "leader already completed the paper quest");
            IParty party = parties.createNew(0);
            party.setStatus(owner, EnumPartyStatus.OWNER);
            PartyInvitations.INSTANCE.postInvite(GUEST, 0, 60000);
            require(PartyInvitations.INSTANCE.acceptInvite(GUEST, 0), "invitation");
            require(!quest.isComplete(GUEST) && !quest.hasClaimed(GUEST) && count(guest) == 1, "expected BQ reset");
        } else if (step == 86) {
            // Wait until the normal save boundary for BQ's asynchronous sync.
            IParty party = parties.getValue(0);
            require(party.getStatus(GUEST) == EnumPartyStatus.MEMBER, "guest membership");
            checkReset(machine);
            party.kickUser(GUEST);
            require(parties.getParty(GUEST) == null, "leave");
            QuestInviteSmoke.submit(guest, QUEST, new ItemStack(Items.apple));
            rejectReplay(guest, 1);
            profiles.writePlayerData(guest);
            EntityPlayerMP loaded = newGuest();
            require(profiles.readPlayerData(loaded) != null, "profile not written");
            rejectReplay(loaded, 1);
            System.out
                .println("GTIE PASS: BQ receipt blocked repeat after party reset, leave, detection and player reload");
        }
    }

    private void checkReset(MTEIndustrialController machine) {
        require(!quest.isComplete(owner) && !machine.canConfigure(GUEST) && !machine.isAccessAllowed(guest), "access");
        for (UUID id : QuestWorldSmoke.SAVED) {
            IQuest network = QuestDatabase.INSTANCE.get(id);
            require(
                network.isComplete(GUEST) && !network.getTasks()
                    .getValue(0)
                    .isComplete(GUEST),
                "party sync");
        }
    }

    private void earn(EntityPlayerMP player) {
        UUID id = player.getUniqueID();
        require(!quest.canClaim(player) && count(player) == 0, "early claim");
        // ParticipantInfo uses the online list for a party member's inventory, even in a party of one.
        List<EntityPlayerMP> online = MinecraftServer.getServer()
            .getConfigurationManager().playerEntityList;
        require(online.isEmpty(), "expected no connections");
        try {
            online.add(player);
            QuestInviteSmoke.submit(player, QUEST, new ItemStack(Items.apple));
        } finally {
            online.remove(player);
        }
        require(
            quest.canClaimBasically(player) && quest.getTasks()
                .getValue(0)
                .isComplete(id),
            "personal detection");
        // Leave no free slot. BQ must neither mark the reward claimed nor drop it on the ground.
        ItemStack[] slots = player.inventory.mainInventory;
        for (int i = 0; i < slots.length; i++) {
            require(slots[i] == null, "unexpected fixture inventory");
            slots[i] = new ItemStack(Items.apple, 64);
        }
        require(!quest.canClaim(player) && !quest.canClaim(player, true), "full inventory");
        NetQuestAction.claimQuest(Collections.singleton(QUEST), player);
        require(!quest.hasClaimed(id) && PaperReceipt.available(player.getEntityData()), "premature reservation");
        for (int i = 0; i < slots.length; i++) {
            require(slots[i].getItem() == Items.apple && slots[i].stackSize == 64, "inventory changed");
            slots[i] = null;
        }
        require(quest.canClaim(player), "first claim");
        NetQuestAction.claimQuest(Collections.singleton(QUEST), player);
        NetQuestAction.claimQuestForceChoice(Collections.singleton(QUEST), player);
        require(
            quest.hasClaimed(id) && PaperReceipt.matches(player.getEntityData(), id) && count(player) == 1,
            "first delivery");
    }

    private void rejectReplay(EntityPlayerMP player, int expected) {
        require(
            GUEST.equals(player.getUniqueID()) && PaperReceipt.matches(player.getEntityData(), GUEST),
            "lost independent receipt");
        // A control with the same BQ progress but no player data must qualify. Never pay this control.
        require(quest.canClaim(newGuest()), "missing positive control");
        require(
            quest.canClaimBasically(player) && !quest.canClaim(player) && !quest.canClaim(player, true),
            "expected BQ eligibility but no delivery");
        NetQuestAction.claimQuest(Collections.singleton(QUEST), player);
        NetQuestAction.claimQuestForceChoice(Collections.singleton(QUEST), player);
        // Also exercise the reward callback without NetQuestAction's preflight.
        quest.getRewards()
            .getValue(0)
            .claimReward(player, new AbstractMap.SimpleImmutableEntry<>(QUEST, quest));
        require(!quest.hasClaimed(GUEST) && count(player) == expected, "replayed paper");
    }

    private static int count(EntityPlayerMP player) {
        int count = 0;
        for (ItemStack stack : player.inventory.mainInventory) {
            if (stack != null && stack.getItem() == Items.paper) count += stack.stackSize;
        }
        return count;
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError("GTIE BQ receipt: " + reason);
    }

    private static final class PaperReward extends RewardItem {

        @Override
        public ResourceLocation getFactoryID() {
            return ID;
        }

        @Override
        public boolean canClaim(EntityPlayer player, Map.Entry<UUID, IQuest> quest) {
            IQuest value = quest.getValue();
            return player instanceof EntityPlayerMP && !(player instanceof FakePlayer)
                && !player.worldObj.isRemote
                && !BQ_Settings.noRewards
                && QUEST.equals(quest.getKey())
                && value != null
                && value == QuestDatabase.INSTANCE.get(QUEST)
                && value.getRewards()
                    .size() == 1
                && value.getRewards()
                    .getValue(0) == this
                && value.getTasks()
                    .size() == 1
                && value.getTasks()
                    .getValue(0) instanceof TaskRetrieval
                && value.getTasks()
                    .getValue(0)
                    .isComplete(player.getUniqueID())
                && value.canClaimBasically(player)
                && player.getUniqueID()
                    .equals(QuestingAPI.getQuestingUUID(player))
                && items.size() == 1
                && items.get(0).stackSize == 1
                && ItemStack.areItemStacksEqual(
                    items.get(0)
                        .getBaseStack(),
                    new ItemStack(Items.paper))
                && player.inventory.getFirstEmptyStack() >= 0
                && PaperReceipt.available(player.getEntityData());
        }

        @Override
        protected void claimReward0(EntityPlayer player, Map.Entry<UUID, IQuest> quest) {
            if (canClaim(player, quest) && PaperReceipt.reserve(player.getEntityData(), player.getUniqueID())) {
                super.claimReward0(player, quest);
            }
        }
    }

    private static final class Factory implements IFactoryData<IReward, NBTTagCompound> {

        @Override
        public ResourceLocation getRegistryName() {
            return ID;
        }

        @Override
        public PaperReward createNew() {
            return new PaperReward();
        }

        @Override
        public PaperReward loadFromData(NBTTagCompound data) {
            PaperReward reward = createNew();
            reward.readFromNBT(data);
            return reward;
        }
    }
}
