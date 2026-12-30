package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalProtocol;

import gregtech.api.enums.Materials;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.items.IDMetaTool01;
import gregtech.common.items.MetaGeneratedTool01;

/** The server removes one live cable. Only the client may replace it and use the tool. */
final class SurvivalRepairSmoke {

    private final SurvivalQuestSmoke quests;
    private volatile boolean finishedRecipe, sawSplit;
    volatile SurvivalExpansionSmoke expansion;

    SurvivalRepairSmoke(SurvivalQuestSmoke quests) {
        this.quests = quests;
    }

    // Integrated server. The terminal is directly adjacent to the MK I, outside the interrupted branch.
    private WorldServer world;
    private TerminalTile terminal;
    private IndustrialNetwork network;
    private UUID sensor, original, replacementId;
    private Pos position;
    private Container first;
    private boolean broken, restored;
    private List<Node> repairedNodes;
    private DataCableTile replacement;

    void attach(EntityPlayerMP player, TerminalTile tile, DataCableTile cable, UUID id) {
        world = (WorldServer) player.worldObj;
        first = player.openContainer;
        terminal = tile;
        network = tile.network();
        original = cable.nodeId();
        position = network.node(original).pos;
        sensor = id;
    }

    private BaseMetaTileEntity diagnosticTarget;

    private void diagnose(EntityPlayerMP owner, BaseMetaTileEntity base, int expected) {
        diagnosticTarget = base;
        owner.addChatComponentMessage(
            expected == 0 ? ToolSmoke.diagnose(base, owner.getGameProfile(), 0, null)
                : ToolSmoke.checkReporting(base, owner.getGameProfile(), expected));
        check(diagnosticTarget == null, "missing MK I click");
    }

    boolean diagnosticClick(PlayerInteractEvent event) {
        BaseMetaTileEntity base = diagnosticTarget;
        if (base == null) return false;
        check(
            event.entityPlayer instanceof FakePlayer && network.owner()
                .equals(event.entityPlayer.getUniqueID())
                && event.entityPlayer.isSneaking()
                && event.entityPlayer.getHeldItem()
                    .getItem() == GtieMod.configurationTool
                && event.world == base.getWorld()
                && event.x == base.xCoord
                && event.y == base.yCoord
                && event.z == base.zCoord
                && event.face == ForgeDirection.UP.ordinal(),
            "unexpected diagnostic click");
        diagnosticTarget = null;
        return true;
    }

    void beforePolling() {
        if (broken && !restored) quests.checkDiagnosis(false);
    }

    boolean changingWindow() {
        return sawSplit && repairedNodes == null;
    }

    boolean disconnected(Snapshot sample) {
        if (!broken || restored || network.connected(sensor)) return false;
        check(
            terminal.connected() && network.isLoaded(sensor)
                && network.node(original) == null
                && sample != null
                && sample.state == State.DISCONNECTED
                && sample.reading == null,
            "only sensor branch disconnected");
        quests.checkDiagnosis(false);
        return true;
    }

    void afterFresh(Snapshot sample, EntityPlayerMP player, BaseMetaTileEntity controller) {
        if (!broken) {
            if (!finishedRecipe || !quests.readyToBreak()) return;
            check(
                sample.state == State.IDLE && sample.reading.storedEU == SurvivalRecipeSmoke.FINAL,
                "quartz finished before cable removal");
            DataCableTile cable = CableSmoke.cable(world, position);
            check(original.equals(cable.nodeId()) && cable.connected(), "original cable");
            checkUnsafeHarvest(player, controller, cable);
            CableSmoke.remove(world, position, cable);
            broken = true;
            check(disconnected(network.snapshot(sensor, GtieMod.TELEMETRY.tick())), "live cable removed");
            diagnose(player, controller, 0);
            quests.checkDiagnosis(false);
            System.out.println("GTIE Survival: removed live sensor cable after ten completions");
        } else if (!restored) {
            check(
                sawSplit && replacement != null
                    && replacement.connected()
                    && replacement.network() == network
                    && network.connected(sensor)
                    && sample.state == State.IDLE
                    && sample.reading.storedEU == SurvivalRecipeSmoke.FINAL,
                "fresh reading after binding replacement");
            quests.checkDiagnosis(true);
            restored = true;
            diagnose(player, controller, 1);
            System.out.println("GTIE Survival: diagnosis task on first fresh paid reading");
        } else if (SurvivalClientSmoke.EXPAND && recoveredPages >= 2 && quests.readyToExpand(player)) {
            check(repairedNodes != null, "repaired server window before expansion");
            expansion = new SurvivalExpansionSmoke(
                player,
                controller,
                terminal,
                quests,
                expected -> diagnose(player, controller, expected));
        }
    }

    // Exercise Forge's server harvest path while the owner can still see the live network.
    private void checkUnsafeHarvest(EntityPlayerMP player, BaseMetaTileEntity controller, DataCableTile cable) {
        check(player.getHeldItem() == null, "empty hand before attempted harvest");
        long stored = controller.getStoredEU();
        List<Node> members = network.boundNodes();
        Pos host = network.node(sensor).pos;
        BaseMetaTileEntity machine = (BaseMetaTileEntity) world.getTileEntity(host.x, host.y, host.z);
        for (Pos pos : new Pos[] { position, terminal.node().pos, network.controllerPosition(), host }) {
            check(!player.theItemInWorldManager.tryHarvestBlock(pos.x, pos.y, pos.z), "unsafe harvest succeeded");
        }
        ItemStack wrench = MetaGeneratedTool01.INSTANCE
            .getToolWithStats(IDMetaTool01.WRENCH.ID, 1, Materials.Steel, Materials.Steel, null);
        int slot = player.inventory.currentItem;
        player.inventory.setInventorySlotContents(slot, wrench.copy());
        try {
            check(stored > 0 && machine.getStoredEU() > 0, "charged targets");
            for (BaseMetaTileEntity tile : new BaseMetaTileEntity[] { controller, machine }) {
                check(
                    tile.getBlockType()
                        .canHarvestBlock(player, tile.getBlockMetadata()),
                    "valid wrench");
                for (int i = 0; i < 2; i++) {
                    check(
                        !player.theItemInWorldManager.tryHarvestBlock(tile.xCoord, tile.yCoord, tile.zCoord),
                        "held wrench confirmed removal");
                }
                check(ItemStack.areItemStacksEqual(wrench, player.getHeldItem()), "canceled wrench wear");
            }
        } finally {
            player.inventory.setInventorySlotContents(slot, null);
        }
        check(
            CableSmoke.cable(world, position) == cable && cable.connected()
                && terminal.connected()
                && first.canInteractWith(player)
                && world.getTileEntity(host.x, host.y, host.z) == machine
                && machine.getStoredEU() == SurvivalRecipeSmoke.FINAL
                && GtTelemetryAdapter.hasMonitoringCover(machine)
                && network.connected(sensor)
                && network.boundNodes()
                    .equals(members)
                && controller.isActive()
                && controller.getStoredEU() == stored,
            "unsafe harvest changed a live network");
        System.out.println("GTIE PASS: empty hand preserved the powered MK I, cable, terminal and covered macerator");
        System.out.println("GTIE PASS: repeated wrench attempts preserved both EU stores and all links");
    }

    void placed(DataCableTile cable, EntityPlayerMP player, BaseMetaTileEntity controller) {
        check(
            broken && sawSplit
                && !restored
                && !original.equals(cable.nodeId())
                && !cable.connected()
                && cable.network() == null
                && network.node(original) == null,
            "new unbound cable");
        quests.checkDiagnosis(false);
        replacement = cable;
        replacementId = cable.nodeId();
        diagnose(player, controller, 0);
        quests.checkDiagnosis(false);
    }

    void reopened(EntityPlayerMP player, TerminalTile tile, DataCableTile cable) {
        check(
            restored && tile == terminal
                && tile.network() == network
                && cable == replacement
                && replacementId.equals(cable.nodeId())
                && network.node(original) == null
                && player.openContainer != first,
            "repaired server terminal");
        repairedNodes = network.boundNodes();
    }

    // After Save and Quit, compare the stopped registry with the declarations from the reopened window.
    UUID verifySave(UUID owner) throws IOException {
        check(repairedNodes != null, "missing repaired declarations");
        check(!SurvivalClientSmoke.EXPAND || expansion != null, "missing expansion");
        List<Node> expected = expansion == null ? repairedNodes : expansion.declarations();
        IndustrialNetwork saved = QuestRestartSmoke.savedNetwork(owner, expected);
        for (Node node : repairedNodes) check(node.matches(saved.node(node.id)), "changed repaired member");
        check(saved.node(original) == null, "removed cable in stopped registry");
        Node cable = saved.node(replacementId);
        check(
            cable != null && cable.kind == IndustrialNetwork.Kind.CABLE && cable.pos.equals(position),
            "saved repair");
        System.out.println("GTIE PASS: " + expected.size() + " saved members with replacement cable, old UUID absent");
        return replacementId;
    }

    // Client only. Require two distinct unfiltered updates with hidden EU before closing the terminal.
    private TerminalProtocol split;
    private volatile int recoveredPages;

    void idleAfterOutput() {
        finishedRecipe = true;
    }

    boolean observeSplit(TerminalProtocol page) {
        check(finishedRecipe && !sawSplit && page.sequence == 0, "unfiltered split after recipe");
        if (split == null) split = page;
        return page != split;
    }

    void leaveSplit() {
        sawSplit = true;
    }

    void observeReopened(TerminalProtocol page) {
        check(sawSplit && page.nonce != split.nonce && page.sequence == 0, "new unfiltered terminal session");
        recoveredPages++;
    }

    void verify() {
        check(recoveredPages >= 2, "repeated fresh readings after reopening");
    }
}
