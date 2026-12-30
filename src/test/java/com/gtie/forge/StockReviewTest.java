package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.forge.StockReview.Row;
import com.gtie.forge.StockUI.Line;

import io.netty.buffer.Unpooled;

public class StockReviewTest {

    @Test
    public void alternativePreviewUsesTheGapAndApprovalUsesTheWholeLot() {
        StockPlan plan = new StockPlan(4, 0, StockPlan.VARIABLE);
        StockReview preview = new StockReview(1, true);
        assertTrue(preview.add(0, new Row(plan, 9, Line.AVAILABLE)));
        assertEquals("mixed_hint", preview.advice());
        assertEquals(5, preview.total());
        assertTrue(preview.enabled(false));
        assertTrue(preview.selectable(0));
        assertFalse(preview.enabled(true));
        for (int units : new int[] { 5, 6, 8, 999999 }) {
            StockReview review = new StockReview(2, true);
            assertTrue(review.add(0, new Row(plan, 9, Line.READY, null, null, units)));
            assertTrue(review.add(1, plates(Line.READY, 6)));
            assertEquals(36 + units, review.total());
            assertEquals("yield", review.rows[0].remedy());
            assertTrue(review.enabled(true));
        }
        StockReview rejected = new StockReview(1, true);
        assertTrue(rejected.add(0, new Row(plan, 9, Line.REJECTED)));
        assertTrue(rejected.refusedOnly());
        assertEquals(5, rejected.total());
    }

    @Test
    public void noApprovalForUnprovenOrInvalidLots() {
        StockPlan plan = new StockPlan(4, 0, StockPlan.VARIABLE);
        StockReview blocked = new StockReview(1, true);
        assertTrue(blocked.add(0, new Row(plan, 9, Line.UNRESOLVED)));
        assertEquals("check_batch", blocked.advice());
        assertFalse(blocked.enabled(true));
        assertTrue(blocked.enabled(false));
        assertEquals(0, blocked.total());
        for (int units : new int[] { -1, 0, 4, 1000000, Integer.MAX_VALUE })
            assertFalse(new StockReview(1, true).add(0, new Row(plan, 9, Line.READY, null, null, units)));
        assertFalse(new StockReview(1, true).add(0, new Row(plan, 4, Line.READY, null, null, 6)));
        assertFalse(new StockReview(1, false).add(0, new Row(plan, 9, Line.READY, null, null, 6)));
        assertFalse(new StockReview(1, true).add(0, plates(Line.UNRESOLVED, 2)));
    }

    private static Row plates(Line line, int batch) {
        return new Row(new StockPlan(80, 16, batch), 128, line);
    }

    private static StockReview order(long held, long incoming, Line line) {
        StockReview review = new StockReview(2, true);
        assertTrue(review.add(0, new Row(new StockPlan(held, incoming, 0), 36, line)));
        assertTrue(review.add(1, new Row(new StockPlan(0, 0, 1), 36, Line.READY)));
        return review;
    }

    private static boolean debits(StockReview review, long... values) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (long value : values) packet.writeLong(value);
            return review.readDebits(packet);
        } finally {
            packet.release();
        }
    }

    @Test
    public void debitExposesNewShortageWithoutChangingLiveAmountsOrOrderingReplacement() {
        StockReview review = order(36, 0, Line.NONE);
        assertTrue(debits(review, 36, 0));
        assertEquals(36, review.rows[0].plan.held);
        assertEquals(0, review.rows[0].missing);
        assertEquals(36, review.rows[0].afterGap());
        assertEquals("spend_hint", review.advice());
        assertFalse(review.selectable(0));
        assertEquals(1, review.ready);
        assertEquals(36, review.total());
        assertTrue(review.enabled(true));
    }

    @Test
    public void onlyRealSurplusAndOutstandingUnitsCoverTheDebit() {
        StockReview partial = order(40, 8, Line.TRACKED);
        assertTrue(debits(partial, 36, 0));
        assertEquals(24, partial.rows[0].afterGap());
        assertEquals("state.tracked", partial.rows[0].status());
        StockReview spare = order(72, 0, Line.FILLED);
        assertTrue(debits(spare, 36, 0));
        assertEquals(0, spare.rows[0].afterGap());
        assertEquals("review_ready", spare.advice());
        StockPlan huge = new StockPlan(Long.MAX_VALUE, Long.MAX_VALUE, 0);
        assertEquals(0, huge.shortageAfter(36, Long.MAX_VALUE));
        assertEquals(StockPlan.UNKNOWN, new StockPlan(36, -1, 0).shortageAfter(36, 36));
    }

    @Test
    public void debitSuffixRequiresReadyWorkAndValidCoveredRows() {
        for (long amount : new long[] { -1, 0, 37, Long.MAX_VALUE })
            assertFalse(debits(order(36, 0, Line.NONE), amount, 0));
        assertFalse(debits(order(36, 0, Line.NONE), 36));
        assertFalse(debits(order(36, 0, Line.NONE), 0, 1));
        assertFalse(debits(order(35, 0, Line.NONE), 35, 0));
        assertFalse(debits(order(36, -1, Line.NONE), 36, 0));
        assertFalse(debits(order(36, 0, Line.CHECK), 36, 0));
        StockReview idle = new StockReview(1, true);
        assertTrue(idle.add(0, new Row(new StockPlan(36, 0, 0), 36, Line.NONE)));
        assertFalse(debits(idle, 36));
    }

    @Test
    public void reopenOffersOneShortageWhileAnotherLotArrives() {
        StockReview page = new StockReview(3, true);
        assertTrue(page.add(0, new Row(new StockPlan(11, 53, 1), 64, Line.TRACKED)));
        assertTrue(page.add(1, plates(Line.AVAILABLE, 1)));
        assertTrue(page.add(2, plates(Line.AVAILABLE, 6)));
        assertEquals("single_hint", page.advice());
        assertFalse(page.selectable(-1));
        assertFalse(page.selectable(0));
        assertTrue(page.selectable(1));
        assertTrue(page.selectable(2));
        assertFalse(page.selectable(3));
        assertFalse(page.enabled(true));
        assertEquals(68, page.total());
    }

    @Test
    public void switchingTheReviewDefersOtherRowsAndCanReturnToAll() {
        StockReview before = new StockReview(2, true);
        assertTrue(before.add(0, plates(Line.READY, 1)));
        assertTrue(before.add(1, plates(Line.CPU_ASSIGNED, 6)));
        assertTrue(before.selectable(1));
        assertFalse(before.enabled(false));
        StockReview after = new StockReview(2, true);
        assertTrue(after.add(0, plates(Line.DEFERRED, 1)));
        assertTrue(after.add(1, plates(Line.READY, 6)));
        assertEquals(36, after.total());
        assertEquals("state.deferred", after.rows[0].status());
        assertEquals("kept_goal", after.rows[0].remedy());
        assertTrue(after.selectable(0));
        assertTrue(after.enabled(false));
        assertTrue(after.enabled(true));
    }

    @Test
    public void aDependentGoalNeedsAnEarlierReadyRowAndCanBeChosenAlone() {
        StockReview review = new StockReview(2, true);
        assertFalse(review.add(0, plates(Line.DEPENDENT, 1)));
        assertTrue(review.add(0, plates(Line.READY, 6)));
        assertFalse(review.add(1, plates(Line.DEPENDENT, 0)));
        assertTrue(review.add(1, plates(Line.DEPENDENT, 1)));
        assertEquals(36, review.total());
        assertEquals(1, review.ready);
        assertTrue(review.selectable(1));
        assertTrue(review.enabled(true));
        assertFalse(review.enabled(false));
        assertEquals("dependent_hint", review.advice());
        assertEquals("state.dependent", review.rows[1].status());
        assertEquals("separate", review.rows[1].remedy());
    }

    @Test
    public void selectionCannotReplaceReceiptsOrMissingData() {
        for (Line state : new Line[] { Line.CHECK, Line.TRACKED, Line.COMPLETE_SHORT, Line.CANCELLED,
            Line.RECEIPT_LIMIT, Line.CALCULATING, Line.NO_CPU, Line.NONE }) {
            StockReview page = new StockReview(1, true);
            assertTrue(page.add(0, plates(state, 1)));
            assertFalse(page.selectable(0));
        }
        StockReview busy = new StockReview(1, false);
        assertTrue(busy.add(0, plates(Line.AVAILABLE, 6)));
        assertFalse(busy.selectable(0));
        StockReview unknown = new StockReview(1, true);
        assertTrue(unknown.add(0, plates(Line.AVAILABLE, 0)));
        assertFalse(unknown.selectable(0));
    }

    @Test
    public void onlyRefusedQuantitiesCanBeReplannedWhileAnAcceptedJobRuns() {
        StockReview page = new StockReview(3, true);
        assertTrue(page.add(0, new Row(new StockPlan(11, 21, 1), 32, Line.TRACKED)));
        assertTrue(page.add(1, new Row(new StockPlan(0, 0, 1), 64, Line.REJECTED)));
        assertTrue(page.add(2, plates(Line.AVAILABLE, 1)));
        assertTrue(page.refusedOnly());
        assertEquals("refused_hint", page.advice());
        assertEquals(64, page.total());
        assertFalse(page.enabled(true));

        StockReview revised = new StockReview(3, true);
        assertTrue(revised.add(0, new Row(new StockPlan(17, 15, 1), 32, Line.TRACKED)));
        assertTrue(revised.add(1, new Row(new StockPlan(0, 0, 1), 64, Line.READY)));
        assertTrue(revised.add(2, plates(Line.AVAILABLE, 1)));
        assertFalse(revised.refusedOnly());
        assertTrue(revised.enabled(true));
        assertEquals(64, revised.total());
    }

    @Test
    public void refusalsRoundSeparatelyAndNeverIncludeUncertainWork() {
        StockReview page = new StockReview(3, true);
        assertTrue(page.add(0, plates(Line.REJECTED, 5)));
        assertTrue(page.add(1, plates(Line.CHECK, 1)));
        assertTrue(page.add(2, plates(Line.REJECTED, 7)));
        assertEquals(70, page.total());
        assertFalse(page.enabled(true));
        StockReview busy = new StockReview(1, false);
        assertTrue(busy.add(0, plates(Line.REJECTED, 1)));
        assertFalse(busy.refusedOnly());
        assertEquals(0, busy.total());
    }

    @Test
    public void onlyReadyRowsContributeToConfirmation() {
        StockReview page = new StockReview(3, true);
        Row plate = plates(Line.READY, 1);
        assertTrue(page.add(0, plate));
        assertTrue(page.add(1, new Row(new StockPlan(24, 0, 1), 64, Line.READY)));
        Row circuit = new Row(new StockPlan(12, 0, 0), 16, Line.NONE);
        assertTrue(page.add(2, circuit));
        assertEquals(72, page.total());
        assertEquals(2, page.ready);
        assertTrue(page.enabled(true));
        assertFalse(page.enabled(false));
        assertEquals(32, plate.missing);
        assertEquals(4, circuit.missing);
        assertEquals("add_pattern", circuit.remedy());
        assertEquals(80, plate.heldWidth(128));
        assertEquals(96, plate.coveredWidth(128));
    }

    @Test
    public void refillIsAdviceOnlyAndRequiresTwoShortRowsAndKnownScope() {
        StockReview page = new StockReview(3, true);
        Row blocked = plates(Line.MISSING_INPUT, 1);
        page.rows[0] = blocked;
        page.rows[1] = plates(Line.READY, 1);
        page.rows[2] = new Row(new StockPlan(16, 0, 0), 16, Line.NONE);
        assertFalse(page.canRefill());
        page.rows[1] = plates(Line.MISSING_INPUTS, 1);
        assertTrue(page.canRefill());
        assertFalse(page.enabled(true));
        page.rows[2] = new Row(new StockPlan(-1, 0, 0), 16, Line.NONE);
        assertFalse(page.canRefill());
        for (Line line : new Line[] { Line.CHECK, Line.TRACKED, Line.MISSING, Line.CPU_SMALL, Line.NONE }) {
            page.rows[2] = plates(line, 1);
            assertFalse(page.canRefill());
        }
    }

    @Test
    public void noReceiptSlotExcludesTheRowBeforeApproval() {
        StockReview review = new StockReview(2, true);
        Row limited = new Row(new StockPlan(24, 0, 1), 64, Line.RECEIPT_LIMIT);
        assertTrue(review.add(0, plates(Line.READY, 1)));
        assertTrue(review.add(1, limited));
        assertEquals("state.receipt_limit", limited.status());
        assertEquals("receipt_hint", review.advice());
        assertEquals(32, review.total());
        assertTrue(review.enabled(true));
        StockReview full = new StockReview(1, true);
        assertTrue(full.add(0, limited));
        assertEquals(0, full.total());
        assertFalse(full.enabled(true));
        assertFalse(full.enabled(false));
        assertEquals("receipt_hint", full.advice());
    }

    @Test
    public void forecastsAndRoundingDoNotAuthorizeSubmission() {
        StockReview forecast = new StockReview(1, true);
        assertTrue(forecast.add(0, plates(Line.AVAILABLE, 6)));
        assertEquals(36, forecast.total());
        assertTrue(forecast.enabled(false));
        assertFalse(forecast.enabled(true));
        StockReview mixed = new StockReview(2, true);
        assertTrue(mixed.add(0, plates(Line.READY, 6)));
        assertTrue(mixed.add(1, plates(Line.NO_CPU, 6)));
        assertEquals(36, mixed.total());
        assertEquals("wait_cpu", mixed.rows[1].remedy());
        assertFalse(mixed.add(1, plates(Line.CALCULATING, 6)));
        assertFalse(new StockReview(1, false).add(0, plates(Line.READY, 6)));
        assertFalse(new StockReview(1, true).add(0, plates(Line.READY, 0)));
    }

    @Test
    public void unavailableAndInFlightAreNotEmptyOrDelivered() {
        Row unknown = new Row(new StockPlan(-1, 0, 1), 128, Line.NONE);
        assertEquals(-1, unknown.heldWidth(200));
        assertEquals(-1, unknown.coveredWidth(200));
        assertEquals("unread", unknown.status());
        Row huge = new Row(new StockPlan(Long.MAX_VALUE, Long.MAX_VALUE, 1), 999999, Line.NONE);
        assertEquals(200, huge.heldWidth(200));
        assertEquals(200, huge.coveredWidth(200));
        Row inbound = new Row(new StockPlan(80, Long.MAX_VALUE, 1), 128, Line.TRACKED);
        assertEquals(80, inbound.heldWidth(128));
        assertEquals(128, inbound.coveredWidth(128));
        assertEquals("state.tracked", inbound.status());
        assertEquals("wait_job", inbound.remedy());
        for (Line state : new Line[] { Line.CHANGED, Line.TRACKED, Line.CALCULATING, Line.MISSING, Line.CHECK,
            Line.NO_CPU, Line.REJECTED }) {
            StockReview page = new StockReview(1, false);
            assertTrue(page.add(0, plates(state, 1)));
            assertEquals(0, page.total());
            assertFalse(page.enabled(true));
            assertFalse(page.enabled(false));
        }
    }

    @Test
    public void emptyAndChangedListsCannotSpendAnOldQuote() {
        StockReview empty = new StockReview(0, true);
        assertEquals(0, empty.total());
        assertFalse(empty.enabled(true));
        assertFalse(empty.enabled(false));
        StockReview changed = new StockReview(1, true);
        assertTrue(changed.add(0, plates(Line.CHANGED, 1)));
        assertTrue(changed.enabled(false));
        assertFalse(changed.enabled(true));
        assertEquals("retry_job", changed.advice());
        Row withdrawn = new Row(new StockPlan(116, 0, 0), 128, Line.FILLED);
        assertEquals("no_pattern", withdrawn.status());
        assertEquals("add_pattern", withdrawn.remedy());
    }

    @Test
    public void sharedInputsRequireAReportedShortageAndCannotAuthorizeWork() {
        Row row = plates(Line.SHARED_INPUT, 1);
        assertEquals("state.shared", row.status());
        assertEquals("shared_hint", row.remedy());
        assertEquals(0, row.units(true));
        assertEquals(0, row.units(false));
        assertFalse(row.line.canPlan());
        StockReview page = new StockReview(2, true);
        assertTrue(page.add(0, plates(Line.READY, 1)));
        assertFalse(page.add(1, row));
    }

    @Test
    public void simulatedRowsRequireAnInputAndCanOnlyRecalculate() {
        Row simulated = plates(Line.MISSING_INPUT, 1);
        assertEquals(0, simulated.units(false));
        assertEquals(0, simulated.units(true));
        assertTrue(simulated.line.canPlan());
        assertEquals("state.input", simulated.status());
        assertEquals("input_hint", simulated.remedy());
        assertFalse(new StockReview(1, true).add(0, simulated));
    }

    @Test
    public void multipleShortagesCannotAuthorizeAnOrderOrOmitTheList() {
        for (Line line : new Line[] { Line.MISSING_INPUTS, Line.SHARED_INPUTS }) {
            Row row = plates(line, 1);
            assertTrue(line.hasInput() && line.multiple());
            assertEquals(line, Line.shortage(line.shared(), 2));
            assertEquals(!line.shared(), line.canPlan());
            assertEquals(0, row.units(false));
            assertEquals(0, row.units(true));
            assertFalse(new StockReview(1, true).add(0, row));
            assertFalse(new StockReview(1, true).add(0, new Row(row.plan, 128, line, new StockInput[1], null)));
            assertFalse(new StockReview(1, true).add(0, new Row(row.plan, 128, line, new StockInput[65], null)));
        }
    }

    @Test
    public void cpuShortageRequiresARealDeficitAndOnlyReadyRowsCanStart() {
        StockCapacity size = StockCapacity.shortage(1280, 1024);
        Row shortRow = new Row(new StockPlan(0, 0, 9), 1152, Line.CPU_SMALL, null, size);
        StockReview review = new StockReview(2, true);
        assertTrue(review.add(0, shortRow));
        assertTrue(review.enabled(false));
        assertFalse(review.enabled(true));
        assertEquals("state.cpu_small", shortRow.status());
        assertEquals("cpu_expand", shortRow.remedy());
        assertTrue(review.add(1, plates(Line.READY, 1)));
        assertEquals(32, review.total());
        assertFalse(review.enabled(false));
        assertTrue(review.enabled(true));
        assertFalse(new StockReview(1, false).add(0, shortRow));
        assertFalse(new StockReview(1, true).add(0, plates(Line.CPU_SMALL, 1)));
        assertFalse(new StockReview(1, true).add(0, new Row(shortRow.plan, 1152, Line.READY, null, size)));
        assertFalse(new StockReview(1, true).add(0, new Row(shortRow.plan, 0, Line.CPU_SMALL, null, size)));
    }

    @Test
    public void expiredReviewRequiresRecalculationAndFreshConfirmation() {
        StockReview page = new StockReview(1, true);
        assertTrue(page.add(0, plates(Line.EXPIRED, 6)));
        assertEquals("renew", page.advice());
        assertEquals(0, page.total());
        assertTrue(page.enabled(false));
        assertFalse(page.enabled(true));
        assertEquals("cpu_extra", plates(Line.CPU_ASSIGNED, 1).remedy());
        assertEquals("state.cpu_incompatible", plates(Line.CPU_INCOMPATIBLE, 1).status());
    }

    @Test
    public void cpuReportKeepsLongCountsAndRejectsInvalidOrTruncatedPairs() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            StockCapacity.shortage(Long.MAX_VALUE, Long.MAX_VALUE - 1)
                .write(buf);
            assertEquals(StockCapacity.BYTES, buf.readableBytes());
            StockCapacity size = StockCapacity.read(buf);
            assertEquals(Long.MAX_VALUE, size.required);
            assertEquals(Long.MAX_VALUE - 1, size.available);
            for (long available : new long[] { -1, 0, 1024, Long.MAX_VALUE }) {
                buf.clear();
                buf.writeLong(1024);
                buf.writeLong(available);
                assertTrue(StockCapacity.read(buf) == null);
            }
            buf.clear();
            buf.writeLong(2048);
            buf.writeInt(1);
            assertTrue(StockCapacity.read(buf) == null);
        } finally {
            buf.release();
        }
    }

    @Test
    public void completedJobIsNotAnOrderForTheNewGap() {
        StockReview page = new StockReview(1, true);
        Row item = new Row(new StockPlan(1, 0, 1), 2, Line.COMPLETE_SHORT);
        assertTrue(page.add(0, item));
        assertEquals(1, item.missing);
        assertEquals("state.complete_short", item.status());
        assertEquals("check_return", page.advice());
        assertEquals(0, page.total());
        assertFalse(page.enabled(false));
        assertFalse(page.enabled(true));
    }

    @Test
    public void cancelledOrderRequiresInspectionEvenIfAnotherSourceFillsTheGoal() {
        for (int held : new int[] { 0, 16 }) {
            StockReview page = new StockReview(1, true);
            Row item = new Row(new StockPlan(held, 0, 1), 16, Line.CANCELLED);
            assertTrue(page.add(0, item));
            assertEquals("state.cancelled", item.status());
            assertEquals("check_cancel", page.advice());
            assertEquals(0, page.total());
            assertFalse(page.enabled(false));
            assertFalse(page.enabled(true));
        }
    }

    @Test
    public void totalCountsItemsEvenAtTheThreeTargetLimit() {
        StockReview page = new StockReview(3, true);
        for (int i = 0; i < 3; i++) assertTrue(page.add(i, new Row(new StockPlan(0, 0, 1), 999999, Line.READY)));
        assertEquals(2999997, page.total());
        assertTrue(page.enabled(true));
        Row tooMuch = new Row(new StockPlan(0, 0, 2), 999999, Line.CHECK);
        assertEquals(1000000, tooMuch.rounded);
        assertFalse(tooMuch.eligible());
        assertEquals(0, tooMuch.units(true));
    }
}
