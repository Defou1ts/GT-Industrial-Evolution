package com.gtie.forge;

import java.util.function.BooleanSupplier;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeType;
import forestry.apiculture.blocks.BlockApicultureType;
import forestry.apiculture.inventory.InventoryApiary;
import forestry.apiculture.tiles.TileApiary;
import forestry.plugins.PluginApiculture;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMaps;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;

/** Real assembler, native Forestry product slots and precharged GT buffer in a disposable server world. */
final class ApiarySmoke implements BooleanSupplier {

    private final ToolSmoke.Tester player;
    private final WorldServer world;
    private final int x, y, z;
    private final BaseMetaTileEntity buffer, assembler;
    private final MTEBasicMachine machine;
    private final BaseMetaTileEntity repeat;
    private int ticks, paid;

    ApiarySmoke(WorldServer world, int start, int y, int z) {
        this.world = world;
        x = (start & ~15) + 5;
        this.y = y;
        this.z = z;
        player = new ToolSmoke.Tester(world, "Apiary");
        player.setPosition(x + 1.5, y, z + 1.5);
        repeat = place(ItemList.Battery_Buffer_1by1_MV.get(1), x, y + 3);
        repeat.setFrontFacing(ForgeDirection.WEST);
        buffer = place(ItemList.Battery_Buffer_1by1_MV.get(1), x);
        buffer.setFrontFacing(ForgeDirection.WEST);
        buffer.setInventorySlotContents(0, ItemList.Battery_RE_MV_Lithium.getWithCharge(1, 2814));
        assembler = place(ItemList.Machine_MV_Assembler.get(1), x - 2);
        GallerySmoke.prepare(world, assembler, player);
        machine = (MTEBasicMachine) assembler.getMetaTileEntity();
    }

    private BaseMetaTileEntity place(ItemStack item, int px) {
        return place(item, px, y);
    }

    private BaseMetaTileEntity place(ItemStack item, int px, int y) {
        require(
            world.blockExists(px, y, z) && world.isAirBlock(px, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, px, y, z, 1, .5F, .5F, .5F, 0),
            "GT placement");
        return (BaseMetaTileEntity) world.getTileEntity(px, y, z);
    }

    @Override
    public boolean getAsBoolean() {
        if (++ticks < 25) return false;
        if (ticks == 41) {
            // Orient the disposable SurveySmoke host before loading or powering the recipe.
            require(machine.setMainFacing(ForgeDirection.SOUTH), "service panel");
            assembler.setFrontFacing(ForgeDirection.WEST);
            ItemStack[] inputs = { ItemList.Conveyor_Module_MV.get(1), ItemList.Sensor_MV.get(1),
                new ItemStack(GtieMod.controlProcessor), GTOreDictUnificator.get("plateAluminium", 2),
                GTUtility.getIntegratedCircuit(13) };
            require(
                RecipeMaps.assemblerRecipes.findRecipeQuery()
                    .items(inputs)
                    .voltage(32)
                    .find() == null,
                "tier");
            int next = machine.getInputSlot();
            for (ItemStack input : inputs)
                assembler.setInventorySlotContents(input.stackSize == 0 ? machine.getCircuitSlot() : next++, input);
        }
        require(ticks < 270, "assembly timed out");
        if (ticks == 144) SurveySmoke.exercise(world, player, assembler);
        if (machine.mMaxProgresstime > 0) require(machine.mMaxProgresstime == 200 && machine.mEUt == 120, "recipe");
        ItemStack output = assembler.getStackInSlot(machine.getOutputSlot());
        if (output == null) {
            if (assembler.getStoredEU() + 128 <= assembler.getEUCapacity()) {
                require(assembler.injectEnergyUnits(ForgeDirection.DOWN, 128, 1) == 1, "assembler power");
                paid += 128;
            }
            return false;
        }
        require(
            paid - assembler.getStoredEU() == 24000
                && ItemStack.areItemStacksEqual(output, new ItemStack(GtieMod.apiaryService)),
            "crafted output");
        for (int i = 0; i < assembler.getSizeInventory(); i++) {
            if (i == machine.getCircuitSlot()) require(
                ItemStack.areItemStacksEqual(assembler.getStackInSlot(i), GTUtility.getIntegratedCircuit(13)),
                "selector");
            else if (i != machine.getOutputSlot()) require(assembler.getStackInSlot(i) == null, "consumed");
        }
        ItemStack plate = assembler.decrStackSize(machine.getOutputSlot(), 1);
        ForgeDirection east = ForgeDirection.EAST;
        CoverPlacer placer = CoverRegistry.getCoverPlacer(plate);
        require(
            placer.isCoverPlaceable(east, plate, buffer) && buffer.getMetaTileEntity()
                .allowCoverOnSide(east, plate) && !placer.isCoverPlaceable(east, plate, assembler),
            "buffer only");
        placer.placeCover(player, plate, buffer, east);
        ApiaryServiceCover cover = (ApiaryServiceCover) buffer.getCoverAtSide(east);
        require(cover.getTickRate() == 20, "cadence");
        require(
            world.isAirBlock(x + 1, y, z) && world
                .setBlock(x + 1, y, z, PluginApiculture.blocks.apiculture, BlockApicultureType.APIARY.getMeta(), 3),
            "housing");
        require(world.isAirBlock(x + 2, y, z) && world.setBlock(x + 2, y, z, Blocks.chest), "chest");
        exercise(
            cover,
            (TileApiary) world.getTileEntity(x + 1, y, z),
            (TileEntityChest) world.getTileEntity(x + 2, y, z));
        new ApiaryCycleSmoke(world, repeat, player).exercise();
        return true;
    }

    private void exercise(ApiaryServiceCover cover, TileApiary hive, TileEntityChest chest) {
        hive.getAccessHandler()
            .setOwner(player.getGameProfile());
        ItemStack princess = BeeManager.beeRoot.getMemberStack(
            BeeManager.beeRoot.templateAsIndividual(BeeManager.beeRoot.getDefaultTemplate()),
            EnumBeeType.PRINCESS.ordinal());
        ItemStack drone = BeeManager.beeRoot.getMemberStack(
            BeeManager.beeRoot.templateAsIndividual(BeeManager.beeRoot.getDefaultTemplate()),
            EnumBeeType.DRONE.ordinal());
        ItemStack frame = new ItemStack(PluginApiculture.items.frameUntreated);
        hive.getBeeInventory()
            .setQueen(princess.copy());
        hive.setInventorySlotContents(InventoryApiary.SLOT_FRAMES_1, frame.copy());
        require(
            hive.getBeeInventory()
                .addProduct(drone.copy(), true),
            "offspring");
        ItemStack comb = new ItemStack(PluginApiculture.items.beeComb, 5);
        require(
            hive.getBeeInventory()
                .addProduct(comb.copy(), true),
            "comb");
        int first = InventoryApiary.SLOT_PRODUCT_1;
        require(
            ItemStack.areItemStacksEqual(hive.getStackInSlot(first), drone)
                && ItemStack.areItemStacksEqual(hive.getStackInSlot(first + 1), comb),
            "outputs");
        long before = buffer.getStoredEU();
        require(before >= 128, "charged battery");
        NBTTagCompound saved = cover.writeToNBT(new NBTTagCompound());
        cover.readDataFromNbt(new NBTTagCompound());
        cover.service(player);
        cover.readFromNbt(saved);
        player.capabilities.allowEdit = false;
        cover.service(player);
        player.capabilities.allowEdit = true;
        require(
            buffer.getStoredEU() == before && ItemStack.areItemStacksEqual(hive.getStackInSlot(first + 1), comb),
            "access denied");
        for (int i = 0; i < chest.getSizeInventory(); i++)
            chest.setInventorySlotContents(i, new ItemStack(Blocks.stone, 64));
        chest.setInventorySlotContents(0, new ItemStack(PluginApiculture.items.beeComb, 60));
        cover.service(player);
        require(
            buffer.getStoredEU() == before && chest.getStackInSlot(0).stackSize == 60
                && ItemStack.areItemStacksEqual(hive.getStackInSlot(first + 1), comb),
            "full chest pause");
        chest.decrStackSize(0, 1);
        cover.service(player);
        cover.service(player);
        require(
            buffer.getStoredEU() == before - 128 && chest.getStackInSlot(0).stackSize == 64
                && hive.getStackInSlot(first + 1) == null,
            "one transfer");
        require(
            ItemStack.areItemStacksEqual(
                hive.getBeeInventory()
                    .getQueen(),
                princess) && ItemStack.areItemStacksEqual(hive.getStackInSlot(first), drone)
                && ItemStack.areItemStacksEqual(hive.getStackInSlot(InventoryApiary.SLOT_FRAMES_1), frame),
            "protected slots");
        System.out.println(
            "GTIE PASS: MV apiary cover assembled for 24000 EU, 59+5 combs once for 128 EU, full and denied paused, princess, drone and frame retained");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("GTIE apiary " + message);
    }
}
