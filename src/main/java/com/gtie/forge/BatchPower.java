package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.forge.FabricationPlan.Lane;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;

/** Live machine charge for an HV quote. Never part of the order or a reservation. */
final class BatchPower extends SyncHandler<BatchPower> {

    static final class Charge {

        final int stored, capacity, threshold;

        private Charge(int stored, int capacity, int threshold) {
            this.stored = stored;
            this.capacity = capacity;
            this.threshold = threshold;
        }

        static Charge of(long stored, long capacity, long threshold) {
            if (stored < 0 || stored > capacity || capacity > 65535 || threshold <= 0 || threshold > capacity)
                return null;
            return new Charge((int) stored, (int) capacity, (int) threshold);
        }

        // GT checks half the minimum reserve before EVERY start. The last cycle must also finish.
        long required(Lane lane) {
            if (lane.cycles == 0) return 0;
            long perCycle = (long) lane.rate * lane.ticks;
            return perCycle * (lane.cycles - 1) + Math.max(perCycle, threshold);
        }

        long gap(Lane lane) {
            return Math.max(0, required(lane) - stored);
        }

        int fundedCycles(Lane lane) {
            if (lane.cycles == 0) return 0;
            long perCycle = (long) lane.rate * lane.ticks;
            long spare = stored - Math.max(perCycle, threshold);
            if (spare < 0 || perCycle <= 0) return 0;
            return (int) Math.min(lane.cycles, 1 + spare / perCycle);
        }

        int fundedItems(Lane lane) {
            return lane.cycles == 0 ? 0 : lane.forecast.stackSize / lane.cycles * fundedCycles(lane);
        }

        private void write(PacketBuffer buf) {
            buf.writeShort(stored)
                .writeShort(capacity)
                .writeShort(threshold);
        }

        private static Charge read(PacketBuffer buf) {
            return of(buf.readUnsignedShort(), buf.readUnsignedShort(), buf.readUnsignedShort());
        }
    }

    static final class Sample {

        final Charge press, mill;
        private final long received = System.nanoTime();

        private Sample(Charge press, Charge mill) {
            this.press = press;
            this.mill = mill;
        }

        private static Charge inspect(BaseMetaTileEntity host, MTEBasicMachineWithRecipe machine) {
            if (!host.canAccessData() || !machine.isElectric() || machine.isSteampowered()) return null;
            // isUniversalEnergyStored writes GT's energy flag. Read the tank and check threshold directly.
            return Charge.of(host.getStoredEU(), host.getEUCapacity(), machine.getMinimumStoredEU() / 2);
        }

        static Sample capture(BaseMetaTileEntity[] hosts, MTEBasicMachineWithRecipe[] machines) {
            return pair(inspect(hosts[0], machines[0]), inspect(hosts[1], machines[1]));
        }

        private static Sample pair(Charge press, Charge mill) {
            return press == null || mill == null ? null : new Sample(press, mill);
        }

        // Freeze only whole cycles. select rejects a zero share for either active machine.
        FabricationPlan fit(FabricationPlan requested) {
            return requested.portion(press.fundedCycles(requested.lanes[0]), mill.fundedCycles(requested.lanes[1]));
        }

        boolean covers(FabricationPlan selected) {
            return press.gap(selected.lanes[0]) == 0 && mill.gap(selected.lanes[1]) == 0;
        }

        void write(PacketBuffer buf) {
            press.write(buf);
            mill.write(buf);
        }

        static Sample read(PacketBuffer buf) {
            return buf.readableBytes() == 12 ? pair(Charge.read(buf), Charge.read(buf)) : null;
        }
    }

    private final FabricationPair source;
    private long next;
    private volatile Sample latest;

    BatchPower(FabricationPair source) {
        this.source = source;
    }

    Sample current() {
        Sample sample = latest;
        return sample != null && System.nanoTime() - sample.received < 2500000000L ? sample : null;
    }

    Charge current(int lane) {
        Sample sample = current();
        if (sample == null) return null;
        return lane == 0 ? sample.press : sample.mill;
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        long tick = GtieMod.TELEMETRY.tick();
        if (source == null || tick < next) return;
        next = tick + 5;
        EntityPlayer viewer = getSyncManager().getPlayer();
        if (viewer.openContainer != getSyncManager().getContainer()) return;
        Sample sample = source.power(viewer);
        if (sample != null) syncToClient(1, sample::write);
        else syncToClient(0, buf -> {});
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {}

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buf) {
        latest = id == 1 ? Sample.read(buf) : null;
    }
}
