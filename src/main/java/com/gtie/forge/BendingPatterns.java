package com.gtie.forge;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.config.Upgrades;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.energy.IEnergyGrid;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.tile.inventory.AppEngInternalInventory;
import appeng.tile.misc.TileInterface;
import appeng.util.Platform;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;

/** Optional AE2 bridge for a single selected, directed ME Interface. No network extraction or crafting jobs. */
final class BendingPatterns implements PatternUI.Offer {

    private final EntityPlayer actor;
    private final Pos pos, target;
    private final int toolSlot;
    private final long started;
    private final TileInterface iface;
    private final ForgeDirection direction;
    private final IGridNode node;
    private final IGrid grid;
    private final BaseMetaTileEntity host;
    private final MTEBasicMachine machine;
    private final IInventory patterns, storage;
    private final ItemStack blank;
    private boolean spent;

    static boolean supported(TileEntity tile) {
        return tile != null && tile.getClass() == TileInterface.class;
    }

    private static TileEntity access(EntityPlayer player, Pos site) {
        World world = player.worldObj;
        if (world.isRemote || !player.capabilities.allowEdit
            || player.dimension != site.dimension
            || !(player.getDistanceSq(site.x + .5, site.y + .5, site.z + .5) <= 64)
            || !ConfigurationTool.editableOnAllSides(player, player.getHeldItem(), site)) return null;
        TileEntity tile = world.getChunkFromChunkCoords(site.x >> 4, site.z >> 4).chunkTileEntityMap
            .get(new ChunkPosition(site.x & 15, site.y, site.z & 15));
        return tile != null && !tile.isInvalid()
            && tile.getWorldObj() == world
            && tile.xCoord == site.x
            && tile.yCoord == site.y
            && tile.zCoord == site.z ? tile : null;
    }

    static PatternUI.Offer bind(EntityPlayer player, Pos pos, TileEntity tile) {
        if (!supported(tile) || access(player, pos) != tile) return null;
        TileInterface iface = (TileInterface) tile;
        EnumSet<ForgeDirection> directions = iface.getTargets();
        if (directions.size() != 1 || directions.contains(ForgeDirection.UNKNOWN)) return null;
        ForgeDirection face = directions.iterator()
            .next();
        Pos target = new Pos(pos.dimension, pos.x + face.offsetX, pos.y + face.offsetY, pos.z + face.offsetZ);
        TileEntity neighbor = access(player, target);
        if (!(neighbor instanceof BaseMetaTileEntity)) return null;
        BaseMetaTileEntity host = (BaseMetaTileEntity) neighbor;
        if (host.getMetaTileID() != MetaTileEntityIDs.BENDING_MACHINE_MV.ID
            || !(host.getMetaTileEntity() instanceof MTEBasicMachine)) return null;
        return new BendingPatterns(player, pos, iface, target, host, face);
    }

    private BendingPatterns(EntityPlayer actor, Pos pos, TileInterface iface, Pos target, BaseMetaTileEntity host,
        ForgeDirection face) {
        this.actor = actor;
        this.pos = pos;
        this.target = target;
        this.iface = iface;
        this.host = host;
        direction = face;
        machine = (MTEBasicMachine) host.getMetaTileEntity();
        toolSlot = actor.inventory.currentItem;
        started = actor.worldObj.getTotalWorldTime();
        node = iface.getGridNode(ForgeDirection.UNKNOWN);
        grid = node == null ? null : node.getGrid();
        storage = iface.getInventoryByName("storage");
        patterns = iface.getInventoryByName("patterns");
        blank = AEApi.instance()
            .definitions()
            .materials()
            .blankPattern()
            .maybeStack(1)
            .get();
    }

    static boolean authorized(ISecurityGrid security, EntityPlayer player) {
        return MeStock.authorized(security, player) && security.hasPermission(player, SecurityPermissions.BUILD)
            && security.hasPermission(player, SecurityPermissions.INJECT);
    }

    @Override
    public boolean valid(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        long age = player.worldObj.getTotalWorldTime() - started;
        if (spent || actor != player
            || !actor.isEntityAlive()
            || age < 0
            || age > 600
            || toolSlot != player.inventory.currentItem
            || held == null
            || held.getItem() != GtieMod.configurationTool
            || held.stackSize != 1
            || access(player, pos) != iface
            || access(player, target) != host
            || !player.getUniqueID()
                .equals(host.getOwnerUuid())
            || !host.canAccessData()
            || host.isDead()
            || host.getMetaTileEntity() != machine
            || machine.getBaseMetaTileEntity() != host
            || host.getMetaTileID() != MetaTileEntityIDs.BENDING_MACHINE_MV.ID
            || !iface.getTargets()
                .equals(EnumSet.of(direction))
            || grid == null
            || node != iface.getGridNode(ForgeDirection.UNKNOWN)
            || !node.isActive()
            || node.getGrid() != grid
            || iface.getInstalledUpgrades(Upgrades.CRAFTING) != 0
            || storage == null
            || storage.getClass() != AppEngInternalInventory.class
            || iface.getInventoryByName("storage") != storage
            || patterns == null
            || patterns.getClass() != AppEngInternalInventory.class
            || iface.getInventoryByName("patterns") != patterns
            || patterns.getSizeInventory() != 36
            || storage.getSizeInventory() != 9) return false;
        IEnergyGrid power = grid.getCache(IEnergyGrid.class);
        return power != null && power.isNetworkPowered() && authorized(grid.getCache(ISecurityGrid.class), actor);
    }

    private ICraftingPatternDetails decode(ItemStack stack) {
        return ((ICraftingPatternItem) stack.getItem()).getPatternForItem(stack.copy(), actor.worldObj);
    }

    // The grid may still be rebuilding its pattern map. Check this interface's actual slots as well.
    private List<ItemStack> localOutputs() {
        List<ItemStack> outputs = new ArrayList<>();
        for (int i = 0; i < patterns.getSizeInventory(); i++) {
            ItemStack stack = patterns.getStackInSlot(i);
            if (stack == null) continue;
            if (!AEApi.instance()
                .definitions()
                .items()
                .encodedPattern()
                .isSameAs(stack)) return null;
            ICraftingPatternDetails details = decode(stack);
            if (details == null) return null;
            IAEStack<?>[] items = details.getCondensedAEOutputs();
            if (items == null || items.length > 64) return null;
            for (IAEStack<?> output : items)
                if (output instanceof IAEItemStack) outputs.add(MeStock.item((IAEItemStack) output));
        }
        return outputs;
    }

    @Override
    public PatternPage preview() {
        if (!valid(actor)) return null;
        int selector = BendingRecipe.selector(machine);
        if (selector < 1) return null;
        ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
        if (crafting == null) return null;
        Map<IAEStack<?>, ?> published = crafting.getCraftingMultiPatterns();
        List<ItemStack> outputs = localOutputs();
        if (published == null || outputs == null) return null;
        ItemStack stock = storage.getStackInSlot(0);
        int available = StockTargets.matches(blank, stock) && stock.stackSize <= blank.getMaxStackSize()
            ? stock.stackSize
            : 0;
        PatternPage page = new PatternPage(pos, selector, available);
        int limit = 9 * (1 + Math.min(3, iface.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY)));
        int slot = 0;
        for (int i = 0; i < page.rows.length; i++) {
            Row row = BendingRecipe.preview(host, direction.getOpposite(), actor.inventory.getStackInSlot(i), selector);
            if (row.output != null) {
                IAEItemStack key = AEApi.instance()
                    .storage()
                    .createItemStack(row.output.copy());
                if (key == null) return null;
                while (slot < limit && patterns.getStackInSlot(slot) != null) slot++;
                if (published.containsKey(key) || contains(outputs, row.output)) row = row.with(State.CONFLICT, -1);
                else if (slot >= limit) row = row.with(State.FULL, -1);
                else if (available <= 0) row = row.with(State.MISSING, -1);
                else {
                    outputs.add(row.output);
                    row = row.with(State.READY, slot++);
                    available--;
                }
            }
            page.rows[i] = row;
        }
        return page;
    }

    private static boolean contains(List<ItemStack> items, ItemStack wanted) {
        for (ItemStack item : items) if (StockTargets.matches(item, wanted)) return true;
        return false;
    }

    private static NBTTagList one(ItemStack stack) {
        NBTTagList items = new NBTTagList();
        items.appendTag(Platform.writeItemStackToNBT(stack.copy(), new NBTTagCompound()));
        return items;
    }

    private ItemStack encode(Row row) {
        ItemStack encoded = AEApi.instance()
            .definitions()
            .items()
            .encodedPattern()
            .maybeStack(1)
            .get();
        NBTTagCompound data = new NBTTagCompound();
        data.setTag("in", one(row.input));
        data.setTag("out", one(row.output));
        data.setBoolean("crafting", false);
        data.setBoolean("substitute", false);
        data.setBoolean("beSubstitute", false);
        encoded.setTagCompound(data);
        ICraftingPatternDetails details = decode(encoded);
        if (details == null || details.isCraftable()
            || details.canSubstitute()
            || details.canBeSubstitute()
            || !exact(details.getCondensedAEInputs(), row.input)
            || !exact(details.getCondensedAEOutputs(), row.output)) return null;
        return encoded;
    }

    private static boolean exact(IAEStack<?>[] stacks, ItemStack item) {
        return stacks != null && stacks.length == 1
            && stacks[0] instanceof IAEItemStack
            && stacks[0].getStackSize() == item.stackSize
            && StockTargets.matches(item, MeStock.item((IAEItemStack) stacks[0]));
    }

    @Override
    public int confirm(PatternPage shown) {
        int done = 0;
        try {
            if (shown == null || shown.count() == 0 || !shown.same(preview())) return 0;
            for (int i = 0; i < shown.rows.length; i++) {
                Row row = shown.rows[i];
                if (row.state != State.READY) continue;
                if (done > 0) {
                    PatternPage next = preview();
                    if (next == null || next.selector != shown.selector
                        || next.blanks != shown.blanks - done
                        || !row.same(next.rows[i])) break;
                }
                ItemStack encoded = encode(row);
                if (encoded == null || !valid(actor)) break;
                iface.markDirty();
                PatternExchange.Result result = PatternExchange
                    .install(storage, patterns, row.slot, blank, shown.blanks - done, encoded);
                if (result == PatternExchange.Result.REJECTED) break;
                done++;
                if (result == PatternExchange.Result.INSTALLED_BEFORE_INTERRUPT) break;
            }
        } catch (RuntimeException unavailable) {
            // A rejected row stops the batch. Never replay or refund a committed prefix.
        } finally {
            spent = true;
        }
        return done;
    }
}
