package com.gtie.forge;

import net.minecraft.network.PacketBuffer;

import com.gtie.forge.FabricationPlan.Lane;

/** Productive work of two parallel GT machines. Display data only, with no item or authority fields. */
final class StageWork {

    // Above the largest selector, so a mismatched client cannot mistake this for a recipe.
    private static final int TAG = 157, REVERSED = 158;
    // True when the upstream Bender supplies the receiving Wiremill.
    final boolean reversed;
    final int bends, draws;
    private final int bendTicks, drawTicks, bendRate, drawRate;

    StageWork(FabricationPlan load) {
        this(load, false);
    }

    StageWork(FabricationPlan load, boolean reversed) {
        this(load.lanes[0], load.lanes[1], reversed);
    }

    private StageWork(Lane bend, Lane draw, boolean reversed) {
        this(bend.cycles, bend.ticks, bend.rate, draw.cycles, draw.ticks, draw.rate, reversed);
    }

    private StageWork(int bends, int bendTicks, int bendRate, int draws, int drawTicks, int drawRate,
        boolean reversed) {
        this.reversed = reversed;
        this.bends = bends;
        this.bendTicks = bendTicks;
        this.bendRate = bendRate;
        this.draws = draws;
        this.drawTicks = drawTicks;
        this.drawRate = drawRate;
    }

    StageWork portion(int bend, int draw) {
        if (bend < 1 || draw < 1 || bend > bends || draw > draws || bend == bends && draw == draws) return null;
        return new StageWork(bend, bendTicks, bendRate, draw, drawTicks, drawRate, reversed);
    }

    long press() {
        return (long) bends * bendTicks;
    }

    long mill() {
        return (long) draws * drawTicks;
    }

    long duration() {
        return Math.max(press(), mill());
    }

    long perCycle(int lane) {
        return lane == 0 ? (long) bendTicks * bendRate : (long) drawTicks * drawRate;
    }

    boolean coveredBy(BatchPower.Sample charge) {
        return charge.press.required(bends, perCycle(0)) <= charge.press.stored
            && charge.mill.required(draws, perCycle(1)) <= charge.mill.stored;
    }

    long energy() {
        return press() * bendRate + mill() * drawRate;
    }

    // The receiving pair starts only after production and a separately approved transfer.
    long through(StageWork next) {
        return duration() + next.duration();
    }

    void write(PacketBuffer buf) {
        buf.writeByte(reversed ? REVERSED : TAG)
            .writeByte(bends)
            .writeInt(bendTicks)
            .writeShort(bendRate)
            .writeByte(draws)
            .writeInt(drawTicks)
            .writeShort(drawRate);
    }

    static StageWork read(PacketBuffer buf) {
        if (buf.readableBytes() < 15) return null;
        int tag = buf.readUnsignedByte();
        if (tag != TAG && tag != REVERSED) return null;
        int bends = buf.readUnsignedByte(), bendTicks = buf.readInt(), bendRate = buf.readUnsignedShort();
        int draws = buf.readUnsignedByte(), drawTicks = buf.readInt(), drawRate = buf.readUnsignedShort();
        if (!valid(bends, bendTicks, bendRate) || !valid(draws, drawTicks, drawRate)) return null;
        return new StageWork(bends, bendTicks, bendRate, draws, drawTicks, drawRate, tag == REVERSED);
    }

    private static boolean valid(int cycles, int ticks, int rate) {
        return cycles >= 1 && cycles <= 64 && ticks > 0 && rate >= 1 && rate <= 512;
    }
}
