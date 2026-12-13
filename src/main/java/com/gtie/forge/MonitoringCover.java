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
import com.gtie.domain.IndustrialNetwork.Node;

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
        return binding != null && link.get() == network && network.sensor(binding.id) == binding;
    }

    boolean bind(UUID actor, IndustrialNetwork network, Node sensor) {
        if (sensor == null || !sensor.id.equals(nodeId) || !(getTile() instanceof BaseMetaTileEntity)) return false;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        if (host.getCoverAtSide(getSide()) != this || !actor.equals(host.getOwnerUuid())) return false;
        IndustrialNetwork old = link == null ? null : link.get();
        if (old != null && old.controllerLoaded() && linkedTo(old) && old.canEdit(actor)) return false;
        detach();
        if (!network.bindAdjacentSensor(actor, host.getOwnerUuid(), sensor)) return false;
        binding = sensor;
        link = new WeakReference<>(network);
        return true;
    }

    boolean unbind(UUID actor, IndustrialNetwork network) {
        if (!network.canEdit(actor) || !linkedTo(network)) return false;
        detach();
        return true;
    }

    private void detach() {
        IndustrialNetwork network = link == null ? null : link.get();
        if (network != null && linkedTo(network)) network.unbind(network.owner(), binding.id);
        link = null;
        binding = null;
    }

    @Override
    public void onCoverRemoval() {
        detach();
    }

    @Override
    public void onCoverUnload() {
        detach();
    }

    @Override
    public void onBaseTEDestroyed() {
        detach();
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
            TextureFactory.of(Textures.BlockIcons.OVERLAY_ACTIVITYDETECTOR),
            MonitoringCover::new,
            placer);
        if (CoverRegistry.getCoverPlacer(item) != placer)
            throw new IllegalStateException("GTIE cover registration conflict");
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
        detach();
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
