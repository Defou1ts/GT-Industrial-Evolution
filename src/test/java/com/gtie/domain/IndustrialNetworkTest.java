package com.gtie.domain;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Replacement;
import com.gtie.domain.IndustrialNetwork.SensorRepair;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalQuery.Filter;

public final class IndustrialNetworkTest {

    static int passed;

    static void check(boolean b, String m) {
        if (!b) throw new AssertionError(m);
        passed++;
    }

    static void rejects(Class<? extends RuntimeException> cls, Runnable f) {
        try {
            f.run();
        } catch (RuntimeException e) {
            check(cls.isInstance(e), "Wrong exception: " + e);
            return;
        }
        throw new AssertionError("Expected " + cls);
    }

    static Node node(Kind k, int x, int y, int d, int faces) {
        return new Node(UUID.randomUUID(), k, new Pos(d, x, y, 0), faces);
    }

    private static void coversFromJunction() {
        UUID actor = UUID.randomUUID(), other = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(actor, root);
        Node wire = node(Kind.CABLE, 1, 64, 0, 63 ^ Face.DOWN.mask());
        Node east = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        Node up = node(Kind.SENSOR, 1, 65, 0, Face.DOWN.mask());
        java.util.List<Node> pair = Arrays.asList(east, up);
        n.beginTopologyTick(1);
        check(n.bindAdjacentCable(actor, actor, wire), "Live feed");
        check(!n.bindCovers(actor, wire, pair), "Wait for traversal");
        n.beginTopologyTick(2);
        int before = edits[0];
        check(!n.bindCovers(other, wire, pair), "No visitor");
        check(!n.bindCovers(actor, wire, Collections.emptyList()), "Empty selection");
        check(!n.bindCovers(actor, new Node(wire.id, wire.kind, wire.pos, wire.faces), pair), "Changed feed");
        check(
            !n.bindCovers(actor, wire, Arrays.asList(east, new Node(east.id, up.kind, up.pos, up.faces))),
            "Duplicate UUID");
        check(
            !n.bindCovers(actor, wire, Arrays.asList(east, new Node(other, east.kind, east.pos, east.faces))),
            "Duplicate face");
        check(
            !n.bindCovers(actor, wire, Arrays.asList(east, node(Kind.SENSOR, 1, 63, 0, Face.UP.mask()))),
            "Closed cable port");
        check(
            !n.bindCovers(actor, wire, Arrays.asList(east, node(Kind.SENSOR, 1, 65, 0, Face.UP.mask()))),
            "Wrong face");
        check(!n.bindCovers(actor, wire, Arrays.asList(east, node(Kind.TERMINAL, 1, 65, 0, 63))), "Covers only");
        check(
            n.canBindCovers(actor, wire, pair) && edits[0] == before
                && registry.available(east)
                && registry.available(up),
            "No preview writes");
        Node foreign = node(Kind.CONTROLLER, 10, 64, 0, 63);
        registry.create(other, foreign)
            .bind(other, up);
        check(!n.bindCovers(actor, wire, pair) && registry.available(east), "No partial claim on conflict");
        check(registry.remove(other, foreign), "Release conflict");
        n.setLoaded(wire.id, false);
        n.beginTopologyTick(3);
        check(!n.bindCovers(actor, wire, pair), "Unloaded wire");
        n.setLoaded(wire.id, true);
        Node last = null;
        for (int i = 0; i < IndustrialNetwork.MACHINE_LIMIT - 1; i++) {
            last = node(Kind.SENSOR, 20 + i, 64, 0, Face.DOWN.mask());
            n.bind(actor, last);
        }
        n.beginTopologyTick(4);
        check(
            !n.bindCovers(actor, wire, pair) && registry.available(east) && registry.available(up),
            "One remaining slot never connects half a group");
        n.unbind(actor, last.id);
        n.beginTopologyTick(5);
        check(n.bindCovers(actor, wire, pair), "Exact fit without power");
        n.beginTopologyTick(6);
        check(
            n.connected(up.id) && n.connected(east.id)
                && registry.find(actor, up) == n
                && registry.find(actor, east) == n
                && n.freeSlots(actor).sensors == 0,
            "Both faces linked");
        check(!n.bindCovers(actor, wire, pair), "Replay");
        check(n.snapshot(east.id, 6).state == State.NO_POWER, "No early reading");
        n.setPowered(true);
        int reads = 0;
        // Thirty offline reservations precede the pair. Only two slots advance per tick.
        for (int tick = 7; tick <= 22; tick++) reads += n.poll(tick, 2, sensor -> new Reading(false, 5, 9));
        check(
            reads == 2 && n.snapshot(up.id, 22).reading.storedEU == 5 && n.snapshot(east.id, 22).reading.storedEU == 5,
            "Both samples within one full sweep");
    }

    private static void repairFromFeed() {
        UUID actor = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(actor, root);
        Node feed = node(Kind.CABLE, 1, 64, 0, 63);
        Node first = node(Kind.CABLE, 2, 64, 0, 63);
        Node last = node(Kind.CABLE, 3, 64, 0, 63);
        Node sensor = node(Kind.SENSOR, 4, 64, 0, Face.WEST.mask());
        Node direct = node(Kind.TERMINAL, 2, 65, 0, 63);
        Node extra = node(Kind.CABLE, 3, 65, 0, 63);
        Face input = Face.WEST;
        for (Node member : Arrays.asList(feed, sensor)) {
            n.bind(actor, member);
            n.setLoaded(member.id, true);
        }
        check(n.repairTarget(actor, feed, input, first, last) == null, "Wait for complete traversal");
        n.beginTopologyTick(1);
        int initial = edits[0];
        check(
            n.repairTarget(actor, feed, input, first, null) == null
                && n.repairTarget(actor, feed, input, first, last) == sensor,
            "Two wires reach the covered face");
        check(
            n.repairTarget(UUID.randomUUID(), feed, input, first, last) == null
                && n.repairTarget(actor, new Node(feed.id, feed.kind, feed.pos, feed.faces), input, first, last) == null
                && n.repairTarget(actor, feed, Face.EAST, first, last) == null
                && n.repairTarget(actor, feed, input, first, new Node(first.id, last.kind, last.pos, 63)) == null
                && n.repairTarget(actor, feed, input, first, node(Kind.CABLE, 3, 64, 0, input.mask())) == null
                && edits[0] == initial
                && registry.available(first)
                && registry.available(last),
            "Private read-only port");
        n.bind(actor, extra);
        n.setLoaded(extra.id, true);
        n.beginTopologyTick(2);
        check(n.repairTarget(actor, feed, input, first, last) == null, "Ambiguous destination");
        n.setLoaded(extra.id, false);
        n.beginTopologyTick(3);
        check(n.repairTarget(actor, feed, input, first, last) == null, "Pending cable");
        n.unbind(actor, extra.id);
        n.bind(actor, direct);
        n.setLoaded(direct.id, true);
        n.beginTopologyTick(4);
        check(
            n.repairTarget(actor, feed, input, first, null) == direct
                && n.repairTarget(actor, feed, input, first, last) == null,
            "Shorter route takes priority");
        n.unbind(actor, direct.id);
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT - 2; i++) {
            Node spare = node(Kind.CABLE, i, 90, 0, 63);
            n.bind(actor, spare);
            n.setLoaded(spare.id, true);
        }
        n.beginTopologyTick(5);
        check(
            n.freeSlots(actor).cables == 1 && n.repairTarget(actor, feed, input, first, last) == null
                && registry.available(first)
                && registry.available(last),
            "No half repair with only one slot");
    }

    private static void restoreCablePair() {
        UUID actor = UUID.randomUUID(), visitor = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(actor, root);
        Node first = node(Kind.CABLE, 1, 64, 0, 63), last = node(Kind.CABLE, 2, 64, 0, 63);
        Node end = node(Kind.TERMINAL, 3, 64, 0, 63);
        Face input = Face.WEST;
        n.bind(actor, end);
        n.setLoaded(end.id, true);
        for (int i = 1; i < IndustrialNetwork.TERMINAL_LIMIT; i++) n.bind(actor, node(Kind.TERMINAL, i, 80, 0, 63));
        n.beginTopologyTick(1);
        int before = edits[0];
        check(
            !n.restoreCablePair(visitor, actor, first, input, root, last, end)
                && !n.restoreCablePair(actor, visitor, first, input, root, last, end)
                && !n.restoreCablePair(
                    actor,
                    actor,
                    first,
                    input,
                    new Node(root.id, root.kind, root.pos, root.faces),
                    last,
                    end),
            "Only the owner and selected live feed");
        check(
            !n.restoreCablePair(actor, actor, first, input, root, last, new Node(end.id, end.kind, end.pos, end.faces))
                && !n.restoreCablePair(
                    actor,
                    actor,
                    first,
                    input,
                    root,
                    new Node(first.id, last.kind, last.pos, last.faces),
                    end)
                && !n.restoreCablePair(actor, actor, first, input, root, node(Kind.CABLE, 2, 64, 0, input.mask()), end)
                && !n.restoreCablePair(
                    actor,
                    actor,
                    first,
                    input,
                    root,
                    node(Kind.CABLE, 2, 64, 0, Face.EAST.mask()),
                    end)
                && edits[0] == before
                && registry.available(first)
                && registry.available(last),
            "No recreated target, duplicate ID, broken middle or far ports or partial writes");
        n.setLoaded(end.id, false);
        n.beginTopologyTick(2);
        check(!n.restoreCablePair(actor, actor, first, input, root, last, end), "Unloaded target");
        n.setLoaded(end.id, true);
        Node above = node(Kind.CABLE, 0, 65, 0, 63), alternate = node(Kind.CABLE, 1, 65, 0, 63);
        n.bind(actor, above);
        n.bind(actor, alternate);
        n.setLoaded(above.id, true);
        n.beginTopologyTick(3);
        check(!n.restoreCablePair(actor, actor, first, input, root, last, end), "Pending cable may rejoin");
        n.setLoaded(alternate.id, true);
        n.beginTopologyTick(4);
        check(!n.restoreCablePair(actor, actor, first, input, root, last, end), "Ambiguous feed");
        n.unbind(actor, alternate.id);
        n.unbind(actor, above.id);
        Node spare = null;
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT - 1; i++) {
            spare = node(Kind.CABLE, i, 90, 0, 63);
            n.bind(actor, spare);
            n.setLoaded(spare.id, true);
        }
        n.beginTopologyTick(5);
        check(
            !n.restoreCablePair(actor, actor, first, input, root, last, end) && registry.available(first)
                && registry.available(last)
                && n.freeSlots(actor).cables == 1,
            "One spare slot stays free");
        n.unbind(actor, spare.id);
        check(!n.restoreCablePair(actor, actor, first, input, root, last, end), "Wait for complete traversal");
        n.beginTopologyTick(6);
        check(
            n.restoreCablePair(actor, actor, first, input, root, last, end),
            "Restore while unpowered at terminal limit");
        n.beginTopologyTick(7);
        check(
            n.node(end.id) == end && n.connected(end.id)
                && n.freeSlots(actor).terminals == 0
                && n.freeSlots(actor).cables == 0
                && !n.restoreCablePair(actor, actor, first, input, root, last, end),
            "Same terminal, both slots, no repeated bind");
    }

    private static void bindViaPair() {
        UUID actor = UUID.randomUUID(), visitor = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(actor, root);
        Node a = node(Kind.CABLE, 1, 64, 0, 63), b = node(Kind.CABLE, 1, 65, 0, 63);
        Node end = node(Kind.SENSOR, 2, 65, 0, Face.WEST.mask());
        Face in = Face.WEST;
        int before = edits[0];
        check(!n.bindViaCable(actor, actor, actor, a, b, in, root, end), "Pending traversal");
        n.beginTopologyTick(1);
        check(
            !n.bindViaCable(actor, actor, visitor, a, b, in, root, end)
                && !n.bindViaCable(actor, visitor, actor, a, b, in, root, end)
                && !n.bindViaCable(visitor, actor, actor, a, b, in, root, end),
            "Foreign members and actor");
        check(
            !n.bindViaCable(actor, actor, actor, a, new Node(a.id, Kind.CABLE, b.pos, 63), in, root, end)
                && !n.bindViaCable(actor, actor, actor, a, b, in, root, new Node(a.id, Kind.TERMINAL, end.pos, 63))
                && !n.bindViaCable(actor, actor, actor, a, b, in, root, node(Kind.TERMINAL, 1, 64, 0, 63)),
            "No ID or position overlap across the run");
        check(
            !n.bindViaCable(actor, actor, actor, a, node(Kind.CABLE, 1, 65, 0, Face.EAST.mask()), in, root, end)
                && !n.bindViaCable(actor, actor, actor, node(Kind.CABLE, 1, 64, 0, in.mask()), b, in, root, end)
                && !n.bindViaCable(actor, actor, actor, a, b, in, root, node(Kind.SENSOR, 2, 65, 0, Face.EAST.mask())),
            "Reciprocal ports required on each edge");
        check(
            !n.bindViaCable(actor, actor, actor, a, b, in, root, node(Kind.TERMINAL, 0, 65, 0, 63))
                && before == edits[0]
                && registry.available(a)
                && registry.available(b)
                && registry.available(end),
            "Direct terminal path and rejected attempts leave every member free");
        Node detour = node(Kind.CABLE, 0, 65, 0, 63);
        n.bind(actor, detour);
        n.setLoaded(detour.id, true);
        n.beginTopologyTick(2);
        check(!n.bindViaCable(actor, actor, actor, a, b, in, root, end), "Direct second cable feed");
        n.unbind(actor, detour.id);
        Node spare = null;
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT - 1; i++) {
            spare = node(Kind.CABLE, i, 91, 0, 63);
            n.bind(actor, spare);
        }
        n.beginTopologyTick(3);
        check(
            !n.bindViaCable(actor, actor, actor, a, b, in, root, end) && registry.available(a)
                && registry.available(b)
                && registry.available(end),
            "No partial last slot");
        n.unbind(actor, spare.id);
        n.beginTopologyTick(4);
        check(n.bindViaCable(actor, actor, actor, a, b, in, root, end), "Bent run fits exactly, before power");
        n.beginTopologyTick(5);
        check(
            n.connected(end.id) && n.freeSlots(actor).cables == 0
                && n.freeSlots(actor).sensors == 31
                && n.snapshot(end.id, 5).state == State.NO_POWER
                && !n.bindViaCable(actor, actor, actor, a, b, in, root, end),
            "Connected once, no phantom reading");
    }

    private static void bindViaCable() {
        UUID actor = UUID.randomUUID(), other = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(actor, root);
        Node wire = node(Kind.CABLE, 1, 64, 0, 63);
        Node end = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        int before = edits[0];
        Face in = Face.WEST;
        check(!n.bindViaCable(actor, actor, actor, wire, in, root, end), "No join during traversal");
        n.beginTopologyTick(1);
        check(!n.bindViaCable(other, actor, actor, wire, in, root, end), "Unauthorized actor");
        check(!n.bindViaCable(actor, other, actor, wire, in, root, end), "Foreign cable");
        check(!n.bindViaCable(actor, actor, other, wire, in, root, end), "Foreign endpoint");
        check(
            !n.bindViaCable(actor, actor, actor, wire, in, new Node(root.id, root.kind, root.pos, 63), end),
            "Changed feed");
        check(!n.bindViaCable(actor, actor, actor, wire, Face.UP, root, end), "Wrong input");
        check(
            !n.bindViaCable(actor, actor, actor, wire, in, root, new Node(wire.id, Kind.TERMINAL, end.pos, 63)),
            "Duplicate ID");
        check(
            !n.bindViaCable(actor, actor, actor, wire, in, root, node(Kind.SENSOR, 2, 64, 0, Face.EAST.mask())),
            "Wrong face");
        check(
            !n.bindViaCable(actor, actor, actor, node(Kind.CABLE, 1, 64, 0, in.mask()), in, root, end),
            "Closed output");
        check(
            !n.bindViaCable(actor, actor, actor, wire, in, root, node(Kind.TERMINAL, 2, 64, 1, 63)),
            "Wrong dimension");
        check(!n.bindViaCable(actor, actor, actor, wire, in, root, node(Kind.TERMINAL, 3, 64, 0, 63)), "Gap");
        check(!n.bindViaCable(actor, actor, actor, wire, in, root, node(Kind.CABLE, 2, 64, 0, 63)), "No chaining");
        check(edits[0] == before && registry.available(wire) && registry.available(end), "Rejected pairs are inert");
        Node unrelated = node(Kind.CONTROLLER, 10, 64, 0, 63);
        registry.create(other, unrelated)
            .bind(other, end);
        check(
            !n.bindViaCable(actor, actor, actor, wire, in, root, end) && registry.available(wire),
            "Offline reservation");
        check(registry.remove(other, unrelated), "Clear other network");
        check(n.bindViaCable(actor, actor, actor, wire, in, root, end), "Join before power");
        n.beginTopologyTick(2);
        check(n.connected(wire.id) && n.connected(end.id) && registry.find(actor, end) == n, "Both installed");
        check(!n.bindViaCable(actor, actor, actor, wire, in, root, end), "Replay");
        Node branch = node(Kind.CABLE, 1, 65, 0, 63);
        Node terminal = node(Kind.TERMINAL, 2, 65, 0, 63);
        check(
            !n.bindViaCable(actor, actor, actor, branch, Face.DOWN, wire, node(Kind.TERMINAL, 0, 65, 0, 63)),
            "Already direct");
        check(n.bindViaCable(actor, actor, actor, branch, Face.DOWN, wire, terminal), "Cable feed to terminal");
        n.beginTopologyTick(3);
        check(n.connected(terminal.id) && n.sensorCount() == 1 && n.freeSlots(actor).terminals == 3, "One of each");
        Node extra = node(Kind.CABLE, 0, 65, 0, 63);
        for (int i = 0; i < 3; i++) n.bind(actor, node(Kind.TERMINAL, 10 + i, 64, 0, 63));
        n.beginTopologyTick(4);
        check(
            !n.bindViaCable(actor, actor, actor, extra, Face.DOWN, root, node(Kind.TERMINAL, -1, 65, 0, 63))
                && registry.available(extra),
            "Full terminals never strand a cable");
        for (int i = 2; i < IndustrialNetwork.CABLE_LIMIT; i++) n.bind(actor, node(Kind.CABLE, 50 + i, 64, 0, 63));
        n.beginTopologyTick(5);
        Node sensor = node(Kind.SENSOR, -1, 65, 0, Face.EAST.mask());
        check(
            !n.bindViaCable(actor, actor, actor, extra, Face.DOWN, root, sensor) && registry.available(sensor),
            "Full cables never claim an endpoint");
    }

    private static void emptyCableSites() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(owner, root);
        Node cable = node(Kind.CABLE, 1, 64, 0, Face.WEST.mask() | Face.EAST.mask());
        Pos gap = cable.pos;
        n.setPowered(true);
        check(!n.canFeedNewCable(owner, gap, (side, feed) -> true), "Preview waits for topology");
        n.beginTopologyTick(1);
        int before = edits[0];
        check(n.canFeedNewCable(owner, gap, (side, feed) -> side == Face.WEST && feed == root), "Open port");
        check(!n.canFeedNewCable(owner, gap, (side, feed) -> false), "Protected feed");
        check(!n.canFeedNewCable(other, gap, (side, feed) -> true), "Private network");
        check(!n.canFeedNewCable(owner, new Pos(1, 1, 64, 0), (side, feed) -> true), "Other dimension");
        n.setPowered(false);
        check(!n.canFeedNewCable(owner, gap, (side, feed) -> true), "Unpowered controller");
        check(edits[0] == before && registry.available(cable), "Preview never reserves a site");
        n.setPowered(true);
        check(n.bindAdjacentCable(owner, owner, cable) && n.topologyReady(), "Extend the line");
        Pos next = new Pos(0, 2, 64, 0);
        check(n.canFeedNewCable(owner, next, (side, feed) -> feed == cable), "Cable feed");
        check(!n.canFeedNewCable(owner, new Pos(0, 1, 65, 0), (side, feed) -> true), "Closed port");
        n.setLoaded(cable.id, false);
        n.beginTopologyTick(2);
        check(!n.canFeedNewCable(owner, next, (side, feed) -> true), "Unloaded cable");
        n.setLoaded(cable.id, true);
        n.beginTopologyTick(3);
        IndustrialNetwork foreign = registry.activate(other, node(Kind.CONTROLLER, 2, 65, 0, 63));
        foreign.bind(other, node(Kind.SENSOR, 2, 64, 0, Face.UP.mask()));
        check(
            n.connected(cable.id) && !n.canFeedNewCable(owner, next, (side, feed) -> true),
            "One offline foreign face reserves the block against a new cable");
    }

    private static void liveCables() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, Face.EAST.mask());
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        Node first = node(Kind.CABLE, 1, 64, 0, 63), second = node(Kind.CABLE, 2, 64, 0, 63);
        check(!n.bindAdjacentCable(owner, owner, first), "Unloaded root");
        check(n.freeSlots(owner) == null, "No counts on a cold root");
        n.setLoaded(root.id, true);
        long tick = 0;
        n.beginTopologyTick(++tick);
        check(n.freeSlots(other) == null, "No counts for visitor");
        IndustrialNetwork.FreeSlots empty = n.freeSlots(owner);
        check(!n.bindAdjacentCable(other, owner, first), "Non-owner actor");
        check(!n.bindAdjacentCable(owner, other, first), "Foreign cable");
        check(!n.bindAdjacentCable(owner, null, first), "Ownerless cable");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 1, 63)), "Wrong dimension");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 65, 0, 63)), "Diagonal");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, -1, 64, 0, 63)), "Closed root face");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 0, Face.EAST.mask())), "Closed cable face");
        check(!n.bindAdjacentCable(owner, owner, second), "Gap");
        check(
            n.cableFeed(owner, first, Face.WEST) == root && n.cableFeed(other, first, Face.WEST) == null,
            "Only the owner can trace a cable to the controller");
        check(
            n.cableFeed(owner, second, Face.WEST) == null
                && n.cableFeed(owner, node(Kind.CABLE, -1, 64, 0, 63), Face.EAST) == null
                && n.cableFeed(owner, node(Kind.CABLE, 1, 64, 0, Face.EAST.mask()), Face.WEST) == null,
            "A gap or either closed port hides the feed");
        check(
            n.boundNodes()
                .size() == 1,
            "Rejected cables do not mutate the graph");
        check(n.bindAdjacentCable(owner, owner, first), "Adjacent first cable");
        check(
            n.cableFeed(owner, second, Face.WEST) == null && n.topologyReady()
                && n.cableFeed(owner, second, Face.WEST) == first
                && n.cableFeed(owner, first, Face.WEST) == null,
            "Only a completed path feeds a new cable");
        check(
            n.cableFeed(owner, new Node(first.id, Kind.CABLE, second.pos, 63), Face.WEST) == null,
            "Reserved cable identity");
        check(!n.bindAdjacentCable(owner, owner, new Node(first.id, Kind.CABLE, second.pos, 63)), "Duplicate UUID");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 0, 63)), "Occupied position");
        check(n.bindAdjacentCable(owner, owner, second) && n.connected(second.id), "Cable chain");
        Node third = node(Kind.CABLE, 3, 64, 0, 63);
        n.setLoaded(first.id, false);
        check(!n.connected(second.id) && !n.bindAdjacentCable(owner, owner, third), "Disconnected segment");
        check(n.cableFeed(owner, third, Face.WEST) == null, "A split line cannot feed a cable");
        check(empty.cables == 256 && n.freeSlots(owner).cables == 254, "Immutable counts include offline cable");
        n.setLoaded(first.id, true);
        check(n.connected(second.id), "Rejoin");
        n.unbind(owner, first.id);
        Node stub = node(Kind.CABLE, 1, 64, 0, Face.WEST.mask());
        check(n.bindAdjacentCable(owner, owner, stub) && !n.connected(second.id), "One-sided join stays split");
        check(
            n.cableNeighbor(owner, stub, Face.EAST) == null && n.cableNeighbor(owner, second, Face.WEST) == null,
            "Both face masks required from either side");
        n.unbind(owner, stub.id);
        check(n.bindAdjacentCable(owner, owner, first) && n.connected(second.id), "Restored reciprocal link");
        Node terminal = node(Kind.TERMINAL, 3, 64, 0, 63);
        n.bind(owner, terminal);
        n.setLoaded(terminal.id, true);
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 4, 64, 0, 63)), "No extension through terminal");
        check(n.cableFeed(owner, node(Kind.CABLE, 4, 64, 0, 63), Face.WEST) == null, "Terminal cannot feed a cable");
        n.unbind(owner, terminal.id);
        for (int x = 3; x <= IndustrialNetwork.CABLE_LIMIT; x++) {
            for (int i = 0; i < 10 && !n.topologyReady(); i++) n.beginTopologyTick(++tick);
            if (!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, x, 64, 0, 63)))
                throw new AssertionError("Premature cable limit at " + x);
        }
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 257, 64, 0, 63)), "Cable cap");
        n.setPowered(true);
        for (int i = 0; i < 10 && !n.topologyReady(); i++) n.beginTopologyTick(++tick);
        check(
            n.topologyReady() && !n.canFeedNewCable(owner, new Pos(0, 257, 64, 0), (side, feed) -> true),
            "No placement hint at the cable cap");
        check(
            n.bindEndpoint(owner, owner, node(Kind.CABLE, 257, 64, 0, 63)) == BindResult.FULL,
            "Exhausted cable slots");
        check(n.freeSlots(owner).cables == 0 && n.freeSlots(owner).terminals == 4, "Cable cap after terminal removal");
        Node tail = node(Kind.SENSOR, 257, 64, 0, Face.WEST.mask());
        n.bind(owner, tail);
        n.setLoaded(tail.id, true);
        n.setPowered(true);
        n.beginTopologyTick(++tick);
        for (int i = 0; i < 100; i++) {
            n.beginTopologyTick(tick);
            if (n.connected(first.id) || n.topologyReady()) throw new AssertionError("Partial graph or budget reset");
        }
        check(
            n.cableNeighbor(owner, first, Face.WEST) == null && n.towardController(owner, first) == null,
            "No partial links or directions even for the first visited cable");
        check(n.poll(tick, 2, a -> { throw new AssertionError(); }) == 0, "No reads during rebuild");
        for (int i = 1; i < 8; i++) n.beginTopologyTick(++tick);
        check(!n.connected(tail.id), "256 visited conductors still leave the last cable pending");
        n.beginTopologyTick(++tick);
        check(n.connected(tail.id), "The ninth tick completes a 257-conductor path");
        check(n.poll(tick, 1, a -> new Reading(true, 7, 8)) == 1, "Polling resumes after traversal");
        n.setLoaded(second.id, false);
        n.setLoaded(second.id, true);
        n.beginTopologyTick(++tick);
        check(!n.topologyReady() && n.snapshot(tail.id, tick).reading == null, "No stale sample during rebuild");
        check(n.snapshot(tail.id, tick).state == State.WAITING, "Partial graph does not imply a broken path");
        n.setLoaded(first.id, false);
        n.beginTopologyTick(++tick);
        check(n.topologyReady() && !n.connected(tail.id), "Split discards old frontier");
        n.setLoaded(first.id, true);
        n.beginTopologyTick(++tick);
        n.setLoaded(root.id, false);
        n.beginTopologyTick(++tick);
        check(!n.topologyReady() && !n.connected(root.id), "Controller unload cancels partial traversal");
        check(n.snapshot(tail.id, tick).state == State.DISCONNECTED, "Missing root is disconnected");
    }

    private static void sensorBindings() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(owner, root);
        IndustrialNetwork foreign = registry.activate(other, node(Kind.CONTROLLER, 0, 70, 0, 63));
        Node reserved = node(Kind.SENSOR, 1, 70, 0, Face.WEST.mask());
        foreign.bind(other, reserved);
        Node first = node(Kind.SENSOR, 1, 64, 0, Face.WEST.mask());
        Node next = node(Kind.SENSOR, -1, 64, 0, Face.EAST.mask());
        Node copy = new Node(reserved.id, Kind.SENSOR, next.pos, next.faces);
        check(
            n.bindSensor(owner, owner, first) == BindResult.UPDATING && registry.available(first),
            "Wait for traversal");
        check(n.bindSensor(owner, owner, copy) == BindResult.REJECTED, "Collision before traversal");
        n.setPowered(true);
        check(!n.freeSensorFace(owner, first.pos, Face.WEST), "Placement preview cannot advance traversal");
        n.beginTopologyTick(1);
        int before = edits[0];
        check(n.freeSensorFace(owner, first.pos, Face.WEST), "Free face on a powered network");
        check(!n.freeSensorFace(other, first.pos, Face.WEST), "Private installation hint");
        check(!n.freeSensorFace(owner, reserved.pos, Face.WEST), "Respect another network's offline cover");
        check(n.freeSensorFace(owner, reserved.pos, Face.SOUTH), "Independent face on the same host");
        check(!n.freeSensorFace(owner, root.pos, Face.EAST), "A block reserves every face");
        check(!n.freeSensorFace(owner, new Pos(1, 1, 64, 0), Face.WEST), "No cross-dimension hints");
        check(!n.freeSensorFace(owner, new Pos(0, 1, 256, 0), Face.WEST), "Out of bounds");
        n.setPowered(false);
        check(!n.freeSensorFace(owner, first.pos, Face.WEST) && edits[0] == before, "No unpowered hint or edits");
        check(n.bindSensor(owner, owner, first) == BindResult.BOUND, "Install first sensor");
        Node spare = node(Kind.SENSOR, 4, 64, 0, Face.DOWN.mask());
        n.bind(owner, spare);
        for (int i = 2; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            n.bind(owner, node(Kind.SENSOR, 4 + i, 64, 0, Face.DOWN.mask()));
        n.setLoaded(first.id, false);
        n.beginTopologyTick(2);
        int full = edits[0];
        check(
            n.bindSensor(owner, owner, first) == BindResult.BOUND && n.sensor(first.id) == first
                && n.freeSlots(owner).sensors == 0
                && edits[0] == full,
            "Exact offline identity rejoins at capacity");
        n.beginTopologyTick(3);
        n.setPowered(true);
        int[] reads = { 0 };
        n.poll(3, 2, sensor -> {
            reads[0]++;
            return new Reading(false, 128, 8192);
        });
        IndustrialNetwork.Snapshot sample = n.snapshot(first.id, 3);
        check(sample.reading != null && reads[0] == 1, "Live sample before refusal");
        check(!n.freeSensorFace(owner, next.pos, Face.EAST), "Offline sensors count towards the placement limit");
        check(n.bindSensor(owner, owner, next) == BindResult.FULL, "All offline reservations count");
        check(
            n.bindSensor(other, owner, next) == BindResult.REJECTED
                && n.bindSensor(owner, other, next) == BindResult.REJECTED
                && n.bindSensor(owner, owner, copy) == BindResult.REJECTED
                && n.bindSensor(owner, owner, node(Kind.SENSOR, 1, 70, 0, reserved.faces)) == BindResult.REJECTED
                && n.bindSensor(owner, owner, new Node(spare.id, Kind.SENSOR, next.pos, next.faces))
                    == BindResult.REJECTED,
            "No capacity or location hints for unauthorized and conflicting attempts");
        check(
            n.snapshot(first.id, 3) == sample && reads[0] == 1
                && registry.available(next)
                && registry.find(other, reserved) == foreign
                && edits[0] == full,
            "Refusals preserve both networks");
        n.unbind(owner, spare.id);
        check(
            n.bindSensor(owner, owner, next) == BindResult.BOUND && n.connected(next.id)
                && edits[0] == full + 2
                && n.sensorCount() == IndustrialNetwork.MACHINE_LIMIT,
            "One free slot allows retry");
    }

    private static void sensorFaces() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        Node west = node(Kind.SENSOR, 1, 64, 0, Face.WEST.mask());
        Node top = node(Kind.SENSOR, 1, 64, 0, Face.UP.mask());
        n.setLoaded(root.id, true);
        n.beginTopologyTick(1);
        check(!n.bindAdjacentSensor(other, owner, west), "Other actor");
        check(!n.bindAdjacentSensor(owner, other, west), "Other machine");
        check(n.bindSensor(owner, owner, top) == BindResult.NO_PATH, "No neighbor on sensor face");
        check(n.bindSensor(other, owner, top) == BindResult.REJECTED, "No face hint to a stranger");
        check(n.bindAdjacentSensor(owner, owner, west), "Sensor next to root");
        check(!n.bindAdjacentSensor(owner, owner, node(Kind.SENSOR, 1, 64, 0, west.faces)), "Duplicate face");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 0, 63)), "Host is occupied");
        check(!n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 2, 64, 0, 63)), "Sensor is not a conductor");
        Node upper = node(Kind.CABLE, 1, 65, 0, 63);
        check(
            n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 0, 65, 0, 63))
                && n.bindAdjacentCable(owner, owner, upper)
                && n.bindAdjacentSensor(owner, owner, top),
            "Second face");
        check(n.connected(west.id) && n.connected(top.id), "Independent paths");
        n.unbind(owner, upper.id);
        check(n.connected(west.id) && !n.connected(top.id), "Faces do not bridge");
        check(n.bindSensor(owner, owner, top) == BindResult.REJECTED, "Already bound sensor must not be reinstalled");
        n.unbind(owner, west.id);
        check(n.sensorCount() == 1 && n.sensor(top.id) == top, "Sibling remains");
        rejects(IllegalArgumentException.class, () -> n.bind(owner, node(Kind.TERMINAL, 1, 64, 0, 63)));
        n.unbind(owner, top.id);
        check(n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 0, 63)), "Last slot released");
    }

    private static IndustrialNetwork poweredPair(int dimension) {
        UUID owner = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, dimension, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.setLoaded(root.id, true);
        n.beginTopologyTick(1);
        n.bindAdjacentSensor(owner, owner, node(Kind.SENSOR, 1, 64, dimension, Face.WEST.mask()));
        n.bindAdjacentSensor(owner, owner, node(Kind.SENSOR, -1, 64, dimension, Face.EAST.mask()));
        n.setPowered(true);
        return n;
    }

    private static void sampling() {
        IndustrialNetwork n = poweredPair(0);
        Node a = n.boundNodes()
            .get(1),
            b = n.boundNodes()
                .get(2);
        Reading reading = new Reading(true, 1, 2);
        check(n.poll(1, 100, sensor -> reading) == 2, "Pair sampled");
        check(n.poll(1, 2, sensor -> { throw new AssertionError(); }) == 0, "Same tick cannot renew budget");
        check(n.snapshot(a.id, 101).state == State.ACTIVE, "Age 100 valid");
        check(
            n.inspectSensor(n.owner(), a.id, 101).reading == reading,
            "Tool returns the original ACTIVE reading at age 100");
        check(n.inspectSensor(UUID.randomUUID(), a.id, 101) == null, "No valid EU for a visitor");
        check(n.inspectSensor(n.owner(), a.id, 0).reading == null, "No future EU");
        check(n.inspectSensor(n.owner(), a.id, 102).reading == null, "No EU at age 101");
        check(n.inspectSensor(n.owner(), a.id, 101).staleTicks == -1, "No stale age at the limit");
        check(n.inspectSensor(n.owner(), a.id, 0).staleTicks == -1, "No age for a future sample");
        check(n.inspectSensor(UUID.randomUUID(), a.id, 102) == null, "No age for a visitor");
        check(
            n.snapshot(a.id, 102).state == State.STALE && n.snapshot(a.id, 102).reading == null
                && n.snapshot(a.id, 102).tick == 1,
            "Age 101 hides the value");
        check(n.inspectSensor(n.owner(), a.id, 102).staleTicks == 101, "Expired sensor age");
        check(n.inspectSensor(n.owner(), a.id, 108).staleTicks == 107, "Inspection never refreshes the sample");
        check(n.poll(102, 2, sensor -> {
            if (sensor == a) throw new IllegalStateException("failing machine");
            return reading;
        }) == 2, "Failure costs budget");
        check(
            n.snapshot(a.id, 102).state == State.ERROR && n.snapshot(a.id, 102).reading == null
                && n.snapshot(b.id, 102).state == State.ACTIVE,
            "Failed port isolated");
        check(n.inspectSensor(n.owner(), a.id, 102).reading == null, "No previous EU on error");
        check(n.inspectSensor(n.owner(), a.id, 102).staleTicks == -1, "No old age after failed read");
        n.poll(103, 2, sensor -> reading);
        check(n.snapshot(a.id, 103).state == State.ACTIVE, "Good sample recovers");
        check(n.inspectSensor(n.owner(), a.id, 103).staleTicks == -1, "No old age on recovery");
        n.poll(104, 2, sensor -> {
            n.unbind(n.owner(), sensor.id);
            return reading;
        });
        check(n.sensorCount() == 1 && n.snapshot(b.id, 104).state == State.WAITING, "Detach cancels batch");
    }

    private static void cableSamples() {
        UUID owner = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.setLoaded(root.id, true);
        n.beginTopologyTick(1);
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node first = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        Node second = node(Kind.SENSOR, 1, 65, 0, Face.DOWN.mask());
        check(
            n.bindAdjacentCable(owner, owner, cable) && n.bindAdjacentSensor(owner, owner, first)
                && n.bindAdjacentSensor(owner, owner, second),
            "Two sensors on a cable");
        class Port implements IndustrialNetwork.TelemetryPort {

            int batches;
            IndustrialNetwork.TelemetryPort source = sensor -> new Reading(false, 0, 128);

            @Override
            public Reading read(Node sensor) {
                return source.read(sensor);
            }

            @Override
            public void onCableSample() {
                batches++;
            }
        }
        Port port = new Port();
        check(poweredPair(0).poll(1, 2, port) == 2 && port.batches == 0, "Direct neighbors have no data cable");
        check(n.poll(1, 2, port) == 0 && port.batches == 0, "No unpowered sample");
        n.setPowered(true);
        check(n.poll(2, 2, port) == 2 && port.batches == 1, "One notification per accepted cable batch");
        check(
            root.pos.equals(n.linkedController(owner, cable)) && root.pos.equals(n.linkedController(owner, first)),
            "Cable and cover locate the same MK I");
        check(
            n.linkedController(UUID.randomUUID(), first) == null && n.linkedController(owner, root) == null,
            "No controller lookup for visitor or root");
        check(
            n.linkedController(owner, new Node(cable.id, Kind.CABLE, cable.pos, Face.WEST.mask())) == null,
            "Changed ports do not identify the root");
        check(n.inspectSensor(owner, first.id, 2).reading.storedEU == 0, "A real zero is visible");
        n.setPowered(false);
        check(n.inspectSensor(owner, first.id, 2).reading == null, "Stop hides sensor EU");
        n.setPowered(true);
        check(n.inspectSensor(owner, first.id, 2).reading == null, "Restart waits for another poll");
        check(n.poll(2, 2, port) == 0 && port.batches == 1, "No duplicate poll or cached credit");
        n.setLoaded(cable.id, false);
        check(
            n.linkedController(owner, first) == null && n.linkedController(owner, cable) == null,
            "No MK I across an unloaded cable");
        check(n.inspectSensor(owner, first.id, 3).reading == null, "No EU across a split");
        check(n.poll(3, 2, port) == 0 && port.batches == 1, "Split cable has no sample");
        n.setLoaded(cable.id, true);
        port.source = sensor -> {
            if (sensor == first) throw new IllegalStateException("read failed");
            return null;
        };
        check(n.poll(4, 2, port) == 2 && port.batches == 1, "Errors and unavailable samples are not evidence");
        check(n.inspectSensor(owner, second.id, 4).reading == null, "Unavailable sample hides EU");
        port.source = sensor -> {
            if (sensor == second) n.setLoaded(cable.id, false);
            return new Reading(true, 1, 2);
        };
        check(n.poll(5, 2, port) == 2 && port.batches == 1, "Invalidation during the batch discards evidence");
        n.setLoaded(cable.id, true);
        port.source = sensor -> sensor == first ? null : new Reading(true, 1, 2);
        check(n.poll(6, 2, port) == 2 && port.batches == 2, "One fresh sample on rejoin suffices");
    }

    private static void cableRecovery() {
        class Line implements IndustrialNetwork.TelemetryPort {

            final UUID owner = UUID.randomUUID();
            final Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            final IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
            final Node terminal = node(Kind.TERMINAL, -1, 64, 0, 63);
            final Node near = node(Kind.CABLE, 1, 64, 0, 63);
            final Node far = node(Kind.CABLE, 2, 64, 0, 63);
            final Node first = node(Kind.SENSOR, 3, 64, 0, Face.WEST.mask());
            final Node second = node(Kind.SENSOR, 2, 65, 0, Face.DOWN.mask());
            int recoveries;
            IndustrialNetwork.TelemetryPort source = sensor -> new Reading(false, 32, 128);

            Line() {
                n.setLoaded(root.id, true);
                for (Node member : new Node[] { terminal, near, far, first, second }) {
                    n.bind(owner, member);
                    n.setLoaded(member.id, true);
                }
                n.beginTopologyTick(1);
                n.setPowered(true);
                n.poll(1, 2, this);
            }

            TerminalPage page() {
                return TerminalPage.read(n, owner, terminal.id, 0, 2, a -> true);
            }

            TerminalPage cut() {
                n.unbind(owner, near.id);
                return page();
            }

            void repair() {
                n.bindAdjacentCable(owner, owner, near);
                n.poll(3, 2, this);
            }

            @Override
            public Reading read(Node sensor) {
                return source.read(sensor);
            }

            @Override
            public void onCableRecovery() {
                recoveries++;
            }
        }
        Line line = new Line();
        TerminalPage cached = TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 101, a -> true);
        check(
            cached.rows.get(0)
                .hasReading() && cached.rows.get(0).staleTicks == -1,
            "No age before expiry");
        TerminalQuery expired = TerminalQuery.of("3 64 0", State.STALE);
        TerminalPage stale = TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 102, a -> true, expired);
        check(stale.total == 1 && stale.rows.get(0).staleTicks == 101, "Filtered stale age");
        check(
            TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 0, a -> true).rows.get(0).staleTicks == -1,
            "Future sample has no age");
        check(
            TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 102, a -> false).rows.get(0).staleTicks == -1,
            "Invalid host hides age");
        check(
            TerminalPage.read(line.n, UUID.randomUUID(), line.terminal.id, 0, 102, a -> true) == null,
            "No stale age for visitors");
        line.n.poll(103, 2, line);
        check(
            TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 103, a -> true, expired).total == 0,
            "Recovered sensor leaves stale filter");
        line = new Line();
        TerminalPage broken = line.cut();
        TerminalPage filtered = TerminalPage.read(
            line.n,
            line.owner,
            line.terminal.id,
            0,
            2,
            a -> true,
            TerminalQuery.of("3 64 0", State.DISCONNECTED));
        check(
            filtered.total == 1 && "1 64 0".equals(filtered.rows.get(0).removedCable.coordinates()),
            "Filtered downstream host points at upstream cut");
        check(
            TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 2, a -> false).rows.get(0).removedCable == null,
            "Invalid host hides break");
        terminalDetails(filtered, stale);
        check(broken.rows.size() == 2 && broken.rows.get(0).state == State.DISCONNECTED, "Cable split on owner page");
        check(line.n.inspectSensor(UUID.randomUUID(), line.first.id, 2) == null, "No split position for a visitor");
        check(
            line.near.pos.equals(line.n.inspectSensor(line.owner, line.first.id, 2).removedCable),
            "Locate the cut upstream of the cover");
        SensorRepair upstream = line.n.sensorRepair(line.owner, line.first);
        check(
            upstream.endpoint == line.far && upstream.port == Face.WEST
                && upstream.removed == line.near
                && upstream.gap.equals(line.near.pos),
            "Find the upstream gap without replacing the intact cable");
        SensorRepair corner = line.n.sensorRepair(line.owner, line.second);
        check(
            corner.endpoint == line.far && corner.port == Face.WEST && corner.removed == line.near,
            "Follow DOWN then WEST at a junction");
        check(line.n.sensorRepair(UUID.randomUUID(), line.first) == null, "No upstream guidance for a visitor");
        Node second = line.second;
        check(line.n.nextMissingMachine(line.owner, 2, line.first.id, a -> true).sensor == second, "Next host");
        check(
            line.n.nextMissingMachine(line.owner, 2, second.id, a -> true).sensor == line.first,
            "Wrap to first host");
        check(
            line.n.nextMissingMachine(line.owner, 2, line.first.id, a -> a != second).sensor == line.first,
            "Recheck access on each step");
        check(
            line.n.nextMissingMachine(line.owner, 2, UUID.randomUUID(), a -> true).sensor == line.first,
            "Ignore a cursor from another controller");
        check(
            line.n.nextMissingMachine(UUID.randomUUID(), 2, second.id, a -> { throw new AssertionError(); }) == null,
            "A known sensor ID grants no access");
        check(
            line.n.poll(1, 2, line) == 0 && line.recoveries == 0,
            "Diagnosis cannot renew the poll budget or give credit");
        broken.recordDisconnections();
        broken.recordDisconnections();
        check(line.recoveries == 0, "Observation alone gives no credit");
        line.repair();
        line.n.poll(4, 2, line);
        check(line.recoveries == 1, "One recovery for two valid readings, no duplicate");
        check(line.n.inspectSensor(line.owner, line.first.id, 4).removedCable == null, "Clear repaired position");
        check(line.n.sensorRepair(line.owner, line.first) == null, "Clear upstream guidance after recovery");
        check(line.n.nextMissingMachine(line.owner, 4, second.id, a -> true) == null, "No cached host after repair");
        check(
            TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 4, a -> true).rows.get(0).removedCable == null,
            "Clear repaired terminal hint");

        line = new Line();
        broken = line.cut();
        check(TerminalPage.read(line.n, UUID.randomUUID(), line.terminal.id, 0, 2, a -> true) == null, "Private split");
        check(
            line.near.pos.equals(line.n.inspectSensor(line.owner, line.second.id, 2).removedCable),
            "Tool inspection on another branch does not grant quest credit");
        TerminalProtocol.decode(new TerminalProtocol(1, 0, broken).encode()).page.recordDisconnections();
        TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 2, a -> false)
            .recordDisconnections();
        TerminalPage.read(line.n, line.owner, line.terminal.id, 0, 2, a -> true, TerminalQuery.of("", State.IDLE))
            .recordDisconnections();
        line.repair();
        check(line.recoveries == 0, "Wire, hidden, failed verification and unsent pages cannot arm repair");
        Line direct = new Line();
        direct.n.unbind(direct.owner, direct.far.id);
        check(direct.n.sensorRepair(direct.owner, direct.first) == null, "Never traverse dirty topology on diagnosis");
        direct.n.beginTopologyTick(2);
        IndustrialNetwork.SensorStatus fault = direct.n.firstMissingMachine(direct.owner, 2, a -> true);
        SensorRepair immediate = direct.n.sensorRepair(direct.owner, fault.sensor);
        check(
            fault.sensor == direct.first && immediate.endpoint == direct.first
                && immediate.removed == direct.far
                && immediate.port == Face.WEST
                && immediate.gap.equals(direct.far.pos),
            "Immediate cable on the affected face");
        check(direct.n.sensorRepair(UUID.randomUUID(), fault.sensor) == null, "Private cable diagnosis");
        direct.n.setPowered(false);
        check(direct.n.sensorRepair(direct.owner, fault.sensor) == null, "No repair advice without power");
        direct.n.setPowered(true);
        SensorRepair resumed = direct.n.sensorRepair(direct.owner, direct.first);
        check(
            resumed.removed == null && resumed.endpoint == direct.first && resumed.gap.equals(direct.far.pos),
            "Only check for a loose cable after power loss, never infer a missing block");
        check(
            direct.n.sensorRepair(direct.owner, node(Kind.SENSOR, 3, 64, 0, Face.WEST.mask())) == null,
            "No recovery on a substituted sensor");
        check(direct.n.bindAdjacentCable(direct.owner, direct.owner, direct.far), "Rebind after diagnosis");
        direct.n.poll(3, 2, direct);
        check(
            direct.recoveries == 0 && direct.n.firstMissingMachine(direct.owner, 3, a -> true) == null,
            "Tool inspection cannot arm a quest recovery");
        line.cut();
        broken.recordDisconnections();
        line.n.bindAdjacentCable(line.owner, line.owner, line.near);
        line.n.poll(4, 2, line);
        check(line.recoveries == 0, "Old page cannot arm a later break");

        line = new Line();
        line.cut();
        TerminalPage
            .read(line.n, line.owner, line.terminal.id, 0, 2, a -> true, TerminalQuery.of("3 64 0", State.DISCONNECTED))
            .recordDisconnections();
        Node target = line.first;
        line.source = sensor -> sensor == target ? null : new Reading(false, 0, 128);
        line.repair();
        check(line.recoveries == 0, "Only the displayed sensor can recover");
        line.source = sensor -> { throw new IllegalStateException("failed poll"); };
        line.n.poll(4, 2, line);
        check(line.recoveries == 0, "Error is not recovery");
        line.source = sensor -> new Reading(true, 1, 128);
        line.n.poll(5, 2, line);
        check(line.recoveries == 1, "Fresh ACTIVE reading after failure");

        line = new Line();
        line.n.setLoaded(line.near.id, false);
        broken = line.page();
        check(broken.rows.get(0).state == State.DISCONNECTED, "Unloaded transit chunk can also show DISCONNECTED");
        check(line.n.inspectSensor(line.owner, line.first.id, 2).removedCable == null, "Unload gives no cable hint");
        check(broken.rows.get(0).removedCable == null, "Unloaded conductor has no repair coordinates");
        broken.recordDisconnections();
        line.n.setLoaded(line.near.id, true);
        line.n.poll(3, 2, line);
        check(line.recoveries == 0, "Reload is not cable repair");

        line = new Line();
        line.n.setPowered(false);
        line.page()
            .recordDisconnections();
        line.cut()
            .recordDisconnections();
        line.n.setPowered(true);
        line.repair();
        check(line.recoveries == 0, "No unpowered evidence");

        line = new Line();
        line.cut()
            .recordDisconnections();
        line.n.setPowered(false);
        line.n.setPowered(true);
        check(line.n.sensorRepair(line.owner, line.first) == null, "No upstream guess after power loss");
        line.repair();
        check(line.recoveries == 0, "Loss of power interrupts observation");

        line = new Line();
        line.cut()
            .recordDisconnections();
        line.n.setLoaded(line.first.id, false);
        check(line.n.inspectSensor(line.owner, line.first.id, 2) == null, "No hint for unloaded cover");
        line.page()
            .recordDisconnections();
        line.n.setLoaded(line.first.id, true);
        line.n.unbind(line.owner, line.second.id);
        line.n.bind(line.owner, new Node(line.second.id, Kind.SENSOR, line.second.pos, line.second.faces));
        line.n.setLoaded(line.second.id, true);
        line.repair();
        check(line.recoveries == 0, "Unload and replaced sensor cannot inherit observations");

        line = new Line();
        for (int x = 0; x <= 2; x++) {
            Node bypass = node(Kind.CABLE, x, 63, 0, 63);
            line.n.bind(line.owner, bypass);
            line.n.setLoaded(bypass.id, true);
        }
        line.n.beginTopologyTick(2);
        broken = line.cut();
        check(broken.rows.get(0).state == State.WAITING, "Removing a redundant cable leaves a live route");
        check(line.n.inspectSensor(line.owner, line.first.id, 2).removedCable == null, "No hint with a bypass");
        check(line.n.sensorRepair(line.owner, line.first) == null, "An alternate path still feeds the host");
        broken.recordDisconnections();
        line.repair();
        check(line.recoveries == 0, "Bypass is not a repair");

        line = new Line();
        Node spur = node(Kind.CABLE, 0, 65, 0, 63);
        check(line.n.bindAdjacentCable(line.owner, line.owner, spur) && line.n.connected(spur.id), "Live side branch");
        line.n.unbind(line.owner, spur.id);
        line.n.unbind(line.owner, line.near.id);
        check(line.page().rows.get(0).state == State.DISCONNECTED, "Two removals before traversal");
        check(line.page().rows.get(0).removedCable == null, "Ambiguous split on terminal");
        check(line.n.sensorRepair(line.owner, line.first) == null, "Ambiguous cut has no repair route");
        check(
            line.n.inspectSensor(line.owner, line.first.id, 2).removedCable == null,
            "An ambiguous cut must not point to the unrelated side branch");

        line = new Line();
        line.n.unbind(line.owner, line.far.id);
        line.n.unbind(line.owner, line.near.id);
        check(line.n.sensorRepair(line.owner, line.first) == null, "No loose cable probe during traversal");
        line.n.beginTopologyTick(2);
        SensorRepair probe = line.n.sensorRepair(line.owner, line.first);
        check(
            probe != null && probe.removed == null
                && probe.endpoint == line.first
                && probe.port == Face.WEST
                && probe.gap.equals(line.far.pos),
            "After two cuts inspect only the vacant port at the cover");
        check(
            line.n.inspectSensor(line.owner, line.first.id, 2).removedCable == null
                && line.page().rows.get(0).removedCable == null
                && line.recoveries == 0,
            "The probe is neither a recorded cut nor a recovery");

        line = new Line();
        line.n.setLoaded(line.far.id, false);
        line.n.beginTopologyTick(2);
        line.cut()
            .recordDisconnections();
        line.n.setLoaded(line.far.id, true);
        line.repair();
        check(line.recoveries == 0, "Already disconnected sensors cannot inherit an unrelated break");

        line = new Line();
        line.cut()
            .recordDisconnections();
        line.n.bindAdjacentCable(line.owner, line.owner, line.near);
        line.n.poll(2, 2, line);
        check(line.recoveries == 0, "Require a reading later than the owner page");
        line.n.poll(3, 2, line);
        check(line.recoveries == 1, "A later polling tick confirms recovery");

        Line changing = new Line();
        changing.cut()
            .recordDisconnections();
        changing.source = sensor -> {
            if (sensor == changing.second) changing.n.setLoaded(changing.far.id, false);
            return new Reading(false, 32, 128);
        };
        changing.repair();
        check(changing.recoveries == 0, "Invalidated batch cannot credit repair");
    }

    private static void distinctMachines() {
        UUID owner = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.setLoaded(root.id, true);
        Node[] cables = new Node[9];
        Node[] hosts = new Node[8];
        cables[0] = node(Kind.CABLE, 0, 65, 0, 63);
        for (int i = 1; i <= 8; i++) {
            cables[i] = node(Kind.CABLE, i, 64, 0, 63);
            hosts[i - 1] = node(Kind.SENSOR, i, 65, 0, Face.DOWN.mask());
        }
        for (Node cable : cables) {
            n.bind(owner, cable);
            n.setLoaded(cable.id, true);
        }
        for (int i = 0; i < 7; i++) {
            n.bind(owner, hosts[i]);
            n.setLoaded(hosts[i].id, true);
        }
        Node duplicate = node(Kind.SENSOR, 1, 65, 0, Face.WEST.mask());
        n.bind(owner, duplicate);
        n.setLoaded(duplicate.id, true);
        n.beginTopologyTick(1);
        n.setPowered(true);
        IndustrialNetwork.TelemetryPort read = a -> new Reading(a == hosts[7], 12, 128);
        for (int tick = 1; tick <= 4; tick++) check(n.poll(tick, 8, read) == 2, "Expansion respects polling budget");
        check(
            !n.hasReportingMachines(owner, 4, 8, a -> { throw new AssertionError(); }),
            "Two faces on one host cannot supply the eighth position");
        check(n.hasReportingMachines(owner, 4, 7, a -> true), "Seven simultaneous hosts");
        check(n.reportingMachines(owner, 4, 8, a -> true) == 7, "Eight covers on seven machines");
        check(n.reportingMachines(owner, 4, 0, a -> { throw new AssertionError(); }) == 0, "Invalid target");
        check(n.bindAdjacentSensor(owner, owner, hosts[7]), "Eighth machine binding");
        check(n.reportingMachines(owner, 4, 8, a -> { throw new AssertionError(); }) == 0, "No dirty traversal");
        check(n.firstMissingMachine(owner, 4, a -> { throw new AssertionError(); }) == null, "No dirty diagnosis");
        for (int tick = 5; tick <= 8; tick++) {
            n.beginTopologyTick(tick);
            n.poll(tick, 2, read);
            check(!n.hasReportingMachines(owner, tick, 8, a -> true), "An unsampled declaration cannot count");
            check(n.firstMissingMachine(owner, tick, a -> { throw new AssertionError(); }) == null, "Still sampling");
        }
        n.poll(9, 2, read);
        Set<Pos> checked = new HashSet<>();
        check(
            n.hasReportingMachines(owner, 9, 8, a -> checked.add(a.pos)) && checked.size() == 8,
            "Eight live hosts, one identity check per valid position");
        check(n.hasReportingMachines(owner, 9, 8, a -> a != hosts[0]), "Second valid face can represent its host");
        check(n.reportingMachines(owner, 9, 8, a -> a != hosts[0]) == 8, "Alternate face still reports");
        check(n.reportingMachines(owner, 9, 8, a -> a != hosts[1]) == 7, "Skip a replaced single-face machine");
        checked.clear();
        check(n.reportingMachines(owner, 9, 3, a -> checked.add(a.pos)) == 3 && checked.size() == 3, "Stop at target");
        check(n.reportingMachines(owner, 9, 8, a -> {
            if (a == hosts[7]) throw new IllegalStateException("missing host");
            return true;
        }) == 7, "An unavailable host cannot hide the other seven");
        check(n.reportingMachines(UUID.randomUUID(), 9, 8, a -> { throw new AssertionError(); }) == 0, "Private count");
        check(n.reportingMachines(owner, 0, 8, a -> { throw new AssertionError(); }) == 0, "No future progress");
        check(n.reportingMachines(owner, 110, 8, a -> { throw new AssertionError(); }) == 0, "No stale progress");
        check(
            n.firstMissingMachine(UUID.randomUUID(), 110, a -> { throw new AssertionError(); }) == null,
            "No visitor diagnosis");
        check(
            n.firstMissingMachine(owner, 110, a -> a != duplicate).sensor == hosts[1],
            "Skip the whole stale host when one sibling fails verification");
        check(n.firstMissingMachine(owner, 110, a -> true).state == State.STALE, "Expired host");
        check(
            n.nextMissingMachine(owner, 110, duplicate.id, a -> true).sensor == hosts[1],
            "Advance past both stale faces at the same position");
        check(!n.hasReportingMachines(owner, 9, 8, a -> a != hosts[1]), "Changed host invalidates a cached reading");
        check(!n.hasReportingMachines(owner, 9, 8, a -> {
            if (a == hosts[7]) throw new IllegalStateException("missing host");
            return true;
        }), "Failed identity check cannot grant credit");
        check(!n.hasReportingMachines(UUID.randomUUID(), 9, 8, a -> { throw new AssertionError(); }), "Foreign owner");
        check(!n.hasReportingMachines(owner, 0, 8, a -> true), "Future samples");
        check(!n.hasReportingMachines(owner, 110, 8, a -> true), "Stale samples");
        check(n.poll(9, 2, read) == 0, "Counting cannot refresh or reset polling slots");

        for (int tick = 10; tick <= 14; tick++)
            n.poll(tick, 2, a -> a == hosts[0] || a == hosts[7] ? null : read.read(a));
        check(!n.hasReportingMachines(owner, 14, 8, a -> true), "A failed sensor replaces its previous reading");
        check(n.reportingMachines(owner, 14, 8, a -> true) == 7, "No stale success after failed read");
        IndustrialNetwork.SensorStatus missing = n.firstMissingMachine(owner, 14, a -> {
            check(a == hosts[7], "Never probe an alternate face of a reporting host");
            return true;
        });
        check(
            missing.sensor == hosts[7] && missing.state == State.UNAVAILABLE && missing.reading == null,
            "Find the actual missing machine without stale EU");
        check(
            n.firstMissingMachine(owner, 14, a -> { throw new IllegalStateException(); }) == null,
            "No address on identity failure");
        for (int tick = 15; tick <= 19; tick++) n.poll(tick, 2, read);
        check(n.hasReportingMachines(owner, 19, 8, a -> true), "Fresh readings after recovery");
        n.setPowered(false);
        check(!n.hasReportingMachines(owner, 19, 8, a -> true), "No unpowered expansion");
        check(n.reportingMachines(owner, 19, 8, a -> { throw new AssertionError(); }) == 0, "No unpowered progress");
        check(n.firstMissingMachine(owner, 19, a -> { throw new AssertionError(); }) == null, "No power");
        n.setPowered(true);
        check(!n.hasReportingMachines(owner, 20, 8, a -> true), "Power cycle cannot retain success");
        n.setLoaded(cables[8].id, false);
        for (int tick = 21; tick <= 25; tick++) {
            n.beginTopologyTick(tick);
            n.poll(tick, 2, read);
        }
        check(!n.hasReportingMachines(owner, 25, 8, a -> true), "Split excludes disconnected hosts");
        check(n.reportingMachines(owner, 25, 8, a -> true) == 7, "Ignore isolated eighth host");
        missing = n.firstMissingMachine(owner, 25, a -> true);
        check(
            missing.sensor == hosts[7] && missing.state == State.DISCONNECTED
                && n.sensorRepair(owner, missing.sensor) == null,
            "Unloading is not a confirmed cable removal");
        n.setLoaded(cables[8].id, true);
        for (int tick = 26; tick <= 30; tick++) {
            n.beginTopologyTick(tick);
            n.poll(tick, 2, read);
        }
        check(n.hasReportingMachines(owner, 30, 8, a -> true), "Rejoined branch has fresh data");
        check(n.firstMissingMachine(owner, 30, a -> { throw new AssertionError(); }) == null, "Clear on recovery");
        check(!n.hasReportingMachines(owner, 30, 8, a -> {
            n.setLoaded(hosts[0].id, false);
            return true;
        }), "Unload during identity checks discards the count");
    }

    private static void scheduler() {
        IndustrialNetwork[] networks = new IndustrialNetwork[97];
        for (int i = 0; i < networks.length; ++i) networks[i] = poweredPair(i);
        TelemetryScheduler scheduler = new TelemetryScheduler();
        Set<UUID> seen = new HashSet<>();
        for (int i = 0; i < 4; ++i) {
            scheduler.beginTick();
            for (IndustrialNetwork network : networks) {
                scheduler.submit(network, node -> { throw new AssertionError("duplicate submission"); });
                scheduler.submit(network, node -> {
                    seen.add(node.id);
                    return null;
                });
            }
            check(scheduler.finishTick() == 64 && scheduler.finishTick() == 0, "One global budget");
        }
        check(seen.size() == 194, "Every sensor served despite constant submission order");
        scheduler.beginTick();
        check(scheduler.finishTick() == 0, "No current tick submission, no reads");
        scheduler.beginTick();
        scheduler.submit(networks[0], node -> { throw new AssertionError("unloaded controller"); });
        scheduler.cancel(networks[0]);
        check(scheduler.finishTick() == 0, "Cancellation");
        scheduler.beginTick();
        scheduler.submit(networks[1], node -> { throw new AssertionError("server stopped"); });
        scheduler.clear();
        check(scheduler.finishTick() == 0, "Server stop");
    }

    private static void controllerLookup() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork first = registry.activate(owner, root);
        Node gap = node(Kind.CABLE, 1, 64, 0, 63);
        NetworkRegistry.RouteAccess allow = (network, source, side, conductor) -> true;
        check(
            first.readyController(owner) == null && registry.controllerFor(owner, gap, allow) == null,
            "Lookup cannot start a pending traversal");
        first.beginTopologyTick(1);
        check(
            first.readyController(owner) == root && first.readyController(visitor) == null,
            "Only owner may inspect controller options");
        check(
            root.pos.equals(registry.controllerFor(owner, gap, allow))
                && registry.controllerFor(visitor, gap, allow) == null
                && registry.available(gap)
                && edits[0] == 1,
            "Private direct lookup reserves nothing");
        check(
            registry.controllerFor(owner, node(Kind.CABLE, 1, 64, 1, 63), allow) == null
                && registry.controllerFor(owner, node(Kind.CABLE, 1, 64, 0, Face.EAST.mask()), allow) == null,
            "Dimension and source ports");
        Node a = node(Kind.CABLE, 0, 65, 0, 63), b = node(Kind.CABLE, 1, 65, 0, 63);
        check(
            first.bindAdjacentCable(owner, owner, a) && first.bindAdjacentCable(owner, owner, b)
                && first.topologyReady(),
            "Second path to the same root");
        check(
            root.pos.equals(registry.controllerFor(owner, gap, allow)) && root.pos.equals(
                registry.controllerFor(owner, gap, (n, source, side, feed) -> side == Face.WEST && feed == root)),
            "Deduplicate accessible paths and skip denied contacts");
        Node other = node(Kind.CONTROLLER, 2, 64, 0, 63);
        IndustrialNetwork second = registry.activate(owner, other);
        second.beginTopologyTick(1);
        check(
            registry.controllerFor(owner, gap, allow) == null && registry.available(gap),
            "Two eligible controllers must not choose by iteration order");
        check(
            other.pos.equals(registry.controllerFor(owner, gap, (n, source, side, feed) -> n == second)),
            "Only the authorized network is a choice");
        second.deactivate();
        check(root.pos.equals(registry.controllerFor(owner, gap, allow)), "Ignore cold controller");
        Node sensor = node(Kind.SENSOR, 1, 64, 0, Face.UP.mask());
        check(root.pos.equals(registry.controllerFor(owner, sensor, allow)), "Sensor follows only the installed face");
        first.setLoaded(a.id, false);
        check(
            first.topologyReady() && registry.controllerFor(owner, sensor, allow) == null,
            "A split cable cannot point to its controller");
        Node terminal = node(Kind.TERMINAL, 1, 64, 0, 63);
        check(root.pos.equals(registry.controllerFor(owner, terminal, allow)), "Free terminal slot");
        for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++)
            first.bind(owner, node(Kind.TERMINAL, 10 + i, 64, 0, 63));
        check(
            first.topologyReady() && registry.controllerFor(owner, terminal, allow) == null
                && root.pos.equals(registry.controllerFor(owner, gap, allow)),
            "Offline reservations count by type");
        second.bind(owner, new Node(gap.id, Kind.CABLE, new Pos(0, 25, 64, 0), 63));
        check(registry.controllerFor(owner, gap, allow) == null, "Foreign offline identity");
        second.bind(owner, node(Kind.CABLE, 1, 64, 0, 63));
        check(
            registry.controllerFor(owner, node(Kind.CABLE, 1, 64, 0, 63), allow) == null,
            "Reserved position cannot borrow a nearby controller");
    }

    private static void switchController() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        IndustrialNetwork selected = registry.activate(owner, node(Kind.CONTROLLER, 12, 64, 0, 63));
        IndustrialNetwork left = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        IndustrialNetwork right = registry.activate(owner, node(Kind.CONTROLLER, 2, 64, 0, 63));
        for (IndustrialNetwork network : registry.networks()) network.beginTopologyTick(1);
        Node terminal = node(Kind.TERMINAL, 1, 64, 0, 63);
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        NetworkRegistry.RouteAccess allow = (n, source, side, feed) -> true;
        check(
            selected.bindEndpoint(owner, owner, terminal) == BindResult.NO_PATH
                && registry.controllerFor(owner, terminal, allow) == null,
            "Do not pick between two live networks after a failed terminal bind");
        for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++) right.bind(owner, node(Kind.TERMINAL, i, 80, 0, 63));
        check(
            right.topologyReady() && left.controllerPosition()
                .equals(registry.controllerFor(owner, terminal, allow))
                && registry.controllerFor(owner, terminal, (n, source, side, feed) -> side != Face.WEST) == null,
            "A full network cannot take over when the only free join is protected");
        Node upper = node(Kind.TERMINAL, 1, 65, 0, Face.DOWN.mask());
        Node lower = node(Kind.CABLE, 1, 63, 0, Face.UP.mask());
        left.bind(owner, upper);
        right.bind(owner, lower);
        left.setLoaded(upper.id, true);
        right.setLoaded(lower.id, true);
        NetworkRegistry.RouteAccess repair = (n, source, side, feed) -> n
            .reconnects(owner, source, side, (output, target) -> true);
        check(
            left.topologyReady() && right.topologyReady()
                && selected.bindEndpoint(owner, owner, cable) == BindResult.NO_PATH
                && registry.controllerFor(owner, cable, repair) == null,
            "Two possible repairs are ambiguous");
        right.setLoaded(lower.id, false);
        int before = edits[0];
        check(
            right.topologyReady() && left.controllerPosition()
                .equals(registry.controllerFor(owner, cable, repair))
                && registry.available(cable)
                && edits[0] == before
                && !left.connected(upper.id),
            "Only a loaded branch can qualify, preview changes nothing");
        check(
            left.bindAdjacentCable(owner, owner, cable) && left.connected(upper.id)
                && !right.connected(lower.id)
                && selected.freeSlots(owner).cables == 256,
            "Manual repair affects only the chosen controller");
    }

    private static void fullCableRepair() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        IndustrialNetwork selected = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        IndustrialNetwork next = registry.activate(owner, node(Kind.CONTROLLER, 2, 64, 0, 63));
        IndustrialNetwork third = registry.activate(owner, node(Kind.CONTROLLER, 1, 65, 0, 63));
        Node gap = node(Kind.CABLE, 1, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, 1, 63, 0, Face.UP.mask());
        Node split = new Node(UUID.randomUUID(), Kind.SENSOR, new Pos(0, 1, 64, 1), Face.NORTH.mask());
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT; i++) selected.bind(owner, node(Kind.CABLE, i, 82, 0, 63));
        java.util.List<Node> reserved = selected.boundNodes();
        NetworkRegistry.RouteAccess repair = (n, source, side, feed) -> n != selected
            && n.reconnects(owner, source, side, (output, target) -> true);
        for (IndustrialNetwork network : registry.networks()) network.beginTopologyTick(1);
        check(
            selected.bindEndpoint(owner, owner, gap) == BindResult.FULL
                && selected.isolatedAtLimit(owner, Kind.CABLE, t -> true) == null
                && registry.controllerFor(owner, gap, repair) == null,
            "A full selection and two ordinary extensions do not imply a repair");
        next.bind(owner, terminal);
        third.bind(owner, split);
        next.setLoaded(terminal.id, true);
        third.setLoaded(split.id, true);
        check(
            next.topologyReady() && third.topologyReady() && registry.controllerFor(owner, gap, repair) == null,
            "Competing live repairs hide both controllers");
        third.setLoaded(split.id, false);
        int before = edits[0];
        check(
            third.topologyReady() && next.controllerPosition()
                .equals(registry.controllerFor(owner, gap, repair))
                && registry.controllerFor(UUID.randomUUID(), gap, repair) == null
                && edits[0] == before
                && registry.available(gap)
                && !next.connected(terminal.id),
            "Only one authorized live repair, still unbound");
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT; i++) {
            Node occupied = node(Kind.CABLE, i, 83, 0, 63);
            next.bind(owner, occupied);
            next.setLoaded(occupied.id, true);
        }
        check(
            next.topologyReady() && next.confirmedSplit(owner, terminal)
                && registry.controllerFor(owner, gap, repair) == null
                && reserved.equals(selected.boundNodes()),
            "A second full MK I cannot take the repair");
    }

    private static void fullControllerAlternatives() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        IndustrialNetwork selected = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        IndustrialNetwork next = registry.activate(owner, node(Kind.CONTROLLER, 2, 64, 0, 63));
        Node terminal = node(Kind.TERMINAL, 1, 64, 0, 63);
        Node cover = node(Kind.SENSOR, 2, 65, 0, Face.DOWN.mask());
        for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++)
            selected.bind(owner, node(Kind.TERMINAL, i, 70, 0, 63));
        for (int i = 0; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            selected.bind(owner, node(Kind.SENSOR, i, 72, 0, Face.DOWN.mask()));
        int before = edits[0];
        check(
            selected.bindEndpoint(owner, owner, terminal) == BindResult.FULL
                && selected.bindSensor(owner, owner, cover) == BindResult.FULL
                && selected.readyController(owner) == null,
            "Capacity refusal alone does not prove a finished traversal");
        selected.beginTopologyTick(1);
        next.beginTopologyTick(1);
        NetworkRegistry.RouteAccess allow = (network, source, side, feed) -> network != selected;
        for (Node endpoint : new Node[] { terminal, cover }) {
            check(
                selected.isolatedAtLimit(owner, endpoint.kind, n -> true) == null && next.controllerPosition()
                    .equals(registry.controllerFor(owner, endpoint, allow))
                    && registry.controllerFor(UUID.randomUUID(), endpoint, allow) == null
                    && registry.available(endpoint)
                    && edits[0] == before,
                "Only the owner sees the available controller");
        }
        check(
            next.bindAdjacentTerminal(owner, owner, terminal) && next.bindAdjacentSensor(owner, owner, cover)
                && selected.bindEndpoint(owner, owner, terminal) == BindResult.REJECTED
                && selected.bindSensor(owner, owner, cover) == BindResult.REJECTED
                && selected.freeSlots(owner).terminals == 0
                && selected.freeSlots(owner).unloadedSensors == 32
                && edits[0] == before + 2,
            "Foreign reservations take precedence over FULL after manual binding");
    }

    private static void endpointRoutes() {
        UUID owner = UUID.randomUUID();
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork network = registry.activate(owner, root);
        Node via = node(Kind.CABLE, 1, 64, 0, 63);
        Node cover = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        NetworkRegistry.RouteAccess allow = (n, source, side, feed) -> true;
        network.beginTopologyTick(1);
        Node open = node(Kind.TERMINAL, 2, 64, 0, 63);
        Node east = node(Kind.CONTROLLER, 3, 64, 0, 63);
        Node above = node(Kind.CONTROLLER, 2, 65, 0, 63);
        registry.activate(owner, east)
            .beginTopologyTick(1);
        NetworkRegistry.Route direct = registry.routeFor(owner, open, via, allow);
        NetworkRegistry.Route indirect = registry.routeFor(owner, cover, via, allow);
        check(
            direct != null && east.pos.equals(direct.controller) && direct.cable == null,
            "Direct terminal route wins over a possible cable");
        check(
            indirect != null && root.pos.equals(indirect.controller) && via.pos.equals(indirect.cable),
            "Cover route includes only the cable on its installed face");
        registry.activate(owner, above)
            .beginTopologyTick(1);
        check(registry.routeFor(owner, open, via, allow) == null, "Two direct choices suppress the indirect route");
        registry.remove(owner, above);
        registry.remove(owner, east);
        NetworkRegistry.Route bridge = registry.routeFor(owner, open, via, allow);
        check(
            bridge != null && root.pos.equals(bridge.controller) && via.pos.equals(bridge.cable),
            "Terminal route names the controller and the unbound cable");
        network.bind(owner, new Node(via.id, Kind.CABLE, new Pos(0, 9, 65, 1), 63));
        check(
            registry.routeFor(owner, open, via, allow) == null && registry.routeFor(owner, cover, via, allow) == null,
            "Offline reservation on the cable identity blocks both previews");
        network.unbind(owner, via.id);
        check(registry.routeFor(owner, open, via, allow) == null, "Wait for traversal after removing a reservation");
        network.beginTopologyTick(2);
        check(registry.routeFor(owner, open, via, allow) != null, "Route returns after traversal");
    }

    private static void twoCableLookup() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork network = registry.activate(owner, root);
        Node first = node(Kind.CABLE, 1, 64, 0, 63);
        Node last = node(Kind.CABLE, 2, 64, 0, 63);
        Node end = node(Kind.TERMINAL, 3, 64, 0, 63);
        Node cover = node(Kind.SENSOR, 3, 64, 0, Face.WEST.mask());
        NetworkRegistry.RouteAccess allow = (n, source, side, feed) -> true;
        check(registry.routeFor(owner, end, last, () -> first, allow) == null, "Pending controller");
        network.beginTopologyTick(1);
        int before = edits[0];
        for (Node target : new Node[] { end, cover }) {
            NetworkRegistry.Route route = registry.routeFor(
                owner,
                target,
                last,
                () -> first,
                (n, source, side, feed) -> source == first && side == Face.WEST && feed == root);
            check(
                route != null && root.pos.equals(route.controller)
                    && first.pos.equals(route.upstream)
                    && last.pos.equals(route.cable),
                "Initial lookup names the MK I and both cable positions");
            check(
                registry.routeFor(owner, target, last, allow) == null
                    && registry.routeFor(UUID.randomUUID(), target, last, () -> first, allow) == null
                    && registry.routeFor(owner, target, last, () -> first, (n, source, side, feed) -> false) == null,
                "No implicit extension, visitor or protected feed");
            check(
                registry.routeFor(owner, target, last, () -> new Node(target.id, Kind.CABLE, first.pos, 63), allow)
                    == null
                    && registry.routeFor(owner, target, last, () -> new Node(last.id, Kind.CABLE, first.pos, 63), allow)
                        == null
                    && registry.routeFor(owner, target, last, () -> node(Kind.CABLE, 1, 64, 0, Face.WEST.mask()), allow)
                        == null
                    && registry
                        .routeFor(owner, target, node(Kind.CABLE, 2, 64, 0, Face.EAST.mask()), () -> first, allow)
                        == null,
                "Distinct identities and both middle ports required");
        }
        check(
            edits[0] == before && registry.available(first)
                && registry.available(last)
                && registry.available(end)
                && network.topologyReady(),
            "Preview left all reservations untouched");
        Node other = node(Kind.CONTROLLER, 1, 65, 0, 63);
        registry.activate(owner, other)
            .beginTopologyTick(1);
        check(registry.routeFor(owner, end, last, () -> first, allow) == null, "Two controllers on first cable");
        registry.remove(owner, other);
        Node above = node(Kind.CONTROLLER, 2, 65, 0, 63);
        Node below = node(Kind.CONTROLLER, 2, 63, 0, 63);
        registry.activate(owner, above)
            .beginTopologyTick(1);
        java.util.function.Supplier<Node> unexpected = () -> { throw new AssertionError("Unnecessary second lookup"); };
        NetworkRegistry.Route shortRoute = registry.routeFor(owner, end, last, unexpected, allow);
        check(
            shortRoute != null && above.pos.equals(shortRoute.controller)
                && shortRoute.upstream == null
                && last.pos.equals(shortRoute.cable),
            "One cable takes priority");
        registry.activate(owner, below)
            .beginTopologyTick(1);
        check(registry.routeFor(owner, end, last, unexpected, allow) == null, "Ambiguous short route ends search");
        registry.remove(owner, above);
        registry.remove(owner, below);
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT - 2; i++)
            network.bind(owner, node(Kind.CABLE, i, 100, 0, 63));
        network.beginTopologyTick(2);
        check(registry.routeFor(owner, end, last, () -> first, allow) != null, "Exactly two cable slots");
        Node reserved = node(Kind.CABLE, 0, 102, 0, 63);
        network.bind(owner, reserved);
        network.beginTopologyTick(3);
        check(registry.routeFor(owner, end, last, () -> first, allow) == null, "One cable slot is insufficient");
        network.unbind(owner, reserved.id);
        network.beginTopologyTick(4);
        check(network.bindAdjacentCable(owner, owner, first), "Bind first cable");
        network.beginTopologyTick(5);
        NetworkRegistry.Route remaining = registry.routeFor(owner, end, last, unexpected, allow);
        check(
            remaining != null && remaining.upstream == null
                && last.pos.equals(remaining.cable)
                && network.bindAdjacentCable(owner, owner, last),
            "One bind left");
        network.beginTopologyTick(6);
        NetworkRegistry.Route direct = registry.routeFor(owner, end, last, unexpected, allow);
        check(
            direct != null && direct.cable == null
                && direct.upstream == null
                && network.bindAdjacentTerminal(owner, owner, end),
            "Direct endpoint with all cable slots used");
        network.beginTopologyTick(7);
        check(
            network.connected(end.id) && network.freeSlots(owner).cables == 0,
            "Terminal reached after the two binds");
    }

    private static void terminalLookup() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork network = registry.activate(owner, root);
        Node via = node(Kind.CABLE, 1, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, 2, 64, 0, Face.WEST.mask());
        Node cover = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        NetworkRegistry.RouteAccess allow = (n, source, side, feed) -> true;
        check(registry.controllerFor(owner, terminal, via, allow) == null, "Pending network");
        network.beginTopologyTick(1);
        check(
            root.pos.equals(
                registry.controllerFor(
                    owner,
                    terminal,
                    via,
                    (n, source, side, feed) -> source == via && side == Face.WEST && feed == root))
                && registry.available(via)
                && registry.available(terminal)
                && edits[0] == 1,
            "New terminal can locate a controller through a cable without binding");
        check(
            root.pos.equals(registry.controllerFor(owner, cover, via, allow))
                && registry.controllerFor(owner, node(Kind.SENSOR, 2, 64, 0, Face.EAST.mask()), via, allow) == null
                && registry.controllerFor(owner, cover, node(Kind.CABLE, 1, 64, 0, Face.WEST.mask()), allow) == null
                && registry.controllerFor(owner, cover, via, (n, source, side, feed) -> false) == null
                && registry.controllerFor(UUID.randomUUID(), cover, via, allow) == null
                && registry.available(cover)
                && registry.available(via)
                && edits[0] == 1,
            "Lookup follows only the editable cover port");
        check(
            registry.controllerFor(UUID.randomUUID(), terminal, via, allow) == null
                && registry.controllerFor(owner, terminal, via, (n, source, side, feed) -> false) == null,
            "Owner and live access required");
        check(
            registry.controllerFor(owner, terminal, node(Kind.CABLE, 1, 64, 0, Face.WEST.mask()), allow) == null
                && registry.controllerFor(owner, node(Kind.TERMINAL, 2, 64, 0, Face.EAST.mask()), via, allow) == null
                && registry.controllerFor(owner, new Node(terminal.id, Kind.CABLE, terminal.pos, 63), via, allow)
                    == null,
            "Both ends need reciprocal ports and a terminal");
        check(
            registry.controllerFor(owner, terminal, new Node(terminal.id, Kind.CABLE, via.pos, 63), allow) == null
                && registry.controllerFor(owner, node(Kind.TERMINAL, 3, 64, 0, 63), via, allow) == null,
            "No duplicate identity or distant bridge");
        Node other = node(Kind.CONTROLLER, 1, 65, 0, 63);
        registry.activate(owner, other)
            .beginTopologyTick(1);
        check(registry.controllerFor(owner, terminal, via, allow) == null, "Two choices behind cable");
        check(registry.controllerFor(owner, cover, via, allow) == null, "Never choose between two roots for a cover");
        registry.remove(owner, other);
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT; i++)
            network.bind(owner, node(Kind.CABLE, 10 + i, 70, 0, 63));
        check(
            network.topologyReady() && registry.controllerFor(owner, terminal, via, allow) == null,
            "Offline cables reserve capacity");
        check(registry.controllerFor(owner, cover, via, allow) == null, "Cover needs a cable slot");
        for (Node member : network.boundNodes()) if (member.kind == Kind.CABLE) network.unbind(owner, member.id);
        for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++)
            network.bind(owner, node(Kind.TERMINAL, 10 + i, 64, 0, 63));
        check(
            network.topologyReady() && registry.controllerFor(owner, terminal, via, allow) == null
                && root.pos.equals(registry.controllerFor(owner, via, allow)),
            "Offline terminals reserve capacity");
        check(root.pos.equals(registry.controllerFor(owner, cover, via, allow)), "Cover needs no terminal slot");
        for (int i = 0; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            network.bind(owner, node(Kind.SENSOR, i, 78, 0, Face.DOWN.mask()));
        check(
            network.topologyReady() && registry.controllerFor(owner, cover, via, allow) == null
                && root.pos.equals(registry.controllerFor(owner, via, allow)),
            "Sensor reservations count behind a cable");
        check(
            network.bindAdjacentCable(owner, owner, via) && network.topologyReady()
                && registry.controllerFor(owner, cover, allow) == null,
            "Full controller cannot accept a new cover even on a live cable");
        for (Node member : network.boundNodes()) {
            if (member.kind == Kind.SENSOR) {
                network.unbind(owner, member.id);
                break;
            }
        }
        int before = edits[0];
        check(
            network.topologyReady()
                && root.pos.equals(
                    registry.controllerFor(
                        owner,
                        cover,
                        (n, source, side, feed) -> n == network && source == cover && side == Face.WEST && feed == via))
                && registry.controllerFor(owner, cover, (n, source, side, feed) -> false) == null
                && registry.available(cover)
                && edits[0] == before,
            "A live feed with one slot requires access and does not claim the cover");
        network.setLoaded(via.id, false);
        check(
            network.topologyReady() && registry.controllerFor(owner, cover, allow) == null,
            "Offline feed cannot recommend a controller");
    }

    private static void missingSlotRecovery() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        int[] writes = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> writes[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(owner, root);
        Node[] terminals = new Node[IndustrialNetwork.TERMINAL_LIMIT];
        for (int i = 0; i < terminals.length; i++) {
            terminals[i] = node(Kind.TERMINAL, 10 + i, 64, 0, 63);
            n.bind(owner, terminals[i]);
        }
        n.beginTopologyTick(1);
        Node placed = node(Kind.TERMINAL, 1, 64, 0, 63);
        Node old = terminals[0];
        int before = writes[0];
        check(n.bindEndpoint(owner, owner, placed) == BindResult.FULL, "Missing blocks reserve slots");
        check(
            n.offlineAtLimit(owner, Kind.TERMINAL, candidate -> candidate == old) == old
                && n.offlineAtLimit(visitor, Kind.TERMINAL, candidate -> true) == null,
            "Only owner can locate a candidate");
        check(
            n.offlineMember(owner, old.pos, Face.DOWN) == old && n.offlineMember(visitor, old.pos, Face.DOWN) == null
                && n.offlineMember(owner, root.pos, Face.UP) == null
                && n.offlineMember(owner, new Pos(1, 10, 64, 0), Face.DOWN) == null,
            "Exact site and owner");
        n.setLoaded(old.id, true);
        check(!n.releaseOfflineMember(owner, Face.DOWN, old), "A rejoined member wins");
        n.setLoaded(old.id, false);
        n.setLoaded(root.id, false);
        check(!n.releaseOfflineMember(owner, Face.DOWN, old), "No offline controller");
        n.setLoaded(root.id, true);
        check(!n.releaseOfflineMember(visitor, Face.DOWN, old) && writes[0] == before, "No mutations during preview");
        check(
            n.releaseOfflineMember(owner, Face.DOWN, old) && !n.releaseOfflineMember(owner, Face.DOWN, old)
                && writes[0] == before + 1
                && n.freeSlots(owner).terminals == 1
                && registry.find(owner, old) == null
                && registry.find(owner, terminals[1]) == n,
            "Release exactly once");
        n.beginTopologyTick(2);
        check(
            n.bindEndpoint(owner, owner, placed) == BindResult.BOUND && n.freeSlots(owner).terminals == 0,
            "Fourth terminal can connect elsewhere");
        Node cable = new Node(old.id, Kind.CABLE, old.pos, Face.NORTH.mask());
        n.bind(owner, cable);
        check(!n.releaseOfflineMember(owner, Face.DOWN, old), "Stale preview cannot release another declaration");
        check(n.releaseOfflineMember(owner, Face.DOWN, cable), "Whole cable site regardless of port mask");
        Node down = node(Kind.SENSOR, 10, 64, 0, Face.DOWN.mask());
        Node north = node(Kind.SENSOR, 10, 64, 0, Face.NORTH.mask());
        n.bind(owner, down);
        n.bind(owner, north);
        check(
            !n.releaseOfflineMember(owner, Face.NORTH, down) && n.releaseOfflineMember(owner, Face.DOWN, down)
                && n.offlineMember(owner, down.pos, Face.DOWN) == null
                && registry.find(owner, north) == n,
            "Only the specified cover face");
    }

    private static void changedBlockRecovery() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        for (Kind target : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            int[] changes = { 0 };
            NetworkRegistry registry = new NetworkRegistry(() -> changes[0]++);
            Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            IndustrialNetwork n = registry.activate(owner, root);
            Node feed = node(Kind.CABLE, 1, 64, 0, 63);
            Node old = node(target == Kind.CABLE ? Kind.TERMINAL : Kind.CABLE, 2, 64, 0, 63);
            Node placed = node(target, 2, 64, 0, 63);
            Node tail = node(Kind.CABLE, 3, 64, 0, 63);
            n.bind(owner, feed);
            n.bind(owner, old);
            n.bind(owner, tail);
            n.setLoaded(feed.id, true);
            n.setLoaded(tail.id, true);
            n.beginTopologyTick(1);
            int before = changes[0];
            check(
                n.bindEndpoint(owner, owner, placed) == BindResult.REJECTED && !n.connected(tail.id),
                "A new block cannot silently evict the previous type");
            check(
                n.replacementForPlacedBlock(visitor, owner, placed) == null
                    && n.replacementForPlacedBlock(owner, visitor, placed) == null,
                "Wrong actor or tile owner");
            for (Node bad : new Node[] { new Node(old.id, target, old.pos, 63), new Node(tail.id, target, old.pos, 63),
                node(target, 2, 64, 1, 63), node(target, 2, 64, 0, 16), node(Kind.SENSOR, 2, 64, 0, 1),
                node(Kind.CONTROLLER, 2, 64, 0, 63) })
                check(n.replacementForPlacedBlock(owner, owner, bad) == null, "Conflicting identity or host");
            Replacement offer = n.replacementForPlacedBlock(owner, owner, placed);
            check(offer != null && offer.changesKind() && offer.feed == feed, "Offer identifies the type change");
            check(
                !n.replaceEndpoint(owner, owner, node(target, 2, 64, 0, 63), offer)
                    && !n.replaceEndpoint(owner, visitor, placed, offer)
                    && !n.replaceEndpoint(visitor, owner, placed, offer),
                "Revalidate block and ownership");
            n.setLoaded(feed.id, false);
            n.beginTopologyTick(2);
            check(!n.replaceEndpoint(owner, owner, placed, offer), "Offline feed");
            n.setLoaded(feed.id, true);
            n.setLoaded(old.id, true);
            n.beginTopologyTick(3);
            check(!n.replaceEndpoint(owner, owner, placed, offer), "Restored original wins");
            check(changes[0] == before && registry.find(owner, old) == n, "No edits before confirmation");
            n.setLoaded(old.id, false);
            n.beginTopologyTick(4);
            Replacement pending = n.replacementForPlacedBlock(owner, owner, placed);
            int spare = target == Kind.CABLE ? IndustrialNetwork.CABLE_LIMIT - 2 : IndustrialNetwork.TERMINAL_LIMIT;
            for (int i = 1; i < spare; i++) n.bind(owner, node(target, i, 80, 0, 63));
            Node last = node(target, spare, 80, 0, 63);
            n.bind(owner, last);
            n.beginTopologyTick(5);
            check(
                pending != null && n.topologyReady()
                    && n.replacementForPlacedBlock(owner, owner, placed) == null
                    && !n.replaceEndpoint(owner, owner, placed, pending)
                    && registry.find(owner, old) == n,
                "Destination filled between preview and confirmation");
            n.unbind(owner, last.id);
            n.beginTopologyTick(6);
            IndustrialNetwork.FreeSlots slots = n.freeSlots(owner);
            check(
                n.replaceEndpoint(owner, owner, placed, n.replacementForPlacedBlock(owner, owner, placed)),
                "Switch to the real block");
            IndustrialNetwork.FreeSlots after = n.freeSlots(owner);
            int cableDelta = target == Kind.CABLE ? -1 : 1;
            check(
                after.cables == slots.cables + cableDelta && after.terminals == slots.terminals - cableDelta
                    && after.sensors == slots.sensors
                    && !n.hasRoom(target),
                "Exactly one slot moves between types");
            check(
                n.connected(placed.id) && n.connected(tail.id) == (target == Kind.CABLE),
                "Only a cable conducts to the next block");
            check(
                !n.replaceEndpoint(owner, owner, placed, pending) && registry.find(owner, old) == null
                    && registry.find(owner, placed) == n,
                "No replay");
        }
    }

    private static void blockOnFormerMachine() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            for (Face side : Face.values()) {
                NetworkRegistry registry = new NetworkRegistry(() -> {});
                IndustrialNetwork n = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
                IndustrialNetwork other = registry.activate(visitor, node(Kind.CONTROLLER, 2, 64, 0, 63));
                Node old = node(Kind.SENSOR, 1, 64, 0, side.mask());
                Node second = node(
                    Kind.SENSOR,
                    1,
                    64,
                    0,
                    side.opposite()
                        .mask());
                Node placed = node(kind, 1, 64, 0, 63);
                n.bind(owner, old);
                n.beginTopologyTick(1);
                Replacement offer = n.replacementForPlacedBlock(owner, owner, placed);
                check(offer != null && offer.previousCoverFace() == side, "Offer the sole offline face");
                check(
                    n.replacement(owner, owner, placed) == null
                        && n.replacementForPlacedBlock(visitor, owner, placed) == null
                        && n.replacementForPlacedBlock(owner, visitor, placed) == null
                        && n.replacementForPlacedBlock(owner, owner, node(kind, 1, 64, 0, 16)) == null
                        && !n.replaceEndpoint(owner, owner, node(kind, 1, 64, 0, 63), offer),
                    "Only the verified whole block and original owner");
                other.bind(visitor, second);
                check(
                    n.replacementForPlacedBlock(owner, owner, placed) == null
                        && !n.replaceEndpoint(owner, owner, placed, offer)
                        && registry.find(visitor, second) == other
                        && registry.find(owner, old) == n,
                    "Another network reserved a face between clicks");
                other.unbind(visitor, second.id);
                n.bind(owner, second);
                n.beginTopologyTick(2);
                check(
                    n.replacementForPlacedBlock(owner, owner, placed) == null
                        && !n.replaceEndpoint(owner, owner, placed, offer),
                    "Never choose among two covers");
                n.unbind(owner, second.id);
                n.setLoaded(old.id, true);
                n.beginTopologyTick(3);
                check(!n.replaceEndpoint(owner, owner, placed, offer), "Cover loaded since preview");
                n.setLoaded(old.id, false);
                n.beginTopologyTick(4);
                Replacement fresh = n.replacementForPlacedBlock(owner, owner, placed);
                check(
                    n.replaceEndpoint(owner, owner, placed, fresh) && registry.find(owner, placed) == n
                        && registry.find(owner, old) == null
                        && n.sensor(old.id) == null
                        && !n.replaceEndpoint(owner, owner, placed, fresh),
                    "One replacement only");
            }
        }
    }

    private static void machineOnFormerBlock() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            NetworkRegistry registry = new NetworkRegistry(() -> {});
            Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            IndustrialNetwork n = registry.activate(owner, root);
            Node old = node(kind, 1, 64, 0, 63);
            Node sensor = node(Kind.SENSOR, 1, 64, 0, Face.WEST.mask());
            Node other = node(Kind.SENSOR, 1, 64, 0, Face.UP.mask());
            n.bind(owner, old);
            n.beginTopologyTick(1);
            check(
                n.bindSensor(owner, owner, sensor) == BindResult.REJECTED && n.replacement(owner, owner, sensor) == null
                    && n.replacementForInstalledCover(owner, owner, old) == null
                    && n.replacementForInstalledCover(owner, owner, other) == null,
                "Require an explicit installed cover facing a reachable conductor");
            Replacement offer = n.replacementForInstalledCover(owner, owner, sensor);
            check(
                offer != null && offer.previousKind() == kind
                    && offer.feed == root
                    && !n.replaceEndpoint(visitor, owner, sensor, offer)
                    && !n.replaceEndpoint(owner, visitor, sensor, offer)
                    && !n.replaceEndpoint(owner, owner, new Node(sensor.id, Kind.SENSOR, old.pos, other.faces), offer),
                "Confirmation belongs to the actor, host owner and exact face");
            for (int i = 0; i < IndustrialNetwork.MACHINE_LIMIT; i++)
                n.bind(owner, node(Kind.SENSOR, i, 80, 0, Face.DOWN.mask()));
            n.beginTopologyTick(2);
            check(
                n.topologyReady() && n.replacementForInstalledCover(owner, owner, sensor) == null
                    && !n.replaceEndpoint(owner, owner, sensor, offer)
                    && registry.find(owner, old) == n,
                "An offline block cannot pay for a full sensor slot");
            n.unbind(owner, n.sensorAt(0).id);
            n.beginTopologyTick(3);
            check(
                n.replaceEndpoint(owner, owner, sensor, n.replacementForInstalledCover(owner, owner, sensor))
                    && n.connected(sensor.id)
                    && registry.find(owner, old) == null
                    && registry.find(owner, sensor) == n
                    && registry.available(other)
                    && !registry.available(old)
                    && !n.hasRoom(Kind.SENSOR)
                    && n.freeSlots(owner).cables == IndustrialNetwork.CABLE_LIMIT
                    && n.freeSlots(owner).terminals == IndustrialNetwork.TERMINAL_LIMIT
                    && !n.replaceEndpoint(owner, owner, sensor, offer),
                "Only the linked face remains reserved");
        }
    }

    private static void offlineReplacement() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            int[] edits = { 0 };
            NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
            Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            Node bridge = node(Kind.CABLE, 1, 64, 0, 63);
            Node old = node(kind, 2, 64, 0, 63);
            Node next = node(kind, 2, 64, 0, 63);
            IndustrialNetwork n = registry.activate(owner, root);
            n.bind(owner, bridge);
            n.bind(owner, old);
            Node foreign = node(Kind.CONTROLLER, 0, 64, 1, 63);
            registry.create(visitor, foreign);
            int limit = kind == Kind.CABLE ? IndustrialNetwork.CABLE_LIMIT - 1 : IndustrialNetwork.TERMINAL_LIMIT;
            for (int i = 1; i < limit; i++) n.bind(owner, node(kind, i, 80, 0, 63));
            n.beginTopologyTick(1);
            check(n.replacement(owner, owner, next) == null, "Offline upstream");
            n.setLoaded(bridge.id, true);
            n.beginTopologyTick(2);
            int before = edits[0];
            check(n.bindEndpoint(owner, owner, next) == BindResult.REJECTED, "No implicit repair");
            check(n.replacement(visitor, owner, next) == null && n.replacement(owner, visitor, next) == null, "Owner");
            for (Node bad : new Node[] { old, new Node(foreign.id, kind, old.pos, 63),
                new Node(new UUID(0, 0), kind, old.pos, 63), node(kind, 2, 64, 1, 63), node(kind, 2, 64, 0, 16),
                node(kind == Kind.CABLE ? Kind.TERMINAL : Kind.CABLE, 2, 64, 0, 63) })
                check(n.replacement(owner, owner, bad) == null, "ID, position, kind and ports must agree");
            Replacement offer = n.replacement(owner, owner, next);
            check(offer != null && offer.feed == bridge && offer.side == Face.WEST, "Exact feed at capacity");
            check(!n.replaceEndpoint(owner, owner, node(kind, 2, 64, 0, 63), offer), "Candidate changed");
            check(!n.replaceEndpoint(owner, visitor, next, offer), "Owner changed");
            n.setLoaded(bridge.id, false);
            n.beginTopologyTick(3);
            check(!n.replaceEndpoint(owner, owner, next, offer), "Path lost after preview");
            n.setLoaded(bridge.id, true);
            n.setLoaded(old.id, true);
            n.beginTopologyTick(4);
            check(!n.replaceEndpoint(owner, owner, next, offer), "Original block returned");
            check(edits[0] == before && registry.find(owner, old) == n, "Failed offers preserve the declaration");
            n.setLoaded(old.id, false);
            n.beginTopologyTick(5);
            check(n.replaceEndpoint(owner, owner, next, n.replacement(owner, owner, next)), "Owner confirmed");
            check(
                n.connected(next.id) && n.node(old.id) == null
                    && registry.find(owner, next) == n
                    && registry.find(owner, old) == null
                    && !n.hasRoom(kind),
                "Connected replacement at same limit");
            check(!n.replaceEndpoint(owner, owner, next, offer), "No replay");
            check(n.replacement(owner, owner, node(Kind.SENSOR, 2, 64, 0, 16)) == null, "No cover over a block");
        }
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        IndustrialNetwork n = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        Node old = node(Kind.SENSOR, 1, 64, 0, 16);
        Node next = node(Kind.SENSOR, 1, 64, 0, 16);
        Node above = node(Kind.SENSOR, 1, 64, 0, 2);
        n.bind(owner, old);
        n.bind(owner, above);
        n.setLoaded(above.id, true);
        check(n.missingSensorFeed(owner, old) == null, "No repair while topology is dirty");
        n.beginTopologyTick(1);
        Replacement offer = n.replacement(owner, owner, next);
        check(offer != null && offer.side == Face.WEST, "Offline west cover");
        Node feed = n.missingSensorFeed(owner, old);
        Node copy = new Node(old.id, old.kind, old.pos, old.faces);
        check(feed != null && feed.kind == Kind.CONTROLLER && offer.replaces(old, feed), "Original input");
        check(
            n.missingSensorFeed(owner, above) == null && n.missingSensorFeed(visitor, old) == null
                && n.missingSensorFeed(owner, copy) == null
                && !offer.replaces(copy, feed)
                && !offer.replaces(old, above),
            "No live, foreign, copied or redirected repair");
        check(!n.replaceEndpoint(owner, owner, above, offer), "Wrong side");
        check(!n.replaceEndpoint(owner, visitor, next, offer), "Host owner changed");
        check(n.replaceEndpoint(owner, owner, next, offer), "Confirm west cover");
        check(
            n.missingSensorFeed(owner, old) == null && n.sensor(next.id) == next
                && n.connected(next.id)
                && n.sensor(old.id) == null
                && registry.find(owner, old) == null
                && registry.find(owner, next) == n
                && n.sensor(above.id) == above
                && n.isLoaded(above.id)
                && registry.find(owner, above) == n,
            "Replace only the selected face and keep the other live reservation");
    }

    private static void carriedCable() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        Node controller = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = registry.activate(owner, controller);
        IndustrialNetwork foreign = registry.activate(other, node(Kind.CONTROLLER, 8, 64, 0, 63));
        Node old = node(Kind.SENSOR, 1, 64, 0, Face.WEST.mask());
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node moved = new Node(old.id, Kind.SENSOR, new Pos(0, 2, 64, 0), old.faces);
        n.bind(owner, old);
        for (int i = 1; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            n.bind(owner, node(Kind.SENSOR, i, 80, 0, Face.DOWN.mask()));
        n.beginTopologyTick(1);
        check(
            n.bindSensor(owner, owner, moved) == BindResult.REJECTED
                && n.replacementForInstalledCover(owner, owner, moved) == null
                && n.cableForCarriedCover(other, owner, owner, cable, moved) == null
                && n.cableForCarriedCover(owner, other, owner, cable, moved) == null
                && n.cableForCarriedCover(owner, owner, other, cable, moved) == null,
            "Neither an implicit move nor a foreign cable or host");
        for (Node wrong : new Node[] { old, node(Kind.SENSOR, 2, 64, 0, old.faces),
            new Node(old.id, Kind.SENSOR, new Pos(1, 2, 64, 0), old.faces),
            new Node(old.id, Kind.SENSOR, new Pos(0, 3, 64, 0), old.faces),
            new Node(old.id, Kind.SENSOR, moved.pos, Face.EAST.mask()) })
            check(n.cableForCarriedCover(owner, owner, owner, cable, wrong) == null, "Wrong cover, face or contact");
        Node duplicate = new Node(controller.id, Kind.CABLE, old.pos, 63);
        Replacement offer = n.cableForCarriedCover(owner, owner, owner, cable, moved);
        check(
            offer != null && offer.feed == controller
                && offer.replaces(old, controller)
                && n.cableForCarriedCover(owner, owner, owner, duplicate, moved) == null
                && !n.moveCoverViaCable(owner, owner, owner, node(Kind.CABLE, 1, 64, 0, 63), moved, offer),
            "Preview fixes the feed, offline reservation and new UUID");
        for (Node conflict : new Node[] { node(Kind.SENSOR, 1, 64, 0, Face.DOWN.mask()),
            node(Kind.SENSOR, 2, 64, 0, old.faces) }) {
            foreign.bind(other, conflict);
            check(!n.moveCoverViaCable(owner, owner, owner, cable, moved, offer), "Conflict on either site");
            foreign.unbind(other, conflict.id);
        }
        n.setLoaded(old.id, true);
        n.beginTopologyTick(2);
        check(!n.moveCoverViaCable(owner, owner, owner, cable, moved, offer), "Old cover returned");
        n.setLoaded(old.id, false);
        Node extra = node(Kind.CABLE, 1, 65, 0, 63);
        Node bridge = node(Kind.CABLE, 0, 65, 0, 63);
        n.bind(owner, bridge);
        n.bind(owner, extra);
        n.setLoaded(bridge.id, true);
        n.setLoaded(extra.id, true);
        n.beginTopologyTick(3);
        check(!n.moveCoverViaCable(owner, owner, owner, cable, moved, offer), "Two live inputs");
        n.unbind(owner, extra.id);
        n.unbind(owner, bridge.id);
        Node last = null;
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT; i++) {
            last = node(Kind.CABLE, i, 85, 0, 63);
            n.bind(owner, last);
        }
        n.beginTopologyTick(4);
        check(
            !n.moveCoverViaCable(owner, owner, owner, cable, moved, offer) && n.sensor(old.id) == old
                && !registry.available(moved)
                && n.node(cable.id) == null,
            "No partial edit at the cable limit");
        n.unbind(owner, last.id);
        n.unbind(owner, old.id);
        n.bind(owner, new Node(old.id, old.kind, old.pos, old.faces));
        n.beginTopologyTick(5);
        check(
            !n.moveCoverViaCable(owner, owner, owner, cable, moved, offer),
            "Rebound reservation invalidates preview");
        Replacement fresh = n.cableForCarriedCover(owner, owner, owner, cable, moved);
        check(
            !n.moveCoverViaCable(owner, other, owner, cable, moved, fresh)
                && !n.moveCoverViaCable(owner, owner, other, cable, moved, fresh)
                && n.moveCoverViaCable(owner, owner, owner, cable, moved, fresh)
                && !n.moveCoverViaCable(owner, owner, owner, cable, moved, fresh),
            "Owner confirms once with the last cable slot");
        n.beginTopologyTick(6);
        check(
            n.connected(moved.id) && n.connected(cable.id)
                && n.sensor(old.id) == moved
                && registry.find(owner, old) == null
                && registry.find(owner, moved) == n
                && registry.find(owner, cable) == n
                && !n.hasRoom(Kind.SENSOR)
                && !n.hasRoom(Kind.CABLE),
            "Preserve both identities and reuse the occupied sensor slot");
    }

    private static void movedCover() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        IndustrialNetwork n = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        IndustrialNetwork foreign = registry.activate(other, node(Kind.CONTROLLER, 5, 64, 0, 63));
        Node old = node(Kind.SENSOR, 4, 64, 0, Face.WEST.mask());
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node moved = new Node(old.id, Kind.SENSOR, new Pos(0, 2, 64, 0), old.faces);
        Node sibling = node(Kind.SENSOR, 2, 64, 0, Face.DOWN.mask());
        Node occupied = node(Kind.SENSOR, 2, 64, 0, old.faces);
        n.bind(owner, cable);
        n.setLoaded(cable.id, true);
        n.bind(owner, old);
        n.bind(owner, sibling);
        for (int i = 2; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            n.bind(owner, node(Kind.SENSOR, i, 80, 0, Face.DOWN.mask()));
        n.beginTopologyTick(1);
        check(
            n.bindSensor(owner, owner, moved) == BindResult.REJECTED && n.replacement(owner, owner, moved) == null
                && n.replacementForInstalledCover(other, owner, moved) == null
                && n.replacementForInstalledCover(owner, other, moved) == null,
            "No implicit relocation or foreign preview");
        for (Node wrong : new Node[] { old, new Node(old.id, Kind.SENSOR, new Pos(1, 2, 64, 0), old.faces),
            new Node(old.id, Kind.SENSOR, new Pos(0, -1, 64, 0), Face.EAST.mask()),
            new Node(old.id, Kind.SENSOR, new Pos(0, 3, 64, 0), old.faces),
            new Node(cable.id, Kind.SENSOR, moved.pos, old.faces) })
            check(n.replacementForInstalledCover(owner, owner, wrong) == null, "Wrong site, face, feed or identity");
        Replacement preview = n.replacementForInstalledCover(owner, owner, moved);
        check(
            preview != null && preview.movedFrom() == old && preview.feed == cable && !n.hasRoom(Kind.SENSOR),
            "Preview uses the existing slot at capacity");
        foreign.bind(other, occupied);
        check(
            !n.replaceEndpoint(owner, owner, moved, preview) && registry.find(other, occupied) == foreign,
            "A competing reservation blocks confirmation");
        foreign.unbind(other, occupied.id);
        n.setLoaded(old.id, true);
        n.beginTopologyTick(2);
        check(!n.replaceEndpoint(owner, owner, moved, preview), "Original host returned");
        n.setLoaded(old.id, false);
        n.unbind(owner, cable.id);
        Node newFeed = node(Kind.CABLE, 1, 64, 0, 63);
        n.bind(owner, newFeed);
        n.setLoaded(newFeed.id, true);
        n.beginTopologyTick(3);
        check(
            !n.replaceEndpoint(owner, owner, moved, preview) && registry.find(owner, old) == n,
            "Changed feed needs new confirmation");
        Replacement fresh = n.replacementForInstalledCover(owner, owner, moved);
        check(
            !n.replaceEndpoint(owner, other, moved, fresh) && !n.replaceEndpoint(other, owner, moved, fresh)
                && n.replaceEndpoint(owner, owner, moved, fresh)
                && !n.replaceEndpoint(owner, owner, moved, fresh),
            "Only the owner can confirm once");
        check(
            n.sensor(old.id) == moved && n.connected(old.id)
                && !n.hasRoom(Kind.SENSOR)
                && registry.find(owner, old) == null
                && registry.freeBlock(old.pos)
                && registry.find(owner, moved) == n
                && registry.find(owner, sibling) == n
                && !registry.available(old),
            "Move one face, retain the other face and keep the UUID unique");
    }

    private static void offlineController() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node placed = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node foreign = node(Kind.CONTROLLER, 2, 64, 0, 63);
        check(registry.freeBlock(root.pos) && registry.offlineController(owner, placed) == null, "Fresh placement");
        IndustrialNetwork n = registry.activate(owner, root);
        n.bind(owner, cable);
        registry.create(other, foreign);
        int before = edits[0];
        check(!registry.freeBlock(root.pos) && registry.offlineController(owner, placed) == null, "Active MK I");
        n.deactivate();
        check(registry.activate(owner, placed) == null, "Never take over on placement");
        check(registry.offlineController(other, placed) == null, "Wrong network owner");
        for (Node wrong : new Node[] { root, new Node(cable.id, Kind.CONTROLLER, root.pos, 63),
            new Node(foreign.id, Kind.CONTROLLER, root.pos, 63),
            new Node(new UUID(0, 0), Kind.CONTROLLER, root.pos, 63),
            new Node(placed.id, Kind.CONTROLLER, new Pos(1, 0, 64, 0), 63), node(Kind.CONTROLLER, 1, 64, 0, 63),
            node(Kind.CONTROLLER, 0, 64, 0, 16), node(Kind.CABLE, 0, 64, 0, 63) })
            check(registry.offlineController(owner, wrong) == null, "Occupied ID, different dimension, ports or kind");
        check(
            registry.offlineController(owner, placed) == root && edits[0] == before
                && !n.controllerLoaded()
                && !n.isLoaded(cable.id),
            "Owner preview leaves the offline network untouched");
        check(
            registry.activate(owner, root) == n && registry.offlineController(owner, placed) == null,
            "The original returning cancels recovery");
        check(registry.find(owner, cable) == n && !n.isLoaded(cable.id), "Cable still needs verification");
        check(
            registry.remove(owner, root) && registry.offlineController(owner, placed) == null
                && registry.freeBlock(root.pos),
            "Ordinary removal never resurrects a network");
    }

    private static void blockedController() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            int[] edits = { 0 };
            NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
            Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            Node link = node(kind, 1, 64, 0, 63);
            Node placed = node(Kind.CONTROLLER, 1, 64, 0, 63);
            Node sensor = node(Kind.SENSOR, 2, 64, 0, 1);
            Node foreign = node(Kind.CONTROLLER, 3, 64, 0, 63);
            IndustrialNetwork original = registry.activate(owner, root);
            original.bind(owner, link);
            original.bind(owner, sensor);
            registry.create(other, foreign);
            int before = edits[0];
            check(
                registry.activate(owner, placed) == null && registry.offlineController(owner, placed) == null,
                "A stale link blocks startup and cannot become the controller identity");
            check(
                registry.blockingLink(owner, placed) == link && registry.blockingLink(other, placed) == null,
                "Only the owner sees the exact offline link");
            for (Node wrong : new Node[] { link, new Node(link.id, Kind.CONTROLLER, link.pos, 63),
                new Node(foreign.id, Kind.CONTROLLER, link.pos, 63),
                new Node(new UUID(0, 0), Kind.CONTROLLER, link.pos, 63), node(Kind.CONTROLLER, 1, 64, 1, 63),
                node(Kind.CONTROLLER, 1, 64, 0, 16), node(Kind.CONTROLLER, 4, 64, 0, 63),
                node(Kind.CONTROLLER, 0, 64, 0, 63) })
                check(registry.blockingLink(owner, wrong) == null, "Invalid identity, position or reservation");
            original.setLoaded(link.id, true);
            check(registry.blockingLink(owner, placed) == null, "Never evict a live member");
            original.deactivate();
            check(registry.blockingLink(owner, placed) == null && edits[0] == before, "No edits without a live root");
            registry.activate(owner, root);
            original.unbind(owner, link.id);
            Node changed = new Node(link.id, kind, link.pos, link.faces);
            original.bind(owner, changed);
            check(
                !original.releaseOfflineMember(owner, Face.DOWN, link)
                    && registry.blockingLink(owner, placed) == changed,
                "Recreating a declaration cancels the first offer");
            check(original.releaseOfflineMember(owner, Face.DOWN, changed), "Release the confirmed declaration");
            IndustrialNetwork separate = registry.activate(owner, placed);
            check(
                separate != null && separate != original
                    && separate.id()
                        .equals(placed.id)
                    && registry.find(owner, sensor) == original
                    && registry.find(owner, root) == original
                    && registry.find(owner, link) == null,
                "Each MK I keeps its own network and UUID");
        }
    }

    private static void blockedControllerFace() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        for (Face face : Face.values()) {
            int[] edits = { 0 };
            NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
            IndustrialNetwork original = registry.activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
            IndustrialNetwork foreign = registry.activate(other, node(Kind.CONTROLLER, 2, 64, 0, 63));
            IndustrialNetwork separate = registry.activate(owner, node(Kind.CONTROLLER, 3, 64, 0, 63));
            Node cover = node(Kind.SENSOR, 1, 64, 0, face.mask());
            Node placed = node(Kind.CONTROLLER, 1, 64, 0, 63);
            Node second = node(
                Kind.SENSOR,
                1,
                64,
                0,
                face.opposite()
                    .mask());
            original.bind(owner, cover);
            int before = edits[0];
            check(
                registry.activate(owner, placed) == null && registry.blockingLink(owner, placed) == cover
                    && registry.blockingLink(other, placed) == null
                    && registry.blockingLink(owner, new Node(cover.id, Kind.CONTROLLER, placed.pos, 63)) == null,
                "Exact single former face, same owner and unused MK I identity");
            original.setLoaded(cover.id, true);
            check(
                registry.blockingLink(owner, placed) == null && !original.releaseOfflineMember(owner, face, cover),
                "Never release a loaded cover");
            original.setLoaded(cover.id, false);
            check(
                !original.releaseOfflineMember(owner, face.opposite(), cover) && edits[0] == before,
                "Inspecting and targeting a different face leave the slot alone");
            for (IndustrialNetwork conflict : new IndustrialNetwork[] { original, separate, foreign }) {
                conflict.bind(conflict.owner(), second);
                check(
                    registry.blockingLink(owner, placed) == null && registry.blockingLink(other, placed) == null
                        && registry.activate(owner, placed) == null,
                    "No choice between two reservations");
                check(
                    registry.blockingSensors(owner, placed, cover)
                        .size() == (conflict == original ? 2 : 0) && registry.blockingSensors(other, placed, second)
                            .isEmpty(),
                    "Only same-network offline links can move from a shared site");
                for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
                    Node waiting = new Node(placed.id, kind, placed.pos, 63);
                    check(
                        registry.blockingSensors(owner, waiting, cover)
                            .size() == (conflict == original ? 2 : 0)
                            && registry.blockingSensors(owner, new Node(second.id, kind, placed.pos, 63), cover)
                                .isEmpty()
                            && registry
                                .blockingSensors(owner, new Node(placed.id, kind, placed.pos, face.mask()), cover)
                                .isEmpty()
                            && registry.blockingLink(owner, waiting) == null
                            && registry.find(owner, waiting) == null,
                        "Loose full block with unused UUID only, no implicit binding or controller recovery");
                }
                if (conflict == original) {
                    check(
                        registry.blockingSensors(owner, placed, second)
                            .contains(cover)
                            && registry
                                .blockingSensors(owner, placed, new Node(cover.id, cover.kind, cover.pos, cover.faces))
                                .isEmpty()
                            && registry
                                .blockingSensors(owner, placed, new Node(cover.id, cover.kind, cover.pos, second.faces))
                                .isEmpty()
                            && registry
                                .blockingSensors(owner, new Node(cover.id, Kind.CONTROLLER, placed.pos, 63), second)
                                .isEmpty()
                            && registry.blockingSensors(owner, node(Kind.CONTROLLER, 4, 64, 0, 63), second)
                                .isEmpty(),
                        "Require the exact old link, site, face and unused controller ID");
                    original.setLoaded(second.id, true);
                    check(
                        registry.blockingSensors(owner, placed, cover)
                            .isEmpty(),
                        "No live sibling at the old site");
                    original.setLoaded(second.id, false);
                }
                conflict.unbind(conflict.owner(), second.id);
            }
            original.bind(owner, second);
            int pending = edits[0];
            check(
                !original.releaseOfflineMember(other, face.opposite(), second)
                    && !original.releaseOfflineMember(owner, face, second)
                    && edits[0] == pending,
                "Wrong actor or face cannot choose between two old sensors");
            check(
                original.releaseOfflineMember(owner, face.opposite(), second) && edits[0] == pending + 1
                    && original.node(second.id) == null
                    && original.node(cover.id) == cover
                    && original.freeSlots(owner).sensors == IndustrialNetwork.MACHINE_LIMIT - 1
                    && registry.activate(owner, placed) == null,
                "One explicit release frees one slot but not the block");
            check(
                registry.blockingLink(owner, placed) == cover && original.releaseOfflineMember(owner, face, cover)
                    && registry.activate(owner, placed)
                        .id()
                        .equals(placed.id)
                    && original.freeSlots(owner).sensors == IndustrialNetwork.MACHINE_LIMIT,
                "Release one cover and start an independent MK I");
        }
    }

    private static void registryReservations() {
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID(), zero = new UUID(0, 0);
        Node a = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node b = node(Kind.CONTROLLER, 4, 64, 0, 63);
        Node c = node(Kind.CONTROLLER, 0, 64, -1, 63);
        rejects(IllegalArgumentException.class, () -> registry.create(zero, a));
        rejects(IllegalArgumentException.class, () -> registry.create(owner, new Node(zero, a.kind, a.pos, 63)));
        rejects(IllegalArgumentException.class, () -> registry.create(owner, node(Kind.CONTROLLER, 0, 256, 0, 63)));
        rejects(IllegalArgumentException.class, () -> registry.create(owner, node(Kind.CONTROLLER, 0, 64, 0, 1)));
        IndustrialNetwork first = registry.activate(owner, a), second = registry.create(other, b);
        IndustrialNetwork third = registry.create(owner, c);
        check(registry.activate(owner, a) == null, "Live controller double activation");
        rejects(IllegalArgumentException.class, () -> registry.create(owner, a));
        rejects(IllegalArgumentException.class, () -> registry.create(other, node(Kind.CONTROLLER, 0, 64, 0, 63)));
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node west = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        Node east = node(Kind.SENSOR, 2, 64, 0, Face.EAST.mask());
        first.bind(owner, cable);
        first.bind(owner, west);
        second.bind(other, east);
        rejects(IllegalArgumentException.class, () -> second.bind(other, node(Kind.SENSOR, 2, 64, 0, west.faces)));
        rejects(IllegalArgumentException.class, () -> second.bind(other, node(Kind.CABLE, 2, 64, 0, 63)));
        rejects(
            IllegalArgumentException.class,
            () -> third.bind(owner, new Node(cable.id, Kind.CABLE, new Pos(-1, 1, 64, 0), 63)));
        rejects(
            IllegalArgumentException.class,
            () -> first.bind(owner, new Node(b.id, Kind.CABLE, new Pos(0, 3, 64, 0), 63)));
        check(!registry.remove(other, west) && !registry.remove(other, a), "Foreign removal");
        check(
            registry.find(owner, west) == first && registry.find(other, east) == second,
            "Independent face reservations");
        check(edits[0] == 6, "Rejected operations never dirty registry");
        first.beginTopologyTick(1);
        check(!first.bindAdjacentSensor(owner, owner, west), "Cannot revive a sensor across a gap");
        check(!first.bindAdjacentCable(owner, other, cable), "Foreign cable cannot revive");
        check(!first.bindAdjacentCable(owner, owner, new Node(cable.id, cable.kind, cable.pos, 48)), "Wrong ports");
        check(
            first.bindAdjacentCable(owner, owner, cable) && first.bindAdjacentSensor(owner, owner, west),
            "Cold explicit links");
        first.setPowered(true);
        check(first.poll(1, 2, n -> new Reading(true, 10, 20)) == 1, "Live before unload");
        first.deactivate();
        check(first.snapshot(west.id, 2).state == State.UNLOADED && !first.isLoaded(cable.id), "All offline");
        check(
            registry.activate(other, a) == null
                && registry.activate(owner, new Node(a.id, a.kind, new Pos(0, 5, 64, 0), 63)) == null,
            "No transfer");
        check(registry.activate(owner, a) == first, "Reactivate exact controller");
        first.beginTopologyTick(2);
        check(first.bindAdjacentCable(owner, owner, cable) && first.bindAdjacentSensor(owner, owner, west), "Rejoin");
        check(first.snapshot(west.id, 2).state == State.NO_POWER && edits[0] == 6, "Cold power and no rewrite");
        first.setPowered(true);
        check(first.snapshot(west.id, 2).state == State.WAITING, "No saved reading");
        check(
            registry.remove(owner, a) && !first.controllerLoaded() && registry.find(owner, west) == null,
            "Release members");
        check(registry.find(other, east) == second, "Other reservation preserved");
        second.bind(other, west);
        first.unbind(owner, west.id);
        check(registry.find(other, west) == second, "Stale graph cannot release reassigned id");
        check(registry.remove(other, west) && registry.find(other, west) == null, "Endpoint removal");
    }

    private static void coldRejoin() {
        UUID owner = UUID.randomUUID();
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node sensor = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask());
        IndustrialNetwork network = registry.create(owner, root);
        network.bind(owner, sensor); // The host is available before its cable.
        network.bind(owner, cable);
        TelemetryScheduler scheduler = new TelemetryScheduler();
        scheduler.beginTick();
        scheduler.submitRejoin(network, n -> { throw new AssertionError("No controller"); });
        scheduler.finishTick();
        registry.activate(owner, root);
        network.setPowered(true);
        network.beginTopologyTick(2);
        scheduler.beginTick();
        scheduler.submitRejoin(network, n -> n == sensor);
        scheduler.submit(network, n -> { throw new AssertionError("Read across a gap"); });
        check(
            scheduler.finishTick() == 0 && network.snapshot(sensor.id, 2).state == State.DISCONNECTED,
            "Disconnected host");
        for (int i = 1; i < IndustrialNetwork.RETRY_DELAY; i++) {
            scheduler.beginTick();
            scheduler.submitRejoin(network, n -> { throw new AssertionError("Early retry"); });
            scheduler.finishTick();
        }
        scheduler.beginTick();
        network.beginTopologyTick(scheduler.tick());
        scheduler.submitRejoin(network, n -> n == cable);
        scheduler.submit(network, n -> new Reading(true, 2, 3));
        check(
            scheduler.finishTick() == 1 && network.snapshot(sensor.id, scheduler.tick()).state == State.ACTIVE,
            "Fresh read on cable return");
        network.deactivate();
        check(network.snapshot(sensor.id, scheduler.tick()).reading == null, "No reading during root unload");
        registry.activate(owner, root);
        scheduler.beginTick();
        network.beginTopologyTick(scheduler.tick());
        scheduler.submitRejoin(network, n -> {
            if (n == sensor) throw new IllegalStateException("Unavailable host");
            return true;
        });
        scheduler.finishTick();
        check(network.connected(cable.id) && !network.isLoaded(sensor.id), "One failure cannot revive or block peers");
        network.deactivate();
        registry.activate(owner, root);
        scheduler.beginTick();
        scheduler.submitRejoin(network, n -> { throw new AssertionError("Unbound or cancelled"); });
        network.unbind(owner, sensor.id);
        registry.remove(owner, root);
        scheduler.finishTick();
        check(
            !network.controllerLoaded() && !network.isLoaded(cable.id) && registry.find(owner, cable) == null,
            "Cancelled on removal");
    }

    private static void recoveryBudgets() {
        TelemetryScheduler scheduler = new TelemetryScheduler();
        IndustrialNetwork[] networks = new IndustrialNetwork[17];
        for (int i = 0; i < networks.length; i++) {
            IndustrialNetwork n = networks[i] = poweredPair(i);
            for (int j = 0; j < 16; j++) n.bind(n.owner(), node(Kind.CABLE, j, 65, i, 63));
        }
        Set<UUID> seen = new HashSet<>();
        for (int t = 0; t < 6; t++) {
            scheduler.beginTick();
            int before = seen.size();
            for (IndustrialNetwork n : networks) {
                int[] visits = { 0 };
                scheduler.submitRejoin(n, node -> { throw new AssertionError("Duplicate rejoin request"); });
                scheduler.submitRejoin(n, node -> {
                    if (++visits[0] > 8 || !seen.add(node.id)) throw new AssertionError("Repeated or excess lookup");
                    return true;
                });
            }
            scheduler.finishTick();
            scheduler.finishTick();
            check(seen.size() - before <= 64, "Global verification budget");
        }
        check(seen.size() == networks.length * 16, "Stable submission order cannot starve a network");
        for (IndustrialNetwork n : networks) {
            n.deactivate();
            n.setLoaded(n.id(), true);
        }
        scheduler.beginTick();
        int[] attempted = { 0 };
        for (IndustrialNetwork n : networks) scheduler.submitRejoin(n, node -> {
            attempted[0]++;
            return false;
        });
        scheduler.finishTick();
        check(attempted[0] == 64, "Failed verifications consume global budget");
        scheduler.beginTick();
        scheduler.finishTick();
        check(attempted[0] == 64, "Dropped submissions cannot run next tick");
        IndustrialNetwork pending = networks[16];
        scheduler.beginTick();
        scheduler.submitRejoin(pending, node -> { throw new AssertionError("Cancelled request"); });
        scheduler.cancel(pending);
        scheduler.finishTick();
        scheduler.beginTick();
        scheduler.submitRejoin(pending, node -> { throw new AssertionError("Stopped request"); });
        scheduler.clear();
        scheduler.finishTick();
        check(
            !pending.isLoaded(
                pending.boundNodes()
                    .get(1).id),
            "Server stop discards recovery work");
    }

    private static void terminalRecovery() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63), cable = node(Kind.CABLE, 1, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, 2, 64, 0, 63);
        int[] edits = { 0 };
        NetworkRegistry registry = new NetworkRegistry(() -> edits[0]++);
        IndustrialNetwork n = registry.activate(owner, root);
        check(n.bindEndpoint(owner, owner, terminal) == BindResult.UPDATING, "No path advice during rebuild");
        n.beginTopologyTick(1);
        check(n.bindEndpoint(visitor, owner, terminal) == BindResult.REJECTED, "No path hint to visitor");
        check(n.bindEndpoint(owner, visitor, terminal) == BindResult.REJECTED, "No hint on foreign endpoint");
        check(n.bindEndpoint(owner, owner, terminal) == BindResult.NO_PATH, "Missing adjacent conductor");
        check(n.bindEndpoint(owner, owner, node(Kind.CABLE, 3, 64, 0, 63)) == BindResult.NO_PATH, "Cable gap");
        check(
            n.cableFeed(owner, cable, Face.WEST) == root && registry.available(cable),
            "Preview preserves the candidate and registry");
        check(
            registry.available(terminal) && edits[0] == 1 && n.freeSlots(owner).terminals == 4,
            "Failed connections reserve nothing");
        check(
            n.bindEndpoint(owner, owner, cable) == BindResult.BOUND
                && n.bindEndpoint(owner, owner, terminal) == BindResult.BOUND
                && n.connected(terminal.id),
            "Retry in order");
        Node copy = new Node(terminal.id, Kind.TERMINAL, new Pos(0, 3, 64, 0), 63);
        Node replacement = node(Kind.TERMINAL, 2, 64, 0, 63);
        check(!registry.available(copy) && !registry.available(replacement), "Conflict is not an unbound terminal");
        check(
            n.bindEndpoint(owner, owner, copy) == BindResult.REJECTED
                && n.bindEndpoint(owner, owner, replacement) == BindResult.REJECTED,
            "No hints for conflicts");
        check(!n.confirmedTerminalSplit(owner, terminal), "Intact terminal");
        n.setLoaded(cable.id, false);
        check(
            n.topologyReady() && !n.connected(terminal.id) && !n.confirmedTerminalSplit(owner, terminal),
            "Unloaded cable is not a proven break");
        n.unbind(owner, cable.id);
        check(!n.confirmedTerminalSplit(owner, terminal), "Diagnostic never advances dirty traversal");
        n.beginTopologyTick(2);
        check(
            n.confirmedTerminalSplit(owner, terminal) && !n.confirmedTerminalSplit(visitor, terminal)
                && !n.confirmedTerminalSplit(owner, replacement)
                && !n.confirmedTerminalSplit(owner, copy)
                && !n.confirmedTerminalSplit(owner, new Node(terminal.id, terminal.kind, terminal.pos, 1)),
            "Only the owner and exact terminal can confirm a split");
        check(
            edits[0] == 4 && n.bindEndpoint(owner, owner, cable) == BindResult.BOUND
                && n.connected(terminal.id)
                && !n.confirmedTerminalSplit(owner, terminal),
            "Repair clears split without terminal edits");
        n.deactivate();
        check(registry.find(owner, terminal) == n && !n.confirmedTerminalSplit(owner, terminal), "Wait on cold root");
    }

    private static void replacementCables() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node one = node(Kind.CABLE, 1, 64, 0, 63), two = node(Kind.CABLE, 2, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, 3, 64, 0, 63), cover = node(Kind.SENSOR, 2, 65, 0, Face.DOWN.mask());
        int[] changes = { 0 };
        IndustrialNetwork n = new NetworkRegistry(() -> changes[0]++).activate(owner, root);
        n.beginTopologyTick(1);
        check(
            n.bindAdjacentCable(owner, owner, one) && n.bindAdjacentCable(owner, owner, two)
                && n.bindAdjacentTerminal(owner, owner, terminal)
                && n.bindAdjacentSensor(owner, owner, cover)
                && n.connected(cover.id),
            "Live endpoints");
        n.setLoaded(one.id, false);
        check(n.topologyReady() && !n.confirmedSplit(owner, cover), "No repair suggestion during rejoin");
        n.setLoaded(one.id, true);
        check(n.connected(terminal.id), "Reloaded before removal");
        n.unbind(owner, one.id);
        n.unbind(owner, two.id);
        check(!n.confirmedSplit(owner, cover), "No inspection during rebuild");
        n.beginTopologyTick(2);
        int edits = changes[0];
        IndustrialNetwork.SensorStatus status = n.inspectSensor(owner, cover.id, 2);
        check(
            status.sensor == cover && status.state == State.DISCONNECTED
                && status.reading == null
                && status.removedCable == null
                && n.missingLinkCable(owner, terminal) == null,
            "Double cut gives no removed position or reading");
        check(
            n.confirmedSplit(owner, cover) && n.confirmedSplit(owner, terminal)
                && !n.confirmedSplit(visitor, cover)
                && !n.confirmedSplit(owner, null)
                && !n.confirmedSplit(owner, new Node(cover.id, Kind.SENSOR, cover.pos, Face.UP.mask()))
                && changes[0] == edits,
            "Only exact loaded endpoints can request repair");
        check(
            n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 1, 64, 0, 63)) && n.topologyReady()
                && n.confirmedSplit(owner, cover)
                && n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 2, 64, 0, 63))
                && n.connected(cover.id)
                && n.connected(terminal.id)
                && !n.confirmedSplit(owner, cover)
                && !n.confirmedSplit(owner, terminal)
                && n.node(terminal.id) == terminal
                && n.sensor(cover.id) == cover
                && changes[0] == edits + 2,
            "Only replacement cables added");
    }

    private static void isolatedSlots() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        for (Kind kind : new Kind[] { Kind.CABLE, Kind.TERMINAL }) {
            int limit = kind == Kind.CABLE ? IndustrialNetwork.CABLE_LIMIT : IndustrialNetwork.TERMINAL_LIMIT;
            Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
            int[] edits = { 0 };
            IndustrialNetwork n = new NetworkRegistry(() -> edits[0]++).activate(owner, root);
            n.beginTopologyTick(1);
            Node live = node(kind, 1, 64, 0, 63), spare = node(kind, 0, 66, 0, 63);
            Node bridge = node(Kind.CABLE, 0, 65, 0, 63);
            Node replacement = node(kind, -1, 64, 0, 63);
            check(
                n.bindEndpoint(owner, owner, live) == BindResult.BOUND && n.bindAdjacentCable(owner, owner, bridge)
                    && n.bindEndpoint(owner, owner, spare) == BindResult.BOUND
                    && n.connected(spare.id),
                "Attached " + kind);
            n.unbind(owner, bridge.id);
            for (int i = 0; i < limit - 2; i++) n.bind(owner, node(kind, i, 74, 0, 63));
            check(n.isolatedAtLimit(owner, kind, node -> true) == null, "No suggestion before the graph settles");
            n.beginTopologyTick(2);
            int before = edits[0];
            check(
                n.bindEndpoint(owner, owner, replacement) == BindResult.FULL
                    && n.isolatedAtLimit(visitor, kind, node -> true) == null
                    && n.isolatedAtLimit(owner, kind, node -> false) == null
                    && spare == n.isolatedAtLimit(owner, kind, node -> true)
                    && edits[0] == before
                    && n.connected(live.id)
                    && n.node(replacement.id) == null,
                "Read-only " + kind);
            n.setLoaded(spare.id, false);
            check(n.topologyReady() && n.isolatedAtLimit(owner, kind, node -> true) == null, "Offline reservation");
            n.setLoaded(spare.id, true);
            Node away = node(Kind.SENSOR, 0, 67, 0, Face.UP.mask());
            Node facing = node(Kind.SENSOR, 0, 67, 0, Face.DOWN.mask());
            n.bind(owner, away);
            check(n.topologyReady() && spare == n.isolatedAtLimit(owner, kind, node -> true), "Closed port");
            n.bind(owner, facing);
            check(n.topologyReady() && n.isolatedAtLimit(owner, kind, node -> true) == null, "Offline reciprocal port");
            n.unbind(owner, facing.id);
            check(n.topologyReady() && spare == n.isolatedAtLimit(owner, kind, node -> true), "Last contact removed");
            n.unbind(owner, spare.id);
            check(
                n.topologyReady() && n.isolatedAtLimit(owner, kind, node -> true) == null
                    && n.bindEndpoint(owner, owner, replacement) == BindResult.BOUND
                    && n.connected(replacement.id)
                    && n.connected(live.id)
                    && n.isolatedAtLimit(owner, kind, node -> true) == null,
                "Manual retry " + kind);
        }
        IndustrialNetwork full = new NetworkRegistry(() -> {}).activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT; i++) {
            Node isolated = node(Kind.CABLE, 2 * i, 70, 0, 63);
            full.bind(owner, isolated);
            full.setLoaded(isolated.id, true);
        }
        full.beginTopologyTick(1);
        int[] probes = { 0 };
        check(full.isolatedAtLimit(owner, Kind.CABLE, node -> {
            probes[0]++;
            return false;
        }) == null && probes[0] == IndustrialNetwork.SLOT_HINT_PROBES, "Bounded access checks at capacity");
        check(full.isolatedAtLimit(owner, Kind.CABLE, node -> {
            full.setLoaded(node.id, false);
            return true;
        }) == null, "Unload during inspection hides the address");
    }

    private static void isolatedCover() {
        UUID owner = UUID.randomUUID();
        int[] edits = { 0 };
        IndustrialNetwork n = new NetworkRegistry(() -> edits[0]++)
            .activate(owner, node(Kind.CONTROLLER, 0, 64, 0, 63));
        Node bridge = node(Kind.CABLE, 1, 63, 0, 63);
        Node west = node(Kind.SENSOR, 1, 64, 0, Face.WEST.mask());
        Node down = node(Kind.SENSOR, 1, 64, 0, Face.DOWN.mask());
        Node next = node(Kind.SENSOR, -1, 64, 0, Face.EAST.mask());
        n.beginTopologyTick(1);
        check(
            n.bindAdjacentCable(owner, owner, node(Kind.CABLE, 0, 63, 0, 63))
                && n.bindAdjacentCable(owner, owner, bridge)
                && n.bindAdjacentSensor(owner, owner, west)
                && n.bindAdjacentSensor(owner, owner, down)
                && n.connected(down.id)
                && n.connected(west.id),
            "Two faces on one host");
        for (int i = 2; i < IndustrialNetwork.MACHINE_LIMIT; i++)
            n.bind(owner, node(Kind.SENSOR, i, 80, 0, Face.DOWN.mask()));
        n.setLoaded(bridge.id, false);
        n.beginTopologyTick(2);
        check(
            !n.connected(down.id) && n.connected(west.id)
                && n.bindSensor(owner, owner, next) == BindResult.FULL
                && n.isolatedAtLimit(owner, Kind.SENSOR, node -> true) == null,
            "Unloaded cable still reserves its port");
        n.unbind(owner, bridge.id);
        check(n.isolatedAtLimit(owner, Kind.SENSOR, node -> true) == null, "No address during traversal");
        n.beginTopologyTick(3);
        int before = edits[0];
        check(
            n.isolatedAtLimit(UUID.randomUUID(), Kind.SENSOR, node -> true) == null
                && n.isolatedAtLimit(owner, Kind.SENSOR, node -> node.faces == west.faces) == null
                && n.isolatedAtLimit(owner, Kind.SENSOR, node -> true) == down
                && n.sensor(next.id) == null
                && edits[0] == before,
            "Only the isolated face can be suggested");
        n.unbind(owner, down.id);
        n.beginTopologyTick(4);
        check(
            n.freeSlots(owner).sensors == 1 && n.bindSensor(owner, owner, next) == BindResult.BOUND
                && n.freeSlots(owner).sensors == 0
                && n.freeSlots(owner).unloadedSensors == 30
                && n.connected(west.id)
                && n.connected(next.id)
                && n.sensor(down.id) == null
                && edits[0] == before + 2,
            "Only manual unlink and retry edit declarations");
    }

    private static void reservedCableRepair() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node old = node(Kind.CABLE, 1, 64, 0, 63), next = node(Kind.CABLE, 1, 64, 0, 63);
        Node branch = node(Kind.CABLE, 2, 64, 0, 63), end = node(Kind.TERMINAL, 3, 64, 0, 63);
        Node sensor = node(Kind.SENSOR, 1, 65, 0, Face.DOWN.mask());
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        IndustrialNetwork n = registry.activate(owner, root);
        n.bind(owner, old);
        for (Node target : new Node[] { branch, end, sensor }) {
            n.bind(owner, target);
            n.setLoaded(target.id, true);
        }
        // Full cable limit, one pending rejoin besides the occupied site.
        Node pending = null;
        for (int i = 2; i < IndustrialNetwork.CABLE_LIMIT; i++) {
            pending = node(Kind.CABLE, i, 85, 0, 63);
            n.bind(owner, pending);
            if (i + 1 < IndustrialNetwork.CABLE_LIMIT) n.setLoaded(pending.id, true);
        }
        n.beginTopologyTick(1);
        Replacement offer = n.replacement(owner, owner, next);
        check(offer != null && !n.reconnectsReplacement(owner, branch, offer), "Other pending cable");
        n.setLoaded(pending.id, true);
        check(!n.reconnectsReplacement(owner, branch, offer), "Topology not ready");
        n.beginTopologyTick(2);
        check(
            !n.confirmedSplit(owner, branch) && !n.hasRoom(Kind.CABLE)
                && n.reconnectsReplacement(owner, branch, offer)
                && n.reconnectsReplacement(owner, sensor, offer),
            "Exact pending cable only, via reciprocal branch or cover at capacity");
        check(
            !n.reconnectsReplacement(visitor, branch, offer) && !n.reconnectsReplacement(owner, end, offer)
                && !n.reconnectsReplacement(owner, new Node(branch.id, branch.kind, branch.pos, branch.faces), offer),
            "Reject foreign, non-adjacent or reconstructed endpoint");
        n.unbind(owner, old.id);
        n.bind(owner, new Node(old.id, old.kind, old.pos, old.faces));
        n.beginTopologyTick(3);
        check(
            !n.reconnectsReplacement(owner, branch, offer) && !n.replaceEndpoint(owner, owner, next, offer),
            "Recreated reservation invalidates confirmation");
        offer = n.replacement(owner, owner, next);
        check(
            n.reconnectsReplacement(owner, branch, offer) && n.replaceEndpoint(owner, owner, next, offer),
            "Replace after new inspection");
        n.beginTopologyTick(4);
        check(
            n.connected(end.id) && n.connected(sensor.id)
                && n.node(branch.id) == branch
                && registry.find(owner, old) == null
                && registry.find(owner, next) == n
                && !n.hasRoom(Kind.CABLE)
                && !n.reconnectsReplacement(owner, branch, offer),
            "One slot reused, endpoint identities retained, no replay");
    }

    private static void isolatedBranch() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node first = node(Kind.CABLE, 1, 64, 0, 63), last = node(Kind.CABLE, 2, 64, 0, 63);
        Node branch = node(Kind.CABLE, 3, 64, 0, 63), terminal = node(Kind.TERMINAL, 4, 64, 0, 63);
        Node cover = node(Kind.SENSOR, 3, 65, 0, Face.DOWN.mask());
        int[] edits = { 0 };
        IndustrialNetwork n = new NetworkRegistry(() -> edits[0]++).activate(owner, root);
        n.beginTopologyTick(1);
        check(
            n.bindAdjacentCable(owner, owner, first) && n.bindAdjacentCable(owner, owner, last)
                && n.bindAdjacentCable(owner, owner, branch)
                && n.bindAdjacentTerminal(owner, owner, terminal)
                && n.bindAdjacentSensor(owner, owner, cover)
                && n.connected(cover.id),
            "Working cable branch");
        n.unbind(owner, first.id);
        n.unbind(owner, last.id);
        Node a = node(Kind.CABLE, 1, 64, 0, 63), b = node(Kind.CABLE, 2, 64, 0, 63);
        check(
            !n.reconnects(owner, a, Face.WEST, (side, target) -> true) && !n.confirmedSplit(owner, branch),
            "No preview while dirty");
        n.beginTopologyTick(2);
        check(
            n.confirmedSplit(owner, branch) && n.missingLinkCable(owner, branch) == null
                && n.cableNeighbor(owner, branch, Face.UP) == cover
                && n.cableNeighbor(owner, branch, Face.EAST) == terminal,
            "Double cut keeps local branch without break evidence");
        check(
            !n.reconnects(owner, a, Face.WEST, (side, target) -> true)
                && !n.reconnects(owner, b, Face.WEST, (side, target) -> true),
            "Neither replacement alone completes a two-cable route");
        int preview = edits[0];
        check(
            n.reconnectsThrough(owner, a, Face.WEST, b, (side, target) -> side == Face.EAST && target == branch)
                && !n.reconnectsThrough(visitor, a, Face.WEST, b, (s, t) -> true)
                && !n.reconnectsThrough(owner, a, Face.EAST, b, (s, t) -> true)
                && !n.reconnectsThrough(owner, a, Face.WEST, b, (s, t) -> false)
                && !n.reconnectsThrough(owner, a, Face.WEST, new Node(a.id, Kind.CABLE, b.pos, 63), (s, t) -> true)
                && !n.reconnectsThrough(
                    owner,
                    a,
                    Face.WEST,
                    new Node(b.id, Kind.CABLE, b.pos, Face.EAST.mask()),
                    (s, t) -> true)
                && !n.reconnectsThrough(
                    owner,
                    a,
                    Face.WEST,
                    new Node(b.id, Kind.CABLE, b.pos, Face.WEST.mask()),
                    (s, t) -> true)
                && edits[0] == preview
                && !n.connected(terminal.id),
            "Two reciprocal replacements, owner and both contacts required");
        n.setLoaded(branch.id, false);
        check(n.topologyReady() && !n.reconnectsThrough(owner, a, Face.WEST, b, (s, t) -> true), "Unloaded target");
        n.setLoaded(branch.id, true);
        check(n.topologyReady() && !n.reconnectsThrough(owner, a, Face.WEST, b, (s, t) -> {
            n.setLoaded(branch.id, false);
            return true;
        }), "The access check invalidated the target");
        n.setLoaded(branch.id, true);
        check(n.bindAdjacentCable(owner, owner, a) && n.topologyReady(), "Bind first replacement");
        int before = edits[0];
        check(
            n.reconnects(owner, b, Face.WEST, (side, target) -> side == Face.EAST && target == branch)
                && !n.reconnects(visitor, b, Face.WEST, (side, target) -> true)
                && !n.reconnects(owner, b, Face.EAST, (side, target) -> true)
                && !n.reconnects(owner, b, Face.WEST, (side, target) -> false)
                && !n.reconnects(
                    owner,
                    new Node(b.id, Kind.CABLE, b.pos, Face.WEST.mask()),
                    Face.WEST,
                    (side, target) -> true)
                && !n.reconnects(owner, new Node(cover.id, Kind.CABLE, b.pos, 63), Face.WEST, (side, target) -> true),
            "Only a free cable with authorized reciprocal contacts restores the isolated branch");
        check(edits[0] == before && n.freeSlots(owner).cables == 254 && !n.connected(cover.id), "Read-only preview");
        n.setLoaded(branch.id, false);
        check(n.topologyReady() && !n.reconnects(owner, b, Face.WEST, (side, target) -> true), "Pending branch");
        n.setLoaded(branch.id, true);
        check(
            n.bindAdjacentCable(owner, owner, b) && n.connected(terminal.id)
                && n.connected(cover.id)
                && n.node(branch.id) == branch
                && edits[0] == before + 1,
            "Only bind the remaining cable");
        n.beginTopologyTick(3);
        n.unbind(owner, a.id);
        check(
            n.topologyReady() && n.reconnects(owner, a, Face.WEST, (side, target) -> target == b)
                && a.pos.equals(n.missingLinkCable(owner, branch)),
            "MK I repair preserves the known single cut");
        for (int i = 0; i < IndustrialNetwork.CABLE_LIMIT - 2; i++) {
            Node spare = node(Kind.CABLE, i, 70, 0, 63);
            n.bind(owner, spare);
            n.setLoaded(spare.id, true);
        }
        check(
            n.topologyReady() && n.freeSlots(owner).cables == 0
                && !n.reconnects(owner, a, Face.WEST, (side, target) -> true),
            "No repair option at the cable limit");
        n.unbind(owner, b.id);
        check(
            n.topologyReady() && n.freeSlots(owner).cables == 1
                && !n.reconnectsThrough(owner, a, Face.WEST, b, (s, t) -> true),
            "Two replacements need two free slots");
    }

    private static void terminalCableProbe() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63), near = node(Kind.CABLE, 1, 64, 0, 63);
        Node far = node(Kind.CABLE, 2, 64, 0, 63), terminal = node(Kind.TERMINAL, 3, 64, 0, 63);
        Node other = node(Kind.TERMINAL, -1, 64, 0, 63);
        NetworkRegistry registry = new NetworkRegistry(() -> {});
        IndustrialNetwork n = registry.activate(owner, root);
        n.beginTopologyTick(1);
        check(
            n.bindAdjacentCable(owner, owner, near) && n.bindAdjacentCable(owner, owner, far)
                && n.bindAdjacentTerminal(owner, owner, terminal)
                && n.bindAdjacentTerminal(owner, owner, other)
                && n.connected(terminal.id),
            "Two live terminals without controller power");
        check(
            n.cableNeighbor(owner, near, Face.WEST) == root && n.cableNeighbor(owner, near, Face.EAST) == far
                && n.cableNeighbor(owner, far, Face.EAST) == terminal
                && n.cableNeighbor(owner, far, Face.UP) == null
                && n.towardController(owner, far) == Face.WEST,
            "Reciprocal unpowered junction and direction");
        for (Node invalid : new Node[] { terminal, root, new Node(far.id, Kind.CABLE, near.pos, 63),
            new Node(far.id, Kind.CABLE, far.pos, Face.WEST.mask()) }) {
            check(
                n.cableNeighbor(owner, invalid, Face.WEST) == null && n.towardController(owner, invalid) == null,
                "Only exact cables may report links");
        }
        check(
            n.cableNeighbor(visitor, far, Face.WEST) == null && n.towardController(visitor, far) == null,
            "No direction or neighbor for visitor");
        n.unbind(owner, near.id);
        check(
            n.missingLinkCable(owner, terminal) == null && n.missingLinkCable(owner, far) == null,
            "No location before traversal");
        check(
            n.towardController(owner, far) == null && n.cableNeighbor(owner, far, Face.EAST) == null,
            "No stale direction after a cut");
        n.beginTopologyTick(2);
        check(
            n.towardController(owner, far) == null && n.cableNeighbor(owner, far, Face.EAST) == terminal
                && n.cableNeighbor(owner, far, Face.WEST) == null,
            "Split branch keeps only local links");
        check(
            near.pos.equals(n.missingLinkCable(owner, terminal)) && n.missingLinkCable(owner, other) == null
                && n.missingLinkCable(visitor, terminal) == null
                && n.missingLinkCable(owner, new Node(terminal.id, Kind.TERMINAL, other.pos, 63)) == null,
            "Only the affected terminal and owner get the upstream position");
        check(
            near.pos.equals(n.missingLinkCable(owner, far)) && n.missingLinkCable(visitor, far) == null
                && n.missingLinkCable(owner, new Node(far.id, Kind.CABLE, far.pos, 1)) == null
                && n.missingLinkCable(owner, near) == null,
            "Private upstream location on the exact downstream cable");
        check(
            n.bindAdjacentCable(owner, owner, near) && n.connected(terminal.id)
                && n.missingLinkCable(owner, terminal) == null,
            "Rebind clears location");
        n.setLoaded(near.id, false);
        check(
            n.topologyReady() && n.missingLinkCable(owner, terminal) == null && n.missingLinkCable(owner, far) == null,
            "No coordinates on unload");
        check(
            n.cableNeighbor(owner, far, Face.WEST) == null && n.towardController(owner, far) == null
                && n.cableNeighbor(owner, near, Face.WEST) == null,
            "Offline cable hidden on both sides");
        n.setLoaded(near.id, true);
        check(n.connected(terminal.id), "Reloaded route");
        n.unbind(owner, near.id);
        n.unbind(owner, far.id);
        check(
            n.topologyReady() && n.confirmedTerminalSplit(owner, terminal)
                && n.missingLinkCable(owner, terminal) == null,
            "Two cuts cannot identify a repair point");
        check(n.bindAdjacentCable(owner, owner, near) && n.bindAdjacentCable(owner, owner, far), "Restore both cables");
        for (int x = 0; x <= 2; x++) {
            check(n.bindAdjacentCable(owner, owner, node(Kind.CABLE, x, 65, 0, 63)), "Bypass");
        }
        n.beginTopologyTick(3);
        check(
            n.towardController(owner, far) == Face.WEST && n.cableNeighbor(owner, far, Face.UP) != null,
            "Shortest hop despite the upper bypass being visited first");
        n.setLoaded(near.id, false);
        check(n.topologyReady() && n.towardController(owner, far) == Face.UP, "Follow the loaded bypass");
        n.setLoaded(near.id, true);
        check(n.topologyReady() && n.towardController(owner, far) == Face.WEST, "Return to the shorter route");
        n.beginTopologyTick(4);
        n.unbind(owner, near.id);
        check(
            n.connected(terminal.id) && n.missingLinkCable(owner, terminal) == null
                && n.missingLinkCable(owner, far) == null,
            "Bypass stays connected");
        n.unbind(owner, far.id);
        check(n.topologyReady() && far.pos.equals(n.missingLinkCable(owner, terminal)), "New cut after bypass");
        registry.activate(visitor, node(Kind.CONTROLLER, 2, 64, 0, 63));
        check(n.missingLinkCable(owner, terminal) == null, "Another network now occupies the repair position");
        n.deactivate();
        check(n.missingLinkCable(owner, terminal) == null, "No probe after shutdown");
    }

    private static void sharedBreaks() {
        UUID owner = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63), terminal = node(Kind.TERMINAL, 0, 63, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.setLoaded(root.id, true);
        n.bind(owner, terminal);
        n.setLoaded(terminal.id, true);
        Node[] cable = new Node[19];
        // Register the other branch first. A page-local filter would miss two matching rows.
        for (int i = 0; i < cable.length; i++) {
            int x = i == 0 ? -1 : i;
            cable[i] = node(Kind.CABLE, x, 64, 0, 63);
            Node sensor = node(Kind.SENSOR, x, 65, 0, Face.DOWN.mask());
            n.bind(owner, cable[i]);
            n.setLoaded(cable[i].id, true);
            n.bind(owner, sensor);
            n.setLoaded(sensor.id, true);
        }
        Node isolated = node(Kind.SENSOR, 25, 65, 0, Face.DOWN.mask());
        n.bind(owner, isolated);
        n.setLoaded(isolated.id, true);
        n.setPowered(true);
        n.beginTopologyTick(1);
        n.unbind(owner, cable[0].id);
        n.beginTopologyTick(2);
        n.unbind(owner, cable[1].id);
        n.beginTopologyTick(3);

        TerminalQuery all = TerminalQuery.select("", Filter.AT_BREAK, null);
        TerminalQuery east = TerminalQuery.select("1 64 0", Filter.AT_BREAK, null);
        TerminalQuery west = TerminalQuery.select("-1 64 0", Filter.AT_BREAK, Face.DOWN);
        java.util.function.Function<TerminalQuery, TerminalPage> read = q -> TerminalPage
            .read(n, owner, terminal.id, 0, 3, a -> true, q);
        check(
            read.apply(TerminalQuery.of("", State.DISCONNECTED)).total == 20 && read.apply(all).total == 19,
            "Generic disconnections have no repair address");
        TerminalPage page = read.apply(east), second = TerminalPage.read(n, owner, terminal.id, 1, 3, a -> true, east);
        check(
            page.total == 18 && page.rows.size() == 16
                && second.index == 1
                && second.rows.size() == 2
                && second.rows.get(1).x == 18,
            "Filter by the shared cable before pagination");
        for (TerminalPage part : new TerminalPage[] { page, second }) {
            byte[] bytes = new TerminalProtocol(13, 2, part).encode();
            check(
                bytes.length <= TerminalProtocol.MAX_BYTES && TerminalProtocol.decode(bytes).page.rows.stream()
                    .allMatch(
                        r -> r.state == State.DISCONNECTED && r.stored == -1
                            && r.capacity == -1
                            && r.removedCable.coordinates()
                                .equals(east.coordinates)),
                "Only matching breaks without EU");
        }
        check(
            read.apply(west).total == 1 && read.apply(west).rows.get(0).x == -1
                && read.apply(TerminalQuery.select("-1", Filter.AT_BREAK, null)).total == 1
                && read.apply(TerminalQuery.select("-1 64 0", Filter.AT_BREAK, Face.NORTH)).total == 0
                && read.apply(TerminalQuery.select("1 65 0", Filter.AT_BREAK, null)).total == 0,
            "Signed exact and partial cable addresses, host mismatch and face constraint");
        check(
            TerminalPage.read(n, UUID.randomUUID(), terminal.id, 0, 3, a -> true, east) == null
                && TerminalPage.read(n, owner, terminal.id, 0, 3, a -> a.pos.x != 5, east).total == 17,
            "Visitor and unverified host denied");
        n.setLoaded(n.sensorAt(2).id, false);
        check(read.apply(east).total == 17, "Unloaded sensor loses repair evidence");
        n.beginTopologyTick(4);
        check(n.bindAdjacentCable(owner, owner, cable[1]) && n.topologyReady(), "Repair the eastern line");
        TerminalPage shrunk = TerminalPage.read(n, owner, terminal.id, 1, 4, a -> true, east);
        check(shrunk.index == 0 && shrunk.total == 0 && read.apply(west).total == 1, "Independent repair and clamp");
        n.setPowered(false);
        check(read.apply(all).total == 0, "Lost power invalidates all break locations");
    }

    private static void returnToSearch(TerminalPage full, TerminalPage tail, TerminalPage hit) {
        TerminalFeed feed = new TerminalFeed();
        TerminalQuery original = TerminalQuery.select("65", Filter.NO_READING, Face.DOWN);
        TerminalQuery focus = TerminalQuery.select("1 64 0", Filter.AT_BREAK, null);
        feed.receive(new TerminalProtocol(17, 0, full), 0);
        feed.select(original);
        feed.request(0);
        feed.receive(new TerminalProtocol(17, 1, full), 10);
        check(feed.turn(1, 10) && !feed.focus(focus, 11), "Block focus while turning");
        feed.request(200);
        feed.receive(new TerminalProtocol(17, 2, tail), 210);
        check(
            feed.focus(focus, 211) && feed.detailTarget(0, 211) == null && !feed.back(212),
            "No stale data or premature return");
        byte[] request = feed.request(400);
        check(
            request[17] == 11 && focus.equals(TerminalProtocol.requestedQuery(request, 17, 2)) && !feed.back(401),
            "Break selection uses the existing bounded request");
        feed.receive(new TerminalProtocol(17, 3, hit), 405);
        check(
            feed.canReturn(406) && feed.back(407)
                && !feed.back(408)
                && original.equals(feed.query())
                && feed.request(599) == null,
            "One return restores all filters at the usual rate");
        check(original.equals(TerminalProtocol.requestedQuery(feed.request(600), 17, 3)), "Request fresh results");
        feed.receive(new TerminalProtocol(17, 4, full), 610);
        check(
            feed.visible(610) == null && feed.copyTarget(0, 610) == null
                && !feed.turn(1, 610)
                && feed.request(799) == null,
            "Hide intermediate first page");
        check(
            TerminalProtocol.requestedPage(feed.request(800), 17, 4, full.total) == 1 && feed.visible(801) == null,
            "Only request the original page after the fresh count arrives");
        feed.receive(new TerminalProtocol(17, 5, tail), 810);
        check(feed.visible(811).page == tail && !feed.canReturn(811), "Restored page two, no loop");
        check(feed.focus(focus, 812), "Drill in again");
        feed.request(1000);
        feed.receive(new TerminalProtocol(17, 6, hit), 1010);
        check(!feed.back(6010), "Expired response cannot start a return");
        feed.receive(new TerminalProtocol(17, 6, hit), 6020);
        check(feed.back(6021), "Live response restores the action");
        feed.request(6021);
        feed.receive(new TerminalProtocol(17, 7, hit), 6030);
        check(feed.visible(6031).page == hit && feed.request(6300) == null, "Removed page needs no second request");
        check(feed.focus(focus, 6301), "Focus before reset");
        feed.select(TerminalQuery.ALL);
        check(!feed.canReturn(6302), "Manual reset drops the return point");
    }

    private static void powerNavigation() {
        TerminalFeed feed = new TerminalFeed();
        TerminalPage.Location root = new TerminalPage.Location(-30, 65, 7);
        TerminalPage.Row host = new TerminalPage.Row(-28, 65, 7, 2, State.NO_POWER, -1, -1);
        java.util.function.Function<TerminalPage.Row, TerminalPage> single = row -> new TerminalPage(
            0,
            1,
            java.util.Collections.singletonList(row));
        TerminalPage page = single.apply(host);
        ControllerPower low = ControllerPower.read(true, false, 15);
        TerminalProtocol stop = new TerminalProtocol(53, 0, page, low, root);
        feed.receive(stop, 0);
        check(
            feed.stoppedController(0, 0) == stop && feed.canCopyController(0, stop, 1)
                && !feed.canCopyController(1, stop, 1)
                && !feed.canCopyController(-1, stop, 1)
                && !feed.canCopyController(0, stop, TerminalFeed.TIMEOUT_MS),
            "Only a visible stopped controller");
        TerminalProtocol disabled = new TerminalProtocol(53, 0, page, ControllerPower.disabled(8192), root);
        for (TerminalProtocol changed : new TerminalProtocol[] { disabled,
            new TerminalProtocol(53, 0, page, ControllerPower.read(true, false, 0), root),
            new TerminalProtocol(53, 0, page, ControllerPower.read(true, false, 16), root),
            new TerminalProtocol(53, 0, page, ControllerPower.read(true, true, 0), root),
            new TerminalProtocol(53, 0, page, low),
            new TerminalProtocol(53, 0, page, low, new TerminalPage.Location(-31, 65, 7)),
            new TerminalProtocol(
                53,
                0,
                single.apply(new TerminalPage.Row(-29, 65, 7, 2, State.NO_POWER, -1, -1)),
                low,
                root),
            new TerminalProtocol(
                53,
                0,
                single.apply(new TerminalPage.Row(-28, 65, 7, 3, State.NO_POWER, -1, -1)),
                low,
                root),
            new TerminalProtocol(
                53,
                0,
                single.apply(new TerminalPage.Row(-28, 65, 7, 2, State.WAITING, -1, -1)),
                low,
                root) }) {
            feed.receive(changed, 5010);
            check(!feed.canCopyController(0, stop, 5010), "Reject old controller, balance, state or sensor");
        }
        feed.receive(TerminalProtocol.decode(disabled.encode()), 5020);
        check(feed.canCopyController(0, disabled, 5021), "Disabled even with a full buffer and fresh packet");
        TerminalQuery original = TerminalQuery.select("-28", Filter.EMPTY_BUFFER, Face.NORTH);
        feed.select(original);
        check(!feed.canCopyController(0, disabled, 5022) && feed.request(5022) != null, "Search hides stopped MK I");
        TerminalPage empty = new TerminalPage(0, 0, java.util.Collections.emptyList());
        IndustrialNetwork.FreeSlots slots = new IndustrialNetwork.FreeSlots(255, 31, 3, 0);
        TerminalProtocol noMatch = new TerminalProtocol(53, 1, empty, low, root, slots);
        feed.receive(noMatch, 5030);
        check(
            feed.powerSearchTarget(5030) == noMatch && !feed.focusUnpowered(noMatch, 5030 + TerminalFeed.TIMEOUT_MS),
            "Expired search cannot open the outage list");
        for (TerminalProtocol other : new TerminalProtocol[] { new TerminalProtocol(53, 1, empty, low, root),
            new TerminalProtocol(53, 1, empty, low, root, new IndustrialNetwork.FreeSlots(255, 32, 3, 0)),
            new TerminalProtocol(53, 1, empty, low, root, new IndustrialNetwork.FreeSlots(255, 31, 3, 1)),
            new TerminalProtocol(53, 1, empty, ControllerPower.read(true, false, 128), root, slots),
            new TerminalProtocol(53, 1, page, low, root, slots) }) {
            feed.receive(other, 10040);
            check(
                feed.powerSearchTarget(10040) == null && !feed.focusUnpowered(noMatch, 10040),
                "Need empty results, loaded sensors and a current outage");
        }
        feed.receive(TerminalProtocol.decode(noMatch.encode()), 10050);
        check(
            feed.focusUnpowered(noMatch, 10051) && !feed.focusUnpowered(noMatch, 10051)
                && TerminalQuery.of("", State.NO_POWER)
                    .equals(TerminalProtocol.requestedQuery(feed.request(10051), 53, 1)),
            "One state request without the coordinate and face constraints");
        feed.receive(new TerminalProtocol(53, 2, empty, low, root, slots), 10060);
        check(
            feed.powerSearchTarget(10060) == null && feed.back(10060) && original.equals(feed.query()),
            "No recursive query when disconnected, restore original constraints");
    }

    private static void chargeNavigation() {
        TerminalFeed feed = new TerminalFeed();
        TerminalPage.Row empty = new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 0, 128);
        TerminalPage.Row charged = new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 1, 128);
        java.util.function.Function<TerminalPage.Row, TerminalPage> single = row -> new TerminalPage(
            0,
            1,
            java.util.Collections.singletonList(row));
        for (TerminalPage.Row changed : new TerminalPage.Row[] { new TerminalPage.Row(3, 65, 0, 2, State.IDLE, 0, 128),
            new TerminalPage.Row(2, 65, 0, 4, State.IDLE, 0, 128),
            new TerminalPage.Row(2, 65, 0, 2, State.ACTIVE, 0, 128),
            new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 0, 256),
            new TerminalPage.Row(2, 65, 0, 2, State.STALE, -1, -1), charged }) {
            feed.receive(new TerminalProtocol(52, 0, single.apply(changed)), 0);
            check(!feed.focusCharge(0, empty, 1) && feed.request(1) == null, "Changed or refilled empty buffer");
        }
        for (TerminalPage.Row missing : new TerminalPage.Row[] { new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 0, 0),
            new TerminalPage.Row(2, 65, 0, 2, State.NO_POWER, -1, -1) }) {
            feed.receive(new TerminalProtocol(52, 0, single.apply(missing)), 1);
            check(feed.chargeTarget(missing) == null && !feed.focusCharge(0, missing, 2), "No usable capacity");
        }
        TerminalQuery original = TerminalQuery.select("65", Filter.EMPTY_BUFFER, Face.NORTH);
        TerminalQuery allEmpty = TerminalQuery.select("", Filter.EMPTY_BUFFER, null);
        TerminalQuery ranked = TerminalQuery.select("", Filter.LOWEST_CHARGE, null);
        feed.select(original);
        feed.request(5);
        feed.receive(new TerminalProtocol(52, 1, single.apply(empty)), 10);
        check(!feed.focusCharge(0, empty, 10 + TerminalFeed.TIMEOUT_MS), "Expired zero");
        feed.receive(
            new TerminalProtocol(52, 1, single.apply(new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 0, 128))),
            5020);
        check(
            !feed.focusCharge(0, null, 5020) && !feed.focusCharge(1, empty, 5020)
                && !feed.focusCharge(0, charged, 5020)
                && feed.focusCharge(0, empty, 5020)
                && allEmpty.equals(TerminalProtocol.requestedQuery(feed.request(5020), 52, 1))
                && !feed.focusCharge(0, empty, 5021),
            "Same empty reading clears only the search constraints");
        feed.receive(new TerminalProtocol(52, 2, single.apply(empty)), 5030);
        check(
            feed.chargeTarget(empty) == null && !feed.focusCharge(0, empty, 5030)
                && feed.back(5030)
                && original.equals(TerminalProtocol.requestedQuery(feed.request(5220), 52, 2)),
            "No recursive empty filter, restore address and face");
        feed.receive(new TerminalProtocol(52, 3, single.apply(empty)), 5230);
        feed.select(TerminalQuery.ALL);
        feed.request(5420);
        TerminalPage.Row running = new TerminalPage.Row(2, 65, 0, 2, State.ACTIVE, 19, 128);
        feed.receive(new TerminalProtocol(52, 4, single.apply(running)), 5430);
        check(
            !feed.focusCharge(0, new TerminalPage.Row(2, 65, 0, 2, State.ACTIVE, 20, 128), 5430)
                && feed.focusCharge(0, running, 5430)
                && feed.request(5619) == null
                && ranked.equals(TerminalProtocol.requestedQuery(feed.request(5620), 52, 4)),
            "Rank current positive readings at the normal request rate");
        feed.receive(new TerminalProtocol(52, 5, single.apply(running)), 5630);
        check(
            feed.chargeTarget(running) == null && !feed.focusCharge(0, running, 5630)
                && feed.back(5630)
                && feed.query()
                    .equals(TerminalQuery.ALL),
            "No recursive ranking");
    }

    private static void statusNavigation() {
        TerminalFeed feed = new TerminalFeed();
        TerminalPage.Row idle = new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 15, 128);
        TerminalPage.Row refreshed = new TerminalPage.Row(2, 65, 0, 2, State.IDLE, 31, 128);
        TerminalPage.Row cold = new TerminalPage.Row(2, 65, 0, 2, State.NO_POWER, -1, -1);
        java.util.function.Function<TerminalPage.Row, TerminalPage> single = row -> new TerminalPage(
            0,
            1,
            java.util.Collections.singletonList(row));
        for (TerminalPage.Row changed : new TerminalPage.Row[] { new TerminalPage.Row(3, 65, 0, 2, State.IDLE, 15, 128),
            new TerminalPage.Row(2, 65, 0, 4, State.IDLE, 15, 128), cold }) {
            feed.receive(new TerminalProtocol(51, 0, single.apply(changed)), 0);
            check(!feed.focusState(0, idle, 1) && feed.request(1) == null, "Replaced row cannot select prior state");
        }
        feed.receive(new TerminalProtocol(51, 0, single.apply(cold), ControllerPower.read(true, false, 128)), 5);
        check(!feed.focusState(0, cold, 6), "Waiting for the first paid tick");
        TerminalPage.Row split = new TerminalPage.Row(
            2,
            65,
            0,
            2,
            State.DISCONNECTED,
            -1,
            -1,
            -1,
            new TerminalPage.Location(new Pos(0, 2, 65, -1)));
        feed.receive(new TerminalProtocol(51, 0, single.apply(split)), 7);
        check(!feed.focusState(0, split, 8), "Cable action takes precedence");
        TerminalPage page = single.apply(refreshed);
        feed.receive(new TerminalProtocol(51, 0, page), 10);
        check(!feed.focusState(0, idle, 5010) && !feed.canReturn(5010), "No expired status shortcut");
        feed.receive(new TerminalProtocol(51, 0, page), 5020);
        TerminalQuery byState = TerminalQuery.of("", State.IDLE);
        check(
            !feed.focusState(1, idle, 5020) && feed.focusState(0, idle, 5020)
                && !feed.focusState(0, idle, 5020)
                && feed.visible(5020) == null
                && byState.equals(TerminalProtocol.requestedQuery(feed.request(5020), 51, 0)),
            "Fresh EU, same state");
        feed.receive(new TerminalProtocol(51, 1, page), 5030);
        check(!feed.focusState(0, idle, 5030), "No self-navigation");
        // Five actions in all. The oldest return point must drop out.
        TerminalQuery host = TerminalQuery.of(idle.coordinates(), null);
        TerminalQuery face = TerminalQuery.select(idle.coordinates(), Filter.ALL, Face.NORTH);
        TerminalQuery[] route = { byState, host, face, byState, host };
        int seq = 1;
        for (int i = 1; i < route.length; i++) {
            long now = 5020 + seq * 200;
            check(feed.focus(route[i], now) && !feed.back(now) && feed.request(now) != null, "Nested focus");
            feed.receive(new TerminalProtocol(51, ++seq, page), now + 1);
        }
        for (int i = route.length - 2; i >= 0; i--) {
            long now = 5020 + seq * 200;
            check(
                feed.back(now) && !feed.back(now)
                    && feed.visible(now) == null
                    && route[i].equals(TerminalProtocol.requestedQuery(feed.request(now), 51, seq)),
                "Return once to each recent query in reverse order");
            feed.receive(new TerminalProtocol(51, ++seq, page), now + 1);
        }
        check(
            !feed.back(6900) && feed.query()
                .equals(byState),
            "History stops after four returns");
        check(feed.focus(host, 6900) && feed.request(7020) != null, "Focus after return");
        feed.receive(new TerminalProtocol(51, ++seq, page), 7030);
        check(feed.focus(face, 7040), "Second level before manual edit");
        feed.select(host);
        check(feed.visible(7041) != null && !feed.canReturn(7041), "Manual selection clears all levels");
    }

    private static void terminalSelectors(TerminalProtocol initial) {
        for (State state : State.values()) {
            TerminalQuery single = TerminalQuery.of("", state);
            byte[] request = initial.request(single);
            check(
                request[17] == state.ordinal() + 1 && single.equals(TerminalProtocol.requestedQuery(request, 17, 0)),
                "Keep single-state query selectors");
            for (State candidate : State.values()) {
                if (single.filter.matches(candidate, null) != (state == candidate)) throw new AssertionError(state);
            }
            check(
                Filter.NO_READING.matches(state, null) == (state != State.ACTIVE && state != State.IDLE),
                "Missing-reading group " + state);
        }
        TerminalQuery query = TerminalQuery.select(" -1  65 0 ", Filter.NO_READING, Face.WEST);
        byte[] bytes = initial.request(query);
        check(
            bytes[17] == 0x5a && query.equals(TerminalProtocol.requestedQuery(bytes, 17, 0))
                && TerminalProtocol.requestedQuery(bytes, 18, 0) == null
                && TerminalProtocol.requestedQuery(bytes, 17, 1) == null,
            "Bound combined selector to opening and sequence");
        check(
            !query.equals(TerminalQuery.select(query.coordinates, Filter.ALL, Face.WEST))
                && !query.equals(TerminalQuery.select(query.coordinates, Filter.NO_READING, Face.NORTH)),
            "Either selection invalidates visible data");
        int accepted = 0;
        for (int code = 0; code <= 255; code++) {
            bytes[17] = (byte) code;
            TerminalQuery decoded = TerminalProtocol.requestedQuery(bytes, 17, 0);
            if ((code >>> 4) > 6) {
                if (decoded != null) throw new AssertionError("Invalid selector " + code);
            } else {
                if (decoded == null || !java.util.Arrays.equals(initial.request(decoded), bytes))
                    throw new AssertionError("Lost selector " + code);
                accepted++;
            }
        }
        check(accepted == 112 && Filter.values().length == 16, "Sixteen filters exhaust the low nibble");
        check(
            Filter.AT_BREAK.ordinal() == 11 && Filter.EMPTY_BUFFER.ordinal() == 12
                && Filter.LOWEST_CHARGE.ordinal() == 13
                && Filter.NEAREST.ordinal() == 14
                && Filter.MULTI_COVER.ordinal() == 15,
            "Keep wire selectors independent of button order");
    }

    private static void checkNearest(IndustrialNetwork network, UUID owner, Node local, Node remote) {
        TerminalQuery nearest = TerminalQuery.select("", Filter.NEAREST, null);
        Set<UUID> visited = new HashSet<>();
        TerminalPage first = TerminalPage.read(network, owner, remote.id, 0, 15, sensor -> {
            if (!visited.add(sensor.id)) throw new AssertionError("Repeated verification");
            return sensor.pos.x != 2;
        }, nearest);
        TerminalPage tail = TerminalPage.read(network, owner, remote.id, 1, 15, sensor -> sensor.pos.x != 2, nearest);
        check(visited.size() == 24 && first.total == 23 && tail.rows.size() == 7, "Rank verified hosts once");
        check(
            first.rows.get(0).x == 23 && first.rows.get(1).x == 22
                && first.rows.get(2).x == 24
                && first.rows.get(15).x == 9
                && tail.rows.get(0).x == 8
                && tail.rows.get(6).x == 1,
            "Nearest across pages from the open terminal, stable at equal distance");
        TerminalPage other = TerminalPage.read(network, owner, local.id, 0, 15, a -> true, nearest);
        check(other.rows.get(0).x == 1 && other.rows.get(0).capacity == 0, "Live machines need no energy storage");
        TerminalQuery partial = TerminalQuery.select("2", Filter.NEAREST, Face.DOWN);
        visited.clear();
        TerminalPage matches = TerminalPage.read(network, owner, remote.id, 1, 15, sensor -> {
            visited.add(sensor.id);
            return sensor.pos.x != 23;
        }, partial);
        check(
            visited.size() == 7 && matches.index == 0
                && matches.total == 6
                && matches.rows.get(0).x == 22
                && matches.rows.get(1).x == 24,
            "Narrow before verifying, omit the rejected closest host and clamp page");
        check(
            TerminalPage.read(network, owner, remote.id, 0, 115, a -> true, nearest).total == 0,
            "No expired locations");
    }

    private static void sharedCoverHosts() {
        UUID owner = UUID.randomUUID(), visitor = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, -1, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.bind(owner, terminal);
        n.setLoaded(root.id, true);
        n.setLoaded(terminal.id, true);
        // Declare every second face beyond page one. The first north face is offline.
        for (int x = 1; x <= 16; x++) {
            Node cable = node(Kind.CABLE, x, 64, 0, 63), down = node(Kind.SENSOR, x, 65, 0, Face.DOWN.mask());
            n.bind(owner, cable);
            n.bind(owner, down);
            n.setLoaded(cable.id, true);
            n.setLoaded(down.id, true);
        }
        Node last = null;
        for (int x = 1; x <= 9; x++) {
            last = node(Kind.SENSOR, x, 65, 0, Face.NORTH.mask());
            n.bind(owner, last);
            if (x != 1) n.setLoaded(last.id, true);
        }
        n.beginTopologyTick(1);
        n.beginTopologyTick(2);
        n.setPowered(true);
        n.poll(3, 2, a -> new Reading(false, 17, 128));
        TerminalQuery shared = TerminalQuery.select("", Filter.MULTI_COVER, null);
        check(
            n.reservedSensorHosts(visitor) == -1 && TerminalPage.read(
                n,
                visitor,
                terminal.id,
                0,
                3,
                a -> { throw new AssertionError("Private sensor lookup"); },
                shared) == null,
            "Private host grouping");
        java.util.List<Node> before = n.boundNodes();
        java.util.function.BiFunction<TerminalQuery, Integer, TerminalPage> read = (q, page) -> TerminalPage
            .read(n, owner, terminal.id, page, 3, a -> {
                if (!n.isLoaded(a.id) || a.pos.x > 9) throw new AssertionError("Unnecessary lookup");
                return a.pos.x != 2;
            }, q);
        TerminalPage first = read.apply(shared, 0), tail = read.apply(shared, 1);
        check(
            first.total == 18 && first.rows.size() == 16
                && tail.rows.size() == 2
                && first.rows.get(0).stored == 17
                && first.rows.get(1).state == State.UNAVAILABLE
                && first.rows.get(1).stored == -1
                && first.rows.get(9).state == State.UNLOADED
                && tail.rows.get(1).x == 9
                && tail.rows.get(1).state == State.DISCONNECTED,
            "Shared positions retain independent readings and failures across pages");
        TerminalQuery down = TerminalQuery.select("1 65 0", Filter.MULTI_COVER, Face.DOWN);
        check(
            read.apply(down, 1).total == 1 && read.apply(down, 0).rows.get(0).x == 1
                && read.apply(TerminalQuery.select("10 65 0", Filter.MULTI_COVER, null), 0).total == 0,
            "Apply exact address and face after checking all reservations");
        check(
            before.equals(n.boundNodes()) && n.reservedSensorHosts(owner) == 16 && n.freeSlots(owner).sensors == 7,
            "Nine extra slots without changing declarations");
        n.unbind(owner, last.id);
        n.beginTopologyTick(4);
        n.beginTopologyTick(5);
        TerminalPage refreshed = TerminalPage.read(n, owner, terminal.id, 1, 5, a -> true, shared);
        check(
            refreshed.index == 0 && refreshed.total == 16
                && refreshed.rows.stream()
                    .noneMatch(r -> r.x == 9)
                && n.reservedSensorHosts(owner) == 16
                && n.freeSlots(owner).sensors == 8,
            "Refresh drops both rows and clamps after releasing one face");
        n.deactivate();
        check(n.reservedSensorHosts(owner) == -1, "Cold controller hides host count");
    }

    private static void terminalCharge() {
        UUID owner = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        Node terminal = node(Kind.TERMINAL, -1, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        n.setLoaded(root.id, true);
        n.bind(owner, terminal);
        n.setLoaded(terminal.id, true);
        for (int x = 1; x <= 24; x++) {
            Node cable = node(Kind.CABLE, x, 64, 0, 63), sensor = node(Kind.SENSOR, x, 65, 0, Face.DOWN.mask());
            n.bind(owner, cable);
            n.bind(owner, sensor);
            n.setLoaded(cable.id, true);
            n.setLoaded(sensor.id, true);
        }
        Node remote = new Node(UUID.randomUUID(), Kind.TERMINAL, new Pos(0, 23, 64, -1), 63);
        n.bind(owner, remote);
        n.setLoaded(remote.id, true);
        n.beginTopologyTick(1);
        n.beginTopologyTick(2);
        n.setPowered(true);
        TerminalQuery empty = TerminalQuery.select("", Filter.EMPTY_BUFFER, null);
        TerminalQuery lowest = TerminalQuery.select("", Filter.LOWEST_CHARGE, null);
        java.util.function.BiFunction<TerminalQuery, Integer, TerminalPage> read = (q, page) -> TerminalPage
            .read(n, owner, terminal.id, page, 15, a -> a.pos.x != 2, q);
        check(read.apply(empty, 0).total == 0 && read.apply(lowest, 0).total == 0, "No samples yet");
        long max = Long.MAX_VALUE;
        for (int tick = 3; tick < 15; tick++) n.poll(tick, 2, a -> {
            switch (a.pos.x) {
                case 1:
                    return new Reading(false, 0, 0);
                case 3:
                    return new Reading(true, 1, 2);
                case 4:
                    return new Reading(false, 50, 100);
                case 5:
                    return new Reading(false, max - 1, max);
                case 6:
                    return new Reading(true, max - 2, max - 1);
                case 7:
                    return new Reading(true, 5, 20);
                default:
                    return new Reading(a.pos.x % 2 == 0, 0, 8192);
            }
        });
        TerminalPage zero = read.apply(empty, 0), tail = read.apply(empty, 1);
        check(
            zero.total == 17 && zero.rows.size() == 16
                && zero.rows.get(0).x == 8
                && zero.rows.get(0).state == State.ACTIVE
                && zero.rows.get(1).state == State.IDLE
                && tail.rows.size() == 1
                && tail.rows.get(0).x == 24,
            "Exclude 0/0 and rejected host before paginating empty buffers");
        checkNearest(n, owner, terminal, remote);
        for (Filter filter : new Filter[] { Filter.EMPTY_BUFFER, Filter.LOWEST_CHARGE, Filter.NEAREST }) {
            TerminalQuery exact = TerminalQuery.select("24 65 0", filter, Face.DOWN);
            check(
                read.apply(exact, 0).total == 1
                    && read.apply(TerminalQuery.select("24 65 0", filter, Face.NORTH), 0).total == 0,
                "Live selection with exact address and face");
            check(
                TerminalPage.read(n, UUID.randomUUID(), terminal.id, 0, 15, a -> true, exact) == null,
                "Private machine search");
            check(
                TerminalPage.read(n, owner, terminal.id, 0, 114, a -> true, exact).total == 1
                    && TerminalPage.read(n, owner, terminal.id, 0, 115, a -> true, exact).total == 0,
                "Drop expired readings after tick 100");
        }
        TerminalPage first = read.apply(lowest, 0), second = read.apply(lowest, 1);
        check(
            first.total == 22 && first.rows.get(0).x == 8 && first.rows.get(15).x == 23,
            "Prioritize the least charged across the entire result set");
        int[] order = { 24, 7, 3, 4, 6, 5 };
        TerminalPage decoded = TerminalProtocol.decode(new TerminalProtocol(17, 1, second).encode()).page;
        check(decoded.rows.size() == order.length, "Charge page size");
        for (int i = 0; i < order.length; i++)
            check(decoded.rows.get(i).x == order[i], "Stable fractions, including sub-ulp differences at " + i);
        check(
            TerminalPage.read(n, owner, terminal.id, 0, 15, a -> true).rows.get(0).x == 1,
            "Ranking did not reorder declarations");
        for (int tick = 16; tick <= 27; tick++) n.poll(tick, 2, a -> new Reading(false, 1, 1_000_000));
        check(
            TerminalPage.read(n, owner, terminal.id, 1, 27, a -> true, empty).total == 0,
            "A single EU removes the match even when rounded down to zero percent");
        n.setPowered(false);
        check(
            TerminalPage.read(n, owner, terminal.id, 0, 28, a -> true, lowest).total == 0
                && TerminalPage.read(n, owner, terminal.id, 0, 28, a -> true, empty).total == 0,
            "No power is not a zero reading");
    }

    private static void terminalFilters(IndustrialNetwork network, UUID owner, UUID endpoint, TerminalPage full) {
        TerminalQuery match = TerminalQuery.of("  32   65 0 ", State.WAITING);
        TerminalPage hit = TerminalPage.read(network, owner, endpoint, 0, 10, a -> true, match);
        check(hit.total == 1 && hit.rows.get(0).x == 32, "Search includes sensors beyond first page");
        check(
            TerminalPage.read(network, owner, endpoint, 0, 10, a -> true, TerminalQuery.of("32", State.ACTIVE)).total
                == 0,
            "Combined search and status");
        int[] visits = { 0 };
        TerminalPage tail = TerminalPage.read(network, owner, endpoint, 1, 10, a -> {
            visits[0]++;
            return true;
        }, TerminalQuery.of("", State.WAITING));
        check(
            tail.total == 30 && tail.index == 1
                && tail.rows.size() == 14
                && tail.rows.get(0).x == 19
                && visits[0] == 32,
            "Filter before pagination, bounded checks");
        TerminalPage reduced = TerminalPage
            .read(network, owner, endpoint, 1, 10, a -> true, TerminalQuery.of("", State.ACTIVE));
        check(reduced.index == 0 && reduced.total == 2, "Adjust shrinking page");
        check(
            TerminalPage.read(network, owner, endpoint, 0, 10, a -> false, TerminalQuery.of("", State.ACTIVE)).total
                == 0,
            "Filter uses verified state");
        check(
            TerminalPage.read(network, owner, endpoint, 0, 111, a -> true, TerminalQuery.of("", State.STALE)).total
                == 2,
            "Expired readings filter");
        check(
            TerminalPage.read(network, UUID.randomUUID(), endpoint, 0, 10, a -> { throw new AssertionError(); }, match)
                == null,
            "Unauthorized filter");
        check(
            TerminalQuery.of("-44  65", null)
                .matches(new Pos(0, -44, 65, 3)),
            "Negative coordinate");
        TerminalQuery address = TerminalQuery.of(" 1  64 2 ", null);
        check(address.matches(new Pos(0, 1, 64, 2)), "Full address");
        check(!address.matches(new Pos(0, 11, 64, 23)), "Exclude overlapping digits");
        check(!address.matches(new Pos(0, -1, 64, 2)), "Preserve sign");
        check(
            TerminalQuery.of("1 64", null)
                .matches(new Pos(0, 11, 64, 23)),
            "Keep partial search");
        check(
            TerminalQuery.of(".*", null) == null && TerminalQuery.of("1\n2", null) == null
                && TerminalQuery.of(null, null) == null,
            "Only literal coordinates");
        String boundary = "12345678901234567890123456789012";
        check(TerminalQuery.of(boundary + "3", null) == null, "Query text cap");
        TerminalProtocol initial = new TerminalProtocol(17, 0, full);
        terminalSelectors(initial);
        TerminalQuery missing = TerminalQuery.select("", Filter.NO_READING, Face.DOWN);
        TerminalPage mixed = TerminalPage.read(network, owner, endpoint, 0, 111, a -> a.pos.x != 1, missing);
        check(
            mixed.total == 32 && mixed.rows.get(0).state == State.UNAVAILABLE
                && mixed.rows.get(1).state == State.STALE
                && mixed.rows.get(1).staleTicks == 101
                && mixed.rows.get(2).state == State.WAITING
                && mixed.rows.stream()
                    .allMatch(r -> r.stored == -1 && r.capacity == -1),
            "Revalidate before grouping missing readings, preserve reasons and hide EU");
        check(
            TerminalPage.read(network, owner, endpoint, 1, 10, a -> true, missing).rows.get(0).x == 19,
            "Fresh sensors leave the group before pagination");
        check(
            TerminalPage.read(
                network,
                owner,
                endpoint,
                0,
                10,
                a -> { throw new AssertionError(); },
                TerminalQuery.select("", Filter.NO_READING, Face.NORTH)).total == 0,
            "Skip other faces before verification");
        TerminalQuery beyond = TerminalQuery.select("32 65 0", Filter.NO_READING, Face.DOWN);
        check(
            TerminalPage.read(network, owner, endpoint, 0, 10, a -> true, beyond).total == 1,
            "Exact address on second page with matching face and no reading");
        check(
            TerminalPage.read(network, UUID.randomUUID(), endpoint, 0, 10, a -> { throw new AssertionError(); }, beyond)
                == null,
            "Private grouped query");
        byte[] bytes = initial.request(TerminalQuery.of(boundary, State.STALE));
        check(
            bytes.length == 50 && TerminalProtocol.requestedQuery(bytes, 17, 0).coordinates.equals(boundary),
            "Maximum query length");
        check(
            TerminalProtocol.requestedQuery(bytes, 18, 0) == null
                && TerminalProtocol.requestedQuery(bytes, 17, 1) == null,
            "Foreign and replayed filter");
        for (int i = 0; i < bytes.length; i++) {
            byte[] truncated = java.util.Arrays.copyOf(bytes, i);
            if (TerminalProtocol.requestedQuery(truncated, 17, 0) != null
                || TerminalProtocol.requestedPage(truncated, 17, 0, 32) != -1)
                throw new AssertionError("Truncated query accepted at " + i);
        }
        check(TerminalProtocol.requestedQuery(java.util.Arrays.copyOf(bytes, 51), 17, 0) == null, "Oversized query");
        bytes[17] = 127;
        check(TerminalProtocol.requestedQuery(bytes, 17, 0) == null, "Unknown state");
        bytes[17] = 0;
        bytes[18] = (byte) 0xff;
        check(TerminalProtocol.requestedQuery(bytes, 17, 0) == null, "Non-ASCII payload");
        TerminalFeed feed = new TerminalFeed();
        feed.receive(initial, 0);
        check(feed.copyTarget(0, 0) == full.rows.get(0), "First visible host");
        feed.select(match);
        check(feed.copyTarget(0, 0) == null, "No copy while editing");
        check(feed.visible(0) == null && !feed.turn(1, 0), "Hide old page while changing filters");
        check(match.equals(TerminalProtocol.requestedQuery(feed.request(0), 17, 0)), "Request selected filter");
        feed.select(TerminalQuery.of("99", null));
        feed.select(TerminalQuery.ALL);
        feed.receive(initial, 50);
        check(feed.request(250) == null && feed.visible(250) == null, "Coalesce edits until acknowledgement");
        feed.receive(new TerminalProtocol(17, 1, hit), 300);
        check(
            feed.visible(300) == null
                && TerminalQuery.ALL.equals(TerminalProtocol.requestedQuery(feed.request(300), 17, 1)),
            "Discard superseded result and reset");
        TerminalProtocol reset = new TerminalProtocol(17, 2, full);
        feed.receive(reset, 350);
        check(
            feed.visible(350) == reset && !feed.turn(2, 350)
                && !feed.turn(-1, 350)
                && feed.turn(1, 350)
                && !feed.turn(1, 351)
                && feed.detailTarget(0, 351) == null,
            "Hold one early click, hide row details");
        check(
            feed.request(499) == null && TerminalProtocol.requestedPage(feed.request(500), 17, 2, 32) == 1
                && feed.request(501) == null
                && !feed.turn(1, 501),
            "Queued page respects the five per second cap");
        check(feed.detailTarget(0, 501) == null, "Pending navigation hides details");
        returnToSearch(full, tail, hit);
        check(feed.visible(501) == reset && feed.copyTarget(0, 501) == null, "Do not copy while turning pages");
        feed.receive(new TerminalProtocol(17, 3, tail), 550);
        check(
            feed.copyTarget(0, 550) == tail.rows.get(0) && feed.copyTarget(14, 550) == null,
            "Resolve the new slot and reject empty rows");
        check(feed.turn(-1, 551), "Previous page requested");
        feed.receive(new TerminalProtocol(18, 3, full), 5400);
        feed.receive(reset, 5401);
        check(feed.copyTarget(0, 5550) == null, "Do not copy interrupted data");
        check(
            feed.visible(5549).page == tail && feed.visible(5550) == null
                && feed.interrupted(5550)
                && !feed.turn(-1, 5550),
            "Interrupted channel hides data, replays do not refresh it");
        feed.receive(new TerminalProtocol(17, 3, reduced), 5600);
        check(feed.visible(5600).page == reduced && !feed.interrupted(5600), "Resume on live update");
        feed.receive(new TerminalProtocol(17, 3, tail), 5601);
        check(feed.request(5601) == null && feed.turn(-1, 5602), "Discard click after timeout");
        feed.select(match);
        feed.select(TerminalQuery.ALL);
        check(feed.request(5603) == null && feed.turn(-1, 5604), "Search edit cancels pending click");
        feed.receive(new TerminalProtocol(17, 3, full), 5605);
        check(feed.turn(1, 5606), "Current page cancels queued turn");
        feed.receive(new TerminalProtocol(17, 3, reduced), 5607);
        feed.receive(new TerminalProtocol(17, 3, full), 5608);
        check(feed.request(5609) == null && feed.detailTarget(0, 5609) != null, "Removed page stays cancelled");
    }

    private static void terminalDetails(TerminalPage broken, TerminalPage expired) {
        byte[] cut = new TerminalProtocol(7, 0, broken).encode();
        byte[] age = new TerminalProtocol(7, 0, expired).encode();
        TerminalFeed feed = new TerminalFeed();
        feed.receive(TerminalProtocol.decode(cut), 0);
        TerminalPage.Row row = feed.detailTarget(0, 0);
        check(
            cut.length == 48 && row.stored == -1
                && row.capacity == -1
                && row.staleTicks == -1
                && "1 64 0".equals(row.removedCable.coordinates()),
            "Only the cable hint crosses the wire");
        feed.receive(TerminalProtocol.decode(age), 25);
        row = feed.detailTarget(0, 25);
        check(
            age.length == 48 && row.stored == -1
                && row.capacity == -1
                && row.removedCable == null
                && row.staleTicks == 101
                && feed.copyTarget(0, 25) == null,
            "Same slot now shows only age");
        check(feed.detailTarget(0, 5025) == null, "Expired view hides details");
        feed.receive(TerminalProtocol.decode(cut), 5100);
        feed.select(TerminalQuery.of("", State.STALE));
        check(feed.detailTarget(0, 5100) == null, "A changed filter hides cable details");
        byte[] bad = cut.clone();
        bad[39] = (byte) 255;
        bad[38] = 1;
        check(TerminalProtocol.decode(bad) == null, "Invalid cable height");
        bad = cut.clone();
        bad[47] = 0;
        check(TerminalProtocol.decode(bad) == null, "Invalid cable padding");
        bad = age.clone();
        bad[39] = 100;
        check(TerminalProtocol.decode(bad) == null, "Reject unexpired age");
        bad = age.clone();
        bad[47] = 1;
        check(TerminalProtocol.decode(bad) == null, "Unexpected data after age");
        for (byte[] packet : new byte[][] { cut, age }) {
            check(TerminalProtocol.decode(java.util.Arrays.copyOf(packet, 47)) == null, "Truncated detail");
            packet[31] = (byte) (0x40 | State.ACTIVE.ordinal());
            check(TerminalProtocol.decode(packet) == null, "Active rows cannot carry diagnostics");
        }
    }

    private static void terminalCoordinates() {
        TerminalFeed feed = new TerminalFeed();
        for (State state : State.values()) {
            boolean live = state == State.IDLE || state == State.ACTIVE;
            TerminalPage.Row row = new TerminalPage.Row(-29999999, 64, -17, 2, state, live ? 3 : -1, live ? 8 : -1);
            TerminalPage page = new TerminalPage(0, 1, java.util.Collections.singletonList(row));
            feed.receive(TerminalProtocol.decode(new TerminalProtocol(22, 0, page).encode()), 42);
            TerminalPage.Row target = feed.copyTarget(0, 42);
            if (state == State.STALE || state == State.UNLOADED || state == State.UNAVAILABLE || state == State.ERROR)
                check(target == null, "Blocked copy for " + state);
            else check(
                target != null && "-29999999 64 -17".equals(target.coordinates()),
                "Signed address for " + state);
        }
    }

    private static void terminalRecipeCharge() {
        IndustrialNetwork n = poweredPair(0);
        UUID owner = n.owner();
        Node terminal = node(Kind.TERMINAL, 0, 65, 0, 63);
        check(n.bindAdjacentTerminal(owner, owner, terminal), "Charging terminal");
        Node first = n.sensorAt(0);
        Reading low = Reading.awaitingCharge(960, 8192, 1024);
        Reading empty = new Reading(false, 960, 8192);
        n.poll(1, 2, sensor -> sensor == first ? low : empty);
        java.util.function.LongFunction<TerminalPage> page = tick -> TerminalPage
            .read(n, owner, terminal.id, 0, tick, a -> true);
        byte[] packet = new TerminalProtocol(33, 0, page.apply(1)).encode();
        TerminalProtocol decoded = TerminalProtocol.decode(packet);
        TerminalPage.Row row = decoded.page.rows.get(0);
        check(
            row.state == State.IDLE && !row.energyStall
                && row.recipeCheckEU - row.stored == 64
                && row.capacity == 8192
                && decoded.page.rows.get(1).recipeCheckEU == 0,
            "Only the loaded machine needs EU");
        check(java.util.Arrays.equals(packet, decoded.encode()), "Lossless precharge row");
        check(
            page.apply(102).rows.get(0).recipeCheckEU == 0
                && TerminalPage.read(n, owner, terminal.id, 0, 1, a -> false).rows.get(0).recipeCheckEU == 0,
            "Expired and unauthorized readings hide charge requirements");
        TerminalFeed feed = new TerminalFeed();
        feed.receive(decoded, 1);
        n.poll(2, 2, sensor -> empty);
        check(!feed.focusState(0, page.apply(2).rows.get(0), 2), "Ordinary idle cannot target charging input");
        check(feed.focusState(0, row, 2), "Precharge stays in idle group");
        n.poll(3, 2, sensor -> low);
        n.setPowered(false);
        check(page.apply(3).rows.get(0).recipeCheckEU == 0, "Controller outage clears startup threshold");
        for (int tag : new int[] { 0x20 | State.ACTIVE.ordinal(), 0x60 | State.IDLE.ordinal(),
            0x20 | State.NO_POWER.ordinal() }) {
            byte[] invalid = packet.clone();
            invalid[31] = (byte) tag;
            check(TerminalProtocol.decode(invalid) == null, "Only plain IDLE can report precharge");
        }
        for (int value : new int[] { -1, 0, 960, 8193 }) {
            byte[] invalid = packet.clone();
            java.nio.ByteBuffer.wrap(invalid)
                .putInt(36, value);
            check(TerminalProtocol.decode(invalid) == null, "Reject impossible threshold");
            rejects(IllegalArgumentException.class, () -> Reading.awaitingCharge(960, 8192, value));
        }
        java.nio.ByteBuffer.wrap(packet)
            .putInt(32, -1);
        check(TerminalProtocol.decode(packet) == null, "Reject negative precharge balance");
    }

    private static void terminalRecipeObservation() {
        terminalRecipeCharge();
        IndustrialNetwork n = poweredPair(0);
        UUID owner = n.owner();
        Node terminal = node(Kind.TERMINAL, 0, 65, 0, 63);
        check(n.bindAdjacentTerminal(owner, owner, terminal), "Observation terminal");
        Node first = n.sensorAt(0);
        Reading running = new Reading(true, 48, 64, 2, 8);
        Reading idle = new Reading(false, 32, 64, 0, 0);
        Reading stall = new Reading(false, 0, 64, -100, 8);
        java.util.function.LongFunction<TerminalPage> page = tick -> TerminalPage
            .read(n, owner, terminal.id, 0, tick, a -> true);
        n.poll(1, 2, sensor -> sensor == first ? running : null);
        TerminalPage active = page.apply(1);
        TerminalPage hidden = TerminalPage
            .read(n, owner, terminal.id, 0, 1, a -> true, TerminalQuery.of("", State.IDLE));
        TerminalPage failed = TerminalPage.read(n, owner, terminal.id, 0, 1, a -> false);
        TerminalPage stale = page.apply(102);
        TerminalPage decoded = TerminalProtocol.decode(new TerminalProtocol(1, 0, active).encode()).page;
        check(active.rows.get(0).state == State.ACTIVE && hidden.rows.isEmpty(), "Only displayed samples count");
        n.poll(2, 2, sensor -> sensor == first ? idle : null);
        TerminalPage ended = page.apply(2);
        TerminalPage.Observation seen = new TerminalPage.Observation();
        check(
            !seen.sent(ended) && !seen.sent(active) && seen.sent(ended) && !seen.sent(ended),
            "One visible transition");
        for (TerminalPage invalid : new TerminalPage[] { hidden, failed, stale, decoded }) {
            check(!seen.sent(invalid) && !seen.sent(ended), "No hidden, failed, stale or wire evidence");
            check(!seen.sent(active) && !seen.sent(invalid) && !seen.sent(ended), "Interrupted observation clears");
        }
        check(!seen.sent(active) && !new TerminalPage.Observation().sent(ended), "Separate windows");
        n.poll(3, 2, sensor -> sensor == first ? Reading.energyStall(0, 64) : idle);
        TerminalPage interrupted = page.apply(3);
        byte[] packet = new TerminalProtocol(22, 0, interrupted).encode();
        TerminalProtocol paused = TerminalProtocol.decode(packet);
        TerminalPage.Row pausedRow = paused.page.rows.get(0);
        check(
            pausedRow.energyStall && pausedRow.state == State.IDLE
                && pausedRow.hasReading()
                && pausedRow.stored == 0
                && pausedRow.capacity == 64
                && !paused.page.rows.get(1).energyStall,
            "An interrupted recipe keeps its live EU and is distinct from ordinary idle");
        check(java.util.Arrays.equals(packet, paused.encode()), "Round trip stalled EU unchanged");
        check(
            !page.apply(104).rows.get(0).energyStall
                && !TerminalPage.read(n, owner, terminal.id, 0, 3, a -> false).rows.get(0).energyStall,
            "No stall after expiry or failed verification");
        TerminalFeed feed = new TerminalFeed();
        feed.receive(paused, 1);
        check(!feed.focusState(0, ended.rows.get(0), 2), "A click on a prior idle sample cannot target a stall");
        check(feed.focusState(0, pausedRow, 2), "A stalled machine remains in the idle group");
        byte[] invalid = packet.clone();
        invalid[31] = (byte) (0x40 | State.NO_POWER.ordinal());
        check(TerminalProtocol.decode(invalid) == null, "A controller outage cannot carry a machine stall");
        invalid = packet.clone();
        invalid[47] = 0;
        check(TerminalProtocol.decode(invalid) == null, "An electric stall requires positive capacity");
        invalid = packet.clone();
        invalid[39] = 65;
        check(TerminalProtocol.decode(invalid) == null, "Reject invalid energy during a stall");
        check(TerminalProtocol.decode(java.util.Arrays.copyOf(packet, 47)) == null, "Reject truncated stall");
        n.poll(4, 2, sensor -> new Reading(true, 1, 2));
        TerminalPage unknown = page.apply(4);
        n.poll(5, 2, sensor -> new Reading(true, 1, 2, 0, 0));
        TerminalPage cleared = page.apply(5);
        n.poll(6, 2, sensor -> idle);
        TerminalPage later = page.apply(6);
        check(
            !seen.sent(active) && !seen.sent(interrupted) && !seen.sent(later),
            "A stall or another sensor cannot finish the recipe");
        check(!seen.sent(active) && !seen.sent(paused.page) && !seen.sent(later), "Wire rows cannot complete a recipe");
        check(!seen.sent(unknown) && !seen.sent(later), "ACTIVE alone cannot establish recipe processing");
        check(!seen.sent(active) && !seen.sent(cleared), "GT completion tick may still show ACTIVE");
        check(seen.sent(later), "Next IDLE after GT clears the activity flag");
        n.poll(7, 2, sensor -> running);
        check(!seen.sent(page.apply(7)) && !seen.sent(ended), "Replayed older IDLE");
        n.setPowered(false);
        TerminalPage noPower = page.apply(8);
        check(
            !noPower.rows.get(0).energyStall && !noPower.rows.get(0)
                .hasReading(),
            "Power loss clears machine details");
        n.setPowered(true);
        n.poll(9, 2, sensor -> new Reading(true, 1, 2, 0, 8));
        TerminalPage starting = page.apply(9);
        n.poll(10, 2, sensor -> idle);
        check(!seen.sent(active) && !seen.sent(noPower) && !seen.sent(page.apply(10)), "Power loss clears observation");
        check(!seen.sent(starting) && !seen.sent(page.apply(10)), "Zero progress cannot start an observation");
        n.poll(11, 2, sensor -> sensor == first ? stall : idle);
        TerminalPage unsupported = page.apply(11);
        n.poll(12, 2, sensor -> idle);
        check(
            !unsupported.rows.get(0).energyStall && !seen.sent(active)
                && !seen.sent(unsupported)
                && !seen.sent(page.apply(12)),
            "Negative progress alone proves neither EU starvation nor completion");
        n.poll(108, 2, sensor -> idle);
        check(!seen.sent(active) && !seen.sent(page.apply(108)), "Expired observation cannot bridge a long gap");
        n.poll(109, 2, sensor -> sensor == first ? running : null);
        check(!seen.sent(page.apply(109)), "First sensor is processing");
        n.unbind(owner, first.id);
        check(
            n.bindAdjacentSensor(owner, owner, new Node(UUID.randomUUID(), Kind.SENSOR, first.pos, first.faces)),
            "Replaced sensor");
        n.poll(110, 2, sensor -> idle);
        check(!seen.sent(page.apply(110)), "No credit across replaced sensor");
    }

    private static void terminalPages() {
        UUID owner = UUID.randomUUID(), other = UUID.randomUUID();
        Node root = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(root.id, owner, root);
        Node terminal = node(Kind.TERMINAL, -1, 64, 0, 63);
        n.setLoaded(root.id, true);
        n.beginTopologyTick(1);
        check(!n.bindAdjacentTerminal(owner, other, terminal), "Foreign terminal");
        check(!n.bindAdjacentTerminal(other, owner, terminal), "Foreign actor");
        check(!n.bindAdjacentTerminal(owner, owner, node(Kind.TERMINAL, 1, 64, 1, 63)), "Other dimension");
        check(!n.bindAdjacentTerminal(owner, owner, node(Kind.TERMINAL, -2, 64, 0, 63)), "Gap");
        check(n.bindAdjacentTerminal(owner, owner, terminal), "Terminal binds");
        check(!n.bindAdjacentTerminal(owner, owner, node(Kind.TERMINAL, -2, 64, 0, 63)), "Endpoint cannot relay");
        TerminalPage empty = TerminalPage.read(n, owner, terminal.id, 0, 1, a -> true);
        check(empty.total == 0 && empty.rows.isEmpty() && TerminalPage.pages(0) == 1, "Empty page");
        check(
            TerminalProtocol.decode(new TerminalProtocol(1, 0, empty).encode()).page.rows.isEmpty(),
            "Empty round trip");
        for (int x = 1; x <= 32; x++) {
            Node cable = node(Kind.CABLE, x, 64, 0, 63), sensor = node(Kind.SENSOR, x, 65, 0, Face.DOWN.mask());
            n.bind(owner, cable);
            n.bind(owner, sensor);
            n.setLoaded(cable.id, true);
            n.setLoaded(sensor.id, true);
        }
        for (int i = 0; i < 3; i++) {
            n.beginTopologyTick(2 + i * 2);
            n.beginTopologyTick(3 + i * 2);
            check(n.bindAdjacentTerminal(owner, owner, node(Kind.TERMINAL, i, 63, 0, 63)), "Four terminals allowed");
        }
        n.beginTopologyTick(8);
        n.beginTopologyTick(9);
        check(!n.bindAdjacentTerminal(owner, owner, node(Kind.TERMINAL, 3, 63, 0, 63)), "Fifth denied");
        Node fifth = node(Kind.TERMINAL, 3, 63, 0, 63);
        check(
            n.bindEndpoint(owner, owner, fifth) == BindResult.FULL
                && n.bindEndpoint(other, owner, fifth) == BindResult.REJECTED
                && n.bindEndpoint(owner, owner, terminal) == BindResult.REJECTED,
            "Limit only for a valid new terminal");
        IndustrialNetwork.FreeSlots full = n.freeSlots(owner);
        check(full.sensors == 0 && full.terminals == 0 && full.cables == 224, "Independent sensor and terminal caps");
        n.setPowered(true);
        n.poll(10, 2, a -> new Reading(true, Long.MAX_VALUE - 2, Long.MAX_VALUE));
        check(TerminalPage.read(n, other, terminal.id, 0, 10, a -> true) == null, "Private view");
        check(TerminalPage.read(n, owner, root.id, 0, 10, a -> true) == null, "Wrong endpoint");
        check(
            TerminalPage.read(n, owner, terminal.id, -1, 10, a -> true) == null
                && TerminalPage.read(n, owner, terminal.id, 2, 10, a -> true) == null,
            "Page bounds");
        int[] calls = { 0 };
        TerminalPage first = TerminalPage.read(n, owner, terminal.id, 0, 10, a -> {
            calls[0]++;
            return true;
        });
        check(
            calls[0] == 16 && first.rows.size() == 16
                && first.total == 32
                && first.rows.get(0).x == 1
                && first.rows.get(0).face == 0
                && first.rows.get(2).state == State.WAITING,
            "Bounded first page");
        rejects(UnsupportedOperationException.class, first.rows::clear);
        TerminalPage second = TerminalPage.read(n, owner, terminal.id, 1, 10, a -> true);
        check(second.rows.get(0).x == 17 && second.rows.get(15).x == 32, "Second page");
        terminalFilters(n, owner, terminal.id, first);
        controllerReadout(n, owner, other, first);
        controllerLocation(first, second);
        controllerSlots(first, full, empty);
        byte[] packet = new TerminalProtocol(42, 1, first).encode();
        TerminalProtocol decoded = TerminalProtocol.decode(packet);
        check(
            packet.length == 498 && packet.length <= 16384
                && decoded.power == ControllerPower.UNAVAILABLE
                && decoded.nonce == 42
                && decoded.sequence == 1
                && decoded.page.rows.get(0).stored == Long.MAX_VALUE - 2
                && decoded.page.rows.get(0).capacity == Long.MAX_VALUE,
            "Packet bounds and 64-bit EU");
        byte[] request = decoded.request(1);
        check(request.length == 17 && TerminalProtocol.requestedPage(request, 42, 1, 32) == 1, "Navigate");
        check(decoded.request(-1) == null && decoded.request(2) == null && decoded.request(0) == null, "Client bounds");
        check(
            TerminalProtocol.requestedPage(request, 41, 1, 32) == -1
                && TerminalProtocol.requestedPage(request, 42, 2, 32) == -1
                && TerminalProtocol.requestedPage(request, 42, 1, 16) == -1,
            "Wrong session, replay and page shrink");
        check(
            TerminalProtocol.requestedPage(new byte[16], 42, 1, 32) == -1
                && TerminalProtocol.requestedPage(new byte[18], 42, 1, 32) == -1,
            "Request size");
        request[16] = -1;
        check(TerminalProtocol.requestedPage(request, 42, 1, 32) == -1, "Malformed page");
        check(
            TerminalProtocol.decode(new byte[16385]) == null
                && TerminalProtocol.decode(java.util.Arrays.copyOf(packet, 497)) == null,
            "Malformed response size");
        for (int offset : new int[] { 8, 16, 17, 22, 30, 31, 32, 40 }) {
            byte[] bad = packet.clone();
            bad[offset] = -1;
            check(TerminalProtocol.decode(bad) == null, "Bad field " + offset);
        }
        packet[31] = (byte) State.STALE.ordinal();
        check(TerminalProtocol.decode(packet) == null, "No values for stale rows");
        TerminalPage.Row lost = TerminalPage.read(n, owner, terminal.id, 0, 10, a -> false).rows.get(0);
        check(lost.state == State.UNAVAILABLE && lost.stored == -1 && lost.capacity == -1, "Recheck before display");
        check(
            TerminalPage.read(n, owner, terminal.id, 0, 10, a -> { throw new IllegalStateException(); }).rows
                .get(0).state == State.UNAVAILABLE,
            "Host error");
        TerminalPage.Row stale = TerminalPage.read(n, owner, terminal.id, 0, 111, a -> true).rows.get(0);
        check(
            stale.state == State.STALE && stale.stored == -1 && first.rows.get(0).state == State.ACTIVE,
            "Stale and immutable");
        n.setPowered(false);
        check(
            TerminalPage.read(n, owner, terminal.id, 0, 112, a -> true).rows.get(0).state == State.NO_POWER,
            "Power loss");
        while (n.sensorCount() > 17) n.unbind(owner, n.sensorAt(17).id);
        n.setLoaded(n.sensorAt(16).id, false);
        n.beginTopologyTick(113);
        n.beginTopologyTick(114);
        TerminalPage tail = TerminalPage.read(n, owner, terminal.id, 1, 114, a -> { throw new AssertionError(); });
        check(
            tail.rows.size() == 1 && tail.rows.get(0).state == State.UNLOADED
                && TerminalProtocol.decode(new TerminalProtocol(42, 2, tail).encode()).page.rows.size() == 1,
            "Offline partial page");
        IndustrialNetwork.FreeSlots available = n.freeSlots(owner);
        check(
            available.sensors == 15 && available.unloadedSensors == 1 && full.sensors == 0 && full.unloadedSensors == 0,
            "Offline reservations and immutable counts");
        TerminalPage.Location location = new TerminalPage.Location(root.pos);
        check(
            TerminalProtocol.decode(
                new TerminalProtocol(42, 2, tail, ControllerPower.disabled(0), location, available)
                    .encode()).slots.unloadedSensors
                == 1,
            "Offline row on second page");
        check(
            TerminalProtocol.decode(
                new TerminalProtocol(42, 2, tail, ControllerPower.disabled(0), location, full).encode()) == null,
            "Offline row requires a reservation");
        TerminalQuery missing = TerminalQuery.select("", Filter.NO_READING, null);
        TerminalPage offline = TerminalPage.read(n, owner, terminal.id, 1, 114, a -> a.pos.x != 17, missing);
        check(
            offline.total == 17 && offline.index == 1 && offline.rows.get(0).state == State.UNLOADED,
            "Unloaded cover follows sixteen unpowered covers");
        n.setPowered(true);
        for (int tick = 115; tick < 124; tick++) n.poll(tick, 2, a -> new Reading(false, 0, 8192));
        TerminalPage recovered = TerminalPage.read(n, owner, terminal.id, 1, 124, a -> true, missing);
        check(
            recovered.index == 0 && recovered.total == 1 && recovered.rows.get(0).state == State.UNLOADED,
            "Restored zero EU readings leave the filter and collapse page two");
        n.setLoaded(terminal.id, false);
        check(TerminalPage.read(n, owner, terminal.id, 0, 125, a -> true) == null, "Unloaded terminal");
        check(
            TerminalPage.read(n, owner, terminal.id, 0, 125, a -> true, missing) == null,
            "Terminal unload revokes grouped query");
    }

    private static void controllerReadout(IndustrialNetwork n, UUID owner, UUID other, TerminalPage page) {
        check(
            n.controllerPower(other, true, 12) == ControllerPower.UNAVAILABLE
                && n.controllerPower(owner, true, -1) == ControllerPower.UNAVAILABLE
                && n.controllerPower(owner, false, 8193) == ControllerPower.UNAVAILABLE,
            "No foreign or invalid MK I EU");
        ControllerPower last = n.controllerPower(owner, true, 0);
        ControllerPower off = n.controllerPower(owner, false, 8192);
        ControllerPower low = ControllerPower.read(true, false, 15);
        ControllerPower ready = ControllerPower.read(true, false, 16);
        check(
            last.status == ControllerPower.Status.RUNNING && off.status == ControllerPower.Status.DISABLED
                && low.status == ControllerPower.Status.LOW_POWER
                && ready.status == ControllerPower.Status.READY,
            "Paid tick, disabled override and exact start threshold");
        check(
            ControllerPower.UNAVAILABLE.reserveTicks() == -1 && ControllerPower.UNAVAILABLE.spaceNeeded(128) == -1
                && last.reserveTicks() == 0
                && low.reserveTicks() == 0
                && ready.reserveTicks() == 1
                && off.reserveTicks() == 512
                && off.spaceNeeded(128) == 128
                && off.spaceNeeded(0) == -1,
            "No reserve for invalid readings or an already paid tick");
        for (int balance = 0; balance <= 8192; balance++) {
            ControllerPower current = ControllerPower.read(true, true, balance);
            long remainder = balance - current.reserveTicks() * 16;
            if (remainder < 0 || remainder >= 16 || current.spaceNeeded(128) != Math.max(0, balance - 8064))
                throw new AssertionError("MK I reserve or MV space at " + balance);
        }
        TerminalFeed feed = new TerminalFeed();
        feed.receive(new TerminalProtocol(42, 0, page, off), 0);
        check(feed.visible(4999).power.reserveTicks() == 512 && feed.visible(5000) == null, "Expire MK I details");
        for (ControllerPower power : new ControllerPower[] { last, off, low, ready,
            ControllerPower.read(true, false, 128), ControllerPower.read(true, true, 8065) }) {
            byte[] bytes = new TerminalProtocol(42, 0, page, power).encode();
            TerminalProtocol copy = TerminalProtocol.decode(bytes);
            check(
                bytes.length == 501 && copy.controller == null
                    && copy.power.status == power.status
                    && copy.power.stored == power.stored
                    && copy.power.reserveTicks() == power.reserveTicks()
                    && copy.power.spaceNeeded(128) == power.spaceNeeded(128)
                    && copy.page.rows.get(0).capacity == Long.MAX_VALUE,
                "MK I round trip");
            for (int length = 498; length <= 502; length++) {
                if (length != bytes.length) check(
                    TerminalProtocol.decode(java.util.Arrays.copyOf(bytes, length)) == null,
                    "Reject truncated or oversized MK I packet");
            }
        }
        byte[] bad = new TerminalProtocol(42, 0, page, low).encode();
        bad[500] = 16;
        check(TerminalProtocol.decode(bad) == null, "Low power with sufficient EU");
        bad[498] = 99;
        check(TerminalProtocol.decode(bad) == null, "Unknown MK I state");
        bad[498] = (byte) ControllerPower.Status.RUNNING.ordinal();
        for (short balance : new short[] { -1, 8193 }) {
            java.nio.ByteBuffer.wrap(bad)
                .putShort(499, balance);
            check(TerminalProtocol.decode(bad) == null, "Invalid MK I EU");
        }
    }

    private static void controllerMeter(TerminalPage first, TerminalPage.Location root,
        IndustrialNetwork.FreeSlots full) {
        ControllerPower.Meter meter = new ControllerPower.Meter();
        ControllerPower running = ControllerPower.read(true, true, 0);
        check(meter.debitAt(0) == -1, "No MK I sample at boot");
        meter.record(0, 336, 320);
        for (int tick = 1; tick < 20; tick++) {
            int before = 336 - tick * 16;
            meter.record(tick, before, before - 16);
        }
        check(
            !meter.attach(ControllerPower.read(true, true, 16), 19)
                .hasFlow(),
            "No partial window");
        meter.record(20, 16, 0);
        ControllerPower drained = meter.attach(running, 20);
        check(drained.receivedEU == 0 && drained.spentEU == 320, "Loaded reserve is not income");
        check(
            !meter.attach(ControllerPower.UNAVAILABLE, 20)
                .hasFlow()
                && !meter.attach(ControllerPower.disabled(0), 20)
                    .hasFlow()
                && !meter.attach(running, 22)
                    .hasFlow(),
            "Hide private, disabled and old meter data");
        check(meter.debitAt(20) == 16 && meter.debitAt(21) == -1, "No carry-over of a verified debit");
        meter.record(21, 0, 0);
        check(meter.debitAt(21) == 0, "Verified shortage is a zero debit");
        ControllerPower ready = meter.attach(ControllerPower.read(true, false, 126), 21);
        check(ready.receivedEU == 0 && ready.spentEU == 304, "Later packet belongs to next debit interval");
        meter.record(22, 126, 110);
        check(meter.debitAt(22) == 16, "First debit after recovery");
        ControllerPower resumed = meter.attach(ControllerPower.read(true, true, 110), 23);
        check(resumed.receivedEU == 126 && resumed.spentEU == 304, "Charge restored after one missed debit");
        for (int tick = 23; tick <= 42; tick++) {
            int next = 110 + (tick - 22) * 112;
            meter.record(tick, next + 16, next);
        }
        ControllerPower steady = meter.attach(ControllerPower.read(true, true, 2350), 42);
        check(
            running.paidTicks() == -1 && ControllerPower.UNAVAILABLE.nextShortfall() == -1
                && ControllerPower.disabled(6)
                    .nextShortfall() == -1,
            "No invented history or disabled debit");
        ControllerPower stopped = ControllerPower.read(true, false, 6)
            .withFlow(0, 0);
        check(stopped.paidTicks() == 0 && stopped.nextShortfall() == 10, "Six EU do not cover the next tick");
        check(
            drained.paidTicks() == 20 && drained.nextShortfall() == 16
                && ready.paidTicks() == 19
                && ready.nextShortfall() == 0
                && resumed.paidTicks() == 19
                && resumed.nextShortfall() == 0
                && steady.paidTicks() == 20
                && steady.nextShortfall() == 0,
            "Separate past paid ticks from present reserve across a stop and restart");
        check(steady.receivedEU == 2560 && steady.spentEU == 320, "Exactly twenty MV packets");
        byte[] bytes = new TerminalProtocol(17, 0, first, steady, root, full).encode();
        TerminalProtocol page = TerminalProtocol.decode(bytes);
        check(
            bytes.length == TerminalProtocol.MAX_BYTES && page.power.receivedEU == 2560
                && page.power.spentEU == 320
                && java.util.Arrays.equals(bytes, page.encode()),
            "Metered maximum page round trip");
        for (int cut = 1; cut <= 3; cut++) check(
            TerminalProtocol.decode(java.util.Arrays.copyOf(bytes, bytes.length - cut)) == null,
            "Truncated meter");
        for (int[] bad : new int[][] { { -1, 20 }, { 2561, 20 }, { 0, -1 }, { 0, 0 }, { 0, 21 }, { 2560, 1 } }) {
            byte[] invalid = bytes.clone();
            java.nio.ByteBuffer.wrap(invalid)
                .putShort(bytes.length - 3, (short) bad[0]);
            invalid[bytes.length - 1] = (byte) bad[1];
            check(TerminalProtocol.decode(invalid) == null, "Impossible incoming EU or paid ticks");
        }
        bytes[498] = (byte) ControllerPower.Status.DISABLED.ordinal();
        check(TerminalProtocol.decode(bytes) == null, "No flow for disabled MK I");
        for (int[] sample : new int[][] { { 44, 2350 }, { 43, 2479 }, { 43, 2349 }, { 43, 8200 } }) {
            ControllerPower.Meter fresh = new ControllerPower.Meter();
            for (int tick = 22; tick <= 42; tick++) fresh.record(tick, 2366, 2350);
            fresh.record(sample[0], sample[1], sample[1] - 16);
            check(
                !fresh.attach(ControllerPower.read(true, true, sample[1] - 16), sample[0])
                    .hasFlow(),
                "Reset on gap, impossible delivery or damaged buffer");
        }
        meter.reset();
        check(
            !meter.attach(ControllerPower.read(true, true, 2350), 42)
                .hasFlow(),
            "Unload clears meter");
    }

    private static void controllerSlots(TerminalPage first, IndustrialNetwork.FreeSlots full, TerminalPage empty) {
        ControllerPower power = ControllerPower.disabled(0);
        TerminalPage.Location root = new TerminalPage.Location(1, 64, -2);
        controllerMeter(first, root, full);
        byte[] packet = new TerminalProtocol(17, 0, first, power, root, full).encode();
        TerminalProtocol decoded = TerminalProtocol.decode(packet);
        check(
            packet.length == 518 && TerminalProtocol.MAX_BYTES == packet.length + 3
                && decoded.slots.cables == 224
                && decoded.slots.sensors == 0
                && decoded.slots.terminals == 0
                && decoded.slots.unloadedSensors == 0,
            "Full page and fully reserved terminal and sensor slots");
        for (int size = 513; size <= 519; size++) {
            if (size != packet.length) check(
                TerminalProtocol.decode(java.util.Arrays.copyOf(packet, size)) == null,
                "Slot flag fixes trailer length");
        }
        for (int[] invalid : new int[][] { { 0, -1 }, { 0, 1 }, { 2, -1 }, { 2, 1 }, { 3, -1 }, { 3, 4 }, { 4, -1 },
            { 4, 17 }, { 4, 33 } }) {
            byte[] bad = packet.clone();
            bad[513 + invalid[0]] = (byte) invalid[1];
            check(TerminalProtocol.decode(bad) == null, "Impossible count or mismatch with selected rows");
        }
        byte[] bare = new TerminalProtocol(17, 0, empty, ControllerPower.UNAVAILABLE, root, full).encode();
        check(bare.length == 18 && TerminalProtocol.decode(bare).slots == null, "No counts for invalid controller");
        byte[] forged = java.util.Arrays.copyOf(bare, 23);
        forged[16] |= 0x10;
        check(TerminalProtocol.decode(forged) == null, "No standalone slot trailer");
        TerminalFeed feed = new TerminalFeed();
        feed.receive(decoded, 0);
        feed.select(TerminalQuery.of("123", null));
        check(feed.request(1) != null && feed.controllerDetails(1) == null, "No counts from old selection");
        IndustrialNetwork.FreeSlots offline = new IndustrialNetwork.FreeSlots(256, 0, 3, 32);
        feed.receive(TerminalProtocol.decode(new TerminalProtocol(17, 1, empty, power, root, offline).encode()), 2);
        check(
            feed.controllerDetails(5001).slots.cables == 256 && feed.controllerDetails(5001).slots.unloadedSensors == 32
                && feed.controllerDetails(5002) == null,
            "Empty search retains all offline slots until timeout");
        feed.receive(new TerminalProtocol(17, 1, empty, power, root), 5003);
        check(feed.controllerDetails(5003).slots == null, "Legacy update drops previous counts");
    }

    private static void controllerLocation(TerminalPage first, TerminalPage second) {
        ControllerPower power = ControllerPower.disabled(0);
        TerminalPage.Location root = new TerminalPage.Location(-30000000, 255, 29999999);
        byte[] bytes = new TerminalProtocol(17, 0, first, power, root).encode();
        TerminalProtocol page = TerminalProtocol.decode(bytes);
        check(
            bytes.length == 513 && page.slots == null
                && page.page.index == 0
                && page.page.rows.size() == 16
                && page.power.stored == 0
                && "-30000000 255 29999999".equals(page.controller.coordinates()),
            "Full page with controller at signed world limits");
        for (int length = 498; length <= 514; length++) {
            if (length != bytes.length) check(
                TerminalProtocol.decode(java.util.Arrays.copyOf(bytes, length)) == null,
                "Reject truncated or padded controller address");
        }
        for (int axis = 0; axis < 3; axis++) {
            for (int value : axis == 1 ? new int[] { -1, 256 } : new int[] { -30000001, 30000000 }) {
                byte[] bad = bytes.clone();
                java.nio.ByteBuffer.wrap(bad)
                    .putInt(501 + axis * 4, value);
                check(TerminalProtocol.decode(bad) == null, "Out-of-world MK I coordinate");
            }
        }
        byte[] bare = new TerminalProtocol(17, 0, first, ControllerPower.UNAVAILABLE, root).encode();
        check(bare.length == 498 && TerminalProtocol.decode(bare).controller == null, "No address without power data");
        byte[] forged = java.util.Arrays.copyOf(bare, bare.length + 12);
        forged[16] |= 0x20;
        check(TerminalProtocol.decode(forged) == null, "Address flag requires a power record");
        TerminalFeed feed = new TerminalFeed();
        feed.receive(page, 0);
        check(
            root.coordinates()
                .equals(feed.controllerDetails(0).controller.coordinates()),
            "Disabled MK I is still locatable");
        check(
            feed.turn(1, 1) && feed.controllerDetails(1) == null
                && feed.request(1) != null
                && feed.controllerDetails(2) == null,
            "Pending turn cannot copy the controller");
        feed.receive(TerminalProtocol.decode(new TerminalProtocol(17, 1, second, power, root).encode()), 3);
        check(
            root.coordinates()
                .equals(feed.controllerDetails(3).controller.coordinates()),
            "Restore after turn");
        feed.select(TerminalQuery.of("123", null));
        check(
            feed.controllerDetails(4) == null && feed.request(201) != null && feed.controllerDetails(202) == null,
            "Hide MK I address during search");
        TerminalPage empty = new TerminalPage(0, 0, java.util.Collections.emptyList());
        feed.receive(TerminalProtocol.decode(new TerminalProtocol(17, 2, empty, power, root).encode()), 203);
        check(
            root.coordinates()
                .equals(feed.controllerDetails(5202).controller.coordinates()) && feed.controllerDetails(5203) == null,
            "Empty page expires at five seconds");
        feed.receive(new TerminalProtocol(17, 2, empty, power), 5204);
        check(feed.controllerDetails(5204) == null, "A legacy power update clears the location");
    }

    public static void main(String[] args) {
        coldRejoin();
        recoveryBudgets();
        registryReservations();
        offlineReplacement();
        carriedCable();
        movedCover();
        machineOnFormerBlock();
        missingSlotRecovery();
        changedBlockRecovery();
        blockOnFormerMachine();
        offlineController();
        blockedController();
        blockedControllerFace();
        controllerLookup();
        switchController();
        fullControllerAlternatives();
        fullCableRepair();
        endpointRoutes();
        twoCableLookup();
        terminalLookup();
        coversFromJunction();
        bindViaCable();
        bindViaPair();
        repairFromFeed();
        restoreCablePair();
        emptyCableSites();
        liveCables();
        terminalRecovery();
        terminalCableProbe();
        replacementCables();
        reservedCableRepair();
        isolatedBranch();
        isolatedSlots();
        isolatedCover();
        sharedBreaks();
        terminalPages();
        terminalCharge();
        sharedCoverHosts();
        chargeNavigation();
        powerNavigation();
        statusNavigation();
        terminalRecipeObservation();
        terminalCoordinates();
        sensorFaces();
        sensorBindings();
        sampling();
        cableSamples();
        cableRecovery();
        distinctMachines();
        scheduler();
        UUID owner = UUID.randomUUID();
        Node c = node(Kind.CONTROLLER, 0, 64, 0, 63);
        IndustrialNetwork n = new IndustrialNetwork(UUID.randomUUID(), owner, c);
        Node cable = node(Kind.CABLE, 1, 64, 0, 63), s = node(Kind.SENSOR, 2, 64, 0, Face.WEST.mask()),
            t = node(Kind.TERMINAL, 1, 65, 0, 63);
        rejects(SecurityException.class, () -> n.bind(UUID.randomUUID(), cable));
        n.bind(owner, cable);
        n.bind(owner, s);
        n.bind(owner, t);
        rejects(IllegalArgumentException.class, () -> n.bind(owner, node(Kind.CABLE, 1, 64, 0, 63)));
        rejects(IllegalArgumentException.class, () -> n.bind(owner, node(Kind.CABLE, 1, 64, 1, 63)));
        check(n.snapshot(s.id, 0).state == State.UNLOADED, "Initially unloaded");
        for (Node a : n.boundNodes()) n.setLoaded(a.id, true);
        n.beginTopologyTick(0);
        check(n.connected(s.id) && n.connected(t.id), "Reachable endpoints");
        check(n.snapshot(s.id, 0).state == State.NO_POWER, "Unpowered");
        n.setPowered(true);
        check(n.snapshot(s.id, 0).state == State.WAITING, "No reading yet");
        check(n.poll(1, 1, a -> new Reading(true, 10, 20)) == 1, "Poll count");
        check(n.snapshot(s.id, 1).state == State.ACTIVE && n.snapshot(s.id, 1).reading.storedEU == 10, "Reading");
        n.setLoaded(cable.id, false);
        check(n.snapshot(s.id, 2).state == State.DISCONNECTED, "Broken path");
        n.setLoaded(cable.id, true);
        check(n.snapshot(s.id, 3).state == State.WAITING, "No stale reading after split");
        n.poll(4, 1, a -> null);
        check(n.snapshot(s.id, 4).state == State.UNAVAILABLE, "Unsupported telemetry");
        n.setPowered(false);
        check(n.poll(5, 1, a -> { throw new AssertionError(); }) == 0, "No read unpowered");
        n.setPowered(true);
        Node behind = node(Kind.CABLE, 3, 64, 0, 63);
        n.bind(owner, behind);
        n.setLoaded(behind.id, true);
        check(!n.connected(behind.id), "Sensor is not a bridge");
        Node wrong = node(Kind.SENSOR, 1, 63, 0, Face.DOWN.mask());
        n.bind(owner, wrong);
        n.setLoaded(wrong.id, true);
        check(!n.connected(wrong.id), "Wrong orientation");
        Node s2 = node(Kind.SENSOR, 0, 65, 0, Face.DOWN.mask());
        n.beginTopologyTick(10);
        n.bind(owner, s2);
        n.setLoaded(s2.id, true);
        Set<UUID> polled = new HashSet<>();
        for (int i = 0; i < 3; i++) check(n.poll(10 + i, 1, a -> {
            polled.add(a.id);
            return new Reading(false, 0, 0);
        }) <= 1, "Budget");
        check(polled.contains(s.id) && polled.contains(s2.id), "Fair round robin");
        check(n.consumePowerTick(15, 8192, 16) == 15, "Insufficient EU is not consumed");
        check(n.snapshot(s.id, 20).state == State.NO_POWER, "Insufficient EU stops telemetry");
        check(n.poll(20, 1, a -> { throw new AssertionError(); }) == 0, "No phantom powered poll");
        check(n.consumePowerTick(16, 8192, 16) == 0, "Exact EU demand consumed");
        check(n.snapshot(s.id, 21).state == State.WAITING, "Recovery invalidates old reading");
        check(n.consumePowerTick(0, 8192, 16) == 0, "Empty buffer remains empty");
        check(n.snapshot(s.id, 22).state == State.NO_POWER, "Next tick stops");
        rejects(IllegalArgumentException.class, () -> n.consumePowerTick(8193, 8192, 16));
        rejects(IllegalArgumentException.class, () -> n.consumePowerTick(-1, 8192, 16));
        rejects(IllegalArgumentException.class, () -> n.consumePowerTick(16, 8192, 0));
        check(n.consumePowerTick(32, 8192, 16) == 16, "Powered before unload");
        n.setLoaded(c.id, false);
        n.setLoaded(c.id, true);
        check(n.snapshot(s.id, 23).state == State.NO_POWER, "Unload revokes power without another tick");
        n.setLoaded(c.id, false);
        check(n.consumePowerTick(32, 8192, 16) == 32, "Unloaded controller consumes nothing");
        n.setLoaded(c.id, true);
        check(n.snapshot(s.id, 23).state == State.NO_POWER, "Reload does not restore power");
        check(n.consumePowerTick(Long.MAX_VALUE, Long.MAX_VALUE, 16) == Long.MAX_VALUE - 16, "No overflow");
        n.unbind(owner, cable.id);
        check(!n.connected(s.id), "Unbind splits network");
        rejects(IllegalArgumentException.class, () -> n.unbind(owner, c.id));
        for (int i = 0; i < 29; i++) n.bind(owner, node(Kind.SENSOR, 100 + i, 64, 0, Face.WEST.mask()));
        rejects(IllegalStateException.class, () -> n.bind(owner, node(Kind.SENSOR, 200, 64, 0, Face.WEST.mask())));
        System.out.println("PASS: " + passed + " assertions");
    }
}
