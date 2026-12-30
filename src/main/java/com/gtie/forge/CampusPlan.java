package com.gtie.forge;

import java.util.Arrays;
import java.util.BitSet;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

/** A private index of where the player surveyed. A bit is never proof of air, a material or a permission. */
final class CampusPlan {

    static final int SIDE = 9, COUNT = SIDE * SIDE, CENTER = 40, LIMIT = 256;
    static final String KEY = "gtieCampus";
    private static final int VERSION = 1, HEADER = 5, STRIDE = 9;
    static final int MAX_INTS = HEADER + STRIDE * LIMIT;

    final int dimension, west, north, revision;
    final String name;
    final CampusFloors floors;
    // One key per nonempty sector and height. Never allocate the intervening volume.
    private final Map<Integer, BitSet> bands = new TreeMap<>();

    private CampusPlan(int dimension, int west, int north, int revision, String name, CampusFloors floors) {
        this.dimension = dimension;
        this.west = west;
        this.north = north;
        this.revision = revision;
        this.name = name;
        this.floors = floors;
    }

    static CampusPlan start(Pos first) {
        if (first == null || first.y < 0 || first.y > 255 || !inside(first.x) || !inside(first.z)) return null;
        int x = (first.x & ~15) - 64, z = (first.z & ~15) - 64;
        return valid(x) && valid(z) ? new CampusPlan(first.dimension, x, z, 0, "", CampusFloors.EMPTY) : null;
    }

    private static boolean inside(int x) {
        return x >= -30000000 && x < 30000000;
    }

    private static boolean valid(int x) {
        return inside(x) && (x & 15) == 0 && inside(x + 143);
    }

    int sector(int x, int z) {
        if (x < west || x >= west + 144 || z < north || z >= north + 144) return -1;
        return ((z - north) >> 4) * SIDE + ((x - west) >> 4);
    }

    static String label(int sector) {
        return sector < 0 || sector >= COUNT ? "—" : "" + (char) ('A' + sector % SIDE) + (1 + sector / SIDE);
    }

    int x(int sector) {
        return west + 16 * (sector % SIDE);
    }

    int z(int sector) {
        return north + 16 * (sector / SIDE);
    }

    boolean contains(Survey page) {
        Pos o = page.origin;
        return o.dimension == dimension && sector(o.x, o.z) >= 0
            && sector(o.x + page.width - 1, o.z + page.depth - 1) >= 0;
    }

    private static int bit(int x, int z) {
        return (z & 15) * 16 + (x & 15);
    }

    private static boolean known(Cell cell) {
        return cell != Cell.PRIVATE && cell != Cell.UNKNOWN && cell != Cell.UNSUPPORTED;
    }

    // Only the checked page supersedes its footprint. Missing or private cells remove any older credit.
    CampusPlan attach(Survey page, String title) {
        return attach(page, title, floors);
    }

    CampusPlan attach(Survey page, String title, CampusFloors levels) {
        if (levels == null || levels.size() < floors.size()
            || !contains(page)
            || !PlatformBook.valid(title)
            || revision == Integer.MAX_VALUE
            || revision != 0 && !name.equals(title)) return null;
        CampusPlan next = new CampusPlan(dimension, west, north, revision + 1, title, levels);
        for (Map.Entry<Integer, BitSet> e : bands.entrySet()) next.bands.put(
            e.getKey(),
            (BitSet) e.getValue()
                .clone());
        Pos o = page.origin;
        for (int dy = 0; dy < page.height; dy++) {
            for (int dz = 0; dz < page.depth; dz++) {
                for (int dx = 0; dx < page.width; dx++) {
                    int x = o.x + dx, z = o.z + dz;
                    int key = (o.y + dy) * COUNT + sector(x, z);
                    next.bands.computeIfAbsent(key, k -> new BitSet(256))
                        .set(bit(x, z), known(page.at(dx, dy, dz)));
                }
            }
        }
        next.bands.values()
            .removeIf(BitSet::isEmpty);
        return next.bands.size() <= LIMIT ? next : null;
    }

    enum Mark {
        UNSEEN,
        HISTORY,
        PAGE,
        OVERLAP,
        PRIVATE,
        UNKNOWN
    }

    Mark mark(Survey page, int x, int y, int z) {
        int sector = sector(x, z);
        if (sector < 0 || y < 0 || y > 255 || page.origin.dimension != dimension) return Mark.UNSEEN;
        BitSet band = bands.get(y * COUNT + sector);
        boolean old = band != null && band.get(bit(x, z));
        Pos o = page.origin;
        int dx = x - o.x, dy = y - o.y, dz = z - o.z;
        if (dx < 0 || dy < 0 || dz < 0 || dx >= page.width || dy >= page.height || dz >= page.depth)
            return old ? Mark.HISTORY : Mark.UNSEEN;
        Cell cell = page.at(dx, dy, dz);
        if (!known(cell)) return cell == Cell.PRIVATE ? Mark.PRIVATE : Mark.UNKNOWN;
        return old ? Mark.OVERLAP : Mark.PAGE;
    }

    // Cached on a slice change. At most 81 mask cardinalities and one local 32 x 32 layer.
    static final class Slice {

        final int[] current = new int[COUNT], old = new int[COUNT], overlap = new int[COUNT],
            restricted = new int[COUNT], unknown = new int[COUNT];
        int total, saved;
    }

    Slice slice(Survey page, int y) {
        Slice s = new Slice();
        if (y < 0 || y > 255 || page.origin.dimension != dimension) return s;
        for (int i = 0; i < COUNT; i++) {
            BitSet mask = bands.get(y * COUNT + i);
            if (mask != null) s.saved += s.old[i] = mask.cardinality();
        }
        Pos o = page.origin;
        if (y < o.y || y >= o.y + page.height) return s;
        for (int x = o.x; x < o.x + page.width; x++) {
            for (int z = o.z; z < o.z + page.depth; z++) {
                int i = sector(x, z);
                if (i < 0) continue;
                BitSet mask = bands.get(y * COUNT + i);
                if (mask != null && mask.get(bit(x, z))) {
                    s.old[i]--;
                    s.saved--;
                }
                Mark m = mark(page, x, y, z);
                if (m == Mark.PRIVATE) s.restricted[i]++;
                else if (m == Mark.UNKNOWN) s.unknown[i]++;
                else {
                    if (m == Mark.OVERLAP) s.overlap[i]++;
                    s.current[i]++;
                    s.total++;
                }
            }
        }
        return s;
    }

    int[] encode() {
        int[] data = new int[HEADER + bands.size() * STRIDE];
        data[0] = VERSION;
        data[1] = dimension;
        data[2] = west;
        data[3] = north;
        data[4] = revision;
        int offset = HEADER;
        for (Map.Entry<Integer, BitSet> entry : bands.entrySet()) {
            data[offset] = entry.getKey();
            long[] words = entry.getValue()
                .toLongArray();
            for (int i = 0; i < words.length; i++) {
                data[offset + 1 + 2 * i] = (int) words[i];
                data[offset + 2 + 2 * i] = (int) (words[i] >>> 32);
            }
            offset += STRIDE;
        }
        return data;
    }

    static CampusPlan decode(int[] data, String name) {
        return decode(data, name, CampusFloors.EMPTY);
    }

    static CampusPlan decode(int[] data, String name, CampusFloors floors) {
        if (floors == null || data.length < HEADER
            || data.length > MAX_INTS
            || (data.length - HEADER) % STRIDE != 0
            || data[0] != VERSION
            || !valid(data[2])
            || !valid(data[3])
            || data[4] < 0) return null;
        if (data[4] == 0 ? data.length != HEADER || floors.size() != 0 || !"".equals(name) : !PlatformBook.valid(name))
            return null;
        CampusPlan plan = new CampusPlan(data[1], data[2], data[3], data[4], name, floors);
        int last = -1;
        for (int offset = HEADER; offset < data.length; offset += STRIDE) {
            int key = data[offset];
            if (key <= last || key >= 256 * COUNT) return null;
            last = key;
            long[] words = new long[4];
            for (int i = 0; i < words.length; i++)
                words[i] = Integer.toUnsignedLong(data[offset + 1 + 2 * i]) | (long) data[offset + 2 + 2 * i] << 32;
            BitSet bits = BitSet.valueOf(words);
            if (bits.isEmpty()) return null;
            plan.bands.put(key, bits);
        }
        return plan;
    }

    static CampusPlan read(NBTTagCompound data, CampusPlan initial) {
        String key = EntityPlayer.PERSISTED_NBT_TAG;
        if (data.hasKey(key) && !data.hasKey(key, 10)) return null;
        NBTTagCompound owner = data.getCompoundTag(key);
        if (!owner.hasKey(KEY)) return initial;
        NBTTagCompound record = owner.getCompoundTag(KEY);
        if (!record.hasKey("coverage", 11) || !record.hasKey("name", 8)) return null;
        if (record.hasKey("floors") && !record.hasKey("floors", 7)) return null;
        CampusFloors levels = record.hasKey("floors") ? CampusFloors.decode(record.getByteArray("floors"))
            : CampusFloors.EMPTY;
        CampusPlan saved = decode(record.getIntArray("coverage"), record.getString("name"), levels);
        return saved != null && saved.revision > 0 ? saved : null;
    }

    boolean current(NBTTagCompound data) {
        CampusPlan actual = read(data, revision == 0 ? this : null);
        return actual != null && actual.name.equals(name)
            && Arrays.equals(actual.encode(), encode())
            && Arrays.equals(actual.floors.encode(), floors.encode());
    }

    boolean store(NBTTagCompound data, CampusPlan next) {
        if (!current(data) || next == null
            || next.floors.size() < floors.size()
            || next.dimension != dimension
            || next.west != west
            || next.north != north
            || next.revision != revision + 1
            || revision > 0 && !name.equals(next.name)) return false;
        NBTTagCompound owner = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound record = new NBTTagCompound();
        record.setIntArray("coverage", next.encode());
        record.setString("name", next.name);
        if (next.floors.size() > 0) record.setByteArray("floors", next.floors.encode());
        owner.setTag(KEY, record);
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, owner);
        return true;
    }
}
