package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.api.drawable.IDrawable;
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
import io.netty.buffer.Unpooled;

/**
 * An optional NEI or stored plate review supersedes both hotbar quotes. Only a separate confirmation can spend a blank.
 */
final class PatternUI implements UIFactory<GuiData> {

    private static final int HAS_RECEIPT = 128;
    static final PatternUI INSTANCE = new PatternUI();
    private final Map<EntityPlayerMP, Offer> pending = new HashMap<>();

    enum Source {

        ITEMS,
        INGOTS,
        TARGETS,
        PAIRED_TARGETS,
        WATCHED,
        REMAINDER,
        PAIRED_INGOTS,
        PAIRED_WATCHED;

        boolean pairedPlates() {
            return this == PAIRED_TARGETS || this == PAIRED_INGOTS || this == PAIRED_WATCHED;
        }

        boolean tracked() {
            return this == WATCHED || this == PAIRED_WATCHED;
        }

        PatternPage.Row selection(PatternPage page, int index, boolean atB) {
            if (pairedPlates()) return page.atSite(index, atB);
            return singleSitePlates() && !atB ? page.only(index) : null;
        }

        boolean singleSitePlates() {
            return this == INGOTS || this == TARGETS || this == WATCHED;
        }
    }

    enum WatchMode {

        HIDDEN,
        OFF,
        REPLACE,
        NEW,
        RECENT;

        boolean active() {
            return this == NEW || this == RECENT;
        }
    }

    interface Offer {

        boolean valid(EntityPlayer player);

        PatternPage preview();

        PatternPage pairedPreview();

        PatternLayout layout(PatternPage opened);

        PatternReceipt receipt();

        PatternPage previewRemainder(PatternReceipt opening);

        String installationWarning();

        WatchMode watchMode(PatternPage primary);

        boolean toggleWatch(PatternPage shown);

        PatternPage preview(PatternChoice choice);

        default int confirm(PatternPage page) {
            return confirm(page, null);
        }

        PatternPage previewPlates(Source source);

        default int confirm(PatternPage page, PatternChoice choice) {
            return confirm(page, choice, Source.ITEMS);
        }

        default int confirm(PatternPage page, PatternChoice choice, Source source) {
            return confirm(page, choice, source, -1);
        }

        default int confirm(PatternPage page, PatternChoice choice, Source source, int only) {
            return confirm(page, choice, source, only, false);
        }

        int confirm(PatternPage page, PatternChoice choice, Source source, int only, boolean atB);
    }

    static final class Display extends GuiData {

        final Offer source;
        final PatternPage page, pair;
        final WatchMode watch, pairWatch;
        final PatternReceipt receipt;
        final long revision;

        Display(EntityPlayer actor, Offer source, PatternPage page, long revision) {
            this(actor, source, page, null, revision);
        }

        Display(EntityPlayer actor, Offer source, PatternPage page, PatternPage pair, long revision) {
            this(
                actor,
                source,
                page,
                pair,
                revision,
                source == null ? WatchMode.HIDDEN : source.watchMode(page),
                source == null || pair == null ? WatchMode.HIDDEN : source.watchMode(pair),
                source == null ? null : source.receipt());
        }

        private Display(EntityPlayer actor, Offer source, PatternPage page, PatternPage pair, long revision,
            WatchMode watch, WatchMode pairWatch, PatternReceipt receipt) {
            super(actor);
            this.watch = watch;
            this.pairWatch = pairWatch;
            this.receipt = receipt;
            this.pair = pair;
            this.source = source;
            this.page = page;
            this.revision = revision;
        }
    }

    void open(EntityPlayerMP player, Pos pos, TileEntity tile) {
        pending.remove(player);
        Offer offer = BendingPatterns.bind(player, pos, tile);
        if (offer == null) ServerInteractionItem.tell(player, "gtie.pattern.unavailable");
        else pending.put(player, offer);
    }

    void finishTick() {
        if (pending.isEmpty()) return;
        pending.forEach((player, offer) -> {
            if (player.openContainer != player.inventoryContainer || player.isDead) return;
            PatternPage page;
            try {
                page = offer.preview();
            } catch (RuntimeException unavailable) {
                page = null;
            }
            if (page == null) ServerInteractionItem.tell(player, "gtie.pattern.unavailable");
            else GuiManager.open(
                this,
                new Display(
                    player,
                    offer,
                    page,
                    offer.pairedPreview(),
                    UUID.randomUUID()
                        .getLeastSignificantBits()),
                player);
        });
        pending.clear();
    }

    void clear() {
        pending.clear();
    }

    @Override
    public String getFactoryName() {
        return "gtie:bending_patterns";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        if (!(data instanceof Display) || data.getPlayer() != player) return false;
        Display display = (Display) data;
        return display.page != null && (data.isClient() || display.source != null && display.source.valid(player));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        Display display = (Display) data;
        if (display.source != null && canInteractWith(display.getPlayer(), display)) {
            PatternReceipt receipt = display.receipt;
            buffer.writeLong(display.revision)
                .writeByte(
                    display.watch.ordinal() | display.pairWatch.ordinal() << 3 | (receipt == null ? 0 : HAS_RECEIPT));
            display.page.write(buffer);
            if (receipt != null) receipt.write(buffer);
            if (display.pair != null) display.pair.write(buffer);
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (!player.worldObj.isRemote || buffer == null || buffer.readableBytes() < 9)
            return new Display(player, null, null, 0);
        long revision = buffer.readLong();
        int flags = buffer.readUnsignedByte(), mode = flags & 7, pairMode = (flags & ~HAS_RECEIPT) >> 3;
        if (mode >= WatchMode.values().length || pairMode >= WatchMode.values().length)
            return new Display(player, null, null, 0);
        PatternPage page = PatternPage.readOne(buffer, player.dimension);
        if (page == null || page.second != null) return new Display(player, null, null, 0);
        PatternReceipt receipt = null;
        if ((flags & HAS_RECEIPT) != 0) {
            receipt = PatternReceipt.read(buffer, page.pos);
            if (receipt == null) return new Display(player, null, null, 0);
        }
        boolean extra = buffer.isReadable();
        PatternPage pair = extra ? PatternPage.read(buffer, player.dimension) : null;
        if (extra && (!page.samePrimary(pair) || pair.second == null)) return new Display(player, null, null, 0);
        if (pairMode != 0 && (pair == null || !pair.canPairPlates())) return new Display(player, null, null, 0);
        return new Display(
            player,
            null,
            page,
            pair,
            revision,
            WatchMode.values()[mode],
            WatchMode.values()[pairMode],
            receipt);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        Display display = (Display) data;
        ModularPanel panel = ModularPanel.defaultPanel("gtie_bending", 308, 226)
            .background(IDrawable.NONE);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(display);
        manager.syncValue("install", 0, sync);
        if (data.isClient()) PatternView.populate(panel, display, sync);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GtieMod.ID, panel);
    }

    static final class Sync extends SyncHandler<Sync> {

        private static final int REQUEST = 3, INSTALL = 4, PLATES = 5, TARGETS = 6, PAIRED_TARGETS = 7, WATCHED = 8,
            TOGGLE = 9, FIRST_SINGLE = 10, FIRST_B = FIRST_SINGLE + 3, LAST_SINGLE = FIRST_B + 2,
            REMAINDER = LAST_SINGLE + 1, PAIRED_PLATES = REMAINDER + 1, PAIRED_WATCHED = PAIRED_PLATES + 1,
            LAYOUT = PAIRED_WATCHED + 1;
        private final Display display;
        private final AtomicReference<Command> pending = new AtomicReference<>();
        private boolean processed;
        private boolean planning;
        private PatternLayout layout;
        private PatternChoice choice;
        private long ticket;
        private PatternPage imported;
        private boolean reviewing;
        private Source source = Source.ITEMS;

        private int requestId() {
            if (source == Source.REMAINDER) return REMAINDER;
            if (source == Source.WATCHED) return WATCHED;
            if (source == Source.PAIRED_WATCHED) return PAIRED_WATCHED;
            if (source == Source.PAIRED_INGOTS) return PAIRED_PLATES;
            if (source == Source.PAIRED_TARGETS) return PAIRED_TARGETS;
            return source == Source.ITEMS ? REQUEST : source == Source.INGOTS ? PLATES : TARGETS;
        }

        private PatternPage sites() {
            if (source == Source.REMAINDER && display.receipt != null && display.receipt.second != null)
                return display.pair;
            return source.pairedPlates() ? display.pair : display.page;
        }

        private boolean allowed(PatternPage page) {
            if (page == null) return false;
            if (source == Source.REMAINDER) return display.receipt != null && display.receipt.canReview(display.pair);
            if (source == Source.WATCHED) return page.canFindPlates() && display.watch.active();
            if (source == Source.PAIRED_WATCHED) return page.canPairPlates() && display.pairWatch.active();
            if (source.pairedPlates()) return page.canPairPlates();
            return source == Source.ITEMS ? choice != null : page.canFindPlates();
        }

        private static final class Command {

            final int id;
            final long revision;
            final byte[] key;

            Command(int id, PacketBuffer buf) {
                this.id = id;
                revision = buf.readLong();
                key = new byte[buf.readableBytes()];
                buf.readBytes(key);
            }
        }

        Sync(Display display) {
            this.display = display;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (display.source == null || id < 1
                || id > LAYOUT
                || buffer.readableBytes() != 8 + (id == REQUEST ? PatternChoice.BYTES : 0)) return;
            Command command = new Command(id, buffer);
            if (id == INSTALL || id >= TOGGLE && id <= LAST_SINGLE || command.revision == display.revision)
                pending.compareAndSet(null, command);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            Command command = pending.getAndSet(null);
            if (command == null || processed) return;
            EntityPlayer player = display.getPlayer();
            if (player != getSyncManager().getPlayer() || player.openContainer != getSyncManager().getContainer())
                return;
            if (!reviewing && command.id == LAYOUT) {
                // Consume this window before inspecting the pair. No installation ticket, even on failure.
                processed = true;
                try {
                    if (display.pair != null && INSTANCE.canInteractWith(player, display))
                        layout = display.source.layout(display.pair);
                } catch (RuntimeException unavailable) {
                    layout = null;
                }
                syncToClient(LAYOUT, reply -> {
                    reply.writeLong(display.revision);
                    if (layout != null) layout.write(reply);
                });
                return;
            }
            if (!reviewing && (command.id == REQUEST || command.id == PLATES
                || command.id == TARGETS
                || command.id == PAIRED_TARGETS
                || command.id == PAIRED_PLATES
                || command.id == PAIRED_WATCHED
                || command.id == WATCHED
                || command.id == REMAINDER)) {
                if (command.id == REMAINDER) source = Source.REMAINDER;
                else if (command.id == PAIRED_WATCHED) source = Source.PAIRED_WATCHED;
                else if (command.id == WATCHED) source = Source.WATCHED;
                else if (command.id == PAIRED_PLATES) source = Source.PAIRED_INGOTS;
                else if (command.id == PAIRED_TARGETS) source = Source.PAIRED_TARGETS;
                else source = command.id == REQUEST ? Source.ITEMS
                    : command.id == PLATES ? Source.INGOTS : Source.TARGETS;
                reviewing = true;
                review(command.key);
                return;
            }
            if (command.id == TOGGLE) {
                WatchMode mode = toggleMode();
                if (!reviewing || command.revision != ticket || imported == null || mode == WatchMode.HIDDEN) return;
                processed = true;
                boolean saved = INSTANCE.canInteractWith(player, display) && display.source.toggleWatch(imported);
                String scope = source == Source.PAIRED_INGOTS ? "gtie.pattern.pair_" : "gtie.pattern.";
                ServerInteractionItem
                    .tell(player, saved ? scope + (mode.active() ? "stopped" : "started") : "gtie.pattern.stale");
                return;
            }
            PatternPage selected;
            int only = -1;
            boolean atB = command.id >= FIRST_B;
            if (reviewing) {
                if (command.revision != ticket || imported == null) return;
                if (command.id >= FIRST_SINGLE && command.id <= LAST_SINGLE) {
                    only = command.id - (atB ? FIRST_B : FIRST_SINGLE);
                    if (source.selection(imported, only, atB) == null) return;
                } else if (command.id != INSTALL) return;
                selected = imported;
            } else selected = command.id == 1 ? display.page : command.id == 2 ? display.pair : null;
            if (selected == null || selected.count() == 0) return;
            processed = true;
            int done = INSTANCE.canInteractWith(player, display)
                ? display.source.confirm(selected, choice, source, only, atB)
                : 0;
            int total = only < 0 ? selected.count() : 1;
            String warning = display.source.installationWarning();
            if (warning != null) ServerInteractionItem.tell(player, warning);
            else if (done == 0) ServerInteractionItem.tell(player, "gtie.pattern.stale");
            else ServerInteractionItem
                .tell(player, done < total ? "gtie.pattern.partial" : "gtie.pattern.result", done, total);
        }

        private void review(byte[] key) {
            // Decode and resolve on the server tick, once per window. Never fall back to a hotbar confirmation.
            PacketBuffer buf = new PacketBuffer(Unpooled.wrappedBuffer(key));
            try {
                boolean plates = source != Source.ITEMS;
                if (!plates) choice = PatternChoice.read(buf);
                if (allowed(sites()) && INSTANCE.canInteractWith(display.getPlayer(), display)) {
                    PatternPage fresh = source == Source.REMAINDER ? display.source.previewRemainder(display.receipt)
                        : plates ? display.source.previewPlates(source) : display.source.preview(choice);
                    if (sites().sameSites(fresh)) imported = fresh;
                }
            } catch (RuntimeException unavailable) {
                imported = null;
            } finally {
                buf.release();
            }
            ticket = UUID.randomUUID()
                .getLeastSignificantBits();
            syncToClient(requestId(), reply -> {
                reply.writeLong(display.revision)
                    .writeLong(ticket);
                if (imported != null) imported.write(reply);
            });
        }

        @SideOnly(Side.CLIENT)
        boolean requestLayout() {
            if (planning || reviewing || display.pair == null) return false;
            planning = true;
            syncToServer(LAYOUT, buf -> buf.writeLong(display.revision));
            return true;
        }

        @SideOnly(Side.CLIENT)
        PatternLayout layout() {
            return layout;
        }

        @SideOnly(Side.CLIENT)
        void request(PatternChoice selected) {
            choice = selected;
            syncToServer(REQUEST, buf -> {
                buf.writeLong(display.revision);
                selected.write(buf);
            });
        }

        @SideOnly(Side.CLIENT)
        void requestReview(Source selection) {
            source = selection;
            syncToServer(requestId(), buf -> buf.writeLong(display.revision));
        }

        private WatchMode toggleMode() {
            if (source == Source.PAIRED_INGOTS) return display.pairWatch;
            return source == Source.INGOTS ? display.watch : WatchMode.HIDDEN;
        }

        @SideOnly(Side.CLIENT)
        boolean toggleWatch() {
            if (imported == null || toggleMode() == WatchMode.HIDDEN) return false;
            syncToServer(TOGGLE, buf -> buf.writeLong(ticket));
            return true;
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(boolean paired, int only, boolean atB) {
            if (planning) return false;
            if (only >= 0) {
                if (imported == null || source.selection(imported, only, atB) == null) return false;
                syncToServer((atB ? FIRST_B : FIRST_SINGLE) + only, buf -> buf.writeLong(ticket));
                return true;
            }
            boolean custom = source != Source.ITEMS || choice != null;
            if (custom && imported == null) return false;
            int id = custom ? INSTALL : paired ? 2 : 1;
            syncToServer(id, buf -> buf.writeLong(id == INSTALL ? ticket : display.revision));
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {
            if (planning) {
                if (id != LAYOUT || reviewing || buffer.readableBytes() < 8 || buffer.readLong() != display.revision)
                    return;
                reviewing = true;
                layout = PatternLayout.read(buffer);
                return;
            }
            boolean plates = source != Source.ITEMS;
            if (id != requestId() || !plates && choice == null
                || reviewing
                || buffer.readableBytes() < 16
                || buffer.readLong() != display.revision) return;
            ticket = buffer.readLong();
            PatternPage fresh = buffer.isReadable() ? PatternPage.read(buffer, display.getPlayer().dimension) : null;
            if (allowed(sites()) && sites().sameSites(fresh) && (plates || choice.matches(fresh))) imported = fresh;
            reviewing = true;
        }

        @SideOnly(Side.CLIENT)
        boolean answered() {
            return reviewing;
        }

        @SideOnly(Side.CLIENT)
        PatternPage result() {
            return imported;
        }
    }
}
