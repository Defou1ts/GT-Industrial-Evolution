package com.gtie.forge;

import java.util.ArrayList;
import java.util.List;

/** Local processing ticks only. No imports from GT, no live inventory, export, charging or world callbacks. */
final class CycleTrace {

    enum State {
        RUNNING,
        FEED,
        SPACE,
        CHARGE,
        POWER
    }

    static final class Lane {

        final int made, paid, progress;
        final State state;

        private Lane(MachineRunway input, int made, int paid, int progress) {
            this.made = made;
            this.paid = paid;
            this.progress = progress;
            int left = input.stored - paid;
            if (made == input.feed) state = State.FEED;
            else if (made == input.space) state = State.SPACE;
            // The first operation has already started. Apply the start gate only between operations.
            else if (made > 0 && progress == 0 && left < input.start) state = State.CHARGE;
            else if (left < input.eut) state = State.POWER;
            else state = State.RUNNING;
        }

        private int next(MachineRunway input) {
            if (state != State.RUNNING) return MachineRunway.HORIZON;
            return Math.min(input.ticks - progress, (input.stored - paid) / input.eut);
        }

        private Lane advance(MachineRunway input, int delta) {
            if (state != State.RUNNING) return this;
            int cost = paid + input.eut * delta;
            int at = progress + delta;
            return at == input.ticks ? new Lane(input, made + input.output, cost, 0) : new Lane(input, made, cost, at);
        }
    }

    static final class Frame {

        final int tick;
        final Lane a, b;

        private Frame(int tick, Lane a, Lane b) {
            this.tick = tick;
            this.a = a;
            this.b = b;
        }

        int total() {
            return a.made + (b == null ? 0 : b.made);
        }
    }

    // At most 64 completions and one mid-cycle stall per lane, plus the two endpoints.
    private final List<Frame> frames = new ArrayList<>();

    CycleTrace(MachineRunway first, MachineRunway second) {
        Lane a = new Lane(first, 0, 0, first.progress);
        Lane b = second == null ? null : new Lane(second, 0, 0, second.progress);
        int tick = 0;
        frames.add(new Frame(tick, a, b));
        while (tick < MachineRunway.HORIZON) {
            int delta = Math.min(MachineRunway.HORIZON - tick, a.next(first));
            if (b != null) delta = Math.min(delta, b.next(second));
            tick += delta;
            a = a.advance(first, delta);
            if (b != null) b = b.advance(second, delta);
            frames.add(new Frame(tick, a, b));
        }
    }

    int last() {
        return frames.size() - 1;
    }

    Frame at(int index) {
        return frames.get(index);
    }
}
