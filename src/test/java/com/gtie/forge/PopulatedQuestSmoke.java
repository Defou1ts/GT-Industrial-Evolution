package com.gtie.forge;

import java.util.AbstractMap;
import java.util.Collections;
import java.util.UUID;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.mojang.authlib.GameProfile;

import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.utils.BigItemStack;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;
import bq_standard.tasks.TaskRetrieval;

/** Synthetic, unrelated Standard Expansion content. Only used in the disposable copy test. */
final class PopulatedQuestSmoke {

    // Reverse the UUID sort order to detect a lost line order on import or restart.
    private static final UUID FIRST = new UUID(2, 1), SECOND = new UUID(1, 2);
    private static final UUID APPLES = new UUID(3, 1), STICKS = new UUID(3, 2);
    static final UUID OTHER = new UUID(4, 1);

    static void seed(FakePlayer owner) {
        require(QuestDatabase.INSTANCE.isEmpty() && QuestLineDatabase.INSTANCE.isEmpty(), "nonempty seed");
        IQuest apples = add(FIRST, APPLES, "Orchard", 0, new ItemStack(Items.apple, 2));
        IQuest sticks = add(SECOND, STICKS, "Woodshop", 1, new ItemStack(Items.stick, 4));
        sticks.setRequirements(Collections.singleton(APPLES));
        detect(owner, APPLES, apples, new ItemStack(Items.apple, 2));
        apples.update(owner);
        detect(owner, STICKS, sticks, new ItemStack(Items.stick));
        FakePlayer other = new FakePlayer((WorldServer) owner.worldObj, new GameProfile(OTHER, "GTIEFixture"));
        detect(other, APPLES, apples, new ItemStack(Items.apple));
        verify(owner.getUniqueID());
        SaveLoadHandler.INSTANCE.markDirty();
        System.out.println("GTIE PASS: BQ seed two ordered lines, completed and partial progress for two players");
    }

    private static IQuest add(UUID lineId, UUID id, String name, int order, ItemStack stack) {
        IQuest quest = QuestDatabase.INSTANCE.createNew(id);
        quest.setProperty(NativeProps.NAME, name);
        TaskRetrieval task = new TaskRetrieval();
        task.requiredItems.add(new BigItemStack(stack));
        quest.getTasks()
            .add(0, task);
        IQuestLine line = QuestLineDatabase.INSTANCE.createNew(lineId);
        line.setProperty(NativeProps.NAME, name);
        line.createNew(id)
            .setPosition(40, 24);
        QuestLineDatabase.INSTANCE.setOrderIndex(lineId, order);
        return quest;
    }

    private static void detect(FakePlayer player, UUID id, IQuest quest, ItemStack stack) {
        task(quest).retrieveItems(
            new ParticipantInfo(player),
            new AbstractMap.SimpleImmutableEntry<>(id, quest),
            new ItemStack[] { stack });
    }

    private static TaskRetrieval task(IQuest quest) {
        return (TaskRetrieval) quest.getTasks()
            .getValue(0);
    }

    static void verify(UUID owner) {
        IQuest apples = checkEntry(FIRST, APPLES, "Orchard", 0);
        IQuest sticks = checkEntry(SECOND, STICKS, "Woodshop", 1);
        require(
            sticks.getRequirements()
                .equals(Collections.singleton(APPLES)),
            "prerequisite");
        require(
            apples.isComplete(owner) && !apples.isComplete(OTHER)
                && sticks.isUnlocked(owner)
                && !sticks.isUnlocked(OTHER)
                && !sticks.isComplete(owner)
                && !sticks.isComplete(OTHER),
            "ownership");
        require(
            task(apples).isComplete(owner) && task(apples).getUsersProgress(owner)[0] == 2
                && task(apples).getUsersProgress(OTHER)[0] == 1
                && task(sticks).getUsersProgress(owner)[0] == 1
                && task(sticks).getUsersProgress(OTHER)[0] == 0,
            "partial progress");
    }

    private static IQuest checkEntry(UUID lineId, UUID id, String name, int order) {
        IQuestLine line = QuestLineDatabase.INSTANCE.get(lineId);
        IQuest quest = QuestDatabase.INSTANCE.get(id);
        require(
            line != null && quest != null
                && QuestLineDatabase.INSTANCE.getOrderIndex(lineId) == order
                && name.equals(line.getUnlocalisedName())
                && name.equals(quest.getProperty(NativeProps.NAME))
                && line.keySet()
                    .equals(Collections.singleton(id))
                && line.get(id)
                    .getPosX() == 40
                && line.get(id)
                    .getPosY() == 24,
            "entry " + name);
        return quest;
    }

    /** Exercise conflicts on detached targets so even a broken preflight cannot alter the test world. */
    static void checkConflicts(QuestChapter chapter) {
        QuestDatabase quests = new QuestDatabase();
        QuestLineDatabase lines = new QuestLineDatabase();
        UUID collision = NetworkMilestone.EXPAND.quest;
        quests.createNew(collision)
            .setProperty(NativeProps.NAME, "Other quest");
        reject(chapter, quests, lines);
        quests.clear();
        lines.createNew(QuestChapter.LINE)
            .setProperty(NativeProps.NAME, "Other line");
        reject(chapter, quests, lines);
        lines.clear();
        lines.createNew(FIRST)
            .createNew(collision);
        reject(chapter, quests, lines);
        lines.clear();
        quests.createNew(APPLES)
            .setRequirements(Collections.singleton(collision));
        reject(chapter, quests, lines);
        System.out.println("GTIE PASS: BQ existing quest, line and orphan reference conflicts rejected");
    }

    private static void reject(QuestChapter chapter, QuestDatabase quests, QuestLineDatabase lines) {
        NBTTagList before = quests.writeToNBT(new NBTTagList(), null);
        NBTTagList order = lines.writeToNBT(new NBTTagList(), null);
        require(chapter.appendTo(quests, lines) == QuestChapter.Result.CONFLICT, "accepted collision");
        require(
            before.equals(quests.writeToNBT(new NBTTagList(), null))
                && order.equals(lines.writeToNBT(new NBTTagList(), null)),
            "changed conflicting database");
    }

    private static void require(boolean valid, String reason) {
        if (!valid) throw new AssertionError("GTIE BQ existing world: " + reason);
    }
}
