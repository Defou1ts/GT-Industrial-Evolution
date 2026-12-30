package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Kind;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusRooms.Bay;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class DistrictTest {

    private static final CampusPlan PLAN = CampusPlan.start(new Pos(0, -1, 70, -1));
    private static final CampusFloors D = CampusModelView
        .proposal(70, new String[] { "Shop", "Gallery", "Roof", "Dry", "Wet" });
    private static final Survey PAGE = Survey.capture(new Pos(0, -2, 70, -2), new Pos(0, 1, 72, 1), p -> Cell.ACTIVE);

    private CampusLayout layout(CampusFloors floors) {
        return new CampusLayout(PLAN, floors, PAGE, SiteReservations.EMPTY);
    }

    private String shape(CampusLayout layout, int district, int level) {
        StringBuilder s = new StringBuilder();
        for (Part p : layout.parts) if (p.district == district && p.level == level) {
            s.append(p.kind)
                .append(Arrays.toString(new int[] { p.x, p.z, p.width, p.depth, p.height, p.number }));
        }
        return s.toString();
    }

    @Test
    public void distinctParcelsAndLanesKeepEveryNeighbourAndUtilityFloor() {
        assertNull(D.style(4, CampusStyle.BOULEVARD));
        assertNull(D.style(-1, CampusStyle.ATRIUM));
        assertNull(D.style(9, CampusStyle.ORBITAL));
        assertNull(CampusFloors.EMPTY.style(0, CampusStyle.ATRIUM));
        for (int district = 0; district < 9; district++) if (district != 4) {
            for (CampusFloors start : new CampusFloors[] { D, D.swap(district) }) {
                CampusLayout base = layout(start);
                Set<String> distinct = new HashSet<>();
                for (CampusStyle style : CampusStyle.values()) {
                    CampusFloors changed = start.style(district, style);
                    CampusLayout preview = layout(changed);
                    CampusLayout partial = new CampusLayout(base, district, 0, style);
                    assertEquals(shape(preview, district, 0), shape(partial, district, 0));
                    assertTrue(partial.parts.size() <= 35);
                    assertTrue(base.canEdit(changed));
                    assertTrue(CampusLayout.allowed(PLAN, PAGE, SiteReservations.EMPTY, changed));
                    assertEquals(start.wings, changed.wings);
                    assertArrayEquals(
                        start.encode(),
                        changed.style(district, CampusStyle.HYBRID)
                            .encode());
                    assertTrue(distinct.add(shape(preview, district, 0)));
                    for (int n = 0; n < 9; n++) for (int level : base.order) {
                        if (n != district || level >= 3) assertEquals(shape(base, n, level), shape(preview, n, level));
                    }
                    for (Part a : preview.parts) if (a.district == district) {
                        assertEquals(district, CampusLayout.district(a.x, a.z));
                        assertEquals(district, CampusLayout.district(a.x + a.width - 1, a.z + a.depth - 1));
                        if (a.room()) assertTrue(a.bay.valid(changed));
                        boolean connected = false;
                        for (Part b : preview.parts) if (b.district == district && a.level == b.level && a != b) {
                            assertFalse(
                                style + " " + district + " " + a.kind + " vs " + b.kind,
                                a.meets(b.x, b.z, b.width, b.depth));
                            if (b.kind == Kind.WAY && b.meets(a.x - 1, a.z - 1, a.width + 2, a.depth + 2))
                                connected = true;
                        }
                        if (a.kind == Kind.WALK) assertTrue(connected);
                    }
                }
            }
        }
    }

    @Test
    public void approachesInOtherDistrictsDoNotBecomeAtriumGalleries() {
        CampusAvenue original = new CampusAvenue(layout(D));
        CampusAvenue avenue = new CampusAvenue(layout(D.style(1, CampusStyle.BOULEVARD)));
        assertEquals(original.features.size(), avenue.features.size());
        for (Part p : avenue.features) if (p.kind == Kind.WALK) assertEquals(4, p.district);
    }

    @Test
    public void streetSupportsAvoidDoorsAndCrossingsOnBothStreetWidths() {
        for (int district : new int[] { 0, 1 }) for (CampusStyle style : CampusStyle.values()) {
            if (style == CampusStyle.HYBRID) continue;
            DistrictScene scene = new DistrictScene(layout(D.style(district, style)), district, 0);
            scene.detail();
            int posts = 0;
            for (GalleryScene.Box b : scene.boxes) {
                if (b.color != GalleryScene.IVORY || b.y0 != 0 || b.x1 - b.x0 != .5 || b.z1 - b.z0 != .5) continue;
                posts++;
                for (Part part : scene.parts)
                    assertFalse(part.meets(scene.left + (int) b.x0, scene.north + (int) b.z0, 1, 1));
            }
            assertTrue(posts >= 8);
        }
    }

    @Test
    public void focusPreviewUsesTheSameMetricsAndDifferentPlayerHeightScenes() {
        Set<Integer> views = new HashSet<>();
        for (CampusStyle style : CampusStyle.values()) {
            CampusLayout campus = layout(D.style(0, style));
            DistrictScene ground = new DistrictScene(campus, 0, 0);
            DistrictScene gallery = new DistrictScene(campus, 0, 1);
            if (style == CampusStyle.BOULEVARD) assertEquals(10, ground.count);
            if (style == CampusStyle.TERRACES) assertTrue(gallery.area < ground.area);
            if (style != CampusStyle.HYBRID) assertEquals(ground.count, ground.approaches);
            ground.detail();
            int count = ground.boxes.size();
            ground.detail();
            assertEquals(count, ground.boxes.size());
            assertTrue(count < 1000);
            for (GalleryScene.Box b : ground.boxes) {
                assertTrue(b.x0 >= 0 && b.z0 >= 0 && b.x1 <= 48 && b.z1 <= 48 && b.y1 <= ground.height);
            }
            int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
            GalleryRenderer renderer = new GalleryRenderer(ground);
            renderer.paint(pixels, 24.5, 46.5, CampusWalk.NORTH);
            assertTrue(views.add(Arrays.hashCode(pixels)));
            for (int i = 0; i < 4; i++) renderer.paint(pixels, 24.5, 24.5, i);
        }
    }

    @Test
    public void pinnedShopAndSavedSeedSurviveMixedStylesAndStaleSaves() {
        Bay pinned = CampusRooms.layout(D, 0)
            .edit(0, CampusRooms.Action.PIN).bay;
        CampusFloors old = D.patch(0, pinned)
            .swap(8);
        CampusFloors next = old.style(0, CampusStyle.BOULEVARD)
            .style(5, CampusStyle.TERRACES)
            .style(2, CampusStyle.ATRIUM)
            .style(8, CampusStyle.ORBITAL);
        assertSame(pinned, CampusRooms.layout(next, 0));
        assertTrue(CampusLayout.allowed(PLAN, PAGE, SiteReservations.EMPTY, next));
        NBTTagCompound data = new NBTTagCompound();
        CampusPlan saved = PLAN.attach(PAGE, "Works", old);
        assertTrue(PLAN.store(data, saved));
        assertEquals(0, CampusPlan.read(data, null).floors.styles);
        assertEquals(3, next.encode().length - old.encode().length);
        CampusPlan update = saved.attach(PAGE, "Works", next);
        assertTrue(saved.store(data, update));
        assertFalse(saved.store(data, update));
        CampusPlan reopened = CampusPlan.read(data, null);
        assertTrue(reopened.current(data));
        assertTrue(pinned.same(CampusRooms.layout(reopened.floors, 0)));
        assertEquals(old.wings, reopened.floors.wings);
        assertArrayEquals(next.encode(), reopened.floors.encode());
        for (int i = 0; i < 9; i++) assertEquals(shape(layout(next), i, 0), shape(layout(reopened.floors), i, 0));
        CampusFloors edited = reopened.floors.edit(1, "Lab", 82, 7)
            .place(5, 1);
        assertEquals(next.styles, edited.styles);
        assertEquals(CampusStyle.TERRACES, edited.style(5));
        assertEquals(CampusStyle.ORBITAL, edited.style(8));
        assertTrue(
            edited.rooms.find(0)
                .pinned());
    }

    @Test
    public void deniedSeamAndSiteAreNotFreeSpace() {
        CampusPlan saved = PLAN.attach(PAGE, "Works", D);
        Survey local = Survey.capture(
            new Pos(0, PLAN.west, 70, PLAN.north),
            new Pos(0, PLAN.west + 3, 70, PLAN.north + 3),
            p -> Cell.AIR);
        SiteReservations locks = SiteReservations.EMPTY.with(PlatformDraft.local(local, 0, 0, 0, 4, 4), false);
        for (Cell obstacle : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.IDLE, Cell.CABLE }) {
            Pos p = new Pos(0, PLAN.west + 95, 70, PLAN.north + 4);
            Survey seam = Survey.capture(p, p, cell -> obstacle);
            CampusLayout campus = new CampusLayout(saved, D, seam, locks);
            for (int i = 0; i < 4; i++) {
                CampusFloors proposal = D.style(i, CampusStyle.BOULEVARD);
                assertEquals(i == 3, CampusLayout.allowed(saved, seam, locks, proposal));
                assertEquals(i == 3, campus.canEdit(proposal));
            }
        }
    }

    @Test
    public void comparisonHasThreeUniqueChoicesAndNeverTouchesTheDraft() {
        CampusCamera camera = new CampusCamera(layout(D), 70, 0);
        DistrictView view = new DistrictView();
        assertFalse(view.show(camera, 4));
        assertTrue(view.show(camera, 0));
        assertTrue(view.compare());
        Set<Integer> triples = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            int mask = 0;
            for (int j = 0; j < 3; j++) {
                DistrictScene option = view.option(j);
                mask |= 1 << option.style.code;
                assertEquals(0, option.level);
                assertEquals(0, option.district);
                assertEquals(0, option.layout.floors.wings);
            }
            assertEquals(3, Integer.bitCount(mask));
            triples.add(mask);
            assertTrue(view.cycle((i * 2) % 3));
        }
        assertEquals(10, triples.size());
        assertSame(D, camera.layout.floors);
        assertTrue(view.close());
        assertNull(view.option(0));
        assertFalse(view.open());
    }

    @Test
    public void presetKeepsManualChoicesAcrossEqualBaseAndResetsOneAtATime() {
        CampusFloors old = D.style(0, CampusStyle.BOULEVARD)
            .style(1, CampusStyle.TERRACES)
            .swap(0);
        Bay pinned = CampusRooms.layout(old, 0)
            .edit(0, CampusRooms.Action.PIN).bay;
        old = old.patch(0, pinned);
        CampusFloors mixed = CampusFloors.decode(old.encode());
        assertEquals(3, mixed.overrides);
        assertEquals(26, mixed.styles);
        assertArrayEquals(old.encode(), mixed.encode());
        CampusFloors equal = mixed.preset(CampusStyle.BOULEVARD, 0);
        CampusFloors next = CampusFloors.decode(equal.encode())
            .preset(CampusStyle.ATRIUM, 0);
        assertEquals(CampusStyle.BOULEVARD, next.style(0));
        assertEquals(CampusStyle.TERRACES, next.style(1));
        assertEquals(CampusStyle.ATRIUM, next.style(3));
        assertEquals(1, next.wings);
        assertTrue(pinned.same(CampusRooms.layout(next, 0)));
        assertArrayEquals(
            old.encode(),
            next.preset(CampusStyle.HYBRID, 0)
                .encode());
        CampusFloors reset = equal.style(0, equal.base);
        assertFalse(reset.sameDesign(equal));
        assertEquals(0, reset.changedWings(equal));
        assertEquals(
            CampusStyle.ATRIUM,
            reset.preset(CampusStyle.ATRIUM, 0)
                .style(0));
        assertEquals(2, reset.overrides);
        CampusFloors manualD = next.style(8, CampusStyle.HYBRID)
            .preset(CampusStyle.HYBRID, 0);
        assertEquals(
            CampusStyle.HYBRID,
            CampusFloors.decode(manualD.encode())
                .preset(CampusStyle.ORBITAL, 0)
                .style(8));
        DistrictView view = new DistrictView();
        assertTrue(view.show(new CampusCamera(layout(equal), 70, 0), 0));
        assertTrue(view.follow());
        assertTrue(
            view.selection()
                .sameDesign(reset));
        assertTrue(view.close());
        assertFalse(view.follow());
    }

    @Test
    public void wiringCountsSharedShelvesOnceAndKeepsTheSameFourShafts() {
        CampusLayout source = layout(D);
        byte[] before = source.floors.encode();
        Set<Integer> choices = new HashSet<>();
        for (CampusStyle style : CampusStyle.values()) {
            CampusLayout draft = new CampusLayout(source, 4, 0, style);
            DistrictScene scene = new DistrictScene(draft, 4, 0);
            DistrictScene full = new DistrictScene(source.expand(draft.floors), 4, 0);
            for (boolean zFirst : new boolean[] { false, true }) {
                DistrictWiring wire = scene.wiring(zFirst);
                assertSame(wire, scene.wiring(zFirst));
                assertEquals(full.wiring(zFirst).path, wire.path);
                assertEquals(4, wire.sources.cardinality());
                assertEquals(64, wire.y);
                assertEquals(wire.unseen, wire.path);
                assertEquals(scene.count, wire.outlets.cardinality());
                assertTrue(wire.isolated.isEmpty());
                assertTrue(wire.longest > 0);
                java.util.BitSet expected = new java.util.BitSet();
                int sum = 0;
                for (Part part : scene.parts) if (part.room() && part.bay != null) {
                    int x = part.centerX() < 72 ? 49 : 94, z = part.centerZ() < 72 ? 53 : 89;
                    assertTrue(wire.sources.get(z * 144 + x));
                    while (true) {
                        expected.set(z * 144 + x);
                        sum++;
                        if (x == part.centerX() && z == part.centerZ()) break;
                        if (x != part.centerX() && (!zFirst || z == part.centerZ()))
                            x += Integer.signum(part.centerX() - x);
                        else z += Integer.signum(part.centerZ() - z);
                    }
                }
                assertEquals(expected, wire.path);
                assertTrue(sum > expected.cardinality());
                if (!zFirst) choices.add(expected.cardinality());
            }
        }
        assertTrue(choices.size() >= 2);
        assertArrayEquals(before, source.floors.encode());
    }

    @Test
    public void trayReserveReroutesOnlyAffectedRunsAndNeverEditsTheCampus() {
        CampusLayout source = layout(D);
        byte[] before = source.floors.encode();
        DistrictScene scene = new DistrictScene(new CampusLayout(source, 4, 0, CampusStyle.ATRIUM), 4, 0);
        for (boolean zFirst : new boolean[] { false, true }) {
            DistrictWiring direct = scene.wiring(zFirst);
            java.util.BitSet original = (java.util.BitSet) direct.path.clone();
            assertTrue(
                direct.intersections(-1)
                    .isEmpty());
            for (int sector = 0; sector < 81; sector++) {
                java.util.BitSet hits = direct.intersections(sector);
                DistrictWiring alternate = direct.bypass(scene, sector);
                assertTrue(alternate.blocked.isEmpty());
                assertTrue(
                    alternate.intersections(sector)
                        .isEmpty());
                assertTrue(alternate.strokes.size() <= scene.count * 12);
                assertEquals(scene.count, alternate.outlets.cardinality() + alternate.isolated.cardinality());
                assertEquals(alternate.path, alternate.unseen);
                if (hits.isEmpty()) assertEquals(original, alternate.path);
                if (sector == 30) assertFalse(alternate.isolated.isEmpty());
                if (!zFirst && sector == 28) {
                    assertFalse(hits.isEmpty());
                    assertEquals(direct.outlets, alternate.outlets);
                    assertFalse(alternate.path.equals(original));
                    int i = hits.nextSetBit(0);
                    assertEquals(-64, PLAN.west + i % 144);
                    assertEquals(-27, PLAN.north + i / 144);
                    assertEquals(alternate.path, direct.bypass(scene, sector).path);
                }
                for (int i = original.nextSetBit(0); i >= 0; i = original.nextSetBit(i + 1)) {
                    if (i / 144 >= 72 && i % 144 >= 72 && sector % 9 < 4 && sector / 9 < 4)
                        assertTrue(alternate.path.get(i));
                }
                assertEquals(original, direct.path);
            }
        }
        assertArrayEquals(before, source.floors.encode());
    }

    @Test
    public void selectAnyRoomAndTraceItsActualBypassWithoutCountingTheElbowTwice() {
        CampusLayout source = layout(D);
        byte[] before = source.floors.encode();
        for (CampusStyle style : CampusStyle.values()) {
            DistrictScene scene = new DistrictScene(new CampusLayout(source, 4, 0, style), 4, 0);
            for (boolean zFirst : new boolean[] { false, true }) {
                DistrictWiring direct = scene.wiring(zFirst);
                DistrictWiring detour = direct.bypass(scene, 28);
                DistrictInspection inspection = new DistrictInspection(scene, detour, 28);
                assertEquals(scene.count, detour.taps.size());
                assertFalse(inspection.pick(-1, 0));
                assertFalse(inspection.pick(144, 1));
                Set<Integer> visited = new HashSet<>();
                for (int i = 0; i < scene.count; i++) {
                    assertTrue(visited.add(inspection.current().tap));
                    inspection.nextRoom();
                }
                java.util.BitSet union = new java.util.BitSet(), common = new java.util.BitSet();
                for (DistrictWiring.Tap tap : detour.taps) {
                    assertTrue(inspection.pick(tap.room.centerX(), tap.room.centerZ()));
                    assertSame(tap, inspection.current());
                    DistrictWiring.Trace trace = inspection.path();
                    if (tap.reason != null) {
                        assertNull(trace);
                        continue;
                    }
                    assertSame(trace, inspection.path());
                    assertTrue(trace.cells.get(tap.source));
                    assertTrue(trace.cells.get(tap.tap));
                    assertEquals(trace.cells.cardinality(), trace.unseen);
                    assertTrue(trace.cells.cardinality() <= 288);
                    java.util.BitSet overlap = (java.util.BitSet) trace.cells.clone();
                    overlap.and(union);
                    common.or(overlap);
                    union.or(trace.cells);
                    assertTrue(inspection.release());
                    assertEquals(direct.trace(tap.room).cells, inspection.path().cells);
                    assertTrue(inspection.release());
                    assertEquals(trace.cells, inspection.path().cells);
                }
                DistrictWiring other = scene.wiring(!zFirst)
                    .bypass(scene, 28);
                assertFalse(inspection.changeBend(null));
                assertFalse(inspection.changeBend(detour));
                assertTrue(inspection.release());
                DistrictWiring released = inspection.route();
                DistrictWiring.Tap selected = inspection.current();
                assertTrue(inspection.changeBend(other));
                assertSame(selected.room, inspection.current().room);
                assertSame(scene.wiring(!zFirst), inspection.route());
                assertEquals(
                    inspection.route()
                        .trace(selected.room).cells,
                    inspection.path().cells);
                assertTrue(inspection.changeBend(detour));
                assertSame(released, inspection.route());
                assertTrue(inspection.release());
                assertSame(detour, inspection.route());
                assertSame(selected, inspection.current());
                assertEquals(detour.path, union);
                assertFalse(common.isEmpty());
                for (DistrictWiring.Tap tap : detour.taps) {
                    if (tap.reason != null) continue;
                    DistrictWiring.Trace trace = detour.trace(tap.room);
                    java.util.BitSet shared = (java.util.BitSet) trace.cells.clone();
                    shared.and(common);
                    assertEquals(shared, trace.shared);
                }
                assertTrue(inspection.switchView());
                assertFalse(inspection.pick(50, 50));
            }
        }
        assertArrayEquals(before, source.floors.encode());
    }

    @Test
    public void compareExcludedOutletsWithReleaseAndInspectEachRoomWithoutRewritingThePreview() {
        DistrictScene scene = new DistrictScene(new CampusLayout(layout(D), 4, 0, CampusStyle.ORBITAL), 4, 0);
        byte[] saved = scene.layout.floors.encode();
        for (boolean zFirst : new boolean[] { false, true }) {
            DistrictWiring direct = scene.wiring(zFirst);
            for (int reserve : new int[] { 28, 30 }) {
                DistrictWiring changed = direct.bypass(scene, reserve);
                assertFalse(changed.losses.isEmpty());
                assertEquals(changed.isolated.cardinality(), changed.losses.size());
                DistrictInspection inspection = new DistrictInspection(scene, changed, reserve);
                Set<Integer> seen = new HashSet<>();
                DistrictWiring.Tap first = inspection.current();
                for (int i = 0; i < changed.losses.size(); i++) {
                    DistrictWiring.Tap loss = inspection.current();
                    assertTrue(seen.add(loss.tap));
                    assertTrue(changed.isolated.get(loss.tap));
                    assertEquals(loss.tap, loss.room.centerZ() * 144 + loss.room.centerX());
                    assertTrue(scene.parts.contains(loss.room));
                    assertEquals(30, loss.shaftSector);
                    assertTrue(direct.sources.get(loss.source));
                    assertEquals(reserve == 28 ? "heldTap" : "heldRiser", loss.reason);
                    assertNull(inspection.path());
                    inspection.release();
                    assertSame(direct, inspection.route());
                    assertTrue(inspection.route().outlets.get(loss.tap));
                    assertTrue(inspection.path().cells.get(loss.tap));
                    assertTrue(inspection.path().cells.get(loss.source));
                    inspection.release();
                    assertSame(changed, inspection.route());
                    inspection.advance();
                }
                assertSame(first, inspection.current());
                assertFalse(inspection.turn());
                assertTrue(inspection.switchView());
                assertTrue(inspection.turn());
                assertTrue(inspection.switchView());
            }
        }
        assertArrayEquals(saved, scene.layout.floors.encode());
    }

    @Test
    public void locateSharedCellsCompareUsersAndVisitTheirRoomsWithoutChangingTheTable() {
        CampusLayout source = layout(D);
        byte[] saved = source.floors.encode();
        boolean sawEmpty = false, sawChange = false;
        for (CampusStyle style : CampusStyle.values()) {
            DistrictScene scene = new DistrictScene(new CampusLayout(source, 4, 0, style), 4, 0);
            DistrictWiring first = scene.wiring(false)
                .bypass(scene, 28);
            DistrictWiring second = scene.wiring(true)
                .bypass(scene, 28);
            DistrictInspection card = new DistrictInspection(scene, first, 28);
            if (!first.losses.isEmpty()) {
                assertFalse(card.inspectShared());
                assertTrue(card.release());
            }
            DistrictWiring.Tap anchor = card.current();
            DistrictWiring route = card.route();
            assertTrue(card.inspectShared());
            DistrictTrayPoint busiest = card.point;
            assertTrue(busiest.rooms.size() >= 2);
            assertFalse(card.pick(-1, 0));
            assertFalse(card.pick(0, 0));
            assertSame(busiest, card.point);
            assertFalse(card.release());
            Set<Integer> visit = new HashSet<>();
            java.util.BitSet cells = card.path().shared;
            for (int i = 0; i < cells.cardinality(); i++) {
                int cell = card.point.cell;
                assertTrue(cells.get(cell));
                assertTrue(visit.add(cell));
                assertTrue(card.pick(cell % 144, cell / 144));
                assertEquals(cell, card.point.cell);
                Set<Part> users = new HashSet<>();
                for (DistrictWiring.Tap t : route.taps)
                    if (t.reason == null && route.trace(t.room).cells.get(cell)) users.add(t.room);
                assertEquals(users.size(), card.point.rooms.size());
                assertTrue(users.size() <= busiest.rooms.size());
                for (DistrictWiring.Tap tap : card.point.rooms) assertTrue(users.remove(tap.room));
                assertTrue(users.isEmpty());
                assertTrue(card.changeBend(second));
                assertEquals(cell, card.point.cell);
                assertTrue(card.point.compared);
                if (card.point.rooms.isEmpty()) {
                    sawEmpty = true;
                    assertFalse(card.switchView());
                    assertFalse(card.follow());
                    assertFalse(card.cycleUser());
                }
                int joined = card.point.joined.size(), left = card.point.departed.size();
                if (left + joined > 0) sawChange = true;
                assertTrue(card.changeBend(first));
                assertEquals(joined, card.point.departed.size());
                assertEquals(left, card.point.joined.size());
                assertTrue(card.nextPoint());
            }
            assertEquals(busiest.cell, card.point.cell);
            assertSame(anchor, card.current());
            assertFalse(card.toggleInterior());
            assertTrue(card.switchView());
            boolean entry = card.entry;
            assertTrue(card.toggleInterior());
            assertFalse(card.furnished);
            assertEquals(entry, card.entry);
            assertTrue(card.toggleInterior());
            assertTrue(card.furnished);
            assertFalse(card.changeBend(second));
            Set<Part> visited = new HashSet<>();
            for (int i = 0; i < card.point.rooms.size(); i++) {
                assertTrue(visited.add(card.visibleRoom().room));
                assertEquals(card.canEnter(), card.entry);
                assertTrue(card.cycleUser());
            }
            assertTrue(card.switchView());
            assertTrue(card.step());
            assertNull(card.point);
            assertSame(anchor, card.current());
            assertTrue(card.inspectShared());
            assertTrue(card.cycleUser());
            Part chosen = card.visibleRoom().room;
            assertTrue(card.switchView());
            assertTrue(card.follow());
            assertFalse(card.eyes);
            assertNull(card.point);
            assertSame(chosen, card.current().room);
            assertTrue(card.path().cells.get(busiest.cell));
        }
        assertTrue(sawChange);
        assertTrue(sawEmpty);
        assertArrayEquals(saved, source.floors.encode());
    }

    @Test
    public void enterOnlyThroughThePlannedTwoCellOpeningFacingIntoTheSameRoom() {
        Set<Integer> directions = new HashSet<>();
        int closed = 0;
        for (CampusStyle style : CampusStyle.values()) {
            DistrictScene scene = new DistrictScene(new CampusLayout(layout(D), 4, 0, style), 4, 0);
            for (DistrictWiring.Tap tap : scene.wiring(false).taps) {
                Part part = tap.room;
                CampusRooms.Room door = CampusAvenue.entrance(part);
                DistrictTapScene room = new DistrictTapScene(part, true);
                DistrictTapScene bare = new DistrictTapScene(part, true, false);
                assertEquals(bare.inward, room.inward);
                int extra = room.boxes.size() - bare.boxes.size();
                assertTrue(extra > 0 && extra < 128);
                for (GalleryScene.Box b : room.boxes.subList(bare.boxes.size(), room.boxes.size())) {
                    assertTrue(b.x0 >= 0 && b.z0 >= 0 && b.x1 <= part.width && b.z1 <= part.depth);
                    assertTrue(b.x1 > b.x0 && b.y1 > b.y0 && b.z1 > b.z0);
                    if (b.y0 < 2.3)
                        assertTrue(b.x1 <= .51 || b.x0 >= part.width - .51 || b.z1 <= .51 || b.z0 >= part.depth - .51);
                }
                if (!door.pinned()) {
                    assertEquals(-1, room.inward);
                    closed++;
                    continue;
                }
                assertTrue(room.inward >= 0);
                directions.add(room.inward);
                assertEquals(door.alongX(), room.alongX);
                assertTrue(room.doorX >= 0 && room.doorX + (room.alongX ? 0 : 1) < part.width);
                assertTrue(room.doorZ >= 0 && room.doorZ + (room.alongX ? 1 : 0) < part.depth);
                int threshold = room.alongX ? part.bay.north + door.access - part.z
                    : part.bay.left + door.access - 20 - part.x;
                assertEquals(threshold, room.alongX ? room.entryZ() : room.entryX(), 0);
                if (room.alongX) assertEquals(room.doorX == 0 ? CampusWalk.EAST : CampusWalk.WEST, room.inward);
                else assertEquals(room.doorZ == 0 ? CampusWalk.SOUTH : CampusWalk.NORTH, room.inward);
                for (GalleryScene.Box box : room.boxes) {
                    if (box.y1 <= .01 || box.y0 >= 1.8) continue;
                    assertFalse(
                        box.x0 < room.entryX() + .3 && box.x1 > room.entryX() - .3
                            && box.z0 < room.entryZ() + .3
                            && box.z1 > room.entryZ() - .3);
                }
            }
        }
        assertTrue(closed > 0);
        assertEquals(4, directions.size());
    }

    @Test
    public void lostOutletEyeViewIsBoundedAndUsesTheSameRoomCenterInAllHeadings() {
        DistrictScene scene = new DistrictScene(new CampusLayout(layout(D), 4, 0, CampusStyle.ORBITAL), 4, 0);
        Part room = scene.wiring(false)
            .bypass(scene, 28).losses.get(0).room;
        int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
        Set<Integer> views = new HashSet<>();
        for (boolean connected : new boolean[] { false, true }) {
            DistrictTapScene tap = new DistrictTapScene(room, connected);
            assertTrue(tap.boxes.size() < 512);
            for (GalleryScene.Box b : tap.boxes) {
                assertTrue(b.x0 >= 0 && b.z0 >= 0 && b.x1 <= room.width && b.z1 <= room.depth);
                assertTrue(b.x0 < b.x1 && b.z0 < b.z1 && b.y0 < b.y1);
            }
            GalleryRenderer renderer = new GalleryRenderer(tap);
            for (int i = 0; i < 4; i++) {
                assertTrue(tap.eyeX(i) > 0 && tap.eyeX(i) < room.width);
                assertTrue(tap.eyeZ(i) > 0 && tap.eyeZ(i) < room.depth);
                renderer.paint(pixels, tap.eyeX(i), tap.eyeZ(i), i);
                assertTrue(views.add(Arrays.hashCode(pixels)));
            }
        }
        assertTrue(scene.boxes.isEmpty());
    }

    @Test
    public void trayDetourRespectsTheSurveyAndDoesNotCountAnIsolatedShaftAsSavings() {
        for (Cell value : new Cell[] { Cell.PRIVATE, Cell.BLOCK, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.CABLE }) {
            Pos pos = new Pos(0, PLAN.west + 26, 64, PLAN.north + 53);
            Survey page = Survey.capture(pos, pos, point -> value);
            DistrictScene scene = new DistrictScene(new CampusLayout(PLAN, D, page, SiteReservations.EMPTY), 4, 0);
            DistrictWiring direct = scene.wiring(false);
            assertTrue(direct.blocked.get(53 * 144 + 26));
            DistrictWiring alternate = direct.bypass(scene, -1);
            assertFalse(alternate.path.intersects(direct.blocked));
            assertTrue(alternate.blocked.isEmpty());
            assertEquals(direct.outlets, alternate.outlets);
            assertEquals(alternate.path, alternate.unseen);
        }
        Pos source = new Pos(0, PLAN.west + 49, 64, PLAN.north + 53);
        Survey page = Survey.capture(source, source, point -> Cell.BLOCK);
        DistrictScene scene = new DistrictScene(new CampusLayout(PLAN, D, page, SiteReservations.EMPTY), 4, 0);
        DistrictWiring alternate = scene.wiring(false)
            .bypass(scene, -1);
        assertFalse(alternate.isolated.isEmpty());
        assertFalse(alternate.path.get(53 * 144 + 49));
        DistrictWiring held = scene.wiring(false)
            .bypass(scene, 30);
        DistrictInspection inspection = new DistrictInspection(scene, held, 30);
        assertTrue(inspection.release());
        assertEquals(alternate.isolated, inspection.route().isolated);
        assertEquals("noRiser", inspection.route().losses.get(0).reason);
        assertFalse(inspection.route().outlets.get(inspection.current().tap));
    }

    @Test
    public void wiringReportsBlockedTraysWithoutGuessingMissingShaftsOrCells() {
        Pos source = new Pos(0, PLAN.west + 49, 64, PLAN.north + 53);
        for (Cell value : new Cell[] { Cell.AIR, Cell.BLOCK, Cell.PRIVATE, Cell.UNKNOWN, Cell.ACTIVE }) {
            Survey page = Survey.capture(source, source, pos -> value);
            DistrictWiring wire = new DistrictScene(new CampusLayout(PLAN, D, page, SiteReservations.EMPTY), 4, 0)
                .wiring(false);
            if (value == Cell.AIR || value == Cell.BLOCK) {
                assertEquals(wire.path.cardinality() - 1, wire.unseen.cardinality());
                assertEquals(value == Cell.AIR ? 0 : 1, wire.blocked.cardinality());
                assertEquals(value == Cell.BLOCK, wire.conflicts.get(30));
            } else {
                assertEquals(3, wire.sources.cardinality());
                assertFalse(wire.isolated.isEmpty());
                assertEquals(-1, wire.losses.get(0).source);
                assertEquals("noRiser", wire.losses.get(0).reason);
                assertEquals(wire.unseen, wire.path);
            }
        }
        CampusFloors low = CampusFloors.EMPTY.edit(0, "Low", 4, 5);
        DistrictWiring absent = new DistrictScene(layout(low), 4, 0).wiring(false);
        assertTrue(absent.path.isEmpty());
        assertFalse(absent.isolated.isEmpty());
    }

    @Test
    public void threeE6WalksMatchFullGalleryAndDoNotHideBlockedOrLowPaths() {
        CampusFloors floors = CampusFloors.EMPTY.edit(0, "Ground", 70, 5)
            .edit(1, "Upper", 75, 5);
        Pos away = new Pos(0, PLAN.west + 2, 71, PLAN.north + 2);
        Survey page = Survey.capture(away, away, p -> Cell.AIR);
        CampusLayout source = new CampusLayout(PLAN, floors, page, SiteReservations.EMPTY);
        Set<Integer> lengths = new HashSet<>();
        for (CampusStyle style : CampusStyle.values()) {
            CampusLayout draft = new CampusLayout(source, 4, 0, style);
            DistrictScene scene = new DistrictScene(draft, 4, 0);
            CampusWalk full = new CampusWalk(source.expand(draft.floors), 0, false);
            assertSame(scene.walk(false), scene.walk(false));
            assertEquals(full.direct.end(), scene.walk(false).distance);
            assertEquals(full.detour.end(), scene.walk(true).distance);
            assertEquals(full.direct.path.size(), scene.walk(false).unseen);
            assertEquals(-1, scene.walk(true).sector);
            lengths.add(scene.walk(false).distance);
        }
        assertTrue(lengths.size() >= 2);
        Pos stop = new Pos(0, PLAN.west + 65, 71, PLAN.north + 85);
        CampusLayout blocked = new CampusLayout(
            PLAN,
            floors,
            Survey.capture(stop, stop, p -> Cell.GLASS),
            SiteReservations.EMPTY);
        DistrictScene seen = new DistrictScene(blocked, 4, 0);
        assertEquals(-1, seen.walk(false).distance);
        assertEquals("E6", CampusPlan.label(seen.walk(false).sector));
        assertTrue(seen.walk(true).distance > 0);
        CampusLayout low = new CampusLayout(PLAN, floors.edit(0, "Ground", 70, 2), page, SiteReservations.EMPTY);
        DistrictScene narrow = new DistrictScene(new CampusLayout(low, 4, 0, CampusStyle.BOULEVARD), 4, 0);
        assertEquals(0, narrow.walk(false).stop);
        assertEquals(-1, narrow.walk(true).distance);
    }

    @Test
    public void pavingComparesUniqueSquaresOnOneLevelOfEachDraft() {
        CampusLayout source = layout(D.style(0, CampusStyle.BOULEVARD));
        byte[] original = source.floors.encode();
        DistrictView view = new DistrictView();
        assertTrue(view.showCampus(new CampusCamera(source, 70, 40)));
        assertTrue(view.compare());
        Set<Integer> sizes = new HashSet<>();
        for (int i = 0; i < 5; i++) {
            DistrictScene scene = view.option(0);
            DistrictScene.Footprint bill = scene.footprint();
            assertSame(bill, scene.footprint());
            Set<Integer> all = new HashSet<>();
            for (Part p : scene.parts) {
                if (p.kind != Kind.WAY && p.kind != Kind.WALK && p.kind != Kind.ACCESS && !(p.room() && p.bay != null))
                    continue;
                for (int z = p.z; z < p.z + p.depth; z++)
                    for (int x = p.x; x < p.x + p.width; x++) all.add(144 * z + x);
            }
            assertEquals(all.size(), bill.total);
            assertEquals(scene.area, bill.rooms);
            assertTrue(bill.rooms < bill.total);
            assertEquals(bill.total, bill.unseen());
            sizes.add(bill.total);
            assertTrue(view.cycle(0));
        }
        assertTrue(sizes.size() >= 2);
        assertArrayEquals(original, source.floors.encode());
    }

    @Test
    public void pavingOnlySamplesTheVisibleLocalFloorAndSkipsProtectedStrips() {
        int x = PLAN.west + 22, z = PLAN.north + 23;
        Cell[] cells = { Cell.PAVING, Cell.EARTH, Cell.AIR, Cell.GLASS, Cell.AIR };
        Survey page = Survey.capture(new Pos(0, x, 70, z), new Pos(0, x + 4, 70, z), p -> cells[p.x - x]);
        CampusLayout source = new CampusLayout(PLAN, D, page, SiteReservations.EMPTY);
        DistrictScene.Footprint ground = new DistrictScene(source, 0, 0).footprint();
        assertEquals(2, ground.existing);
        assertEquals(2, ground.air);
        assertEquals(1, ground.blocked);
        assertEquals(ground.total - 5, ground.unseen());
        DistrictScene.Footprint above = new DistrictScene(source, 0, 1).footprint();
        assertEquals(above.total, above.unseen());
        DistrictScene.Footprint east = new DistrictScene(source, 1, 0).footprint();
        assertEquals(east.total, east.unseen());
        for (Cell hidden : new Cell[] { Cell.PRIVATE, Cell.UNKNOWN, Cell.UNSUPPORTED, Cell.ACTIVE }) {
            Survey locked = Survey
                .capture(new Pos(0, x, 70, z), new Pos(0, x + 4, 70, z), p -> p.x == x ? hidden : Cell.AIR);
            DistrictScene.Footprint masked = new DistrictScene(
                new CampusLayout(PLAN, D, locked, SiteReservations.EMPTY),
                0,
                0).footprint();
            assertEquals(masked.total, masked.unseen());
            assertTrue(masked.total < ground.total);
        }
    }

    @Test
    public void fullComparisonTracksOneBandAndNeverAppliesAPreview() {
        CampusFloors mixed = D.style(0, CampusStyle.BOULEVARD)
            .style(1, CampusStyle.TERRACES);
        CampusLayout source = layout(mixed);
        CampusCamera camera = new CampusCamera(source, 82, 40);
        DistrictView view = new DistrictView();
        assertTrue(view.showCampus(camera));
        assertTrue(view.compare());
        Set<Integer> triples = new HashSet<>();
        for (int i = 0; i < 60; i++) {
            int mask = 0;
            for (int j = 0; j < 3; j++) {
                DistrictScene option = view.option(j);
                assertTrue(option.campus());
                assertEquals(0, option.level);
                mask |= 1 << option.style.code;
                assertEquals(26, option.layout.floors.styles);
                assertTrue(option.boxes.isEmpty());
                assertTrue(option.count > 0 && option.parts.size() <= 320);
                for (Part p : option.parts) assertEquals(0, p.level);
            }
            triples.add(mask);
            assertEquals(3, Integer.bitCount(mask));
            view.cycle(i * 2 % 3);
        }
        assertEquals(10, triples.size());
        Set<String> plans = new HashSet<>();
        Set<Integer> hall = new HashSet<>();
        for (CampusStyle style : CampusStyle.values()) {
            view.choose(style);
            CampusFloors chosen = view.selection();
            CampusPreview site = new CampusPreview(source, chosen);
            CampusLayout complete = site.camera.layout;
            DistrictScene summary = new DistrictScene(new CampusLayout(source, 4, 0, style), 4, 0);
            DistrictScene expected = new DistrictScene(complete, 4, 0);
            assertEquals(summary.count, expected.count);
            assertEquals(summary.area, expected.area);
            assertEquals(summary.approaches, expected.approaches);
            assertEquals(summary.length, expected.length);
            assertEquals(shape(source, 0, 0), shape(complete, 0, 0));
            assertEquals(shape(source, 1, 0), shape(complete, 1, 0));
            for (int district = 0; district < 9; district++) {
                assertEquals(shape(summary.layout, district, 0), shape(complete, district, 0));
                for (int level : new int[] { 3, 4 })
                    assertEquals(shape(source, district, level), shape(complete, district, level));
            }
            assertTrue(plans.add(shape(complete, 3, 0)));
            assertTrue(site.gate().arch);
            site.turn();
            assertEquals(1, site.camera.turn);
            int[] pixels = new int[GalleryRenderer.W * GalleryRenderer.H];
            assertTrue(site.available(CampusPreview.GREENHOUSE));
            assertEquals(D.get(1).y, site.elevation(CampusPreview.GREENHOUSE));
            for (int stop = site.next(0); stop != 0; stop = site.next(stop)) {
                if (stop == CampusPreview.POOLS) continue;
                site.eye(stop)
                    .paint(pixels, site.eyeX(stop), site.eyeZ(stop), site.direction(stop, 0));
                if (stop == 1) assertTrue(style.toString(), hall.add(Arrays.hashCode(pixels)));
            }
        }
        assertTrue(view.close());
        assertSame(mixed, camera.layout.floors);
        assertEquals(1, camera.level);
    }

    @Test
    public void inspectionStopsFollowRoomsAndSkipMissingOrProtectedInteriors() {
        CampusFloors single = CampusFloors.EMPTY.edit(0, "Shop", 70, 5);
        CampusPreview shop = new CampusPreview(layout(single), single);
        assertEquals(CampusPreview.FOUNDRY, shop.next(CampusPreview.POOLS));
        assertEquals(0, shop.next(CampusPreview.FOUNDRY));
        assertFalse(shop.available(CampusPreview.GREENHOUSE));
        assertEquals(CampusWalk.SOUTH, shop.direction(CampusPreview.FOUNDRY, 0));
        assertEquals(70, shop.elevation(CampusPreview.FOUNDRY));
        CampusFloors stacked = single.edit(1, "Roof", 88, 4)
            .edit(2, "Walk", 78, 5);
        CampusPreview green = new CampusPreview(layout(stacked), stacked);
        assertEquals(CampusPreview.GREENHOUSE, green.next(CampusPreview.FOUNDRY));
        assertEquals(78, green.elevation(CampusPreview.GREENHOUSE));
        assertEquals(0, green.next(CampusPreview.GREENHOUSE));
        Pos wall = new Pos(0, PLAN.west + 32, 70, PLAN.north + 81);
        Survey privateShop = Survey.capture(wall, wall, pos -> Cell.PRIVATE);
        CampusLayout protectedLayout = new CampusLayout(PLAN, stacked, privateShop, SiteReservations.EMPTY);
        CampusPreview secure = new CampusPreview(protectedLayout, stacked);
        assertFalse(secure.available(CampusPreview.FOUNDRY));
        assertEquals(CampusPreview.GREENHOUSE, secure.next(CampusPreview.POOLS));
    }

    @Test
    public void protectedWingsAndServiceVoidsCannotBeOverwritten() {
        CampusPlan saved = PLAN.attach(PAGE, "Works", D);
        Pos corner = new Pos(0, PLAN.west, 70, PLAN.north);
        Survey page = Survey.capture(corner, corner, pos -> Cell.PRIVATE);
        Survey footprint = Survey.capture(
            new Pos(0, PLAN.west + 95, 70, PLAN.north + 2),
            new Pos(0, PLAN.west + 98, 70, PLAN.north + 5),
            pos -> Cell.AIR);
        SiteReservations locks = SiteReservations.EMPTY.with(PlatformDraft.local(footprint, 0, 0, 0, 4, 4), false);
        CampusLayout source = new CampusLayout(saved, D, page, locks);
        assertEquals(7, source.locked);
        CampusFloors safe = D.paint(2, source.locked);
        assertTrue(source.canEdit(safe));
        assertTrue(CampusLayout.allowed(saved, page, locks, safe));
        assertFalse(source.canEdit(D.paint(2, 0)));
        assertFalse(CampusLayout.allowed(saved, page, locks, D.paint(2, 0)));
        assertEquals(4, safe.commonPalette(0));
        assertEquals(2, safe.commonPalette(source.locked));
        assertEquals(0, safe.palette(2));
        assertEquals(2, safe.palette(8));
        CampusFloors permitted = D.preset(CampusStyle.TERRACES, source.locked);
        assertTrue(source.canEdit(permitted));
        assertTrue(CampusLayout.allowed(saved, page, locks, permitted));
        CampusFloors forged = D.preset(CampusStyle.TERRACES, 0);
        assertFalse(source.canEdit(forged));
        assertFalse(CampusLayout.allowed(saved, page, locks, forged));
        assertEquals(7, CampusFloors.decode(permitted.encode()).overrides);
        assertEquals(CampusStyle.HYBRID, permitted.style(0));
        assertEquals(CampusStyle.TERRACES, permitted.style(3));
        for (CampusStyle style : CampusStyle.values()) {
            CampusLayout layout = layout(D.preset(style, 0));
            CampusCanopy roof = new CampusCanopy(layout, 2, 8);
            assertFalse(roof.beams.isEmpty());
            assertTrue(roof.beams.size() < 40);
            for (Part beam : roof.beams) {
                assertFalse(layout.protectedArea(beam));
                assertTrue(beam.x >= 60 && beam.z >= 60 && beam.x + beam.width <= 84 && beam.z + beam.depth <= 84);
                assertTrue(
                    beam.y >= D.get(2).y + 2 && beam.y <= D.get(2)
                        .top());
            }
            assertTrue(new CampusCanopy(layout, 2, 3).beams.isEmpty());
        }
    }

    @Test
    public void paletteFollowsAllThreePreviewsWithoutRepaintingOverridesOrChangingGeometry() {
        CampusFloors mixed = D.style(0, CampusStyle.BOULEVARD)
            .style(1, CampusStyle.TERRACES);
        Bay pinned = CampusRooms.layout(mixed, 0)
            .edit(0, CampusRooms.Action.PIN).bay;
        mixed = mixed.patch(0, pinned);
        assertNull(mixed.paint(-1, 0));
        assertNull(mixed.paint(4, 0));
        assertSame(mixed, mixed.paint(3, 255));
        DistrictView view = new DistrictView();
        assertTrue(view.showCampus(new CampusCamera(layout(mixed), 70, 0)));
        assertTrue(view.compare());
        for (int n = 1; n <= 4; n++) {
            assertTrue(view.paint());
            for (int j = 0; j < 3; j++) {
                DistrictScene option = view.option(j);
                view.choose(option.style);
                CampusFloors picked = view.selection();
                assertEquals(n % 4, picked.commonPalette(0));
                assertEquals(26, picked.styles);
                assertSame(pinned, CampusRooms.layout(picked, 0));
                CampusFloors plain = mixed.preset(option.style, 0);
                for (int id = 0; id < 36 * picked.size(); id++) {
                    if (id / 4 % 9 == 4 || id == 0) continue;
                    Bay before = CampusRooms.layout(plain, id), after = CampusRooms.layout(picked, id);
                    if (n == 4 || picked.get(id / 36).y < picked.get(0).y) {
                        assertTrue(before.same(after));
                        continue;
                    }
                    assertEquals(before.size(), after.size());
                    for (int k = 0; k < after.size(); k++) {
                        CampusRooms.Room room = after.room(k);
                        assertEquals(n, room.wall());
                        assertEquals(n, room.light());
                        assertEquals(room.finish & 48, before.room(k).finish & 48);
                        assertTrue(
                            before.room(k)
                                .decorate(room.finish)
                                .same(room));
                    }
                }
                byte[] data = picked.encode();
                assertArrayEquals(
                    data,
                    CampusFloors.decode(data)
                        .encode());
                if (n == 4) assertArrayEquals(plain.encode(), data);
                else {
                    for (int len = 0; len < data.length; len++)
                        assertNull(CampusFloors.decode(Arrays.copyOf(data, len)));
                    data[2] = data[3] = 0;
                    assertNull(CampusFloors.decode(data));
                }
            }
        }
        assertTrue(view.close());
        assertFalse(view.paint());
        assertEquals(0, mixed.palettes);
    }

    @Test
    public void prefixRejectsRedundantNestedOrContradictoryMasks() {
        byte[] old = { 1, 70, 4, 1, 0, 65 };
        CampusFloors a = CampusFloors.decode(old)
            .style(0, CampusStyle.TERRACES)
            .preset(CampusStyle.ATRIUM, 0);
        byte[] good = a.encode();
        assertEquals(2 + 3 + old.length, good.length);
        assertTrue(a.sameDesign(CampusFloors.decode(good)));
        for (int i = 0; i < good.length; i++) assertNull(CampusFloors.decode(Arrays.copyOf(good, i)));
        for (int index : new int[] { 0, 1, 2 }) {
            byte[] bad = good.clone();
            bad[index] = index == 1 ? 0 : (byte) 0xf9;
            assertNull(CampusFloors.decode(bad));
        }
        assertNull(CampusFloors.decode(new byte[] { (byte) 0xfa, 0, 0 }));
        assertNull(CampusFloors.decode(new byte[] { (byte) 0xfe, 0, 1, 70, 4, 1, 0, 65 }));
    }

    @Test
    public void legacyDocumentAndStrictStyleEncoding() {
        byte[] legacy = { 1, 70, 4, 1, 0, 65 };
        CampusFloors old = CampusFloors.decode(legacy);
        assertEquals(CampusStyle.HYBRID, old.style(8));
        assertArrayEquals(legacy, old.encode());
        CampusFloors update = old.style(8, CampusStyle.ORBITAL);
        byte[] valid = update.encode();
        for (int i = 0; i < valid.length; i++) assertNull(CampusFloors.decode(Arrays.copyOf(valid, i)));
        assertNull(CampusFloors.decode(Arrays.copyOf(valid, valid.length + 1)));
        for (int bad : new int[] { 0, 5, 6, 7 }) for (int i = 0; i < 8; i++) {
            byte[] bytes = valid.clone();
            int word = bad << (i * 3);
            for (int j = 0; j < 3; j++) bytes[3 - j] = (byte) (word >>> (8 * j));
            assertNull(CampusFloors.decode(bytes));
        }
        PacketBuffer out = new PacketBuffer(Unpooled.buffer());
        try {
            out.writeLong(21);
            PlatformBook.writeName(out, "Works");
            update.write(out);
            assertEquals(update.styles, CampusSync.decode(2, out).floors.styles);
            out.readerIndex(0);
            out.writeByte(0);
            assertNull(CampusSync.decode(2, out));
        } finally {
            out.release();
        }
    }
}
