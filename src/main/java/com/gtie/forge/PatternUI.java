package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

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

/** One immutable quote per interaction. Closing the window discards it without touching either inventory. */
final class PatternUI implements UIFactory<GuiData> {

    static final PatternUI INSTANCE = new PatternUI();
    private final Map<EntityPlayerMP, Offer> pending = new HashMap<>();

    interface Offer {

        boolean valid(EntityPlayer player);

        PatternPage preview();

        PatternPage pairedPreview();

        int confirm(PatternPage page);
    }

    static final class Display extends GuiData {

        final Offer source;
        final PatternPage page, pair;
        final long revision;

        Display(EntityPlayer actor, Offer source, PatternPage page, long revision) {
            this(actor, source, page, null, revision);
        }

        Display(EntityPlayer actor, Offer source, PatternPage page, PatternPage pair, long revision) {
            super(actor);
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
            buffer.writeLong(display.revision);
            display.page.write(buffer);
            if (display.pair != null) display.pair.write(buffer);
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (!player.worldObj.isRemote || buffer == null || buffer.readableBytes() < 8)
            return new Display(player, null, null, 0);
        long revision = buffer.readLong();
        PatternPage page = PatternPage.readOne(buffer, player.dimension);
        boolean extra = buffer.isReadable();
        PatternPage pair = extra ? PatternPage.read(buffer, player.dimension) : null;
        if (page == null || page.second != null || extra && (!page.samePrimary(pair) || pair.second == null))
            return new Display(player, null, null, 0);
        return new Display(player, null, page, pair, revision);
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

        private final Display display;
        private final AtomicInteger submitted = new AtomicInteger();
        private boolean processed;

        Sync(Display display) {
            this.display = display;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            PatternPage selected = id == 1 ? display.page : id == 2 ? display.pair : null;
            if (display.source != null && selected != null
                && selected.count() > 0
                && buffer.readableBytes() == 8
                && buffer.readLong() == display.revision) submitted.compareAndSet(0, id);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            int id = submitted.get();
            if (id == 0 || processed
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            PatternPage selected = id == 1 ? display.page : display.pair;
            int done = INSTANCE.canInteractWith(player, display) ? display.source.confirm(selected) : 0;
            if (done == 0) ServerInteractionItem.tell(player, "gtie.pattern.stale");
            else ServerInteractionItem.tell(player, "gtie.pattern.result", done, selected.count());
            // source.valid() expires after one attempt. Vanilla closes the container on its next tick.
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(boolean paired) {
            int id = paired ? 2 : 1;
            if (!submitted.compareAndSet(0, id)) return false;
            syncToServer(id, buf -> buf.writeLong(display.revision));
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {}
    }
}
