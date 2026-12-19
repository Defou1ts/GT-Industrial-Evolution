package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Replacement;
import com.gtie.domain.NetworkRegistry;

import gregtech.api.covers.CoverContext;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.Textures;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.render.TextureFactory;
import gregtech.common.covers.Cover;

/** Passive LV sensor. GT stores the face and owns the host. Only the node identity belongs to GTIE. */
final class MonitoringCover extends Cover {

    private UUID nodeId;
    private NBTBase invalidData;
    private WeakReference<IndustrialNetwork> link;
    private Node binding;

    boolean linkedTo(IndustrialNetwork network) {
        return binding != null && link.get() == network
            && network.isLoaded(binding.id)
            && network.sensor(binding.id) == binding;
    }

    BindResult bind(UUID actor, IndustrialNetwork network, Node sensor) {
        if (sensor == null || !sensor.id.equals(nodeId) || !(getTile() instanceof BaseMetaTileEntity))
            return BindResult.REJECTED;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        if (host.getCoverAtSide(getSide()) != this || !actor.equals(host.getOwnerUuid())) return BindResult.REJECTED;
        IndustrialNetwork old = link == null ? null : link.get();
        if (old != null && linkedTo(old)) return BindResult.REJECTED;
        BindResult result = network.bindSensor(actor, host.getOwnerUuid(), sensor);
        if (result == BindResult.BOUND) attach(network, network.sensor(sensor.id));
        return result;
    }

    // The adapter has revalidated the current owner, installed face and UUID on this GT host.
    boolean replace(UUID actor, IndustrialNetwork network, Node sensor, Replacement expected) {
        if (binding != null || !sensor.id.equals(nodeId) || !network.replaceEndpoint(actor, actor, sensor, expected))
            return false;
        attach(network, sensor);
        return true;
    }

    // The adapter has checked the loaded GT host, its owner, face and installed UUID.
    boolean restore(IndustrialNetwork network, Node expected) {
        IndustrialNetwork old = link == null ? null : link.get();
        if ((old != null && linkedTo(old)) || network.sensor(nodeId) != expected) return false;
        attach(network, expected);
        return true;
    }

    boolean loose() {
        return binding == null && link == null;
    }

    void attach(IndustrialNetwork network, Node sensor) {
        binding = sensor;
        link = new WeakReference<>(network);
    }

    boolean unbind(UUID actor, IndustrialNetwork network) {
        return network.canEdit(actor) && removeDeclaration(network);
    }

    private boolean removeDeclaration(IndustrialNetwork selected) {
        if (nodeId == null || !(getTile() instanceof BaseMetaTileEntity)) return false;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        NetworkRegistry registry = NetworkSavedData.get(host.getWorld());
        if (registry == null || getSide() == ForgeDirection.UNKNOWN) return false;
        Pos pos = new Pos(host.getWorld().provider.dimensionId, host.xCoord, host.yCoord, host.zCoord);
        Node sensor = new Node(nodeId, Kind.SENSOR, pos, getSide().flag);
        if (selected != null && registry.find(host.getOwnerUuid(), sensor) != selected) return false;
        unload();
        return registry.remove(host.getOwnerUuid(), sensor);
    }

    private void unload() {
        IndustrialNetwork network = link == null ? null : link.get();
        if (network != null && linkedTo(network)) network.setLoaded(binding.id, false);
        link = null;
        binding = null;
    }

    @Override
    public void onCoverRemoval() {
        removeDeclaration(null);
    }

    @Override
    public void onCoverUnload() {
        unload();
    }

    @Override
    public void onBaseTEDestroyed() {
        removeDeclaration(null);
    }

    static void register(ItemStack item) {
        CoverPlacer placer = CoverPlacer.builder()
            .onlyPlaceIf(
                (side, stack, tile) -> tile instanceof BaseMetaTileEntity && side != null
                    && side != ForgeDirection.UNKNOWN
                    && !tile.hasCoverAtSide(side))
            .build();
        CoverRegistry.registerCover(
            item,
            TextureFactory.of(Textures.BlockIcons.custom(GtieMod.ID, "gtie/monitoring_cover")),
            MonitoringCover::new,
            placer);
        if (CoverRegistry.getCoverPlacer(item) != placer)
            throw new IllegalStateException("GTIE cover registration conflict");
    }

    /** Mirror the two GT placement gates without attaching a cover or consuming the item. */
    static boolean canPlace(BaseMetaTileEntity host, ForgeDirection side, ItemStack item) {
        CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
        return placer != null && placer.isCoverPlaceable(side, item, host)
            && host.getMetaTileEntity()
                .allowCoverOnSide(side, item);
    }

    private MonitoringCover(CoverContext context) {
        super(context, null);
    }

    UUID nodeId() {
        return nodeId;
    }

    @Override
    public void onPlayerAttach(EntityPlayer player, ItemStack item) {
        if (nodeId != null || invalidData != null || player == null || !(getTile() instanceof BaseMetaTileEntity))
            return;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        if (!host.isServerSide() || host.getCoverAtSide(getSide()) != this
            || !player.getUniqueID()
                .equals(host.getOwnerUuid()))
            return;
        nodeId = UUID.randomUUID();
        host.getWorld()
            .markTileEntityChunkModified(host.xCoord, host.yCoord, host.zCoord, host);
    }

    @Override
    protected NBTBase saveDataToNbt() {
        if (invalidData != null) return invalidData.copy();
        NBTTagCompound data = new NBTTagCompound();
        if (nodeId != null) {
            data.setInteger("version", 1);
            data.setLong("nodeMost", nodeId.getMostSignificantBits());
            data.setLong("nodeLeast", nodeId.getLeastSignificantBits());
        }
        return data;
    }

    @Override
    protected void readDataFromNbt(NBTBase raw) {
        unload();
        nodeId = null;
        invalidData = raw.copy();
        if (!(raw instanceof NBTTagCompound)) return;
        NBTTagCompound data = (NBTTagCompound) raw;
        if (!data.hasKey("version", 3) || data.getInteger("version") != 1
            || !data.hasKey("nodeMost", 4)
            || !data.hasKey("nodeLeast", 4)) return;
        long most = data.getLong("nodeMost"), least = data.getLong("nodeLeast");
        if (most == 0 && least == 0) return;
        nodeId = new UUID(most, least);
        invalidData = null;
    }

    @Override
    public boolean allowsCopyPasteTool() {
        return false;
    }

    @Override
    public boolean allowsTickRateAddition() {
        return false;
    }

    // Cover defaults block all I/O. Match GT's uncovered face and leave host restrictions in force.
    @Override
    public boolean letsEnergyIn() {
        return true;
    }

    @Override
    public boolean letsEnergyOut() {
        return true;
    }

    @Override
    public boolean letsItemsIn(int slot) {
        return true;
    }

    @Override
    public boolean letsItemsOut(int slot) {
        return true;
    }

    @Override
    public boolean letsFluidIn(Fluid fluid) {
        return true;
    }

    @Override
    public boolean letsFluidOut(Fluid fluid) {
        return true;
    }

    @Override
    public boolean letsRedstoneGoIn() {
        return true;
    }

    @Override
    public boolean letsRedstoneGoOut() {
        return true;
    }
}
