package com.gtie.forge;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.world.storage.MapStorage;
import net.minecraft.world.storage.SaveHandler;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.NetworkRegistry;
import com.gtie.forge.NetworkSavedData.EditStatus;

public class NetworkSavedDataTest {

    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private final List<Set<UUID>> cancelled = new ArrayList<>();
    private final UUID owner = UUID.randomUUID();
    private final Node controller = new Node(UUID.randomUUID(), Kind.CONTROLLER, new Pos(0, 0, 64, 0), 63);
    private final Node cable = new Node(UUID.randomUUID(), Kind.CABLE, new Pos(0, 1, 64, 0), 63);
    private final Node sensor = new Node(UUID.randomUUID(), Kind.SENSOR, new Pos(0, 2, 64, 0), Face.WEST.mask());

    private NetworkSavedData read(NBTTagCompound tag) {
        NetworkSavedData data = new NetworkSavedData(NetworkSavedData.KEY);
        data.readFromNBT(tag);
        assertFalse(data.isDirty());
        assertFalse(data.needsSave());
        return data;
    }

    private NBTTagCompound fixture() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("version", 1);
        tag.setTag("networks", new NBTTagList());
        NetworkSavedData data = read(tag);
        NetworkRegistry registry = data.registry();
        IndustrialNetwork network = registry.activate(owner, controller);
        network.beginTopologyTick(1);
        assertTrue(network.bindAdjacentCable(owner, owner, cable));
        assertTrue(network.bindAdjacentSensor(owner, owner, sensor));
        registry.create(UUID.randomUUID(), new Node(UUID.randomUUID(), Kind.CONTROLLER, new Pos(1, 0, 64, 0), 63));
        assertTrue(data.needsSave());
        assertFalse(data.isDirty());
        try {
            data.save(
                temporary.getRoot()
                    .toPath()
                    .resolve("fixture.dat"));
        } catch (IOException failure) {
            throw new AssertionError(failure);
        }
        network.setPowered(true);
        assertEquals(1, network.poll(1, 2, n -> new Reading(true, 20, 40)));
        assertEquals(State.ACTIVE, network.snapshot(sensor.id, 1).state);
        assertFalse(data.needsSave());
        assertFalse(data.isDirty());
        data.writeToNBT(tag);
        return tag;
    }

    @Test
    public void coldRoundTrip() {
        NBTTagCompound tag = fixture();
        NetworkSavedData data = read(tag);
        NetworkRegistry registry = data.registry();
        assertEquals(
            2,
            registry.networks()
                .size());
        IndustrialNetwork network = registry.find(owner, controller);
        assertSame(network, registry.find(owner, cable));
        assertSame(network, registry.find(owner, sensor));
        assertNull(registry.find(UUID.randomUUID(), sensor));
        for (Node node : network.boundNodes()) assertFalse(network.isLoaded(node.id));
        assertEquals(State.UNLOADED, network.snapshot(sensor.id, 1).state);
        assertNull(network.snapshot(sensor.id, 1).reading);
        NBTTagCompound saved = new NBTTagCompound();
        data.writeToNBT(saved);
        assertEquals(tag, saved);
        assertTrue(registry.remove(owner, cable));
        assertTrue(data.needsSave());
        assertFalse(data.isDirty());
        data.writeToNBT(saved);
        assertNull(
            read(saved).registry()
                .find(owner, cable));
    }

    @Test
    public void failedSaveAllowsOnlyExactControllerRejoinsForAffectedOwner() throws IOException {
        NetworkSavedData data = read(fixture());
        NetworkRegistry registry = data.registry();
        Path directory = temporary.newFolder()
            .toPath();
        Node fresh = new Node(UUID.randomUUID(), Kind.CONTROLLER, new Pos(0, 8, 64, 0), 63);
        assertNull(new NetworkSavedData(NetworkSavedData.KEY).forController(owner, null));
        assertNull(data.forController(null, null));
        assertNull(data.forController(new UUID(0, 0), null));
        assertTrue(registry.remove(owner, sensor));
        assertSame(registry, data.forController(owner, null));
        assertThrows(IOException.class, () -> data.save(directory));
        data.recordFailure(cancelled::add);

        assertNull(data.forController(owner, null));
        assertNull(data.forController(owner, fresh));
        assertNull(data.forController(owner, new Node(controller.id, Kind.CONTROLLER, fresh.pos, 63)));
        assertNull(data.forController(owner, new Node(fresh.id, Kind.CONTROLLER, controller.pos, 63)));
        assertNull(data.forController(owner, cable));
        assertSame(registry, data.forController(UUID.randomUUID(), null));
        assertSame(
            registry.find(owner, controller),
            data.forController(owner, controller)
                .activate(owner, controller));
        assertNull(data.forController(owner, null));
        assertEquals(Collections.singleton(owner), data.save(directory.resolve("network.dat")));
        assertSame(registry, data.forController(owner, null));
        assertFalse(registry.freeBlock(controller.pos));
        assertTrue(registry.freeBlock(fresh.pos));
        assertNotNull(
            data.forController(owner, fresh)
                .activate(owner, fresh));
        assertNull(registry.activate(owner, fresh));
    }

    @Test
    public void failuresFollowOnlyChangedOwnersEvenAfterDismantling() throws IOException {
        NetworkSavedData data = read(fixture());
        NetworkRegistry registry = data.registry();
        UUID other = UUID.randomUUID();
        Path directory = temporary.newFolder()
            .toPath();
        Path target = directory.resolve("network.dat");
        assertFalse(registry.remove(other, controller));
        assertFalse(data.needsSave());
        assertTrue(registry.remove(owner, controller));
        assertFalse(data.saveFailed(owner));
        assertThrows(IOException.class, () -> data.save(directory));
        assertEquals(Collections.singleton(owner), data.recordFailure(cancelled::add));
        assertTrue(data.saveFailed(owner));
        assertFalse(data.saveFailed(other));
        assertThrows(IOException.class, () -> data.save(directory));
        assertTrue(
            data.recordFailure(cancelled::add)
                .isEmpty());

        assertEquals(Collections.singletonList(Collections.singleton(owner)), cancelled);
        // Another owner changes the registry while the first edit still awaits a retry.
        registry.create(other, controller);
        assertFalse(data.saveFailed(other));
        assertThrows(IOException.class, () -> data.save(directory));
        assertEquals(Collections.singleton(other), data.recordFailure(cancelled::add));
        assertTrue(data.saveFailed(owner));
        assertTrue(data.saveFailed(other));
        assertEquals(Arrays.asList(Collections.singleton(owner), Collections.singleton(other)), cancelled);
        assertEquals(new HashSet<>(Arrays.asList(owner, other)), data.save(target));
        assertFalse(data.needsSave());
        assertFalse(data.saveFailed(owner));
        assertFalse(data.saveFailed(other));
        assertTrue(
            data.save(target)
                .isEmpty());

        assertTrue(registry.remove(other, controller));
        assertTrue(
            data.save(target)
                .isEmpty());
        registry.create(owner, controller);
        assertThrows(IOException.class, () -> data.save(directory));
        assertEquals(Collections.singleton(owner), data.recordFailure(cancelled::add));
        assertEquals(3, cancelled.size());
        assertEquals(Collections.singleton(owner), cancelled.get(2));
        data.readFromNBT(fixture());
        assertFalse(data.needsSave());
        assertFalse(data.saveFailed(owner));
    }

    @Test
    public void atomicReplacementPreservesLastSaveAndRetriesWithoutVanillaTruncation() throws IOException {
        SaveHandler handler = new SaveHandler(temporary.getRoot(), "atomic", false);
        String name = NetworkSavedData.KEY;
        Path file = handler.getMapFileFromName(name)
            .toPath();
        MapStorage storage = new MapStorage(handler);
        NetworkSavedData data = read(fixture());
        storage.setData(name, data);
        assertTrue(
            data.registry()
                .remove(owner, sensor));
        storage.saveAllData();
        assertTrue(Files.notExists(file));
        data.save(file);
        assertFalse(data.needsSave());
        byte[] previous = Files.readAllBytes(file);
        Path snapshot = Files.createLink(file.resolveSibling("previous.dat"), file);
        Path link = Files.createSymbolicLink(file.resolveSibling("alias.dat"), file);
        assertTrue(
            data.registry()
                .remove(owner, cable));
        storage.saveAllData();
        assertThrows(IOException.class, () -> data.save(link));
        assertTrue(data.needsSave());
        assertArrayEquals(previous, Files.readAllBytes(file));
        NetworkSavedData cold = (NetworkSavedData) new MapStorage(handler).loadData(NetworkSavedData.class, name);
        assertNotNull(
            cold.registry()
                .find(owner, cable));
        assertNull(
            cold.registry()
                .find(owner, sensor));
        data.save(file);
        assertFalse(data.needsSave());
        assertArrayEquals(previous, Files.readAllBytes(snapshot));
        assertFalse(Files.isSameFile(snapshot, file));
        NetworkSavedData updated = (NetworkSavedData) new MapStorage(handler).loadData(NetworkSavedData.class, name);
        assertNotNull(
            updated.registry()
                .find(owner, controller));
        assertNull(
            updated.registry()
                .find(owner, cable));
        assertFalse(
            updated.registry()
                .find(owner, controller)
                .controllerLoaded());
    }

    @Test
    public void removalHoldIsOwnerScopedAndEndsOnlyAfterPublication() throws IOException {
        SaveHandler handler = new SaveHandler(temporary.getRoot(), "removal", false);
        Path file = handler.getMapFileFromName(NetworkSavedData.KEY)
            .toPath();
        assertEquals(EditStatus.READY, NetworkSavedData.editStatus(null, handler, owner));
        assertTrue(Files.notExists(file));
        NetworkSavedData data = read(fixture());
        assertTrue(
            data.registry()
                .remove(owner, sensor));
        assertEquals(EditStatus.READY, NetworkSavedData.editStatus(data, handler, owner));
        assertThrows(IOException.class, () -> data.save(file.getParent()));
        data.recordFailure(cancelled::add);
        assertEquals(EditStatus.RETRY_PENDING, NetworkSavedData.editStatus(data, handler, owner));
        assertEquals(EditStatus.READY, NetworkSavedData.editStatus(data, handler, UUID.randomUUID()));
        data.save(file);
        assertEquals(EditStatus.READY, NetworkSavedData.editStatus(data, handler, owner));
        assertEquals(EditStatus.UNREADABLE, NetworkSavedData.editStatus(null, handler, owner));
    }

    @Test
    public void truncatedFileStaysLockedAndUnchanged() throws IOException {
        SaveHandler handler = new SaveHandler(temporary.getRoot(), "registry-test", false);
        String name = NetworkSavedData.KEY;
        MapStorage storage = new MapStorage(handler);
        NetworkSavedData data = read(fixture());
        data.markDirty();
        storage.setData(name, data);
        storage.saveAllData();
        Path file = handler.getMapFileFromName(name)
            .toPath();
        NetworkSavedData restored = (NetworkSavedData) new MapStorage(handler).loadData(NetworkSavedData.class, name);
        assertNotNull(
            restored.registry()
                .find(owner, sensor));
        byte[] truncated = java.util.Arrays.copyOf(Files.readAllBytes(file), 8);
        Files.write(file, truncated);
        MapStorage damaged = new MapStorage(handler);
        NetworkSavedData locked = (NetworkSavedData) damaged.loadData(NetworkSavedData.class, name);
        assertNotNull(locked);
        assertNull(locked.registry());
        assertEquals(EditStatus.UNREADABLE, NetworkSavedData.editStatus(locked, handler, owner));
        assertFalse(locked.isDirty());
        assertFalse(locked.needsSave());
        locked.save(file);
        damaged.saveAllData();
        assertArrayEquals(truncated, Files.readAllBytes(file));
    }

    private static NBTTagList nodes(NBTTagCompound tag, int network) {
        return tag.getTagList("networks", 10)
            .getCompoundTagAt(network)
            .getTagList("nodes", 10);
    }

    private void rejects(Consumer<NBTTagCompound> damage) {
        NBTTagCompound tag = fixture();
        damage.accept(tag);
        NetworkSavedData broken = read(tag);
        assertNull(broken.registry());
        assertEquals(EditStatus.UNREADABLE, NetworkSavedData.editStatus(broken, null, owner));
        assertThrows(IllegalStateException.class, () -> broken.writeToNBT(new NBTTagCompound()));
    }

    @Test
    public void malformedOrFutureDataNeverBecomesAnEmptySave() {
        NetworkSavedData locked = new NetworkSavedData(NetworkSavedData.KEY);
        assertNull(locked.registry());
        assertEquals(EditStatus.UNREADABLE, NetworkSavedData.editStatus(locked, null, owner));
        assertThrows(IllegalStateException.class, () -> locked.writeToNBT(new NBTTagCompound()));
        rejects(tag -> tag.setInteger("version", 2));
        rejects(tag -> tag.setByte("version", (byte) 1));
        rejects(tag -> tag.removeTag("networks"));
        rejects(tag -> {
            NBTTagList strings = new NBTTagList();
            strings.appendTag(new NBTTagString("wrong list type"));
            tag.setTag("networks", strings);
        });
        rejects(
            tag -> tag.getTagList("networks", 10)
                .getCompoundTagAt(1)
                .removeTag("ownerLeast"));
        rejects(tag -> nodes(tag, 1).removeTag(0));
        rejects(
            tag -> nodes(tag, 0).getCompoundTagAt(2)
                .setInteger("faces", 63));
        rejects(
            tag -> nodes(tag, 0).getCompoundTagAt(1)
                .setInteger("dimension", 1));
        rejects(
            tag -> nodes(tag, 0).getCompoundTagAt(1)
                .setString("kind", "UNKNOWN"));
        rejects(
            tag -> nodes(tag, 0).getCompoundTagAt(0)
                .setLong("x", 0));
    }

    @Test
    public void duplicatesAcrossRecordsLockEntireRegistry() {
        rejects(
            tag -> tag.getTagList("networks", 10)
                .appendTag(
                    tag.getTagList("networks", 10)
                        .getCompoundTagAt(0)
                        .copy()));
        rejects(tag -> {
            NBTTagCompound duplicate = (NBTTagCompound) nodes(tag, 0).getCompoundTagAt(1)
                .copy();
            duplicate.setInteger("dimension", 1);
            nodes(tag, 1).appendTag(duplicate);
        });
        rejects(
            tag -> nodes(tag, 1).getCompoundTagAt(0)
                .setInteger("dimension", 0));
    }
}
