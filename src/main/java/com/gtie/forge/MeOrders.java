package com.gtie.forge;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;

import com.gtie.forge.MeStock.Reading;
import com.gtie.forge.StockUI.Line;

import appeng.api.AEApi;
import appeng.api.config.CraftingMode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.crafting.v2.CraftingJobV2;

/** One window, one short-lived review. Only confirm() can pass work to an AE CPU. */
final class MeOrders {

    private final MeStock source;
    private final EntityPlayer player;
    private final PlayerSource actor;
    private final Line[] result = new Line[StockTargets.LIMIT];
    private StockLedger ledger;
    private boolean locked;
    private Reading displayed, basis;
    private Task[] tasks;
    private StockBudget<IAEItemStack> inputs;
    private StockInput[] refill;
    private int receiptSlots;
    private long expires;
    private boolean calculated, singleReview;

    private static final class Task {

        final long units;
        final Future<ICraftingJob> calculation;
        ICraftingJob<?> job;
        ICraftingCPU cpu;
        StockInput[] shortages;
        StockCapacity capacity;
        Map<IAEItemStack, Long> cost = Collections.emptyMap();

        boolean supplied(Reading current) {
            for (Map.Entry<IAEItemStack, Long> input : cost.entrySet())
                if (current.held(input.getKey()) < input.getValue()) return false;
            return true;
        }

        Task(long units, Future<ICraftingJob> calculation) {
            this.units = units;
            this.calculation = calculation;
        }

        Line allocate(Reading reading, Set<ICraftingCPU> assigned) {
            long required = job.getByteTotal();
            long largest = 0;
            boolean reserved = false, compatible = false;
            for (ICraftingCPU candidate : reading.idle.keySet()) {
                if (!job.supportsCPUCluster(candidate)) continue;
                compatible = true;
                long bytes = reading.idle.get(candidate);
                if (assigned.contains(candidate)) {
                    reserved |= bytes >= required;
                    continue;
                }
                largest = Math.max(largest, bytes);
                if (bytes >= required && (cpu == null || bytes < reading.idle.get(cpu))) cpu = candidate;
            }
            if (cpu != null) return Line.READY;
            if (reserved) return Line.CPU_ASSIGNED;
            capacity = StockCapacity.shortage(required, largest);
            if (capacity != null) return Line.CPU_SMALL;
            return compatible ? Line.CPU_ASSIGNED : Line.CPU_INCOMPATIBLE;
        }
    }

    MeOrders(MeStock source, EntityPlayer player) {
        this.source = source;
        this.player = player;
        actor = new PlayerSource(player, (IActionHost) source.drive);
    }

    void discard() {
        if (tasks != null) for (Task task : tasks) {
            if (task != null && !task.calculation.isDone()) task.calculation.cancel(false);
        }
        tasks = null;
        inputs = null;
        refill = null;
        calculated = false;
        singleReview = false;
        basis = null;
        displayed = null;
        Arrays.fill(result, null);
    }

    private void lock(Exception failure) {
        locked = true;
        discard();
        LogManager.getLogger(GtieMod.ID)
            .warn("GTIE order state unavailable. Submissions locked for this window.", failure);
    }

    StockUI.Snapshot read(StockTargets targets) {
        if (!locked && (ledger == null || ledger.stale())) try {
            ledger = StockLedger.open(player);
        } catch (IOException | RuntimeException failure) {
            lock(failure);
        }
        Reading current = source.inspect(targets, locked ? null : ledger);
        if (current == null) {
            discard();
            return null;
        }
        if (!locked) try {
            // Adopt existing v1 work only on a live exact match, never from stock alone.
            for (String id : current.jobs.keySet()) {
                StockLedger.Entry entry = ledger.unobserved(current.storage, id);
                if (entry != null) MeOrderListener.watch(player.getUniqueID(), ledger, entry, current.jobs.get(id), 0);
            }
            ledger.recordProgress(current.storage, current::reported);
            if (basis != null) {
                boolean changed = !basis.same(current) || !receiptsMatch(targets);
                boolean timedOut = expired();
                if (!changed && !timedOut && !calculated) poll(targets, current);
                if (changed || timedOut || inputs != null && !inputs.valid(current::held)) {
                    discard();
                    Arrays.fill(result, timedOut && !changed ? Line.EXPIRED : Line.CHANGED);
                }
            }
            boolean exact = refill != null;
            for (int i = 0; i < targets.rows.size(); i++) {
                Line line = status(current, targets.rows.get(i), i);
                if (line.hasInput()) current.view.inputs[i] = tasks[i].shortages;
                if (line == Line.CPU_SMALL) current.view.capacities[i] = tasks[i].capacity;
                if (line == Line.READY && current.view.rows[i].batch == StockPlan.VARIABLE)
                    current.view.production[i] = (int) tasks[i].units;
                current.view.lines[i] = line;
                if (exact && !line.canRefill(current.view.rows[i].shortage(targets.rows.get(i).goal))) exact = false;
            }
            if (exact) current.view.refill = refill;
            if (calculated) projectDebits(targets, current.view);
        } catch (IOException | RuntimeException failure) {
            lock(failure);
        }
        if (locked) {
            Arrays.fill(current.view.lines, Line.CHECK);
            current.view.deliveries = new StockDelivery[0];
        }
        displayed = current;
        return current.view;
    }

    // Show what the ready subset will take from other covered goals, without creating replacement work.
    private void projectDebits(StockTargets targets, StockUI.Snapshot view) {
        long[] debits = null;
        for (int i = 0; i < view.rows.length; i++) {
            StockTargets.Target target = targets.rows.get(i);
            if (!view.lines[i].covered(view.rows[i].shortage(target.goal)) || view.rows[i].held == 0) continue;
            IAEItemStack key = AEApi.instance()
                .storage()
                .createItemStack(target.sample.copy());
            if (key == null || !StockTargets.matches(target.sample, MeStock.item(key))) continue;
            long debit = inputs.committed(key);
            if (debit <= 0) continue;
            if (debits == null) debits = new long[view.rows.length];
            debits[i] = debit;
        }
        view.debits = debits;
    }

    /** Acknowledge a verified return or explicit cancellation. No crafting or item movement. */
    boolean acknowledge(StockTargets targets, int index, BooleanSupplier valid) {
        if (locked || displayed == null
            || index < 0
            || index >= displayed.view.deliveries.length
            || !valid.getAsBoolean()) return false;
        StockDelivery shown = displayed.view.deliveries[index];
        long storage = displayed.storage;
        discard();
        try {
            ledger = StockLedger.open(player);
            Reading current = source.inspect(targets, ledger);
            if (current == null || current.storage != storage || index >= current.view.deliveries.length) return false;
            StockDelivery now = current.view.deliveries[index];
            if (!now.confirms(shown) || !valid.getAsBoolean()) return false;
            ledger.retire(ledger.find(now.sample));
            return true;
        } catch (IOException | RuntimeException failure) {
            lock(failure);
            return false;
        }
    }

    private boolean expired() {
        return GtieMod.TELEMETRY.tick() >= expires;
    }

    private Line status(Reading current, StockTargets.Target target, int index) throws IOException {
        StockPlan quantities = current.view.rows[index];
        StockLedger.Entry entry = ledger.find(target.sample);
        if (entry != null) {
            if (current.storage != entry.storage) return Line.CHECK;
            // Re-adding a target cannot unlock an interrupted submission.
            Line state = current.delivery(entry, quantities).state;
            if (state != Line.FILLED) return state;
            ledger.retire(entry);
            result[index] = Line.FILLED;
        }
        long units = quantities.request(target.goal);
        if (units <= 0) return result[index] == Line.FILLED ? Line.FILLED : Line.NONE;
        if (units > StockTargets.MAX_GOAL) return Line.CHECK;
        if (ledger.full()) return Line.RECEIPT_LIMIT;
        if (!current.view.freeCpu) return Line.NO_CPU;
        if (singleReview && tasks[index] == null) return Line.DEFERRED;
        if (result[index] != null && result[index] != Line.FILLED) return result[index];
        return Line.AVAILABLE;
    }

    boolean action(StockTargets targets, StockUI.Request request, int row, BooleanSupplier valid) {
        if (locked || displayed == null || !valid.getAsBoolean()) return false;
        try {
            ledger = StockLedger.open(player);
            Reading current = source.inspect(targets, ledger);
            if (!displayed.same(current)) {
                discard();
                return false;
            }
            if (request != StockUI.Request.CONFIRM) return prepare(targets, current, request, row);
            if (!calculated || basis == null
                || expired()
                || !basis.same(current)
                || !receiptsMatch(targets)
                || !inputs.valid(current::held)) {
                discard();
                return false;
            }
            return confirm(targets, current, valid);
        } catch (IOException | RuntimeException failure) {
            // A thrown call may already have transferred inputs. Its durable intent must survive.
            lock(failure);
            return false;
        }
    }

    // A journal covers all ME networks of this owner. Check the entire approved set before the first debit.
    private boolean receiptsMatch(StockTargets targets) {
        if (receiptSlots != ledger.remaining()) return false;
        for (int i = 0; i < tasks.length; i++)
            if (tasks[i] != null && ledger.find(targets.rows.get(i).sample) != null) return false;
        return true;
    }

    private boolean prepare(StockTargets targets, Reading current, StockUI.Request request, int rowIndex) {
        if (!current.view.freeCpu || ledger.full()) return false;
        boolean selectingRow = request == StockUI.Request.SINGLE;
        boolean refusedOnly = request == StockUI.Request.REFUSED;
        if (tasks != null && !calculated) return false;
        if (!selectingRow && !singleReview
            && Arrays.asList(result)
                .contains(Line.READY))
            return false;
        Line[] shown = displayed.view.lines;
        // A row can replace a review, never an accepted job. Do not fall back to all goals on a stale selection.
        if (selectingRow && (rowIndex < 0 || rowIndex >= shown.length
            || !shown[rowIndex].selectable()
            || ledger.find(targets.rows.get(rowIndex).sample) != null)) return false;
        if (refusedOnly && !Arrays.asList(shown)
            .contains(Line.REJECTED)) return false;
        discard();
        singleReview = selectingRow;
        basis = current;
        receiptSlots = ledger.remaining();
        tasks = new Task[targets.rows.size()];
        expires = GtieMod.TELEMETRY.tick() + 600;
        boolean started = false;
        for (int i = 0; i < tasks.length; i++) {
            if (selectingRow && i != rowIndex || refusedOnly && shown[i] != Line.REJECTED) continue;
            StockTargets.Target row = targets.rows.get(i);
            long units = basis.view.rows[i].request(row.goal);
            if (units <= 0 || units > StockTargets.MAX_GOAL || ledger.find(row.sample) != null) continue;
            tasks[i] = begin(row, units);
            result[i] = Line.CALCULATING;
            started = true;
        }
        if (!started) discard();
        return started;
    }

    private Task begin(StockTargets.Target row, long units) {
        IAEStack<?> output = AEApi.instance()
            .storage()
            .createItemStack(row.sample.copy())
            .setStackSize(units);
        return new Task(units, basis.crafting.beginCraftingJob(player.worldObj, source.grid, actor, output, null));
    }

    // AE2 schedules the calculation on ticks. Do not wait on the server thread or submit from a callback.
    private void poll(StockTargets targets, Reading current) {
        for (Task task : tasks) if (task != null && !task.calculation.isDone()) return;
        boolean refining = false;
        for (int i = 0; i < tasks.length; i++) {
            Task task = tasks[i];
            if (task == null || task.job != null || task.calculation.isCancelled()) continue;
            try {
                task.job = task.calculation.get();
            } catch (ExecutionException failed) {
                continue;
            } catch (InterruptedException interrupted) {
                Thread.currentThread()
                    .interrupt();
                discard();
                return;
            }
            StockTargets.Target target = targets.rows.get(i);
            StockPlan plan = basis.view.rows[i];
            // Requote at most once. The CPU, receipt and approval must all use the whole physical output.
            if (plan.batch == StockPlan.VARIABLE && task.units == plan.shortage(target.goal)
                && usable(task, target.sample)) {
                long made = basis.alternatives(i)
                    .produced(task.job, target.sample);
                if (made > task.units) {
                    tasks[i] = begin(target, made);
                    refining = true;
                }
            }
        }
        if (refining) return;
        inputs = new StockBudget<>();
        Set<ICraftingCPU> assigned = new HashSet<>();
        for (int i = 0; i < tasks.length; i++) {
            Task task = tasks[i];
            if (task == null) continue;
            result[i] = Line.MISSING;
            ItemStack sample = targets.rows.get(i).sample;
            if (!usable(task, sample)) continue;
            if (!fitsYield(task, current, i, sample)) {
                result[i] = Line.UNRESOLVED;
                continue;
            }
            // Each admitted row consumes one CPU and one durable receipt. Excluded rows consume neither.
            if (assigned.size() >= receiptSlots) {
                result[i] = Line.RECEIPT_LIMIT;
                continue;
            }
            result[i] = task.allocate(basis, assigned);
            if (result[i] != Line.READY) continue;
            if (task.job instanceof CraftingJobV2) {
                task.cost = MeStock.inputs((CraftingJobV2<?>) task.job, inputs);
                if (current.view.rows[i].batch == StockPlan.VARIABLE && (task.cost.isEmpty() || !inputs.complete())) {
                    result[i] = Line.UNRESOLVED;
                    continue;
                }
                StockBudget.Admission admission = inputs
                    .admit((IAEItemStack) task.job.getOutput(), task.cost, current::held);
                if (admission != StockBudget.Admission.READY) {
                    result[i] = admission == StockBudget.Admission.DEPENDENT ? Line.DEPENDENT : Line.MISSING;
                    continue;
                }
            } else inputs.incomplete();
            // A short row must leave both the CPU and its other ingredients for subsequent rows.
            assigned.add(task.cpu);
        }
        // A later ready row can draw from the same stock as an earlier simulated or excluded row.
        for (int i = 0; i < tasks.length; i++) {
            Task task = tasks[i];
            if (result[i] != Line.MISSING || task == null || !(task.job instanceof CraftingJobV2)) continue;
            Map<IAEItemStack, Long> missing;
            if (task.job.isSimulation()) {
                if (task.job.getCraftingMode() != CraftingMode.STANDARD
                    || !matchesOutput(task, targets.rows.get(i).sample)) continue;
                try {
                    missing = MeStock.missingInputs((CraftingJobV2<?>) task.job, inputs);
                } catch (RuntimeException unavailable) {
                    // Third-party resolvers need not support plan inspection. Keep the row excluded.
                    LogManager.getLogger(GtieMod.ID)
                        .debug("Cannot inspect simulated ME inputs", unavailable);
                    continue;
                }
            } else missing = inputs.shortages(task.cost, current::held);
            if (missing.isEmpty()) continue;
            task.shortages = items(missing);
            boolean shared = missing.keySet()
                .stream()
                .anyMatch(inputs::shared);
            result[i] = Line.shortage(shared, missing.size());
        }
        Map<IAEItemStack, Long> restock = inputs.refill();
        if (!restock.isEmpty()) refill = items(restock);
        calculated = true;
    }

    private static StockInput[] items(Map<IAEItemStack, Long> missing) {
        StockInput[] items = new StockInput[missing.size()];
        int index = 0;
        for (Map.Entry<IAEItemStack, Long> gap : missing.entrySet()) {
            items[index++] = StockInput.of(
                MeStock.item(
                    gap.getKey()
                        .copy()),
                gap.getValue());
        }
        return items;
    }

    private static boolean fitsYield(Task task, Reading current, int i, ItemStack sample) {
        if (current.view.rows[i].batch != StockPlan.VARIABLE) return true;
        MeYield options = current.alternatives(i);
        return options != null && options.produced(task.job, sample) == task.units;
    }

    private static boolean usable(Task task, ItemStack sample) {
        ICraftingJob<?> job = task.job;
        if (job == null || job.isSimulation()
            || job.getCraftingMode() != CraftingMode.STANDARD
            || job.getByteTotal() < 0) return false;
        return matchesOutput(task, sample);
    }

    private static boolean matchesOutput(Task task, ItemStack sample) {
        IAEStack<?> output = task.job.getOutput();
        return output instanceof IAEItemStack && output.getStackSize() == task.units
            && StockTargets.matches(sample, MeStock.item((IAEItemStack) output));
    }

    private boolean confirm(StockTargets targets, Reading current, BooleanSupplier valid) throws IOException {
        if (!Arrays.asList(result)
            .contains(Line.READY)) return false;
        // Consume before any external side effect. Later rows use distinct CPUs and fresh amounts.
        Task[] confirmed = tasks;
        Reading approved = basis;
        Line[] outcome = result.clone();
        discard();
        boolean unchanged = true;
        for (int i = 0; i < confirmed.length; i++) {
            if (outcome[i] == null) continue;
            // Allocation and byte counts apply only to this review.
            if (outcome[i] == Line.CPU_SMALL || outcome[i] == Line.CPU_ASSIGNED
                || outcome[i] == Line.CPU_INCOMPATIBLE
                || outcome[i] == Line.RECEIPT_LIMIT
                || outcome[i] == Line.UNRESOLVED
                || outcome[i] == Line.DEPENDENT
                || outcome[i].shared()) outcome[i] = Line.CHANGED;
            if (outcome[i].hasInput()) outcome[i] = Line.MISSING;
            if (outcome[i] != Line.READY) continue;
            Task task = confirmed[i];
            StockTargets.Target target = targets.rows.get(i);
            if (!valid.getAsBoolean()) return false;
            if (current == null || current.storage != approved.storage
                || current.patterns != approved.patterns
                || current.crafting != approved.crafting
                || !approved.sameLine(current, i)
                || !task.supplied(current)
                || !approved.idle.get(task.cpu)
                    .equals(current.idle.get(task.cpu))
                || task.cpu.getAvailableStorage() < task.job.getByteTotal()
                || !task.job.supportsCPUCluster(task.cpu)
                || !usable(task, target.sample)
                || !fitsYield(task, current, i, target.sample)
                || ledger.full()
                || ledger.find(target.sample) != null) {
                outcome[i] = Line.CHANGED;
                unchanged = false;
                continue;
            }
            StockPlan amounts = current.view.rows[i];
            StockLedger.Entry receipt = ledger
                .reserve(target.sample, current.storage, amounts.held + amounts.incoming + task.units);
            ICraftingLink link = current.crafting.submitJob(task.job, null, task.cpu, false, actor);
            if (link == null) {
                ledger.retire(receipt);
                outcome[i] = Line.REJECTED;
            } else {
                if (!link.isStandalone()) throw new IOException("Unexpected ME crafting recipient");
                ledger.accepted(receipt, link.getCraftingID());
                MeOrderListener.watch(player.getUniqueID(), ledger, receipt, task.cpu, task.units);
                outcome[i] = null;
            }
            if (i + 1 < confirmed.length && valid.getAsBoolean()) current = source.inspect(targets);
        }
        System.arraycopy(outcome, 0, result, 0, result.length);
        return unchanged;
    }
}
