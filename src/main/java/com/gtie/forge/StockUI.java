package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.cleanroommc.modularui.widgets.slot.PlayerSlotGroup;
import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One server-selected inventory scope per window. Only the server's validated tool click creates an Opening. */
final class StockUI implements UIFactory<GuiData> {

    static final StockUI INSTANCE = new StockUI();

    static boolean supported(TileEntity tile) {
        return tile != null && tile.getWorldObj() != null
            && (tile.getClass() == TileEntityChest.class && tile.getWorldObj()
                .getBlock(tile.xCoord, tile.yCoord, tile.zCoord) == Blocks.chest
                || Loader.isModLoaded("appliedenergistics2") && MeStock.drive(tile));
    }

    enum Line {

        NONE,
        AVAILABLE,
        CALCULATING,
        READY,
        MISSING,
        NO_CPU,
        REJECTED,
        TRACKED,
        CHECK,
        FILLED,
        CHANGED,
        CANCELLED,
        COMPLETE_SHORT,
        MISSING_INPUT,
        CPU_SMALL,
        CPU_ASSIGNED,
        CPU_INCOMPATIBLE,
        EXPIRED,
        SHARED_INPUT,
        MISSING_INPUTS,
        SHARED_INPUTS,
        RECEIPT_LIMIT,
        DEFERRED,
        DEPENDENT,
        UNRESOLVED;

        boolean selectable() {
            return this == AVAILABLE || this == READY
                || this == CPU_ASSIGNED
                || this == DEFERRED
                || this == DEPENDENT
                || this == RECEIPT_LIMIT
                || this == REJECTED
                || this == EXPIRED
                || this == UNRESOLVED
                || this == CHANGED
                || shared();
        }

        static Line shortage(boolean shared, int count) {
            if (shared) return count > 1 ? SHARED_INPUTS : SHARED_INPUT;
            return count > 1 ? MISSING_INPUTS : MISSING_INPUT;
        }

        boolean shared() {
            return this == SHARED_INPUT || this == SHARED_INPUTS;
        }

        boolean multiple() {
            return this == MISSING_INPUTS || this == SHARED_INPUTS;
        }

        boolean hasInput() {
            return this == MISSING_INPUT || this == MISSING_INPUTS || shared();
        }

        boolean covered(long gap) {
            return gap == 0 && (this == NONE || this == FILLED || this == TRACKED);
        }

        boolean canRefill(long gap) {
            return hasInput() || this == READY || gap == 0 && (this == NONE || this == FILLED);
        }

        boolean canPlan() {
            return this == AVAILABLE || this == REJECTED
                || this == MISSING
                || this == MISSING_INPUT
                || this == MISSING_INPUTS
                || this == UNRESOLVED
                || this == CHANGED
                || this == NO_CPU
                || this == EXPIRED
                || this == CPU_SMALL
                || this == CPU_INCOMPATIBLE;
        }
    }

    enum Request {
        PLAN,
        REFUSED,
        SINGLE,
        CONFIRM
    }

    interface Source {

        boolean accessible(EntityPlayer player);

        Snapshot read(StockTargets targets);

        boolean action(StockTargets targets, Request request, int row, BooleanSupplier valid);

        boolean acknowledge(StockTargets targets, int index, BooleanSupplier valid);

        void discard();
    }

    static final class Snapshot {

        final StockPlan[] rows;
        final boolean freeCpu;
        final Line[] lines;
        final int[] production;
        final StockInput[][] inputs;
        StockInput[] refill;
        long[] debits;
        final StockCapacity[] capacities;
        StockDelivery[] deliveries = new StockDelivery[0];

        Snapshot(StockPlan[] rows, boolean freeCpu) {
            this.rows = rows;
            lines = new Line[rows.length];
            production = new int[rows.length];
            inputs = new StockInput[rows.length][];
            capacities = new StockCapacity[rows.length];
            java.util.Arrays.fill(lines, Line.NONE);
            this.freeCpu = freeCpu;
        }
    }

    private static class Display extends GuiData {

        final boolean me;

        Display(EntityPlayer player, boolean me) {
            super(player);
            this.me = me;
        }
    }

    static final class Opening extends Display {

        final Pos pos;
        private final World world;
        private final TileEntity tile;
        private final Source source;
        private final int side;
        private final int toolSlot;
        private final ItemStack[] samples = new ItemStack[9];
        final StockTargets targets;
        long revision = UUID.randomUUID()
            .getMostSignificantBits();
        private boolean closed;
        private StockDelivery[] previous = new StockDelivery[0];

        Opening(EntityPlayerMP player, Pos pos, TileEntity tile, int side) {
            super(player, tile.getClass() != TileEntityChest.class);
            this.world = player.worldObj;
            this.pos = pos;
            this.tile = tile;
            this.source = me && supported(tile) ? MeStock.bind(tile, player) : null;
            this.side = side;
            this.toolSlot = player.inventory.currentItem;
            this.targets = StockTargets.read(player);
            for (int i = 0; i < samples.length; i++) {
                ItemStack stack = player.inventory.mainInventory[i];
                if (StockTargets.allowed(stack)) samples[i] = stack.copy();
            }
        }

        boolean valid() {
            if (closed) return false;
            EntityPlayer p = getPlayer();
            ItemStack tool = p.getHeldItem();
            int x = pos.x, y = pos.y, z = pos.z;
            if (targets != null && p.worldObj == world
                && p.dimension == pos.dimension
                && p.isEntityAlive()
                && p.getDistanceSq(x + .5, y + .5, z + .5) <= 64
                && p.inventory.currentItem == toolSlot
                && tool != null
                && tool.getItem() == GtieMod.configurationTool
                && tool.stackSize == 1
                && !tile.isInvalid()
                && tile.getWorldObj() == world
                && tile.xCoord == x
                && tile.yCoord == y
                && tile.zCoord == z
                && ServerInteractionItem.editable(p, world, pos, side, tool)
                && world.getTileEntity(x, y, z) == tile
                && accessible(p)) return true;
            closed = true;
            if (source != null) source.discard();
            ServerInteractionItem
                .tell(p, targets == null ? "gtie.stock.unreadable" : me ? "gtie.stock.denied" : "gtie.stock.unknown");
            return false;
        }

        private boolean accessible(EntityPlayer player) {
            if (me) return source != null && source.accessible(player);
            // Vanilla checks obstructions and the four neighboring blocks. Never load a missing neighbor.
            int x = pos.x, y = pos.y, z = pos.z;
            return world.blockExists(x - 1, y, z) && world.blockExists(x + 1, y, z)
                && world.blockExists(x, y, z - 1)
                && world.blockExists(x, y, z + 1)
                && world.getBlock(x, y, z) == Blocks.chest
                && ((TileEntityChest) tile).isUseableByPlayer(player)
                && Blocks.chest.func_149951_m(world, x, y, z) == tile;
        }

        boolean edit(long expected, int slot, int goal) {
            if (revision != expected || !valid()) return false;
            if (goal == 0) {
                if (slot < 0 || slot >= targets.rows.size()) return false;
                targets.rows.remove(slot);
            } else {
                if (slot < 0 || slot >= samples.length
                    || !StockTargets.matches(samples[slot], getPlayer().inventory.mainInventory[slot])
                    || !targets.set(samples[slot], goal)) return false;
            }
            if (me) source.discard();
            targets.save(getPlayer());
            revision++;
            return true;
        }

        boolean action(long expected, Request request) {
            return action(expected, request, -1);
        }

        boolean action(long expected, Request request, int row) {
            if (request == Request.SINGLE) {
                if (row < 0 || row >= StockTargets.LIMIT) return false;
            } else if (row != -1) return false;
            if (!me || revision != expected || !valid() || !targets.same(StockTargets.read(getPlayer()))) return false;
            // Consume the displayed revision even on a refusal. Nothing on the wire describes an item or CPU.
            revision++;
            return source.action(targets, request, row, this::valid);
        }

        boolean acknowledge(long expected, int index) {
            if (!me || revision != expected || !valid() || !targets.same(StockTargets.read(getPlayer()))) return false;
            revision++;
            return source.acknowledge(targets, index, this::valid);
        }

        void write(PacketBuffer out) {
            if (!valid()) return;
            Snapshot snapshot = me ? source.read(targets) : null;
            if (me) {
                if (snapshot == null) return;
                // A delayed acknowledgement must not dismiss a different row or a changed count.
                if (StockDelivery.changed(previous, snapshot.deliveries)) revision++;
                previous = snapshot.deliveries;
            }
            out.writeLong(revision);
            out.writeInt(pos.x);
            out.writeInt(pos.y);
            out.writeInt(pos.z);
            out.writeByte(targets.rows.size());
            if (me) out.writeBoolean(snapshot.freeCpu);
            int index = 0;
            for (StockTargets.Target row : targets.rows) {
                // Use local names on the client. Never transmit the entire inventory or the sample's NBT.
                out.writeInt(Item.getIdFromItem(row.sample.getItem()));
                out.writeInt(row.sample.getItemDamage());
                out.writeBoolean(row.sample.hasTagCompound());
                out.writeInt(row.goal);
                if (me) {
                    StockPlan plan = snapshot.rows[index];
                    out.writeLong(plan.held);
                    out.writeLong(plan.incoming);
                    out.writeLong(plan.batch);
                    out.writeByte(snapshot.lines[index].ordinal());
                } else out.writeInt(row.held((TileEntityChest) tile));
                int matching = 0;
                for (int i = 0; i < samples.length; i++) {
                    if (StockTargets.matches(row.sample, getPlayer().inventory.mainInventory[i])) matching |= 1 << i;
                }
                out.writeShort(matching);
                if (me && snapshot.rows[index].batch == StockPlan.VARIABLE && snapshot.lines[index] == Line.READY)
                    out.writeInt(snapshot.production[index]);
                if (me && snapshot.lines[index].hasInput())
                    StockInput.writeAll(out, snapshot.inputs[index], getPlayer().inventory.mainInventory);
                if (me && snapshot.lines[index] == Line.CPU_SMALL) snapshot.capacities[index].write(out);
                index++;
            }
            if (me && snapshot.debits != null) {
                // Outside both the receipt count range and the combined refill marker.
                out.writeByte(StockReview.DEBITS);
                for (long debit : snapshot.debits) out.writeLong(debit);
            }
            if (me && snapshot.refill != null) {
                // Zero is never a valid receipt count. Old clients reject this extension.
                out.writeByte(0);
                StockInput.writeList(out, snapshot.refill, getPlayer().inventory.mainInventory);
            }
            if (me && snapshot.deliveries.length > 0) {
                out.writeByte(snapshot.deliveries.length);
                for (StockDelivery delivery : snapshot.deliveries) delivery.write(out);
            }
        }
    }

    // Finish the vanilla placement packet first. It replaces the held stack with a copy and can
    // address an inventory slot for resync. A stock window deliberately has no such slots.
    private final Map<EntityPlayerMP, Opening> pendingWindows = new HashMap<>();

    void open(EntityPlayerMP player, Pos pos, TileEntity tile, int side) {
        Opening opening = new Opening(player, pos, tile, side);
        if (player.openContainer == player.inventoryContainer && opening.valid()) pendingWindows.put(player, opening);
    }

    void finishTick() {
        if (pendingWindows.isEmpty()) return;
        pendingWindows.forEach((player, opening) -> {
            if (player.openContainer == player.inventoryContainer && !player.isDead && opening.valid())
                GuiManager.open(this, opening, player);
        });
        clear();
    }

    void clear() {
        pendingWindows.clear();
    }

    @Override
    public String getFactoryName() {
        return "gtie:local_stock";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        return data.getPlayer() == player && (data.isClient() || (data instanceof Opening && ((Opening) data).valid()));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        buffer.writeBoolean(((Display) data).me);
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        return new Display(player, buffer != null && buffer.readableBytes() == 1 && buffer.readBoolean());
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        boolean me = ((Display) data).me;
        ModularPanel panel = ModularPanel.defaultPanel("gtie_stock", 306, me ? 216 : 174);
        Sync sync = new Sync(data instanceof Opening ? (Opening) data : null, me);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        manager.syncValue("stock", 0, sync);
        if (data.isClient()) StockView.populate(panel, sync);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel mainPanel) {
        return new ModularScreen(GtieMod.ID, mainPanel);
    }

    static final class Sync extends SyncHandler<Sync> {

        private static final int UPDATE = 1, EDIT = 2, PLAN = 3, CONFIRM = 4, ACKNOWLEDGE = 5, REFUSED = 6, SINGLE = 7;
        private final Opening opening;
        private final AtomicReference<Command> pending = new AtomicReference<>();
        private long next;
        private volatile StockView.Page page;

        final boolean me;

        Sync(Opening opening, boolean me) {
            this.me = me;
            this.opening = opening;
            allowC2S();
        }

        private static final class Command {

            final long revision;
            final int id, slot, goal;

            Command(int id, PacketBuffer buffer) {
                this.id = id;
                revision = buffer.readLong();
                slot = id == EDIT || id == ACKNOWLEDGE || id == SINGLE ? buffer.readUnsignedByte() : -1;
                goal = id == EDIT ? buffer.readInt() : -1;
            }
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (opening == null || pending.get() != null) return;
            if (id == EDIT && buffer.readableBytes() == 13
                || me && (id == ACKNOWLEDGE || id == SINGLE) && buffer.readableBytes() == 9
                || me && (id == PLAN || id == CONFIRM || id == REFUSED) && buffer.readableBytes() == 8)
                pending.compareAndSet(null, new Command(id, buffer));
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            long now = GtieMod.TELEMETRY.tick();
            if (opening == null || now < next
                || getSyncManager().getPlayer() != opening.getPlayer()
                || opening.getPlayer().openContainer != getSyncManager().getContainer()
                || !opening.valid()) return;
            next = now + (me ? 10 : 5);
            Command command = pending.getAndSet(null);
            if (command != null) {
                if (command.id == EDIT) {
                    if (!opening.edit(command.revision, command.slot, command.goal))
                        ServerInteractionItem.tell(opening.getPlayer(), "gtie.stock.rejected");
                } else if (command.id == ACKNOWLEDGE) {
                    if (!opening.acknowledge(command.revision, command.slot))
                        ServerInteractionItem.tell(opening.getPlayer(), "gtie.stock.delivery_changed");
                } else {
                    Request request = command.id == CONFIRM ? Request.CONFIRM
                        : command.id == REFUSED ? Request.REFUSED
                            : command.id == SINGLE ? Request.SINGLE : Request.PLAN;
                    if (!opening.action(command.revision, request, command.slot))
                        ServerInteractionItem.tell(opening.getPlayer(), "gtie.stock.review");
                }
            }
            syncToClient(UPDATE, opening::write);
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {
            page = id == UPDATE ? StockView.Page.read(buffer, me) : null;
        }

        @SideOnly(Side.CLIENT)
        StockView.Page visible() {
            StockView.Page current = page;
            return current != null && current.fresh() ? current : null;
        }

        @SideOnly(Side.CLIENT)
        boolean single(StockView.Page shown, int row) {
            StockView.Page live = visible();
            if (!me || live == null
                || shown == null
                || !isValid()
                || live.revision != shown.revision
                || !shown.review.selectable(row)
                || !live.review.selectable(row)) return false;
            syncToServer(SINGLE, buf -> {
                buf.writeLong(shown.revision);
                buf.writeByte(row);
            });
            return true;
        }

        @SideOnly(Side.CLIENT)
        boolean order(StockView.Page shown, boolean confirm) {
            StockView.Page current = visible();
            if (!me || current == null
                || !isValid()
                || current.revision != shown.revision
                || !current.review.enabled(confirm)) return false;
            int command = confirm ? CONFIRM : shown.review.refusedOnly() ? REFUSED : PLAN;
            syncToServer(command, buf -> buf.writeLong(current.revision));
            return true;
        }

        @SideOnly(Side.CLIENT)
        boolean acknowledge(StockView.Page shown, int index) {
            StockView.Page live = visible();
            if (!me || !isValid()
                || shown == null
                || live == null
                || live.revision != shown.revision
                || index < 0
                || index >= shown.deliveries.length
                || !shown.deliveries[index].canClear()) return false;
            syncToServer(ACKNOWLEDGE, buf -> {
                buf.writeLong(shown.revision);
                buf.writeByte(index);
            });
            return true;
        }

        @SideOnly(Side.CLIENT)
        boolean request(StockView.Page shown, int slot, int goal) {
            StockView.Page current = visible();
            if (current == null || current.revision != shown.revision || !isValid()) return false;
            syncToServer(EDIT, buf -> {
                buf.writeLong(current.revision);
                buf.writeByte(slot);
                buf.writeInt(goal);
            });
            return true;
        }
    }
}
