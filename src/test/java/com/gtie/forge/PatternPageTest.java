package com.gtie.forge;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternPage.State;

import io.netty.buffer.Unpooled;

public final class PatternPageTest {

    private static PatternPage page(int x, int selector, int blanks) {
        PatternPage page = new PatternPage(new Pos(0, x, 70, -4), selector, blanks, false);
        for (int i = 0; i < page.rows.length; i++) page.rows[i] = new Row(null, null, 0, 0, State.EMPTY, -1);
        return page;
    }

    @Test
    public void readOnlyLayoutBoundsPhysicalSlotsAndRejectsTrailingData() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PatternLayout plan = new PatternLayout(36);
            for (int i = 0; i < 36; i++)
                plan.add(new PatternLayout.Line(i, -1, null, null, PatternLayout.Status.UNSUPPORTED));
            plan.write(buf);
            assertTrue(PatternLayout.read(buf).lines.size() == 36);
            for (int index : new int[] { 0, 1, 2, 3, 4 }) {
                byte saved = buf.getByte(index);
                buf.setByte(index, 37);
                buf.readerIndex(0);
                assertNull(PatternLayout.read(buf));
                buf.setByte(index, saved);
            }
            buf.readerIndex(0);
            buf.setByte(7, 0);
            assertNull(PatternLayout.read(buf));
            buf.setByte(7, 1);
            buf.readerIndex(0);
            buf.writeByte(1);
            assertNull(PatternLayout.read(buf));
            buf.readerIndex(0);
            buf.writerIndex(buf.writerIndex() - 2);
            assertNull(PatternLayout.read(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void malformedReceiptNeverBecomesAnInstallation() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setIntArray("sites", new int[] { 0, 1, 2, 3 });
        tag.setInteger("count", 4);
        PatternReceipt.progress(tag, 0, false);
        assertNull(PatternReceipt.read(tag));
        tag.setInteger("count", 1);
        assertNull(PatternReceipt.read(tag));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int n : new int[] { 0, 4, 255 }) {
                buf.clear();
                buf.writeInt(n << 24);
                assertNull(PatternReceipt.read(buf, new Pos(0, 1, 2, 3)));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void watchHistoryStaysOnTheSameGridAndInputFace() {
        NBTTagCompound saved = new NBTTagCompound();
        int[] site = { 0, 8, 70, -4, 5 };
        saved.setInteger("version", 1);
        saved.setLong("grid", 17);
        saved.setIntArray("site", site);
        saved.setIntArray("seen", new int[] { 0, 9, 13, 15 });
        saved.setIntArray("last", new int[] { 15 });
        PlateWatch watch = PlateWatch.decode(17, site, saved, 16);
        assertTrue(watch.active && watch.accepts(3, false) && watch.accepts(15, true));
        assertFalse(watch.accepts(15, false) || watch.accepts(0, false) || watch.accepts(13, true));
        PlateWatch moved = PlateWatch.decode(18, site, saved, 16);
        assertTrue(moved.replacing());
        assertFalse(moved.accepts(15, true) || moved.accepts(3, false));
        assertFalse(PlateWatch.decode(17, new int[] { 0, 8, 70, -4, 4 }, saved, 16).active);
        assertFalse(PlateWatch.decode(17, new int[] { 1, 8, 70, -4, 5 }, saved, 16).active);
        assertNull(PlateWatch.decode(17, site, saved, 15));
        saved.setIntArray("last", new int[] { 11 });
        assertNull(PlateWatch.decode(17, site, saved, 16));
        saved.setIntArray("last", new int[] { 15, 15 });
        assertNull(PlateWatch.decode(17, site, saved, 16));
        saved.setIntArray("last", new int[0]);
        saved.setInteger("version", 2);
        assertNull(PlateWatch.decode(17, site, saved, 16));
    }

    @Test
    public void pairedWatchBindsBothInputsAndRejectsOtherScopes() {
        int[] sites = { 0, 8, 70, -4, 5, 8, 70, -3, 5 };
        NBTTagCompound saved = new NBTTagCompound();
        saved.setInteger("version", 1);
        saved.setLong("grid", 17);
        saved.setIntArray("site", sites.clone());
        saved.setIntArray("seen", new int[] { 2, 3, 7 });
        saved.setIntArray("last", new int[] { 7 });
        PlateWatch pair = PlateWatch.decode(17, sites, saved, 16);
        assertTrue(pair.active && pair.accepts(7, true) && !pair.accepts(7, false) && pair.accepts(9, false));
        for (int i = 0; i < sites.length; i++) {
            int[] changed = sites.clone();
            changed[i]++;
            PlateWatch moved = PlateWatch.decode(17, changed, saved, 16);
            assertTrue(moved.replacing() && !moved.accepts(7, true));
        }
        assertTrue(
            PlateWatch.decode(18, sites, saved, 16)
                .replacing());
        assertNull(PlateWatch.decode(17, new int[5], saved, 16));
        saved.setIntArray("site", new int[5]);
        assertNull(PlateWatch.decode(17, sites, saved, 16));
        saved.setIntArray("site", sites);
        saved.setInteger("version", 2);
        assertNull(PlateWatch.decode(17, sites, saved, 16));
    }

    @Test
    public void discoveryTargetsOnlyASingleProgramOneBender() {
        PatternPage a = page(8, 1, 0);
        assertTrue(a.canFindPlates());
        assertFalse(page(8, 2, 1).canFindPlates());
        assertFalse(new PatternPage(a.pos, 1, 1, true).canFindPlates());
        assertFalse(new PatternPage(a.pos, 1, 1, false, new Pos(0, 9, 70, -4), 1, 1, false).canFindPlates());
    }

    @Test
    public void pairedGoalsRequireBothProgramOneBendersAndTheReviewedSites() {
        PatternPage a = page(8, 1, 2);
        Pos b = new Pos(0, 9, 70, -4);
        PatternPage pair = new PatternPage(a.pos, 1, 2, false, b, 1, 1, false);
        assertTrue(pair.canPairPlates());
        assertFalse(a.canPairPlates());
        assertFalse(a.sameSites(pair));
        assertFalse(pair.sameSites(a));
        assertFalse(pair.sameSites(null));
        assertTrue(pair.sameSites(new PatternPage(a.pos, 1, 2, false, b, 1, 1, false)));
        assertFalse(pair.sameSites(new PatternPage(a.pos, 1, 2, false, b, 1, 0, false)));
        assertFalse(pair.sameSites(new PatternPage(a.pos, 1, 2, false, new Pos(0, 7, 70, -4), 1, 1, false)));
        assertFalse(new PatternPage(a.pos, 1, 2, false, b, 1, 1, true).canPairPlates());
        assertFalse(new PatternPage(a.pos, 1, 2, true, b, 1, 1, false).canPairPlates());
        assertFalse(new PatternPage(a.pos, 1, 2, false, b, 2, 1, false).canPairPlates());
        assertFalse(new PatternPage(a.pos, 2, 2, false, b, 1, 1, false).canPairPlates());
    }

    @Test
    public void missingIngotCannotSpendABlankOrOmitItsRecipe() {
        PatternPage a = page(8, 1, 1);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int slot : new int[] { -1, 0 }) {
                a.rows[0] = a.rows[0].with(State.NO_INGOT, slot);
                assertTrue(a.count() == 0);
                buf.clear();
                a.write(buf);
                assertNull(PatternPage.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void comparisonsRequireACompleteRecipeAndNeverAuthorizeInstallation() {
        PatternPage a = page(8, 1, 3);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (State state : new State[] { State.AMBIGUOUS, State.REPEATED, State.CONFLICT, State.ALTERNATIVE }) {
                for (int slot : new int[] { -1, 0 }) {
                    a.rows[0] = a.rows[0].with(state, slot);
                    assertTrue(a.count() == 0);
                    buf.clear();
                    a.write(buf);
                    assertNull(PatternPage.read(buf, 0));
                }
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void chooseOneReleasesOnlySameSiteBatchReservations() {
        PatternPage a = page(8, 1, 1);
        a.rows[0] = a.rows[0].with(State.READY, 4);
        for (State state : State.values()) {
            a.rows[1] = a.rows[1].with(state, state == State.READY ? 5 : -1);
            if (state == State.READY || state == State.MISSING || state == State.FULL)
                assertTrue(a.only(1).slot == 4 && a.only(1).state == State.READY);
            else assertNull(a.only(1));
            assertTrue(a.rows[1].state == state && a.rows[0].slot == 4);
        }
        assertNull(a.only(-1));
        assertNull(a.only(3));
        assertNull(a.only(0));
        a.rows[2] = a.rows[2].with(State.MISSING, -1);
        for (PatternPage invalid : new PatternPage[] { page(8, 1, 0), page(8, 2, 1), new PatternPage(a.pos, 1, 1, true),
            new PatternPage(a.pos, 1, 1, false, new Pos(0, 9, 70, -4), 1, 1, false) }) {
            System.arraycopy(a.rows, 0, invalid.rows, 0, 3);
            assertNull(invalid.only(2));
        }
        assertFalse(PatternUI.Source.ITEMS.singleSitePlates());
        assertFalse(PatternUI.Source.PAIRED_TARGETS.singleSitePlates());
        assertTrue(
            PatternUI.Source.INGOTS.singleSitePlates() && PatternUI.Source.WATCHED.singleSitePlates()
                && PatternUI.Source.TARGETS.singleSitePlates());
    }

    @Test
    public void directPlateChoicesStayInsideTheReviewedPair() {
        PatternPage a = page(8, 1, 1);
        PatternPage pair = new PatternPage(a.pos, 1, 1, false, new Pos(0, 9, 70, -4), 1, 1, false);
        System.arraycopy(a.rows, 0, pair.rows, 0, 3);
        pair.rows[0] = pair.rows[0].with(State.READY, 4);
        pair.offerSites(0, 4, 8);
        pair.offerSites(1, -1, 8);
        for (State state : State.values()) {
            pair.rows[1] = pair.rows[1].with(state, -1);
            if (state == State.READY || state == State.MISSING || state == State.FULL)
                assertTrue(pair.atSite(1, true).slot == 8);
            else assertNull(pair.atSite(1, true));
            assertNull(pair.atSite(1, false));
        }
        assertNull(pair.atSite(-1, true));
        assertNull(pair.atSite(3, false));
        assertNull(pair.only(0));
        for (PatternUI.Source source : PatternUI.Source.values()) {
            if (source == PatternUI.Source.PAIRED_TARGETS || source == PatternUI.Source.PAIRED_INGOTS
                || source == PatternUI.Source.PAIRED_WATCHED) {
                assertTrue(source.selection(pair, 0, true).slot == 8);
                assertTrue(source.selection(pair, 0, false).slot == 4);
                assertFalse(source.singleSitePlates());
            } else assertNull(source.selection(pair, 0, true));
            assertNull(source.selection(a, 0, true));
        }
        pair.offerSites(0, 4, 36);
        assertNull(pair.atSite(0, true));
        assertTrue(pair.rows[0].slot == 4 && !pair.toSecond(0));
    }

    @Test
    public void variantCountsAreBoundedAndNeverAuthorizeAWrite() {
        PatternPage page = page(8, 1, 1);
        Row row = page.rows[0].with(State.VARIANTS, -1);
        page.rows[0] = row;
        assertTrue(page.count() == 0);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int count : new int[] { 0, 129, 255 }) {
                buf.clear();
                buf.writeByte(count);
                assertNull(PatternVariants.read(buf, row, 36));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void rejectMalformedRecipeReferencesBeforeLookup() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeZero(PatternChoice.BYTES + 1);
            for (int n = 0; n <= PatternChoice.BYTES + 1; n++) {
                buf.setIndex(0, n);
                assertNull(PatternChoice.read(buf));
            }
            buf.setIndex(0, PatternChoice.BYTES);
            buf.setByte(0, 2);
            assertNull(PatternChoice.read(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void reviewIncludesTargetCircuitStockAndEveryRow() {
        PatternPage a = page(8, 1, 4);
        assertTrue(a.same(page(8, 1, 4)));
        assertFalse(a.same(page(9, 1, 4)));
        assertFalse(a.same(page(8, 2, 4)));
        assertFalse(a.same(page(8, 1, 5)));
        PatternPage b = page(8, 1, 4);
        b.rows[2] = b.rows[2].with(State.UNSUPPORTED, -1);
        assertFalse(a.same(b));
    }

    @Test
    public void pairedReviewBindsBothSitesAndRejectsTruncationAndInvalidRoutes() {
        PatternPage a = new PatternPage(new Pos(0, 8, 70, -4), 1, 4, false, new Pos(0, 8, 70, -3), 24, 64, false);
        for (int i = 0; i < 3; i++) a.rows[i] = new Row(null, null, 0, 0, State.EMPTY, -1);
        assertFalse(a.same(page(8, 1, 4)));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            a.write(buf);
            int bytes = buf.readableBytes();
            PatternPage b = PatternPage.read(buf, 0);
            assertTrue(a.same(b));
            b.routeToSecond(1);
            assertFalse(a.same(b));
            for (int n = 0; n < bytes; n++) {
                buf.setIndex(0, n);
                assertNull(PatternPage.read(buf, 0));
            }
            for (int offset : new int[] { 17, 21, 25, 26, 27, 28 }) {
                buf.clear();
                a.write(buf);
                buf.setByte(offset, 99);
                assertNull(PatternPage.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void machineIdentityBelongsToEachQuotedInterface() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PatternPage single = page(8, 1, 4);
            for (boolean second : new boolean[] { true, false }) {
                PatternPage mixed = new PatternPage(single.pos, 1, 4, true, new Pos(0, 8, 70, -3), 24, 64, second);
                System.arraycopy(single.rows, 0, mixed.rows, 0, 3);
                buf.clear();
                mixed.write(buf);
                assertTrue(mixed.same(PatternPage.read(buf, 0)));
                assertFalse(single.samePrimary(mixed));
                buf.readerIndex(0);
                buf.setByte(26, second ? 24 : 64 | 24);
                assertFalse(mixed.same(PatternPage.read(buf, 0)));
                for (int tag : new int[] { 64, 89, 129, 193 }) {
                    buf.readerIndex(0);
                    buf.setByte(26, tag);
                    assertNull(PatternPage.read(buf, 0));
                }
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void rejectMalformedAndPartialQuotes() {
        PatternPage a = page(8, 1, 4);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            a.write(buf);
            int bytes = buf.readableBytes();
            assertTrue(a.same(PatternPage.read(buf, 0)));
            for (int n = 0; n < bytes; n++) {
                buf.setIndex(0, n);
                assertNull(PatternPage.read(buf, 0));
            }
            buf.setIndex(0, bytes);
            buf.writeByte(1);
            assertNull(PatternPage.read(buf, 0));
            for (int offset : new int[] { 12, 13, 14, 15, 16, 20 }) {
                buf.clear();
                a.write(buf);
                buf.setByte(offset, 99);
                assertNull(PatternPage.read(buf, 0));
            }
            buf.clear();
            a.rows[1] = a.rows[1].with(State.READY, 0);
            a.write(buf);
            assertNull(PatternPage.read(buf, 0));
        } finally {
            buf.release();
        }
    }
}
