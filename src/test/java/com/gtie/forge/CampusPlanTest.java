package com.gtie.forge;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusPlan.Mark;
import com.gtie.forge.Survey.Cell;

import io.netty.buffer.Unpooled;

public final class CampusPlanTest {

    private static Pos pos(int x, int y, int z) {
        return new Pos(-1, x, y, z);
    }

    private static final Pos FIRST = pos(-1, 80, 16);

    @Test
    public void firstClickNotMinimumCornerAndAllInclusiveBounds() {
        CampusPlan plan = CampusPlan.start(FIRST);
        assertEquals("E5", CampusPlan.label(plan.sector(-1, 16)));
        assertEquals(-16, plan.x(40));
        assertEquals(16, plan.z(40));
        assertEquals("A1", CampusPlan.label(0));
        assertEquals(-80, plan.x(0));
        assertEquals(-48, plan.z(0));
        assertEquals("I9", CampusPlan.label(80));
        assertEquals(63, plan.x(80) + 15);
        assertEquals(95, plan.z(80) + 15);
        for (int i = 0; i < 81; i++) {
            for (int dx = 0; dx < 16; dx++)
                for (int dz = 0; dz < 16; dz++) assertEquals(i, plan.sector(plan.x(i) + dx, plan.z(i) + dz));
            assertEquals(i, CampusView.hit(17 + (i % 9) * 18, 14 + (i / 9) * 18, false));
        }
        assertEquals(-1, CampusView.hit(179, 14, false));
        assertEquals(-1, CampusView.hit(16, 14, false));
        assertEquals(-1, plan.sector(-81, -48));
        assertEquals(-1, plan.sector(63, 96));
        assertNull(CampusPlan.start(pos(29999999, 0, 0)));
        assertNull(CampusPlan.start(pos(-30000000, 0, 0)));
        assertNull(plan.attach(Survey.capture(new Pos(0, 0, 64, 0), new Pos(0, 0, 64, 0), p -> Cell.AIR), "A"));
        assertNull(plan.attach(Survey.capture(pos(63, 80, 95), pos(64, 80, 95), p -> Cell.AIR), "A"));
    }

    @Test
    public void adjacentPagesAndSeamAreReplacedWithoutDoubleCounting() {
        CampusPlan initial = CampusPlan.start(FIRST);
        Survey west = Survey.capture(FIRST, pos(-16, 81, 31), p -> Cell.AIR);
        Survey east = Survey.capture(pos(0, 80, 16), pos(15, 81, 31), p -> Cell.BLOCK);
        Survey seam = Survey.capture(
            pos(-2, 80, 16),
            pos(1, 80, 31),
            p -> p.x == -1 ? Cell.PRIVATE : p.x == 0 ? Cell.UNKNOWN : p.z == 31 ? Cell.UNSUPPORTED : Cell.ACTIVE);
        NBTTagCompound owner = new NBTTagCompound();
        NBTTagCompound old = new NBTTagCompound();
        old.setIntArray(PlatformDraft.KEY, new int[] { 1, -1, -16, 80, 16, 2, 2 });
        owner.setTag("PlayerPersisted", old);
        int[] deck = PlatformDraft.read(owner)
            .encode();
        CampusPlan a = initial.attach(west, "Цех 1");
        assertTrue(initial.store(owner, a));
        assertFalse(initial.store(owner, initial.attach(east, "Other")));
        CampusPlan b = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertEquals("Цех 1", b.name);
        assertEquals("F5", CampusPlan.label(b.sector(0, 16)));
        assertEquals(256, b.slice(east, 80).saved);
        assertEquals(256, b.slice(east, 80).total);
        assertEquals(Mark.HISTORY, b.mark(east, -1, 80, 16));
        assertEquals(Mark.PAGE, b.mark(east, 0, 80, 16));
        assertEquals(Mark.UNSEEN, b.mark(east, 16, 80, 16));
        CampusPlan pair = b.attach(east, b.name);
        assertTrue(b.store(owner, pair));
        CampusPlan.Slice layer = pair.slice(seam, 80);
        assertEquals(30, layer.total);
        assertEquals(448, layer.saved);
        assertEquals(15, layer.overlap[40]);
        assertEquals(15, layer.overlap[41]);
        assertEquals(16, layer.restricted[40]);
        assertEquals(17, layer.unknown[41]);
        assertEquals(Mark.OVERLAP, pair.mark(seam, -2, 80, 16));
        assertEquals(Mark.PRIVATE, pair.mark(seam, -1, 80, 16));
        assertEquals(Mark.UNKNOWN, pair.mark(seam, 0, 80, 16));
        CampusPlan joined = pair.attach(seam, pair.name);
        assertTrue(pair.store(owner, joined));
        assertFalse(pair.store(owner, joined));
        CampusPlan restored = CampusPlan.read((NBTTagCompound) owner.copy(), null);
        assertEquals(3, restored.revision);
        Survey remote = Survey.capture(pos(63, 80, 95), pos(63, 80, 95), p -> Cell.PRIVATE);
        assertEquals(478, restored.slice(remote, 80).saved);
        assertEquals(512, restored.slice(remote, 81).saved);
        assertEquals(Mark.UNSEEN, restored.mark(remote, -1, 80, 16));
        assertEquals(Mark.HISTORY, restored.mark(remote, -1, 81, 16));
        assertArrayEquals(
            deck,
            PlatformDraft.read(owner)
                .encode());
        assertNull(CampusPlan.read(new NBTTagCompound(), null));
        old.getCompoundTag(CampusPlan.KEY)
            .setIntArray("coverage", new int[] { 99 });
        assertNull(CampusPlan.read(owner, initial));
        assertFalse(initial.store(owner, a));
    }

    @Test
    public void boundedCheckRejectsStaleAccessWithoutRereadingNeighbors() {
        Survey page = Survey.capture(pos(-16, 0, 0), pos(15, 7, 31), p -> Cell.ACTIVE);
        CampusSync.Check check = new CampusSync.Check(page);
        int[] n = { 0 };
        for (int i = 1; i <= 32; i++) {
            assertEquals(i == 32, check.advance(p -> {
                n[0]++;
                assertTrue(p.x >= -16 && p.x <= 15 && p.z >= 0 && p.z <= 31 && p.y >= 0 && p.y <= 7);
                return Cell.IDLE.ordinal();
            }));
            assertEquals(256 * i, n[0]);
        }
        assertFalse(check.stale);
        CampusSync.Check lost = new CampusSync.Check(page);
        assertFalse(lost.advance(p -> Cell.ACTIVE.ordinal()));
        assertTrue(lost.advance(p -> Cell.PRIVATE.ordinal()));
        assertTrue(lost.stale);
    }

    @Test
    public void cappedSparseIndexAndStrictMessages() {
        CampusPlan plan = CampusPlan.start(FIRST);
        for (int base = 0; base < 128; base += 16) {
            Survey page = Survey.capture(pos(-16, base, 16), pos(15, base + 15, 31), p -> Cell.AIR);
            plan = plan.attach(page, "ABCDEFGHIJKL");
            assertNotNull(plan);
        }
        assertNull(plan.attach(Survey.capture(pos(0, 128, 16), pos(0, 128, 16), p -> Cell.AIR), plan.name));
        assertEquals(CampusPlan.MAX_INTS, plan.encode().length);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            CampusSync.write(buf, plan, 9);
            assertEquals(9269, buf.readableBytes());
            assertEquals(9, buf.readLong());
            assertArrayEquals(
                plan.encode(),
                CampusSync.read(buf)
                    .encode());
            buf.clear();
            buf.writeLong(9);
            PlatformBook.writeName(buf, "A");
            assertNotNull(CampusSync.decode(2, buf));
            buf.readerIndex(0);
            buf.writeInt(5);
            assertNull(CampusSync.decode(2, buf));
            buf.readerIndex(0);
            assertNull(CampusSync.decode(1, buf));
            buf.clear();
            CampusSync.write(buf, plan, 9);
            buf.readLong();
            buf.writeByte(0);
            assertNull(CampusSync.read(buf));
        } finally {
            buf.release();
        }
        int[] invalid = plan.encode();
        invalid[14] = invalid[5];
        assertNull(CampusPlan.decode(invalid, plan.name));
        assertNull(CampusPlan.decode(new int[CampusPlan.MAX_INTS + 1], plan.name));
    }
}
