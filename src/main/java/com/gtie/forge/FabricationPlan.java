package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Straight pairs exchange whole stacks. Buffered sections can take a finite part of a mixed supply. */
final class FabricationPlan {

    static final class Lane {

        final int selector, rate, ticks;
        final ItemStack feed, forecast, finished, stored;

        Lane(int selector, ItemStack feed, ItemStack forecast, int rate, int ticks, ItemStack finished,
            ItemStack stored) {
            this.selector = selector;
            this.feed = ItemStack.copyItemStack(feed);
            this.forecast = ItemStack.copyItemStack(forecast);
            this.rate = rate;
            this.ticks = ticks;
            this.finished = ItemStack.copyItemStack(finished);
            this.stored = ItemStack.copyItemStack(stored);
        }

        boolean same(Lane other) {
            return selector == other.selector && rate == other.rate
                && ticks == other.ticks
                && ItemStack.areItemStacksEqual(feed, other.feed)
                && ItemStack.areItemStacksEqual(forecast, other.forecast)
                && ItemStack.areItemStacksEqual(finished, other.finished)
                && ItemStack.areItemStacksEqual(stored, other.stored);
        }

        boolean fits() {
            ItemStack item = finished != null ? finished : forecast;
            if (item == null) return true;
            return (stored == null || item.isItemEqual(stored)) && (forecast == null || item.isItemEqual(forecast))
                && size(stored) + size(finished) + size(forecast) <= Math.min(64, item.getMaxStackSize());
        }

        ItemStack collected() {
            if (finished == null) return ItemStack.copyItemStack(stored);
            ItemStack stack = finished.copy();
            stack.stackSize += size(stored);
            return stack;
        }

        private static int size(ItemStack item) {
            return item == null ? 0 : item.stackSize;
        }
    }

    final Pos pos;
    final Lane[] lanes = new Lane[2];

    FabricationPlan alternate;
    private final int[] slots = { 0, 1 };
    private final int[] available = new int[2];

    boolean section() {
        return available[0] != 0;
    }

    void source(int lane, int slot, int count) {
        slots[lane] = slot;
        available[lane] = count;
    }

    int slot(int lane) {
        return slots[lane];
    }

    ItemStack remaining(int lane, boolean forward) {
        ItemStack feed = lanes[lane].feed;
        if (feed == null) return null;
        int amount = section() ? available[lane] : feed.stackSize;
        if (forward) amount -= feed.stackSize;
        if (amount == 0) return null;
        ItemStack stack = feed.copy();
        stack.stackSize = amount;
        return stack;
    }

    FabricationPlan(Pos pos) {
        this.pos = pos;
    }

    int inputs() {
        return Lane.size(lanes[0].feed) + Lane.size(lanes[1].feed);
    }

    int returns() {
        return Lane.size(lanes[0].finished) + Lane.size(lanes[1].finished);
    }

    boolean same(FabricationPlan other) {
        return other != null && pos.equals(other.pos)
            && java.util.Arrays.equals(slots, other.slots)
            && java.util.Arrays.equals(available, other.available)
            && lanes[0].same(other.lanes[0])
            && lanes[1].same(other.lanes[1]);
    }

    static int batch(int available, int perCycle, int produced, int limit) {
        if (available < 1 || available > 64 || perCycle < 1 || produced < 1 || limit < 1) return 0;
        return Math.min(available / perCycle, Math.min(64, limit) / produced) * perCycle;
    }

    static int outputCount(int available, int perCycle, int produced, int limit) {
        if (available < 1 || available > 64
            || perCycle < 1
            || produced < 1
            || produced > 64
            || available % perCycle != 0) return 0;
        int total = available / perCycle * produced;
        return total <= Math.min(64, limit) ? total : 0;
    }

    void write(PacketBuffer buf) {
        buf.writeInt(pos.x)
            .writeInt(pos.y)
            .writeInt(pos.z);
        // Straight pairs start with a selector (1..24). The two section tags cannot be legacy selectors.
        if (section()) buf.writeByte(alternate == null ? 128 : 129);
        writeRows(buf);
        if (alternate != null) alternate.writeRows(buf);
    }

    private void writeRows(PacketBuffer buf) {
        for (Lane lane : lanes) {
            buf.writeByte(lane.selector)
                .writeInt(lane.rate)
                .writeInt(lane.ticks);
            PatternPage.writeStack(buf, lane.feed);
            PatternPage.writeStack(buf, lane.forecast);
            PatternPage.writeStack(buf, lane.finished);
            PatternPage.writeStack(buf, lane.stored);
        }
        if (section()) {
            for (int i = 0; i < 2; i++) buf.writeByte(slots[i])
                .writeByte(available[i]);
        }
    }

    static FabricationPlan read(PacketBuffer buf, int dimension) {
        try {
            Pos pos = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            int tag = buf.getUnsignedByte(buf.readerIndex());
            boolean section = tag == 128 || tag == 129;
            if (section) buf.readByte();
            FabricationPlan plan = readRows(buf, pos, section);
            if (plan == null) return null;
            if (tag == 129) {
                FabricationPlan other = readRows(buf, pos, true);
                if (other == null || other.slot(0) != plan.slot(1)
                    || other.slot(1) != plan.slot(0)
                    || !ItemStack.areItemStacksEqual(other.remaining(0, false), plan.remaining(1, false))
                    || !ItemStack.areItemStacksEqual(other.remaining(1, false), plan.remaining(0, false))) return null;
                plan.alternate = other;
            }
            return buf.isReadable() ? null : plan;
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            return null;
        }
    }

    private static FabricationPlan readRows(PacketBuffer buf, Pos pos, boolean section) {
        FabricationPlan plan = new FabricationPlan(pos);
        for (int i = 0; i < 2; i++) {
            int selector = buf.readUnsignedByte(), rate = buf.readInt(), ticks = buf.readInt();
            ItemStack feed = PatternPage.readStack(buf), forecast = PatternPage.readStack(buf);
            if (selector < 1 || selector > 24
                || (feed == null) != (forecast == null)
                || (feed == null ? rate != 0 || ticks != 0 : rate < 1 || rate > 512 || ticks < 1)) return null;
            plan.lanes[i] = new Lane(
                selector,
                feed,
                forecast,
                rate,
                ticks,
                PatternPage.readStack(buf),
                PatternPage.readStack(buf));
        }
        if (section) {
            for (int i = 0; i < 2; i++) {
                Lane lane = plan.lanes[i];
                int index = buf.readUnsignedByte(), count = buf.readUnsignedByte();
                if (lane.feed == null || lane.stored != null
                    || lane.finished != null
                    || index >= 27
                    || count < lane.feed.stackSize
                    || count > Math.min(64, lane.feed.getMaxStackSize())) return null;
                plan.source(i, index, count);
            }
            if (plan.slot(0) == plan.slot(1)) return null;
        }
        return plan.inputs() + plan.returns() == 0 ? null : plan;
    }
}
