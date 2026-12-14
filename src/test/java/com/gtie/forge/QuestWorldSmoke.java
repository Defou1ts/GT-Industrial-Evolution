package com.gtie.forge;

import static com.gtie.forge.NetworkMilestone.CONNECT;
import static com.gtie.forge.NetworkMilestone.POWER;
import static com.gtie.forge.NetworkMilestone.TELEMETRY;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.FakePlayer;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.questing.IQuestLineEntry;
import betterquesting.api.utils.JsonHelper;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api.utils.UuidConverter;
import betterquesting.api2.cache.QuestCache;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.storage.QuestSettings;
import gregtech.api.GregTechAPI;

/** Test-only live BQ progression across two dedicated launches. Never load pack defaults. */
final class QuestWorldSmoke {

    private static final UUID LINE = UUID.fromString("03f2026b-4a3c-581d-a487-af400cb897db");
    private static final UUID TRANSCEIVER = UUID.fromString("8a43c3eb-ca87-5498-8af9-2450ae862d23");
    private static final UUID TOOL = UUID.fromString("b85aaa8b-c25c-569d-9c50-5eb7ebf5347a");
    private static final UUID PROCESSOR = UUID.fromString("17d06940-e48e-5ca9-a98a-981a2fd8726d");
    private static final UUID CONTROLLER = UUID.fromString("a42d25ad-ebd5-53e8-8609-29fb00307d35");
    private static final UUID COVER = UUID.fromString("30087614-1369-5d05-b48d-b27fc7e1f147");
    private static final UUID CABLE = UUID.fromString("a85e73b3-fc02-5f8f-8c1f-8d515f695a8e");
    private static final UUID TERMINAL = UUID.fromString("233390d5-d4fa-5c84-ab8d-7a9416cef1f8");
    private static final List<UUID> SAVED = Arrays
        .asList(TRANSCEIVER, TOOL, PROCESSOR, CONTROLLER, POWER.quest, COVER, CABLE);

    private final QuestDatabase quests = QuestDatabase.INSTANCE;
    private final QuestLineDatabase lines = QuestLineDatabase.INSTANCE;
    private final FakePlayer player;
    private final UUID owner;
    private final UUID foreign = UUID.randomUUID();
    private final boolean restore;

    QuestWorldSmoke(FakePlayer player, boolean restore, String staging) {
        this.player = player;
        this.restore = restore;
        owner = player.getUniqueID();
        check(owner.equals(QuestingAPI.getQuestingUUID(player)), "player identity");
        check(
            QuestingAPI.getAPI(ApiReference.QUEST_DB) == quests && QuestingAPI.getAPI(ApiReference.LINE_DB) == lines,
            "live registries");
        check(!QuestSettings.INSTANCE.getProperty(NativeProps.EDIT_MODE), "edit mode");
        check(restore == (staging == null), "restore must not see staged files");
        if (!restore) install(new File(staging));
        checkLine();
        checkProgress(restore);
        // Forge fake players never join the world, so register the cache used by the BQ Detect action.
        String cache = QuestCache.LOC_QUEST_CACHE.toString();
        if (player.getExtendedProperties(cache) == null) player.registerExtendedProperties(cache, new QuestCache());
        System.out.println(
            "GTIE PASS: BQ world " + (restore ? "reloaded seven completions" : "fresh line")
                + ", twelve quests and fifteen links");
    }

    private void install(File staging) {
        check(quests.isEmpty() && lines.isEmpty(), "refuse nonempty world database");
        NBTTagList tags = QuestSmoke.readFragments(staging, new HashMap<>(), 12);
        File file = new File(staging.getParentFile(), "bq-lines/network-" + UuidConverter.encodeUuid(LINE) + ".json");
        NBTTagCompound line = NBTConverter.JSONtoNBT_Object(JsonHelper.ReadFromFile(file), new NBTTagCompound(), true);
        check(LINE.equals(NBTConverter.UuidValueType.QUEST_LINE.readId(line)), "line UUID");
        NBTTagList books = new NBTTagList();
        books.appendTag(line);
        long start = System.nanoTime();
        quests.readFromNBT(tags, true);
        lines.readFromNBT(books, true);
        System.out.println("GTIE BQ world import nanos " + (System.nanoTime() - start));
        SaveLoadHandler.INSTANCE.markDirty();
    }

    private void checkLine() {
        IQuestLine line = lines.get(LINE);
        check(
            quests.size() == 12 && lines.size() == 1 && line != null && lines.getOrderIndex(LINE) == 0,
            "line count and order");
        check(
            "Eyes of Industry".equals(line.getUnlocalisedName()) && "LV–MV".equals(line.getUnlocalisedDescription()),
            "line properties");
        check(
            line.keySet()
                .equals(quests.keySet()),
            "line membership");
        int edges = 0;
        for (Map.Entry<UUID, IQuestLineEntry> entry : line.entrySet()) {
            IQuestLineEntry icon = entry.getValue();
            check(
                icon.getSizeX() == 24 && icon.getSizeY() == 24
                    && entry.getKey()
                        .equals(
                            line.getEntryAt(icon.getPosX() + 12, icon.getPosY() + 12)
                                .getKey()),
                "line icon");
            IQuest quest = quests.get(entry.getKey());
            check(
                quest.getTasks()
                    .size() == 1
                    && quest.getRewards()
                        .size() == 0,
                "task or reward count");
            check(
                quests.keySet()
                    .containsAll(quest.getRequirements()),
                "missing parent");
            edges += quest.getRequirements()
                .size();
        }
        check(edges == 15, "link count");
        for (NetworkMilestone event : NetworkMilestone.values()) {
            IQuest q = quests.get(event.quest);
            check(
                q.getRequirements()
                    .equals(event.parents)
                    && q.getTasks()
                        .getValue(0)
                        .getFactoryID()
                        .equals(event.task),
                "event " + event);
        }
    }

    private void checkProgress(boolean saved) {
        for (UUID id : quests.keySet()) {
            IQuest q = quests.get(id);
            boolean done = saved && SAVED.contains(id);
            check(
                q.isComplete(owner) == done && q.getTasks()
                    .getValue(0)
                    .isComplete(owner) == done,
                "progress " + id);
            check(
                !q.isComplete(foreign) && !q.getTasks()
                    .getValue(0)
                    .isComplete(foreign),
                "foreign progress");
            check(!q.canClaim(player) && (!done || !q.canSubmit(player)), "claim or repeat");
        }
        check(
            quests.get(CONNECT.quest)
                .isUnlocked(owner) == saved
                && !quests.get(CONNECT.quest)
                    .isUnlocked(foreign),
            "connection unlock");
    }

    void tick(int step) {
        if (restore) {
            if (step == 0) checkProgress(true);
            if (step == 1) {
                complete(CONNECT.quest);
                check(
                    !quests.get(TELEMETRY.quest)
                        .isUnlocked(owner),
                    "terminal still missing");
                retrieve(TERMINAL, new ItemStack(GtieMod.terminal), true);
                check(
                    quests.get(TELEMETRY.quest)
                        .isUnlocked(owner)
                        && !quests.get(TELEMETRY.quest)
                            .isUnlocked(foreign),
                    "telemetry unlock");
                System.out
                    .println("GTIE PASS: BQ world fresh cable sample and terminal unlock telemetry after restart");
            }
        } else if (step == 1) {
            // The first paid tick happened while the controller retrieval was locked.
            checkProgress(false);
            retrieve(TRANSCEIVER, new ItemStack(GtieMod.dataTransceiver, 2), true);
            retrieve(TOOL, new ItemStack(GtieMod.configurationTool), true);
            ItemStack controller = GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1);
            retrieve(CONTROLLER, controller, false);
            retrieve(PROCESSOR, new ItemStack(GtieMod.controlProcessor, 2), true);
            retrieve(CONTROLLER, controller, true);
            IQuest power = quests.get(POWER.quest);
            power.detect(player);
            check(
                !power.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "manual power");
        } else if (step == 2) {
            complete(POWER.quest);
            retrieve(COVER, new ItemStack(GtieMod.monitoringCover), true);
            check(
                !quests.get(CONNECT.quest)
                    .isUnlocked(owner),
                "cable still missing");
            retrieve(CABLE, new ItemStack(GtieMod.dataCable, 8), true);
        } else if (step == 86) {
            checkProgress(true);
            System.out.println("GTIE PASS: BQ world six retrievals and paid power, connection unlocked");
        }
    }

    private void retrieve(UUID id, ItemStack stack, boolean unlocked) {
        IQuest quest = quests.get(id);
        check(quest.isUnlocked(owner) == unlocked, "retrieval gate " + id);
        check(player.inventory.getStackInSlot(0) == null, "empty test slot");
        player.inventory.setInventorySlotContents(0, stack.copy());
        quest.detect(player);
        check(ItemStack.areItemStacksEqual(stack, player.inventory.getStackInSlot(0)), "consumed stack");
        player.inventory.setInventorySlotContents(0, null);
        if (unlocked) complete(id);
        else check(
            !quest.getTasks()
                .getValue(0)
                .isComplete(owner) && !quest.isComplete(owner),
            "locked retrieval");
    }

    private void complete(UUID id) {
        IQuest quest = quests.get(id);
        check(
            quest.isUnlocked(owner) && quest.canSubmit(player)
                && quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
            "missing evidence " + id);
        // Mirror EventHandler's guarded passive check for a fake player without a client connection.
        quest.update(player);
        check(
            quest.isComplete(owner) && !quest.isComplete(foreign)
                && !quest.canSubmit(player)
                && !quest.canClaim(player),
            "completion " + id);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE BQ world: " + reason);
    }
}
