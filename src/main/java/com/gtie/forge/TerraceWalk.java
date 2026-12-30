package com.gtie.forge;

/** Sample the two clear lanes at the centre of each half tread, from the street to the raised garden. */
final class TerraceWalk {

    private final CampusTerrace terrace;
    private final int direction;
    private static final double[] DISTANCE = { -.5, .5, 1.25, 1.75, 2.25, 2.75, 3.5 };
    int at, lane;
    boolean descending;

    TerraceWalk(CampusTerrace terrace) {
        if (!terrace.stepped) throw new IllegalArgumentException();
        this.terrace = terrace;
        direction = terrace.side == 1 ? 1 : -1;
    }

    // On the outside of the bend the walker takes two more steps. Both lanes
    // turn on a solid elbow and end side by side on the second planted deck.
    private boolean outer() {
        return lane == (terrace.outward > 0 ? 0 : 1);
    }

    private int bend() {
        return outer() ? 7 : 6;
    }

    private int column() {
        return at - bend() + (outer() ? 1 : 2);
    }

    int stops() {
        return terrace.bridge ? (outer() ? 16 : 14) : DISTANCE.length;
    }

    boolean crossing() {
        return terrace.bridge && (at > bend() || at == bend() && !descending);
    }

    void switchLane() {
        int n = column();
        boolean span = terrace.bridge && at > 6;
        lane = 1 - lane;
        if (span) at = bend() + Math.max(0, n - (outer() ? 1 : 2));
    }

    boolean move() {
        int next = at + (descending ? -1 : 1);
        if (next < 0 || next >= stops()) return false;
        at = next;
        return true;
    }

    boolean end() {
        return at == (descending ? 0 : stops() - 1);
    }

    int heading() {
        if (crossing()) return (terrace.outward == 1) != descending ? CampusWalk.EAST : CampusWalk.WEST;
        return (direction == 1) != descending ? CampusWalk.SOUTH : CampusWalk.NORTH;
    }

    double x() {
        if (terrace.bridge && at > 6) return terrace.localX(column()) + .5;
        return terrace.left + 1.5 + lane;
    }

    double z() {
        if (terrace.bridge && at > 6) return terrace.middle + direction * (outer() ? 4.5 : 3.5);
        return terrace.middle + direction * DISTANCE[at];
    }

    boolean below(CampusFacade wall, CampusFlight.Point point) {
        return point.pos.x == wall.x + (int) Math.floor(x()) && point.pos.z == wall.z + (int) Math.floor(z());
    }

    // Count only the tread and its supporting course. A clear result already includes the overhead cells.
    int missing(CampusFacade wall, CampusFlight.Bill bill) {
        int count = 0;
        for (CampusFlight.Point point : bill.missing) if (below(wall, point)) count++;
        return count;
    }

    double rise() {
        return Math.min(4, Math.max(0, at - 1)) * .5;
    }
}
