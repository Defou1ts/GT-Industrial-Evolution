package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEItemPipe;
import gregtech.common.tileentities.automation.MTEChestBuffer;

/** A dedicated, unbranched item path. Read only the authorized hosts, never call GT transfer or simulate insertion. */
final class GalleryItems {

    // GT5 5.09.54.265, LoaderMetaPipeEntities: tin starts at 5589, medium is the third entry.
    static final int ID = 5591, TICKS = 40;

    // In the qualified MV face range the four vertical-output pairs per panel are impossible.
    // Reuse those four rows for empty pipe masks. Equal panel/output pairs are also impossible.
    private static final int FIRST = 120, ROW = 12;
    static final int DOWN = 124, UP = 138, INLET = 152;

    private GalleryItems() {}

    static boolean buffer(int code) {
        int id = code & ~1;
        return id == DOWN || id == UP || id == INLET;
    }

    // GT Chest Buffer pushes through its BACK. Reserve a sideways outlet on the receiving buffer.
    static int contact(BaseMetaTileEntity host, Cell state) {
        if (host.getMetaTileID() != MetaTileEntityIDs.CHEST_BUFFER_LV.ID
            || !(host.getMetaTileEntity() instanceof MTEChestBuffer)
            || host.getTimer() <= 20
            || !host.isAllowedToWork()) return state.ordinal();
        MTEChestBuffer buffer = (MTEChestBuffer) host.getMetaTileEntity();
        ForgeDirection out = host.getBackFacing();
        if (out == null || out == ForgeDirection.UNKNOWN
            || host.hasCoverAtSide(out)
            || !buffer.isOutputFacing(out)
            || host.getColorization() >= 0) return state.ordinal();
        int active = state == Cell.ACTIVE ? 1 : 0;
        if (out.offsetY != 0) return (out == ForgeDirection.DOWN ? DOWN : UP) + active;
        if (host.hasCoverAtSide(ForgeDirection.UP) || host.hasCoverAtSide(ForgeDirection.DOWN)
            || !buffer.isInputFacing(ForgeDirection.UP)
            || !buffer.isInputFacing(ForgeDirection.DOWN)) return state.ordinal();
        return INLET + active;
    }

    static boolean pipe(int code) {
        int index = code - FIRST;
        return index >= 0 && index < 4 * ROW
            && index % ROW < 4
            && Integer.bitCount(index / ROW) + Integer.bitCount(index % ROW) <= 2;
    }

    static int encode(int mask) {
        if ((mask & ~0x33) != 0 || Integer.bitCount(mask) > 2) return Cell.UNSUPPORTED.ordinal();
        return FIRST + (mask >> 4) * ROW + (mask & 3);
    }

    static int connections(int code) {
        int index = code - FIRST;
        return ((index / ROW) << 4) | (index % ROW);
    }

    static int sample(BaseMetaPipeEntity host) {
        return sample(host, false);
    }

    static int sample(BaseMetaPipeEntity host, boolean fullFaces) {
        if (!host.canAccessData() || host.getTimer() <= 20
            || host.getColorization() >= 0
            || !(host.getMetaTileEntity() instanceof MTEItemPipe)) return Cell.UNSUPPORTED.ordinal();
        MTEItemPipe pipe = (MTEItemPipe) host.getMetaTileEntity();
        if (pipe.getBaseMetaTileEntity() != host || pipe.mMaterial != Materials.Tin
            || pipe.mIsRestrictive
            || pipe.getPipeCapacity() != 1
            || pipe.mTickTime != TICKS
            || pipe.getStackInSlot(0) != null) return Cell.UNSUPPORTED.ordinal();
        int mask = 0;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            if (host.hasCoverAtSide(face)) return Cell.UNSUPPORTED.ordinal();
            if (pipe.isConnectedAtSide(face)) mask |= face.flag;
        }
        return fullFaces ? CampusFeed.TIN + mask : encode(mask);
    }
}
