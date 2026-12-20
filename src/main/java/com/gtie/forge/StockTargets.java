package com.gtie.forge;

import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import com.google.common.io.ByteStreams;

/** Exact samples, never inventory slots. Store names rather than the world's transient item IDs. */
final class StockTargets {

    static final int LIMIT = 3;
    static final int MAX_GOAL = 999999;
    static final String KEY = "gtieStock";
    private static final int MAX_TAG_BYTES = 4096;

    static final class Target {

        final ItemStack sample;
        final int goal;

        Target(ItemStack sample, int goal) {
            this.sample = sample.copy();
            this.sample.stackSize = 1;
            this.goal = goal;
        }

        int held(IInventory chest) {
            int total = 0;
            for (int i = 0; i < chest.getSizeInventory(); i++) {
                ItemStack stack = chest.getStackInSlot(i);
                if (matches(sample, stack)) total += stack.stackSize;
            }
            return total;
        }
    }

    final List<Target> rows = new ArrayList<>(LIMIT);

    static boolean matches(ItemStack a, ItemStack b) {
        return a != null && b != null
            && b.stackSize > 0
            && a.getItem() == b.getItem()
            && a.getItemDamage() == b.getItemDamage()
            && ItemStack.areItemStackTagsEqual(a, b);
    }

    static boolean allowed(ItemStack stack) {
        if (stack == null || stack.stackSize <= 0
            || stack.getItem() == null
            || stack.getItem() == GtieMod.configurationTool
            || Item.itemRegistry.getNameForObject(stack.getItem()) == null) return false;
        if (!stack.hasTagCompound()) return true;
        try (DataOutputStream counter = new DataOutputStream(ByteStreams.nullOutputStream())) {
            CompressedStreamTools.write(stack.getTagCompound(), counter);
            return counter.size() <= MAX_TAG_BYTES;
        } catch (IOException invalid) {
            return false;
        }
    }

    boolean set(ItemStack sample, int goal) {
        if (!allowed(sample) || goal < 1 || goal > MAX_GOAL) return false;
        for (int i = 0; i < rows.size(); i++) {
            if (matches(rows.get(i).sample, sample)) {
                rows.set(i, new Target(sample, goal));
                return true;
            }
        }
        if (rows.size() == LIMIT) return false;
        rows.add(new Target(sample, goal));
        return true;
    }

    // A future version, damaged list or absent mod must never be rewritten as an empty list.
    static StockTargets read(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        String key = EntityPlayer.PERSISTED_NBT_TAG;
        if (data.hasKey(key) && !data.hasKey(key, 10)) return null;
        NBTTagCompound persisted = data.getCompoundTag(key);
        StockTargets result = new StockTargets();
        if (!persisted.hasKey(KEY)) return result;
        NBTTagCompound saved = persisted.getCompoundTag(KEY);
        int count = saved.getInteger("count");
        if (!saved.hasKey("version", 3) || saved.getInteger("version") != 1
            || !saved.hasKey("count", 3)
            || count < 0
            || count > LIMIT) return null;
        for (int i = 0; i < count; i++) {
            NBTTagCompound row = saved.getCompoundTag("row" + i);
            ItemStack sample = decode(row);
            if (sample == null || !row.hasKey("goal", 3)
                || !result.set(sample, row.getInteger("goal"))
                || result.rows.size() != i + 1) return null;
        }
        return result;
    }

    static ItemStack decode(NBTTagCompound row) {
        String name = row.getString("item");
        Item item = (Item) Item.itemRegistry.getObject(name);
        if (item == null || !name.equals(Item.itemRegistry.getNameForObject(item)) || !row.hasKey("damage", 3))
            return null;
        ItemStack sample = new ItemStack(item, 1, row.getInteger("damage"));
        if (row.hasKey("tag")) {
            if (!row.hasKey("tag", 10)) return null;
            sample.setTagCompound(row.getCompoundTag("tag"));
        }
        return sample.getItemDamage() == row.getInteger("damage") ? sample : null;
    }

    static NBTTagCompound encode(ItemStack stack) {
        NBTTagCompound row = new NBTTagCompound();
        row.setString("item", Item.itemRegistry.getNameForObject(stack.getItem()));
        row.setInteger("damage", stack.getItemDamage());
        if (stack.hasTagCompound()) row.setTag(
            "tag",
            stack.getTagCompound()
                .copy());
        return row;
    }

    boolean same(StockTargets other) {
        if (other == null || rows.size() != other.rows.size()) return false;
        for (int i = 0; i < rows.size(); i++) {
            Target a = rows.get(i), b = other.rows.get(i);
            if (a.goal != b.goal || !matches(a.sample, b.sample)) return false;
        }
        return true;
    }

    void save(EntityPlayer player) {
        NBTTagCompound saved = new NBTTagCompound();
        saved.setInteger("version", 1);
        saved.setInteger("count", rows.size());
        for (int i = 0; i < rows.size(); i++) {
            Target target = rows.get(i);
            NBTTagCompound row = encode(target.sample);
            row.setInteger("goal", target.goal);
            saved.setTag("row" + i, row);
        }
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound persisted = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        persisted.setTag(KEY, saved);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, persisted);
    }
}
