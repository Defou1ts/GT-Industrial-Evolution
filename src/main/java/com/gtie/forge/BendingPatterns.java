package com.gtie.forge;

import static gregtech.api.recipe.RecipeMaps.benderRecipes;
import static gregtech.api.recipe.RecipeMaps.wiremillRecipes;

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
import com.gtie.forge.PatternLayout.Status;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;
import com.gtie.forge.PatternUI.Source;
import com.gtie.forge.PatternUI.WatchMode;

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

/**
 * Optional AE2 bridge for one selected ME Interface and an optional adjacent partner. No network extraction or crafting
 * jobs.
 */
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
    private final boolean wiremill;
    private final IInventory patterns, storage;
    private final ItemStack blank;
    private boolean spent;
    private String installationWarning;
    private StockTargets reviewedTargets;
    private PatternReceipt reviewedReceipt;
    private final Tracking singleWatch = new Tracking(), pairWatch = new Tracking();

    private static final class Tracking {

        PlateWatch index;
        PatternPage unseen;
        boolean recent;
    }

    private BendingPatterns partner;
    private boolean searched;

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

    static BendingPatterns bind(EntityPlayer player, Pos pos, TileEntity tile) {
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
        if (!(host.getMetaTileEntity() instanceof MTEBasicMachine)
            || host.getMetaTileID() != MetaTileEntityIDs.BENDING_MACHINE_MV.ID
                && host.getMetaTileID() != MetaTileEntityIDs.WIREMILL_MV.ID)
            return null;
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
        wiremill = host.getMetaTileID() == MetaTileEntityIDs.WIREMILL_MV.ID;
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
            || host.getMetaTileID()
                != (wiremill ? MetaTileEntityIDs.WIREMILL_MV.ID : MetaTileEntityIDs.BENDING_MACHINE_MV.ID)
            || machine.getRecipeMap() != (wiremill ? wiremillRecipes : benderRecipes)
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

    private boolean readSlots(PatternMatches matches, int offset) {
        for (int i = 0; i < patterns.getSizeInventory(); i++) {
            ItemStack stack = patterns.getStackInSlot(i);
            if (stack == null) continue;
            if (!AEApi.instance()
                .definitions()
                .items()
                .encodedPattern()
                .isSameAs(stack) || !matches.add(decode(stack), offset < 0 ? -1 : offset + i)) return false;
        }
        return true;
    }

    // Never pick an arbitrary neighbour, or bind a replacement while the window is open.
    private BendingPatterns findPartner() {
        BendingPatterns found = null;
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Pos next = new Pos(pos.dimension, pos.x + side.offsetX, pos.y + side.offsetY, pos.z + side.offsetZ);
            if (next.equals(target) || !actor.worldObj.blockExists(next.x, next.y, next.z)) continue;
            BendingPatterns other = bind(actor, next, access(actor, next));
            if (other == null || other.grid != grid
                || other.host == host
                || !other.valid(actor)
                || BendingRecipe.selector(other.machine) < 1) continue;
            if (found != null) return null;
            found = other;
        }
        return found;
    }

    @Override
    public PatternPage preview() {
        if (!valid(actor)) return null;
        if (!searched) {
            searched = true;
            try {
                partner = findPartner();
            } catch (RuntimeException unavailable) {
                // An optional neighbour cannot prevent a single-interface review.
                partner = null;
            }
        }
        return quote(false, 0, null);
    }

    @Override
    public PatternPage pairedPreview() {
        if (partner == null) return null;
        try {
            return quote(true, 0, null);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    private final class Destination {

        final int selector = BendingRecipe.selector(machine);
        final int limit = 9 * (1 + Math.min(3, iface.getInstalledUpgrades(Upgrades.PATTERN_CAPACITY)));
        int available, slot;

        Destination() {
            ItemStack stock = storage.getStackInSlot(0);
            available = StockTargets.matches(blank, stock) && stock.stackSize <= blank.getMaxStackSize()
                ? stock.stackSize
                : 0;
        }

        Row price(ItemStack sample, PatternMatches matches) {
            Row row = BendingRecipe
                .preview(host, direction.getOpposite(), sample, selector, machine.getRecipeMap(), 128);
            return reserve(row, matches, false);
        }

        Row reprice(PatternReceipt.Line line, PatternMatches matches) {
            int target = line.location % 36;
            if (patterns.getStackInSlot(target) != null) return null;
            Row row = BendingRecipe
                .preview(host, direction.getOpposite(), line.input, selector, machine.getRecipeMap(), 128);
            if (!ItemStack.areItemStacksEqual(row.input, line.input)
                || !ItemStack.areItemStacksEqual(row.output, line.output)) return null;
            row = matches.check(row, false);
            if (row.state != State.READY) return row;
            if (target >= limit) return row.with(State.FULL, -1);
            if (available <= 0) return row.with(State.MISSING, -1);
            matches.reserve(row.output);
            available--;
            return row.with(State.READY, target);
        }

        int firstFree() {
            if (available > 0) for (int i = 0; i < limit; i++) if (patterns.getStackInSlot(i) == null) return i;
            return -1;
        }

        Row plate(ItemStack ingot, ItemStack plate, boolean missing) {
            Row row = BendingRecipe.preview(host, direction.getOpposite(), ingot, selector, benderRecipes, 128);
            if (!ItemStack.areItemStacksEqual(row.input, ingot) || !ItemStack.areItemStacksEqual(row.output, plate))
                return null;
            return missing ? row.with(State.NO_INGOT, -1) : row;
        }

        Row reserve(Row row, PatternMatches matches, boolean skipExisting) {
            if (row.output == null) return row;
            row = matches.check(row, skipExisting);
            if (row.state != State.READY) return row;
            while (slot < limit && patterns.getStackInSlot(slot) != null) slot++;
            if (slot >= limit) return row.with(State.FULL, -1);
            if (available <= 0) return row.with(State.MISSING, -1);
            matches.reserve(row.output);
            available--;
            return row.with(State.READY, slot++);
        }
    }

    @Override
    public PatternPage preview(PatternChoice choice) {
        if (choice == null || choice.wiremill != wiremill) return null;
        return quote(false, 0, choice);
    }

    @Override
    public WatchMode watchMode(PatternPage primary) {
        if (primary == null) return WatchMode.HIDDEN;
        boolean pair = primary.second != null;
        Tracking track = pair ? pairWatch : singleWatch;
        if (pair ? !primary.canPairPlates() : !primary.canFindPlates()) return WatchMode.HIDDEN;
        try {
            if (!valid(actor) || pair && (partner == null || !partner.valid(actor))) return WatchMode.HIDDEN;
            track.index = PlateWatch.open(
                actor,
                node,
                pos,
                direction.ordinal(),
                pair ? partner.pos : null,
                pair ? partner.direction.ordinal() : -1);
            if (track.index == null) return WatchMode.HIDDEN;
            if (!track.index.active) return track.index.replacing() ? WatchMode.REPLACE : WatchMode.OFF;
            track.recent = false;
            track.unseen = quote(pair, 0, null, pair ? Source.PAIRED_WATCHED : Source.WATCHED);
            if (!primary.sameSites(track.unseen)) {
                track.unseen = null;
                return WatchMode.HIDDEN;
            }
            track.recent = track.unseen.rows[0].state == State.EMPTY;
            return track.recent ? WatchMode.RECENT : WatchMode.NEW;
        } catch (RuntimeException unavailable) {
            track.index = null;
            return WatchMode.HIDDEN;
        }
    }

    @Override
    public boolean toggleWatch(PatternPage shown) {
        try {
            if (shown == null) return false;
            boolean pair = shown.second != null;
            PlateWatch watch = (pair ? pairWatch : singleWatch).index;
            if (watch == null || !shown.same(quote(pair, 0, null, pair ? Source.PAIRED_INGOTS : Source.INGOTS)))
                return false;
            return watch.save(actor, node, watch.active ? null : shown);
        } catch (RuntimeException unavailable) {
            return false;
        } finally {
            spent = true;
        }
    }

    @Override
    public PatternPage previewPlates(Source source) {
        if (source == Source.ITEMS || source == Source.REMAINDER) return null;
        if (source.tracked()) {
            boolean pair = source.pairedPlates();
            Tracking track = pair ? pairWatch : singleWatch;
            if (track.index == null || track.unseen == null) return null;
            PatternPage fresh = quote(pair, 0, null, source);
            if (!track.unseen.sameSites(fresh)) return null;
            if (!track.recent && (!track.unseen.same(fresh) || !track.index.save(actor, node, fresh))) return null;
            track.unseen = null;
            return fresh;
        }
        if (source == Source.TARGETS || source == Source.PAIRED_TARGETS) {
            reviewedTargets = StockTargets.read(actor);
            if (reviewedTargets == null) return null;
        }
        return quote(source.pairedPlates(), 0, null, source);
    }

    @Override
    public PatternPage previewRemainder(PatternReceipt opening) {
        // Freeze the original positions. A new installation replaces the player's last receipt.
        if (opening == null || reviewedReceipt != null) return null;
        reviewedReceipt = opening;
        return quote(opening.second != null, 0, null, Source.REMAINDER);
    }

    private PatternPage remainder(PatternPage page, int start, Destination a, Destination b, PatternMatches matches) {
        if (reviewedReceipt == null || !reviewedReceipt.canReview(page)
            || start == 0 && !reviewedReceipt.sameSnapshot(receipt())) return null;
        int index = 0;
        for (int i = 0; i < reviewedReceipt.lines.length; i++) {
            if (!reviewedReceipt.unpaidEmpty(i)) continue;
            PatternReceipt.Line line = reviewedReceipt.lines[i];
            if (index >= start) {
                Row row = (line.second() ? b : a).reprice(line, matches);
                if (row == null) return null;
                page.rows[index] = row;
                if (line.second()) page.routeToSecond(index);
            }
            index++;
        }
        while (index < page.rows.length) page.rows[index++] = new Row(null, null, 0, 0, State.EMPTY, -1);
        return page;
    }

    private PatternPage quote(boolean paired, int start, PatternChoice choice) {
        return quote(paired, start, choice, Source.ITEMS);
    }

    private PatternPage quote(boolean paired, int start, PatternChoice choice, Source source) {
        if (source == Source.REMAINDER) {
            if (choice != null || reviewedReceipt == null || paired != (reviewedReceipt.second != null)) return null;
        } else
            if (source != Source.ITEMS && (paired != source.pairedPlates() || choice != null || wiremill)) return null;
        if (!valid(actor) || paired && (partner == null || !partner.valid(actor))) return null;
        Destination a = new Destination();
        Destination b = paired ? partner.new Destination() : null;
        if (a.selector < 1 || paired && b.selector < 1) return null;
        if (choice != null && (paired || choice.selector != a.selector || choice.wiremill != wiremill)) return null;
        ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
        if (crafting == null) return null;
        Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> published = crafting.getCraftingMultiPatterns();
        if (published == null) return null;
        // Discard an unreadable optional neighbour as a unit. A paired quote requires both sites.
        PatternMatches adjacent = new PatternMatches(published);
        if (partner != null && (paired || partner.valid(actor)) && !partner.readSlots(adjacent, paired ? 36 : -1)) {
            if (paired) return null;
            adjacent = new PatternMatches(published);
        }
        PatternMatches matches = adjacent;
        if (!readSlots(matches, 0)) return null;
        PatternPage page = paired
            ? new PatternPage(
                pos,
                a.selector,
                a.available,
                wiremill,
                partner.pos,
                b.selector,
                b.available,
                partner.wiremill)
            : new PatternPage(pos, a.selector, a.available, wiremill);
        if (source == Source.REMAINDER) return remainder(page, start, a, b, matches);
        if (source != Source.ITEMS) {
            StockTargets goals = null;
            if (source == Source.TARGETS || source == Source.PAIRED_TARGETS) {
                if (reviewedTargets == null || !reviewedTargets.same(StockTargets.read(actor))) return null;
                goals = reviewedTargets;
            }
            Tracking track = paired ? pairWatch : singleWatch;
            PlateWatch filter = source.tracked() ? track.index : null;
            if (source.tracked() && (filter == null || !filter.active || !filter.current(actor, node))) return null;
            boolean skipExisting = goals == null;
            int freeA = paired ? a.firstFree() : -1, freeB = paired ? b.firstFree() : -1;
            return PlateStock.fill(page, start, grid, goals, filter, track.recent, (index, ingot, plate, missing) -> {
                Row left = a.plate(ingot, plate, missing);
                Row row = left == null ? null : a.reserve(left, matches, skipExisting);
                if (!paired || row != null && !row.canReserve()) return row;

                // Price both input faces independently. Keep the original A-first batch.
                Row right = b.plate(ingot, plate, missing);
                if (right != null && (row == null || row.state != State.READY)) {
                    row = b.reserve(right, matches, skipExisting);
                    // Discovery reuses this index for the next material if the output already exists.
                    if (skipExisting && row.hasMatch()) return null;
                    page.routeToSecond(index);
                }
                if (row != null && row.canReserve()) {
                    Row recipe = row.with(State.READY, -1);
                    int slotA = left != null && left.same(recipe) ? freeA : -1;
                    int slotB = right != null && right.same(recipe) ? freeB : -1;
                    if (slotA >= 0 || slotB >= 0) page.offerSites(index, slotA, slotB);
                }
                return row;
            });
        }
        // An NEI review never includes unrelated hotbar items. Only the server's resolved row can be installed.
        if (choice != null) {
            page.rows[0] = a.price(choice.input, matches);
            for (int i = 1; i < page.rows.length; i++) page.rows[i] = new Row(null, null, 0, 0, State.EMPTY, -1);
            return choice.matches(page) ? page : null;
        }
        // Alternate destinations in hotbar order. Only a READY row reserves a slot and blank.
        for (int i = start; i < page.rows.length; i++) {
            boolean useB = paired && i % 2 == 1;
            ItemStack sample = actor.inventory.getStackInSlot(i);
            Row row = (useB ? b : a).price(sample, matches);
            // In a mixed pair a fallback can turn the same copper wire into a spring instead of fine wire.
            if (paired && wiremill == partner.wiremill && row.state != State.READY && row.state != State.EMPTY) {
                Row alternate = (useB ? a : b).price(sample, matches);
                if (alternate.state == State.READY || row.state == State.UNSUPPORTED && alternate.output != null) {
                    row = alternate;
                    useB = !useB;
                }
            }
            if (useB) page.routeToSecond(i);
            page.rows[i] = row;
        }
        return page;
    }

    // AE2 has no per-provider drain and recoverable move contract. Inspect copies only, even on an idle grid.
    @Override
    public PatternLayout layout(PatternPage opened) {
        if (opened == null || partner == null
            || wiremill
            || partner.wiremill
            || !valid(actor)
            || !partner.valid(actor)
            || !pos.equals(opened.pos)
            || !partner.pos.equals(opened.second)) return null;
        BendingPatterns current = findPartner();
        if (current == null || current.iface != partner.iface) return null;
        Destination a = new Destination(), b = partner.new Destination();
        if (a.selector < 1 || a.selector != opened.selector || b.selector < 1 || b.selector != opened.secondSelector)
            return null;
        ICraftingGrid crafting = grid.getCache(ICraftingGrid.class);
        if (crafting == null) return null;
        Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> published = crafting.getCraftingMultiPatterns();
        if (published == null) return null;
        PatternMatches matches = new PatternMatches(published);
        if (!readSlots(matches, 0) || !partner.readSlots(matches, PatternLayout.SLOTS)) return null;

        int[] free = new int[b.limit];
        int count = 0;
        for (int j = 0; j < b.limit; j++) if (partner.patterns.getStackInSlot(j) == null) free[count++] = j;
        PatternLayout plan = new PatternLayout(count);
        for (int i = 0; i < PatternLayout.SLOTS; i++) {
            ItemStack original = patterns.getStackInSlot(i);
            if (original == null) continue;
            ICraftingPatternDetails pattern = decode(original);
            if (pattern == null) return null;
            ItemStack input = PatternMatches.single(pattern.getCondensedAEInputs());
            ItemStack output = PatternMatches.single(pattern.getCondensedAEOutputs());
            if (original.stackSize != 1 || pattern.isCraftable()
                || pattern.isInputOnly()
                || pattern.canSubstitute()
                || pattern.canBeSubstitute()
                || input == null
                || output == null) {
                plan.add(new PatternLayout.Line(i, -1, null, null, Status.UNSUPPORTED));
                continue;
            }
            Status status = i >= a.limit ? Status.INACTIVE : compatible(i, input, output, a, b, matches);
            if (status == Status.FIT && plan.planned() == count) status = Status.FULL;
            int to = status == Status.FIT ? free[plan.planned()] : -1;
            plan.add(new PatternLayout.Line(i, to, input, output, status));
        }
        return plan;
    }

    private Status compatible(int slot, ItemStack input, ItemStack output, Destination a, Destination b,
        PatternMatches matches) {
        Row source = a.plate(input, output, false);
        if (source == null) return Status.SOURCE;
        Row observed = matches.check(source, false);
        // The one expected conflict is the physical original itself, also visible through grid publication.
        if (observed.state != State.CONFLICT || observed.existingSlot != slot) return Status.CONFLICT;
        return b.plate(input, output, false) == null ? Status.TARGET : Status.FIT;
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
    public String installationWarning() {
        return installationWarning;
    }

    @Override
    public PatternReceipt receipt() {
        if (!valid(actor)) return null;
        PatternReceipt receipt = PatternReceipt.last(actor);
        if (receipt == null || !pos.equals(receipt.first)) return null;
        // Read only the already bound, permitted sites. Saved coordinates never select a world lookup.
        for (PatternReceipt.Line line : receipt.lines) {
            BendingPatterns site = line.second() ? partner : this;
            try {
                if (site == null || line.second() && !site.pos.equals(receipt.second) || !site.valid(actor)) continue;
                ItemStack stack = site.patterns.getStackInSlot(line.location % 36);
                if (stack == null) line.now = PatternReceipt.Slot.EMPTY;
                else if (stack.stackSize == 1 && AEApi.instance()
                    .definitions()
                    .items()
                    .encodedPattern()
                    .isSameAs(stack)) {
                        ICraftingPatternDetails details = site.decode(stack);
                        if (details != null) line.now = !details.isCraftable() && !details.canSubstitute()
                            && !details.canBeSubstitute()
                            && exact(details.getCondensedAEInputs(), line.input)
                            && exact(details.getCondensedAEOutputs(), line.output) ? PatternReceipt.Slot.MATCH
                                : PatternReceipt.Slot.DIFFERENT;
                    }
            } catch (RuntimeException unavailable) {
                // Unknown is distinct from an empty slot. The original receipt remains historical.
            }
        }
        return receipt;
    }

    @Override
    public int confirm(PatternPage shown, PatternChoice choice, Source source, int only, boolean atB) {
        int done = 0;
        try {
            if (shown == null || shown.count() == 0 || only < -1 || only < 0 && atB) return 0;
            boolean paired = shown.second != null;
            PatternPage fresh = quote(paired, 0, choice, source);
            if (!shown.same(fresh)) return 0;
            // Clients select a reviewed row and site, never an inventory slot or stack.
            Row single = only < 0 ? null : source.selection(fresh, only, atB);
            if (only >= 0 && single == null) return 0;
            NBTTagCompound record = PatternReceipt.plan(fresh, single, atB)
                .begin(actor);
            if (record == null) {
                installationWarning = "gtie.pattern.history_error";
                return 0;
            }
            int left = shown.blanks, right = shown.secondBlanks;
            for (int i = 0; i < shown.rows.length; i++) {
                if (only >= 0 && only != i) continue;
                Row row = single == null ? shown.rows[i] : single;
                if (row.state != State.READY) continue;
                if (done > 0) {
                    // A paid row becomes a conflict. Reprice the next exact entry before spending another blank.
                    PatternPage next = quote(paired, i, null, source);
                    if (next == null || next.selector != shown.selector
                        || next.secondSelector != shown.secondSelector
                        || next.blanks != left
                        || next.secondBlanks != right
                        || next.toSecond(i) != shown.toSecond(i)
                        || !row.same(next.rows[i])) break;
                }
                ItemStack encoded = encode(row);
                if (encoded == null || !valid(actor) || paired && !partner.valid(actor)) break;
                boolean useB = single == null ? shown.toSecond(i) : atB;
                BendingPatterns site = useB ? partner : this;
                site.iface.markDirty();
                installationWarning = "gtie.pattern.uncertain";
                PatternReceipt.progress(record, done, true);
                PatternExchange.Result result = PatternExchange
                    .install(site.storage, site.patterns, row.slot, site.blank, useB ? right : left, encoded);
                if (result == PatternExchange.Result.UNCERTAIN) break;
                installationWarning = null;
                if (result == PatternExchange.Result.REJECTED) {
                    PatternReceipt.progress(record, done, false);
                    break;
                }
                if (useB) right--;
                else left--;
                done++;
                PatternReceipt.progress(record, done, false);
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
