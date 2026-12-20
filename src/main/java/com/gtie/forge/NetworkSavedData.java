package com.gtie.forge;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.ISaveHandler;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.world.WorldEvent;

import org.apache.logging.log4j.LogManager;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;

/** Server save-wide declarations. A new object is locked until absence or a full decode is confirmed. */
public final class NetworkSavedData extends WorldSavedData {

    static final String KEY = "gtie_networks";
    private static final int VERSION = 1;
    private NetworkRegistry registry;
    // Session only. A registry edit can outlive the controller, chunk and player that made it.
    private final Set<UUID> pendingOwners = new HashSet<>();
    private Set<UUID> failedOwners = new HashSet<>();

    // MapStorage reflectively constructs this BEFORE it attempts to decompress an existing file.
    public NetworkSavedData(String name) {
        super(name);
    }

    /** Lookups must never create or activate a network. */
    private static NetworkRegistry existing(World world) {
        if (world == null || world.isRemote) return null;
        WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
        return stored instanceof NetworkSavedData ? ((NetworkSavedData) stored).registry : null;
    }

    static IndustrialNetwork declared(World world, UUID actor, Node node) {
        NetworkRegistry registry = existing(world);
        return registry == null ? null : registry.find(actor, node);
    }

    static Node offlineController(World world, UUID actor, Node replacement) {
        NetworkRegistry registry = existing(world);
        return registry == null ? null : registry.offlineController(actor, replacement);
    }

    static Node blockingLink(World world, UUID actor, Node replacement) {
        NetworkRegistry registry = existing(world);
        return registry == null ? null : registry.blockingLink(actor, replacement);
    }

    static List<Node> blockingSensors(World world, UUID actor, Node replacement, Node moving) {
        NetworkRegistry registry = existing(world);
        return registry == null ? Collections.emptyList() : registry.blockingSensors(actor, replacement, moving);
    }

    static NetworkRegistry.Route routeFor(World world, UUID actor, Node candidate, Node cable, Supplier<Node> upstream,
        NetworkRegistry.RouteAccess access) {
        NetworkRegistry registry = existing(world);
        return registry == null ? null : registry.routeFor(actor, candidate, cable, upstream, access);
    }

    /** No allocation of save data on a first click. A locked or unreadable file is never an empty registry. */
    static boolean unreserved(World world, Node node) {
        if (world == null || world.isRemote) return false;
        WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
        if (stored == null) return absent(world.getSaveHandler());
        if (!(stored instanceof NetworkSavedData)) return false;
        NetworkRegistry registry = ((NetworkSavedData) stored).registry;
        return registry != null && registry.available(node);
    }

    enum EditStatus {
        READY,
        UNREADABLE,
        RETRY_PENDING
    }

    /** A failed lookup cannot establish that a network edit is safe. Never allocate a registry here. */
    static EditStatus editStatus(World world, UUID owner) {
        return editStatus(world.loadItemData(NetworkSavedData.class, KEY), world.getSaveHandler(), owner);
    }

    static EditStatus editStatus(WorldSavedData stored, ISaveHandler handler, UUID owner) {
        if (stored == null) return absent(handler) ? EditStatus.READY : EditStatus.UNREADABLE;
        if (!(stored instanceof NetworkSavedData)) return EditStatus.UNREADABLE;
        NetworkSavedData data = (NetworkSavedData) stored;
        if (data.registry == null) return EditStatus.UNREADABLE;
        return data.saveFailed(owner) ? EditStatus.RETRY_PENDING : EditStatus.READY;
    }

    private static boolean absent(ISaveHandler handler) {
        if (handler == null) return false;
        File file = handler.getMapFileFromName(KEY);
        return file != null && Files.notExists(file.toPath(), LinkOption.NOFOLLOW_LINKS);
    }

    static NetworkRegistry get(World world) {
        NetworkSavedData data = loadOrCreate(world);
        return data == null ? null : data.registry;
    }

    static NetworkRegistry forController(World world, UUID owner, Node identity) {
        NetworkSavedData data = loadOrCreate(world);
        return data == null ? null : data.forController(owner, identity);
    }

    // While a write is outstanding, allow the affected owner to reload an exact root but never create one.
    NetworkRegistry forController(UUID owner, Node identity) {
        if (registry == null || owner == null
            || (owner.getMostSignificantBits() == 0 && owner.getLeastSignificantBits() == 0)) return null;
        if (saveFailed(owner)
            && (identity == null || identity.kind != Kind.CONTROLLER || registry.find(owner, identity) == null))
            return null;
        return registry;
    }

    private static NetworkSavedData loadOrCreate(World world) {
        if (world == null || world.isRemote) return null;
        WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
        if (stored != null) return stored instanceof NetworkSavedData ? (NetworkSavedData) stored : null;
        if (!absent(world.getSaveHandler())) return null;
        NetworkSavedData data = new NetworkSavedData(KEY);
        data.registry = new NetworkRegistry(data::changed);
        world.setItemData(KEY, data);
        return data;
    }

    NetworkRegistry registry() {
        return registry;
    }

    // MapStorage truncates its target and clears dirty even on failure. Keep its writer idle.
    private void changed(UUID owner) {
        pendingOwners.add(owner);
    }

    boolean needsSave() {
        return !pendingOwners.isEmpty();
    }

    boolean saveFailed(UUID owner) {
        return failedOwners.contains(owner);
    }

    Set<UUID> recordFailure(Consumer<Set<UUID>> cancelEdits) {
        Set<UUID> first = new HashSet<>(pendingOwners);
        first.removeAll(failedOwners);
        failedOwners.addAll(first);
        // A player may never click between a failed save and its successful retry.
        if (!first.isEmpty()) cancelEdits.accept(first);
        return first;
    }

    /** All dimensions share the overworld MapStorage. Save only at its normal save boundary. */
    public static final class Saver {

        private final Consumer<Set<UUID>> cancelEdits;

        Saver(Consumer<Set<UUID>> cancelEdits) {
            this.cancelEdits = cancelEdits;
        }

        @SubscribeEvent
        public void save(WorldEvent.Save event) {
            World world = event.world;
            if (world.isRemote || world.provider.dimensionId != 0) return;
            WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
            if (!(stored instanceof NetworkSavedData)) return;
            NetworkSavedData data = (NetworkSavedData) stored;
            if (!data.needsSave()) return;
            Set<UUID> recovered;
            try {
                File file = world.getSaveHandler()
                    .getMapFileFromName(KEY);
                if (file == null) throw new IOException("Missing GTIE map file path");
                recovered = data.save(file.toPath());
            } catch (IOException | SecurityException failure) {
                LogManager.getLogger(GtieMod.ID)
                    .error("GTIE network save failed. Changes remain pending until the next world save.", failure);
                notifyOwners(data.recordFailure(cancelEdits), "gtie.save.failed");
                return;
            }
            notifyOwners(recovered, "gtie.save.recovered");
        }

        private static void notifyOwners(Set<UUID> owners, String key) {
            if (owners.isEmpty()) return;
            MinecraftServer server = MinecraftServer.getServer();
            if (server == null || server.getConfigurationManager() == null) return;
            for (EntityPlayerMP player : server.getConfigurationManager().playerEntityList) {
                if (!(player instanceof FakePlayer) && owners.contains(player.getUniqueID()))
                    player.addChatComponentMessage(new ChatComponentTranslation(key));
            }
        }

        @SubscribeEvent
        public void joined(PlayerLoggedInEvent event) {
            if (!(event.player instanceof EntityPlayerMP) || event.player instanceof FakePlayer) return;
            World world = event.player.worldObj;
            if (world == null || world.isRemote) return;
            WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
            if (stored instanceof NetworkSavedData
                && ((NetworkSavedData) stored).saveFailed(event.player.getUniqueID()))
                event.player.addChatComponentMessage(new ChatComponentTranslation("gtie.save.failed"));
        }
    }

    /** Only a successful publication can resolve a previous failure. */
    Set<UUID> save(Path target) throws IOException {
        if (!needsSave()) return Collections.emptySet();
        target = target.toAbsolutePath();
        if (!Files.notExists(target, LinkOption.NOFOLLOW_LINKS)
            && !Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Unsafe GTIE registry destination");
        NBTTagCompound payload = new NBTTagCompound();
        writeToNBT(payload);
        NBTTagCompound root = new NBTTagCompound();
        root.setTag("data", payload);
        Path staged = Files.createTempFile(target.getParent(), KEY, ".tmp");
        try {
            try (OutputStream stream = Files.newOutputStream(staged)) {
                CompressedStreamTools.writeCompressed(root, stream);
            }
            // writeCompressed closes its stream, including the gzip trailer, before the flush.
            try (FileChannel channel = FileChannel.open(staged, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(staged, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            pendingOwners.clear();
        } finally {
            if (needsSave()) Files.deleteIfExists(staged);
        }
        if (failedOwners.isEmpty()) return Collections.emptySet();
        Set<UUID> recovered = failedOwners;
        failedOwners = new HashSet<>();
        return recovered;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        registry = null;
        try {
            require(data.hasKey("version", 3) && data.getInteger("version") == VERSION);
            NBTTagList networks = compounds(data, "networks");
            NetworkRegistry decoded = new NetworkRegistry(this::changed);
            for (int i = 0; i < networks.tagCount(); i++) {
                NBTTagCompound record = networks.getCompoundTagAt(i);
                UUID owner = uuid(record, "owner");
                NBTTagList nodes = compounds(record, "nodes");
                require(
                    nodes.tagCount() >= 1 && nodes.tagCount() <= 1 + IndustrialNetwork.CABLE_LIMIT
                        + IndustrialNetwork.MACHINE_LIMIT
                        + IndustrialNetwork.TERMINAL_LIMIT);
                IndustrialNetwork network = decoded.create(owner, node(nodes.getCompoundTagAt(0)));
                for (int j = 1; j < nodes.tagCount(); j++) network.bind(owner, node(nodes.getCompoundTagAt(j)));
            }
            registry = decoded;
        } catch (IllegalArgumentException | IllegalStateException invalid) {
            LogManager.getLogger(GtieMod.ID)
                .error(
                    "Invalid or unsupported GTIE network registry. Registration and writes disabled. Check the save backup.");
        } finally {
            // Decode uses the same admission checks as live edits. It never requests a rewrite.
            pendingOwners.clear();
            failedOwners.clear();
            setDirty(false);
        }
    }

    private static NBTTagList compounds(NBTTagCompound tag, String key) {
        require(tag.hasKey(key, 9));
        NBTTagList list = (NBTTagList) tag.getTag(key);
        require(list.func_150303_d() == 10 || (list.tagCount() == 0 && list.func_150303_d() == 0));
        return list;
    }

    private static UUID uuid(NBTTagCompound tag, String key) {
        require(tag.hasKey(key + "Most", 4) && tag.hasKey(key + "Least", 4));
        return new UUID(tag.getLong(key + "Most"), tag.getLong(key + "Least"));
    }

    private static Node node(NBTTagCompound tag) {
        require(
            tag.hasKey("kind", 8) && tag.hasKey("dimension", 3)
                && tag.hasKey("x", 3)
                && tag.hasKey("y", 3)
                && tag.hasKey("z", 3)
                && tag.hasKey("faces", 3));
        Pos pos = new Pos(tag.getInteger("dimension"), tag.getInteger("x"), tag.getInteger("y"), tag.getInteger("z"));
        return new Node(uuid(tag, "id"), Kind.valueOf(tag.getString("kind")), pos, tag.getInteger("faces"));
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Invalid registry field");
    }

    @Override
    public void writeToNBT(NBTTagCompound data) {
        // MapStorage serializes before opening its output stream. Never replace an unreadable file.
        if (registry == null) throw new IllegalStateException("GTIE registry is locked");
        NBTTagList networks = new NBTTagList();
        for (IndustrialNetwork network : registry.networks()) {
            NBTTagCompound record = new NBTTagCompound();
            putUuid(record, "owner", network.owner());
            NBTTagList nodes = new NBTTagList();
            for (Node node : network.boundNodes()) {
                NBTTagCompound tag = new NBTTagCompound();
                putUuid(tag, "id", node.id);
                tag.setString("kind", node.kind.name());
                tag.setInteger("dimension", node.pos.dimension);
                tag.setInteger("x", node.pos.x);
                tag.setInteger("y", node.pos.y);
                tag.setInteger("z", node.pos.z);
                tag.setInteger("faces", node.faces);
                nodes.appendTag(tag);
            }
            record.setTag("nodes", nodes);
            networks.appendTag(record);
        }
        data.setInteger("version", VERSION);
        data.setTag("networks", networks);
    }

    private static void putUuid(NBTTagCompound tag, String key, UUID id) {
        tag.setLong(key + "Most", id.getMostSignificantBits());
        tag.setLong(key + "Least", id.getLeastSignificantBits());
    }
}
