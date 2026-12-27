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
