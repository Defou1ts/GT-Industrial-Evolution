package com.gtie.forge;

import java.util.AbstractMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;

import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.tasks.ITask;
import betterquesting.api2.utils.ParticipantInfo;
import betterquesting.questing.QuestDatabase;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Extend the repaired network with a branch in the already loaded controller chunk. */
final class ExpansionSmoke {

    private final FakePlayer player, stranger;
    private final UUID owner, foreign;
    private final BaseMetaTileEntity controller;
    private final MTEIndustrialController root;
    private final World world;
    private final BaseMetaTileEntity[] hosts = new BaseMetaTileEntity[7];
    private final Map<UUID, IQuest> worldQuests;
    private final IQuest quest, parent;
    private final ITask task;
    private final BiConsumer<MTEIndustrialController, UUID> original;
    private final boolean live;
    private final int branchLength;
    private NBTTagCompound progress;
    private long creditedAt;
    private int step;
    private ToolSmoke.Tester inspector;

    static ExpansionSmoke live(FakePlayer player, FakePlayer stranger, BaseMetaTileEntity controller) {
        return new ExpansionSmoke(player, stranger, controller, QuestDatabase.INSTANCE, null);
    }

    ExpansionSmoke(FakePlayer player, FakePlayer stranger, BaseMetaTileEntity controller, QuestDatabase imported,
        Map<UUID, IQuest> worldQuests) {
        this.player = player;
        this.stranger = stranger;
        owner = player.getUniqueID();
        foreign = stranger.getUniqueID();
        this.controller = controller;
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        world = controller.getWorld();
        this.worldQuests = worldQuests;
        live = imported == QuestDatabase.INSTANCE;
        check(live == (worldQuests == null), "unexpected database mode");
        // The restored world already has the repaired cable above the controller. Never replace or remove it.
        branchLength = live ? 7 : 8;
        NetworkMilestone event = NetworkMilestone.EXPAND;
        quest = imported.get(event.quest);
        parent = imported.get(NetworkMilestone.DIAGNOSE.quest);
        check(parent.isComplete(owner) && !parent.isComplete(foreign), "diagnosis prerequisite");
        check(
            quest.getRequirements()
                .equals(event.parents)
                && quest.getTasks()
                    .size() == 1
                && quest.getRewards()
                    .size() == 0,
            "expansion fragment");
        task = quest.getTasks()
            .getValue(0);
        check(
            task instanceof NetworkQuestTask && event.task.equals(task.getFactoryID())
                && !event.task.equals(NetworkMilestone.CONNECT.task),
            "distinct expansion task");
        original = event.listener;
        check(original != null, "missing listener");
        if (live) {
            check(quest.isUnlocked(owner) && quest.canSubmit(player), "live prerequisites");
            quest.detect(player);
        } else {
            task.detect(new ParticipantInfo(player), new AbstractMap.SimpleImmutableEntry<>(event.quest, quest));
            event.listener = NetworkQuestTask.listener(imported, event);
        }
        check(!task.isComplete(owner) && !task.isComplete(foreign), "manual detection");
    }

    boolean tick() {
        step++;
        if (step <= branchLength) {
            Pos cable = cable(step);
            place(new ItemStack(GtieMod.dataCable), cable);
            check(root.bindCable(owner, cable), "bind branch");
            if (step <= 7) {
                Pos pos = hostPosition(step);
                place(ItemList.Machine_MV_Macerator.get(1), pos);
                hosts[step - 1] = (BaseMetaTileEntity) world.getTileEntity(pos.x, pos.y, pos.z);
            }
        }
        // Give each GT host time to initialize. Connect six machines, then a second face of the first.
        if (step >= 26 && step <= 31) install(hosts[step - 26], ForgeDirection.DOWN);
        if (step == 32) install(hosts[0], ForgeDirection.SOUTH);
        if (step == 40) {
            checkTerminal(7);
            ToolSmoke.checkReporting(controller, player.getGameProfile(), 7);
            check(!root.hasExpandedNetwork(owner) && !task.isComplete(owner), "duplicate face");
            if (!live) {
                progress = parent.writeProgressToNBT(new NBTTagCompound(), null);
                parent.resetUser(owner, true);
            }
            install(hosts[6], ForgeDirection.DOWN);
            check(!root.hasExpandedNetwork(owner) && !task.isComplete(owner), "unsampled eighth machine");
        }
        if (live) return tickLive();
        if (step <= 48) check(!task.isComplete(owner), "premature expansion");
        switch (step) {
            case 48:
                checkTerminal(8);
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 8);
                check(!task.isComplete(owner), "diagnostic credited locked task");
                check(root.hasExpandedNetwork(owner), "eight fresh readings while locked");
                parent.setComplete(foreign, System.currentTimeMillis());
                NetworkMilestone.EXPAND.listener.accept(root, foreign);
                check(!task.isComplete(foreign), "foreign owner");
                parent.readProgressFromNBT(progress, false);
                check(parent.isComplete(owner) && !parent.isComplete(foreign), "restore diagnosis");
                // Change ownership between polls while the cache still contains nine valid EU readings.
                hosts[6].setOwnerUuid(foreign);
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 7);
                NetworkMilestone.EXPAND.listener.accept(root, owner);
                check(!task.isComplete(owner), "cached foreign host");
                hosts[6].setOwnerUuid(owner);
                break;
            case 53:
                check(task.isComplete(owner), "live expansion");
                task.resetUser(owner);
                check(root.unbindCable(owner, cable(7)), "split the last machine");
                break;
            case 61:
                Pos gap = cable(7);
                Pos host = hostPosition(7);
                for (Pos denied : new Pos[] { gap, cable(6) }) {
                    ToolSmoke.checkMissing(
                        ToolSmoke.diagnose(controller, player.getGameProfile(), 7, denied),
                        host,
                        ForgeDirection.DOWN,
                        "disconnected",
                        null);
                }
                ToolSmoke.checkMissing(
                    ToolSmoke.diagnose(controller, player.getGameProfile(), 7, null),
                    host,
                    ForgeDirection.DOWN,
                    "disconnected",
                    gap);
                hosts[6].setOwnerUuid(foreign);
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 7);
                hosts[6].setOwnerUuid(owner);
                check(!root.hasExpandedNetwork(owner) && !task.isComplete(owner), "split credited");
                controller.disableWorking();
                break;
            case 64:
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 0);
                check(!task.isComplete(owner), "disabled split credited");
                controller.enableWorking();
                break;
            case 71:
                checkResumedRepair();
                check(root.bindCable(owner, cable(7)), "restore branch");
                controller.disableWorking();
                break;
            case 74:
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 0);
                check(!task.isComplete(owner) && !root.hasExpandedNetwork(owner), "unpowered expansion");
                System.out.println("GTIE PASS: reporting machines 7/8, 8/8, foreign or split 7/8, disabled 0/8");
                controller.enableWorking();
                break;
            case 84:
                ToolSmoke.checkReporting(controller, player.getGameProfile(), 8);
                System.out.println("GTIE PASS: MK I 7/8 split, changed owner hidden, 8/8 repair cleared hint");
                NetworkMilestone.EXPAND.listener = original;
                check(task.isComplete(owner) && !task.isComplete(foreign), "powered recovery");
                check(
                    task.writeProgressToNBT(new NBTTagCompound(), null)
                        .getTagList("completeUsers", 8)
                        .tagCount() == 1,
                    "duplicate credit");
                quest.update(player);
                check(quest.isComplete(owner) && !quest.isComplete(foreign), "personal quest completion");
                check(worldQuests.equals(QuestDatabase.INSTANCE), "changed world database");
                check(root.unbindCable(owner, cable(6)), "split the last two machines");
                break;
            case 92:
                inspector = new ToolSmoke.Tester((WorldServer) world, player.getGameProfile());
                checkNext(6, null);
                break;
            case 96:
                ToolSmoke.checkMissing(
                    ToolSmoke.diagnose(controller, player.getGameProfile(), 6, null),
                    hostPosition(6),
                    ForgeDirection.DOWN,
                    "disconnected",
                    cable(6));
                checkNext(7, null);
                break;
            case 100:
                checkNext(6, null);
                break;
            case 104:
                checkNext(6, hostPosition(7));
                break;
            case 108:
                checkNext(7, null);
                check(root.bindCable(owner, cable(6)), "reconnect the last two machines");
                break;
            case 120:
                ToolSmoke.checkNoMissing(ToolSmoke.diagnose(controller, inspector, 8, null));
                check(task.isComplete(owner) && !task.isComplete(foreign), "changed completion after repair");
                System.out.println("GTIE PASS: MK I cycle 6 7 6, protected 7 skipped, access restored, recovered 8/8");
                removeBranch();
                System.out.println("GTIE PASS: BQ network.expand eight MV hosts, nine covers, split, owner and power");
                return true;
            default:
                break;
        }
        return false;
    }

    private Pos hostPosition(int index) {
        Pos p = cable(index);
        return new Pos(p.dimension, p.x, p.y + 1, p.z);
    }

    private void checkNext(int index, Pos denied) {
        ToolSmoke.checkMissing(
            ToolSmoke.diagnose(controller, inspector, 6, denied),
            hostPosition(index),
            ForgeDirection.DOWN,
            "disconnected",
            cable(6));
    }

    private void checkResumedRepair() {
        Pos gap = cable(7);
        Pos host = hostPosition(7);
        check(root.inspectSensor(owner, host, ForgeDirection.DOWN).removedCable == null, "old cut after outage");
        ToolSmoke.checkMissing(
            ToolSmoke.diagnose(controller, player.getGameProfile(), 7, cable(6)),
            host,
            ForgeDirection.DOWN,
            "disconnected",
            null);
        ToolSmoke.checkMissing(
            ToolSmoke.diagnose(controller, player.getGameProfile(), 7, null),
            host,
            ForgeDirection.DOWN,
            "disconnected",
            gap);
        check(world.setBlockToAir(gap.x, gap.y, gap.z), "remove loose cable");
        ToolSmoke.checkMissing(
            ToolSmoke.diagnose(controller, player.getGameProfile(), 7, null),
            host,
            ForgeDirection.DOWN,
            "disconnected",
            null);
        place(new ItemStack(GtieMod.dataCable), gap);
        check(!task.isComplete(owner) && !root.hasExpandedNetwork(owner), "diagnosis after outage gave credit");
        System.out
            .println("GTIE PASS: MK I after power loss located loose cable, no guess in air or without feed access");
    }

    private boolean tickLive() {
        check(NetworkMilestone.EXPAND.listener == original, "changed live listener");
        check(!task.isComplete(foreign) && !quest.isComplete(foreign), "foreign expansion");
        if (step <= 48) {
            boolean ready = step > 40 && root.hasExpandedNetwork(owner);
            check(task.isComplete(owner) == ready && !quest.isComplete(owner), "expansion evidence");
        }
        if (step == 48) {
            checkTerminal(8);
            check(task.isComplete(owner) && quest.canSubmit(player), "missing live expansion");
            quest.update(player);
            check(quest.isComplete(owner), "expansion update");
            creditedAt = quest.getCompletionInfo(owner)
                .getLong("timestamp");
            check(creditedAt > 0, "expansion timestamp");
        }
        if (step < 52) return false;
        check(
            quest.getCompletionInfo(owner)
                .getLong("timestamp") == creditedAt && !quest.canSubmit(player),
            "repeated expansion");
        if (step == 52) removeBranch();
        // The original sensor needs a new poll after branch removal before controller teardown.
        return step == 53;
    }

    private void removeBranch() {
        // setBlockToAir skips GT's getDrops hook. Detach each cover before removing its host.
        check(hosts[0].detachCover(ForgeDirection.SOUTH) != null, "remove extra cover");
        for (BaseMetaTileEntity host : hosts) {
            check(host.detachCover(ForgeDirection.DOWN) != null, "remove cover");
            check(world.setBlockToAir(host.xCoord, host.yCoord, host.zCoord), "remove host");
        }
        for (int i = branchLength; i > 0; i--) {
            Pos p = cable(i);
            check(world.setBlockToAir(p.x, p.y, p.z), "remove branch");
        }
        check(
            terminal().network()
                .sensorCount() == 1,
            "restore original sensor count");
    }

    private Pos cable(int index) {
        // The eighth cable above the controller touches the south face of the first new machine.
        return new Pos(
            world.provider.dimensionId,
            controller.xCoord,
            controller.yCoord + (index == 8 ? 1 : 0),
            controller.zCoord - (index == 8 ? 0 : index));
    }

    private void place(ItemStack stack, Pos p) {
        check(
            world.blockExists(p.x, p.y, p.z) && world.isAirBlock(p.x, p.y, p.z)
                && ((ItemBlock) stack.getItem())
                    .placeBlockAt(stack, player, world, p.x, p.y, p.z, 1, 0.5F, 0.5F, 0.5F, 0),
            "placement in loaded chunk");
    }

    private void install(BaseMetaTileEntity host, ForgeDirection side) {
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
        check(placer.isCoverPlaceable(side, item, host), "cover face");
        placer.placeCover(player, item, host, side);
        Pos p = new Pos(world.provider.dimensionId, host.xCoord, host.yCoord, host.zCoord);
        check(root.bindSensor(owner, p, side) == BindResult.BOUND, "bind sensor");
    }

    private TerminalTile terminal() {
        return (TerminalTile) NetworkTile
            .loadedAt(world, controller.xCoord - 1, controller.yCoord, controller.zCoord, Kind.TERMINAL);
    }

    private void checkTerminal(int count) {
        TerminalProtocol data = new TerminalSmoke(player, stranger, terminal()).page(player, null);
        player.openContainer = player.inventoryContainer;
        check(data != null && data.page.total == count + 1, "terminal sensor count");
        Set<Pos> positions = new HashSet<>();
        for (Row row : data.page.rows) {
            check(row.hasReading(), "terminal EU");
            positions.add(new Pos(world.provider.dimensionId, row.x, row.y, row.z));
        }
        check(positions.size() == count, "terminal host count");
    }

    private void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE expansion step " + step + ": " + reason);
    }
}
