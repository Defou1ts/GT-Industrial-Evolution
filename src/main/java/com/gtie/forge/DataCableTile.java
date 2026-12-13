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

/** Passive server-side node. Only identity and ports survive a world reload. */
public final class DataCableTile extends TileEntity {

    private static final String DATA = "gtieCable";
    private static final int ALL_FACES = 63;

    private UUID nodeId, owner;
    private int faces;
    private NBTBase invalidData;
    // The controller owns the ephemeral graph. A cable must not keep an abandoned network alive.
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
        if (previous != null && previous.controllerLoaded()) return false;
        Pos pos = new Pos(worldObj.provider.dimensionId, xCoord, yCoord, zCoord);
        if (!network.bindAdjacentCable(actor, owner, new Node(nodeId, Kind.CABLE, pos, faces))) return false;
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
            || selected != network()
            || !selected.canEdit(actor)
            || worldObj == null
            || loadedAt(worldObj, xCoord, yCoord, zCoord) != this) return false;
        detach();
        return true;
    }

    private IndustrialNetwork network() {
        return link == null ? null : link.get();
    }

    private void detach() {
        IndustrialNetwork current = network();
        link = null;
        if (current != null) current.unbind(owner, nodeId);
    }

    @Override
    public void invalidate() {
        detach();
        super.invalidate();
    }

    @Override
    public void onChunkUnload() {
        detach();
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
        detach();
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
