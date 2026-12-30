package com.gtie.forge;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.forge.PatternPage.Row;

/** Read-only fixed input/yield pairs for a single requested product. A published copy is not a second recipe. */
final class PatternVariants {

    static final int LIMIT = 64;

    static final class Recipe {

        final ItemStack input;
        final int amount;
        final BitSet slots = new BitSet();

        Recipe(ItemStack input, int amount) {
            this.input = input;
            this.amount = amount;
        }

        boolean matches(ItemStack ingredient, int yieldSize) {
            return amount == yieldSize && ItemStack.areItemStacksEqual(input, ingredient);
        }

        boolean matches(Row proposed) {
            return matches(proposed.input, proposed.output.stackSize);
        }
    }

    private final List<Recipe> recipes = new ArrayList<>();

    int size() {
        return recipes.size();
    }

    Recipe get(int index) {
        return recipes.get(index);
    }

    void add(ItemStack input, int amount, int slot) {
        Recipe recipe = find(input, amount);
        if (recipe == null) {
            recipe = new Recipe(input, amount);
            recipes.add(recipe);
        }
        if (slot >= 0) recipe.slots.set(slot);
    }

    private Recipe find(ItemStack input, int amount) {
        for (Recipe recipe : recipes) if (recipe.matches(input, amount)) return recipe;
        return null;
    }

    // Stable across publication order. Always show a matching pair first.
    void sort(Row proposed) {
        recipes.sort(
            Comparator.comparing((Recipe r) -> !r.matches(proposed))
                .thenComparingInt(r -> Item.getIdFromItem(r.input.getItem()))
                .thenComparingInt(r -> r.input.getItemDamage())
                .thenComparingInt(r -> r.input.stackSize)
                .thenComparingInt(r -> r.amount));
    }

    boolean same(PatternVariants other) {
        if (other == null || size() != other.size()) return false;
        for (int i = 0; i < size(); i++) {
            Recipe a = get(i), b = other.get(i);
            if (!a.matches(b.input, b.amount) || !a.slots.equals(b.slots)) return false;
        }
        return true;
    }

    void write(PacketBuffer buf) {
        buf.writeByte(size());
        for (Recipe recipe : recipes) {
            PatternPage.writeStack(buf, recipe.input);
            buf.writeByte(recipe.amount)
                .writeByte(recipe.slots.cardinality());
            for (int i = recipe.slots.nextSetBit(0); i >= 0; i = recipe.slots.nextSetBit(i + 1)) buf.writeByte(i);
        }
    }

    static PatternVariants read(PacketBuffer buf, Row row, int capacity) {
        int count = buf.readUnsignedByte();
        // At most one bounded local inventory list plus one bounded AE2 list per product.
        if (count < 1 || count > 2 * LIMIT) return null;
        PatternVariants result = new PatternVariants();
        BitSet used = new BitSet();
        for (int i = 0; i < count; i++) {
            ItemStack input = PatternPage.readStack(buf);
            int amount = buf.readUnsignedByte(), n = buf.readUnsignedByte();
            if (!BendingRecipe.plain(input) || amount < 1
                || amount > 64
                || amount > row.output.getMaxStackSize()
                || result.find(input, amount) != null
                || n > capacity
                || count == 1 && n < 2) return null;
            Recipe recipe = new Recipe(input, amount);
            for (int j = 0; j < n; j++) {
                int slot = buf.readUnsignedByte();
                if (slot >= capacity || used.get(slot)) return null;
                used.set(slot);
                recipe.slots.set(slot);
            }
            result.recipes.add(recipe);
        }
        result.sort(row);
        return result;
    }
}
