package com.gtie.forge;

import static com.gtie.forge.RecipeSmoke.PROCESSORS;
import static com.gtie.forge.RecipeSmoke.TRANSCEIVERS;
import static com.gtie.forge.SurvivalClientSmoke.MK;
import static com.gtie.forge.SurvivalClientSmoke.check;

import java.util.Locale;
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
import com.gtie.forge.RecipeSmoke.EquipmentInput;

import betterquesting.api.questing.IQuest;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTUtility;
import gregtech.common.gui.modularui.util.MachineModularSlot;

/** One ordinary Use per visit. Each click waits for the previous server-side result. */
final class SurvivalAssemblerSmoke {

    enum Batch {

        LV(null, QuestWorldSmoke.TRANSCEIVER, TRANSCEIVERS, new ItemStack(GtieMod.dataTransceiver, 8),
            "eight transceivers", "one retrieval"),
        MV(LV, QuestWorldSmoke.PROCESSOR, PROCESSORS, new ItemStack(GtieMod.controlProcessor, 3), "three processors",
            "two retrievals"),
        CABLE(MV, QuestWorldSmoke.CABLE, SurvivalClientSmoke.CABLE, new ItemStack(GtieMod.dataCable, 8), "eight cables",
            "three retrievals"),
        COVER(CABLE, QuestWorldSmoke.COVER, SurvivalClientSmoke.COVER, new ItemStack(GtieMod.monitoringCover),
            "one cover", "four retrievals"),
        TOOL(COVER, QuestWorldSmoke.TOOL, SurvivalClientSmoke.TOOL, new ItemStack(GtieMod.configurationTool),
            "one tool", "five retrievals"),
        CONTROLLER(TOOL, QuestWorldSmoke.CONTROLLER, MK, SurvivalClientSmoke.controller(), "one MK I",
            "six retrievals"),
        TERMINAL(CONTROLLER, QuestWorldSmoke.TERMINAL, SurvivalClientSmoke.TERMINAL, new ItemStack(GtieMod.terminal),
            "one terminal", "seven retrievals");

        final Batch predecessor;
        final UUID quest;
        final int destination;
        final ItemStack expected;
        final String description, retrievals;

        Batch(Batch predecessor, UUID quest, int destination, ItemStack expected, String description,
            String retrievals) {
            this.predecessor = predecessor;
            this.quest = quest;
            this.destination = destination;
            this.expected = expected;
            this.description = description;
            this.retrievals = retrievals;
        }

        boolean matches(ItemStack actual, boolean full) {
            return ItemStack.areItemStacksEqual(actual, full ? expected : null);
        }
    }

    private enum Step {

        OPEN,
        TAKE,
        INSERT_ONE,
        INSERT_SECOND,
        HOLD,
        STORE,
        TAKE_PROCESSORS,
        INSERT_PROCESSOR,
        INSERT_SECOND_PROCESSOR,
        RETURN_PROCESSOR,
        CLOSE;

        boolean processorClick() {
            return this == TAKE_PROCESSORS || this == INSERT_PROCESSOR
                || this == INSERT_SECOND_PROCESSOR
                || this == RETURN_PROCESSOR;
        }

        boolean insertion() {
            return this == INSERT_ONE || this == INSERT_SECOND
                || this == INSERT_PROCESSOR
                || this == INSERT_SECOND_PROCESSOR;
        }
    }

    // The server publishes the target and the next allowed action. Never share a live container between threads.
    private volatile Step next;
    final Batch batch;
    private final ItemStack selector;
    private final UUID owner;
    private final int x, y, z;
    private final int useSlot;
    private final BaseMetaTileEntity tile;
    private final ItemStack initialSlotZero;
    private final long energy;
    private final SurvivalAssemblerSmoke previous;
    private final EquipmentInput input;
    private final boolean loading;
    private final int remaining, processorsRemaining;
    private int window;
    private boolean clicked;
    private int heldTicks;
    private int storedTicks;

    // Each visit has its own click acknowledgements. Keep earlier outputs empty across the whole sequence.
    SurvivalAssemblerSmoke(EntityPlayerMP player, BaseMetaTileEntity assembler, Batch batch,
        SurvivalAssemblerSmoke previous) {
        this(player, assembler, batch, previous, null);
    }

    static SurvivalAssemblerSmoke load(EntityPlayerMP player, EquipmentInput input, Batch batch,
        SurvivalAssemblerSmoke previous) {
        return new SurvivalAssemblerSmoke(player, input.tile, batch, previous, input);
    }

    private SurvivalAssemblerSmoke(EntityPlayerMP player, BaseMetaTileEntity assembler, Batch batch,
        SurvivalAssemblerSmoke previous, EquipmentInput input) {
        this.previous = previous;
        this.batch = batch;
        this.input = input;
        loading = input != null;
        remaining = loading ? (previous.loading ? previous.remaining : Batch.LV.expected.stackSize) - input.count : 0;
        processorsRemaining = loading
            ? (previous.loading ? previous.processorsRemaining : Batch.MV.expected.stackSize) - input.processorCount
            : 0;
        // Use the terminal's empty hotbar slot on both visits, including after the MK I arrives.
        useSlot = batch == Batch.TERMINAL ? batch.destination : MK;
        check(player.inventory.getStackInSlot(useSlot) == null, "empty slot for Use before " + batch);
        selector = !loading && batch == Batch.COVER ? GTUtility.getIntegratedCircuit(11)
            : !loading && batch == Batch.TOOL ? GTUtility.getIntegratedCircuit(12) : null;
        tile = assembler;
        owner = player.getUniqueID();
        energy = tile.getStoredEU();
        initialSlotZero = previous == null ? ItemStack.copyItemStack(player.inventory.getStackInSlot(0))
            : previous.initialSlotZero;
        x = tile.getXCoord();
        y = tile.getYCoord();
        z = tile.getZCoord();
        // Input visits are between the MV pickup and the first equipment pickup.
        SurvivalAssemblerSmoke predecessor = previous;
        if (!loading) while (predecessor != null && predecessor.loading) predecessor = predecessor.previous;
        check(batch.predecessor == (predecessor == null ? null : predecessor.batch), "Assembler visit order");
        boolean revisit = false;
        for (SurvivalAssemblerSmoke prior = previous; prior != null; prior = prior.previous) {
            boolean sameJob = prior.loading && !loading && prior.batch == batch;
            check(
                prior.closed && prior.next == null && (prior.tile == tile) == sameJob && prior.owner.equals(owner),
                "completed Assembler window before " + batch);
            revisit |= sameJob;
        }
        boolean expectedRevisit = batch == Batch.CABLE && SurvivalClientSmoke.CABLE_INPUT
            || (batch == Batch.COVER || batch == Batch.TOOL) && SurvivalClientSmoke.LV_INPUT
            || batch == Batch.CONTROLLER && SurvivalClientSmoke.CONTROLLER_INPUT
            || batch == Batch.TERMINAL && SurvivalClientSmoke.TERMINAL_INPUT;
        check(revisit == (!loading && expectedRevisit), "return to loaded " + batch + " Assembler");
        check(
            player.worldObj.blockExists(x, y, z) && !tile.isUseableByPlayer(player)
                && player.openContainer == player.inventoryContainer,
            "distant Assembler");
        check(
            player.worldObj.blockExists(x, y, z - 2) && player.worldObj.isAirBlock(x, y, z - 2)
                && player.worldObj.isAirBlock(x, y + 1, z - 2),
            "space above Assembler platform");
        if (revisit) check(player.worldObj.getBlock(x, y - 1, z - 2) == Blocks.stone, "original Assembler platform");
        else check(
            player.worldObj.isAirBlock(x, y - 1, z - 2) && player.worldObj.setBlock(x, y - 1, z - 2, Blocks.stone),
            "empty Assembler platform");
        player.playerNetServerHandler.setPlayerLocation(x + 0.5, y, z - 1.5, 0, 0);
        verify(player, Step.OPEN);
        next = Step.OPEN;
    }

    void interact(PlayerInteractEvent event) {
        check(
            next == Step.OPEN && !clicked
                && owner.equals(event.entityPlayer.getUniqueID())
                && event.entityPlayer.inventory.currentItem == useSlot
                && event.entityPlayer.getHeldItem() == null
                && !event.entityPlayer.isSneaking()
                && event.x == x
                && event.y == y
                && event.z == z
                && event.face == ForgeDirection.NORTH.ordinal()
                && tile.isUseableByPlayer(event.entityPlayer),
            "owner opening the " + batch + " Assembler");
        clicked = true;
    }

    private void checkWindow(EntityPlayerMP player) {
        if (clicked && player.openContainer != player.inventoryContainer) {
            ModularContainer container = container(player);
            check(container.canInteractWith(player), "usable Assembler window");
            if (next == Step.OPEN) {
                window = container.windowId;
                for (SurvivalAssemblerSmoke prior = previous; prior != null; prior = prior.previous)
                    check(prior.window != window, "distinct Assembler windows");
                next = Step.TAKE;
            }
            check(window > 0 && container.windowId == window, "same Assembler window");
        } else {
            check(!clicked || next == Step.CLOSE, "premature Assembler close");
        }
    }

    // The terminal takes the last processor. There is no remainder to click back into the inventory.
    private Step afterInput(Step step) {
        switch (step) {
            case TAKE:
                return Step.INSERT_ONE;
            case INSERT_ONE:
                return input.count == 2 ? Step.INSERT_SECOND : Step.STORE;
            case INSERT_SECOND:
                return Step.STORE;
            case STORE:
                return input.processorCount == 0 ? Step.CLOSE : Step.TAKE_PROCESSORS;
            case TAKE_PROCESSORS:
                return Step.INSERT_PROCESSOR;
            case INSERT_PROCESSOR:
                return input.processorCount == 2 ? Step.INSERT_SECOND_PROCESSOR : Step.CLOSE;
            case INSERT_SECOND_PROCESSOR:
                return Step.RETURN_PROCESSOR;
            case RETURN_PROCESSOR:
                return Step.CLOSE;
            default:
                throw new AssertionError(step);
        }
    }

    boolean loaded(EntityPlayerMP player) {
        check(loading, "input visit");
        checkWindow(player);
        ItemStack cursor = player.inventory.getItemStack();
        Step action = next;
        if (next != Step.OPEN && next != Step.CLOSE && !ItemStack.areItemStacksEqual(cursor, expectedCursor(next)))
            action = afterInput(next);
        // Publish the next click only after validating the server's slot, cursor and inventory together.
        verify(player, action);
        if (next != action && action == Step.INSERT_SECOND) System.out.println(
            "GTIE Survival kit: " + batch + " first transceiver confirmed, " + cursor.stackSize + " on cursor");
        if (next != action && action == Step.INSERT_SECOND_PROCESSOR) System.out
            .println("GTIE Survival kit: " + batch + " first processor confirmed, " + cursor.stackSize + " on cursor");
        next = action;
        if (next != Step.CLOSE || !closed || player.openContainer != player.inventoryContainer) return false;
        System.out.println(
            "GTIE PASS: " + batch.name()
                .toLowerCase(Locale.ROOT)
                + " input window "
                + window
                + (input.count == 2 ? ", two transceivers inserted, " : ", one transceiver inserted, ")
                + remaining
                + " returned, "
                + (input.processorCount == 0 ? "three processors"
                    : (input.processorCount == 1 ? "one processor inserted, " : "two processors inserted, ")
                        + processorsRemaining
                        + " left")
                + ", 0 EU");
        next = null;
        return true;
    }

    boolean waitingForInventoryCredit() {
        return !loading && next == Step.STORE;
    }

    boolean collected(EntityPlayerMP player, IQuest quest) {
        check(!loading, "output visit");
        checkWindow(player);
        if (next == Step.TAKE && player.inventory.getItemStack() != null) {
            next = Step.HOLD;
        }
        // Span a scheduled BQ inventory check while the output is only on the cursor.
        if (next == Step.HOLD && ++heldTicks > 20) {
            System.out.println(
                "GTIE Survival kit: " + (batch.expected.stackSize == 1 ? "one" : batch == Batch.MV ? "three" : "eight")
                    + " on cursor for 20 ticks without "
                    + batch
                    + " credit");
            next = Step.STORE;
        }
        if (waitingForInventoryCredit() && player.inventory.getItemStack() == null) {
            verify(player, Step.CLOSE);
            check(player.openContainer != player.inventoryContainer, "closed before retrieval");
            if (!quest.getTasks()
                .getValue(0)
                .isComplete(owner)) {
                check(++storedTicks <= 12, "missing " + batch + " task in open Assembler");
                return false;
            }
            System.out.println("GTIE PASS: " + batch + " personal task before closing the Assembler");
            next = Step.CLOSE;
        }
        verify(player, next);
        if (next != Step.CLOSE) {
            check(
                !quest.isComplete(owner) && !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "premature " + batch + " credit");
            return false;
        }
        if (!closed || player.openContainer != player.inventoryContainer || !quest.isComplete(owner)) return false;
        check(
            quest.getTasks()
                .getValue(0)
                .isComplete(owner),
            batch + " retrieval task");
        System.out.println(
            "GTIE PASS: " + batch
                + " Assembler window "
                + window
                + ", "
                + batch.description
                + " retained, "
                + energy
                + " EU, "
                + batch.retrievals);
        next = null;
        return true;
    }

    void verifyDistant(EntityPlayerMP player) {
        for (SurvivalAssemblerSmoke visit = this; visit != null; visit = visit.previous)
            check(!visit.tile.isUseableByPlayer(player), "back at network site");
    }

    private void verifyMachine(EntityPlayerMP player, boolean full) {
        check(
            owner.equals(player.getUniqueID()) && owner.equals(tile.getOwnerUuid())
                && player.worldObj.blockExists(x, y, z)
                && player.worldObj.getTileEntity(x, y, z) == tile
                && tile.getStoredEU() == energy,
            batch + " Assembler owner, tile and EU");
        MTEBasicMachine machine = (MTEBasicMachine) tile.getMetaTileEntity();
        if (loading) check(energy == 0 && machine.mMaxProgresstime == 0, "unpowered " + batch + " Assembler");
        check(
            ItemStack.areItemStacksEqual(selector, tile.getStackInSlot(machine.getCircuitSlot())),
            batch + " Assembler selector");
        check(batch.matches(tile.getStackInSlot(machine.getOutputSlot()), full), batch + " Assembler output");
    }

    // Equipment jobs consume the two component stacks before the first hotbar pickup.
    private void verifyRetained(EntityPlayer player) {
        if (loading) {
            // Visits that move processors check both stacks at each click in checkSplit.
            if (input.processorCount == 0)
                check(Batch.MV.matches(player.inventory.getStackInSlot(PROCESSORS), true), "three processors retained");
            return;
        }
        if (batch == Batch.MV) check(
            Batch.LV.matches(player.inventory.getStackInSlot(TRANSCEIVERS), true),
            "retained eight transceivers during MV pickup");
        if (batch == Batch.LV || batch == Batch.MV) return;
        check(SurvivalKitSmoke.spareOnly(player), "spare transceiver during " + batch + " pickup");
        for (Batch prior = batch.predecessor; prior != Batch.MV; prior = prior.predecessor) {
            check(prior.matches(player.inventory.getStackInSlot(prior.destination), true), "retained " + prior);
        }
        if (batch != Batch.CONTROLLER && batch != Batch.TERMINAL)
            check(player.inventory.getStackInSlot(MK) == null, "premature MK I");
        if (batch != Batch.TERMINAL)
            check(player.inventory.getStackInSlot(SurvivalClientSmoke.TERMINAL) == null, "premature terminal");
    }

    // verifyRetained checks each earlier destination, including the consumed processor slot.
    private boolean previousSlot(int slot) {
        if (loading) return slot == TRANSCEIVERS || slot == PROCESSORS;
        for (Batch prior = batch.predecessor; prior != null; prior = prior.predecessor)
            if (slot == prior.destination) return true;
        return false;
    }

    private int inserted(Step step) {
        if (step == Step.INSERT_SECOND) return 1;
        return step == Step.STORE || step.processorClick() || step == Step.CLOSE ? input.count : 0;
    }

    private int insertedProcessors(Step step) {
        if (step == Step.INSERT_SECOND_PROCESSOR) return 1;
        return step == Step.RETURN_PROCESSOR || step == Step.CLOSE ? input.processorCount : 0;
    }

    private ItemStack expectedCursor(Step step) {
        if (step == Step.INSERT_ONE || step == Step.INSERT_SECOND || step == Step.STORE)
            return new ItemStack(GtieMod.dataTransceiver, remaining + input.count - inserted(step));
        if (step == Step.INSERT_PROCESSOR || step == Step.INSERT_SECOND_PROCESSOR || step == Step.RETURN_PROCESSOR)
            return new ItemStack(
                GtieMod.controlProcessor,
                processorsRemaining + input.processorCount - insertedProcessors(step));
        return null;
    }

    private void checkSplit(EntityPlayer player, Step step) {
        ItemStack cursor = expectedCursor(step);
        int transceivers = remaining + input.count - inserted(step);
        int processors = processorsRemaining + input.processorCount - insertedProcessors(step);
        if (cursor != null) {
            if (step.processorClick()) processors -= cursor.stackSize;
            else transceivers -= cursor.stackSize;
        }
        check(
            ItemStack.areItemStacksEqual(player.inventory.getItemStack(), cursor)
                && ItemStack.areItemStacksEqual(
                    player.inventory.getStackInSlot(TRANSCEIVERS),
                    transceivers == 0 ? null : new ItemStack(GtieMod.dataTransceiver, transceivers))
                && ItemStack.areItemStacksEqual(
                    player.inventory.getStackInSlot(PROCESSORS),
                    processors == 0 ? null : new ItemStack(GtieMod.controlProcessor, processors)),
            batch + " input, cursor and inventory at " + step);
    }

    void verifyRemainder(EntityPlayerMP player) {
        check(loading && closed && next == null, "completed component loading");
        if (SurvivalClientSmoke.TERMINAL_INPUT)
            check(batch == Batch.TERMINAL && remaining == 1, "all five inputs and one spare transceiver");
        else if (SurvivalClientSmoke.CONTROLLER_INPUT)
            check(batch == Batch.CONTROLLER && remaining == 3, "three LV inputs and controller pair");
        else if (SurvivalClientSmoke.LV_INPUT) check(batch == Batch.TOOL && remaining == 5, "all three LV inputs");
        check(processorsRemaining == (SurvivalClientSmoke.PROCESSOR_INPUT ? 0 : 3), "processor balance before supply");
        checkSplit(player, Step.CLOSE);
    }

    private void verify(EntityPlayerMP player, Step step) {
        verifyMachine(player, !loading && (step == Step.OPEN || step == Step.TAKE));
        check(tile.isUseableByPlayer(player), "usable Assembler at " + step);
        for (SurvivalAssemblerSmoke prior = previous; prior != null; prior = prior.previous) {
            if (prior.loading && !loading) continue;
            prior.verifyMachine(player, false);
            if (prior.loading) prior.input.verifyFull();
        }
        if (loading) {
            input.verify(inserted(step), insertedProcessors(step));
            checkSplit(player, step);
        } else check(
            batch.matches(player.inventory.getItemStack(), step == Step.HOLD || step == Step.STORE),
            "server cursor at " + step);
        check(
            ItemStack.areItemStacksEqual(initialSlotZero, player.inventory.getStackInSlot(0)),
            "starter slot changed");
        verifyRetained(player);
        for (int i = 0; i < player.inventory.getSizeInventory(); i++) {
            ItemStack item = player.inventory.getStackInSlot(i);
            if (i == batch.destination)
                check(batch.matches(item, !loading && step == Step.CLOSE), "owner stack at " + step);
            else if (previousSlot(i)) continue;
            else check(
                item == null || (item.getItem() != GtieMod.dataTransceiver && item.getItem() != GtieMod.controlProcessor
                    && item.getItem() != Batch.CABLE.expected.getItem()
                    && item.getItem() != GtieMod.monitoringCover
                    && item.getItem() != GtieMod.configurationTool
                    && !Batch.CONTROLLER.expected.isItemEqual(item)
                    && item.getItem() != Batch.TERMINAL.expected.getItem()),
                "duplicate or premature components");
        }
    }

    private ModularContainer container(EntityPlayer player) {
        check(player.openContainer instanceof ModularContainer, "ModularUI2 Assembler");
        ModularContainer menu = (ModularContainer) player.openContainer;
        check(
            menu.getPlayer() == player && menu.getGuiData() instanceof PosGuiData
                && player.worldObj.blockExists(x, y, z)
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
        EntityPlayer player = mc.thePlayer;
        verifyRetained(player);
        if (step == sent || step == Step.HOLD) return true;
        check(owner.equals(player.getUniqueID()) && !mc.playerController.isInCreativeMode(), "local Assembler owner");
        if (step == Step.OPEN) {
            if (!player.onGround || mc.currentScreen != null || player.getDistanceSq(x + 0.5, y, z - 1.5) > 4)
                return true;
            if (player.inventory.currentItem != useSlot) {
                KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[useSlot].getKeyCode());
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
                "aim at " + batch + " Assembler");
            KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
        } else {
            if (rendered == null) return true;
            ModularContainer menu = container(player);
            check(
                mc.currentScreen == rendered && rendered.inventorySlots == menu && menu.windowId == window,
                "rendered owner window");
            BaseMetaTileEntity base = (BaseMetaTileEntity) player.worldObj.getTileEntity(x, y, z);
            MTEBasicMachine assembler = (MTEBasicMachine) base.getMetaTileEntity();
            ModularSlot machine = machineSlot(
                menu,
                player,
                assembler,
                loading ? input.slot : assembler.getOutputSlot());
            ModularSlot inventory = playerSlot(menu, player, loading ? TRANSCEIVERS : batch.destination);
            if (loading) {
                checkSplit(player, step);
                int placed = inserted(step);
                check(
                    ItemStack.areItemStacksEqual(
                        machine.getStack(),
                        placed == 0 ? null : new ItemStack(GtieMod.dataTransceiver, placed)),
                    "client transceiver slot at " + step);
                if (input.processorCount > 0) {
                    ModularSlot processors = machineSlot(menu, player, assembler, input.processorSlot);
                    int deposited = insertedProcessors(step);
                    check(
                        ItemStack.areItemStacksEqual(
                            processors.getStack(),
                            deposited == 0 ? null : new ItemStack(GtieMod.controlProcessor, deposited)),
                        "client processor slot at " + step);
                    if (step.processorClick()) {
                        machine = processors;
                        inventory = playerSlot(menu, player, PROCESSORS);
                    }
                }
                check(
                    inventory.canTakeStack(player)
                        && machine.isItemValid(step.processorClick() ? Batch.MV.expected : Batch.LV.expected),
                    "usable " + batch + " input");
                check(step == (sent == Step.OPEN ? Step.TAKE : afterInput(sent)), "input click order");
            } else {
                if (step == Step.TAKE && machine.getStack() == null) return true;
                check(
                    batch.matches(machine.getStack(), step == Step.TAKE)
                        && batch.matches(player.inventory.getItemStack(), step == Step.STORE)
                        && batch.matches(inventory.getStack(), step == Step.CLOSE),
                    "client stacks at " + step);
            }
            if (step == Step.CLOSE) {
                check(loading || sent == Step.STORE, "client delivered the stack");
                mc.thePlayer.closeScreen();
                rendered = null;
                closed = true;
            } else if (step.insertion()) {
                mc.playerController.windowClick(window, machine.slotNumber, 1, 0, player);
            } else {
                if (!loading) check(sent == (step == Step.TAKE ? Step.OPEN : Step.TAKE), "Assembler click order");
                ModularSlot target = step == Step.TAKE && !loading ? machine : inventory;
                mc.playerController.windowClick(window, target.slotNumber, 0, 0, player);
            }
        }
        sent = step;
        return true;
    }

    private ModularSlot machineSlot(ModularContainer menu, EntityPlayer player, MTEBasicMachine machine, int index) {
        for (Object entry : menu.inventorySlots) {
            if (!(entry instanceof MachineModularSlot)) continue;
            ModularSlot slot = (ModularSlot) entry;
            if (slot.getItemHandler() == machine.inventoryHandler && slot.getSlotIndex() == index
                && slot.canTakeStack(player)
                && slot.isCanPut() == loading) return slot;
        }
        throw new AssertionError("Missing Assembler machine slot " + index);
    }

    private static ModularSlot playerSlot(ModularContainer menu, EntityPlayer player, int index) {
        for (Object entry : menu.inventorySlots) {
            if (!(entry instanceof ModularSlot)) continue;
            ModularSlot slot = (ModularSlot) entry;
            if (ModularSlot.getPlayerSlotPlayer(slot) == player && slot.getSlotIndex() == index && slot.isCanPut())
                return slot;
        }
        throw new AssertionError("Missing Assembler player slot " + index);
    }
}
