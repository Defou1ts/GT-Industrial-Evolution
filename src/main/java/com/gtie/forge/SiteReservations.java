package com.gtie.forge;

import java.util.Arrays;
import java.util.function.Function;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** Personal planning exclusions, independent of the active design and every named copy. No land claims. */
final class SiteReservations {

    static final int LIMIT = 8;
    static final String KEY = "gtieArchitectSites";
    static final SiteReservations EMPTY = new SiteReservations(new PlatformDraft[0]);
    private final PlatformDraft[] sites;

    private SiteReservations(PlatformDraft[] sites) {
        this.sites = sites;
    }

    PlatformDraft site(int index) {
        return sites[index];
    }

    int size() {
        return sites.length;
    }

    // The Y coordinate selects the reference plane. Protect the entire column, including future headroom.
    PlatformDraft intersecting(PlatformDraft area) {
        if (area == null || area == PlatformDraft.EMPTY) return null;
        for (PlatformDraft site : sites) {
            if (site.corner.dimension == area.corner.dimension && site.corner.x < area.corner.x + area.width
                && area.corner.x < site.corner.x + site.width
                && site.corner.z < area.corner.z + area.depth
                && area.corner.z < site.corner.z + site.depth) return site;
        }
        return null;
    }

    boolean contains(int dimension, int x, int z) {
        for (PlatformDraft site : sites) {
            Pos c = site.corner;
            if (c.dimension == dimension && x >= c.x && x < c.x + site.width && z >= c.z && z < c.z + site.depth)
                return true;
        }
        return false;
    }

    static boolean visible(Survey page, PlatformDraft area, Function<Pos, Cell> verify) {
        if (area == null || !area.fits(page)) return false;
        Pos c = area.corner;
        for (int x = c.x; x < c.x + area.width; x++) {
            for (int z = c.z; z < c.z + area.depth; z++) {
                Cell cell = page.at(x - page.origin.x, c.y - page.origin.y, z - page.origin.z);
                if (cell == Cell.PRIVATE || cell == Cell.UNKNOWN || cell == Cell.UNSUPPORTED) return false;
                if (verify != null && verify.apply(new Pos(c.dimension, x, c.y, z)) != cell) return false;
            }
        }
        return true;
    }

    SiteReservations with(PlatformDraft area, boolean release) {
        if (area == null || area == PlatformDraft.EMPTY) return null;
        area = area.withStyle(0)
            .withFinish(PlatformDraft.Finish.COBBLE);
        PlatformDraft existing = intersecting(area);
        if (release) {
            if (!area.same(existing)) return null;
            PlatformDraft[] remaining = new PlatformDraft[sites.length - 1];
            int n = 0;
            for (PlatformDraft site : sites) if (site != existing) remaining[n++] = site;
            return new SiteReservations(remaining);
        }
        if (existing != null || sites.length >= LIMIT) return null;
        PlatformDraft[] updated = Arrays.copyOf(sites, sites.length + 1);
        updated[sites.length] = area;
        return new SiteReservations(updated);
    }

    private int[] encode() {
        int[] raw = new int[1 + 7 * sites.length];
        raw[0] = 1;
        for (int i = 0; i < sites.length; i++) System.arraycopy(sites[i].encode(), 0, raw, 1 + 7 * i, 7);
        return raw;
    }

    private static SiteReservations decode(int[] raw) {
        if (raw.length < 1 || raw[0] != 1 || raw.length > 1 + LIMIT * 7 || (raw.length - 1) % 7 != 0) return null;
        SiteReservations result = EMPTY;
        for (int i = 1; i < raw.length; i += 7) {
            result = result.with(PlatformDraft.decode(Arrays.copyOfRange(raw, i, i + 7)), false);
            if (result == null) return null;
        }
        return result;
    }

    static SiteReservations read(NBTTagCompound data) {
        if (data.hasKey(EntityPlayer.PERSISTED_NBT_TAG) && !data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            return null;
        NBTTagCompound player = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (!player.hasKey(KEY)) return EMPTY;
        return player.hasKey(KEY, 11) ? decode(player.getIntArray(KEY)) : null;
    }

    boolean current(NBTTagCompound data) {
        SiteReservations old = read(data);
        return old != null && Arrays.equals(encode(), old.encode());
    }

    boolean update(NBTTagCompound data, PlatformDraft area, boolean release) {
        SiteReservations next = with(area, release);
        if (next == null || !current(data)) return false;
        NBTTagCompound player = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (next.size() == 0) player.removeTag(KEY);
        else player.setIntArray(KEY, next.encode());
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, player);
        return true;
    }

    void write(PacketBuffer out) {
        out.writeByte(size());
        for (PlatformDraft site : sites) for (int value : site.encode()) out.writeInt(value);
    }

    static SiteReservations read(PacketBuffer in) {
        if (!in.isReadable()) return null;
        int count = in.readUnsignedByte();
        if (count > LIMIT || in.readableBytes() < 28 * count) return null;
        int[] raw = new int[1 + 7 * count];
        raw[0] = 1;
        for (int i = 1; i < raw.length; i++) raw[i] = in.readInt();
        return decode(raw);
    }
}
