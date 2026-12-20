package com.gtie.forge;

import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.BindResult;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.Replacement;
import com.gtie.domain.IndustrialNetwork.TelemetryPort;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.interfaces.tileentity.RecipeMapWorkable;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.common.covers.Cover;

/** Server thread only. Revalidate the loaded host, owner and installed face on every read. */
final class GtTelemetryAdapter implements TelemetryPort {

    private final World world;
    private final UUID owner;

    GtTelemetryAdapter(World world, UUID owner) {
        this.world = world;
        this.owner = owner;
    }

    static IGregTechTileEntity ownedMachine(World world, Pos pos, UUID owner) {
        if (world == null || world.isRemote
            || owner == null
            || (owner.getMostSignificantBits() == 0 && owner.getLeastSignificantBits() == 0)
            || pos == null
            || world.provider.dimensionId != pos.dimension
            || pos.y < 0
            || pos.y >= world.getHeight()
            || !world.blockExists(pos.x, pos.y, pos.z)) return null;
        TileEntity tile = world.getTileEntity(pos.x, pos.y, pos.z);
        if (!(tile instanceof IGregTechTileEntity) || tile.isInvalid()
            || tile.getWorldObj() != world
            || tile.xCoord != pos.x
            || tile.yCoord != pos.y
            || tile.zCoord != pos.z) return null;
        IGregTechTileEntity machine = (IGregTechTileEntity) tile;
        if (machine.isDead() || !machine.canAccessData()
            || !owner.equals(machine.getOwnerUuid())
            || machine.getMetaTileEntity() == null
            || machine.getMetaTileEntity()
                .getBaseMetaTileEntity() != machine)
            return null;
        return machine;
    }

    private static UUID installedId(IGregTechTileEntity machine, ForgeDirection side) {
        if (!(machine instanceof BaseMetaTileEntity) || side == null || side == ForgeDirection.UNKNOWN) return null;
        Cover cover = machine.getCoverAtSide(side);
        if (!(cover instanceof MonitoringCover) || !cover.isValid()
            || cover.getTile() != machine
            || cover.getSide() != side) return null;
        return ((MonitoringCover) cover).nodeId();
    }

    static boolean hasMonitoringCover(BaseMetaTileEntity machine) {
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (installedId(machine, side) != null) return true;
        }
        return false;
    }

    /** An unreadable monitor cannot prove that the moved ID is unique on the two affected hosts. */
    static boolean clearOfCopies(BaseMetaTileEntity machine, UUID moving, ForgeDirection except) {
        for (ForgeDirection side : ForgeDirection.VALID_DIRECTIONS) {
            if (side == except || !(machine.getCoverAtSide(side) instanceof MonitoringCover)) continue;
            UUID id = installedId(machine, side);
            if (id == null || moving.equals(id)) return false;
        }
        return true;
    }

    Node sensorAt(Pos pos, ForgeDirection side) {
        return sensorAt(ownedMachine(world, pos, owner), pos, side);
    }

    static Node sensorFacingCable(World world, UUID owner, Pos pos, ForgeDirection side) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        // Using the tool on another MK I would select it, never bind a cover.
        if (machine == null || machine.getMetaTileEntity() instanceof MTEIndustrialController) return null;
        return sensorAt(machine, pos, side);
    }

    static MonitoringCover looseCover(World world, UUID actor, Node sensor) {
        ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces));
        IGregTechTileEntity machine = ownedMachine(world, sensor.pos, actor);
        if (machine == null || machine.getMetaTileEntity() instanceof MTEIndustrialController
            || !sensor.id.equals(installedId(machine, side))) return null;
        MonitoringCover cover = (MonitoringCover) machine.getCoverAtSide(side);
        return cover.loose() ? cover : null;
    }

    private static Node sensorAt(IGregTechTileEntity machine, Pos pos, ForgeDirection side) {
        UUID id = installedId(machine, side);
        return id == null ? null : new Node(id, Kind.SENSOR, pos, side.flag);
    }

    @Override
    public Reading read(Node sensor) {
        if (sensor == null || sensor.kind != Kind.SENSOR) return null;
        IGregTechTileEntity machine = ownedMachine(world, sensor.pos, owner);
        ForgeDirection face = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces));
        return sensor.id.equals(installedId(machine, face)) ? sample(machine, false) : null;
    }

    BindResult bindSensor(IndustrialNetwork network, Pos pos, ForgeDirection side) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        UUID id = installedId(machine, side);
        if (id == null || !network.canEdit(owner)) return BindResult.REJECTED;
        MonitoringCover cover = (MonitoringCover) machine.getCoverAtSide(side);
        return cover.bind(owner, network, new Node(id, Kind.SENSOR, pos, side.flag));
    }

    boolean replaceSensor(IndustrialNetwork network, Pos pos, ForgeDirection side, Replacement expected) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        UUID id = installedId(machine, side);
        if (id == null) return false;
        MonitoringCover cover = (MonitoringCover) machine.getCoverAtSide(side);
        return cover.replace(owner, network, new Node(id, Kind.SENSOR, pos, side.flag), expected);
    }

    boolean unbindSensor(IndustrialNetwork network, Pos pos, ForgeDirection side) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        return installedId(machine, side) != null
            && ((MonitoringCover) machine.getCoverAtSide(side)).unbind(owner, network);
    }

    boolean restore(IndustrialNetwork network, Node expected) {
        Pos pos = expected.pos;
        if (!network.canEdit(owner) || world.provider.dimensionId != pos.dimension) return false;
        if (expected.kind == Kind.CABLE || expected.kind == Kind.TERMINAL) {
            NetworkTile tile = NetworkTile.loadedAt(world, pos.x, pos.y, pos.z, expected.kind);
            return tile != null && tile.restore(network, expected);
        }
        if (expected.kind != Kind.SENSOR) return false;
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(expected.faces));
        return expected.id.equals(installedId(machine, side))
            && ((MonitoringCover) machine.getCoverAtSide(side)).restore(network, expected);
    }

    // Read-only terminal validation never changes membership or samples the machine.
    IGregTechTileEntity verified(IndustrialNetwork network, Node sensor) {
        IGregTechTileEntity machine = ownedMachine(world, sensor.pos, owner);
        ForgeDirection side = ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(sensor.faces));
        return sensor.id.equals(installedId(machine, side))
            && ((MonitoringCover) machine.getCoverAtSide(side)).linkedTo(network) ? machine : null;
    }

    // Missing or replaced sensors can outlive the GT removal callbacks (e.g. direct block replacement).
    IGregTechTileEntity boundMachine(IndustrialNetwork network, Node sensor) {
        if (!network.canEdit(owner) || sensor == null
            || !network.isLoaded(sensor.id)
            || network.sensor(sensor.id) != sensor) return null;
        IGregTechTileEntity machine = verified(network, sensor);
        if (machine != null) return machine;
        // A missed unload callback must not turn an absent chunk into a permanent deletion.
        if (world.blockExists(sensor.pos.x, sensor.pos.y, sensor.pos.z)) network.unbind(owner, sensor.id);
        else network.setLoaded(sensor.id, false);
        return null;
    }

    Reading readBound(IndustrialNetwork network, Node sensor) {
        IGregTechTileEntity machine = boundMachine(network, sensor);
        return machine == null ? null : sample(machine, NetworkMilestone.TELEMETRY.listener != null);
    }

    // Preserve owner-only hand diagnostics on bare machines without granting network access.
    Reading diagnose(Pos pos, ForgeDirection side) {
        IGregTechTileEntity machine = ownedMachine(world, pos, owner);
        if (machine == null || side == null || side == ForgeDirection.UNKNOWN) return null;
        if (machine.getCoverAtSide(side) instanceof MonitoringCover && installedId(machine, side) == null) return null;
        return sample(machine, false);
    }

    // GT's isUniversalEnergyStored changes mHasEnoughEnergy on failure. Never run that check or a
    // recipe lookup from a poll. Limit this to GT's standard machines with the known start gate.
    private static int recipeCharge(IGregTechTileEntity tile, MTEBasicMachine basic, long stored, long capacity) {
        if (basic.getClass() != MTEBasicMachineWithRecipe.class || basic.mMaxProgresstime != 0
            || basic.mProgresstime != 0
            || !tile.isAllowedToWork()
            || !basic.isElectric()
            || basic.isSteampowered()) return 0;
        long threshold = basic.getMinimumStoredEU() / 2;
        if (threshold <= stored || threshold > capacity
            || threshold > Integer.MAX_VALUE
            || tile.getUniversalEnergyStored() >= threshold) return 0;
        // Ignore the selector, battery and outputs. An input is not proof of a valid recipe.
        for (int i = 0; i < basic.mInputSlotCount; i++) {
            ItemStack input = basic.getStackInSlot(basic.getInputSlot() + i);
            if (input != null && input.stackSize > 0) return (int) threshold;
        }
        return 0;
    }

    private static Reading sample(IGregTechTileEntity machine, boolean includeRecipe) {
        long capacity = machine.getEUCapacity();
        long stored = machine.getStoredEU();
        if (capacity < 0 || stored < 0 || stored > capacity) return null;
        boolean active = machine.isActive();
        if (capacity > 0 && machine.getMetaTileEntity() instanceof MTEBasicMachine) {
            MTEBasicMachine basic = (MTEBasicMachine) machine.getMetaTileEntity();
            if (!active) {
                int threshold = recipeCharge(machine, basic, stored, capacity);
                if (threshold > 0) return Reading.awaitingCharge(stored, capacity, threshold);
            }
            // GT5 resets progress to -100 on a failed debit. The active bit can lag by one tick,
            // and isStuttering() stays true for the first five successful ticks after a retry.
            if (basic.mMaxProgresstime > 0 && basic.mEUt > 0
                && (basic.mProgresstime < 0 || basic.mProgresstime == 0 && basic.isStuttering())
                && basic.isElectric()
                && !basic.isSteampowered()
                && basic.canHaveInsufficientEnergy()
                && machine.isAllowedToWork()) return Reading.energyStall(stored, capacity);
        }
        if (includeRecipe && machine.getMetaTileEntity() instanceof RecipeMapWorkable) {
            try {
                if (((RecipeMapWorkable) machine.getMetaTileEntity()).getRecipeMap() != null) {
                    return new Reading(active, stored, capacity, machine.getProgress(), machine.getMaxProgress());
                }
            } catch (RuntimeException unsupported) {
                // Optional recipe evidence must never hide a valid energy reading.
            }
        }
        return new Reading(active, stored, capacity);
    }
}
