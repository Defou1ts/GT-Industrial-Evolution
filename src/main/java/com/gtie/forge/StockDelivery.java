package com.gtie.forge;

import java.util.UUID;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.forge.StockUI.Line;

/** One owner receipt on its original ME storage, outside the editable goals. Never an order proposal. */
final class StockDelivery {

    static final int BYTES = 30;

    final ItemStack sample;
    final boolean tagged;
    final long expected, held, incoming;
    final Line state;
    private final UUID operation;

    StockDelivery(StockLedger.Entry entry, StockPlan amounts, boolean active, boolean knownJobs) {
        this(
            entry.sample,
            entry.sample.hasTagCompound(),
            entry.expected,
            amounts.held,
            amounts.incoming,
            status(entry.job.isEmpty(), active, knownJobs, amounts.held, amounts.incoming, entry.expected),
            entry.operation);
    }

    private StockDelivery(ItemStack sample, boolean tagged, long expected, long held, long incoming, Line state,
        UUID operation) {
        this.sample = sample;
        this.tagged = tagged;
        this.expected = expected;
        this.held = held;
        this.incoming = incoming;
        this.state = state;
        this.operation = operation;
    }

    static Line status(boolean uncertain, boolean active, boolean knownJobs, long held, long incoming, long expected) {
        if (uncertain) return Line.CHECK;
        if (active) return Line.TRACKED;
        return knownJobs && incoming == 0 && held >= expected ? Line.FILLED : Line.CHECK;
    }

    static boolean changed(StockDelivery[] before, StockDelivery[] after) {
        if (before.length != after.length) return true;
        for (int i = 0; i < after.length; i++) {
            StockDelivery a = before[i], b = after[i];
            if (!a.operation.equals(b.operation) || a.state != b.state || a.state == Line.FILLED && !a.confirms(b))
                return true;
        }
        return false;
    }

    boolean confirms(StockDelivery shown) {
        return state == Line.FILLED && shown.state == Line.FILLED
            && operation != null
            && operation.equals(shown.operation)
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
    }

    static StockDelivery read(PacketBuffer in) {
        if (in.readableBytes() < BYTES) return null;
        Item item = Item.getItemById(in.readInt());
        int damage = in.readInt(), tag = in.readUnsignedByte(), expected = in.readInt();
        long held = in.readLong(), incoming = in.readLong();
        int code = in.readUnsignedByte();
        if (item == null || tag > 1
            || expected < 1
            || expected > StockTargets.MAX_GOAL * 2
            || held < -1
            || incoming < -1
            || code >= Line.values().length) return null;
        Line state = Line.values()[code];
        if (state != Line.TRACKED && state != Line.CHECK && (state != Line.FILLED || held < expected || incoming != 0))
            return null;
        return new StockDelivery(new ItemStack(item, 1, damage), tag == 1, expected, held, incoming, state, null);
    }
}
