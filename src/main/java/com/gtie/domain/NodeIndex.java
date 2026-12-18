package com.gtie.domain;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

/** Identical occupancy rules within one graph and across the save. */
final class NodeIndex {

    private final Map<Pos, Node[]> positions = new HashMap<>();

    int positionCount() {
        return positions.size();
    }

    boolean hasOtherCover(Node sensor) {
        Node[] slots = positions.get(sensor.pos);
        if (sensor.kind != Kind.SENSOR || slots == null || slots[Integer.numberOfTrailingZeros(sensor.faces)] != sensor)
            return false;
        for (Node other : slots) if (other != null && other != sensor) return true;
        return false;
    }

    boolean available(Node node) {
        Node[] slots = positions.get(node.pos);
        return slots == null || (node.kind == Kind.SENSOR && slots[Integer.numberOfTrailingZeros(node.faces)] == null);
    }

    boolean freeBlock(Pos pos) {
        return !positions.containsKey(pos);
    }

    Node reservation(Node candidate) {
        Node[] slots = positions.get(candidate.pos);
        if (slots == null) return null;
        if (candidate.kind == Kind.SENSOR) return slots[Integer.numberOfTrailingZeros(candidate.faces)];
        // A whole block would take every face. It must never overwrite a second reservation.
        Node only = null;
        for (Node node : slots) {
            if (node == null) continue;
            if (only != null && only != node) return null;
            only = node;
        }
        return only;
    }

    Node at(Pos pos, Face face) {
        Node[] slots = positions.get(pos);
        return slots == null ? null : slots[face.ordinal()];
    }

    // A block reserves the entire position. Sensors on a GT host occupy independent face slots.
    void add(Node node) {
        Node[] slots = positions.computeIfAbsent(node.pos, ignored -> new Node[6]);
        if (node.kind == Kind.SENSOR) slots[Integer.numberOfTrailingZeros(node.faces)] = node;
        else Arrays.fill(slots, node);
    }

    void remove(Node node) {
        if (node.kind == Kind.SENSOR) {
            Node[] slots = positions.get(node.pos);
            slots[Integer.numberOfTrailingZeros(node.faces)] = null;
            for (Node other : slots) if (other != null) return;
        }
        positions.remove(node.pos);
    }
}
