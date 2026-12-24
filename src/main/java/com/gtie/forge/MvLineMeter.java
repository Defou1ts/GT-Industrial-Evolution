package com.gtie.forge;

import static com.gtie.forge.ServerInteractionItem.tell;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;
import gregtech.api.metatileentity.implementations.MTEBasicGenerator;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTECable;

/** D00 E1. Observe one MV junction or two directly joined ends at server tick END. */
final class MvLineMeter {

    private static final Map<EntityPlayerMP, MvLineMeter> ACTIVE = new WeakHashMap<>();
    private final int slot;
    private final Segment selected;
    private Segment other;
    private final LineBalance balance = new LineBalance();
    private boolean ready;

    private static final class Segment {

        final Pos pos;
        final BaseMetaPipeEntity pipe;
        final MTECable cable;
        final Map<ForgeDirection, Port> ports = new EnumMap<>(ForgeDirection.class);
        final EnumSet<ForgeDirection> openEnds = EnumSet.noneOf(ForgeDirection.class);
        ForgeDirection link;
        boolean source, load;

        Segment(Pos pos, BaseMetaPipeEntity pipe) {
            this.pos = pos;
            this.pipe = pipe;
            cable = (MTECable) pipe.getMetaTileEntity();
        }

        boolean read(LineBalance.Tick tick, boolean ready, long voltage) {
            for (Port port : ports.values()) if (!port.read(tick, ready, voltage)) return false;
            return true;
        }
    }

    private MvLineMeter(EntityPlayerMP player, Pos pos, BaseMetaPipeEntity pipe) {
        selected = new Segment(pos, pipe);
        slot = player.inventory.currentItem;
    }

    static boolean start(EntityPlayerMP player, Pos pos, BaseMetaPipeEntity pipe) {
        MvLineMeter meter = new MvLineMeter(player, pos, pipe);
        ACTIVE.remove(player);
        if (!meter.inspect(player, true)) return tell(player, "gtie.meter.unknown");
        ACTIVE.put(player, meter);
        return tell(player, meter.other == null ? "gtie.meter.start" : "gtie.meter.start_pair");
    }

    static void clear() {
        ACTIVE.clear();
    }

    static void finishTick() {
        Iterator<Map.Entry<EntityPlayerMP, MvLineMeter>> iterator = ACTIVE.entrySet()
            .iterator();
        while (iterator.hasNext()) {
            Map.Entry<EntityPlayerMP, MvLineMeter> entry = iterator.next();
            EntityPlayerMP player = entry.getKey();
            MvLineMeter meter = entry.getValue();
            if (player != null && meter.measure(player)) continue;
            iterator.remove();
        }
    }

    private boolean measure(EntityPlayerMP player) {
        if (!player.isEntityAlive() || player.worldObj != selected.pipe.getWorldObj()) return false;
        if (!inspect(player, false) || !sample()) {
            tell(player, "gtie.meter.unknown");
            return false;
        }
        if (!balance.complete()) return true;
        tell(player, "gtie.meter.flow", balance.generation, balance.consumption, balance.loss);
        if (balance.controllers > 0)
            tell(player, "gtie.meter.controller", balance.controllers, balance.controllerEU, balance.shortTicks);
        if (other != null && supplyEnd().load) tell(player, "gtie.meter.split", balance.nearInput, balance.farInput);
        if (other != null) tell(
            player,
            "gtie.meter.path",
            balance.loss - balance.supplyCableLoss - balance.loadCableLoss,
            balance.supplyCableLoss,
            balance.loadCableLoss);
        tell(player, "gtie.meter.storage", balance.battery, balance.reserve);
        tell(player, "gtie.meter.deficit", balance.deficit());
        return false;
    }

    private Segment supplyEnd() {
        return selected.source ? selected : other;
    }

    private boolean sample() {
        LineBalance.Tick tick = new LineBalance.Tick();
        Segment supply = supplyEnd();
        Segment far = supply == selected ? other : selected;
        long first = supply.cable.mCableLossPerMeter;
        long voltage = LineBalance.MV - first;
        if (voltage <= 0 || !supply.read(tick, ready, voltage)) return false;
        long second = 0, amps = supply.cable.mAmperage;
        if (far != null) {
            tick.endSupplySegment();
            second = far.cable.mCableLossPerMeter;
            amps = far.cable.mAmperage;
            if (second >= voltage || !far.read(tick, ready, voltage - second)) return false;
        }
        // First END is the baseline. Do not count a partial tick from the click.
        if (ready) return balance.accept(tick, first, supply.cable.mAmperage, second, amps);
        ready = true;
        return true;
    }

    private static TileEntity existing(World world, Pos pos) {
        TileEntity tile = world.getChunkFromChunkCoords(pos.x >> 4, pos.z >> 4).chunkTileEntityMap
            .get(new ChunkPosition(pos.x & 15, pos.y, pos.z & 15));
        if (tile == null || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != pos.x
            || tile.yCoord != pos.y
            || tile.zCoord != pos.z) return null;
        return tile;
    }

    private boolean inspect(EntityPlayerMP player, boolean initial) {
        ItemStack tool = player.getHeldItem();
        Pos center = selected.pos;
        if (player.dimension != center.dimension || !player.capabilities.allowEdit
            || player.inventory.currentItem != slot
            || tool == null
            || tool.getItem() != GtieMod.configurationTool
            || tool.stackSize != 1
            || !(player.getDistanceSq(center.x + 0.5, center.y + 0.5, center.z + 0.5) <= 64)
            || !inspectEnd(player, tool, selected, initial)) return false;
        if (other == null) return selected.source && selected.load;
        // With sources at both ends the counters cannot identify each packet's direction.
        return inspectEnd(player, tool, other, initial) && selected.source != other.source
            && (selected.source ? other.load : selected.load);
    }

    private boolean inspectEnd(EntityPlayerMP player, ItemStack tool, Segment end, boolean initial) {
        Pos center = end.pos;
        MTECable cable = end.cable;
        BaseMetaPipeEntity pipe = end.pipe;
        if (!ConfigurationTool.editableOnAllSides(player, tool, center) || existing(player.worldObj, center) != pipe
            || pipe.getMetaTileEntity() != cable
            || cable.getBaseMetaTileEntity() != pipe
            || cable.mVoltage != LineBalance.MV) return false;

        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            Port port = end.ports.get(side);
            if (!cable.isConnectedAtSide(side)) {
                if (side == end.link || port != null || end.openEnds.contains(side)) return false;
                continue;
            }
            // Both ends validate the original tile, attachment and permission on every tick.
            if (side == end.link) continue;
            Pos pos = new Pos(
                center.dimension,
                center.x + side.offsetX,
                center.y + side.offsetY,
                center.z + side.offsetZ);
            if (!ConfigurationTool.editableOnAllSides(player, tool, pos)) return false;
            TileEntity tile = existing(player.worldObj, pos);
            if (tile instanceof BaseMetaPipeEntity
                && ((BaseMetaPipeEntity) tile).getMetaTileEntity() instanceof MTECable) {
                if (!initial || end != selected || other != null) return false;
                other = new Segment(pos, (BaseMetaPipeEntity) tile);
                end.link = side;
                other.link = side.getOpposite();
                continue;
            }
            // GT6-style placement can retain the attachment bit even when the supporting block is gone.
            if (tile == null && player.worldObj.getBlock(pos.x, pos.y, pos.z) == Blocks.air) {
                if (initial) end.openEnds.add(side);
                if (!end.openEnds.contains(side)) return false;
                continue;
            }
            if (!(tile instanceof BaseMetaTileEntity) || end.openEnds.contains(side)) return false;
            BaseMetaTileEntity host = (BaseMetaTileEntity) tile;
            if (!player.getUniqueID()
                .equals(host.getOwnerUuid()) || host.isDead()
                || !host.canAccessData()
                || host.getTimer() <= 20
                || !(host.getMetaTileEntity() instanceof MetaTileEntity)
                || host.getMetaTileEntity()
                    .getBaseMetaTileEntity() != host)
                return false;
            if (initial) {
                port = new Port(host);
                end.ports.put(side, port);
                if (port.machine instanceof MTEBasicMachine || port.machine instanceof MTEIndustrialController)
                    end.load = true;
                else end.source = true;
            }
            if (port == null || port.host != host
                || port.machine != host.getMetaTileEntity()
                || !port.supports(side.getOpposite())) return false;
        }
        return true;
    }

    // Only machines verified against paid recipe progress and the raw GT input counter.
    static boolean supportedLoad(int id) {
        return id == MetaTileEntityIDs.BENDING_MACHINE_MV.ID || id == MetaTileEntityIDs.WIREMILL_MV.ID
            || id == MetaTileEntityIDs.CHEMICAL_BATH_MV.ID;
    }

    private static final class Port {

        private final BaseMetaTileEntity host;
        private final MetaTileEntity machine;
        private final GtEnergyCounter counter = new GtEnergyCounter();
        private long stored;
        private int progress, duration, euPerTick;

        Port(BaseMetaTileEntity host) {
            this.host = host;
            machine = (MetaTileEntity) host.getMetaTileEntity();
        }

        boolean supports(ForgeDirection face) {
            int id = host.getMetaTileID();
            if (machine instanceof MTEIndustrialController)
                return id == MTEIndustrialController.ID && host.inputEnergyFrom(face, false)
                    && host.isAllowedToWork()
                    && ((MTEIndustrialController) machine).canConfigure(host.getOwnerUuid());
            if (machine instanceof MTEBasicMachine)
                return supportedLoad(id) && host.getStackInSlot(1) == null && host.inputEnergyFrom(face, false);
            if (!host.outputsEnergyTo(face, false)) return false;
            if (machine instanceof MTEBasicGenerator)
                return id == MetaTileEntityIDs.STEAM_TURBINE_MV.ID || id == MetaTileEntityIDs.GAS_TURBINE_MV.ID
                    || id == MetaTileEntityIDs.COMBUSTION_GENERATOR_MV.ID;
            return machine instanceof MTEBasicBatteryBuffer && (id == MetaTileEntityIDs.BATTERY_BUFFER_1_BY_1_MV.ID
                || id == MetaTileEntityIDs.BATTERY_BUFFER_2_BY_2_MV.ID
                || id == MetaTileEntityIDs.BATTERY_BUFFER_3_BY_3_MV.ID
                || id == MetaTileEntityIDs.BATTERY_BUFFER_4_BY_4_MV.ID);
        }

        boolean read(LineBalance.Tick tick, boolean ready, long voltage) {
            if (!counter.sample(host)) return false;
            long now = machine.getEUVar();
            if (now < 0) return false;
            long change = now - stored;
            stored = now;
            if (machine instanceof MTEIndustrialController) {
                // A packet may have arrived after the controller paid. Use its debit, not the active flag.
                long debit = ((MTEIndustrialController) machine).lineDebit();
                return debit >= 0 && (!ready || counter.output == 0 && counter.input % voltage == 0
                    && tick.controller(counter.input, change, debit));
            }
            if (machine instanceof MTEBasicMachine) {
                MTEBasicMachine load = (MTEBasicMachine) machine;
                // A finishing recipe may already have been replaced. Charge the previous recipe's rate.
                boolean advanced = progress >= 0 && progress < duration
                    && (load.mProgresstime == progress + 1 || (progress + 1 == duration && load.mProgresstime == 0));
                long paid = advanced ? euPerTick : 0;
                progress = load.mProgresstime;
                duration = load.mMaxProgresstime;
                euPerTick = load.mEUt;
                return !ready
                    || (counter.output == 0 && counter.input % voltage == 0 && tick.load(counter.input, change, paid));
            }
            if (!ready) return true;
            if (counter.input != 0) return false;
            return machine instanceof MTEBasicGenerator ? tick.generator(counter.output, change)
                : tick.buffer(counter.output);
        }
    }
}
