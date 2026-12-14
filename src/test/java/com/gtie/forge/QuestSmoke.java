package com.gtie.forge;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.FakePlayer;

import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.utils.BigItemStack;
import betterquesting.api.utils.JsonHelper;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api.utils.UuidConverter;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.questing.QuestDatabase;
import bq_standard.tasks.TaskRetrieval;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;

/** Opt-in dedicated test. Never load defaults or import into the world's QuestDatabase.INSTANCE. */
final class QuestSmoke {

    static void verify(FakePlayer player, File staging) {
        Map<String, ItemStack> expected = new HashMap<>();
        expected.put("network.transceiver", new ItemStack(GtieMod.dataTransceiver, 2));
        expected.put("network.cable", new ItemStack(GtieMod.dataCable, 8));
        expected.put("network.cover", new ItemStack(GtieMod.monitoringCover));
        expected.put("network.tool", new ItemStack(GtieMod.configurationTool));
        expected.put("network.processor", new ItemStack(GtieMod.controlProcessor, 2));
        expected.put("network.controller", GregTechAPI.METATILEENTITIES[29300].getStackForm(1));
        expected.put("network.terminal", new ItemStack(GtieMod.terminal));

        File[] files = staging.listFiles((dir, name) -> name.endsWith(".json"));
        check(files != null && files.length == expected.size(), "staging file count");
        NBTTagList tags = new NBTTagList();
        Map<UUID, String> keys = new HashMap<>();
        Map<UUID, IQuest> worldQuests = new HashMap<>(QuestDatabase.INSTANCE);
        for (File file : files) {
            NBTTagCompound tag = NBTConverter
                .JSONtoNBT_Object(JsonHelper.ReadFromFile(file), new NBTTagCompound(), true);
            UUID id = NBTConverter.UuidValueType.QUEST.readId(tag);
            String name = file.getName();
            String suffix = "-" + UuidConverter.encodeUuid(id) + ".json";
            check(name.endsWith(suffix), "UUID in " + name);
            keys.put(id, name.substring(0, name.length() - suffix.length()));
            tags.appendTag(tag);
        }
        QuestDatabase imported = new QuestDatabase();
        imported.readFromNBT(tags, false);
        check(imported.size() == expected.size(), "import count");
        ParticipantInfo actor = new ParticipantInfo(player);
        for (Map.Entry<UUID, IQuest> entry : imported.entrySet()) {
            String key = keys.get(entry.getKey());
            ItemStack stack = expected.remove(key);
            check(stack != null, "unknown or duplicate " + key);
            IQuest quest = entry.getValue();
            int parents = "network.transceiver".equals(key) ? 0 : "network.controller".equals(key) ? 2 : 1;
            check(
                quest.getRequirements()
                    .size() == parents && imported.keySet()
                        .containsAll(quest.getRequirements()),
                "missing or dangling prerequisite " + key);
            check(
                quest.getRewards()
                    .size() == 0 && !quest.getProperty(NativeProps.GLOBAL_SHARE),
                "rewards or sharing " + key);
            check(
                quest.getTasks()
                    .size() == 1
                    && quest.getTasks()
                        .getValue(0) instanceof TaskRetrieval,
                "task " + key);
            TaskRetrieval task = (TaskRetrieval) quest.getTasks()
                .getValue(0);
            check(!task.consume && !task.autoConsume && task.requiredItems.size() == 1, "retrieval flags " + key);
            checkStack(quest.getProperty(NativeProps.ICON), stack, 1, key);
            checkStack(task.requiredItems.get(0), stack, stack.stackSize, key);

            // A different GT machine shares the MK I item ID. Metadata must disambiguate them.
            task.retrieveItems(actor, entry, new ItemStack[] { ItemList.Machine_MV_Assembler.get(1) });
            check(!task.isComplete(actor.UUID), "wrong machine accepted " + key);
            if (stack.stackSize > 1) {
                ItemStack shortStack = stack.copy();
                shortStack.stackSize--;
                task.retrieveItems(actor, entry, new ItemStack[] { shortStack });
                check(!task.isComplete(actor.UUID), "short stack accepted " + key);
            }
            ItemStack supplied = stack.copy();
            task.retrieveItems(actor, entry, new ItemStack[] { supplied });
            check(task.isComplete(actor.UUID) && ItemStack.areItemStacksEqual(stack, supplied), "detection " + key);
            System.out.println("GTIE PASS: BQ " + key + " " + stack);
        }
        check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world quest database");
    }

    private static void checkStack(BigItemStack actual, ItemStack wanted, int count, String key) {
        check(
            actual != null && !actual.hasOreDict()
                && actual.stackSize == count
                && wanted.isItemEqual(actual.getBaseStack()),
            "item, metadata or count " + key);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE BQ " + reason);
    }
}
