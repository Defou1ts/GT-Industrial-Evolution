package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.Row;

/**
 * The owner's last approved installation. History supplies search keys only. A new installation always requires a fresh
 * server quote.
 */
final class PatternReceipt {

    static final String KEY = "gtiePatternReceipt";
    private static final String ROOT = EntityPlayer.PERSISTED_NBT_TAG;

    enum Slot {
        UNKNOWN,
        MATCH,
        EMPTY,
        DIFFERENT
    }

    static final class Line {

        final ItemStack input, output;
        final int location;
        Slot now = Slot.UNKNOWN;

        Line(ItemStack input, ItemStack output, int location) {
            this.input = input;
            this.output = output;
            this.location = location;
        }

        boolean second() {
            return location >= 36;
        }
    }

    final Pos first, second;
    final Line[] lines;
    int paid;
    boolean uncertain;

    private PatternReceipt(Pos first, Pos second, int count) {
        this.first = first;
        this.second = second;
        this.lines = new Line[count];
    }

    static PatternReceipt plan(PatternPage page, Row single, boolean atB) {
        PatternReceipt receipt = new PatternReceipt(page.pos, page.second, single == null ? page.count() : 1);
        if (single != null) receipt.lines[0] = new Line(single.input, single.output, single.slot + (atB ? 36 : 0));
        else {
            int index = 0;
            for (int i = 0; i < page.rows.length; i++) {
                Row row = page.rows[i];
                if (row.state == PatternPage.State.READY)
                    receipt.lines[index++] = new Line(row.input, row.output, row.slot + (page.toSecond(i) ? 36 : 0));
            }
        }
        return receipt;
    }

    boolean unpaidEmpty(int index) {
        return index >= paid + (uncertain ? 1 : 0) && lines[index].now == Slot.EMPTY;
    }

    boolean canReview(PatternPage pair) {
        if (second != null && (pair == null || !second.equals(pair.second))) return false;
        for (int i = 0; i < lines.length; i++) if (unpaidEmpty(i)) return true;
        return false;
    }

    boolean sameSnapshot(PatternReceipt other) {
        if (other == null || !first.equals(other.first)
            || !java.util.Objects.equals(second, other.second)
            || paid != other.paid
            || uncertain != other.uncertain
            || lines.length != other.lines.length) return false;
        for (int i = 0; i < lines.length; i++) {
            Line a = lines[i], b = other.lines[i];
            if (a.location != b.location || a.now != b.now
                || !ItemStack.areItemStacksEqual(a.input, b.input)
                || !ItemStack.areItemStacksEqual(a.output, b.output)) return false;
        }
        return true;
    }

    private boolean valid() {
        if (paid < 0 || paid > lines.length || uncertain && paid == lines.length) return false;
        if (second != null && Math.abs((long) first.x - second.x) + Math.abs((long) first.y - second.y)
            + Math.abs((long) first.z - second.z) != 1) return false;
        for (int i = 0; i < lines.length; i++) {
            Line line = lines[i];
            if (line.location < 0 || line.location >= (second == null ? 36 : 72)
                || !BendingRecipe.plain(line.input)
                || !BendingRecipe.plain(line.output)) return false;
            for (int j = 0; j < i; j++) if (line.location == lines[j].location) return false;
        }
        return true;
    }

    private static NBTTagCompound item(ItemStack stack) {
        NBTTagCompound tag = StockTargets.encode(stack);
        tag.setInteger("amount", stack.stackSize);
        return tag;
    }

    private static ItemStack item(NBTTagCompound tag) {
        if (tag.hasKey("tag") || !tag.hasKey("amount", 3)
            || tag.getString("item")
                .length() > 256)
            return null;
        ItemStack stack = StockTargets.decode(tag);
        if (stack != null) stack.stackSize = tag.getInteger("amount");
        return stack;
    }

    private NBTTagCompound encode() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setIntArray(
            "sites",
            second == null ? new int[] { first.dimension, first.x, first.y, first.z }
                : new int[] { first.dimension, first.x, first.y, first.z, second.x, second.y, second.z });
        tag.setInteger("count", lines.length);
        for (int i = 0; i < lines.length; i++) {
            Line line = lines[i];
            tag.setInteger("slot" + i, line.location);
            tag.setTag("input" + i, item(line.input));
            tag.setTag("output" + i, item(line.output));
        }
        progress(tag, 0, false);
        return tag;
    }

    static PatternReceipt read(NBTTagCompound tag) {
        if (!tag.hasKey("version", 3) || tag.getInteger("version") != 1
            || !tag.hasKey("sites", 11)
            || !tag.hasKey("count", 3)
            || !tag.hasKey("paid", 3)
            || !tag.hasKey("uncertain", 1)
            || (tag.getByte("uncertain") & ~1) != 0) return null;
        int[] s = tag.getIntArray("sites");
        int count = tag.getInteger("count");
        if (count < 1 || count > 3 || s.length != 4 && s.length != 7) return null;
        PatternReceipt receipt = new PatternReceipt(
            new Pos(s[0], s[1], s[2], s[3]),
            s.length == 4 ? null : new Pos(s[0], s[4], s[5], s[6]),
            count);
        receipt.paid = tag.getInteger("paid");
        receipt.uncertain = tag.getBoolean("uncertain");
        for (int i = 0; i < count; i++) {
            if (!tag.hasKey("slot" + i, 3)) return null;
            receipt.lines[i] = new Line(
                item(tag.getCompoundTag("input" + i)),
                item(tag.getCompoundTag("output" + i)),
                tag.getInteger("slot" + i));
        }
        return receipt.valid() ? receipt : null;
    }

    static PatternReceipt last(EntityPlayer player) {
        return read(
            player.getEntityData()
                .getCompoundTag(ROOT)
                .getCompoundTag(KEY));
    }

    // Leave damaged or newer records intact. Create history only after successful server revalidation.
    NBTTagCompound begin(EntityPlayer player) {
        NBTTagCompound data = player.getEntityData();
        if (data.hasKey(ROOT) && !data.hasKey(ROOT, 10)) return null;
        NBTTagCompound tags = data.getCompoundTag(ROOT);
        if (tags.hasKey(KEY) && last(player) == null) return null;
        NBTTagCompound record = encode();
        if (read(record) == null) return null;
        tags.setTag(KEY, record);
        data.setTag(ROOT, tags);
        return record;
    }

    // Mark the current row unknown before touching AE2. Only a reconciled exchange can clear that flag.
    static void progress(NBTTagCompound tag, int paid, boolean uncertain) {
        tag.setInteger("paid", paid);
        tag.setBoolean("uncertain", uncertain);
    }

    void write(PacketBuffer buf) {
        buf.writeByte(lines.length)
            .writeByte(paid)
            .writeBoolean(uncertain)
            .writeBoolean(second != null);
        if (second != null) buf.writeInt(second.x)
            .writeInt(second.y)
            .writeInt(second.z);
        for (Line line : lines) {
            buf.writeByte(line.location)
                .writeByte(line.now.ordinal());
            PatternPage.writeStack(buf, line.input);
            PatternPage.writeStack(buf, line.output);
        }
    }

    static PatternReceipt read(PacketBuffer buf, Pos pos) {
        try {
            int count = buf.readUnsignedByte(), paid = buf.readUnsignedByte(), check = buf.readUnsignedByte(),
                pair = buf.readUnsignedByte();
            if (count < 1 || count > 3 || pair > 1 || check > 1) return null;
            Pos second = pair == 0 ? null : new Pos(pos.dimension, buf.readInt(), buf.readInt(), buf.readInt());
            PatternReceipt receipt = new PatternReceipt(pos, second, count);
            receipt.paid = paid;
            receipt.uncertain = check == 1;
            for (int i = 0; i < count; i++) {
                int location = buf.readUnsignedByte();
                Slot now = Slot.values()[buf.readUnsignedByte()];
                Line line = new Line(PatternPage.readStack(buf), PatternPage.readStack(buf), location);
                line.now = now;
                receipt.lines[i] = line;
            }
            return receipt.valid() ? receipt : null;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
