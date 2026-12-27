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
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEFluidPipe;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.common.tileentities.storage.MTESuperTank;

/** Water test equipment in the isolated smoke chunk. The two endpoints stay physically separated. */
final class GalleryWaterSmoke {

    private GalleryWaterSmoke() {}

    private static void require(boolean ok, String what) {
        if (!ok) throw new AssertionError("AR-19 " + what);
    }

    private static void place(WorldServer world, EntityPlayerMP player, int x, int y, int z, ItemStack item) {
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, .5F, .5F, .5F, 0),
            "site");
    }

    static void endpoints(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        place(world, player, x, y, z, ItemList.Super_Tank_LV.get(1));
        BaseMetaTileEntity source = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        source.setFrontFacing(ForgeDirection.DOWN);
        // The host rejects external pipe transfers for its first five ticks. Seed the test tank before ticking.
        MTESuperTank tank = (MTESuperTank) source.getMetaTileEntity();
        require(tank.fill(Materials.Water.getFluid(4000), true) == 4000, "water");
        tank.setOutputFluid(true);
        place(world, player, x + 3, y, z, ItemList.Machine_MV_ChemicalBath.get(1));
        BaseMetaTileEntity bath = (BaseMetaTileEntity) world.getTileEntity(x + 3, y, z);
        require(((MTEBasicMachine) bath.getMetaTileEntity()).setMainFacing(ForgeDirection.SOUTH), "bath front");
        bath.setFrontFacing(ForgeDirection.WEST);
    }

    static MTEFluidPipe pipe(WorldServer world, EntityPlayerMP player, int x, int y, int z) {
        ItemStack item = GTOreDictUnificator.get(OrePrefixes.pipeMedium, Materials.Bronze, 1);
        require(item.getItemDamage() == GalleryWater.ID, "bronze ID");
        place(world, player, x, y, z, item);
        MTEFluidPipe pipe = (MTEFluidPipe) ((BaseMetaPipeEntity) world.getTileEntity(x, y, z)).getMetaTileEntity();
        require(pipe.mCapacity == 120 && pipe.getCapacity() == GalleryWater.RATE, "pipe rating");
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS)
            if (pipe.isConnectedAtSide(face)) pipe.disconnect(face);
        return pipe;
    }

    static Runnable prepare(WorldServer world, int sx, int sz) {
        ToolSmoke.Tester owner = new ToolSmoke.Tester(world, "Water");
        // The section fixtures reach local Z=9 at Y=235..236. Keep the full survey in rows 10..15.
        int x = sx & ~15, y = 235, z = (sz & ~15) + 10;
        owner.setPosition(x + 4.5, y + .5, z + 3.5);
        for (int i = 0; i < 8; i++) {
            int pz = z + (i == 0 || i == 7 ? 2 : 5);
            require(
                world.blockExists(x + i, y, pz) && world.isAirBlock(x + i, y, pz)
                    && world.setBlock(x + i, y, pz, Blocks.stone),
                "landing");
        }
        endpoints(world, owner, x + 2, y + 4, z + 4);
        MTEFluidPipe pipe = pipe(world, owner, x + 3, y, z + 4);
        pipe(world, owner, x + 4, y, z + 4);
        require(pipe.connect(ForgeDirection.EAST) == 1, "span");
        Pos start = new Pos(owner.dimension, x, y, z);
        Pos end = new Pos(owner.dimension, x + 7, y + 4, z + 5);
        Pos tankPos = new Pos(owner.dimension, x + 2, y + 4, z + 4);
        return () -> {
            Survey page = Survey.begin(start, end)
                .sample(pos -> Survey.sample(owner, pos), 256);
            PlatformDraft draft = PlatformDraft.local(page, 1, 0, 1, 6, 4)
                .withStyle(Gallery.FIRST + WorkshopBay.FACE);
            WorkshopBay.Bill bill = new WorkshopBay.Bill(page, draft, null);
            require(bill.clear(), "bridge " + bill.reason + " at " + bill.problem);
            GalleryRoute route = new GalleryRoute(page, draft, bill, GalleryRoute.Kind.WATER, true, true);
            require(
                route.length == 10 && route.remaining() == 8
                    && route.repairs() == 0
                    && draft.recheck(page, pos -> Survey.sample(owner, pos), false),
                "water path " + route.problem);
            require(Survey.inspect(new ToolSmoke.Tester(world, "OtherWater"), tankPos) == Cell.PRIVATE, "foreign tank");
            owner.capabilities.allowEdit = false;
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "revoked access");
            owner.capabilities.allowEdit = true;
            MTESuperTank tank = (MTESuperTank) ((BaseMetaTileEntity) world.getTileEntity(x + 2, y + 4, z + 4))
                .getMetaTileEntity();
            tank.setOutputFluid(false);
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "disabled output");
            tank.setOutputFluid(true);
            require(draft.recheck(page, pos -> Survey.sample(owner, pos), false), "restored");
            pipe.disconnect(ForgeDirection.EAST);
            require(!draft.recheck(page, pos -> Survey.sample(owner, pos), false), "stale joint");
            Survey split = Survey.begin(start, end)
                .sample(pos -> Survey.sample(owner, pos), 256);
            require(
                "disconnected".equals(
                    new GalleryRoute(
                        split,
                        draft,
                        new WorkshopBay.Bill(split, draft, null),
                        GalleryRoute.Kind.WATER,
                        true,
                        true).problem),
                "broken joint");
            require(tank.getDrainableStack().amount == 4000 && pipe.getFluidAmount() == 0, "unchanged water");
            System.out.println(
                "GTIE PASS: AR-19 bronze 2400 L/s, eight missing, 4000 L retained, access and stale joint refused");
        };
    }
}
