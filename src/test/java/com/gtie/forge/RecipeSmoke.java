package com.gtie.forge;

import static gregtech.api.recipe.RecipeMaps.assemblerRecipes;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTUtility;

/** One GT assembler per recipe. The kit run transfers intermediate stacks between machines. */
final class RecipeSmoke {

    enum Mode {
        SINGLE,
        KIT,
        VERIFY,
        DEPLOYED
    }

    static final int TRANSCEIVERS = 9, PROCESSORS = 10, INPUT_TICK = 41;
    private static final int LV_BATCHES = 4, MV_BATCHES = 3;
    private final Mode mode;
    private final InventoryPlayer inventory;
    private final Job transceivers, processors, cables, cover, tool, controller, terminal;
    private final Job[] jobs;
    private int ticks, partsReady;

    RecipeSmoke(WorldServer world, Mode mode) {
        this(world, mode, null);
    }

    RecipeSmoke(EntityPlayerMP owner, Mode mode) {
        this((WorldServer) owner.worldObj, mode, owner);
    }

    private RecipeSmoke(WorldServer world, Mode mode, EntityPlayerMP owner) {
        this.mode = mode;
        inventory = owner == null ? null : owner.inventory;
        // Use concrete LV/MV circuits as well as literal ore keys independent of registration.
        transceivers = new Job(
            new ItemStack(GtieMod.dataTransceiver, 2),
            30,
            100,
            ItemList.Circuit_BasicElectronic.get(1),
            ore("wireFineCopper", 4),
            ore("plateSteel", 1));
        processors = new Job(
            new ItemStack(GtieMod.controlProcessor),
            120,
            200,
            ItemList.Circuit_Integrated_Good.get(2),
            ore("plateAluminium", 2),
            ore("wireFineCopper", 4));
        cables = new Job(
            new ItemStack(GtieMod.dataCable, 8),
            30,
            80,
            ore("wireGt01Copper", 4),
            ore("plateRubber", 2),
            new ItemStack(GtieMod.dataTransceiver));
        cover = new Job(
            new ItemStack(GtieMod.monitoringCover),
            30,
            120,
            ItemList.Sensor_LV.get(1),
            new ItemStack(GtieMod.dataTransceiver),
            ore("plateSteel", 2),
            GTUtility.getIntegratedCircuit(11));
        tool = new Job(
            new ItemStack(GtieMod.configurationTool),
            30,
            160,
            ore("circuitBasic", 1),
            ItemList.Sensor_LV.get(1),
            new ItemStack(GtieMod.dataTransceiver),
            ore("plateSteel", 2),
            GTUtility.getIntegratedCircuit(12));
        controller = new Job(
            GregTechAPI.METATILEENTITIES[29300].getStackForm(1),
            120,
            400,
            ItemList.Hull_MV.get(1),
            new ItemStack(GtieMod.controlProcessor, 2),
            new ItemStack(GtieMod.dataTransceiver, 2),
            ItemList.Sensor_MV.get(1),
            ore("cableGt01Copper", 2));
        terminal = new Job(
            new ItemStack(GtieMod.terminal),
            120,
            200,
            ItemList.Hull_MV.get(1),
            new ItemStack(GtieMod.controlProcessor),
            new ItemStack(GtieMod.dataTransceiver, 2),
            ore("plateGlass", 2));
        jobs = new Job[] { transceivers, cables, cover, tool, processors, controller, terminal };
        ChunkCoordinates spawn = world.getSpawnPoint();
        EntityPlayerMP player = owner == null ? FakePlayerFactory.getMinecraft(world) : owner;
        for (int i = 0; i < jobs.length; i++) jobs[i].attach(world, player, spawn.posX + 2 * i, 144, spawn.posZ);
    }

    private static ItemStack ore(String key, int count) {
        ItemStack stack = GTOreDictUnificator.get(key, count);
        if (stack == null || stack.stackSize != count) throw new AssertionError("Missing ore " + key);
        return stack;
    }

    boolean tick() throws IOException {
        ticks++;
        if (mode == Mode.VERIFY) {
            if (ticks == 1 || ticks == 25) verifyKit();
            return ticks == 25;
        }
        if (mode == Mode.KIT && partsReady == 0) {
            // Run both tiers concurrently. Empty worlds pause tile ticks after 1200 ticks.
            if (craftParts(ticks)) partsReady = ticks;
            return false;
        }
        boolean done = craftEquipment(ticks - partsReady);
        if (mode == Mode.KIT && done) verifyKit();
        return done;
    }

    boolean craftParts(int tick) {
        boolean lv = transceivers.tick(tick, LV_BATCHES);
        boolean mv = processors.tick(tick, MV_BATCHES);
        return lv && mv;
    }

    boolean craftEquipment(int tick) {
        // Reject a bad stack in any machine before the first job can withdraw or supply an ingredient.
        if (tick <= INPUT_TICK) {
            for (Job job : jobs) job.verifyPreload();
        }
        boolean done = true;
        for (Job job : jobs) done &= job.tick(tick, 1);
        return done;
    }

    void collectParts(IInventory destination) {
        transceivers.check(
            destination.getStackInSlot(TRANSCEIVERS) == null && destination.getStackInSlot(PROCESSORS) == null,
            "occupied parts slots");
        destination.setInventorySlotContents(TRANSCEIVERS, transceivers.extract(LV_BATCHES));
        destination.setInventorySlotContents(PROCESSORS, processors.extract(MV_BATCHES));
    }

    BaseMetaTileEntity transceiverAssembler() {
        transceivers.check(transceivers.finished && transceivers.spent() == 12000, "unfinished LV batches");
        return transceivers.tile;
    }

    BaseMetaTileEntity processorAssembler() {
        processors.check(processors.finished && processors.spent() == 72000, "unfinished MV batches");
        return processors.tile;
    }

    void collectProcessors() {
        processors.check(inventory.getStackInSlot(PROCESSORS) == null, "occupied processor slot");
        inventory.setInventorySlotContents(PROCESSORS, processors.extract(MV_BATCHES));
    }

    BaseMetaTileEntity cableAssembler() {
        return cables.windowOutput(2400);
    }

    static final class EquipmentInput {

        final BaseMetaTileEntity tile;
        final int slot, count, processorSlot, processorCount;

        private EquipmentInput(BaseMetaTileEntity tile, int slot, int count, int processorSlot, int processorCount) {
            this.tile = tile;
            this.slot = slot;
            this.count = count;
            this.processorSlot = processorSlot;
            this.processorCount = processorCount;
        }

        boolean loadedSlot(int target) {
            return target == slot || (processorCount > 0 && target == processorSlot);
        }

        void verifyFull() {
            verify(count, processorCount);
        }

        // Server only. Selectors and other ingredients must wait until all requested visits have finished.
        void verify(int inserted, int insertedProcessors) {
            for (int i = 0; i < tile.getSizeInventory(); i++) {
                ItemStack expected = inserted > 0 && i == slot ? new ItemStack(GtieMod.dataTransceiver, inserted)
                    : null;
                if (insertedProcessors > 0 && i == processorSlot)
                    expected = new ItemStack(GtieMod.controlProcessor, insertedProcessors);
                if (!ItemStack.areItemStacksEqual(expected, tile.getStackInSlot(i)))
                    throw new AssertionError("GTIE unexpected Assembler preload at slot " + i);
            }
        }
    }

    EquipmentInput prepareCableInput() {
        return cables.prepareInput(2, 1, 0);
    }

    EquipmentInput prepareCoverInput() {
        return cover.prepareInput(1, 1, 0);
    }

    EquipmentInput prepareToolInput() {
        return tool.prepareInput(2, 1, 0);
    }

    EquipmentInput prepareControllerInput(boolean loadProcessors) {
        return controller.prepareInput(2, 2, loadProcessors ? 2 : 0);
    }

    EquipmentInput prepareTerminalInput(boolean loadProcessors) {
        return terminal.prepareInput(2, 2, loadProcessors ? 1 : 0);
    }

    BaseMetaTileEntity coverAssembler() {
        return cover.windowOutput(3600);
    }

    BaseMetaTileEntity toolAssembler() {
        return tool.windowOutput(4800);
    }

    BaseMetaTileEntity controllerAssembler() {
        return controller.windowOutput(48000);
    }

    BaseMetaTileEntity terminalAssembler() {
        return terminal.windowOutput(24000);
    }

    // Hotbar order. A null entry reserves a stack the owner already collected through a window.
    ItemStack[] collectEquipment() {
        return new ItemStack[] { cover.delivery(), controller.delivery(), cables.delivery(), terminal.delivery(),
            tool.delivery() };
    }

    void verifyCollected() {
        for (Job job : jobs) {
            job.check(job.machine.mMaxProgresstime == 0 && job.machine.mEUt == 0, "unfinished kit");
            job.verifyInventory(null);
        }
    }

    KitDeploymentSmoke deploy() {
        if (mode != Mode.VERIFY || ticks != 25) throw new AssertionError("Verify the stopped kit first");
        return new KitDeploymentSmoke(
            terminal.tile,
            controller.extract(),
            cables.extract(),
            terminal.extract(),
            cover.extract(),
            tool.extract());
    }

    BaseMetaTileEntity deployedHost() throws IOException {
        if (mode != Mode.DEPLOYED) throw new AssertionError("Expected a deployed kit");
        verifyKit();
        return terminal.tile;
    }

    byte[] balances() {
        long[] remaining = new long[jobs.length];
        for (int i = 0; i < jobs.length; i++) remaining[i] = jobs[i].tile.getStoredEU();
        return Arrays.toString(remaining)
            .getBytes(StandardCharsets.UTF_8);
    }

    private void verifyKit() throws IOException {
        for (Job job : jobs) {
            job.check(job.machine.mMaxProgresstime == 0 && job.machine.mEUt == 0, "still running");
            if (job == transceivers) job.verifyInventory(new ItemStack(GtieMod.dataTransceiver));
            else if (job == processors || mode == Mode.DEPLOYED) job.verifyInventory(null);
            else job.verifyInventory(job.output);
        }
        byte[] balances = balances();
        if (mode == Mode.VERIFY || mode == Mode.DEPLOYED) {
            String marker = mode == Mode.DEPLOYED ? "gtie-kit-deployed.passed" : "gtie-kit.passed";
            if (!Arrays.equals(balances, Files.readAllBytes(Paths.get("gtie-smoke", marker)))) {
                throw new AssertionError("GTIE kit stored EU changed across restart");
            }
            if (ticks == 25) System.out.println("GTIE PASS: restored kit, seven inventories and EU balances");
            return;
        }
        String cost = verifyCost();
        // Gradle promotes this record to a marker only after the server has stopped successfully.
        Files.write(Paths.get("gtie-smoke", "gtie-kit.eu"), balances, StandardOpenOption.CREATE_NEW);
        System.out.println(
            "GTIE PASS: network kit, 8 cables, cover, tool, controller, terminal, 1 spare transceiver, " + cost
                + ", parts at "
                + partsReady
                + ", finished at "
                + ticks);
    }

    String verifyCost() {
        long lv = 0, mv = 0;
        for (Job job : jobs) {
            job.check(job.finished, "incomplete kit");
            if (job.voltage == 32) lv += job.spent();
            else mv += job.spent();
        }
        if (lv != 22800 || mv != 144000) throw new AssertionError("GTIE kit EU: LV " + lv + ", MV " + mv);
        return lv + " LV EU, " + mv + " MV EU";
    }

    private final class Job {

        private final ItemStack output;
        private final ItemStack[] inputs;
        private final int eut, duration, voltage;
        private BaseMetaTileEntity tile;
        private MTEBasicMachine machine;
        private long supplied;
        private int start;
        private boolean finished, windowPickup;
        private EquipmentInput windowInput;

        Job(ItemStack output, int eut, int duration, ItemStack... inputs) {
            this.output = output;
            this.eut = eut;
            this.duration = duration;
            this.inputs = inputs;
            voltage = eut == 30 ? 32 : 128;
            GTRecipe recipe = assemblerRecipes.findRecipeQuery()
                .items(inputs)
                .voltage(voltage)
                .find();
            check(recipe != null && recipe.mEnabled && !recipe.mFakeRecipe && !recipe.mHidden, "live recipe");
            check(
                assemblerRecipes.findRecipeQuery()
                    .items(inputs)
                    .findAll()
                    .count() == 1,
                "ambiguous inputs");
            check(recipe.mEUt == eut && recipe.mDuration == duration, "recipe cost");
            check(recipe.mOutputs.length == 1 && ItemStack.areItemStacksEqual(output, recipe.mOutputs[0]), "result");
            check(
                assemblerRecipes.findRecipeQuery()
                    .items(inputs)
                    .voltage(voltage / 4)
                    .find() == null,
                "lower tier");
            for (int i = 0; i < inputs.length; i++) {
                ItemStack[] shortBatch = inputs.clone();
                shortBatch[i] = inputs[i].stackSize <= 1 ? null : inputs[i].copy();
                if (shortBatch[i] != null) shortBatch[i].stackSize--;
                check(
                    assemblerRecipes.findRecipeQuery()
                        .items(shortBatch)
                        .voltage(voltage)
                        .find() == null,
                    "incomplete batch at slot " + i);
            }
        }

        void attach(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
            check(world.blockExists(x, y, z), "loaded position");
            if (mode == Mode.KIT || mode == Mode.SINGLE) {
                check(world.isAirBlock(x, y, z), "empty position");
                ItemStack block = (voltage == 32 ? ItemList.Machine_LV_Assembler : ItemList.Machine_MV_Assembler)
                    .get(1);
                check(
                    ((ItemBlock) block.getItem()).placeBlockAt(block, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
                    "assembler placement");
            }
            tile = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
            check(
                tile != null && player.getUniqueID()
                    .equals(tile.getOwnerUuid()),
                "missing or foreign assembler");
            machine = (MTEBasicMachine) tile.getMetaTileEntity();
            check(machine.getRecipeMap() == assemblerRecipes && tile.getInputVoltage() == voltage, "assembler tier");
        }

        private BaseMetaTileEntity windowOutput(long cost) {
            check(finished && !windowPickup && spent() == cost, "unfinished or repeated pickup");
            verifyInventory(output);
            windowPickup = true;
            return tile;
        }

        private ItemStack delivery() {
            if (!windowPickup) return extract();
            verifyInventory(null);
            return null;
        }

        private ItemStack extract() {
            return extract(1);
        }

        private ItemStack extract(int batches) {
            ItemStack expected = output.copy();
            expected.stackSize *= batches;
            ItemStack result = tile.decrStackSize(machine.getOutputSlot(), expected.stackSize);
            check(ItemStack.areItemStacksEqual(expected, result), "wrong kit output");
            verifyInventory(null);
            return result;
        }

        private ItemStack take(ItemStack required) {
            check(finished, "premature transfer");
            ItemStack stack = inventory == null ? tile.decrStackSize(machine.getOutputSlot(), required.stackSize)
                : inventory.decrStackSize(this == transceivers ? TRANSCEIVERS : PROCESSORS, required.stackSize);
            check(ItemStack.areItemStacksEqual(required, stack), "short or wrong intermediate");
            return stack;
        }

        private ItemStack supply(ItemStack input, int batches) {
            if (mode == Mode.KIT && input.getItem() == GtieMod.dataTransceiver) return transceivers.take(input);
            if (mode == Mode.KIT && input.getItem() == GtieMod.controlProcessor) return processors.take(input);
            ItemStack stack = input.copy();
            stack.stackSize *= batches;
            check(stack.stackSize <= stack.getMaxStackSize(), "oversized input");
            return stack;
        }

        private long spent() {
            return supplied - tile.getStoredEU();
        }

        private void verifyInventory(ItemStack result) {
            ItemStack last = inputs[inputs.length - 1];
            ItemStack selector = last.stackSize == 0 ? last : null;
            for (int slot = 0; slot < tile.getSizeInventory(); slot++) {
                ItemStack expected = null;
                if (slot == machine.getOutputSlot()) expected = result;
                if (slot == machine.getCircuitSlot()) expected = selector;
                check(ItemStack.areItemStacksEqual(expected, tile.getStackInSlot(slot)), "unexpected slot " + slot);
            }
        }

        EquipmentInput prepareInput(int index, int count, int processorCount) {
            int slot = machine.getInputSlot() + index;
            check(
                inventory != null && mode == Mode.KIT
                    && windowInput == null
                    && !finished
                    && transceivers.finished
                    && processors.finished
                    && machine.isIOSlot(slot)
                    && ItemStack.areItemStacksEqual(inputs[index], new ItemStack(GtieMod.dataTransceiver, count)),
                "transceiver input setup");
            int processorSlot = machine.getInputSlot() + 1;
            if (processorCount > 0)
                check(
                    processorSlot != slot && machine.isIOSlot(processorSlot)
                        && ItemStack
                            .areItemStacksEqual(inputs[1], new ItemStack(GtieMod.controlProcessor, processorCount)),
                    "processor input setup");
            windowInput = new EquipmentInput(tile, slot, count, processorSlot, processorCount);
            windowInput.verify(0, 0);
            return windowInput;
        }

        void verifyPreload() {
            if (windowInput == null) return;
            check(spent() == 0 && machine.mMaxProgresstime == 0, "premature equipment processing");
            windowInput.verifyFull();
        }

        boolean tick(int now, int batches) {
            if (finished) return true;
            if (now < 25) return false;
            check(now <= duration * batches + 60, "timed out");
            // Wait for input faces to initialize, then precharge with 16 native packets.
            if (now == INPUT_TICK) {
                int slot = machine.getInputSlot();
                for (ItemStack input : inputs) {
                    int target = input.stackSize == 0 ? machine.getCircuitSlot() : slot++;
                    if (windowInput != null && windowInput.loadedSlot(target)) continue;
                    tile.setInventorySlotContents(target, supply(input, batches));
                }
            }
            if (machine.mMaxProgresstime > 0) {
                if (start == 0) start = now;
                check(machine.mMaxProgresstime == duration && machine.mEUt == eut, "running cost");
            }
            int elapsed = start == 0 ? 0 : now - start;
            check(spent() == (long) eut * elapsed, "net EU at tick " + now);
            int completed = elapsed / duration;
            ItemStack expected = completed == 0 ? null : output.copy();
            if (expected != null) expected.stackSize *= completed;
            check(
                ItemStack.areItemStacksEqual(expected, tile.getStackInSlot(machine.getOutputSlot())),
                "crafted stack at tick " + now);
            if (completed == batches) {
                check(machine.mMaxProgresstime == 0, "unexpected extra batch");
                verifyInventory(expected);
                System.out
                    .println("GTIE PASS: assembler " + expected + " at " + eut + " EU/t for " + elapsed + " ticks");
                if (mode == Mode.SINGLE) {
                    tile.setInventorySlotContents(machine.getOutputSlot(), null);
                    tile.getWorld()
                        .setBlockToAir(tile.getXCoord(), tile.getYCoord(), tile.getZCoord());
                }
                finished = true;
                return true;
            }
            if (tile.getStoredEU() + voltage <= tile.getEUCapacity()) {
                check(tile.injectEnergyUnits(ForgeDirection.DOWN, voltage, 1) == 1, "EU packet");
                supplied += voltage;
            }
            return false;
        }

        private void check(boolean ok, String reason) {
            if (!ok) throw new AssertionError("GTIE assembler " + output + " " + reason);
        }
    }
}
