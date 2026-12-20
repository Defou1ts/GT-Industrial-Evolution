package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.List;

import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Validate the actual Forge interaction before handling it or handing it to GregTech. */
public abstract class ServerInteractionItem extends Item {

    private static final int RANGE_SQUARED = 8 * 8;
    private WeakReference<PlayerInteractEvent> click;

    @Override
    @SideOnly(Side.CLIENT)
    public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
        String key = getUnlocalizedName(stack) + ".guide.";
        int count = this == GtieMod.configurationTool ? 11 : 4;
        for (int i = 1; i <= count; i++) lines.add(I18n.format(key + i));
    }

    @Override
    public boolean canItemEditBlocks() {
        // In 1.7.10 the Item default grants canPlayerEdit even when the player lacks allowEdit.
        return false;
    }

    // Forge 1.7.10 calls onItemUseFirst before testing useItem/useBlock. Check the final result of
    // the actual event in the item callback, without firing a second interaction or retaining a world.
    @SubscribeEvent(receiveCanceled = true)
    public void observeClick(PlayerInteractEvent event) {
        if (event.world == null || event.world.isRemote || event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK)
            return;
        ItemStack held = event.entityPlayer.getHeldItem();
        click = held != null && held.getItem() == this ? new WeakReference<>(event) : null;
    }

    @Override
    public final boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z,
        int side, float hitX, float hitY, float hitZ) {
        // The client sends its ordinary right-click packet only when this hook returns false.
        if (world.isRemote) return false;
        PlayerInteractEvent event = click == null ? null : click.get();
        click = null;
        if (!(player instanceof EntityPlayerMP) || player.worldObj != world
            || player.dimension != world.provider.dimensionId
            || !player.isEntityAlive()
            || stack == null
            || stack != player.getHeldItem()
            || stack.getItem() != this
            || stack.stackSize < 1
            || stack.stackSize > stack.getMaxStackSize()
            || side < 0
            || side > 5
            || event == null
            || event.entityPlayer != player
            || event.world != world
            || event.face != side
            || event.x != x
            || event.y != y
            || event.z != z
            || event.isCanceled()
            || event.useBlock == Result.DENY
            || event.useItem == Result.DENY
            || !(player.getDistanceSq(x + 0.5, y + 0.5, z + 0.5) <= RANGE_SQUARED)
            || !world.blockExists(x, y, z)) return true;

        if (!(hitX >= 0 && hitX <= 1 && hitY >= 0 && hitY <= 1 && hitZ >= 0 && hitZ <= 1)) return true;
        return useOnServer(stack, player, world, new Pos(player.dimension, x, y, z), side, hitX, hitY, hitZ);
    }

    abstract boolean useOnServer(ItemStack stack, EntityPlayer player, World world, Pos pos, int side, float hitX,
        float hitY, float hitZ);

    static boolean editable(EntityPlayer player, World world, Pos pos, int side, ItemStack stack) {
        return pos.dimension == world.provider.dimensionId && world.blockExists(pos.x, pos.y, pos.z)
            && world.canMineBlock(player, pos.x, pos.y, pos.z)
            && player.canPlayerEdit(pos.x, pos.y, pos.z, side, stack);
    }

    static boolean tell(EntityPlayer player, String key, Object... args) {
        player.addChatComponentMessage(new ChatComponentTranslation(key, args));
        return true;
    }
}
