package com.gtie.domain;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

/** Save-wide identity and spatial reservations. Contains no world, player, tile or chunk references. */
public final class NetworkRegistry {

    private final Map<UUID, IndustrialNetwork> roots = new LinkedHashMap<>();
    private final Map<UUID, IndustrialNetwork> members = new HashMap<>();
    private final NodeIndex positions = new NodeIndex();
    private final Runnable changed;

    public NetworkRegistry(Runnable changed) {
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
        public final Pos cable;

        private Route(Pos controller, Pos cable) {
            this.controller = controller;
            this.cable = cable;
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
        if (candidate == null || candidate.kind == Kind.CONTROLLER || !available(candidate)) return null;
        IndustrialNetwork match = null;
        for (Face side : Face.values()) {
            if ((candidate.faces & side.mask()) == 0) continue;
            Node conductor = positions.at(candidate.pos.adjacent(side), side.opposite());
            if (conductor == null || !conductor.conducts()) continue;
            IndustrialNetwork network = members.get(conductor.id);
            if (network == null || network == match
                || network.extensionFeed(actor, candidate, side) != conductor
                || !network.hasRoom(candidate.kind)
                || !access.allows(network, candidate, side, conductor)) continue;
            if (match != null) return null;
            match = network;
        }
        if (match != null) return new Route(match.controllerPosition(), null);
        if (candidate.conducts() || cable == null || cable.kind != Kind.CABLE || candidate.id.equals(cable.id))
            return null;
        for (Face side : Face.values()) {
            if ((candidate.faces & side.mask()) != 0 && (cable.faces & side.opposite()
                .mask()) != 0
                && candidate.pos.adjacent(side)
                    .equals(cable.pos)) {
                Pos controller = controllerFor(
                    actor,
                    cable,
                    (network, source, face, feed) -> network.hasRoom(candidate.kind)
                        && access.allows(network, source, face, feed));
                return controller == null ? null : new Route(controller, cable.pos);
            }
        }
        return null;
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

    void added(IndustrialNetwork network, Node node) {
        members.put(node.id, network);
        positions.add(node);
        changed.run();
    }

    void removed(IndustrialNetwork network, Node node) {
        if (members.remove(node.id, network)) {
            positions.remove(node);
            changed.run();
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
        return roots.get(network.id()) == network && inBounds(pos) && positions.freeBlock(pos);
    }

    private static boolean inBounds(Pos p) {
        return p.y >= 0 && p.y < 256 && p.x >= -30000000 && p.x < 30000000 && p.z >= -30000000 && p.z < 30000000;
    }

    private static boolean valid(UUID id) {
        return id != null && (id.getMostSignificantBits() != 0 || id.getLeastSignificantBits() != 0);
    }
}
