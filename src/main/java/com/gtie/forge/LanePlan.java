package com.gtie.forge;

/** Sizing only. Count physical production slots, never multiply a rounded per-machine rate. */
final class LanePlan {

    final int productive;
    final long lanes, sections, gap, peak;
    private final long numerator, denominator;

    private LanePlan(int output, int ticks, int eut, int target, int percent, int rings, int utilities) {
        numerator = 1200L * output * percent;
        denominator = ticks * 100L;
        productive = 4 * rings - utilities;
        lanes = ceil(target * denominator, numerator);
        sections = ceil(lanes + utilities, 4);
        gap = ceil(Math.max(0, target * denominator - numerator * productive), denominator);
        peak = (long) productive * eut;
    }

    static LanePlan size(int output, int ticks, int eut, int target, int percent, int rings, int utilities) {
        if (output < 1 || output > 64 || ticks < 1 || eut < 1 || eut > 512 || !valid(target, percent, rings, utilities))
            return null;
        return new LanePlan(output, ticks, eut, target, percent, rings, utilities);
    }

    static boolean valid(int target, int percent, int rings, int utilities) {
        return target >= 1 && target <= 99999
            && percent >= 1
            && percent <= 100
            && rings >= 1
            && rings <= 32
            && utilities >= 0
            && utilities <= 4 * rings;
    }

    private static long ceil(long n, long d) {
        return (n + d - 1) / d;
    }

    // D02 structure limits only. These do not unlock a tier or overclock a reference process.
    static String tier(long sections) {
        if (sections > 32) return null;
        if (sections > 16) return "ZPM";
        if (sections > 12) return "LuV";
        if (sections > 8) return "IV";
        return sections > 4 ? "EV" : "HV";
    }

    // Round only for display. Keep the approximation visible.
    String rate(int machines) {
        long n = numerator * machines;
        if (n % denominator == 0) return String.valueOf(n / denominator);
        if (n * 10 % denominator == 0) return (n / denominator) + "." + (n * 10 / denominator % 10);
        long rounded = (n * 100 + denominator / 2) / denominator;
        if (rounded == 0) return "<0.01";
        return "~" + rounded / 100 + "." + (rounded % 100 < 10 ? "0" : "") + rounded % 100;
    }
}
