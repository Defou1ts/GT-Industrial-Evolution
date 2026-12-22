package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.FreeSlots;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Replacement;
import com.gtie.domain.IndustrialNetwork.SensorRepair;
import com.gtie.domain.IndustrialNetwork.SensorStatus;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.NetworkRegistry.Route;
import com.gtie.forge.NetworkSavedData.EditStatus;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.util.GTUtility;

/** Selection stays on the logical server. Item NBT never identifies or authorizes a network. */
public final class ConfigurationTool extends ServerInteractionItem {

    private static final int INTERVAL = 4;
    private static final int CONFIRM_TICKS = 200;
    private final Map<EntityPlayer, Session> sessions = new WeakHashMap<>();

    private static final class Session {

        long nextUse;
        Join join;
        PendingReplacement replacement;
        Release release;
        MTEIndustrialController.Recovery recovery;
        long confirmUntil;
        UUID lastMissing;
        Pos root;
        int face;
        WeakReference<MTEIndustrialController> selection;
    }

    void cancelEdits(Set<UUID> owners) {
        sessions.forEach((player, session) -> {
            if (!owners.contains(player.getUniqueID())) return;
            session.selection = null;
            session.root = null;
            session.recovery = null;
            session.replacement = null;
            session.join = null;
            // Keep a consumed refit until expiry so a held spare cannot become an ordinary GT placement.
            if (session.release != null) session.release.consumed = true;
        });
    }

    private abstract static class Join {

        final Node target;
        final WeakReference<TileEntity> host;
        final String success;
        boolean consumed;

        Join(Node target, TileEntity host, String success) {
            this.target = target;
            this.host = new WeakReference<>(host);
            this.success = success;
        }

        abstract boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
            TileEntity tile, ForgeDirection face);
    }

    private static final class CableJoin extends Join {

        final Node cable, feed;
        final Face input;
        final WeakReference<TileEntity> wire;
        final boolean repair;
        final Replacement swap;

        CableJoin(Node target, Node cable, Node feed, Face input, TileEntity host, TileEntity wire, boolean repair,
            Replacement swap) {
            super(
                target,
                host,
                swap != null ? "gtie.tool.replaced" : repair ? "gtie.tool.restored" : "gtie.tool.joined");
            this.repair = repair;
            this.swap = swap;
            this.cable = cable;
            this.feed = feed;
            this.input = input;
            this.wire = new WeakReference<>(wire);
        }

        @Override
        boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, TileEntity tile,
            ForgeDirection face) {
            return confirmJoin(player, stack, selected, tile, face, this);
        }
    }

    /** This one wire can only join by moving the existing sensor off its position in the same operation. */
    private static final class CarriedJoin extends Join {

        final Replacement swap;
        final WeakReference<DataCableTile> wire;
        final WeakReference<MonitoringCover> cover;
        final WeakReference<TileEntity> source;

        CarriedJoin(Node sensor, TileEntity host, DataCableTile wire, MonitoringCover cover, TileEntity source,
            Replacement swap) {
            super(sensor, host, "gtie.tool.joined");
            this.swap = swap;
            this.wire = new WeakReference<>(wire);
            this.cover = new WeakReference<>(cover);
            this.source = new WeakReference<>(source);
        }

        @Override
        boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, TileEntity tile,
            ForgeDirection face) {
            CarriedJoin current = previewCarriedJoin(player, stack, selected, tile, target.pos, face);
            DataCableTile cable = wire.get();
            if (current == null || !target.matches(current.target)
                || cable == null
                || current.wire.get() != cable
                || current.cover.get() != cover.get()
                || source.get() == null
                || current.source.get() != source.get()) return false;
            return selected.moveCoverViaCable(player.getUniqueID(), cable, cover.get(), target, swap);
        }
    }

    private static final class PairJoin extends Join {

        final Node first, last, feed;
        final Face input;
        final WeakReference<DataCableTile> upstream, downstream;
        final WeakReference<MonitoringCover> cover;
        final boolean repair;

        PairJoin(Node target, TileEntity host, DataCableTile upstream, DataCableTile downstream, MonitoringCover cover,
            Node feed, Face input, boolean repair) {
            super(target, host, repair ? "gtie.tool.pair_restored" : "gtie.tool.pair_joined");
            this.repair = repair;
            first = upstream.node();
            last = downstream.node();
            this.upstream = new WeakReference<>(upstream);
            this.downstream = new WeakReference<>(downstream);
            this.cover = new WeakReference<>(cover);
            this.feed = feed;
            this.input = input;
        }

        @Override
        boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, TileEntity tile,
            ForgeDirection face) {
            UUID actor = player.getUniqueID();
            if (repair) {
                if (boundTarget(actor, selected, tile, target.pos, face) != target
                    || !last.matches(adjacentCable(player, stack, target, selected))) return false;
            } else if (!target.matches(looseTarget(player, tile, target.pos, face))
                || !last.matches(endpointCable(player, stack, target))) return false;
            FreeSlots slots = selected.freeSlots(actor);
            CableStep step = firstCable(player, stack, selected, target, last, slots);
            if (step == null || !first.matches(step.cable)) return false;
            PairJoin current = previewPair(player, stack, selected, tile, target, first, last, repair);
            if (current == null || current.feed != feed
                || current.input != input
                || upstream.get() != current.upstream.get()
                || downstream.get() != current.downstream.get()
                || cover.get() != current.cover.get()) return false;
            return repair ? selected.restoreCablePair(actor, first, last, input, feed, target)
                : selected.bindViaCable(actor, first, last, input, feed, target);
        }
    }

    /** The clicked member stays connected. Only the intervening cables change binding. */
    private static final class EdgeRepair extends Join {

        final Face input;
        final Node first, last, end;
        final WeakReference<DataCableTile> upstream, downstream;
        final WeakReference<TileEntity> destination;
        final WeakReference<MonitoringCover> cover;

        EdgeRepair(Node feed, DataCableTile wire, Face input, DataCableTile first, DataCableTile last, Node end,
            TileEntity destination, MonitoringCover cover) {
            super(feed, wire, last == null ? "gtie.tool.restored" : "gtie.tool.pair_restored");
            this.input = input;
            this.first = first.node();
            this.last = last == null ? null : last.node();
            this.end = end;
            this.upstream = new WeakReference<>(first);
            this.downstream = new WeakReference<>(last);
            this.destination = new WeakReference<>(destination);
            this.cover = new WeakReference<>(cover);
        }

        @Override
        boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, TileEntity tile,
            ForgeDirection face) {
            EdgeRepair current = previewEdge(player, stack, selected, (DataCableTile) tile, face);
            if (current == null || current.target != target
                || current.input != input
                || current.end != end
                || destination.get() != current.destination.get()
                || cover.get() != current.cover.get()
                || !first.matches(current.first)
                || upstream.get() != current.upstream.get()
                || downstream.get() != current.downstream.get()) return false;
            UUID actor = player.getUniqueID();
            if (last == null) return current.last == null && selected.bindCable(actor, first.pos);
            return last.matches(current.last) && selected.restoreCablePair(actor, first, last, input, target, end);
        }
    }

    /** The session retains no host, cover or world strongly while waiting for a second use. */
    private static final class CoverJoin extends Join {

        final ForgeDirection edge;
        final List<Node> sensors = new ArrayList<>();
        final List<WeakReference<MonitoringCover>> covers = new ArrayList<>();

        CoverJoin(Node cable, DataCableTile tile, ForgeDirection edge) {
            super(cable, tile, "gtie.tool.covers_bound");
            this.edge = edge;
        }

        @Override
        boolean confirm(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, TileEntity tile,
            ForgeDirection face) {
            DataCableTile wire = (DataCableTile) tile;
            UUID actor = player.getUniqueID();
            if (edge != face || !wire.boundTo(actor, selected)) return false;
            CoverJoin current = collectCovers(player, stack, wire, face);
            if (current == null || current.target != target || current.sensors.size() != sensors.size()) return false;
            // Finish all edit hooks before checking the actual installed objects one last time.
            List<MonitoringCover> live = new ArrayList<>();
            for (int i = 0; i < sensors.size(); i++) {
                Node sensor = sensors.get(i);
                if (!sensor.matches(current.sensors.get(i))) return false;
                MonitoringCover cover = GtTelemetryAdapter.looseCover(player.worldObj, actor, sensor);
                if (cover == null || covers.get(i)
                    .get() != cover) return false;
                live.add(cover);
            }
            if (!wire.boundTo(actor, selected)) return false;
            IndustrialNetwork network = wire.network();
            if (!network.bindCovers(actor, target, sensors)) return false;
            for (int i = 0; i < live.size(); i++) live.get(i)
                .attach(network, sensors.get(i));
            return true;
        }
    }

    private static final class Release {

        final Node node;
        final ForgeDirection side;
        final WeakReference<TileEntity> host;
        final Node feed;
        final int toolSlot;
        final Block filler;
        final int metadata;
        boolean consumed;

        Release(Node node, ForgeDirection side, TileEntity tile, Node feed, int toolSlot, Block filler, int metadata) {
            this.filler = filler;
            this.metadata = metadata;
            this.feed = feed;
            this.toolSlot = toolSlot;
            this.node = node;
            this.side = side;
            host = tile == null ? null : new WeakReference<>(tile);
        }

        boolean matches(Pos site, ForgeDirection clicked, TileEntity tile) {
            return side == clicked && node.pos.equals(site)
                && (host == null ? tile == null : tile != null && host.get() == tile);
        }
    }

    // Check before confirmations as well as direct edits. A local reading needs no selected controller.
    private boolean handleSaveFault(EntityPlayer player, ItemStack stack, Pos pos, int side,
        IGregTechTileEntity diagnostic) {
        World world = player.worldObj;
        EditStatus status = NetworkSavedData.editStatus(world, player.getUniqueID());
        if (status == EditStatus.READY) return false;
        Session session = sessions.computeIfAbsent(player, ignored -> new Session());
        long now = world.getTotalWorldTime();
        if (now < session.nextUse) return true;
        session.nextUse = now + INTERVAL;
        if (!editable(player, world, pos, side, stack)) return tell(player, "gtie.tool.denied");
        if (status == EditStatus.RETRY_PENDING && diagnostic != null
            && player.getUniqueID()
                .equals(diagnostic.getOwnerUuid())
            && diagnostic.getMetaTileEntity() instanceof MTEIndustrialController
            && ((MTEIndustrialController) diagnostic.getMetaTileEntity()).awaitingIdentity())
            return tell(player, "gtie.power.save_wait");
        if (diagnostic != null) return diagnose(player, world, diagnostic, pos, side, session);
        return tell(player, status == EditStatus.UNREADABLE ? "gtie.tool.unreadable" : "gtie.tool.unsaved");
    }

    @Override
    public ItemStack onItemRightClick(ItemStack stack, World world, EntityPlayer player) {
        if (!world.isRemote && SurveyUI.INSTANCE.toggle(player, world, stack)) {
            FabricationUI.INSTANCE.takeTransfer(player);
            sessions.remove(player);
        }
        return stack;
    }

    @Override
    boolean useOnServer(ItemStack stack, EntityPlayer player, World world, Pos pos, int side, float hitX, float hitY,
        float hitZ) {
        // The next tool interaction consumes the suggestion even if it targets another block.
        FabricationPair.Transfer transfer = FabricationUI.INSTANCE.takeTransfer(player);
        if (SurveyUI.INSTANCE.select((EntityPlayerMP) player, pos)) return true;
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        if (player.isSneaking() && cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")
            && BendingPatterns.supported(tile)) {
            sessions.remove(player);
            PatternUI.INSTANCE.open((EntityPlayerMP) player, pos, tile);
            return true;
        }
        if (player.isSneaking() && tile instanceof BaseMetaPipeEntity
            && ((BaseMetaPipeEntity) tile).getMetaTileEntity() instanceof MTECable)
            return MvLineMeter.start((EntityPlayerMP) player, pos, (BaseMetaPipeEntity) tile);
        MTEIndustrialController root = controller(tile);
        boolean endpoint = tile instanceof NetworkTile;
        IGregTechTileEntity machine = tile instanceof IGregTechTileEntity ? (IGregTechTileEntity) tile : null;
        ForgeDirection clicked = ForgeDirection.getOrientation(side);
        // A cable hides the cover. Use GT's edge/corner grid on a visible side of the host.
        ForgeDirection face = GTUtility.determineWrenchingSide(clicked, hitX, hitY, hitZ);
        boolean sensor = machine != null && root == null
            && face != ForgeDirection.UNKNOWN
            && machine.getCoverAtSide(face) instanceof MonitoringCover;
        boolean diagnostic = player.isSneaking() && machine != null && (!sensor || clicked == face);
        Session previous = sessions.get(player);
        boolean ordinary = root == null && !endpoint && !diagnostic && !sensor;
        boolean stock = player.isSneaking() && StockUI.supported(tile);
        if (!stock && ordinary && (previous == null || previous.selection == null)) {
            boolean inletEdge = tile instanceof TileEntityChest && clicked == ForgeDirection.UP && face.offsetY == 0;
            if (!player.isSneaking() && BufferRouteUI.INSTANCE.open((EntityPlayerMP) player, pos, tile, inletEdge))
                return true;
            if (!player.isSneaking()
                && FabricationUI.INSTANCE.open((EntityPlayerMP) player, pos, tile, transfer, clicked.offsetY == 0))
                return true;
            if (!player.isSneaking() && BathBatch.supported(tile)) {
                BathUI.INSTANCE.open((EntityPlayerMP) player, pos, tile);
                return true;
            }
            return false;
        }
        if ((!stock || previous != null && previous.selection != null)
            && handleSaveFault(player, stack, pos, side, diagnostic ? machine : null)) return true;
        if (previous != null && previous.recovery != null && previous.recovery.saved.kind != Kind.CONTROLLER) {
            // Consume even a missed confirmation before any other link can be edited.
            long now = world.getTotalWorldTime();
            if (now < previous.nextUse) return true;
            MTEIndustrialController.Recovery offer = previous.recovery;
            previous.recovery = null;
            if (player.isSneaking()) {
                previous.nextUse = now + INTERVAL;
                MTEIndustrialController original = previous.selection.get();
                boolean released = now <= previous.confirmUntil && root != null
                    && offer.saved.pos.equals(pos)
                    && validSelection(player, stack, previous, original)
                    && editableOnAllSides(player, stack, pos)
                    && root.releaseLink(player.getUniqueID(), offer, original, side, face);
                if (!released) return tell(player, "gtie.tool.release_cancelled");
                return tell(
                    player,
                    offer.partial() ? "gtie.tool.controller_still_blocked" : "gtie.tool.controller_freed");
            }
        }
        if (previous != null && previous.join != null) {
            Join offer = previous.join;
            long now = world.getTotalWorldTime();
            if (player.isSneaking()
                && (offer.target.pos.equals(pos) || !offer.consumed && now <= previous.confirmUntil)) {
                if (now < previous.nextUse || offer.consumed) return true;
                previous.nextUse = now + INTERVAL;
                offer.consumed = true;
                MTEIndustrialController selected = previous.selection.get();
                boolean joined = now <= previous.confirmUntil && tile != null
                    && tile == offer.host.get()
                    && offer.target.pos.equals(pos)
                    && (!(offer instanceof EdgeRepair) || face != clicked)
                    && editable(player, world, pos, side, stack)
                    && validSelection(player, stack, previous, selected)
                    && offer.confirm(player, stack, selected, tile, face);
                if (!joined) return tell(player, "gtie.tool.join_cancelled");
                return tell(player, offer.success);
            }
            if (now < previous.nextUse && offer.target.pos.equals(pos)) return true;
            previous.join = null;
        }
        if (previous != null && previous.release != null && !previous.release.consumed && player.isSneaking()) {
            // Consume a missed confirmation before it can unlink a live neighbor.
            if (world.getTotalWorldTime() <= previous.confirmUntil || previous.release.node.pos.equals(
                previous.release.host == null && previous.release.filler == null ? adjacent(pos, clicked) : pos))
                return missingLink(player, stack, previous, pos, clicked, face, tile, true);
            previous.release = null;
        }
        // A stock source may have replaced the block awaiting confirmation. Let the original action reject it first.
        if (stock) {
            long tick = world.getTotalWorldTime();
            if (previous != null && tick < previous.nextUse) return true;
            // Leave network selection behind when entering the stock view.
            Session local = new Session();
            local.nextUse = tick + INTERVAL;
            sessions.put(player, local);
            StockUI.INSTANCE.open((EntityPlayerMP) player, pos, tile, side);
            return true;
        }
        if (ordinary)
            return !player.isSneaking() && missingLink(player, stack, previous, pos, clicked, face, tile, false);

        Session session = sessions.computeIfAbsent(player, ignored -> new Session());
        long now = world.getTotalWorldTime();
        if (now < session.nextUse) return true;
        session.nextUse = now + INTERVAL;
        session.release = null;
        PendingReplacement pending = session.replacement;
        session.replacement = null;
        MTEIndustrialController.Recovery recovery = session.recovery;
        session.recovery = null;
        boolean confirming = player.isSneaking() && pending != null
            && (now <= session.confirmUntil || pending.plan.candidate.pos.equals(pos));
        if (root == null || !diagnostic) session.lastMissing = null;
        WeakReference<MTEIndustrialController> previousSelection = session.selection;
        if (root != null && !diagnostic) session.selection = null;
        if (!editable(player, world, pos, side, stack)) return tell(player, "gtie.tool.denied");
        if (recovery != null && player.isSneaking() && (now <= session.confirmUntil || pos.equals(session.root))) {
            boolean restored = root != null && pos.equals(session.root)
                && now <= session.confirmUntil
                && editable(player, world, pos, session.face, stack)
                && root.recover(player.getUniqueID(), recovery);
            return tell(player, restored ? "gtie.tool.controller_restored" : "gtie.tool.replacement_cancelled");
        }
        if (diagnostic && face != clicked
            && face != ForgeDirection.UNKNOWN
            && machine.getCoverAtSide(face) instanceof ApiaryServiceCover) {
            if (!editable(player, world, pos, face.ordinal(), stack)) return tell(player, "gtie.tool.denied");
            return ((ApiaryServiceCover) machine.getCoverAtSide(face)).configure(player);
        }
        if (diagnostic && !(sensor && confirming)) return diagnose(player, world, machine, pos, side, session);
        if (sensor && (!player.getUniqueID()
            .equals(machine.getOwnerUuid()) || !editable(player, world, pos, face.ordinal(), stack)))
            return tell(player, "gtie.tool.denied");
        UUID actor = player.getUniqueID();
        if (root != null) {
            FreeSlots slots = root.freeSlots(actor);
            if (slots == null) {
                MTEIndustrialController original = previousSelection == null ? null : previousSelection.get();
                session.recovery = root.offerRecovery(actor, side, face, original);
                if (session.recovery == null) return tell(player, "gtie.tool.denied");
                session.confirmUntil = now + CONFIRM_TICKS;
                if (session.recovery.saved.kind != Kind.CONTROLLER) {
                    if (!validSelection(player, stack, session, original) || !editableOnAllSides(player, stack, pos)) {
                        session.recovery = null;
                        return tell(player, "gtie.tool.denied");
                    }
                    session.selection = previousSelection;
                    Node saved = session.recovery.saved;
                    if (saved.kind == Kind.SENSOR) return tell(
                        player,
                        session.recovery.partial() ? "gtie.tool.controller_one_face" : "gtie.tool.controller_cover",
                        coordinates(pos),
                        faceName(MTEIndustrialController.coverSide(saved)));
                    return tell(
                        player,
                        saved.kind == Kind.CABLE ? "gtie.tool.controller_cable" : "gtie.tool.controller_terminal",
                        coordinates(pos));
                }
                session.root = pos;
                session.face = side;
                return tell(player, "gtie.tool.recover_controller");
            }
            session.root = pos;
            session.face = side;
            session.selection = new WeakReference<>(root);
            IChatComponent message = new ChatComponentTranslation(
                "gtie.tool.selected",
                slots.cables,
                slots.sensors,
                slots.terminals);
            int hosts = root.reservedSensorHosts(actor);
            int used = IndustrialNetwork.MACHINE_LIMIT - slots.sensors;
            if (hosts > 0 && hosts < used) message.appendText(" · ")
                .appendSibling(new ChatComponentTranslation("gtie.tool.shared_slots", hosts, used - hosts));
            Node origin = root.readyController(actor);
            if (origin != null) appendControllerOptions(message, player, stack, root, origin, slots);
            player.addChatComponentMessage(message);
            return true;
        }

        MTEIndustrialController selected = session.selection == null ? null : session.selection.get();
        if (selected == null && !player.isSneaking() && suggestController(player, stack, tile, pos, face, null))
            return true;
        if (!validSelection(player, stack, session, selected)) {
            session.selection = null;
            return tell(player, "gtie.tool.select");
        }
        boolean remove = player.isSneaking();
        if (confirming) {
            // A missed confirmation must not unlink a neighboring block or cover.
            boolean repaired = pending.plan.candidate.pos.equals(pos) && now <= session.confirmUntil
                && pending.host.get() == tile
                && pending.sameOrigin(inspectReplacement(player, stack, selected, tile, pending.plan))
                && (endpoint ? selected.replaceEndpoint(actor, (NetworkTile) tile, pending.plan)
                    : sensor && selected.replaceSensor(actor, pos, face, pending.plan));
            return tell(player, repaired ? "gtie.tool.replaced" : "gtie.tool.replacement_cancelled");
        }
        if (!remove && endpoint) {
            NetworkTile member = (NetworkTile) tile;
            if (member.boundTo(actor, selected)) {
                if (!selected.topologyReady()) return tell(player, "gtie.tool.updating");
                if (member instanceof DataCableTile && face != clicked && member.connected()) {
                    DataCableTile wire = (DataCableTile) member;
                    if (offerEdgeRepair(player, stack, selected, session, wire, face)
                        || offerCovers(player, stack, session, wire, face)) return true;
                }
                IChatComponent message = linkMessage(player, stack, selected, member);
                if (member instanceof DataCableTile) appendCableLinks(message, player, stack, selected, member);
                if (!member.connected()) offerRepair(
                    player,
                    stack,
                    selected,
                    session,
                    tile,
                    member.network()
                        .node(member.nodeId()));
                player.addChatComponentMessage(message);
                return true;
            }
            boolean terminal = member instanceof TerminalTile;
            BindResult result = selected.bindEndpoint(actor, member);
            switch (result) {
                case BOUND:
                    return tell(player, terminal ? "gtie.tool.terminal_bound" : "gtie.tool.bound");
                case FULL:
                    Node spare = selected.isolatedAtLimit(actor, terminal ? Kind.TERMINAL : Kind.CABLE, node -> {
                        Pos p = node.pos;
                        if (!editableOnAllSides(player, stack, p)) return false;
                        NetworkTile tileAtSlot = NetworkTile.loadedAt(world, p.x, p.y, p.z, node.kind);
                        return tileAtSlot != null && tileAtSlot.boundTo(actor, selected)
                            && node.matches(tileAtSlot.node());
                    });
                    if (spare != null) return tell(
                        player,
                        terminal ? "gtie.tool.isolated_terminal" : "gtie.tool.isolated_cable",
                        coordinates(spare.pos));
                    if (member.binding() == null && alternativeAtLimit(player, stack, selected, member.node()))
                        return true;
                    if (suggestRelease(player, stack, selected, member.node().kind)) return true;
                    return tell(player, terminal ? "gtie.tool.terminals_full" : "gtie.tool.cables_full");
                case NO_PATH:
                    Node node = member.node();
                    if (terminal) {
                        if (member.binding() == null && endpointPathHint(player, stack, selected, node, session, tile))
                            return true;
                        return tell(player, "gtie.tool.no_path");
                    }
                    if (member.binding() == null && cablePathHint(player, stack, selected, node)) return true;
                    return tell(player, "gtie.tool.no_path");
                case UPDATING:
                    return tell(player, "gtie.tool.updating");
                default:
                    if (offerReplacement(
                        player,
                        stack,
                        selected,
                        session,
                        tile,
                        selected.replacement(actor, member),
                        now)) return true;
                    return rejectedLink(player, stack, tile, pos, face, selected);
            }
        }
        if (tile instanceof TerminalTile) {
            boolean removed = selected.configureTerminal(actor, (TerminalTile) tile, true);
            return tell(player, removed ? "gtie.tool.terminal_unbound" : "gtie.tool.terminal_rejected");
        }
        if (sensor) {
            if (remove) return tell(
                player,
                selected.unbindSensor(actor, pos, face) ? "gtie.tool.sensor_unbound" : "gtie.tool.sensor_rejected");
            SensorStatus status = selected.inspectSensor(actor, pos, face);
            if (status != null) {
                if (!selected.topologyReady()) return tell(player, "gtie.tool.updating");
                IChatComponent message = sensorMessage(player, stack, status, selected);
                if (status.state == State.DISCONNECTED)
                    offerRepair(player, stack, selected, session, tile, status.sensor);
                // Keep the inspected face first. Other covers may belong to another controller or be protected.
                message.appendText(" · ")
                    .appendSibling(new ChatComponentTranslation("gtie.tool.linked_faces", faceName(face)));
                IChatComponent alternate = null;
                for (ForgeDirection other : ForgeDirection.VALID_DIRECTIONS) {
                    if (other == face || !(machine.getCoverAtSide(other) instanceof MonitoringCover)
                        || !editable(player, world, pos, other.ordinal(), stack)) continue;
                    SensorStatus linked = selected.inspectSensor(actor, pos, other);
                    if (linked == null) continue;
                    message.appendText(", ")
                        .appendSibling(faceName(other));
                    if (status.reading == null && alternate == null && linked.reading != null) {
                        alternate = new ChatComponentTranslation(
                            "gtie.tool.reporting_face",
                            faceName(other),
                            sensorState(linked));
                    }
                }
                if (alternate != null && selected.powerStatus(actor).status == ControllerPower.Status.RUNNING)
                    message.appendText(" · ")
                        .appendSibling(alternate);
                player.addChatComponentMessage(message);
                return true;
            }

            // Only the verified attempt can authorize a capacity or face hint.
            switch (selected.bindSensor(actor, pos, face)) {
                case BOUND:
                    return tell(player, "gtie.tool.sensor_bound");
                case FULL:
                    Node spare = selected
                        .isolatedAtLimit(actor, Kind.SENSOR, node -> editableOnAllSides(player, stack, node.pos));
                    if (spare != null) return tell(
                        player,
                        "gtie.tool.isolated_sensor",
                        coordinates(spare.pos),
                        faceName(ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(spare.faces))));
                    Node cover = GtTelemetryAdapter.sensorFacingCable(world, actor, pos, face);
                    if (alternativeAtLimit(player, stack, selected, cover)) return true;
                    if (suggestRelease(player, stack, selected, Kind.SENSOR)) return true;
                    return tell(player, "gtie.tool.sensors_full");
                case UPDATING:
                    return tell(player, "gtie.tool.updating");
                case NO_PATH:
                    return sensorPathHint(player, stack, selected, pos, face, session, tile);
                default:
                    if (offerReplacement(
                        player,
                        stack,
                        selected,
                        session,
                        tile,
                        selected.sensorReplacement(actor, pos, face),
                        now)) return true;
                    CarriedJoin join = previewCarriedJoin(player, stack, selected, tile, pos, face);
                    if (join != null) {
                        session.join = join;
                        session.confirmUntil = now + CONFIRM_TICKS;
                        return tell(
                            player,
                            "gtie.tool.move_via_cable",
                            coordinates(join.swap.candidate.pos),
                            faceName(face));
                    }
                    return rejectedLink(player, stack, tile, pos, face, selected);
            }
        }
        // A lost edge preview (for example after reconnect) must not detach the entire branch.
        if (remove && tile instanceof DataCableTile && face != clicked) return tell(player, "gtie.tool.cable_center");
        return tell(player, remove && selected.unbindCable(actor, pos) ? "gtie.tool.unbound" : "gtie.tool.rejected");
    }

    private static boolean suggestRelease(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Kind kind) {
        Node node = selected.missingAtLimit(
            player.getUniqueID(),
            kind,
            candidate -> withinReleaseRange(player, candidate.pos) && editableOnAllSides(player, stack, candidate.pos));
        if (node == null) return false;
        World world = player.worldObj;
        Pos site = node.pos;
        if (!world.blockExists(site.x, site.y, site.z)) return false;
        boolean empty = world.getBlock(site.x, site.y, site.z) == Blocks.air;
        boolean wall = !empty && world.getTileEntity(site.x, site.y, site.z) == null;
        if (kind == Kind.SENSOR) return tell(
            player,
            wall ? "gtie.tool.wall_cover_at_limit"
                : empty ? "gtie.tool.missing_cover_at_limit" : "gtie.tool.bare_face_at_limit",
            coordinates(node.pos),
            faceName(ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(node.faces))));
        if (wall) return tell(player, "gtie.tool.wall_at_limit", coordinates(site));
        return tell(player, empty ? "gtie.tool.missing_at_limit" : "gtie.tool.machine_at_limit", coordinates(node.pos));
    }

    private static boolean withinReleaseRange(EntityPlayer player, Pos site) {
        return player.getDistanceSq(site.x + 0.5, site.y + 0.5, site.z + 0.5) <= 64;
    }

    private static boolean missingLink(EntityPlayer player, ItemStack stack, Session session, Pos target,
        ForgeDirection side, ForgeDirection wrenchFace, TileEntity tile, boolean confirm) {
        World world = player.worldObj;
        long now = world.getTotalWorldTime();
        if (now < session.nextUse) return confirm;
        MTEIndustrialController selected = session.selection.get();
        UUID actor = player.getUniqueID();
        Release expected = session.release;
        session.release = null;
        // A direct click on a wall must never release a neighboring air-gap reservation.
        if (confirm && expected.filler != null) {
            session.nextUse = now + INTERVAL;
            // Two edges of the same clicked side can address different former covers.
            boolean released = now <= session.confirmUntil && wrenchFace != ForgeDirection.UNKNOWN
                && expected.matches(target, side, tile)
                && withinReleaseRange(player, target)
                && validSelection(player, stack, session, selected)
                && editableOnAllSides(player, stack, target)
                && selected.releaseFilledSite(
                    actor,
                    Face.values()[wrenchFace.ordinal()],
                    expected.node,
                    expected.filler,
                    expected.metadata);
            return tell(player, released ? "gtie.tool.released_missing" : "gtie.tool.release_cancelled");
        }
        // A remaining machine is targeted directly, including an edge hidden behind a data cable.
        Pos site = tile == null ? adjacent(target, side) : target;
        ForgeDirection port = tile == null ? side.getOpposite() : wrenchFace;
        boolean allowed = (tile == null ? world.getBlock(target.x, target.y, target.z)
            .isNormalCube() : tile instanceof BaseMetaTileEntity && port != ForgeDirection.UNKNOWN)
            && editable(player, world, target, side.ordinal(), stack)
            && validSelection(player, stack, session, selected);
        if (confirm) {
            session.nextUse = now + INTERVAL;
            boolean released = allowed && withinReleaseRange(player, site)
                && now <= session.confirmUntil
                && expected.matches(site, side, tile)
                && editableOnAllSides(player, stack, site)
                && selected.releaseMissing(actor, Face.values()[port.ordinal()], expected.node, tile);
            return tell(player, released ? "gtie.tool.released_missing" : "gtie.tool.release_cancelled");
        }
        if (!allowed) return false;
        Node node = withinReleaseRange(player, site)
            ? selected.missingMember(actor, site, Face.values()[port.ordinal()], tile)
            : null;
        Block filler = null;
        int metadata = 0;
        if (node == null && tile == null
            && wrenchFace != ForgeDirection.UNKNOWN
            && withinReleaseRange(player, target)
            && world.blockExists(target.x, target.y, target.z)) {
            site = target;
            port = wrenchFace;
            filler = world.getBlock(site.x, site.y, site.z);
            metadata = world.getBlockMetadata(site.x, site.y, site.z);
            node = selected.filledSite(actor, site, Face.values()[port.ordinal()], filler, metadata);
        }
        if (node == null || !editableOnAllSides(player, stack, site)) return false;
        session.nextUse = now + INTERVAL;
        session.confirmUntil = now + CONFIRM_TICKS;
        session.replacement = null;
        session.recovery = null;
        session.lastMissing = null;
        Node feed = tile instanceof BaseMetaTileEntity ? selected.missingSensorFeed(actor, node) : null;
        if (feed != null && (!accessibleJoin(player, stack, selected, site, Face.values()[port.ordinal()], feed)
            || !MonitoringCover.canPlace((BaseMetaTileEntity) tile, port, new ItemStack(GtieMod.monitoringCover))))
            feed = null;
        session.release = new Release(node, side, tile, feed, player.inventory.currentItem, filler, metadata);
        if (filler != null && node.kind == Kind.SENSOR)
            return tell(player, "gtie.tool.wall_cover", coordinates(site), faceName(port));
        if (filler != null) return tell(
            player,
            node.kind == Kind.CABLE ? "gtie.tool.wall_cable" : "gtie.tool.wall_terminal",
            coordinates(site));
        if (feed != null) return tell(player, "gtie.tool.refit_cover", coordinates(site), faceName(port));
        if (node.kind == Kind.SENSOR)
            return tell(player, "gtie.tool.release_missing_cover", coordinates(site), faceName(port));
        return tell(
            player,
            node.kind == Kind.CABLE ? "gtie.tool.release_missing_cable" : "gtie.tool.release_missing_terminal",
            coordinates(site));
    }

    /** A spare confirms the alternative to releasing the slot. GT owns placement and the debit. */
    boolean handleCoverUse(EntityPlayer player, ItemStack stack, Pos site, ForgeDirection clicked,
        ForgeDirection target) {
        Session session = sessions.get(player);
        Release offer = session == null ? null : session.release;
        World world = player.worldObj;
        // GT debits the held cover inside onBlockActivated, even without a pending refit.
        if ((offer != null || world.getTileEntity(site.x, site.y, site.z) instanceof BaseMetaTileEntity)
            && handleSaveFault(player, stack, site, clicked.ordinal(), null)) return true;
        if (offer == null || offer.feed == null) return false;
        long now = world.getTotalWorldTime();
        if (offer.consumed || now > session.confirmUntil && !offer.node.pos.equals(site)) {
            // Holding use after a rejected confirmation must not fall through to ordinary placement.
            if (offer.consumed && now <= session.confirmUntil && offer.node.pos.equals(site)) return true;
            session.release = null;
            return false;
        }
        if (now < session.nextUse) return true;
        offer.consumed = true;
        session.nextUse = now + INTERVAL;
        UUID actor = player.getUniqueID();
        TileEntity tile = world.getTileEntity(site.x, site.y, site.z);
        ItemStack tool = player.inventory.getStackInSlot(offer.toolSlot);
        MTEIndustrialController selected = session.selection.get();
        if (now > session.confirmUntil || !offer.matches(site, clicked, tile)
            || !(tile instanceof BaseMetaTileEntity)
            || target == ForgeDirection.UNKNOWN
            || target.flag != offer.node.faces
            || tool == null
            || tool.getItem() != this
            || tool.stackSize != 1
            || !validSelection(player, tool, session, selected)
            || !editableOnAllSides(player, tool, site)
            || !editableOnAllSides(player, stack, site)) return tell(player, "gtie.tool.replacement_cancelled");
        Face face = Face.values()[target.ordinal()];
        if (!accessibleJoin(player, tool, selected, site, face, offer.feed)
            || selected.missingMember(actor, site, face, tile) != offer.node
            || selected.missingSensorFeed(actor, offer.node) != offer.feed
            || world.getBlock(site.x, site.y, site.z) != GregTechAPI.sBlockMachines
            || !MonitoringCover.canPlace((BaseMetaTileEntity) tile, target, stack)
            || player.getHeldItem() != stack
            || stack.stackSize < 1) return tell(player, "gtie.tool.replacement_cancelled");

        int remaining = stack.stackSize - (player.capabilities.isCreativeMode ? 0 : 1);
        GregTechAPI.sBlockMachines
            .onBlockActivated(world, site.x, site.y, site.z, player, target.ordinal(), 0.5F, 0.5F, 0.5F);
        // Never refund or remove a physical cover here. A changed path leaves it available for manual binding.
        if (stack.stackSize == remaining && world.blockExists(site.x, site.y, site.z)
            && world.getTileEntity(site.x, site.y, site.z) == tile) {
            Replacement swap = selected.sensorReplacement(actor, site, target);
            if (swap != null && swap.replaces(offer.node, offer.feed)
                && selected.replaceSensor(actor, site, target, swap)) return tell(player, "gtie.tool.replaced");
        }
        return tell(player, "gtie.tool.replacement_cancelled");
    }

    /** Recheck the former site without keeping its chunk or the new host alive. */
    private static final class PendingReplacement {

        final Replacement plan;
        final WeakReference<TileEntity> host;
        final Block origin;
        final int metadata;
        final WeakReference<TileEntity> formerHost;
        final WeakReference<IMetaTileEntity> formerMachine;
        final MTEIndustrialController.CoverMove move;

        PendingReplacement(Replacement plan, TileEntity host, Block origin, int metadata, TileEntity former,
            MTEIndustrialController.CoverMove move) {
            this.plan = plan;
            this.host = new WeakReference<>(host);
            this.origin = origin;
            this.move = move;
            this.metadata = metadata;
            formerHost = former == null ? null : new WeakReference<>(former);
            formerMachine = former instanceof BaseMetaTileEntity
                ? new WeakReference<>(((BaseMetaTileEntity) former).getMetaTileEntity())
                : null;
        }

        boolean sameOrigin(PendingReplacement current) {
            if (current == null || origin != current.origin
                || metadata != current.metadata
                || (move == null ? current.move != null : !move.matches(current.move))) return false;
            if (formerHost == null || current.formerHost == null) return formerHost == current.formerHost;
            TileEntity previous = formerHost.get();
            if (previous == null || previous != current.formerHost.get()) return false;
            return formerMachine == null || ((BaseMetaTileEntity) previous).getMetaTileEntity() == formerMachine.get();
        }
    }

    private static PendingReplacement inspectReplacement(EntityPlayer player, ItemStack stack,
        MTEIndustrialController selected, TileEntity tile, Replacement offer) {
        if (offer == null) return null;
        // Switching between one cover and a whole block changes the occupancy of all six faces.
        Pos site = offer.candidate.pos;
        if (offer.changesKind() && (offer.candidate.kind == Kind.SENSOR || offer.previousKind() == Kind.SENSOR)
            && !editableOnAllSides(player, stack, site)) return null;
        Node old = offer.movedFrom();
        if (old != null && (!withinReleaseRange(player, old.pos) || !editableOnAllSides(player, stack, old.pos)))
            return null;
        if (!accessibleJoin(player, stack, selected, site, offer.side, offer.feed)) return null;
        World world = player.worldObj;
        if (!world.blockExists(site.x, site.y, site.z) || world.getTileEntity(site.x, site.y, site.z) != tile)
            return null;
        if (old == null) return new PendingReplacement(offer, tile, null, 0, null, null);

        // The original face must be empty even if a machine now occupies the old position.
        Pos from = old.pos;
        if (!world.blockExists(from.x, from.y, from.z) || !(tile instanceof BaseMetaTileEntity)
            || !GtTelemetryAdapter
                .clearOfCopies((BaseMetaTileEntity) tile, old.id, ForgeDirection.getOrientation(offer.side.ordinal())))
            return null;
        Block block = world.getBlock(from.x, from.y, from.z);
        int meta = world.getBlockMetadata(from.x, from.y, from.z);
        Face face = offer.previousCoverFace();
        UUID actor = player.getUniqueID();
        TileEntity former = world.getTileEntity(from.x, from.y, from.z);
        if (former instanceof NetworkTile) {
            MTEIndustrialController.CoverMove move = selected.offerMovePastEndpoint(actor, old, (NetworkTile) former);
            return move == null ? null : new PendingReplacement(offer, tile, block, meta, former, move);
        }
        if (former != null) {
            if (!(former instanceof BaseMetaTileEntity)) return null;
            MTEIndustrialController blocked = controller(former);
            MTEIndustrialController.CoverMove move = null;
            if (blocked != null) {
                move = blocked.offerCoverMove(actor, old, selected);
                if (move == null) return null;
            } else if (selected.missingMember(actor, from, face, former) != old) return null;
            BaseMetaTileEntity machine = (BaseMetaTileEntity) former;
            if (!GtTelemetryAdapter.clearOfCopies(machine, old.id, ForgeDirection.UNKNOWN)) return null;
            return new PendingReplacement(offer, tile, block, meta, machine, move);
        }
        Node reserved = block == Blocks.air ? selected.missingMember(actor, from, face, null)
            : selected.filledSite(actor, from, face, block, meta);
        return reserved == old ? new PendingReplacement(offer, tile, block, meta, null, null) : null;
    }

    private static boolean offerReplacement(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Session session, TileEntity tile, Replacement offer, long now) {
        PendingReplacement pending = inspectReplacement(player, stack, selected, tile, offer);
        if (pending == null) return false;
        session.replacement = pending;
        session.confirmUntil = now + CONFIRM_TICKS;
        Node old = offer.movedFrom();
        if (old != null) {
            String key = pending.origin == Blocks.air ? "gtie.tool.move_cover" : "gtie.tool.move_wall_cover";
            if (pending.move != null && !pending.move.atController()) key = "gtie.tool.move_endpoint_cover";
            else if (pending.move != null)
                key = pending.move.lastLink() ? "gtie.tool.move_controller_cover" : "gtie.tool.move_controller_partial";
            else if (pending.formerHost != null) key = "gtie.tool.move_machine_cover";
            return tell(player, key, coordinates(old.pos), faceName(MTEIndustrialController.coverSide(old)));
        }
        if (offer.changesKind() && offer.previousKind() == Kind.SENSOR) return tell(
            player,
            offer.candidate.kind == Kind.CABLE ? "gtie.tool.replace_cover_with_cable"
                : "gtie.tool.replace_cover_with_terminal",
            faceName(
                ForgeDirection.getOrientation(
                    offer.previousCoverFace()
                        .ordinal())));
        if (offer.changesKind() && offer.candidate.kind == Kind.SENSOR) return tell(
            player,
            offer.previousKind() == Kind.CABLE ? "gtie.tool.replace_cable_with_cover"
                : "gtie.tool.replace_terminal_with_cover");
        if (offer.changesKind()) return tell(
            player,
            offer.candidate.kind == Kind.CABLE ? "gtie.tool.replace_with_cable" : "gtie.tool.replace_with_terminal");
        return tell(
            player,
            offer.candidate.kind == Kind.SENSOR ? "gtie.tool.replace_cover" : "gtie.tool.replace_offline");
    }

    private static boolean rejectedLink(EntityPlayer player, ItemStack stack, TileEntity tile, Pos pos,
        ForgeDirection face, MTEIndustrialController selected) {
        if (suggestController(player, stack, tile, pos, face, selected)) return true;
        if (tile instanceof TerminalTile) return tell(player, "gtie.tool.terminal_rejected");
        return tell(player, tile instanceof NetworkTile ? "gtie.tool.rejected" : "gtie.tool.sensor_rejected");
    }

    /** A rejected bind may identify an existing link only. The initial lookup also previews new routes. */
    private static boolean suggestController(EntityPlayer player, ItemStack stack, TileEntity tile, Pos pos,
        ForgeDirection face, MTEIndustrialController selected) {
        UUID actor = player.getUniqueID();
        World world = player.worldObj;
        NetworkTile member = tile instanceof NetworkTile ? (NetworkTile) tile : null;
        if (member != null && !member.ownedBy(actor)) return false;
        Node node = member == null ? new GtTelemetryAdapter(world, actor).sensorAt(pos, face) : member.node();
        if (node == null) return false;
        IndustrialNetwork network = NetworkSavedData.declared(world, actor, node);
        if (network == null) {
            if (selected != null) return false;
            if (member != null
                && (member.binding() != null || NetworkTile.loadedAt(world, pos.x, pos.y, pos.z, node.kind) != member))
                return false;
            Node cable = node.kind == Kind.CABLE ? null : endpointCable(player, stack, node);
            Route route = eligibleRoute(player, stack, node, cable, null);
            if (route == null) return false;
            if (route.cable == null) return tell(player, "gtie.tool.select_at", coordinates(route.controller));
            player.addChatComponentMessage(routeMessage(node.kind == Kind.TERMINAL, route));
            return true;
        }
        if (network.linkedController(actor, node) == null) return false;
        MTEIndustrialController root = accessibleController(player, stack, network);
        if (root == null || root == selected) return false;
        boolean live = member != null ? member.boundTo(actor, root) : root.inspectSensor(actor, pos, face) != null;
        Pos linked = live ? network.linkedController(actor, node) : null;
        return linked != null && tell(
            player,
            selected == null ? "gtie.tool.select_at" : "gtie.tool.other_controller",
            coordinates(linked));
    }

    private static Route eligibleRoute(EntityPlayer player, ItemStack stack, Node node, Node cable,
        MTEIndustrialController selected) {
        return eligibleRoute(player, stack, node, cable, selected, root -> true);
    }

    /** Filter before resolving ambiguity, so an unusable MK I cannot hide the only valid route. */
    private static Route eligibleRoute(EntityPlayer player, ItemStack stack, Node node, Node cable,
        MTEIndustrialController selected, Predicate<MTEIndustrialController> accepts) {
        return NetworkSavedData.routeFor(
            player.worldObj,
            player.getUniqueID(),
            node,
            cable,
            selected == null && cable != null ? () -> adjacentCable(player, stack, cable) : null,
            (candidate, source, side, conductor) -> {
                MTEIndustrialController root = accessibleController(player, stack, candidate);
                if (root == null || root == selected
                    || !accessibleJoin(player, stack, root, source.pos, side, conductor)
                    || !accepts.test(root)) return false;
                // A new cable could extend many networks. Recommend switching only for a proven repair.
                return selected == null || node.kind != Kind.CABLE || reconnects(player, stack, root, source, side);
            });
    }

    private static MTEIndustrialController accessibleController(EntityPlayer player, ItemStack stack,
        IndustrialNetwork network) {
        Pos target = network.controllerPosition();
        World world = player.worldObj;
        if (!editableOnAllSides(player, stack, target)) return null;
        MTEIndustrialController root = controller(world.getTileEntity(target.x, target.y, target.z));
        return root != null && root.serves(network) ? root : null;
    }

    // A remote hint has no authorized click face to reuse.
    static boolean editableOnAllSides(EntityPlayer player, ItemStack stack, Pos target) {
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (!editable(player, player.worldObj, target, side.ordinal(), stack)) return false;
        }
        return true;
    }

    private static String coordinates(Pos pos) {
        return pos.x + " " + pos.y + " " + pos.z;
    }

    private static boolean sensorPathHint(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Pos pos, ForgeDirection face, Session session, TileEntity tile) {
        World world = player.worldObj;
        Node sensor = GtTelemetryAdapter.sensorFacingCable(world, player.getUniqueID(), pos, face);
        if (sensor != null && endpointPathHint(player, stack, selected, sensor, session, tile)) return true;
        // The face itself identifies this position even if there is no cable or the chunk is unavailable.
        Pos target = new Pos(pos.dimension, pos.x + face.offsetX, pos.y + face.offsetY, pos.z + face.offsetZ);
        return tell(player, "gtie.tool.sensor_cable", coordinates(target));
    }

    private static boolean cablePathHint(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node cable) {
        FreeSlots slots = selected.freeSlots(player.getUniqueID());
        CableStep first = firstCable(player, stack, selected, cable, cable, slots);
        if (first != null && !first.place) return tell(player, "gtie.tool.cable_first", coordinates(first.pos));
        Route repair = eligibleRoute(player, stack, cable, null, selected);
        if (repair != null) return tell(player, "gtie.tool.repair_controller", coordinates(repair.controller));
        return first != null && tell(player, "gtie.tool.cable_gap", coordinates(first.pos));
    }

    /** A placement site has no node identity until the player puts a cable there. */
    private static final class CableStep {

        final Pos pos;
        final boolean place;

        final Node cable;

        CableStep(Pos pos, Node cable) {
            this.pos = pos;
            this.cable = cable;
            this.place = cable == null;
        }
    }

    /** Prefer an existing pair. Never add a cable when the last one already has a feed. */
    private static CableStep firstCable(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node endpoint, Node last, FreeSlots slots) {
        UUID actor = player.getUniqueID();
        if (slots == null || slots.cables < 2 || !NetworkSavedData.unreserved(player.worldObj, last)) return null;
        Node first = null;
        for (Face face : Face.values()) {
            if (selected.cableFeed(actor, last, face) != null) return null;
            Node next = unboundNeighbor(player, stack, last, ForgeDirection.getOrientation(face.ordinal()), true);
            if (next == null || !hasFeed(player, stack, selected, next)) continue;
            if (first != null || next.id.equals(endpoint.id)) return null;
            first = next;
        }
        if (first != null) return new CableStep(first.pos, first);
        Pos site = openPortGap(player, stack, selected, last);
        return site == null ? null : new CableStep(site, null);
    }

    private static boolean hasFeed(EntityPlayer player, ItemStack stack, MTEIndustrialController selected, Node cable) {
        UUID actor = player.getUniqueID();
        for (Face face : Face.values()) {
            Node feed = selected.cableFeed(actor, cable, face);
            if (feed != null && accessibleJoin(player, stack, selected, cable.pos, face, feed)) return true;
        }
        return false;
    }

    private static boolean accessibleJoin(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Pos source, Face face, Node feed) {
        World world = player.worldObj;
        ForgeDirection opposite = ForgeDirection.getOrientation(face.ordinal())
            .getOpposite();
        return editable(player, world, source, face.ordinal(), stack)
            && editable(player, world, feed.pos, opposite.ordinal(), stack)
            && liveNeighbor(world, player.getUniqueID(), selected, feed, opposite);
    }

    /** FULL precedes traversal in bindAdjacent. Never advance the selected graph to offer an alternative. */
    private static boolean alternativeAtLimit(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node endpoint) {
        if (endpoint == null || selected.readyController(player.getUniqueID()) == null) return false;
        if (endpoint.kind == Kind.CABLE) {
            Route repair = eligibleRoute(player, stack, endpoint, null, selected);
            return repair != null && tell(
                player,
                "gtie.tool.cable_limit",
                new ChatComponentTranslation("gtie.tool.repair_controller", coordinates(repair.controller)));
        }
        Route route = eligibleRoute(player, stack, endpoint, endpointCable(player, stack, endpoint), selected);
        if (route == null) return false;
        boolean terminal = endpoint.kind == Kind.TERMINAL;
        return tell(
            player,
            terminal ? "gtie.tool.terminal_limit" : "gtie.tool.sensor_limit",
            routeMessage(terminal, route));
    }

    private static IChatComponent routeMessage(boolean terminal, Route route) {
        if (route.upstream != null)
            return new ChatComponentTranslation("gtie.tool.select_at", coordinates(route.controller)).appendText(" ")
                .appendSibling(
                    new ChatComponentTranslation(
                        terminal ? "gtie.tool.terminal_pair" : "gtie.tool.sensor_pair",
                        coordinates(route.upstream),
                        coordinates(route.cable)));
        if (route.cable == null) return new ChatComponentTranslation(
            terminal ? "gtie.tool.terminal_controller" : "gtie.tool.cover_controller",
            coordinates(route.controller));
        return new ChatComponentTranslation(
            terminal ? "gtie.tool.terminal_via" : "gtie.tool.cover_via",
            coordinates(route.controller),
            coordinates(route.cable));
    }

    /** Direct feeds take precedence. For a loose cable, keep any path to the selected MK I first. */
    private static boolean endpointPathHint(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node endpoint, Session session, TileEntity tile) {
        boolean terminal = endpoint.kind == Kind.TERMINAL;
        Node last = endpointCable(player, stack, endpoint);
        Route route = eligibleRoute(player, stack, endpoint, last, selected);
        if (route != null && route.cable == null) {
            player.addChatComponentMessage(routeMessage(terminal, route));
            return true;
        }
        if (last == null) {
            if (!terminal || !NetworkSavedData.unreserved(player.worldObj, endpoint)) return false;
            Pos site = placementSite(player, stack, selected, endpoint);
            return site != null && tell(player, "gtie.tool.terminal_gap", coordinates(site));
        }
        FreeSlots slots = selected.freeSlots(player.getUniqueID());
        if (slots != null && slots.cables > 0 && hasSlot(slots, endpoint.kind)) {
            CableJoin join = previewJoin(player, stack, selected, tile, endpoint, last, false);
            if (join != null) {
                session.join = join;
                session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
                return tell(
                    player,
                    terminal ? "gtie.tool.join_terminal" : "gtie.tool.join_cover",
                    coordinates(last.pos));
            }
        }
        CableStep first = firstCable(player, stack, selected, endpoint, last, slots);
        if (first != null && !first.place) {
            PairJoin join = hasSlot(slots, endpoint.kind)
                ? previewPair(player, stack, selected, tile, endpoint, first.cable, last, false)
                : null;
            if (join != null) {
                session.join = join;
                session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
                return tell(
                    player,
                    terminal ? "gtie.tool.join_terminal_pair" : "gtie.tool.join_cover_pair",
                    coordinates(first.pos),
                    coordinates(last.pos));
            }
            return tell(
                player,
                terminal ? "gtie.tool.terminal_pair" : "gtie.tool.sensor_pair",
                coordinates(first.pos),
                coordinates(last.pos));
        }
        if (route != null && slots != null && (slots.cables == 0 || !hasFeed(player, stack, selected, last))) {
            player.addChatComponentMessage(routeMessage(terminal, route));
            return true;
        }
        if (first != null) return tell(
            player,
            terminal ? "gtie.tool.terminal_pair_gap" : "gtie.tool.sensor_pair_gap",
            coordinates(first.pos),
            coordinates(last.pos));
        return terminal && tell(player, "gtie.tool.terminal_cable", coordinates(last.pos));
    }

    private static boolean offerEdgeRepair(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Session session, DataCableTile wire, ForgeDirection edge) {
        EdgeRepair repair = previewEdge(player, stack, selected, wire, edge);
        if (repair == null) return false;
        session.join = repair;
        session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
        String first = coordinates(repair.first.pos);
        return repair.last == null ? tell(player, "gtie.tool.edge_repair", first)
            : tell(player, "gtie.tool.edge_pair", first, coordinates(repair.last.pos));
    }

    private static EdgeRepair previewEdge(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        DataCableTile wire, ForgeDirection edge) {
        UUID actor = player.getUniqueID();
        if (edge == ForgeDirection.UNKNOWN || !wire.boundTo(actor, selected)) return null;
        IndustrialNetwork network = wire.network();
        Node feed = network.node(wire.nodeId());
        Node first = unboundNeighbor(player, stack, feed, edge, true);
        if (first == null) return null;
        Face input = Face.values()[edge.getOpposite()
            .ordinal()];
        Node last = null;
        Node end = network.repairTarget(actor, feed, input, first, null);
        if (end == null) {
            last = adjacentCable(player, stack, first);
            if (last == null) return null;
            end = network.repairTarget(actor, feed, input, first, last);
        }
        if (end == null || !withinReleaseRange(player, end.pos) || !editableOnAllSides(player, stack, end.pos))
            return null;
        // Run all edit hooks before resolving the actual cables. A hook on the far wire may change the first.
        if (!canEditWire(player, stack, first) || last != null && !canEditWire(player, stack, last)) return null;
        DataCableTile upstream = looseWire(player, first);
        DataCableTile downstream = last == null ? null : looseWire(player, last);
        if (upstream == null || last != null && downstream == null
            || !wire.boundTo(actor, selected)
            || network.repairTarget(actor, feed, input, first, last) != end) return null;
        World world = player.worldObj;
        Pos pos = end.pos;
        if (!world.blockExists(pos.x, pos.y, pos.z)) return null;
        TileEntity destination = world.getTileEntity(pos.x, pos.y, pos.z);
        MonitoringCover cover = null;
        if (end.kind == Kind.SENSOR) {
            cover = selected.boundCover(actor, end);
            if (cover == null) return null;
        } else if (!(destination instanceof NetworkTile)
            || boundTarget(actor, selected, destination, pos, edge.getOpposite()) != end) return null;
        return new EdgeRepair(feed, wire, input, upstream, downstream, end, destination, cover);
    }

    private static CoverJoin collectCovers(EntityPlayer player, ItemStack stack, DataCableTile wire,
        ForgeDirection edge) {
        UUID actor = player.getUniqueID();
        IndustrialNetwork network = wire.network();
        Node cable = network.node(wire.nodeId());
        if (network.towardController(actor, cable) == null) return null;
        CoverJoin group = new CoverJoin(cable, wire, edge);
        boolean aimed = false;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if ((cable.faces & side.flag) == 0) continue;
            Pos pos = adjacent(cable.pos, side);
            if (!withinReleaseRange(player, pos)) continue;
            Node sensor = GtTelemetryAdapter.sensorFacingCable(player.worldObj, actor, pos, side.getOpposite());
            if (sensor == null || !editable(player, player.worldObj, cable.pos, side.ordinal(), stack)
                || !editableOnAllSides(player, stack, pos)
                || !NetworkSavedData.unreserved(player.worldObj, sensor)) continue;
            MonitoringCover cover = GtTelemetryAdapter.looseCover(player.worldObj, actor, sensor);
            if (cover == null) continue;
            group.sensors.add(sensor);
            group.covers.add(new WeakReference<>(cover));
            if (side == edge) aimed = true;
        }
        return aimed && network.canBindCovers(actor, cable, group.sensors) ? group : null;
    }

    private static boolean offerCovers(EntityPlayer player, ItemStack stack, Session session, DataCableTile wire,
        ForgeDirection edge) {
        CoverJoin group = collectCovers(player, stack, wire, edge);
        if (group == null) return false;
        IChatComponent ports = null;
        for (Node sensor : group.sensors) {
            ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces))
                .getOpposite();
            if (ports == null) ports = faceName(side);
            else ports.appendText(", ")
                .appendSibling(faceName(side));
        }
        session.join = group;
        session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
        return tell(player, "gtie.tool.cover_group", group.sensors.size(), ports);
    }

    /** Keep the original break report. Only offer a cable that reaches this exact live declaration. */
    private static void offerRepair(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Session session, TileEntity tile, Node target) {
        Node cable = adjacentCable(player, stack, target, selected);
        if (cable == null) return;
        CableJoin join = previewJoin(player, stack, selected, tile, target, cable, true);
        if (join == null) {
            CableStep first = firstCable(
                player,
                stack,
                selected,
                target,
                cable,
                selected.freeSlots(player.getUniqueID()));
            if (first == null || first.place) return;
            PairJoin pair = previewPair(player, stack, selected, tile, target, first.cable, cable, true);
            if (pair == null) return;
            session.join = pair;
            session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
            tell(player, "gtie.tool.restore_pair", coordinates(first.pos), coordinates(cable.pos));
            return;
        }
        session.join = join;
        session.confirmUntil = player.worldObj.getTotalWorldTime() + CONFIRM_TICKS;
        tell(
            player,
            join.swap == null ? "gtie.tool.repair_device" : "gtie.tool.replace_from_device",
            coordinates(cable.pos));
    }

    /** Neither hidden wire has its own click event. Require reach and every editable side on both uses. */
    private static DataCableTile looseWire(EntityPlayer player, ItemStack stack, Node cable) {
        return canEditWire(player, stack, cable) ? looseWire(player, cable) : null;
    }

    private static boolean canEditWire(EntityPlayer player, ItemStack stack, Node cable) {
        return withinReleaseRange(player, cable.pos) && editableOnAllSides(player, stack, cable.pos);
    }

    private static DataCableTile looseWire(EntityPlayer player, Node cable) {
        Pos pos = cable.pos;
        DataCableTile wire = DataCableTile.loadedAt(player.worldObj, pos.x, pos.y, pos.z);
        return wire != null && wire.binding() == null
            && wire.ownedBy(player.getUniqueID())
            && cable.matches(wire.node()) ? wire : null;
    }

    private static CarriedJoin previewCarriedJoin(EntityPlayer player, ItemStack stack,
        MTEIndustrialController selected, TileEntity tile, Pos site, ForgeDirection face) {
        World world = player.worldObj;
        UUID actor = player.getUniqueID();
        Node sensor = GtTelemetryAdapter.sensorFacingCable(world, actor, site, face);
        if (sensor == null || !(tile instanceof BaseMetaTileEntity)
            || !GtTelemetryAdapter.clearOfCopies((BaseMetaTileEntity) tile, sensor.id, face)
            || !editable(player, world, site, face.ordinal(), stack)) return null;
        Pos pos = adjacent(site, face);
        DataCableTile wire = DataCableTile.loadedAt(world, pos.x, pos.y, pos.z);
        if (wire == null) return null;
        Replacement swap = selected.cableForCarriedCover(actor, wire, sensor);
        if (swap == null || !canEditWire(player, stack, swap.candidate)
            || !accessibleJoin(player, stack, selected, pos, swap.side, swap.feed)) return null;
        Pos feed = swap.feed.pos;
        MonitoringCover cover = GtTelemetryAdapter.looseCover(world, actor, sensor);
        TileEntity source = world.getTileEntity(feed.x, feed.y, feed.z);
        return cover == null || source == null ? null : new CarriedJoin(sensor, tile, wire, cover, source, swap);
    }

    private static PairJoin previewPair(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        TileEntity tile, Node endpoint, Node first, Node last, boolean repair) {
        UUID actor = player.getUniqueID();
        Node feed = null;
        Face input = null;
        for (Face side : Face.values()) {
            Node candidate = selected.cableFeed(actor, first, side);
            if (candidate == null) continue;
            if (feed != null || !accessibleJoin(player, stack, selected, first.pos, side, candidate)) return null;
            feed = candidate;
            input = side;
        }
        if (feed == null
            || repair && !selected.reconnectsThrough(actor, first, input, last, (side, node) -> node == endpoint))
            return null;
        DataCableTile upstream = looseWire(player, stack, first);
        DataCableTile downstream = looseWire(player, stack, last);
        if (upstream == null || downstream == null) return null;
        MonitoringCover cover = null;
        if (endpoint.kind == Kind.SENSOR) {
            cover = repair ? selected.boundCover(actor, endpoint)
                : GtTelemetryAdapter.looseCover(player.worldObj, actor, endpoint);
            if (cover == null) return null;
        }
        return new PairJoin(endpoint, tile, upstream, downstream, cover, feed, input, repair);
    }

    private static CableJoin previewJoin(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        TileEntity tile, Node endpoint, Node cable, boolean repair) {
        Pos pos = cable.pos;
        DataCableTile wire = looseWire(player, stack, cable);
        if (wire == null) return null;
        if (repair) {
            UUID actor = player.getUniqueID();
            Replacement swap = selected.replacement(actor, wire);
            if (swap != null) {
                if (!accessibleJoin(player, stack, selected, pos, swap.side, swap.feed)
                    || !selected.reconnectsReplacement(actor, endpoint, swap)) return null;
                return new CableJoin(endpoint, cable, swap.feed, swap.side, tile, wire, true, swap);
            }
        }
        for (Face input : Face.values()) {
            Node feed = selected.cableFeed(player.getUniqueID(), cable, input);
            if (feed == null || !accessibleJoin(player, stack, selected, pos, input, feed)) continue;
            if (repair && !selected.reconnects(player.getUniqueID(), cable, input, (side, node) -> node == endpoint))
                return null;
            return new CableJoin(endpoint, cable, feed, input, tile, wire, repair, null);
        }
        return null;
    }

    private static Node looseTarget(EntityPlayer player, TileEntity tile, Pos pos, ForgeDirection face) {
        UUID actor = player.getUniqueID();
        if (tile instanceof TerminalTile) {
            TerminalTile terminal = (TerminalTile) tile;
            return terminal.ownedBy(actor) && terminal.binding() == null ? terminal.node() : null;
        }
        return GtTelemetryAdapter.sensorFacingCable(player.worldObj, actor, pos, face);
    }

    private static Node boundTarget(UUID actor, MTEIndustrialController selected, TileEntity tile, Pos pos,
        ForgeDirection face) {
        if (tile instanceof NetworkTile) {
            NetworkTile member = (NetworkTile) tile;
            return member.boundTo(actor, selected) ? member.network()
                .node(member.nodeId()) : null;
        }
        SensorStatus status = selected.inspectSensor(actor, pos, face);
        return status != null && status.state == State.DISCONNECTED ? status.sensor : null;
    }

    private static boolean confirmJoin(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        TileEntity tile, ForgeDirection face, CableJoin offered) {
        UUID actor = player.getUniqueID();
        Node target;
        if (offered.repair) {
            target = boundTarget(actor, selected, tile, offered.target.pos, face);
            if (target != offered.target) return false;
        } else target = looseTarget(player, tile, offered.target.pos, face);
        if (!offered.target.matches(target)) return false;
        Node cable = offered.repair ? adjacentCable(player, stack, target, selected)
            : endpointCable(player, stack, target);
        if (!offered.cable.matches(cable)) return false;
        CableJoin current = previewJoin(player, stack, selected, tile, target, cable, offered.repair);
        if (current == null || current.feed != offered.feed
            || current.input != offered.input
            || current.wire.get() != offered.wire.get()
            || (current.swap == null) != (offered.swap == null)) return false;
        if (offered.swap != null) {
            // Pass the original offer so recreating a reservation with the same UUID invalidates confirmation.
            TileEntity wire = current.wire.get();
            return wire instanceof DataCableTile && selected.replaceEndpoint(actor, (DataCableTile) wire, offered.swap);
        }
        return offered.repair ? selected.bindCable(actor, cable.pos)
            : selected.bindViaCable(actor, null, cable, current.input, current.feed, target);
    }

    private static Node endpointCable(EntityPlayer player, ItemStack stack, Node endpoint) {
        return NetworkSavedData.unreserved(player.worldObj, endpoint) ? adjacentCable(player, stack, endpoint) : null;
    }

    private static Node adjacentCable(EntityPlayer player, ItemStack stack, Node endpoint) {
        return adjacentCable(player, stack, endpoint, null);
    }

    private static Node adjacentCable(EntityPlayer player, ItemStack stack, Node endpoint,
        MTEIndustrialController repairing) {
        Node candidate = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Node other = unboundNeighbor(player, stack, endpoint, side, true, repairing);
            if (other == null) continue;
            if (candidate != null) return null;
            candidate = other;
        }
        return candidate;
    }

    /** Read only loaded, reciprocal ports. A missing live link alone does not rule out an offline reservation. */
    private static Node unboundNeighbor(EntityPlayer player, ItemStack stack, Node source, ForgeDirection side,
        boolean cableOnly) {
        return unboundNeighbor(player, stack, source, side, cableOnly, null);
    }

    private static Node unboundNeighbor(EntityPlayer player, ItemStack stack, Node source, ForgeDirection side,
        boolean cableOnly, MTEIndustrialController repairing) {
        if ((source.faces & side.flag) == 0) return null;
        World world = player.worldObj;
        Pos p = source.pos;
        int x = p.x + side.offsetX, y = p.y + side.offsetY, z = p.z + side.offsetZ;
        NetworkTile tile = DataCableTile.loadedAt(world, x, y, z);
        if (tile == null && cableOnly) return null;
        if (tile == null) tile = NetworkTile.loadedAt(world, x, y, z, Kind.TERMINAL);
        ForgeDirection opposite = side.getOpposite();
        Node other;
        if (tile != null) {
            if (tile.binding() != null || !tile.ownedBy(player.getUniqueID())) return null;
            other = tile.node();
        } else {
            other = GtTelemetryAdapter
                .sensorFacingCable(world, player.getUniqueID(), new Pos(p.dimension, x, y, z), opposite);
            if (other == null) return null;
        }
        if (source.id.equals(other.id) || (other.faces & opposite.flag) == 0
            || !editable(player, world, p, side.ordinal(), stack)
            || !editable(player, world, other.pos, opposite.ordinal(), stack)) return null;
        if (NetworkSavedData.unreserved(world, other)) return other;
        // Initial joins, hints and group binding must never claim an offline reservation.
        if (repairing == null || !(tile instanceof DataCableTile)) return null;
        Replacement swap = repairing.replacement(player.getUniqueID(), tile);
        return swap != null && !swap.changesKind() ? other : null;
    }

    private static IChatComponent linkMessage(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        NetworkTile member) {
        if (member.connected()) return new ChatComponentTranslation("gtie.tool.link_ok");
        Pos cable = member.network()
            .missingLinkCable(player.getUniqueID(), member.node());
        if (cable == null) return repairHint(player, stack, selected, member.node());
        String key = member instanceof TerminalTile ? "gtie.tool.terminal_split" : "gtie.tool.cable_split";
        return new ChatComponentTranslation(key, coordinates(cable));
    }

    /** Suggest an available route only when there is no recorded break to show. Never rebind the isolated node. */
    private static IChatComponent repairHint(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node endpoint) {
        IChatComponent fallback = new ChatComponentTranslation("gtie.tool.link_split");
        UUID actor = player.getUniqueID();
        IndustrialNetwork network = NetworkSavedData.declared(player.worldObj, actor, endpoint);
        if (network == null || !selected.serves(network) || !network.confirmedSplit(actor, endpoint)) return fallback;
        FreeSlots slots = network.freeSlots(actor);
        if (slots == null || slots.cables == 0) return fallback;
        Node last = adjacentCable(player, stack, endpoint);
        if (last == null) {
            Pos site = placementSite(player, stack, selected, endpoint);
            if (site == null || !network.confirmedSplit(actor, endpoint)) return fallback;
            return new ChatComponentTranslation("gtie.tool.repair_gap", coordinates(site));
        }
        if (hasFeed(player, stack, selected, last))
            return new ChatComponentTranslation("gtie.tool.repair_one", coordinates(last.pos));
        CableStep first = firstCable(player, stack, selected, endpoint, last, slots);
        if (first == null || !network.confirmedSplit(actor, endpoint)) return fallback;
        return new ChatComponentTranslation(
            first.place ? "gtie.tool.repair_pair_gap" : "gtie.tool.repair_pair",
            coordinates(first.pos),
            coordinates(last.pos));
    }

    private static void appendControllerOptions(IChatComponent message, EntityPlayer player, ItemStack stack,
        MTEIndustrialController root, Node origin, FreeSlots slots) {
        IChatComponent options = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Node next = unboundNeighbor(player, stack, origin, side, false);
            if (next != null && hasSlot(slots, next.kind))
                options = appendOption(options, player, stack, root, next, side);
        }
        if (options != null) message.appendText(" · ")
            .appendSibling(options);
    }

    /** The caller has checked both faces of the live input. Verify the far join independently. */
    private static boolean reconnects(EntityPlayer player, ItemStack stack, MTEIndustrialController root, Node cable,
        Face input) {
        return root.reconnects(
            player.getUniqueID(),
            cable,
            input,
            (face, target) -> accessibleJoin(player, stack, root, cable.pos, face, target));
    }

    private static IChatComponent bindingOption(EntityPlayer player, ItemStack stack, MTEIndustrialController selected,
        Node next, ForgeDirection side) {
        if (next.kind == Kind.CABLE) {
            Face input = Face.values()[side.getOpposite()
                .ordinal()];
            if (reconnects(player, stack, selected, next, input))
                return new ChatComponentTranslation("gtie.tool.reconnect", faceName(side));
            // The first join is already authorized. Require a unique loose neighbor and check both remaining joins.
            Node last = adjacentCable(player, stack, next);
            if (last != null && selected.reconnectsThrough(
                player.getUniqueID(),
                next,
                input,
                last,
                (face, target) -> accessibleJoin(player, stack, selected, last.pos, face, target)))
                return new ChatComponentTranslation("gtie.tool.reconnect_pair", faceName(side), coordinates(last.pos));
        }
        return neighborName(next.kind, side);
    }

    private static IChatComponent appendOption(IChatComponent options, EntityPlayer player, ItemStack stack,
        MTEIndustrialController selected, Node next, ForgeDirection side) {
        IChatComponent option = bindingOption(player, stack, selected, next, side);
        if (options == null) return new ChatComponentTranslation("gtie.tool.can_bind", option);
        return options.appendText(", ")
            .appendSibling(option);
    }

    private static void appendCableLinks(IChatComponent message, EntityPlayer player, ItemStack stack,
        MTEIndustrialController selected, NetworkTile member) {
        UUID actor = player.getUniqueID();
        IndustrialNetwork network = member.network();
        Node cable = member.node();
        Face upstream = network.towardController(actor, cable);
        ForgeDirection toward = null;
        boolean first = true;
        FreeSlots slots = null;
        IChatComponent options = null;
        message.appendText(" · ");
        for (Face face : Face.values()) {
            ForgeDirection side = ForgeDirection.getOrientation(face.ordinal());
            Node other = network.cableNeighbor(actor, cable, face);
            if (other == null) {
                // Only a reachable conductor can extend the selected network. No speculative binding.
                if (upstream == null) continue;
                Node next = unboundNeighbor(player, stack, cable, side, false);
                if (next == null) continue;
                if (slots == null) slots = network.freeSlots(actor);
                if (slots == null || !hasSlot(slots, next.kind)) continue;
                options = appendOption(options, player, stack, selected, next, side);
                continue;
            }
            ForgeDirection opposite = side.getOpposite();
            World world = member.getWorldObj();
            if (!editable(player, world, cable.pos, side.ordinal(), stack)
                || !editable(player, world, other.pos, opposite.ordinal(), stack)
                || !liveNeighbor(world, actor, selected, other, opposite)) continue;
            if (face == upstream) toward = side;
            IChatComponent connection = neighborName(other.kind, side);
            if (first) message.appendSibling(new ChatComponentTranslation("gtie.tool.cable_faces", connection));
            else message.appendText(", ")
                .appendSibling(connection);
            first = false;
        }
        if (first) message.appendSibling(new ChatComponentTranslation("gtie.tool.cable_none"));
        if (toward != null) message.appendText(" · ")
            .appendSibling(new ChatComponentTranslation("gtie.tool.cable_toward", faceName(toward)));
        if (options != null) message.appendText(" · ")
            .appendSibling(options);
    }

    private static boolean hasSlot(FreeSlots slots, Kind kind) {
        switch (kind) {
            case CABLE:
                return slots.cables > 0;
            case TERMINAL:
                return slots.terminals > 0;
            case SENSOR:
                return slots.sensors > 0;
            default:
                return false;
        }
    }

    private static IChatComponent neighborName(Kind kind, ForgeDirection side) {
        return new ChatComponentTranslation(
            "gtie.tool.neighbor." + kind.name()
                .toLowerCase(Locale.ROOT),
            faceName(side));
    }

    private static boolean liveNeighbor(World world, UUID actor, MTEIndustrialController selected, Node other,
        ForgeDirection opposite) {
        Pos pos = other.pos;
        if (other.kind == Kind.CONTROLLER) return controller(world.getTileEntity(pos.x, pos.y, pos.z)) == selected;
        if (other.kind == Kind.SENSOR) return selected.inspectSensor(actor, pos, opposite) != null;
        NetworkTile tile = NetworkTile.loadedAt(world, pos.x, pos.y, pos.z, other.kind);
        return tile != null && tile.boundTo(actor, selected) && other.matches(tile.node());
    }

    private static IChatComponent faceName(ForgeDirection face) {
        return new ChatComponentTranslation("gtie.tool.face." + face.ordinal());
    }

    private static IChatComponent sensorMessage(EntityPlayer player, ItemStack stack, SensorStatus status,
        MTEIndustrialController selected) {
        if (status.state == State.NO_POWER) {
            ControllerPower power = selected.powerStatus(player.getUniqueID());
            if (power.status == ControllerPower.Status.DISABLED)
                return new ChatComponentTranslation("gtie.tool.sensor_disabled");
            if (power.status == ControllerPower.Status.LOW_POWER)
                return new ChatComponentTranslation("gtie.tool.sensor_shortfall", ControllerPower.COST - power.stored);
        }
        if (status.staleTicks >= 0) return new ChatComponentTranslation("gtie.tool.sensor_stale", status.staleTicks);
        if (status.state == State.DISCONNECTED) {
            if (status.removedCable == null) return repairHint(player, stack, selected, status.sensor);
            return new ChatComponentTranslation("gtie.tool.sensor_split", coordinates(status.removedCable));
        }
        IChatComponent state = sensorState(status);
        Reading sample = status.reading;
        if (sample == null) return new ChatComponentTranslation("gtie.tool.sensor_status", state);
        return withCharge(
            new ChatComponentTranslation("gtie.tool.sensor_reading", state, sample.storedEU, sample.capacityEU),
            sample);
    }

    private static IChatComponent withCharge(IChatComponent message, Reading reading) {
        if (reading.recipeCheckEU > 0) message.appendText(" ")
            .appendSibling(
                new ChatComponentTranslation(
                    "gtie.terminal.help.precharge",
                    reading.recipeCheckEU - reading.storedEU,
                    reading.recipeCheckEU));
        return message;
    }

    private static IChatComponent sensorState(SensorStatus status) {
        if (status.reading != null && status.reading.recipeCheckEU > 0)
            return new ChatComponentTranslation("gtie.terminal.precharge");
        return status.reading != null && status.reading.energyStall
            ? new ChatComponentTranslation("gtie.terminal.energy_stall")
            : stateName(status.state);
    }

    private static IChatComponent stateName(State state) {
        return new ChatComponentTranslation(
            "gtie.terminal." + state.name()
                .toLowerCase(Locale.ROOT));
    }

    private static boolean validSelection(EntityPlayer player, ItemStack stack, Session session,
        MTEIndustrialController selected) {
        World world = player.worldObj;
        Pos target = session.root;
        return selected != null && editable(player, world, target, session.face, stack)
            && controller(world.getTileEntity(target.x, target.y, target.z)) == selected
            && selected.canConfigure(player.getUniqueID());
    }

    private static MTEIndustrialController controller(TileEntity tile) {
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!base.canAccessData() || !(base.getMetaTileEntity() instanceof MTEIndustrialController)) return null;
        return (MTEIndustrialController) base.getMetaTileEntity();
    }

    private static void appendMissingMachine(IChatComponent message, EntityPlayer player, MTEIndustrialController root,
        SensorStatus missing) {
        UUID actor = player.getUniqueID();
        ItemStack stack = player.getHeldItem();
        ForgeDirection face = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(missing.sensor.faces));
        message.appendText(" ")
            .appendSibling(
                new ChatComponentTranslation(
                    "gtie.diagnostic.missing",
                    coordinates(missing.sensor.pos),
                    faceName(face),
                    stateName(missing.state)));
        if (missing.state != State.DISCONNECTED) return;
        SensorRepair repair = root.sensorRepair(actor, missing.sensor);
        if (repair == null) return;
        Node endpoint = repair.endpoint;
        if (endpoint.kind == Kind.CABLE && (!editableOnAllSides(player, stack, endpoint.pos)
            || !liveNeighbor(player.worldObj, actor, root, endpoint, face.getOpposite()))) return;
        Pos gap = repair.gap;
        if (!editableOnAllSides(player, stack, gap)) return;
        boolean empty = player.worldObj.getBlock(gap.x, gap.y, gap.z) == Blocks.air;
        Node cable = empty ? repair.removed
            : unboundNeighbor(player, stack, endpoint, ForgeDirection.getOrientation(repair.port.ordinal()), true);
        if (cable == null) return;
        if (!hasFeed(player, stack, root, cable)) {
            // An absent block has no ports to inspect. Only follow a real loose cable at the cover.
            if (empty || endpoint.kind != Kind.SENSOR) return;
            CableStep first = firstCable(player, stack, root, endpoint, cable, root.freeSlots(actor));
            if (first == null || root.sensorRepair(actor, missing.sensor) == null) return;
            message.appendText(" ")
                .appendSibling(cableAction(first.pos, first.place));
        }
        message.appendText(" ")
            .appendSibling(cableAction(gap, empty));
    }

    private static IChatComponent cableAction(Pos pos, boolean place) {
        return new ChatComponentTranslation(
            place ? "gtie.diagnostic.place_cable" : "gtie.diagnostic.bind_cable",
            coordinates(pos));
    }

    private static boolean diagnose(EntityPlayer player, World world, IGregTechTileEntity machine, Pos pos, int side,
        Session session) {
        UUID previous = session.lastMissing;
        session.lastMissing = null;
        if (!player.getUniqueID()
            .equals(machine.getOwnerUuid())) return tell(player, "gtie.diagnostic.denied");
        GtTelemetryAdapter adapter = new GtTelemetryAdapter(world, player.getUniqueID());
        Reading r = adapter.diagnose(pos, ForgeDirection.getOrientation(side));
        if (r == null) return tell(player, "gtie.diagnostic.unavailable");
        if (machine.getMetaTileEntity() instanceof MTEIndustrialController) {
            MTEIndustrialController root = (MTEIndustrialController) machine.getMetaTileEntity();
            ControllerPower power = root.powerStatus(player.getUniqueID());
            if (power == ControllerPower.UNAVAILABLE) return tell(player, "gtie.diagnostic.unavailable");
            IChatComponent message = new ChatComponentTranslation(
                "gtie.diagnostic.mk1." + power.status.name()
                    .toLowerCase(Locale.ROOT),
                power.stored,
                ControllerPower.CAPACITY,
                ControllerPower.COST);
            message.appendText(" ")
                .appendSibling(new ChatComponentTranslation("gtie.power.reserve", power.reserveTicks()));
            if (power.hasFlow()) message.appendText(" ")
                .appendSibling(new ChatComponentTranslation("gtie.power.flow", power.receivedEU, power.spentEU));
            if (root.inputLocked()) message.appendText(" ")
                .appendSibling(new ChatComponentTranslation("gtie.power.locked"));
            long needed = power.spaceNeeded(root.maxEUInput());
            if (needed > 0) message.appendText(" ")
                .appendSibling(new ChatComponentTranslation("gtie.power.space", root.maxEUInput(), needed));
            int progress = root.expansionProgress(player.getUniqueID());
            if (progress < MTEIndustrialController.EXPANSION_SIZE && power.status == ControllerPower.Status.RUNNING) {
                SensorStatus missing = root.nextMissingMachine(
                    player.getUniqueID(),
                    previous,
                    sensor -> editableOnAllSides(player, player.getHeldItem(), sensor.pos));
                if (missing != null) {
                    session.lastMissing = missing.sensor.id;
                    appendMissingMachine(message, player, root, missing);
                }
            }
            message.appendText(" ")
                .appendSibling(
                    new ChatComponentTranslation(
                        "gtie.diagnostic.reporting",
                        progress,
                        MTEIndustrialController.EXPANSION_SIZE));
            player.addChatComponentMessage(message);
            return true;
        }
        IChatComponent message = new ChatComponentTranslation(
            r.energyStall ? "gtie.diagnostic.energy_stall"
                : r.active ? "gtie.diagnostic.active" : "gtie.diagnostic.idle",
            r.storedEU,
            r.capacityEU);
        withCharge(message, r);
        // Existing covers take precedence, including those hidden behind cables or on a different network.
        boolean installed = false;
        boolean first = true;
        Node single = null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            if (!(machine.getCoverAtSide(face) instanceof MonitoringCover)) continue;
            installed = true;
            if (!editable(player, world, pos, face.ordinal(), player.getHeldItem())) continue;
            Node sensor = adapter.sensorAt(pos, face);
            if (sensor == null || !NetworkSavedData.unreserved(world, sensor)) continue;
            if (first) message.appendText(" · ")
                .appendSibling(new ChatComponentTranslation("gtie.tool.unbound_covers", faceName(face)));
            else message.appendText(", ")
                .appendSibling(faceName(face));
            single = first ? sensor : null;
            first = false;
        }
        if (!installed && machine instanceof BaseMetaTileEntity)
            appendFirstCover(message, player, session, pos, (BaseMetaTileEntity) machine);
        else if (single != null && session.selection == null) {
            ItemStack tool = player.getHeldItem();
            Route route = eligibleRoute(
                player,
                tool,
                single,
                endpointCable(player, tool, single),
                null,
                root -> root.powerStatus(player.getUniqueID()).status == ControllerPower.Status.RUNNING);
            if (route != null) message.appendText(" · ")
                .appendSibling(routeMessage(false, route));
        }
        player.addChatComponentMessage(message);
        return true;
    }

    private static Pos adjacent(Pos origin, ForgeDirection side) {
        return new Pos(origin.dimension, origin.x + side.offsetX, origin.y + side.offsetY, origin.z + side.offsetZ);
    }

    private static Pos placementSite(EntityPlayer player, ItemStack tool, MTEIndustrialController root, Node endpoint) {
        // adjacentCable can return null for competing loose cables.
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Node loose = unboundNeighbor(player, tool, endpoint, side, true);
            if (loose != null && hasFeed(player, tool, root, loose)) return null;
        }
        return openPortGap(player, tool, root, endpoint);
    }

    private static Pos openPortGap(EntityPlayer player, ItemStack tool, MTEIndustrialController root, Node endpoint) {
        ForgeDirection gap = uniqueCableGap(
            player,
            tool,
            root,
            endpoint.pos,
            side -> (endpoint.faces & side.flag) != 0);
        return gap == null || gap == ForgeDirection.UNKNOWN ? null : adjacent(endpoint.pos, gap);
    }

    /** Return null for no site and UNKNOWN for competing sites. Two feeds into one site are fine. */
    private static ForgeDirection uniqueCableGap(EntityPlayer player, ItemStack tool, MTEIndustrialController root,
        Pos origin, Predicate<ForgeDirection> accepts) {
        World world = player.worldObj;
        UUID actor = player.getUniqueID();
        ForgeDirection found = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Pos gap = adjacent(origin, side);
            // ItemBlock rejects solid blocks in the top layer, even when the site is air.
            if (gap.y < 0 || gap.y >= 255
                || !world.blockExists(gap.x, gap.y, gap.z)
                || world.getBlock(gap.x, gap.y, gap.z) != Blocks.air
                || !editable(player, world, origin, side.ordinal(), tool)
                || !accepts.test(side)
                || !editableOnAllSides(player, tool, gap)
                || !root
                    .canFeedNewCable(actor, gap, (input, feed) -> accessibleJoin(player, tool, root, gap, input, feed)))
                continue;
            ItemStack item = new ItemStack(GtieMod.dataCable);
            if (!editable(player, world, gap, side.ordinal(), item) || !world
                .canPlaceEntityOnSide(GtieMod.dataCable, gap.x, gap.y, gap.z, false, side.ordinal(), player, item))
                continue;
            if (found != null) return ForgeDirection.UNKNOWN;
            found = side;
        }
        return found;
    }

    private static boolean canInstall(EntityPlayer player, MTEIndustrialController root, BaseMetaTileEntity host,
        Pos pos, ForgeDirection side) {
        if (!root.freeSensorFace(player.getUniqueID(), pos, Face.values()[side.ordinal()])) return false;
        ItemStack cover = new ItemStack(GtieMod.monitoringCover);
        return editable(player, player.worldObj, pos, side.ordinal(), cover)
            && MonitoringCover.canPlace(host, side, cover);
    }

    /** Prefer an immediately usable cable over one that needs a separate, manual bind. */
    private static void appendFirstCover(IChatComponent message, EntityPlayer player, Session session, Pos pos,
        BaseMetaTileEntity host) {
        ItemStack tool = player.getHeldItem();
        MTEIndustrialController selected = session.selection == null ? null : session.selection.get();
        if (session.selection != null && !validSelection(player, tool, session, selected)) return;
        UUID actor = player.getUniqueID();
        World world = player.worldObj;
        ForgeDirection candidate = null;
        Pos select = null;
        Pos prerequisite = null;
        Node loose = null;
        ForgeDirection looseFace = null;
        FreeSlots slots = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (!editable(player, world, pos, side.ordinal(), tool)) continue;
            DataCableTile cable = DataCableTile
                .loadedAt(world, pos.x + side.offsetX, pos.y + side.offsetY, pos.z + side.offsetZ);
            if (cable == null || !cable.ownedBy(actor)) continue;
            Node node = cable.node();
            if ((node.faces & side.getOpposite().flag) == 0 || !editableOnAllSides(player, tool, node.pos)) continue;
            if (selected == null && cable.binding() != null) {
                IndustrialNetwork network = NetworkSavedData.declared(world, actor, node);
                if (network == null) continue;
                MTEIndustrialController root = accessibleController(player, tool, network);
                if (root == null || !cable.boundTo(actor, root)
                    || !cable.connected()
                    || !canInstall(player, root, host, pos, side)) continue;
                if (select != null && !select.equals(network.controllerPosition())) return;
                if (select == null) candidate = side;
                select = network.controllerPosition();
                continue;
            }
            if (selected != null && !canInstall(player, selected, host, pos, side)) continue;
            if (selected != null && cable.boundTo(actor, selected) && cable.connected()) {
                candidate = side;
                prerequisite = null;
                break;
            }
            if (candidate != null || cable.binding() != null || !NetworkSavedData.unreserved(world, node)) continue;
            if (selected != null) {
                if (slots == null) slots = selected.freeSlots(actor);
                if (slots == null || slots.cables == 0) continue;
                if (hasFeed(player, tool, selected, node)) {
                    candidate = side;
                    prerequisite = node.pos;
                    continue;
                }
            }
            // Consider at most one loose end, and only after checking all shorter routes.
            looseFace = loose == null ? side : ForgeDirection.UNKNOWN;
            loose = node;
        }
        CableStep first = null;
        boolean place = false;
        if (candidate == null && selected == null) {
            if (loose == null || looseFace == ForgeDirection.UNKNOWN) return;
            ForgeDirection face = looseFace;
            Route route = eligibleRoute(
                player,
                tool,
                loose,
                null,
                null,
                root -> canInstall(player, root, host, pos, face));
            if (route == null) return;
            select = route.controller;
            prerequisite = loose.pos;
            candidate = face;
        } else if (candidate == null) {
            candidate = uniqueCableGap(
                player,
                tool,
                selected,
                pos,
                side -> canInstall(player, selected, host, pos, side));
            if (candidate == ForgeDirection.UNKNOWN) return;
            if (candidate != null) {
                place = true;
                prerequisite = adjacent(pos, candidate);
            } else {
                if (loose == null || looseFace == ForgeDirection.UNKNOWN) return;
                first = firstCable(player, tool, selected, loose, loose, slots);
                if (first == null) return;
                candidate = looseFace;
                prerequisite = loose.pos;
            }
        }
        message.appendText(" · ");
        if (select != null)
            message.appendSibling(new ChatComponentTranslation("gtie.tool.select_at", coordinates(select)))
                .appendText(" ");
        if (first != null) message.appendSibling(cableAction(first.pos, first.place))
            .appendText(" ");
        if (prerequisite != null) message.appendSibling(cableAction(prerequisite, place))
            .appendText(" ");
        message.appendSibling(new ChatComponentTranslation("gtie.tool.install_cover", faceName(candidate)));
    }

}
