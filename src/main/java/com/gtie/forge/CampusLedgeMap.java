package com.gtie.forge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusTrimPair.Bounds;

/** North-up locator for a checked pair. Use the same half-open rectangles for drawing and picking. */
final class CampusLedgeMap {

    static final int SIZE = 120;
    final int scale;
    final Set<Pos> missing = new HashSet<>();
    final List<Tile> tiles = new ArrayList<>();
    private final Bounds bounds;
    private final int left, top;

    static final class Tile {

        final int sector, x, y, width, height;

        Tile(int sector, int x, int y, int width, int height) {
            this.sector = sector;
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }

    CampusLedgeMap(CampusTrimPair courses, Bounds bounds, Bill bill) {
        this.bounds = bounds;
        int width = bounds.east - bounds.x + 1, depth = bounds.south - bounds.z + 1;
        scale = SIZE / Math.max(width, depth);
        left = 3 + (SIZE - scale * width) / 2;
        top = 17 + (SIZE - scale * depth) / 2;
        for (Point p : bill.missing) missing.add(p.pos);
        Set<Integer> sectors = new HashSet<>();
        for (Point p : courses.first.points) sectors.add(courses.sector(p));
        for (Point p : courses.second.points) sectors.add(courses.sector(p));
        CampusPlan plan = courses.first.plan;
        for (int sector : sectors) {
            int west = plan.x(sector), north = plan.z(sector);
            int x = column(Math.max(bounds.x, west)), y = row(Math.max(bounds.z, north));
            tiles.add(
                new Tile(
                    sector,
                    x,
                    y,
                    column(Math.min(bounds.east + 1, west + 16)) - x,
                    row(Math.min(bounds.south + 1, north + 16)) - y));
        }
    }

    int column(int x) {
        return left + scale * (x - bounds.x);
    }

    int row(int z) {
        return top + scale * (z - bounds.z);
    }

    int pick(double x, double y) {
        for (Tile t : tiles) {
            if (x >= t.x && x < t.x + t.width && y >= t.y && y < t.y + t.height) return t.sector;
        }
        return -1;
    }
}
