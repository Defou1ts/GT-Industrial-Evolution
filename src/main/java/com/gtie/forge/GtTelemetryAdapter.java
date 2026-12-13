package com.gtie.forge;

import java.util.UUID;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.TelemetryPort;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.covers.Cover;

/** Server thread only. Revalidate the loaded host, owner and installed face on every read. */
final class GtTelemetryAdapter implements TelemetryPort {

    private final World world;
    private final UUID owner;

    GtTelemetryAdapter(World world, UUID owner) {
        this.world = world;
        this.owner = owner;
    }

    static IGregTechTileEntity ownedMachine(World world, Pos pos, UUID owner) {
        if (world == null || world.isRemote
            || owner == null
            || (owner.getMostSignificantBits() == 0 && owner.getLeastSignificantBits() == 0)
            || pos == null
            || world.provider.dimensionId != pos.dimension
            || pos.y < 0
            || pos.y >= world.getHeight()
            || !world.blockExists(pos.x, pos.y, pos.z)) return null;
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != pos.x
            || tile.yCoord != pos.y
            || tile.zCoord != pos.z) return null;
        IGregTechTileEntity machine = (IGregTechTileEntity) tile;
        if (machine.isDead() || !machine.canAccessData()
            || !owner.equals(machine.getOwnerUuid())
            || machine.getMetaTileEntity() == null
            || machine.getMetaTileEntity()
                .getBaseMetaTileEntity() != machine)
            return null;
        return machine;
    }

    private static UUID installedId(IGregTechTileEntity machine, ForgeDirection side) {
        if (!(machine instanceof BaseMetaTileEntity) || side == null || side == ForgeDirection.UNKNOWN) return null;
        Cover cover = machine.getCoverAtSide(side);
        if (!(cover instanceof MonitoringCover) || !cover.isValid()
            || cover.getTile() != machine
            || cover.getSide() != side) return null;
        return ((MonitoringCover) cover).nodeId();
    }

    Node sensorAt(Pos pos, ForgeDirection side) {
        UUID id = installedId(ownedMachine(world, pos, owner), side);
        return id == null ? null : new Node(id, Kind.SENSOR, pos, side.flag);
    }

    @Override
    public Reading read(Node sensor) {
        if (sensor == null || sensor.kind != Kind.SENSOR) return null;
        IGregTechTileEntity machine = ownedMachine(world, sensor.pos, owner);
        ForgeDirection face = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces));
        return sensor.id.equals(installedId(machine, face)) ? sample(machine) : null;
    }

    // Preserve owner-only hand diagnostics on bare machines without granting network access.
    Reading diagnose(Pos pos, ForgeDirection side) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        if (machine == null || side == null || side == ForgeDirection.UNKNOWN) return null;
        if (machine.getCoverAtSide(side) instanceof MonitoringCover && installedId(machine, side) == null) return null;
        return sample(machine);
    }

    private static Reading sample(IGregTechTileEntity machine) {
        long capacity = machine.getEUCapacity();
        long stored = machine.getStoredEU();
        if (capacity < 0 || stored < 0 || stored > capacity) return null;
        return new Reading(machine.isActive(), stored, capacity);
    }
}
