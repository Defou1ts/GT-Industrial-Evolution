package com.gtie.forge;

import java.util.Arrays;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;

/** The client sees three plain, server-priced recipes, never the encoded NBT or grid internals. */
final class PatternPage {

    enum State {
        EMPTY,
        UNSUPPORTED,
        CONFLICT,
        FULL,
        MISSING,
        READY,
        NO_INGOT,
        ALTERNATIVE,
        AMBIGUOUS,
        REPEATED,
        VARIANTS
    }

    static final class Row {

        final ItemStack input, output;
        final int rate, ticks;
        final State state;
        final int slot;
        final ItemStack existingInput;
        final int existingYield;
        final PatternVariants variants;
        // Read-only location, separate from the writable slot. 0..35 in A, 36..71 in paired B, -1 grid only.
        final int existingSlot;

        Row(ItemStack input, ItemStack output, int rate, int ticks, State state, int slot) {
            this(input, output, rate, ticks, state, slot, null, 0, -1, null);
        }

        private Row(ItemStack input, ItemStack output, int rate, int ticks, State state, int slot,
            ItemStack existingInput, int existingYield, int existingSlot, PatternVariants variants) {
            this.variants = variants;
            this.existingSlot = existingSlot;
            this.existingInput = existingInput;
            this.existingYield = existingYield;
            this.input = input;
            this.output = output;
            this.rate = rate;
            this.ticks = ticks;
            this.state = state;
            this.slot = slot;
        }

        Row with(State status, int target) {
            return new Row(input, output, rate, ticks, status, target);
        }

        Row existing(ItemStack ingredient, int amount, int location) {
            boolean same = ItemStack.areItemStacksEqual(input, ingredient) && amount == output.stackSize;
            return new Row(
                input,
                output,
                rate,
                ticks,
                same ? State.CONFLICT : State.ALTERNATIVE,
                -1,
                same ? null : ingredient,
                same ? 0 : amount,
                location,
                null);
        }

        Row compared(PatternVariants options) {
            return new Row(input, output, rate, ticks, State.VARIANTS, -1, null, 0, -1, options);
        }

        boolean canReserve() {
            return state == State.READY || state == State.MISSING || state == State.FULL;
        }

        boolean hasMatch() {
            return state == State.CONFLICT || variants != null && variants.get(0)
                .matches(this);
        }

        boolean same(Row other) {
            return state == other.state && slot == other.slot
                && ticks == other.ticks
                && rate == other.rate
                && (variants == null ? other.variants == null : variants.same(other.variants))
                && existingYield == other.existingYield
                && existingSlot == other.existingSlot
                && ItemStack.areItemStacksEqual(existingInput, other.existingInput)
                && ItemStack.areItemStacksEqual(input, other.input)
                && ItemStack.areItemStacksEqual(output, other.output);
        }
    }

    // Keep the Bender layout. Bits 7 and 6 are outside the supported selector range (1–24).
    private static final int PAIRED = 128, WIREMILL = 64;
    final boolean wiremill, secondWiremill;
    final Row[] rows = new Row[3];
    // GT material table positions for the server's discovery index. Never supplied by a client.
    final int[] materials = { -1, -1, -1 };
    final Pos pos;
    final int selector, blanks;
    final Pos second;
    final int secondSelector, secondBlanks;
    private int routes;

    // Optional two-Bender preview. Each pair is mutually exclusive: one plate at A or B,
    // with all reservations in the default batch released. Never sent by the client.
    private static final int PLACEMENTS = 128;
    private byte[] placements;

    void offerSites(int index, int a, int b) {
        if (placements == null) {
            placements = new byte[2 * rows.length];
            Arrays.fill(placements, (byte) -1);
        }
        placements[2 * index] = (byte) a;
        placements[2 * index + 1] = (byte) b;
    }

    private int siteSlot(int index, boolean atB) {
        return placements == null ? -1 : placements[2 * index + (atB ? 1 : 0)];
    }

    Row atSite(int index, boolean atB) {
        if (!canPairPlates() || index < 0 || index >= rows.length || (atB ? secondBlanks : blanks) < 1) return null;
        int slot = siteSlot(index, atB);
        if (slot < 0 || slot >= 36 || !rows[index].canReserve()) return null;
        return rows[index].with(State.READY, slot);
    }

    private boolean validPlacements() {
        if (!canPairPlates() || count() == 0) return false;
        for (int i = 0; i < rows.length; i++) {
            for (int side = 0; side < 2; side++) {
                boolean atB = side == 1;
                int slot = siteSlot(i, atB);
                if (slot != -1 && atSite(i, atB) == null) return false;
                if (rows[i].state == State.READY && toSecond(i) == atB && (slot < 0 || slot > rows[i].slot))
                    return false;
                for (int j = 0; j < i; j++) {
                    int other = siteSlot(j, atB);
                    if (slot >= 0 && other >= 0 && slot != other) return false;
                }
            }
        }
        return true;
    }

    boolean toSecond(int row) {
        return (routes & (1 << row)) != 0;
    }

    void routeToSecond(int row) {
        routes |= 1 << row;
    }

    PatternPage(Pos pos, int selector, int blanks, boolean wiremill) {
        this(pos, selector, blanks, wiremill, null, 0, 0, false);
    }

    PatternPage(Pos pos, int selector, int blanks, boolean wiremill, Pos second, int secondSelector, int secondBlanks,
        boolean secondWiremill) {
        this.wiremill = wiremill;
        this.secondWiremill = secondWiremill;
        this.second = second;
        this.secondSelector = secondSelector;
        this.secondBlanks = secondBlanks;
        this.pos = pos;
        this.selector = selector;
        this.blanks = blanks;
    }

    boolean canFindPlates() {
        return second == null && !wiremill && selector == 1;
    }

    boolean canPairPlates() {
        return second != null && !wiremill && !secondWiremill && selector == 1 && secondSelector == 1;
    }

    // At one site earlier rows can reserve the last slot or blank. Releasing them makes the
    // first ready slot available to any otherwise eligible plate in the same review.
    Row only(int index) {
        if (!canFindPlates() || blanks < 1 || index < 0 || index >= rows.length) return null;
        Row row = rows[index];
        if (!row.canReserve()) return null;
        if (row.state == State.READY && count() == 1) return null;
        for (Row reserved : rows) if (reserved.state == State.READY) return row.with(State.READY, reserved.slot);
        return null;
    }

    int count() {
        int ready = 0;
        for (Row row : rows) if (row.state == State.READY) ready++;
        return ready;
    }

    boolean samePrimary(PatternPage other) {
        return other != null && pos.equals(other.pos)
            && wiremill == other.wiremill
            && selector == other.selector
            && blanks == other.blanks;
    }

    boolean sameSites(PatternPage other) {
        return samePrimary(other) && java.util.Objects.equals(second, other.second)
            && secondWiremill == other.secondWiremill
            && secondSelector == other.secondSelector
            && secondBlanks == other.secondBlanks;
    }

    boolean same(PatternPage other) {
        if (!sameSites(other) || routes != other.routes || !Arrays.equals(placements, other.placements)) return false;
        for (int i = 0; i < rows.length; i++) if (!rows[i].same(other.rows[i])) return false;
        return true;
    }

    void write(PacketBuffer buf) {
        buf.writeInt(pos.x)
            .writeInt(pos.y)
            .writeInt(pos.z)
            .writeByte(selector | (second == null ? 0 : PAIRED) | (wiremill ? WIREMILL : 0))
            .writeByte(blanks);
        if (second != null) buf.writeInt(second.x)
            .writeInt(second.y)
            .writeInt(second.z)
            .writeByte(secondSelector | (secondWiremill ? WIREMILL : 0))
            .writeByte(secondBlanks)
            .writeByte(routes | (placements == null ? 0 : PLACEMENTS));
        if (placements != null) buf.writeBytes(placements);
        for (Row row : rows) {
            buf.writeByte(row.state.ordinal())
                .writeByte(row.slot)
                .writeInt(row.rate)
                .writeInt(row.ticks);
            writeStack(buf, row.input);
            writeStack(buf, row.output);
            if (row.variants != null) row.variants.write(buf);
            if (row.state == State.CONFLICT || row.state == State.ALTERNATIVE) buf.writeByte(row.existingSlot);
            if (row.state == State.ALTERNATIVE) {
                writeStack(buf, row.existingInput);
                buf.writeByte(row.existingYield);
            }
        }
    }

    static void writeStack(PacketBuffer buf, ItemStack stack) {
        if (stack == null) buf.writeByte(0);
        else buf.writeByte(stack.stackSize)
            .writeInt(Item.getIdFromItem(stack.getItem()))
            .writeShort(stack.getItemDamage());
    }

    static ItemStack readStack(PacketBuffer buf) {
        int size = buf.readUnsignedByte();
        if (size == 0) return null;
        Item item = Item.getItemById(buf.readInt());
        int damage = buf.readUnsignedShort();
        if (item == null || size > 64 || damage >= 32767) throw new IllegalArgumentException();
        return new ItemStack(item, size, damage);
    }

    static PatternPage read(PacketBuffer buf, int dimension) {
        PatternPage page = readOne(buf, dimension);
        return buf.isReadable() ? null : page;
    }

    static PatternPage readOne(PacketBuffer buf, int dimension) {
        try {
            Pos pos = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            int tag = buf.readUnsignedByte(), blanks = buf.readUnsignedByte();
            PatternPage page;
            boolean wiremill = (tag & WIREMILL) != 0;
            int selector = tag & ~(PAIRED | WIREMILL);
            if ((tag & PAIRED) == 0) page = new PatternPage(pos, selector, blanks, wiremill);
            else {
                Pos second = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
                if (Math.abs((long) second.x - pos.x) + Math.abs((long) second.y - pos.y)
                    + Math.abs((long) second.z - pos.z) != 1) return null;
                int other = buf.readUnsignedByte();
                page = new PatternPage(
                    pos,
                    selector,
                    blanks,
                    wiremill,
                    second,
                    other & ~WIREMILL,
                    buf.readUnsignedByte(),
                    (other & WIREMILL) != 0);
                int routing = buf.readUnsignedByte();
                page.routes = routing & ~PLACEMENTS;
                if ((routing & PLACEMENTS) != 0) {
                    page.placements = new byte[2 * page.rows.length];
                    buf.readBytes(page.placements);
                }
                if (page.secondSelector < 1 || page.secondSelector > 24 || page.secondBlanks > 64 || page.routes > 7)
                    return null;
            }
            int left = page.blanks, right = page.secondBlanks;
            if (page.selector < 1 || page.selector > 24 || page.blanks > 64) return null;
            for (int i = 0; i < page.rows.length; i++) {
                State state = State.values()[buf.readUnsignedByte()];
                int slot = buf.readByte(), rate = buf.readInt(), ticks = buf.readInt();
                ItemStack input = readStack(buf), output = readStack(buf);
                if (state == State.READY && (slot < 0 || slot >= 36)) return null;
                if (state != State.READY && slot != -1) return null;
                if (state == State.EMPTY || state == State.UNSUPPORTED) {
                    if (input != null || output != null || rate != 0 || ticks != 0) return null;
                } else if (input == null || output == null || ticks <= 0 || rate <= 0 || rate > 128) return null;
                if (state == State.READY) {
                    if (page.toSecond(i)) right--;
                    else left--;
                    for (int j = 0; j < i; j++)
                        if (page.toSecond(i) == page.toSecond(j) && page.rows[j].slot == slot) return null;
                }
                Row row = new Row(input, output, rate, ticks, state, slot);
                if (state == State.CONFLICT || state == State.ALTERNATIVE) {
                    int location = buf.readByte();
                    if (location < -1 || location >= (page.second == null ? 36 : 72)) return null;
                    ItemStack ingredient = state == State.CONFLICT ? input : readStack(buf);
                    int amount = state == State.CONFLICT ? output.stackSize : buf.readUnsignedByte();
                    if (ingredient == null || ingredient.stackSize > ingredient.getMaxStackSize()
                        || amount < 1
                        || amount > 64
                        || amount > output.getMaxStackSize()) return null;
                    row = row.existing(ingredient, amount, location);
                    if (row.state != state) return null;
                }
                if (state == State.VARIANTS) {
                    PatternVariants variants = PatternVariants.read(buf, row, page.second == null ? 36 : 72);
                    if (variants == null) return null;
                    row = row.compared(variants);
                }
                page.rows[i] = row;
            }
            if (page.placements != null && !page.validPlacements()) return null;
            return left >= 0 && right >= 0 ? page : null;
        } catch (IndexOutOfBoundsException | IllegalArgumentException invalid) {
            return null;
        }
    }
}
