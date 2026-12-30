package com.gtie.forge;

import net.minecraft.init.Blocks;
import net.minecraft.inventory.Container;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import forestry.api.apiculture.BeeManager;
import forestry.api.apiculture.EnumBeeType;
import forestry.apiculture.blocks.BlockApicultureType;
import forestry.apiculture.genetics.BeeDefinition;
import forestry.apiculture.tiles.TileApiary;
import forestry.plugins.PluginApiculture;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Two native generations in a second test line. Advance only this fixture's Forestry updates. */
final class ApiaryCycleSmoke {

    private final WorldServer world;
    private final ToolSmoke.Tester owner;
    private final BaseMetaTileEntity host;
    private final TileApiary hive;
    private final TileEntityChest chest;
    private final ApiaryServiceCover cover;
    private final ItemStack princess = bee(BeeDefinition.FOREST, EnumBeeType.PRINCESS);
    private final ItemStack drone = bee(BeeDefinition.FOREST, EnumBeeType.DRONE);
    private final ItemStack other = bee(BeeDefinition.MEADOWS, EnumBeeType.DRONE);

    ApiaryCycleSmoke(WorldServer world, BaseMetaTileEntity host, ToolSmoke.Tester owner) {
        this.world = world;
        this.host = host;
        this.owner = owner;
        int x = host.xCoord, y = host.yCoord, z = host.zCoord;
        owner.setPosition(x + 1.5, y, z + 1.5);
        ItemStack plate = new ItemStack(GtieMod.apiaryService);
        CoverRegistry.getCoverPlacer(plate)
            .placeCover(owner, plate, host, ForgeDirection.EAST);
        cover = (ApiaryServiceCover) host.getCoverAtSide(ForgeDirection.EAST);
        require(
            world.isAirBlock(x + 1, y, z) && world
                .setBlock(x + 1, y, z, PluginApiculture.blocks.apiculture, BlockApicultureType.APIARY.getMeta(), 3),
            "housing");
        require(world.isAirBlock(x + 2, y, z) && world.setBlock(x + 2, y, z, Blocks.chest), "chest");
        require(
            world.isAirBlock(x + 1, y - 1, z - 1) && world.isAirBlock(x + 1, y, z - 1)
                && world.setBlock(x + 1, y - 1, z - 1, Blocks.grass)
                && world.setBlock(x + 1, y, z - 1, Blocks.yellow_flower),
            "flower");
        hive = (TileApiary) world.getTileEntity(x + 1, y, z);
        chest = (TileEntityChest) world.getTileEntity(x + 2, y, z);
        hive.getAccessHandler()
            .setOwner(owner.getGameProfile());
    }

    void exercise() {
        ItemStack[] slots = owner.inventory.mainInventory;
        slots[8] = slots[0];
        owner.inventory.currentItem = 8;
        slots[0] = princess.copy();
        slots[1] = other.copy();
        require(ForestryCycle.select(owner, hive) == null, "mixed lines");
        slots[1] = drone.copy();
        hive.setInventorySlotContents(2, princess.copy());
        hive.setInventorySlotContents(3, other.copy());
        ItemStack drones = drone.copy();
        drones.stackSize = 2;
        hive.setInventorySlotContents(4, drones.copy());
        require(host.setStoredEU(0), "discharged buffer");
        // Simulate loss of the last EU after the outer check. Native GT refuses the final debit.
        ForestryCycle order = ForestryCycle.select(owner, hive);
        require(order != null, "valid samples");
        order.restart(owner, host, hive, ForgeDirection.WEST.ordinal());
        status("power");
        unchanged(drones, 0);
        require(host.setStoredEU(4096), "fixture charge");
        cover.service(owner);
        unchanged(drones, 4096);
        ItemStack spare = slots[0];
        slots[0] = null;
        order.restart(owner, host, hive, ForgeDirection.WEST.ordinal());
        status("reserve");
        unchanged(drones, 4096);
        slots[0] = spare;
        slots[2] = princess.copy();
        owner.setSneaking(true);
        require(
            owner.theItemInWorldManager.activateBlockOrUseItem(
                owner,
                world,
                owner.getHeldItem(),
                host.xCoord,
                host.yCoord,
                host.zCoord,
                1,
                .875F,
                1,
                .5F),
            "tool click");
        status("armed");
        owner.setSneaking(false);
        NBTTagCompound saved = cover.writeToNBT(new NBTTagCompound());
        spare = slots[2];
        slots[2] = null;
        cover.service(owner);
        status("reserve");
        unchanged(drones, 4096);
        slots[10] = spare;
        hive.setInventorySlotContents(4, null);
        cover.service(owner);
        status("drone");
        require(hive.getStackInSlot(0) == null && host.getStoredEU() == 4096, "no fallback drone");
        hive.setInventorySlotContents(4, drones.copy());
        owner.capabilities.allowEdit = false;
        cover.service(owner);
        status("stopped");
        owner.capabilities.allowEdit = true;
        cover.service(owner);
        unchanged(drones, 4096);
        slots[2] = slots[10];
        slots[10] = null;
        compareRestart();
        status("started");
        require(
            hive.getStackInSlot(2) == null && hive.getStackInSlot(4).stackSize == 1
                && StockTargets.matches(drone, hive.getStackInSlot(4))
                && host.getStoredEU() == 3968,
            "split drone once");
        cover.service(owner);
        require(
            host.getStoredEU() == 3968 && ItemStack.areItemStacksEqual(hive.getStackInSlot(0), princess)
                && ItemStack.areItemStacksEqual(hive.getStackInSlot(1), drone),
            "repeat before native work");
        int first = generation(1);
        int products = collect();
        int before = count(EnumBeeType.DRONE);
        cover.service(owner);
        status("started");
        require(
            hive.getStackInSlot(0)
                .getTagCompound()
                .getInteger("GEN") == 1 && count(EnumBeeType.DRONE) == before - 1
                && ItemStack.areItemStacksEqual(hive.getStackInSlot(1), drone)
                && host.getStoredEU() == 4096 - 128 * (products + 2),
            "second exact pair");
        int second = generation(2);
        products += collect();
        long balance = host.getStoredEU();
        require(
            balance == 4096 - 128 * (products + 2) && ItemStack.areItemStacksEqual(hive.getStackInSlot(3), other)
                && ItemStack.areItemStacksEqual(slots[0], princess)
                && ItemStack.areItemStacksEqual(slots[2], princess)
                && ItemStack.areItemStacksEqual(slots[1], drone),
            "samples and costs");
        require(saved.equals(cover.writeToNBT(new NBTTagCompound())), "no persisted permission");
        cover.readFromNbt(saved);
        cover.service(owner);
        require(hive.getStackInSlot(0) == null && host.getStoredEU() == balance, "disarmed after reload");
        cover.configure(owner);
        slots[10] = slots[0];
        slots[0] = slots[8];
        slots[8] = null;
        owner.inventory.currentItem = 0;
        cover.configure(owner);
        status("off");
        cover.service(owner);
        require(hive.getStackInSlot(0) == null && host.getStoredEU() == balance, "manual stop");
        System.out.println(
            "GTIE PASS: B2 native generations 1 and 2, floor 1 and 2, rollback, revoked edits, stop and reload, "
                + first
                + "/"
                + second
                + " updates, "
                + products
                + " product stacks, "
                + balance
                + " EU");
    }

    private void compareRestart() {
        // Same native menu and snapshot. Pick one drone from two by right-clicking its output.
        Container menu = (Container) hive.getContainer(owner, 0);
        require(menu.canInteractWith(owner) && owner.inventory.getItemStack() == null, "menu");
        ItemStack[] initial = snapshot();
        int clicks = 0;
        for (int slot : new int[] { 2, 0, 4, 1 }) {
            menu.slotClick(menu.getSlotFromInventory(hive, slot).slotNumber, slot == 4 ? 1 : 0, 0, owner);
            clicks++;
        }
        ItemStack[] manual = snapshot();
        require(owner.inventory.getItemStack() == null && host.getStoredEU() == 4096, "manual cursor and energy");
        for (int i = 0; i < initial.length; i++) hive.setInventorySlotContents(i, initial[i]);
        cover.configure(owner);
        status("armed");
        cover.service(owner);
        for (int i = 0; i < manual.length; i++)
            require(ItemStack.areItemStacksEqual(manual[i], hive.getStackInSlot(i)), "same result at " + i);
        require(owner.inventory.getItemStack() == null && host.getStoredEU() == 3968, "assisted cursor and energy");
        System.out
            .println("GTIE PASS: B2 equal native inventories, manual clicks " + clicks + ", armed service 0, 128 EU");
    }

    private ItemStack[] snapshot() {
        ItemStack[] items = new ItemStack[hive.getSizeInventory()];
        for (int i = 0; i < items.length; i++) items[i] = ItemStack.copyItemStack(hive.getStackInSlot(i));
        return items;
    }

    private int generation(int number) {
        for (int tick = 1; tick <= 80000; tick++) {
            hive.updateServerSide();
            if (tick == 100) require(
                BeeManager.beeRoot.getType(hive.getStackInSlot(0)) == EnumBeeType.QUEEN
                    && hive.getStackInSlot(1) == null,
                "native queen");
            if (hive.getStackInSlot(0) == null) {
                for (int slot = 2; slot <= 8; slot++) {
                    ItemStack heir = hive.getStackInSlot(slot);
                    if (BeeManager.beeRoot.getType(heir) == EnumBeeType.PRINCESS && heir.getTagCompound()
                        .getInteger("GEN") == number) return tick;
                }
                throw new AssertionError("GTIE missing generation " + number);
            }
            if (tick == 101) require(
                !hive.getErrorLogic()
                    .hasErrors(),
                "native conditions " + hive.getErrorLogic()
                    .getErrorStates());
        }
        throw new AssertionError(
            "GTIE apiary timeout " + hive.getErrorLogic()
                .getErrorStates());
    }

    private int count(EnumBeeType type) {
        int count = 0;
        for (int i = 2; i <= 8; i++) {
            ItemStack item = hive.getStackInSlot(i);
            if (BeeManager.beeRoot.getType(item) == type) count += item.stackSize;
        }
        return count;
    }

    private int collect() {
        int products = 0;
        for (int i = 2; i <= 8; i++) {
            ItemStack stack = hive.getStackInSlot(i);
            if (stack == null || BeeManager.beeRoot.isMember(stack)) continue;
            cover.service(owner);
            require(hive.getStackInSlot(i) == null && chest.getStackInSlot(0) != null, "product movement");
            products++;
        }
        return products;
    }

    private void unchanged(ItemStack drones, long eu) {
        require(
            host.getStoredEU() == eu && hive.getStackInSlot(0) == null
                && hive.getStackInSlot(1) == null
                && ItemStack.areItemStacksEqual(princess, hive.getStackInSlot(2))
                && ItemStack.areItemStacksEqual(other, hive.getStackInSlot(3))
                && ItemStack.areItemStacksEqual(drones, hive.getStackInSlot(4)),
            "item and energy conservation");
    }

    private void status(String key) {
        require(("gtie.apiary." + key).equals(owner.lastMessage()), key + " got " + owner.lastMessage());
    }

    private static ItemStack bee(BeeDefinition line, EnumBeeType type) {
        return BeeManager.beeRoot
            .getMemberStack(BeeManager.beeRoot.templateAsIndividual(line.getTemplate()), type.ordinal());
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("GTIE apiary cycle " + message);
    }
}
