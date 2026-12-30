package com.gtie.forge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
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
    private Node sensor, remote;
    private BaseMetaTileEntity macerator;

    CoverSmoke(WorldServer world, BaseMetaTileEntity controller, FakePlayer placer, String mode) {
        this.world = world;
        this.controller = controller;
        this.mode = mode;
        owner = new FakePlayer(world, placer.getGameProfile());
        adapter = new GtTelemetryAdapter(world, owner.getUniqueID());
        pos = new Pos(world.provider.dimensionId, controller.xCoord, controller.yCoord, controller.zCoord);
        int x = mode.isEmpty() ? pos.x + 48 : pos.x;
        int y = mode.isEmpty() ? pos.y : pos.y + 3;
        require(world.blockExists(x, y, pos.z), "loaded macerator position");
        if ("restore".equals(mode) || "migrate".equals(mode)) {
            macerator = (BaseMetaTileEntity) world.getTileEntity(x, y, pos.z);
            require(macerator != null, "missing saved macerator");
            return;
        }
        require(world.isAirBlock(x, y, pos.z), "free macerator position");
        ItemStack stack = ItemList.Machine_MV_Macerator.get(1L);
        require(
            ((ItemBlock) stack.getItem()).placeBlockAt(stack, owner, world, x, y, pos.z, 1, 0.5F, 0.5F, 0.5F, 0),
            "GT macerator placement");
        macerator = (BaseMetaTileEntity) world.getTileEntity(x, y, pos.z);
    }

    void install() throws IOException {
        require(CoverRegistry.isCover(new ItemStack(GtieMod.monitoringCover)), "registered item");
        if ("restore".equals(mode) || "migrate".equals(mode)) {
            sensor = adapter.sensorAt(pos, INPUT);
            require(
                sensor != null && sensor.id.toString()
                    .equals(new String(Files.readAllBytes(Paths.get("cover.uuid")), StandardCharsets.UTF_8)),
                "identity after restart");
            remote = adapter.sensorAt(new Pos(pos.dimension, pos.x, pos.y + 3, pos.z), ForgeDirection.DOWN);
            require(
                remote != null && remote.id.toString()
                    .equals(new String(Files.readAllBytes(Paths.get("remote.uuid")), StandardCharsets.UTF_8)),
                "saved bound cover identity");
            require(
                ((MTEIndustrialController) controller.getMetaTileEntity())
                    .sensorSnapshot(owner.getUniqueID(), remote.id) == null,
                "sample before restart verification");
            return;
        }
        require(adapter.sensorAt(pos, INPUT) == null, "bare face");
        click(owner, controller, INPUT, 1);
        sensor = adapter.sensorAt(pos, INPUT);
        require(sensor != null && sensor.faces == INPUT.flag, "controller input face");
        if (mode.isEmpty()) exerciseMachine();
        else {
            click(owner, macerator, ForgeDirection.DOWN, 1);
            remote = adapter.sensorAt(new Pos(pos.dimension, pos.x, pos.y + 3, pos.z), ForgeDirection.DOWN);
            require(remote != null, "macerator sensor placement");
        }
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

    void checkDiagnostic(String key, Object... args) {
        // Independent owner sessions allow adjacent tick boundaries without changing the tool cooldown.
        FakePlayer viewer = new FakePlayer(world, owner.getGameProfile()) {

            @Override
            public void addChatComponentMessage(IChatComponent message) {
                if (message instanceof ChatComponentTranslation) feedback = (ChatComponentTranslation) message;
            }
        };
        feedback = null;
        long before = controller.getStoredEU();
        boolean active = controller.isActive(), enabled = controller.isAllowedToWork();
        viewer.setPosition(pos.x + 0.5, pos.y + 1, pos.z + 0.5);
        viewer.setSneaking(true);
        ItemStack tool = new ItemStack(GtieMod.configurationTool);
        viewer.inventory.mainInventory[viewer.inventory.currentItem] = tool;
        viewer.theItemInWorldManager
            .activateBlockOrUseItem(viewer, world, tool, pos.x, pos.y, pos.z, INPUT.ordinal(), 0.5F, 0.5F, 0.5F);
        require(
            feedback != null && ("gtie.diagnostic." + key).equals(feedback.getKey())
                && Arrays.equals(feedback.getFormatArgs(), args),
            "covered face diagnostic " + key + " got " + feedback);
        IChatComponent wire = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(feedback));
        List<IChatComponent> parts = wire.getSiblings();
        int count = 0;
        if (key.startsWith("mk1.")) {
            checkHint(parts, count + 1, "reserve", before / 16);
            count += 2;
            ControllerPower power = ((MTEIndustrialController) controller.getMetaTileEntity())
                .powerStatus(owner.getUniqueID());
            if (power.hasFlow()) {
                checkHint(parts, count + 1, "flow", power.receivedEU, power.spentEU);
                count += 2;
            }
            if ("restore".equals(mode)) {
                checkHint(parts, count + 1, "locked");
                count += 2;
            }
            if (before > 8064) {
                checkHint(parts, count + 1, "space", 128, before - 8064);
                count += 2;
            }
            ChatComponentTranslation progress = (ChatComponentTranslation) parts.get(count + 1);
            require(
                "gtie.diagnostic.reporting".equals(progress.getKey())
                    && "[0, 8]".equals(Arrays.toString(progress.getFormatArgs())),
                "no reporting hosts before binding");
            count += 2;
        }
        require(parts.size() == count, "unexpected or unauthorized MK I hints " + key);
        require(
            before == controller.getStoredEU() && active == controller.isActive()
                && enabled == controller.isAllowedToWork(),
            "diagnostic changed power");
        System.out.println("GTIE PASS: read-only " + key + " " + Arrays.toString(args));
    }

    private static void checkHint(List<IChatComponent> parts, int index, String name, long... values) {
        ChatComponentTranslation hint = (ChatComponentTranslation) parts.get(index);
        require(
            ("gtie.power." + name).equals(hint.getKey()) && Arrays.toString(hint.getFormatArgs())
                .equals(Arrays.toString(values)),
            "serialized MK I " + name + " " + hint);
        System.out.println("GTIE PASS: MK I " + name + " " + Arrays.toString(values));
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
        checkCoveredEdge(host, cover, stranger);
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

    private void checkCoveredEdge(Pos host, Cover original, FakePlayer stranger) {
        FakePlayer restricted = new FakePlayer(world, owner.getGameProfile()) {

            @Override
            public boolean canPlayerEdit(int x, int y, int z, int side, ItemStack stack) {
                return side != ForgeDirection.UP.ordinal() && super.canPlayerEdit(x, y, z, side, stack);
            }
        };
        // The top edge of the occupied NORTH face and of bare WEST both address UP.
        click(stranger, macerator, INPUT, 0.5F, 0.875F, 0);
        click(restricted, macerator, INPUT, 0.5F, 0.875F, 0);
        click(owner, macerator, INPUT, 0.5F, 0.875F, 1);
        Node upper = adapter.sensorAt(host, ForgeDirection.UP);
        require(upper != null, "missing cover behind occupied edge");
        click(owner, macerator, INPUT, 0.5F, 0.875F, 0);
        click(restricted, macerator, ForgeDirection.UP, 0.125F, 0.5F, 0);
        require(macerator.getCoverAtSide(INPUT) == original && adapter.read(upper) != null, "edge replaced a cover");
        detach(macerator, ForgeDirection.UP);
        click(restricted, macerator, ForgeDirection.WEST, 0.5F, 0.875F, 0);
        require(
            !macerator.hasCoverAtSide(ForgeDirection.UP) && !macerator.hasCoverAtSide(ForgeDirection.WEST),
            "protected target via bare edge");
        click(owner, macerator, INPUT, 0.125F, 0.875F, 1);
        require(
            adapter.sensorAt(host, ForgeDirection.SOUTH) != null && macerator.getCoverAtSide(INPUT) == original,
            "corner did not address the back");
        detach(macerator, ForgeDirection.SOUTH);
        System.out.println("GTIE PASS: covered NORTH to UP and SOUTH, one item each, no replacement, both permissions");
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
        click(player, machine, face, 0.5F, 0.5F, consumed);
    }

    private void click(FakePlayer player, BaseMetaTileEntity machine, ForgeDirection face, float hitX, float hitY,
        int consumed) {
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
            hitX,
            hitY,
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

    void bindLegacyChain() {
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        UUID actor = owner.getUniqueID();
        Pos first = new Pos(pos.dimension, pos.x, pos.y + 1, pos.z);
        Pos second = new Pos(pos.dimension, pos.x, pos.y + 2, pos.z);
        require(
            root.sensorSnapshot(actor, remote.id) == null && !root.bindCable(UUID.randomUUID(), first),
            "unauthorized legacy access");
        require(
            root.bindCable(actor, first) && root.bindCable(actor, second)
                && root.bindSensor(actor, remote.pos, ForgeDirection.DOWN) == BindResult.BOUND,
            "owner could not restore legacy declarations");
        require(
            root.sensorSnapshot(actor, remote.id).state == State.WAITING,
            "stale reading immediately after manual migration");
    }

    Node installNeighbor() {
        click(owner, macerator, ForgeDirection.NORTH, 1);
        return adapter.sensorAt(remote.pos, ForgeDirection.NORTH);
    }

    void removeNeighbor() {
        detach(macerator, ForgeDirection.NORTH);
    }

    void detachDiagnostic() {
        detach(controller, INPUT);
    }

    void installDiagnostic(BaseMetaTileEntity replacement) throws IOException {
        click(owner, replacement, INPUT, 1);
        Node installed = adapter.sensorAt(pos, INPUT);
        require(installed != null && !installed.id.equals(sensor.id), "new diagnostic cover on replacement");
        Files.write(
            Paths.get("cover.uuid"),
            installed.id.toString()
                .getBytes(StandardCharsets.UTF_8));
    }

    BaseMetaTileEntity macerator() {
        return macerator;
    }

    void checkRecoveredSensor() {
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        Snapshot snapshot = root.sensorSnapshot(owner.getUniqueID(), remote.id);
        require(
            snapshot != null && snapshot.state == State.IDLE
                && snapshot.reading != null
                && snapshot.reading.capacityEU == macerator.getEUCapacity()
                && snapshot.reading.storedEU == macerator.getStoredEU()
                && snapshot.tick == GtieMod.TELEMETRY.tick(),
            "new macerator reading after recovery");
        require(root.sensorSnapshot(UUID.randomUUID(), remote.id) == null, "foreign restored sample");
        System.out.println(
            "migrate".equals(mode) ? "GTIE PASS: pre-registry v1 identities, explicit owner binding, fresh reading"
                : "GTIE PASS: automatic cold rejoin and fresh macerator reading");
        detach(macerator, ForgeDirection.DOWN);
        require(world.setBlockToAir(remote.pos.x, remote.pos.y, remote.pos.z), "cleanup macerator");
    }

    void finish() throws IOException {
        if (mode.isEmpty()) checkDiagnostic("mk1.running", 8176L, 8192L, 16L);
        if ("save".equals(mode)) {
            MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
            require(
                root.bindSensor(owner.getUniqueID(), remote.pos, ForgeDirection.DOWN) == BindResult.BOUND,
                "declare sensor before stop");
            Files.write(
                Paths.get("remote.uuid"),
                remote.id.toString()
                    .getBytes(StandardCharsets.UTF_8));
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
