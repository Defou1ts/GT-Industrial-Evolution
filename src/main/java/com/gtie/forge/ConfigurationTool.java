package com.gtie.forge;

import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork.Reading;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Explicit sneak-use for development diagnostics; never consumes energy or edits a machine. */
public final class ConfigurationTool extends Item {

    @Override
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
        if (!player.isSneaking() || world.isRemote || !world.blockExists(x, y, z)) return false;
        TileEntity tile = world.getTileEntity(x, y, z);
        if (!(tile instanceof IGregTechTileEntity)) return false;
        UUID owner = ((IGregTechTileEntity) tile).getOwnerUuid();
        if (owner == null || !owner.equals(player.getUniqueID())) {
            player.addChatMessage(new ChatComponentTranslation("gtie.diagnostic.denied"));
            return true;
        }
        Reading r = GtTelemetryAdapter.read(world, x, y, z);
        if (r == null) player.addChatMessage(new ChatComponentTranslation("gtie.diagnostic.unavailable"));
        else player.addChatMessage(
            new ChatComponentTranslation(
                r.active ? "gtie.diagnostic.active" : "gtie.diagnostic.idle",
                r.storedEU,
                r.capacityEU));
        return true;
    }
}
