package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationPlan.Lane;

/** One personal recipe pair. Saved quantities describe a request, never inventory or a pending job. */
final class FabricationPreset {

    static final String KEY = "gtieFabrication";
    static final FabricationPreset EMPTY = new FabricationPreset(0, 0, 0);
    static final FabricationPreset BLOCKED = new FabricationPreset(1, 0, 0);
    static final FabricationPreset INVALID = new FabricationPreset(2, 0, 0);
    private static final int DIRECT = 3, REVERSE = 4, GUARDED = 64, TRANSFERRED = 128;

    private final int mode;
    final int bend, wire;

    private FabricationPreset(int mode, int bend, int wire) {
        this.mode = mode;
        this.bend = bend;
        this.wire = wire;
    }

    FabricationPlan route(FabricationPlan page) {
        if (page == null || !page.section() || page.single >= 0) return null;
        int direction = mode & ~(TRANSFERRED | GUARDED);
        return direction == DIRECT ? page : direction == REVERSE ? page.alternate : null;
    }

    boolean matches(FabricationPlan page, FabricationPlan load) {
        FabricationPlan route = route(page);
        return route != null && load.same(route.select(bend, wire));
    }

    FabricationPreset repeated(int count) {
        if (count == 1 || mode < DIRECT) return this;
        if (count < 1 || count > 64 / Math.max(bend, wire)) return BLOCKED;
        return new FabricationPreset(mode, bend * count, wire * count);
    }

    // Receipt flags only describe this review. Never persist them in the personal preset.
    FabricationPreset transferred(boolean onCharge) {
        return new FabricationPreset(mode | TRANSFERRED | (onCharge ? GUARDED : 0), bend, wire);
    }

    boolean guarded() {
        return (mode & GUARDED) != 0;
    }

    boolean fromTransfer() {
        return (mode & TRANSFERRED) != 0;
    }

    // Send only a choice among the current server offers. Neither item data nor coordinates come back.
    void write(PacketBuffer buf) {
        buf.writeByte(mode);
        if (mode >= DIRECT) buf.writeByte(bend)
            .writeByte(wire);
    }

    static FabricationPreset read(PacketBuffer buf) {
        if (!buf.isReadable()) return null;
        int mode = buf.readUnsignedByte();
        if (mode == 0) return EMPTY;
        if (mode == 1) return BLOCKED;
        if (mode == 2) return INVALID;
        if ((mode & GUARDED) != 0 && (mode & TRANSFERRED) == 0) return null;
        int direction = mode & ~(TRANSFERRED | GUARDED);
        if (direction < DIRECT || direction > REVERSE || buf.readableBytes() < 2) return null;
        int bend = buf.readUnsignedByte(), wire = buf.readUnsignedByte();
        if (bend < 1 || bend > 64 || wire < 1 || wire > 64) return null;
        return new FabricationPreset(mode, bend, wire);
    }

    boolean validFor(FabricationPlan page) {
        if (page == null || fromTransfer() && page.goalRoute() != null) return false;
        if (mode < DIRECT) return this == EMPTY || page.section() && page.single < 0;
        FabricationPlan route = route(page);
        if (route == null) return false;
        FabricationPlan selected = route.select(bend, wire);
        if (selected == null || guarded() && (route.supply != null || route.stock != null)) return false;
        // A local deposit tops up one physical stack exactly. Never combine its multiplier with buffer goals.
        return !fromTransfer() || !route.shared()
            || route.target(0) == 0 && route.stock == null
                && route.supply == null
                && selected.remaining(0, true) == null;
    }

    private static NBTTagCompound stack(ItemStack item) {
        NBTTagCompound data = StockTargets.encode(item);
        data.setInteger("count", item.stackSize);
        return data;
    }

    private static ItemStack decode(NBTTagCompound data) {
        if (data.hasKey("tag") || !data.hasKey("item", 8) || !data.hasKey("count", 3)) return null;
        ItemStack item = StockTargets.decode(data);
        if (item == null) return null;
        item.stackSize = data.getInteger("count");
        return BendingRecipe.plain(item) && data.equals(stack(item)) ? item : null;
    }

    private static NBTTagCompound encode(EntityPlayer player, FabricationPlan order, ForgeDirection[] ports) {
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", 1);
        data.setString(
            "owner",
            player.getUniqueID()
                .toString());
        data.setInteger("dim", order.pos.dimension);
        data.setInteger("x", order.pos.x);
        data.setInteger("y", order.pos.y);
        data.setInteger("z", order.pos.z);
        for (int i = 0; i < 2; i++) {
            NBTTagCompound row = new NBTTagCompound();
            Lane lane = order.lanes[i];
            row.setInteger("port", ports[i].ordinal());
            row.setInteger("selector", lane.selector);
            row.setInteger("cycles", lane.cycles);
            row.setInteger("rate", lane.rate);
            row.setInteger("ticks", lane.ticks);
            row.setTag("feed", stack(lane.feed));
            row.setTag("product", stack(lane.forecast));
            data.setTag("lane" + i, row);
        }
        return data;
    }

    // Missing mods, malformed rows and unknown versions are read-only. Do not erase them on replacement.
    private static FabricationPlan decodePair(EntityPlayer player, NBTTagCompound data, ForgeDirection[] expected) {
        if (data.getInteger("version") != 1 || !player.getUniqueID()
            .toString()
            .equals(data.getString("owner"))) return null;
        Pos pos = new Pos(data.getInteger("dim"), data.getInteger("x"), data.getInteger("y"), data.getInteger("z"));
        FabricationPlan saved = new FabricationPlan(pos);
        ForgeDirection[] ports = new ForgeDirection[2];
        for (int i = 0; i < 2; i++) {
            NBTTagCompound row = data.getCompoundTag("lane" + i);
            ItemStack feed = decode(row.getCompoundTag("feed")), product = decode(row.getCompoundTag("product"));
            int side = row.getInteger("port");
            if (side < 0 || side >= ForgeDirection.VALID_DIRECTIONS.length) return null;
            ports[i] = ForgeDirection.getOrientation(side);
            int selector = row.getInteger("selector"), cycles = row.getInteger("cycles");
            int rate = row.getInteger("rate"), ticks = row.getInteger("ticks");
            if (feed == null || product == null
                || expected != null && ports[i] != expected[i]
                || !FabricationPlan.wholeCycles(feed.stackSize, product.stackSize, cycles)
                || ports[i] == ForgeDirection.UNKNOWN
                || ports[i].offsetY != 0
                || selector < 1
                || selector > 24
                || rate < 1
                || rate > 512
                || ticks < 1) return null;
            saved.lanes[i] = new Lane(selector, feed, product, rate, ticks, null, null, cycles);
        }
        return ports[0] != ports[1] && ports[0] != ports[1].getOpposite() && data.equals(encode(player, saved, ports))
            ? saved
            : null;
    }

    // Read the bound pair once per upstream window. A missing or invalid preset leaves manual routes available.
    static FabricationPlan supply(EntityPlayer player, Pos inlet, ForgeDirection[] ports) {
        NBTTagCompound personal = player.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        if (!personal.hasKey(KEY, 10)) return null;
        try {
            FabricationPlan saved = decodePair(player, personal.getCompoundTag(KEY), ports);
            return saved != null && inlet.equals(saved.pos) ? saved : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    // A one-machine quote cannot match a pair. It must still respect any saved or malformed preset.
    static boolean absent(EntityPlayer player) {
        NBTTagCompound root = player.getEntityData();
        String key = EntityPlayer.PERSISTED_NBT_TAG;
        return !root.hasKey(key) || root.hasKey(key, 10) && !root.getCompoundTag(key)
            .hasKey(KEY);
    }

    static FabricationPreset offer(EntityPlayer player, FabricationPlan page, ForgeDirection[] ports) {
        if (page == null || !page.section() || page.single >= 0) return EMPTY;
        NBTTagCompound root = player.getEntityData();
        String key = EntityPlayer.PERSISTED_NBT_TAG;
        if (root.hasKey(key) && !root.hasKey(key, 10)) return INVALID;
        NBTTagCompound personal = root.getCompoundTag(key);
        if (!personal.hasKey(KEY)) return EMPTY;
        NBTTagCompound data = personal.getCompoundTag(KEY);
        FabricationPlan saved;
        try {
            saved = decodePair(player, data, null);
            if (saved == null) return INVALID;
        } catch (RuntimeException unavailable) {
            return INVALID;
        }
        int bend = saved.lanes[0].cycles, wire = saved.lanes[1].cycles;
        // Recompute each assignment with today's stock. Slot numbers and spare balances are deliberately not saved.
        for (FabricationPlan route : new FabricationPlan[] { page, page.alternate }) {
            if (route == null) continue;
            FabricationPlan candidate = route.select(bend, wire);
            if (candidate != null && data.equals(encode(player, candidate, ports)))
                return new FabricationPreset(route == page ? DIRECT : REVERSE, bend, wire);
        }
        return BLOCKED;
    }

    static boolean save(EntityPlayer player, FabricationPlan order, ForgeDirection[] ports) {
        if (!order.section() || order.single >= 0 || offer(player, order, ports) == INVALID) return false;
        NBTTagCompound saved = encode(player, order, ports);
        if (decodePair(player, saved, ports) == null) return false;
        NBTTagCompound root = player.getEntityData();
        NBTTagCompound personal = root.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        personal.setTag(KEY, saved);
        root.setTag(EntityPlayer.PERSISTED_NBT_TAG, personal);
        return true;
    }
}
