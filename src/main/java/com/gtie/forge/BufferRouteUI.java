package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.Container;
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

final class BufferRouteUI implements UIFactory<GuiData> {

    static final BufferRouteUI INSTANCE = new BufferRouteUI();
    private final Map<EntityPlayerMP, Runnable> pending = new HashMap<>();

    private static final class Display extends GuiData {

        final BufferRoute route;
        final BufferOffer page;
        final long revision;
        final GatherStock stock;

        Display(EntityPlayer player, BufferRoute route, BufferOffer page, GatherStock stock, long revision) {
            super(player);
            this.route = route;
            this.page = page;
            this.stock = stock;
            this.revision = revision;
        }
    }

    boolean open(EntityPlayerMP player, Pos pos, TileEntity tile, boolean edge) {
        pending.remove(player);
        BufferRoute route = edge ? BufferRoute.gather(player, pos, tile) : BufferRoute.bind(player, pos, tile);
        if (route == null) return false;
        pending.put(
            player,
            () -> {
                if (player.openContainer == player.inventoryContainer && !player.isDead) show(player, route, true);
            });
        return true;
    }

    private void show(EntityPlayerMP player, BufferRoute route, boolean inspect) {
        BufferOffer offer = route == null ? null : route.preview();
        GatherStock stock = inspect ? route.watch() : null;
        if (offer == null && stock == null) {
            if (!inspect) player.closeScreen();
            ServerInteractionItem.tell(player, "gtie.route.blocked");
            return;
        }
        long revision = UUID.randomUUID()
            .getLeastSignificantBits();
        GuiManager.open(this, new Display(player, route, stock == null ? offer : null, stock, revision), player);
    }

    void finishTick() {
        pending.values()
            .forEach(Runnable::run);
        clear();
    }

    void clear() {
        pending.clear();
    }

    @Override
    public String getFactoryName() {
        return "gtie:buffer_route";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        if (!(data instanceof Display) || data.getPlayer() != player) return false;
        Display display = (Display) data;
        return (display.page != null || display.stock != null)
            && (data.isClient() || display.route != null && display.route.valid(player));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        Display display = (Display) data;
        if (display.route != null && canInteractWith(display.getPlayer(), display)) {
            // UUID v4 least-significant bits include the variant, so a normal revision can never be zero.
            if (display.stock != null) {
                buffer.writeLong(0L)
                    .writeLong(display.revision);
                display.stock.write(buffer);
            } else {
                buffer.writeLong(display.revision);
                display.page.write(buffer);
            }
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (!player.worldObj.isRemote || buffer == null || buffer.readableBytes() < 8)
            return new Display(player, null, null, null, 0);
        long revision = buffer.readLong();
        if (revision != 0) return new Display(player, null, BufferOffer.read(buffer, player.dimension), null, revision);
        if (buffer.readableBytes() < 8) return new Display(player, null, null, null, 0);
        revision = buffer.readLong();
        return new Display(player, null, null, revision == 0 ? null : GatherStock.read(buffer), revision);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        Display display = (Display) data;
        ModularPanel panel = ModularPanel.defaultPanel(
            "gtie_buffer_route",
            308,
            display.stock != null ? 212
                : display.page == null ? 131
                    : !display.page.combinations.isEmpty() ? 234
                        : display.page.branch != null ? 212
                            : display.page.rows.size() > 1 || display.page.hasRecipes() ? 209 : 131);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(display);
        manager.syncValue("transfer", 0, sync);
        if (data.isClient() && display.stock != null) GatherStockView.populate(panel, sync);
        else if (data.isClient() && display.page != null) {
            if (display.page.branch == null) BufferRouteView.populate(panel, display.page, sync);
            else BufferSplitView.populate(panel, display.page, sync);
        }
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GtieMod.ID, panel);
    }

    static final class Sync extends SyncHandler<Sync> {

        private final Display display;
        private final AtomicBoolean submitted = new AtomicBoolean();

        private static final class Approval {

            final BufferOffer.Selection order;
            final boolean onCharge;

            Approval(BufferOffer.Selection order, boolean onCharge) {
                this.order = order;
                this.onCharge = onCharge;
            }
        }

        private final AtomicReference<Approval> chosen = new AtomicReference<>();
        private static final int REVIEW = 15;
        private final AtomicBoolean review = new AtomicBoolean();
        private volatile GatherStock reading;
        private volatile BatchPower.Sample charge;
        private long nextReading;
        private boolean processed;

        Sync(Display display) {
            this.display = display;
            reading = display.stock;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (display.route == null) return;
            if (display.stock != null) {
                if (id == REVIEW && buffer.readableBytes() == 8 && buffer.readLong() == display.revision)
                    review.set(true);
                return;
            }
            if (display.page == null || chosen.get() != null) return;
            BufferOffer.Selection order = display.page.request(id, display.revision, buffer);
            if (order != null) chosen.compareAndSet(null, new Approval(order, id == BufferOffer.ON_CHARGE));
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            if (processed || display.route == null
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            if (display.stock != null) {
                if (review.get()) {
                    processed = true;
                    if (!display.route.valid(player)) return;
                    EntityPlayerMP owner = (EntityPlayerMP) player;
                    // GuiManager replaces the container itself. A vanilla close packet can close the new window.
                    Container monitor = owner.openContainer;
                    INSTANCE.pending.put(
                        owner,
                        () -> {
                            if (owner.openContainer == monitor && !owner.isDead)
                                INSTANCE.show(owner, display.route.review(owner), false);
                        });
                    return;
                }
                long tick = GtieMod.TELEMETRY.tick();
                if (tick < nextReading) return;
                nextReading = tick + 10;
                GatherStock stock = display.route.sample(player);
                if (stock == null) syncToClient(0, buf -> {});
                else syncToClient(2, stock::write);
                return;
            }
            if (display.page == null) return;
            Approval request = chosen.get();
            if (request == null) {
                if (display.page.gathering() && display.page.preset != null) {
                    long tick = GtieMod.TELEMETRY.tick();
                    if (tick < nextReading) return;
                    nextReading = tick + 5;
                    BatchPower.Sample sample = display.route.gatherPower(player);
                    if (sample == null) syncToClient(0, buf -> {});
                    else syncToClient(1, sample::write);
                }
                return;
            }
            processed = true;
            BufferOffer.Selection selection = request.order;
            BufferOffer quote = display.page.quoteFor(selection);
            if (!INSTANCE.canInteractWith(player, display) || !display.route.confirm(selection, request.onCharge))
                ServerInteractionItem.tell(player, "gtie.route.stale");
            else if (selection.shared()) ServerInteractionItem
                .tell(player, "gtie.supply.shared.done", selection.count, selection.cycles(0), selection.cycles(1));
            else if (quote.pool != null && !quote.pool.local() && !quote.pairedLots()) {
                int first = quote.pool.firstDebit(selection.total());
                ServerInteractionItem.tell(player, "gtie.gather.done", first, selection.total() - first);
            } else if (display.page.gathering())
                ServerInteractionItem.tell(player, "gtie.gather.done", selection.count, selection.extra);
            else if (display.page.branch != null)
                ServerInteractionItem.tell(player, "gtie.split.done", selection.count, selection.extra);
            else ServerInteractionItem.tell(player, "gtie.route.done", selection.total());
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(BufferOffer.Selection choice) {
            return confirm(choice, false);
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(BufferOffer.Selection choice, boolean onCharge) {
            if (!submitted.compareAndSet(false, true)) return false;
            if (onCharge) {
                syncToServer(
                    BufferOffer.ON_CHARGE,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(choice.orders));
                return true;
            }
            int id;
            if (display.page.quoteFor(choice) != display.page) {
                syncToServer(BufferOffer.COMBINE, buf -> display.page.writeCombination(buf, display.revision, choice));
                return true;
            }
            if (choice.orders > 1) {
                syncToServer(
                    BufferOffer.SERIES,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(choice.orders));
                return true;
            }
            if (choice == display.page.preset) {
                syncToServer(9, buf -> buf.writeLong(display.revision));
                return true;
            }
            if (choice.joint() && choice.second.inletOnly()) {
                syncToServer(
                    10,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(display.page.rows.indexOf(choice.row))
                        .writeByte(choice.machine)
                        .writeByte(choice.wanted)
                        .writeByte(choice.otherWanted));
                return true;
            }
            if (choice.joint()) {
                syncToServer(
                    display.page.gathering() ? 11 : 7,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(display.page.rows.indexOf(choice.row))
                        .writeByte(choice.machine)
                        .writeByte(choice.wanted)
                        .writeByte(
                            (display.page.gathering() ? display.page.branchRows : display.page.rows)
                                .indexOf(choice.second))
                        .writeByte(choice.otherWanted));
                return true;
            }
            if (choice.machine >= 0) {
                syncToServer(
                    choice.shared() ? 8 : 6,
                    buf -> buf.writeLong(display.revision)
                        .writeByte(display.page.rows.indexOf(choice.row))
                        .writeByte(choice.shared() ? choice.wanted : choice.machine)
                        .writeByte(choice.shared() ? choice.otherWanted : choice.wanted));
                return true;
            }
            if (display.page.gathering()) id = 5;
            else if (display.page.branch != null) id = display.page.splitsStack(choice) ? 3 : 4;
            else id = choice.second == null ? 1 : 2;
            syncToServer(id, buf -> {
                buf.writeLong(display.revision)
                    .writeByte(display.page.rows.indexOf(choice.row))
                    .writeByte(choice.count);
                if (id == 4 || id == 5) buf.writeByte(display.page.branchRows.indexOf(choice.second))
                    .writeByte(choice.extra);
                else if (id == 3) buf.writeByte(choice.extra);
                else if (choice.second != null) buf.writeByte(display.page.rows.indexOf(choice.second))
                    .writeByte(choice.extra);
            });
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {
            if (display.stock != null) reading = id == 2 ? GatherStock.read(buffer) : null;
            else charge = id == 1 ? BatchPower.Sample.read(buffer) : null;
        }

        GatherStock stock() {
            GatherStock sample = reading;
            return sample != null && sample.fresh() ? sample : null;
        }

        @SideOnly(Side.CLIENT)
        boolean review() {
            if (stock() == null || !submitted.compareAndSet(false, true)) return false;
            syncToServer(REVIEW, buf -> buf.writeLong(display.revision));
            return true;
        }

        BatchPower.Sample current() {
            BatchPower.Sample sample = charge;
            return sample != null && sample.fresh() ? sample : null;
        }
    }
}
