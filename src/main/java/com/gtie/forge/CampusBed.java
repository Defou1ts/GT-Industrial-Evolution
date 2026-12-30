package com.gtie.forge;

import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** One propagation bed and its two-wide route to the district curb. No plants or fluid simulation. */
final class CampusBed {

    final Part room;
    final CampusTerrace terrace;
    final int row, left, span, west, east;
    final Finish material;
    // A cursor only affects local ordering after the server approves the complete bed.
    private int first;
    private boolean columnFirst;

    // A picked tread includes its support. Selecting a gap or a sector explicitly replaces this local preference.
    boolean startUnderfoot(CampusFacade wall, Bill bill, TerraceWalk walk) {
        if (!wall.choice.stairs() || walk == null || bill == null || bill.issue != Issue.CLEAR) return false;
        for (int i = 0; i < wall.points.size(); i++) {
            Point point = wall.points.get(i);
            if (walk.below(wall, point) && bill.missing.contains(point)) {
                first = i;
                columnFirst = true;
                return true;
            }
        }
        return false;
    }

    Point selected(CampusFacade wall, Bill bill, boolean advance) {
        if (bill == null || bill.issue != Issue.CLEAR || bill.missing.isEmpty()) return null;
        boolean skip = advance && bill.missing.size() > 1;
        for (int n = 0; n < wall.points.size(); n++) {
            int index = (first + n) % wall.points.size();
            Point point = wall.points.get(index);
            if (bill.missing.contains(point)) {
                if (skip) {
                    skip = false;
                    continue;
                }
                if (advance) {
                    first = index;
                    columnFirst = false;
                }
                return point;
            }
        }
        return null;
    }

    private static int sector(CampusFacade wall, Point p) {
        return wall.plan.sector(p.pos.x, p.pos.z);
    }

    // Choose the next unfinished chunk in map order, skipping completed chunks and individual installed blocks.
    Point nextSector(CampusFacade wall, Bill bill, boolean advance) {
        Point start = selected(wall, bill, false);
        if (start == null || !wall.choice.landing()) return null;
        int current = sector(wall, start), best = CampusPlan.COUNT;
        Point next = null;
        for (Point p : bill.missing) {
            int distance = Math.floorMod(sector(wall, p) - current, CampusPlan.COUNT);
            if (distance != 0 && distance < best) {
                next = p;
                best = distance;
            }
        }
        if (advance && next != null) {
            first = wall.points.indexOf(next);
            columnFirst = false;
        }
        return next;
    }

    static boolean terrace(int bay) {
        return bay >= 20 && bay <= 23;
    }

    static boolean central(Room entrance) {
        return entrance.alongX() && entrance.access == entrance.z + entrance.d / 2;
    }

    static boolean headroom(CampusFloors levels) {
        int y = levels.get(0).y;
        for (int i = 1; i < levels.size(); i++) {
            int gap = levels.get(i).y - y;
            if (gap > 0 && gap < 3) return false;
        }
        return y <= 252;
    }

    static boolean fits(Part room) {
        return terrace(room.bay.id) && room.width >= 8 && room.depth >= 8 && room.height >= 4;
    }

    CampusBed(Part room) {
        this.room = room;
        terrace = room.roomData().terrace == 0 ? null : new CampusTerrace(room);
        span = Math.min(6, room.width - 4);
        left = (room.width - span) / 2;
        row = room.roomData().bed == 1 ? 2 : room.depth - 3;
        material = CampusFacade.finish(room.bay, room.slot);
        // Include the entire shared approach even for a setback room. Indices are relative to this room.
        int curb = room.bay.left - room.x;
        west = (room.bay.q & 1) == 0 ? -1 : curb - room.bay.curb();
        east = (room.bay.q & 1) == 0 ? curb + 19 + room.bay.curb() : room.width;
    }

    int firstRow(boolean landing) {
        return landing && terrace != null ? Math.min(-1, terrace.firstRow) : -1;
    }

    int lastRow(boolean landing) {
        return landing && terrace != null ? Math.max(room.depth, terrace.endRow - 1) : room.depth;
    }

    Cell target(int i, int rise) {
        boolean end = i == 0 || i == span - 1;
        return rise == 1 ? (end ? material.cell : Cell.HEDGE) : (end ? Cell.GLOW : Cell.GLASS);
    }

    void generate(CampusFacade wall) {
        for (int k = 1; k <= 2; k++) for (int i = 0; i < span; i++) wall.points.add(
            new Point(
                new Pos(wall.plan.dimension, wall.x + left + i, room.y + k, wall.z + row),
                target(i, k),
                Issue.FLOOR));
    }

    // The room's door and the path to each planter share two straight centre rows.
    boolean aisle(int i, int j) {
        int mid = room.depth / 2;
        if (j == mid || j == mid - 1) return (room.bay.q & 1) == 0 ? i >= 2 : i < room.width - 2;
        if (i < left || i >= left + span) return false;
        return row < mid ? j > row && j < mid : j < row && j >= mid;
    }

    private boolean caseAt(int i, int j) {
        return j == row && i >= left && i < left + span;
    }

    // Off-page edits are proposals only. Known conflicts cannot be hidden by editing outside the local view.
    boolean clear(CampusPlan plan, Survey page) {
        int x = plan.west + room.x - page.origin.x, z = plan.north + room.z - page.origin.z;
        for (int j = firstRow(true); j <= lastRow(true); j++) for (int i = west; i <= east; i++) {
            boolean landing = terrace != null && terrace.contains(i, j);
            if (!landing && !caseAt(i, j) && !aisle(i, j)) continue;
            if (x + i < 0 || x + i >= page.width || z + j < 0 || z + j >= page.depth) continue;
            for (int k = 0; k <= (landing ? terrace.top(i, j) : 2); k++) {
                int y = room.y + k - page.origin.y;
                if (y < 0 || y >= page.height) continue;
                Cell cell = page.at(x + i, y, z + j);
                if (k == 0) {
                    if (!CampusDeck.support(cell)) return false;
                } else if (cell != Cell.AIR) {
                    Cell wanted = landing ? terrace.target(i, j, k) : caseAt(i, j) ? target(i - left, k) : Cell.AIR;
                    if (cell != wanted) return false;
                }
            }
        }
        return true;
    }

    // Up to 336 samples for the bed and approach. A landing adds at most 4 * 6 * 4 + 4 * 2 = 104.
    // Stairs add a four-column row and four overhead cells, up to 460 in all.
    // The two material lists never overlap. Both phases check the route and the planter.
    // The bridge adds 32 columns of four and 16 head cells. The second stair adds 4 columns,
    // 2 upper checks and 14 street checks. At most 636 reads after page verification.
    Bill inspect(CampusFacade wall, ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        boolean buildingTerrace = wall.choice.landing();
        boolean[] placed = new boolean[wall.points.size()];
        for (int j = firstRow(buildingTerrace); j <= lastRow(buildingTerrace); j++) for (int i = west; i <= east; i++) {
            boolean path = aisle(i, j), bed = caseAt(i, j);
            boolean rim = Math.abs(j - row) <= 1 && i >= left - 1 && i <= left + span;
            boolean landing = buildingTerrace && terrace.contains(i, j);
            if (!path && !rim && !landing) continue;
            for (int k = 0; k <= (landing ? terrace.top(i, j) : rim ? 3 : 2); k++) {
                Pos pos = new Pos(wall.plan.dimension, wall.x + i, room.y + k, wall.z + j);
                int code = read.applyAsInt(pos);
                if (compare && code != wall.snapshot(pos)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
                if (k == 0) {
                    if ((path || bed || landing) && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                } else if (landing) {
                    Integer index = terrace.index(pos);
                    if (index != null && cell == wall.points.get(index).target) placed[index] = true;
                    else if (cell != Cell.AIR)
                        return bill.fail(index == null ? Issue.HEIGHT : wall.points.get(index).conflict, pos);
                } else if (k <= 2) {
                    if (path && cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
                    if (bed) {
                        int index = (k - 1) * span + i - left;
                        if (cell == target(i - left, k)) {
                            if (!buildingTerrace) placed[index] = true;
                        } else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
                    }
                }
            }
        }
        for (int n = 0; n < placed.length; n++) {
            int index = buildingTerrace ? n : (first + n) % placed.length;
            if (placed[index]) bill.done++;
            else {
                Point point = wall.points.get(index);
                bill.missing.add(point);
                if (point.stair()) bill.steps++;
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        if (buildingTerrace && !bill.missing.isEmpty()) {
            // Local scheduling only. Validate and credit both sides even while building a single sector.
            Point origin = wall.points.get(first);
            int start = sector(wall, origin);
            // Only rotate the selected sector. Other sectors must resume at their lowest unfinished course.
            bill.missing.sort(java.util.Comparator.comparingInt(p -> {
                int distance = Math.floorMod(sector(wall, p) - start, CampusPlan.COUNT);
                if (distance > 0) return distance * placed.length;
                if (columnFirst) return p.pos.x == origin.pos.x && p.pos.z == origin.pos.z ? -1 : 0;
                return Math.floorMod(terrace.index(p.pos) - first, placed.length);
            }));
        }
        return bill;
    }
}
