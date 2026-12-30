package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusRooms.Room;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

/** Only the selected room and band are expanded into blocks, from the same saved street elevation. */
final class CampusFacade {

    static final int BAND = 5;

    // High nibble on the wire. Zero preserves the original frontage requests byte for byte.
    enum Section {

        FRONT(0, "open"),
        ROOM(1, "shell"),
        WALLS(2, "walls"),
        ROOF(3, "roof"),
        TRIM(5, "trim"),
        DESK(6, "desk"),
        DESKS(7, "desks"),
        RACK(8, "rack"),
        BED(9, "bed"),
        TERRACE(10, "terrace"),
        GARDEN_STAIR(11, "gardenStair"),
        GARDEN_BRIDGE(12, "gardenBridge"),
        GARDEN_LOOP(13, "gardenLoop"),
        GANTRY(14, "gantry"),
        LOOKOUT(15, "lookout");

        final int code;
        final String key;

        Section(int code, String key) {
            this.code = code;
            this.key = key;
        }

        static Section decode(int code) {
            for (Section section : values()) if (section.code == code) return section;
            return null;
        }
    }

    static final class Choice {

        final int bay, slot, phase;
        final Finish material;

        final Section section;

        Choice(int bay, int slot, int phase, Finish material) {
            this(bay, slot, phase, material, Section.FRONT);
        }

        Choice(int bay, int slot, int phase, Finish material, Section section) {
            this.section = section;
            this.bay = bay;
            this.slot = slot;
            this.phase = phase;
            this.material = material;
        }

        int band() {
            return section == Section.FRONT ? BAND : CampusShell.BAND;
        }

        int encodedPhase() {
            return section.code << 4 | phase;
        }

        boolean garden() {
            return section == Section.BED || landing();
        }

        boolean landing() {
            return section == Section.TERRACE || stairs();
        }

        boolean stairs() {
            return section == Section.GARDEN_STAIR || section == Section.GARDEN_BRIDGE
                || section == Section.GARDEN_LOOP;
        }

        boolean valid() {
            if (section == Section.LOOKOUT) return bay > 0 && bay < CampusFloors.LIMIT
                && slot == 0
                && (phase == 0 || phase == 1)
                && material == Finish.QUARTZ;
            if (section == Section.GANTRY) return bay >= 0 && bay < CampusFloors.LIMIT * 36
                && bay % 36 == 15
                && slot == 0
                && phase >= 0
                && phase <= 9
                && (phase & 2) == 0
                && material != null;
            if (garden()) return CampusBed.terrace(bay) && slot >= 0
                && slot < CampusRooms.CAPACITY
                && (phase == 0 || phase == 1)
                && material != null;
            if (section == Section.TRIM) return bay >= 0 && bay < CampusFloors.LIMIT * 36
                && slot >= 0
                && slot < CampusRooms.CAPACITY
                && phase >= 0
                && phase <= CampusTrim.ALL
                && material != null;
            return section != null && (bay == 30 || bay == 31)
                && slot >= 0
                && slot < 4
                && phase >= 0
                && phase < 16
                && phase * band() < CampusFloors.MAX_HEIGHT - 1
                && (section != Section.ROOF || phase == 0)
                && (section != Section.DESK && section != Section.RACK || phase < 2)
                && (section != Section.DESKS || phase == 0)
                && material != null;
        }

        boolean same(Choice other) {
            return other != null && bay == other.bay
                && slot == other.slot
                && phase == other.phase
                && section == other.section
                && material == other.material;
        }
    }

    final Choice choice;
    final CampusPlan plan;
    final Survey page;
    final Part room;
    final int x, y, z, height, phases, door;
    final PlatformDraft frame;
    final CampusShell shell;
    final CampusTrim trim;
    final CampusDesk desk;
    final CampusBed bed;
    final CampusGantry crane;
    final CampusLookout lookout;
    final List<Point> points = new ArrayList<>();

    static Finish finish(Bay bay, int slot) {
        Finish finish = Finish.byCode(
            bay.room(slot)
                .wall());
        // Match the warm west and pale east default walls. Graphite uses the labelled cobble substitute.
        if (finish == Finish.COBBLE) finish = bay.id == 30 ? Finish.BRICK : Finish.QUARTZ;
        return finish == null ? Finish.COBBLE : finish;
    }

    static CampusFacade select(CampusPlan plan, Survey page, Choice choice) {
        if (choice == null || !choice.valid()
            || plan == null
            || plan.revision <= 0
            || plan.floors.get(choice.bay / 36) == null
            || !plan.contains(page)) return null;
        if (choice.section == Section.LOOKOUT) {
            int code = 2 * choice.bay + choice.phase;
            if (plan.floors.lookout != code) return null;
            return new CampusFacade(plan, page, choice, new CampusLookout(plan.floors, code));
        }
        Bay bay = CampusRooms.layout(plan.floors, choice.bay);
        if (bay.room(choice.slot) == null) return null;
        Part room = bay.part(plan.floors, choice.slot, false);
        if (choice.section == Section.GANTRY) {
            if (room.roomData().gantry == 0 || room.roomData()
                .cranePhase() != choice.phase || !bay.valid(plan.floors) || choice.material != finish(bay, choice.slot))
                return null;
            return new CampusFacade(plan, page, choice, room);
        }
        if (choice.garden()) {
            if (!bay.valid(plan.floors) || !CampusBed.fits(room)
                || (choice.section == Section.BED ? room.roomData().bed
                    : room.roomData()
                        .cascade())
                    != choice.phase + 1
                || choice.landing() && choice.section != room.roomData()
                    .gardenSection()
                || !CampusBed.central(bay.entrance(choice.slot))
                || choice.material != finish(bay, choice.slot)) return null;
            return new CampusFacade(plan, page, choice, room);
        }
        if (choice.section == Section.DESK || choice.section == Section.DESKS || choice.section == Section.RACK) {
            if (!bay.valid(plan.floors)
                || !(choice.section == Section.RACK ? CampusRack.available(room, choice.phase)
                    : CampusDesk.available(room, choice.phase))
                || choice.section == Section.DESKS && !CampusDesk.available(room, 1)
                || choice.material != finish(bay, choice.slot)) return null;
            return new CampusFacade(plan, page, choice, room);
        }
        if (choice.section == Section.TRIM) {
            if (!bay.valid(plan.floors)) return null;
            CampusTrim trim = new CampusTrim(room);
            if (trim.material != choice.material || trim.count[choice.phase] == 0) return null;
            return new CampusFacade(plan, page, choice, trim);
        }
        if (choice.phase > 0 && choice.phase * choice.band() >= room.height - 1) return null;
        return new CampusFacade(plan, page, choice, room);
    }

    private CampusFacade(CampusPlan plan, Survey page, Choice choice, CampusTrim trim) {
        this.choice = choice;
        this.plan = plan;
        this.page = page;
        desk = null;
        bed = null;
        this.trim = trim;
        lookout = null;
        crane = null;
        room = trim.room;
        x = plan.west + room.x;
        y = room.y + 1;
        z = plan.north + room.z;
        door = -1;
        phases = height = 1;
        shell = null;
        Pos o = page.origin;
        frame = x > o.x && maxX() + 1 < o.x + page.width
            && z > o.z
            && z + room.depth < o.z + page.depth
            && y > o.y
            && y + 1 < o.y + page.height
                ? PlatformDraft.local(page, x - o.x, y - o.y, z - o.z, 1, 1)
                    .withFinish(choice.material)
                : null;
        trim.generate(this);
    }

    private CampusFacade(CampusPlan plan, Survey page, Choice choice, CampusLookout deck) {
        this.plan = plan;
        this.page = page;
        this.choice = choice;
        lookout = deck;
        room = deck.area;
        x = plan.west + room.x;
        y = room.y;
        z = plan.north + room.z;
        height = 3;
        phases = 1;
        door = -1;
        trim = null;
        shell = null;
        bed = null;
        crane = null;
        desk = null;
        Pos o = page.origin;
        frame = minX() >= o.x && maxX() < o.x + page.width
            && minZ() >= o.z
            && maxZ() < o.z + page.depth
            && y >= o.y
            && y + height <= o.y + page.height
                ? PlatformDraft.local(page, x - o.x, y - o.y, z - o.z, 1, 1)
                    .withFinish(choice.material)
                : null;
        deck.generate(this);
    }

    private CampusFacade(CampusPlan plan, Survey page, Choice choice, Part room) {
        lookout = null;
        trim = null;
        this.choice = choice;
        this.plan = plan;
        this.page = page;
        this.room = room;
        if (choice.section == Section.GANTRY) {
            crane = new CampusGantry(room);
            bed = null;
            desk = null;
            shell = null;
            x = plan.west + room.x;
            z = plan.north + room.z;
            y = room.y + 1;
            height = 3;
            phases = 2;
            door = -1;
            Pos o = page.origin;
            frame = minX() >= o.x && maxX() < o.x + page.width
                && minZ() >= o.z
                && maxZ() < o.z + page.depth
                && room.y >= o.y
                && y + height <= o.y + page.height
                    ? PlatformDraft.local(page, minX() + 1 - o.x, y - o.y, minZ() + 1 - o.z, 1, 1)
                        .withFinish(choice.material)
                    : null;
            crane.generate(this);
            return;
        }
        crane = null;
        if (choice.garden()) {
            bed = new CampusBed(room);
            desk = null;
            shell = null;
            x = plan.west + room.x;
            z = plan.north + room.z;
            y = room.y + 1;
            height = choice.stairs() ? 3 : 2;
            phases = 2;
            door = room.depth / 2;
            Pos o = page.origin;
            frame = minX() >= o.x && maxX() < o.x + page.width
                && minZ() >= o.z
                && maxZ() < o.z + page.depth
                && room.y >= o.y
                && y + height < o.y + page.height
                    ? PlatformDraft.local(page, x + bed.left - o.x, y - o.y, z + bed.row - o.z, bed.span, 1)
                        .withFinish(choice.material)
                    : null;
            if (choice.landing()) bed.terrace.generate(this);
            else bed.generate(this);
            return;
        }
        bed = null;
        x = plan.west + CampusAvenue.insideX(room);
        if (choice.section == Section.DESK || choice.section == Section.DESKS || choice.section == Section.RACK) {
            y = room.y + 1;
            z = plan.north + room.z;
            height = Math.min(BAND, room.height - 1);
            phases = choice.section == Section.DESKS ? 1 : 2;
            door = CampusAvenue.opening(room) - room.z;
            shell = null;
            desk = new CampusDesk(plan, page, room, choice, points);
            frame = desk.frame;
            return;
        }
        desk = null;
        int band = choice.band();
        boolean roof = choice.section == Section.ROOF;
        y = roof ? room.y + room.height - 1 : room.y + 1 + choice.phase * band;
        z = plan.north + room.z;
        phases = roof ? 1 : Math.max(1, (room.height - 1 + band - 1) / band);
        height = Math.min(band, room.y + room.height - y);
        door = CampusAvenue.opening(room) - room.z;
        shell = choice.section == Section.FRONT ? null : new CampusShell(this);
        Pos o = page.origin;
        // Only use a local draft as a render origin. The strip may be longer than a 16-block platform.
        frame = room.height >= 3 && (shell == null || shell.available())
            && minX() > o.x
            && maxX() + 1 < o.x + page.width
            && z > o.z
            && z + room.depth < o.z + page.depth
            && y > o.y
            && y + height <= o.y + page.height
                ? PlatformDraft.local(page, x - o.x, y - o.y, z - o.z, 1, 1)
                    .withFinish(choice.material)
                : null;
        if (shell != null) {
            if (shell.available()) shell.generate();
            return;
        }
        // Build the lintel from its nearest jamb, after both uprights, even for a corner door.
        for (int k = y; k < y + height; k++) {
            for (int j = 0; j < room.depth; j++) if (!threshold(j)) add(j, k);
            if (door > 0) {
                add(door == 1 ? 1 : door - 1, k);
                add(door == 1 ? 0 : door, k);
            }
        }
    }

    int minZ() {
        if (crane != null) return z + crane.z(-1, -1);
        return z + (bed == null ? -1 : bed.firstRow(choice.landing()));
    }

    int maxZ() {
        if (crane != null) return z + crane.z(CampusGantry.SPAN, crane.length);
        return z + (bed == null ? room.depth : bed.lastRow(choice.landing()));
    }

    int minX() {
        if (lookout != null) return x - 1;
        if (crane != null) return x + crane.x(-1, -1);
        if (bed != null) return x + bed.west;
        if (desk != null) return desk.west;
        return shell == null ? x : shell.left;
    }

    int maxX() {
        if (lookout != null) return x + room.width;
        if (crane != null) return x + crane.x(CampusGantry.SPAN, crane.length);
        if (bed != null) return x + bed.east;
        if (desk != null) return desk.east;
        return shell == null && trim == null ? x : minX() + room.width - 1;
    }

    private boolean threshold(int j) {
        return j == door - 1 || j == door;
    }

    private void add(int j, int k) {
        Cell cell = target(j, k);
        if (cell != Cell.AIR) points.add(new Point(new Pos(plan.dimension, x, k, z + j), cell, Issue.FLOOR));
    }

    Cell target(int j, int k) {
        return front(
            room,
            j,
            k - room.y,
            choice.material.cell,
            room.roomData()
                .glass(panel(j, room.depth)));
    }

    // Use column centres also when the facade depth is not a multiple of four.
    static int panel(int j, int depth) {
        return (4 * j + 2) / depth;
    }

    static int edge(int panel, int depth) {
        return (panel * depth + 1) / 4;
    }

    static Cell front(Part room, int j, int rise, Cell material, boolean glazed) {
        int entryZ = CampusAvenue.opening(room) - room.z;
        if (rise <= 2 && (j == entryZ - 1 || j == entryZ)) return Cell.AIR;
        // A transverse entrance can overlap the corner of this wall. Leave its headroom clear too.
        Room entry = CampusAvenue.entrance(room);
        if (rise <= 2 && j <= 1 && !entry.alongX()) {
            int edge = room.bay.left + entry.access - 20;
            int column = CampusAvenue.insideX(room);
            if (column == edge || column == edge - 1) return Cell.AIR;
        }
        if (rise == room.height - 1 && (j == 1 || j == room.depth - 2)) return Cell.GLOW;
        if (j > 0 && j < room.depth - 1
            && rise < room.height - 1
            && rise >= (glazed ? 1 : Math.max(2, room.height * 2 / 5))) return Cell.GLASS;
        return material;
    }

    String sector(int worldZ) {
        return CampusPlan.label(plan.sector(x, worldZ));
    }

    int snapshot(Pos pos) {
        Pos o = page.origin;
        return page.code(pos.x - o.x, pos.y - o.y, pos.z - o.z);
    }

    Bill review(SiteReservations sites, ToIntFunction<Pos> read) {
        if (frame == null) return new Bill().fail(Issue.MARGIN, null);
        if (lookout != null) {
            if (sites == null || CampusLayout.excluded(room, plan, page, sites))
                return new Bill().fail(Issue.LOCK, null);
            for (int i = minX(); i <= maxX(); i++) for (int j = minZ(); j <= maxZ(); j++)
                if (sites.contains(plan.dimension, i, j)) return new Bill().fail(Issue.LOCK, null);
            return inspect(read, true);
        }
        if (sites == null || CampusLayout.hidden(room, plan, page, sites, crane))
            return new Bill().fail(Issue.LOCK, null);
        if (crane != null) {
            for (int i = minX(); i <= maxX(); i++) for (int j = minZ(); j <= maxZ(); j++)
                if (sites.contains(plan.dimension, i, j)) return new Bill().fail(Issue.LOCK, null);
            return inspect(read, true);
        }
        if (desk != null) return desk.review(this, sites, read);
        for (int i = minX() - 1; i <= maxX() + 1; i++) for (int j = minZ(); j <= maxZ(); j++) {
            if (sites.contains(plan.dimension, i, j)) return new Bill().fail(Issue.LOCK, null);
        }
        return inspect(read, true);
    }

    // Atomic final check, including both sides of the threshold and one full course below.
    // 3 x (20 + 2) x (5 + 1) <= 396 samples. Use the same pass for live client progress.
    Bill inspect(ToIntFunction<Pos> read, boolean compare) {
        Bill bill = new Bill();
        if (frame == null) return bill.fail(Issue.MARGIN, null);
        if (lookout != null) return lookout.inspect(this, read, compare);
        if (crane != null) return crane.inspect(this, read, compare);
        if (bed != null) return bed.inspect(this, read, compare);
        if (desk != null) return desk.inspect(this, read, compare);
        if (trim != null) return trim.inspect(this, read, compare);
        if (shell != null) return shell.inspect(read, compare);
        boolean[][] installed = new boolean[height][room.depth];
        for (int k = y - 1; k < y + height; k++)
            for (int j = -1; j <= room.depth; j++) for (int dx = -1; dx <= 1; dx++) {
                Pos pos = new Pos(plan.dimension, x + dx, k, z + j);
                int code = read.applyAsInt(pos);
                if (compare && code != snapshot(pos)) return bill.fail(Issue.RESCAN, null);
                Cell cell = Survey.type(code);
                if (CampusLayout.protectedCell(cell)) return bill.fail(Issue.LOCK, pos);
                if (j < 0 || j >= room.depth) continue;
                if (k == room.y) {
                    if ((dx == 0 || threshold(j)) && !CampusDeck.support(cell)) return bill.fail(Issue.SUPPORT, pos);
                    continue;
                }
                Cell expected = target(j, k);
                if (expected == Cell.AIR) {
                    if (cell != Cell.AIR) return bill.fail(Issue.HEIGHT, pos);
                } else if (dx == 0) {
                    if (k < y) {
                        if (cell != expected) return bill.fail(Issue.SUPPORT, pos);
                    } else if (cell == expected) installed[k - y][j] = true;
                    else if (cell != Cell.AIR) return bill.fail(Issue.FLOOR, pos);
                }
            }
        for (Point point : points) {
            if (installed[point.pos.y - y][point.pos.z - z]) bill.done++;
            else {
                bill.missing.add(point);
                if (point.target == Cell.GLASS) bill.glass++;
                if (point.target == Cell.GLOW) bill.lamps++;
            }
        }
        return bill;
    }
}
