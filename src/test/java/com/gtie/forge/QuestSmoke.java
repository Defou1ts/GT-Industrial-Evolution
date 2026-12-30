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
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Opt-in dedicated test. Never load defaults or import into the world's QuestDatabase.INSTANCE. */
final class QuestSmoke {

    private static final UUID POWER = UUID.fromString("fa12b7d3-71df-53de-9561-979929cf128b");
    private static final UUID CONTROLLER = UUID.fromString("a42d25ad-ebd5-53e8-8609-29fb00307d35");

    private static final UUID CONNECT = UUID.fromString("4620ae9a-8822-5beb-a49c-2b3101de322c");

    private final QuestDatabase imported;
    private final Map<UUID, IQuest> worldQuests;
    final IntConsumer powerStep;

    private QuestSmoke(QuestDatabase imported, ParticipantInfo actor, Map<UUID, IQuest> worldQuests) {
        this.imported = imported;
        this.worldQuests = worldQuests;
        powerStep = verifyPower(imported, actor, worldQuests);
    }

    static NBTTagList readFragments(File staging, Map<UUID, String> keys, int count) {
        File[] files = staging.listFiles((dir, name) -> name.endsWith(".json"));
        check(files != null && files.length == count, "staging file count");
        NBTTagList tags = new NBTTagList();
        for (File file : files) {
            NBTTagCompound tag = NBTConverter
                .JSONtoNBT_Object(JsonHelper.ReadFromFile(file), new NBTTagCompound(), true);
            UUID id = NBTConverter.UuidValueType.QUEST.readId(tag);
            String name = file.getName();
            String suffix = "-" + UuidConverter.encodeUuid(id) + ".json";
            check(name.endsWith(suffix), "UUID in " + name);
            // Check the raw list before BQ can load the fragment into a live registry.
            check(
                tag.hasKey("rewards", 9) && ((NBTTagList) tag.getTag("rewards")).tagCount() == 0,
                "unsafe BQ reward in " + name);
            check(keys.put(id, name.substring(0, name.length() - suffix.length())) == null, "duplicate quest UUID");
            tags.appendTag(tag);
        }
        return tags;
    }

    static QuestSmoke verify(FakePlayer player, File staging) {
        Map<String, ItemStack> expected = new HashMap<>();
        expected.put("network.transceiver", new ItemStack(GtieMod.dataTransceiver, 2));
        expected.put("network.cable", new ItemStack(GtieMod.dataCable, 8));
        expected.put("network.cover", new ItemStack(GtieMod.monitoringCover));
        expected.put("network.tool", new ItemStack(GtieMod.configurationTool));
        expected.put("network.processor", new ItemStack(GtieMod.controlProcessor, 2));
        expected.put("network.controller", GregTechAPI.METATILEENTITIES[29300].getStackForm(1));
        expected.put("network.terminal", new ItemStack(GtieMod.terminal));

        Map<UUID, String> keys = new HashMap<>();
        Map<UUID, IQuest> worldQuests = new HashMap<>(QuestDatabase.INSTANCE);
        NBTTagList tags = readFragments(staging, keys, expected.size() + NetworkMilestone.values().length);
        QuestDatabase imported = new QuestDatabase();
        imported.readFromNBT(tags, false);
        check(imported.size() == expected.size() + NetworkMilestone.values().length, "import count");
        ParticipantInfo actor = new ParticipantInfo(player);
        for (Map.Entry<UUID, IQuest> entry : imported.entrySet()) {
            String key = keys.get(entry.getKey());
            if ("network.power".equals(key)) {
                check(POWER.equals(entry.getKey()), "power UUID");
                continue;
            }
            if ("network.connect".equals(key)) {
                check(CONNECT.equals(entry.getKey()), "connection UUID");
                continue;
            }
            if ("network.telemetry".equals(key)) {
                check(NetworkMilestone.TELEMETRY.quest.equals(entry.getKey()), "telemetry UUID");
                checkStack(
                    entry.getValue()
                        .getProperty(NativeProps.ICON),
                    new ItemStack(GtieMod.terminal),
                    1,
                    key);
                continue;
            }
            if ("network.diagnose".equals(key)) {
                check(NetworkMilestone.DIAGNOSE.quest.equals(entry.getKey()), "diagnosis UUID");
                checkStack(
                    entry.getValue()
                        .getProperty(NativeProps.ICON),
                    new ItemStack(GtieMod.dataCable),
                    1,
                    key);
                continue;
            }
            if ("network.expand".equals(key)) {
                check(NetworkMilestone.EXPAND.quest.equals(entry.getKey()), "expansion UUID");
                checkStack(
                    entry.getValue()
                        .getProperty(NativeProps.ICON),
                    new ItemStack(GtieMod.monitoringCover),
                    1,
                    key);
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

            if (entry.getKey()
                .equals(QuestWorldSmoke.TRANSCEIVER)) checkOpenAssembler(quest, task, actor.UUID);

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
        return new QuestSmoke(imported, actor, worldQuests);
    }

    private static void checkOpenAssembler(IQuest quest, TaskRetrieval task, UUID owner) {
        AssemblerRetrievals.Goal first = AssemblerRetrievals.Goal.TRANSCEIVER;
        ItemStack one = new ItemStack(GtieMod.dataTransceiver);
        int[] held = new AssemblerRetrievals().count(
            new ItemStack[] { one, null, one.copy(), ItemList.Machine_MV_Assembler.get(1),
                new ItemStack(GtieMod.dataTransceiver, 1, 1) });
        check(
            held[first.ordinal()] == 2 && held[AssemblerRetrievals.Goal.CONTROLLER.ordinal()] == 0,
            "split inventory and exact metadata");
        check(first.accepts(quest, owner), "personal retrieval");
        task.consume = true;
        check(!first.accepts(quest, owner), "consuming task");
        task.consume = false;
        task.autoConsume = true;
        check(!first.accepts(quest, owner), "automatic consumption");
        task.autoConsume = false;
        quest.setProperty(NativeProps.LOCKED_PROGRESS, true);
        check(!first.accepts(quest, owner), "modified prerequisite handling");
        quest.setProperty(NativeProps.LOCKED_PROGRESS, false);
        task.requiredItems.get(0).stackSize = 1;
        check(!first.accepts(quest, owner), "altered quantity");
        task.requiredItems.get(0).stackSize = 2;
        check(
            !task.isComplete(owner) && first.accepts(quest, owner) && one.stackSize == 1,
            "inspection changed inventory or task");
        System.out.println("GTIE PASS: Assembler retrieval rejects consumption, changed count and wrong metadata");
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
        check(
            task instanceof NetworkQuestTask && task.getFactoryID()
                .equals(NetworkMilestone.POWER.task),
            "power task registration");
        BiConsumer<MTEIndustrialController, UUID> original = NetworkMilestone.POWER.listener;
        check(original != null, "missing power listener");
        // Route the same server callback to the detached import for this test only.
        BiConsumer<MTEIndustrialController, UUID> listener = NetworkQuestTask
            .listener(imported, NetworkMilestone.POWER);
        UUID foreign = UUID.randomUUID();
        int[] debits = { 0 };
        NetworkMilestone.POWER.listener = (machine, owner) -> {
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
                NetworkMilestone.POWER.listener = original;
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

    /** Follow ToolSmoke's real server ticks. Only the prerequisites are seeded for its two fake players. */
    IntConsumer verifyConnection(FakePlayer player, FakePlayer stranger) {
        IQuest quest = imported.get(CONNECT);
        UUID owner = player.getUniqueID(), foreign = stranger.getUniqueID();
        check(
            quest != null && quest.getRequirements()
                .equals(NetworkMilestone.CONNECT.parents)
                && quest.getTasks()
                    .size() == 1
                && quest.getRewards()
                    .size() == 0,
            "connection task and parents");
        checkStack(quest.getProperty(NativeProps.ICON), new ItemStack(GtieMod.monitoringCover), 1, "connection icon");
        ITask task = quest.getTasks()
            .getValue(0);
        check(
            task instanceof NetworkQuestTask && task.getFactoryID()
                .equals(NetworkMilestone.CONNECT.task),
            "connection task registration");
        for (UUID id : quest.getRequirements()) {
            imported.get(id)
                .setComplete(owner, System.currentTimeMillis());
            imported.get(id)
                .setComplete(foreign, System.currentTimeMillis());
        }
        task.detect(new ParticipantInfo(player), new AbstractMap.SimpleImmutableEntry<>(CONNECT, quest));
        check(!task.isComplete(owner), "manual detection credited connection");

        BiConsumer<MTEIndustrialController, UUID> original = NetworkMilestone.CONNECT.listener;
        check(original != null, "missing connection listener");
        BiConsumer<MTEIndustrialController, UUID> listener = NetworkQuestTask
            .listener(imported, NetworkMilestone.CONNECT);
        int[] samples = { 0 };
        NetworkMilestone.CONNECT.listener = (machine, actor) -> {
            check(owner.equals(actor), "different controller owner");
            if (samples[0]++ == 0) {
                listener.accept(machine, foreign);
                check(!task.isComplete(foreign), "foreign connection");
                for (UUID id : quest.getRequirements()) {
                    IQuest prerequisite = imported.get(id);
                    prerequisite.resetUser(owner, true);
                    listener.accept(machine, owner);
                    check(!task.isComplete(owner), "credited without prerequisite " + id);
                    prerequisite.setComplete(owner, System.currentTimeMillis());
                }
            }
            listener.accept(machine, actor);
        };
        return tick -> {
            switch (tick) {
                case 46: // bound without controller power
                case 53: // cable split
                case 57: // foreign machine
                case 65: // sensor unbound
                case 73: // replaced cover
                case 85: // still unloaded
                case 86: // mismatched ports
                case 87: // foreign machine on rejoin
                case 94: // disabled
                case 123: // replacement host
                    check(!task.isComplete(owner), "unexpected connection at " + tick);
                    break;
                case 48:
                case 55:
                case 61:
                case 69:
                case 77:
                case 88:
                case 93:
                case 96:
                    check(task.isComplete(owner), "missing live connection at " + tick);
                    break;
                case 126:
                    NetworkMilestone.CONNECT.listener = original;
                    check(task.isComplete(owner) && !task.isComplete(foreign), "connection recovery");
                    check(
                        task.writeProgressToNBT(new NBTTagCompound(), null)
                            .getTagList("completeUsers", 8)
                            .tagCount() == 1,
                        "duplicate connection credit");
                    quest.update(player);
                    check(quest.isComplete(owner) && !quest.isComplete(foreign), "connection quest update");
                    check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world quest database");
                    System.out
                        .println("GTIE PASS: BQ network.connect prerequisites, owner, split, unload and recovery");
                    break;
                default:
                    break;
            }
            // Clear prior success just before each invalidation, including the actual unload after the wait.
            if (tick == 81) quest.resetUser(owner, true); // The recipe fixture completed the connection quest.
            if (tick == 49 || tick == 55 || tick == 61 || tick == 69 || tick == 93 || tick == 96) {
                task.resetUser(owner);
            }
        };
    }

    TelemetrySmoke beginTelemetry(FakePlayer owner, FakePlayer stranger, TerminalTile terminal,
        BaseMetaTileEntity machine) {
        IQuest connection = imported.get(CONNECT);
        connection.update(owner);
        check(connection.isComplete(owner.getUniqueID()), "connection not complete");
        return new TelemetrySmoke(owner, stranger, terminal, machine, imported, worldQuests);
    }

    IntConsumer verifyDiagnosis(FakePlayer player, FakePlayer stranger) {
        NetworkMilestone event = NetworkMilestone.DIAGNOSE;
        UUID owner = player.getUniqueID(), foreign = stranger.getUniqueID();
        IQuest quest = imported.get(event.quest);
        IQuest parent = imported.get(NetworkMilestone.TELEMETRY.quest);
        check(parent.isComplete(owner) && !parent.isComplete(foreign), "observed recipe prerequisite");
        check(
            quest.getRequirements()
                .equals(event.parents)
                && quest.getTasks()
                    .size() == 1
                && quest.getRewards()
                    .size() == 0,
            "diagnosis task and parent");
        ITask task = quest.getTasks()
            .getValue(0);
        check(
            task instanceof NetworkQuestTask && task.getFactoryID()
                .equals(event.task),
            "diagnosis task factory");
        task.detect(new ParticipantInfo(player), new AbstractMap.SimpleImmutableEntry<>(event.quest, quest));
        check(!task.isComplete(owner), "manual diagnosis");
        BiConsumer<MTEIndustrialController, UUID> original = event.listener;
        check(original != null, "missing diagnosis listener");
        BiConsumer<MTEIndustrialController, UUID> listener = NetworkQuestTask.listener(imported, event);
        int[] events = { 0 };
        event.listener = (controller, actor) -> {
            check(owner.equals(actor) && ++events[0] == 1, "wrong owner or duplicate recovery");
            // Exercise both denial paths and restore the actual result of the macerator test.
            NBTTagCompound progress = parent.writeProgressToNBT(new NBTTagCompound(), null);
            parent.setComplete(foreign, System.currentTimeMillis());
            listener.accept(controller, foreign);
            check(!task.isComplete(foreign), "foreign recovery");
            parent.resetUser(owner, true);
            listener.accept(controller, owner);
            check(!task.isComplete(owner), "recovery without telemetry");
            parent.readProgressFromNBT(progress, false);
            check(parent.isComplete(owner) && !parent.isComplete(foreign), "telemetry progress restore");
            listener.accept(controller, actor);
        };
        return step -> {
            if (step <= 14) check(events[0] == 0 && !task.isComplete(owner), "early recovery at " + step);
            if (step != 18) return;
            event.listener = original;
            check(events[0] == 1 && task.isComplete(owner) && !task.isComplete(foreign), "missing recovery");
            quest.update(player);
            check(quest.isComplete(owner) && !quest.isComplete(foreign), "diagnosis quest update");
            check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world database");
            System.out
                .println("GTIE PASS: BQ network.diagnose hidden split, cable replacement, owner and fresh sample");
        };
    }

    ExpansionSmoke beginExpansion(FakePlayer player, FakePlayer stranger, BaseMetaTileEntity controller) {
        return new ExpansionSmoke(player, stranger, controller, imported, worldQuests);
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
