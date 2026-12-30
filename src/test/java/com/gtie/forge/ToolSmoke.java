package com.gtie.forge;

import static net.minecraftforge.common.util.ForgeDirection.EAST;
import static net.minecraftforge.common.util.ForgeDirection.NORTH;
import static net.minecraftforge.common.util.ForgeDirection.SOUTH;
import static net.minecraftforge.common.util.ForgeDirection.WEST;

import java.util.UUID;
import java.util.function.IntConsumer;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.world.ChunkEvent;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.NetworkRegistry;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.domain.TerminalQuery.Filter;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.Event.Result;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import gregtech.api.GregTechAPI;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Single-run fixture. Only this disposable test explicitly prepares and reloads the machine chunk. */
public final class ToolSmoke {

    private final WorldServer world;
    private final Tester owner, stranger;
    private Tester returningOwner;
    private final IntConsumer questStep;
    private final QuestSmoke quests;
    private TelemetrySmoke telemetry;
    private ExpansionSmoke expansion;
    private IntConsumer diagnosis;
    private int repairTick;
    private byte[] idleFilter;
    private final int x, z;
    private static final int Y = 128;
    private DataCableTile near;
    private Node missingCover;
    private DataCableTile far;
    private final UUID farId;
    private final BaseMetaTileEntity controller;
    private final MTEIndustrialController root;
    private UUID sensorId;
    private Snapshot heldSample;
    private long chargeProbeTick;
    private boolean probedActive, probedCharge, probedChargeDirect;
    private boolean probedStall, probedDirect;
    private TerminalSmoke terminal, grouped, retired, watching;
    private TerminalTile branch;
    private Object branchBinding;
    private byte[] missingQuery;
    private int setupStep, gapStep, extensionStep, diagnosticStep, coverStep, routeStep;
    private Tester lookupPlayer, selectingPlayer, terminalPlayer;
    private Tester installer, coverLookup;
    private int installStep, coverRouteStep, terminalGapStep, cableGapStep, endpointGapStep;
    private int bareLookupStep, installedLookupStep;
    private Object isolatedBinding;
    private int ticks, waiting, settle, lowPowerTicks, conflictWait, faceStep, chargeStep, splitStep;
    private int branchStep;
    private int slotStep;
    private int controllerStep, pairStep;
    private int limitRepairStep;
    private java.util.List<Node> fullNetwork;
    private int sensorSlotStep;
    private Node isolatedNorth, targetEast;
    private final java.util.List<Node> offlineSensors = new java.util.ArrayList<>();
    private SlotRecoverySmoke slots;
    private Node offlineContact;
    private NBTTagCompound cableTag;
    private Object farBinding;
    private boolean unloaded, reloaded;
    private ForgeChunkManager.Ticket fixtureTicket;
    private boolean denyItem, denyBlock;

    ToolSmoke(WorldServer world, QuestSmoke quests) {
        this.world = world;
        ChunkCoordinates spawn = world.getSpawnPoint();
        // ChunkProviderServer keeps centers up to 128 blocks from spawn. Straddle its east boundary
        // so autosave cannot evict the terminal while the adjacent machine chunk is tested offline.
        int lastSpawnChunk = (spawn.posX + 128 - 8) >> 4;
        x = lastSpawnChunk * 16 + 14;
        z = (spawn.posZ >> 4) * 16 + 8;
        world.theChunkProviderServer.loadChunk(x >> 4, z >> 4);
        world.theChunkProviderServer.loadChunk((x + 2) >> 4, z >> 4);
        owner = new Tester(world, "GTIE-Owner");
        stranger = new Tester(world, "GTIE-Other");
        this.quests = quests;
        questStep = quests == null ? null : quests.verifyConnection(owner, stranger);
        owner.setPosition(x + 0.5, Y + 1, z + 0.5);
        stranger.setPosition(x + 0.5, Y + 1, z + 0.5);
        placeController();
        controller = (BaseMetaTileEntity) world.getTileEntity(x, Y, z);
        root = (MTEIndustrialController) controller.getMetaTileEntity();
        place(ItemList.Machine_MV_Macerator.get(1L), x + 3);
        place(new ItemStack(GtieMod.dataCable), x + 1);
        place(new ItemStack(GtieMod.dataCable), x + 2);
        near = DataCableTile.loadedAt(world, x + 1, Y, z);
        far = DataCableTile.loadedAt(world, x + 2, Y, z);
        require(near != null && far != null, "fixture");
        farId = far.nodeId();
        MinecraftForge.EVENT_BUS.register(this);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void protect(PlayerInteractEvent event) {
        if (event.entityPlayer != owner) return;
        if (denyItem) event.useItem = Result.DENY;
        if (denyBlock) event.useBlock = Result.DENY;
    }

    // Register both concrete event types. Forge 1.7.10 can already have cached the Load listener
    // list when this fixture is installed after spawn chunks have been loaded.
    @SubscribeEvent
    public void onUnload(ChunkEvent.Unload event) {
        if (fixtureChunk(event)) unloaded = true;
    }

    @SubscribeEvent
    public void onLoad(ChunkEvent.Load event) {
        if (unloaded && fixtureChunk(event)) reloaded = true;
    }

    private boolean fixtureChunk(ChunkEvent event) {
        return event.world == world && event.getChunk().xPosition == (x + 2) >> 4
            && event.getChunk().zPosition == z >> 4;
    }

    // Only the disposable fake-player fixture has no real player to keep the machine loaded across saves.
    private void holdMachineChunk() {
        require(fixtureTicket == null && world.blockExists(x + 2, Y, z), "hold only a loaded fixture");
        Object mod = Loader.instance()
            .getIndexedModList()
            .get(GtieMod.ID)
            .getMod();
        ForgeChunkManager.setForcedChunkLoadingCallback(mod, (tickets, level) -> {});
        fixtureTicket = ForgeChunkManager.requestTicket(mod, world, ForgeChunkManager.Type.NORMAL);
        require(fixtureTicket != null, "disposable fixture ticket");
        ForgeChunkManager.forceChunk(fixtureTicket, new ChunkCoordIntPair((x + 2) >> 4, z >> 4));
    }

    private void releaseMachineChunk() {
        ForgeChunkManager.releaseTicket(fixtureTicket);
        fixtureTicket = null;
    }

    // Keep the MK I running and its sensor attached while the scheduler misses 101 polls.
    void beforePolling() {
        if (heldSample != null && GtieMod.TELEMETRY.tick() - heldSample.tick <= 101)
            GtieMod.TELEMETRY.cancel(near.network());
    }

    private void checkSampleAge() {
        long now = GtieMod.TELEMETRY.tick();
        long age = now - heldSample.tick;
        if (age == 97) {
            checkSensorStatus("idle");
            require(snapshot() == heldSample, "old but valid probe renewed the reading");
        } else if (age == 100) {
            checkReporting(controller, owner.getGameProfile(), 1);
            require(snapshot() == heldSample && heldSample.state == State.IDLE, "sample valid at 100 ticks");
            require(
                root.inspectSensor(owner.getUniqueID(), sensorPos(), ForgeDirection.WEST).staleTicks == -1
                    && root.inspectSensor(owner.getUniqueID(), sensorPos(), ForgeDirection.WEST).reading
                        == heldSample.reading,
                "original reading at the expiry boundary");
        } else if (age == 101) {
            IChatComponent result = diagnose(controller, owner.getGameProfile(), 0, null);
            checkMissing(result, sensorPos(), WEST, "stale", null);
            expect(State.STALE);
            click(stranger, x + 3, false, "gtie.tool.denied");
            require(stranger.args.length == 0, "visitor received sample age");
            long stored = controller.getStoredEU();
            click(owner, x + 3, false, "gtie.tool.sensor_stale");
            require(java.util.Arrays.equals(owner.args, new Object[] { 101L }), "stale age without EU");
            require(
                controller.getStoredEU() == stored && snapshot().tick == heldSample.tick,
                "inspection side effects");
        } else if (age == 102) {
            expect(State.IDLE);
            checkReporting(controller, owner.getGameProfile(), 1);
            require(snapshot().tick == now, "first resumed sample");
        } else if (age == 105) {
            checkSensorStatus("idle");
            System.out.println("GTIE PASS: cover age 100 idle, 101 stale, visitor denied, 102 fresh, idle probe");
        } else if (age >= 108) heldSample = null;
    }

    private Pos sensorPos() {
        return new Pos(world.provider.dimensionId, x + 3, Y, z);
    }

    boolean tick() {
        // Use the normal four-tick tool interval without advancing the rest of the fixture.
        if (ticks == 17 && ++setupStep <= 32) {
            if (setupStep % 4 == 0) checkEarlyTerminal(setupStep / 4);
            return false;
        }
        if (ticks == 37 && ++extensionStep <= 16) {
            if (extensionStep % 4 == 0) checkExtensions(extensionStep / 4);
            return false;
        }
        if (ticks == 41 && ++coverStep <= 16) {
            if (coverStep % 4 == 0) checkCoverExtension(coverStep / 4);
            return false;
        }
        if (ticks == 41 && ++routeStep <= 24) {
            if (routeStep % 4 == 0) checkRepairRoute(routeStep / 4);
            return false;
        }
        if (ticks == 21 && ++conflictWait <= 8) {
            if (conflictWait == 4 || conflictWait == 8) checkReservedCover(conflictWait == 8);
            return false;
        }
        if (ticks == 21 && ++gapStep <= 28) {
            if (gapStep % 4 == 0) checkGap(gapStep / 4);
            return false;
        }
        if (ticks == 45) {
            // Wait out the tool cooldown with too little EU for even one poll.
            if (++lowPowerTicks < 4) return false;
            checkSensorPower("shortfall", 1L);
            require(controller.injectEnergyUnits(ForgeDirection.NORTH, 113, 1) == 1, "complete first 128 EU");
            ControllerPower start = root.powerStatus(owner.getUniqueID());
            require(start.status == ControllerPower.Status.READY && start.stored == 128, "ready before first debit");
            expect(State.NO_POWER);
            System.out.println("GTIE PASS: ready controller at 128 EU with unpowered sensor before first debit");
        }
        if (ticks >= 45 && ticks < 138 && controller.getStoredEU() < 128) {
            require(
                controller.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 1,
                "network power at step " + ticks + ", controller loaded " + world.blockExists(x, Y, z));
        }
        if (ticks == 53 && ++installStep <= 68) {
            if (installStep % 4 == 0) checkFirstCover(installStep / 4);
            return false;
        }
        // Pause before binding the last cable and again after fitting the cover.
        // Leave 25 ticks between placing the second MK I and injection. GT enables EU inputs after tick 20.
        if (ticks == 53 && coverRouteStep == 36 && ++bareLookupStep <= 45) {
            if (bareLookupStep % 5 == 0) checkFreshCover(bareLookupStep / 5, false);
            return false;
        }
        if (ticks == 53 && coverRouteStep == 44 && ++installedLookupStep <= 55) {
            if (installedLookupStep % 5 == 0) checkFreshCover(installedLookupStep / 5, true);
            return false;
        }
        if (ticks == 53 && ++coverRouteStep <= 52) {
            if (coverRouteStep % 4 == 0) checkCoverRoute(coverRouteStep / 4);
            return false;
        }
        if (ticks == 53 && ++terminalGapStep <= 32) {
            if (terminalGapStep % 4 == 0) checkTerminalGap(terminalGapStep / 4);
            return false;
        }
        if (ticks == 53 && ++cableGapStep <= 72) {
            if (cableGapStep % 4 == 0) checkCableGap(cableGapStep / 4);
            return false;
        }
        if (ticks == 53 && ++endpointGapStep <= 72) {
            if (endpointGapStep % 4 == 0) checkEndpointGap(endpointGapStep / 4);
            return false;
        }
        if (ticks == 53 && faceStep == 16 && ++diagnosticStep <= 8) {
            if (diagnosticStep == 4 || diagnosticStep == 8) checkUnboundCover(diagnosticStep == 8);
            return false;
        }
        if (ticks == 53 && faceStep == 16 && ++chargeStep <= 16) {
            checkChargeSearch();
            return false;
        }
        if (ticks == 53 && faceStep == 16 && ++splitStep <= 37) {
            checkBreakSearch();
            return false;
        }
        if (ticks == 53 && faceStep == 36 && ++sensorSlotStep <= 80) {
            checkSensorSlot(sensorSlotStep);
            return false;
        }
        if (ticks == 53 && ++faceStep <= 40) {
            checkLinkedFaces();
            return false;
        }
        if (ticks == 53 && ++branchStep <= 100) {
            checkBranchRepair(branchStep);
            return false;
        }
        if (ticks == 53 && ++slotStep <= 48) {
            checkSlotRecovery(slotStep <= 24 ? Kind.CABLE : Kind.TERMINAL, (slotStep - 1) % 24 + 1);
            return false;
        }
        if (ticks == 53 && controllerStep == 136 && ++limitRepairStep <= 40) {
            if (limitRepairStep % 4 == 0) checkLimitRepair(limitRepairStep / 4);
            return false;
        }
        if (ticks == 53 && controllerStep == 244 && ++pairStep <= 104) {
            if (pairStep % 4 == 0) {
                if (pairStep <= 48) checkPairJoin(pairStep / 4);
                else checkPairRepair((pairStep - 48) / 4);
            }
            return false;
        }
        if (ticks == 53 && ++controllerStep <= 556) {
            if (controllerStep <= 76) checkOtherController(controllerStep);
            else if (controllerStep <= 136) checkControllerSwitch(controllerStep - 76);
            else if (controllerStep % 4 == 0) {
                if (controllerStep <= 204) checkBridge((controllerStep - 136) / 4);
                else if (controllerStep <= 244) checkCableJoin((controllerStep - 204) / 4);
                else if (controllerStep <= 320) checkCableRepair((controllerStep - 244) / 4);
                else if (controllerStep <= 388) checkReservedCable((controllerStep - 320) / 4);
                else if (controllerStep <= 464) checkCoverGroup((controllerStep - 388) / 4);
                else if (controllerStep <= 504) checkSpare((controllerStep - 464) / 4);
                else checkFullController((controllerStep - 504) / 4);
            }
            return false;
        }
        if (heldSample != null) {
            checkSampleAge();
            return false;
        }
        if (telemetry != null) {
            if (!probedActive && machine().isActive() && snapshot().state == State.ACTIVE) {
                checkSensorStatus("active");
                probedActive = true;
                System.out.println("GTIE PASS: active cover sample " + owner.args[1] + " / " + owner.args[2] + " EU");
            }
            if (TelemetrySmoke.STALL && snapshot().reading != null && snapshot().reading.recipeCheckEU > 0) {
                if (!probedCharge) {
                    checkSensorStatus("precharge");
                    checkDeficit();
                    probedCharge = true;
                } else if (!probedChargeDirect && snapshot().tick >= chargeProbeTick + 5) {
                    click(owner, x + 3, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
                    owner.setSneaking(false);
                    checkDeficit();
                    probedChargeDirect = true;
                    System.out.println("GTIE PASS: tool and cover at 896 EU, 128 EU short of 1024");
                }
            }
            if (TelemetrySmoke.STALL && snapshot().reading != null && snapshot().reading.energyStall) {
                if (!probedStall) {
                    checkSensorStatus("energy_stall");
                    probedStall = true;
                } else if (!probedDirect && machine().getProgress() == 0) {
                    click(owner, x + 3, true, "gtie.diagnostic.energy_stall", 0.5F, 0.5F);
                    owner.setSneaking(false);
                    require(java.util.Arrays.equals(owner.args, new Object[] { 0L, 8192L }), "paused machine EU");
                    probedDirect = true;
                    System.out.println("GTIE PASS: tool on bound cover and bare face, EU pause 0 / 8192");
                }
            }
            if (telemetry.tick()) {
                require(!TelemetrySmoke.STALL || probedChargeDirect, "cover and direct probes before recipe check");
                require(!TelemetrySmoke.STALL || probedDirect, "cover and direct probes during EU pause");
                require(probedActive, "cover probe during the real macerator recipe");
                telemetry = null;
                diagnosis = quests.verifyDiagnosis(owner, stranger);
            }
            return false;
        }
        if (diagnosis != null) {
            exerciseRepair(++repairTick);
            diagnosis.accept(repairTick);
            if (repairTick == 18) {
                diagnosis = null;
                expansion = quests.beginExpansion(owner, stranger, controller);
            }
            return false;
        }
        if (expansion != null) {
            if (expansion.tick()) expansion = null;
            return false;
        }
        if (settle > 0) {
            if (ticks == 81 && (settle == 8 || settle == 4)) {
                owner.deniedFace = settle == 8 ? WEST : null;
                if (settle == 8) probeCable(x + 1, null);
                else probeCable(x + 1, WEST, WEST);
                owner.deniedFace = null;
                require(!world.blockExists(x + 2, Y, z), "cable inspection loaded its neighbor");
            }
            settle--;
            return false;
        }
        // Hodgepodge can defer an unload for 600 ticks after terrain generation. Wait for the
        // actual Forge event, without requesting or touching the chunk while the unload is queued.
        if (ticks == 80 && !unloaded) {
            require(++waiting <= 640, "no chunk unload event");
            return false;
        }
        ticks++;
        if (questStep != null) questStep.accept(ticks);
        switch (ticks) {
            case 13:
                click(owner, x + 3, true, "gtie.diagnostic.idle");
                require(java.util.Arrays.equals(owner.args, new Object[] { 0L, 8192L }), "generic GT machine");
                break;
            case 17:
                checkSlots(256, 32, 4);
                terminalPlayer = freshOwner();
                click(terminalPlayer, x, false, "gtie.tool.selected");
                break;
            case 21:
                installSensor();
                checkGap(0);
                break;
            case 25:
                // Copy only the identity into a freshly placed second MK I. No live graph may be transferred.
                NBTTagCompound original = new NBTTagCompound();
                root.saveNBTData(original);
                require(original.hasKey("gtieController", 10), "missing original identity");
                place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x - 1);
                BaseMetaTileEntity duplicate = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
                duplicate.getMetaTileEntity()
                    .loadNBTData(original);
                click(stranger, x, false, "gtie.tool.denied");
                require(stranger.args.length == 0, "no slot counts for visitor");
                checkGap(8);
                click(owner, x + 1, false, null);
                require(!near.connected(), "rate limit");
                break;
            case 29:
                BaseMetaTileEntity copy = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
                require(
                    !copy.isActive() && copy.getInputAmperage() == 0
                        && !((MTEIndustrialController) copy.getMetaTileEntity()).canConfigure(owner.getUniqueID()),
                    "duplicate root accepted");
                require(
                    world.setBlockToAir(x - 1, Y, z) && root.canConfigure(owner.getUniqueID()),
                    "duplicate removal damaged original");
                System.out.println("GTIE PASS: duplicate controller denied and original retained");
                click(stranger, x + 1, false, "gtie.tool.select");
                click(owner, x, true, "gtie.diagnostic.mk1.low_power");
                require(java.util.Arrays.equals(owner.args, new Object[] { 0L, 8192L, 16L }), "empty MK I");
                checkReporting(controller, owner.getGameProfile(), 0);
                checkReporting(controller, stranger.getGameProfile(), -1);
                break;
            case 33:
                owner.capabilities.allowEdit = false;
                click(owner, x + 1, false, "gtie.tool.denied");
                owner.capabilities.allowEdit = true;
                require(!near.connected(), "edit protection");
                break;
            case 34:
                click(stranger, x + 3, false, "gtie.tool.denied");
                require(stranger.args.length == 0, "no repair details for stranger");
                break;
            case 37:
                denyItem = true;
                click(owner, x + 1, false, null);
                denyItem = false;
                require(!near.connected(), "Forge item denial");
                owner.setPosition(x - 10, Y, z);
                click(owner, x + 1, false, null);
                owner.setPosition(x + 0.5, Y + 1, z + 0.5);
                require(!near.connected(), "range");
                click(owner, x + 1, false, "gtie.tool.bound");
                break;
            case 39:
                click(stranger, x, true, "gtie.diagnostic.denied");
                require(stranger.args.length == 0, "no MK I EU for stranger");
                break;
            case 41:
                click(owner, x + 2, false, "gtie.tool.bound");
                require(near.connected() && far.connected(), "tool connection");
                break;
            case 45:
                denyItem = true;
                click(owner, x + 3, false, null);
                denyItem = false;
                click(owner, x + 3, false, "gtie.tool.sensor_bound");
                expect(State.NO_POWER);
                require(controller.injectEnergyUnits(ForgeDirection.NORTH, 15, 1) == 1, "partial first supply");
                System.out.println("GTIE PASS: west cable hint, stranger denied, two cables bound and cover retried");
                break;
            case 48:
                expect(State.IDLE);
                require(root.sensorSnapshot(stranger.getUniqueID(), sensorId) == null, "foreign snapshot");
                // Exercise the polling delay while both chunks are young, before scheduling the unload.
                heldSample = snapshot();
                require(heldSample.tick == GtieMod.TELEMETRY.tick(), "fresh before polling pause");
                break;
            case 49:
                denyBlock = true;
                click(owner, x + 1, true, null);
                denyBlock = false;
                require(near.connected(), "Forge block denial");
                click(owner, x + 1, true, "gtie.tool.unbound");
                require(!near.connected() && !far.connected(), "explicit split");
                expect(State.DISCONNECTED);
                break;
            case 53:
                click(owner, x + 1, false, "gtie.tool.bound");
                require(far.connected(), "tool rejoin");
                expect(State.WAITING);
                // The controller-switch sequence can now cross autosave even without the quest fixture.
                holdMachineChunk();
                break;
            case 55:
                expect(State.IDLE);
                machine().setOwnerUuid(stranger.getUniqueID());
                require(root.inspectSensor(owner.getUniqueID(), sensorPos(), WEST) == null, "owner changed after poll");
                break;
            case 56:
                require(snapshot() == null, "owner changed");
                machine().setOwnerUuid(owner.getUniqueID());
                require(snapshot() == null, "no implicit transfer");
                break;
            case 57:
                click(owner, x + 3, false, "gtie.tool.sensor_bound");
                break;
            case 61:
                expect(State.IDLE);
                click(owner, x + 3, true, "gtie.tool.sensor_unbound");
                require(snapshot() == null, "explicit sensor unbind");
                break;
            case 65:
                require(
                    !unloaded && far.boundTo(owner.getUniqueID(), root) && far.connected(),
                    "original cable must stay live until the deliberate unload");
                click(owner, x + 3, false, "gtie.tool.sensor_bound");
                break;
            case 69:
                expect(State.IDLE);
                require(machine().detachCover(ForgeDirection.WEST) != null && snapshot() == null, "sensor removal");
                checkSlots(254, 32, 4);
                UUID previous = sensorId;
                installSensor();
                require(!previous.equals(sensorId) && snapshot() == null, "replacement sensor");
                break;
            case 73:
                click(owner, x + 3, false, "gtie.tool.sensor_bound");
                break;
            case 77:
                expect(State.IDLE);
                place(new ItemStack(GtieMod.terminal), x - 1);
                TerminalTile fresh = (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL);
                checkNewTarget(x - 1, true, null);
                hint(stranger, fresh, "denied");
                hint(owner, fresh, "setup");
                require(
                    fresh.network() == null && root.freeSlots(owner.getUniqueID()).terminals == 4,
                    "setup hint changed membership");
                click(owner, x - 1, false, "gtie.tool.terminal_bound");
                break;
            case 78:
                if (quests != null) {
                    telemetry = quests.beginTelemetry(
                        owner,
                        stranger,
                        (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL),
                        machine());
                }
                break;
            case 79:
                releaseMachineChunk();
                require(!unloaded && fixtureTicket == null, "start independent chunk unload");
                world.theChunkProviderServer.unloadChunksIfNotNearSpawn((x + 2) >> 4, z >> 4);
                break;
            case 81:
                require(!world.blockExists(x + 2, Y, z), "far chunk still loaded");
                require(!far.connected(), "absent chunk still connected");
                Node cable = new Node(farId, Kind.CABLE, new Pos(world.provider.dimensionId, x + 2, Y, z), 63);
                Node sensor = new Node(sensorId, Kind.SENSOR, sensorPos(), ForgeDirection.WEST.flag);
                IndustrialNetwork declared = NetworkSavedData.get(world)
                    .find(owner.getUniqueID(), cable);
                require(
                    declared != null && declared == NetworkSavedData.get(world)
                        .find(owner.getUniqueID(), sensor),
                    "lost declarations on unload");
                require(!declared.isLoaded(farId) && !declared.isLoaded(sensorId), "live reservations after unload");
                checkSlots(254, 31, 3);
                TerminalProtocol reserved = openTerminal().page(owner, null);
                require(
                    reserved != null && reserved.slots != null
                        && java.util.Arrays.equals(
                            owner.args,
                            new Object[] { reserved.slots.cables, reserved.slots.sensors, reserved.slots.terminals })
                        && reserved.slots.unloadedSensors == 1
                        && reserved.page.rows.get(0).state == State.UNLOADED,
                    "terminal and tool agree after real chunk unload");
                owner.openContainer = owner.inventoryContainer;
                System.out.println("GTIE PASS: terminal matches tool 254/31/3 with one unloaded sensor");
                checkReporting(controller, owner.getGameProfile(), 0);
                require(near.connected(), "near cable also disconnected");
                require(snapshot() == null && !world.blockExists(x + 3, Y, z), "unloaded sensor");
                require(
                    !root.bindCable(owner.getUniqueID(), new Pos(world.provider.dimensionId, x + 2, Y, z))
                        && !world.blockExists(x + 2, Y, z),
                    "unloaded cable not fetched");
                settle = 12; // Allow a full retry interval with the chunk still absent.
                break;
            case 85:
                require(!world.blockExists(x + 2, Y, z), "unexpected chunk reload");
                world.theChunkProviderServer.loadChunk((x + 2) >> 4, z >> 4);
                require(world.blockExists(x + 2, Y, z), "fixture did not reload");
                far = DataCableTile.loadedAt(world, x + 2, Y, z);
                require(far != null, "missing cable after reload");
                require(farId.equals(far.nodeId()), "changed UUID after reload");
                require(!far.connected(), "cold link after chunk reload");
                require(reloaded, "missing chunk load event");
                require(sensorId.equals(cover().nodeId()) && snapshot() == null, "cold sensor after reload");
                holdMachineChunk();
                machine().setOwnerUuid(stranger.getUniqueID());
                cableTag = new NBTTagCompound();
                far.writeToNBT(cableTag);
                NBTTagCompound changed = (NBTTagCompound) cableTag.copy();
                // Still conducts east-west, but its persisted mask no longer matches the declaration.
                changed.getCompoundTag("gtieCable")
                    .setInteger("faces", ForgeDirection.WEST.flag | ForgeDirection.EAST.flag);
                far.readFromNBT(changed);
                settle = 12;
                break;
            case 86:
                require(!far.connected() && snapshot() == null, "rejoined altered ports or foreign sensor");
                far.readFromNBT(cableTag);
                settle = 12;
                break;
            case 87:
                require(far.connected() && snapshot() == null, "automatic cable rejoin or host owner check");
                machine().setOwnerUuid(owner.getUniqueID());
                settle = 12;
                break;
            case 88:
                expect(State.IDLE);
                checkSensorStatus("idle");
                click(stranger, x + 3, false, "gtie.tool.denied");
                require(stranger.args.length == 0, "no bound sensor status for stranger");
                System.out.println("GTIE PASS: chunk rejoin without tool, mismatched ports and foreign owner denied");
                break;
            case 90:
                terminal = openTerminal();
                ControllerPower running = terminal.checkPage(State.IDLE, machine());
                require(
                    running.status == ControllerPower.Status.RUNNING && running.stored == controller.getStoredEU(),
                    "running controller in terminal");
                break;
            case 91:
            case 92:
                terminal.rejectEarlyUpdate();
                break;
            case 93:
                terminal.rejectEarlyUpdate();
                expect(State.IDLE);
                controller.disableWorking();
                break;
            case 94:
                expect(State.NO_POWER);
                ControllerPower disabled = terminal.checkPage(State.NO_POWER, machine());
                require(
                    disabled.status == ControllerPower.Status.DISABLED && disabled.stored == controller.getStoredEU()
                        && disabled.stored > 0,
                    "disabled controller in filtered terminal");
                terminal.unload();
                hint(owner, (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL), "rejoin");
                checkSensorPower("disabled");
                System.out.println("GTIE PASS: cover detected 1 EU shortfall and disabled MK I, visitor denied");
                controller.enableWorking();
                break;
            case 96:
                expect(State.IDLE);
                require(world.setBlockToAir(x + 3, Y, z), "remove monitored host");
                break;
            case 98:
                require(snapshot() == null, "missing host still reported");
                place(ItemList.Machine_MV_Macerator.get(1L), x + 3);
                break;
            case 99:
                ItemStack extra = new ItemStack(GtieMod.terminal);
                require(
                    world.isAirBlock(x + 2, Y, z + 1) && ((ItemBlock) extra.getItem())
                        .placeBlockAt(extra, owner, world, x + 2, Y, z + 1, 1, 0.5F, 1, 0.5F, 0),
                    "place branch terminal");
                branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z + 1, Kind.TERMINAL);
                require(
                    branch != null && root.configureTerminal(owner.getUniqueID(), branch, false)
                        && TerminalSession.open(owner, branch) != null,
                    "open branch terminal");
                branchBinding = branch.binding();
                retired = new TerminalSmoke(owner, stranger, branch);
                owner.openContainer = owner.inventoryContainer;
                watching = new TerminalSmoke(owner, stranger, branch);
                TerminalProtocol branchPage = watching.page(owner, null);
                String address = controller.xCoord + " " + controller.yCoord + " " + controller.zCoord;
                require(branchPage != null && address.equals(branchPage.controller.coordinates()), "live branch MK I");
                System.out.println("GTIE PASS: branch terminal located MK I " + address);
                farBinding = far.binding();
                // The replacement host to the east has no cover. Only the terminal is still linked locally on a cut.
                probeCable(x + 2, WEST, SOUTH, WEST);
                require(far.connected() && far.binding() == farBinding, "probe left cable connected");
                break;
            case 103:
                click(owner, x + 1, true, "gtie.tool.unbound");
                break;
            case 107:
                require(!retired.acceptsOwner() && owner.closeHints == 0, "silent after manual close");
                require(watching.page(stranger, null) == null && stranger.closeHints == 0, "private loss");
                require(!watching.acceptsOwner(), "container detects split");
                checkClosure("closed_split", 1);
                owner.openContainer = owner.inventoryContainer;
                hint(stranger, branch, "denied");
                hint(owner, branch, "split");
                require(branch.binding() == branchBinding && !branch.connected(), "split hint changed binding");
                long charge = controller.getStoredEU();
                int chunks = world.getChunkProvider()
                    .getLoadedChunkCount();
                click(owner, x + 2, false, "gtie.tool.cable_split");
                checkCableMessage(x + 2, null, null, SOUTH);
                require(
                    java.util.Arrays.equals(owner.args, new Object[] { (x + 1) + " " + Y + " " + z })
                        && controller.getStoredEU() == charge
                        && world.getChunkProvider()
                            .getLoadedChunkCount() == chunks,
                    "downstream cable must locate the upstream break without an EU debit or chunk load");
                require(!far.connected() && far.binding() == farBinding, "probe preserved split membership");
                click(stranger, x + 2, false, "gtie.tool.select");
                require(
                    stranger.args.length == 0 && stranger.message.getSiblings()
                        .isEmpty(),
                    "no cable details for visitor");
                System.out.println("GTIE PASS: downstream cable located upstream break " + owner.args[0]);
                break;
            case 111:
                owner.capabilities.allowEdit = false;
                hint(owner, branch, "denied");
                owner.capabilities.allowEdit = true;
                click(owner, x + 1, false, "gtie.tool.bound");
                break;
            case 115:
                require(
                    branch.binding() == branchBinding && TerminalSession.open(owner, branch) != null,
                    "repair reopens the same terminal");
                require(!watching.acceptsOwner(), "repair cannot revive old window");
                watching = new TerminalSmoke(owner, stranger, branch);
                require(watching.page(owner, null) != null, "fresh branch window after repair");
                require(world.setBlockToAir(x + 2, Y, z + 1), "remove branch terminal");
                require(!watching.acceptsOwner() && owner.closeHints == 1, "no hint for removed tile");
                owner.openContainer = owner.inventoryContainer;
                require("gtie.terminal.denied".equals(TerminalSession.recovery(owner, branch)), "removed tile hint");
                probeCable(x + 2, WEST, WEST);
                System.out.println("GTIE PASS: cable unload, hidden ports, rejoin, split without route and repair");
                require(
                    far.connected() && far.binding() == farBinding && farId.equals(far.nodeId()),
                    "same cable rejoined");
                break;
            case 119:
                click(owner, x - 1, false, "gtie.tool.link_ok");
                System.out
                    .println("GTIE PASS: owner probe, intact -> split -> intact, same cable binding and terminal");
                break;
            case 123:
                installSensor();
                require(snapshot() == null, "replacement host inherited binding");
                click(owner, x + 3, false, "gtie.tool.sensor_bound");
                break;
            case 124:
                terminal.checkRejoin();
                break;
            case 126:
                expect(State.IDLE);
                grouped = openTerminal();
                TerminalProtocol live = grouped.page(owner, null);
                checkTerminalSlots(live, 254);
                missingQuery = live.request(
                    TerminalQuery.select(
                        live.page.rows.get(0)
                            .coordinates(),
                        Filter.NO_READING,
                        Face.WEST));
                break;
            case 127:
                click(owner, x + 1, true, "gtie.tool.unbound");
                break;
            case 131:
                expect(State.DISCONNECTED);
                require(grouped.page(stranger, missingQuery) == null, "private missing readings");
                TerminalProtocol split = grouped.page(owner, missingQuery);
                checkTerminalSlots(split, 255);
                require(
                    split.sequence == 1 && split.page.total == 1
                        && split.page.rows.get(0).removedCable != null
                        && split.page.rows.get(0).state == State.DISCONNECTED,
                    "filtered break");
                missingQuery = split.request(
                    TerminalQuery.select(split.page.rows.get(0).removedCable.coordinates(), Filter.AT_BREAK, null));
                click(stranger, x + 3, false, "gtie.tool.denied");
                require(stranger.args.length == 0, "visitor received break position");
                click(owner, x + 3, false, "gtie.tool.sensor_split");
                require(
                    java.util.Arrays.equals(owner.args, new Object[] { (x + 1) + " " + Y + " " + z }),
                    "show missing upstream cable, not the cable against the cover");
                System.out.println("GTIE PASS: sensor located removed upstream cable " + owner.args[0]);
                expect(State.DISCONNECTED);
                break;
            case 135:
                owner.capabilities.allowEdit = false;
                require(grouped.page(owner, missingQuery) == null, "lost permission during query");
                owner.capabilities.allowEdit = true;
                require(!owner.openContainer.canInteractWith(owner), "lost permission permanently closed the window");
                owner.openContainer = owner.inventoryContainer;
                System.out.println("GTIE PASS: private WEST break query, visitor and revoked owner denied");
                click(owner, x + 1, false, "gtie.tool.bound");
                break;
            case 139:
                expect(State.IDLE);
                checkSensorStatus("idle");
                System.out.println("GTIE PASS: owner cover probe, idle, no power, split, same sensor recovered");
                require(owner.closeHints == 1, "no hint after losing permission or leaving range");
                watching = openTerminal();
                root.onUnload();
                require(watching.page(owner, null) == null, "sender detects controller unload");
                checkClosure("closed_rejoin", 2);
                owner.openContainer = owner.inventoryContainer;
                System.out.println("GTIE PASS: single private closure on split and unload, no stale pages or revival");
                terminal.checkRevoked();
                hint(owner, (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL), "rejoin");
                require(!far.connected() && snapshot() == null, "controller unload retained live state");
                require(
                    world.setBlockToAir(x, Y, z) && !far.connected() && snapshot() == null,
                    "cold controller removal");
                require(
                    NetworkSavedData.get(world)
                        .find(
                            owner.getUniqueID(),
                            new Node(farId, Kind.CABLE, new Pos(world.provider.dimensionId, x + 2, Y, z), 63))
                        == null,
                    "leaked cable reservation");
                require(machine().detachCover(ForgeDirection.WEST) != null, "cleanup cover");
                for (int i = 3; i >= 2; --i) require(world.setBlockToAir(x + i, Y, z), "far cleanup");
                releaseMachineChunk();
                placeController();
                break;
            case 164:
                hint(owner, (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL), "setup");
                System.out.println("GTIE PASS: terminal setup, rejoin, private split and repair, cable retry");
                click(owner, x + 1, false, "gtie.tool.select");
                require(!near.connected(), "replaced controller invalidates selection");
                MinecraftForge.EVENT_BUS.unregister(this);
                System.out.println(
                    "GTIE PASS: server polling, protected sensor binding, split, owner, replacement and unload");
                for (int i = 1; i >= -1; --i) require(world.setBlockToAir(x + i, Y, z), "near cleanup");
                System.out.println(
                    "GTIE PASS: tool authorization, split/rejoin, chunk unload/reload and replacement, wait ticks "
                        + waiting);
                return true;
            default:
                break;
        }
        return false;
    }

    private void checkClosure(String reason, int total) {
        require(!watching.acceptsOwner() && watching.page(owner, null) == null, "revoked window stays closed");
        require(
            owner.closeHints == total && ("gtie.terminal." + reason).equals(owner.last)
                && owner.args.length == 0
                && stranger.closeHints == 0,
            "one private hint " + reason + " got " + owner.last);
    }

    private void hint(Tester player, TerminalTile tile, String expected) {
        ItemStack held = player.getHeldItem();
        player.inventory.mainInventory[player.inventory.currentItem] = null;
        player.setSneaking(false);
        player.last = null;
        Object window = player.openContainer;
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, null, tile.xCoord, tile.yCoord, tile.zCoord, 1, 0.5F, 1, 0.5F);
        player.inventory.mainInventory[player.inventory.currentItem] = held;
        require(
            handled && ("gtie.terminal." + expected).equals(player.last)
                && player.args.length == 0
                && player.openContainer == window
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "tick " + ticks + " expected private hint " + expected + " got " + player.last);
    }

    private TerminalSmoke openTerminal() {
        return new TerminalSmoke(
            owner,
            stranger,
            (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL));
    }

    /** The first split stays hidden. Only the second, observed physical break should count. */
    private void exerciseRepair(int step) {
        switch (step) {
            case 1:
                terminal = openTerminal();
                TerminalProtocol all = terminal.page(owner, null);
                require(all != null && all.page.rows.get(0).state == State.IDLE, "before repair");
                idleFilter = all.request(TerminalQuery.of("", State.IDLE));
                click(owner, x + 1, true, "gtie.tool.unbound");
                break;
            case 5:
                expect(State.DISCONNECTED);
                TerminalProtocol hidden = terminal.page(owner, idleFilter);
                require(hidden != null && hidden.page.total == 0, "filtered split");
                checkMissing(
                    diagnose(controller, owner.getGameProfile(), 0, null),
                    sensorPos(),
                    WEST,
                    "disconnected",
                    near.node().pos);
                owner.openContainer = owner.inventoryContainer;
                click(owner, x + 1, false, "gtie.tool.bound");
                break;
            case 9:
                expect(State.IDLE);
                require(world.setBlockToAir(x + 1, Y, z), "break a live cable");
                break;
            case 10:
                expect(State.DISCONNECTED);
                checkMissing(
                    diagnose(controller, owner.getGameProfile(), 0, null),
                    sensorPos(),
                    WEST,
                    "disconnected",
                    new Pos(world.provider.dimensionId, x + 1, Y, z),
                    true);
                terminal = openTerminal();
                terminal.checkPage(State.DISCONNECTED, machine());
                owner.openContainer = owner.inventoryContainer;
                break;
            case 12:
                UUID removed = near.nodeId();
                place(new ItemStack(GtieMod.dataCable), x + 1);
                near = DataCableTile.loadedAt(world, x + 1, Y, z);
                require(near != null && !removed.equals(near.nodeId()) && !near.connected(), "unbound replacement");
                break;
            case 14:
                expect(State.DISCONNECTED);
                checkMissing(
                    diagnose(controller, owner.getGameProfile(), 0, null),
                    sensorPos(),
                    WEST,
                    "disconnected",
                    near.node().pos);
                click(owner, x + 1, false, "gtie.tool.bound");
                expect(State.WAITING);
                break;
            case 18:
                expect(State.IDLE);
                checkReporting(controller, owner.getGameProfile(), 1);
                System.out
                    .println("GTIE PASS: MK I upstream gap, replacement bind, recovery without diagnostic credit");
                break;
            default:
                break;
        }
    }

    private BaseMetaTileEntity machine() {
        require(world.blockExists(x + 3, Y, z), "machine chunk");
        return (BaseMetaTileEntity) world.getTileEntity(x + 3, Y, z);
    }

    private MonitoringCover cover() {
        return (MonitoringCover) machine().getCoverAtSide(ForgeDirection.WEST);
    }

    private void installSensor() {
        ItemStack tool = owner.getHeldItem();
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        owner.inventory.mainInventory[owner.inventory.currentItem] = item;
        owner.setSneaking(true);
        // The west face is hidden by a cable. Click the west edge of the top face.
        owner.theItemInWorldManager.activateBlockOrUseItem(owner, world, item, x + 3, Y, z, 1, 0.125F, 1, 0.5F);
        owner.inventory.mainInventory[owner.inventory.currentItem] = tool;
        sensorId = cover().nodeId();
        require(item.stackSize == 0 && sensorId != null, "sensor installation");
    }

    private Snapshot snapshot() {
        return root.sensorSnapshot(owner.getUniqueID(), sensorId);
    }

    private void expect(State state) {
        Snapshot sample = snapshot();
        require(
            sample != null && sample.state == state,
            "tick " + ticks + " expected " + state + " got " + (sample == null ? "none" : sample.state));
        if (state == State.IDLE) {
            require(
                sample.reading != null && sample.reading.storedEU == machine().getStoredEU()
                    && sample.reading.capacityEU == machine().getEUCapacity()
                    && GtieMod.TELEMETRY.tick() - sample.tick <= 1,
                "live macerator telemetry");
        } else require(sample.reading == null, "stale value");
    }

    private void checkTerminalSlots(TerminalProtocol message, int cables) {
        IndustrialNetwork.FreeSlots selected = root.freeSlots(owner.getUniqueID());
        require(
            message != null && message.slots != null
                && message.slots.cables == cables
                && message.slots.sensors == 31
                && message.slots.terminals == 3
                && message.slots.unloadedSensors == 0
                && selected.cables == message.slots.cables
                && selected.sensors == message.slots.sensors
                && selected.terminals == message.slots.terminals,
            "live terminal slots disagree with selection");
        System.out.println("GTIE PASS: terminal matches MK I " + cables + "/31/3");
    }

    private void checkSlots(int cables, int sensors, int terminals) {
        click(owner, x, false, "gtie.tool.selected");
        require(java.util.Arrays.equals(owner.args, new Object[] { cables, sensors, terminals }), "MK I free slots");
        if (cables != 256) require(
            owner.message.getSiblings()
                .isEmpty(),
            "already bound cable advertised");
        System.out.println("GTIE PASS: MK I free slots " + java.util.Arrays.toString(owner.args));
    }

    private Tester freshOwner() {
        Tester player = new Tester(world, owner.getGameProfile());
        player.setPosition(x + 0.5, Y + 1, z + 0.5);
        return player;
    }

    private void checkNewTarget(int target, boolean visible, ForgeDirection denied) {
        checkNewTarget(target, visible, denied, null, 0);
    }

    private void checkNewTarget(int target, boolean visible, ForgeDirection denied, String via, int cable) {
        // Reuse this session so implicit selection would make the next click bind instead of locating.
        if (lookupPlayer == null) lookupPlayer = freshOwner();
        Tester player = lookupPlayer;
        player.deniedFace = denied;
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        ItemStack held = player.getHeldItem()
            .copy();
        click(player, target, false, !visible ? "gtie.tool.select" : via == null ? "gtie.tool.select_at" : via);
        String mk = x + " " + Y + " " + z;
        Object[] address = !visible ? new Object[0]
            : via == null ? new Object[] { mk } : new Object[] { mk, cable + " " + Y + " " + z };
        require(
            java.util.Arrays.equals(player.args, address) && player.message.getSiblings()
                .isEmpty()
                && ItemStack.areItemStacksEqual(held, player.getHeldItem())
                && controller.getStoredEU() == charge
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount(),
            "unbound target lookup");
    }

    private void checkStartOptions(boolean visible, ForgeDirection denied) {
        if (selectingPlayer == null) selectingPlayer = freshOwner();
        Tester player = selectingPlayer;
        player.deniedFace = denied;
        click(player, x, false, "gtie.tool.selected");
        IChatComponent wire = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(player.message));
        java.util.List<IChatComponent> parts = wire.getSiblings();
        require(parts.size() == (visible ? 2 : 0), "unexpected MK I options " + parts);
        if (visible) {
            ChatComponentTranslation label = (ChatComponentTranslation) parts.get(1);
            require(
                "gtie.tool.can_bind".equals(label.getKey()) && label.getSiblings()
                    .isEmpty(),
                "one free cable");
            checkNeighbor((ChatComponentTranslation) label.getFormatArgs()[0], "cable", EAST);
        }
    }

    private void checkEarlyTerminal(int step) {
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), x - 2);
            place(new ItemStack(GtieMod.dataCable), x - 1);
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x + 1, z - 1);
        }
        TerminalTile terminal = (TerminalTile) NetworkTile.loadedAt(world, x - 2, Y, z, Kind.TERMINAL);
        DataCableTile cable = DataCableTile.loadedAt(world, x - 1, Y, z);
        UUID actor = owner.getUniqueID(), other = stranger.getUniqueID();
        NetworkRegistry registry = NetworkSavedData.get(world);
        Node rootNode = new Node(
            UUID.randomUUID(),
            Kind.CONTROLLER,
            new Pos(world.provider.dimensionId, x, Y + 20, z),
            63);
        NBTTagCompound original = new NBTTagCompound();
        cable.writeToNBT(original);
        if (step == 2) owner.deniedFace = EAST;
        if (step == 3) owner.deniedFace = WEST;
        if (step == 4) place(new ItemStack(GtieMod.dataCable), x - 3);
        if (step == 5 || step == 6) {
            NBTTagCompound changed = (NBTTagCompound) original.copy();
            NBTTagCompound data = changed.getCompoundTag("gtieCable");
            if (step == 5) data.setInteger("faces", EAST.flag);
            else {
                data.setLong("ownerMost", other.getMostSignificantBits());
                data.setLong("ownerLeast", other.getLeastSignificantBits());
            }
            cable.readFromNBT(changed);
        }
        if (step == 7 || step == 8) {
            // Block the identity and the position independently in a different, offline network.
            Node reservation = step == 7
                ? new Node(cable.nodeId(), Kind.CABLE, new Pos(world.provider.dimensionId, x, Y + 21, z), 63)
                : new Node(UUID.randomUUID(), Kind.CABLE, cable.node().pos, 63);
            registry.create(other, rootNode)
                .bind(other, reservation);
        }
        ItemStack held = owner.getHeldItem()
            .copy();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        click(owner, x - 2, false, step == 1 ? "gtie.tool.join_terminal" : "gtie.tool.no_path");
        checkNewTarget(x - 2, step == 1, owner.deniedFace, "gtie.tool.terminal_via", x - 1);
        Object[] expected = step == 1 ? new Object[] { (x - 1) + " " + Y + " " + z } : new Object[0];
        require(
            java.util.Arrays.equals(owner.args, expected) && owner.message.getSiblings()
                .isEmpty(),
            "private setup address " + step);
        require(
            terminal.binding() == null && cable.binding() == null
                && registry.available(terminal.node())
                && root.freeSlots(actor).terminals == 4
                && root.freeSlots(actor).cables == 256
                && ItemStack.areItemStacksEqual(held, owner.getHeldItem())
                && controller.getStoredEU() == charge
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "early terminal changed state");
        owner.deniedFace = null;
        if (step == 4) require(world.setBlockToAir(x - 3, Y, z), "remove second cable");
        if (step == 5 || step == 6) cable.readFromNBT(original);
        if (step >= 7) require(registry.remove(other, rootNode), "clear offline reservation");
        if (step == 8) {
            BaseMetaTileEntity second = (BaseMetaTileEntity) world.getTileEntity(x + 1, Y, z - 1);
            require(
                ((MTEIndustrialController) second.getMetaTileEntity()).readyController(actor) != null
                    && root.readyController(actor) != null,
                "two live controllers");
            lookupPlayer = freshOwner();
            checkNewTarget(x + 1, false, null);
            require(near.binding() == null && world.setBlockToAir(x + 1, Y, z - 1), "ambiguous cable stayed free");
            require(world.setBlockToAir(x - 2, Y, z) && world.setBlockToAir(x - 1, Y, z), "clear setup branch");
            System.out.println(
                "GTIE PASS: early terminal, both protections, ambiguity, ports, owner and offline ID/position");
        }
    }

    private void checkPairLookup(boolean terminal, ForgeDirection denied, boolean visible, String first, String last) {
        Tester player = freshOwner();
        player.deniedFace = denied;
        int target = terminal ? x + 2 : x + 3;
        int targetZ = terminal ? z - 1 : z;
        if (!visible) {
            checkRouteHint(player, target, targetZ, "gtie.tool.select");
            return;
        }
        clickAt(player, target, targetZ, false, "gtie.tool.select_at", terminal ? 0.5F : 0.125F, 0.5F);
        java.util.List<IChatComponent> parts = decodedParts(player);
        require(
            java.util.Arrays.equals(player.args, new Object[] { x + " " + Y + " " + z }) && parts.size() == 2,
            "select MK I before the two cables");
        ChatComponentTranslation order = (ChatComponentTranslation) parts.get(1);
        require(
            (terminal ? "gtie.tool.terminal_pair" : "gtie.tool.sensor_pair").equals(order.getKey())
                && java.util.Arrays.equals(order.getFormatArgs(), new Object[] { first, last }),
            "upstream cable first");
    }

    private void checkGap(int step) {
        UUID actor = owner.getUniqueID();
        if (step == 0) place(new ItemStack(GtieMod.terminal), x + 2, z - 1);
        NetworkRegistry registry = NetworkSavedData.get(world);
        IndustrialNetwork network = registry.networks()
            .stream()
            .filter(root::serves)
            .findFirst()
            .get();
        NBTTagCompound original = new NBTTagCompound();
        near.writeToNBT(original);
        java.util.List<Node> offline = new java.util.ArrayList<>();
        if (step == 1) owner.deniedFace = EAST;
        if (step == 2 || step == 3) {
            NBTTagCompound changed = (NBTTagCompound) original.copy();
            NBTTagCompound data = changed.getCompoundTag("gtieCable");
            if (step == 2) data.setInteger("faces", EAST.flag);
            else {
                UUID other = stranger.getUniqueID();
                data.setLong("ownerMost", other.getMostSignificantBits());
                data.setLong("ownerLeast", other.getLeastSignificantBits());
            }
            near.readFromNBT(changed);
        }
        if (step == 4) {
            // Two different first cables reach the far cable, one via an already bound detour.
            for (int i = 0; i <= 2; i++) place(new ItemStack(GtieMod.dataCable), x + i, z + 1);
            for (int i = 0; i < 2; i++)
                require(root.bindCable(actor, new Pos(world.provider.dimensionId, x + i, Y, z + 1)), "bound detour");
        }
        if (step == 5 || step == 6) {
            int count = IndustrialNetwork.CABLE_LIMIT - (step == 5 ? 1 : 0);
            for (int i = 0; i < count; i++) offline.add(
                new Node(UUID.randomUUID(), Kind.CABLE, new Pos(world.provider.dimensionId, x + i, Y + 30, z), 63));
        }
        if (step == 7)
            offline.add(new Node(near.nodeId(), Kind.CABLE, new Pos(world.provider.dimensionId, x, Y + 30, z), 63));
        for (Node node : offline) network.bind(actor, node);
        require(network.topologyReady(), "completed cable preview");
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        ItemStack tool = owner.getHeldItem()
            .copy();
        boolean eligible = step == 0 || step == 4 || step == 5 || step == 8;
        ForgeDirection denied = step == 1 ? EAST : null;
        checkNewTarget(x + 1, eligible, denied);
        checkStartOptions(eligible, denied);
        if (step == 6) {
            require(network.freeSlots(actor).cables == 0, "every cable slot occupied");
            network.unbind(actor, offline.remove(offline.size() - 1).id);
        }
        int free = network.freeSlots(actor).cables;
        if (step == 5 || step == 6) require(free == 1, "only one cable fits");
        String first = (x + 1) + " " + Y + " " + z, last = (x + 2) + " " + Y + " " + z;
        NetworkTile end = NetworkTile.loadedAt(world, x + 2, Y, z - 1, Kind.TERMINAL);
        boolean pair = step == 0 || step == 8;
        checkPairLookup(true, denied, pair, first, last);
        checkPairLookup(false, denied, pair, first, last);
        terminalPlayer.deniedFace = denied;
        clickAt(
            terminalPlayer,
            x + 2,
            z - 1,
            false,
            pair ? "gtie.tool.join_terminal_pair" : "gtie.tool.terminal_cable",
            0.5F,
            0.5F);
        require(
            java.util.Arrays.equals(terminalPlayer.args, pair ? new Object[] { first, last } : new Object[] { last })
                && terminalPlayer.message.getSiblings()
                    .isEmpty()
                && end != null
                && end.binding() == null
                && registry.available(end.node())
                && network.freeSlots(actor).terminals == 4,
            "private terminal order " + step);
        boolean sensor = step == 0 || step == 1 || step == 6;
        if (sensor) click(owner, x + 3, false, step == 0 ? "gtie.tool.join_cover_pair" : "gtie.tool.sensor_cable");
        else click(owner, x + 2, false, step == 8 ? "gtie.tool.cable_first" : "gtie.tool.no_path");
        Object[] expected = step == 0 ? new Object[] { first, last }
            : sensor ? new Object[] { last } : step == 8 ? new Object[] { first } : new Object[0];
        require(
            java.util.Arrays.equals(owner.args, expected) && owner.message.getSiblings()
                .isEmpty(),
            "ordered private cable addresses " + step);
        require(
            near.binding() == null && far.binding() == null
                && snapshot() == null
                && network.freeSlots(actor).cables == free
                && network.freeSlots(actor).sensors == 32
                && registry.available(far.node())
                && registry.available(near.node()) == (step != 7)
                && ItemStack.areItemStacksEqual(tool, owner.getHeldItem())
                && controller.getStoredEU() == charge
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "gap preview changed state " + step);
        owner.deniedFace = null;
        if (step == 2 || step == 3) near.readFromNBT(original);
        if (step == 4) for (int i = 2; i >= 0; i--) require(world.setBlockToAir(x + i, Y, z + 1), "clear detour");
        for (Node node : offline) network.unbind(actor, node.id);
        if (step == 8) {
            require(world.setBlockToAir(x + 2, Y, z - 1), "clear temporary terminal");
            System.out.println("GTIE PASS: empty selection, MK I and two cables in order for terminal and WEST cover");
            System.out.println("GTIE PASS: ordered terminal hints and unselected lookup, reservations and access");
        }
        if (step == 8) System.out.println(
            "GTIE PASS: ordered cable and cover hints, protected, closed, foreign, ambiguous, capacity and reserved");
        if (step == 8) System.out
            .println("GTIE PASS: new cable lookup and MK I options, duplicate paths, two roots and last slot");
    }

    private void checkExtensions(int step) {
        if (step == 1) place(new ItemStack(GtieMod.terminal), x + 1, z + 1);
        if (step == 1) checkNewTarget(x + 2, true, null);
        if (step == 2 || step == 3) {
            checkNewTarget(x + 3, step == 2, step == 2 ? null : EAST, "gtie.tool.cover_via", x + 2);
            require(
                far.binding() == null && sensorId.equals(cover().nodeId())
                    && root.freeSlots(owner.getUniqueID()).sensors == 32,
                "cover lookup must not bind");
            if (step == 3)
                System.out.println("GTIE PASS: WEST cover located MK I through free cable, denied EAST hidden");
        }
        NetworkTile terminal = NetworkTile.loadedAt(world, x + 1, Y, z + 1, Kind.TERMINAL);
        IndustrialNetwork network = near.network();
        UUID actor = owner.getUniqueID();
        java.util.List<Node> reserved = new java.util.ArrayList<>();
        if (step == 4) {
            for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++) {
                Node slot = new Node(
                    UUID.randomUUID(),
                    Kind.TERMINAL,
                    new Pos(world.provider.dimensionId, x, Y + 20 + i, z),
                    63);
                network.bind(actor, slot);
                reserved.add(slot);
            }
        }
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        owner.deniedFace = step == 2 ? EAST : step == 3 ? NORTH : null;
        click(owner, x + 1, false, "gtie.tool.link_ok");
        owner.deniedFace = null;
        IChatComponent wire = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(owner.message));
        java.util.List<IChatComponent> parts = wire.getSiblings();
        // Denying EAST also protects the opposite face on the controller west of this cable.
        if (step == 2) {
            require(
                parts.size() == 4 && "gtie.tool.cable_none".equals(((ChatComponentTranslation) parts.get(1)).getKey()),
                "protected controller or route leaked " + parts);
        } else {
            require(parts.size() == 6, "connections, route and options " + step + " " + parts);
            require(
                "gtie.tool.cable_toward".equals(((ChatComponentTranslation) parts.get(3)).getKey()),
                "missing route");
        }
        ChatComponentTranslation ready = (ChatComponentTranslation) parts.get(parts.size() - 1);
        require("gtie.tool.can_bind".equals(ready.getKey()) && ready.getFormatArgs().length == 1, "bind options");
        ChatComponentTranslation first = (ChatComponentTranslation) ready.getFormatArgs()[0];
        checkNeighbor(first, step <= 2 ? "terminal" : "cable", step <= 2 ? SOUTH : EAST);
        require(
            ready.getSiblings()
                .size() == (step == 1 ? 2 : 0),
            "protected or full candidate");
        if (step == 1) checkNeighbor(
            (ChatComponentTranslation) ready.getSiblings()
                .get(1),
            "cable",
            EAST);
        require(
            terminal.binding() == null && far.binding() == null
                && network.freeSlots(actor).cables == 255
                && network.freeSlots(actor).terminals == 4 - reserved.size()
                && controller.getStoredEU() == charge
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "extension probe changed state");
        if (step == 4) {
            for (Node slot : reserved) network.unbind(actor, slot.id);
            require(world.setBlockToAir(x + 1, Y, z + 1), "remove unbound terminal");
            System.out.println("GTIE PASS: extension SOUTH terminal and EAST cable, both protections and terminal cap");
        }
    }

    private void checkCoverExtension(int step) {
        UUID actor = owner.getUniqueID();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        Node sensor = new Node(sensorId, Kind.SENSOR, sensorPos(), WEST.flag);
        IndustrialNetwork network = far.network();
        require(far.connected() && NetworkSavedData.unreserved(world, sensor), "available west cover");
        if (step == 1) checkNewTarget(x + 3, true, null);
        if (step == 2) owner.deniedFace = WEST;
        if (step == 3) machine().setOwnerUuid(stranger.getUniqueID());
        if (step == 4) network.bind(actor, sensor);
        click(owner, x + 2, false, "gtie.tool.link_ok");
        IChatComponent reply = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(owner.message));
        java.util.List<IChatComponent> parts = reply.getSiblings();
        if (step == 1) {
            require(parts.size() == 6, "connection, direction and cover");
            ChatComponentTranslation ready = (ChatComponentTranslation) parts.get(5);
            require(
                "gtie.tool.can_bind".equals(ready.getKey()) && ready.getSiblings()
                    .isEmpty(),
                "one bind option");
            checkNeighbor((ChatComponentTranslation) ready.getFormatArgs()[0], "sensor", EAST);
        } else require(
            !IChatComponent.Serializer.func_150696_a(reply)
                .contains("gtie.tool.can_bind"),
            "protected, foreign or reserved cover visible");
        require(
            !network.isLoaded(sensorId) && network.sensorCount() == (step == 4 ? 1 : 0)
                && sensorId.equals(cover().nodeId())
                && charge == controller.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount(),
            "cable probe changed the cover or world");
        owner.deniedFace = null;
        if (step == 3) machine().setOwnerUuid(actor);
        if (step == 4) {
            network.unbind(actor, sensorId);
            System.out.println("GTIE PASS: EAST cover offered only when editable, owned and unreserved");
        }
    }

    private void checkRepairRoute(int step) {
        UUID actor = owner.getUniqueID();
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), x + 2, z - 1);
            branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z - 1, Kind.TERMINAL);
            require(
                root.configureTerminal(actor, branch, false)
                    && root.bindSensor(actor, sensorPos(), WEST) == IndustrialNetwork.BindResult.BOUND
                    && branch.connected()
                    && far.network()
                        .connected(sensorId),
                "both endpoints live");
            branchBinding = branch.binding();
            require(root.unbindCable(actor, near.node().pos) && root.unbindCable(actor, far.node().pos), "two cuts");
        }
        IndustrialNetwork network = branch.network();
        Node pending = new Node(UUID.randomUUID(), Kind.CABLE, new Pos(world.provider.dimensionId, x, Y + 20, z), 63);
        Node otherRoot = new Node(UUID.randomUUID(), Kind.CONTROLLER, pending.pos, 63);
        if (step == 1) owner.deniedFace = terminalPlayer.deniedFace = EAST;
        if (step == 2) network.bind(actor, pending);
        if (step == 3) {
            for (int i = 0; i <= 2; i++) place(new ItemStack(GtieMod.dataCable), x + i, z + 1);
            for (int i = 0; i < 2; i++)
                require(root.bindCable(actor, new Pos(world.provider.dimensionId, x + i, Y, z + 1)), "second route");
        }
        if (step == 4) {
            NetworkSavedData.get(world)
                .create(stranger.getUniqueID(), otherRoot)
                .bind(stranger.getUniqueID(), near.node());
        }
        require(network.topologyReady() && !branch.connected(), "complete split");
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        int slots = network.freeSlots(actor).cables;
        String key = step == 5 ? "gtie.tool.repair_pair" : step == 6 ? "gtie.tool.repair_one" : "gtie.tool.link_split";
        String first = (x + 1) + " " + Y + " " + z, last = (x + 2) + " " + Y + " " + z;
        Object[] expected = step == 5 ? new Object[] { first, last }
            : step == 6 ? new Object[] { last } : new Object[0];
        clickAt(terminalPlayer, x + 2, z - 1, false, key, 0.5F, 0.5F);
        click(owner, x + 3, false, key);
        require(
            java.util.Arrays.equals(terminalPlayer.args, expected) && java.util.Arrays.equals(owner.args, expected)
                && branch.binding() == branchBinding
                && !branch.connected()
                && far.binding() == null
                && (near.binding() != null) == (step == 6)
                && snapshot().state == State.DISCONNECTED
                && snapshot().reading == null
                && network.freeSlots(actor).cables == slots
                && controller.getStoredEU() == charge
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "private route " + step);
        owner.deniedFace = terminalPlayer.deniedFace = null;
        if (step == 2) network.unbind(actor, pending.id);
        if (step == 3) for (int i = 2; i >= 0; i--) require(world.setBlockToAir(x + i, Y, z + 1), "remove bypass");
        if (step == 4) {
            require(
                NetworkSavedData.get(world)
                    .remove(stranger.getUniqueID(), otherRoot),
                "clear foreign reservation");
        }
        if (step == 5) require(root.bindCable(actor, near.node().pos), "first repair cable");
        if (step == 6) {
            require(
                root.bindCable(actor, far.node().pos) && branch.connected()
                    && branch.binding() == branchBinding
                    && snapshot().state == State.NO_POWER
                    && network.freeSlots(actor).sensors == 31
                    && network.freeSlots(actor).terminals == 3,
                "same unpowered endpoints after repair");
            require(
                root.unbindSensor(actor, sensorPos(), WEST) && world.setBlockToAir(x + 2, Y, z - 1),
                "clear branch");
            System.out
                .println("GTIE PASS: terminal and cover repair, protected, pending, ambiguous, reserved, two then one");
        }
    }

    private void placeGapCable(DataCableTile support, ForgeDirection out) {
        Pos feed = support.node().pos;
        ItemStack tool = installer.getHeldItem();
        ItemStack cable = new ItemStack(GtieMod.dataCable);
        installer.inventory.mainInventory[installer.inventory.currentItem] = cable;
        installer.setSneaking(true);
        boolean used = installer.theItemInWorldManager.activateBlockOrUseItem(
            installer,
            world,
            cable,
            feed.x,
            Y,
            feed.z,
            out.ordinal(),
            0.5F + out.offsetX * 0.5F,
            0.5F,
            0.5F + out.offsetZ * 0.5F);
        installer.inventory.mainInventory[installer.inventory.currentItem] = tool;
        installer.setSneaking(false);
        DataCableTile placed = DataCableTile.loadedAt(world, feed.x + out.offsetX, Y, feed.z + out.offsetZ);
        require(
            used && cable.stackSize == 0
                && placed != null
                && placed.ownedBy(installer.getUniqueID())
                && placed.binding() == null,
            "one manually placed loose cable at " + out);
    }

    private void checkTerminalGap(int step) {
        int target = x + 1;
        Pos gap = new Pos(world.provider.dimensionId, target, Y, z - 1);
        String address = target + " " + Y + " " + gap.z;
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), target, z - 2);
            place(new ItemStack(GtieMod.dataCable), x + 2, z - 1);
            require(root.bindCable(installer.getUniqueID(), new Pos(gap.dimension, x + 2, Y, z - 1)), "second feed");
            return;
        }
        TerminalTile tile = (TerminalTile) NetworkTile.loadedAt(world, target, Y, z - 2, Kind.TERMINAL);
        if (step <= 5) {
            if (step == 3) installer.protectedBlock = gap;
            if (step <= 3) checkRouteHint(installer, target, z - 2, "gtie.tool.no_path");
            else checkRouteHint(
                installer,
                target,
                z - 2,
                step == 4 ? "gtie.tool.terminal_gap" : "gtie.tool.join_terminal",
                address);
            installer.protectedBlock = null;
            require(
                tile.binding() == null && (step == 5 || world.isAirBlock(target, Y, gap.z)),
                "manual terminal setup");
            // Two alternative sites become one site with two accessible feeds.
            if (step == 2) require(world.setBlock(x + 2, Y, z - 2, Blocks.stone), "obstruct second route");
            if (step == 4) placeGapCable(near, NORTH);
        } else if (step == 6) clickAt(installer, target, gap.z, false, "gtie.tool.bound", 0.5F, 0.5F);
        else if (step == 7) clickAt(installer, target, z - 2, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
        else {
            new TerminalSmoke(installer, stranger, tile).checkUnfilteredPage(State.IDLE, machine(), WEST);
            installer.openContainer = installer.inventoryContainer;
            require(
                world.setBlockToAir(target, Y, z - 2) && world.setBlockToAir(target, Y, gap.z)
                    && world.setBlockToAir(x + 2, Y, z - 1)
                    && world.setBlockToAir(x + 2, Y, z - 2),
                "clear terminal gap");
            System.out
                .println("GTIE PASS: terminal gap ambiguous, protected, two feeds, manual placement and live page");
        }
    }

    /** Build a branch over an empty site, then interrupt two links before the graph can settle. */
    private void checkCableGap(int step) {
        UUID actor = installer.getUniqueID();
        Pos gap = new Pos(world.provider.dimensionId, x + 1, Y, z - 1);
        String address = gap.x + " " + Y + " " + gap.z;
        int end = z - 2;
        if (step == 1) {
            place(new ItemStack(GtieMod.dataCable), gap.x, end);
            place(new ItemStack(GtieMod.terminal), gap.x, z - 3);
            place(new ItemStack(GtieMod.dataCable), x + 2, gap.z);
            require(root.bindCable(actor, new Pos(gap.dimension, x + 2, Y, gap.z)), "alternative input");
            return;
        }
        DataCableTile last = DataCableTile.loadedAt(world, gap.x, Y, end);
        TerminalTile tile = (TerminalTile) NetworkTile.loadedAt(world, gap.x, Y, z - 3, Kind.TERMINAL);
        if (step <= 7) {
            checkLooseGap(step, last, gap);
            require(
                last.binding() == null && tile.binding() == null && world.isAirBlock(gap.x, Y, gap.z),
                "preview reserved or placed a cable");
        } else if (step == 8) {
            checkRouteHint(installer, gap.x, end, "gtie.tool.cable_gap", address);
            placeGapCable(near, NORTH);
            require(world.setBlockToAir(x + 2, Y, end), "clear obstruction");
        } else if (step == 9) checkRouteHint(installer, gap.x, end, "gtie.tool.cable_first", address);
        else if (step == 10 || step == 17) clickAt(installer, gap.x, gap.z, false, "gtie.tool.bound", 0.5F, 0.5F);
        else if (step == 11) clickAt(installer, gap.x, end, false, "gtie.tool.bound", 0.5F, 0.5F);
        else if (step == 12) clickAt(installer, gap.x, z - 3, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
        else if (step == 13) {
            new TerminalSmoke(installer, stranger, tile).checkUnfilteredPage(State.IDLE, machine(), WEST);
            installer.openContainer = installer.inventoryContainer;
            isolatedBinding = last.binding();
            branchBinding = tile.binding();
            require(
                last.connected() && tile.connected()
                    && world.setBlockToAir(gap.x, Y, gap.z)
                    && world.setBlockToAir(x + 2, Y, gap.z),
                "interrupt two links");
            System.out.println("GTIE PASS: loose cable gap, existing cable preferred, two binds and live terminal");
        } else if (step <= 16) {
            if (step == 14) installer.protectedBlock = gap;
            long charge = controller.getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            ItemStack tool = installer.getHeldItem()
                .copy();
            clickAt(
                installer,
                gap.x,
                end,
                false,
                step == 14 ? "gtie.tool.link_split" : step == 15 ? "gtie.tool.repair_gap" : "gtie.tool.repair_one",
                0.5F,
                0.5F);
            installer.protectedBlock = null;
            require(
                java.util.Arrays.equals(installer.args, step == 14 ? new Object[0] : new Object[] { address })
                    && !tile.connected()
                    && !last.connected()
                    && last.binding() == isolatedBinding
                    && tile.binding() == branchBinding
                    && charge == controller.getStoredEU()
                    && chunks == world.getChunkProvider()
                        .getLoadedChunkCount()
                    && ItemStack.areItemStacksEqual(tool, installer.getHeldItem())
                    && root.freeSlots(actor).cables == 253,
                "private placement guidance preserves the split");
            if (step == 15) placeGapCable(near, NORTH);
        } else {
            require(
                last.binding() == isolatedBinding && tile.binding() == branchBinding
                    && last.connected()
                    && tile.connected(),
                "original branch reconnected");
            new TerminalSmoke(installer, stranger, tile).checkUnfilteredPage(State.IDLE, machine(), WEST);
            installer.openContainer = installer.inventoryContainer;
            require(
                world.setBlockToAir(gap.x, Y, z - 3) && world.setBlockToAir(gap.x, Y, end)
                    && world.setBlockToAir(gap.x, Y, gap.z)
                    && root.freeSlots(actor).cables == 254,
                "clear cable branch");
            System.out.println("GTIE PASS: bound branch gap, protected, one replacement and same live terminal");
        }
    }

    private void checkLooseGap(int step, DataCableTile last, Pos gap) {
        IndustrialNetwork network = near.network();
        UUID actor = installer.getUniqueID();
        int end = last.zCoord;
        if (step == 3) {
            // One usable existing cable and one empty alternative.
            place(new ItemStack(GtieMod.dataCable), x + 2, end);
            checkRouteHint(installer, gap.x, end, "gtie.tool.cable_first", (x + 2) + " " + Y + " " + end);
            require(
                world.setBlockToAir(x + 2, Y, end) && world.setBlock(x + 2, Y, end, Blocks.stone),
                "close alternative");
            return;
        }
        if (step == 4) {
            java.util.List<Node> reserved = SlotRecoverySmoke.fillCables(network);
            network.unbind(actor, reserved.remove(reserved.size() - 1).id);
            require(network.topologyReady() && root.freeSlots(actor).cables == 1, "one cable slot");
            checkRouteHint(installer, gap.x, end, "gtie.tool.no_path");
            for (Node node : reserved) network.unbind(actor, node.id);
            return;
        }
        if (step == 5) installer.protectedBlock = gap;
        NBTTagCompound original = new NBTTagCompound();
        if (step == 6) {
            last.writeToNBT(original);
            NBTTagCompound closed = (NBTTagCompound) original.copy();
            closed.getCompoundTag("gtieCable")
                .setInteger("faces", NORTH.flag);
            last.readFromNBT(closed);
        }
        UUID reservation = UUID.randomUUID();
        if (step == 7) network.bind(actor, new Node(reservation, Kind.SENSOR, gap, Face.DOWN.mask()));
        checkRouteHint(installer, gap.x, end, "gtie.tool.no_path");
        installer.protectedBlock = null;
        if (step == 6) last.readFromNBT(original);
        if (step == 7) network.unbind(actor, reservation);
    }

    /** The terminal and the WEST cover share a loose cable. Probe both before touching the line. */
    private void checkEndpointGap(int step) {
        UUID actor = owner.getUniqueID();
        Pos gap = new Pos(world.provider.dimensionId, x + 1, Y, z);
        String first = gap.x + " " + Y + " " + z;
        String last = (x + 2) + " " + Y + " " + z;
        if (step == 1) {
            click(owner, x + 3, true, "gtie.tool.sensor_unbound");
            require(root.unbindCable(actor, far.node().pos) && world.setBlockToAir(gap.x, Y, z), "open upstream gap");
            place(new ItemStack(GtieMod.terminal), x + 2, z + 1);
            branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z + 1, Kind.TERMINAL);
            for (int i = 0; i < 2; i++) {
                place(new ItemStack(GtieMod.dataCable), x + i, z - 1);
                require(root.bindCable(actor, new Pos(gap.dimension, x + i, Y, z - 1)), "alternate route");
            }
            return;
        }
        if (step <= 6 || step == 8) {
            IndustrialNetwork network = NetworkSavedData.get(world)
                .networks()
                .stream()
                .filter(root::serves)
                .findFirst()
                .get();
            java.util.List<Node> reserved = java.util.Collections.emptyList();
            if (step == 3) installer.protectedBlock = owner.protectedBlock = gap;
            if (step == 4) {
                reserved = SlotRecoverySmoke.fillCables(network);
                network.unbind(actor, reserved.remove(reserved.size() - 1).id);
                require(network.topologyReady() && network.freeSlots(actor).cables == 1, "only one free slot");
            }
            String suffix = step == 5 ? "_pair_gap" : "_cable";
            Object[] args = step == 5 || step == 6 ? new Object[] { first, last } : new Object[] { last };
            checkRouteHint(
                installer,
                x + 2,
                z + 1,
                step == 6 ? "gtie.tool.join_terminal_pair"
                    : step == 8 ? "gtie.tool.join_terminal" : "gtie.tool.terminal" + suffix,
                args);
            checkRouteHint(
                owner,
                x + 3,
                z,
                step == 6 ? "gtie.tool.join_cover_pair"
                    : step == 8 ? "gtie.tool.join_cover" : "gtie.tool.sensor" + suffix,
                args);
            require(branch.binding() == null && far.binding() == null && snapshot() == null, "no implicit binds");
            installer.protectedBlock = owner.protectedBlock = null;
            if (step == 2) for (int i = 1; i >= 0; i--) require(world.setBlockToAir(x + i, Y, z - 1), "remove detour");
            for (Node node : reserved) network.unbind(actor, node.id);
        } else if (step == 7 || step == 15) click(owner, gap.x, false, "gtie.tool.bound");
        else if (step == 9 || step == 17) click(owner, x + 2, false, "gtie.tool.bound");
        else if (step == 10) {
            click(owner, x + 3, false, "gtie.tool.sensor_bound");
            clickAt(installer, x + 2, z + 1, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
        } else if (step == 11 || step == 18) {
            expect(State.IDLE);
            require(
                farId.equals(far.nodeId()) && sensorId.equals(cover().nodeId())
                    && far.connected()
                    && branch.connected()
                    && root.freeSlots(actor).cables == 254,
                "original IDs and live line");
            new TerminalSmoke(installer, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            installer.openContainer = installer.inventoryContainer;
            if (step == 11) {
                System.out
                    .println("GTIE PASS: terminal and WEST cover located upstream gap, ordered binds and live EU");
                branchBinding = branch.binding();
                require(root.unbindCable(actor, far.node().pos) && world.setBlockToAir(gap.x, Y, z), "two cuts");
            } else {
                checkReporting(controller, owner.getGameProfile(), 1);
                require(branch.binding() == branchBinding && world.setBlockToAir(x + 2, Y, z + 1), "same terminal");
                System.out.println("GTIE PASS: MK I two-cable repair, protected gap hidden, live host cleared advice");
                System.out.println("GTIE PASS: endpoint repair across loose cable, two binds restored the same links");
            }
        } else {
            if (step == 12) installer.protectedBlock = owner.protectedBlock = gap;
            String key = step == 12 ? "gtie.tool.link_split"
                : step == 13 ? "gtie.tool.repair_pair_gap"
                    : step == 14 ? "gtie.tool.repair_pair" : "gtie.tool.repair_one";
            Object[] args = step == 12 ? new Object[0]
                : step == 16 ? new Object[] { last } : new Object[] { first, last };
            checkRouteHint(installer, x + 2, z + 1, key, args);
            click(owner, x + 3, false, key);
            IChatComponent report = diagnose(controller, owner.getGameProfile(), 0, step == 12 ? gap : null);
            if (step == 13 || step == 14) {
                checkMissing(report, sensorPos(), WEST, "disconnected", gap, step == 13, far.node().pos);
                checkMissing(
                    diagnose(controller, owner.getGameProfile(), 0, far.node().pos),
                    sensorPos(),
                    WEST,
                    "disconnected",
                    null);
            } else checkMissing(report, sensorPos(), WEST, "disconnected", step == 16 ? far.node().pos : null);
            require(
                java.util.Arrays.equals(owner.args, args) && branch.binding() == branchBinding
                    && !branch.connected()
                    && far.binding() == null,
                "repair guidance leaves both endpoints disconnected");
            expect(State.DISCONNECTED);
            installer.protectedBlock = owner.protectedBlock = null;
        }
        if (step == 5 || step == 13) {
            placeGapCable(far, WEST);
            near = DataCableTile.loadedAt(world, gap.x, Y, z);
        }
    }

    /** A fresh tool session must find the running MK I without selecting it or editing the cable. */
    private void checkFreshCover(int step, boolean installed) {
        Pos host = new Pos(world.provider.dimensionId, x + 1, Y, z + 3);
        Pos last = new Pos(host.dimension, host.x, Y, host.z - 1);
        UUID actor = owner.getUniqueID();
        if (step == 1) {
            coverLookup = freshOwner();
            if (installed) require(root.unbindCable(actor, last), "loose cable against installed cover");
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x, last.z);
            return;
        }
        DataCableTile cable = DataCableTile.loadedAt(world, last.x, Y, last.z);
        if (step == 8) {
            clickAt(coverLookup, last.x, last.z, false, "gtie.tool.select_at", 0.5F, 0.5F);
            require(cable.binding() == null, "diagnostic selected a controller");
            return;
        }
        if (step == 9) {
            installer = coverLookup;
            click(installer, x, false, "gtie.tool.selected");
            return;
        }
        if (step == 10) {
            clickAt(installer, last.x, last.z, false, "gtie.tool.bound", 0.5F, 0.5F);
            coverLookup = freshOwner();
            return;
        }
        IndustrialNetwork network = near.network();
        BaseMetaTileEntity other = (BaseMetaTileEntity) world.getTileEntity(x, Y, last.z);
        if (step == 2) coverLookup.protectedBlock = new Pos(host.dimension, last.x, Y, last.z - 1);
        if (step == 3) coverLookup.protectedBlock = network.controllerPosition();
        java.util.List<Node> reserved = java.util.Collections.emptyList();
        if (step == 4) reserved = SlotRecoverySmoke.fillCables(network);
        if (step == 5) reserved = SlotRecoverySmoke.fillEndpoints(network);
        require(network.topologyReady(), "settled fresh cover lookup");
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        ItemStack tool = coverLookup.getHeldItem()
            .copy();
        clickAt(coverLookup, host.x, host.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        coverLookup.protectedBlock = null;
        require(
            ItemStack.areItemStacksEqual(tool, coverLookup.getHeldItem()) && charge == controller.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && (cable.binding() != null) == (step == 11)
                && root.inspectSensor(actor, host, NORTH) == null,
            "lookup changed inventory, energy, chunks or links");
        for (Node node : reserved) network.unbind(actor, node.id);
        java.util.List<IChatComponent> parts = decodedParts(coverLookup);
        boolean visible = step == 6 || step == 11;
        require(parts.size() == (installed ? visible ? 4 : 2 : visible ? 6 : 0), "fresh cover " + step + " " + parts);
        String address = x + " " + Y + " " + z;
        if (installed) {
            ChatComponentTranslation label = (ChatComponentTranslation) parts.get(1);
            require(
                "gtie.tool.unbound_covers".equals(label.getKey())
                    && "gtie.tool.face.2".equals(((ChatComponentTranslation) label.getFormatArgs()[0]).getKey()),
                "only unbound NORTH");
            if (visible) {
                ChatComponentTranslation route = (ChatComponentTranslation) parts.get(3);
                Object[] expected = step == 11 ? new Object[] { address }
                    : new Object[] { address, last.x + " " + Y + " " + last.z };
                require(
                    (step == 11 ? "gtie.tool.cover_controller" : "gtie.tool.cover_via").equals(route.getKey())
                        && java.util.Arrays.equals(expected, route.getFormatArgs()),
                    "installed cover route");
            }
        } else if (visible) {
            ChatComponentTranslation select = (ChatComponentTranslation) parts.get(1);
            ChatComponentTranslation install = (ChatComponentTranslation) parts.get(5);
            require(
                "gtie.tool.select_at".equals(select.getKey()) && address.equals(select.getFormatArgs()[0])
                    && "gtie.tool.install_cover".equals(install.getKey())
                    && "gtie.tool.face.2".equals(((ChatComponentTranslation) install.getFormatArgs()[0]).getKey()),
                "controller before cable and NORTH");
            checkCableAction(parts.get(3), last, false);
        }
        if (step == 6) require(other.injectEnergyUnits(NORTH, 128, 1) == 1, "power second possible feed");
        if (step == 7) require(other.isActive() && world.setBlockToAir(x, Y, last.z), "clear competing MK I");
    }

    /** A bare host one cable further out than the single-site fixture. */
    private void checkCoverRoute(int step) {
        UUID actor = installer.getUniqueID();
        Pos host = new Pos(world.provider.dimensionId, x + 1, Y, z + 3);
        Pos gap = new Pos(host.dimension, host.x, Y, z + 1);
        Pos last = new Pos(host.dimension, host.x, Y, z + 2);
        if (step == 1) {
            place(ItemList.Machine_MV_Macerator.get(1L), host.x, host.z);
            place(new ItemStack(GtieMod.dataCable), last.x, last.z);
            place(new ItemStack(GtieMod.dataCable), x, host.z);
            return;
        }
        BaseMetaTileEntity machine = (BaseMetaTileEntity) world.getTileEntity(host.x, Y, host.z);
        if (step == 8 || step == 10) {
            clickAt(installer, host.x, step == 8 ? gap.z : last.z, false, "gtie.tool.bound", 0.5F, 0.5F);
            return;
        }
        if (step == 12) {
            clickAt(installer, host.x, host.z, false, "gtie.tool.sensor_bound", 0.5F, 0.125F);
            return;
        }
        if (step == 13) {
            IndustrialNetwork.SensorStatus status = root.inspectSensor(actor, host, NORTH);
            require(
                status != null && status.state == State.IDLE
                    && status.reading != null
                    && status.reading.storedEU == machine.getStoredEU()
                    && status.reading.capacityEU == machine.getEUCapacity()
                    && root.freeSlots(actor).cables == 252
                    && root.freeSlots(actor).sensors == 30,
                "two cables and a live NORTH cover");
            require(
                machine.detachCover(NORTH) != null && world.setBlockToAir(host.x, Y, host.z)
                    && world.setBlockToAir(last.x, Y, last.z)
                    && world.setBlockToAir(gap.x, Y, gap.z),
                "clear two-cable cover fixture");
            System.out
                .println("GTIE PASS: first cover via loose cable, gap then two binds, one NORTH cover and live EU");
            System.out.println(
                "GTIE PASS: fresh bare and installed cover lookup, private routes, manual selection and live NORTH");
            return;
        }
        IndustrialNetwork network = near.network();
        java.util.List<Node> reserved = java.util.Collections.emptyList();
        if (step == 3) installer.protectedBlock = gap;
        if (step == 4) {
            reserved = SlotRecoverySmoke.fillCables(network);
            network.unbind(actor, reserved.remove(reserved.size() - 1).id);
            require(network.freeSlots(actor).cables == 1, "second cable cannot fit");
        }
        if (step == 5) {
            reserved = SlotRecoverySmoke.fillEndpoints(network);
            require(network.freeSlots(actor).sensors == 0, "no sensor slots");
        }
        require(network.topologyReady(), "settled cover route");
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long charge = controller.getStoredEU();
        ItemStack tool = installer.getHeldItem()
            .copy();
        clickAt(installer, host.x, host.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        installer.protectedBlock = null;
        require(
            ItemStack.areItemStacksEqual(tool, installer.getHeldItem()) && charge == controller.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && !machine.hasCoverAtSide(NORTH)
                && (DataCableTile.loadedAt(world, last.x, Y, last.z)
                    .binding() == null) == (step < 11)
                && world.isAirBlock(gap.x, Y, gap.z) == (step <= 6),
            "cover inspection changed the line");
        for (Node node : reserved) network.unbind(actor, node.id);
        java.util.List<IChatComponent> parts = decodedParts(installer);
        if (step <= 5) {
            require(parts.isEmpty(), "ambiguous, denied or full cover route " + step + " " + parts);
            if (step == 2) require(world.setBlockToAir(x, Y, host.z), "remove competing contact");
            return;
        }
        require(parts.size() == (step <= 7 ? 6 : step == 9 ? 4 : 2), "cover steps " + parts);
        if (step <= 7) checkCableAction(parts.get(1), gap, step == 6);
        if (step <= 9) checkCableAction(parts.get(parts.size() - 3), last, false);
        ChatComponentTranslation install = (ChatComponentTranslation) parts.get(parts.size() - 1);
        require(
            "gtie.tool.install_cover".equals(install.getKey())
                && "gtie.tool.face.2".equals(((ChatComponentTranslation) install.getFormatArgs()[0]).getKey()),
            "NORTH after both cables");
        if (step == 6) placeGapCable(near, SOUTH);
        if (step == 11) installNorth(machine, host, tool);
    }

    private void checkFirstCover(int step) {
        int target = x + 1;
        Pos p = new Pos(world.provider.dimensionId, target, Y, z + 2);
        if (step == 1) {
            place(ItemList.Machine_MV_Macerator.get(1L), target, p.z);
            // Isolate the short NORTH route until the negative checks finish.
            place(new ItemStack(GtieMod.dataCable), x, p.z);
            require(world.isAirBlock(x, Y, z + 1) && world.setBlock(x, Y, z + 1, Blocks.stone), "block WEST detour");
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x - 1, p.z);
            installer = freshOwner();
            coverLookup = freshOwner();
            click(installer, x, false, "gtie.tool.selected");
            return;
        }
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(target, Y, p.z);
        if (step <= 6) {
            checkCoverGap(step, p, host);
            return;
        }
        checkCoverCable(step - 5, p, host);
    }

    private void checkCoverGap(int step, Pos p, BaseMetaTileEntity host) {
        Pos gap = new Pos(p.dimension, p.x, Y, z + 1);
        if (step == 2) installer.protectedBlock = near.node().pos;
        if (step == 3) installer.protectedBlock = gap;
        if (step == 4) require(world.setBlock(p.x, Y, gap.z, Blocks.stone), "obstruct cover gap");
        if (step == 5) installer.deniedFace = NORTH;
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        ItemStack tool = installer.getHeldItem()
            .copy();
        clickAt(installer, p.x, p.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        installer.protectedBlock = null;
        installer.deniedFace = null;
        IndustrialNetwork.FreeSlots slots = near.network()
            .freeSlots(installer.getUniqueID());
        require(
            ItemStack.areItemStacksEqual(tool, installer.getHeldItem()) && charge == controller.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && slots.cables == 254
                && slots.sensors == 31
                && !host.hasCoverAtSide(NORTH)
                && world.getBlock(p.x, Y, gap.z) == (step == 4 ? Blocks.stone : Blocks.air),
            "gap hint changed world, inventory, EU, chunks or slots");
        if (step == 4) require(world.setBlockToAir(p.x, Y, gap.z), "clear obstruction");
        java.util.List<IChatComponent> parts = decodedParts(installer);
        if (step < 6) {
            require(parts.isEmpty(), "unavailable gap at " + step + " " + parts);
            return;
        }
        require(parts.size() == 4, "missing gap and installation steps " + parts);
        ChatComponentTranslation place = (ChatComponentTranslation) parts.get(1);
        ChatComponentTranslation install = (ChatComponentTranslation) parts.get(3);
        require(
            "gtie.diagnostic.place_cable".equals(place.getKey())
                && (p.x + " " + Y + " " + gap.z).equals(place.getFormatArgs()[0])
                && "gtie.tool.install_cover".equals(install.getKey())
                && "gtie.tool.face.2".equals(((ChatComponentTranslation) install.getFormatArgs()[0]).getKey()),
            "place before NORTH");
        placeGapCable(near, SOUTH);
        System.out.println("GTIE PASS: first cover gap protected, obstructed, then manual placement before NORTH");
    }

    private void checkCoverCable(int step, Pos p, BaseMetaTileEntity host) {
        int target = p.x;
        DataCableTile cable = DataCableTile.loadedAt(world, target, Y, z + 1);
        if (step == 5) require(world.setBlockToAir(x, Y, z + 1), "allow longer WEST route");
        if (step == 6) {
            clickAt(installer, target, z + 1, false, "gtie.tool.bound", 0.5F, 0.5F);
            BaseMetaTileEntity other = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, p.z);
            require(
                ((MTEIndustrialController) other.getMetaTileEntity())
                    .bindCable(installer.getUniqueID(), new Pos(p.dimension, x, Y, p.z)),
                "second feed for fresh session");
            return;
        }
        if (step == 11) {
            clickAt(installer, target, p.z, false, "gtie.tool.sensor_bound", 0.5F, 0.125F);
            return;
        }
        if (step == 12) {
            require(root.inspectSensor(installer.getUniqueID(), p, NORTH).state == State.IDLE, "new face reporting");
            require(
                host.detachCover(NORTH) != null && world.setBlockToAir(target, Y, p.z)
                    && world.setBlockToAir(target, Y, z + 1)
                    && world.setBlockToAir(x, Y, p.z)
                    && world.setBlockToAir(x - 1, Y, p.z),
                "clear first-cover fixture");
            System.out.println("GTIE PASS: first cover NORTH, loose cable then direct, one item, live MV reading");
            return;
        }
        if (step >= 7 && step <= 9) checkCoverController(step, p);
        if (step == 2) installer.protectedBlock = near.node().pos;
        if (step == 4) installer.deniedFace = NORTH;
        if (step == 7) installer.protectedBlock = new Pos(p.dimension, x, Y, z);
        if (step == 8) installer.protectedBlock = cable.node().pos;
        NBTTagCompound original = new NBTTagCompound();
        if (step == 3) {
            cable.writeToNBT(original);
            NBTTagCompound closed = (NBTTagCompound) original.copy();
            closed.getCompoundTag("gtieCable")
                .setInteger("faces", NORTH.flag);
            cable.readFromNBT(closed);
        }
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        ItemStack tool = installer.getHeldItem()
            .copy();
        clickAt(installer, target, p.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        installer.protectedBlock = null;
        installer.deniedFace = null;
        if (step == 3) cable.readFromNBT(original);
        require(
            ItemStack.areItemStacksEqual(tool, installer.getHeldItem()) && charge == controller.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && near.network()
                    .sensorCount() == 1
                && (cable.binding() != null) == (step > 6)
                && host.hasCoverAtSide(NORTH) == (step == 10),
            "placement hint changed inventory, EU, chunks or links");
        java.util.List<IChatComponent> parts = decodedParts(installer);
        if (step != 5 && step != 9 && step != 10) {
            require(parts.isEmpty(), "inaccessible or closed route at " + step + " " + parts);
            return;
        }
        require(parts.size() == (step == 5 ? 4 : 2), "first cover response " + step + " " + parts);
        if (step == 5) {
            ChatComponentTranslation bind = (ChatComponentTranslation) parts.get(1);
            require(
                "gtie.diagnostic.bind_cable".equals(bind.getKey())
                    && (target + " " + Y + " " + (z + 1)).equals(bind.getFormatArgs()[0]),
                "bind this cable first");
        }
        ChatComponentTranslation hint = (ChatComponentTranslation) parts.get(parts.size() - 1);
        String key = step == 10 ? "gtie.tool.unbound_covers" : "gtie.tool.install_cover";
        require(
            key.equals(hint.getKey())
                && "gtie.tool.face.2".equals(((ChatComponentTranslation) hint.getFormatArgs()[0]).getKey()),
            "expected NORTH for " + key);
        if (step == 9) installNorth(host, p, tool);
    }

    private void installNorth(BaseMetaTileEntity host, Pos p, ItemStack tool) {
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        installer.inventory.mainInventory[installer.inventory.currentItem] = item;
        installer.theItemInWorldManager.activateBlockOrUseItem(installer, world, item, p.x, Y, p.z, 1, 0.5F, 1, 0.125F);
        installer.inventory.mainInventory[installer.inventory.currentItem] = tool;
        require(item.stackSize == 0 && host.getCoverAtSide(NORTH) instanceof MonitoringCover, "install NORTH");
    }

    private void checkCoverController(int step, Pos p) {
        BaseMetaTileEntity other = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, p.z);
        if (step == 7) {
            Tester blocked = freshOwner();
            blocked.protectedBlock = new Pos(p.dimension, x, Y, z);
            clickAt(blocked, p.x, p.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
            require(decodedParts(blocked).isEmpty(), "protected MK I and unpowered alternative");
        }
        if (step == 9) coverLookup.protectedBlock = new Pos(p.dimension, x - 1, Y, p.z);
        long charge = controller.getStoredEU(), alternative = other.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        clickAt(coverLookup, p.x, p.z, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        require(
            charge == controller.getStoredEU() && alternative == other.getStoredEU()
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount(),
            "fresh lookup changed charge or chunks");
        java.util.List<IChatComponent> parts = decodedParts(coverLookup);
        if (step == 8) {
            require(other.isActive() && parts.isEmpty(), "two running controllers must require a choice " + parts);
            return;
        }
        require(parts.size() == 4, "expected manual selection and face " + parts);
        ChatComponentTranslation select = (ChatComponentTranslation) parts.get(1);
        ChatComponentTranslation install = (ChatComponentTranslation) parts.get(3);
        require(
            "gtie.tool.select_at".equals(select.getKey()) && (x + " " + Y + " " + z).equals(select.getFormatArgs()[0])
                && "gtie.tool.install_cover".equals(install.getKey())
                && "gtie.tool.face.2".equals(((ChatComponentTranslation) install.getFormatArgs()[0]).getKey()),
            "unique MK I for NORTH without implicit selection");
        if (step == 7) {
            require(other.injectEnergyUnits(NORTH, 128, 1) == 1, "power the alternative MK I");
        } else
            System.out.println("GTIE PASS: bare machine located one MK I, ambiguous and inaccessible choices hidden");
    }

    private void checkUnboundCover(boolean protectedFace) {
        Snapshot sample = snapshot();
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        owner.deniedFace = protectedFace ? EAST : null;
        click(owner, x + 3, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
        owner.deniedFace = null;
        owner.setSneaking(false);
        IChatComponent wire = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(owner.message));
        java.util.List<IChatComponent> parts = wire.getSiblings();
        require(parts.size() == (protectedFace ? 0 : 2), "unbound cover disclosure " + parts);
        if (!protectedFace) {
            ChatComponentTranslation label = (ChatComponentTranslation) parts.get(1);
            require(
                "gtie.tool.unbound_covers".equals(label.getKey()) && label.getFormatArgs().length == 1
                    && "gtie.tool.face.5".equals(((ChatComponentTranslation) label.getFormatArgs()[0]).getKey()),
                "only EAST should lack a binding");
            click(stranger, x + 3, true, "gtie.diagnostic.denied", 0.5F, 0.5F);
            require(
                stranger.args.length == 0 && stranger.message.getSiblings()
                    .isEmpty(),
                "visitor saw unbound covers");
            stranger.setSneaking(false);
        }
        require(
            sample == snapshot() && near.network()
                .sensorCount() == 2
                && controller.getStoredEU() == charge
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "cover diagnosis changed network");
        if (protectedFace)
            System.out.println("GTIE PASS: unbound EAST only, protected and visitor diagnostics private");
    }

    private void checkReservedCover(boolean diagnostic) {
        // An offline network owns this exact UUID and face while the selected MK I still lacks a cable.
        NetworkRegistry registry = NetworkSavedData.get(world);
        UUID other = stranger.getUniqueID();
        Node offline = new Node(
            UUID.randomUUID(),
            Kind.CONTROLLER,
            new Pos(world.provider.dimensionId, x, Y + 20, z),
            63);
        IndustrialNetwork reserved = registry.create(other, offline);
        Node sensor = new Node(sensorId, Kind.SENSOR, sensorPos(), ForgeDirection.WEST.flag);
        reserved.bind(other, sensor);
        long stored = controller.getStoredEU();
        if (diagnostic) {
            click(owner, x + 3, true, "gtie.diagnostic.idle", 0.5F, 0.5F);
            owner.setSneaking(false);
            require(
                owner.message.getSiblings()
                    .isEmpty(),
                "reserved sensor listed as unbound");
        } else {
            click(owner, x + 3, false, "gtie.tool.sensor_rejected");
            require(owner.args.length == 0, "conflicting cover received setup details");
        }
        require(
            sensorId.equals(cover().nodeId()) && controller.getStoredEU() == stored
                && registry.find(other, sensor) == reserved
                && reserved.sensorCount() == 1
                && root.freeSlots(owner.getUniqueID()).sensors == IndustrialNetwork.MACHINE_LIMIT,
            "conflicting cover must not reveal a path or change either network");
        require(registry.remove(other, offline), "clear the test reservation");
        System.out.println("GTIE PASS: foreign cover reservation suppressed face hint without moving the sensor");
    }

    private void checkSensorPower(String reason, Object... details) {
        expect(State.NO_POWER);
        long stored = controller.getStoredEU();
        click(stranger, x + 3, false, "gtie.tool.denied");
        require(stranger.args.length == 0, "visitor saw power details");
        click(owner, x + 3, false, "gtie.tool.sensor_" + reason);
        require(java.util.Arrays.equals(owner.args, details), "sensor power hint " + reason);
        require(controller.getStoredEU() == stored && sensorId.equals(cover().nodeId()), "power probe side effects");
        expect(State.NO_POWER);
    }

    // A fresh server-side player object has no tool session, even with the same owner UUID.
    private void checkControllerHint(int target, boolean visible) {
        checkControllerHint(returningOwner, target, visible ? "gtie.tool.select_at" : "gtie.tool.select", visible);
    }

    private void checkControllerHint(Tester player, int target, String key, boolean visible) {
        checkControllerHint(player, target, z, key, visible);
    }

    private void checkControllerHint(Tester player, int target, int targetZ, String key, boolean visible) {
        checkRouteHint(player, target, targetZ, key, visible ? new Object[] { x + " " + Y + " " + z } : new Object[0]);
    }

    private void checkRouteHint(Tester player, int target, int targetZ, String key, Object... args) {
        long charge = controller.getStoredEU();
        long machineEU = machine().getStoredEU();
        ItemStack tool = player.getHeldItem()
            .copy();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        Object binding = far.binding();
        Snapshot sample = snapshot();
        clickAt(player, target, targetZ, false, key, target == x + 3 ? 0.125F : 0.5F, 0.5F);
        require(
            java.util.Arrays.equals(player.args, args) && player.message.getSiblings()
                .isEmpty(),
            "only the verified route addresses");
        require(
            binding == far.binding() && charge == controller.getStoredEU()
                && machineEU == machine().getStoredEU()
                && ItemStack.areItemStacksEqual(tool, player.getHeldItem())
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && sensorId.equals(cover().nodeId())
                && (sample == null ? snapshot() == null : sample.reading == null || sample == snapshot()),
            "controller lookup changed state");
    }

    private void checkOtherController(int step) {
        UUID actor = owner.getUniqueID();
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), x - 1);
            branch = (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL);
            require(root.configureTerminal(actor, branch, false), "original terminal");
            branchBinding = branch.binding();
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x - 2);
            place(new ItemStack(GtieMod.dataCable), x - 3);
            return;
        }
        if (step % 4 != 0) return;
        BaseMetaTileEntity base = (BaseMetaTileEntity) world.getTileEntity(x - 2, Y, z);
        MTEIndustrialController other = (MTEIndustrialController) base.getMetaTileEntity();
        DataCableTile cable = DataCableTile.loadedAt(world, x - 3, Y, z);
        if (step == 4) {
            require(other.bindCable(actor, cable.node().pos), "second network");
            click(owner, x - 2, false, "gtie.tool.selected");
        } else if (step == 8 || step == 12 || step == 16 || step == 40) {
            int target = step == 12 ? x + 2 : step == 16 ? x - 1 : x + 3;
            expect(State.IDLE);
            checkControllerHint(owner, target, "gtie.tool.other_controller", true);
        } else if (step == 20 || step == 24) {
            owner.deniedFace = NORTH;
            if (step == 20) checkControllerHint(owner, x + 3, "gtie.tool.sensor_rejected", false);
            else checkControllerHint(owner, x - 1, "gtie.tool.terminal_rejected", false);
            owner.deniedFace = null;
        } else if (step == 28) {
            click(owner, x - 3, false, "gtie.tool.link_ok");
            require(root.unbindCable(actor, near.node().pos), "cut first network");
        } else if (step == 32 || step == 36) {
            expect(State.DISCONNECTED);
            if (step == 32) checkControllerHint(owner, x + 3, "gtie.tool.sensor_rejected", false);
            else {
                checkControllerHint(owner, x + 2, "gtie.tool.rejected", false);
                require(root.bindCable(actor, near.node().pos), "restore first network");
            }
        } else if (step == 44) checkSlots(254, 31, 3);
        else if (step == 48 || step == 76) {
            require(snapshot().tick == GtieMod.TELEMETRY.tick(), "fresh after reselection");
            checkSensorStatus("idle");
        } else checkNewCoverFeed(step);
        IndustrialNetwork.FreeSlots free = other.freeSlots(actor);
        require(
            branch.binding() == branchBinding && branch.boundTo(actor, root)
                && far.boundTo(actor, root)
                && sensorId.equals(cover().nodeId())
                && cable.boundTo(actor, other)
                && cable.connected()
                && free.cables == 255
                && free.sensors == 32
                && free.terminals == 4
                && base.getStoredEU() == 0,
            "other controller probe changed a network");
        if (step == 76) {
            require(world.setBlockToAir(x - 1, Y, z), "remove first terminal");
            System.out.println("GTIE PASS: live cover feed hidden on denied cable face, same cover bound manually");
            System.out.println(
                "GTIE PASS: other MK I via cover, cable and terminal, protected and split hidden, selection retained, fresh IDLE after switch");
        }
    }

    private void checkControllerSwitch(int step) {
        UUID actor = owner.getUniqueID();
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), x + 2, z + 1);
            branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z + 1, Kind.TERMINAL);
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x + 1, z + 1);
            farBinding = far.binding();
        }
        if (step % 4 != 0) return;
        if (step == 4 || step == 36) click(owner, x - 2, false, "gtie.tool.selected");
        else if (step <= 20) {
            // The new terminal can initially reach two different controllers. Then deny each meeting face.
            if (step == 12 || step == 16) {
                owner.deniedX = x + 2;
                owner.deniedFace = step == 12 ? NORTH : SOUTH;
            }
            checkControllerHint(
                owner,
                x + 2,
                z + 1,
                step == 20 ? "gtie.tool.terminal_controller" : "gtie.tool.no_path",
                step == 20);
            owner.deniedX = null;
            owner.deniedFace = null;
            require(branch.binding() == null && root.freeSlots(actor).terminals == 4, "terminal not claimed");
            if (step == 8) require(world.setBlockToAir(x + 1, Y, z + 1), "remove competing controller");
        } else if (step == 24) checkSlots(254, 31, 4);
        else if (step == 28) {
            clickAt(owner, x + 2, z + 1, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
            branchBinding = branch.binding();
        } else if (step == 32 || step == 60) {
            require(
                branch.binding() == branchBinding && branch.boundTo(actor, root)
                    && far.binding() == farBinding
                    && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "same terminal and fresh sensor");
            new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            owner.openContainer = owner.inventoryContainer;
            if (step == 32) {
                click(owner, x + 1, true, "gtie.tool.unbound");
                System.out.println(
                    "GTIE PASS: terminal controller unique, both faces protected, manual bind and live window");
            } else {
                System.out
                    .println("GTIE PASS: repair controller hidden on denied join, manual repair and fresh terminal");
            }
        } else if (step == 40 || step == 44) {
            expect(State.DISCONNECTED);
            if (step == 40) {
                owner.deniedX = x + 2;
                owner.deniedFace = WEST;
            }
            checkControllerHint(
                owner,
                x + 1,
                step == 44 ? "gtie.tool.repair_controller" : "gtie.tool.no_path",
                step == 44);
            owner.deniedX = null;
            owner.deniedFace = null;
            require(
                near.binding() == null && !branch.connected()
                    && branch.binding() == branchBinding
                    && root.freeSlots(actor).cables == 255,
                "manual repair required");
        } else if (step == 48) click(owner, x - 3, false, "gtie.tool.link_ok");
        else if (step == 52) click(owner, x, false, "gtie.tool.selected");
        else if (step == 56) click(owner, x + 1, false, "gtie.tool.bound");
    }

    private void checkLimitRepair(int step) {
        UUID actor = owner.getUniqueID();
        DataCableTile input = DataCableTile.loadedAt(world, x - 3, Y, z);
        IndustrialNetwork other = input.network();
        if (step == 1) {
            click(owner, x + 1, true, "gtie.tool.unbound");
            require(
                SlotRecoverySmoke.fillCables(other)
                    .size() == 255,
                "reserve remaining cable slots");
            fullNetwork = other.boundNodes();
            place(new ItemStack(GtieMod.dataCable), x, z - 1);
        } else if (step == 2) {
            click(owner, x - 2, false, "gtie.tool.selected");
            require(java.util.Arrays.equals(owner.args, new Object[] { 0, 32, 4 }), "full cable selection");
        } else if (step == 3) {
            checkRouteHint(owner, x, z - 1, "gtie.tool.cables_full");
            require(world.setBlockToAir(x, Y, z - 1), "remove plain extension");
        } else if (step == 4 || step == 5) {
            owner.deniedX = step == 4 ? x + 1 : x + 2;
            owner.deniedFace = WEST;
            checkRouteHint(owner, x + 1, z, "gtie.tool.cables_full");
            owner.deniedFace = null;
            owner.deniedX = null;
        } else if (step == 6) checkRouteHint(
            owner,
            x + 1,
            z,
            "gtie.tool.cable_limit",
            new ChatComponentTranslation("gtie.tool.repair_controller", x + " " + Y + " " + z));
        else if (step == 7) click(owner, x - 3, false, "gtie.tool.link_ok");
        else if (step == 8) click(owner, x, false, "gtie.tool.selected");
        else if (step == 9) click(owner, x + 1, false, "gtie.tool.bound");
        require(
            other.boundNodes()
                .equals(fullNetwork) && other.freeSlots(actor).cables == 0
                && input.connected()
                && far.binding() == farBinding
                && branch.binding() == branchBinding,
            "original reservations and identities");
        if (step >= 2 && step < 9) {
            expect(State.DISCONNECTED);
            require(near.binding() == null && !branch.connected(), "manual cable repair required");
        }
        if (step == 10) {
            expect(State.IDLE);
            require(
                near.boundTo(actor, root) && branch.connected()
                    && branch.binding() == branchBinding
                    && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "live after switching away from the full controller");
            for (Node node : fullNetwork)
                if (node.kind == Kind.CABLE && !other.isLoaded(node.id)) other.unbind(actor, node.id);
            require(other.freeSlots(actor).cables == 255, "only the fixture reservations cleared");
            System.out
                .println("GTIE PASS: cable limit, extension and denied joins hidden, 256 reservations and fresh EU");
        }
    }

    // The same loose cable can serve the terminal to its south and the macerator to its east.
    private void checkBridge(int step) {
        UUID actor = owner.getUniqueID();
        String mk = x + " " + Y + " " + z;
        String cable = (x + 2) + " " + Y + " " + z;
        if (step == 1) clickAt(owner, x + 2, z + 1, true, "gtie.tool.terminal_unbound", 0.5F, 0.5F);
        else if (step == 2) click(owner, x + 3, true, "gtie.tool.sensor_unbound");
        else if (step == 3) {
            click(owner, x + 2, true, "gtie.tool.unbound");
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x + 2, z - 1);
        } else if (step == 4 || step == 6 || step == 8) {
            // Preserve the selected feed, suppress two alternatives, then deny the remaining feed.
            if (step == 8) {
                owner.deniedX = x + 2;
                owner.deniedFace = WEST;
            }
            checkRouteHint(
                owner,
                x + 2,
                z + 1,
                step == 4 ? "gtie.tool.join_terminal" : "gtie.tool.terminal_cable",
                cable);
        } else if (step == 5) click(owner, x - 2, false, "gtie.tool.selected");
        else if (step == 7 || step == 9) {
            checkRouteHint(owner, x + 3, z, "gtie.tool.sensor_cable", cable);
            if (step == 7) require(world.setBlockToAir(x + 2, Y, z - 1), "remove competing feed");
            owner.deniedX = null;
            owner.deniedFace = null;
        } else if (step == 10) checkRouteHint(owner, x + 2, z + 1, "gtie.tool.terminal_via", mk, cable);
        else if (step == 11) checkRouteHint(owner, x + 3, z, "gtie.tool.cover_via", mk, cable);
        else if (step == 12) click(owner, x - 3, false, "gtie.tool.link_ok");
        else if (step == 13) checkSlots(255, 32, 4);
        else if (step == 14) click(owner, x + 2, false, "gtie.tool.bound");
        else if (step == 15) click(owner, x + 3, false, "gtie.tool.sensor_bound");
        else if (step == 16) clickAt(owner, x + 2, z + 1, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
        else if (step == 17) {
            require(
                far.boundTo(actor, root) && branch.boundTo(actor, root) && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "explicit binding and fresh sample");
            expect(State.IDLE);
            checkSensorStatus("idle");
            System.out.println("GTIE PASS: cover bridge on WEST, manual bind and live EU");
            new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            owner.openContainer = owner.inventoryContainer;
            System.out
                .println("GTIE PASS: terminal bridge, selected path first, ambiguity and denial hidden, live window");
        }
        if (step >= 4 && step <= 13) require(
            far.binding() == null && branch.binding() == null && snapshot() == null,
            "bridge lookup changed a binding");
    }

    private void checkCableJoin(int step) {
        UUID actor = owner.getUniqueID();
        String wire = (x + 2) + " " + Y + " " + z;
        if (step == 1) {
            require(
                root.configureTerminal(actor, branch, true) && root.unbindCable(actor, far.node().pos),
                "release test pair");
        } else if (step == 2 || step == 4) {
            checkRouteHint(owner, x + 2, z + 1, "gtie.tool.join_terminal", wire);
        } else if (step == 3) {
            owner.deniedX = x + 2;
            owner.deniedFace = WEST;
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.join_cancelled", 0.5F, 0.5F);
            owner.deniedX = null;
            owner.deniedFace = null;
            require(
                far.binding() == null && branch.binding() == null
                    && NetworkSavedData.get(world)
                        .available(far.node())
                    && NetworkSavedData.get(world)
                        .available(branch.node()),
                "revoked access left both free");
        } else if (step == 5) {
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.joined", 0.5F, 0.5F);
        } else if (step == 6) {
            require(
                far.boundTo(actor, root) && branch.boundTo(actor, root) && branch.connected(),
                "terminal and hidden cable");
            new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            owner.openContainer = owner.inventoryContainer;
            require(
                root.unbindSensor(actor, sensorPos(), WEST) && root.unbindCable(actor, far.node().pos),
                "release cover pair");
        } else if (step == 7) checkRouteHint(owner, x + 3, z, "gtie.tool.join_cover", wire);
        else if (step == 8) click(owner, x + 3, true, "gtie.tool.joined");
        else if (step == 9) click(owner, x + 3, true, null);
        else {
            require(
                far.boundTo(actor, root) && branch.connected() && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "fresh covered sensor");
            expect(State.IDLE);
            System.out.println(
                "GTIE PASS: hidden cable joined through terminal and cover, revoked access, repeat and fresh EU");
        }
    }

    private void checkPairJoin(int step) {
        UUID actor = owner.getUniqueID();
        String first = (x + 1) + " " + Y + " " + z, last = (x + 2) + " " + Y + " " + z;
        long eu = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        ItemStack tool = owner.getHeldItem()
            .copy();
        if (step == 1 || step == 9) {
            expect(State.IDLE);
            require(branch.connected() && near.boundTo(actor, root) && far.boundTo(actor, root), "live pair");
            if (step == 9) {
                new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
                owner.openContainer = owner.inventoryContainer;
            }
            require(
                step == 1 ? root.configureTerminal(actor, branch, true) : root.unbindSensor(actor, sensorPos(), WEST),
                "release one endpoint");
            require(
                root.unbindCable(actor, far.node().pos) && root.unbindCable(actor, near.node().pos),
                "release both cables");
        } else if (step == 2 || step == 4 || step == 6) {
            checkRouteHint(owner, x + 2, z + 1, "gtie.tool.join_terminal_pair", first, last);
        } else if (step == 3 || step == 5) {
            if (step == 3) {
                owner.deniedX = x + 1;
                owner.deniedFace = NORTH;
            } else require(root.bindCable(actor, near.node().pos), "route shortened independently");
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.join_cancelled", 0.5F, 0.5F);
            owner.deniedFace = null;
            owner.deniedX = null;
            if (step == 5) require(
                near.boundTo(actor, root) && root.unbindCable(actor, near.node().pos),
                "preserved independent bind");
        } else if (step <= 8) {
            clickAt(owner, x + 2, z + 1, true, step == 7 ? "gtie.tool.pair_joined" : null, 0.5F, 0.5F);
        } else if (step == 10) checkRouteHint(owner, x + 3, z, "gtie.tool.join_cover_pair", first, last);
        else if (step == 11) {
            click(owner, x + 3, true, "gtie.tool.pair_joined");
            require(snapshot().reading == null, "no cached sample");
        } else {
            expect(State.IDLE);
            require(branch.connected() && snapshot().tick == GtieMod.TELEMETRY.tick(), "fresh poll via pair");
            System.out.println(
                "GTIE PASS: both hidden cables joined via terminal and cover, revoked and shortened routes cancelled");
        }
        boolean joined = step == 7 || step == 8 || step >= 11;
        require(
            root.freeSlots(actor).cables == (joined ? 254 : 256)
                && root.freeSlots(actor).terminals == (step < 7 ? 4 : 3)
                && root.freeSlots(actor).sensors == (step == 9 || step == 10 ? 32 : 31)
                && near.boundTo(actor, root) == joined
                && far.boundTo(actor, root) == joined
                && branch.boundTo(actor, root) == (step >= 7),
            "all slots or none at " + step);
        require(
            chunks == world.getChunkProvider()
                .getLoadedChunkCount() && controller.getStoredEU() == eu
                && ItemStack.areItemStacksEqual(tool, owner.getHeldItem()),
            "no extra load, EU or item cost");
    }

    private Node originalSensor, originalTerminal;

    private void checkPairRepair(int step) {
        UUID actor = owner.getUniqueID();
        IndustrialNetwork network = branch.network();
        long eu = controller.getStoredEU();
        ItemStack tool = owner.getHeldItem()
            .copy();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step == 1) {
            originalTerminal = network.node(branch.nodeId());
            originalSensor = network.sensor(sensorId);
            branchBinding = branch.binding();
        }
        if (step == 1 || step == 9) {
            expect(State.IDLE);
            require(
                branch.connected() && root.unbindCable(actor, far.node().pos)
                    && root.unbindCable(actor, near.node().pos),
                "split both hidden cables");
        } else if (step % 2 == 0 && step != 8 && step != 14) {
            expect(State.DISCONNECTED);
            owner.repairPair = null;
            if (step < 9) clickAt(owner, x + 2, z + 1, false, "gtie.tool.repair_pair", .5F, .5F);
            else click(owner, x + 3, false, "gtie.tool.repair_pair");
            require(
                java.util.Arrays.equals(
                    owner.repairPair,
                    new Object[] { (x + 1) + " " + Y + " " + z, (x + 2) + " " + Y + " " + z }),
                "ordered pair offered on original device");
        } else if (step == 3 || step == 5) {
            if (step == 3) {
                owner.deniedX = x + 1;
                owner.deniedFace = NORTH;
            } else require(root.bindCable(actor, near.node().pos), "shorten offered repair");
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.join_cancelled", .5F, .5F);
            owner.deniedX = null;
            owner.deniedFace = null;
            if (step == 5) require(
                near.boundTo(actor, root) && root.unbindCable(actor, near.node().pos),
                "independent binding preserved");
        } else if (step == 7 || step == 8) {
            clickAt(owner, x + 2, z + 1, true, step == 7 ? "gtie.tool.pair_restored" : null, .5F, .5F);
            if (step == 7) require(snapshot().reading == null, "no sample from before terminal repair");
            else expect(State.IDLE);
        } else if (step == 11) {
            click(owner, x + 3, true, "gtie.tool.join_cancelled", .875F, .5F);
        } else if (step == 13) {
            click(owner, x + 3, true, "gtie.tool.pair_restored");
            require(snapshot().reading == null, "no sample from before cover repair");
        } else {
            expect(State.IDLE);
            require(snapshot().tick == GtieMod.TELEMETRY.tick(), "fresh after pair repair");
            System.out.println(
                "GTIE PASS: both cables restored from bound terminal and cover, revoked face, shorter route and missed edge cancelled");
        }
        boolean joined = step == 7 || step == 8 || step >= 13;
        require(
            branch.binding() == branchBinding && network.node(branch.nodeId()) == originalTerminal
                && network.sensor(sensorId) == originalSensor
                && sensorId.equals(cover().nodeId())
                && branch.connected() == joined
                && near.boundTo(actor, root) == joined
                && far.boundTo(actor, root) == joined
                && root.freeSlots(actor).cables == (joined ? 254 : 256)
                && root.freeSlots(actor).terminals == 3
                && root.freeSlots(actor).sensors == 31,
            "original slots and identities " + step);
        require(
            eu == controller.getStoredEU() && ItemStack.areItemStacksEqual(tool, owner.getHeldItem())
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount(),
            "no tool cost, charge or forced loads");
    }

    private void checkCableRepair(int step) {
        UUID actor = owner.getUniqueID();
        IndustrialNetwork network = branch.network();
        String wire = (x + 2) + " " + Y + " " + z;
        if (step == 1) {
            branchBinding = branch.binding();
            originalSensor = network.sensor(sensorId);
            originalTerminal = network.node(branch.node().id);
        }
        if (step == 1 || step == 7 || step == 10) {
            expect(State.IDLE);
            require(branch.connected() && root.unbindCable(actor, far.node().pos), "cut live branch");
        } else if (step == 2 || step == 4 || step == 8 || step == 11) {
            expect(State.DISCONNECTED);
            owner.repair = null;
            long before = controller.getStoredEU();
            if (step < 8) clickAt(owner, x + 2, z + 1, false, "gtie.tool.terminal_split", 0.5F, 0.5F);
            else click(owner, x + 3, false, "gtie.tool.sensor_split");
            require(
                wire.equals(owner.repair) && wire.equals(owner.args[0])
                    && !branch.connected()
                    && far.binding() == null
                    && before == controller.getStoredEU(),
                "preview keeps original break and consumes nothing");
            if (step == 8) require(root.bindCable(actor, far.node().pos), "repair independently");
        } else if (step == 3) {
            owner.deniedX = x + 2;
            owner.deniedFace = WEST;
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.join_cancelled", 0.5F, 0.5F);
            owner.deniedX = null;
            owner.deniedFace = null;
            require(far.binding() == null && !branch.connected(), "revoked wire permission");
            expect(State.DISCONNECTED);
        } else if (step == 5 || step == 6) {
            clickAt(owner, x + 2, z + 1, true, step == 5 ? "gtie.tool.restored" : null, 0.5F, 0.5F);
        } else if (step == 9) {
            click(owner, x + 3, true, "gtie.tool.join_cancelled");
            require(branch.connected(), "stale confirmation leaves restored route alone");
        } else if (step == 12 || step == 13) {
            click(owner, x + 3, true, step == 12 ? "gtie.tool.restored" : null);
        } else if (step == 14) {
            require(
                far.boundTo(actor, root) && branch.connected() && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "fresh sample after reconnecting only the cable");
            expect(State.IDLE);
            System.out.println(
                "GTIE PASS: cable restored through bound terminal and cover, denial, stale offer and fresh EU");
        } else if (step == 15) {
            farBinding = far.binding();
            require(root.unbindCable(actor, near.node().pos), "cut before junction");
        } else if (step == 16) {
            owner.repair = null;
            click(owner, x + 2, false, "gtie.tool.cable_split");
            require(
                ((x + 1) + " " + Y + " " + z).equals(owner.repair) && !far.connected()
                    && !branch.connected()
                    && near.binding() == null
                    && root.freeSlots(actor).cables == 255,
                "isolated junction offers upstream cable only");
            expect(State.DISCONNECTED);
        } else if (step == 17 || step == 18) {
            click(owner, x + 2, true, step == 17 ? "gtie.tool.restored" : null);
        } else {
            require(
                near.boundTo(actor, root) && far.connected()
                    && far.binding() == farBinding
                    && farId.equals(far.nodeId())
                    && branch.connected()
                    && root.freeSlots(actor).cables == 254
                    && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "restore both paths via original junction");
            expect(State.IDLE);
            System.out.println("GTIE PASS: upstream cable restored from isolated junction, terminal and fresh EU");
        }
        require(
            branch.binding() == branchBinding && branch.boundTo(actor, root)
                && network.sensor(sensorId) == originalSensor
                && sensorId.equals(cover().nodeId())
                && network.node(branch.node().id) == originalTerminal,
            "original bindings throughout repair");
    }

    private Node reservedCable;

    private void checkReservedCable(int step) {
        UUID actor = owner.getUniqueID();
        IndustrialNetwork network = branch.network();
        DataCableTile cable = step < 14 ? far : near;
        if (step == 1 || step == 10 || step == 14) {
            expect(State.IDLE);
            if (step == 14) farBinding = far.binding();
            // The chunk contains a replacement, but the controller still expects its predecessor.
            require(root.unbindCable(actor, cable.node().pos), "detach replacement");
            reservedCable = new Node(UUID.randomUUID(), Kind.CABLE, cable.node().pos, 63);
            network.bind(actor, reservedCable);
            return;
        }
        if (step == 9 || step == 13 || step == 17) {
            require(
                cable.boundTo(actor, root) && branch.connected()
                    && network.node(reservedCable.id) == null
                    && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "fresh sample after reserved repair");
            expect(State.IDLE);
            if (step == 17) {
                require(far.binding() == farBinding && farId.equals(far.nodeId()), "same junction");
                System.out.println(
                    "GTIE PASS: reserved cable replaced via terminal, cover and junction, denied and stale rejected");
            }
        } else {
            boolean preview = step == 2 || step == 4 || step == 6 || step == 11 || step == 15;
            boolean accepted = step == 7 || step == 8 || step == 12 || step == 16;
            if (step == 3) owner.protectedBlock = near.node().pos;
            if (step == 5) {
                network.unbind(actor, reservedCable.id);
                reservedCable = new Node(reservedCable.id, Kind.CABLE, reservedCable.pos, 63);
                network.bind(actor, reservedCable);
                require(network.topologyReady(), "rebuilt after reservation change");
            }
            owner.replacement = null;
            long charge = controller.getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            String message = preview ? "gtie.tool.link_split"
                : step == 8 ? null : accepted ? "gtie.tool.replaced" : "gtie.tool.join_cancelled";
            if (step < 9) clickAt(owner, x + 2, z + 1, !preview, message, 0.5F, 0.5F);
            else click(owner, x + (step < 14 ? 3 : 2), !preview, message);
            owner.protectedBlock = null;
            Pos site = reservedCable.pos;
            if (preview) require(
                (site.x + " " + site.y + " " + site.z).equals(owner.replacement),
                "explicit replacement location");
            require(
                charge == controller.getStoredEU() && chunks == world.getChunkProvider()
                    .getLoadedChunkCount() && owner.getHeldItem().stackSize == 1,
                "no additional cost or chunk load");
            if (!accepted) {
                require(
                    network.node(reservedCable.id) == reservedCable && cable.binding() == null && !branch.connected(),
                    "no partial replacement");
                expect(State.DISCONNECTED);
            } else if (step != 8) require(snapshot().reading == null, "no cached EU after replacement");
        }
        require(
            network.freeSlots(actor).cables == 254 && branch.binding() == branchBinding
                && network.node(branch.nodeId()) == originalTerminal
                && network.sensor(sensorId) == originalSensor,
            "unchanged slots and endpoints");
    }

    private void checkCoverGroup(int step) {
        UUID actor = owner.getUniqueID();
        Pos north = new Pos(world.provider.dimensionId, x + 2, Y, z - 1);
        if (step == 1) {
            require(root.unbindSensor(actor, sensorPos(), WEST), "release WEST");
            place(ItemList.Machine_MV_Macerator.get(1L), north.x, north.z);
            return;
        }
        BaseMetaTileEntity second = (BaseMetaTileEntity) world.getTileEntity(north.x, Y, north.z);
        if (step == 2) click(owner, x + 2, false, "gtie.tool.link_ok");
        if (step == 3) click(owner, x + 2, true, "gtie.tool.cable_center", 0.875F, 0.5F);
        if (step < 7) return;
        if (step == 7) {
            second.setFrontFacing(WEST);
            ItemStack item = new ItemStack(GtieMod.monitoringCover);
            CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
            require(placer.isCoverPlaceable(SOUTH, item, second), "second cover facing cable");
            placer.placeCover(owner, item, second, SOUTH);
        }
        MonitoringCover extra = (MonitoringCover) second.getCoverAtSide(SOUTH);
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step == 8 || step == 10 || step == 12 || step == 14 || step == 16) {
            if (step == 10) owner.protectedBlock = north;
            click(owner, x + 2, false, "gtie.tool.cover_group", 0.875F, 0.5F);
            owner.protectedBlock = null;
            String json = IChatComponent.Serializer.func_150696_a(owner.message);
            require(
                owner.args[0].equals(step == 10 ? 1 : 2) && json.contains("gtie.tool.face.5")
                    && json.contains("gtie.tool.face.2") == (step != 10),
                "only authorized ports");
        } else if (step == 9 || step == 11 || step == 13 || step == 15) {
            if (step == 9) owner.protectedBlock = north;
            if (step == 15) {
                require(second.detachCover(SOUTH) != null, "replace cover");
                ItemStack item = new ItemStack(GtieMod.monitoringCover);
                CoverRegistry.getCoverPlacer(item)
                    .placeCover(owner, item, second, SOUTH);
                require(second.getCoverAtSide(SOUTH) != extra, "new cover instance");
            }
            click(owner, x + 2, true, "gtie.tool.join_cancelled", step == 13 ? 0.5F : 0.875F, 0.5F);
            owner.protectedBlock = null;
        } else if (step == 17 || step == 18) {
            click(owner, x + 2, true, step == 17 ? "gtie.tool.covers_bound" : null, 0.875F, 0.5F);
        }
        require(
            controller.getStoredEU() == charge && chunks == world.getChunkProvider()
                .getLoadedChunkCount() && far.boundTo(actor, root) && branch.binding() == branchBinding,
            "stable junction and budget");
        if (step < 17) require(
            snapshot() == null && root.freeSlots(actor).sensors == 32 && extra.loose() && cover().loose(),
            "no partial bind");
        if (step == 19) {
            expect(State.IDLE);
            Snapshot live = root.sensorSnapshot(actor, extra.nodeId());
            require(
                live != null && live.state == State.IDLE
                    && live.reading.storedEU == second.getStoredEU()
                    && root.freeSlots(actor).sensors == 30
                    && branch.connected(),
                "two live machines");
            missingCover = far.network()
                .sensor(extra.nodeId());
            require(second.detachCover(SOUTH) != null && root.freeSlots(actor).sensors == 31, "remove extra cover");
            // Simulate a saved reservation whose physical cover was lost.
            far.network()
                .bind(actor, missingCover);
            System.out.println(
                "GTIE PASS: junction bound two installed covers, changed access, edge and replacement rejected");
        }
    }

    private void checkSpare(int step) {
        UUID actor = owner.getUniqueID();
        Pos site = missingCover.pos;
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(site.x, Y, site.z);
        IndustrialNetwork network = far.network();
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step <= 8 && step % 2 == 1) {
            clickAt(owner, site.x, site.z, false, "gtie.tool.refit_cover", 0.5F, 0.875F);
        } else if (step <= 8) {
            if (step == 4) owner.protectedBlock = far.node().pos;
            if (step == 6) {
                network.unbind(actor, missingCover.id);
                missingCover = new Node(missingCover.id, Kind.SENSOR, site, SOUTH.flag);
                network.bind(actor, missingCover);
            }
            int slot = owner.inventory.currentItem;
            int spare = (slot + 1) % 9;
            ItemStack prior = owner.inventory.mainInventory[spare];
            owner.inventory.mainInventory[spare] = new ItemStack(GtieMod.monitoringCover, 2);
            owner.inventory.currentItem = spare;
            clickAt(
                owner,
                site.x,
                site.z,
                true,
                step == 8 ? "gtie.tool.replaced" : "gtie.tool.replacement_cancelled",
                0.5F,
                step == 2 ? 0.5F : 0.875F);
            require(owner.getHeldItem().stackSize == (step == 8 ? 1 : 2), "one debit only for accepted spare");
            owner.protectedBlock = null;
            owner.inventory.currentItem = slot;
            owner.inventory.mainInventory[spare] = prior;
        }
        require(
            controller.getStoredEU() == charge && chunks == world.getChunkProvider()
                .getLoadedChunkCount()
                && root.freeSlots(actor).sensors == 30
                && branch.connected()
                && sensorId.equals(cover().nodeId()),
            "repair leaves budget and neighboring links intact");
        if (step < 8) {
            require(
                !host.hasCoverAtSide(SOUTH) && network.sensor(missingCover.id) == missingCover,
                "empty face and original slot retained");
            return;
        }
        MonitoringCover installed = (MonitoringCover) host.getCoverAtSide(SOUTH);
        Snapshot current = root.sensorSnapshot(actor, installed.nodeId());
        require(
            network.sensor(missingCover.id) == null && network.sensor(installed.nodeId()) != null,
            "new identity in the reserved slot");
        if (step == 8) require(current == null || current.reading == null, "wait for a new poll");
        if (step == 10) {
            require(
                current != null && current.state == State.IDLE && current.reading.storedEU == host.getStoredEU(),
                "fresh reading from spare");
            require(
                host.detachCover(SOUTH) != null && world.setBlockToAir(site.x, Y, site.z)
                    && root.freeSlots(actor).sensors == 31,
                "remove only the extra host");
            System.out.println(
                "GTIE PASS: spare restored missing cover, wrong face, protected cable and stale slot rejected");
        }
    }

    private void checkFullController(int step) {
        UUID actor = owner.getUniqueID();
        DataCableTile input = DataCableTile.loadedAt(world, x - 3, Y, z);
        IndustrialNetwork other = input.network();
        String mk = x + " " + Y + " " + z;
        if (step == 1) {
            // Four working terminals, two touching the MK I and two touching its cable.
            for (int i = 0; i < IndustrialNetwork.TERMINAL_LIMIT; i++) {
                int tx = x - 2 - i / 2, tz = z + (i % 2 == 0 ? 1 : -1);
                place(new ItemStack(GtieMod.terminal), tx, tz);
                NetworkTile tile = NetworkTile.loadedAt(world, tx, Y, tz, Kind.TERMINAL);
                require(
                    tile.bind(actor, other) == IndustrialNetwork.BindResult.BOUND && tile.connected(),
                    "working terminal");
            }
            require(
                SlotRecoverySmoke.fillEndpoints(other)
                    .size() == 32,
                "all sensor slots reserved");
            fullNetwork = other.boundNodes();
            clickAt(owner, x + 2, z + 1, true, "gtie.tool.terminal_unbound", 0.5F, 0.5F);
        } else if (step == 2) click(owner, x + 3, true, "gtie.tool.sensor_unbound");
        else if (step == 3) {
            click(owner, x - 2, false, "gtie.tool.selected");
            require(java.util.Arrays.equals(owner.args, new Object[] { 255, 0, 0 }), "full selected controller");
            place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x + 1, z + 1);
        } else if (step == 4 || step == 5 || step == 6) {
            if (step > 4) {
                owner.deniedX = x + 2;
                owner.deniedFace = step == 5 ? SOUTH : EAST;
            }
            if (step == 6) checkRouteHint(owner, x + 3, z, "gtie.tool.sensors_full");
            else checkRouteHint(owner, x + 2, z + 1, "gtie.tool.terminals_full");
            owner.deniedX = null;
            owner.deniedFace = null;
            if (step == 4) require(world.setBlockToAir(x + 1, Y, z + 1), "remove competing controller");
        } else if (step == 7) checkRouteHint(
            owner,
            x + 2,
            z + 1,
            "gtie.tool.terminal_limit",
            new ChatComponentTranslation("gtie.tool.terminal_controller", mk));
        else if (step == 8) checkRouteHint(
            owner,
            x + 3,
            z,
            "gtie.tool.sensor_limit",
            new ChatComponentTranslation("gtie.tool.cover_controller", mk));
        else if (step == 9) click(owner, x - 3, false, "gtie.tool.link_ok");
        else if (step == 10) checkSlots(254, 32, 4);
        else if (step == 11) click(owner, x + 3, false, "gtie.tool.sensor_bound");
        else if (step == 12) clickAt(owner, x + 2, z + 1, false, "gtie.tool.terminal_bound", 0.5F, 0.5F);
        require(
            other.boundNodes()
                .equals(fullNetwork) && input.connected()
                && fullNetwork.stream()
                    .filter(n -> n.kind == Kind.TERMINAL)
                    .allMatch(n -> other.connected(n.id)),
            "all four live terminals and 32 reservations preserved");
        if (step >= 3 && step <= 10) require(branch.binding() == null && snapshot() == null, "manual switch required");
        if (step == 13) {
            expect(State.IDLE);
            require(
                branch.boundTo(actor, root) && snapshot().tick == GtieMod.TELEMETRY.tick(),
                "current endpoint network");
            checkSensorStatus("idle");
            System.out.println("GTIE PASS: full sensor network, denied join hidden, 32 reservations and fresh WEST EU");
            new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            owner.openContainer = owner.inventoryContainer;
            for (Node node : fullNetwork) if (node.kind == Kind.TERMINAL)
                require(world.setBlockToAir(node.pos.x, Y, node.pos.z), "remove test terminal");
            require(
                world.setBlockToAir(x + 2, Y, z + 1) && world.setBlockToAir(x - 3, Y, z)
                    && world.setBlockToAir(x - 2, Y, z),
                "remove temporary networks");
            System.out
                .println("GTIE PASS: fifth terminal, four live bindings, ambiguity and denial hidden, live window");
        }
    }

    private void checkNewCoverFeed(int step) {
        if (step == 52) click(owner, x + 3, true, "gtie.tool.sensor_unbound");
        else if (step == 56) click(owner, x - 2, false, "gtie.tool.selected");
        else if (step == 60 || step == 64) {
            long charge = controller.getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            if (step == 60) {
                owner.deniedFace = EAST;
                owner.deniedX = x + 2;
            }
            click(owner, x + 3, false, step == 60 ? "gtie.tool.sensor_cable" : "gtie.tool.cover_controller");
            owner.deniedFace = null;
            owner.deniedX = null;
            int target = step == 60 ? x + 2 : x;
            require(
                java.util.Arrays.equals(owner.args, new Object[] { target + " " + Y + " " + z })
                    && owner.message.getSiblings()
                        .isEmpty()
                    && charge == controller.getStoredEU()
                    && chunks == world.getChunkProvider()
                        .getLoadedChunkCount(),
                "only a verified live feed");
        } else if (step == 68) checkSlots(254, 32, 3);
        else if (step == 72) {
            click(owner, x + 3, false, "gtie.tool.sensor_bound");
            require(root.freeSlots(owner.getUniqueID()).sensors == 31, "manual cover binding");
            return;
        }
        require(snapshot() == null && root.freeSlots(owner.getUniqueID()).sensors == 32, "no automatic cover binding");
    }

    private void checkChargeSearch() {
        if (chargeStep == 1) {
            returningOwner = freshOwner();
        } else if (chargeStep == 4) {
            checkControllerHint(x + 2, true);
            click(stranger, x + 2, false, "gtie.tool.select");
            require(stranger.args.length == 0, "foreign cable revealed MK I");
        } else if (chargeStep == 8) checkControllerHint(x - 1, true);
        else if (chargeStep == 12) checkControllerHint(x + 3, true);
        else if (chargeStep == 16) {
            returningOwner.deniedFace = NORTH;
            checkControllerHint(x + 2, false);
            returningOwner.deniedFace = null;
        }
        if (chargeStep == 1) {
            place(new ItemStack(GtieMod.terminal), x - 1);
            TerminalTile tile = (TerminalTile) NetworkTile.loadedAt(world, x - 1, Y, z, Kind.TERMINAL);
            require(root.configureTerminal(owner.getUniqueID(), tile, false), "inspection terminal");
            grouped = openTerminal();
            TerminalProtocol all = grouped.page(owner, null);
            missingQuery = all.request(
                TerminalQuery.select(
                    all.page.rows.get(0)
                        .coordinates(),
                    Filter.EMPTY_BUFFER,
                    Face.NORTH));
        } else if (chargeStep == 4) {
            require(grouped.page(owner, missingQuery) == null, "early charge query");
        } else if (chargeStep == 5 || chargeStep == 9 || chargeStep == 13) {
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            long charge = controller.getStoredEU();
            require(grouped.page(stranger, missingQuery) == null, "private charge query");
            TerminalProtocol result = grouped.page(owner, missingQuery);
            require(
                result.page.rows.stream()
                    .allMatch(r -> r.state == State.IDLE && r.stored == 0 && r.capacity == 8192)
                    && charge == controller.getStoredEU()
                    && machine().getStoredEU() == 0
                    && chunks == world.getChunkProvider()
                        .getLoadedChunkCount(),
                "read-only charge filter");
            if (chargeStep == 5) {
                require(
                    result.sequence == 1 && result.page.total == 1 && result.page.rows.get(0).face == NORTH.ordinal(),
                    "one empty north buffer");
                missingQuery = result.request(TerminalQuery.select("", Filter.LOWEST_CHARGE, null));
            } else if (chargeStep == 9) {
                require(result.sequence == 2 && result.page.total == 2, "both reporting faces");
                missingQuery = result.request(TerminalQuery.select("", Filter.NEAREST, null));
            } else {
                require(
                    result.sequence == 3 && result.page.total == 2
                        && result.page.rows.get(0).face == WEST.ordinal()
                        && result.page.rows.get(1).face == NORTH.ordinal(),
                    "nearest keeps cover order");
                System.out.println("GTIE PASS: private nearest, WEST then NORTH, unchanged EU and loaded chunks");
            }
        }
    }

    // Extend the west cable around the corner to a second face of the same macerator.
    // Two covers on one host lose different cables. Finish each traversal before creating another break.
    private void checkBreakSearch() {
        UUID actor = owner.getUniqueID();
        Pos north = new Pos(world.provider.dimensionId, x + 3, Y, z - 1);
        Pos west = near.node().pos;
        if (splitStep == 4) checkControllerHint(x + 3, false);
        if (splitStep == 8) checkControllerHint(x + 2, false);
        if (splitStep == 15) {
            checkControllerHint(x + 3, true);
            System.out.println(
                "GTIE PASS: fresh owner located MK I via cable, terminal and cover, protected and split hidden");
        }
        if (splitStep == 1) {
            require(root.unbindCable(actor, north) && root.topologyReady(), "split north cover");
        } else if (splitStep == 2) {
            require(root.unbindCable(actor, west) && root.topologyReady(), "split west cover");
        } else if (splitStep == 3) {
            TerminalProtocol disconnected = grouped.page(owner, missingQuery);
            require(
                disconnected.sequence == 3 && disconnected.page.total == 0,
                "nearest replay ignored and both splits hidden");
            missingQuery = disconnected.request(TerminalQuery.select("", Filter.LOWEST_CHARGE, null));
        } else if (splitStep == 7) {
            checkAlternate(false, false);
            Object intact = far.binding();
            require(intact != null && near.binding() == null, "only first WEST cable still bound");
            for (Pos denied : new Pos[] { west, far.node().pos }) {
                checkMissing(
                    diagnose(controller, owner.getGameProfile(), 0, denied),
                    sensorPos(),
                    WEST,
                    "disconnected",
                    null);
            }
            checkMissing(
                diagnose(controller, owner.getGameProfile(), 0, null),
                sensorPos(),
                WEST,
                "disconnected",
                west);
            checkNoMissing(diagnose(controller, owner.getGameProfile(), 0, sensorPos()));
            require(far.binding() == intact && near.binding() == null, "diagnosis changed WEST bindings");
            System.out.println("GTIE PASS: MK I located silent host and WEST upstream gap, protected joins hidden");
            TerminalProtocol empty = grouped.page(owner, missingQuery);
            require(empty.sequence == 4 && empty.page.total == 0, "no charge results after disconnect");
            owner.openContainer = owner.inventoryContainer;
            System.out.println("GTIE PASS: private empty NORTH, both faces ranked, disconnected readings removed");
            grouped = openTerminal();
            TerminalProtocol all = grouped.page(owner, null);
            require(
                all.page.total == 2 && all.page.rows.stream()
                    .allMatch(row -> row.removedCable != null),
                "two confirmed repair locations");
            missingQuery = all.request(TerminalQuery.select(west.x + " " + Y + " " + z, Filter.AT_BREAK, null));
        } else if (splitStep == 10) {
            require(grouped.page(owner, missingQuery) == null, "early break query");
        } else if (splitStep == 11) {
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            long charge = controller.getStoredEU();
            require(grouped.page(stranger, missingQuery) == null, "private break query");
            TerminalProtocol match = grouped.page(owner, missingQuery);
            require(
                match.sequence == 1 && match.page.total == 1
                    && match.page.rows.get(0).face == WEST.ordinal()
                    && match.page.rows.get(0).stored == -1
                    && match.page.rows.get(0).capacity == -1
                    && controller.getStoredEU() == charge
                    && world.getChunkProvider()
                        .getLoadedChunkCount() == chunks,
                "only WEST with hidden EU and no side effects");
            require(root.bindCable(actor, west), "restore west branch");
        } else if (splitStep == 15) {
            TerminalProtocol repaired = grouped.page(owner, missingQuery);
            checkReporting(controller, owner.getGameProfile(), 1);
            require(repaired.sequence == 1 && repaired.page.total == 0, "repaired branch disappeared, replay ignored");
            missingQuery = repaired.request(TerminalQuery.select("", Filter.AT_BREAK, null));
        } else if (splitStep == 19) {
            checkAlternate(true, false);
            TerminalProtocol remaining = grouped.page(owner, missingQuery);
            require(
                remaining.sequence == 2 && remaining.page.total == 1
                    && remaining.page.rows.get(0).face == NORTH.ordinal(),
                "independent north branch");
            missingQuery = remaining.request(TerminalQuery.select("", Filter.MULTI_COVER, null));
            System.out.println("GTIE PASS: two cable breaks -> WEST -> none after repair, NORTH still isolated");
        } else if (splitStep == 23) {
            long charge = controller.getStoredEU();
            java.util.List<Node> before = near.network()
                .boundNodes();
            require(grouped.page(stranger, missingQuery) == null, "private shared cover query");
            TerminalProtocol pair = grouped.page(owner, missingQuery);
            checkAlternate(false, true);
            checkReporting(controller, owner.getGameProfile(), 1);
            checkSharedSlots(1);
            require(
                pair.sequence == 3 && pair.page.total == 2
                    && pair.page.rows.get(0).face == WEST.ordinal()
                    && pair.page.rows.get(0).state == State.IDLE
                    && pair.page.rows.get(0).capacity == 8192
                    && pair.page.rows.get(1).face == NORTH.ordinal()
                    && pair.page.rows.get(1).state == State.DISCONNECTED
                    && pair.page.rows.get(1).removedCable != null
                    && pair.page.rows.get(1).stored == -1
                    && charge == controller.getStoredEU()
                    && before.equals(
                        near.network()
                            .boundNodes()),
                "shared host retained live and disconnected faces without mutation");
            missingQuery = pair.request(TerminalQuery.select("", Filter.MULTI_COVER, Face.WEST));
        } else if (splitStep == 27) {
            TerminalProtocol single = grouped.page(owner, missingQuery);
            require(
                single.sequence == 4 && single.page.total == 1 && single.page.rows.get(0).face == WEST.ordinal(),
                "filter by WEST after grouping");
            // The NORTH inspection offered a repair. Reselect the MK I to unlink instead.
            click(owner, x, false, "gtie.tool.selected");
        } else if (splitStep == 31) {
            click(owner, x + 3, true, "gtie.tool.sensor_unbound", 0.5F, 0.125F);
        } else if (splitStep == 35) {
            TerminalProtocol refreshed = grouped.page(owner, null);
            require(
                refreshed.sequence == 4 && refreshed.page.total == 0
                    && refreshed.slots.sensors == 31
                    && near.network()
                        .connected(sensorId),
                "WEST alone no longer shares a host");
            checkSharedSlots(0);
            owner.openContainer = owner.inventoryContainer;
            require(
                world.setBlockToAir(x - 1, Y, z) && root.bindCable(actor, north)
                    && root.bindSensor(actor, sensorPos(), NORTH) == IndustrialNetwork.BindResult.BOUND,
                "restore fixture");
            System.out.println("GTIE PASS: shared covers WEST live, NORTH split, WEST filter empty after NORTH unlink");
        }
    }

    private void checkAlternate(boolean denyWest, boolean visible) {
        owner.deniedFace = denyWest ? WEST : null;
        click(owner, x + 3, false, "gtie.tool.sensor_split", 0.5F, 0.125F);
        owner.deniedFace = null;
        require((x + 3 + " " + Y + " " + (z - 1)).equals(owner.args[0]), "original NORTH break");
        java.util.List<IChatComponent> parts = decodedParts(owner);
        require(parts.size() == (visible ? 6 : denyWest ? 2 : 4), "alternate face privacy");
        if (!visible) return;
        ChatComponentTranslation hint = (ChatComponentTranslation) parts.get(5);
        require(
            "gtie.tool.reporting_face".equals(hint.getKey()) && hint.getFormatArgs().length == 2
                && "gtie.tool.face.4".equals(((ChatComponentTranslation) hint.getFormatArgs()[0]).getKey())
                && "gtie.terminal.idle".equals(((ChatComponentTranslation) hint.getFormatArgs()[1]).getKey()),
            "alternate face and current state");
        System.out.println("GTIE PASS: NORTH break retained, live WEST identified, split and denied WEST hidden");
    }

    private static java.util.List<IChatComponent> decodedParts(Tester player) {
        return IChatComponent.Serializer.func_150699_a(IChatComponent.Serializer.func_150696_a(player.message))
            .getSiblings();
    }

    // A separate owner interaction leaves the open terminal and its inventory untouched.
    static IChatComponent checkReporting(BaseMetaTileEntity controller, GameProfile profile, int expected) {
        IChatComponent result = diagnose(controller, profile, expected, null);
        checkNoMissing(result);
        return result;
    }

    static void checkNoMissing(IChatComponent result) {
        String json = IChatComponent.Serializer.func_150696_a(result);
        require(
            !json.contains("gtie.diagnostic.missing") && !json.contains("gtie.diagnostic.bind_cable")
                && !json.contains("gtie.diagnostic.place_cable"),
            "unexpected machine or cable hint");
    }

    static void checkMissing(IChatComponent result, Pos host, ForgeDirection face, String state, Pos loose) {
        checkMissing(result, host, face, state, loose, false);
    }

    private static void checkMissing(IChatComponent result, Pos host, ForgeDirection face, String state, Pos cable,
        boolean place) {
        checkMissing(result, host, face, state, cable, place, null);
    }

    private static void checkMissing(IChatComponent result, Pos host, ForgeDirection face, String state, Pos cable,
        boolean place, Pos last) {
        java.util.List<IChatComponent> parts = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(result))
            .getSiblings();
        int index = parts.size() - (cable == null ? 3 : last == null ? 5 : 7);
        require(index >= 0, "incomplete MK I repair steps " + parts);
        ChatComponentTranslation missing = (ChatComponentTranslation) parts.get(index);
        Object[] args = missing.getFormatArgs();
        require(
            "gtie.diagnostic.missing".equals(missing.getKey()) && args.length == 3
                && (host.x + " " + host.y + " " + host.z).equals(args[0])
                && ("gtie.tool.face." + face.ordinal()).equals(((ChatComponentTranslation) args[1]).getKey())
                && ("gtie.terminal." + state).equals(((ChatComponentTranslation) args[2]).getKey()),
            "silent host " + state + " in " + parts);
        if (cable != null) checkCableAction(parts.get(index + 2), cable, place);
        if (last != null) checkCableAction(parts.get(index + 4), last, false);
    }

    private static void checkCableAction(IChatComponent component, Pos cable, boolean place) {
        ChatComponentTranslation action = (ChatComponentTranslation) component;
        String key = place ? "gtie.diagnostic.place_cable" : "gtie.diagnostic.bind_cable";
        require(
            key.equals(action.getKey()) && action.getFormatArgs().length == 1
                && (cable.x + " " + cable.y + " " + cable.z).equals(action.getFormatArgs()[0]),
            "expected cable action " + key);
    }

    static IChatComponent diagnose(BaseMetaTileEntity controller, GameProfile profile, int expected,
        Pos protectedBlock) {
        return diagnose(controller, new Tester((WorldServer) controller.getWorld(), profile), expected, protectedBlock);
    }

    static IChatComponent diagnose(BaseMetaTileEntity controller, Tester tester, int expected, Pos protectedBlock) {
        WorldServer world = (WorldServer) controller.getWorld();
        tester.message = null;
        tester.protectedBlock = protectedBlock;
        int x = controller.xCoord, y = controller.yCoord, z = controller.zCoord;
        tester.setPosition(x + 0.5, y + 1, z + 0.5);
        tester.setSneaking(true);
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        long stored = controller.getStoredEU();
        ItemStack tool = tester.getHeldItem();
        require(
            tester.theItemInWorldManager.activateBlockOrUseItem(tester, world, tool, x, y, z, 1, 0.5F, 1, 0.5F)
                && tester.message != null
                && tool.stackSize == 1
                && controller.getStoredEU() == stored
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks,
            "read-only MK I diagnostic");
        java.util.List<IChatComponent> parts = decodedParts(tester);
        if (expected < 0) {
            require("gtie.diagnostic.denied".equals(tester.last) && parts.isEmpty(), "private expansion progress");
        } else {
            ChatComponentTranslation hint = (ChatComponentTranslation) parts.get(parts.size() - 1);
            require(
                tester.last.startsWith("gtie.diagnostic.mk1.") && "gtie.diagnostic.reporting".equals(hint.getKey())
                    && hint.getFormatArgs().length == 2
                    && Integer.toString(expected)
                        .equals(String.valueOf(hint.getFormatArgs()[0]))
                    && "8".equals(String.valueOf(hint.getFormatArgs()[1])),
                "expected live machine count " + expected);
        }
        return tester.message;
    }

    private void checkSharedSlots(int hosts) {
        Tester player = freshOwner();
        click(player, x, false, "gtie.tool.selected");
        java.util.List<IChatComponent> parts = decodedParts(player);
        if (hosts == 0) {
            require(parts.isEmpty(), "obsolete shared slot hint");
            return;
        }
        ChatComponentTranslation hint = (ChatComponentTranslation) parts.get(1);
        require(
            "gtie.tool.shared_slots".equals(hint.getKey()) && hint.getFormatArgs().length == 2
                && Integer.toString(hosts)
                    .equals(String.valueOf(hint.getFormatArgs()[0]))
                && "1".equals(String.valueOf(hint.getFormatArgs()[1])),
            "distinct hosts and additional reservations");
        System.out.println("GTIE PASS: MK I reserved hosts " + hosts + ", extra slots 1");
    }

    private void checkLinkedFaces() {
        UUID actor = owner.getUniqueID();
        if (faceStep <= 2) {
            int next = x + 1 + faceStep;
            place(new ItemStack(GtieMod.dataCable), next, z - 1);
            require(root.bindCable(actor, new Pos(world.provider.dimensionId, next, Y, z - 1)), "north path");
        } else if (faceStep == 3) {
            for (ForgeDirection side : new ForgeDirection[] { ForgeDirection.NORTH, ForgeDirection.EAST }) {
                ItemStack item = new ItemStack(GtieMod.monitoringCover);
                CoverPlacer placer = CoverRegistry.getCoverPlacer(item);
                require(placer.isCoverPlaceable(side, item, machine()), "extra cover " + side);
                placer.placeCover(owner, item, machine(), side);
            }
        } else if (faceStep == 4) {
            click(owner, x + 3, false, "gtie.tool.sensor_bound", 0.5F, 0.125F);
        } else if (faceStep == 8 || faceStep == 12 || faceStep == 40) {
            boolean both = faceStep == 8;
            owner.deniedFace = faceStep == 12 ? ForgeDirection.NORTH : null;
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            long charge = controller.getStoredEU();
            int count = near.network()
                .sensorCount();
            require(count == (faceStep == 40 ? 1 : 2), "extra cover must stay unbound");
            checkSensorStatus("idle");
            require(
                controller.getStoredEU() == charge && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks
                    && near.network()
                        .sensorCount() == count,
                "cover inspection changed world or charge");
            // Check the actual translatable components after the Minecraft chat codec.
            IChatComponent wire = IChatComponent.Serializer
                .func_150699_a(IChatComponent.Serializer.func_150696_a(owner.message));
            java.util.List<IChatComponent> parts = wire.getSiblings();
            require(parts.size() == (both ? 4 : 2), "unbound, protected or removed face leaked");
            ChatComponentTranslation label = (ChatComponentTranslation) parts.get(1);
            require(
                "gtie.tool.linked_faces".equals(label.getKey())
                    && "gtie.tool.face.4".equals(((ChatComponentTranslation) label.getFormatArgs()[0]).getKey()),
                "inspected west face first");
            if (both) require(
                "gtie.tool.face.2".equals(((ChatComponentTranslation) parts.get(3)).getKey()),
                "linked north face missing");
            owner.deniedFace = null;
            if (faceStep == 40) System.out
                .println("GTIE PASS: linked WEST and NORTH, unbound EAST excluded, protected and removed faces hidden");
        } else if (faceStep == 16) {
            owner.deniedFace = ForgeDirection.WEST;
            for (Tester player : new Tester[] { owner, stranger }) {
                click(player, x + 3, false, "gtie.tool.denied");
                require(
                    player.args.length == 0 && player.message.getSiblings()
                        .isEmpty(),
                    "denied face list");
            }
            owner.deniedFace = null;
        } else if (faceStep == 17 || faceStep == 18) {
            int next = x + faceStep - 17;
            place(new ItemStack(GtieMod.dataCable), next, z - 1);
            require(root.bindCable(actor, new Pos(world.provider.dimensionId, next, Y, z - 1)), "loop to MK I");
        } else if (faceStep == 20) {
            probeCable(x + 2, WEST, NORTH, WEST, EAST);
        } else if (faceStep == 24) {
            // EAST on this cable and EAST on its western neighbor are both protected.
            owner.deniedFace = EAST;
            probeCable(x + 2, null, NORTH);
            owner.deniedFace = null;
        } else if (faceStep == 28) {
            owner.deniedFace = NORTH;
            probeCable(x + 2, WEST, WEST, EAST);
            owner.deniedFace = null;
            require(root.unbindCable(actor, near.node().pos), "cut direct path");
        } else if (faceStep == 32) {
            // The bypass still reaches the MK I, so the disconnected western cable can be rebound here.
            probeWithExtension(x + 2, NORTH, WEST, NORTH, EAST);
            require(root.bindCable(actor, near.node().pos), "restore direct path");
        } else if (faceStep == 36) {
            probeCable(x + 2, WEST, NORTH, WEST, EAST);
            require(world.setBlockToAir(x, Y, z - 1) && world.setBlockToAir(x + 1, Y, z - 1), "remove bypass");
            System.out.println(
                "GTIE PASS: cable junction NORTH WEST EAST, cables NORTH WEST and sensor EAST, protected sides hidden, MK I WEST -> NORTH -> WEST");
        } else if (faceStep == 37) {
            require(machine().detachCover(ForgeDirection.NORTH) != null, "remove linked cover");
            require(machine().detachCover(ForgeDirection.EAST) != null, "remove unlinked cover");
            require(world.setBlockToAir(x + 3, Y, z - 1) && world.setBlockToAir(x + 2, Y, z - 1), "remove north path");
        }
    }

    private Snapshot fullNetworkSample(UUID id) {
        Snapshot sample = root.sensorSnapshot(owner.getUniqueID(), id);
        require(
            sample != null && sample.state == State.IDLE
                && sample.reading != null
                && sample.reading.storedEU == machine().getStoredEU()
                && sample.reading.capacityEU == machine().getEUCapacity()
                && GtieMod.TELEMETRY.tick() - sample.tick
                    <= IndustrialNetwork.MACHINE_LIMIT / IndustrialNetwork.READS_PER_TICK,
            "live macerator telemetry within one full polling rotation");
        return sample;
    }

    private void checkSensorSlot(int step) {
        UUID actor = owner.getUniqueID();
        IndustrialNetwork network = near.network();
        GtTelemetryAdapter adapter = new GtTelemetryAdapter(world, actor);
        Pos north = new Pos(world.provider.dimensionId, x + 3, Y, z - 1);
        if (step <= 4) {
            int tx = x + Math.min(4, step + 1), tz = step == 4 ? z : z + 1;
            place(new ItemStack(GtieMod.dataCable), tx, tz);
            require(root.bindCable(actor, new Pos(world.provider.dimensionId, tx, Y, tz)), "supply EAST");
        } else if (step == 5) {
            isolatedNorth = adapter.sensorAt(sensorPos(), NORTH);
            targetEast = adapter.sensorAt(sensorPos(), EAST);
            require(world.setBlockToAir(north.x, Y, north.z), "cut only NORTH");
            offlineContact = new Node(UUID.randomUUID(), Kind.CABLE, north, 63);
            network.bind(actor, offlineContact);
            for (int i = 2; i < IndustrialNetwork.MACHINE_LIMIT; i++) {
                Node offline = new Node(
                    UUID.randomUUID(),
                    Kind.SENSOR,
                    new Pos(world.provider.dimensionId, x, Y + i + 10, z),
                    WEST.flag);
                network.bind(actor, offline);
                offlineSensors.add(offline);
            }
        } else if (step == 20) checkSharedSlots(31);
        else if (step == 24 || step == 44 || step == 48) {
            Snapshot sample = fullNetworkSample(sensorId);
            long charge = controller.getStoredEU(), machineEU = machine().getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            ItemStack tool = owner.getHeldItem()
                .copy();
            if (step == 44) owner.deniedFace = NORTH;
            click(
                owner,
                x + 3,
                false,
                step == 48 ? "gtie.tool.isolated_sensor" : "gtie.tool.sensors_full",
                0.875F,
                0.5F);
            owner.deniedFace = null;
            if (step == 48) {
                require(
                    owner.args.length == 2 && ((x + 3) + " " + Y + " " + z).equals(owner.args[0])
                        && "gtie.tool.face.2".equals(((ChatComponentTranslation) owner.args[1]).getKey()),
                    "exact NORTH");
            } else require(owner.args.length == 0, "private or offline address disclosed");
            require(
                owner.message.getSiblings()
                    .isEmpty() && root.freeSlots(actor).sensors == 0
                    && isolatedNorth.matches(network.sensor(isolatedNorth.id))
                    && !network.connected(isolatedNorth.id)
                    && network.sensor(targetEast.id) == null
                    && sample == snapshot()
                    && charge == controller.getStoredEU()
                    && machineEU == machine().getStoredEU()
                    && chunks == world.getChunkProvider()
                        .getLoadedChunkCount()
                    && ItemStack.areItemStacksEqual(tool, owner.getHeldItem()),
                "read-only capacity hint");
            if (step == 24) network.unbind(actor, offlineContact.id);
        } else if (step == 52) {
            click(owner, x + 3, true, "gtie.tool.sensor_unbound", 0.5F, 0.125F);
            require(
                root.freeSlots(actor).sensors == 1 && network.sensor(isolatedNorth.id) == null
                    && network.connected(sensorId),
                "manual NORTH unlink only");
        } else if (step == 56) {
            click(owner, x + 3, false, "gtie.tool.sensor_bound", 0.875F, 0.5F);
            require(
                root.freeSlots(actor).sensors == 0 && network.connected(targetEast.id)
                    && offlineSensors.stream()
                        .allMatch(n -> network.sensor(n.id) == n && !network.isLoaded(n.id)),
                "only EAST took the free slot");
        } else if (step == 80) {
            fullNetworkSample(sensorId);
            fullNetworkSample(targetEast.id);
            require(
                sensorId.equals(cover().nodeId()) && isolatedNorth.matches(adapter.sensorAt(sensorPos(), NORTH))
                    && targetEast.matches(adapter.sensorAt(sensorPos(), EAST)),
                "covers retained, WEST and EAST live");
            for (Node node : offlineSensors) network.unbind(actor, node.id);
            require(root.unbindSensor(actor, sensorPos(), EAST) && world.setBlockToAir(x + 4, Y, z), "release EAST");
            for (int i = 2; i <= 4; i++) require(world.setBlockToAir(x + i, Y, z + 1), "release supply");
            place(new ItemStack(GtieMod.dataCable), north.x, north.z);
            require(
                root.bindCable(actor, north)
                    && root.bindSensor(actor, sensorPos(), NORTH) == IndustrialNetwork.BindResult.BOUND,
                "restore NORTH");
            System.out.println(
                "GTIE PASS: isolated NORTH cover hidden offline and protected, manual unlink, WEST and EAST live, 30 reservations intact");
        }
    }

    private void checkSlotRecovery(Kind kind, int step) {
        UUID actor = owner.getUniqueID();
        boolean cable = kind == Kind.CABLE;
        if (step == 1) {
            if (cable) {
                place(new ItemStack(GtieMod.terminal), x + 2, z + 1);
                branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z + 1, Kind.TERMINAL);
                require(root.configureTerminal(actor, branch, false), "monitor during recovery");
                branchBinding = branch.binding();
            }
            slots = new SlotRecoverySmoke(owner, root, near, kind);
            offlineContact = new Node(
                UUID.randomUUID(),
                cable ? Kind.TERMINAL : Kind.CABLE,
                new Pos(world.provider.dimensionId, x + 1, Y + 3, z),
                63);
            near.network()
                .bind(actor, offlineContact);
        } else if (step == 4 || step == 8 || step == 12) {
            expect(State.IDLE);
            Snapshot sample = snapshot();
            long charge = controller.getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            ItemStack tool = owner.getHeldItem()
                .copy();
            if (step == 8) owner.deniedFace = NORTH;
            String refusal = cable ? "gtie.tool.cables_full" : "gtie.tool.terminals_full";
            String suggestion = cable ? "gtie.tool.isolated_cable" : "gtie.tool.isolated_terminal";
            clickAtHeight(owner, x + 1, Y + 1, z, false, step == 12 ? suggestion : refusal, 0.5F, 0.5F);
            owner.deniedFace = null;
            Object[] expected = step == 12 ? new Object[] { (x + 1) + " " + (Y + 2) + " " + z } : new Object[0];
            slots.refused();
            require(
                java.util.Arrays.equals(owner.args, expected) && owner.message.getSiblings()
                    .isEmpty()
                    && charge == controller.getStoredEU()
                    && chunks == world.getChunkProvider()
                        .getLoadedChunkCount()
                    && sample == snapshot()
                    && ItemStack.areItemStacksEqual(tool, owner.getHeldItem()),
                "private slot hint, no power, inventory, telemetry or chunk changes");
            if (step == 4) near.network()
                .unbind(actor, offlineContact.id);
        } else if (step == 16) {
            clickAtHeight(
                owner,
                x + 1,
                Y + 2,
                z,
                true,
                cable ? "gtie.tool.unbound" : "gtie.tool.terminal_unbound",
                0.5F,
                0.5F);
            slots.released();
        } else if (step == 20) {
            clickAtHeight(
                owner,
                x + 1,
                Y + 1,
                z,
                false,
                cable ? "gtie.tool.bound" : "gtie.tool.terminal_bound",
                0.5F,
                0.5F);
        } else if (step == 24) {
            expect(State.IDLE);
            require(branch.binding() == branchBinding && sensorId.equals(cover().nodeId()), "original endpoints");
            new TerminalSmoke(owner, stranger, branch).checkUnfilteredPage(State.IDLE, machine(), WEST);
            owner.openContainer = owner.inventoryContainer;
            slots.finish();
            if (!cable) require(world.setBlockToAir(x + 2, Y, z + 1), "remove temporary terminal");
        }
    }

    private void checkEdgeRepair(int step) {
        UUID actor = owner.getUniqueID();
        Pos first = new Pos(world.provider.dimensionId, x + 1, Y, z - 1);
        Pos last = new Pos(world.provider.dimensionId, x + 2, Y, z - 1);
        DataCableTile feed = DataCableTile.loadedAt(world, x, Y, z - 1);
        DataCableTile a = DataCableTile.loadedAt(world, first.x, Y, first.z);
        DataCableTile b = DataCableTile.loadedAt(world, last.x, Y, last.z);
        long eu = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        ItemStack tool = owner.getHeldItem()
            .copy();
        if (step <= 7 && step % 2 == 1) {
            expect(State.DISCONNECTED);
            clickAt(owner, x, z - 1, false, "gtie.tool.edge_pair", .875F, .5F);
            require(
                java.util.Arrays.equals(
                    owner.args,
                    new Object[] { first.x + " " + Y + " " + first.z, last.x + " " + Y + " " + last.z }),
                "ordered repair from live feed");
            if (step == 3) require(root.bindCable(actor, first), "independent shorter path");
        } else if (step == 2 || step == 4 || step == 6) {
            if (step == 2) owner.protectedBlock = far.node().pos;
            clickAt(owner, x, z - 1, true, "gtie.tool.join_cancelled", step == 6 ? .5F : .875F, .5F);
            owner.protectedBlock = null;
            if (step == 4)
                require(a.boundTo(actor, root) && root.unbindCable(actor, first), "preserve independent bind");
        } else if (step == 8 || step == 9) {
            clickAt(owner, x, z - 1, true, step == 8 ? "gtie.tool.pair_restored" : null, .875F, .5F);
            if (step == 8) require(snapshot().reading == null, "wait for fresh pair poll");
            else expect(State.IDLE);
        } else if (step == 10) {
            require(root.unbindCable(actor, last), "single break");
        } else if (step == 11) {
            expect(State.DISCONNECTED);
            clickAt(owner, x + 1, z - 1, false, "gtie.tool.edge_repair", .875F, .5F);
            require(
                owner.args.length == 1 && owner.args[0].equals(last.x + " " + Y + " " + last.z),
                "single repair from feed");
        } else if (step == 12 || step == 13) {
            clickAt(owner, x + 1, z - 1, true, step == 12 ? "gtie.tool.restored" : null, .875F, .5F);
            if (step == 12) require(snapshot().reading == null, "wait for fresh single poll");
        } else {
            expect(State.IDLE);
            require(snapshot().tick == GtieMod.TELEMETRY.tick(), "fresh after edge repair");
            System.out.println(
                "GTIE PASS: live edge restored two cables then one, protected branch, shortened route and missed edge cancelled");
        }
        boolean joined = step == 8 || step == 9 || step >= 12;
        boolean firstBound = step == 3 || step >= 8;
        require(
            feed.boundTo(actor, root) && feed.connected()
                && far.binding() == farBinding
                && branch.binding() == branchBinding
                && sensorId.equals(cover().nodeId())
                && a.boundTo(actor, root) == firstBound
                && b.boundTo(actor, root) == joined
                && branch.connected() == joined
                && root.freeSlots(actor).cables == 254 - (firstBound ? 1 : 0) - (joined ? 1 : 0),
            "feed and branch membership " + step);
        require(
            eu == controller.getStoredEU() && chunks == world.getChunkProvider()
                .getLoadedChunkCount() && ItemStack.areItemStacksEqual(tool, owner.getHeldItem()),
            "no forced loads, EU or item cost");
    }

    private void checkBranchRepair(int step) {
        if (step > 40 && step < 100) {
            if (step % 4 == 0) checkEdgeRepair((step - 40) / 4);
            return;
        }
        UUID actor = owner.getUniqueID();
        if (step == 1) {
            place(new ItemStack(GtieMod.terminal), x + 2, z + 1);
            branch = (TerminalTile) NetworkTile.loadedAt(world, x + 2, Y, z + 1, Kind.TERMINAL);
            require(root.configureTerminal(actor, branch, false) && branch.connected(), "attach downstream terminal");
            branchBinding = branch.binding();
            farBinding = far.binding();
            for (int i = 0; i <= 2; i++) {
                place(new ItemStack(GtieMod.dataCable), x + i, z - 1);
                require(root.bindCable(actor, new Pos(world.provider.dimensionId, x + i, Y, z - 1)), "bypass");
            }
            require(world.setBlockToAir(x + 1, Y, z) && branch.connected(), "only bypass remaining");
            // Two cuts before the graph settles. No single missing cable can explain this split.
            for (int i = 1; i <= 2; i++) {
                require(
                    root.unbindCable(actor, new Pos(world.provider.dimensionId, x + i, Y, z - 1))
                        && world.setBlockToAir(x + i, Y, z - 1),
                    "remove bypass cable");
                place(new ItemStack(GtieMod.dataCable), x + i, z - 1);
            }
        } else if (step == 4 || step == 8 || step == 16) {
            long charge = controller.getStoredEU();
            int chunks = world.getChunkProvider()
                .getLoadedChunkCount();
            String first = (x + 1) + " " + Y + " " + (z - 1), last = (x + 2) + " " + Y + " " + (z - 1);
            if (step != 16) {
                if (step == 4) {
                    terminalPlayer.deniedX = x + 2;
                    terminalPlayer.deniedFace = NORTH;
                }
                clickAt(terminalPlayer, x, z - 1, false, "gtie.tool.link_ok", 0.5F, 0.5F);
                String wire = IChatComponent.Serializer.func_150696_a(terminalPlayer.message);
                require(
                    wire.contains("gtie.tool.can_bind") && wire.contains("gtie.tool.reconnect_pair") == (step == 8)
                        && wire.contains(last) == (step == 8),
                    "only reveal second cable with an authorized far join");
                terminalPlayer.deniedX = null;
                terminalPlayer.deniedFace = null;
                if (step == 8)
                    System.out.println("GTIE PASS: upstream cable shows two-step repair only across accessible joins");
            }
            if (step == 4) owner.deniedFace = NORTH;
            click(
                owner,
                x + 2,
                false,
                step == 4 ? "gtie.tool.link_split" : step == 8 ? "gtie.tool.repair_pair" : "gtie.tool.repair_one");
            owner.deniedFace = null;
            // NORTH also protects the reciprocal terminal face south of this cable.
            if (step == 4) checkCableMessage(x + 2, null, null, EAST);
            else checkCableMessage(x + 2, null, null, SOUTH, EAST);
            Object[] expected = step == 4 ? new Object[0]
                : step == 8 ? new Object[] { first, last } : new Object[] { last };
            require(
                java.util.Arrays.equals(owner.args, expected) && !far.connected()
                    && !branch.connected()
                    && controller.getStoredEU() == charge
                    && world.getChunkProvider()
                        .getLoadedChunkCount() == chunks,
                "private read-only repair order on the isolated cable");
            expect(State.DISCONNECTED);
        } else if (step == 12 || step == 24) {
            clickAt(owner, x + step / 12, z - 1, false, "gtie.tool.bound", 0.5F, 0.5F);
        } else if (step == 20) {
            terminalPlayer.deniedFace = NORTH;
            for (Tester player : new Tester[] { owner, terminalPlayer }) {
                clickAt(player, x + 1, z - 1, false, "gtie.tool.link_ok", 0.5F, 0.5F);
                String json = IChatComponent.Serializer.func_150696_a(player.message);
                require(
                    json.contains("gtie.tool.can_bind") && json.contains("gtie.tool.reconnect") == (player == owner),
                    "repair marker requires access to the far join");
            }
            terminalPlayer.deniedFace = null;
        } else if (step == 32) {
            owner.repairPair = null;
            click(owner, x + 2, false, "gtie.tool.repair_pair");
            require(
                owner.repairPair != null && !far.connected() && root.freeSlots(actor).cables == 254,
                "offer from isolated junction");
        } else if (step == 36) {
            click(owner, x + 2, true, "gtie.tool.pair_restored");
            require(far.connected() && snapshot().reading == null, "junction waits for poll");
        } else if (step == 28 || step == 40 || step == 100) {
            expect(State.IDLE);
            IndustrialNetwork.FreeSlots free = root.freeSlots(actor);
            require(
                far.connected() && far.binding() == farBinding
                    && farId.equals(far.nodeId())
                    && branch.binding() == branchBinding
                    && TerminalSession.open(owner, branch) != null
                    && sensorId.equals(cover().nodeId())
                    && free.cables == 252
                    && free.sensors == 31
                    && free.terminals == 3,
                "same cable, terminal and sensor after bypass repair");
            if (step == 28 || step == 40) {
                if (step == 40) System.out
                    .println("GTIE PASS: two cables restored from bound junction, original terminal and sensor");
                for (int i = 1; i <= 2; i++) require(
                    root.unbindCable(actor, new Pos(world.provider.dimensionId, x + i, Y, z - 1)),
                    "reopen both joins");
                return;
            }
            place(new ItemStack(GtieMod.dataCable), x + 1);
            near = DataCableTile.loadedAt(world, x + 1, Y, z);
            require(
                root.bindCable(actor, near.node().pos) && world.setBlockToAir(x + 2, Y, z + 1),
                "restore direct path");
            for (int i = 2; i >= 0; i--) require(world.setBlockToAir(x + i, Y, z - 1), "clear bypass");
            require(
                far.connected() && root.freeSlots(actor).cables == 254 && root.freeSlots(actor).terminals == 4,
                "original path restored");
            System.out.println(
                "GTIE PASS: isolated cable branch, two replacements then one, protected join hidden, fresh IDLE");
        }
    }

    private void probeCable(int target, ForgeDirection toward, ForgeDirection... faces) {
        probeWithExtension(target, toward, null, faces);
    }

    private void probeWithExtension(int target, ForgeDirection toward, ForgeDirection extension,
        ForgeDirection... faces) {
        long charge = controller.getStoredEU();
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        Snapshot sample = target == x + 2 ? snapshot() : null;
        click(owner, target, false, "gtie.tool.link_ok");
        checkCableMessage(target, toward, extension, faces);
        require(
            controller.getStoredEU() == charge && world.getChunkProvider()
                .getLoadedChunkCount() == chunks && (sample == null || sample.reading == null || sample == snapshot()),
            "probe changed EU, chunks or sample");
    }

    private void checkCableMessage(int target, ForgeDirection toward, ForgeDirection extension,
        ForgeDirection... faces) {
        IChatComponent wire = IChatComponent.Serializer
            .func_150699_a(IChatComponent.Serializer.func_150696_a(owner.message));
        java.util.List<IChatComponent> parts = wire.getSiblings();
        int size = Math.max(1, faces.length) + (toward == null ? 0 : 1);
        require(parts.size() == 2 * size + (extension == null ? 0 : 2), "unexpected cable details " + parts);
        if (extension != null) {
            ChatComponentTranslation label = (ChatComponentTranslation) parts.get(2 * size + 1);
            require(
                "gtie.tool.can_bind".equals(label.getKey()) && label.getSiblings()
                    .isEmpty(),
                "one extension");
            checkNeighbor((ChatComponentTranslation) label.getFormatArgs()[0], "cable", extension);
        }
        for (int i = 0; i < size; i++) {
            ChatComponentTranslation part = (ChatComponentTranslation) parts.get(2 * i + 1);
            if (faces.length == 0) {
                require("gtie.tool.cable_none".equals(part.getKey()), "no visible cable connections");
                return;
            }
            boolean route = i == faces.length;
            if (i == 0 || route) {
                require(
                    (route ? "gtie.tool.cable_toward" : "gtie.tool.cable_faces").equals(part.getKey()),
                    "cable detail label");
                part = (ChatComponentTranslation) part.getFormatArgs()[0];
            }
            ForgeDirection face = route ? toward : faces[i];
            if (!route) {
                // Only the near cable touches the MK I. The far junction has a machine east and a terminal south.
                String expected = face == EAST ? "sensor"
                    : face == SOUTH ? "terminal" : target == x + 1 && face == WEST ? "controller" : "cable";
                checkNeighbor(part, expected, face);
            } else
                require(("gtie.tool.face." + face.ordinal()).equals(part.getKey()), "route " + face + " in " + parts);
        }
    }

    private static void checkNeighbor(ChatComponentTranslation part, String kind, ForgeDirection side) {
        require(
            ("gtie.tool.neighbor." + kind).equals(part.getKey()) && part.getFormatArgs().length == 1,
            "expected " + kind + " on " + side);
        ChatComponentTranslation direction = (ChatComponentTranslation) part.getFormatArgs()[0];
        require(("gtie.tool.face." + side.ordinal()).equals(direction.getKey()), "expected " + side);
    }

    private void checkDeficit() {
        chargeProbeTick = snapshot().tick;
        for (Object part : owner.message.getSiblings()) {
            if (!(part instanceof ChatComponentTranslation)) continue;
            ChatComponentTranslation line = (ChatComponentTranslation) part;
            if ("gtie.terminal.help.precharge".equals(line.getKey())
                && java.util.Arrays.equals(line.getFormatArgs(), new Object[] { 128L, 1024 })) return;
        }
        throw new AssertionError("Missing machine charge threshold");
    }

    private void checkSensorStatus(String state) {
        Snapshot before = snapshot();
        long stored = controller.getStoredEU(), machineEU = machine().getStoredEU();
        click(owner, x + 3, false, "gtie.tool.sensor_reading");
        require(
            before.reading != null && owner.args.length == 3
                && Long.valueOf(before.reading.storedEU)
                    .equals(owner.args[1])
                && Long.valueOf(before.reading.capacityEU)
                    .equals(owner.args[2])
                && owner.args[0] instanceof ChatComponentTranslation
                && ("gtie.terminal." + state).equals(((ChatComponentTranslation) owner.args[0]).getKey()),
            "bound sensor status " + state);
        require(
            sensorId.equals(cover().nodeId()) && before == snapshot()
                && stored == controller.getStoredEU()
                && machineEU == machine().getStoredEU(),
            "inspection changed the sensor or refreshed its reading");
    }

    private void click(Tester player, int target, boolean sneak, String expected) {
        click(player, target, sneak, expected, target == x + 3 ? 0.125F : 0.5F, 0.5F);
    }

    private void click(Tester player, int target, boolean sneak, String expected, float hitX, float hitZ) {
        clickAt(player, target, z, sneak, expected, hitX, hitZ);
    }

    private void clickAt(Tester player, int target, int targetZ, boolean sneak, String expected, float hitX,
        float hitZ) {
        clickAtHeight(player, target, Y, targetZ, sneak, expected, hitX, hitZ);
    }

    private void clickAtHeight(Tester player, int target, int height, int targetZ, boolean sneak, String expected,
        float hitX, float hitZ) {
        player.last = null;
        player.setSneaking(sneak);
        ItemStack held = player.getHeldItem();
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, held, target, height, targetZ, 1, hitX, 1, hitZ);
        require(
            handled && java.util.Objects.equals(expected, player.last),
            "tick " + ticks + " expected " + expected + " got " + player.last);
        if (target == x + 3 && expected != null && !expected.equals("gtie.tool.sensor_reading")) {
            require(
                !IChatComponent.Serializer.func_150696_a(player.message)
                    .contains("gtie.tool.sensor_reading"),
                "invalid or private sample in chat");
        }
        // NetHandlerPlayServer replaces the held stack with a copy after each right click.
        player.inventory.mainInventory[player.inventory.currentItem] = held.copy();
    }

    private void placeController() {
        place(GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1), x);
    }

    private void place(ItemStack stack, int target) {
        place(stack, target, z);
    }

    private void place(ItemStack stack, int target, int z) {
        require(world.blockExists(target, Y, z), "fixture chunk missing");
        require(world.isAirBlock(target, Y, z), "fixture position occupied");
        require(
            ((ItemBlock) stack.getItem()).placeBlockAt(stack, owner, world, target, Y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "placement");
    }

    private static void require(boolean ok, String test) {
        if (!ok) throw new AssertionError("GTIE tool smoke: " + test);
    }

    static final class Tester extends FakePlayer {

        private String last;
        private Object repair, replacement;
        private Object[] repairPair;
        private ForgeDirection deniedFace;
        private Integer deniedX;
        private Pos protectedBlock;
        private IChatComponent message;
        private int closeHints;
        private Object[] args;
        private Object[] meterFlow, meterStorage, meterPath;
        int meterReports;
        private Object[] controllerFlow, meterSplit;

        boolean matchesSplit(long near, long far) {
            return java.util.Arrays.equals(meterSplit, new Object[] { near, far });
        }

        boolean matchesController(long spent, int shortTicks) {
            return java.util.Arrays.equals(controllerFlow, new Object[] { 1, spent, shortTicks });
        }

        boolean matchesPath(long overhead, long source, long load) {
            return java.util.Arrays.equals(meterPath, new Object[] { overhead, source, load });
        }

        boolean matchesMeter(long generated, long used, long deficit, long battery, long reserve, long loss) {
            return java.util.Arrays.equals(meterFlow, new Object[] { generated, used, loss })
                && java.util.Arrays.equals(meterStorage, new Object[] { battery, reserve })
                && java.util.Arrays.equals(args, new Object[] { deficit });
        }

        String lastMessage() {
            return last;
        }

        Tester(WorldServer world, String name) {
            this(world, new GameProfile(UUID.randomUUID(), name));
        }

        Tester(WorldServer world, GameProfile profile) {
            super(world, profile);
            inventory.mainInventory[inventory.currentItem] = new ItemStack(GtieMod.configurationTool);
        }

        @Override
        public boolean canPlayerEdit(int x, int y, int z, int side, ItemStack stack) {
            if (protectedBlock != null && protectedBlock.equals(new Pos(dimension, x, y, z))) return false;
            if (deniedFace != null && side == deniedFace.ordinal() && (deniedX == null || x == deniedX)) return false;
            return super.canPlayerEdit(x, y, z, side, stack);
        }

        @Override
        public void addChatComponentMessage(IChatComponent message) {
            this.message = message;
            if (message instanceof ChatComponentTranslation) {
                last = ((ChatComponentTranslation) message).getKey();
                if (last.startsWith("gtie.terminal.closed_")) closeHints++;
                args = ((ChatComponentTranslation) message).getFormatArgs();
                if (last.equals("gtie.meter.controller")) controllerFlow = args;
                if (last.equals("gtie.meter.split")) meterSplit = args;
                if (last.equals("gtie.meter.path")) meterPath = args;
                if (last.equals("gtie.meter.storage")) meterStorage = args;
                if (last.equals("gtie.meter.flow")) {
                    meterFlow = args;
                    meterReports++;
                }
                if (last.equals("gtie.tool.repair_device")) repair = args[0];
                if (last.equals("gtie.tool.restore_pair")) repairPair = args;
                if (last.equals("gtie.tool.replace_from_device")) replacement = args[0];
            }
        }
    }
}
