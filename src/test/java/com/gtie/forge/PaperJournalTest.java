package com.gtie.forge;

import static com.gtie.forge.PaperJournal.State.*;
import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.UUID;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public class PaperJournalTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();
    private final UUID player = new UUID(4, 4);
    private Path world, file;
    private int items;

    @Before
    public void setUp() throws IOException {
        world = folder.getRoot()
            .toPath();
        file = folder.newFolder("data")
            .toPath()
            .resolve("gtiesmoke-paper-" + player + ".journal");
    }

    private PaperJournal journal() {
        return new PaperJournal(world, player);
    }

    @Test
    public void reservationPrecedesGrantAndBlocksReentry() {
        assertEquals(AVAILABLE, journal().state());
        journal().issue(() -> {
            locked(PENDING);
            items++;
        });
        locked(ISSUED);
        assertEquals(1, items);
        assertTrue(new PaperJournal(world, new UUID(4, 5)).available());
    }

    @Test
    public void interruptedBeforeInsertion() {
        interrupt(false);
    }

    @Test
    public void interruptedAfterInsertion() {
        interrupt(true);
    }

    private void interrupt(boolean inserted) {
        RuntimeException stop = new RuntimeException("injected interruption");
        RuntimeException failure = assertThrows(RuntimeException.class, () -> journal().issue(() -> {
            if (inserted) items++;
            throw stop;
        }));
        assertSame(stop, failure);
        locked(PENDING);
        assertEquals(inserted ? 1 : 0, items);
    }

    @Test
    public void corruptAndFutureRecordsCannotBeReplaced() throws IOException {
        journal().issue(() -> items++);
        byte[] complete = Files.readAllBytes(file);
        byte[] future = complete.clone();
        future[0] = '2';
        for (byte[] broken : new byte[][] { {}, future, Arrays.copyOf(complete, complete.length - 1),
            Arrays.copyOf(complete, complete.length + 1) }) {
            Files.write(file, broken);
            locked(BLOCKED);
            assertArrayEquals(broken, Files.readAllBytes(file));
        }
        assertEquals(1, items);
    }

    @Test
    public void missingStorageAndWrongOwnerAreBlocked() throws IOException {
        PaperJournal absent = new PaperJournal(world.resolve("absent"), player);
        assertEquals(BLOCKED, absent.state());
        assertThrows(IllegalStateException.class, () -> absent.issue(() -> items++));
        UUID other = new UUID(4, 5);
        new PaperJournal(world, other).issue(() -> items++);
        Files.copy(file.resolveSibling("gtiesmoke-paper-" + other + ".journal"), file);
        locked(BLOCKED);
        assertEquals(1, items);
    }

    private void locked(PaperJournal.State expected) {
        PaperJournal reopened = journal();
        assertEquals(expected, reopened.state());
        assertFalse(reopened.available());
        assertThrows(IllegalStateException.class, () -> reopened.issue(() -> items++));
    }
}
