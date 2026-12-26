package com.gtie.domain;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

/** Save-wide identity and spatial reservations. Contains no world, player, tile or chunk references. */
public final class NetworkRegistry {

    private final Map<UUID, IndustrialNetwork> roots = new LinkedHashMap<>();
    private final Map<UUID, IndustrialNetwork> members = new HashMap<>();
    private final NodeIndex positions = new NodeIndex();
    private final Consumer<UUID> changed;

    public NetworkRegistry(Runnable changed) {
        Objects.requireNonNull(changed);
        this.changed = owner -> changed.run();
    }

    /** Report the affected owner even when the last controller is being removed. */
    public NetworkRegistry(Consumer<UUID> changed) {
        this.changed = Objects.requireNonNull(changed);
    }

    public Collection<IndustrialNetwork> networks() {
        return Collections.unmodifiableCollection(roots.values());
    }

    /** Strict creation for decoding. Even an identical second root is a duplicate. */
    public IndustrialNetwork create(UUID owner, Node root) {
        if (!valid(owner) || root.kind != Kind.CONTROLLER || root.faces != 63 || !available(root))
            throw new IllegalArgumentException("Invalid or duplicate controller");
        IndustrialNetwork network = new IndustrialNetwork(root.id, owner, root, this);
        roots.put(root.id, network);
        added(network, root);
        return network;
    }

    /** Resolve an exact registration only. A copied UUID never moves a reservation. */
    public IndustrialNetwork find(UUID owner, Node node) {
        IndustrialNetwork network = members.get(node.id);
        return network != null && network.canEdit(owner) && node.matches(network.node(node.id)) ? network : null;
    }

    @FunctionalInterface
    public interface RouteAccess {

        boolean allows(IndustrialNetwork network, Node source, Face side, Node conductor);
    }

    /** Positions only. A direct route needs no intermediate cable. */
    public static final class Route {

        public final Pos controller;
        /** Last cable next to the endpoint. */
        public final Pos cable;
        /** Optional cable to bind before the last one. */
        public final Pos upstream;

        private Route(Pos controller, Pos cable, Pos upstream) {
            this.controller = controller;
            this.cable = cable;
            this.upstream = upstream;
        }
    }

    /** Six indexed contacts at most. A second route to the same controller is not another choice. */
    public Pos controllerFor(UUID actor, Node candidate, RouteAccess access) {
        return controllerFor(actor, candidate, null, access);
    }

    public Pos controllerFor(UUID actor, Node candidate, Node cable, RouteAccess access) {
        Route route = routeFor(actor, candidate, cable, access);
        return route == null ? null : route.controller;
    }

    /** A terminal or cover without a direct choice may look across one verified, still unbound cable. */
    public Route routeFor(UUID actor, Node candidate, Node cable, RouteAccess access) {
        return routeFor(actor, candidate, cable, null, access);
    }

    /** Inspect at most three sets of six contacts. Ambiguity at a shorter distance ends the lookup. */
    public Route routeFor(UUID actor, Node candidate, Node cable, Supplier<Node> upstream, RouteAccess access) {
        if (candidate == null || candidate.kind == Kind.CONTROLLER || !available(candidate)) return null;
        Node source = candidate;
        for (int depth = 0; depth <= 2; depth++) {
            IndustrialNetwork match = null;
            for (Face side : Face.values()) {
                if ((source.faces & side.mask()) == 0) continue;
                Node conductor = positions.at(source.pos.adjacent(side), side.opposite());
                if (conductor == null || !conductor.conducts()) continue;
                IndustrialNetwork network = members.get(conductor.id);
                if (network == null || network == match
                    || network.extensionFeed(actor, source, side) != conductor
                    || !network.hasRoom(candidate.kind)
                    || (depth > 0 && !network.hasRoom(Kind.CABLE, depth))
                    || !access.allows(network, source, side, conductor)) continue;
                if (match != null) return null;
                match = network;
            }
            if (match != null) return new Route(
                match.controllerPosition(),
                depth == 0 ? null : cable.pos,
                depth == 2 ? source.pos : null);
            if (candidate.conducts() || depth == 2 || (depth == 1 && upstream == null)) return null;
            Node next = depth == 0 ? cable : upstream.get();
            if (!joins(source, next) || candidate.id.equals(next.id) || candidate.pos.equals(next.pos)) return null;
            source = next;
        }
        return null;
    }

    private boolean joins(Node source, Node cable) {
        if (cable == null || cable.kind != Kind.CABLE || source.id.equals(cable.id) || !available(cable)) return false;
        for (Face side : Face.values()) {
            if ((source.faces & side.mask()) != 0 && (cable.faces & side.opposite()
                .mask()) != 0
                && source.pos.adjacent(side)
                    .equals(cable.pos))
                return true;
        }
        return false;
    }

    private boolean unusedBlock(Node replacement) {
        return replacement != null && replacement.kind != Kind.SENSOR
            && replacement.faces == 63
            && valid(replacement.id)
            && !members.containsKey(replacement.id);
    }

    private Node reservationForController(Node replacement) {
        return unusedBlock(replacement) && replacement.kind == Kind.CONTROLLER ? positions.reservation(replacement)
            : null;
    }

    /** Only a carried sensor identifies one exact link at a shared site. Snapshot all six faces for confirmation. */
    public List<Node> blockingSensors(UUID actor, Node replacement, Node moving) {
        if (!unusedBlock(replacement) || moving == null
            || moving.kind != Kind.SENSOR
            || !moving.pos.equals(replacement.pos)) return Collections.emptyList();
        IndustrialNetwork network = find(actor, moving);
        if (network == null || network.node(moving.id) != moving) return Collections.emptyList();
        List<Node> links = new ArrayList<>(6);
        for (Face face : Face.values()) {
            Node reserved = positions.at(moving.pos, face);
            if (reserved == null) continue;
            if (reserved.kind != Kind.SENSOR || network.offlineMember(actor, moving.pos, face) != reserved)
                return Collections.emptyList();
            links.add(reserved);
        }
        return Collections.unmodifiableList(links);
    }

    /** A new MK I requires the whole site. Multiple sensor reservations are ambiguous even across networks. */
    public Node blockingLink(UUID actor, Node replacement) {
        Node old = reservationForController(replacement);
        if (old == null || old.kind == Kind.CONTROLLER || (old.kind != Kind.SENSOR && old.faces != 63)) return null;
        IndustrialNetwork network = find(actor, old);
        Face face = Face.values()[Integer.numberOfTrailingZeros(old.faces)];
        return network == null ? null : network.offlineMember(actor, old.pos, face);
    }

    /** The saved identity may only return to its original owner and block. Never move a known UUID. */
    public Node offlineController(UUID actor, Node replacement) {
        Node old = reservationForController(replacement);
        if (old == null || old.kind != Kind.CONTROLLER) return null;
        IndustrialNetwork network = find(actor, old);
        return network != null && !network.controllerLoaded() ? old : null;
    }

    public IndustrialNetwork activate(UUID owner, Node root) {
        if (!valid(owner) || root.kind != Kind.CONTROLLER || root.faces != 63) return null;
        IndustrialNetwork network = find(owner, root);
        if (network == null) {
            if (!available(root)) return null;
            network = create(owner, root);
        }
        if (network.controllerLoaded()) return null;
        network.setLoaded(root.id, true);
        return network;
    }

    public boolean remove(UUID owner, Node node) {
        IndustrialNetwork network = find(owner, node);
        if (network == null) return false;
        if (node.kind == Kind.CONTROLLER) {
            network.deactivate();
            for (Node member : network.boundNodes()) removed(network, member);
            roots.remove(network.id());
        } else {
            network.unbind(owner, node.id);
        }
        return true;
    }

    boolean accepts(IndustrialNetwork network, Node node) {
        return roots.get(network.id()) == network && available(node);
    }

    boolean canReplace(IndustrialNetwork network, Node old, Node next) {
        return roots.get(network.id()) == network && members.get(old.id) == network
            && positions.reservation(next) == old
            && valid(next.id)
            && !members.containsKey(next.id);
    }

    void added(IndustrialNetwork network, Node node) {
        members.put(node.id, network);
        positions.add(node);
        changed.accept(network.owner());
    }

    void removed(IndustrialNetwork network, Node node) {
        if (members.remove(node.id, network)) {
            positions.remove(node);
            changed.accept(network.owner());
        }
    }

    /** Both UUID and position must be free. A failed owner lookup alone cannot prove this. */
    public boolean available(Node node) {
        return valid(node.id) && inBounds(node.pos) && !members.containsKey(node.id) && positions.available(node);
    }

    // A prospective cover has no UUID until GT attaches it. Respect offline reservations in every network.
    boolean freeSensorFace(IndustrialNetwork network, Pos pos, Face face) {
        return roots.get(network.id()) == network && inBounds(pos) && positions.at(pos, face) == null;
    }

    boolean freeBlock(IndustrialNetwork network, Pos pos) {
        return roots.get(network.id()) == network && freeBlock(pos);
    }

    public boolean freeBlock(Pos pos) {
        return inBounds(pos) && positions.freeBlock(pos);
    }

    private static boolean inBounds(Pos p) {
        return p.y >= 0 && p.y < 256 && p.x >= -30000000 && p.x < 30000000 && p.z >= -30000000 && p.z < 30000000;
    }

    private static boolean valid(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }
}
