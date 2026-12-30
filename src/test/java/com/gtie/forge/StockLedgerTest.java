package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.gtie.forge.StockLedger.Outcome;
import com.gtie.forge.StockUI.Line;

public class StockLedgerTest {

    @Rule
    public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void damagedOrForeignDataCannotBecomeAnEmptyQueue() throws Exception {
        Path file = folder.newFile()
            .toPath();
        UUID owner = UUID.randomUUID();
        NBTTagCompound root = new NBTTagCompound();
        root.setString("owner", owner.toString());
        root.setInteger("version", 1);
        root.setInteger("count", 0);
        Files.write(file, CompressedStreamTools.compress(root));
        new StockLedger(file, owner);
        rejected(file, UUID.randomUUID());
        root.setInteger("version", 2);
        Files.write(file, CompressedStreamTools.compress(root));
        rejected(file, owner);
        root.setInteger("version", 1);
        root.setInteger("count", 1);
        Files.write(file, CompressedStreamTools.compress(root));
        rejected(file, owner);
        Files.write(file, new byte[] { 1, 2, 3 });
        rejected(file, owner);
        Files.write(file, new byte[262145]);
        rejected(file, owner);
    }

    @Test
    public void missingJobDoesNotProveDelivery() {
        assertEquals(Line.TRACKED, StockDelivery.status(Outcome.WATCHING, true, true, 12, 4, 16, 0));
        assertEquals(Line.TRACKED, StockDelivery.status(Outcome.WATCHING, true, true, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, 15, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, 16, 1, 16, 0));
        assertEquals(Line.FILLED, StockDelivery.status(Outcome.COMPLETE, false, true, 16, 0, 16, 0));
        assertEquals(Line.FILLED, StockDelivery.status(Outcome.COMPLETE, false, true, Long.MAX_VALUE, 0, 1999998, 0));
    }

    @Test
    public void requireExactCompletionAndFreshCountsBeforeClearingBelowThreshold() {
        // The expected threshold includes earlier stock. The confirmed lot is only 6.
        for (int held : new int[] { 0, 1, 15 }) {
            assertEquals(Line.COMPLETE_SHORT, StockDelivery.status(Outcome.COMPLETE, false, true, held, 0, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, held, 0, 16, 0));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, true, true, held, 0, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, false, held, 0, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, held, 1, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, held, -1, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.CONFLICT, false, true, held, 0, 16, 6));
            assertEquals(Line.CHECK, StockDelivery.status(Outcome.WATCHING, false, true, held, 0, 16, 6));
        }
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, -1, 0, 16, 6));
        assertEquals(Line.FILLED, StockDelivery.status(Outcome.COMPLETE, false, true, 16, 0, 16, 6));
        int code = Line.COMPLETE_SHORT.ordinal();
        assertFalse(StockDelivery.validReport(16, 0, -1, code));
        assertFalse(StockDelivery.validReport(16, 6, 5, code));
        assertTrue(StockDelivery.validReport(16, 6, 6, code));
    }

    @Test
    public void uncertainIntentOrCoverageKeepsTheLock() {
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.UNOBSERVED, false, true, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, false, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, 16, -1, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, false, true, -1, 0, 16, 0));
    }

    @Test
    public void equalStockCannotTurnACancellationOrMissingNotificationIntoDelivery() {
        assertEquals(Line.CANCELLED, StockDelivery.status(Outcome.CANCELLED, false, true, 16, 0, 16, 0));
        assertEquals(Line.CANCELLED, StockDelivery.status(Outcome.CANCELLED, false, true, 0, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.CANCELLED, true, true, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.CANCELLED, false, true, 16, 2, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.WATCHING, false, true, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.CONFLICT, false, true, 16, 0, 16, 0));
        assertEquals(Line.CHECK, StockDelivery.status(Outcome.COMPLETE, true, true, 16, 0, 16, 0));
    }

    @Test
    public void snapshotsAreAbsoluteAndCannotProveCompletion() {
        assertEquals(0, StockDelivery.progress(42, 0, 42));
        assertEquals(6, StockDelivery.progress(42, 0, 36));
        assertEquals(6, StockDelivery.progress(42, 6, 36));
        assertEquals(12, StockDelivery.progress(42, 6, 30));
        assertEquals(-1, StockDelivery.progress(42, 6, 37));
        assertEquals(-1, StockDelivery.progress(42, 6, 0));
        assertEquals(-1, StockDelivery.progress(42, 0, Long.MAX_VALUE));
        assertEquals(-1, StockDelivery.progress(42, 0, -1));
        assertEquals(-1, StockDelivery.progress(0, 0, 1));
    }

    @Test
    public void rejectImpossibleLotsAndProgressOnDiskAndWire() {
        assertTrue(StockLedger.validLot(128, 42, 6));
        assertFalse(StockLedger.validLot(128, 129, 0));
        assertFalse(StockLedger.validLot(128, 42, 42));
        assertFalse(StockLedger.validLot(128, 42, -1));
        assertFalse(StockLedger.validLot(1999998, 1000000, 0));
        assertTrue(StockDelivery.validReport(128, 0, -1, Line.TRACKED.ordinal()));
        assertFalse(StockDelivery.validReport(128, 0, 0, Line.TRACKED.ordinal()));
        assertFalse(StockDelivery.validReport(128, 42, 42, Line.TRACKED.ordinal()));
        assertFalse(StockDelivery.validReport(128, 42, 41, Line.FILLED.ordinal()));
        assertTrue(StockDelivery.validReport(128, 42, 42, Line.FILLED.ordinal()));
        assertFalse(StockDelivery.validReport(128, 42, 42, Line.CANCELLED.ordinal()));
        assertTrue(StockDelivery.validReport(128, 42, 1, Line.CANCELLED.ordinal()));
        assertTrue(StockDelivery.validReport(128, 42, -1, Line.CANCELLED.ordinal()));
    }

    private static void rejected(Path file, UUID owner) throws Exception {
        byte[] original = Files.readAllBytes(file);
        try {
            new StockLedger(file, owner);
            fail("accepted unreadable order data");
        } catch (IOException expected) {
            assertArrayEquals(original, Files.readAllBytes(file));
        }
    }
}
