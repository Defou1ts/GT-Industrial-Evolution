package com.gtie.forge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.gtie.forge.CampusFloors.Floor;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;

/** Orthographic projection and matching face picking. Rebuild on navigation, never per frame. */
final class CampusCamera {

    static final int WIDTH = 196, HEIGHT = 154;
    static final double TILT = .46, UP = Math.sqrt(1 - TILT * TILT);
    static final double[] SCALE = { 1, 1.55, 2.5, 4, 7 };

    enum Mode {
        STACK,
        CUT,
        SOLO
    }

    final CampusLayout layout;
    final List<Box> visible = new ArrayList<>();
    int level, turn, zoom;
    Mode mode = Mode.STACK;
    Part selected;
    CampusLayout.Review review;
    boolean focus, facade;
    double panX, panY;
    private double cos, sin, unit;

    static final class Box {

        final Part part;
        final double x, y, ax, ay, bx, by, height, depth;

        Box(Part part, double x, double y, double ax, double ay, double bx, double by, double height, double depth) {
            this.part = part;
            this.x = x;
            this.y = y;
            this.ax = ax;
            this.ay = ay;
            this.bx = bx;
            this.by = by;
            this.height = height;
            this.depth = depth;
        }

        private static boolean inside(double x, double y, double ax, double ay, double bx, double by) {
            double limit = Math.abs(ax * by - bx * ay);
            return limit > 0 && Math.abs(x * by - y * bx) <= limit && Math.abs(ax * y - ay * x) <= limit;
        }

        boolean contains(double mx, double my) {
            double dx = mx - x, dy = my - y;
            if (inside(dx, dy + height, ax, ay, bx, by)) return true;
            return inside(dx - Math.copySign(1, ay) * ax, dy + height / 2 - Math.abs(ay), bx, by, 0, height / 2)
                || inside(dx - Math.copySign(1, by) * bx, dy + height / 2 - Math.abs(by), ax, ay, 0, height / 2);
        }
    }

    CampusCamera(CampusLayout layout, int y, int sector) {
        this.layout = layout;
        level = layout.nearest(y);
        int x = sector % 9 * 16 + 8, z = sector / 9 * 16 + 8;
        Part closest = null;
        double best = Double.MAX_VALUE;
        for (Part part : layout.parts) {
            if (part.level != level || !part.room()
                || part.centerX() / 16 != sector % 9
                || part.centerZ() / 16 != sector / 9) continue;
            double distance = Math.hypot(part.centerX() - x, part.centerZ() - z);
            if (distance < best) {
                best = distance;
                closest = part;
            }
        }
        select(closest);
        project();
    }

    int rank() {
        for (int i = 0; i < layout.order.length; i++) if (layout.order[i] == level) return i;
        throw new IllegalStateException();
    }

    void select(Part part) {
        selected = part;
        review = part == null || part.kind == Kind.LINE || part.kind == Kind.LOCK ? null : layout.review(part);
        if (part != null) level = part.level;
    }

    Part pick(double mx, double my) {
        if (mx < 0 || my < 0 || mx >= WIDTH || my >= HEIGHT) return null;
        for (int i = visible.size() - 1; i >= 0; i--) {
            Box box = visible.get(i);
            if (box.part.kind != Kind.CANOPY && box.contains(mx - panX, my - panY)) return box.part;
        }
        return null;
    }

    void drag(double x, double y) {
        if (focus) return;
        panX = Math.max(-WIDTH * .46 * SCALE[zoom], Math.min(WIDTH * .46 * SCALE[zoom], x));
        panY = Math.max(-HEIGHT * .46 * SCALE[zoom], Math.min(HEIGHT * .46 * SCALE[zoom], y));
    }

    void zoom(int delta) {
        int next = Math.max(0, Math.min(SCALE.length - 1, zoom + delta));
        double ratio = SCALE[next] / SCALE[zoom];
        double dx = 0, dy = 0;
        for (Box b : visible) if (b.part == selected) {
            dx = b.x - WIDTH / 2;
            dy = b.y - b.height / 2 - HEIGHT / 2;
        }
        zoom = next;
        if (delta >= 0 && selected != null) drag(-dx * ratio, -dy * ratio);
        else if (zoom == 0) drag(0, 0);
        else drag(panX * ratio, panY * ratio);
        project();
    }

    void step(int direction) {
        int index = rank() + direction;
        if (index < 0 || index >= layout.order.length) return;
        level = layout.order[index];
        Part next = null;
        if (selected != null) for (Part part : layout.parts) {
            if (part.level == level && part.meets(selected.centerX(), selected.centerZ(), 1, 1)) {
                next = part;
                break;
            }
        }
        select(next);
        if (next == null) focus = false;
        project();
    }

    private boolean shown(int slot) {
        if (focus || mode == Mode.SOLO) return slot == level;
        return mode == Mode.STACK || layout.floors.get(slot).y <= layout.floors.get(level).y;
    }

    void reset() {
        facade = false;
        turn = zoom = 0;
        panX = panY = 0;
        focus = false;
        mode = Mode.STACK;
        project();
    }

    void project() {
        visible.clear();
        double angle = Math.toRadians(30 + 90 * turn);
        cos = Math.cos(angle);
        sin = Math.sin(angle);
        int lo = 256, hi = 0, count = 0;
        for (int slot : layout.order) if (shown(slot)) {
            Floor f = layout.floors.get(slot);
            lo = Math.min(lo, f.y);
            hi = Math.max(hi, f.top() + 1);
            count++;
        }
        double w = focus ? selected.width : 144, d = focus ? selected.depth : 144;
        // A small visual gap separates stacked storeys. All numeric Y values are real.
        double height = focus ? selected.height : hi - lo + (count - 1) * 10;
        double width = w * Math.abs(cos) + d * Math.abs(sin);
        double depth = w * Math.abs(sin) + d * Math.abs(cos);
        unit = Math.min((WIDTH - 10) / width, (HEIGHT - 12) / (depth * TILT + height * UP)) * (focus ? 1 : SCALE[zoom]);
        int gap = 0;
        List<Part> markers = new ArrayList<>();
        if (!focus) layout.markers(markers, level);
        for (int slot : layout.order) if (shown(slot)) {
            int first = visible.size();
            double dy = focus ? -height / 2 : layout.floors.get(slot).y - lo + gap - height / 2;
            for (Part p : layout.parts) if (p.level == slot && (!focus || p == selected)) add(p, dy);
            visible.subList(first, visible.size())
                .sort(Comparator.comparingDouble(b -> b.depth));
            if (!focus && mode == Mode.STACK && slot == layout.order[layout.order.length - 1]) {
                Floor roof = layout.floors.get(slot);
                for (Part beam : new CampusCanopy(layout, slot, roof.height).beams) add(beam, dy + beam.y - roof.y);
            }
            if (slot == level) for (Part marker : markers) add(marker, dy);
            gap += 10;
        }
    }

    private void add(Part p, double dy) {
        double x = focus ? 0 : p.x + p.width * .5 - 72, z = focus ? 0 : p.z + p.depth * .5 - 72;
        double away = x * sin + z * cos;
        double px = WIDTH * .5 + unit * (x * cos - z * sin);
        double py = HEIGHT * .5 + unit * (away * TILT - dy * UP);
        visible.add(
            new Box(
                p,
                px,
                py,
                unit * p.width * cos * .5,
                unit * p.width * sin * TILT * .5,
                -unit * p.depth * sin * .5,
                unit * p.depth * cos * TILT * .5,
                unit * UP * p.height,
                away));
    }

    double scale() {
        return unit;
    }
}
