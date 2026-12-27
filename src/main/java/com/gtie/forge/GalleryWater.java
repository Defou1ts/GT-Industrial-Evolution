package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtie.forge.Survey.Cell;

import gregtech.api.enums.Materials;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEFluidPipe;
import gregtech.common.tileentities.storage.MTESuperTank;

/** A single dedicated water path. Read the owned hosts directly, never simulate fill or drain. */
final class GalleryWater {

    // GT5 5.09.54.265 LoaderMetaPipeEntities, pipeMedium Bronze. The GT tooltip uses mCapacity * 20.
    static final int ID = 5122, RATE = 2400;
    static final int TANK = 250;
    private static final int PIPE = 106;

    private GalleryWater() {}

    static boolean tank(int code) {
        return code >= TANK && code < TANK + 4;
    }

    private static boolean water(FluidStack stack, int capacity) {
        return stack != null && stack.getFluid() == FluidRegistry.WATER
            && stack.tag == null
            && stack.amount > 0
            && stack.amount <= capacity;
    }

    static int source(BaseMetaTileEntity host, Cell state) {
        if (!(host.getMetaTileEntity() instanceof MTESuperTank)) return state.ordinal();
        MTESuperTank tank = (MTESuperTank) host.getMetaTileEntity();
        ForgeDirection face = host.getFrontFacing();
        if (host.getTimer() <= 20 || face == null
            || face.offsetY == 0
            || host.hasCoverAtSide(face)
            || !tank.isOutputFluid()
            || tank.isVoidFluidPart()
            || tank.isVoidFluidFull()
            || !water(tank.getDrainableStack(), tank.getRealCapacity())) return state.ordinal();
        return TANK + (face == ForgeDirection.UP ? 2 : 0) + (state == Cell.ACTIVE ? 1 : 0);
    }

    // Called only for an MV machine with horizontal panel/output and uncovered vertical faces.
    static boolean accepts(BaseMetaTileEntity host, MTEBasicMachine machine) {
        if (host.getMetaTileID() != MetaTileEntityIDs.CHEMICAL_BATH_MV.ID || !machine.isLiquidInput(ForgeDirection.UP)
            || !machine.isLiquidInput(ForgeDirection.DOWN)
            || machine.getCapacity() != BathQuote.MV_CAPACITY) return false;
        FluidStack held = machine.getFillableStack();
        return (held == null || water(held, BathQuote.MV_CAPACITY - 1))
            && machine.isFluidInputAllowed(new FluidStack(FluidRegistry.WATER, 1));
    }

    // Same D U W E plane as ME glass, with no junctions. 12 (W+E) is the highest valid mask.
    static boolean pipe(int code) {
        return code >= PIPE && code <= PIPE + 12 && Integer.bitCount(code - PIPE) <= 2;
    }

    static int encode(int mask) {
        if ((mask & ~0x33) != 0 || Integer.bitCount(mask) > 2) return Cell.UNSUPPORTED.ordinal();
        return PIPE + ((mask & 3) | ((mask & 48) >> 2));
    }

    static int connections(int code) {
        int faces = code - PIPE;
        return (faces & 3) | ((faces & 12) << 2);
    }

    static int sample(BaseMetaPipeEntity host) {
        return sample(host, false);
    }

    static int sample(BaseMetaPipeEntity host, boolean fullFaces) {
        if (!host.canAccessData() || host.getTimer() <= 20
            || host.getColorization() >= 0
            || !(host.getMetaTileEntity() instanceof MTEFluidPipe)) return Cell.UNSUPPORTED.ordinal();
        MTEFluidPipe pipe = (MTEFluidPipe) host.getMetaTileEntity();
        if (pipe.getBaseMetaTileEntity() != host || pipe.mMaterial != Materials.Bronze
            || pipe.mCapacity * 20 != RATE
            || pipe.mPipeAmount != 1
            || pipe.mHeatResistance != 2000
            || pipe.mFluids.length != 1
            || pipe.mFluids[0] != null && !water(pipe.mFluids[0], pipe.getCapacity()))
            return Cell.UNSUPPORTED.ordinal();
        int mask = 0;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            if (host.hasCoverAtSide(face) || pipe.isInputDisabledAtSide(face)) return Cell.UNSUPPORTED.ordinal();
            if (pipe.isConnectedAtSide(face)) mask |= face.flag;
        }
        return fullFaces ? CampusFeed.BRONZE + mask : encode(mask);
    }
}
