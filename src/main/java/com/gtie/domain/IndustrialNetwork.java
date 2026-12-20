package com.gtie.domain;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Server-thread confined, dependency-free network aggregate. Not a Forge mod. */
public final class IndustrialNetwork {

    public static final int MACHINE_LIMIT = 32, CABLE_LIMIT = 256, TERMINAL_LIMIT = 4;
    public static final int TOPOLOGY_BUDGET = 32;
    static final int REJOIN_PER_TICK = 8, RETRY_DELAY = 10;
    static final int SLOT_HINT_PROBES = 8;

    public static final int READS_PER_TICK = 2, MAX_SAMPLE_AGE = 100;

    public enum Kind {
        CONTROLLER,
        CABLE,
        SENSOR,
        TERMINAL
    }

    public enum State {

        UNLOADED,
        DISCONNECTED,
        NO_POWER,
        WAITING,
        ACTIVE,
        IDLE,
        UNAVAILABLE,
        ERROR,
        STALE;

        public boolean hasReading() {
            return this == ACTIVE || this == IDLE;
        }
    }

    public enum Face {

        DOWN(0, -1, 0),
        UP(0, 1, 0),
        NORTH(0, 0, -1),
        SOUTH(0, 0, 1),
        WEST(-1, 0, 0),
        EAST(1, 0, 0);

        final int dx, dy, dz;

        Face(int dx, int dy, int dz) {
            this.dx = dx;
            this.dy = dy;
            this.dz = dz;
        }

        public int mask() {
            return 1 << ordinal();
        }

        Face opposite() {
            return values()[ordinal() ^ 1];
        }
    }

    public static final class Pos {

        public final int dimension, x, y, z;

        public Pos(int dimension, int x, int y, int z) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        Pos adjacent(Face f) {
            return new Pos(dimension, x + f.dx, y + f.dy, z + f.dz);
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof Pos)) return false;
            Pos p = (Pos) obj;
            return dimension == p.dimension && x == p.x && y == p.y && z == p.z;
        }

        @Override
        public int hashCode() {
            return Objects.hash(dimension, x, y, z);
        }
    }

    public static final class Node {

        public final UUID id;
        public final Kind kind;
        public final Pos pos;
        public final int faces;

        public Node(UUID id, Kind kind, Pos pos, int faces) {
            this.id = Objects.requireNonNull(id);
            this.kind = Objects.requireNonNull(kind);
            this.pos = Objects.requireNonNull(pos);
            if (faces <= 0 || (faces & ~63) != 0 || (kind == Kind.SENSOR && Integer.bitCount(faces) != 1))
                throw new IllegalArgumentException("Invalid face mask");
            this.faces = faces;
        }

        public boolean matches(Node other) {
            return other != null && id.equals(other.id)
                && kind == other.kind
                && pos.equals(other.pos)
                && faces == other.faces;
        }

        boolean conducts() {
            return kind == Kind.CABLE || kind == Kind.CONTROLLER;
        }
    }

    public static final class Reading {

        public final boolean active, energyStall;
        /** Positive only when GT cannot yet check a loaded input for recipes. */
        public final int recipeCheckEU;
        public final long storedEU, capacityEU;
        final boolean processing, cleared;

        public Reading(boolean active, long storedEU, long capacityEU) {
            this(active, storedEU, capacityEU, -1, -1);
        }

        /** Only verified recipe machines supply progress. Negative progress can indicate an energy stall. */
        public Reading(boolean active, long storedEU, long capacityEU, int progress, int maximum) {
            this(active, storedEU, capacityEU, progress, maximum, false, 0);
        }

        /** A GT machine retrying an unfinished recipe still reports its live EU buffer. */
        public static Reading energyStall(long storedEU, long capacityEU) {
            if (capacityEU <= 0) throw new IllegalArgumentException("Stalled electric machine without a buffer");
            return new Reading(false, storedEU, capacityEU, -1, -1, true, 0);
        }

        public static Reading awaitingCharge(long storedEU, long capacityEU, int recipeCheckEU) {
            if (recipeCheckEU <= storedEU || recipeCheckEU > capacityEU)
                throw new IllegalArgumentException("Invalid recipe check threshold");
            return new Reading(false, storedEU, capacityEU, 0, 0, false, recipeCheckEU);
        }

        private Reading(boolean active, long storedEU, long capacityEU, int progress, int maximum, boolean energyStall,
            int recipeCheckEU) {
            if (storedEU < 0 || capacityEU < 0 || storedEU > capacityEU)
                throw new IllegalArgumentException("Invalid energy reading");
            this.active = active;
            this.energyStall = energyStall;
            this.recipeCheckEU = recipeCheckEU;
            this.storedEU = storedEU;
            this.capacityEU = capacityEU;
            processing = active && progress > 0 && progress < maximum;
            cleared = progress == 0 && maximum == 0;
        }
    }

    public static final class Snapshot {

        public final State state;
        public final Reading reading;
        public final long tick;

        Snapshot(State state, Reading reading, long tick) {
            this.state = state;
            this.reading = reading;
            this.tick = tick;
        }

        long staleTicks(long now) {
            return state == State.STALE && tick >= 0 && tick <= now && now - tick > MAX_SAMPLE_AGE ? now - tick : -1;
        }
    }

    /** Must never load chunks or mutate the world. null means unsupported/unavailable. */
    public interface TelemetryPort {

        Reading read(Node sensor);

        /** At most once per poll, after accepting a fresh sample via a reciprocal cable path. */
        default void onCableSample() {}

        /** A fresh sample followed an explicit cable break seen on the owner's terminal. */
        default void onCableRecovery() {}
    }

    /** One transient token per affected sensor. Old pages cannot arm a new break. */
    static final class CableBreak {

        private Node removed;
        private long seenAt = -1;

        CableBreak(Node removed) {
            this.removed = removed;
        }

        void observed(long tick) {
            if (seenAt < 0) seenAt = tick;
        }
    }

    private final Map<UUID, CableBreak> cableBreaks = new HashMap<>();

    CableBreak cableBreak(Node sensor) {
        return cableBreaks.get(sensor.id);
    }

    private final UUID id, owner;
    private final Node controller;
    private final Map<UUID, Node> nodes = new LinkedHashMap<>();
    private final NodeIndex positions = new NodeIndex();
    // Derived from declarations, including offline neighbors. Loading a chunk never makes a slot look disposable.
    private final Set<Node> isolated = new LinkedHashSet<>();
    private final NetworkRegistry registry;
    private final Set<UUID> loaded = new HashSet<>();
    private Set<UUID> reachable = new HashSet<>();
    // The first discovery in the controller BFS gives each cable a shortest return hop.
    private final Map<UUID, Face> upstream = new HashMap<>();
    // Keep the last complete component on a cut without walking the network again.
    private Set<UUID> beforeCut = new HashSet<>();
    private Node lastCut;
    private final Deque<Node> frontier = new ArrayDeque<>();
    // Only declared, offline endpoints. Retry order is independent of placement and chunk load order.
    private final Map<Node, Long> pending = new LinkedHashMap<>();
    private final Map<UUID, Snapshot> readings = new HashMap<>();
    private final List<UUID> sensors = new ArrayList<>();
    private int cursor;
    private long pollTick = Long.MIN_VALUE;
    private int pollRemaining;
    private long topologyTick = Long.MIN_VALUE;
    private int remaining;
    private boolean dirty = true, powered;

    public IndustrialNetwork(UUID id, UUID owner, Node controller) {
        this(id, owner, controller, null);
    }

    IndustrialNetwork(UUID id, UUID owner, Node controller, NetworkRegistry registry) {
        this.registry = registry;
        this.id = Objects.requireNonNull(id);
        this.owner = Objects.requireNonNull(owner);
        this.controller = Objects.requireNonNull(controller);
        if (controller.kind != Kind.CONTROLLER) throw new IllegalArgumentException("Controller required");
        nodes.put(controller.id, controller);
        positions.add(controller);
    }

    public UUID id() {
        return id;
    }

    public UUID owner() {
        return owner;
    }

    public boolean canEdit(UUID actor) {
        return owner.equals(actor);
    }

    public void bind(UUID actor, Node node) {
        checkOwner(actor);
        Objects.requireNonNull(node);
        if (!canInsert(node)) throw new IllegalArgumentException("Invalid kind, dimension, duplicate ID or position");
        if (!hasRoom(node.kind)) throw new IllegalStateException("Node limit reached");
        insert(node);
    }

    /** Explicit live placement. The caller resolves the tile and its owner from a loaded server world. */
    public boolean bindAdjacentCable(UUID actor, UUID placedBy, Node cable) {
        return cable != null && cable.kind == Kind.CABLE && bindAdjacent(actor, placedBy, cable) == BindResult.BOUND;
    }

    public boolean bindAdjacentSensor(UUID actor, UUID machineOwner, Node sensor) {
        return bindSensor(actor, machineOwner, sensor) == BindResult.BOUND;
    }

    /** Resolve identity and reservations before reporting a limit or a missing connection. */
    public BindResult bindSensor(UUID actor, UUID machineOwner, Node sensor) {
        if (sensor == null || sensor.kind != Kind.SENSOR) return BindResult.REJECTED;
        return bindAdjacent(actor, machineOwner, sensor);
    }

    public boolean bindAdjacentTerminal(UUID actor, UUID placedBy, Node terminal) {
        return terminal != null && terminal.kind == Kind.TERMINAL
            && bindAdjacent(actor, placedBy, terminal) == BindResult.BOUND;
    }

    public enum BindResult {
        BOUND,
        REJECTED,
        FULL,
        NO_PATH,
        UPDATING
    }

    /** Return the cause from the same attempt. Conflicting identities must not reveal capacity or topology. */
    public BindResult bindEndpoint(UUID actor, UUID placedBy, Node node) {
        if (node == null || (node.kind != Kind.CABLE && node.kind != Kind.TERMINAL)) return BindResult.REJECTED;
        return bindAdjacent(actor, placedBy, node);
    }

    private BindResult bindAdjacent(UUID actor, UUID placedBy, Node node) {
        if (!canEdit(actor) || !canEdit(placedBy) || !controllerLoaded()) return BindResult.REJECTED;
        Node existing = nodes.get(node.id);
        if (existing != null) {
            if (loaded.contains(node.id) || !existing.matches(node)) return BindResult.REJECTED;
        } else {
            if (!canInsert(node)) return BindResult.REJECTED;
            if (!hasRoom(node.kind)) return BindResult.FULL;
        }
        if (!topologyReady()) return BindResult.UPDATING;
        for (Face face : Face.values()) {
            if (reachableConductor(node, face) != null) {
                if (existing == null) insert(node);
                setLoaded(node.id, true);
                return BindResult.BOUND;
            }
        }
        return BindResult.NO_PATH;
    }

    private Node reachableConductor(Node node, Face face) {
        Node other = reciprocalNeighbor(node, face);
        return other != null && other.conducts() && reachable.contains(other.id) ? other : null;
    }

    /** One owner confirmation is bound to the old reservation, new tile and current live feed. */
    public static final class Replacement {

        private final Node previous;
        public final Node candidate, feed;
        public final Face side;

        private Replacement(Node previous, Node candidate, Node feed, Face side) {
            this.previous = previous;
            this.candidate = candidate;
            this.feed = feed;
            this.side = side;
        }

        public boolean replaces(Node reservation, Node input) {
            return previous == reservation && feed == input;
        }

        public boolean changesKind() {
            return previous.kind != candidate.kind;
        }

        /** Only a moved cover needs a second, independently verified site. */
        public Node movedFrom() {
            return previous.pos.equals(candidate.pos) ? null : previous;
        }

        public Kind previousKind() {
            return previous.kind;
        }

        public Face previousCoverFace() {
            return previous.kind == Kind.SENSOR ? Face.values()[Integer.numberOfTrailingZeros(previous.faces)] : null;
        }
    }

    public Replacement replacement(UUID actor, UUID placedBy, Node candidate) {
        return previewReplacement(actor, placedBy, candidate, false);
    }

    /** A verified tile occupies a whole block. Only a single obsolete reservation may give way. */
    public Replacement replacementForPlacedBlock(UUID actor, UUID placedBy, Node candidate) {
        if (candidate == null || (candidate.kind != Kind.CABLE && candidate.kind != Kind.TERMINAL)) return null;
        return previewReplacement(actor, placedBy, candidate, true);
    }

    /** A wrenched GT machine carries its installed cover's UUID and face to the new position. */
    public Replacement replacementForInstalledCover(UUID actor, UUID machineOwner, Node candidate) {
        if (candidate == null || candidate.kind != Kind.SENSOR) return null;
        Node old = nodes.get(candidate.id);
        if (old == null) return previewReplacement(actor, machineOwner, candidate, true);
        Face side = carriedFace(actor, machineOwner, candidate, old);
        if (side == null) return null;
        Node feed = reachableConductor(candidate, side);
        return feed == null ? null : new Replacement(old, candidate, feed, side);
    }

    private Face carriedFace(UUID actor, UUID machineOwner, Node candidate, Node old) {
        if (old.kind != Kind.SENSOR || old.faces != candidate.faces
            || old.pos.equals(candidate.pos)
            || candidate.pos.dimension != controller.pos.dimension
            || dirty
            || !canEdit(machineOwner)) return null;
        Face side = Face.values()[Integer.numberOfTrailingZeros(candidate.faces)];
        if (offlineMember(actor, old.pos, side) != old || !positions.available(candidate)
            || !registry.freeSensorFace(this, candidate.pos, side)) return null;
        return side;
    }

    /** The new wire replaces the cover's sole reservation and is itself the cover's only contact. */
    public Replacement cableForCarriedCover(UUID actor, UUID placedBy, UUID machineOwner, Node cable, Node sensor) {
        if (cable == null || cable.kind != Kind.CABLE || sensor == null || sensor.kind != Kind.SENSOR) return null;
        Replacement swap = replacementForPlacedBlock(actor, placedBy, cable);
        if (swap == null || !swap.previous.id.equals(sensor.id)
            || carriedFace(actor, machineOwner, sensor, swap.previous) == null
            || portToNewCable(sensor, cable) == null
            || !singleInput(cable, swap.side)) return null;
        return swap;
    }

    /** Revalidate both positions and the upstream path before making either change. Reuse the sensor slot. */
    public boolean moveCoverViaCable(UUID actor, UUID placedBy, UUID machineOwner, Node cable, Node sensor,
        Replacement expected) {
        if (expected == null || !expected.candidate.matches(cable)) return false;
        Replacement current = cableForCarriedCover(actor, placedBy, machineOwner, cable, sensor);
        if (current == null || current.side != expected.side || !expected.replaces(current.previous, current.feed))
            return false;
        unbind(actor, current.previous.id);
        insert(cable);
        insert(sensor);
        setLoaded(cable.id, true);
        setLoaded(sensor.id, true);
        return true;
    }

    private Replacement previewReplacement(UUID actor, UUID placedBy, Node candidate, boolean allowBlockChange) {
        if (candidate == null || registry == null
            || dirty
            || !controllerLoaded()
            || !canEdit(actor)
            || !canEdit(placedBy)
            || candidate.kind == Kind.CONTROLLER) return null;
        Node old = positions.reservation(candidate);
        if (old == null || loaded.contains(old.id) || !registry.canReplace(this, old, candidate)) return null;
        if (old.kind == candidate.kind) {
            if (old.faces != candidate.faces) return null;
        } else {
            // Both indexes must agree on one reservation, even if another network owns a different face.
            if (!allowBlockChange || old.kind == Kind.CONTROLLER
                || (old.kind != Kind.SENSOR && old.faces != 63)
                || (candidate.kind != Kind.SENSOR && candidate.faces != 63)
                || !hasRoom(candidate.kind)) return null;
        }
        for (Face side : Face.values()) {
            Node feed = reachableConductor(candidate, side);
            if (feed != null) return new Replacement(old, candidate, feed, side);
        }
        return null;
    }

    /** A same-kind repair reuses its slot. Recheck the destination limit and feed before retiring the offline UUID. */
    public boolean replaceEndpoint(UUID actor, UUID placedBy, Node candidate, Replacement expected) {
        if (expected == null || !expected.candidate.matches(candidate)) return false;
        Replacement current = expected.movedFrom() == null
            ? previewReplacement(actor, placedBy, candidate, expected.changesKind())
            : replacementForInstalledCover(actor, placedBy, candidate);
        if (current == null || expected.previous != current.previous || expected.feed != current.feed) return false;
        unbind(actor, current.previous.id);
        insert(candidate);
        setLoaded(candidate.id, true);
        return true;
    }

    /** Check every installed face against the same completed traversal before claiming any slot. */
    public boolean canBindCovers(UUID actor, Node cable, List<Node> covers) {
        if (!inspectableCable(actor, cable) || node(cable.id) != cable
            || !reachable.contains(cable.id)
            || covers == null
            || covers.size() > Face.values().length
            || !hasRoom(Kind.SENSOR, covers.size())) return false;
        int sides = 0;
        Set<UUID> ids = new HashSet<>();
        for (Node sensor : covers) {
            if (sensor == null || sensor.kind != Kind.SENSOR
                || (sides & sensor.faces) != 0
                || !ids.add(sensor.id)
                || !canInsert(sensor)) return false;
            Face towardWire = Face.values()[Integer.numberOfTrailingZeros(sensor.faces)];
            if (reciprocalNeighbor(sensor, towardWire) != cable) return false;
            sides |= sensor.faces;
        }
        return true;
    }

    /** The server has verified the live hosts, owners and cover instances. Never partially wire a junction. */
    public boolean bindCovers(UUID actor, Node cable, List<Node> covers) {
        if (!canBindCovers(actor, cable, covers)) return false;
        for (Node sensor : covers) {
            insert(sensor);
            setLoaded(sensor.id, true);
        }
        return true;
    }

    public boolean bindViaCable(UUID actor, UUID placedBy, UUID endpointOwner, Node cable, Face input, Node feed,
        Node endpoint) {
        return bindViaCable(actor, placedBy, endpointOwner, null, cable, input, feed, endpoint);
    }

    /** Both cables must have the same verified owner. Check the entire short run before reserving any member. */
    public boolean bindViaCable(UUID actor, UUID placedBy, UUID endpointOwner, Node upstream, Node cable, Face input,
        Node feed, Node endpoint) {
        if (feed == null || !canEdit(placedBy)
            || !canEdit(endpointOwner)
            || cableFeed(actor, upstream == null ? cable : upstream, input) != feed
            || cable == null
            || cable.kind != Kind.CABLE
            || endpoint == null
            || (endpoint.kind != Kind.TERMINAL && endpoint.kind != Kind.SENSOR)
            || !canInsert(endpoint)
            || !hasRoom(Kind.CABLE, upstream == null ? 1 : 2)
            || !hasRoom(endpoint.kind)
            || portToNewCable(endpoint, cable) == null) return false;

        if (upstream != null) {
            if (upstream.id.equals(endpoint.id) || upstream.pos.equals(endpoint.pos)
                || !canInsert(cable)
                || portToNewCable(cable, upstream) == null
                || !singleInput(upstream, input)) return false;
            insert(upstream);
        }
        insert(cable);
        insert(endpoint);
        if (upstream != null) setLoaded(upstream.id, true);
        setLoaded(cable.id, true);
        setLoaded(endpoint.id, true);
        return true;
    }

    private boolean singleInput(Node cable, Face input) {
        for (Face side : Face.values()) {
            if (side != input && reachableConductor(cable, side) != null) return false;
        }
        return true;
    }

    /** Keep the exact split member and its slot. Both loose tiles must belong to the verified cable owner. */
    public boolean restoreCablePair(UUID actor, UUID placedBy, Node first, Face input, Node feed, Node last,
        Node member) {
        if (feed == null || !canEdit(placedBy)
            || cableFeed(actor, first, input) != feed
            || !singleInput(first, input)
            || !reconnectsThrough(actor, first, input, last, (side, target) -> target == member)) return false;
        insert(first);
        insert(last);
        setLoaded(first.id, true);
        setLoaded(last.id, true);
        return true;
    }

    /** Require reciprocal ports and reject a shorter path to an existing conductor. */
    private Face portToNewCable(Node member, Node cable) {
        if (member.id.equals(cable.id)) return null;
        Face back = null;
        for (Face side : Face.values()) {
            if ((member.faces & side.mask()) == 0) continue;
            if (reachableConductor(member, side) != null) return null;
            if ((cable.faces & side.opposite()
                .mask()) != 0 && member.pos.adjacent(side)
                    .equals(cable.pos))
                back = side;
        }
        return back;
    }

    /** Inspect one port of a new cable without spending traversal budget or reserving either end. */
    public Node cableFeed(UUID actor, Node cable, Face face) {
        return cable != null && cable.kind == Kind.CABLE ? extensionFeed(actor, cable, face) : null;
    }

    /** A newly placed cable opens all six ports. Check the site before it has a tile or UUID. */
    public boolean canFeedNewCable(UUID actor, Pos site, BiPredicate<Face, Node> accessible) {
        if (!powered || readyController(actor) == null
            || site == null
            || site.dimension != controller.pos.dimension
            || !hasRoom(Kind.CABLE)
            || !positions.freeBlock(site)
            || (registry != null && !registry.freeBlock(this, site))) return false;
        for (Face side : Face.values()) {
            Face back = side.opposite();
            Node feed = positions.at(site.adjacent(side), back);
            if (feed == null || !feed.conducts() || (feed.faces & back.mask()) == 0 || !reachable.contains(feed.id))
                continue;
            boolean allowed = accessible.test(side, feed);
            if (dirty || !powered || !controllerLoaded()) return false;
            if (allowed) return true;
        }
        return false;
    }

    /** Preview one bindable cable from a verified input. The caller checks live access at the far join. */
    public boolean reconnects(UUID actor, Node cable, Face input, BiPredicate<Face, Node> accessible) {
        if (cableFeed(actor, cable, input) == null || !hasRoom(Kind.CABLE)) return false;
        return reachesSplit(actor, cable, input, accessible);
    }

    /** Only the exact offline cable being replaced may be pending. A second break remains ambiguous. */
    public boolean reconnectsReplacement(UUID actor, Node member, Replacement offer) {
        if (offer == null || offer.previous.kind != Kind.CABLE
            || offer.candidate.kind != Kind.CABLE
            || !confirmedSplit(actor, member, offer.previous)
            || nodes.get(member.id) != member) return false;
        Replacement current = replacement(actor, actor, offer.candidate);
        if (current == null || !current.replaces(offer.previous, offer.feed) || current.side != offer.side)
            return false;
        for (Face port : Face.values()) {
            if (port != offer.side && reciprocalNeighbor(offer.candidate, port) == member) return true;
        }
        return false;
    }

    /** From a selected cable port, identify a single disconnected member without advancing traversal. */
    public Node repairTarget(UUID actor, Node feed, Face input, Node first, Node last) {
        if (feed == null || feed.kind != Kind.CABLE
            || cableFeed(actor, first, input) != feed
            || !singleInput(first, input)
            || !hasRoom(Kind.CABLE)) return null;
        if (last != null) {
            // A shorter repair must never silently become a two-cable operation, even across a denied face.
            if (last.kind != Kind.CABLE || !canInsert(last)
                || freeSlots(actor).cables < 2
                || portToNewCable(last, first) == null
                || reachesSplit(actor, first, input, (side, node) -> true)) return null;
        }
        Node end = null;
        for (Face side : Face.values()) {
            Node neighbor = reciprocalNeighbor(last == null ? first : last, side);
            if (!confirmedSplit(actor, neighbor)) continue;
            if (end != null) return null;
            end = neighbor;
        }
        return end;
    }

    /** The tool has verified both ends of the middle join. Never recommend a redundant first cable. */
    public boolean reconnectsThrough(UUID actor, Node first, Face input, Node last,
        BiPredicate<Face, Node> accessible) {
        if (cableFeed(actor, first, input) == null || last == null
            || last.kind != Kind.CABLE
            || !canInsert(last)
            || freeSlots(actor).cables < 2) return false;
        Face back = portToNewCable(last, first);
        return back != null && reachesSplit(actor, last, back, accessible);
    }

    private boolean reachesSplit(UUID actor, Node cable, Face input, BiPredicate<Face, Node> accessible) {
        for (Face side : Face.values()) {
            if (side == input) continue;
            Node target = reciprocalNeighbor(cable, side);
            if (confirmedSplit(actor, target) && accessible.test(side, target)) return !dirty;
        }
        return false;
    }

    Node extensionFeed(UUID actor, Node candidate, Face face) {
        if (dirty || !controllerLoaded() || !canEdit(actor) || face == null || !canInsert(candidate)) return null;
        return reachableConductor(candidate, face);
    }

    /** Only a finished traversal can advertise immediate binding options. */
    public Node readyController(UUID actor) {
        return !dirty && controllerLoaded() && canEdit(actor) ? controller : null;
    }

    /** Check space for a new cover without creating an identity or advancing a dirty traversal. */
    public boolean freeSensorFace(UUID actor, Pos pos, Face face) {
        return powered && readyController(actor) != null
            && pos != null
            && face != null
            && pos.dimension == controller.pos.dimension
            && hasRoom(Kind.SENSOR)
            && positions.at(pos, face) == null
            && (registry == null || registry.freeSensorFace(this, pos, face));
    }

    public Pos controllerPosition() {
        return controller.pos;
    }

    /** The server must verify the loaded site and the absence of the declared device before releasing its slot. */
    public Node offlineMember(UUID actor, Pos pos, Face face) {
        if (registry == null || !canEdit(actor)
            || !controllerLoaded()
            || pos == null
            || face == null
            || pos.dimension != controller.pos.dimension) return null;
        Node node = positions.at(pos, face);
        return node != null && node.kind != Kind.CONTROLLER
            && !loaded.contains(node.id)
            && registry.find(actor, node) == this ? node : null;
    }

    /** Reuse a missing cover's slot only with a current path into its original face. */
    public Node missingSensorFeed(UUID actor, Node expected) {
        if (dirty || expected == null || expected.kind != Kind.SENSOR) return null;
        Face face = Face.values()[Integer.numberOfTrailingZeros(expected.faces)];
        return offlineMember(actor, expected.pos, face) == expected ? reachableConductor(expected, face) : null;
    }

    /** Confirmation belongs to this particular declaration, even if its UUID was reused after the preview. */
    public boolean releaseOfflineMember(UUID actor, Face face, Node expected) {
        if (expected == null || offlineMember(actor, expected.pos, face) != expected) return false;
        unbind(actor, expected.id);
        return true;
    }

    public boolean controllerLoaded() {
        return loaded.contains(controller.id);
    }

    private boolean canInsert(Node node) {
        return node.kind != Kind.CONTROLLER && node.pos.dimension == controller.pos.dimension
            && !nodes.containsKey(node.id)
            && positions.available(node)
            && (registry == null || registry.accepts(this, node));
    }

    public Node node(UUID id) {
        return nodes.get(id);
    }

    public boolean isLoaded(UUID id) {
        return loaded.contains(id);
    }

    /** Keep declared members, but never carry a live reading, power or reachability across controller unload. */
    public void deactivate() {
        cableBreaks.clear();
        clearCut();
        loaded.clear();
        pending.clear();
        for (Node node : nodes.values()) queueRejoin(node);
        powered = false;
        cursor = 0;
        invalidateTopology();
    }

    private void queueRejoin(Node node) {
        if (node.kind != Kind.CONTROLLER) pending.put(node, 0L);
    }

    int rejoinBudget(long tick) {
        if (!controllerLoaded() || pending.isEmpty()
            || pending.values()
                .iterator()
                .next() > tick)
            return 0;
        return Math.min(REJOIN_PER_TICK, pending.size());
    }

    /** Verify identity only. Loaded members still need a complete reciprocal path before polling. */
    void rejoin(long tick, int budget, Predicate<Node> verify) {
        for (int i = 0; i < budget && rejoinBudget(tick) > 0; i++) {
            Node node = pending.keySet()
                .iterator()
                .next();
            pending.remove(node);
            // Charge failed lookups too. Keep a retry scheduled even if a mod's tile throws.
            pending.put(node, tick + RETRY_DELAY);
            boolean matches;
            try {
                matches = verify.test(node);
            } catch (RuntimeException unavailable) {
                continue;
            }
            if (matches && controllerLoaded() && nodes.get(node.id) == node) setLoaded(node.id, true);
        }
    }

    public Node sensor(UUID id) {
        Node node = nodes.get(id);
        return node != null && node.kind == Kind.SENSOR ? node : null;
    }

    Node sensorAt(int index) {
        return nodes.get(sensors.get(index));
    }

    public int sensorCount() {
        return sensors.size();
    }

    boolean sharesHost(Node sensor) {
        return positions.hasOtherCover(sensor);
    }

    /** Only sensors can share a position. Count reservations even when the host is unloaded. */
    public int reservedSensorHosts(UUID actor) {
        if (!canEdit(actor) || !controllerLoaded()) return -1;
        int blocks = nodes.size() - sensorCount();
        return positions.positionCount() - blocks;
    }

    /** One bounded pass over declarations. Offline nodes still occupy their reserved slots. */
    public static final class FreeSlots {

        public final int cables, sensors, terminals, unloadedSensors;

        FreeSlots(int cables, int sensors, int terminals, int unloadedSensors) {
            this.cables = cables;
            this.sensors = sensors;
            this.terminals = terminals;
            this.unloadedSensors = unloadedSensors;
        }
    }

    public FreeSlots freeSlots(UUID actor) {
        if (!canEdit(actor) || !controllerLoaded()) return null;
        int cables = CABLE_LIMIT, terminals = TERMINAL_LIMIT, unloaded = 0;
        for (Node node : nodes.values()) {
            if (node.kind == Kind.CABLE) cables--;
            else if (node.kind == Kind.TERMINAL) terminals--;
            else if (node.kind == Kind.SENSOR && !isLoaded(node.id)) unloaded++;
        }
        return new FreeSlots(cables, MACHINE_LIMIT - sensorCount(), terminals, unloaded);
    }

    boolean hasRoom(Kind kind) {
        return hasRoom(kind, 1);
    }

    boolean hasRoom(Kind kind, int needed) {
        int count = 0;
        for (Node n : nodes.values()) if (n.kind == kind) count++;
        int limit = kind == Kind.SENSOR ? MACHINE_LIMIT : kind == Kind.CABLE ? CABLE_LIMIT : TERMINAL_LIMIT;
        return needed > 0 && needed <= limit - count;
    }

    private void insert(Node node) {
        if (lastCut != null && (lastCut.id.equals(node.id) || lastCut.pos.equals(node.pos))) clearCut();
        nodes.put(node.id, node);
        positions.add(node);
        boolean joined = false;
        for (Face face : Face.values()) {
            Node other = reciprocalNeighbor(node, face);
            if (other == null) continue;
            joined = true;
            isolated.remove(other);
        }
        if (!joined && node.kind != Kind.CONTROLLER) isolated.add(node);
        queueRejoin(node);
        if (registry != null) registry.added(this, node);
        if (node.kind == Kind.SENSOR) sensors.add(node.id);
        invalidateTopology();
    }

    public void unbind(UUID actor, UUID nodeId) {
        checkOwner(actor);
        if (controller.id.equals(nodeId)) throw new IllegalArgumentException("Controller cannot be unbound");
        Node node = nodes.remove(nodeId);
        if (node == null) return;
        if (node.kind == Kind.CABLE) cableRemoved(node);
        else if (node.kind == Kind.TERMINAL) beforeCut.remove(nodeId);
        cableBreaks.remove(nodeId);
        positions.remove(node);
        isolated.remove(node);
        for (Face face : Face.values()) {
            Node other = reciprocalNeighbor(node, face);
            if (other != null && other.kind != Kind.CONTROLLER && !hasDeclaredNeighbor(other)) isolated.add(other);
        }
        pending.remove(node);
        if (registry != null) registry.removed(this, node);
        loaded.remove(nodeId);
        readings.remove(nodeId);
        sensors.remove(nodeId);
        invalidateTopology();
        if (cursor >= sensors.size()) cursor = 0;
    }

    private boolean hasDeclaredNeighbor(Node node) {
        for (Face face : Face.values()) if (reciprocalNeighbor(node, face) != null) return true;
        return false;
    }

    /** Only suggest a manual unlink after a full refusal. Never advance traversal or release a reservation. */
    public Node isolatedAtLimit(UUID actor, Kind kind, Predicate<Node> accessible) {
        return memberAtLimit(actor, kind, accessible, true);
    }

    public Node offlineAtLimit(UUID actor, Kind kind, Predicate<Node> emptySite) {
        return memberAtLimit(actor, kind, emptySite, false);
    }

    private Node memberAtLimit(UUID actor, Kind kind, Predicate<Node> accessible, boolean live) {
        if (kind == null || kind == Kind.CONTROLLER || dirty || !controllerLoaded() || !canEdit(actor) || hasRoom(kind))
            return null;
        int remainingChecks = SLOT_HINT_PROBES;
        for (Node node : live ? isolated : nodes.values()) {
            if (node.kind != kind || loaded.contains(node.id) != live) continue;
            boolean visible = accessible.test(node);
            // An access hook can invalidate the live member or its neighbors.
            if (dirty) return null;
            if (visible) return node;
            if (--remainingChecks == 0) break;
        }
        return null;
    }

    private void clearCut() {
        lastCut = null;
        beforeCut.clear();
    }

    private void cableRemoved(Node cable) {
        // A second cut can make the first location misleading even on an already isolated branch.
        clearCut();
        if (dirty) {
            // Two cuts before traversal can implicate an unrelated branch. Preserve quest observations only.
            for (CableBreak split : cableBreaks.values()) split.removed = null;
            return;
        }
        if (!reachable.contains(cable.id)) return;
        lastCut = cable;
        Set<UUID> empty = beforeCut;
        beforeCut = reachable;
        reachable = empty;
        beforeCut.remove(cable.id);
        if (!powered) return;
        for (UUID sensor : sensors) {
            if (beforeCut.contains(sensor)) cableBreaks.put(sensor, new CableBreak(cable));
        }
    }

    private void checkOwner(UUID actor) {
        if (!canEdit(actor)) throw new SecurityException("Not network owner");
    }

    /** Lifecycle adapter must validate block identity before calling. */
    public void setLoaded(UUID nodeId, boolean value) {
        if (!nodes.containsKey(nodeId)) throw new IllegalArgumentException("Unknown node");
        boolean changed = value ? loaded.add(nodeId) : loaded.remove(nodeId);
        if (!value && controller.id.equals(nodeId)) powered = false;
        if (!changed) return;
        Node node = nodes.get(nodeId);
        if (value) pending.remove(node);
        else {
            // A chunk going offline cannot demonstrate physical damage or its repair.
            if (node.kind == Kind.SENSOR) cableBreaks.remove(nodeId);
            else if (node.kind == Kind.TERMINAL) beforeCut.remove(nodeId);
            else if (node.conducts()) {
                cableBreaks.clear();
                clearCut();
            }
            queueRejoin(node);
        }
        invalidateTopology();
    }

    public ControllerPower controllerPower(UUID actor, boolean enabled, long stored) {
        if (!canEdit(actor) || !controllerLoaded()) return ControllerPower.UNAVAILABLE;
        return ControllerPower.read(enabled, powered, stored);
    }

    public void setPowered(boolean value) {
        if (powered != value) {
            powered = value;
            if (!powered) cableBreaks.clear();
            readings.clear();
        }
    }

    /**
     * Consume one tick from an externally supplied, bounded EU buffer.
     * Caller owns the actual energy store and must persist the returned balance.
     * No GT voltage, amperage or machine integration is implied.
     */
    public long consumePowerTick(long storedEU, long capacityEU, long demandEU) {
        if (storedEU < 0 || capacityEU < 0 || storedEU > capacityEU || demandEU <= 0)
            throw new IllegalArgumentException("Invalid controller energy budget");
        boolean available = loaded.contains(controller.id) && storedEU >= demandEU;
        setPowered(available);
        return available ? storedEU - demandEU : storedEU;
    }

    public List<Node> boundNodes() {
        return Collections.unmodifiableList(new ArrayList<>(nodes.values()));
    }

    private Node reciprocalNeighbor(Node node, Face face) {
        if ((node.faces & face.mask()) == 0) return null;
        Face opposite = face.opposite();
        Node other = positions.at(node.pos.adjacent(face), opposite);
        return other == null || (other.faces & opposite.mask()) == 0 ? null : other;
    }

    private void invalidateTopology() {
        dirty = true;
        frontier.clear();
        reachable.clear();
        upstream.clear();
        readings.clear();
    }

    /** Called once per logical server tick. Queries and edits share the unspent part of this allowance. */
    public void beginTopologyTick(long tick) {
        if (tick <= topologyTick) return;
        topologyTick = tick;
        remaining = TOPOLOGY_BUDGET;
        topologyReady();
    }

    /** Resume a dirty traversal without ever exposing a partially rebuilt component. */
    public boolean topologyReady() {
        if (!dirty) return true;
        if (!controllerLoaded()) return false;
        if (frontier.isEmpty()) {
            frontier.add(controller);
            reachable.add(controller.id);
        }
        while (remaining > 0 && !frontier.isEmpty()) {
            remaining--;
            Node n = frontier.removeFirst();
            for (Face f : Face.values()) {
                Node other = reciprocalNeighbor(n, f);
                if (other == null || !loaded.contains(other.id) || !reachable.add(other.id)) continue;
                if (other.kind == Kind.CABLE) upstream.put(other.id, f.opposite());
                if (lastCut != null) beforeCut.remove(other.id);
                if (other.conducts()) frontier.addLast(other);
            }
        }
        dirty = !frontier.isEmpty();
        if (!dirty && !cableBreaks.isEmpty()) {
            // An alternate path or a repair before the terminal showed the split gives no evidence.
            cableBreaks.entrySet()
                .removeIf(e -> e.getValue().seenAt < 0 && reachable.contains(e.getKey()));
        }
        return !dirty;
    }

    private boolean inspectableMember(UUID actor, Node member) {
        return !dirty && canEdit(actor)
            && controllerLoaded()
            && member != null
            && member.kind != Kind.CONTROLLER
            && loaded.contains(member.id)
            && member.matches(nodes.get(member.id));
    }

    /** The tool can follow only a complete, live path. Never advance a rebuild here. */
    public Pos linkedController(UUID actor, Node member) {
        return inspectableMember(actor, member) && reachable.contains(member.id) ? controller.pos : null;
    }

    private boolean inspectableCable(UUID actor, Node cable) {
        return inspectableMember(actor, cable) && cable.kind == Kind.CABLE;
    }

    /** A split segment can still have local connections. The caller must verify the live tile and access. */
    public Node cableNeighbor(UUID actor, Node cable, Face face) {
        if (face == null || !inspectableCable(actor, cable)) return null;
        Node other = reciprocalNeighbor(cable, face);
        return other != null && loaded.contains(other.id) ? other : null;
    }

    /** No traversal on inspection. Split and partially rebuilt paths have no direction. */
    public Face towardController(UUID actor, Node cable) {
        return inspectableCable(actor, cable) ? upstream.get(cable.id) : null;
    }

    /** Do not advance traversal or diagnose a break while a cable could still rejoin. */
    public boolean confirmedTerminalSplit(UUID actor, Node terminal) {
        return terminal != null && terminal.kind == Kind.TERMINAL && confirmedSplit(actor, terminal);
    }

    /** A complete split permits local repair advice, but does not identify a removed cable. */
    public boolean confirmedSplit(UUID actor, Node member) {
        return confirmedSplit(actor, member, null);
    }

    private boolean confirmedSplit(UUID actor, Node member, Node replacing) {
        if (!inspectableMember(actor, member) || reachable.contains(member.id)) return false;
        for (Node offline : pending.keySet()) if (offline.kind == Kind.CABLE && offline != replacing) return false;
        return true;
    }

    /** Owner tool probe only. A split alone does not establish which cable broke. */
    public Pos missingLinkCable(UUID actor, Node member) {
        if (member == null || (member.kind != Kind.TERMINAL && member.kind != Kind.CABLE)
            || !confirmedSplit(actor, member)) return null;
        if (lastCut == null || !beforeCut.contains(member.id) || (registry != null && !registry.available(lastCut)))
            return null;
        return lastCut.pos;
    }

    public boolean connected(UUID id) {
        return topologyReady() && reachable.contains(id);
    }

    public Snapshot snapshot(UUID sensorId, long tick) {
        Node n = nodes.get(sensorId);
        if (n == null || n.kind != Kind.SENSOR) throw new IllegalArgumentException("Not a sensor");
        if (!loaded.contains(sensorId)) return new Snapshot(State.UNLOADED, null, tick);
        if (!controllerLoaded()) return new Snapshot(State.DISCONNECTED, null, tick);
        if (!topologyReady()) return new Snapshot(State.WAITING, null, tick);
        if (!reachable.contains(sensorId)) return new Snapshot(State.DISCONNECTED, null, tick);
        if (!powered) return new Snapshot(State.NO_POWER, null, tick);
        Snapshot s = readings.get(sensorId);
        if (s == null) return new Snapshot(State.WAITING, null, tick);
        if (s.reading != null && (tick < s.tick || tick - s.tick > MAX_SAMPLE_AGE))
            return new Snapshot(State.STALE, null, s.tick);
        return s;
    }

    /** Read-only tool response from the same validated snapshot as the terminal. No quest observation. */
    public static final class SensorStatus {

        public final Node sensor;
        public final State state;
        public final Reading reading;
        public final long staleTicks;
        public final Pos removedCable;

        private SensorStatus(Node sensor, Snapshot sample, long now, Pos removedCable) {
            this.sensor = sensor;
            state = sample.state;
            reading = state.hasReading() ? sample.reading : null;
            staleTicks = sample.staleTicks(now);
            this.removedCable = removedCable;
        }
    }

    public SensorStatus inspectSensor(UUID actor, UUID sensorId, long tick) {
        Node sensor = sensor(sensorId);
        if (!canEdit(actor) || !controllerLoaded() || !loaded.contains(sensorId) || sensor == null) return null;
        Snapshot sample = snapshot(sensorId, tick);
        CableBreak split = sample.state == State.DISCONNECTED ? cableBreaks.get(sensorId) : null;
        return new SensorStatus(sensor, sample, tick, removedCable(split));
    }

    Pos removedCable(CableBreak split) {
        Node cable = split == null ? null : split.removed;
        return cable != null && positions.available(cable) ? cable.pos : null;
    }

    /** A port to check in the world. Only an observed removal can justify placing a new cable. */
    public static final class SensorRepair {

        public final Node endpoint, removed;
        public final Face port;
        public final Pos gap;

        private SensorRepair(Node endpoint, Face port, Node removed) {
            this.endpoint = endpoint;
            this.port = port;
            this.removed = removed;
            gap = endpoint.pos.adjacent(port);
        }
    }

    /** Follow the cover's single port and at most one intact conductor. Never guess a direction at a junction. */
    public SensorRepair sensorRepair(UUID actor, Node sensor) {
        if (!powered || !confirmedSplit(actor, sensor) || sensor.kind != Kind.SENSOR || !hasRoom(Kind.CABLE))
            return null;
        Face face = Face.values()[Integer.numberOfTrailingZeros(sensor.faces)];
        Node neighbor = reciprocalNeighbor(sensor, face);
        CableBreak split = cableBreaks.get(sensor.id);
        // Power loss or a second cut invalidates the address. Only inspect the cover's own
        // vacant port for a real loose cable. Never infer an absent block from stale history.
        Node cut = split == null ? null : split.removed;
        if (cut == null) return neighbor == null ? new SensorRepair(sensor, face, null) : null;
        if (!canInsert(cut)) return null;
        if (neighbor == null)
            return sensor.matches(reciprocalNeighbor(cut, face.opposite())) ? new SensorRepair(sensor, face, cut)
                : null;
        if (neighbor.kind != Kind.CABLE || !loaded.contains(neighbor.id) || reachable.contains(neighbor.id))
            return null;
        for (Face side : Face.values()) {
            if (reciprocalNeighbor(cut, side) == neighbor) return new SensorRepair(neighbor, side.opposite(), cut);
        }
        return null;
    }

    public SensorStatus firstMissingMachine(UUID actor, long tick, Predicate<Node> verify) {
        return nextMissingMachine(actor, tick, null, verify);
    }

    /** Advance by host, never by cover. Verify the current faces again even when wrapping. */
    public SensorStatus nextMissingMachine(UUID actor, long tick, UUID previous, Predicate<Node> verify) {
        if (!canEdit(actor) || !powered || dirty || !controllerLoaded()) return null;
        Map<Pos, List<Node>> hosts = new LinkedHashMap<>();
        Set<Pos> excluded = new HashSet<>();
        for (UUID id : sensors) {
            Node sensor = nodes.get(id);
            State state = snapshot(id, tick).state;
            // A live sibling covers this position. Do not diagnose pending first samples or absent hosts.
            if (state.hasReading() || state == State.WAITING || state == State.UNLOADED || state == State.NO_POWER)
                excluded.add(sensor.pos);
            else hosts.computeIfAbsent(sensor.pos, key -> new ArrayList<>())
                .add(sensor);
        }
        Node prior = previous == null ? null : sensor(previous);
        List<Pos> order = new ArrayList<>(hosts.keySet());
        int start = prior == null ? 0 : order.indexOf(prior.pos) + 1;
        for (int offset = 0; offset < order.size(); offset++) {
            List<Node> faces = hosts.get(order.get((start + offset) % order.size()));
            Node first = faces.get(0);
            if (excluded.contains(first.pos)) continue;
            boolean valid = true;
            for (Node face : faces) {
                try {
                    valid = verify.test(face);
                } catch (RuntimeException unavailable) {
                    valid = false;
                }
                if (dirty || !powered || !controllerLoaded()) return null;
                if (!valid) break;
            }
            if (valid) return inspectSensor(actor, first.id, tick);
        }
        return null;
    }

    /** A milestone needs no world checks until enough distinct hosts have fresh samples. */
    public boolean hasReportingMachines(UUID actor, long tick, int required, Predicate<Node> verify) {
        return required > 0 && countReportingMachines(actor, tick, required, required, verify) == required;
    }

    /** Live progress up to the target. Multiple faces at one position count once. */
    public int reportingMachines(UUID actor, long tick, int target, Predicate<Node> verify) {
        return countReportingMachines(actor, tick, 1, target, verify);
    }

    private int countReportingMachines(UUID actor, long tick, int minimum, int target, Predicate<Node> verify) {
        if (!canEdit(actor) || !powered
            || dirty
            || !controllerLoaded()
            || target < minimum
            || readings.size() < minimum) return 0;
        Set<Pos> candidates = new HashSet<>();
        for (UUID id : sensors) {
            if (snapshot(id, tick).reading != null) candidates.add(nodes.get(id).pos);
        }
        if (candidates.size() < minimum) return 0;
        int verified = 0;
        for (UUID id : sensors) {
            Node sensor = nodes.get(id);
            if (!candidates.contains(sensor.pos) || snapshot(id, tick).reading == null) continue;
            // Cached EU can outlive a host owner change. Verify only identity here, without another poll.
            boolean valid;
            try {
                valid = verify.test(sensor);
            } catch (RuntimeException unavailable) {
                valid = false;
            }
            if (dirty || !powered) return 0;
            if (valid) {
                candidates.remove(sensor.pos);
                if (++verified == target) break;
            }
        }
        return verified;
    }

    /** Each examined slot spends budget, including disconnected and failing sensors. */
    public int poll(long tick, int budget, TelemetryPort port) {
        if (budget < 0) throw new IllegalArgumentException("Negative budget");
        Objects.requireNonNull(port);
        if (tick < pollTick || !powered || !controllerLoaded() || !topologyReady()) return 0;
        if (tick > pollTick) {
            pollTick = tick;
            pollRemaining = READS_PER_TICK;
        }
        int reads = 0, steps = Math.min(Math.min(budget, sensors.size()), pollRemaining);
        pollRemaining -= steps;
        boolean cableSample = false, recovered = false;
        for (int i = 0; i < steps; i++) {
            UUID sensor = sensors.get(cursor);
            cursor = (cursor + 1) % sensors.size();
            if (!reachable.contains(sensor)) continue;
            reads++;
            Node node = nodes.get(sensor);
            Snapshot result;
            try {
                Reading r = port.read(node);
                result = new Snapshot(r == null ? State.UNAVAILABLE : r.active ? State.ACTIVE : State.IDLE, r, tick);
            } catch (RuntimeException unavailable) {
                result = new Snapshot(State.ERROR, null, tick);
            }
            // A lifecycle callback or failed live identity check can detach the sensor during a read.
            if (dirty || !powered || !reachable.contains(sensor)) break;
            readings.put(sensor, result);
            if (result.reading == null) continue;
            CableBreak previous = cableBreaks.get(sensor);
            if (!cableSample || previous != null) {
                // Sensors have exactly one port. A direct connection to the controller has no cable.
                Node neighbor = reciprocalNeighbor(node, Face.values()[Integer.numberOfTrailingZeros(node.faces)]);
                if (neighbor == null || neighbor.kind != Kind.CABLE) continue;
                cableSample = true;
                if (previous != null && previous.seenAt >= 0 && tick > previous.seenAt) {
                    cableBreaks.remove(sensor);
                    recovered = true;
                }
            }
        }
        if (cableSample && !dirty && powered) port.onCableSample();
        if (recovered && !dirty && powered) port.onCableRecovery();
        return reads;
    }
}
