package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusFacade.Choice;
import com.gtie.forge.CampusFacade.Section;
import com.gtie.forge.CampusFlight.Bill;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Action;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.CampusSection.Walls;
import com.gtie.forge.PlatformDraft.Finish;
import com.gtie.forge.Survey.Cell;

public final class CampusPairTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, 8, 80, 8));
    private static final CampusFloors START = CampusFloors.EMPTY.edit(0, "Works", 80, 7)
        .style(3, CampusStyle.ATRIUM);
    private static final Survey PAGE = Survey.capture(new Pos(0, 6, 80, 6), new Pos(0, 9, 82, 9), p -> Cell.ACTIVE);

    private static CampusPair pair(boolean pinned) {
        Bay bay = CampusRooms.generated(START, 12)
            .trim(0, 6, false).bay.trim(1, 1, false).bay;
        if (pinned) bay = bay.edit(0, Action.PIN).bay;
        CampusLayout layout = new CampusLayout(PLAN, START.patch(12, bay), PAGE, SiteReservations.EMPTY);
        for (Part p : layout.parts)
            if (p.room() && p.bay != null && p.bay.id == 12 && p.slot == 0) return new CampusPair(layout, p);
        throw new AssertionError("missing room");
    }

    @Test
    public void combinedCountsSplitBetweenRoomsAndAcrossNegativeSeams() {
        CampusPair pair = pair(false);
        assertEquals(12, pair.other().bay.id);
        assertEquals(1, pair.other().slot);
        CampusPair.Schedule sheet = pair.schedule();
        assertSame(sheet, pair.schedule());
        assertSame(Finish.QUARTZ, sheet.first);
        assertSame(Finish.BRICK, sheet.second);
        assertEquals(16, sheet.rooms[0]);
        assertEquals(13, sheet.total[0]);
        assertEquals(3, sheet.total[2]);
        assertEquals(sheet.rooms[1], sheet.total[1]);
        assertEquals(27, PLAN.sector(-61, -1));
        assertEquals(36, PLAN.sector(-61, 0));
        assertEquals(
            10,
            Arrays.stream(sheet.byRoom[0][27])
                .sum());
        assertEquals(
            6,
            Arrays.stream(sheet.byRoom[0][36])
                .sum());
        assertTrue(sheet.byRoom[1][27][1] > 0);
        assertTrue(sheet.byRoom[1][28][1] > 0);
        assertEquals(27, sheet.step(-1, 1));
        assertEquals(28, sheet.step(27, 1));
        assertEquals(36, sheet.step(-1, -1));
        assertEquals(-1, sheet.step(36, 1));
        for (int item = 0; item < 3; item++) {
            int sum = 0;
            for (int s = 0; s < CampusPlan.COUNT; s++) {
                int both = sheet.byRoom[0][s][item] + sheet.byRoom[1][s][item];
                assertEquals(both, sheet.quantities[s][item]);
                sum += both;
            }
            assertEquals(sheet.total[item], sum);
        }
        assertTrue(pair.next());
        assertNotSame(sheet, pair.schedule());
        assertEquals(pair.anchor.level, pair.other().level);
        assertTrue(pair.other().bay.id != 12);
    }

    @Test
    public void pinnedDoorAndCheckedBillSurviveEveryWallAndView() {
        CampusPair pair = pair(true);
        Part a = pair.anchor, b = pair.other();
        assertTrue(
            a.roomData()
                .pinned());
        assertFalse(
            b.roomData()
                .pinned());
        assertEquals(36, pair.schedule().rooms[1]);
        CampusFloors floors = START.patch(12, a.bay);
        byte[] before = floors.encode();
        int x = PLAN.west + a.x, z = PLAN.north + a.z;
        Survey page = Survey.capture(
            new Pos(0, x - 1, 80, z - 1),
            new Pos(0, x + a.width, 87, z + a.depth),
            p -> p.y == 80 ? Cell.EARTH : Cell.AIR);
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(PLAN.store(data, PLAN.attach(page, "Works", floors)));
        CampusPlan saved = CampusPlan.read(data, null);
        CampusFacade wall = CampusFacade
            .select(saved, page, new Choice(12, 0, CampusTrim.ALL, Finish.QUARTZ, Section.TRIM));
        assertNotNull(wall);
        Bill original = wall.review(SiteReservations.EMPTY, wall::snapshot);
        assertEquals(Issue.CLEAR, original.issue);
        assertEquals(pair.schedule().rooms[0], original.missing.size());
        assertEquals(new DistrictTapScene(a, 0).inward, CampusPair.inward(a));
        int w = CampusSection.WIDTH, h = CampusSection.HEIGHT;
        int[] pixels = new int[w * h];
        float[] depth = new float[pixels.length];
        int[] last = new int[4];
        for (Walls walls : Walls.values()) {
            CampusSection view = new CampusSection(a, b, a, walls);
            assertNull(view.pick(w, 0));
            assertNull(view.pick(-1, 0));
            for (int heading = 0; heading < 4; heading++) {
                view.paint(pixels, depth, heading);
                int first = 0, second = 0;
                for (int i = 0; i < pixels.length; i++) {
                    Part p = view.pick(i % w, i / w);
                    if (p == a) first++;
                    if (p == b) second++;
                }
                assertTrue(first > 500 && second > 500);
                int hash = Arrays.hashCode(pixels);
                assertTrue(last[heading] != hash);
                last[heading] = hash;
            }
        }
        assertArrayEquals(before, floors.encode());
        assertArrayEquals(before, saved.floors.encode());
        Bill after = wall.review(SiteReservations.EMPTY, wall::snapshot);
        assertEquals(original.issue, after.issue);
        assertEquals(original.done, after.done);
        assertEquals(original.lamps, after.lamps);
        assertEquals(original.missing.size(), after.missing.size());
        for (int i = 0; i < original.missing.size(); i++) {
            assertEquals(original.missing.get(i).target, after.missing.get(i).target);
            assertEquals(original.missing.get(i).pos, after.missing.get(i).pos);
        }
    }

    @Test
    public void onlyVisibleRoomsAtThisLevelAreCandidates() {
        CampusLayout layout = new CampusLayout(PLAN, START.edit(1, "Roof", 90, 6), PAGE, SiteReservations.EMPTY);
        Part anchor = null;
        for (Part p : layout.parts) if (p.room() && p.bay != null && p.level == 0) {
            anchor = p;
            break;
        }
        assertNotNull(anchor);
        Part fixed = anchor;
        layout.parts.removeIf(p -> p != fixed && p.level == fixed.level && p.room());
        CampusPair pair = new CampusPair(layout, anchor);
        assertNull(pair.other());
        assertNull(pair.schedule());
        assertFalse(pair.next());
    }
}
