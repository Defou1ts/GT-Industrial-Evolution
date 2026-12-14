package com.gtie.forge;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.cleanroommc.modularui.widgets.slot.PlayerSlotGroup;
import com.gtie.domain.TerminalFeed;
import com.gtie.domain.TerminalProtocol;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only a local server block interaction can create a session. The factory never accepts a target from the wire. */
final class TerminalUI implements UIFactory<GuiData> {

    static final TerminalUI INSTANCE = new TerminalUI();
    private final Map<EntityPlayer, Long> cooldown = new WeakHashMap<>();

    static final class Opening extends GuiData {

        final TerminalSession session;

        Opening(EntityPlayerMP player, TerminalSession session) {
            super(player);
            this.session = session;
        }
    }

    void open(EntityPlayerMP player, TerminalTile tile) {
        long tick = GtieMod.TELEMETRY.tick();
        if (tick < cooldown.getOrDefault(player, 0L)) return;
        cooldown.put(player, tick + TerminalSession.INTERVAL);
        TerminalSession session = TerminalSession.open(player, tile);
        if (session == null) {
            ServerInteractionItem.tell(player, "gtie.terminal.denied");
            return;
        }
        GuiManager.open(this, new Opening(player, session), player);
    }

    @Override
    public String getFactoryName() {
        return "gtie:industrial_terminal";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        return data.getPlayer() == player
            && (data.isClient() || (data instanceof Opening && ((Opening) data).session.valid(player)));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        // All display data is sent by the authorized container, never via the opening packet.
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        // ModularUI also accepts client requests to open factories. A wire opening has no server authority.
        return new GuiData(player);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        ModularPanel panel = ModularPanel.defaultPanel("gtie_terminal", 310, 236);
        PageSync sync = new PageSync(data instanceof Opening ? ((Opening) data).session : null);
        // An explicit empty group prevents ModularUI from auto-binding all 36 player slots.
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        manager.syncValue("telemetry", 0, sync);
        if (data.isClient()) TerminalView.populate(panel, sync);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel mainPanel) {
        return new ModularScreen(GtieMod.ID, mainPanel);
    }

    static final class PageSync extends SyncHandler<PageSync> {

        private static final int PAGE = 1, REQUEST = 2;
        private final TerminalSession session;
        private final AtomicReference<byte[]> pending = new AtomicReference<>();
        final TerminalFeed feed;

        PageSync(TerminalSession session) {
            this.session = session;
            this.feed = session == null ? new TerminalFeed() : null;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            // No world access on the packet callback. Bound the mailbox even under repeated input.
            if (session == null || id != REQUEST
                || buffer.readableBytes() < TerminalProtocol.REQUEST_BYTES
                || buffer.readableBytes() > TerminalProtocol.MAX_REQUEST_BYTES
                || pending.get() != null) return;
            byte[] message = new byte[buffer.readableBytes()];
            buffer.readBytes(message);
            pending.compareAndSet(null, message);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            long tick = GtieMod.TELEMETRY.tick();
            if (session == null || !session.due(tick)) return;
            EntityPlayer viewer = getSyncManager().getPlayer();
            if (viewer.openContainer != getSyncManager().getContainer()) return;
            byte[] bytes = session.update(viewer, tick, pending.getAndSet(null));
            if (bytes != null) syncToClient(PAGE, buf -> buf.writeBytes(bytes));
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buffer) {
            if (id != PAGE || buffer.readableBytes() > TerminalProtocol.MAX_BYTES) return;
            byte[] bytes = new byte[buffer.readableBytes()];
            buffer.readBytes(bytes);
            feed.receive(TerminalProtocol.decode(bytes), now());
        }

        @SideOnly(Side.CLIENT)
        static long now() {
            return System.nanoTime() / 1000000L;
        }

        @SideOnly(Side.CLIENT)
        TerminalProtocol display() {
            return feed.visible(now());
        }

        @SideOnly(Side.CLIENT)
        boolean navigate(int delta) {
            byte[] bytes = feed.request(delta, now());
            if (bytes == null) return false;
            syncToServer(REQUEST, buf -> buf.writeBytes(bytes));
            return true;
        }
    }
}
