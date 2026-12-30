package com.gtie.forge;

import java.util.regex.Pattern;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

/** Named copies of the personal v1 rectangle. Never migrate or overwrite the active slot on recall. */
final class PlatformBook {

    static final String KEY = "gtieArchitectVersions";
    static final int LIMIT = 12, SIZE = 3;
    static final Pattern NAME = Pattern.compile("[\\p{L}\\p{Nd} _-]{1,12}");
    private final String[] names = new String[SIZE];
    private final PlatformDraft[] plans = new PlatformDraft[SIZE];

    String name(int slot) {
        return names[slot];
    }

    PlatformDraft plan(int slot) {
        return plans[slot];
    }

    // Only use names of exact copies. Prefer the last slot selected in this window on duplicate geometry.
    String label(PlatformDraft draft, int preferred) {
        if (preferred >= 0 && preferred < SIZE && draft.same(plans[preferred])) return names[preferred];
        for (int i = 0; i < SIZE; i++) if (draft.same(plans[i])) return names[i];
        return "";
    }

    static boolean valid(String name) {
        return name != null && NAME.matcher(name)
            .matches()
            && !name.trim()
                .isEmpty()
            && name.length() <= LIMIT;
    }

    static PlatformBook read(NBTTagCompound data) {
        if (data.hasKey(EntityPlayer.PERSISTED_NBT_TAG) && !data.hasKey(EntityPlayer.PERSISTED_NBT_TAG, 10))
            return null;
        NBTTagCompound player = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        PlatformBook book = new PlatformBook();
        if (!player.hasKey(KEY)) return book;
        NBTTagCompound tag = player.getCompoundTag(KEY);
        if (!tag.hasKey("version", 3) || tag.getInteger("version") != 1) return null;
        for (int i = 0; i < SIZE; i++) {
            if (!tag.hasKey("name" + i) && !tag.hasKey("plan" + i)) continue;
            if (!tag.hasKey("name" + i, 8) || !tag.hasKey("plan" + i, 11)) return null;
            book.names[i] = tag.getString("name" + i);
            book.plans[i] = PlatformDraft.decode(tag.getIntArray("plan" + i));
            if (!valid(book.names[i]) || book.plans[i] == null) return null;
        }
        return book;
    }

    boolean store(NBTTagCompound data, int slot, String name, PlatformDraft current) {
        if (slot < 0 || slot >= SIZE
            || !valid(name)
            || current == null
            || current == PlatformDraft.EMPTY
            || !current.same(PlatformDraft.read(data))) return false;
        PlatformBook actual = read(data);
        if (actual == null || !java.util.Objects.equals(names[slot], actual.names[slot])
            || plans[slot] != null && !plans[slot].same(actual.plans[slot])) return false;
        NBTTagCompound player = data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound tag = player.getCompoundTag(KEY);
        tag.setInteger("version", 1);
        tag.setString("name" + slot, name);
        tag.setIntArray("plan" + slot, current.encode());
        player.setTag(KEY, tag);
        return true;
    }

    static void writeName(PacketBuffer out, String name) {
        out.writeByte(name.length());
        for (int i = 0; i < name.length(); i++) out.writeChar(name.charAt(i));
    }

    static String readName(PacketBuffer in) {
        if (!in.isReadable()) return null;
        int size = in.readUnsignedByte();
        if (size > LIMIT || in.readableBytes() < size * 2) return null;
        StringBuilder name = new StringBuilder(size);
        for (int i = 0; i < size; i++) name.append(in.readChar());
        return name.toString();
    }

    void write(PacketBuffer out) {
        for (int i = 0; i < SIZE; i++) {
            writeName(out, names[i] == null ? "" : names[i]);
            if (plans[i] != null) for (int value : plans[i].encode()) out.writeInt(value);
        }
    }

    static PlatformBook decode(PacketBuffer in) {
        PlatformBook book = new PlatformBook();
        for (int i = 0; i < SIZE; i++) {
            String name = readName(in);
            if (name == null) return null;
            if (name.isEmpty()) continue;
            if (!valid(name) || in.readableBytes() < 28) return null;
            book.plans[i] = PlatformDraft.readPlan(in);
            if (book.plans[i] == null) return null;
            book.names[i] = name;
        }
        return in.isReadable() ? null : book;
    }
}
