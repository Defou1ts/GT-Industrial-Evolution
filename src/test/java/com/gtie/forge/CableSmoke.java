package com.gtie.forge;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.UUID;

import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;
import com.mojang.authlib.GameProfile;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Exercises the controller API independently of the Configuration Tool interaction tests. */
final class CableSmoke {

    private CableSmoke() {}

    static void exercise(BaseMetaTileEntity tile, UUID owner, String mode, RepairSmoke repair) throws IOException {
        WorldServer world = (WorldServer) tile.getWorld();
        MTEIndustrialController controller = (MTEIndustrialController) tile.getMetaTileEntity();
        Pos a = new Pos(world.provider.dimensionId, tile.xCoord, tile.yCoord + 1, tile.zCoord);
        Pos b = new Pos(a.dimension, a.x, a.y + 1, a.z);
        Path ids = Paths.get("cables.uuid");
        DataCableTile first, second;
        if ("restore".equals(mode) || "migrate".equals(mode)) {
            first = cable(world, a);
            second = cable(world, b);
            String expected = new String(Files.readAllBytes(ids), StandardCharsets.UTF_8);
            UUID original = repair == null ? first.nodeId() : repair.originalId(first);
            require(expected.equals(original + "/" + second.nodeId()), "changed UUIDs after restart");
            NetworkRegistry registry = NetworkSavedData.get(world);
            IndustrialNetwork network = registry.find(owner, new Node(first.nodeId(), Kind.CABLE, a, 63));
            require(
                network != null && registry.find(owner, new Node(second.nodeId(), Kind.CABLE, b, 63)) == network,
                "registry UUIDs");
            require(
                network.controllerLoaded() && network.isLoaded(first.nodeId()) && network.isLoaded(second.nodeId()),
                "cable recovery");
            require(first.connected() && second.connected(), "recovered cable path");
            require(!controller.bindCable(owner, a) && !controller.bindCable(owner, b), "already connected");
        } else {
            FakePlayer player = FakePlayerFactory.getMinecraft(world);
            FakePlayer stranger = FakePlayerFactory.get(world, new GameProfile(UUID.randomUUID(), "[GTIE-Test]"));
            first = place(world, stranger, a);
            require(!controller.bindCable(owner, a), "foreign cable");
            remove(world, a, first);
            first = place(world, player, a);
            second = place(world, player, b);
            require(!first.connected() && !second.connected(), "placement must not bind");
            require(!controller.bindCable(stranger.getUniqueID(), a), "foreign actor");
            require(!controller.bindCable(owner, new Pos(a.dimension + 1, a.x, a.y, a.z)), "wrong dimension");
            require(!controller.bindCable(owner, b), "gap");
            require(controller.bindCable(owner, a) && !controller.bindCable(owner, a), "bind once");
            verifyInvalidLinks(controller, owner, first, second, b);
            require(controller.bindCable(owner, b) && second.connected(), "chain");
            UUID oldId = first.nodeId();
            remove(world, a, first);
            require(!second.connected(), "break splits chain");
            first = place(world, player, a);
            require(!oldId.equals(first.nodeId()) && !second.connected(), "no implicit replacement");
            require(controller.bindCable(owner, a) && second.connected(), "explicit rejoin");
            Pos far = new Pos(a.dimension, a.x + 16384, a.y, a.z);
            require(!world.blockExists(far.x, far.y, far.z), "missing unloaded test chunk");
            int loaded = world.getChunkProvider()
                .getLoadedChunkCount();
            require(
                !controller.bindCable(owner, far) && !world.blockExists(far.x, far.y, far.z)
                    && loaded == world.getChunkProvider()
                        .getLoadedChunkCount(),
                "forced chunk load");
        }
        if ("save".equals(mode)) {
            Files.write(ids, (first.nodeId() + "/" + second.nodeId()).getBytes(StandardCharsets.UTF_8));
        } else {
            remove(world, b, second);
            remove(world, a, first);
        }
        System.out.println("GTIE PASS: data cable " + (mode.isEmpty() ? "single run" : mode));
    }

    private static void verifyInvalidLinks(MTEIndustrialController controller, UUID owner, DataCableTile first,
        DataCableTile second, Pos pos) {
        NBTTagCompound original = new NBTTagCompound();
        second.writeToNBT(original);
        NBTTagCompound test = (NBTTagCompound) original.copy();
        test.removeTag("gtieCable");
        second.readFromNBT(test);
        require(second.nodeId() == null && !controller.bindCable(owner, pos), "legacy unowned cable claimed");
        NBTTagCompound unowned = new NBTTagCompound();
        second.writeToNBT(unowned);
        require(!unowned.hasKey("gtieCable"), "legacy cable assigned an identity");
        test = (NBTTagCompound) original.copy();
        NBTTagCompound data = test.getCompoundTag("gtieCable");
        data.setLong(
            "nodeMost",
            first.nodeId()
                .getMostSignificantBits());
        data.setLong(
            "nodeLeast",
            first.nodeId()
                .getLeastSignificantBits());
        second.readFromNBT(test);
        require(!controller.bindCable(owner, pos) && first.connected(), "duplicate UUID");
        test = (NBTTagCompound) original.copy();
        data = test.getCompoundTag("gtieCable");
        data.setInteger("faces", Face.UP.mask());
        second.readFromNBT(test);
        require(!controller.bindCable(owner, pos), "missing reciprocal face");
        data.setInteger("faces", 64);
        second.readFromNBT(test);
        require(second.nodeId() == null && !controller.bindCable(owner, pos), "invalid face mask");
        data.setInteger("faces", 63);
        data.setInteger("version", 999);
        second.readFromNBT(test);
        NBTTagCompound saved = new NBTTagCompound();
        second.writeToNBT(saved);
        require(!controller.bindCable(owner, pos) && data.equals(saved.getTag("gtieCable")), "future data");
        second.readFromNBT(original);
    }

    static DataCableTile place(WorldServer world, FakePlayer player, Pos pos) {
        require(world.blockExists(pos.x, pos.y, pos.z) && world.isAirBlock(pos.x, pos.y, pos.z), "empty position");
        ItemStack stack = new ItemStack(GtieMod.dataCable);
        require(
            ((ItemBlock) stack.getItem())
                .placeBlockAt(stack, player, world, pos.x, pos.y, pos.z, 1, 0.5F, 0.5F, 0.5F, 0),
            "cable placement");
        return cable(world, pos);
    }

    static DataCableTile cable(WorldServer world, Pos pos) {
        DataCableTile tile = DataCableTile.loadedAt(world, pos.x, pos.y, pos.z);
        require(tile != null && !tile.canUpdate() && tile.nodeId() != null, "initialized non-ticking cable");
        return tile;
    }

    static void remove(WorldServer world, Pos pos, DataCableTile tile) {
        require(world.setBlockToAir(pos.x, pos.y, pos.z) && tile.isInvalid() && !tile.connected(), "cable removal");
    }

    private static void require(boolean ok, String test) {
        if (!ok) throw new AssertionError("GTIE cable smoke: " + test);
    }
}
