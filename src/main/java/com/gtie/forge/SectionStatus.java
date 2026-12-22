package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;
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
        final int rate;
        final ItemStack pending;
        // A finished output always takes precedence over a simultaneous new cycle.
        final SectionOutput delivery, route;
        private static final int OUTPUT_PERIOD = 600;
        private final int checkTicks;
        static final int RETRY_WINDOW = 101;
        final int retryTicks;

        private Row(State state, int progress, int duration, long stored, int startEU, int input, int output, int rate,
            ItemStack pending, SectionOutput route, int retryTicks, int checkTicks) {
            this.state = state;
            this.progress = progress;
            this.duration = duration;
            this.stored = stored;
            this.startEU = startEU;
            this.input = input;
            this.output = output;
            this.rate = rate;
            this.pending = pending;
            this.route = route;
            this.checkTicks = checkTicks;
            this.retryTicks = retryTicks;
            this.delivery = output == 0 ? SectionOutput.EMPTY : route;
        }

        // GT5 MTEBasicMachine.onPostTick also tries on completion, inventory change or blocked output.
        // Only report the unconditional periodic check, never a promised time of receipt.
        static int nextCheck(long timer) {
            return OUTPUT_PERIOD - (int) (timer % OUTPUT_PERIOD);
        }

        int outputCheck(boolean conflict) {
            return conflict ? 0 : checkTicks;
        }

        boolean canRetry() {
            return retryTicks > 0 && rate > 0 && stored >= rate;
        }

        boolean preview() {
            return output == 0 && pending != null;
        }

        int routeCount() {
            return preview() ? pending.stackSize : output;
        }

        boolean forecastBlocked() {
            return preview() && route.path != SectionOutput.Path.OPEN;
        }

        private static int count(ItemStack stack) {
            return stack == null ? 0 : stack.stackSize;
        }

        static Row sample(BaseMetaTileEntity host, MTEBasicMachineWithRecipe machine, FabricationOutlet outlet,
            ForgeDirection inlet) {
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
            // GT rolls the result once at start, retains it through a retry and clears it at completion.
            // Do not rerun the recipe or count this as an item in an output slot.
            ItemStack product = duration > 0 ? machine.mOutputItems[0] : null;
            ItemStack pending = BendingRecipe.plain(product) ? product.copy() : null;
            int rate = duration > 0 && machine.mEUt > 0 && machine.mEUt <= 512 ? machine.mEUt : 0;
            SectionOutput route = outlet.inspect(machine, inlet, pending);
            boolean waiting = output > 0 && route.path == SectionOutput.Path.OPEN;
            Row row = new Row(
                state,
                Math.max(0, machine.mProgresstime),
                duration,
                reading.storedEU,
                state == State.CHARGE ? reading.recipeCheckEU : 0,
                input,
                output,
                rate,
                pending,
                route,
                // At -100 GT advances to zero for free, then tries to debit on the next tick.
                state == State.STALL ? 1 - machine.mProgresstime : 0,
                waiting ? nextCheck(host.getTimer()) : 0);
            return row.valid() ? row : null;
        }

        // A retry starts over at zero productive ticks. Never include a future cycle or external EU.
        long requiredEU() {
            if (state == State.CHARGE) return startEU;
            if (duration == 0 || rate == 0) return -1;
            return (long) (duration - progress) * rate;
        }

        long missingEU() {
            long required = requiredEU();
            return required < 0 ? -1 : Math.max(0, required - stored);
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
            if (!route.valid(routeCount())) return false;
            if (delivery.path == SectionOutput.Path.OPEN) {
                if (checkTicks < 1 || checkTicks > OUTPUT_PERIOD) return false;
            } else if (checkTicks != 0) return false;
            if (rate < 0 || rate > 512 || (pending != null && !BendingRecipe.plain(pending))) return false;
            if (duration == 0 && (rate != 0 || pending != null)) return false;
            if (state != State.CHARGE && startEU != 0) return false;
            if (state == State.STALL) {
                if (retryTicks < 1 || retryTicks > RETRY_WINDOW) return false;
            } else if (retryTicks != 0) return false;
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
                .writeByte(output)
                .writeShort(rate);
            PatternPage.writeStack(buf, pending);
            route.write(buf, preview());
            buf.writeByte(retryTicks)
                .writeShort(checkTicks);
        }

        private static Row read(PacketBuffer buf) {
            int tag = buf.readUnsignedByte();
            if (tag >= State.values().length) return null;
            int progress = buf.readInt(), duration = buf.readInt();
            long stored = buf.readLong();
            int start = buf.readInt(), input = buf.readUnsignedByte(), output = buf.readUnsignedByte();
            int rate = buf.readUnsignedShort();
            ItemStack pending = PatternPage.readStack(buf);
            SectionOutput route = SectionOutput.read(buf, output == 0 ? pending : null);
            Row row = new Row(
                State.values()[tag],
                progress,
                duration,
                stored,
                start,
                input,
                output,
                rate,
                pending,
                route,
                buf.readUnsignedByte(),
                buf.readUnsignedShort());
            return row.valid() ? row : null;
        }
    }

    /** Latest approved targets and physical stock, with no credit for inputs or work in progress. */
    static final class Totals {

        final Pos inlet;
        final SupplyPlan stock;
        final ItemStack[] products;

        Totals(Pos inlet, SupplyPlan stock, ItemStack bend, ItemStack wire) {
            this.inlet = inlet;
            this.stock = stock;
            products = new ItemStack[] { bend, wire };
        }

        private void write(PacketBuffer buf) {
            buf.writeInt(inlet.x)
                .writeInt(inlet.y)
                .writeInt(inlet.z);
            for (int i = 0; i < 2; i++) {
                PatternPage.writeStack(buf, products[i]);
                buf.writeByte(stock.required[i]);
            }
            stock.writeStock(buf);
        }

        private static Totals read(PacketBuffer buf, int dimension) {
            Pos inlet = new Pos(dimension, buf.readInt(), buf.readInt(), buf.readInt());
            ItemStack bend = PatternPage.readStack(buf);
            int plates = buf.readUnsignedByte();
            ItemStack wire = PatternPage.readStack(buf);
            int wires = buf.readUnsignedByte();
            if (!BendingRecipe.plain(bend) || !BendingRecipe.plain(wire)
                || plates < 1
                || plates > 64
                || wires < 1
                || wires > 64) return null;
            SupplyPlan stock = SupplyPlan.readStock(buf, inlet, bend, wire);
            if (stock == null) return null;
            stock.required[0] = plates;
            stock.required[1] = wires;
            return new Totals(inlet, stock, bend, wire);
        }
    }

    static final class Snapshot {

        final Row press, mill;
        private static final int HAS_TOTALS = 1, CONFLICT = 2;
        final Totals totals;
        final boolean conflict;
        private final long received = System.nanoTime();

        Snapshot(Row press, Row mill, Totals totals) {
            this(press, mill, totals, press.route.competesWith(mill.route));
        }

        private Snapshot(Row press, Row mill, Totals totals, boolean conflict) {
            this.conflict = conflict;
            this.totals = totals;
            this.press = press;
            this.mill = mill;
        }

        boolean hasOutput() {
            return press.output > 0 || mill.output > 0;
        }

        boolean checkRoute() {
            return conflict || hasOutput() || press.forecastBlocked() || mill.forecastBlocked();
        }

        boolean idle() {
            return press.state == State.IDLE && mill.state == State.IDLE;
        }

        void write(PacketBuffer buf) {
            press.write(buf);
            mill.write(buf);
            buf.writeByte((totals != null ? HAS_TOTALS : 0) | (conflict ? CONFLICT : 0));
            if (totals != null) totals.write(buf);
        }

        static Snapshot read(PacketBuffer buf, int dimension) {
            // Two rows of 32–44 bytes, one flags byte and 42 optional bytes for the last order.
            if (buf.readableBytes() < 65 || buf.readableBytes() > 131) return null;
            try {
                Row press = Row.read(buf);
                Row mill = Row.read(buf);
                if (press == null || mill == null) return null;
                int flags = buf.readUnsignedByte();
                if ((flags & ~(HAS_TOTALS | CONFLICT)) != 0) return null;
                boolean conflict = (flags & CONFLICT) != 0;
                if (conflict
                    && (press.route.path != SectionOutput.Path.OPEN || mill.route.path != SectionOutput.Path.OPEN))
                    return null;
                boolean hasTotals = (flags & HAS_TOTALS) != 0;
                if (buf.readableBytes() != (hasTotals ? 42 : 0)) return null;
                Totals totals = hasTotals ? Totals.read(buf, dimension) : null;
                if (hasTotals && totals == null || buf.isReadable()) return null;
                return new Snapshot(press, mill, totals, conflict);
            } catch (IllegalArgumentException | IndexOutOfBoundsException invalid) {
                return null;
            }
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
        latest = id == 1 ? Snapshot.read(buf, getSyncManager().getPlayer().dimension) : null;
    }

    Snapshot current() {
        Snapshot sample = latest;
        return sample != null && System.nanoTime() - sample.received < 2500000000L ? sample : null;
    }
}
