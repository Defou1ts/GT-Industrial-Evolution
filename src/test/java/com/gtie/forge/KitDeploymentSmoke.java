package com.gtie.forge;

import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.mojang.authlib.GameProfile;

import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;

/** Use the five extracted stacks in Survival. The terminal's own MV Assembler is the monitored machine. */
final class KitDeploymentSmoke {

    private static final int CONTROLLER = 0, CABLE = 1, TERMINAL = 2, COVER = 3, TOOL = 4;
    // Same lithium cell as PowerSmoke. With direct contact each packet delivers all 128 EU.
    private static final int CHARGE = 21 * 134;
    private static final int REMAINING = 21 * 132 - 5 * 130;
    private final WorldServer world;
    private final Player owner, stranger;
    private final int x, y, z;
    private final BaseMetaTileEntity host, controller, buffer;
    private final MTEBasicBatteryBuffer source;
    private final MTEIndustrialController root;
    private final DataCableTile cable;
    private final TerminalTile terminal;
    private final long hostEU;
    private UUID sensor;
    private int ticks, paid, stopped;

    KitDeploymentSmoke(BaseMetaTileEntity host, ItemStack machine, ItemStack cables, ItemStack screen, ItemStack cover,
        ItemStack tool) {
        this.host = host;
        hostEU = host.getStoredEU();
        world = (WorldServer) host.getWorld();
        x = host.xCoord;
        y = host.yCoord;
        z = host.zCoord;
        owner = new Player(
            world,
            FakePlayerFactory.getMinecraft(world)
                .getGameProfile());
        stranger = new Player(world, new GameProfile(UUID.randomUUID(), "GTIE-Visitor"));
        owner.setPosition(x - 1.5, y, z + 1.5);
        stranger.setPosition(owner.posX, owner.posY, owner.posZ);
        check(
            hostEU > 0 && owner.getUniqueID()
                .equals(host.getOwnerUuid()),
            "owned powered assembler");
        owner.inventory.setInventorySlotContents(CONTROLLER, machine);
        owner.inventory.setInventorySlotContents(CABLE, cables);
        owner.inventory.setInventorySlotContents(TERMINAL, screen);
        owner.inventory.setInventorySlotContents(COVER, cover);
        owner.inventory.setInventorySlotContents(TOOL, tool);

        // A single cable reaches south from the host to the MK I. The terminal is directly west of the root.
        place(CONTROLLER, x, z + 2);
        controller = (BaseMetaTileEntity) world.getTileEntity(x, y, z + 2);
        check(
            controller != null && controller.getMetaTileEntity() instanceof MTEIndustrialController
                && owner.getUniqueID()
                    .equals(controller.getOwnerUuid())
                && controller.getStoredEU() == 0,
            "fresh MK I");
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        place(CABLE, x, z + 1);
        place(TERMINAL, x - 1, z + 2);
        cable = DataCableTile.loadedAt(world, x, y, z + 1);
        terminal = (TerminalTile) NetworkTile.loadedAt(world, x - 1, y, z + 2, Kind.TERMINAL);
        check(
            cable != null && terminal != null
                && cable.ownedBy(owner.getUniqueID())
                && terminal.ownedBy(owner.getUniqueID())
                && !cable.connected()
                && !terminal.connected(),
            "owned endpoints");

        // Supply only the external power infrastructure. No controller injection or direct binding.
        ItemStack supply = ItemList.Battery_Buffer_1by1_MV.get(1);
        check(
            world.blockExists(x + 1, y, z + 2) && world.isAirBlock(x + 1, y, z + 2)
                && ((ItemBlock) supply.getItem())
                    .placeBlockAt(supply, owner, world, x + 1, y, z + 2, 1, 0.5F, 0.5F, 0.5F, 0),
            "MV source placement");
        buffer = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z + 2);
        buffer.setFrontFacing(ForgeDirection.WEST);
        source = (MTEBasicBatteryBuffer) buffer.getMetaTileEntity();
    }

    private void place(int slot, int targetX, int targetZ) {
        check(
            world.blockExists(targetX, y, targetZ) && world.isAirBlock(targetX, y, targetZ)
                && world.isAirBlock(targetX, y - 1, targetZ)
                && world.setBlock(targetX, y - 1, targetZ, Blocks.stone),
            "empty site");
        owner.inventory.currentItem = slot;
        click(owner, targetX, y - 1, targetZ, false, 0.5F, 1);
    }

    private void click(Player player, int tx, int ty, int tz, boolean sneak, float hitZ, int cost) {
        player.setSneaking(sneak);
        player.feedback = null;
        ItemStack held = player.getHeldItem();
        check(held != null && held.stackSize > 0 && world.blockExists(tx, ty, tz), "held stack and loaded target");
        int before = held.stackSize;
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, held, tx, ty, tz, 1, 0.5F, 1, hitZ);
        check(handled && held.stackSize == before - cost, "click " + held + " at " + tx + "/" + ty + "/" + tz);
        // Mirror the held-stack refresh in NetHandlerPlayServer after each use.
        player.inventory
            .setInventorySlotContents(player.inventory.currentItem, held.stackSize == 0 ? null : held.copy());
    }

    private void use(Player player, int tx, int tz, boolean sneak, String key) {
        player.inventory.currentItem = TOOL;
        check(
            player.getHeldItem()
                .getItem() == GtieMod.configurationTool,
            "crafted tool");
        click(player, tx, y, tz, sneak, tz == z ? 0.875F : 0.5F, 0);
        check(key.equals(player.feedback), "expected " + key + " got " + player.feedback);
    }

    private void observe(State expected) {
        Snapshot sample = root.sensorSnapshot(owner.getUniqueID(), sensor);
        check(
            sample != null && sample.state == expected && root.sensorSnapshot(stranger.getUniqueID(), sensor) == null,
            "owner-only " + expected);
        if (expected == State.IDLE) {
            check(
                sample.reading != null && sample.reading.storedEU == hostEU && sample.tick == GtieMod.TELEMETRY.tick(),
                "fresh Assembler EU");
        } else check(sample.reading == null, "stale reading");
        new TerminalSmoke(owner, stranger, terminal).checkPage(expected, host, ForgeDirection.SOUTH);
        owner.openContainer = owner.inventoryContainer;
    }

    boolean tick() {
        check(++ticks < 150, "timeout");
        check(host.getStoredEU() == hostEU, "host energy changed");
        switch (ticks) {
            case 25:
                owner.inventory.currentItem = COVER;
                // Select the hidden south face via the south edge of the top face.
                click(owner, x, y, z, true, 0.875F, 1);
                sensor = ((MonitoringCover) host.getCoverAtSide(ForgeDirection.SOUTH)).nodeId();
                check(sensor != null, "installed cover");
                stranger.inventory.setInventorySlotContents(TOOL, owner.inventory.decrStackSize(TOOL, 1));
                use(stranger, x, z + 2, false, "gtie.tool.denied");
                owner.inventory.setInventorySlotContents(TOOL, stranger.inventory.decrStackSize(TOOL, 1));
                use(owner, x, z + 2, false, "gtie.tool.selected");
                break;
            case 29:
                use(owner, x, z + 1, false, "gtie.tool.bound");
                break;
            case 33:
                use(owner, x, z, false, "gtie.tool.sensor_bound");
                break;
            case 37:
                use(owner, x - 1, z + 2, false, "gtie.tool.terminal_bound");
                break;
            case 41:
                observe(State.NO_POWER);
                check(buffer.getStoredEU() == 0 && buffer.getOutputVoltage() == 128, "empty MV buffer");
                ItemStack cell = ItemList.Battery_RE_MV_Lithium.getWithCharge(1, CHARGE);
                check(source.allowPutStack(buffer, 0, ForgeDirection.UP, cell), "lithium cell");
                buffer.setInventorySlotContents(0, cell);
                check(source.getStoredEnergy()[0] == CHARGE, "initial charge");
                break;
            default:
                break;
        }
        if (controller.isActive()) {
            check(ticks > 41 && ++paid <= 40, "unexpected active tick");
            if (paid == 4) observe(State.IDLE);
            if (paid == 8) use(owner, x, z + 1, true, "gtie.tool.unbound");
            if (paid == 12) {
                observe(State.DISCONNECTED);
                use(owner, x, z + 1, false, "gtie.tool.bound");
            }
            if (paid == 16) observe(State.IDLE);
        } else if (paid > 0) {
            check(
                paid == 40 && controller.getStoredEU() == 0
                    && buffer.getStoredEU() == REMAINING
                    && source.getStoredEnergy()[0] == REMAINING,
                "five MV packets and empty cell");
            observe(State.NO_POWER);
            if (++stopped < 5) return false;
            check(cable.connected() && terminal.connected(), "restored endpoints");
            for (int slot = 0; slot < owner.inventory.getSizeInventory(); slot++) {
                ItemStack expected = null;
                if (slot == CABLE) expected = new ItemStack(GtieMod.dataCable, 7);
                if (slot == TOOL) expected = new ItemStack(GtieMod.configurationTool);
                check(
                    ItemStack.areItemStacksEqual(expected, owner.inventory.getStackInSlot(slot))
                        && stranger.inventory.getStackInSlot(slot) == null,
                    "player inventory " + slot);
            }
            System.out.println(
                "GTIE PASS: deployed crafted kit, 7 cables and tool retained, owner only, " + hostEU
                    + " EU, split/rejoin, 40 paid ticks and safe stop at "
                    + ticks);
            return true;
        }
        return false;
    }

    private void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE kit deployment tick " + ticks + ": " + message);
    }

    private static final class Player extends FakePlayer {

        private String feedback;

        Player(WorldServer world, GameProfile profile) {
            super(world, profile);
            theItemInWorldManager.setGameType(WorldSettings.GameType.SURVIVAL);
        }

        @Override
        public void addChatComponentMessage(IChatComponent message) {
            if (message instanceof ChatComponentTranslation) feedback = ((ChatComponentTranslation) message).getKey();
        }
    }
}
