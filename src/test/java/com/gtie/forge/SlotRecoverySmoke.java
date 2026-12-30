package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.world.World;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

/** Two real blocks above a live cable. Only the unused slots are filled with offline declarations. */
final class SlotRecoverySmoke {

    private final IndustrialNetwork network;
    private final EntityPlayerMP owner;
    private final Kind kind;
    private final Pos anchor;
    private final List<Node> reserved = new ArrayList<>();
    private final NetworkTile spare, target;
    private final Object original;
    private final Node replacement;
    private final int initial;

    static List<Node> fillCables(IndustrialNetwork network) {
        UUID actor = network.owner();
        Pos p = network.controllerPosition();
        int count = network.freeSlots(actor).cables;
        List<Node> added = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            // Leave the controller's column to fillEndpoints when testing both limits together.
            Node node = new Node(UUID.randomUUID(), Kind.CABLE, new Pos(p.dimension, p.x + i + 1, p.y + 40, p.z), 63);
            network.bind(actor, node);
            added.add(node);
        }
        return added;
    }

    /** Reserve only the remaining endpoint slots of the test's second MK I. */
    static List<Node> fillEndpoints(IndustrialNetwork network) {
        UUID owner = network.owner();
        Pos p = network.controllerPosition();
        IndustrialNetwork.FreeSlots free = network.freeSlots(owner);
        List<Node> added = new ArrayList<>();
        for (int i = 0; i < free.terminals + free.sensors; i++) {
            boolean terminal = i < free.terminals;
            Node node = new Node(
                UUID.randomUUID(),
                terminal ? Kind.TERMINAL : Kind.SENSOR,
                new Pos(p.dimension, p.x, p.y + 10 + i, p.z),
                terminal ? 63 : Face.DOWN.mask());
            network.bind(owner, node);
            added.add(node);
        }
        return added;
    }

    SlotRecoverySmoke(EntityPlayerMP owner, MTEIndustrialController root, DataCableTile cable, Kind kind) {
        this.owner = owner;
        this.kind = kind;
        network = cable.network();
        anchor = cable.node().pos;
        initial = free();
        NetworkTile bridge = place(Kind.CABLE, 1);
        spare = place(kind, 2);
        check(
            root.bindEndpoint(owner.getUniqueID(), bridge) == BindResult.BOUND
                && root.bindEndpoint(owner.getUniqueID(), spare) == BindResult.BOUND
                && spare.connected(),
            "spare was connected");
        original = spare.binding();
        remove(1);
        target = place(kind, 1);
        replacement = target.node();
        for (int i = 1; i < initial; i++) {
            Node slot = new Node(
                UUID.randomUUID(),
                kind,
                new Pos(anchor.dimension, anchor.x + i, anchor.y + 32, anchor.z),
                63);
            network.bind(owner.getUniqueID(), slot);
            reserved.add(slot);
        }
        check(free() == 0 && !spare.connected(), "isolated after removing the bridge");
    }

    private NetworkTile place(Kind type, int dy) {
        World world = owner.worldObj;
        ItemStack stack = new ItemStack(type == Kind.CABLE ? GtieMod.dataCable : GtieMod.terminal);
        int y = anchor.y + dy;
        check(
            world.blockExists(anchor.x, y, anchor.z) && world.isAirBlock(anchor.x, y, anchor.z)
                && ((ItemBlock) stack.getItem())
                    .placeBlockAt(stack, owner, world, anchor.x, y, anchor.z, 1, 0.5F, 1, 0.5F, 0),
            "temporary placement");
        return NetworkTile.loadedAt(world, anchor.x, y, anchor.z, type);
    }

    private void remove(int dy) {
        check(owner.worldObj.setBlockToAir(anchor.x, anchor.y + dy, anchor.z), "remove temporary block");
    }

    private int free() {
        IndustrialNetwork.FreeSlots slots = network.freeSlots(owner.getUniqueID());
        return kind == Kind.CABLE ? slots.cables : slots.terminals;
    }

    int extraBindings() {
        return initial - free();
    }

    void refused() {
        check(
            free() == 0 && target.binding() == null
                && spare.binding() == original
                && !spare.connected()
                && network.isLoaded(spare.nodeId()),
            "hint must not change bindings");
    }

    void released() {
        check(
            free() == 1 && network.node(spare.nodeId()) == null && spare.binding() == null && target.binding() == null,
            "one manual release");
    }

    void finish() {
        check(
            free() == 0 && target.connected()
                && replacement.matches(network.node(target.nodeId()))
                && spare.binding() == null
                && reserved.stream()
                    .allMatch(node -> network.node(node.id) == node),
            "original target takes only the freed slot");
        remove(2);
        remove(1);
        for (Node node : reserved) network.unbind(owner.getUniqueID(), node.id);
        check(free() == initial, "original slot balance");
        System.out.println("GTIE PASS: isolated " + kind + " manual release and retry, 0 -> 1 -> 0");
    }

    private static void check(boolean condition, String step) {
        if (!condition) throw new AssertionError("GTIE slot recovery: " + step);
    }
}
