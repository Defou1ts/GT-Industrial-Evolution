package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.util.AECableType;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.tile.storage.TileDrive;

/** Optional AE2 boundary. AENetworkProxy.getNode can create a node, so never call it during a survey. */
final class GalleryDrive {

    private GalleryDrive() {}

    static int sample(TileEntity tile, EntityPlayer player) {
        if (!(tile instanceof TileDrive)) return Cell.UNSUPPORTED.ordinal();
        TileDrive drive = (TileDrive) tile;
        AENetworkProxy proxy = drive.getProxy();
        try {
            if (proxy == null || !proxy.isActive()) return Cell.UNSUPPORTED.ordinal();
            ISecurityGrid grid = proxy.getSecurity();
            if (!MeStock.authorized(grid, player) || !grid.hasPermission(player, SecurityPermissions.BUILD))
                return Cell.PRIVATE.ordinal();
            int down = accepts(drive, proxy, ForgeDirection.DOWN) ? 1 : 0;
            int up = accepts(drive, proxy, ForgeDirection.UP) ? 2 : 0;
            return down + up == 0 ? Cell.UNSUPPORTED.ordinal() : GalleryRoute.DRIVE + down + up;
        } catch (GridAccessException unavailable) {
            return Cell.UNSUPPORTED.ordinal();
        }
    }

    private static boolean accepts(TileDrive drive, AENetworkProxy proxy, ForgeDirection face) {
        AECableType type = drive.getCableConnectionType(face);
        return type != null && type != AECableType.NONE
            && proxy.getConnectableSides()
                .contains(face);
    }
}
