package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;

import io.netty.buffer.Unpooled;

public final class FabricationPlanTest {

    private static FabricationPlan timed(int bends, int bendTicks, int wires, int wireTicks) {
        FabricationPlan order = new FabricationPlan(new Pos(0, 1, 64, 2));
        order.lanes[0] = new FabricationPlan.Lane(1, null, null, 384, bendTicks, null, null, bends);
        order.lanes[1] = new FabricationPlan.Lane(1, null, null, 64, wireTicks, null, null, wires);
        return order;
    }

    @Test
    public void repeatsRequireAnOfferedWholeCountAndExactRevision() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int count : new int[] { 0, 1, 2, 4, 5, 64, 255 }) {
                buf.clear();
                buf.writeLong(91)
                    .writeByte(count);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(4, 92, buf));
                buf.readerIndex(0);
                assertEquals(
                    count == 2 || count == 4 ? count : 0,
                    FabricationUI.InventoryTransfer.readBatches(4, 91, buf));
                buf.setIndex(0, 8);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(4, 91, buf));
                buf.setIndex(0, 9);
                buf.writeByte(1);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(4, 91, buf));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void guardedRefillStillRequiresAWholeBoundedQuote() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int count = 0; count <= 255; count++) {
                buf.clear();
                buf.writeLong(93)
                    .writeByte(count);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(3, 92, buf, true));
                buf.setIndex(0, 9);
                assertEquals(
                    count >= 1 && count <= 3 ? count : 0,
                    FabricationUI.InventoryTransfer.readBatches(3, 93, buf, true));
                buf.setIndex(0, 9);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(65, 93, buf, true));
                buf.setIndex(0, 8);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(3, 93, buf, true));
                buf.setIndex(0, 9);
                buf.writeByte(0);
                assertEquals(0, FabricationUI.InventoryTransfer.readBatches(3, 93, buf, true));
            }
            for (int mode : new int[] { 67, 68 }) {
                buf.clear();
                buf.writeByte(mode)
                    .writeByte(2)
                    .writeByte(3);
                assertNull(FabricationPreset.read(buf));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void fullFeedRequirementRoundsOnlyTheOutstandingUnits() {
        assertEquals(0, SupplyPlan.requiredFeed(0, 2, 3));
        assertEquals(2, SupplyPlan.requiredFeed(3, 1, 2));
        assertEquals(4, SupplyPlan.requiredFeed(6, 2, 3));
        assertEquals(6, SupplyPlan.requiredFeed(7, 2, 3));
        assertEquals(4096, SupplyPlan.requiredFeed(64, 64, 1));
    }

    @Test
    public void smallerSecondStageKeepsDirectionAndWholeCycleCosts() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            StageWork job = new StageWork(timed(2, 56, 4, 50), true);
            job.write(buf);
            StageWork copy = StageWork.read(buf);
            assertTrue(copy.reversed);
            StageWork part = copy.portion(1, 2);
            assertTrue(part.reversed);
            assertEquals(job.energy(), 2 * part.energy());
            assertEquals(100, part.duration());
            for (int[] counts : new int[][] { { 0, 1 }, { 1, 0 }, { 3, 1 }, { 1, 5 }, { 2, 4 } }) {
                assertNull(copy.portion(counts[0], counts[1]));
            }
            buf.setIndex(0, 15);
            buf.setByte(0, 159);
            assertNull(StageWork.read(buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void supplyAndProcessingRunInSequenceWithParallelMachinesInsideEachStage() {
        StageWork supply = new StageWork(timed(1, 14, 2, 25));
        FabricationPlan downstream = timed(1, 56, 3, 50);
        downstream.lanes[1] = new FabricationPlan.Lane(1, null, null, 128, 50, null, null, 3);
        StageWork processing = new StageWork(downstream);
        assertEquals(50, supply.duration());
        assertEquals(150, processing.duration());
        assertEquals(200, supply.through(processing));
        assertEquals(49280, supply.energy() + processing.energy());
        FabricationPlan topUp = new FabricationPlan(downstream.pos, 1);
        topUp.lanes[1] = timed(1, 14, 1, 25).lanes[1];
        StageWork single = new StageWork(topUp);
        assertEquals(175, single.through(processing));
        assertEquals(1600, single.energy());
    }

    @Test
    public void receivingWorkRequiresTwoBoundedRecipesAndPreservesLongTotals() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            StageWork work = new StageWork(timed(64, Integer.MAX_VALUE, 64, Integer.MAX_VALUE));
            work.write(buf);
            int end = buf.writerIndex();
            assertEquals(15, end);
            for (int i = 0; i < end; i++) {
                buf.setIndex(0, i);
                assertNull(StageWork.read(buf));
            }
            buf.setIndex(0, end);
            StageWork copy = StageWork.read(buf);
            assertEquals(128L * Integer.MAX_VALUE, work.through(copy));
            assertEquals(448L * 64 * Integer.MAX_VALUE, copy.energy());
            assertFalse(buf.isReadable());
            for (int offset : new int[] { 1, 8 }) {
                for (int invalid : new int[] { 0, 65, 255 }) {
                    buf.clear();
                    work.write(buf);
                    buf.setByte(offset, invalid);
                    assertNull(StageWork.read(buf));
                }
                buf.clear();
                work.write(buf);
                buf.setInt(offset + 1, 0);
                assertNull(StageWork.read(buf));
                for (int rate : new int[] { 0, 513 }) {
                    buf.clear();
                    work.write(buf);
                    buf.setShort(offset + 5, rate);
                    assertNull(StageWork.read(buf));
                }
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void parallelWorkCountsProductiveTicksOnTheSlowerMachine() {
        FabricationPlan full = timed(1, 14, 4, 25);
        assertEquals(14, full.workTicks(0));
        assertEquals(100, full.parallelTicks());
        assertEquals(1, full.limitingLane());
        assertEquals(75, timed(1, 14, 3, 25).parallelTicks());
        assertEquals(0, timed(2, 14, 1, 25).limitingLane());
        assertEquals(-1, timed(25, 14, 14, 25).limitingLane());
        assertEquals(64L * Integer.MAX_VALUE, timed(64, Integer.MAX_VALUE, 1, 25).parallelTicks());
    }

    @Test
    public void workLimitKeepsWholeRequestedCyclesAndNeverExpandsALoad() {
        FabricationPlan order = timed(2, 14, 4, 25);
        assertEquals(0, order.cyclesWithin(0, -1));
        assertEquals(0, order.cyclesWithin(1, 24));
        assertEquals(1, order.cyclesWithin(0, 25));
        assertEquals(1, order.cyclesWithin(1, 25));
        assertEquals(2, order.cyclesWithin(0, 75));
        assertEquals(3, order.cyclesWithin(1, 75));
        assertEquals(4, order.cyclesWithin(1, Long.MAX_VALUE));
        assertNull(order.within(100));
        assertEquals(100, order.parallelTicks());
    }

    @Test
    public void singleRemainderRequiresTheOtherDeliveredProduct() {
        for (int working = 0; working < 2; working++) {
            SupplyPlan stock = new SupplyPlan(new Pos(0, 2, 64, 1));
            stock.required[0] = stock.required[1] = 2;
            stock.required[working] = 5;
            BatchReceipt first = BatchReceipt.record(stock, 2, 2, null);
            int a = working == 0 ? 2 : 0, b = 2 - a;
            stock.buffered[working] = 2;
            assertNull(BatchReceipt.record(stock, a, b, first));
            stock.buffered[1 - working] = 2;
            assertNull(BatchReceipt.record(stock, a, b, null));
            assertNull(BatchReceipt.record(stock, b, a, first));
            BatchReceipt second = BatchReceipt.record(stock, a, b, first);
            stock.buffered[working] += 2;
            assertNull(second.pickup(stock));
            BatchReceipt third = BatchReceipt.record(stock, a, b, second);
            stock.buffered[working] += 2;
            assertArrayEquals(new int[] { 2 + 2 * a, 2 + 2 * b }, third.pickup(stock));
        }
    }

    @Test
    public void onlyDeliveredPartsCountAndEarlierStockStaysPut() {
        SupplyPlan stock = new SupplyPlan(new Pos(0, 2, 64, 1));
        stock.required[0] = 5;
        stock.required[1] = 7;
        stock.held[0] = 1;
        stock.buffered[0] = 1;
        BatchReceipt first = BatchReceipt.record(stock, 1, 2, null);
        stock.buffered[0]++;
        stock.buffered[1] += 2;
        assertNull(first.pickup(stock));
        BatchReceipt second = BatchReceipt.record(stock, 1, 2, first);
        stock.buffered[0]++;
        stock.buffered[1] += 2;
        assertNull(second.pickup(stock));
        BatchReceipt third = BatchReceipt.record(stock, 1, 4, second);
        stock.buffered[0]++;
        assertNull(third.pickup(stock));
        stock.buffered[1] += 4;
        assertArrayEquals(new int[] { 3, 8 }, third.pickup(stock));
        stock.buffered[0]--;
        stock.held[0]++;
        assertNull(third.pickup(stock));
    }

    @Test
    public void changedBufferOrChestStartsAnIndependentReceipt() {
        for (int[] moved : new int[][] { { 1, 0 }, { 0, 1 }, { -1, 1 } }) {
            SupplyPlan stock = new SupplyPlan(new Pos(0, 2, 64, 1));
            stock.required[0] = 4;
            stock.required[1] = 4;
            BatchReceipt first = BatchReceipt.record(stock, 1, 2, null);
            stock.buffered[0] = 1 + moved[0];
            stock.held[0] = moved[1];
            stock.buffered[1] = 2;
            int bend = stock.missing(0);
            BatchReceipt next = BatchReceipt.record(stock, bend, 2, first);
            stock.buffered[0] += bend;
            stock.buffered[1] += 2;
            assertArrayEquals(new int[] { bend, 2 }, next.pickup(stock));
        }
    }

    @Test
    public void exchangeRequiresTheOfferedAmountAndRevision() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(37);
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(false, true, 10, 37, buf));
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(true, false, 11, 37, buf));
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(true, true, 9, 37, buf));
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, true, 10, 37, buf));
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(true, true, 10, 38, buf));
            buf.readerIndex(0);
            assertTrue(FabricationUI.InventoryTransfer.acceptsExchange(true, false, 10, 37, buf));
            buf.readerIndex(0);
            assertTrue(FabricationUI.InventoryTransfer.acceptsExchange(false, true, 11, 37, buf));
            buf.setIndex(0, 7);
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(true, true, 10, 37, buf));
            buf.setIndex(0, 8);
            buf.writeByte(1);
            assertFalse(FabricationUI.InventoryTransfer.acceptsExchange(true, true, 11, 37, buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void pickupRequiresItsOwnCommandAndExactRevision() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(29);
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, true, 9, 29, buf));
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, false, 9, 29, buf));
            assertTrue(FabricationUI.InventoryTransfer.accepts(true, true, 9, 29, buf));
            buf.readerIndex(0);
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, false, 8, 29, buf));
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, false, 7, 29, buf));
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, false, 8, 30, buf));
            buf.readerIndex(0);
            assertTrue(FabricationUI.InventoryTransfer.accepts(true, false, 8, 29, buf));
            buf.setIndex(0, 7);
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, false, 8, 29, buf));
            buf.setIndex(0, 8);
            buf.writeByte(1);
            assertFalse(FabricationUI.InventoryTransfer.accepts(true, false, 8, 29, buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void depositAcceptsOnlyTheQuotedRevision() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(17);
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, false, 6, 17, buf));
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, false, 7, 18, buf));
            buf.readerIndex(0);
            assertTrue(FabricationUI.InventoryTransfer.accepts(false, false, 7, 17, buf));
            buf.setIndex(0, 7);
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, false, 7, 17, buf));
            buf.setIndex(0, 8);
            buf.writeByte(1);
            assertFalse(FabricationUI.InventoryTransfer.accepts(false, false, 7, 17, buf));
        } finally {
            buf.release();
        }
    }

    @Test
    public void shoppingListUsesWholeCyclesAndRejectsIncompleteMessages() {
        assertEquals(0, MaterialList.runs(0, 2));
        assertEquals(1, MaterialList.runs(1, 2));
        assertEquals(2, MaterialList.runs(3, 2));
        assertEquals(22, MaterialList.runs(64, 3));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeByte(MaterialList.TAG);
            for (int n = 0; n <= 12; n++) {
                buf.setIndex(0, n + 1);
                assertNull(MaterialList.read(buf, 0));
                buf.writeByte(0);
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void bufferRoutesRejectExtraBytesAndUnquotedSlots() {
        BufferOffer empty = new BufferOffer(new Pos(0, 0, 64, 0), true);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int n = 0; n <= 14; n++) {
                buf.clear();
                buf.writeZero(n);
                assertNull(empty.request(1, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(2, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(6, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(7, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(8, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(9, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(10, 0, buf));
                buf.readerIndex(0);
                assertNull(empty.request(11, 0, buf));
            }
            for (int n : new int[] { 0, 1, 27, 28, 249, 250, 251, 252, 253, 255 }) {
                buf.clear();
                buf.writeZero(13)
                    .writeByte(n);
                assertNull(BufferOffer.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void inletCreditRequiresAnOccupiedInletAndARecipeTable() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int header : new int[] { 0, 1, 247, 248, 251, 252, 253, 254, 255 }) {
                buf.clear();
                buf.writeZero(12)
                    .writeBoolean(true)
                    .writeByte(247)
                    .writeByte(header);
                assertNull(BufferOffer.read(buf, 0));
                buf.setByte(12, 0);
                buf.readerIndex(0);
                assertNull(BufferOffer.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void localLotsRejectMissingRowsAndNestedSourceHeaders() {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int nested : new int[] { 0, 1, 240, 241, 242, 243, 244, 254, 255 }) {
                packet.clear();
                packet.writeInt(4)
                    .writeInt(64)
                    .writeInt(4)
                    .writeBoolean(false)
                    .writeByte(241);
                packet.writeInt(4)
                    .writeInt(64)
                    .writeInt(3)
                    .writeByte(nested);
                assertNull(BufferOffer.read(packet, 0));
            }
        } finally {
            packet.release();
        }
    }

    @Test
    public void poolingRequiresTwoDifferentAdjacentSourcesAndBothRows() {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int tag : new int[] { 242, 243, 244 }) {
                packet.clear();
                packet.writeInt(4)
                    .writeInt(64)
                    .writeInt(4)
                    .writeBoolean(false)
                    .writeByte(tag);
                for (int i = 0; i < 2; i++) packet.writeInt(4)
                    .writeInt(64)
                    .writeInt(3);
                packet.writeByte(1);
                assertNull(BufferOffer.read(packet, 0));
                packet.setInt(34, 6);
                packet.readerIndex(0);
                assertNull(BufferOffer.read(packet, 0));
                packet.setInt(34, 5);
                packet.readerIndex(0);
                assertNull(BufferOffer.read(packet, 0));
            }
        } finally {
            packet.release();
        }
    }

    @Test
    public void splitRequestsNeedBothAmountsAndAnOfferedSource() {
        BufferOffer split = new BufferOffer(new Pos(0, 0, 64, 0), true, new Pos(0, 1, 64, 1));
        BufferOffer gather = new BufferOffer(split.target, true, new Pos(0, 1, 64, 0), new Pos(0, 0, 64, 1));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int size = 0; size <= 13; size++) {
                for (int id = 1; id <= BufferOffer.COMBINE; id++) {
                    buf.clear();
                    buf.writeZero(size);
                    assertNull(split.request(id, 0, buf));
                    buf.readerIndex(0);
                    assertNull(gather.request(id, 0, buf));
                }
            }
            buf.clear();
            buf.writeZero(26)
                .writeByte(1);
            assertNull(BufferOffer.read(buf, 0));
        } finally {
            buf.release();
        }
    }

    @Test
    public void sharedStockIsDeductedOnceAfterRoundingBothRecipes() {
        int bend = FabricationPlan.cyclesForOutput(3, 16, 8);
        int wire = FabricationPlan.cyclesForOutput(10, 32, 8);
        assertEquals(3, BufferOffer.sharedShortfall(bend, wire, 2, 6));
        assertEquals(0, BufferOffer.sharedShortfall(bend, wire, 5, 6));
        assertEquals(-1, BufferOffer.sharedShortfall(bend, wire, 2, 2));
        assertEquals(64, BufferOffer.sharedShortfall(32, 32, 0, 64));
        assertEquals(-1, BufferOffer.sharedShortfall(32, 33, 0, 64));
        assertEquals(-1, BufferOffer.sharedShortfall(0, 2, 0, 4));
        assertEquals(-1, BufferOffer.sharedShortfall(2, -1, 0, 4));
        assertEquals(-1, BufferOffer.sharedShortfall(Integer.MAX_VALUE, 1, 0, 4));
    }

    @Test
    public void bothProductsNeedDistinctOutputSlotsAtTheSelectedCycleCounts() {
        for (int a = 1; a <= 64; a++) {
            for (int b = 1; b <= 64; b++) {
                assertTrue(FabricationPlan.separateOutputs(0, 0, a, 1, 0, b));
                assertFalse(FabricationPlan.separateOutputs(0, a - 1, a, 0, b - 1, b));
                assertTrue(FabricationPlan.separateOutputs(0, a, a, 0, 0, b));
                assertTrue(FabricationPlan.separateOutputs(0, 0, a, 0, b, b));
            }
        }
        assertFalse(FabricationPlan.separateOutputs(-1, 0, 1, 0, 1, 1));
        assertFalse(FabricationPlan.separateOutputs(1, 0, 0, 0, 0, 1));
    }

    @Test
    public void minimumOutputRequiresEnoughSpaceForTheLastWholeCycle() {
        assertEquals(3, FabricationPlan.cyclesForOutput(10, 24, 6));
        assertEquals(0, FabricationPlan.cyclesForOutput(10, 8, 2));
        assertEquals(0, FabricationPlan.cyclesForOutput(10, 11, 3));
        assertEquals(0, FabricationPlan.cyclesForOutput(Integer.MAX_VALUE, 64, 16));
        assertEquals(0, FabricationPlan.cyclesForOutput(1, 65, 1));
        assertEquals(0, FabricationPlan.cyclesForOutput(1, 4, 0));
        for (int perCycle = 1; perCycle <= 64; perCycle++) {
            for (int cycles = 1; cycles * perCycle <= 64; cycles++) {
                int maximum = cycles * perCycle;
                assertEquals(0, FabricationPlan.cyclesForOutput(0, maximum, cycles));
                assertEquals(0, FabricationPlan.cyclesForOutput(maximum + 1, maximum, cycles));
                for (int wanted = 1; wanted <= maximum; wanted++) {
                    int selected = FabricationPlan.cyclesForOutput(wanted, maximum, cycles);
                    assertTrue(
                        selected <= cycles && selected * perCycle >= wanted && (selected - 1) * perCycle < wanted);
                }
            }
        }
    }

    @Test
    public void onlyWholeCyclesWithRealOutputSpace() {
        assertEquals(64, FabricationPlan.outputCount(16, 1, 4, 64));
        assertEquals(0, FabricationPlan.outputCount(17, 1, 4, 64));
        assertEquals(0, FabricationPlan.outputCount(16, 1, 4, 16));
        assertEquals(6, FabricationPlan.outputCount(9, 3, 2, 64));
        assertEquals(0, FabricationPlan.outputCount(8, 3, 2, 64));
        assertEquals(0, FabricationPlan.outputCount(2, 0, 4, 64));
        assertEquals(0, FabricationPlan.outputCount(1, 1, Integer.MAX_VALUE, 64));
        assertEquals(0, FabricationPlan.outputCount(Integer.MAX_VALUE, 1, 1, 64));
    }

    @Test
    public void meteredLoadsLeaveWholeCycleRemaindersAndRespectItemLimits() {
        assertEquals(16, FabricationPlan.batch(64, 1, 4, 64));
        assertEquals(4, FabricationPlan.batch(64, 1, 4, 16));
        assertEquals(6, FabricationPlan.batch(8, 3, 1, 64));
        assertEquals(0, FabricationPlan.batch(2, 3, 1, 64));
        assertEquals(0, FabricationPlan.batch(64, 1, 65, 64));
        assertEquals(0, FabricationPlan.batch(64, Integer.MAX_VALUE, 1, 64));
    }

    @Test
    public void onlyWholeNumbersOfOriginalOperations() {
        assertTrue(FabricationPlan.wholeCycles(9, 6, 3));
        assertTrue(FabricationPlan.wholeCycles(16, 64, 16));
        assertTrue(FabricationPlan.wholeCycles(64, 64, 64));
        assertFalse(FabricationPlan.wholeCycles(6, 8, 3));
        assertFalse(FabricationPlan.wholeCycles(7, 8, 4));
        assertFalse(FabricationPlan.wholeCycles(6, 6, 0));
        assertFalse(FabricationPlan.wholeCycles(64, 64, 255));
        assertFalse(FabricationPlan.wholeCycles(65, 65, 1));
    }

    @Test
    public void transferPreviewExpiresAndRejectsInvalidClocksAndTruncatedOffers() {
        assertFalse(FabricationPair.Transfer.current(-1));
        assertTrue(FabricationPair.Transfer.current(0));
        assertTrue(FabricationPair.Transfer.current(600));
        assertFalse(FabricationPair.Transfer.current(601));
        FabricationPlan straight = new FabricationPlan(new Pos(0, 1, 64, 1));
        assertFalse(straight.suggest(3, 10));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeZero(12)
                .writeByte(135)
                .writeByte(3)
                .writeByte(10);
            assertNull(FabricationPlan.read(buf, 0));
        } finally {
            buf.release();
        }
    }

    @Test
    public void singleStockReservesWholeOtherCycles() {
        assertEquals(7, FabricationPlan.sharedLimit(10, 10, 1, 3, 1));
        assertEquals(2, FabricationPlan.sharedLimit(10, 10, 3, 2, 2));
        assertEquals(1, FabricationPlan.sharedLimit(10, 1, 1, 1, 1));
        assertEquals(0, FabricationPlan.sharedLimit(1, 1, 1, 1, 1));
        assertEquals(0, FabricationPlan.sharedLimit(10, 10, 1, Integer.MAX_VALUE, 2));
    }

    @Test
    public void directMachinePagesRequireARealLaneAndItsRow() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int tag : new int[] { 133, 134 }) {
                for (int lane : new int[] { 0, 1, 2, 255 }) {
                    buf.clear();
                    buf.writeZero(12)
                        .writeByte(tag)
                        .writeByte(lane);
                    assertNull(FabricationPlan.read(buf, 0));
                }
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void aSingleProducerRequiresExactlyOneShortage() {
        SupplyPlan stock = new SupplyPlan(new Pos(0, 2, 64, 1));
        stock.required[0] = 2;
        stock.required[1] = 3;
        assertFalse(stock.oneMachine());
        stock.held[0] = 1;
        stock.buffered[0] = 1;
        assertTrue(stock.oneMachine());
        assertEquals(0, stock.missing(0));
        assertEquals(3, stock.missing(1));
        stock.buffered[1] = 320;
        assertFalse(stock.oneMachine());
        assertEquals(0, stock.missing(1));
        stock.buffered[0] = 0;
        assertTrue(stock.oneMachine());
        assertEquals(1, stock.missing(0));
    }

    @Test
    public void manualGoalsRejectIncompleteQuotes() {
        FabricationPlan page = new FabricationPlan(new Pos(0, 0, 64, 0));
        assertFalse(page.suggestPair(1, 10));
        assertNull(page.goalRoute());
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int tag = 136; tag <= 152; tag++) {
                buf.clear();
                buf.writeZero(12)
                    .writeByte(tag)
                    .writeByte(1)
                    .writeByte(10);
                assertNull(FabricationPlan.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void pairedTransferFlagOnlyAppliesToCompleteQuotedRoutes() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int mode = 128; mode <= 255; mode++) {
                buf.clear();
                buf.writeByte(mode)
                    .writeByte(1)
                    .writeByte(3);
                FabricationPreset preset = FabricationPreset.read(buf);
                if (mode != 131 && mode != 132 && mode != 195 && mode != 196) {
                    assertNull(preset);
                    continue;
                }
                assertTrue(preset.fromTransfer());
                assertEquals(mode == 195 || mode == 196, preset.guarded());
                assertEquals(1, preset.bend);
                assertEquals(3, preset.wire);
                assertFalse(preset.validFor(new FabricationPlan(new Pos(0, 1, 64, 1))));
                buf.setIndex(0, 2);
                assertNull(FabricationPreset.read(buf));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void presetHintsRejectUnknownModesTruncationAndUnboundedCycles() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int[] bytes : new int[][] { {}, { 5 }, { 255 }, { 3 }, { 4, 1 }, { 3, 0, 2 }, { 3, 65, 1 },
                { 4, 3, 255 } }) {
                buf.clear();
                for (int value : bytes) buf.writeByte(value);
                assertNull(FabricationPreset.read(buf));
            }
            FabricationPlan straight = new FabricationPlan(new Pos(0, 1, 64, 1));
            buf.clear();
            buf.writeByte(3)
                .writeByte(1)
                .writeByte(64);
            assertFalse(
                FabricationPreset.read(buf)
                    .validFor(straight));
            for (int id : new int[] { 3, 4, 5, 6 }) {
                buf.clear();
                buf.writeLong(42);
                assertNull(FabricationUI.Command.read(straight, id, 42, buf));
                buf.clear();
                buf.writeLong(42)
                    .writeByte(1);
                assertNull(FabricationUI.Command.read(new FabricationPlan(straight.pos, 1), id, 42, buf));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void chargeOrdersNeedTheMatchingSectionAndExactBody() {
        FabricationPlan straight = new FabricationPlan(new Pos(0, 1, 64, 1));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            for (int id : new int[] { FabricationUI.ON_CHARGE, FabricationUI.ALTERNATE_ON_CHARGE,
                FabricationUI.TOTALS_ON_CHARGE, FabricationUI.REPEAT_ON_CHARGE }) {
                buf.clear();
                buf.writeLong(42);
                assertNull(FabricationUI.Command.read(straight, id, 42, buf));
                FabricationPlan single = new FabricationPlan(straight.pos, 1);
                assertNull(FabricationUI.Command.read(single, id, 42, buf));
                buf.writeByte(1)
                    .writeByte(2);
                assertNull(FabricationUI.Command.read(single, id, 42, buf));
            }
        } finally {
            buf.release();
        }
    }

    @Test
    public void rejectTruncatedOrEmptyPair() {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeZero(12);
            for (int i = 0; i < 2; i++) buf.writeByte(1)
                .writeZero(12);
            for (int n = 0; n <= 38; n++) {
                buf.setIndex(0, n);
                assertNull(FabricationPlan.read(buf, 0));
            }
        } finally {
            buf.release();
        }
    }
}
