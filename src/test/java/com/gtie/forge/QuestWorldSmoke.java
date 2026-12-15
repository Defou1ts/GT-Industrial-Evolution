package com.gtie.forge;

import static com.gtie.forge.NetworkMilestone.CONNECT;
import static com.gtie.forge.NetworkMilestone.DIAGNOSE;
import static com.gtie.forge.NetworkMilestone.EXPAND;
import static com.gtie.forge.NetworkMilestone.POWER;
import static com.gtie.forge.NetworkMilestone.TELEMETRY;
import static com.gtie.forge.QuestChapter.LINE;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;

import com.gtie.domain.IndustrialNetwork.Kind;
import com.mojang.authlib.GameProfile;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.questing.IQuestLineEntry;
import betterquesting.api2.cache.QuestCache;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.storage.QuestSettings;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Test-only live BQ progression across dedicated launches. Never load pack defaults. */
final class QuestWorldSmoke {

    static final UUID TRANSCEIVER = UUID.fromString("8a43c3eb-ca87-5498-8af9-2450ae862d23");
    static final UUID TOOL = UUID.fromString("b85aaa8b-c25c-569d-9c50-5eb7ebf5347a");
    static final UUID PROCESSOR = UUID.fromString("17d06940-e48e-5ca9-a98a-981a2fd8726d");
    static final UUID CONTROLLER = UUID.fromString("a42d25ad-ebd5-53e8-8609-29fb00307d35");
    static final UUID COVER = UUID.fromString("30087614-1369-5d05-b48d-b27fc7e1f147");
    static final UUID CABLE = UUID.fromString("a85e73b3-fc02-5f8f-8c1f-8d515f695a8e");
    private static final UUID TERMINAL = UUID.fromString("233390d5-d4fa-5c84-ab8d-7a9416cef1f8");
    static final List<UUID> SAVED = Arrays.asList(TRANSCEIVER, TOOL, PROCESSOR, CONTROLLER, POWER.quest, COVER, CABLE);

    private final QuestDatabase quests = QuestDatabase.INSTANCE;
    private final QuestLineDatabase lines = QuestLineDatabase.INSTANCE;
    private final FakePlayer player;
    private final UUID owner;
    private final boolean populated = Boolean.getBoolean("gtie.populated");
    private final UUID foreign = populated ? PopulatedQuestSmoke.OTHER : new UUID(4, 7);
    private final boolean testRepair = Boolean.getBoolean("gtie.questRepair");
    private final boolean testExpansion = Boolean.getBoolean("gtie.questExpand");
    private TelemetrySmoke telemetry;
    private ExpansionSmoke expansion;
    private TerminalTile terminal;
    private FakePlayer stranger;
    RepairSmoke repair;
    private long diagnosisTime;
    private QuestChapter retry;
    private final QuestPartySmoke party;
    private final QuestInviteSmoke invite;
    private final QuestReceiptSmoke receipt;
    private final boolean restore;

    QuestWorldSmoke(FakePlayer player, String mode, String staging) {
        this.player = player;
        restore = !"save".equals(mode);
        owner = player.getUniqueID();
        check(owner.equals(QuestingAPI.getQuestingUUID(player)), "player identity");
        check(
            QuestingAPI.getAPI(ApiReference.QUEST_DB) == quests && QuestingAPI.getAPI(ApiReference.LINE_DB) == lines,
            "live registries");
        check(!QuestSettings.INSTANCE.getProperty(NativeProps.EDIT_MODE), "edit mode");
        check(restore == (staging == null), "restore must not see staged files");
        if (populated) PopulatedQuestSmoke.verify(owner);
        if (!restore) install(new File(staging));
        invite = Boolean.getBoolean("gtie.questInvite") ? new QuestInviteSmoke(player, restore) : null;
        receipt = Boolean.getBoolean("gtie.questReceipt") ? new QuestReceiptSmoke(player, restore) : null;
        checkLine();
        if (Boolean.getBoolean("gtie.questParty")) {
            party = new QuestPartySmoke(player, restore);
            return;
        }
        party = null;
        if ("quest-verify".equals(mode)) {
            checkTelemetry(testRepair, testExpansion);
            if (testExpansion) {
                System.out.println("GTIE PASS: BQ world reloaded twelve owner completions");
            } else {
                System.out.println(
                    "GTIE PASS: BQ world reloaded " + (testRepair ? "eleven owner completions, expansion unlocked"
                        : "ten owner completions, diagnosis unlocked"));
            }
            return;
        }
        checkProgress(restore);
        // Forge fake players never join the world, so register the cache used by the BQ Detect action.
        String cache = QuestCache.LOC_QUEST_CACHE.toString();
        if (player.getExtendedProperties(cache) == null) player.registerExtendedProperties(cache, new QuestCache());
        System.out.println(
            "GTIE PASS: BQ world " + (restore ? "reloaded seven completions" : "fresh line")
                + ", twelve quests and fifteen links");
    }

    private void install(File staging) {
        if (populated) {
            check(quests.size() == 2 && lines.size() == 2, "unexpected seed content");
            retry = new QuestChapter(staging);
            PopulatedQuestSmoke.checkConflicts(retry);
        } else {
            check(quests.isEmpty() && lines.isEmpty(), "refuse nonempty world database");
        }
        QuestChapter chapter = new QuestChapter(staging);
        long start = System.nanoTime();
        check(chapter.appendTo(quests, lines) == QuestChapter.Result.ADDED, "could not append chapter");
        System.out.println("GTIE BQ world append nanos " + (System.nanoTime() - start));
        SaveLoadHandler.INSTANCE.markDirty();
    }

    private void checkLine() {
        int previous = populated ? 2 : 0;
        IQuestLine line = lines.get(LINE);
        check(
            quests.size() == previous + 12 + (invite == null && receipt == null ? 0 : 1) && lines.size() == previous + 1
                && line != null
                && lines.getOrderIndex(LINE) == previous,
            "line count and order");
        check(
            "Eyes of Industry".equals(line.getUnlocalisedName()) && "LV–MV".equals(line.getUnlocalisedDescription()),
            "line properties");
        check(
            line.size() == 12 && quests.keySet()
                .containsAll(line.keySet()),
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
                line.keySet()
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
        checkProgress(saved ? SAVED : Collections.emptyList());
    }

    private void checkProgress(List<UUID> completed) {
        if (populated) PopulatedQuestSmoke.verify(owner);
        for (UUID id : lines.get(LINE)
            .keySet()) {
            IQuest q = quests.get(id);
            boolean done = completed.contains(id);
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
                .isUnlocked(owner) == completed.contains(CABLE)
                && !quests.get(CONNECT.quest)
                    .isUnlocked(foreign),
            "connection unlock");
    }

    private void checkTelemetry(boolean repaired, boolean expanded) {
        List<UUID> completed = new ArrayList<>(SAVED);
        completed.addAll(TELEMETRY.parents);
        completed.add(TELEMETRY.quest);
        if (repaired) completed.add(DIAGNOSE.quest);
        if (expanded) completed.add(EXPAND.quest);
        checkProgress(completed);
        check(
            quests.get(DIAGNOSE.quest)
                .isUnlocked(owner)
                && !quests.get(DIAGNOSE.quest)
                    .isUnlocked(foreign)
                && quests.get(EXPAND.quest)
                    .isUnlocked(owner) == repaired
                && !quests.get(EXPAND.quest)
                    .isUnlocked(foreign),
            "diagnosis gate");
    }

    boolean observeTelemetry(int step, BaseMetaTileEntity controller, BaseMetaTileEntity macerator) {
        if (!Boolean.getBoolean("gtie.questTelemetry")) return true;
        if (expansion != null) {
            if (!expansion.tick()) return false;
            checkTelemetry(true, true);
            check(
                quests.get(DIAGNOSE.quest)
                    .getCompletionInfo(owner)
                    .getLong("timestamp") == diagnosisTime,
                "diagnosis changed during expansion");
            System.out.println("GTIE PASS: BQ world eight MV machines, nine covers, twelve owner completions");
            return true;
        }
        if (repair != null) {
            if (!observeRepair()) return false;
            if (!testExpansion) return true;
            expansion = ExpansionSmoke.live(player, stranger, controller);
            return false;
        }
        if (step == 1) {
            WorldServer world = (WorldServer) controller.getWorld();
            terminal = (TerminalTile) NetworkTile
                .loadedAt(world, controller.xCoord - 1, controller.yCoord, controller.zCoord, Kind.TERMINAL);
            check(terminal != null, "restored terminal");
            stranger = new FakePlayer(world, new GameProfile(foreign, "GTIE-Other"));
            player.setPosition(terminal.xCoord + 0.5, terminal.yCoord + 1, terminal.zCoord + 0.5);
            stranger.setPosition(player.posX, player.posY, player.posZ);
            telemetry = TelemetrySmoke.live(player, stranger, terminal, macerator);
        }
        if (!telemetry.tick()) return false;
        checkTelemetry(false, false);
        System.out.println("GTIE PASS: BQ world observed recipe, ten owner completions, diagnosis unlocked");
        if (testRepair) {
            quests.get(DIAGNOSE.quest)
                .detect(player);
            checkTelemetry(false, false);
            repair = new RepairSmoke(player, stranger, terminal, controller, macerator);
            return false;
        }
        return true;
    }

    private boolean observeRepair() {
        boolean finished = repair.tick();
        IQuest quest = quests.get(DIAGNOSE.quest);
        boolean recovered = repair.recovered();
        check(
            quest.getTasks()
                .getValue(0)
                .isComplete(owner) == recovered
                && !quest.getTasks()
                    .getValue(0)
                    .isComplete(foreign),
            "diagnosis must match the fresh owner reading");
        if (!recovered) {
            check(!quest.isComplete(owner) && !finished, "early diagnosis");
            return false;
        }
        if (diagnosisTime == 0) {
            complete(DIAGNOSE.quest);
            diagnosisTime = quest.getCompletionInfo(owner)
                .getLong("timestamp");
            check(diagnosisTime > 0, "diagnosis timestamp");
        }
        check(
            quest.getCompletionInfo(owner)
                .getLong("timestamp") == diagnosisTime,
            "repeated diagnosis");
        if (!finished) return false;
        checkTelemetry(true, false);
        System.out.println(
            "GTIE PASS: BQ world hidden split ignored, replacement and fresh reading, eleven owner completions");
        return true;
    }

    void tick(int step, MTEIndustrialController machine) {
        if (party != null) {
            party.tick(step, machine);
            return;
        }
        if (invite != null) invite.tick(step, machine);
        if (receipt != null) receipt.tick(step, machine);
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
                if (populated) {
                    PopulatedQuestSmoke.verify(owner);
                    System.out.println("GTIE PASS: BQ existing both original lines and players after restart");
                }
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
            if (populated) {
                IQuest power = quests.get(POWER.quest);
                IQuestLine line = lines.get(LINE);
                check(retry.appendTo(quests, lines) == QuestChapter.Result.UNCHANGED, "repeat import");
                check(quests.get(POWER.quest) == power && lines.get(LINE) == line, "retry replaced objects");
                checkLine();
                checkProgress(true);
                System.out.println("GTIE PASS: BQ existing repeat import retained order and progress");
            }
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
