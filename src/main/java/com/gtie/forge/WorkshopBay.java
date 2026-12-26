package com.gtie.forge;

import java.util.function.Function;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** Data-only, repeated X bays. The aisle runs the entire length, with both ends open. */
final class WorkshopBay {

    static final int FRAME = 1, WINDOW = 2, LIGHT = 4, FACE = 8;
    final int style;
    final Cell frame, window, band;

    WorkshopBay(int style) {
        this.style = style;
        frame = option(FRAME) ? Cell.BRICK : Cell.QUARTZ;
        window = option(WINDOW) ? Cell.GLASS : Cell.BLUE_GLASS;
        band = option(FRAME) ? Cell.YELLOW : Cell.CYAN;
    }

    boolean option(int mask) {
        return ((style - 1) & mask) != 0;
    }

    static boolean valid(int width, int depth, int y) {
        return width >= 3 && width <= 15 && width % 3 == 0 && depth >= 2 && depth <= 6 && y >= 0 && y <= 252;
    }

    Cell target(PlatformDraft plan, int x, int y, int z) {
        if (y == 0) return plan.finish.cell;
        boolean facade = z == (option(FACE) ? plan.depth - 1 : 0);
        int lane = x % 3;
        if (y == 3) {
            if (facade) return lane == 1 ? band : frame;
            boolean lit = z == (option(FACE) ? plan.depth - 2 : 1);
            return lit && (lane == 1 || lane == 2 && option(LIGHT)) ? Cell.GLOW : frame;
        }
        if (!facade) return Cell.AIR;
        return lane == 1 ? window : frame;
    }

    static String key(Cell material) {
        switch (material) {
            case PAVING:
                return "stone";
            case BRICK:
                return "brick";
            case QUARTZ:
                return "quartz";
            case GLASS:
                return "glass";
            case BLUE_GLASS:
                return "tint";
            case GLOW:
                return "glow";
            case YELLOW:
                return "yellow";
            case CYAN:
                return "cyan";
            default:
                throw new IllegalArgumentException();
        }
    }

    static int color(Cell type) {
        switch (type) {
            case GLOW:
                return 0xffdf92;
            case CYAN:
                return 0x00bdce;
            case YELLOW:
                return 0xffac19;
            case GLASS:
                return 0xb4e4ef;
            case BLUE_GLASS:
                return 0x489ed4;
            case BRICK:
                return 0x7892a2;
            case QUARTZ:
                return 0xe3eef0;
            default:
                return 0x93a0ac;
        }
    }

    // A one-block service and extension margin is part of the check, never part of the bill.
    static boolean margin(Cell actual, int y) {
        return actual == Cell.AIR || y == 0
            && (actual == Cell.EARTH || actual == Cell.PAVING || actual == Cell.QUARTZ || actual == Cell.BRICK);
    }

    static final class Bill {

        final int[] needs = new int[Cell.values().length];
        int add, done, blocked, unknown, aisle, edge;
        boolean changed, outside;

        Bill(Survey page, PlatformDraft plan, Function<Pos, Cell> check) {
            Pos c = plan.corner;
            int x0 = c.x - page.origin.x, y0 = c.y - page.origin.y, z0 = c.z - page.origin.z;
            outside = x0 < 1 || z0 < 1
                || y0 < 0
                || x0 + plan.width >= page.width
                || z0 + plan.depth >= page.depth
                || y0 + 4 > page.height;
            if (outside) return;
            for (int x = -1; x <= plan.width; x++) {
                for (int z = -1; z <= plan.depth; z++) {
                    for (int y = 0; y < 4; y++) {
                        Cell actual = page.at(x0 + x, y0 + y, z0 + z);
                        if (check != null && check.apply(new Pos(c.dimension, c.x + x, c.y + y, c.z + z)) != actual) {
                            changed = true;
                            return;
                        }
                        if (actual == Cell.UNKNOWN || actual == Cell.PRIVATE || actual == Cell.UNSUPPORTED) {
                            unknown++;
                            continue;
                        }
                        if (x < 0 || x == plan.width || z < 0 || z == plan.depth) {
                            if (!margin(actual, y)) edge++;
                            continue;
                        }
                        Cell required = plan.bay.target(plan, x, y, z);
                        if (required == Cell.AIR) {
                            if (actual != Cell.AIR) aisle++;
                        } else if (actual == Cell.AIR) {
                            needs[required.ordinal()]++;
                            add++;
                        } else if (actual == required) done++;
                        else blocked++;
                    }
                }
            }
        }

        boolean clear() {
            return !outside && !changed && blocked + unknown + aisle + edge == 0;
        }
    }
}
