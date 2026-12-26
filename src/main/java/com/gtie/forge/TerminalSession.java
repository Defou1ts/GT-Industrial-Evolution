package com.gtie.forge;

import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.world.World;

import com.cleanroommc.modularui.screen.ModularContainer;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.TerminalPage;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** One server-side opening. Replacing the tile or rebinding the same UUID revokes the window. */
final class TerminalSession {

    static final int INTERVAL = 4;
    private final EntityPlayerMP player;
    private final World world;
    private final TerminalTile tile;
    private final Object binding;
    private final Node endpoint;
    private final IndustrialNetwork network;
    private final MTEIndustrialController root;
    private final TerminalPage.Location controller;
    private final GtTelemetryAdapter adapter;
    private final long nonce = UUID.randomUUID()
        .getMostSignificantBits();
    private long nextUpdate, sequence;
    private TerminalQuery query = TerminalQuery.ALL;
    private int page;
    private boolean closed;
    private final TerminalPage.Observation observation = new TerminalPage.Observation();

    private TerminalSession(EntityPlayerMP player, TerminalTile tile, IndustrialNetwork network,
        MTEIndustrialController root) {
        this.player = player;
        this.world = player.worldObj;
        this.tile = tile;
        this.binding = tile.binding();
        this.endpoint = network.node(tile.nodeId());
        this.network = network;
        this.root = root;
        this.controller = new TerminalPage.Location(network.controllerPosition());
        this.adapter = new GtTelemetryAdapter(world, player.getUniqueID());
    }

    static TerminalSession open(EntityPlayerMP player, TerminalTile tile) {
        if (tile == null || !tile.ownedBy(player.getUniqueID()) || tile.getWorldObj() != player.worldObj) return null;
        IndustrialNetwork network = tile.network();
        if (network == null || !network.canEdit(player.getUniqueID())) return null;
        IGregTechTileEntity base = GtTelemetryAdapter
            .ownedMachine(player.worldObj, network.controllerPosition(), player.getUniqueID());
        if (base == null || !(base.getMetaTileEntity() instanceof MTEIndustrialController)) return null;
        TerminalSession session = new TerminalSession(
            player,
            tile,
            network,
            (MTEIndustrialController) base.getMetaTileEntity());
        return session.valid(player) ? session : null;
    }

    static boolean inReach(EntityPlayer player, TerminalTile tile) {
        World world = player.worldObj;
        if (tile == null || tile.nodeId() == null
            || !tile.ownedBy(player.getUniqueID())
            || world == null
            || world.isRemote
            || tile.getWorldObj() != world
            || player.dimension != world.provider.dimensionId
            || !player.isEntityAlive()
            || !player.capabilities.allowEdit) return false;
        int x = tile.xCoord, y = tile.yCoord, z = tile.zCoord;
        return player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= 64 && world.blockExists(x, y, z)
            && world.canMineBlock(player, x, y, z);
    }

    private static boolean localOwner(EntityPlayerMP player, TerminalTile tile) {
        return inReach(player, tile)
            && NetworkTile.loadedAt(player.worldObj, tile.xCoord, tile.yCoord, tile.zCoord, Kind.TERMINAL) == tile;
    }

    /** Called only after an opening fails. Never select, activate or rebind a network here. */
    static String recovery(EntityPlayerMP player, TerminalTile tile) {
        String denied = "gtie.terminal.denied", waiting = "gtie.terminal.rejoin";
        if (!localOwner(player, tile)) return denied;
        World world = player.worldObj;
        UUID actor = player.getUniqueID();
        Node node = tile.node();
        IndustrialNetwork saved = NetworkSavedData.declared(world, actor, node);
        IndustrialNetwork live = tile.network();
        if (saved == null) {
            if (live != null && live.isLoaded(node.id)) return denied;
            return NetworkSavedData.unreserved(world, node) ? "gtie.terminal.setup" : denied;
        }
        if ((live != null && live != saved) || (saved.isLoaded(node.id) && live == null)) return denied;
        if (!matchesController(world, saved, null)) return denied;
        return saved.confirmedTerminalSplit(actor, node) ? "gtie.terminal.split" : waiting;
    }

    private static boolean matchesController(World world, IndustrialNetwork saved, MTEIndustrialController expected) {
        Pos pos = saved.controllerPosition();
        if (!world.blockExists(pos.x, pos.y, pos.z)) return !saved.controllerLoaded();
        IGregTechTileEntity base = GtTelemetryAdapter.ownedMachine(world, pos, saved.owner());
        if (base == null || !(base.getMetaTileEntity() instanceof MTEIndustrialController)) return false;
        MTEIndustrialController controller = (MTEIndustrialController) base.getMetaTileEntity();
        return (expected == null || controller == expected) && controller.matchesDeclaration(saved);
    }

    private boolean currentWindow() {
        if (!(player.openContainer instanceof ModularContainer)) return false;
        Object opening = ((ModularContainer) player.openContainer).getGuiData();
        return opening instanceof TerminalUI.Opening && ((TerminalUI.Opening) opening).session == this;
    }

    boolean valid(EntityPlayer actor) {
        if (actor != player || closed) return false;
        boolean sameEndpoint = player.worldObj == world && localOwner(player, tile)
            && tile.binding() == binding
            && tile.network() == network
            && endpoint != null
            && network.node(tile.nodeId()) == endpoint
            && endpoint.kind == Kind.TERMINAL
            && tile.xCoord == endpoint.pos.x
            && tile.yCoord == endpoint.pos.y
            && tile.zCoord == endpoint.pos.z;
        if (sameEndpoint && root.serves(network) && network.connected(tile.nodeId())) return true;

        // Either the page sender or the container check can get here first. Revoke before notifying.
        closed = true;
        if (sameEndpoint && currentWindow()
            && NetworkSavedData.declared(world, player.getUniqueID(), tile.node()) == network
            && matchesController(world, network, root)) {
            boolean split = network.confirmedTerminalSplit(player.getUniqueID(), endpoint);
            ServerInteractionItem.tell(player, split ? "gtie.terminal.closed_split" : "gtie.terminal.closed_rejoin");
        }
        return false;
    }

    boolean due(long tick) {
        return !closed && tick >= nextUpdate;
    }

    void send(EntityPlayer viewer, long tick, byte[] request, Consumer<byte[]> sender) {
        if (!due(tick) || viewer != player || !currentWindow() || !valid(viewer)) return;
        nextUpdate = tick + INTERVAL;
        int total = network.sensorCount();
        TerminalQuery selection = TerminalProtocol.requestedQuery(request, nonce, sequence);
        // A valid navigation may arrive after the set shrinks. Acknowledge it and clamp to the last live page.
        int requested = TerminalProtocol.requestedPage(request, nonce, sequence, IndustrialNetwork.MACHINE_LIMIT);
        if (selection != null) {
            query = selection;
            page = 0;
            sequence++;
        } else if (requested >= 0) {
            page = requested;
            sequence++;
        }
        page = Math.min(page, TerminalPage.pages(total) - 1);
        TerminalPage snapshot = TerminalPage.read(
            network,
            player.getUniqueID(),
            tile.nodeId(),
            page,
            tick,
            sensor -> adapter.verified(network, sensor) != null,
            query);
        if (snapshot == null) return;
        page = snapshot.index;
        UUID actor = player.getUniqueID();
        sender.accept(
            new TerminalProtocol(
                nonce,
                sequence,
                snapshot,
                root.powerStatus(actor),
                controller,
                network.freeSlots(actor)).encode());
        if (NetworkMilestone.DIAGNOSE.listener != null) snapshot.recordDisconnections();
        if (NetworkMilestone.TELEMETRY.listener != null && observation.sent(snapshot)) {
            NetworkMilestone.TELEMETRY.fire(root, player.getUniqueID());
        }
    }
}
