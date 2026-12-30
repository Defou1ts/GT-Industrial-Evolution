package com.gtie.forge;

import com.gtie.domain.IndustrialNetwork.Pos;

/** One short-lived navigation target. Keep no survey contents, quote, permissions or references to the world. */
final class CampusPaneBookmark {

    final int section, start, doorway, bearing, deskSide, deskLane;
    final Pos step;
    final boolean bothDesks, rack;
    private final int minX, maxX, minZ, maxZ;
    private final int dimension, west, north, revision;
    private final int x, y, z, height, depth;
    private final CampusFacade.Choice choice;

    CampusPaneBookmark(CampusPaneScope scope, int tick) {
        this(scope, tick, -1);
    }

    CampusPaneBookmark(CampusPaneScope scope, int tick, int doorway) {
        this(scope, tick, doorway, null);
    }

    CampusPaneBookmark(CampusPaneScope scope, int tick, int doorway, CampusWorkshopWalk walk) {
        this(scope, tick, doorway, walk, -1, 0);
    }

    CampusPaneBookmark(CampusPaneScope scope, int tick, int doorway, CampusWorkshopWalk walk, int side, int lane) {
        this(scope, tick, doorway, walk, side, lane, false);
    }

    CampusPaneBookmark(CampusPaneScope scope, int tick, int doorway, CampusWorkshopWalk walk, int side, int lane,
        boolean bothDesks) {
        this(scope, tick, doorway, walk, side, lane, bothDesks, false);
    }

    CampusPaneBookmark(CampusPaneScope scope, int tick, int doorway, CampusWorkshopWalk walk, int side, int lane,
        boolean bothDesks, boolean rack) {
        this(scope.wall, scope.section(), tick, doorway, walk, side, lane, bothDesks, rack);
    }

    CampusPaneBookmark(CampusFacade bed, int tick) {
        this(bed, -1, tick, -1, null, -1, 0, false, false);
        if (bed.bed == null && bed.crane == null && bed.lookout == null)
            throw new IllegalArgumentException("Expected a room fixture or lookout");
    }

    private CampusPaneBookmark(CampusFacade wall, int section, int tick, int doorway, CampusWorkshopWalk walk, int side,
        int lane, boolean bothDesks, boolean rack) {
        this.rack = rack;
        this.bothDesks = bothDesks;
        deskSide = side;
        deskLane = lane;
        this.doorway = doorway;
        step = walk == null ? null : walk.here().floor;
        bearing = walk == null ? 0 : walk.bearing;
        this.section = section;
        start = tick;
        choice = wall.choice;
        dimension = wall.plan.dimension;
        west = wall.plan.west;
        north = wall.plan.north;
        revision = wall.plan.revision;
        x = wall.x;
        minX = wall.bed != null || wall.crane != null || wall.lookout != null ? wall.minX()
            : walk == null ? x - 1 : walk.west();
        maxX = wall.bed != null || wall.crane != null || wall.lookout != null ? wall.maxX()
            : walk == null ? x + 1 : walk.east();
        y = wall.y;
        z = wall.z;
        minZ = wall.minZ();
        maxZ = wall.maxZ();
        height = wall.height;
        depth = wall.room.depth;
    }

    boolean active(int tick) {
        int age = tick - start;
        return age >= 0 && age <= 1200;
    }

    boolean fits(Survey page) {
        Pos o = page.origin;
        return dimension == o.dimension && o.x <= minX
            && o.x + page.width > maxX
            && (choice.section == CampusFacade.Section.LOOKOUT ? o.y <= y : o.y < y)
            && o.y + page.height >= y + height + (choice.garden() ? 1 : 0)
            && o.z <= minZ
            && o.z + page.depth > maxZ;
    }

    boolean matches(CampusFacade wall, int panel) {
        return wall != null && section == panel
            && choice.same(wall.choice)
            && (deskSide < 0
                || (rack ? CampusRack.available(wall.room, deskSide) : CampusDesk.available(wall.room, deskSide)))
            && (!bothDesks || !rack && wall.room.roomData().benches == 3)
            && wall.plan.revision == revision
            && wall.plan.west == west
            && wall.plan.north == north
            && wall.plan.dimension == dimension
            && wall.x == x
            && wall.y == y
            && wall.z == z
            && wall.height == height
            && wall.room.depth == depth;
    }

    CampusFacade resolve(CampusPlan plan, Survey page) {
        if (plan == null || plan.revision != revision || !fits(page)) return null;
        CampusFacade wall = CampusFacade.select(plan, page, choice);
        return matches(wall, section) && wall.frame != null ? wall : null;
    }
}
