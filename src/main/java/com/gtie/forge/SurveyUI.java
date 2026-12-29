package com.gtie.forge;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.World;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.cleanroommc.modularui.api.UIFactory;
import com.cleanroommc.modularui.factory.GuiData;
import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.slot.PlayerSlotGroup;
import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Ephemeral, server-selected corners. Capacity requests reference only cells in the operator’s finished page. */
public final class SurveyUI implements UIFactory<GuiData> {

    static final SurveyUI INSTANCE = new SurveyUI();
    private final Map<EntityPlayer, Selection> selections = new WeakHashMap<>();
    private final Map<EntityPlayerMP, Selection> pending = new LinkedHashMap<>();
    private final Map<EntityPlayer, Long> cooldown = new WeakHashMap<>();
    private WeakReference<PlayerInteractEvent> air;
    private final Map<EntityPlayer, CampusPlan> previews = new WeakHashMap<>();
    private int checks;
    private final ArrayList<Runnable> returns = new ArrayList<>();

    // Switch containers only after the old one's sync handlers have all finished.
    void afterChecks(Runnable reopen) {
        returns.add(reopen);
    }

    CampusPlan preview(EntityPlayer player, Pos first) {
        CampusPlan anchor = previews.get(player);
        if (anchor == null || anchor.dimension != first.dimension) {
            anchor = CampusPlan.start(first);
            if (anchor != null) previews.put(player, anchor);
        }
        return anchor;
    }

    // Share the global eight-slice budget. Leave at least four slots for new surveys.
    boolean takeCheck() {
        return takeChecks(1);
    }

    boolean takeChecks(int slices) {
        if (slices < 1 || slices > 4 - checks) return false;
        checks += slices;
        return true;
    }

    static final class Selection {

        final int slot, dimension;
        final long start;
        Pos first, last;
        Survey.Scan scan;
        long next;

        Selection(EntityPlayer player) {
            slot = player.inventory.currentItem;
            dimension = player.dimension;
            start = player.worldObj.getTotalWorldTime();
        }

        boolean valid(EntityPlayer player) {
            long age = player.worldObj.getTotalWorldTime() - start;
            return age >= 0 && age <= 1200
                && dimension == player.dimension
                && slot == player.inventory.currentItem
                && ready(player);
        }

        boolean allowed(EntityPlayer player, Pos pos) {
            return ConfigurationTool.editableOnAllSides(player, player.getHeldItem(), pos);
        }

        boolean accessible(EntityPlayer player) {
            if (!ready(player) || slot != player.inventory.currentItem
                || dimension != player.dimension
                || first == null
                || last == null
                || !near(player, last)
                || !allowed(player, first)
                || !allowed(player, last)) return false;
            return true;
        }
    }

    private static boolean ready(EntityPlayer player) {
        ItemStack held = player.getHeldItem();
        return player instanceof EntityPlayerMP && !player.worldObj.isRemote
            && player.isEntityAlive()
            && player.dimension == player.worldObj.provider.dimensionId
            && player.capabilities.allowEdit
            && held != null
            && held.getItem() == GtieMod.configurationTool
            && held.stackSize == 1;
    }

    private static boolean near(EntityPlayer player, Pos pos) {
        return player.getDistanceSq(pos.x + .5, pos.y + .5, pos.z + .5) <= 64;
    }

    @SubscribeEvent(receiveCanceled = true)
    public void observe(PlayerInteractEvent event) {
        if (event.world == null || event.world.isRemote) return;
        EntityPlayer player = event.entityPlayer;
        ItemStack held = player.getHeldItem();
        if (held == null || held.getItem() != GtieMod.configurationTool) return;
        // Vanilla can follow a block placement packet with use-in-air, even for denied interactions.
        if (event.action == PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK)
            cooldown.put(player, event.world.getTotalWorldTime() + 3);
        if (event.action == PlayerInteractEvent.Action.RIGHT_CLICK_AIR) air = new WeakReference<>(event);
    }

    boolean toggle(EntityPlayer player, World world, ItemStack stack) {
        PlayerInteractEvent event = air == null ? null : air.get();
        air = null;
        if (event == null || event.entityPlayer != player
            || event.world != world
            || event.isCanceled()
            || event.useItem == Result.DENY
            || player.worldObj != world
            || stack != player.getHeldItem()
            || !player.isSneaking()
            || !ready(player)
            || player.openContainer != player.inventoryContainer) return false;
        long now = world.getTotalWorldTime();
        Long until = cooldown.put(player, now + 8);
        if (until != null && now < until) return false;
        if (selections.remove(player) != null || pending.remove(player) != null)
            return ServerInteractionItem.tell(player, "gtie.survey.off");
        selections.put(player, new Selection(player));
        return ServerInteractionItem.tell(player, "gtie.survey.first");
    }

    boolean select(EntityPlayerMP player, Pos pos) {
        if (pending.containsKey(player)) return true;
        Selection selection = selections.get(player);
        if (selection == null) return false;
        long now = player.worldObj.getTotalWorldTime();
        if (!selection.valid(player) || player.openContainer != player.inventoryContainer) {
            selections.remove(player);
            return ServerInteractionItem.tell(player, "gtie.survey.off");
        }
        if (!near(player, pos) || !selection.allowed(player, pos))
            return ServerInteractionItem.tell(player, "gtie.survey.denied");
        if (selection.first == null) {
            selection.first = pos;
            selection.next = now + 5;
            return ServerInteractionItem.tell(player, "gtie.survey.second");
        }
        if (now >= selection.next) {
            selections.remove(player);
            selection.last = pos;
            selection.scan = Survey.begin(selection.first, selection.last);
            if (selection.scan == null) return ServerInteractionItem.tell(player, "gtie.survey.failed");
            if (selection.scan.remaining() > 256)
                ServerInteractionItem.tell(player, "gtie.survey.scanning", selection.scan.remaining());
            pending.put(player, selection);
        }
        return true;
    }

    // As for StockUI, wait until the placement packet has finished its inventory resync.
    void finishTick() {
        // Round robin. At most eight 256-cell slices per tick across all players.
        for (Runnable reopen : returns) reopen.run();
        returns.clear();
        int budget = 8 - checks;
        checks = 0;
        for (EntityPlayerMP player : new ArrayList<>(pending.keySet())) {
            if (budget-- == 0) break;
            Selection selection = pending.remove(player);
            if (player.openContainer != player.inventoryContainer || player.isDead
                || player.playerNetServerHandler == null
                || !player.playerNetServerHandler.netManager.isChannelOpen()) continue;
            if (!selection.valid(player) || !selection.accessible(player)) {
                ServerInteractionItem.tell(player, "gtie.survey.failed");
                continue;
            }
            Survey page = selection.scan.sample(pos -> Survey.sample(player, pos), 256);
            if (page == null) pending.put(player, selection);
            else GuiManager.open(this, new Display(player, page, selection), player);
        }
    }

    void clear() {
        returns.clear();
        pending.clear();
        selections.clear();
        cooldown.clear();
        previews.clear();
        checks = 0;
        air = null;
    }

    static final class Display extends GuiData {

        final Survey page;
        final Selection source;

        final int[] cursor;
        final boolean all;

        Display(EntityPlayer player, Survey page, Selection source) {
            this(player, page, source, null, false);
        }

        Display(EntityPlayer player, Survey page, Selection source, int[] cursor, boolean all) {
            super(player);
            this.cursor = cursor;
            this.all = all;
            this.page = page;
            this.source = source;
        }
    }

    @Override
    public String getFactoryName() {
        return "gtie:survey";
    }

    @Override
    public boolean canInteractWith(EntityPlayer player, GuiData data) {
        if (data.getPlayer() != player || !(data instanceof Display)) return false;
        Display display = (Display) data;
        Selection source = display.source;
        return display.page != null && (data.isClient() || source != null && source.accessible(player));
    }

    @Override
    public void writeGuiData(GuiData data, PacketBuffer buffer) {
        Display display = (Display) data;
        if (display.source == null || !canInteractWith(display.getPlayer(), display)) return;
        display.page.write(buffer);
        if (display.cursor != null) {
            buffer.writeBoolean(display.all);
            for (int word : display.cursor) buffer.writeInt(word);
        }
    }

    @Override
    public GuiData readGuiData(EntityPlayer player, PacketBuffer buffer) {
        // MUI can also dispatch client-originated open requests. Never accept their data on a server.
        Survey.Window window = player.worldObj.isRemote ? Survey.Window.read(buffer) : null;
        return window == null ? new Display(player, null, null)
            : new Display(player, window.page, null, window.cursor, window.all);
    }

    @Override
    public ModularPanel createPanel(GuiData data, PanelSyncManager manager, UISettings settings) {
        ModularPanel panel = ModularPanel.defaultPanel("gtie_survey", 308, 218);
        manager.registerSlotGroup(new PlayerSlotGroup(PlayerSlotGroup.NAME));
        PlatformSync draft = new PlatformSync((Display) data);
        manager.syncValue("platform", 0, draft);
        CapacitySync capacity = new CapacitySync((Display) data);
        manager.syncValue("capacity", 0, capacity);
        CampusSync campus = new CampusSync((Display) data);
        manager.syncValue("campus", 0, campus);
        CampusDeckSync deck = new CampusDeckSync((Display) data, campus, draft);
        manager.syncValue("campusDeck", 0, deck);
        campus.passage = new CampusPassageSync((Display) data, campus, draft);
        manager.syncValue("campusPassage", 0, campus.passage);
        if (data.isClient()) SurveyView.populate(panel, ((Display) data).page, draft, capacity, campus, deck);
        return panel;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public ModularScreen createScreen(GuiData data, ModularPanel mainPanel) {
        return new ModularScreen(GtieMod.ID, mainPanel);
    }
}
