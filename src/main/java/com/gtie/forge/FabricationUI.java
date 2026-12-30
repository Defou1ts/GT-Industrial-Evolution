package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;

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

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One immutable quote per interaction. Closing the window discards it without touching either inventory. */
final class FabricationUI implements UIFactory<GuiData> {

    static final int PAIR_HEIGHT = 213, SINGLE_HEIGHT = 125, ROW_HEIGHT = 61;
    static final FabricationUI INSTANCE = new FabricationUI();
    private final Map<EntityPlayerMP, FabricationPair> pending = new HashMap<>();

    private final Map<EntityPlayer, FabricationPair.Transfer> transfers = new WeakHashMap<>();

    void remember(EntityPlayer player, FabricationPair.Transfer transfer) {
        transfers.put(player, transfer);
    }

    FabricationPair.Transfer takeTransfer(EntityPlayer player) {
        return transfers.remove(player);
    }

    // Unlike a quote this opening has no inventory transfer, revision or command handler.
    private static final int STATUS = 0x47544945;

    private static final class Monitor extends GuiData {

        final FabricationPair source;

        Monitor(EntityPlayer viewer, FabricationPair source) {
            super(viewer);
            this.source = source;
        }
    }

    static final class Display extends GuiData {

        final FabricationPair source;
        final FabricationPlan page;
        final long revision;
        final FabricationPreset preset;
        final MaterialList materials;

        MaterialList list() {
            return page == null ? materials : page.refill;
        }

        Display(EntityPlayer actor, FabricationPair source, FabricationPlan page, long revision) {
            this(
                actor,
                source,
                page,
                revision,
                source == null || page == null ? FabricationPreset.EMPTY : source.preset(page),
                source == null || page != null ? null : source.materials());
        }

        Display(EntityPlayer actor, FabricationPair source, FabricationPlan page, long revision,
            FabricationPreset preset, MaterialList materials) {
            super(actor);
            this.materials = materials;
            this.preset = preset;
            this.source = source;
            this.page = page;
            this.revision = revision;
        }
    }

    boolean open(EntityPlayerMP player, Pos pos, TileEntity tile, FabricationPair.Transfer transfer, boolean side) {
        pending.remove(player);
        FabricationPair pair = FabricationPair.bind(player, pos, tile);
        if (pair == null) return false;
        pair.transfer = transfer;
        pair.preferRefill = side;
        pending.put(player, pair);
        return true;
    }

    void finishTick() {
        if (pending.isEmpty()) return;
        pending.forEach((player, offer) -> {
            if (player.openContainer != player.inventoryContainer || player.isDead) return;
            FabricationPlan page;
            try {
                page = offer.openingForTool();
                if (page == null && offer.materials() == null) {
                    SectionStatus.Snapshot snapshot = offer.status(player);
                    if (snapshot != null && !snapshot.idle()) {
                        GuiManager.open(this, new Monitor(player, offer), player);
                        return;
                    }
                }
            } catch (RuntimeException unavailable) {
                ServerInteractionItem.tell(player, "gtie.pair.unavailable");
                return;
            }
            if (page == null && offer.materials() == null) ServerInteractionItem.tell(
                player,
                offer.single >= 0 ? "gtie.pair.single.setup"
                    : offer.section() ? "gtie.pair.setup" : "gtie.pair.unavailable");
            else GuiManager.open(
                this,
                new Display(
                    player,
                    offer,
                    page,
                    UUID.randomUUID()
                        .getLeastSignificantBits()),
                player);
        });
        pending.clear();
    }

    void clear() {
        FabricationPair.clearTotals();
        transfers.clear();
        pending.clear();
    }

    @Override
    public String getFactoryName() {
        return "gtie:fabrication_pair";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        if (data.getPlayer() != player) return false;
        if (data instanceof Monitor) {
            FabricationPair source = ((Monitor) data).source;
            return data.isClient() || source != null && source.valid(player);
        }
        if (!(data instanceof Display)) return false;
        Display display = (Display) data;
        if (display.list() != null)
            return data.isClient() || display.source != null && display.source.canViewMaterials(player);
        return display.page != null && (data.isClient() || display.source != null && display.source.valid(player));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        if (data instanceof Monitor) {
            if (canInteractWith(data.getPlayer(), data)) buffer.writeInt(STATUS);
            return;
        }
        Display display = (Display) data;
        if (display.source != null && canInteractWith(display.getPlayer(), display)) {
            buffer.writeLong(display.revision);
            if (display.materials != null) {
                display.materials.write(buffer);
                return;
            }
            display.preset.write(buffer);
            display.page.write(buffer);
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (player.worldObj.isRemote && buffer != null && buffer.readableBytes() == 4 && buffer.readInt() == STATUS)
            return new Monitor(player, null);
        if (!player.worldObj.isRemote || buffer == null || buffer.readableBytes() < 8)
            return new Display(player, null, null, 0);
        long revision = buffer.readLong();
        if (buffer.isReadable() && buffer.getUnsignedByte(buffer.readerIndex()) == MaterialList.TAG) {
            return new Display(
                player,
                null,
                null,
                revision,
                FabricationPreset.EMPTY,
                MaterialList.read(buffer, player.dimension));
        }
        FabricationPreset preset = FabricationPreset.read(buffer);
        FabricationPlan page = FabricationPlan.read(buffer, player.dimension);
        if (preset == null || !preset.validFor(page)) return new Display(player, null, null, 0);
        return new Display(player, null, page, revision, preset, null);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        if (data instanceof Monitor) {
            ModularPanel panel = ModularPanel.defaultPanel("gtie_section_status", 308, PAIR_HEIGHT);
            manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
            SectionStatus status = new SectionStatus(((Monitor) data).source);
            manager.syncValue("progress", 0, status);
            if (data.isClient()) FabricationView.monitor(panel, status);
            return panel;
        }
        Display display = (Display) data;
        FabricationPlan page = display.page;
        InventoryTransfer transfer = display.list() != null && display.list()
            .canTransfer() ? new InventoryTransfer(display) : null;
        if (display.materials != null) {
            ModularPanel panel = ModularPanel.defaultPanel("gtie_materials", 308, PAIR_HEIGHT);
            manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
            if (transfer != null) manager.syncValue("deposit", 0, transfer);
            BatchPower power = display.materials.local() || display.materials.fromPreset
                ? new BatchPower(display.source)
                : null;
            if (power != null) manager.syncValue("power", 0, power);
            if (data.isClient()) FabricationView.materials(panel, display.materials, transfer, power);
            return panel;
        }
        int height = page == null || !page.section() ? 190 : PAIR_HEIGHT;
        if (page != null && page.single >= 0 && page.supply == null)
            height = page.goalRoute() == null ? SINGLE_HEIGHT : PAIR_HEIGHT - ROW_HEIGHT;
        ModularPanel panel = ModularPanel.defaultPanel("gtie_fabrication", 308, height);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(display);
        manager.syncValue("exchange", 0, sync);
        if (page != null && page.section()) manager.syncValue("power", 0, sync.power);
        if (transfer != null) manager.syncValue("deposit", 0, transfer);
        if (data.isClient()) FabricationView.populate(panel, display.page, display.preset, sync, transfer);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GtieMod.ID, panel);
    }

    // A single producer at a paired inlet is entirely determined by the server's quotation.
    private static final int CONFIRM_TOP_UP = 5, CONFIRM_TOTALS = 6;

    static final int ON_CHARGE = 12, ALTERNATE_ON_CHARGE = 13, TOTALS_ON_CHARGE = 14, REPEAT_ON_CHARGE = 15;

    static final int PORTION = 16, PRODUCTION = 17;

    static final class Command {

        final FabricationPlan order;
        final boolean saveOnly, onCharge;

        private Command(FabricationPlan order, boolean saveOnly) {
            this(order, saveOnly, false);
        }

        private Command(FabricationPlan order, boolean saveOnly, boolean onCharge) {
            this.order = order;
            this.saveOnly = saveOnly;
            this.onCharge = onCharge;
        }

        static Command read(FabricationPlan page, int id, long revision, PacketBuffer buf) {
            if (id == PRODUCTION) {
                if (buf.readableBytes() != 9 || buf.readLong() != revision) return null;
                FabricationPlan route = page.goalRoute();
                if (route == null || route.supply == null) return null;
                FabricationPlan load = route.supply.production(route, buf.readUnsignedByte());
                return load == null ? null : new Command(load, false);
            }
            if (id == PORTION) {
                if (page.recalled || buf.readableBytes() != 10 || buf.readLong() != revision) return null;
                FabricationPlan route = page.goalRoute();
                if (route == null || route.supply == null) return null;
                FabricationPlan order = route.supply.portion(route, buf.readUnsignedByte(), buf.readUnsignedByte());
                return order == null ? null : new Command(order, false, true);
            }
            if (id == REPEAT_ON_CHARGE) {
                if (!page.recalled || page.single < 0
                    || page.supply == null
                    || buf.readableBytes() != 9
                    || buf.readLong() != revision) return null;
                // Only a cycle count is supplied. The remembered products and active machine belong to the server.
                FabricationPlan full = page.supply.order(page);
                int cycles = buf.readUnsignedByte();
                FabricationPlan part = full == null ? null
                    : full.select(page.single == 0 ? cycles : 0, page.single == 1 ? cycles : 0);
                return part == null ? null : new Command(part, false, true);
            }
            if (page.recalled && id != CONFIRM_TOP_UP) {
                page = page.regular;
                if (page == null) return null;
            }
            if (id == CONFIRM_TOTALS || id == TOTALS_ON_CHARGE) {
                boolean onCharge = id == TOTALS_ON_CHARGE;
                if (page.stock == null || buf.readableBytes() != (onCharge ? 12 : 10) || buf.readLong() != revision)
                    return null;
                FabricationPlan order = page.stock.topUp(page, buf.readUnsignedByte(), buf.readUnsignedByte());
                if (onCharge && order != null) order = order.portion(buf.readUnsignedByte(), buf.readUnsignedByte());
                return order == null ? null : new Command(order, false, onCharge);
            }
            if (page.oneAtATime()) return null;
            if (id == CONFIRM_TOP_UP) {
                if (buf.readableBytes() != 8 || buf.readLong() != revision) return null;
                FabricationPlan route = page.goalRoute();
                if (route == null || route.supply == null || !route.supply.oneMachine()) return null;
                FabricationPlan order = route.supply.order(route);
                return order == null ? null : new Command(order, false);
            }
            if (page.single >= 0 && page.supply != null) return null;
            if (id == ON_CHARGE || id == ALTERNATE_ON_CHARGE) {
                if (!page.section()) return null;
                FabricationPlan order = page.request(id == ON_CHARGE ? 1 : 2, revision, buf);
                return order == null ? null : new Command(order, false, true);
            }
            boolean save = id == 3 || id == 4;
            if (save && (!page.section() || page.single >= 0)) return null;
            FabricationPlan order = page.request(save ? id - 2 : id, revision, buf);
            return order == null ? null : new Command(order, save);
        }
    }

    // Separate from loading. Even a valid request cannot address a player slot or specify an item.
    static final class InventoryTransfer extends SyncHandler<InventoryTransfer> {

        private final Display display;
        private static final int DEPOSIT = 7, COLLECT = 8, LEAVE_SURPLUS = 9, EXCHANGE = 10, EXCHANGE_EXACT = 11;
        private static final int REPEAT = 12, CHARGED = 13;

        private static final class Request {

            final int command, batches;

            Request(int command, int batches) {
                this.command = command;
                this.batches = batches;
            }
        }

        private final AtomicReference<Request> requested = new AtomicReference<>();
        private boolean processed;

        InventoryTransfer(Display display) {
            this.display = display;
            allowC2S();
        }

        static boolean accepts(boolean pickup, boolean exactOffered, int id, long revision, PacketBuffer buf) {
            boolean valid = pickup ? id == COLLECT || id == LEAVE_SURPLUS && exactOffered : id == DEPOSIT;
            return valid && buf.readableBytes() == 8 && buf.readLong() == revision;
        }

        static boolean acceptsExchange(boolean full, boolean exact, int id, long revision, PacketBuffer buf) {
            return (id == EXCHANGE && full || id == EXCHANGE_EXACT && exact) && buf.readableBytes() == 8
                && buf.readLong() == revision;
        }

        static int readBatches(int limit, long revision, PacketBuffer buf) {
            return readBatches(limit, revision, buf, false);
        }

        static int readBatches(int limit, long revision, PacketBuffer buf, boolean guarded) {
            if (buf.readableBytes() != 9 || buf.readLong() != revision) return 0;
            int count = buf.readUnsignedByte();
            return count >= (guarded ? 1 : 2) && count <= limit && limit <= 64 ? count : 0;
        }

        @Override
        public void readOnServer(int id, PacketBuffer buf) {
            MaterialList list = display.list();
            if (id == REPEAT || id == CHARGED) {
                int count = readBatches(list.batchLimit, display.revision, buf, id == CHARGED);
                if (list.deposit && (list.local() ? count >= list.firstDeposit()
                    : id == REPEAT && list.fromPreset && count >= list.firstGroup()))
                    requested.compareAndSet(null, new Request(id == CHARGED ? CHARGED : DEPOSIT, count));
                return;
            }
            if (id == DEPOSIT && list.transferCount() == 0) return;
            boolean valid = id == EXCHANGE || id == EXCHANGE_EXACT
                ? acceptsExchange(
                    list.pickup != null && list.pickup.exchange != null,
                    list.exact != null && list.exact.exchange != null,
                    id,
                    display.revision,
                    buf)
                : (id != COLLECT || list.pickup != null && list.pickup.ready)
                    && accepts(list.pickup != null, list.exact != null && list.exact.ready, id, display.revision, buf);
            if (valid) requested.compareAndSet(null, new Request(id, 1));
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            Request request = requested.get();
            if (processed || request == null
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            MaterialList list = display.list();
            int command = request.command;
            boolean exchange = command == EXCHANGE || command == EXCHANGE_EXACT;
            boolean exact = command == LEAVE_SURPLUS || command == EXCHANGE_EXACT;
            boolean deposit = command == DEPOSIT || command == CHARGED;
            boolean ok = INSTANCE.canInteractWith(player, display) && (exchange ? display.source.exchange(list, exact)
                : deposit ? display.source.deposit(list, request.batches, command == CHARGED)
                    : display.source.collect(list, exact));
            if (!ok) ServerInteractionItem.tell(player, "gtie.pair.stale");
            else if (deposit) ServerInteractionItem.tell(
                player,
                "gtie.batch.deposited",
                request.batches == 1 ? list.transferCount()
                    : list.batches(request.batches)
                        .transferCount());
            else {
                BatchPickup taken = list.choice(exact);
                if (exchange) ServerInteractionItem
                    .tell(player, "gtie.batch.exchanged", taken.total(), taken.exchange.refill.transferCount());
                else ServerInteractionItem.tell(player, "gtie.batch.pickedUp", taken.total());
            }
        }

        @SideOnly(Side.CLIENT)
        boolean deposit(int count, boolean guarded) {
            if (count == 1 && !guarded) return confirm(false, false);
            MaterialList selected = display.list()
                .batches(count);
            if (selected == null || !selected.deposit
                || !requested.compareAndSet(null, new Request(guarded ? CHARGED : DEPOSIT, count))) return false;
            syncToServer(
                guarded ? CHARGED : REPEAT,
                buf -> buf.writeLong(display.revision)
                    .writeByte(count));
            return true;
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(boolean exact, boolean exchange) {
            int command = exchange ? exact ? EXCHANGE_EXACT : EXCHANGE
                : exact ? LEAVE_SURPLUS : display.list().pickup != null ? COLLECT : DEPOSIT;
            if (!requested.compareAndSet(null, new Request(command, 1))) return false;
            syncToServer(command, buf -> buf.writeLong(display.revision));
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {}
    }

    static final class Sync extends SyncHandler<Sync> {

        private final Display display;
        private final AtomicBoolean submitted = new AtomicBoolean();
        private final AtomicReference<Command> chosen = new AtomicReference<>();
        private boolean processed;

        final BatchPower power;

        Sync(Display display) {
            this.display = display;
            power = new BatchPower(display.source);
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (display.source == null || display.page == null || chosen.get() != null) return;
            Command choice = Command.read(display.page, id, display.revision, buffer);
            if (choice != null) chosen.compareAndSet(null, choice);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            Command choice = chosen.get();
            if (choice == null || processed
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            FabricationPlan order = choice.order;
            if (!INSTANCE.canInteractWith(player, display)
                || !display.source.submit(order, choice.saveOnly, choice.onCharge))
                ServerInteractionItem.tell(player, "gtie.pair.stale");
            else if (choice.saveOnly)
                ServerInteractionItem.tell(player, "gtie.preset.saved", order.lanes[0].cycles, order.lanes[1].cycles);
            else if (order.section()) ServerInteractionItem.tell(player, "gtie.pair.loaded", order.inputs());
            else ServerInteractionItem.tell(player, "gtie.pair.result", order.returns(), order.inputs());
            // source.valid() expires after one attempt. Vanilla closes the container on its next tick.
        }

        @SideOnly(Side.CLIENT)
        boolean submit(boolean alternate, FabricationPlan order, boolean saveOnly) {
            return submit(alternate, order, saveOnly, false);
        }

        @SideOnly(Side.CLIENT)
        boolean submit(boolean alternate, FabricationPlan order, boolean saveOnly, boolean onCharge) {
            if (!submitted.compareAndSet(false, true)) return false;
            if (order.supply != null && order.supply.batches > 1) {
                if (onCharge || saveOnly) return false;
                syncToServer(
                    PRODUCTION,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(order.supply.batches));
                return true;
            }
            if (onCharge && order.supply != null) {
                StageWork next = order.supply.processing;
                syncToServer(
                    PORTION,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(next.bends)
                        .writeByte(next.draws));
                return true;
            }
            if (order.stock != null) {
                if (saveOnly) return false;
                syncToServer(onCharge ? TOTALS_ON_CHARGE : CONFIRM_TOTALS, buf -> {
                    buf.writeLong(display.revision)
                        .writeByte(order.stock.required[0])
                        .writeByte(order.stock.required[1]);
                    if (onCharge) buf.writeByte(order.lanes[0].cycles)
                        .writeByte(order.lanes[1].cycles);
                });
                return true;
            }
            if (order.single >= 0 && (display.page.single < 0 || display.page.supply != null)) {
                if (saveOnly) return false;
                if (onCharge) {
                    if (!display.page.recalled || order.single != display.page.single) return false;
                    syncToServer(
                        REPEAT_ON_CHARGE,
                        buf -> buf.writeLong(display.revision)
                            .writeByte(order.lanes[order.single].cycles));
                } else syncToServer(CONFIRM_TOP_UP, buf -> buf.writeLong(display.revision));
                return true;
            }
            int id = onCharge ? (alternate ? ALTERNATE_ON_CHARGE : ON_CHARGE)
                : (alternate ? 2 : 1) + (saveOnly ? 2 : 0);
            syncToServer(id, buf -> {
                buf.writeLong(display.revision);
                if (order.section()) {
                    for (int i = 0; i < 2; i++) {
                        if (order.includes(i)) buf.writeByte(order.lanes[i].cycles);
                    }
                }
            });
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {}
    }
}
