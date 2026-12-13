package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Selection stays on the logical server. Item NBT never identifies or authorizes a network. */
public final class ConfigurationTool extends ServerInteractionItem {

    private static final int INTERVAL = 4;
    private final Map<EntityPlayer, Session> sessions = new WeakHashMap<>();

    private static final class Session {

        long nextUse;
        Pos root;
        int face;
        WeakReference<MTEIndustrialController> selection;
    }

    @Override
    boolean useOnServer(ItemStack stack, EntityPlayer player, World world, Pos pos, int side) {
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        MTEIndustrialController root = controller(tile);
        boolean cable = tile instanceof DataCableTile;
        boolean diagnostic = player.isSneaking() && tile instanceof IGregTechTileEntity;
        if (root == null && !cable && !diagnostic) return false;

        Session session = sessions.computeIfAbsent(player, ignored -> new Session());
        long now = world.getTotalWorldTime();
        if (now < session.nextUse) return true;
        session.nextUse = now + INTERVAL;
        if (root != null && !diagnostic) session.selection = null;
        if (!editable(player, world, pos, side, stack)) return tell(player, "gtie.tool.denied");
        if (diagnostic) return diagnose(player, world, (IGregTechTileEntity) tile, pos, side);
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

    private static MTEIndustrialController controller(TileEntity tile) {
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()) return null;
        IGregTechTileEntity base = (IGregTechTileEntity) tile;
        if (!base.canAccessData() || !(base.getMetaTileEntity() instanceof MTEIndustrialController)) return null;
        return (MTEIndustrialController) base.getMetaTileEntity();
    }

    private static boolean diagnose(EntityPlayer player, World world, IGregTechTileEntity machine, Pos pos, int side) {
        if (!player.getUniqueID()
            .equals(machine.getOwnerUuid())) return tell(player, "gtie.diagnostic.denied");
        Reading r = new GtTelemetryAdapter(world, player.getUniqueID())
            .diagnose(pos, ForgeDirection.getOrientation(side));
        if (r == null) return tell(player, "gtie.diagnostic.unavailable");
        return tell(player, r.active ? "gtie.diagnostic.active" : "gtie.diagnostic.idle", r.storedEU, r.capacityEU);
    }

}
