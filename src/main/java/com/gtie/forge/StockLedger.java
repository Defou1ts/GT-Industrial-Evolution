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

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTSizeTracker;
import net.minecraft.nbt.NBTTagCompound;

/** Write-ahead receipts for one owner in one save. Never replay a receipt as a command. */
final class StockLedger {

    static final int LIMIT = 32;
    private final Path file;
    private final UUID owner;
    private byte[] previous;
    private final List<Entry> entries = new ArrayList<>();

    static final class Entry {

        final UUID operation;
        final ItemStack sample;
        final long storage, expected;
        String job;

        Entry(UUID operation, ItemStack sample, long storage, long expected, String job) {
            this.operation = operation;
            this.sample = sample.copy();
            this.storage = storage;
            this.expected = expected;
            this.job = job;
        }
    }

    static StockLedger open(EntityPlayer player) throws IOException {
        UUID owner = player.getUniqueID();
        File target = player.worldObj.getSaveHandler()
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
            entries.add(new Entry(operation, sample, row.getLong("storage"), expected, job));
        }
    }

    Entry find(ItemStack item) {
        for (Entry entry : entries) if (StockTargets.matches(entry.sample, item)) return entry;
        return null;
    }

    List<Entry> unlisted(long storage, StockTargets targets) {
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.storage != storage) continue;
            boolean listed = false;
            for (StockTargets.Target row : targets.rows) listed |= StockTargets.matches(entry.sample, row.sample);
            if (!listed) result.add(entry);
        }
        return result;
    }

    boolean full() {
        return entries.size() >= LIMIT;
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
