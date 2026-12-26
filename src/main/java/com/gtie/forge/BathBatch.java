package com.gtie.forge;

import static gregtech.api.recipe.RecipeMaps.chemicalBathRecipes;
import static gregtech.api.util.GTRecipeConstants.COMPRESSION_TIER;
import static gregtech.api.util.GTRecipeConstants.EXPLODE;
import static gregtech.api.util.GTRecipeConstants.ON_FIRE;
import static net.minecraftforge.common.util.ForgeDirection.DOWN;
import static net.minecraftforge.common.util.ForgeDirection.UP;

import java.nio.charset.StandardCharsets;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.fluids.FluidStack;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTRecipe;
import gregtech.common.tileentities.storage.MTESuperTank;

/** One vertical column. The storage, dedicated input tanks and input inventory save in the same chunk. */
final class BathBatch {

    private final EntityPlayer owner;
    private final World world;
    private final Pos base;
    private final BaseMetaTileEntity source, machine;
    private final MTESuperTank tank;
    private final MTEBasicMachineWithRecipe bath;
    private final TileEntityChest chest;
    private final int slot;
    private final long start;
    private boolean spent;

    static boolean supported(TileEntity tile) {
        return tile instanceof BaseMetaTileEntity
            && ((BaseMetaTileEntity) tile).getMetaTileID() == MetaTileEntityIDs.SUPER_TANK_LV.ID;
    }

    static BathBatch bind(EntityPlayer player, Pos base, TileEntity tile) {
        World world = player.worldObj;
        if (!supported(tile) || world.isRemote
            || base.dimension != player.dimension
            || base.y < 0
            || base.y > world.getHeight() - 4
            || !world.blockExists(base.x, base.y, base.z)) return null;
        TileEntity middle = world.getTileEntity(base.x, base.y + 1, base.z);
        TileEntity top = world.getTileEntity(base.x, base.y + 2, base.z);
        if (!(middle instanceof BaseMetaTileEntity) || top == null || top.getClass() != TileEntityChest.class)
            return null;
        BaseMetaTileEntity source = (BaseMetaTileEntity) tile, machine = (BaseMetaTileEntity) middle;
        if (!(source.getMetaTileEntity() instanceof MTESuperTank)
            || !(machine.getMetaTileEntity() instanceof MTEBasicMachineWithRecipe)
            || source.getMetaTileEntity()
                .getClass() != MTESuperTank.class
            || machine.getMetaTileEntity()
                .getClass() != MTEBasicMachineWithRecipe.class)
            return null;
        return new BathBatch(player, base, source, machine, (TileEntityChest) top);
    }

    private BathBatch(EntityPlayer player, Pos pos, BaseMetaTileEntity source, BaseMetaTileEntity machine,
        TileEntityChest chest) {
        owner = player;
        world = player.worldObj;
        base = pos;
        this.source = source;
        this.machine = machine;
        tank = (MTESuperTank) source.getMetaTileEntity();
        bath = (MTEBasicMachineWithRecipe) machine.getMetaTileEntity();
        this.chest = chest;
        slot = player.inventory.currentItem;
        start = world.getTotalWorldTime();
    }

    private boolean accessible(TileEntity tile, int offset) {
        int x = base.x, y = base.y + offset, z = base.z;
        return !tile.isInvalid() && tile.getWorldObj() == world
            && tile.xCoord == x
            && tile.yCoord == y
            && tile.zCoord == z
            && owner.getDistanceSq(x + .5, y + .5, z + .5) < 64
            && world.blockExists(x, y, z)
            && ConfigurationTool.editableOnAllSides(owner, owner.getHeldItem(), new Pos(base.dimension, x, y, z))
            && world.getTileEntity(x, y, z) == tile;
    }

    boolean valid(EntityPlayer player) {
        long age = world.getTotalWorldTime() - start;
        ItemStack tool = player.getHeldItem();
        int x = base.x, y = base.y + 2, z = base.z;
        return !spent && owner == player
            && player.worldObj == world
            && player.dimension == base.dimension
            && player.isEntityAlive()
            && player.capabilities.allowEdit
            && age >= 0
            && age <= 600
            && slot == player.inventory.currentItem
            && tool != null
            && tool.stackSize == 1
            && tool.getItem() == GtieMod.configurationTool
            && accessible(source, 0)
            && accessible(machine, 1)
            && accessible(chest, 2)
            && supported(source)
            && source.getMetaTileEntity() == tank
            && tank.getBaseMetaTileEntity() == source
            && machine.getMetaTileID() == MetaTileEntityIDs.CHEMICAL_BATH_MV.ID
            && machine.getMetaTileEntity() == bath
            && bath.getBaseMetaTileEntity() == machine
            && player.getUniqueID()
                .equals(source.getOwnerUuid())
            && player.getUniqueID()
                .equals(machine.getOwnerUuid())
            && source.isUseableByPlayer(player)
            && machine.isUseableByPlayer(player)
            && world.blockExists(x - 1, y, z)
            && world.blockExists(x + 1, y, z)
            && world.blockExists(x, y, z - 1)
            && world.blockExists(x, y, z + 1)
            && world.getBlock(x, y, z) == Blocks.chest
            && chest.isUseableByPlayer(player)
            && Blocks.chest.func_149951_m(world, x, y, z) == chest;
    }

    private static boolean plain(ItemStack stack) {
        return stack != null && stack.getItem() != null
            && !stack.hasTagCompound()
            && stack.stackSize > 0
            && stack.stackSize <= 64
            && stack.stackSize <= stack.getMaxStackSize()
            && stack.getItemDamage() >= 0
            && stack.getItemDamage() < 32767;
    }

    private boolean idleBath() {
        if (!machine.isAllowedToWork() || bath.getRecipeMap() != chemicalBathRecipes
            || bath.mMaxProgresstime != 0
            || bath.mProgresstime != 0
            || bath.getDrainableStack() != null
            || !bath.isDrainableStackSeparate()
            || bath.mOutputFluid != null
            || bath.getStackInSlot(bath.getInputSlot()) != null
            || bath.getStackInSlot(bath.getSpecialSlotIndex()) != null
            || bath.getStackInSlot(bath.getCircuitSlot()) != null) return false;
        // GT checks a single product against the first output. Never pool space across other slots.
        for (int i = 0; i < bath.mOutputItems.length; i++)
            if (bath.mOutputItems[i] != null || (i > 0 && bath.getStackInSlot(bath.getOutputSlot() + i) != null))
                return false;
        return bath.mOutputItems.length > 0;
    }

    private static boolean validFluid(FluidStack stack, int capacity) {
        return stack == null || stack.amount > 0 && stack.amount <= capacity
            && stack.tag == null
            && stack.getFluid() != null
            && stack.getFluid()
                .getName()
                .getBytes(StandardCharsets.UTF_8).length <= 96;
    }

    BathQuote preview() {
        return preview(0);
    }

    private BathQuote preview(int requested) {
        if (!valid(owner) || tank.isOutputFluid() || tank.allowOverflow() || !idleBath()) return null;
        ItemStack input = chest.getStackInSlot(0);
        FluidStack stored = tank.getDrainableStack();
        FluidStack held = bath.getFillableStack();
        if (!plain(input) || (stored == null && held == null)
            || !validFluid(stored, tank.getRealCapacity())
            || bath.getCapacity() != BathQuote.MV_CAPACITY
            || !validFluid(held, BathQuote.MV_CAPACITY)
            || (stored != null && held != null && !stored.isFluidEqual(held))) return null;
        FluidStack stock = stored == null ? new FluidStack(held.getFluid(), 0) : stored;
        FluidStack recipeFluid = held == null ? stored : held;
        GTRecipe recipe = chemicalBathRecipes.findRecipeQuery()
            .items(input.copy())
            .fluids(recipeFluid.copy())
            .dontCheckStackSizes(true)
            .voltage(128)
            .find();
        if (recipe == null || !recipe.mEnabled
            || recipe.mFakeRecipe
            || recipe.mHidden
            || recipe.mSpecialItems != null
            || recipe.mSpecialValue != 0
            || recipe.getMetadataOrDefault(EXPLODE, false)
            || recipe.getMetadataOrDefault(ON_FIRE, false)
            || recipe.getMetadataOrDefault(COMPRESSION_TIER, 0) > 0
            || recipe.mEUt <= 0
            || recipe.mEUt > 128
            || recipe.mDuration <= 0
            || recipe.mInputs.length != 1
            || recipe.mOutputs.length != 1
            || recipe.mFluidInputs.length != 1
            || recipe.mFluidOutputs.length != 0
            || recipe.getInputChance(0) != 10000
            || recipe.getOutputChance(0) != 10000
            || recipe.getFluidInputChance(0) != 10000
            || !plain(recipe.mInputs[0])
            || recipe.mInputs[0].stackSize != 1
            || !recipe.mInputs[0].isItemEqual(input)
            || !plain(recipe.mOutputs[0])
            || recipe.mOutputs[0].stackSize != 1
            || input.stackSize > recipe.mOutputs[0].getMaxStackSize()
            || !stock.isFluidEqual(recipe.mFluidInputs[0])) return null;
        int per = recipe.mFluidInputs[0].amount;
        // A large supply can be reviewed. Only an explicitly selected lot may enter the bath.
        if (BathQuote.bathLimit(per) == 0) return null;
        ItemStack product = recipe.mOutputs[0];
        ItemStack prior = bath.getStackInSlot(bath.getOutputSlot());
        int capacity = Math.min(64, Math.min(machine.getInventoryStackLimit(), product.getMaxStackSize()));
        if (capacity < input.stackSize || (recipe.mNeedsEmptyOutput && (prior != null || input.stackSize > 1)))
            return null;
        // The recipe check uses the raw output, but GT unifies it before inserting it into the slot.
        if (!ItemStack.areItemStacksEqual(product, GTOreDictUnificator.get(true, product.copy()))) return null;
        if (prior != null && (!plain(prior) || !product.isItemEqual(prior) || prior.stackSize > capacity)) return null;
        BathQuote quote = new BathQuote(
            base,
            input,
            product,
            stock,
            per,
            held == null ? 0 : held.amount,
            prior == null ? 0 : prior.stackSize,
            capacity);
        if (requested != 0) {
            quote = quote.select(requested);
            if (quote == null || quote.oversized()) return null;
        }
        int draw = quote.draw(quote.available());
        if (draw > 0 && (!quote.fluid(draw)
            .isFluidStackIdentical(source.drain(UP, draw, false))
            || machine.fill(DOWN, quote.fluid(draw), false) != draw)) return null;
        return machine.canInsertItem(bath.getInputSlot(), input.copy(), UP.ordinal()) ? quote : null;
    }

    int confirm(BathQuote shown, boolean partial) {
        try {
            if (shown == null || shown.dispatch(partial) == 0 || !shown.same(preview(shown.requested))) return 0;
            int count = shown.dispatch(partial);
            return transfer(shown, count) ? count : 0;
        } catch (RuntimeException unavailable) {
            return 0;
        } finally {
            spent = true;
        }
    }

    private boolean transfer(BathQuote shown, int count) {
        int amount = shown.draw(count);
        FluidStack expected = shown.fluid(shown.inBath + amount);
        ItemStack batch = shown.input.copy();
        batch.stackSize = count;
        ItemStack left = count == shown.input.stackSize ? null : shown.input.copy();
        if (left != null) left.stackSize -= count;
        // Only exact native storage types are allowed. No shared handlers, cross-chunk saves or delayed debits.
        source.markDirty();
        machine.markDirty();
        chest.markDirty();
        boolean complete = false;
        try {
            if (amount > 0 && (!shown.fluid(amount)
                .isFluidStackIdentical(source.drain(UP, amount, true)) || !remaining(shown.stock, amount)
                || machine.fill(DOWN, shown.fluid(amount), true) != amount)) return false;
            if (!expected.isFluidStackIdentical(bath.getFillableStack())) return false;
            // Exclusive physical hold: this tank is input-only and the bath has one item input.
            if (!machine.canInsertItem(bath.getInputSlot(), batch.copy(), UP.ordinal())
                || !ItemStack.areItemStacksEqual(chest.getStackInSlot(0), shown.input)
                || bath.getStackInSlot(bath.getInputSlot()) != null) return false;
            chest.setInventorySlotContents(0, ItemStack.copyItemStack(left));
            machine.setInventorySlotContents(bath.getInputSlot(), batch.copy());
            complete = ItemStack.areItemStacksEqual(bath.getStackInSlot(bath.getInputSlot()), batch)
                && ItemStack.areItemStacksEqual(chest.getStackInSlot(0), left)
                && expected.isFluidStackIdentical(bath.getFillableStack())
                && remaining(shown.stock, amount);
            return complete;
        } finally {
            if (!complete) {
                bath.setInventorySlotContents(bath.getInputSlot(), null);
                chest.setInventorySlotContents(0, shown.input.copy());
                if (amount > 0) {
                    bath.setFillableStack(shown.fluid(shown.inBath));
                    tank.setDrainableStack(shown.stock.copy());
                }
            }
        }
    }

    private boolean remaining(FluidStack stock, int amount) {
        FluidStack rest = tank.getDrainableStack();
        return rest == null ? amount == stock.amount : stock.isFluidEqual(rest) && rest.amount == stock.amount - amount;
    }
}
