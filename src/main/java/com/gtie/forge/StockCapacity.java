package com.gtie.forge;

import net.minecraft.network.PacketBuffer;

/** Size of a calculated job and the largest compatible idle CPU left for this row. */
final class StockCapacity {

    static final int BYTES = 16;

    final long required, available;

    private StockCapacity(long required, long available) {
        this.required = required;
        this.available = available;
    }

    static StockCapacity shortage(long required, long available) {
        return available > 0 && required > available ? new StockCapacity(required, available) : null;
    }

    void write(PacketBuffer out) {
        out.writeLong(required);
        out.writeLong(available);
    }

    static StockCapacity read(PacketBuffer in) {
        return in.readableBytes() < BYTES ? null : shortage(in.readLong(), in.readLong());
    }
}
