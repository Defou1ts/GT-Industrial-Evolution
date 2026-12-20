package com.gtie.forge;

import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** Fixed local routes. Slots 1 and 2 feed the machines. Slots 3 and 4 receive actual finished goods. */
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
        return other != null && pos.equals(other.pos) && lanes[0].same(other.lanes[0]) && lanes[1].same(other.lanes[1]);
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
        for (Lane lane : lanes) {
            buf.writeByte(lane.selector)
                .writeInt(lane.rate)
                .writeInt(lane.ticks);
            PatternPage.writeStack(buf, lane.feed);
            PatternPage.writeStack(buf, lane.forecast);
            PatternPage.writeStack(buf, lane.finished);
            PatternPage.writeStack(buf, lane.stored);
        }
    }

    static FabricationPlan read(PacketBuffer buf, int dimension) {
        try {
            FabricationPlan plan = new FabricationPlan(new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt()));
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
            return buf.isReadable() || plan.inputs() + plan.returns() == 0 ? null : plan;
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) {
            return null;
        }
    }
}
