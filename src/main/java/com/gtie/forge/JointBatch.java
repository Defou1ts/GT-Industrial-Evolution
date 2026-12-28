package com.gtie.forge;

import java.util.BitSet;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

/** A local subset of a complete, fault-free review. The guide still watches every approved position. */
final class JointBatch {

    enum Axis {
        LAYER,
        SECTOR,
        PHASE
    }

    final Axis axis;
    final int key;
    final BitSet gaps = new BitSet();
    final int installed;
    private final int[] quantities = new int[Cell.values().length];

    private static int group(CampusJoint joint, int i, Axis axis) {
        Point point = joint.checks.get(i);
        Pos pos = point.pos;
        if (axis == Axis.LAYER) return pos.y;
        if (axis == Axis.SECTOR) return joint.span.journey.street.layout.plan.sector(pos.x, pos.z);
        return phase(joint, point);
    }

    static int phase(CampusJoint joint, Point point) {
        // A horizontal walk owns its landing. The flight owns all remaining structure.
        if (point.conflict == CampusDeck.Issue.CLEAR || joint.common(point))
            return point.pos.y == joint.flight.bottom.y ? 0 : 2;
        return 1;
    }

    // First press isolates the cursor. Further presses visit non-empty heights or sectors, wrapping once.
    static JointBatch select(CampusJoint joint, int at, boolean layer, JointBatch previous) {
        return select(joint, at, layer ? Axis.LAYER : Axis.SECTOR, previous);
    }

    static JointBatch select(CampusJoint joint, int at, Axis axis, JointBatch previous) {
        if (axis == null || joint == null
            || joint.report == null
            || !joint.report.faults.isEmpty()
            || at < 0
            || !joint.report.gaps.get(at)) return null;
        int key = group(joint, at, axis);
        if (previous != null && previous.axis == axis) {
            BitSet choices = new BitSet();
            BitSet gaps = joint.report.gaps;
            for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) choices.set(group(joint, i, axis));
            key = choices.nextSetBit(key + 1);
            if (key < 0) key = choices.nextSetBit(0);
        }
        return new JointBatch(joint, axis, key);
    }

    private JointBatch(CampusJoint joint, Axis axis, int key) {
        this.axis = axis;
        this.key = key;
        int kept = 0;
        for (int i = 0; i < joint.checks.size(); i++) {
            Point point = joint.checks.get(i);
            if (!joint.priced(point) || group(joint, i, axis) != key) continue;
            if (joint.report.gaps.get(i)) {
                gaps.set(i);
                quantities[point.target.ordinal()]++;
            } else kept++;
        }
        installed = kept;
    }

    int need(Cell cell) {
        return quantities[cell.ordinal()];
    }
}
