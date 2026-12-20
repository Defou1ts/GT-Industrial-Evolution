package com.gtie.forge;

import java.lang.reflect.Proxy;
import java.util.EnumSet;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.State;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.definitions.ITileDefinition;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.ISecurityGrid;
import appeng.tile.misc.TileInterface;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** Isolated AE2 grid. Exercise real GT recipes, native pattern inventories, permissions and packet bounds. */
final class PatternSmoke {

    private final Pos pos;
    private final TileInterface iface;
    private final BaseMetaTileEntity host;
    private final ToolSmoke.Tester player;
    private final ItemStack blank;
    private final IInventory storage, patterns;
    private int ticks;

    PatternSmoke(WorldServer world, int x, int y, int z) {
        x = (x & ~15) + 7;
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        MeStockSmoke.place(world, x - 1, y, z);
        player = new ToolSmoke.Tester(world, "P1");
        player.setPosition(x + .5, y + 1, z + .5);
        ItemStack[] bar = player.inventory.mainInventory;
        bar[4] = bar[0];
        player.inventory.currentItem = 4;
        bar[0] = ingot(Materials.Steel);
        bar[1] = ingot(Materials.Copper);
        bar[2] = bar[0].copy();
        ItemStack stack = ItemList.Machine_MV_Bender.get(1);
        require(
            world.isAirBlock(x + 1, y, z)
                && ((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, x + 1, y, z, 1, .5F, .5F, .5F, 0),
            "bender");
        host = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z);
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        require(machine.setMainFacing(ForgeDirection.SOUTH), "main face");
        host.setFrontFacing(ForgeDirection.NORTH);
        host.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        ITileDefinition definition = AEApi.instance()
            .definitions()
            .blocks()
            .iface();
        require(
            world.isAirBlock(x, y, z) && world.setBlock(
                x,
                y,
                z,
                definition.maybeBlock()
                    .get(),
                definition.maybeStack(1)
                    .get()
                    .getItemDamage(),
                3),
            "interface");
        iface = (TileInterface) world.getTileEntity(x, y, z);
        iface.setSide(ForgeDirection.WEST);
        require(
            iface.getTargets()
                .equals(EnumSet.of(ForgeDirection.EAST)),
            "direction");
        storage = iface.getInventoryByName("storage");
        patterns = iface.getInventoryByName("patterns");
        blank = AEApi.instance()
            .definitions()
            .materials()
            .blankPattern()
            .maybeStack(1)
            .get();
    }

    private static ItemStack ingot(Materials material) {
        return GTOreDictUnificator.get(OrePrefixes.ingot, material, 1);
    }

    private PatternUI.Offer offer() {
        PatternUI.Offer offer = BendingPatterns.bind(player, pos, iface);
        require(offer != null && offer.valid(player), "live grid and owner");
        return offer;
    }

    boolean tick() {
        ++ticks;
        if (ticks == 40) exercise();
        if (ticks < 75) return false;
        verify(iface);
        ICraftingGrid crafting = iface.getGridNode(ForgeDirection.UNKNOWN)
            .getGrid()
            .getCache(ICraftingGrid.class);
        for (int i = 0; i < 2; i++) {
            ItemStack plate = GTOreDictUnificator
                .get(OrePrefixes.plate, i == 0 ? Materials.Steel : Materials.Copper, 1);
            require(
                crafting.getCraftingMultiPatterns()
                    .containsKey(
                        AEApi.instance()
                            .storage()
                            .createItemStack(plate)),
                "grid publication " + i);
        }
        require(
            offer().preview()
                .count() == 0,
            "no duplicate after publication");
        System.out.println(
            "GTIE PASS: P1 two real blanks, two published Bender patterns, stale, denied, duplicate, interrupted and replay");
        return true;
    }

    private void exercise() {
        for (SecurityPermissions denied : new SecurityPermissions[] { SecurityPermissions.CRAFT,
            SecurityPermissions.BUILD, SecurityPermissions.INJECT, SecurityPermissions.EXTRACT }) {
            ISecurityGrid security = (ISecurityGrid) Proxy.newProxyInstance(
                ISecurityGrid.class.getClassLoader(),
                new Class<?>[] { ISecurityGrid.class },
                (p, m, args) -> args[0] == player && args[1] != denied);
            require(!BendingPatterns.authorized(security, player), "permission " + denied);
        }
        PatternUI.Offer missing = offer();
        PatternPage empty = missing.preview();
        require(
            empty != null && empty.rows[0].state == State.MISSING,
            "real shortage " + (empty == null ? "invalid" : empty.rows[0].state));
        ItemStack seed = blank.copy();
        seed.stackSize = 3;
        iface.getInventoryByName("config")
            .setInventorySlotContents(0, seed.copy());
        storage.setInventorySlotContents(0, seed.copy());
        PatternUI.Offer first = offer();
        PatternPage page = first.preview();
        require(
            page != null && page.count() == 2
                && page.rows[2].state == State.CONFLICT
                && page.rows[0].ticks == 28
                && page.rows[0].rate == 96,
            "quote");
        checkWindow(first, page);
        player.inventory.mainInventory[1] = null;
        require(first.confirm(page) == 0, "changed sample");
        player.inventory.mainInventory[1] = ingot(Materials.Copper);
        PatternUI.Offer revoked = offer();
        player.capabilities.allowEdit = false;
        require(revoked.confirm(page) == 0, "lost edit access");
        player.capabilities.allowEdit = true;
        PatternUI.Offer stale = offer();
        storage.setInventorySlotContents(0, blank.copy());
        require(
            stale.confirm(page) == 0 && patterns.getStackInSlot(0) == null && storage.getStackInSlot(0).stackSize == 1,
            "changed blanks");
        storage.setInventorySlotContents(0, seed.copy());
        PatternUI.Offer finalOffer = offer();
        require(finalOffer.confirm(page) == 2 && finalOffer.confirm(page) == 0, "commit once");
        verify(iface);
        require(
            offer().preview()
                .count() == 0,
            "local duplicate before grid refresh");
        require(
            ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(0), ingot(Materials.Steel))
                && ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(1), ingot(Materials.Copper))
                && host.getStoredEU() == 0,
            "samples and machine unchanged");
        ItemStack installed = patterns.getStackInSlot(0)
            .copy();
        require(
            PatternExchange.install(storage, patterns, 0, blank, 1, patterns.getStackInSlot(1))
                == PatternExchange.Result.REJECTED
                && ItemStack.areItemStacksEqual(patterns.getStackInSlot(0), installed)
                && storage.getStackInSlot(0).stackSize == 1,
            "occupied slot");
        interrupted(false);
        interrupted(true);
    }

    private void checkWindow(PatternUI.Offer offer, PatternPage page) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            buf.markReaderIndex();
            require(page.same(PatternPage.read(buf, player.dimension)), "page round trip");
            buf.resetReaderIndex();
            buf.writeByte(1);
            require(PatternPage.read(buf, player.dimension) == null, "trailing data");
            buf.clear();
            page.write(buf);
            require(
                !PatternUI.INSTANCE.canInteractWith(player, PatternUI.INSTANCE.readGuiData(player, buf)),
                "forged window");
            PatternUI.Display display = new PatternUI.Display(player, offer, page, 77);
            PatternUI.Sync sync = new PatternUI.Sync(display);
            buf.clear();
            buf.writeLong(76);
            sync.readOnServer(1, buf);
            sync.detectAndSendChanges(false);
            require(storage.getStackInSlot(0).stackSize == 3 && patterns.getStackInSlot(0) == null, "stale revision");
        } finally {
            buf.release();
        }
    }

    private void interrupted(boolean after) {
        InventoryBasic source = new InventoryBasic("source", false, 1);
        source.setInventorySlotContents(0, blank.copy());
        InventoryBasic destination = new InventoryBasic("destination", false, 1) {

            @Override
            public void setInventorySlotContents(int i, ItemStack stack) {
                if (after) super.setInventorySlotContents(i, stack);
                throw new IllegalStateException("test notification failure");
            }
        };
        ItemStack encoded = patterns.getStackInSlot(0);
        PatternExchange.Result expected = after ? PatternExchange.Result.INSTALLED_BEFORE_INTERRUPT
            : PatternExchange.Result.REJECTED;
        require(
            PatternExchange.install(source, destination, 0, blank, 1, encoded) == expected
                && (source.getStackInSlot(0) == null) == after
                && (destination.getStackInSlot(0) != null) == after,
            "interruption " + after);
    }

    static void verify(TileInterface iface) {
        ItemStack remaining = iface.getInventoryByName("storage")
            .getStackInSlot(0);
        require(
            remaining != null && remaining.stackSize == 1
                && AEApi.instance()
                    .definitions()
                    .materials()
                    .blankPattern()
                    .isSameAs(remaining),
            "one blank left");
        IInventory patterns = iface.getInventoryByName("patterns");
        for (int i = 0; i < patterns.getSizeInventory(); i++) {
            ItemStack encoded = patterns.getStackInSlot(i);
            if (i >= 2) {
                require(encoded == null, "surplus pattern");
                continue;
            }
            Materials metal = i == 0 ? Materials.Steel : Materials.Copper;
            require(
                encoded != null && encoded.stackSize == 1 && encoded.getItem() instanceof ICraftingPatternItem,
                "encoded");
            ICraftingPatternDetails details = ((ICraftingPatternItem) encoded.getItem())
                .getPatternForItem(encoded, iface.getWorldObj());
            require(
                details != null && !details.isCraftable()
                    && !details.canSubstitute()
                    && details.getCondensedAEInputs().length == 1
                    && details.getCondensedAEOutputs().length == 1
                    && ItemStack.areItemStacksEqual(details.getCondensedInputs()[0].getItemStack(), ingot(metal))
                    && ItemStack.areItemStacksEqual(
                        details.getCondensedOutputs()[0].getItemStack(),
                        GTOreDictUnificator.get(OrePrefixes.plate, metal, 1)),
                "exact IO " + i);
        }
    }

    private static void require(boolean ok, String msg) {
        if (!ok) throw new AssertionError("GTIE P1 " + msg);
    }
}
