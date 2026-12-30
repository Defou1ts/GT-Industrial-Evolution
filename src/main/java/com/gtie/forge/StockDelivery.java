package com.gtie.forge;

import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.forge.StockLedger.Outcome;
import com.gtie.forge.StockUI.Line;

/** One owner receipt on its original ME storage, separate from order proposals. */
final class StockDelivery {

    static final int BYTES = 38;

    final ItemStack sample;
    final boolean tagged;
    final long expected, held, incoming;
    final Line state;
    final int ordered, reported;
    private final UUID operation;

    StockDelivery(StockLedger.Entry entry, StockPlan amounts, boolean active, boolean knownJobs, int reported) {
        this(
            entry.sample,
            entry.sample.hasTagCompound(),
            entry.expected,
            amounts.held,
            amounts.incoming,
            status(entry.outcome, active, knownJobs, amounts.held, amounts.incoming, entry.expected, entry.ordered),
            entry.operation,
            entry.ordered,
            reported);
    }

    private StockDelivery(ItemStack sample, boolean tagged, long expected, long held, long incoming, Line state,
        UUID operation, int ordered, int reported) {
        this.sample = sample;
        this.tagged = tagged;
        this.expected = expected;
        this.held = held;
        this.incoming = incoming;
        this.state = state;
        this.operation = operation;
        this.ordered = ordered;
        this.reported = reported;
    }

    static int progress(int ordered, int observed, long remaining) {
        // Only completion can prove the final unit. Reject regressing or inconsistent snapshots.
        if (remaining <= 0 || remaining > ordered - observed) return -1;
        return ordered - (int) remaining;
    }

    static Line status(Outcome outcome, boolean active, boolean knownJobs, long held, long incoming, long expected,
        int ordered) {
        if (active) return outcome == Outcome.UNOBSERVED || outcome == Outcome.WATCHING ? Line.TRACKED : Line.CHECK;
        if (!knownJobs || incoming != 0 || held < 0) return Line.CHECK;
        if (outcome == Outcome.CANCELLED) return Line.CANCELLED;
        if (outcome != Outcome.COMPLETE) return Line.CHECK;
        if (held >= expected) return Line.FILLED;
        // Only a known lot required the completion callback to match the exact approved quantity.
        return StockLedger.validLot(expected, ordered, 0) ? Line.COMPLETE_SHORT : Line.CHECK;
    }

    // A moving lot may accompany a separate quote only while both CPU and storage agree on every unit.
    private boolean balanced(StockPlan plan) {
        return state == Line.TRACKED && reported >= 0
            && reported < ordered
            && incoming == ordered - reported
            && held == expected - incoming
            && held >= 0
            && held == plan.held
            && incoming == plan.incoming;
    }

    boolean advanced(StockDelivery next, StockPlan before, StockPlan after) {
        return next != null && operation != null
            && operation.equals(next.operation)
            && expected == next.expected
            && ordered == next.ordered
            && next.reported > reported
            && before.batch == after.batch
            && balanced(before)
            && next.balanced(after);
    }

    boolean canClear() {
        return state == Line.FILLED || state == Line.CANCELLED || state == Line.COMPLETE_SHORT;
    }

    static boolean changed(StockDelivery[] before, StockDelivery[] after) {
        if (before.length != after.length) return true;
        for (int i = 0; i < after.length; i++) {
            StockDelivery a = before[i], b = after[i];
            if (!a.operation.equals(b.operation) || a.state != b.state || a.canClear() && !a.confirms(b)) return true;
        }
        return false;
    }

    boolean confirms(StockDelivery shown) {
        return canClear() && state == shown.state
            && operation != null
            && operation.equals(shown.operation)
            && ordered == shown.ordered
            && reported == shown.reported
            && expected == shown.expected
            && held == shown.held
            && StockTargets.matches(sample, shown.sample);
    }

    // No job or operation IDs, owner, drive number or item NBT on the wire.
    void write(PacketBuffer out) {
        out.writeInt(Item.getIdFromItem(sample.getItem()));
        out.writeInt(sample.getItemDamage());
        out.writeBoolean(tagged);
        out.writeInt((int) expected);
        out.writeLong(held);
        out.writeLong(incoming);
        out.writeByte(state.ordinal());
        out.writeInt(ordered);
        out.writeInt(reported);
    }

    static StockDelivery read(PacketBuffer in) {
        if (in.readableBytes() < BYTES) return null;
        Item item = Item.getItemById(in.readInt());
        int damage = in.readInt(), tag = in.readUnsignedByte(), expected = in.readInt();
        long held = in.readLong(), incoming = in.readLong();
        int code = in.readUnsignedByte();
        int ordered = in.readInt(), reported = in.readInt();
        if (item == null || tag > 1
            || !validReport(expected, ordered, reported, code)
            || expected < 1
            || expected > StockTargets.MAX_GOAL * 2
            || held < -1
            || incoming < -1
            || code >= Line.values().length) return null;
        Line state = Line.values()[code];
        if (state == Line.COMPLETE_SHORT) {
            if (held < 0 || held >= expected || incoming != 0) return null;
        } else if (state == Line.CANCELLED) {
            if (held < 0 || incoming != 0) return null;
        } else if (state != Line.TRACKED && state != Line.CHECK
            && (state != Line.FILLED || held < expected || incoming != 0)) return null;
        return new StockDelivery(
            new ItemStack(item, 1, damage),
            tag == 1,
            expected,
            held,
            incoming,
            state,
            null,
            ordered,
            reported);
    }

    static boolean validReport(long expected, int ordered, int reported, int code) {
        if (ordered == 0) return reported == -1 && code != Line.COMPLETE_SHORT.ordinal();
        if (!StockLedger.validLot(expected, ordered, 0) || reported < -1 || reported > ordered) return false;
        if (code == Line.FILLED.ordinal() || code == Line.COMPLETE_SHORT.ordinal()) return reported == ordered;
        if (code == Line.CANCELLED.ordinal()) return reported != 0 && reported < ordered;
        return code != Line.TRACKED.ordinal() || reported < ordered;
    }
}
