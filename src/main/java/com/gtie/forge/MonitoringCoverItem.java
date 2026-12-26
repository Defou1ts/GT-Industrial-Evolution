package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.util.GTUtility;

/** Use the same face grid as the Configuration Tool. GT handles placement and item consumption. */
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
        if (!player.isSneaking()) return false;
        ForgeDirection clicked = ForgeDirection.getOrientation(side);
        ForgeDirection target = GTUtility.determineWrenchingSide(clicked, hitX, hitY, hitZ);
        if (((ConfigurationTool) GtieMod.configurationTool).handleCoverUse(player, stack, pos, clicked, target))
            return true;
        if (!(world.getTileEntity(pos.x, pos.y, pos.z) instanceof BaseMetaTileEntity)) return false;
        IGregTechTileEntity machine = GtTelemetryAdapter.ownedMachine(world, pos, player.getUniqueID());
        if (machine == null || target == ForgeDirection.UNKNOWN
            || !editable(player, world, pos, side, stack)
            || (target != clicked && !editable(player, world, pos, target.ordinal(), stack))) {
            return tell(player, "gtie.tool.denied");
        }
        if (target == clicked || !machine.hasCoverAtSide(clicked)) return false;

        // GT5 ignores the edge grid on occupied faces. Activate the target center once on the same
        // block, preserving GT's access, timer and cover checks without a second Forge interaction.
        if (!machine.hasCoverAtSide(target) && world.getBlock(pos.x, pos.y, pos.z) == GregTechAPI.sBlockMachines) {
            GregTechAPI.sBlockMachines
                .onBlockActivated(world, pos.x, pos.y, pos.z, player, target.ordinal(), 0.5F, 0.5F, 0.5F);
        }
        return true;
    }
}
