package com.gtie.forge;

import static gregtech.api.enums.MetaTileEntityIDs.CHEST_BUFFER_HV;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.tileentities.automation.MTEChestBuffer;

/** The GT buffer and the two native auto-outputs own the entire delivery path. GTIE only checks admission. */
final class FabricationOutlet {

    final BaseMetaTileEntity host;
    private final MTEChestBuffer buffer;

    FabricationOutlet(BaseMetaTileEntity host) {
        this.host = host;
        buffer = (MTEChestBuffer) host.getMetaTileEntity();
    }

    boolean ready(EntityPlayer player) {
        return host.getMetaTileID() == CHEST_BUFFER_HV.ID && host.getMetaTileEntity() == buffer
            && buffer.getBaseMetaTileEntity() == host
            && player.getUniqueID()
                .equals(host.getOwnerUuid())
            && host.isUseableByPlayer(player)
            && host.isAllowedToWork()
            && host.getBackFacing() == ForgeDirection.DOWN;
    }

    // Each forecast fits one stack. Require distinct usable slots even if both could fit the last empty slot.
    boolean accepts(FabricationPlan plan, ForgeDirection[] ports) {
        int choices = 0;
        for (int i = 0; i < 2; i++) {
            ItemStack stack = plan.lanes[i].forecast;
            ForgeDirection side = ports[1 - i];
            int candidates = 0;
            for (int slot : host.getAccessibleSlotsFromSide(side.ordinal())) {
                if (!buffer.isValidSlot(slot) || !host.canInsertItem(slot, stack.copy(), side.ordinal())) continue;
                ItemStack stored = host.getStackInSlot(slot);
                if (stored != null && (!BendingRecipe.plain(stored) || !stack.isItemEqual(stored)
                    || stored.stackSize + stack.stackSize > stack.getMaxStackSize())) continue;
                candidates |= 1 << slot;
            }
            if (candidates == 0) return false;
            choices |= candidates;
        }
        return Integer.bitCount(choices) >= 2;
    }
}
