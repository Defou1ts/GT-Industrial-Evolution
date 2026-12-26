package com.gtie.forge;

import java.util.List;

import net.minecraft.item.ItemStack;

import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.crafting.v2.CraftingJobV2;
import appeng.crafting.v2.resolvers.CraftableItemResolver.CraftFromPatternTask;
import appeng.crafting.v2.resolvers.CraftingTask;

/** A bounded snapshot of competing AE patterns. Never guess a batch from their order or priority. */
final class MeYield {

    private final ICraftingPatternDetails[] patterns;
    private final long[] sizes;
    private final int[] priorities;

    MeYield(ItemStack sample, List<ICraftingPatternDetails> options) {
        patterns = options.toArray(new ICraftingPatternDetails[0]);
        sizes = new long[patterns.length];
        priorities = new int[patterns.length];
        for (int i = 0; i < patterns.length; i++) {
            sizes[i] = MeStock.outputUnits(sample, patterns[i]);
            priorities[i] = patterns[i].getPriority();
        }
    }

    boolean same(MeYield other) {
        if (other == null || patterns.length != other.patterns.length) return false;
        for (int i = 0; i < patterns.length; i++)
            if (patterns[i] != other.patterns[i] || sizes[i] != other.sizes[i] || priorities[i] != other.priorities[i])
                return false;
        return true;
    }

    // getOutput() is the request. Only resolved root crafts establish how many items will actually be made.
    long produced(ICraftingJob<?> job, ItemStack sample) {
        if (!(job instanceof CraftingJobV2) || job.isSimulation()) return StockPlan.UNKNOWN;
        CraftingJobV2<?> plan = (CraftingJobV2<?>) job;
        List<CraftingTask> steps = plan.getContext()
            .getResolvedTasks();
        if (steps.size() > MeStock.MAX_PLAN_PARTS) return StockPlan.UNKNOWN;
        long total = 0;
        for (CraftingTask step : steps) {
            if (!(step instanceof CraftFromPatternTask)) {
                if (step.request == plan.originalRequest) return StockPlan.UNKNOWN;
                continue;
            }
            CraftFromPatternTask craft = (CraftFromPatternTask) step;
            long runs = craft.getTotalCraftsDone();
            if (runs == 0) continue;
            long units = MeStock.outputUnits(sample, craft.pattern);
            if (step.request != plan.originalRequest) {
                // A matching intermediate may be consumed by a later step.
                if (units != 0) return StockPlan.UNKNOWN;
                continue;
            }
            if (!contains(craft.pattern, units)) return StockPlan.UNKNOWN;
            total = StockPlan.production(total, units, runs);
        }
        return total > 0 ? total : StockPlan.UNKNOWN;
    }

    private boolean contains(ICraftingPatternDetails pattern, long size) {
        for (int i = 0; i < patterns.length; i++) if (patterns[i] == pattern && sizes[i] == size) return true;
        return false;
    }
}
