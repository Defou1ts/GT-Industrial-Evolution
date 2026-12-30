package com.gtie.forge;

import net.minecraft.network.PacketBuffer;

import com.gtie.forge.StockUI.Line;

/** Client projection of one server snapshot. A forecast is never a ready order. */
final class StockReview {

    static final int DEBITS = 255;

    static final class Row {

        final StockPlan plan;
        final int goal;
        final Line line;
        final StockInput[] inputs;
        final StockCapacity capacity;
        final long missing, rounded;
        long debit;

        long afterGap() {
            return plan.shortageAfter(goal, debit);
        }

        Row(StockPlan plan, int goal, Line line) {
            this(plan, goal, line, null);
        }

        Row(StockPlan plan, int goal, Line line, StockInput input) {
            this(plan, goal, line, input == null ? null : new StockInput[] { input }, null);
        }

        Row(StockPlan plan, int goal, Line line, StockInput[] inputs, StockCapacity capacity) {
            this(plan, goal, line, inputs, capacity, 0);
        }

        Row(StockPlan plan, int goal, Line line, StockInput[] inputs, StockCapacity capacity, int production) {
            this.capacity = capacity;
            this.inputs = inputs;
            this.plan = plan;
            this.goal = goal;
            this.line = line;
            missing = plan.shortage(goal);
            rounded = plan.batch == StockPlan.VARIABLE && line == Line.READY ? production : plan.rounded(goal);
        }

        boolean eligible() {
            long units = line == Line.READY ? rounded : plan.request(goal);
            return missing > 0 && units >= missing && units <= StockTargets.MAX_GOAL;
        }

        long units(boolean quoted) {
            if (!eligible()) return 0;
            if (quoted) return line == Line.READY ? rounded : 0;
            return line == Line.AVAILABLE ? plan.request(goal) : 0;
        }

        int heldWidth(int width) {
            return plan.held < 0 ? -1 : (int) (Math.min(goal, plan.held) * width / goal);
        }

        int coveredWidth(int width) {
            return missing < 0 ? -1 : (int) ((goal - missing) * width / goal);
        }

        String status() {
            switch (line) {
                case UNRESOLVED:
                    return "no_batch";
                case DEPENDENT:
                    return "state.dependent";
                case DEFERRED:
                    return "state.deferred";
                case TRACKED:
                    return "state.tracked";
                case COMPLETE_SHORT:
                    return "state.complete_short";
                case CANCELLED:
                    return "state.cancelled";
                case CHECK:
                    return "state.check";
                case SHARED_INPUTS:
                case SHARED_INPUT:
                    return "state.shared";
                case MISSING_INPUTS:
                case MISSING_INPUT:
                    return "state.input";
                case MISSING:
                    return "state.missing";
                case RECEIPT_LIMIT:
                    return "state.receipt_limit";
                case REJECTED:
                    return "state.rejected";
                case CALCULATING:
                    return "state.calculating";
                case CHANGED:
                    return "state.changed";
                case CPU_SMALL:
                    return "state.cpu_small";
                case CPU_ASSIGNED:
                    return "state.cpu_assigned";
                case CPU_INCOMPATIBLE:
                    return "state.cpu_incompatible";
                case EXPIRED:
                    return "state.expired";
                case NO_CPU:
                    return "state.no_cpu";
                case READY:
                    return "state.ready";
                default:
                    if (missing < 0) return "unread";
                    if (missing == 0) return plan.held >= goal ? "state.filled" : "inbound";
                    if (plan.batch == 0) return "no_pattern";
                    return eligible() ? "state.available" : "no_batch";
            }
        }

        String remedy() {
            if (plan.batch == StockPlan.VARIABLE && line == Line.READY) return "yield";
            if (plan.batch == StockPlan.VARIABLE && line == Line.AVAILABLE) return "mixed";
            switch (line) {
                case UNRESOLVED:
                    return "check_batch";
                case DEPENDENT:
                    return "separate";
                case DEFERRED:
                    return "kept_goal";
                case COMPLETE_SHORT:
                    return "check_return";
                case CANCELLED:
                    return "check_cancel";
                case RECEIPT_LIMIT:
                    return "receipt_hint";
                case CHECK:
                    return "check_job";
                case TRACKED:
                    return "wait_job";
                case SHARED_INPUTS:
                case SHARED_INPUT:
                    return "shared_hint";
                case MISSING_INPUTS:
                case MISSING_INPUT:
                    return "input_hint";
                case MISSING:
                    return "check_inputs";
                case REJECTED:
                case CHANGED:
                    return "retry_job";
                case CPU_SMALL:
                    return "cpu_expand";
                case CPU_ASSIGNED:
                    return "cpu_extra";
                case EXPIRED:
                    return "renew";
                case CPU_INCOMPATIBLE:
                case NO_CPU:
                    return "wait_cpu";
                case CALCULATING:
                    return "wait_plan";
                default:
                    if (missing < 0) return "check_me";
                    if (missing == 0) return plan.held < goal ? "wait_job" : "covered";
                    if (plan.batch == 0) return "add_pattern";
                    return eligible() ? "batch" : "check_batch";
            }
        }
    }

    final Row[] rows;
    final boolean freeCpu;
    int ready;
    private boolean canPlan, shared;
    private long refused;
    boolean calculating, deferred;

    StockReview(int count, boolean freeCpu) {
        this.rows = new Row[count];
        this.freeCpu = freeCpu;
    }

    boolean add(int index, Row row) {
        if (row.line.hasInput() != (row.inputs != null) || (row.line == Line.CPU_SMALL) != (row.capacity != null)
            || (row.inputs != null || row.capacity != null) && (!freeCpu || !row.eligible())) return false;
        if (row.inputs != null && (row.inputs.length == 0 || row.inputs.length > StockInput.LIMIT
            || row.line.multiple() != (row.inputs.length > 1))) return false;
        if (row.line == Line.UNRESOLVED && row.plan.batch != StockPlan.VARIABLE) return false;
        if (row.line == Line.DEPENDENT && (ready == 0 || !row.eligible())) return false;
        rows[index] = row;
        if (row.line == Line.READY) {
            if (!freeCpu || !row.eligible()) return false;
            ready++;
        }
        if (row.line == Line.REJECTED && row.eligible()) refused += row.plan.request(row.goal);
        deferred |= row.line == Line.DEFERRED;
        canPlan |= row.line.canPlan() && row.eligible();
        calculating |= row.line == Line.CALCULATING;
        // A simulated shortage can precede the ready row using the same ingredient.
        shared |= row.line.shared();
        return (!calculating || ready == 0) && (index < rows.length - 1 || !shared || ready > 0);
    }

    // Optional ME-only suffix. No item identity or tag is sent a second time.
    boolean readDebits(PacketBuffer in) {
        if (ready == 0 || in.readableBytes() < rows.length * Long.BYTES) return false;
        boolean any = false;
        for (Row row : rows) {
            long debit = in.readLong();
            if (debit == 0) continue;
            if (!row.line.covered(row.missing) || debit < 0 || debit > row.plan.held) return false;
            any = true;
            row.debit = debit;
        }
        return any;
    }

    boolean canRefill() {
        int blocked = 0;
        for (Row row : rows) {
            if (!row.line.canRefill(row.missing)) return false;
            if (row.line.hasInput()) blocked++;
        }
        return blocked >= 2;
    }

    boolean selectable(int index) {
        if (!freeCpu || calculating || index < 0 || index >= rows.length) return false;
        Row row = rows[index];
        return row.line.selectable() && row.eligible() && (row.line != Line.RECEIPT_LIMIT || ready > 0);
    }

    boolean enabled(boolean confirm) {
        return !calculating && (confirm ? ready > 0 : freeCpu && (deferred || ready == 0 && canPlan));
    }

    boolean refusedOnly() {
        return refused > 0 && enabled(false);
    }

    long total() {
        if (refusedOnly()) return refused;
        long total = 0;
        for (Row row : rows) total += row.units(ready > 0);
        return total;
    }

    String advice() {
        if (calculating) return "wait_plan";
        if (refusedOnly()) return "refused_hint";
        for (Row row : rows) if (row.debit > 0 && row.afterGap() > 0) return "spend_hint";
        for (Row row : rows) if (row.line == Line.DEPENDENT) return "dependent_hint";
        for (Row row : rows) if (row.line == Line.RECEIPT_LIMIT) return row.remedy();
        if (ready > 0) return shared ? "shared_hint" : "review_ready";
        for (Row row : rows) if (row.line == Line.CANCELLED) return "check_cancel";
        for (Row row : rows) if (row.line == Line.COMPLETE_SHORT) return row.remedy();
        if (freeCpu && !deferred) {
            int choices = 0;
            for (int i = 0; i < rows.length; i++) if (selectable(i)) choices++;
            if (choices > 1) return "single_hint";
        }
        for (Row row : rows) if (row.line == Line.TRACKED && !enabled(false)) return "wait_job";
        if (enabled(false)) {
            for (Row row : rows)
                if (row.capacity != null || row.inputs != null || row.line == Line.EXPIRED) return row.remedy();
        }
        if (total() > 0 && freeCpu) {
            for (Row row : rows)
                if (row.line == Line.AVAILABLE && row.plan.batch == StockPlan.VARIABLE) return "mixed_hint";
            return "preview";
        }
        for (Row row : rows) if (!row.remedy()
            .equals("covered")) return row.remedy();
        return "covered";
    }
}
