package com.gtie.forge;

import static gregtech.api.enums.MetaTileEntityIDs.CHEST_BUFFER_HV;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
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

    SectionOutput inspect(MTEBasicMachine machine, ForgeDirection inlet, ItemStack pending) {
        return SectionOutput.inspect(machine, buffer, inlet, pending);
    }

    // One distinct physical slot per product. In a nearly full buffer offer only whole cycles that fit together.
    FabricationPlan fit(FabricationPlan plan, ForgeDirection[] ports) {
        int[][] space = new int[2][host.getSizeInventory()];
        for (int i = 0; i < 2; i++) {
            if (!plan.includes(i)) continue;
            FabricationPlan.Lane lane = plan.lanes[i];
            ItemStack stack = lane.forecast;
            int perCycle = stack.stackSize / lane.cycles;
            ForgeDirection side = ports[1 - i];
            for (int slot : host.getAccessibleSlotsFromSide(side.ordinal())) {
                if (!buffer.isValidSlot(slot) || !host.canInsertItem(slot, stack.copy(), side.ordinal())) continue;
                ItemStack stored = host.getStackInSlot(slot);
                if (stored != null && (!BendingRecipe.plain(stored) || !stack.isItemEqual(stored))) continue;
                int room = Math.min(stack.getMaxStackSize(), host.getInventoryStackLimit())
                    - (stored == null ? 0 : stored.stackSize);
                space[i][slot] = Math.min(lane.cycles, room / perCycle);
            }
        }
        if (plan.single >= 0) {
            int limit = 0, slot = -1, spare = 0;
            for (int i = 0; i < space[plan.single].length; i++) {
                int count = space[plan.single][i];
                if (count > limit) {
                    spare = limit;
                    limit = count;
                    slot = i;
                } else spare = Math.max(spare, count);
            }
            if (limit == 0) return null;
            FabricationPlan result = plan.select(plan.single == 0 ? limit : 0, plan.single == 1 ? limit : 0);
            result.outputSlot = slot;
            result.spareCycles = spare;
            return result;
        }
        int bend = 0, wire = 0;
        for (int a = 0; a < space[0].length; a++) {
            if (space[0][a] <= 0) continue;
            for (int b = 0; b < space[1].length; b++) {
                if (a == b || space[1][b] <= 0 || space[0][a] + space[1][b] <= bend + wire) continue;
                bend = space[0][a];
                wire = space[1][b];
                if (bend == plan.lanes[0].cycles && wire == plan.lanes[1].cycles) return plan;
            }
        }
        return plan.limits(bend, wire);
    }
}
