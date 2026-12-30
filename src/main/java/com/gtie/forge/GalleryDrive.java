package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.forge.Survey.Cell;

import appeng.api.config.SecurityPermissions;
import appeng.api.networking.IGridNode;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.parts.IPart;
import appeng.api.util.AECableType;
import appeng.api.util.AEColor;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.parts.networking.PartCableGlass;
import appeng.tile.networking.TileCableBus;
import appeng.tile.storage.TileDrive;

/** Optional AE2 boundary. Read existing active nodes only. Do not wake a grid for a survey. */
final class GalleryDrive {

    private GalleryDrive() {}

    static int sample(TileEntity tile, EntityPlayer player) {
        return sample(tile, player, false);
    }

    static int sample(TileEntity tile, EntityPlayer player, boolean fullGlass) {
        TileDrive drive = tile instanceof TileDrive ? (TileDrive) tile : null;
        PartCableGlass cable = plain(tile);
        if (drive == null && cable == null) return Cell.UNSUPPORTED.ordinal();
        AENetworkProxy proxy = drive != null ? drive.getProxy() : cable.getProxy();
        try {
            if (proxy == null || !proxy.isActive()) return Cell.UNSUPPORTED.ordinal();
            // rv3-beta-1095 isActive() returns false for a null node. Read it immediately
            // on the server thread before any permission callbacks so getNode cannot create one.
            IGridNode node = cable == null ? null : proxy.getNode();
            if (!authorized(proxy.getSecurity(), player)) return Cell.PRIVATE.ordinal();
            if (cable != null) {
                int mask = 0;
                for (ForgeDirection side : node.getConnectedSides()) {
                    if (side == ForgeDirection.UNKNOWN) return Cell.UNSUPPORTED.ordinal();
                    mask |= side.flag;
                }
                return fullGlass ? CampusFeed.GLASS + mask : GalleryRoute.encodeGlass(mask);
            }
            int down = accepts(drive, proxy, ForgeDirection.DOWN) ? 1 : 0;
            int up = accepts(drive, proxy, ForgeDirection.UP) ? 2 : 0;
            return down + up == 0 ? Cell.UNSUPPORTED.ordinal() : GalleryRoute.DRIVE + down + up;
        } catch (GridAccessException unavailable) {
            return Cell.UNSUPPORTED.ordinal();
        }
    }

    static boolean authorized(ISecurityGrid grid, EntityPlayer player) {
        return MeStock.authorized(grid, player) && grid.hasPermission(player, SecurityPermissions.BUILD);
    }

    private static PartCableGlass plain(Object tile) {
        if (!(tile instanceof TileCableBus)) return null;
        TileCableBus bus = (TileCableBus) tile;
        if (bus.isInvalid()) return null;
        IPart part = bus.getPart(ForgeDirection.UNKNOWN);
        if (part == null || part.getClass() != PartCableGlass.class) return null;
        PartCableGlass cable = (PartCableGlass) part;
        if (cable.getTile() != bus || cable.getCableColor() != AEColor.Transparent
            || cable.getCableConnectionType() != AECableType.GLASS
            || !bus.getFacadeContainer()
                .isEmpty())
            return null;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (bus.getPart(face) != null) return null;
        return cable;
    }

    // Client render data may invalidate a projection. It cannot establish power, permissions or channels.
    static boolean visible(Object tile, int verified) {
        int mask = visibleMask(tile);
        return mask >= 0 && GalleryRoute.encodeGlass(mask) == verified;
    }

    static int visibleMask(Object tile) {
        PartCableGlass cable = plain(tile);
        if (cable == null) return -1;
        int mask = 0;
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) if (cable.isConnected(face)) mask |= face.flag;
        return mask;
    }

    private static boolean accepts(TileDrive drive, AENetworkProxy proxy, ForgeDirection face) {
        AECableType type = drive.getCableConnectionType(face);
        return type != null && type != AECableType.NONE
            && proxy.getConnectableSides()
                .contains(face);
    }
}
