package com.gtie.forge;

import static com.gtie.forge.RecipeSmoke.TRANSCEIVERS;
import static com.gtie.forge.SurvivalClientSmoke.MK;
import static com.gtie.forge.SurvivalClientSmoke.check;

import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.util.MovingObjectPosition;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.widgets.slot.ModularSlot;

import betterquesting.api.questing.IQuest;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.common.gui.modularui.util.MachineModularSlot;

/** One ordinary Use and two left clicks. Each click waits for the previous server-side result. */
final class SurvivalAssemblerSmoke {

    private enum Step {
        OPEN,
        TAKE,
        HOLD,
        STORE,
        CLOSE
    }

    // The server publishes the target and the next allowed action. Never share a live container between threads.
    private volatile Step next;
    private UUID owner;
    private int x, y, z, window;
    private BaseMetaTileEntity tile;
    private ItemStack initialSlotZero;
    private long energy;
    private double homeX, homeY, homeZ;
    private boolean clicked;
    private int heldTicks;

    void start(EntityPlayerMP player, BaseMetaTileEntity assembler) {
        tile = assembler;
        owner = player.getUniqueID();
        energy = tile.getStoredEU();
        initialSlotZero = ItemStack.copyItemStack(player.inventory.getStackInSlot(0));
        x = tile.getXCoord();
        y = tile.getYCoord();
        z = tile.getZCoord();
        homeX = player.posX;
        homeY = player.posY;
        homeZ = player.posZ;
        check(
            !tile.isUseableByPlayer(player) && player.openContainer == player.inventoryContainer,
            "distant Assembler");
        check(
            player.worldObj.blockExists(x, y, z - 2) && player.worldObj.isAirBlock(x, y - 1, z - 2)
                && player.worldObj.isAirBlock(x, y, z - 2)
                && player.worldObj.isAirBlock(x, y + 1, z - 2)
                && player.worldObj.setBlock(x, y - 1, z - 2, Blocks.stone),
            "empty Assembler platform");
        player.playerNetServerHandler.setPlayerLocation(x + 0.5, y, z - 1.5, 0, 0);
        verify(player, Step.OPEN);
        next = Step.OPEN;
    }

    void interact(PlayerInteractEvent event) {
        check(
            next == Step.OPEN && !clicked
                && owner.equals(event.entityPlayer.getUniqueID())
                && event.entityPlayer.inventory.currentItem == MK
                && event.entityPlayer.getHeldItem() == null
                && !event.entityPlayer.isSneaking()
                && event.x == x
                && event.y == y
                && event.z == z
                && event.face == ForgeDirection.NORTH.ordinal()
                && tile.isUseableByPlayer(event.entityPlayer),
            "owner opening the LV Assembler");
        clicked = true;
    }

    boolean collected(EntityPlayerMP player, IQuest quest) {
        if (clicked && player.openContainer != player.inventoryContainer) {
            ModularContainer container = container(player);
            check(container.canInteractWith(player), "usable Assembler window");
            if (next == Step.OPEN) {
                window = container.windowId;
                next = Step.TAKE;
            }
            check(window > 0 && container.windowId == window, "same Assembler window");
        } else {
            check(!clicked || next == Step.CLOSE, "premature Assembler close");
        }
        if (next == Step.TAKE && player.inventory.getItemStack() != null) {
            next = Step.HOLD;
        }
        // Span a scheduled BQ inventory check while the output is only on the cursor.
        if (next == Step.HOLD && ++heldTicks > 20) {
            System.out.println("GTIE Survival kit: eight on cursor for 20 ticks without LV credit");
            next = Step.STORE;
        }
        if (next == Step.STORE && player.inventory.getItemStack() == null) next = Step.CLOSE;
        verify(player, next);
        if (next != Step.CLOSE) {
            check(
                !quest.isComplete(owner) && !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "premature LV credit");
            return false;
        }
        if (!closed || player.openContainer != player.inventoryContainer || !quest.isComplete(owner)) return false;
        check(
            quest.getTasks()
                .getValue(0)
                .isComplete(owner),
            "LV retrieval task");
        player.playerNetServerHandler.setPlayerLocation(homeX, homeY, homeZ, 0, 0);
        check(!tile.isUseableByPlayer(player), "back at network site");
        System.out.println(
            "GTIE PASS: LV Assembler window " + window
                + ", eight transceivers retained, "
                + energy
                + " EU, one retrieval");
        next = null;
        return true;
    }

    private void verify(EntityPlayerMP player, Step step) {
        check(
            owner.equals(player.getUniqueID()) && owner.equals(tile.getOwnerUuid())
                && tile.isUseableByPlayer(player)
                && tile.getStoredEU() == energy,
            "Assembler owner, distance and EU");
        MTEBasicMachine machine = (MTEBasicMachine) tile.getMetaTileEntity();
        check(
            stack(tile.getStackInSlot(machine.getOutputSlot()), step == Step.OPEN || step == Step.TAKE),
            "LV Assembler output at " + step);
        check(
            stack(player.inventory.getItemStack(), step == Step.HOLD || step == Step.STORE),
            "server cursor at " + step);
        check(
            ItemStack.areItemStacksEqual(initialSlotZero, player.inventory.getStackInSlot(0)),
            "starter slot changed");
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack item = player.inventory.getStackInSlot(i);
            if (i == TRANSCEIVERS) check(stack(item, step == Step.CLOSE), "owner stack at " + step);
            else check(item == null || item.getItem() != GtieMod.dataTransceiver, "duplicate transceivers");
        }
    }

    private static boolean stack(ItemStack actual, boolean full) {
        return ItemStack.areItemStacksEqual(actual, full ? new ItemStack(GtieMod.dataTransceiver, 8) : null);
    }

    private ModularContainer container(EntityPlayer player) {
        check(player.openContainer instanceof ModularContainer, "ModularUI2 Assembler");
        ModularContainer menu = (ModularContainer) player.openContainer;
        check(
            menu.getPlayer() == player && menu.getGuiData() instanceof PosGuiData
                && ((PosGuiData) menu.getGuiData()).getTileEntity() == player.worldObj.getTileEntity(x, y, z),
            "Assembler window target");
        return menu;
    }

    // Client thread only, except for the close acknowledgement to the server.
    private Step sent;
    private GuiContainerWrapper rendered;
    private volatile boolean closed;

    void drawn(GuiScreen screen) {
        if (next != null && rendered == null && screen instanceof GuiContainerWrapper)
            rendered = (GuiContainerWrapper) screen;
    }

    boolean client(Minecraft mc) {
        Step step = next;
        if (step == null) return false;
        if (step == sent || step == Step.HOLD) return true;
        EntityPlayer player = mc.thePlayer;
        check(owner.equals(player.getUniqueID()) && !mc.playerController.isInCreativeMode(), "local Assembler owner");
        if (step == Step.OPEN) {
            if (!player.onGround || mc.currentScreen != null || player.getDistanceSq(x + 0.5, y, z - 1.5) > 4)
                return true;
            // The starter manual can occupy slot zero. Select the still-empty MK I slot.
            if (player.inventory.currentItem != MK) {
                KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[MK].getKeyCode());
                return true;
            }
            check(player.getHeldItem() == null && player.inventory.getItemStack() == null, "empty hands");
            player.rotationYaw = 0;
            player.rotationPitch = (float) Math.toDegrees(Math.atan2(player.posY - y - 0.5, 2));
            mc.entityRenderer.getMouseOver(1F);
            MovingObjectPosition hit = mc.objectMouseOver;
            check(
                hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                    && hit.blockX == x
                    && hit.blockY == y
                    && hit.blockZ == z
                    && hit.sideHit == ForgeDirection.NORTH.ordinal(),
                "aim at LV Assembler");
            KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
        } else {
            if (rendered == null) return true;
            ModularContainer menu = container(player);
            check(
                mc.currentScreen == rendered && rendered.inventorySlots == menu && menu.windowId == window,
                "rendered owner window");
            ModularSlot output = slot(menu, player, true);
            ModularSlot destination = slot(menu, player, false);
            if (step == Step.TAKE && output.getStack() == null) return true;
            check(
                stack(output.getStack(), step == Step.TAKE)
                    && stack(player.inventory.getItemStack(), step == Step.STORE)
                    && stack(destination.getStack(), step == Step.CLOSE),
                "client stacks at " + step);
            if (step == Step.CLOSE) {
                check(sent == Step.STORE, "client delivered the stack");
                mc.thePlayer.closeScreen();
                rendered = null;
                closed = true;
            } else {
                check(sent == (step == Step.TAKE ? Step.OPEN : Step.TAKE), "Assembler click order");
                mc.playerController
                    .windowClick(window, step == Step.TAKE ? output.slotNumber : destination.slotNumber, 0, 0, player);
            }
        }
        sent = step;
        return true;
    }

    private ModularSlot slot(ModularContainer menu, EntityPlayer player, boolean output) {
        BaseMetaTileEntity base = (BaseMetaTileEntity) player.worldObj.getTileEntity(x, y, z);
        MTEBasicMachine machine = (MTEBasicMachine) base.getMetaTileEntity();
        for (Object entry : menu.inventorySlots) {
            if (!(entry instanceof ModularSlot)) continue;
            ModularSlot slot = (ModularSlot) entry;
            if (output) {
                if (slot instanceof MachineModularSlot && slot.getItemHandler() == machine.inventoryHandler
                    && slot.getSlotIndex() == machine.getOutputSlot()
                    && slot.canTakeStack(player)
                    && !slot.isCanPut()) return slot;
            } else if (ModularSlot.getPlayerSlotPlayer(slot) == player && slot.getSlotIndex() == TRANSCEIVERS
                && slot.isCanPut()) return slot;
        }
        throw new AssertionError("Missing Assembler " + (output ? "output" : "player slot"));
    }
}
