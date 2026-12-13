package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;

import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Selection stays on the logical server. Item NBT never identifies or authorizes a network. */
public final class ConfigurationTool extends Item {

    private static final int RANGE_SQUARED = 8 * 8;
    private static final int INTERVAL = 4;
    private final Map<EntityPlayer, Session> sessions = new WeakHashMap<>();
    private WeakReference<PlayerInteractEvent> click;

    private static final class Session {

        long nextUse;
        Pos root;
        int face;
        WeakReference<MTEIndustrialController> selection;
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
    public boolean onItemUseFirst(ItemStack stack, EntityPlayer player, World world, int x, int y, int z, int side,
        float hitX, float hitY, float hitZ) {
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
            || stack.stackSize != 1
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

        TileEntity tile = world.getTileEntity(x, y, z);
        MTEIndustrialController root = controller(tile);
        boolean cable = tile instanceof DataCableTile;
        boolean diagnostic = player.isSneaking() && tile instanceof IGregTechTileEntity;
        if (root == null && !cable && !diagnostic) return false;

        Session session = sessions.computeIfAbsent(player, ignored -> new Session());
        long now = world.getTotalWorldTime();
        if (now < session.nextUse) return true;
        session.nextUse = now + INTERVAL;
        Pos pos = new Pos(player.dimension, x, y, z);
        if (root != null && !diagnostic) session.selection = null;
        if (!editable(player, world, pos, side, stack)) return tell(player, "gtie.tool.denied");
        if (diagnostic) return diagnose(player, world, (IGregTechTileEntity) tile, pos);
        UUID actor = player.getUniqueID();
        if (root != null) {
            if (!root.canConfigure(actor)) return tell(player, "gtie.tool.denied");
            session.root = pos;
            session.face = side;
            session.selection = new WeakReference<>(root);
            return tell(player, "gtie.tool.selected");
        }

        MTEIndustrialController selected = session.selection == null ? null : session.selection.get();
        Pos target = session.root;
        if (selected == null || !editable(player, world, target, session.face, stack)
            || controller(world.getTileEntity(target.x, target.y, target.z)) != selected
            || !selected.canConfigure(actor)) {
            session.selection = null;
            return tell(player, "gtie.tool.select");
        }
        if (player.isSneaking()) {
            return tell(player, selected.unbindCable(actor, pos) ? "gtie.tool.unbound" : "gtie.tool.rejected");
        }
        if (!selected.topologyReady()) return tell(player, "gtie.tool.updating");
        return tell(player, selected.bindCable(actor, pos) ? "gtie.tool.bound" : "gtie.tool.rejected");
    }

    private static boolean editable(EntityPlayer player, World world, Pos pos, int side, ItemStack stack) {
        return pos.dimension == world.provider.dimensionId && world.blockExists(pos.x, pos.y, pos.z)
            && world.canMineBlock(player, pos.x, pos.y, pos.z)
            && player.canPlayerEdit(pos.x, pos.y, pos.z, side, stack);
    }

    private static MTEIndustrialController controller(TileEntity tile) {
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!base.canAccessData() || !(base.getMetaTileEntity() instanceof MTEIndustrialController)) return null;
        return (MTEIndustrialController) base.getMetaTileEntity();
    }

    private static boolean diagnose(EntityPlayer player, World world, IGregTechTileEntity machine, Pos pos) {
        if (!player.getUniqueID()
            .equals(machine.getOwnerUuid())) return tell(player, "gtie.diagnostic.denied");
        Reading r = GtTelemetryAdapter.read(world, pos.x, pos.y, pos.z);
        if (r == null) return tell(player, "gtie.diagnostic.unavailable");
        return tell(player, r.active ? "gtie.diagnostic.active" : "gtie.diagnostic.idle", r.storedEU, r.capacityEU);
    }

    private static boolean tell(EntityPlayer player, String key, Object... args) {
        player.addChatComponentMessage(new ChatComponentTranslation(key, args));
        return true;
    }
}
