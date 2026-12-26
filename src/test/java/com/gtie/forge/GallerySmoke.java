package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Independent reference path placed only while preparing the disposable test rig, before the recipe starts. */
final class GallerySmoke {

    private GallerySmoke() {}

    private static Pos start(BaseMetaTileEntity host) {
        return new Pos(host.getWorldObj().provider.dimensionId, host.xCoord - 3, host.yCoord + 5, host.zCoord - 3);
    }

    static void prepare(WorldServer world, BaseMetaTileEntity host) {
        Pos o = start(host);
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

    private static void place(WorldServer world, int x, int y, int z, Block block, int meta) {
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z) && world.setBlock(x, y, z, block, meta, 2),
            "isolated gallery fixture");
    }

    static void exercise(WorldServer world, ToolSmoke.Tester owner, ToolSmoke.Tester other, BaseMetaTileEntity host,
        PlatformDraft deck) {
        Pos o = start(host);
        Pos end = new Pos(o.dimension, o.x + 7, o.y + 3, o.z + 5);
        Survey page = Survey.begin(o, end)
            .sample(pos -> Survey.sample(owner, pos), 256);
        SurveyUI.Selection selection = new SurveyUI.Selection(owner);
        selection.first = new Pos(o.dimension, o.x, o.y + 3, o.z);
        selection.last = new Pos(o.dimension, end.x, o.y, end.z);
        SurveyUI.Display display = new SurveyUI.Display(owner, page, selection);
        PlatformDraft bridge = PlatformDraft.local(page, 1, 0, 1, 6, 4)
            .withStyle(Gallery.FIRST + WorkshopBay.FACE);
        WorkshopBay.Bill bill = new WorkshopBay.Bill(page, bridge, null);
        require(bill.clear() && bill.done == 8 && bill.add == 44, "two stairs and glass crossing");
        require(
            Survey.surface(Blocks.stone_stairs, 4) == Cell.BLOCK && Survey.surface(Blocks.stone_stairs, 2) == Cell.BLOCK
                && Survey.surface(Blocks.stone_brick_stairs, 0) == Cell.BLOCK,
            "wrong stairs");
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
        System.out.println(
            "GTIE PASS: AR-16 two real stair rises, 8 done, 44 missing, shaft access, foreign, stale, revoked");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("AR-16 " + message);
    }
}
