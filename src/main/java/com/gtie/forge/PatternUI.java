package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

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
final class PatternUI implements UIFactory<GuiData> {

    static final PatternUI INSTANCE = new PatternUI();
    private final Map<EntityPlayerMP, Offer> pending = new HashMap<>();

    interface Offer {

        boolean valid(EntityPlayer player);

        PatternPage preview();

        int confirm(PatternPage page);
    }

    static final class Display extends GuiData {

        final Offer source;
        final PatternPage page;
        final long revision;

        Display(EntityPlayer actor, Offer source, PatternPage page, long revision) {
            super(actor);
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
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        if (!player.worldObj.isRemote || buffer == null || buffer.readableBytes() < 8)
            return new Display(player, null, null, 0);
        long revision = buffer.readLong();
        return new Display(player, null, PatternPage.read(buffer, player.dimension), revision);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        Display display = (Display) data;
        ModularPanel panel = ModularPanel.defaultPanel("gtie_bending", 310, 194);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(display);
        manager.syncValue("install", 0, sync);
        if (data.isClient()) PatternView.populate(panel, display.page, sync);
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
        private boolean processed;

        Sync(Display display) {
            this.display = display;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (id == 1 && display.source != null
                && display.page != null
                && display.page.count() > 0
                && buffer.readableBytes() == 8
                && buffer.readLong() == display.revision) submitted.set(true);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            if (!submitted.get() || processed
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            int done = INSTANCE.canInteractWith(player, display) ? display.source.confirm(display.page) : 0;
            if (done == 0) ServerInteractionItem.tell(player, "gtie.pattern.stale");
            else ServerInteractionItem.tell(player, "gtie.pattern.result", done, display.page.count());
            // source.valid() expires after one attempt. Vanilla closes the container on its next tick.
        }

        @SideOnly(Side.CLIENT)
        boolean confirm() {
            if (!submitted.compareAndSet(false, true)) return false;
            syncToServer(1, buf -> buf.writeLong(display.revision));
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {}
    }
}
