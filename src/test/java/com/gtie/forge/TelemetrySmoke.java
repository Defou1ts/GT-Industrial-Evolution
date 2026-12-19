package com.gtie.forge;

import java.util.AbstractMap;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;

import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.tasks.ITask;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.questing.QuestDatabase;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;

/** Observe a real MV macerator through the owner's server container in either BQ fixture. */
final class TelemetrySmoke {

    static final boolean STALL = Boolean.getBoolean("gtie.questStall");
    // 80 paid ticks before the failed debit, 100 retry ticks, then 12 ticks at zero progress.
    private static final int RETRY = STALL ? 80 + 1 + 100 + 12 : 0;
    private static final int LOST_EU = STALL ? 1280 : 0;
    private static final int TIMEOUT = 340 + RETRY;
    private final long[] pageNanos = new long[TIMEOUT / TerminalSession.INTERVAL];
    private int pages;
    private final FakePlayer player;
    private final UUID owner, foreign;
    private final BaseMetaTileEntity tile;
    private final MTEBasicMachine machine;
    private final TerminalSmoke terminal;
    private final ForgeDirection face;
    private final Map<UUID, IQuest> worldQuests;
    private final IQuest quest;
    private final ITask task;
    private final BiConsumer<MTEIndustrialController, UUID> original;
    private int ticks, start, duration, eut, supplied, activePages, events;
    private int prechargePages, stalledPages, resumedPages;
    private boolean output;
    private long creditedAt;
    private byte[] request;

    static TelemetrySmoke live(FakePlayer player, FakePlayer stranger, TerminalTile endpoint, BaseMetaTileEntity tile) {
        // Use only the registered listener and the prerequisites earned in this world.
        IQuest liveQuest = QuestDatabase.INSTANCE.get(NetworkMilestone.TELEMETRY.quest);
        check(liveQuest.isUnlocked(player.getUniqueID()) && liveQuest.canSubmit(player), "live prerequisites");
        liveQuest.detect(player);
        return new TelemetrySmoke(player, stranger, endpoint, tile, ForgeDirection.DOWN, liveQuest, null);
    }

    private TelemetrySmoke(FakePlayer player, FakePlayer stranger, TerminalTile endpoint, BaseMetaTileEntity tile,
        ForgeDirection face, IQuest quest, Map<UUID, IQuest> worldQuests) {
        this.player = player;
        owner = player.getUniqueID();
        foreign = stranger.getUniqueID();
        this.tile = tile;
        machine = (MTEBasicMachine) tile.getMetaTileEntity();
        check(machine.getRecipeMap() == RecipeMaps.maceratorRecipes && tile.getStoredEU() == 0, "fresh macerator");
        terminal = new TerminalSmoke(player, stranger, endpoint);
        this.face = face;
        this.worldQuests = worldQuests;

        NetworkMilestone event = NetworkMilestone.TELEMETRY;
        this.quest = quest;
        check(
            quest.getRequirements()
                .equals(event.parents)
                && quest.getTasks()
                    .size() == 1
                && quest.getRewards()
                    .size() == 0,
            "task and parents");
        task = quest.getTasks()
            .getValue(0);
        check(task instanceof NetworkQuestTask && event.task.equals(task.getFactoryID()), "task factory");
        check(!task.isComplete(owner) && !quest.isComplete(owner) && !task.isComplete(foreign), "premature credit");
        original = event.listener;
        check(original != null, "missing listener");
    }

    TelemetrySmoke(FakePlayer player, FakePlayer stranger, TerminalTile endpoint, BaseMetaTileEntity tile,
        QuestDatabase imported, Map<UUID, IQuest> worldQuests) {
        this(
            player,
            stranger,
            endpoint,
            tile,
            ForgeDirection.WEST,
            imported.get(NetworkMilestone.TELEMETRY.quest),
            worldQuests);
        check(imported != QuestDatabase.INSTANCE && worldQuests != null, "expected detached import");
        NetworkMilestone event = NetworkMilestone.TELEMETRY;
        for (UUID id : event.parents) {
            IQuest parent = imported.get(id);
            if (!parent.isComplete(owner)) parent.setComplete(owner, System.currentTimeMillis());
            parent.setComplete(foreign, System.currentTimeMillis());
        }
        task.detect(new ParticipantInfo(player), new AbstractMap.SimpleImmutableEntry<>(event.quest, quest));
        check(!task.isComplete(owner), "manual detection");
        BiConsumer<MTEIndustrialController, UUID> listener = NetworkQuestTask.listener(imported, event);
        event.listener = (controller, actor) -> {
            check(owner.equals(actor) && output && activePages >= 2 && ++events == 1, "early or duplicate event");
            listener.accept(controller, foreign);
            check(!task.isComplete(foreign), "foreign claim");
            for (UUID id : event.parents) {
                IQuest parent = imported.get(id);
                parent.resetUser(foreign, true); // Discard synthetic prerequisites before testing connection recovery.
                parent.resetUser(owner, true);
                listener.accept(controller, owner);
                check(!task.isComplete(owner), "missing prerequisite " + id);
                parent.setComplete(owner, System.currentTimeMillis());
            }
            listener.accept(controller, actor);
        };
    }

    boolean tick() {
        check(++ticks <= TIMEOUT, "recipe timeout");
        if (ticks == 17) tile.setInventorySlotContents(machine.getInputSlot(), new ItemStack(Blocks.quartz_block));
        if (machine.mMaxProgresstime > 0 && start == 0) {
            start = ticks;
            duration = machine.mMaxProgresstime;
            eut = machine.mEUt;
        }
        ItemStack result = tile.getStackInSlot(machine.getOutputSlot());
        if (!output && result != null) {
            check(
                ItemStack
                    .areItemStacksEqual(result, GTOreDictUnificator.get(OrePrefixes.dust, Materials.NetherQuartz, 4)),
                "quartz dust");
            check(
                tile.getStackInSlot(machine.getInputSlot()) == null && duration > 0
                    && ticks - start == duration + RETRY
                    && eut > 0
                    && supplied - tile.getStoredEU() == (long) duration * eut + LOST_EU,
                "consumption");
            output = true;
        }
        if (ticks % TerminalSession.INTERVAL == 0 && observe()) return true;
        // Pause before GT's recipe check with seven MV packets, then top up and trigger a recheck.
        if (STALL && ticks >= 8 && ticks < 30) return false;
        if (STALL && ticks == 30) tile.disableWorking();
        if (STALL && ticks == 32) tile.enableWorking();
        boolean refill = !STALL || supplied < LOST_EU || (start > 0 && ticks - start >= RETRY);
        if (!output && refill && tile.getStoredEU() + 128 <= tile.getEUCapacity()) {
            check(tile.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1, "MV energy");
            supplied += 128;
        }
        return false;
    }

    private boolean observe() {
        long before = System.nanoTime();
        TerminalProtocol data = terminal.page(player, request);
        pageNanos[pages++] = System.nanoTime() - before;
        check(data != null, "missing page");
        if (request != null && data.sequence == 1) {
            check(data.page.total == 0 && !task.isComplete(owner) && !output, "hidden running machine");
            request = data.request(TerminalQuery.ALL);
            return false;
        }
        if (request != null) {
            check(data.sequence == 2 && !output, "restored view");
            request = null;
        }
        check(data.page.total == 1, "visible machine");
        Row row = data.page.rows.get(0);
        check(
            row.x == tile.xCoord && row.y == tile.yCoord
                && row.z == tile.zCoord
                && row.face == face.ordinal()
                && row.hasReading()
                && row.stored == tile.getStoredEU()
                && row.capacity == tile.getEUCapacity(),
            "position, state and EU");
        if (row.recipeCheckEU > 0) {
            check(
                STALL && row.state == State.IDLE
                    && !row.energyStall
                    && row.stored == 896
                    && row.recipeCheckEU == 1024
                    && start == 0
                    && !task.isComplete(owner),
                "recipe check before starting");
            prechargePages++;
        }
        if (row.energyStall) {
            check(STALL && row.state == State.IDLE && row.stored == 0 && !output && resumedPages == 0, "EU pause");
            stalledPages++;
        }
        if (STALL && start > 0 && ticks - start > 181 && ticks - start <= RETRY) {
            check(machine.mProgresstime == 0 && row.energyStall, "waiting for EU after retry countdown");
        }
        if (row.state == State.ACTIVE && stalledPages > 0) resumedPages++;
        if (row.state == State.ACTIVE && ++activePages == 1) {
            check(duration > 0 && !output, "active recipe");
            request = data.request(TerminalQuery.of("", State.IDLE));
        }
        if (!output || row.state != State.IDLE) {
            check(!task.isComplete(owner), "early credit");
            return false;
        }
        check(activePages >= 2 && task.isComplete(owner) && !task.isComplete(foreign), "owner credit");
        if (STALL) check(
            prechargePages >= 2 && stalledPages >= 2 && resumedPages >= 2,
            "missing precharge, EU pause or restart");
        if (worldQuests == null) {
            check(
                NetworkMilestone.TELEMETRY.listener == original
                    && quest == QuestDatabase.INSTANCE.get(NetworkMilestone.TELEMETRY.quest),
                "live listener and quest");
        } else check(events == 1, "detached event count");
        if (creditedAt == 0) {
            check(!quest.isComplete(owner) && quest.canSubmit(player), "pending quest update");
            quest.update(player);
            check(quest.isComplete(owner) && !quest.isComplete(foreign), "quest update");
            creditedAt = quest.getCompletionInfo(owner)
                .getLong("timestamp");
            check(creditedAt > 0, "completion time");
            return false;
        }
        check(
            quest.getCompletionInfo(owner)
                .getLong("timestamp") == creditedAt && !quest.canSubmit(player),
            "duplicate completion");
        if (worldQuests != null) {
            NetworkMilestone.TELEMETRY.listener = original;
            check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world database");
        }
        player.openContainer = player.inventoryContainer;
        if (STALL) System.out.println(
            "GTIE PASS: " + stalledPages
                + " paused pages without credit, "
                + resumedPages
                + " resumed, one BQ completion after output");
        Arrays.sort(pageNanos, 0, pages);
        System.out.println(
            "GTIE terminal send and decode nanos, pages " + pages
                + ", median "
                + pageNanos[pages / 2]
                + ", p95 "
                + pageNanos[(pages * 95 - 1) / 100]);
        System.out.println(
            "GTIE PASS: BQ network.telemetry ACTIVE -> IDLE, owner, filter, " + eut
                + " EU/t for "
                + duration
                + " ticks");
        return true;
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE telemetry smoke: " + reason);
    }
}
