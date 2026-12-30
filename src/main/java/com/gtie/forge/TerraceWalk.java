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

    boolean move() {
        int next = at + (descending ? -1 : 1);
        if (next < 0 || next >= DISTANCE.length) return false;
        at = next;
        return true;
    }

    boolean end() {
        return at == (descending ? 0 : DISTANCE.length - 1);
    }

    int heading() {
        return (direction == 1) != descending ? CampusWalk.SOUTH : CampusWalk.NORTH;
    }

    double x() {
        return terrace.left + 1.5 + lane;
    }

    double z() {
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
