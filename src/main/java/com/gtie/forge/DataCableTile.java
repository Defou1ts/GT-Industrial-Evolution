package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.UUID;

import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;

/** Passive server-side node. The save registry owns membership. */
public final class DataCableTile extends TileEntity {

    private static final String DATA = "gtieCable";
    private static final int ALL_FACES = 63;

    private UUID nodeId, owner;
    private int faces;
    private NBTBase invalidData;
    // Never keep an abandoned network alive.
    private WeakReference<IndustrialNetwork> link;

    @Override
    public boolean canUpdate() {
        return false;
    }

    static DataCableTile loadedAt(World world, int x, int y, int z) {
        if (world.isRemote || !world.blockExists(x, y, z) || world.getBlock(x, y, z) != GtieMod.dataCable) return null;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof DataCableTile) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != x
            || tile.yCoord != y
            || tile.zCoord != z) return null;
        return (DataCableTile) tile;
    }

    void initialize(UUID player) {
        if (nodeId != null || invalidData != null
            || !valid(player)
            || worldObj == null
            || loadedAt(worldObj, xCoord, yCoord, zCoord) != this) return;
        nodeId = UUID.randomUUID();
        owner = player;
        faces = ALL_FACES;
        // TileEntity.markDirty also queries neighboring blocks, possibly across a chunk boundary.
        worldObj.markTileEntityChunkModified(xCoord, yCoord, zCoord, this);
    }

    UUID nodeId() {
        return nodeId;
    }

    boolean bind(UUID actor, IndustrialNetwork network) {
        if (nodeId == null || worldObj == null || loadedAt(worldObj, xCoord, yCoord, zCoord) != this) return false;
        IndustrialNetwork previous = network();
        if (previous != null && previous.isLoaded(nodeId)) return false;
        if (!network.bindAdjacentCable(actor, owner, node())) return false;
        link = new WeakReference<>(network);
        return true;
    }

    // Called only for a declared member resolved by loadedAt in the controller's world.
    boolean restore(IndustrialNetwork network, Node expected) {
        if (nodeId == null || !network.canEdit(owner) || !expected.matches(node())) return false;
        IndustrialNetwork previous = network();
        if (previous != null && previous.isLoaded(nodeId)) return false;
        link = new WeakReference<>(network);
        return true;
    }

    boolean connected() {
        IndustrialNetwork current = network();
        return current != null && current.connected(nodeId);
    }

    boolean unbind(UUID actor, IndustrialNetwork selected) {
        if (owner == null || !owner.equals(actor)
            || selected == null
            || !selected.canEdit(actor)
            || worldObj == null
            || loadedAt(worldObj, xCoord, yCoord, zCoord) != this) return false;
        NetworkRegistry registry = NetworkSavedData.get(worldObj);
        if (registry == null || registry.find(actor, node()) != selected) return false;
        selected.unbind(actor, nodeId);
        link = null;
        return true;
    }

    private IndustrialNetwork network() {
        return link == null ? null : link.get();
    }

    private Node node() {
        Pos pos = new Pos(worldObj.provider.dimensionId, xCoord, yCoord, zCoord);
        return new Node(nodeId, Kind.CABLE, pos, faces);
    }

    private void unload() {
        IndustrialNetwork current = network();
        link = null;
        if (current != null && current.isLoaded(nodeId)) current.setLoaded(nodeId, false);
    }

    @Override
    public void invalidate() {
        unload();
        if (nodeId != null && !isInvalid()) {
            NetworkRegistry registry = NetworkSavedData.get(worldObj);
            if (registry != null) registry.remove(owner, node());
        }
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        unload();
        super.onChunkUnload();
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        super.writeToNBT(tag);
        if (invalidData != null) {
            tag.setTag(DATA, invalidData.copy());
        } else if (nodeId != null) {
            NBTTagCompound data = new NBTTagCompound();
            data.setInteger("version", 1);
            data.setLong("nodeMost", nodeId.getMostSignificantBits());
            data.setLong("nodeLeast", nodeId.getLeastSignificantBits());
            data.setLong("ownerMost", owner.getMostSignificantBits());
            data.setLong("ownerLeast", owner.getLeastSignificantBits());
            data.setInteger("faces", faces);
            tag.setTag(DATA, data);
        }
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        unload();
        super.readFromNBT(tag);
        nodeId = owner = null;
        faces = 0;
        invalidData = tag.hasKey(DATA) ? tag.getTag(DATA)
            .copy() : null;
        if (!(invalidData instanceof NBTTagCompound)) return;
        NBTTagCompound data = (NBTTagCompound) invalidData;
        if (!data.hasKey("version", 3) || data.getInteger("version") != 1
            || !data.hasKey("nodeMost", 4)
            || !data.hasKey("nodeLeast", 4)
            || !data.hasKey("ownerMost", 4)
            || !data.hasKey("ownerLeast", 4)
            || !data.hasKey("faces", 3)) return;
        UUID id = new UUID(data.getLong("nodeMost"), data.getLong("nodeLeast"));
        UUID placedBy = new UUID(data.getLong("ownerMost"), data.getLong("ownerLeast"));
        int mask = data.getInteger("faces");
        if (!valid(id) || !valid(placedBy) || mask <= 0 || (mask & ~ALL_FACES) != 0) return;
        nodeId = id;
        owner = placedBy;
        faces = mask;
        invalidData = null;
    }

    private static boolean valid(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }
}
