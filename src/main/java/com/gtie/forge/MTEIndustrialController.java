package com.gtie.forge;

import static com.gtie.domain.ControllerPower.CAPACITY;
import static com.gtie.domain.ControllerPower.COST;

import java.lang.ref.WeakReference;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Replacement;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.TelemetryPort;
import com.gtie.domain.NetworkRegistry;

import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.Textures;
import gregtech.api.enums.TierEU;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.render.TextureFactory;

/** GregTech owns placement, the machine item and the base tile. */
@IMetaTileEntity.SkipGenerateName
public final class MTEIndustrialController extends MTETieredMachineBlock {

    // Persisted by GT as mID. Never probe for a different slot on collision.
    static final int ID = 29300;
    static final String NAME = "gtie.industrial_controller.mk1";

    static final int EXPANSION_SIZE = 8;
    private static final String IDENTITY = "gtieController";
    // Register once before atlas stitching. GT caches custom icons by path alone.
    private static final ITexture OFF = TextureFactory.of(Textures.BlockIcons.custom(GtieMod.ID, "gtie/controller"));
    private static final ITexture ON = TextureFactory
        .of(Textures.BlockIcons.custom(GtieMod.ID, "gtie/controller_active"));
    private UUID controllerId;
    private NBTBase invalidIdentity;
    private IndustrialNetwork network;
    private GtTelemetryAdapter telemetry;
    private final ControllerPower.Meter meter = new ControllerPower.Meter();
    private long lastTick = Long.MIN_VALUE;

    MTEIndustrialController() {
        super(ID, NAME, "Industrial Controller MK I", VoltageIndex.MV, 0, new String[0]);
    }

    private MTEIndustrialController(MTEIndustrialController prototype) {
        super(prototype.mName, prototype.mTier, 0, prototype.mDescriptionArray, prototype.mTextures);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEIndustrialController(this);
    }

    @Override
    public boolean isFacingValid(ForgeDirection side) {
        return side != ForgeDirection.UNKNOWN;
    }

    @Override
    public boolean ownerControl() {
        return true;
    }

    @Override
    public boolean isAccessAllowed(EntityPlayer player) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return player != null && tile != null
            && player.getUniqueID()
                .equals(tile.getOwnerUuid());
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity tile, int slot, ForgeDirection side, ItemStack stack) {
        return false;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity tile, int slot, ForgeDirection side, ItemStack stack) {
        return false;
    }

    @Override
    public ITexture[][][] getTextureSet(ITexture[] textures) {
        // Textures are selected directly in getTexture, as in GT's MTEMonsterRepellent.
        return null;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        ITexture casing = Textures.BlockIcons.MACHINE_CASINGS[mTier][color + 1];
        if (side != facing) return new ITexture[] { casing };
        return new ITexture[] { casing, active ? ON : OFF };
    }

    @Override
    public boolean isEnetInput() {
        return true;
    }

    @Override
    public boolean isInputFacing(ForgeDirection side) {
        return side != ForgeDirection.UNKNOWN;
    }

    @Override
    public long maxEUInput() {
        return TierEU.MV;
    }

    @Override
    public long maxEUStore() {
        return CAPACITY;
    }

    @Override
    public long maxAmperesIn() {
        // GT admits the last packet even if only one EU fits. Reserve room for a full MV packet.
        if (getBaseMetaTileEntity() == null) return 1;
        long stored = getEUVar();
        if (inputLocked()) return 0;
        return stored >= 0 && stored <= CAPACITY - maxEUInput() ? 1 : 0;
    }

    // A persisted identity must first match the server registry, even if the tile starts disabled.
    boolean inputLocked() {
        if (invalidIdentity != null) return true;
        if (controllerId != null) return network == null;
        // GT can deliver a packet before a newly placed machine's first enabled tick.
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile == null || tile.getWorld() == null || !tile.isServerSide()) return false;
        NetworkRegistry registry = NetworkSavedData.forController(tile.getWorld(), tile.getOwnerUuid(), null);
        return registry == null || !registry.freeBlock(position(tile));
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        if (!tile.isServerSide() || tile != getBaseMetaTileEntity() || tile.getMetaTileEntity() != this) return;
        if (tick == lastTick) return;
        lastTick = tick;
        if (network != null && !network.canEdit(tile.getOwnerUuid())) {
            // Revoke every live link without transferring the running network to a different owner.
            stop();
            return;
        }
        boolean active = false;
        long before = -1;
        if (tile.canAccessData() && !tile.isDead()
            && tile.getWorld() != null
            && tile.isAllowedToWork()
            && invalidIdentity == null
            && tile.getOwnerUuid() != null) {
            if (network == null || !network.controllerLoaded()) attach(tile);
            long stored = getEUVar(); // GT's public getStoredEU() masks over-capacity NBT.
            if (network != null && network.canEdit(tile.getOwnerUuid()) && stored >= 0 && stored <= CAPACITY) {
                before = stored;
                long remaining = network.consumePowerTick(stored, CAPACITY, COST);
                active = remaining < stored && tile.decreaseStoredEnergyUnits(COST, false) && getEUVar() == remaining;
            }
        }
        if (before >= 0 && (active || before < COST)) meter.record(GtieMod.TELEMETRY.tick(), before, getEUVar());
        else meter.reset();
        if (!active && network != null) network.setPowered(false);
        if (network != null && tile.getWorld() != null) network.beginTopologyTick(
            tile.getWorld()
                .getTotalWorldTime());
        if (tile.isActive() != active) tile.setActive(active);
        IndustrialNetwork current = network;
        // Only a verified debit may advance the owner's quest. A stored active flag is insufficient.
        if (active) NetworkMilestone.POWER.fire(this, current.owner());
        if (current != null && tile.isAllowedToWork()) {
            GtieMod.TELEMETRY.submitRejoin(
                current,
                member -> network == current && canConfigure(current.owner())
                    && tile.isAllowedToWork()
                    && telemetry.restore(current, member));
        }
        if (active && current.sensorCount() > 0) {
            GtieMod.TELEMETRY.submit(current, new TelemetryPort() {

                @Override
                public Reading read(Node sensor) {
                    if (network != current || !canConfigure(current.owner())) {
                        current.setPowered(false);
                        return null;
                    }
                    return telemetry.readBound(current, sensor);
                }

                @Override
                public void onCableSample() {
                    if (network == current && tile.isAllowedToWork()) {
                        NetworkMilestone.CONNECT.fire(MTEIndustrialController.this, current.owner());
                        // At most six hosts can be direct neighbors. An eight-host network always has a cable.
                        if (current.sensorCount() >= EXPANSION_SIZE) {
                            NetworkMilestone.EXPAND.fire(MTEIndustrialController.this, current.owner());
                        }
                    }
                }

                @Override
                public void onCableRecovery() {
                    if (network == current && tile.isAllowedToWork()) {
                        NetworkMilestone.DIAGNOSE.fire(MTEIndustrialController.this, current.owner());
                    }
                }
            });
        }
    }

    /** Server-side topology operation. Player interaction checks belong to the tool. */
    BindResult bindEndpoint(UUID actor, NetworkTile endpoint) {
        if (!canConfigure(actor) || endpoint.getWorldObj() != getBaseMetaTileEntity().getWorld())
            return BindResult.REJECTED;
        return endpoint.bind(actor, network);
    }

    private DataCableTile looseWire(UUID actor, Node wire) {
        DataCableTile cable = editableCable(actor, wire.pos);
        return cable != null && cable.ownedBy(actor) && cable.binding() == null && wire.matches(cable.node()) ? cable
            : null;
    }

    MonitoringCover boundCover(UUID actor, Node target) {
        if (!canConfigure(actor) || target.kind != Kind.SENSOR || network.sensor(target.id) != target) return null;
        IGregTechTileEntity host = telemetry.verified(network, target);
        ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(target.faces));
        return host == null ? null : (MonitoringCover) host.getCoverAtSide(side);
    }

    /** Recheck the live branch without replacing its declaration or rebinding its tile. */
    boolean restoreCablePair(UUID actor, Node first, Node last, IndustrialNetwork.Face input, Node feed, Node target) {
        DataCableTile upstream = looseWire(actor, first);
        DataCableTile downstream = looseWire(actor, last);
        if (upstream == null || downstream == null) return false;
        if (target.kind == Kind.SENSOR) {
            if (boundCover(actor, target) == null) return false;
        } else {
            Pos pos = target.pos;
            NetworkTile member = NetworkTile.loadedAt(upstream.getWorldObj(), pos.x, pos.y, pos.z, target.kind);
            if (member == null || !member.boundTo(actor, this) || !target.matches(member.node())) return false;
        }
        if (!network.restoreCablePair(actor, actor, first, input, feed, last, target)) return false;
        upstream.attach(network);
        downstream.attach(network);
        return true;
    }

    /** Resolve every tile before committing. No world access or fallible bind between insertions. */
    boolean bindViaCable(UUID actor, Node upstream, Node wire, IndustrialNetwork.Face input, Node feed, Node target) {
        DataCableTile first = upstream == null ? null : looseWire(actor, upstream);
        DataCableTile cable = looseWire(actor, wire);
        if (cable == null || (upstream != null && first == null)) return false;
        World world = cable.getWorldObj();
        Pos p = target.pos;
        NetworkTile terminal = null;
        MonitoringCover cover = null;
        if (target.kind == Kind.TERMINAL) {
            terminal = NetworkTile.loadedAt(world, p.x, p.y, p.z, Kind.TERMINAL);
            if (terminal == null || !terminal.ownedBy(actor)
                || terminal.binding() != null
                || !target.matches(terminal.node())) return false;
        } else if (target.kind == Kind.SENSOR) {
            ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(target.faces));
            IGregTechTileEntity host = GtTelemetryAdapter.ownedMachine(world, p, actor);
            if (host == null || !target.matches(GtTelemetryAdapter.sensorFacingCable(world, actor, p, side)))
                return false;
            cover = (MonitoringCover) host.getCoverAtSide(side);
            if (!cover.loose()) return false;
        } else return false;
        if (!network.bindViaCable(actor, actor, actor, upstream, wire, input, feed, target)) return false;
        if (first != null) first.attach(network);
        cable.attach(network);
        if (terminal != null) terminal.attach(network);
        else cover.attach(network, target);
        return true;
    }

    Replacement replacement(UUID actor, NetworkTile endpoint) {
        if (!canConfigure(actor) || endpoint.getWorldObj() != getBaseMetaTileEntity().getWorld()) return null;
        return endpoint.replacement(actor, network);
    }

    Replacement cableForCarriedCover(UUID actor, DataCableTile cable, Node sensor) {
        if (!canConfigure(actor) || cable.getWorldObj() != getBaseMetaTileEntity().getWorld()
            || GtTelemetryAdapter.looseCover(cable.getWorldObj(), actor, sensor) == null) return null;
        return network.cableForCarriedCover(actor, actor, actor, cable.looseBlock(actor), sensor);
    }

    boolean moveCoverViaCable(UUID actor, DataCableTile cable, MonitoringCover cover, Node sensor,
        Replacement expected) {
        if (!canConfigure(actor) || cable.getWorldObj() != getBaseMetaTileEntity().getWorld()
            || cover == null
            || GtTelemetryAdapter.looseCover(cable.getWorldObj(), actor, sensor) != cover
            || !network.moveCoverViaCable(actor, actor, actor, cable.looseBlock(actor), sensor, expected)) return false;
        cable.attach(network);
        cover.attach(network, sensor);
        return true;
    }

    boolean replaceEndpoint(UUID actor, NetworkTile endpoint, Replacement expected) {
        return canConfigure(actor) && endpoint.getWorldObj() == getBaseMetaTileEntity().getWorld()
            && endpoint.replace(actor, network, expected);
    }

    boolean bindCable(UUID actor, Pos pos) {
        DataCableTile cable = editableCable(actor, pos);
        return cable != null && cable.bind(actor, network) == BindResult.BOUND;
    }

    boolean unbindCable(UUID actor, Pos pos) {
        DataCableTile cable = editableCable(actor, pos);
        return cable != null && cable.unbind(actor, network);
    }

    IndustrialNetwork.FreeSlots freeSlots(UUID actor) {
        return canConfigure(actor) ? network.freeSlots(actor) : null;
    }

    int reservedSensorHosts(UUID actor) {
        return canConfigure(actor) ? network.reservedSensorHosts(actor) : -1;
    }

    Node isolatedAtLimit(UUID actor, Kind kind, Predicate<Node> accessible) {
        if (!canConfigure(actor)) return null;
        IndustrialNetwork current = network;
        return current.isolatedAtLimit(
            actor,
            kind,
            node -> accessible.test(node) && serves(current)
                && NetworkSavedData.declared(getBaseMetaTileEntity().getWorld(), actor, node) == current
                && (kind != Kind.SENSOR || telemetry.verified(current, node) != null));
    }

    Node missingAtLimit(UUID actor, Kind kind, Predicate<Node> accessible) {
        if (!canConfigure(actor)) return null;
        IndustrialNetwork current = network;
        World world = getBaseMetaTileEntity().getWorld();
        return current.offlineAtLimit(actor, kind, node -> {
            Pos p = node.pos;
            if (!accessible.test(node) || !world.blockExists(p.x, p.y, p.z)) return false;
            IndustrialNetwork.Face face = IndustrialNetwork.Face.values()[Integer.numberOfTrailingZeros(node.faces)];
            TileEntity host = world.getTileEntity(p.x, p.y, p.z);
            if (host == null) {
                Block block = world.getBlock(p.x, p.y, p.z);
                if (block != Blocks.air)
                    return filledSite(actor, p, face, block, world.getBlockMetadata(p.x, p.y, p.z)) == node;
            }
            return missingMember(actor, p, face, host) == node;
        });
    }

    Node missingMember(UUID actor, Pos site, IndustrialNetwork.Face face, TileEntity host) {
        if (!canConfigure(actor)) return null;
        IndustrialNetwork current = network;
        Node node = current.offlineMember(actor, site, face);
        if (node == null) return null;
        World world = getBaseMetaTileEntity().getWorld();
        if (host == null) {
            if (!world.blockExists(site.x, site.y, site.z) || world.getBlock(site.x, site.y, site.z) != Blocks.air
                || world.getTileEntity(site.x, site.y, site.z) != null) return null;
        } else {
            if (!(host instanceof BaseMetaTileEntity) || GtTelemetryAdapter.ownedMachine(world, site, actor) != host)
                return null;
            BaseMetaTileEntity machine = (BaseMetaTileEntity) host;
            if (machine.getMetaTileEntity() instanceof MTEIndustrialController) return null;
            // A sensor reserves only one face. A former cable or terminal reserves the whole block.
            // Leave covered machines to explicit sensor replacement, including unreadable covers.
            if (node.kind == Kind.SENSOR) {
                if (machine.getCoverAtSide(ForgeDirection.getOrientation(face.ordinal())) != CoverRegistry.NO_COVER)
                    return null;
            } else {
                if ((node.kind != Kind.CABLE && node.kind != Kind.TERMINAL) || node.faces != 63) return null;
                for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS)
                    if (machine.getCoverAtSide(side) != CoverRegistry.NO_COVER) return null;
            }
        }
        return NetworkSavedData.declared(world, actor, node) == current && serves(current) ? node : null;
    }

    /** A wall may replace an entire host. Each former cover still reserves its own face. */
    Node filledSite(UUID actor, Pos site, IndustrialNetwork.Face face, Block block, int meta) {
        if (!canConfigure(actor)) return null;
        IndustrialNetwork current = network;
        Node node = current.offlineMember(actor, site, face);
        if (node == null) return null;
        if (node.kind == Kind.SENSOR) {
            if (node.faces != face.mask()) return null;
        } else if (node.faces != 63 || (node.kind != Kind.CABLE && node.kind != Kind.TERMINAL)) return null;
        World world = getBaseMetaTileEntity().getWorld();
        if (!world.blockExists(site.x, site.y, site.z) || world.getBlock(site.x, site.y, site.z) != block
            || world.getBlockMetadata(site.x, site.y, site.z) != meta
            || !block.isNormalCube()
            || block.hasTileEntity(meta)
            || world.getTileEntity(site.x, site.y, site.z) != null) return null;
        return NetworkSavedData.declared(world, actor, node) == current && serves(current) ? node : null;
    }

    boolean releaseFilledSite(UUID actor, IndustrialNetwork.Face face, Node expected, Block block, int meta) {
        return expected != null && filledSite(actor, expected.pos, face, block, meta) == expected
            && network.releaseOfflineMember(actor, face, expected);
    }

    Node missingSensorFeed(UUID actor, Node expected) {
        return canConfigure(actor) ? network.missingSensorFeed(actor, expected) : null;
    }

    boolean releaseMissing(UUID actor, IndustrialNetwork.Face face, Node expected, TileEntity host) {
        return expected != null && missingMember(actor, expected.pos, face, host) == expected
            && network.releaseOfflineMember(actor, face, expected);
    }

    Node readyController(UUID actor) {
        return canConfigure(actor) ? network.readyController(actor) : null;
    }

    boolean freeSensorFace(UUID actor, Pos pos, IndustrialNetwork.Face face) {
        return canConfigure(actor) && getBaseMetaTileEntity().isAllowedToWork()
            && network.freeSensorFace(actor, pos, face);
    }

    Node cableFeed(UUID actor, Node cable, IndustrialNetwork.Face face) {
        Node feed = network == null ? null : network.cableFeed(actor, cable, face);
        return feed != null && canConfigure(actor) ? feed : null;
    }

    boolean canFeedNewCable(UUID actor, Pos site, BiPredicate<IndustrialNetwork.Face, Node> accessible) {
        return canConfigure(actor) && getBaseMetaTileEntity().isAllowedToWork()
            && network.canFeedNewCable(actor, site, accessible);
    }

    boolean reconnects(UUID actor, Node cable, IndustrialNetwork.Face input,
        BiPredicate<IndustrialNetwork.Face, Node> accessible) {
        return canConfigure(actor) && network.reconnects(actor, cable, input, accessible);
    }

    boolean reconnectsReplacement(UUID actor, Node member, Replacement offer) {
        return canConfigure(actor) && network.reconnectsReplacement(actor, member, offer);
    }

    boolean reconnectsThrough(UUID actor, Node first, IndustrialNetwork.Face input, Node last,
        BiPredicate<IndustrialNetwork.Face, Node> accessible) {
        return canConfigure(actor) && network.reconnectsThrough(actor, first, input, last, accessible);
    }

    long lineDebit() {
        return meter.debitAt(GtieMod.TELEMETRY.tick());
    }

    ControllerPower powerStatus(UUID actor) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (canConfigure(actor)) return meter
            .attach(network.controllerPower(actor, tile.isAllowedToWork(), getEUVar()), GtieMod.TELEMETRY.tick());
        // A disabled controller does not attach after restart. Inspect only an exact, offline declaration.
        if (network != null || controllerId == null
            || invalidIdentity != null
            || tile == null
            || tile.getMetaTileEntity() != this
            || !tile.isServerSide()
            || tile.getWorld() == null
            || tile.isAllowedToWork()) return ControllerPower.UNAVAILABLE;
        Node expected = root(tile);
        if (GtTelemetryAdapter.ownedMachine(tile.getWorld(), expected.pos, actor) != tile)
            return ControllerPower.UNAVAILABLE;
        IndustrialNetwork saved = NetworkSavedData.declared(tile.getWorld(), actor, expected);
        if (saved == null || saved.controllerLoaded()) return ControllerPower.UNAVAILABLE;
        return ControllerPower.disabled(getEUVar());
    }

    boolean canConfigure(UUID actor) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return network != null && network.controllerLoaded()
            && network.canEdit(actor)
            && tile != null
            && tile.isServerSide()
            && tile.getMetaTileEntity() == this
            && GtTelemetryAdapter.ownedMachine(tile.getWorld(), network.controllerPosition(), actor) == tile;
    }

    /** A tool inspection never fires a milestone or asks the scheduler for a sample. */
    int expansionProgress(UUID actor) {
        if (!canConfigure(actor) || !getBaseMetaTileEntity().isAllowedToWork()) return 0;
        IndustrialNetwork current = network;
        return current.reportingMachines(
            actor,
            GtieMod.TELEMETRY.tick(),
            EXPANSION_SIZE,
            sensor -> telemetry.verified(current, sensor) != null);
    }

    IndustrialNetwork.SensorStatus nextMissingMachine(UUID actor, UUID previous, Predicate<Node> accessible) {
        if (!canConfigure(actor) || !getBaseMetaTileEntity().isAllowedToWork()) return null;
        IndustrialNetwork current = network;
        return current.nextMissingMachine(
            actor,
            GtieMod.TELEMETRY.tick(),
            previous,
            sensor -> accessible.test(sensor) && serves(current) && telemetry.verified(current, sensor) != null);
    }

    IndustrialNetwork.SensorRepair sensorRepair(UUID actor, Node sensor) {
        return canConfigure(actor) && getBaseMetaTileEntity().isAllowedToWork() ? network.sensorRepair(actor, sensor)
            : null;
    }

    /** Called only for an unlocked, unfinished expansion task after a paid cable sample. */
    boolean hasExpandedNetwork(UUID actor) {
        IndustrialNetwork current = network;
        return current != null && getBaseMetaTileEntity().isAllowedToWork()
            && current.hasReportingMachines(
                actor,
                GtieMod.TELEMETRY.tick(),
                EXPANSION_SIZE,
                sensor -> telemetry.verified(current, sensor) != null);
    }

    boolean matchesDeclaration(IndustrialNetwork expected) {
        return invalidIdentity == null && expected.id()
            .equals(controllerId) && (expected.controllerLoaded() ? serves(expected) : network == null);
    }

    boolean serves(IndustrialNetwork expected) {
        return network == expected && canConfigure(expected.owner());
    }

    boolean configureTerminal(UUID actor, TerminalTile terminal, boolean remove) {
        if (!canConfigure(actor) || terminal.getWorldObj() != getBaseMetaTileEntity().getWorld()) return false;
        return remove ? terminal.unbind(actor, network) : terminal.bind(actor, network) == BindResult.BOUND;
    }

    BindResult bindSensor(UUID actor, Pos pos, ForgeDirection face) {
        return canConfigure(actor) ? telemetry.bindSensor(network, pos, face) : BindResult.REJECTED;
    }

    boolean unbindSensor(UUID actor, Pos pos, ForgeDirection face) {
        return canConfigure(actor) && telemetry.unbindSensor(network, pos, face);
    }

    Replacement sensorReplacement(UUID actor, Pos pos, ForgeDirection face) {
        return canConfigure(actor) ? network.replacementForInstalledCover(actor, actor, telemetry.sensorAt(pos, face))
            : null;
    }

    boolean replaceSensor(UUID actor, Pos pos, ForgeDirection face, Replacement expected) {
        return canConfigure(actor) && telemetry.replaceSensor(network, pos, face, expected);
    }

    /** Match this exact installed face to its live binding without polling or changing the network. */
    IndustrialNetwork.SensorStatus inspectSensor(UUID actor, Pos pos, ForgeDirection face) {
        if (!canConfigure(actor)) return null;
        Node installed = telemetry.sensorAt(pos, face);
        if (installed == null || !installed.matches(network.sensor(installed.id))
            || telemetry.verified(network, installed) == null) return null;
        return network.inspectSensor(actor, installed.id, GtieMod.TELEMETRY.tick());
    }

    /** Authorize even cached values against the live host before exposing a snapshot. */
    Snapshot sensorSnapshot(UUID actor, UUID id) {
        if (!canConfigure(actor) || telemetry.boundMachine(network, network.sensor(id)) == null) return null;
        return network.snapshot(id, GtieMod.TELEMETRY.tick());
    }

    boolean topologyReady() {
        return network != null && network.topologyReady();
    }

    private DataCableTile editableCable(UUID actor, Pos pos) {
        if (pos == null || !canConfigure(actor)) return null;
        World world = getBaseMetaTileEntity().getWorld();
        if (world == null || world.provider.dimensionId != pos.dimension) return null;
        return DataCableTile.loadedAt(world, pos.x, pos.y, pos.z);
    }

    boolean awaitingIdentity() {
        return controllerId == null && invalidIdentity == null;
    }

    private void attach(IGregTechTileEntity tile) {
        UUID owner = tile.getOwnerUuid();
        Node identity = controllerId == null ? null : root(tile);
        NetworkRegistry registry = NetworkSavedData.forController(tile.getWorld(), owner, identity);
        if (registry == null) return;
        if (identity == null) {
            controllerId = UUID.randomUUID();
            markDirty();
            identity = root(tile);
        }
        network = registry.activate(owner, identity);
        if (network != null) telemetry = new GtTelemetryAdapter(tile.getWorld(), network.owner());
    }

    private static Pos position(IGregTechTileEntity tile) {
        return new Pos(tile.getWorld().provider.dimensionId, tile.getXCoord(), tile.getYCoord(), tile.getZCoord());
    }

    private Node root(IGregTechTileEntity tile) {
        return new Node(controllerId, Kind.CONTROLLER, position(tile), 63);
    }

    static final class Recovery {

        private final WeakReference<MTEIndustrialController> machine;
        private final UUID replacement;
        final Node saved;
        private final int side;
        private final CoverMove group;

        private Recovery(MTEIndustrialController controller, Node saved, int side, CoverMove group) {
            machine = new WeakReference<>(controller);
            replacement = controller.controllerId;
            this.saved = saved;
            this.side = side;
            this.group = group;
        }

        boolean partial() {
            return group != null;
        }

        private boolean matches(MTEIndustrialController controller) {
            return machine.get() == controller && replacement.equals(controller.controllerId);
        }
    }

    private Node unregisteredRoot(UUID actor) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (network != null || invalidIdentity != null
            || controllerId == null
            || tile == null
            || tile.getWorld() == null
            || tile.getMetaTileEntity() != this
            || GtTelemetryAdapter.ownedMachine(tile.getWorld(), position(tile), actor) != tile) return null;
        return root(tile);
    }

    private boolean canStartAfterMove(UUID actor, MTEIndustrialController original) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return original != null && original.canConfigure(actor)
            && tile.isAllowedToWork()
            && original.getBaseMetaTileEntity()
                .getWorld() == tile.getWorld();
    }

    static final class CoverMove {

        private final Node replacement;
        private final List<Node> links;

        private CoverMove(Node replacement, List<Node> links) {
            this.replacement = replacement;
            this.links = links;
        }

        boolean atController() {
            return replacement.kind == Kind.CONTROLLER;
        }

        boolean lastLink() {
            return links.size() == 1;
        }

        boolean matches(CoverMove current) {
            if (current == null || !replacement.matches(current.replacement) || links.size() != current.links.size())
                return false;
            // Even an unbind and rebind with the same UUID invalidates the original offer.
            for (int i = 0; i < links.size(); i++) if (links.get(i) != current.links.get(i)) return false;
            return true;
        }
    }

    /** A waiting cable or terminal keeps its own identity. Binding it is a separate player action. */
    CoverMove offerMovePastEndpoint(UUID actor, Node moving, NetworkTile waiting) {
        if (!canConfigure(actor) || waiting.getWorldObj() != getBaseMetaTileEntity().getWorld()) return null;
        return snapshotMove(actor, moving, waiting.looseBlock(actor));
    }

    private CoverMove snapshotMove(UUID actor, Node moving, Node candidate) {
        if (candidate == null) return null;
        World world = getBaseMetaTileEntity().getWorld();
        List<Node> links = NetworkSavedData.blockingSensors(world, actor, candidate, moving);
        if (links.isEmpty() || !serves(NetworkSavedData.declared(world, actor, moving))) return null;
        return new CoverMove(candidate, links);
    }

    CoverMove offerCoverMove(UUID actor, Node moving, MTEIndustrialController original) {
        Node candidate = unregisteredRoot(actor);
        if (candidate == null || !canStartAfterMove(actor, original)) return null;
        CoverMove move = original.snapshotMove(actor, moving, candidate);
        if (move == null) return null;
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        for (Node link : move.links) {
            if (tile.getCoverAtSide(coverSide(link)) != CoverRegistry.NO_COVER) return null;
        }
        return move;
    }

    private Node blockingLink(UUID actor, Node candidate, MTEIndustrialController original) {
        if (!canStartAfterMove(actor, original)) return null;
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        Node link = NetworkSavedData.blockingLink(tile.getWorld(), actor, candidate);
        if (link == null || !original.serves(NetworkSavedData.declared(tile.getWorld(), actor, link))) return null;
        // An MK I can carry diagnostic covers. Never discard the declaration of an occupied face.
        if (link.kind == Kind.SENSOR && tile.getCoverAtSide(coverSide(link)) != CoverRegistry.NO_COVER) return null;
        return link;
    }

    static ForgeDirection coverSide(Node sensor) {
        return ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces));
    }

    Recovery offerRecovery(UUID actor, int side, ForgeDirection port, MTEIndustrialController original) {
        Node candidate = unregisteredRoot(actor);
        if (candidate == null) return null;
        Node saved = NetworkSavedData.offlineController(getBaseMetaTileEntity().getWorld(), actor, candidate);
        if (saved == null) saved = blockingLink(actor, candidate, original);
        if (saved != null) return new Recovery(this, saved, side, null);

        // Several old covers have no default target. Snapshot the entire site, including the other faces.
        if (port == ForgeDirection.UNKNOWN || !canStartAfterMove(actor, original)) return null;
        Node target = original.network
            .offlineMember(actor, candidate.pos, IndustrialNetwork.Face.values()[port.ordinal()]);
        if (target == null || target.kind != Kind.SENSOR) return null;
        CoverMove group = offerCoverMove(actor, target, original);
        return group == null || group.lastLink() ? null : new Recovery(this, target, side, group);
    }

    boolean releaseLink(UUID actor, Recovery offer, MTEIndustrialController original, int clicked,
        ForgeDirection port) {
        // A hidden sensor is addressed through GT's wrench grid. Whole blocks use the original clicked side.
        if (port == ForgeDirection.UNKNOWN
            || (offer.saved.kind == Kind.SENSOR ? port != coverSide(offer.saved) : clicked != offer.side)) return false;
        Node candidate = unregisteredRoot(actor);
        if (candidate == null || !offer.matches(this)) return false;
        if (offer.partial()) {
            if (!offer.group.matches(offerCoverMove(actor, offer.saved, original))) return false;
        } else if (blockingLink(actor, candidate, original) != offer.saved) return false;
        return original.network
            .releaseOfflineMember(actor, IndustrialNetwork.Face.values()[port.ordinal()], offer.saved);
    }

    boolean recover(UUID actor, Recovery offer) {
        Node candidate = unregisteredRoot(actor);
        if (candidate == null || offer == null
            || !offer.matches(this)
            || offer.saved.kind != Kind.CONTROLLER
            || NetworkSavedData.offlineController(getBaseMetaTileEntity().getWorld(), actor, candidate) != offer.saved)
            return false;
        // Only repair the tile's identity. GT keeps its own buffer and switch. Normal ticks verify every link.
        controllerId = offer.saved.id;
        markDirty();
        return true;
    }

    @Override
    public void onTickFail(IGregTechTileEntity tile, long tick) {
        if (tile.isServerSide()) stop();
    }

    // A disabled MK I can still own a saved network before its first live tick after restart.
    boolean hasSavedLinks() {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (controllerId == null || tile == null || tile.getMetaTileEntity() != this) return false;
        IndustrialNetwork stored = NetworkSavedData.declared(tile.getWorld(), tile.getOwnerUuid(), root(tile));
        return stored != null && (stored == network || !stored.controllerLoaded())
            && stored.boundNodes()
                .size() > 1;
    }

    @Override
    public void onRemoval() {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (controllerId != null && tile != null && tile.getMetaTileEntity() == this) {
            NetworkRegistry registry = NetworkSavedData.get(tile.getWorld());
            if (registry != null) {
                Node root = root(tile);
                IndustrialNetwork stored = registry.find(tile.getOwnerUuid(), root);
                if (stored != null && (stored == network || !stored.controllerLoaded()))
                    registry.remove(tile.getOwnerUuid(), root);
            }
        }
        stop();
    }

    @Override
    public void onUnload() {
        stop();
    }

    private void stop() {
        meter.reset();
        if (network != null) {
            GtieMod.TELEMETRY.cancel(network);
            network.deactivate();
            telemetry = null;
            network = null;
        }
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        if (tile != null && tile.isServerSide() && tile.getMetaTileEntity() == this && tile.isActive()) {
            tile.setActive(false);
        }
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {
        // GT serializes mStoredEnergy and mOwnerUuid. Never mirror EU or persist live network state here.
        if (invalidIdentity != null) {
            tag.setTag(IDENTITY, invalidIdentity.copy());
        } else if (controllerId != null) {
            NBTTagCompound identity = new NBTTagCompound();
            identity.setInteger("version", 1);
            identity.setLong("most", controllerId.getMostSignificantBits());
            identity.setLong("least", controllerId.getLeastSignificantBits());
            tag.setTag(IDENTITY, identity);
        }
    }

    @Override
    public void loadNBTData(NBTTagCompound tag) {
        stop();
        lastTick = Long.MIN_VALUE;
        controllerId = null;
        invalidIdentity = tag.getTag(IDENTITY);
        if (invalidIdentity == null) return; // Uninitialized placement or a pre-identity prototype.
        NBTTagCompound identity = tag.getCompoundTag(IDENTITY);
        if (!identity.hasKey("version", 3) || identity.getInteger("version") != 1
            || !identity.hasKey("most", 4)
            || !identity.hasKey("least", 4)) return;
        long most = identity.getLong("most");
        long least = identity.getLong("least");
        if (most == 0 && least == 0) return;
        controllerId = new UUID(most, least);
        invalidIdentity = null;
    }
}
