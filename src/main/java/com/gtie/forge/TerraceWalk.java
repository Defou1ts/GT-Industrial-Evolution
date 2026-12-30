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

    private int near() {
        return outer() ? 1 : 2;
    }

    private int far() {
        return CampusTerrace.BRIDGE_WIDTH - 1 - near();
    }

    private int span() {
        return far() - near();
    }

    // The last stretch retraces the open avenue at street level, not the glass deck above it.
    private int streetStart() {
        return 2 * bend() + span();
    }

    private int column() {
        if (terrace.through && at >= streetStart()) return far() - (at - streetStart());
        int n = near() + Math.max(0, at - bend());
        return terrace.through ? Math.min(n, far()) : n;
    }

    private int flightStep() {
        if (!terrace.through) return at;
        return Math.max(0, Math.min(at, streetStart() - at));
    }

    int stops() {
        if (terrace.through) return streetStart() + span() + 1;
        return terrace.bridge ? (outer() ? 16 : 14) : DISTANCE.length;
    }

    boolean street() {
        return terrace.through && (descending ? at > streetStart() : at >= streetStart() && at < stops() - 1);
    }

    boolean crossing() {
        if (!terrace.bridge || at < bend() || at == bend() && descending) return false;
        if (!terrace.through) return true;
        int turn = bend() + span();
        return at < turn || at == turn && descending;
    }

    boolean downhill() {
        if (!terrace.through || at == stops() - 1) return descending;
        return descending != (at >= bend() + span());
    }

    boolean nearRoom() {
        return column() <= (CampusTerrace.BRIDGE_WIDTH - 1) / 2;
    }

    // A camera shortcut. The material cursor changes only through the separate start-underfoot action.
    void otherEntry() {
        if (!terrace.through) return;
        descending = nearRoom();
        at = descending ? streetStart() : 0;
    }

    void switchLane() {
        int n = column();
        boolean street = terrace.through && at >= streetStart();
        boolean second = terrace.through && at >= streetStart() - 6;
        int step = flightStep();
        boolean finish = at == stops() - 1;
        lane = 1 - lane;
        if (street) at = finish ? stops() - 1 : streetStart() + Math.max(0, far() - Math.max(near(), n));
        else if (second) at = streetStart() - step;
        else if (terrace.bridge && at > 6) {
            if (terrace.through) n = Math.min(far(), n);
            at = bend() + Math.max(0, n - near());
        }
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
        if (street()) return (terrace.outward == 1) == descending ? CampusWalk.EAST : CampusWalk.WEST;
        if (crossing()) return (terrace.outward == 1) != descending ? CampusWalk.EAST : CampusWalk.WEST;
        return (direction == 1) != downhill() ? CampusWalk.SOUTH : CampusWalk.NORTH;
    }

    double x() {
        if (terrace.bridge && at > 6) return terrace.localX(column()) + .5;
        return terrace.left + 1.5 + lane;
    }

    double z() {
        int step = flightStep();
        double offset = step >= DISTANCE.length ? (outer() ? 4.5 : 3.5) : DISTANCE[step];
        return terrace.middle + direction * offset;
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
        return Math.min(4, Math.max(0, flightStep() - 1)) * .5;
    }
}
