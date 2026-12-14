package com.gtie.forge;

import java.io.File;
import java.util.AbstractMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.IntConsumer;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.FakePlayer;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.tasks.ITask;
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

    private static final UUID POWER = UUID.fromString("fa12b7d3-71df-53de-9561-979929cf128b");
    private static final UUID CONTROLLER = UUID.fromString("a42d25ad-ebd5-53e8-8609-29fb00307d35");

    static IntConsumer verify(FakePlayer player, File staging) {
        Map<String, ItemStack> expected = new HashMap<>();
        expected.put("network.transceiver", new ItemStack(GtieMod.dataTransceiver, 2));
        expected.put("network.cable", new ItemStack(GtieMod.dataCable, 8));
        expected.put("network.cover", new ItemStack(GtieMod.monitoringCover));
        expected.put("network.tool", new ItemStack(GtieMod.configurationTool));
        expected.put("network.processor", new ItemStack(GtieMod.controlProcessor, 2));
        expected.put("network.controller", GregTechAPI.METATILEENTITIES[29300].getStackForm(1));
        expected.put("network.terminal", new ItemStack(GtieMod.terminal));

        File[] files = staging.listFiles((dir, name) -> name.endsWith(".json"));
        check(files != null && files.length == expected.size() + 1, "staging file count");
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
        check(imported.size() == expected.size() + 1, "import count");
        ParticipantInfo actor = new ParticipantInfo(player);
        for (Map.Entry<UUID, IQuest> entry : imported.entrySet()) {
            String key = keys.get(entry.getKey());
            if ("network.power".equals(key)) {
                check(POWER.equals(entry.getKey()), "power UUID");
                continue;
            }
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
        check(expected.isEmpty(), "missing retrieval");
        check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world quest database");
        return verifyPower(imported, actor, worldQuests);
    }

    private static IntConsumer verifyPower(QuestDatabase imported, ParticipantInfo actor,
        Map<UUID, IQuest> worldQuests) {
        IQuest power = imported.get(POWER);
        IQuest parent = imported.get(CONTROLLER);
        check(
            power != null && parent != null
                && power.getRequirements()
                    .size() == 1
                && power.getRequirements()
                    .contains(CONTROLLER),
            "power prerequisite");
        check(
            power.getTasks()
                .size() == 1
                && power.getRewards()
                    .size() == 0,
            "power tasks and rewards");
        checkStack(
            power.getProperty(NativeProps.ICON),
            GregTechAPI.METATILEENTITIES[29300].getStackForm(1),
            1,
            "power icon");
        ITask task = power.getTasks()
            .getValue(0);
        check(task instanceof ControllerPowerTask, "power task registration");
        BiConsumer<MTEIndustrialController, UUID> original = GtieMod.controllerPowered;
        check(original != null, "missing power listener");
        // Route the same server callback to the detached import for this test only.
        BiConsumer<MTEIndustrialController, UUID> listener = ControllerPowerTask.listener(imported);
        UUID foreign = UUID.randomUUID();
        int[] debits = { 0 };
        GtieMod.controllerPowered = (machine, owner) -> {
            check(owner.equals(actor.UUID), "foreign debit");
            debits[0]++;
            if (debits[0] == 2) {
                // Even with the prerequisite, a different UUID cannot claim this machine's debit.
                parent.setComplete(foreign, System.currentTimeMillis());
                listener.accept(machine, foreign);
                check(!task.isComplete(foreign), "foreign claim");
                power.setProperty(NativeProps.GLOBAL, true);
                listener.accept(machine, owner);
                power.setProperty(NativeProps.GLOBAL, false);
                check(!task.isComplete(owner), "global quest credited");
            }
            listener.accept(machine, owner);
        };
        return step -> {
            if (step > 14) return;
            int expected = Math.min(step, 8) + (step >= 11 ? 1 : 0) + (step == 14 ? 1 : 0);
            check(debits[0] == expected, "paid ticks at " + step);
            boolean earned = (step >= 2 && step <= 8) || step == 11 || step == 14;
            check(task.isComplete(actor.UUID) == earned, "power task at " + step);
            if (step == 1) {
                // The first debit occurred while still locked. Finish the already detected retrieval chain.
                completeRetrieval(imported, parent, actor);
                task.detect(actor, new AbstractMap.SimpleImmutableEntry<>(POWER, power));
                check(!task.isComplete(actor.UUID), "manual detection credited power");
            } else if (step == 8 || step == 11) {
                // Re-arm before empty, short, disabled and foreign-owner ticks.
                task.resetUser(actor.UUID);
            } else if (step == 14) {
                GtieMod.controllerPowered = original;
                NBTTagCompound saved = task.writeProgressToNBT(new NBTTagCompound(), null);
                check(
                    saved.getTagList("completeUsers", 8)
                        .tagCount() == 1,
                    "unexpected power credit");
                ITask restored = QuestingAPI.getAPI(ApiReference.TASK_REG)
                    .createNew(task.getFactoryID());
                restored.readProgressFromNBT(saved, false);
                check(restored.isComplete(actor.UUID) && !restored.isComplete(foreign), "power progress NBT");
                power.update(actor.PLAYER);
                check(power.isComplete(actor.UUID) && !power.isComplete(foreign), "BQ completion pass");
                check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world quest database");
                System.out.println("GTIE PASS: BQ network.power owner, prerequisite, paid ticks, reset and NBT");
            }
        };
    }

    private static void completeRetrieval(QuestDatabase quests, IQuest quest, ParticipantInfo actor) {
        if (quest.isComplete(actor.UUID)) return;
        for (UUID id : quest.getRequirements()) completeRetrieval(quests, quests.get(id), actor);
        quest.update(actor.PLAYER);
        check(quest.isComplete(actor.UUID), "retrieval prerequisite completion");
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
