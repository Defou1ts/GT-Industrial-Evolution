package com.gtie.forge;

import java.lang.reflect.Field;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/**
 * GT5 5.09.54.265 exposes only rounded four-slot averages. Read the existing raw counters without
 * editing them. A different layout or a skipped update makes the measurement unavailable.
 */
final class GtEnergyCounter {

    private static final Field IN = field("mAverageEUInput");
    private static final Field OUT = field("mAverageEUOutput");
    private static final Field IN_INDEX = field("mAverageEUInputIndex");
    private static final Field OUT_INDEX = field("mAverageEUOutputIndex");

    private static Field field(String name) {
        try {
            Field result = BaseMetaTileEntity.class.getDeclaredField(name);
            result.setAccessible(true);
            return result;
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }

    private int cursor = -1;
    private long time, lastIn, lastOut;
    long input, output;

    boolean sample(BaseMetaTileEntity host) {
        if (IN == null || OUT == null || IN_INDEX == null || OUT_INDEX == null) return false;
        try {
            int index = IN_INDEX.getInt(host);
            if (index != OUT_INDEX.getInt(host)) return false;
            return advance(host.getTimer(), index, (long[]) IN.get(host), (long[]) OUT.get(host));
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return false;
        }
    }

    boolean advance(long tick, int index, long[] in, long[] out) {
        if (in == null || out == null
            || in.length != 5
            || out.length != 5
            || index < 0
            || index >= 5
            || in[index] < 0
            || out[index] < 0
            || in[index] > Integer.MAX_VALUE
            || out[index] > Integer.MAX_VALUE) return false;
        if (cursor >= 0) {
            if (tick != time + 1 || index != (cursor + 1) % 5
                || in[cursor] < lastIn
                || out[cursor] < lastOut
                || in[cursor] > Integer.MAX_VALUE
                || out[cursor] > Integer.MAX_VALUE) return false;
            // Transfers before the host ticks land in the previous slot. Later ones use the new slot.
            input = in[cursor] - lastIn + in[index];
            output = out[cursor] - lastOut + out[index];
        }
        cursor = index;
        time = tick;
        lastIn = in[index];
        lastOut = out[index];
        return true;
    }
}
