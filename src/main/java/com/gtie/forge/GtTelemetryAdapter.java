package com.gtie.forge;

import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork.Reading;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** No mutation, no chunk loading; caller must execute on the logical server. */
public final class GtTelemetryAdapter {

    private GtTelemetryAdapter() {}

    public static Reading read(World world, int x, int y, int z) {
        if (world == null || world.isRemote || y < 0 || y >= world.getHeight() || !world.blockExists(x, y, z))
            return null;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return null;
        IGregTechTileEntity machine = (IGregTechTileEntity) tile;
        if (!machine.canAccessData() || machine.getMetaTileEntity() == null) return null;
        long capacity = machine.getEUCapacity();
        long stored = machine.getStoredEU();
        if (capacity < 0 || stored < 0 || stored > capacity) return null;
        return new Reading(machine.isActive(), stored, capacity);
    }
}
