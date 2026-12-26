package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

import gregtech.api.enums.Materials;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.implementations.MTECable;

/** Physical material in a surveyed +Z duct. Attachment flags do not establish live power flow. */
final class GalleryCopper {

    // Above both MachineFaces ranges. Bits 0..5 are D U N S W E.
    static final int BASE = 168;
    // GT5 5.09.54.265 cableGt01Copper. GallerySmoke checks the registered stack.
    static final int ID = 1366;

    private GalleryCopper() {}

    static boolean present(int code) {
        return code >= BASE && code < BASE + 64;
    }

    static int sample(BaseMetaPipeEntity pipe) {
        // GT pipes have no player UUID. Survey has already required edit access on every side.
        if (pipe.getMetaTileID() != ID || !pipe.canAccessData()
            || pipe.getTimer() <= 20
            || pipe.getColorization() >= 0
            || !(pipe.getMetaTileEntity() instanceof MTECable)) return Cell.UNSUPPORTED.ordinal();
        MTECable cable = (MTECable) pipe.getMetaTileEntity();
        if (cable.getBaseMetaTileEntity() != pipe || !cable.mInsulated
            || cable.mMaterial != Materials.Copper
            || cable.mVoltage != GalleryRoute.VOLTAGE
            || cable.mAmperage != GalleryRoute.AMPS
            || cable.mCableLossPerMeter != GalleryRoute.LOSS) return Cell.UNSUPPORTED.ordinal();
        int mask = 0;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            if (pipe.hasCoverAtSide(face)) return Cell.UNSUPPORTED.ordinal();
            if (cable.isConnectedAtSide(face)) mask |= bit(face);
        }
        return BASE + mask;
    }

    static int bit(ForgeDirection face) {
        return 1 << face.ordinal();
    }

    static final class Observation {

        private final byte[] visible;

        Observation(int width) {
            visible = new byte[width * 4];
        }

        boolean stable(int x, int y, int connections, int verified) {
            int index = 4 * x + y;
            int mask = connections & 63;
            byte observed = (byte) (BASE + mask);
            // A newly placed, disconnected cable may still display its placement face on the client.
            // PROJECT already checked the server's zero mask. Never count that local face as a link.
            if (observed == (byte) verified || visible[index] == 0 && verified == BASE && Integer.bitCount(mask) == 1)
                visible[index] = observed;
            return visible[index] == observed;
        }
    }

    static boolean duct(PlatformDraft plan, int x, int y, int z) {
        return GalleryRoute.supports(plan) && z == plan.depth - 1
            && x >= 1
            && x <= plan.width - 2
            && (y == 0 || y > 0 && y <= 3 && Gallery.shaft(plan, x, z));
    }
}
