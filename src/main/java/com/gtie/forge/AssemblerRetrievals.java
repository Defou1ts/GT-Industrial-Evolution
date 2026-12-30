package com.gtie.forge;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.util.FakePlayer;

import org.apache.logging.log4j.LogManager;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtie.domain.IndustrialNetwork.Pos;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.enums.EnumLogic;
import betterquesting.api.events.QuestEvent;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.party.IParty;
import betterquesting.api.questing.tasks.ITask;
import betterquesting.api.utils.BigItemStack;
import betterquesting.api2.storage.DBEntry;
import bq_standard.tasks.TaskRetrieval;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.ItemPickupEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMaps;

/** Check personal GTIE retrievals when BQ would otherwise miss inventory or prerequisite changes. */
public final class AssemblerRetrievals {

    enum Goal {

        TRANSCEIVER("8a43c3eb-ca87-5498-8af9-2450ae862d23", new ItemStack(GtieMod.dataTransceiver, 2)),
        CABLE("a85e73b3-fc02-5f8f-8c1f-8d515f695a8e", new ItemStack(GtieMod.dataCable, 8), TRANSCEIVER.id),
        COVER("30087614-1369-5d05-b48d-b27fc7e1f147", new ItemStack(GtieMod.monitoringCover), TRANSCEIVER.id),
        TOOL("b85aaa8b-c25c-569d-9c50-5eb7ebf5347a", new ItemStack(GtieMod.configurationTool), TRANSCEIVER.id),
        PROCESSOR("17d06940-e48e-5ca9-a98a-981a2fd8726d", new ItemStack(GtieMod.controlProcessor, 2), TRANSCEIVER.id),
        CONTROLLER("a42d25ad-ebd5-53e8-8609-29fb00307d35",
            GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), PROCESSOR.id, TOOL.id),
        TERMINAL("233390d5-d4fa-5c84-ab8d-7a9416cef1f8", new ItemStack(GtieMod.terminal), CONTROLLER.id);

        final UUID id;
        private final ItemStack stack;
        private final Set<UUID> parents;

        Goal(String id, ItemStack stack, UUID... parents) {
            this.id = UUID.fromString(id);
            this.stack = stack;
            this.parents = new HashSet<>(Arrays.asList(parents));
        }

        boolean accepts(IQuest quest, UUID owner) {
            if (quest == null || quest.isComplete(owner)
                || quest.getTasks()
                    .size() != 1
                || quest.getRewards()
                    .size() != 0
                || !parents.equals(quest.getRequirements())
                || quest.getProperty(NativeProps.LOGIC_QUEST) != EnumLogic.AND
                || quest.getProperty(NativeProps.LOGIC_TASK) != EnumLogic.AND
                || quest.getProperty(NativeProps.GLOBAL)
                || quest.getProperty(NativeProps.GLOBAL_SHARE)
                || quest.getProperty(NativeProps.LOCKED_PROGRESS)
                || quest.getProperty(NativeProps.REPEAT_TIME) >= 0) return false;
            ITask task = quest.getTasks()
                .getValue(0);
            if (task == null || task.getClass() != TaskRetrieval.class || task.isComplete(owner)) return false;
            TaskRetrieval retrieval = (TaskRetrieval) task;
            if (retrieval.consume || retrieval.autoConsume
                || retrieval.groupDetect
                || retrieval.requiredItems.size() != 1) return false;
            BigItemStack required = retrieval.requiredItems.get(0);
            return required != null && required.stackSize == stack.stackSize
                && !required.hasOreDict()
                && stack.isItemEqual(required.getBaseStack())
                && quest.isUnlocked(owner);
        }
    }

    private static final Goal[] GOALS = Goal.values();
    private final Map<Item, Goal> items = new IdentityHashMap<>();
    private final Set<UUID> prerequisites = new HashSet<>();
    private boolean windowDisabled, storageDisabled, unlockDisabled, loginDisabled, pickupDisabled;

    AssemblerRetrievals() {
        for (Goal goal : GOALS) {
            items.put(goal.stack.getItem(), goal);
            prerequisites.addAll(goal.parents);
        }
    }

    private static boolean survivalPlayer(EntityPlayer player) {
        return player instanceof EntityPlayerMP && !(player instanceof FakePlayer)
            && !player.worldObj.isRemote
            && !player.capabilities.isCreativeMode
            && player.isEntityAlive()
            && ((EntityPlayerMP) player).theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL;
    }

    private static boolean activePlayer(EntityPlayerMP player) {
        return QuestingAPI.getPlayer(player.getUniqueID()) == player && !QuestingAPI.getAPI(ApiReference.SETTINGS)
            .getProperty(NativeProps.EDIT_MODE);
    }

    // Forge has restored the inventory. Run after BQ's normal join handler, before the first transfer.
    // The saved active quest list can predate the chapter, so check the live database once on entry.
    @SubscribeEvent(priority = EventPriority.LOW)
    public void joined(PlayerLoggedInEvent event) {
        if (loginDisabled || !survivalPlayer(event.player)) return;
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        try {
            if (activePlayer(player)) detectHeld(player, Collections.emptySet());
        } catch (RuntimeException | LinkageError failure) {
            loginDisabled = true;
            LogManager.getLogger(GtieMod.ID)
                .error("Disabled GTIE quest detection on login", failure);
        }
    }

    // FML fires after inventory insertion. The entity can already be empty, or hold just the excess.
    // Identify the objective by the drop, but count only what the player can spend before BQ's next tick.
    @SubscribeEvent
    public void pickedUp(ItemPickupEvent event) {
        if (pickupDisabled || event.pickedUp == null
            || !survivalPlayer(event.player)
            || event.pickedUp.worldObj != event.player.worldObj) return;
        try {
            Goal goal = goalFor(event.pickedUp.getEntityItem());
            if (goal == null) return;
            EntityPlayerMP player = (EntityPlayerMP) event.player;
            if (count(player.inventory.mainInventory)[goal.ordinal()] >= goal.stack.stackSize && activePlayer(player))
                detectGoal(player, goal);
        } catch (RuntimeException | LinkageError failure) {
            pickupDisabled = true;
            LogManager.getLogger(GtieMod.ID)
                .error("Disabled GTIE quest detection on pickup", failure);
        }
    }

    // BQ posts this on the server after completing the parents, before rebuilding its active quest cache.
    // A player carrying the next parts may never generate another inventory change before using them.
    @SubscribeEvent
    public void completed(QuestEvent event) {
        if (unlockDisabled || event.getType() != QuestEvent.Type.COMPLETED
            || event.getQuestIDs()
                .isEmpty()
            || Collections.disjoint(prerequisites, event.getQuestIDs())
            || !FMLCommonHandler.instance()
                .getEffectiveSide()
                .isServer())
            return;
        try {
            EntityPlayerMP player = QuestingAPI.getPlayer(event.getPlayerID());
            if (player == null || player.worldObj.isRemote
                || player instanceof FakePlayer
                || !player.getUniqueID()
                    .equals(event.getPlayerID())
                || player.capabilities.isCreativeMode
                || !player.isEntityAlive()) return;
            detectHeld(player, event.getQuestIDs());
        } catch (RuntimeException | LinkageError failure) {
            unlockDisabled = true;
            LogManager.getLogger(GtieMod.ID)
                .error("Disabled GTIE quest detection on unlock", failure);
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !event.side.isServer()
            || !(event.player instanceof EntityPlayerMP)
            || event.player instanceof FakePlayer
            || event.player.capabilities.isCreativeMode
            || !event.player.isEntityAlive()) return;
        EntityPlayerMP player = (EntityPlayerMP) event.player;
        // Forge has checked the open container before PlayerTick END. BQ only listens to inventoryContainer.
        // Inspect the player's real stacks, never the chest, its owner, or a client click packet.
        if (player.openContainer instanceof ContainerChest) {
            if (storageDisabled) return;
            try {
                detectHeld(player, Collections.emptySet());
            } catch (RuntimeException | LinkageError failure) {
                storageDisabled = true;
                LogManager.getLogger(GtieMod.ID)
                    .error("Disabled GTIE quest detection during chest collection", failure);
            }
            return;
        }
        if (windowDisabled || !(player.openContainer instanceof ModularContainer)) return;
        ModularContainer menu = (ModularContainer) player.openContainer;
        if (menu.getPlayer() != player || !(menu.getGuiData() instanceof PosGuiData)) return;
        try {
            checkInventory(player, menu);
        } catch (RuntimeException | LinkageError failure) {
            windowDisabled = true;
            LogManager.getLogger(GtieMod.ID)
                .error("Disabled open Assembler quest detection", failure);
        }
    }

    private void checkInventory(EntityPlayerMP player, ModularContainer menu) {
        PosGuiData data = (PosGuiData) menu.getGuiData();
        if (data.getPlayer() != player || data.getWorld() != player.worldObj || data.getSquaredDistance(player) > 64)
            return;
        UUID owner = player.getUniqueID();
        Pos pos = new Pos(player.dimension, data.getX(), data.getY(), data.getZ());
        IGregTechTileEntity tile = GtTelemetryAdapter.ownedMachine(player.worldObj, pos, owner);
        if (tile == null || !(tile.getMetaTileEntity() instanceof MTEBasicMachine)
            || ((MTEBasicMachine) tile.getMetaTileEntity()).getRecipeMap() != RecipeMaps.assemblerRecipes
            || !menu.canInteractWith(player)) return;

        detectHeld(player, Collections.emptySet());
    }

    private void detectHeld(EntityPlayerMP player, Set<UUID> completed) {
        int[] held = count(player.inventory.mainInventory);
        for (Goal goal : GOALS) {
            if (held[goal.ordinal()] < goal.stack.stackSize) continue;
            if (!completed.isEmpty() && Collections.disjoint(goal.parents, completed)) continue;
            detectGoal(player, goal);
        }
    }

    private static void detectGoal(EntityPlayerMP player, Goal goal) {
        UUID owner = player.getUniqueID();
        IQuest quest = QuestingAPI.getAPI(ApiReference.QUEST_DB)
            .get(goal.id);
        if (!goal.accepts(quest, owner) || !owner.equals(QuestingAPI.getQuestingUUID(player))) return;
        DBEntry<IParty> party = QuestingAPI.getAPI(ApiReference.PARTY_DB)
            .getParty(owner);
        if (party != null && (party.getValue()
            .getMembers()
            .size() != 1
            || !party.getValue()
                .getMembers()
                .contains(owner)))
            return;
        // Use the same detection as the book. BQ owns eligibility, progress, completion and synchronization.
        quest.detect(player);
    }

    private Goal goalFor(ItemStack stack) {
        if (stack == null) return null;
        Goal goal = items.get(stack.getItem());
        return goal != null && goal.stack.isItemEqual(stack) ? goal : null;
    }

    // Count split stacks in one pass. The cursor, machine output and armor slots are outside mainInventory.
    int[] count(ItemStack[] inventory) {
        int[] held = new int[GOALS.length];
        for (ItemStack stack : inventory) {
            if (stack == null || stack.stackSize <= 0) continue;
            Goal goal = goalFor(stack);
            if (goal != null && stack.stackSize <= stack.getMaxStackSize()) held[goal.ordinal()] += stack.stackSize;
        }
        return held;
    }
}
