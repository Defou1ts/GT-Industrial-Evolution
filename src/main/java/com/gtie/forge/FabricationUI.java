package com.gtie.forge;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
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

    static final FabricationUI INSTANCE = new FabricationUI();
    private final Map<EntityPlayerMP, FabricationPair> pending = new HashMap<>();

    static final class Display extends GuiData {

        final FabricationPair source;
        final FabricationPlan page;
        final long revision;

        Display(EntityPlayer actor, FabricationPair source, FabricationPlan page, long revision) {
            super(actor);
            this.source = source;
            this.page = page;
            this.revision = revision;
        }
    }

    boolean open(EntityPlayerMP player, Pos pos, TileEntity tile) {
        pending.remove(player);
        FabricationPair pair = FabricationPair.bind(player, pos, tile);
        if (pair == null) return false;
        pending.put(player, pair);
        return true;
    }

    void finishTick() {
        if (pending.isEmpty()) return;
        pending.forEach((player, offer) -> {
            if (player.openContainer != player.inventoryContainer || player.isDead) return;
            FabricationPlan page;
            try {
                page = offer.preview();
            } catch (RuntimeException unavailable) {
                page = null;
            }
            if (page == null) ServerInteractionItem.tell(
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
        pending.clear();
    }

    @Override
    public String getFactoryName() {
        return "gtie:fabrication_pair";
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
        return new Display(player, null, FabricationPlan.read(buffer, player.dimension), revision);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        Display display = (Display) data;
        ModularPanel panel = ModularPanel
            .defaultPanel("gtie_fabrication", 308, display.page != null && display.page.single >= 0 ? 125 : 190);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        Sync sync = new Sync(display);
        manager.syncValue("exchange", 0, sync);
        if (data.isClient()) FabricationView.populate(panel, display.page, sync);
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
        private final AtomicReference<FabricationPlan> chosen = new AtomicReference<>();
        private boolean processed;

        Sync(Display display) {
            this.display = display;
            allowC2S();
        }

        @Override
        public void readOnServer(int id, PacketBuffer buffer) {
            if (display.source == null || display.page == null || chosen.get() != null) return;
            FabricationPlan choice = display.page.request(id, display.revision, buffer);
            if (choice != null) chosen.compareAndSet(null, choice);
        }

        @Override
        public void detectAndSendChanges(boolean init) {
            EntityPlayer player = display.getPlayer();
            FabricationPlan choice = chosen.get();
            if (choice == null || processed
                || player != getSyncManager().getPlayer()
                || player.openContainer != getSyncManager().getContainer()) return;
            processed = true;
            if (!INSTANCE.canInteractWith(player, display) || !display.source.confirm(choice))
                ServerInteractionItem.tell(player, "gtie.pair.stale");
            else if (choice.section()) ServerInteractionItem.tell(player, "gtie.pair.loaded", choice.inputs());
            else ServerInteractionItem.tell(player, "gtie.pair.result", choice.returns(), choice.inputs());
            // source.valid() expires after one attempt. Vanilla closes the container on its next tick.
        }

        @SideOnly(Side.CLIENT)
        boolean confirm(boolean alternate, FabricationPlan order) {
            if (!submitted.compareAndSet(false, true)) return false;
            syncToServer(alternate ? 2 : 1, buf -> {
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
