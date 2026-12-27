package com.gtie.forge;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.CraftingAllow;
import appeng.api.config.SecurityPermissions;
import appeng.api.definitions.IDefinitions;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridHost;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.parts.IPartHost;
import appeng.api.storage.IMEMonitor;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.storage.data.IItemList;
import appeng.api.util.AEColor;
import appeng.api.util.WorldCoord;
import appeng.crafting.CraftingLink;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
import io.netty.buffer.Unpooled;

/** One physical ME drive, isolated test power and cell. No patterns installed or jobs submitted. */
final class MeStockSmoke {

    static void place(WorldServer world, int x, int y, int z) {
        IDefinitions defs = AEApi.instance()
            .definitions();
        require(world.blockExists(x, y, z) && world.isAirBlock(x, y, z) && world.isAirBlock(x, y - 1, z), "site");
        require(
            world.setBlock(
                x,
                y - 1,
                z,
                defs.blocks()
                    .energyCellCreative()
                    .maybeBlock()
                    .get()),
            "test power");
        require(
            world.setBlock(
                x,
                y,
                z,
                defs.blocks()
                    .drive()
                    .maybeBlock()
                    .get()),
            "drive");
        IInventory inv = (IInventory) world.getTileEntity(x, y, z);
        inv.setInventorySlotContents(
            0,
            defs.items()
                .cell1k()
                .maybeStack(1)
                .get());
    }

    static void placeGlass(WorldServer world, int x, int y, int z, EntityPlayer player) {
        IDefinitions defs = AEApi.instance()
            .definitions();
        require(
            world.blockExists(x, y, z) && world.isAirBlock(x, y, z)
                && world.setBlock(
                    x,
                    y,
                    z,
                    defs.blocks()
                        .multiPart()
                        .maybeBlock()
                        .get()),
            "glass test site");
        IPartHost host = (IPartHost) world.getTileEntity(x, y, z);
        require(
            host.addPart(
                defs.parts()
                    .cableGlass()
                    .stack(AEColor.Transparent, 1),
                ForgeDirection.UNKNOWN,
                player) == ForgeDirection.UNKNOWN,
            "install glass cable");
    }

    static IMEMonitor<IAEItemStack> monitor(TileEntity drive) {
        IGrid grid = ((IGridHost) drive).getGridNode(ForgeDirection.UNKNOWN)
            .getGrid();
        IStorageGrid storage = grid.getCache(IStorageGrid.class);
        return storage.getItemInventory();
    }

    static void put(EntityPlayer player, TileEntity drive, ItemStack sample, int units) {
        require(
            monitor(drive)
                .injectItems(stack(sample, units), Actionable.MODULATE, new PlayerSource(player, (IActionHost) drive))
                == null,
            "inject test stock");
    }

    private static IAEItemStack stack(ItemStack sample, int units) {
        return AEApi.instance()
            .storage()
            .createItemStack(sample.copy())
            .setStackSize(units);
    }

    static Runnable exercise(WorldServer world, Pos root) {
        int x = root.x, y = root.y + 38, z = root.z;
        Pos pos = new Pos(root.dimension, x, y, z);
        TileEntity tile = world.getTileEntity(x, y, z);
        ToolSmoke.Tester player = new ToolSmoke.Tester(world, "MeStock");
        player.setPosition(x + .5, y, z + 1.5);
        ItemStack[] bar = player.inventory.mainInventory;
        bar[1] = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1);
        bar[2] = GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Copper, 1);
        bar[3] = GTOreDictUnificator.get(OrePrefixes.circuit, Materials.LV, 1);
        require(StockUI.supported(tile), "recognized ME drive");
        StockUI.Opening opening = new StockUI.Opening(player, pos, tile, 1);
        require(opening.valid(), "powered ME access");
        require(GalleryRoute.drive(GalleryDrive.sample(tile, player)), "powered vertical ME contact");
        Pos glass = new Pos(root.dimension, x, y + 1, z);
        require(Survey.sample(player, glass) == GalleryRoute.encodeGlass(ForgeDirection.DOWN.flag), "powered glass");
        require(Survey.sample(player, glass, true) == CampusFeed.GLASS + ForgeDirection.DOWN.flag, "street glass");
        int[] held = { 80, 24, 12 }, goals = { 128, 64, 16 };
        for (int i = 0; i < 3; i++) {
            require(opening.edit(opening.revision, i + 1, goals[i]), "set target");
            put(player, tile, bar[i + 1], held[i]);
        }
        ItemStack other = bar[1].copy()
            .setStackDisplayName("different");
        put(player, tile, other, 7);
        check(opening, held);
        checkJobs(opening.targets, monitor(tile).getStorageList(), other);
        check(opening, held);
        put(player, tile, bar[1], 8);
        check(opening, new int[] { 88, 24, 12 });
        for (SecurityPermissions denied : new SecurityPermissions[] { SecurityPermissions.EXTRACT,
            SecurityPermissions.CRAFT, SecurityPermissions.BUILD }) {
            ISecurityGrid security = (ISecurityGrid) Proxy.newProxyInstance(
                ISecurityGrid.class.getClassLoader(),
                new Class<?>[] { ISecurityGrid.class },
                (p, m, args) -> args[0] == player && args[1] != denied);
            if (denied != SecurityPermissions.BUILD)
                require(!MeStock.authorized(security, player), "permission " + denied);
            require(!GalleryDrive.authorized(security, player), "survey permission " + denied);
        }
        player.capabilities.allowEdit = false;
        require(!opening.edit(opening.revision, 0, 0), "access revoked");
        require(Survey.sample(player, glass) == Survey.Cell.PRIVATE.ordinal(), "private glass");
        require(Survey.sample(player, glass, true) == Survey.Cell.PRIVATE.ordinal(), "private street glass");
        player.capabilities.allowEdit = true;
        StockUI.Opening second = new StockUI.Opening(player, pos, tile, 1);
        require(!opening.valid() && second.valid() && second.targets.rows.size() == 3, "reopen");
        require(world.setBlockToAir(x, y - 1, z), "cut power");
        return () -> {
            require(!second.valid() && !new StockUI.Opening(player, pos, tile, 1).valid(), "unpowered");
            require(!GalleryRoute.drive(GalleryDrive.sample(tile, player)), "unpowered ME contact");
            require(Survey.sample(player, glass) == Survey.Cell.UNSUPPORTED.ordinal(), "unpowered glass");
            require(Survey.sample(player, glass, true) == Survey.Cell.UNSUPPORTED.ordinal(), "unpowered street glass");
            System.out.println("GTIE PASS: AR-18 powered glass, access and power loss refused");
            System.out.println("GTIE PASS: AR-18 powered ME Drive contact, power loss refused");
            world.setBlockToAir(x, y + 1, z);
            ((IInventory) tile).setInventorySlotContents(0, null);
            world.setBlockToAir(x, y, z);
            System.out
                .println("GTIE PASS: ME drive 80/24/12 to 88/24/12, access and power revoked, detached CPU 32/40/4");
        };
    }

    private static void check(StockUI.Opening opening, int[] held) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            opening.write(packet);
            require(packet.readableBytes() == 22 + 3 * 40 && packet.readLong() == opening.revision, "ME header");
            packet.skipBytes(12);
            require(packet.readUnsignedByte() == 3 && !packet.readBoolean(), "no idle CPU");
            for (int i = 0; i < 3; i++) {
                packet.skipBytes(13);
                require(
                    packet.readLong() == held[i] && packet.readLong() == 0
                        && packet.readLong() == 0
                        && packet.readUnsignedByte() == StockUI.Line.NONE.ordinal()
                        && packet.readUnsignedShort() == (2 << i),
                    "ME quantities");
            }
        } finally {
            packet.release();
        }
    }

    // Real AE cluster accounting with staged remaining output, detached from the live grid.
    private static final class Cluster extends CraftingCPUCluster {

        void expand() {
            availableStorage += 1024;
        }

        void allowPlayer() {
            craftingAllowMode = CraftingAllow.ALLOW_ALL;
        }

        Cluster(ItemStack item, int remaining, boolean standalone) {
            super(new WorldCoord(0, 0, 0), new WorldCoord(0, 0, 0));
            availableStorage = 1024;
            if (item == null) {
                craftingAllowMode = CraftingAllow.ONLY_NONPLAYER;
                return;
            }
            NBTTagCompound link = new NBTTagCompound();
            link.setBoolean("req", false);
            link.setBoolean("standalone", standalone);
            myLastLink = new CraftingLink(link, this);
            waitingFor.add(stack(item, remaining));
            remainingItemCount = 999;
            finalOutput.init(stack(item, remaining + 8));
            getFinalMultiOutput().decStackSize(8);
        }
    }

    private static ICraftingPatternDetails pattern(ItemStack sample, int size) {
        return (ICraftingPatternDetails) Proxy.newProxyInstance(
            ICraftingPatternDetails.class.getClassLoader(),
            new Class<?>[] { ICraftingPatternDetails.class },
            (p, m, args) -> new IAEStack<?>[] { stack(sample, size) });
    }

    private static void checkJobs(StockTargets targets, IItemList<IAEItemStack> stock, ItemStack other) {
        ItemStack plate = targets.rows.get(0).sample;
        Cluster plates = new Cluster(plate, 16, true), idle = new Cluster(null, 0, false);
        Set<ICraftingCPU> cpus = new HashSet<>(
            Arrays.asList(plates, plates, new Cluster(plate, 50, false), new Cluster(other, 15, true), idle));
        Map<IAEStack<?>, List<ICraftingPatternDetails>> patterns = new HashMap<>();
        patterns.put(stack(plate, 1), Collections.singletonList(pattern(plate, 6)));
        StockUI.Snapshot plan = MeStock.snapshot(targets, stock, cpus, patterns);
        require(
            !plan.freeCpu && plan.rows[0].incoming == 16
                && plan.rows[0].shortage(128) == 32
                && plan.rows[0].rounded(128) == 36
                && plan.rows[1].shortage(64) == 40
                && plan.rows[2].shortage(16) == 4
                && plan.rows[2].batch == 0,
            "pending once and rounding");
        idle.allowPlayer();
        Set<ICraftingCPU> single = Collections.singleton(idle);
        MeStock.Reading before = new MeStock.Reading(plan, null, 1, patterns, single, stock);
        require(before.same(new MeStock.Reading(plan, null, 1, patterns, single, stock)), "unchanged capacity");
        idle.expand();
        require(
            !before.same(new MeStock.Reading(plan, null, 1, patterns, single, stock)),
            "same cluster changed capacity");
        patterns.put(stack(plate, 1), Arrays.asList(pattern(plate, 6), pattern(plate, 4)));
        plan = MeStock.snapshot(targets, stock, cpus, patterns);
        require(plan.rows[0].batch == StockPlan.VARIABLE && plan.rows[0].request(128) == 32, "ask AE for the gap");
        plates.setSuspended(true);
        plan = MeStock.snapshot(targets, stock, cpus, patterns);
        require(plan.rows[0].request(128) == -1, "unknown incoming still blocks");
        patterns.put(stack(plate, 1), Arrays.asList(pattern(plate, 6), pattern(plate, 4), pattern(other, 6)));
        plan = MeStock.snapshot(targets, stock, cpus, patterns);
        require(plan.freeCpu && plan.rows[0].shortage(128) == -1 && plan.rows[0].batch == -1, "ambiguous");
    }

    private static void require(boolean success, String reason) {
        if (!success) throw new AssertionError("ME stock " + reason);
    }
}
