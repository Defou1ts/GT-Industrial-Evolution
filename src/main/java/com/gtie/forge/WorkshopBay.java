package com.gtie.forge;

import java.util.function.ToIntFunction;

import net.minecraftforge.common.util.ForgeDirection;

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

    static int version(int style) {
        if (style >= ControlWalk.FIRST) return 5;
        return style >= Gallery.FIRST ? 4 : 3;
    }

    boolean gallery() {
        return version(style) == 4;
    }

    boolean control() {
        return version(style) == 5;
    }

    boolean marginClear(PlatformDraft plan, int x, int y, int z, Cell actual) {
        if (control()) return ControlWalk.margin(plan, x, y, z, actual);
        if (!margin(actual, y)) return false;
        return !gallery() || y != 0 || actual != Cell.AIR || !Gallery.needsSupport(plan, x, z);
    }

    Cell target(PlatformDraft plan, int x, int y, int z) {
        if (control()) return ControlWalk.target(plan, x, y, z);
        if (gallery()) return Gallery.target(plan, x, y, z);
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

    // Minimum block light at foot level, for the finished lamp row over an unobstructed air aisle.
    int aisleLight(PlatformDraft plan) {
        int minimum = 15;
        for (int x = 0; x < plan.width; x++) for (int z = 0; z < plan.depth; z++) {
            if (target(plan, x, 1, z) != Cell.AIR) continue;
            int light = 0;
            for (int i = 0; i < plan.width; i++) {
                int lampZ = option(FACE) ? plan.depth - 2 : 1;
                if (target(plan, i, 3, lampZ) == Cell.GLOW)
                    light = Math.max(light, 15 - 2 - Math.abs(i - x) - Math.abs(lampZ - z));
            }
            minimum = Math.min(minimum, light);
        }
        return minimum;
    }

    static String key(Cell material) {
        switch (material) {
            case TERMINAL:
                return "terminal";
            case HEDGE:
                return "hedge";
            case STEPS_EAST:
                return "east";
            case STEPS_WEST:
                return "west";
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
            case TERMINAL:
                return 0x50e5c4;
            case HEDGE:
                return 0x78d351;
            case STEPS_EAST:
            case STEPS_WEST:
            case STEPS_SOUTH:
            case STEPS_NORTH:
                return 0x52ead2;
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

    // Build outward from the -X end. Progress belongs to the survey, never to the save.
    static final class Stages {

        final int[][] needs;
        final int[] missing;
        private final int[] dependencies;

        Stages(int count) {
            needs = new int[count][Cell.values().length];
            missing = new int[count];
            dependencies = new int[count];
            for (int i = 1; i < count; i++) dependencies[i] = 1 << (i - 1);
        }

        void add(int x, Cell required) {
            needs[x / 3][required.ordinal()]++;
            missing[x / 3]++;
        }

        // Validate even completed and later bays before offering the first incomplete one.
        static int next(int[] dependencies, int[] missing) {
            int count = dependencies.length;
            if (count < 2 || count > 5 || count != missing.length) return -1;
            int visited = 0, first = count;
            for (int step = 0; step < count; step++) {
                int i = 0;
                while (i < count && ((visited & (1 << i)) != 0 || (dependencies[i] & ~visited) != 0)) i++;
                if (i == count) return -1;
                visited |= 1 << i;
                if (first == count && missing[i] > 0) first = i;
            }
            return first;
        }
    }

    // A one-block service and extension margin is part of the check, never part of the bill.
    static boolean margin(Cell actual, int y) {
        return actual == Cell.AIR || y == 0
            && (actual == Cell.EARTH || actual == Cell.PAVING || actual == Cell.QUARTZ || actual == Cell.BRICK);
    }

    static final class Bill {

        final Stages stages;
        final int[] needs = new int[Cell.values().length];
        int add, done, blocked, unknown, aisle, edge;
        boolean changed, outside;

        Pos conflict, problem;
        String reason;

        private void report(PlatformDraft plan, int x, int y, int z, String issue) {
            if ((!plan.bay.gallery() && !plan.bay.control()) || problem != null) return;
            Pos c = plan.corner;
            problem = new Pos(c.dimension, c.x + x, c.y + y, c.z + z);
            reason = issue;
        }

        ForgeDirection face;
        boolean outlet;
        int ports;
        boolean ductPort;

        Bill(Survey page, PlatformDraft plan, ToIntFunction<Pos> check) {
            Pos c = plan.corner;
            stages = version(plan.style()) == 3 && plan.width >= 6 ? new Stages(plan.width / 3) : null;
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
                        int code = page.code(x0 + x, y0 + y, z0 + z);
                        Cell actual = Survey.type(code);
                        if (check != null
                            && check.applyAsInt(new Pos(c.dimension, c.x + x, c.y + y, c.z + z)) != code) {
                            changed = true;
                            return;
                        }
                        // Only a bridge duct can retain an existing cable or pipe. The selected route checks its faces.
                        if (GalleryRoute.conduit(code) && GalleryRoute.duct(plan, x, y, z)) continue;
                        if (actual == Cell.UNKNOWN || actual == Cell.PRIVATE || actual == Cell.UNSUPPORTED) {
                            unknown++;
                            report(plan, x, y, z, "unread");
                            continue;
                        }
                        if (MachineFaces.present(code)) {
                            checkFace(plan, x, y, z, code, 1);
                        }
                        if (x < 0 || x == plan.width || z < 0 || z == plan.depth) {
                            if (!plan.bay.marginClear(plan, x, y, z, actual)) {
                                edge++;
                                report(plan, x, y, z, actual == Cell.AIR ? "gap" : "approach");
                            }
                            continue;
                        }
                        Cell required = plan.bay.target(plan, x, y, z);
                        if (required == Cell.AIR) {
                            if (actual != Cell.AIR) {
                                aisle++;
                                boolean duct = plan.bay.gallery() && z > Gallery.rail(plan);
                                report(plan, x, y, z, duct ? "duct" : "clearance");
                            }
                        } else if (actual == Cell.AIR) {
                            needs[required.ordinal()]++;
                            if (stages != null) stages.add(x, required);
                            add++;
                        } else if (actual == required) done++;
                        else {
                            blocked++;
                            boolean distant = required == Cell.TERMINAL && actual == Cell.NETWORK;
                            report(
                                plan,
                                x,
                                y,
                                z,
                                distant ? "closer" : Gallery.stair(required) ? key(required) : "obstacle");
                        }
                    }
                }
            }
            // Only the additional strips *inside* the survey. Horizontal neighbors are already in the margin.
            for (int x = 0; x < plan.width; x++) {
                for (int y = 0; y < 4; y++) {
                    approach(page, plan, check, x, y, -2);
                    approach(page, plan, check, x, y, plan.depth + 1);
                }
                for (int z = 0; z < plan.depth; z++) {
                    approach(page, plan, check, x, -1, z);
                    approach(page, plan, check, x, 4, z);
                }
            }
            for (int z = 0; z < plan.depth; z++) for (int y = 0; y < 4; y++) {
                approach(page, plan, check, -2, y, z);
                approach(page, plan, check, plan.width + 1, y, z);
            }
        }

        private void approach(Survey page, PlatformDraft plan, ToIntFunction<Pos> check, int x, int y, int z) {
            Pos c = plan.corner;
            int px = c.x + x - page.origin.x, py = c.y + y - page.origin.y, pz = c.z + z - page.origin.z;
            if (changed || px < 0 || px >= page.width || py < 0 || py >= page.height || pz < 0 || pz >= page.depth)
                return;
            int code = page.code(px, py, pz);
            if (check != null && check.applyAsInt(new Pos(c.dimension, c.x + x, c.y + y, c.z + z)) != code) {
                changed = true;
                return;
            }
            if (MachineFaces.present(code)) {
                checkFace(plan, x, y, z, code, y < 0 || y >= 4 ? 1 : 2);
                return;
            }
            // A qualified contact outside the shaft is not an obstruction in the bridge itself.
            if ((y == -1 || y == 4) && GalleryRoute.supports(plan)
                && Gallery.shaft(plan, x, z)
                && (GalleryRoute.supply(code) || GalleryRoute.drive(code)
                    || GalleryWater.tank(code)
                    || GalleryItems.buffer(code)))
                return;
            Cell actual = Survey.type(code);
            if (actual == Cell.UNKNOWN || actual == Cell.PRIVATE
                || actual == Cell.UNSUPPORTED
                || actual == Cell.ACTIVE
                || actual == Cell.IDLE) {
                unknown++;
                report(plan, x, y, z, "unread");
            }
        }

        private void checkFace(PlatformDraft plan, int x, int y, int z, int code, int reach) {
            for (int i = 0; i < 2; i++) {
                ForgeDirection side = i == 0 ? MachineFaces.main(code) : MachineFaces.output(code);
                int tx = x + reach * side.offsetX, ty = y + reach * side.offsetY, tz = z + reach * side.offsetZ;
                if (GalleryRoute.supports(plan) && tz == plan.depth - 1
                    && tx >= 1
                    && tx <= plan.width - 2
                    && ty >= 0
                    && ty < 4
                    && (ty == 0 || Gallery.shaft(plan, tx, tz))) ductPort = true;
                if (tx < 0 || tx >= plan.width
                    || tz < 0
                    || tz >= plan.depth
                    || ty < 0
                    || ty >= 4
                    || plan.bay.target(plan, tx, ty, tz) == Cell.AIR) continue;
                ports++;
                if (conflict == null) {
                    Pos c = plan.corner;
                    conflict = new Pos(c.dimension, c.x + x, c.y + y, c.z + z);
                    face = side;
                    outlet = i == 1;
                }
            }
        }

        int nextStage() {
            return stages == null || !clear() ? -1 : Stages.next(stages.dependencies, stages.missing);
        }

        boolean clear() {
            return !outside && !changed && blocked + unknown + aisle + edge + ports == 0;
        }
    }
}
