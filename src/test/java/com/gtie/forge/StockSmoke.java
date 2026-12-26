package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
import io.netty.buffer.Unpooled;

/** Runs inside the isolated GTNH save fixture. No client or stock order is simulated here. */
final class StockSmoke {

    static void exercise(WorldServer world, Pos root) {
        int x = root.x, y = root.y + 32, z = root.z;
        Pos pos = new Pos(root.dimension, x, y, z);
        require(world.blockExists(x, y, z) && world.isAirBlock(x, y, z) && world.isAirBlock(x, y + 1, z), "free site");
        require(world.setBlock(x, y, z, Blocks.chest), "single chest");
        TileEntityChest chest = (TileEntityChest) world.getTileEntity(x, y, z);
        ToolSmoke.Tester player = new ToolSmoke.Tester(world, "Stock");
        player.setPosition(x + 0.5, y, z + 1.5);
        ItemStack[] bar = player.inventory.mainInventory;
        bar[1] = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1);
        bar[2] = GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Copper, 1);
        bar[3] = GTOreDictUnificator.get(OrePrefixes.circuit, Materials.LV, 1);
        bar[4] = bar[1].copy();
        bar[4].setStackDisplayName("distinct");
        put(chest, 0, bar[1], 64);
        put(chest, 1, bar[1], 16);
        put(chest, 2, bar[2], 24);
        put(chest, 3, bar[3], 12);
        put(chest, 4, bar[4], 7);
        put(chest, 5, GTOreDictUnificator.get(OrePrefixes.plate, Materials.Copper, 1), 9);
        NBTTagCompound original = new NBTTagCompound();
        chest.writeToNBT(original);
        require(!StockUI.INSTANCE.canInteractWith(player, StockUI.INSTANCE.readGuiData(player, null)), "wire open");
        StockUI.Opening view = new StockUI.Opening(player, pos, chest, 1);
        bar[0] = bar[0].copy(); // NetHandlerPlayServer replaces the held stack after a block click.
        require(view.valid() && view.targets.rows.isEmpty(), "empty");
        long first = view.revision;
        require(
            !view.edit(first, 0, 1) && !view.edit(first, 9, 2)
                && !view.edit(first, 1, -1)
                && !view.edit(first, 1, StockTargets.MAX_GOAL + 1),
            "bad request");
        require(view.edit(first, 1, 128) && !view.edit(first, 0, 0), "reject stale removal");
        require(
            view.targets.rows.get(0)
                .held(chest) == 80,
            "split stacks, exclude different tag and meta");
        require(
            view.edit(view.revision, 2, 64) && view.edit(view.revision, 3, 16) && !view.edit(view.revision, 4, 5),
            "bounded list");
        check(view, chest);
        require(StockTargets.read(new ToolSmoke.Tester(world, "Independent")).rows.isEmpty(), "separate player");
        StockUI.Opening again = new StockUI.Opening(player, pos, chest, 1);
        require(!again.edit(view.revision, 0, 0), "earlier window");
        check(again, chest);
        NBTTagCompound after = new NBTTagCompound();
        chest.writeToNBT(after);
        require(
            original.equals(after) && bar[1].stackSize == 1 && bar[2].stackSize == 1 && bar[3].stackSize == 1,
            "item conservation");
        put(chest, 1, bar[1], 32);
        require(
            again.targets.rows.get(0)
                .held(chest) == 96,
            "live change");
        require(again.edit(again.revision, 1, 80) && again.targets.rows.size() == 3, "update exact");
        require(again.edit(again.revision, 0, 0) && again.edit(again.revision, 4, 9), "replace row");
        require(
            StockTargets.read(player).rows.get(2)
                .held(chest) == 7,
            "tagged sample");
        bar[4].setStackDisplayName("changed");
        require(
            !again.edit(again.revision, 4, 3) && StockTargets.read(player).rows.get(2)
                .held(chest) == 7,
            "sample changed");
        player.capabilities.allowEdit = false;
        require(!again.edit(again.revision, 0, 0), "access revoked");
        player.capabilities.allowEdit = true;
        require(!again.valid(), "revocation sticks");
        StockUI.Opening covered = new StockUI.Opening(player, pos, chest, 1);
        require(covered.valid() && world.setBlock(x, y + 1, z, Blocks.stone) && !covered.valid(), "blocked chest");
        world.setBlockToAir(x, y + 1, z);
        StockUI.Opening stale = new StockUI.Opening(player, pos, chest, 1);
        require(stale.valid(), "reopen");
        for (int i = 0; i < chest.getSizeInventory(); i++) chest.setInventorySlotContents(i, null);
        world.setBlockToAir(x, y, z);
        require(world.setBlock(x, y, z, Blocks.chest) && !stale.valid(), "replacement");
        world.setBlockToAir(x, y, z);
        NBTTagCompound saved = player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag(StockTargets.KEY);
        saved.setInteger("version", 99);
        require(StockTargets.read(player) == null && saved.getInteger("version") == 99, "future untouched");
        System.out.println("GTIE PASS: stock 48/40/4, refresh, exact NBT, conservation and revoked access");
    }

    private static void check(StockUI.Opening view, TileEntityChest chest) {
        int[] goals = { 128, 64, 16 }, held = { 80, 24, 12 };
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            view.write(packet);
            require(packet.readLong() == view.revision, "revision");
            packet.skipBytes(12);
            require(packet.readUnsignedByte() == 3, "three rows");
            for (int i = 0; i < 3; i++) {
                packet.skipBytes(9);
                require(
                    packet.readInt() == goals[i] && packet.readInt() == held[i]
                        && packet.readUnsignedShort() == (2 << i)
                        && view.targets.rows.get(i)
                            .held(chest) == held[i],
                    "physical count");
            }
            require(!packet.isReadable(), "bounded display");
        } finally {
            packet.release();
        }
    }

    private static void put(TileEntityChest chest, int slot, ItemStack sample, int count) {
        ItemStack stack = sample.copy();
        stack.stackSize = count;
        chest.setInventorySlotContents(slot, stack);
    }

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE local stock " + why);
    }
}
