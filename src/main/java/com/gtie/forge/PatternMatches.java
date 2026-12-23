package com.gtie.forge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;

import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import appeng.api.AEApi;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;

/** Per review. AE2 identifies the processing stacks, not the remote machine or its circuit. */
final class PatternMatches {

    private final Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> published;
    private final Map<IAEStack<?>, List<Local>> local = new HashMap<>();

    private final List<ItemStack> planned = new ArrayList<>();

    private static final class Local {

        final ICraftingPatternDetails pattern;
        final int slot;

        Local(ICraftingPatternDetails pattern, int slot) {
            this.pattern = pattern;
            this.slot = slot;
        }
    }

    PatternMatches(Map<IAEStack<?>, ? extends List<ICraftingPatternDetails>> published) {
        this.published = published;
    }

    // Local slots can change before the grid republishes. Never discard either observation.
    boolean add(ICraftingPatternDetails pattern, int location) {
        if (pattern == null) return false;
        IAEStack<?>[] outputs = pattern.getCondensedAEOutputs();
        if (outputs == null || outputs.length > PatternVariants.LIMIT) return false;
        for (IAEStack<?> output : outputs) {
            if (output == null) return false;
            if (output instanceof IAEItemStack) {
                local.computeIfAbsent(output, key -> new ArrayList<>())
                    .add(new Local(pattern, location));
            }
        }
        return true;
    }

    void reserve(ItemStack output) {
        planned.add(output);
    }

    Row check(Row row, boolean skipExisting) {
        IAEItemStack key = AEApi.instance()
            .storage()
            .createItemStack(row.output.copy());
        if (key == null) throw new IllegalStateException("Missing AE2 pattern output");
        for (ItemStack output : planned)
            if (StockTargets.matches(output, row.output)) return row.with(State.REPEATED, -1);
        List<ICraftingPatternDetails> grid = published.get(key);
        List<Local> slots = local.get(key);
        if (grid == null && slots == null) return row;
        // Unfiltered discovery skips all occupied outputs without resolving every recipe in the material table.
        if (skipExisting) return row.with(State.CONFLICT, -1);
        PatternVariants variants = new PatternVariants();
        if (slots != null) {
            if (slots.size() > PatternVariants.LIMIT) return row.with(State.AMBIGUOUS, -1);
            for (Local slot : slots)
                if (!include(variants, row.output, slot.pattern, slot.slot)) return row.with(State.AMBIGUOUS, -1);
        }
        if (grid != null) {
            if (grid.isEmpty() || grid.size() > PatternVariants.LIMIT) return row.with(State.AMBIGUOUS, -1);
            for (ICraftingPatternDetails pattern : grid)
                if (!include(variants, row.output, pattern, -1)) return row.with(State.AMBIGUOUS, -1);
        }
        PatternVariants.Recipe only = variants.get(0);
        if (variants.size() == 1 && only.slots.cardinality() <= 1)
            return row.existing(only.input, only.amount, only.slots.nextSetBit(0));
        variants.sort(row);
        return row.compared(variants);
    }

    private static ItemStack single(IAEStack<?>[] stacks) {
        if (stacks == null || stacks.length != 1 || !(stacks[0] instanceof IAEItemStack)) return null;
        long count = stacks[0].getStackSize();
        if (count < 1 || count > 64) return null;
        ItemStack item = ((IAEItemStack) stacks[0]).getItemStack()
            .copy();
        item.stackSize = (int) count;
        return BendingRecipe.plain(item) ? item : null;
    }

    private static boolean include(PatternVariants variants, ItemStack output, ICraftingPatternDetails pattern,
        int slot) {
        if (pattern == null || pattern.isCraftable()
            || pattern.isInputOnly()
            || pattern.canSubstitute()
            || pattern.canBeSubstitute()) return false;
        ItemStack ingredient = single(pattern.getCondensedAEInputs());
        ItemStack result = single(pattern.getCondensedAEOutputs());
        if (ingredient == null || !StockTargets.matches(output, result)) return false;
        variants.add(ingredient, result.stackSize, slot);
        return true;
    }
}
