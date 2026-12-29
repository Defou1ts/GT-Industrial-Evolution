package com.gtie.forge;

import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusTrim.Pass;
import com.gtie.forge.Survey.Cell;

/** Local visibility within an approved pair. The server and live obstruction checks always see both courses. */
final class CampusTrimScope {

    final CampusTrimPair pair;
    private int sector;
    private CampusFacade room;
    private int lights, blocks;

    CampusTrimScope(CampusTrimPair pair, int sector) {
        this.pair = pair;
        this.sector = sector;
        recount();
    }

    int sector() {
        return sector;
    }

    Part room() {
        return room == null ? null : room.room;
    }

    static boolean pending(CampusTrimPair pair, Bill full, int sector) {
        if (full == null || full.issue != Issue.CLEAR || sector < -1 || sector >= CampusPlan.COUNT) return false;
        for (Point p : full.missing) if (sector < 0 || sector == pair.sector(p)) return true;
        return false;
    }

    private boolean inSector(Point p) {
        return sector < 0 || sector == pair.sector(p);
    }

    private boolean inRoom(Point p) {
        return room == null || room == pair.owner(p);
    }

    private static boolean matches(Point p, Pass pass) {
        return pass == Pass.ALL || (pass == Pass.LIGHTS) == (p.target == Cell.GLOW);
    }

    // Visit only sectors with work in the active room and pass. Wrap through the full view.
    void nextSector(Bill full, Pass pass) {
        if (full.issue != Issue.CLEAR) return;
        int next = CampusPlan.COUNT;
        for (Point p : full.missing) {
            if (!matches(p, pass) || !inRoom(p)) continue;
            int index = pair.sector(p);
            if (index > sector && index < next) next = index;
        }
        sector = next == CampusPlan.COUNT ? -1 : next;
        recount();
    }

    void nextRoom(Bill full, Pass pass) {
        if (full.issue != Issue.CLEAR) return;
        boolean first = false, second = false;
        for (Point p : full.missing) {
            if (!matches(p, pass) || !inSector(p)) continue;
            if (pair.owner(p) == pair.first) first = true;
            else second = true;
        }
        if (room == null && first) room = pair.first;
        else if (room != pair.second && second) room = pair.second;
        else room = null;
        recount();
    }

    // Count targets, including already placed lamps, independently of the missing list.
    private int count(CampusFacade course, Pass pass) {
        if (room != null && room != course) return 0;
        int n = 0;
        for (Point p : course.points) if (inSector(p) && matches(p, pass)) n++;
        return n;
    }

    private int count(Pass pass) {
        return count(pair.first, pass) + count(pair.second, pass);
    }

    private void recount() {
        lights = count(Pass.LIGHTS);
        blocks = count(Pass.BLOCKS);
    }

    boolean mixed() {
        return lights > 0 && blocks > 0;
    }

    Bill visible(Bill full, Pass pass) {
        if (full.issue != Issue.CLEAR) return full;
        if (sector < 0 && room == null) return CampusTrim.visible(full, pass, pair.lamps, pair.total);
        Bill shown = new Bill();
        for (Point p : full.missing) {
            if (!inSector(p) || !inRoom(p) || !matches(p, pass)) continue;
            shown.missing.add(p);
            if (p.target == Cell.GLOW) shown.lamps++;
        }
        int total = pass == Pass.ALL ? lights + blocks : pass == Pass.LIGHTS ? lights : blocks;
        shown.done = total - shown.missing.size();
        return shown;
    }
}
