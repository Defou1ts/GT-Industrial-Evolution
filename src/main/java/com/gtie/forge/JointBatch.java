package com.gtie.forge;

import java.util.BitSet;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFlight.Point;
import com.gtie.forge.Survey.Cell;

/** A local subset of a complete, fault-free review. The guide still watches every approved position. */
final class JointBatch {

    final boolean layer;
    final int key;
    final BitSet gaps = new BitSet();
    final int installed;
    private final int[] quantities = new int[Cell.values().length];

    private static int group(CampusJoint joint, int i, boolean layer) {
        Pos pos = joint.checks.get(i).pos;
        return layer ? pos.y : joint.span.journey.street.layout.plan.sector(pos.x, pos.z);
    }

    // First press isolates the cursor. Further presses visit non-empty heights or sectors, wrapping once.
    static JointBatch select(CampusJoint joint, int at, boolean layer, JointBatch previous) {
        if (joint == null || joint.report == null
            || !joint.report.faults.isEmpty()
            || at < 0
            || !joint.report.gaps.get(at)) return null;
        int key = group(joint, at, layer);
        if (previous != null && previous.layer == layer) {
            BitSet choices = new BitSet();
            BitSet gaps = joint.report.gaps;
            for (int i = gaps.nextSetBit(0); i >= 0; i = gaps.nextSetBit(i + 1)) choices.set(group(joint, i, layer));
            key = choices.nextSetBit(key + 1);
            if (key < 0) key = choices.nextSetBit(0);
        }
        return new JointBatch(joint, layer, key);
    }

    private JointBatch(CampusJoint joint, boolean layer, int key) {
        this.layer = layer;
        this.key = key;
        int kept = 0;
        for (int i = 0; i < joint.checks.size(); i++) {
            Point point = joint.checks.get(i);
            if (!joint.priced(point) || group(joint, i, layer) != key) continue;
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

    String name() {
        return layer ? "Y " + key : CampusPlan.label(key);
    }
}
