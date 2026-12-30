package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEItemPipe;
import gregtech.api.util.GTOreDictUnificator;

/** Separate item rig in the disposable test chunk. No link to the existing water or fabrication equipment. */
final class GalleryItemsSmoke {

    private GalleryItemsSmoke() {}

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("AR-19 tin " + what);
    }

    private static void place(WorldServer world, EntityPlayerMP player, int x, int y, int z, ItemStack item) {
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, .5F, .5F, .5F, 0),
            "site");
    }

    static void endpoints(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        place(world, player, x, y, z, ItemList.Automation_ChestBuffer_LV.get(1));
        BaseMetaTileEntity source = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        source.setFrontFacing(ForgeDirection.UP);
        source.setInventorySlotContents(0, new ItemStack(Blocks.obsidian, 9));
        place(world, player, x + 3, y, z, ItemList.Automation_ChestBuffer_LV.get(1));
        ((BaseMetaTileEntity) world.getTileEntity(x + 3, y, z)).setFrontFacing(ForgeDirection.WEST);
    }

    static MTEItemPipe pipe(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        ItemStack item = GTOreDictUnificator.get(OrePrefixes.pipeMedium, Materials.Tin, 1);
        require(item.getItemDamage() == GalleryItems.ID, "pipe ID " + item.getItemDamage());
        place(world, player, x, y, z, item);
        MTEItemPipe pipe = (MTEItemPipe) ((BaseMetaPipeEntity) world.getTileEntity(x, y, z)).getMetaTileEntity();
        require(pipe.mTickTime == 40 && pipe.getPipeCapacity() == 1 && !pipe.mIsRestrictive, "rating");
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS)
            if (pipe.isConnectedAtSide(side)) pipe.disconnect(side);
        return pipe;
    }

    static void stock(BaseMetaTileEntity host, int expected) {
        int total = 0;
        for (int i = 0; i < host.getSizeInventory(); i++) {
            ItemStack stack = host.getStackInSlot(i);
            if (stack == null) continue;
            require(stack.isItemEqual(new ItemStack(Blocks.obsidian)) && !stack.hasTagCompound(), "changed item");
            total += stack.stackSize;
        }
        require(total == expected, "buffer count " + total);
    }

    static Runnable prepare(WorldServer world, int sx, int sz) {
        ToolSmoke.Tester owner = new ToolSmoke.Tester(world, "Tin");
        // Mirror the bronze test in the other half of rows 10..15, beyond the section test margin.
        int x = (sx & ~15) + 8, y = 235, z = (sz & ~15) + 10;
        owner.setPosition(x + 4.5, y + .5, z + 3.5);
        for (int i = 0; i < 8; i++) {
            int pz = z + (i == 0 || i == 7 ? 2 : 5);
            require(
                world.blockExists(x + i, y, pz) && world.isAirBlock(x + i, y, pz)
                    && world.setBlock(x + i, y, pz, Blocks.stone),
                "landing");
        }
        endpoints(world, owner, x + 2, y + 4, z + 4);
        BaseMetaTileEntity source = (BaseMetaTileEntity) world.getTileEntity(x + 2, y + 4, z + 4);
        BaseMetaTileEntity sink = (BaseMetaTileEntity) world.getTileEntity(x + 5, y + 4, z + 4);
        MTEItemPipe lower = pipe(world, owner, x + 5, y + 2, z + 4);
        MTEItemPipe upper = pipe(world, owner, x + 5, y + 3, z + 4);
        require(upper.connect(ForgeDirection.UP) == 1 && lower.connect(ForgeDirection.UP) == 1, "connect inlet");
        Pos start = new Pos(owner.dimension, x, y, z), end = new Pos(owner.dimension, x + 7, y + 4, z + 5);
        Pos outlet = new Pos(owner.dimension, x + 2, y + 4, z + 4);
        return () -> {
            Survey page = Survey.begin(start, end)
                .sample(pos -> Survey.sample(owner, pos), 256);
            PlatformDraft draft = PlatformDraft.local(page, 1, 0, 1, 6, 4)
                .withStyle(Gallery.FIRST + WorkshopBay.FACE);
            WorkshopBay.Bill bill = new WorkshopBay.Bill(page, draft, null);
            require(bill.clear(), "margin " + bill.reason + " at " + bill.problem);
            GalleryRoute route = new GalleryRoute(page, draft, bill, GalleryRoute.Kind.ITEMS, true, true);
            require(
                route.length == 10 && route.remaining() == 8
                    && route.left == GalleryRoute.Contact.SEND
                    && route.right == GalleryRoute.Contact.RECEIVE
                    && draft.recheck(page, pos -> Survey.sample(owner, pos), false),
                "quote " + route.problem + " ports " + page.code(2, 4, 4) + "/" + page.code(5, 4, 4));
            require(Survey.inspect(new ToolSmoke.Tester(world, "Visitor"), outlet) == Cell.PRIVATE, "foreign source");
            owner.capabilities.allowEdit = false;
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "lost rights");
            owner.capabilities.allowEdit = true;
            source.setFrontFacing(ForgeDirection.DOWN);
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "reversed outlet");
            source.setFrontFacing(ForgeDirection.UP);
            require(draft.recheck(page, pos -> Survey.sample(owner, pos), false), "restored");
            lower.disconnect(ForgeDirection.UP);
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "changed joint");
            Survey broken = Survey.begin(start, end)
                .sample(pos -> Survey.sample(owner, pos), 256);
            require(
                "disconnected".equals(
                    new GalleryRoute(
                        broken,
                        draft,
                        new WorkshopBay.Bill(broken, draft, null),
                        GalleryRoute.Kind.ITEMS,
                        true,
                        true).problem),
                "disconnected");
            stock(source, 9);
            stock(sink, 0);
            require(lower.getStackInSlot(0) == null && upper.getStackInSlot(0) == null, "empty pipes");
            System.out.println(
                "GTIE PASS: AR-19 tin LV buffers, eight missing, nine retained, denied, reversed and broken refused");
        };
    }
}
