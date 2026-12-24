package com.gtie.forge;

import java.util.Arrays;
import java.util.BitSet;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.gtie.domain.IndustrialNetwork.Pos;

import appeng.api.networking.IGridNode;
import gregtech.api.GregTechAPI;

/** Independent player-local indexes for one site and one ordered pair. Never cache a price, stack or permission. */
final class PlateWatch {

    static final String KEY = "gtiePlateWatch";
    static final String PAIR_KEY = "gtiePlatePairWatch";
    private static final String ROOT = EntityPlayer.PERSISTED_NBT_TAG;
    private final String key;
    private final long grid;
    private final int[] site;
    private final BitSet seen = new BitSet(), last = new BitSet();
    private NBTTagCompound snapshot;
    final boolean active;

    // AE2 rv3-beta-1095 persists the storage number as g. IGrid.getId() only lasts until reload.
    private static long storage(IGridNode node) {
        NBTTagCompound data = new NBTTagCompound();
        node.saveToNBT("node", data);
        NBTTagCompound tag = data.getCompoundTag("node");
        return tag.hasKey("g", 4) ? tag.getLong("g") : -1;
    }

    static PlateWatch open(EntityPlayer player, IGridNode node, Pos pos, int face, Pos second, int otherFace) {
        long grid = storage(node);
        if (grid < 0) return null;
        NBTTagCompound data = player.getEntityData();
        if (data.hasKey(ROOT) && !data.hasKey(ROOT, 10)) return null;
        NBTTagCompound tags = data.getCompoundTag(ROOT);
        String key = second == null ? KEY : PAIR_KEY;
        NBTTagCompound saved = tags.hasKey(key) ? tags.getCompoundTag(key) : null;
        int[] site = second == null ? new int[] { pos.dimension, pos.x, pos.y, pos.z, face }
            : new int[] { pos.dimension, pos.x, pos.y, pos.z, face, second.x, second.y, second.z, otherFace };
        return decode(grid, site, saved, GregTechAPI.sGeneratedMaterials.length);
    }

    static PlateWatch decode(long grid, int[] site, NBTTagCompound saved, int limit) {
        if (site.length != 5 && site.length != 9) return null;
        if (saved != null && (!saved.hasKey("grid", 4) || !saved.hasKey("site", 11))) return null;
        PlateWatch watch = new PlateWatch(grid, site, saved);
        return saved == null || watch.load(saved, limit) ? watch : null;
    }

    private PlateWatch(long grid, int[] site, NBTTagCompound saved) {
        this.grid = grid;
        key = site.length == 5 ? KEY : PAIR_KEY;
        this.site = site;
        snapshot = saved == null ? null : (NBTTagCompound) saved.copy();
        active = saved != null && grid == saved.getLong("grid") && Arrays.equals(site, saved.getIntArray("site"));
    }

    private boolean load(NBTTagCompound saved, int limit) {
        if (!saved.hasKey("version", 3) || saved.getInteger("version") != 1
            || saved.getLong("grid") < 0
            || saved.getIntArray("site").length != site.length
            || !saved.hasKey("seen", 11)
            || !saved.hasKey("last", 11)) return false;
        int[] all = saved.getIntArray("seen"), recent = saved.getIntArray("last");
        if (all.length > limit || recent.length > 3) return false;
        for (int id : all) {
            if (id < 0 || id >= limit || seen.get(id)) return false;
            seen.set(id);
        }
        for (int id : recent) {
            if (id < 0 || id >= limit || !seen.get(id) || last.get(id)) return false;
            last.set(id);
        }
        return true;
    }

    boolean replacing() {
        return !active && snapshot != null;
    }

    boolean accepts(int id, boolean recent) {
        return active && (recent ? last.get(id) : !seen.get(id));
    }

    boolean current(EntityPlayer player, IGridNode node) {
        NBTTagCompound data = player.getEntityData();
        if (storage(node) != grid || data.hasKey(ROOT) && !data.hasKey(ROOT, 10)) return false;
        NBTTagCompound tags = data.getCompoundTag(ROOT);
        return snapshot == null ? !tags.hasKey(key) : snapshot.equals(tags.getTag(key));
    }

    // The filter stays frozen for re-pricing this window, even after acknowledging a new page.
    boolean save(EntityPlayer player, IGridNode node, PatternPage page) {
        if (!current(player, node)) return false;
        NBTTagCompound data = player.getEntityData();
        NBTTagCompound tags = data.getCompoundTag(ROOT);
        if (page == null) {
            if (!active) return false;
            tags.removeTag(key);
            snapshot = null;
        } else {
            BitSet all = active ? (BitSet) seen.clone() : new BitSet();
            BitSet recent = new BitSet();
            for (int id : page.materials) if (id >= 0) recent.set(id);
            all.or(recent);
            NBTTagCompound saved = new NBTTagCompound();
            saved.setInteger("version", 1);
            saved.setLong("grid", grid);
            saved.setIntArray("site", site);
            saved.setIntArray(
                "seen",
                all.stream()
                    .toArray());
            saved.setIntArray(
                "last",
                recent.stream()
                    .toArray());
            tags.setTag(key, saved);
            snapshot = (NBTTagCompound) saved.copy();
        }
        data.setTag(ROOT, tags);
        return true;
    }
}
