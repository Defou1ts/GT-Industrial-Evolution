package com.gtie.forge;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.UUID;

/** Test-only write-ahead record for the paper quest, independent of BQ and the player file. */
final class PaperJournal {

    enum State {
        AVAILABLE,
        PENDING,
        ISSUED,
        BLOCKED
    }

    private static final byte[] ISSUED = "ISSUED\n".getBytes(StandardCharsets.US_ASCII);
    private final Path file;
    private final byte[] pending;

    PaperJournal(Path world, UUID player) {
        file = world.resolve("data")
            .resolve("gtiesmoke-paper-" + player + ".journal");
        pending = ("1\n" + PaperReceipt.QUEST + "\n" + player + "\nPENDING\n").getBytes(StandardCharsets.US_ASCII);
    }

    boolean available() {
        return Files.isDirectory(file.getParent(), LinkOption.NOFOLLOW_LINKS)
            && Files.notExists(file, LinkOption.NOFOLLOW_LINKS);
    }

    // Diagnostic only. Even a truncated or unrecognized record prevents another payout.
    State state() {
        if (available()) return State.AVAILABLE;
        if (!Files.isDirectory(file.getParent(), LinkOption.NOFOLLOW_LINKS)
            || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return State.BLOCKED;
        try (FileChannel in = FileChannel.open(file, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            long size = in.size();
            if (size != pending.length && size != pending.length + ISSUED.length) return State.BLOCKED;
            ByteBuffer actual = ByteBuffer.allocate((int) size);
            while (actual.hasRemaining()) {
                if (in.read(actual) <= 0) return State.BLOCKED;
            }
            if (Arrays.equals(actual.array(), pending)) return State.PENDING;
            byte[] complete = ByteBuffer.allocate(pending.length + ISSUED.length)
                .put(pending)
                .put(ISSUED)
                .array();
            return Arrays.equals(actual.array(), complete) ? State.ISSUED : State.BLOCKED;
        } catch (IOException unreadable) {
            return State.BLOCKED;
        }
    }

    void issue(Runnable grant) {
        if (!available()) throw new IllegalStateException("Paper claim is locked");
        // Never reuse an existing record, even if another request appeared after the preflight.
        try (FileChannel out = FileChannel.open(file, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            append(out, pending);
            grant.run();
            append(out, ISSUED);
        } catch (IOException failure) {
            // Propagate failure before QuestInstance can mark a failed reward as claimed.
            throw new UncheckedIOException(failure);
        }
    }

    private static void append(FileChannel out, byte[] record) throws IOException {
        ByteBuffer data = ByteBuffer.wrap(record);
        while (data.hasRemaining()) {
            if (out.write(data) <= 0) throw new IOException("Short paper journal write");
        }
        out.force(true);
    }
}
