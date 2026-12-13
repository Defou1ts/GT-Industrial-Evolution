package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** GT handles the effective face, placement and item consumption after the server authorizes the player. */
final class MonitoringCoverItem extends ServerInteractionItem {

    @Override
    public boolean doesSneakBypassUse(World world, int x, int y, int z, EntityPlayer player) {
        // Skip client prediction. PlayerControllerMP still sends the standard right-click packet.
        return !world.isRemote && world.blockExists(x, y, z)
            && world.getTileEntity(x, y, z) instanceof BaseMetaTileEntity;
    }

    @Override
    boolean useOnServer(ItemStack stack, EntityPlayer player, World world, Pos pos, int side, float hitX, float hitY,
        float hitZ) {
        if (!player.isSneaking() || !(world.getTileEntity(pos.x, pos.y, pos.z) instanceof BaseMetaTileEntity))
            return false;
        if (!editable(player, world, pos, side, stack)
            || GtTelemetryAdapter.ownedMachine(world, pos, player.getUniqueID()) == null) {
            return tell(player, "gtie.tool.denied");
        }
        return false;
    }
}
