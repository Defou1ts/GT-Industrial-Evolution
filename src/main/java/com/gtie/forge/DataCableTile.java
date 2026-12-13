package com.gtie.forge;

import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork.Kind;

public final class DataCableTile extends NetworkTile {

    public DataCableTile() {
        super(Kind.CABLE, "gtieCable");
    }

    static DataCableTile loadedAt(World world, int x, int y, int z) {
        return (DataCableTile) NetworkTile.loadedAt(world, x, y, z, Kind.CABLE);
    }
}
