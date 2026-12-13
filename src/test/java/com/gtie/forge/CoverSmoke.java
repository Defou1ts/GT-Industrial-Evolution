package com.gtie.forge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.UUID;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.mojang.authlib.GameProfile;

import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.common.covers.Cover;

/** Real held stacks through Forge's interaction manager. Only the opt-in test world creates these machines. */
final class CoverSmoke {

    private static final ForgeDirection INPUT = ForgeDirection.NORTH;
    private final WorldServer world;
    private final BaseMetaTileEntity controller;
    private final FakePlayer owner;
    private final GtTelemetryAdapter adapter;
    private final Pos pos;
    private final String mode;
    private final long[] timings = new long[100];
    private int samples;
    private ChatComponentTranslation feedback;
    private Node sensor;
    private BaseMetaTileEntity macerator;

    CoverSmoke(WorldServer world, BaseMetaTileEntity controller, FakePlayer placer, String mode) {
        this.world = world;
        this.controller = controller;
        this.mode = mode;
        owner = new FakePlayer(world, placer.getGameProfile()) {

            @Override
            public void addChatComponentMessage(IChatComponent message) {
                if (message instanceof ChatComponentTranslation) feedback = (ChatComponentTranslation) message;
            }
        };
        adapter = new GtTelemetryAdapter(world, owner.getUniqueID());
        pos = new Pos(world.provider.dimensionId, controller.xCoord, controller.yCoord, controller.zCoord);
        if (!mode.isEmpty()) return;
        int x = pos.x + 48;
        require(world.blockExists(x, pos.y, pos.z) && world.isAirBlock(x, pos.y, pos.z), "free macerator position");
        ItemStack stack = ItemList.Machine_MV_Macerator.get(1L);
        require(
            ((ItemBlock) stack.getItem()).placeBlockAt(stack, owner, world, x, pos.y, pos.z, 1, 0.5F, 0.5F, 0.5F, 0),
            "GT macerator placement");
        macerator = (BaseMetaTileEntity) world.getTileEntity(x, pos.y, pos.z);
    }

    void install() throws IOException {
        require(CoverRegistry.isCover(new ItemStack(GtieMod.monitoringCover)), "registered item");
        if ("restore".equals(mode)) {
            sensor = adapter.sensorAt(pos, INPUT);
            require(
                sensor != null && sensor.id.toString()
                    .equals(new String(Files.readAllBytes(Paths.get("cover.uuid")), StandardCharsets.UTF_8)),
                "identity after restart");
            return;
        }
        require(adapter.sensorAt(pos, INPUT) == null, "bare face");
        click(owner, controller, INPUT, 1);
        sensor = adapter.sensorAt(pos, INPUT);
        require(sensor != null && sensor.faces == INPUT.flag, "controller input face");
        if (macerator != null) exerciseMachine();
    }

    void expect(boolean active, long energy) {
        long start = System.nanoTime();
        Reading reading = adapter.read(sensor);
        long elapsed = System.nanoTime() - start;
        if (!owner.getUniqueID()
            .equals(controller.getOwnerUuid())) {
            require(reading == null, "old owner still authorized");
            return;
        }
        if (samples < timings.length) timings[samples++] = elapsed;
        require(
            reading != null && reading.active == active && reading.storedEU == energy && reading.capacityEU == 8192,
            "active state and EU " + active + "/" + energy);
    }

    private void checkDiagnostic() {
        feedback = null;
        owner.setPosition(pos.x + 0.5, pos.y + 1, pos.z + 0.5);
        owner.setSneaking(true);
        ItemStack tool = new ItemStack(GtieMod.configurationTool);
        owner.inventory.mainInventory[owner.inventory.currentItem] = tool;
        owner.theItemInWorldManager
            .activateBlockOrUseItem(owner, world, tool, pos.x, pos.y, pos.z, INPUT.ordinal(), 0.5F, 0.5F, 0.5F);
        require(
            feedback != null && "gtie.diagnostic.active".equals(feedback.getKey())
                && Arrays.equals(feedback.getFormatArgs(), new Object[] { 8176L, 8192L }),
            "tool diagnostic on covered face");
    }

    private void exerciseMachine() {
        Pos host = new Pos(pos.dimension, macerator.xCoord, pos.y, pos.z);
        FakePlayer stranger = new FakePlayer(world, new GameProfile(UUID.randomUUID(), "GTIE-Other"));
        click(stranger, macerator, INPUT, 0);
        require(!macerator.hasCoverAtSide(INPUT), "foreign placement");
        owner.capabilities.allowEdit = false;
        click(owner, macerator, INPUT, 0);
        owner.capabilities.allowEdit = true;
        require(!macerator.hasCoverAtSide(INPUT), "edit permission");
        click(owner, macerator, INPUT, 1);
        Node first = adapter.sensorAt(host, INPUT);
        require(first != null, "GT sensor");
        Cover cover = macerator.getCoverAtSide(INPUT);
        require(
            cover.getTickRate() == 0 && !cover.allowsCopyPasteTool() && !cover.isDataNeededOnClient(),
            "passive server sensor");
        require(
            cover.letsEnergyIn() && cover.letsEnergyOut()
                && cover.letsItemsIn(0)
                && cover.letsItemsOut(0)
                && cover.letsFluidIn(null)
                && cover.letsFluidOut(null)
                && cover.letsRedstoneGoIn()
                && cover.letsRedstoneGoOut()
                && cover.getRedstoneInput((byte) 12) == 12,
            "unobstructed face");
        click(owner, macerator, INPUT, 0);
        require(macerator.getCoverAtSide(INPUT) == cover, "duplicate replaced cover");
        click(owner, macerator, ForgeDirection.UP, 1);
        Node second = adapter.sensorAt(host, ForgeDirection.UP);
        require(second != null && !first.id.equals(second.id), "independent faces");
        require(adapter.sensorAt(host, ForgeDirection.UNKNOWN) == null, "unknown face");
        require(adapter.read(new Node(first.id, Kind.SENSOR, host, second.faces)) == null, "wrong face");
        require(adapter.read(new Node(first.id, Kind.CABLE, host, first.faces)) == null, "wrong node kind");
        require(
            adapter
                .read(new Node(first.id, Kind.SENSOR, new Pos(pos.dimension + 1, host.x, host.y, host.z), first.faces))
                == null,
            "wrong dimension");
        GtTelemetryAdapter foreign = new GtTelemetryAdapter(world, stranger.getUniqueID());
        require(
            foreign.read(first) == null && foreign.sensorAt(host, INPUT) == null
                && foreign.diagnose(host, INPUT) == null,
            "foreign telemetry");
        require(new GtTelemetryAdapter(world, null).read(first) == null, "no owner");
        long before = macerator.getStoredEU();
        Reading reading = adapter.read(first);
        require(
            reading != null && !reading.active
                && reading.storedEU == before
                && reading.capacityEU > 0
                && reading.capacityEU == macerator.getEUCapacity()
                && macerator.getStoredEU() == before,
            "MV macerator telemetry");
        Pos absent = new Pos(pos.dimension, host.x + 16384, host.y, host.z);
        require(
            !world.blockExists(absent.x, absent.y, absent.z)
                && adapter.read(new Node(first.id, Kind.SENSOR, absent, first.faces)) == null
                && !world.blockExists(absent.x, absent.y, absent.z),
            "forced chunk load");
        checkNbt(cover);
        detach(macerator, INPUT);
        require(adapter.read(first) == null && adapter.read(second) != null, "removal");
        click(owner, macerator, INPUT, 1);
        require(adapter.read(first) == null && adapter.sensorAt(host, INPUT) != null, "replacement");
        detach(macerator, INPUT);
        detach(macerator, ForgeDirection.UP);
        require(world.setBlockToAir(host.x, host.y, host.z) && adapter.read(second) == null, "host removal");
    }

    private void checkNbt(Cover cover) {
        NBTTagCompound tag = new NBTTagCompound();
        CoverRegistry.writeCoverToNbt(cover, tag);
        NBTTagCompound data = tag.getCompoundTag("d");
        require(data.getInteger("version") == 1, "cover schema");
        data.setInteger("version", 999);
        checkInvalid(tag);
        data.setInteger("version", 1);
        data.removeTag("nodeMost");
        checkInvalid(tag);
    }

    private void checkInvalid(NBTTagCompound tag) {
        MonitoringCover copy = (MonitoringCover) CoverRegistry.buildCoverFromNbt(tag, INPUT, macerator);
        require(copy.nodeId() == null, "invalid data activated");
        NBTTagCompound after = new NBTTagCompound();
        CoverRegistry.writeCoverToNbt(copy, after);
        require(tag.equals(after), "invalid data lost");
    }

    private void click(FakePlayer player, BaseMetaTileEntity machine, ForgeDirection face, int consumed) {
        player.setPosition(machine.xCoord + 0.5, machine.yCoord + 1, machine.zCoord + 0.5);
        player.setSneaking(true);
        ItemStack stack = new ItemStack(GtieMod.monitoringCover, 2);
        player.inventory.mainInventory[player.inventory.currentItem] = stack;
        player.theItemInWorldManager.activateBlockOrUseItem(
            player,
            world,
            stack,
            machine.xCoord,
            machine.yCoord,
            machine.zCoord,
            face.ordinal(),
            0.5F,
            0.5F,
            0.5F);
        require(
            stack.stackSize == 2 - consumed,
            "expected consumption " + consumed + " on " + face + ", left " + stack.stackSize);
    }

    private static void detach(BaseMetaTileEntity machine, ForgeDirection side) {
        ItemStack returned = machine.detachCover(side);
        require(
            returned != null && returned.getItem() == GtieMod.monitoringCover
                && returned.stackSize == 1
                && machine.detachCover(side) == null,
            "exactly one cover returned");
    }

    void finish() throws IOException {
        if (mode.isEmpty()) checkDiagnostic();
        if ("save".equals(mode)) {
            Files.write(
                Paths.get("cover.uuid"),
                sensor.id.toString()
                    .getBytes(StandardCharsets.UTF_8));
        } else {
            detach(controller, INPUT);
            require(adapter.read(sensor) == null, "detached controller reading");
        }
        if (mode.isEmpty()) {
            require(samples > 0, "no telemetry samples");
            Arrays.sort(timings, 0, samples);
            System.out.println(
                "GTIE cover read nanos, samples " + samples
                    + ", median "
                    + timings[samples / 2]
                    + ", p95 "
                    + timings[(samples * 95 - 1) / 100]);
        }
        System.out.println("GTIE PASS: monitoring cover " + (mode.isEmpty() ? "single run" : mode));
    }

    private static void require(boolean ok, String test) {
        if (!ok) throw new AssertionError("GTIE cover smoke: " + test);
    }
}
