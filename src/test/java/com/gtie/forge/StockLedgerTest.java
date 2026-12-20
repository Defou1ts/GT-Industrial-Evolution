package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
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
