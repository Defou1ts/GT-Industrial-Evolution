package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Reading;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;

/** Two native HV machines. No recipe search, energy probe, inventory simulation or client command. */
final class SectionStatus extends SyncHandler<SectionStatus> {

    enum State {
        IDLE,
        RUNNING,
        CHARGE,
        STALL,
        DISABLED,
        OUTPUT,
        WAITING
    }

    static final class Row {

        final State state;
        final int progress, duration, startEU, input, output;
        final long stored;

        private Row(State state, int progress, int duration, long stored, int startEU, int input, int output) {
            this.state = state;
            this.progress = progress;
            this.duration = duration;
            this.stored = stored;
            this.startEU = startEU;
            this.input = input;
            this.output = output;
        }

        private static int count(ItemStack stack) {
            return stack == null ? 0 : stack.stackSize;
        }

        static Row sample(BaseMetaTileEntity host, MTEBasicMachineWithRecipe machine) {
            if (!host.canAccessData() || machine.mInputSlotCount != 2 || machine.mOutputItems.length != 1) return null;
            Reading reading = GtTelemetryAdapter.sample(host, false);
            if (reading == null) return null;
            int input = count(machine.getStackInSlot(machine.getInputSlot()))
                + count(machine.getStackInSlot(machine.getInputSlot() + 1));
            int output = count(machine.getStackInSlot(machine.getOutputSlot()));
            int duration = machine.mMaxProgresstime;
            State state;
            // GT finishes an in-flight cycle even when new starts are disabled. Negative ticks are a retry delay.
            if (reading.energyStall) state = State.STALL;
            else if (duration > 0 && machine.mProgresstime >= 0) state = State.RUNNING;
            else if (!host.isAllowedToWork()) state = State.DISABLED;
            else if (output > 0) state = State.OUTPUT;
            else if (reading.recipeCheckEU > 0) state = State.CHARGE;
            else state = input > 0 ? State.WAITING : State.IDLE;
            Row row = new Row(
                state,
                Math.max(0, machine.mProgresstime),
                duration,
                reading.storedEU,
                state == State.CHARGE ? reading.recipeCheckEU : 0,
                input,
                output);
            return row.valid() ? row : null;
        }

        private boolean valid() {
            if (progress < 0 || duration < 0
                || progress > duration
                || stored < 0
                || startEU < 0
                || input < 0
                || input > 128
                || output < 0
                || output > 64) return false;
            if (state != State.CHARGE && startEU != 0) return false;
            if (state == State.RUNNING) return duration > 0;
            if (progress != 0) return false;
            if (state == State.DISABLED) return true;
            if (state == State.STALL) return duration > 0;
            if (duration != 0) return false;
            if (state == State.OUTPUT) return output > 0;
            if (output > 0) return false;
            if (state == State.CHARGE) return input > 0 && startEU > stored;
            return state == State.IDLE ? input == 0 : input > 0;
        }

        private void write(PacketBuffer buf) {
            buf.writeByte(state.ordinal())
                .writeInt(progress)
                .writeInt(duration)
                .writeLong(stored)
                .writeInt(startEU)
                .writeByte(input)
                .writeByte(output);
        }

        private static Row read(PacketBuffer buf) {
            int tag = buf.readUnsignedByte();
            if (tag >= State.values().length) return null;
            Row row = new Row(
                State.values()[tag],
                buf.readInt(),
                buf.readInt(),
                buf.readLong(),
                buf.readInt(),
                buf.readUnsignedByte(),
                buf.readUnsignedByte());
            return row.valid() ? row : null;
        }
    }

    static final class Snapshot {

        final Row press, mill;
        private final long received = System.nanoTime();

        Snapshot(Row press, Row mill) {
            this.press = press;
            this.mill = mill;
        }

        boolean idle() {
            return press.state == State.IDLE && mill.state == State.IDLE;
        }

        void write(PacketBuffer buf) {
            press.write(buf);
            mill.write(buf);
        }

        static Snapshot read(PacketBuffer buf) {
            if (buf.readableBytes() != 46) return null;
            Row press = Row.read(buf);
            Row mill = Row.read(buf);
            return press == null || mill == null ? null : new Snapshot(press, mill);
        }
    }

    private final FabricationPair source;
    private long next;
    private volatile Snapshot latest;

    SectionStatus(FabricationPair source) {
        this.source = source;
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        long tick = GtieMod.TELEMETRY.tick();
        if (source == null || tick < next) return;
        next = tick + 5;
        EntityPlayer viewer = getSyncManager().getPlayer();
        if (viewer.openContainer != getSyncManager().getContainer()) return;
        Snapshot snapshot = source.status(viewer);
        if (snapshot != null) syncToClient(1, snapshot::write);
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {}

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buf) {
        latest = id == 1 ? Snapshot.read(buf) : null;
    }

    Snapshot current() {
        Snapshot sample = latest;
        return sample != null && System.nanoTime() - sample.received < 2500000000L ? sample : null;
    }
}
