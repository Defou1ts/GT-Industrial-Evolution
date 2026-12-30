package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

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

final class BathUI implements UIFactory<GuiData> {

    static final BathUI INSTANCE = new BathUI();
    private final Map<EntityPlayerMP, BathBatch> pending = new HashMap<>();

    static final class Display extends GuiData {

        final BathBatch batch;
        final BathQuote quote;
        final long revision;

        Display(EntityPlayer player, BathBatch batch, BathQuote quote, long revision) {
            super(player);
            this.batch = batch;
            this.quote = quote;
            this.revision = revision;
        }
    }

    void open(EntityPlayerMP player, Pos base, TileEntity tile) {
        pending.remove(player);
        BathBatch batch = BathBatch.bind(player, base, tile);
        if (batch == null) ServerInteractionItem.tell(player, "gtie.bath.setup");
        else pending.put(player, batch);
    }

    void finishTick() {
        if (pending.isEmpty()) return;
        pending.forEach((player, batch) -> {
            if (player.isDead || player.openContainer != player.inventoryContainer) return;
            BathQuote quote;
            try {
                quote = batch.preview();
            } catch (RuntimeException unavailable) {
                quote = null;
            }
            if (quote == null) ServerInteractionItem.tell(player, "gtie.bath.setup");
            else GuiManager.open(
                this,
                new Display(
                    player,
                    batch,
                    quote,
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
        return "gtie:fluid_batch";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        if (!(data instanceof Display) || data.getPlayer() != player) return false;
        Display view = (Display) data;
        return view.quote != null && (data.isClient() || view.batch != null && view.batch.valid(player));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buf) {
        Display view = (Display) data;
        if (view.batch != null && canInteractWith(view.getPlayer(), data)) {
            buf.writeLong(view.revision);
            view.quote.write(buf);
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buf) {
        if (!player.worldObj.isRemote || buf == null || buf.readableBytes() < 8)
            return new Display(player, null, null, 0);
        long revision = buf.readLong();
        return new Display(player, null, BathQuote.read(buf, player.dimension), revision);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        Display view = (Display) data;
        ModularPanel panel = ModularPanel.defaultPanel("gtie_fluid_batch", 308, 220)
            .background(IDrawable.NONE);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(view);
        manager.syncValue("dispatch", 0, sync);
        if (data.isClient()) BathView.populate(panel, view.quote, sync);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel panel) {
        return new ModularScreen(GtieMod.ID, panel);
    }

    /** The exception belongs to one exact recipe review. Neither arming nor closing it moves resources. */
    static final class Sync extends SyncHandler<Sync> {

        private static final int FULL = 1, ALLOW_PARTIAL = 2, PARTIAL = 3;
        private volatile int action;
        private BathQuote selected;
        private final Display display;
        private boolean processed;

        Sync(Display display) {
            this.display = display;
            allowC2S();
        }

        // Publish a single immutable selection to the server tick. An exception can only
        // authorize the very same requested quantity, even if two quantities yield the same partial lot.
        synchronized boolean request(int id, int count) {
            if (action == ALLOW_PARTIAL) {
                if (id != PARTIAL || count != selected.requested) return false;
            } else {
                if (action != 0 || display.quote == null || (id != FULL && id != ALLOW_PARTIAL)) return false;
                BathQuote quote = display.quote.select(count);
                if (quote == null || (id == FULL ? quote.dispatch(false) == 0 : !quote.canSplit())) return false;
                selected = quote;
            }
            action = id;
            return true;
        }

        @Override
        public void readOnServer(int id, PacketBuffer buf) {
            if (display.batch != null && buf.readableBytes() == 9 && buf.readLong() == display.revision)
                request(id, buf.readUnsignedByte());
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            int current = action;
            EntityPlayer player = display.getPlayer();
            if (processed || (current != FULL && current != PARTIAL)
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            int count = INSTANCE.canInteractWith(player, display) ? display.batch.confirm(selected, current == PARTIAL)
                : 0;
            if (count == 0) ServerInteractionItem.tell(player, "gtie.bath.stale");
            else ServerInteractionItem
                .tell(player, "gtie.bath.result", count, selected.requested, selected.draw(count));
        }

        boolean partial() {
            return action == ALLOW_PARTIAL || action == PARTIAL;
        }

        @SideOnly(Side.CLIENT)
        boolean send(int count, boolean allow) {
            int id = allow ? ALLOW_PARTIAL : partial() ? PARTIAL : FULL;
            if (!request(id, count)) return false;
            syncToServer(
                id,
                buf -> buf.writeLong(display.revision)
                    .writeByte(count));
            return true;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void readOnClient(int id, PacketBuffer buf) {}
    }
}
