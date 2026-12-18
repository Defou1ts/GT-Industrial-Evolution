package com.gtie.forge;

import java.io.File;
import java.nio.file.Files;
import java.util.UUID;
import java.util.function.Supplier;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import org.apache.logging.log4j.LogManager;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.NetworkRegistry;

/** Server save-wide declarations. A new object is locked until absence or a full decode is confirmed. */
public final class NetworkSavedData extends WorldSavedData {

    static final String KEY = "gtie_networks";
    private static final int VERSION = 1;
    private NetworkRegistry registry;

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

    static NetworkRegistry.Route routeFor(World world, UUID actor, Node candidate, Node cable, Supplier<Node> upstream,
        NetworkRegistry.RouteAccess access) {
        NetworkRegistry registry = existing(world);
        return registry == null ? null : registry.routeFor(actor, candidate, cable, upstream, access);
    }

    /** No allocation of save data on a first click. A locked or unreadable file is never an empty registry. */
    static boolean unreserved(World world, Node node) {
        if (world == null || world.isRemote) return false;
        WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
        if (stored == null) return absent(world);
        if (!(stored instanceof NetworkSavedData)) return false;
        NetworkRegistry registry = ((NetworkSavedData) stored).registry;
        return registry != null && registry.available(node);
    }

    private static boolean absent(World world) {
        File file = world.getSaveHandler()
            .getMapFileFromName(KEY);
        return file != null && Files.notExists(file.toPath());
    }

    static NetworkRegistry get(World world) {
        if (world == null || world.isRemote) return null;
        WorldSavedData stored = world.loadItemData(NetworkSavedData.class, KEY);
        if (stored != null) return stored instanceof NetworkSavedData ? ((NetworkSavedData) stored).registry : null;
        if (!absent(world)) return null;
        NetworkSavedData data = new NetworkSavedData(KEY);
        data.registry = new NetworkRegistry(data::markDirty);
        world.setItemData(KEY, data);
        return data.registry;
    }

    NetworkRegistry registry() {
        return registry;
    }

    @Override
    public void readFromNBT(NBTTagCompound data) {
        registry = null;
        try {
            require(data.hasKey("version", 3) && data.getInteger("version") == VERSION);
            NBTTagList networks = compounds(data, "networks");
            NetworkRegistry decoded = new NetworkRegistry(this::markDirty);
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
