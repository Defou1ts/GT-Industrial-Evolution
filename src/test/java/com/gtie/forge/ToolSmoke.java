package com.gtie.forge;

import java.util.UUID;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Single-run fixture. Only this disposable test explicitly prepares and reloads its two non-spawn chunks. */
public final class ToolSmoke {

    private final WorldServer world;
    private final Tester owner, stranger;
    private final int x, z;
    private static final int Y = 128;
    private final DataCableTile near;
    private DataCableTile far;
    private final UUID farId;
    private int ticks, waiting;
    private boolean unloaded, reloaded;
    private boolean denyItem, denyBlock;

    ToolSmoke(WorldServer world) {
        this.world = world;
        ChunkCoordinates spawn = world.getSpawnPoint();
        x = ((spawn.posX >> 4) + 32) * 16 + 14;
        z = (spawn.posZ >> 4) * 16 + 8;
        world.theChunkProviderServer.loadChunk(x >> 4, z >> 4);
        world.theChunkProviderServer.loadChunk((x + 2) >> 4, z >> 4);
        owner = new Tester(world, "GTIE-Owner");
        stranger = new Tester(world, "GTIE-Other");
        owner.setPosition(x + 0.5, Y + 1, z + 0.5);
        stranger.setPosition(x + 0.5, Y + 1, z + 0.5);
        placeController();
        place(new ItemStack(GtieMod.dataCable), x + 1);
        place(new ItemStack(GtieMod.dataCable), x + 2);
        near = DataCableTile.loadedAt(world, x + 1, Y, z);
        far = DataCableTile.loadedAt(world, x + 2, Y, z);
        require(near != null && far != null, "fixture");
        farId = far.nodeId();
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protect(PlayerInteractEvent event) {
        if (event.entityPlayer != owner) return;
        if (denyItem) event.useItem = Result.DENY;
        if (denyBlock) event.useBlock = Result.DENY;
    }

    // Register both concrete event types. Forge 1.7.10 can already have cached the Load listener
    // list when this fixture is installed after spawn chunks have been loaded.
    @SubscribeEvent
    public void onUnload(ChunkEvent.Unload event) {
        if (fixtureChunk(event)) unloaded = true;
    }

    @SubscribeEvent
    public void onLoad(ChunkEvent.Load event) {
        if (unloaded && fixtureChunk(event)) reloaded = true;
    }

    private boolean fixtureChunk(ChunkEvent event) {
        return event.world == world && event.getChunk().xPosition == (x + 2) >> 4
            && event.getChunk().zPosition == z >> 4;
    }

    boolean tick() {
        // Hodgepodge can defer an unload for 600 ticks after terrain generation. Wait for the
        // actual Forge event, without requesting or touching the chunk while the unload is queued.
        if (ticks == 52 && !unloaded) {
            require(++waiting <= 640, "no chunk unload event");
            return false;
        }
        switch (++ticks) {
            case 25:
                click(stranger, x, false, "gtie.tool.denied");
                click(owner, x, false, "gtie.tool.selected");
                click(owner, x + 1, false, null);
                require(!near.connected(), "rate limit");
                break;
            case 29:
                click(stranger, x + 1, false, "gtie.tool.select");
                click(owner, x, true, "gtie.diagnostic.idle");
                break;
            case 33:
                owner.capabilities.allowEdit = false;
                click(owner, x + 1, false, "gtie.tool.denied");
                owner.capabilities.allowEdit = true;
                require(!near.connected(), "edit protection");
                break;
            case 37:
                denyItem = true;
                click(owner, x + 1, false, null);
                denyItem = false;
                require(!near.connected(), "Forge item denial");
                owner.setPosition(x - 10, Y, z);
                click(owner, x + 1, false, null);
                owner.setPosition(x + 0.5, Y + 1, z + 0.5);
                require(!near.connected(), "range");
                click(owner, x + 1, false, "gtie.tool.bound");
                break;
            case 41:
                click(owner, x + 2, false, "gtie.tool.bound");
                require(near.connected() && far.connected(), "tool connection");
                break;
            case 45:
                denyBlock = true;
                click(owner, x + 1, true, null);
                denyBlock = false;
                require(near.connected(), "Forge block denial");
                click(owner, x + 1, true, "gtie.tool.unbound");
                require(!near.connected() && !far.connected(), "explicit split");
                break;
            case 49:
                click(owner, x + 1, false, "gtie.tool.bound");
                require(far.connected(), "tool rejoin");
                world.theChunkProviderServer.unloadChunksIfNotNearSpawn((x + 2) >> 4, z >> 4);
                break;
            case 53:
                require(!world.blockExists(x + 2, Y, z), "far chunk still loaded");
                require(!far.connected(), "absent chunk still connected");
                require(near.connected(), "near cable also disconnected");
                MTEIndustrialController root = (MTEIndustrialController) ((BaseMetaTileEntity) world
                    .getTileEntity(x, Y, z)).getMetaTileEntity();
                require(
                    !root.bindCable(owner.getUniqueID(), new Pos(world.provider.dimensionId, x + 2, Y, z))
                        && !world.blockExists(x + 2, Y, z),
                    "unloaded cable not fetched");
                break;
            case 57:
                require(!world.blockExists(x + 2, Y, z), "unexpected chunk reload");
                world.theChunkProviderServer.loadChunk((x + 2) >> 4, z >> 4);
                require(world.blockExists(x + 2, Y, z), "fixture did not reload");
                far = DataCableTile.loadedAt(world, x + 2, Y, z);
                require(far != null, "missing cable after reload");
                require(farId.equals(far.nodeId()), "changed UUID after reload");
                require(!far.connected(), "cold link after chunk reload");
                require(reloaded, "missing chunk load event");
                click(owner, x + 2, false, "gtie.tool.bound");
                require(far.connected(), "explicit rebind after chunk reload");
                require(world.setBlockToAir(x, Y, z) && !far.connected(), "controller removal");
                placeController();
                break;
            case 82:
                click(owner, x + 1, false, "gtie.tool.select");
                require(!near.connected(), "replaced controller invalidates selection");
                MinecraftForge.EVENT_BUS.unregister(this);
                for (int i = 2; i >= 0; --i) require(world.setBlockToAir(x + i, Y, z), "cleanup");
                System.out.println(
                    "GTIE PASS: tool authorization, split/rejoin, chunk unload/reload and replacement, wait ticks "
                        + waiting);
                return true;
            default:
                break;
        }
        return false;
    }

    private void click(Tester player, int target, boolean sneak, String expected) {
        player.last = null;
        player.setSneaking(sneak);
        ItemStack held = player.getHeldItem();
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, held, target, Y, z, 1, 0.5F, 0.5F, 0.5F);
        require(
            handled && java.util.Objects.equals(expected, player.last),
            "tick " + ticks + " expected " + expected + " got " + player.last);
        // NetHandlerPlayServer replaces the held stack with a copy after each right click.
        player.inventory.mainInventory[player.inventory.currentItem] = held.copy();
    }

    private void placeController() {
        place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x);
    }

    private void place(ItemStack stack, int target) {
        require(world.blockExists(target, Y, z), "fixture chunk missing");
        require(world.isAirBlock(target, Y, z), "fixture position occupied");
        require(
            ((ItemBlock) stack.getItem()).placeBlockAt(stack, owner, world, target, Y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "placement");
    }

    private static void require(boolean ok, String test) {
        if (!ok) throw new AssertionError("GTIE tool smoke: " + test);
    }

    private static final class Tester extends FakePlayer {

        private String last;

        Tester(WorldServer world, String name) {
            super(world, new GameProfile(UUID.randomUUID(), name));
            inventory.mainInventory[inventory.currentItem] = new ItemStack(GtieMod.configurationTool);
        }

        @Override
        public void addChatComponentMessage(IChatComponent message) {
            if (message instanceof ChatComponentTranslation) last = ((ChatComponentTranslation) message).getKey();
        }
    }
}
