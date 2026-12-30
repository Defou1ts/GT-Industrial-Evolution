package com.gtie.forge;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.ToIntFunction;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/** Write-ahead receipts for one owner in one save. Never replay a receipt as a command. */
final class StockLedger {

    static final int LIMIT = 32;
    private final Path file;
    private final UUID owner;
    private byte[] previous;
    private final List<Entry> entries = new ArrayList<>();

    // The server thread can receive a CPU notification while the owner has a stock window open.
    private static long notifications;
    private final long observed = notifications;

    boolean stale() {
        return observed != notifications;
    }

    enum Outcome {
        UNOBSERVED,
        WATCHING,
        COMPLETE,
        CANCELLED,
        CONFLICT
    }

    static final class Entry {

        final UUID operation;
        final ItemStack sample;
        final long storage, expected;
        String job;
        // The stock threshold also includes pre-existing stock and other jobs. Zero means a legacy lot of unknown size.
        int ordered, observed;
        Outcome outcome = Outcome.UNOBSERVED;

        Entry(UUID operation, ItemStack sample, long storage, long expected, String job) {
            this.operation = operation;
            this.sample = sample.copy();
            this.storage = storage;
            this.expected = expected;
            this.job = job;
        }
    }

    static StockLedger open(EntityPlayer player) throws IOException {
        return open(player.worldObj, player.getUniqueID());
    }

    static StockLedger open(World world, UUID owner) throws IOException {
        File target = world.getSaveHandler()
            .getMapFileFromName("gtie_stock_orders_" + owner);
        require(target != null);
        return new StockLedger(target.toPath(), owner);
    }

    StockLedger(Path file, UUID owner) throws IOException {
        this.file = file;
        this.owner = owner;
        if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
        require(Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= 262144);
        previous = Files.readAllBytes(file);
        NBTTagCompound root = CompressedStreamTools.func_152457_a(previous, new NBTSizeTracker(1048576));
        int count = root.getInteger("count");
        require(
            root.hasKey("version", 3) && root.getInteger("version") == 1
                && owner.toString()
                    .equals(root.getString("owner"))
                && root.hasKey("count", 3)
                && count >= 0
                && count <= LIMIT);
        for (int i = 0; i < count; i++) {
            NBTTagCompound row = root.getCompoundTag("entry" + i);
            ItemStack sample = StockTargets.decode(row);
            long expected = row.getLong("expected");
            String job = row.getString("job");
            require(
                StockTargets.allowed(sample) && find(sample) == null
                    && row.hasKey("storage", 4)
                    && row.hasKey("expected", 4)
                    && expected > 0
                    && expected <= StockTargets.MAX_GOAL * 2L
                    && row.hasKey("job", 8)
                    && job.length() <= 128);
            UUID operation;
            try {
                operation = UUID.fromString(row.getString("operation"));
            } catch (IllegalArgumentException malformed) {
                throw new IOException("Invalid GTIE order ID", malformed);
            }
            Entry entry = new Entry(operation, sample, row.getLong("storage"), expected, job);
            if (row.hasKey("outcome")) {
                require(row.hasKey("outcome", 8) && !job.isEmpty());
                try {
                    entry.outcome = Outcome.valueOf(row.getString("outcome"));
                } catch (IllegalArgumentException malformed) {
                    throw new IOException("Unknown GTIE job outcome", malformed);
                }
            }
            if (row.hasKey("ordered") || row.hasKey("observed")) {
                require(row.hasKey("ordered", 3) && row.hasKey("observed", 3) && entry.outcome != Outcome.UNOBSERVED);
                entry.ordered = row.getInteger("ordered");
                entry.observed = row.getInteger("observed");
                require(validLot(expected, entry.ordered, entry.observed));
            }
            entries.add(entry);
        }
    }

    Entry find(ItemStack item) {
        for (Entry entry : entries) if (StockTargets.matches(entry.sample, item)) return entry;
        return null;
    }

    List<Entry> deliveries(long storage, StockTargets targets, StockPlan[] plans) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.storage != storage) continue;
            StockPlan listed = null;
            for (int i = 0; i < plans.length; i++) {
                if (StockTargets.matches(entry.sample, targets.rows.get(i).sample)) listed = plans[i];
            }
            // Listed completions at the expected level retire automatically. Short ones need an explicit check.
            if (listed == null || entry.outcome == Outcome.CANCELLED
                || entry.ordered > 0 && (entry.outcome == Outcome.WATCHING
                    || entry.outcome == Outcome.COMPLETE && listed.held < entry.expected))
                result.add(entry);
        }
        return result;
    }

    Entry unobserved(long storage, String job) {
        for (Entry entry : entries) {
            if (entry.storage == storage && entry.outcome == Outcome.UNOBSERVED && entry.job.equals(job)) return entry;
        }
        return null;
    }

    int remaining() {
        return LIMIT - entries.size();
    }

    boolean full() {
        return remaining() <= 0;
    }

    Entry reserve(ItemStack item, long storage, long expected) throws IOException {
        require(
            !full() && find(item) == null
                && StockTargets.allowed(item)
                && expected > 0
                && expected <= StockTargets.MAX_GOAL * 2L);
        Entry entry = new Entry(UUID.randomUUID(), item, storage, expected, "");
        entries.add(entry);
        save();
        return entry;
    }

    void accepted(Entry entry, String id) throws IOException {
        require(entries.contains(entry) && entry.job.isEmpty() && id != null && !id.isEmpty() && id.length() <= 128);
        entry.job = id;
        save();
    }

    static boolean validLot(long expected, long ordered, int observed) {
        return ordered > 0 && ordered <= StockTargets.MAX_GOAL
            && ordered <= expected
            && observed >= 0
            && observed < ordered;
    }

    void watching(Entry entry, long ordered) throws IOException {
        require(entries.contains(entry) && !entry.job.isEmpty() && entry.outcome == Outcome.UNOBSERVED);
        require(ordered == 0 || validLot(entry.expected, ordered, 0));
        entry.ordered = (int) ordered;
        entry.outcome = Outcome.WATCHING;
        save();
    }

    // At most one write per authorized refresh. Re-reading a CPU after restart cannot credit its output twice.
    void recordProgress(long storage, ToIntFunction<Entry> progress) throws IOException {
        boolean changed = false;
        for (Entry entry : entries) {
            if (entry.storage != storage || entry.outcome != Outcome.WATCHING || entry.ordered == 0) continue;
            int received = progress.applyAsInt(entry);
            if (received <= entry.observed || received >= entry.ordered) continue;
            entry.observed = received;
            changed = true;
        }
        if (changed) save();
    }

    boolean finish(UUID operation, long storage, String job, ItemStack output, long count, boolean cancelled)
        throws IOException {
        for (Entry entry : entries) {
            if (!entry.operation.equals(operation) || entry.storage != storage
                || !entry.job.equals(job)
                || entry.job.isEmpty()
                || entry.outcome == Outcome.UNOBSERVED) continue;
            if (!cancelled && (count <= 0 || count > entry.expected
                || entry.ordered > 0 && count != entry.ordered
                || !StockTargets.matches(entry.sample, output))) return false;
            Outcome result = cancelled ? Outcome.CANCELLED : Outcome.COMPLETE;
            if (entry.outcome == result || entry.outcome == Outcome.CONFLICT) return false;
            entry.outcome = entry.outcome == Outcome.WATCHING ? result : Outcome.CONFLICT;
            save();
            notifications++;
            return true;
        }
        return false;
    }

    void retire(Entry entry) throws IOException {
        require(entries.remove(entry));
        save();
    }

    private void save() throws IOException {
        NBTTagCompound root = new NBTTagCompound();
        root.setInteger("version", 1);
        root.setString("owner", owner.toString());
        root.setInteger("count", entries.size());
        int i = 0;
        for (Entry entry : entries) {
            NBTTagCompound row = StockTargets.encode(entry.sample);
            row.setString("operation", entry.operation.toString());
            row.setLong("storage", entry.storage);
            row.setLong("expected", entry.expected);
            row.setString("job", entry.job);
            if (entry.outcome != Outcome.UNOBSERVED) row.setString("outcome", entry.outcome.name());
            if (entry.ordered > 0) {
                row.setInteger("ordered", entry.ordered);
                row.setInteger("observed", entry.observed);
            }
            root.setTag("entry" + i++, row);
        }
        require(
            previous == null ? Files.notExists(file, LinkOption.NOFOLLOW_LINKS)
                : Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) == previous.length
                    && Arrays.equals(previous, Files.readAllBytes(file)));
        byte[] encoded = CompressedStreamTools.compress(root);
        require(encoded.length <= 262144);
        Path temp = Files.createTempFile(file.getParent(), "gtie_stock_", ".tmp");
        try {
            Files.write(temp, encoded);
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            previous = encoded;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void require(boolean condition) throws IOException {
        if (!condition) throw new IOException("Unsafe or inconsistent GTIE order ledger");
    }
}
