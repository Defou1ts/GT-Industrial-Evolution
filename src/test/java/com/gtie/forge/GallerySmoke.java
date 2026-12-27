package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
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
import gregtech.api.metatileentity.implementations.MTECable;
import gregtech.api.util.GTOreDictUnificator;

/** Independent reference path placed only while preparing the disposable test rig, before the recipe starts. */
final class GallerySmoke {

    private GallerySmoke() {}

    private static Pos start(BaseMetaTileEntity host) {
        return new Pos(host.getWorldObj().provider.dimensionId, host.xCoord - 3, host.yCoord + 5, host.zCoord - 3);
    }

    static void prepare(WorldServer world, BaseMetaTileEntity host, ToolSmoke.Tester player) {
        Pos o = start(host);
        BaseMetaTileEntity source = endpoint(world, player, o, 2, ItemList.Battery_Buffer_1by1_MV);
        source.setFrontFacing(ForgeDirection.DOWN);
        BaseMetaTileEntity load = endpoint(world, player, o, 5, ItemList.Machine_MV_Bender);
        require(((MTEBasicMachine) load.getMetaTileEntity()).setMainFacing(ForgeDirection.SOUTH), "load panel");
        load.setFrontFacing(ForgeDirection.WEST);
        MTECable left = copper(world, player, o, 3);
        copper(world, player, o, 4);
        require(left.connect(ForgeDirection.EAST) == 1, "horizontal link");
        for (int i = 0; i < 8; i++) {
            int x = o.x + i;
            if (i == 0 || i == 7) place(world, x, o.y, o.z + 2, Blocks.stone, 0);
            else {
                place(world, x, o.y, o.z + 5, Blocks.stone, 0);
                if (i == 3 || i == 4) place(world, x, o.y + 1, o.z + 2, Blocks.stained_glass, 3);
                else place(world, x, o.y, o.z + 2, Blocks.cobblestone, 0);
                if (i == 2 || i == 5) place(world, x, o.y + 1, o.z + 2, Blocks.stone_stairs, i == 2 ? 0 : 1);
            }
        }
    }

    private static BaseMetaTileEntity endpoint(WorldServer world, ToolSmoke.Tester owner, Pos o, int column,
        ItemList machine) {
        int x = o.x + column, y = o.y + 4, z = o.z + 4;
        ItemStack item = machine.get(1);
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, owner, world, x, y, z, 1, .5F, .5F, .5F, 0),
            "test contact");
        return (BaseMetaTileEntity) world.getTileEntity(x, y, z);
    }

    private static MTECable copper(WorldServer world, ToolSmoke.Tester player, Pos o, int column) {
        ItemStack item = GTOreDictUnificator.get(OrePrefixes.cableGt01, Materials.Copper, 1);
        int x = o.x + column, y = o.y, z = o.z + 4;
        require(
            item.getItemDamage() == GalleryCopper.ID && world.blockExists(x, y, z)
                && world.isAirBlock(x, y, z)
                && ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, x, y, z, 1, .5F, .5F, .5F, 0),
            "copper");
        BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) world.getTileEntity(x, y, z);
        MTECable cable = (MTECable) pipe.getMetaTileEntity();
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS)
            if (cable.isConnectedAtSide(side)) cable.disconnect(side);
        return cable;
    }

    private static void place(WorldServer world, int x, int y, int z, Block block, int meta) {
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z) && world.setBlock(x, y, z, block, meta, 2),
            "isolated gallery fixture");
    }

    static void exercise(WorldServer world, ToolSmoke.Tester owner, ToolSmoke.Tester other, BaseMetaTileEntity host,
        PlatformDraft deck) {
        Pos o = start(host);
        Pos end = new Pos(o.dimension, o.x + 7, o.y + 4, o.z + 5);
        Survey page = Survey.begin(o, end)
            .sample(pos -> Survey.sample(owner, pos), 256);
        SurveyUI.Selection selection = new SurveyUI.Selection(owner);
        selection.first = new Pos(o.dimension, o.x, o.y + 4, o.z);
        selection.last = new Pos(o.dimension, end.x, o.y, end.z);
        SurveyUI.Display display = new SurveyUI.Display(owner, page, selection);
        PlatformDraft bridge = PlatformDraft.local(page, 1, 0, 1, 6, 4)
            .withStyle(Gallery.FIRST + WorkshopBay.FACE);
        WorkshopBay.Bill bill = new WorkshopBay.Bill(page, bridge, null);
        require(bill.clear() && bill.done == 8 && bill.add == 44, "two stairs and glass crossing");
        require(
            Survey.surface(Blocks.stone_stairs, 4) == Cell.BLOCK
                && Survey.surface(Blocks.stone_stairs, 2) == Cell.STEPS_SOUTH
                && !Gallery.stair(Survey.surface(Blocks.stone_stairs, 2))
                && Survey.surface(Blocks.stone_stairs, 3) == Cell.STEPS_NORTH
                && Survey.surface(Blocks.stone_stairs, 6) == Cell.BLOCK
                && Survey.surface(Blocks.stone_stairs, 7) == Cell.BLOCK
                && Survey.surface(Blocks.stone_brick_stairs, 0) == Cell.BLOCK,
            "wrong stairs");
        GalleryRoute route = new GalleryRoute(page, bridge, bill, GalleryRoute.Kind.MV, true, true);
        require(
            route.left == GalleryRoute.Contact.SOURCE && route.right == GalleryRoute.Contact.LOAD
                && route.length == 10
                && route.remaining() == 8
                && route.repairs() == 0
                && route.placed(2, 0)
                && route.placed(3, 0)
                && route.loss() == 20,
            "vertical ports " + page.code(2, 4, 4) + "/" + page.code(5, 4, 4));
        require(
            new GalleryRoute(page, bridge, bill, GalleryRoute.Kind.ME, true, true).length == 0,
            "power ports reject ME");
        // Sample actual half-step collision heights. Both flights must rise toward the middle.
        for (int i : new int[] { 2, 5 }) {
            int x = o.x + i, y = o.y + 1, z = o.z + 2;
            for (int half = 0; half < 2; half++) {
                double px = x + .25 + .5 * half;
                AxisAlignedBB probe = AxisAlignedBB.getBoundingBox(px - .1, y, z + .4, px + .1, y + 1, z + .6);
                List<AxisAlignedBB> boxes = new ArrayList<>();
                Blocks.stone_stairs.addCollisionBoxesToList(world, x, y, z, probe, boxes, owner);
                double top = y;
                for (AxisAlignedBB box : boxes) top = Math.max(top, box.maxY);
                require(top == y + (half == (i == 2 ? 1 : 0) ? 1 : .5), "stair rise");
            }
        }
        require(
            PlatformSync.save(owner, display, bridge, deck) && PlatformSync.project(owner, display, bridge)
                && !PlatformSync.project(other, display, bridge),
            "authorized crossing");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.project(owner, display, bridge), "revoked crossing");
        owner.capabilities.allowEdit = true;
        Survey stale = Survey.capture(
            o,
            end,
            pos -> pos.x == o.x + 2 && pos.y == o.y + 1 && pos.z == o.z + 2 ? Cell.AIR : Survey.inspect(owner, pos));
        require(!PlatformSync.project(owner, new SurveyUI.Display(owner, stale, selection), bridge), "changed step");
        require(
            PlatformDraft.read(owner.getEntityData())
                .same(bridge) && bridge.recheck(page, pos -> Survey.sample(owner, pos), false),
            "unchanged gallery");
        Survey detached = Survey.begin(o, end)
            .sample(
                pos -> pos.x == o.x + 3 && pos.y == o.y && pos.z == o.z + 4 ? GalleryCopper.BASE
                    : Survey.sample(owner, pos),
                256);
        require(
            !PlatformSync.project(owner, new SurveyUI.Display(owner, detached, selection), bridge),
            "changed cable face");
        System.out.println("GTIE PASS: AR-18 two installed, eight missing, stale copper refused");
        System.out.println("GTIE PASS: AR-18 MV buffer down to Bender, 10 copper, 20 EU per packet, ME rejected");
        System.out.println(
            "GTIE PASS: AR-16 two real stair rises, 8 done, 44 missing, shaft access, foreign, stale, revoked");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("AR-16 " + message);
    }
}
