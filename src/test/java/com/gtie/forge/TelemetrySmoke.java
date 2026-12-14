package com.gtie.forge;

import java.util.AbstractMap;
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

/** Observe a real MV macerator through the owner's server container and the detached BQ import. */
final class TelemetrySmoke {

    private final FakePlayer player;
    private final UUID owner, foreign;
    private final BaseMetaTileEntity tile;
    private final MTEBasicMachine machine;
    private final TerminalSmoke terminal;
    private final Map<UUID, IQuest> worldQuests;
    private final IQuest quest;
    private final ITask task;
    private final BiConsumer<MTEIndustrialController, UUID> original;
    private int ticks, start, duration, eut, supplied, activePages, events;
    private boolean output, credited;
    private byte[] request;

    TelemetrySmoke(FakePlayer player, FakePlayer stranger, TerminalTile endpoint, BaseMetaTileEntity tile,
        QuestDatabase imported, Map<UUID, IQuest> worldQuests) {
        this.player = player;
        owner = player.getUniqueID();
        foreign = stranger.getUniqueID();
        this.tile = tile;
        machine = (MTEBasicMachine) tile.getMetaTileEntity();
        check(machine.getRecipeMap() == RecipeMaps.maceratorRecipes && tile.getStoredEU() == 0, "fresh macerator");
        terminal = new TerminalSmoke(player, stranger, endpoint);
        this.worldQuests = worldQuests;

        NetworkMilestone event = NetworkMilestone.TELEMETRY;
        quest = imported.get(event.quest);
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
        for (UUID id : event.parents) {
            IQuest parent = imported.get(id);
            if (!parent.isComplete(owner)) parent.setComplete(owner, System.currentTimeMillis());
            parent.setComplete(foreign, System.currentTimeMillis());
        }
        task.detect(new ParticipantInfo(player), new AbstractMap.SimpleImmutableEntry<>(event.quest, quest));
        check(!task.isComplete(owner), "manual detection");
        original = event.listener;
        check(original != null, "missing listener");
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
        check(++ticks <= 340, "recipe timeout");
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
                    && ticks - start == duration
                    && eut > 0
                    && supplied - tile.getStoredEU() == (long) duration * eut,
                "consumption");
            output = true;
        }
        if (ticks % TerminalSession.INTERVAL == 0 && observe()) return true;
        if (!output && tile.getStoredEU() + 128 <= tile.getEUCapacity()) {
            check(tile.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1, "MV energy");
            supplied += 128;
        }
        return false;
    }

    private boolean observe() {
        TerminalProtocol data = terminal.page(player, request);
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
                && row.face == 4
                && row.hasReading()
                && row.stored == tile.getStoredEU()
                && row.capacity == tile.getEUCapacity(),
            "position, state and EU");
        if (row.state == State.ACTIVE && ++activePages == 1) {
            check(duration > 0 && !output, "active recipe");
            request = data.request(TerminalQuery.of("", State.IDLE));
        }
        if (!output || row.state != State.IDLE) {
            check(!task.isComplete(owner), "early credit");
            return false;
        }
        check(events == 1 && task.isComplete(owner) && !task.isComplete(foreign), "owner credit");
        if (!credited) {
            credited = true;
            quest.update(player);
            check(quest.isComplete(owner) && !quest.isComplete(foreign), "quest update");
            return false;
        }
        NetworkMilestone.TELEMETRY.listener = original;
        player.openContainer = player.inventoryContainer;
        check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world database");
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
