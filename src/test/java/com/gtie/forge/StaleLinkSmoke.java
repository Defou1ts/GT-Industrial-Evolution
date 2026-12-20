package com.gtie.forge;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.MinecraftException;
import net.minecraft.world.WorldServer;
import net.minecraft.world.storage.MapStorage;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.GregTechAPI;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Preserve the real placed blocks but simulate a registry one replacement behind the chunks. */
final class StaleLinkSmoke {

    private final WorldServer world;
    private final IndustrialNetwork network;
    private BaseMetaTileEntity controller;
    private IndustrialNetwork saved;
    private UUID replacementId;
    private int replacementTicks;
    private final FakePlayer player;
    private final NetworkTile cable, terminal;
    private final Node oldCable, oldTerminal, oldSensor, sensor, neighbor;
    private Node savedAsCable, savedAsTerminal, cableCover, terminalCover;
    private Node missing, remote, other, north, formerCable, down;
    private List<Node> reservedSlots;
    private BaseMetaTileEntity bareHost;
    private final CoverSmoke cover;
    private final GtTelemetryAdapter adapter;
    private ChatComponentTranslation message;
    private boolean denyNorth;
    private int ticks;

    StaleLinkSmoke(WorldServer world, BaseMetaTileEntity controller, IndustrialNetwork network, CoverSmoke cover)
        throws IOException {
        this.world = world;
        this.cover = cover;
        this.controller = controller;
        this.network = network;
        player = new FakePlayer(
            world,
            FakePlayerFactory.getMinecraft(world)
                .getGameProfile()) {

            @Override
            public boolean canPlayerEdit(int x, int y, int z, int side, ItemStack stack) {
                return !(denyNorth && side == ForgeDirection.NORTH.ordinal())
                    && super.canPlayerEdit(x, y, z, side, stack);
            }

            @Override
            public void addChatComponentMessage(IChatComponent text) {
                if (text instanceof ChatComponentTranslation) message = (ChatComponentTranslation) text;
            }
        };
        player.inventory.mainInventory[player.inventory.currentItem] = new ItemStack(GtieMod.configurationTool);
        Pos p = network.controllerPosition();
        player.setPosition(p.x + 0.5, p.y + 1, p.z + 0.5);
        cable = NetworkTile.loadedAt(world, p.x, p.y + 1, p.z, Kind.CABLE);
        terminal = NetworkTile.loadedAt(world, p.x - 1, p.y, p.z, Kind.TERMINAL);
        oldCable = stale(cable);
        oldTerminal = stale(terminal);
        adapter = new GtTelemetryAdapter(world, network.owner());
        sensor = adapter.sensorAt(new Pos(p.dimension, p.x, p.y + 3, p.z), ForgeDirection.DOWN);
        neighbor = cover.installNeighbor();
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        check(neighbor != null && root.unbindSensor(network.owner(), sensor.pos, ForgeDirection.DOWN), "release cover");
        oldSensor = new Node(UUID.randomUUID(), Kind.SENSOR, sensor.pos, sensor.faces);
        network.bind(network.owner(), oldSensor);
        NetworkSavedData saved = saveAndRead();
        check(
            saved.registry()
                .find(network.owner(), oldCable) != null
                && saved.registry()
                    .find(network.owner(), oldTerminal) != null
                && saved.registry()
                    .find(network.owner(), oldSensor) != null,
            "first world save");
    }

    private Node stale(NetworkTile tile) {
        return stale(tile, tile.node().kind);
    }

    private Node stale(NetworkTile tile, Kind previous) {
        check(tile.unbind(network.owner(), network), "release test link");
        Node old = new Node(UUID.randomUUID(), previous, tile.node().pos, tile.node().faces);
        network.bind(network.owner(), old);
        return old;
    }

    boolean tick() throws IOException {
        if (saved != null) return recoverController();
        check(!controller.isActive() && controller.getStoredEU() == 8176, "unexpected debit");
        if (ticks++ % 4 != 0) return false;
        int step = ticks / 4;
        if (step == 0) click(network.controllerPosition(), false, "selected");
        else if (step == 4) {
            click(cable.node().pos, true, "replacement_cancelled");
            check(cable.connected() && network.node(oldTerminal.id) == oldTerminal, "missed terminal confirmation");
        } else if (step <= 6) {
            NetworkTile tile = step <= 2 ? cable : terminal;
            Node old = step <= 2 ? oldCable : oldTerminal;
            boolean confirm = step % 2 == 0;
            click(tile.node().pos, confirm, confirm ? "replaced" : "replace_offline");
            if (confirm) check(
                tile.connected() && network.node(old.id) == null
                    && tile.node()
                        .matches(network.node(tile.nodeId())),
                "new live identity");
            else check(!tile.connected() && network.node(old.id) == old && !network.isLoaded(old.id), "preview");
        } else if (step <= 10) {
            // Target the bottom cover via the lower edge. Its center is hidden by the cable.
            if (step == 8) click(sensor.pos, true, "replacement_cancelled", ForgeDirection.NORTH, 0.5F, 0);
            else click(
                sensor.pos,
                step == 10,
                step == 10 ? "replaced" : "replace_cover",
                ForgeDirection.SOUTH,
                0.125F,
                1);
            check(
                neighbor.matches(adapter.sensorAt(sensor.pos, ForgeDirection.NORTH))
                    && network.node(neighbor.id) == null,
                "unrelated cover");
            if (step < 10)
                check(network.node(oldSensor.id) == oldSensor && network.sensor(sensor.id) == null, "cover preview");
            else {
                check(
                    network.node(oldSensor.id) == null && network.isLoaded(sensor.id)
                        && adapter.verified(network, network.sensor(sensor.id)) == cover.macerator(),
                    "live cover");
                cover.removeNeighbor();
                System.out
                    .println("GTIE PASS: owner recovered DOWN cover, wrong NORTH confirmation preserved both faces");
            }
        } else if (step == 11) {
            check(
                network.boundNodes()
                    .size() == 5 && cable.connected()
                    && terminal.connected(),
                "membership");
            System.out.println("GTIE PASS: owner confirmed stale cable and terminal, five declarations, 8176 EU");
            savedAsCable = stale(terminal, Kind.CABLE);
            savedAsTerminal = stale(cable, Kind.TERMINAL);
            NetworkSavedData snapshot = saveAndRead();
            IndustrialNetwork copy = snapshot.registry()
                .find(network.owner(), savedAsCable);
            check(copy != null && savedAsTerminal.matches(copy.node(savedAsTerminal.id)), "swapped save");
        } else if (step <= 17) recoverChangedBlock(step);
        else if (step <= 31) recoverEmptySite(step);
        else if (step <= 44) recoverBareFace(step);
        else if (step <= 51) recoverMachine(step);
        else if (step <= 58) recoverFormerCovers(step);
        else if (step <= 74) recoverBareMachine(step - 59);
        else if (step <= 81) recoverMovedCover(step - 75);
        else if (step <= 97) recoverFilledSite(step - 82);
        else if (step <= 106) recoverWallCover(step - 98);
        else if (step <= 113) moveFromWall(step - 107);
        else if (step <= 128) moveFromMachine(step - 114);
        else if (step <= 142) recoverBlockedController(step - 129, Kind.CABLE);
        else if (step == 143) checkSeparateController();
        else if (step <= 157) recoverBlockedController(step - 144, Kind.SENSOR);
        else if (step == 158) checkSeparateController();
        else if (step <= 180) moveFromController(step - 159);
        else if (step == 181) checkSeparateController();
        else if (step <= 196) movePastEndpoint(step - 182, Kind.CABLE);
        else if (step <= 211) movePastEndpoint(step - 197, Kind.TERMINAL);
        else if (step <= 226) moveViaCable(step - 212);
        else if (step <= 241) releaseControllerFaces(step - 227);
        else if (step == 242) checkSeparateController();
        else replaceController();
        return false;
    }

    private void recoverChangedBlock(int step) {
        UUID owner = network.owner();
        if (step == 13) click(terminal.node().pos, true, "replacement_cancelled");
        else if (step <= 15) click(cable.node().pos, step == 15, step == 15 ? "replaced" : "replace_with_cable");
        else click(terminal.node().pos, step == 17, step == 17 ? "replaced" : "replace_with_terminal");

        IndustrialNetwork.FreeSlots slots = network.freeSlots(owner);
        check(
            network.boundNodes()
                .size() == 5 && sensor.matches(network.node(sensor.id)),
            "unchanged membership");
        if (step < 15) {
            check(
                network.node(savedAsTerminal.id) == savedAsTerminal && network.node(savedAsCable.id) == savedAsCable
                    && !cable.connected()
                    && !terminal.connected(),
                "preview and missed confirmation");
        } else if (step < 17) {
            check(
                network.node(savedAsTerminal.id) == null && network.node(savedAsCable.id) == savedAsCable
                    && cable.connected()
                    && !terminal.connected()
                    && slots.cables == 253
                    && slots.terminals == 4,
                "terminal slot released for cable");
        } else {
            check(
                network.node(savedAsCable.id) == null && cable.connected()
                    && terminal.connected()
                    && slots.cables == 254
                    && slots.terminals == 3
                    && network.connected(sensor.id),
                "cable slot released for terminal");
            System.out.println("GTIE PASS: offline terminal to cable and cable to terminal, 254/3 free, 8176 EU");
        }
    }

    private void recoverEmptySite(int step) throws IOException {
        UUID owner = network.owner();
        Pos p = network.controllerPosition();
        Pos site = new Pos(p.dimension, p.x, p.y, p.z + 2);
        Pos support = new Pos(p.dimension, site.x, site.y - 1, site.z);
        Pos target = new Pos(p.dimension, p.x, p.y, p.z + 1);
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        if (step == 18) {
            for (Pos pos : new Pos[] { site, support, target }) check(
                world.blockExists(pos.x, pos.y, pos.z) && world.getBlock(pos.x, pos.y, pos.z) == Blocks.air,
                "fixture site");
            check(world.setBlock(support.x, support.y, support.z, Blocks.stone), "solid support");
            ItemStack item = new ItemStack(GtieMod.terminal);
            check(
                ((ItemBlock) item.getItem())
                    .placeBlockAt(item, player, world, target.x, target.y, target.z, 1, 0.5F, 1, 0.5F, 0),
                "place fourth terminal");
            missing = new Node(UUID.randomUUID(), Kind.TERMINAL, site, 63);
            remote = new Node(UUID.randomUUID(), Kind.TERMINAL, new Pos(p.dimension, p.x + 5000, p.y, p.z), 63);
            other = new Node(UUID.randomUUID(), Kind.TERMINAL, new Pos(p.dimension, p.x + 5001, p.y, p.z), 63);
            network.bind(owner, remote);
            network.bind(owner, other);
            network.bind(owner, missing);
            Pos far = remote.pos;
            check(
                !world.blockExists(far.x, far.y, far.z) && !root.releaseMissing(owner, Face.DOWN, remote, null)
                    && !world.blockExists(far.x, far.y, far.z)
                    && !root.releaseMissing(UUID.randomUUID(), Face.DOWN, missing, null),
                "foreign and unloaded sites protected");
            check(
                saveAndRead().registry()
                    .find(owner, missing) != null,
                "saved empty site");
        } else if (step == 19) click(target, false, "missing_at_limit");
        else if (step == 20 || step == 22 || step == 24) click(support, false, "release_missing_terminal");
        else if (step == 21) click(terminal.node().pos, true, "release_cancelled");
        else if (step == 23) {
            check(world.setBlock(site.x, site.y, site.z, Blocks.stone), "occupy site");
            click(support, true, "release_cancelled");
            check(world.setBlockToAir(site.x, site.y, site.z), "vacate site");
        } else if (step == 25) {
            click(support, true, "released_missing");
            check(
                network.freeSlots(owner).terminals == 1 && saveAndRead().registry()
                    .find(owner, missing) == null,
                "exactly one slot freed on disk");
        } else if (step == 26) {
            click(target, false, "terminal_bound");
        } else if (step == 27) {
            NetworkTile placed = NetworkTile.loadedAt(world, target.x, target.y, target.z, Kind.TERMINAL);
            check(
                placed != null && placed.connected()
                    && network.freeSlots(owner).terminals == 0
                    && network.node(remote.id) == remote
                    && network.node(other.id) == other,
                "fourth terminal rebound");
            check(world.setBlockToAir(target.x, target.y, target.z), "remove test terminal");
            network.unbind(owner, remote.id);
            network.unbind(owner, other.id);
            missing = new Node(UUID.randomUUID(), Kind.CABLE, site, 63);
            network.bind(owner, missing);
        } else if (step == 28) click(support, false, "release_missing_cable");
        else if (step == 29) {
            click(support, true, "released_missing");
            check(network.node(missing.id) == null && network.freeSlots(owner).cables == 254, "cable released");
            missing = new Node(UUID.randomUUID(), Kind.SENSOR, site, Face.DOWN.mask());
            north = new Node(UUID.randomUUID(), Kind.SENSOR, site, Face.NORTH.mask());
            network.bind(owner, missing);
            network.bind(owner, north);
        } else if (step == 30) click(support, false, "release_missing_cover");
        else {
            click(support, true, "released_missing");
            check(network.node(missing.id) == null && network.node(north.id) == north, "only DOWN removed");
            network.unbind(owner, north.id);
            check(
                world.setBlockToAir(support.x, support.y, support.z) && network.boundNodes()
                    .size() == 5,
                "cleanup");
            System.out.println("GTIE PASS: missing links, terminal slots 0/1/0, cable and DOWN only, 8176 EU");
        }
        if (step > 18 && step < 25) check(
            network.freeSlots(owner).terminals == 0 && network.node(missing.id) == missing && terminal.connected(),
            "no release before confirmation");
    }

    private void recoverBareFace(int step) throws IOException {
        UUID owner = network.owner();
        BaseMetaTileEntity host = cover.macerator();
        Pos pos = sensor.pos;
        if (step == 32) {
            // The chunk saved NORTH's removal but the registry still lists the original cover.
            Node upper = new Node(UUID.randomUUID(), Kind.SENSOR, pos, Face.UP.mask());
            network.bind(owner, upper);
            List<Node> reserved = SlotRecoverySmoke.fillEndpoints(network);
            check(network.freeSlots(owner).sensors == 0 && network.topologyReady(), "full sensor network");
            north = cover.installNeighbor();
            click(pos, false, "bare_face_at_limit", ForgeDirection.NORTH, 0.5F, 0);
            check(network.node(upper.id) == upper && network.sensor(north.id) == null, "read-only vacancy hint");
            cover.removeNeighbor();
            for (Node slot : reserved) network.unbind(owner, slot.id);
            network.unbind(owner, upper.id);
            network.bind(owner, north);
            check(
                !host.hasCoverAtSide(ForgeDirection.NORTH) && saveAndRead().registry()
                    .find(owner, north) != null,
                "saved stale NORTH on intact macerator");
        } else if (step % 2 == 1) {
            click(pos, false, "release_missing_cover", ForgeDirection.UP, 1, 0.125F);
        } else if (step == 34) {
            click(pos, true, "release_cancelled", ForgeDirection.SOUTH, 0.125F, 1);
        } else {
            if (step == 36) denyNorth = true;
            if (step == 38) host.setOwnerUuid(UUID.randomUUID());
            if (step == 40) check(cover.installNeighbor() != null, "cover replaced after preview");
            if (step == 42) {
                network.unbind(owner, north.id);
                north = new Node(north.id, Kind.SENSOR, pos, north.faces);
                network.bind(owner, north);
            }
            click(pos, true, step == 44 ? "released_missing" : "release_cancelled", ForgeDirection.UP, 1, 0.125F);
            denyNorth = false;
            if (step == 38) host.setOwnerUuid(owner);
            if (step == 40) cover.removeNeighbor();
        }
        check(
            adapter.verified(network, network.sensor(sensor.id)) == host && cable.connected() && terminal.connected(),
            "live DOWN and other links preserved");
        if (step < 44)
            check(network.node(north.id) == north && network.freeSlots(owner).sensors == 30, "NORTH retained");
        else {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(owner, sensor);
            check(
                network.freeSlots(owner).sensors == 31 && network.node(north.id) == null
                    && copy != null
                    && copy.node(north.id) == null
                    && copy.boundNodes()
                        .size() == 5,
                "only bare NORTH released on disk");
            System.out.println("GTIE PASS: bare NORTH released, live DOWN retained, 30 to 31 free sensors, 8176 EU");
        }
    }

    private void recoverMachine(int step) throws IOException {
        UUID owner = network.owner();
        Pos pos = sensor.pos;
        if (step == 45) {
            MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
            check(root.unbindSensor(owner, pos, ForgeDirection.DOWN), "clear the test binding");
            formerCable = new Node(UUID.randomUUID(), Kind.CABLE, pos, 63);
            network.bind(owner, formerCable);
            north = cover.installNeighbor();
            check(
                north != null && saveAndRead().registry()
                    .find(owner, formerCable) != null,
                "older registry still reserves the macerator as a cable");
        } else if (step == 47) {
            click(pos, true, "replacement_cancelled", ForgeDirection.NORTH, 0.5F, 0);
        } else {
            denyNorth = step == 49;
            boolean confirm = step % 2 == 1;
            click(
                pos,
                confirm,
                confirm ? (step == 51 ? "replaced" : "replacement_cancelled") : "replace_cable_with_cover",
                ForgeDirection.SOUTH,
                0.125F,
                1);
            denyNorth = false;
        }
        check(
            north.matches(adapter.sensorAt(pos, ForgeDirection.NORTH)) && network.sensor(north.id) == null
                && terminal.connected()
                && cable.connected()
                && controller.getStoredEU() == 8176,
            "adjacent links and EU");
        IndustrialNetwork.FreeSlots slots = network.freeSlots(owner);
        if (step < 51) {
            check(
                network.node(formerCable.id) == formerCable && network.sensor(sensor.id) == null
                    && slots.cables == 253
                    && slots.sensors == 32,
                "unconfirmed cable reservation");
        } else {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(owner, sensor);
            check(
                copy != null && copy.node(formerCable.id) == null
                    && copy.boundNodes()
                        .size() == 5
                    && slots.cables == 254
                    && slots.sensors == 31
                    && network.connected(sensor.id)
                    && adapter.verified(network, network.sensor(sensor.id)) == cover.macerator(),
                "saved macerator link");
            cover.removeNeighbor();
            System.out.println("GTIE PASS: offline cable to macerator DOWN, NORTH preserved, 254/31 free, 8176 EU");
        }
    }

    private void recoverFormerCovers(int step) throws IOException {
        UUID owner = network.owner();
        if (step == 52) {
            check(cable.unbind(owner, network) && terminal.unbind(owner, network), "clear test bindings");
            cableCover = new Node(UUID.randomUUID(), Kind.SENSOR, cable.node().pos, Face.NORTH.mask());
            terminalCover = new Node(UUID.randomUUID(), Kind.SENSOR, terminal.node().pos, Face.EAST.mask());
            network.bind(owner, cableCover);
            network.bind(owner, terminalCover);
            IndustrialNetwork copy = saveAndRead().registry()
                .find(owner, cableCover);
            check(copy != null && terminalCover.matches(copy.node(terminalCover.id)), "saved former covers");
        } else if (step % 2 == 1) {
            boolean wire = step < 57;
            click(
                wire ? cable.node().pos : terminal.node().pos,
                false,
                wire ? "replace_cover_with_cable" : "replace_cover_with_terminal");
            Face face = wire ? Face.NORTH : Face.EAST;
            check(
                ("gtie.tool.face." + face.ordinal())
                    .equals(((ChatComponentTranslation) message.getFormatArgs()[0]).getKey()),
                "retired face named");
        } else {
            denyNorth = step == 54;
            click(
                step == 58 ? terminal.node().pos : cable.node().pos,
                true,
                denyNorth ? "replacement_cancelled" : "replaced");
            denyNorth = false;
        }
        IndustrialNetwork.FreeSlots slots = network.freeSlots(owner);
        check(
            slots.sensors == (step < 56 ? 29 : step < 58 ? 30 : 31) && slots.cables == (step < 56 ? 255 : 254)
                && slots.terminals == (step < 58 ? 4 : 3)
                && network.node(cableCover.id) == (step < 56 ? cableCover : null)
                && network.node(terminalCover.id) == (step < 58 ? terminalCover : null)
                && network.node(sensor.id) != null
                && controller.getStoredEU() == 8176,
            "only confirmed slots change");
        if (step == 58) {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(owner, sensor);
            check(
                copy != null && copy.boundNodes()
                    .size() == 5
                    && cable.node()
                        .matches(copy.node(cable.node().id))
                    && terminal.node()
                        .matches(copy.node(terminal.node().id))
                    && copy.node(cableCover.id) == null
                    && copy.node(terminalCover.id) == null,
                "recovered block bindings on disk");
            System.out.println("GTIE PASS: former NORTH to cable and EAST to terminal, 29/30/31 free sensors, 8176 EU");
        }
    }

    private void placeBareMachine(Pos site) {
        ItemStack machine = ItemList.Machine_MV_Macerator.get(1L);
        check(
            world.isAirBlock(site.x, site.y, site.z) && ((ItemBlock) machine.getItem())
                .placeBlockAt(machine, player, world, site.x, site.y, site.z, 1, 0.5F, 1, 0.5F, 0),
            "bare machine");
        bareHost = (BaseMetaTileEntity) world.getTileEntity(site.x, site.y, site.z);
        check(bareHost.setStoredEU(128), "test machine balance");
    }

    private void recoverBareMachine(int step) throws IOException {
        UUID owner = network.owner();
        Pos p = network.controllerPosition();
        Pos site = new Pos(p.dimension, p.x, p.y, p.z + 2);
        Pos target = new Pos(p.dimension, p.x, p.y, p.z + 1);
        if (step == 0) {
            placeBareMachine(site);
            ItemStack item = new ItemStack(GtieMod.terminal);
            check(
                world.isAirBlock(target.x, target.y, target.z) && ((ItemBlock) item.getItem())
                    .placeBlockAt(item, player, world, target.x, target.y, target.z, 1, 0.5F, 1, 0.5F, 0),
                "new terminal");
            missing = new Node(UUID.randomUUID(), Kind.TERMINAL, site, 63);
            network.bind(owner, remote);
            network.bind(owner, other);
            network.bind(owner, missing);
            check(
                saveAndRead().registry()
                    .find(owner, missing) != null,
                "saved terminal under bare machine");
        } else if (step == 1) click(target, false, "machine_at_limit");
        else if (step <= 11) {
            if (step == 3) {
                check(world.setBlockToAir(site.x, site.y, site.z), "remove preview host");
                placeBareMachine(site);
            }
            denyNorth = step == 5;
            if (step == 7) bareHost.setOwnerUuid(UUID.randomUUID());
            if (step == 9) {
                ItemStack coverItem = new ItemStack(GtieMod.monitoringCover);
                CoverRegistry.getCoverPlacer(coverItem)
                    .placeCover(player, coverItem, bareHost, ForgeDirection.WEST);
            }
            boolean confirm = step % 2 == 1;
            click(
                site,
                confirm,
                confirm ? (step == 11 ? "released_missing" : "release_cancelled") : "release_missing_terminal");
            denyNorth = false;
            if (step == 7) bareHost.setOwnerUuid(owner);
            if (step == 9) check(bareHost.detachCover(ForgeDirection.WEST) != null, "intervening cover preserved");
        } else if (step == 12) click(target, false, "terminal_bound");
        else if (step == 13) {
            NetworkTile placed = NetworkTile.loadedAt(world, target.x, target.y, target.z, Kind.TERMINAL);
            check(
                placed != null && placed.connected()
                    && saveAndRead().registry()
                        .find(owner, missing) == null,
                "terminal slot reused");
            check(world.setBlockToAir(target.x, target.y, target.z), "clear new terminal");
            network.unbind(owner, remote.id);
            network.unbind(owner, other.id);
            missing = new Node(UUID.randomUUID(), Kind.CABLE, site, 63);
            network.bind(owner, missing);
        } else click(site, step == 15, step == 15 ? "released_missing" : "release_missing_cable");
        check(
            bareHost == GtTelemetryAdapter.ownedMachine(world, site, owner) && bareHost.getStoredEU() == 128
                && cable.connected()
                && terminal.connected()
                && network.connected(sensor.id),
            "machine and active links");
        if (step <= 12) check(
            network.freeSlots(owner).terminals == (step == 11 ? 1 : 0)
                && network.node(missing.id) == (step < 11 ? missing : null)
                && network.node(other.id) == other
                && network.node(remote.id) == remote,
            "only confirmed terminal slot");
        if (step == 15) {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(owner, sensor);
            check(
                copy != null && copy.node(missing.id) == null
                    && copy.boundNodes()
                        .size() == 5
                    && network.freeSlots(owner).cables == 254,
                "saved cable release");
            System.out
                .println("GTIE PASS: bare machine retained 128 EU, terminal slots 0/1/0, cable released, five links");
        }
    }

    private void recoverMovedCover(int step) throws IOException {
        UUID owner = network.owner();
        Pos pos = sensor.pos;
        Pos old = new Pos(pos.dimension, pos.x + 2, pos.y, pos.z);
        if (step == 0) {
            // GT carries the same cover ID in the wrenched machine. Only the registry predates the move.
            check(
                world.isAirBlock(old.x, old.y, old.z) && adapter.unbindSensor(network, pos, ForgeDirection.DOWN),
                "disconnect before simulated move");
            missing = new Node(sensor.id, Kind.SENSOR, old, sensor.faces);
            network.bind(owner, missing);
            check(
                saveAndRead().registry()
                    .find(owner, missing) != null,
                "saved cover at old coordinates");
        } else {
            if (step == 2) check(world.setBlock(old.x, old.y, old.z, Blocks.stone), "old position occupied");
            denyNorth = step == 4;
            boolean confirm = step % 2 == 0;
            click(
                pos,
                confirm,
                confirm ? (step == 6 ? "replaced" : "replacement_cancelled") : "move_cover",
                ForgeDirection.SOUTH,
                0.125F,
                1);
            denyNorth = false;
            if (step == 2) check(world.setBlockToAir(old.x, old.y, old.z), "vacate former host site");
        }
        check(
            sensor.matches(adapter.sensorAt(pos, ForgeDirection.DOWN)) && network.freeSlots(owner).sensors == 31
                && terminal.connected()
                && cable.connected()
                && network.boundNodes()
                    .size() == 5,
            "same cover and slot");
        if (step < 6) {
            check(network.sensor(sensor.id) == missing && !network.isLoaded(sensor.id), "no premature move");
        } else {
            NetworkSavedData data = saveAndRead();
            check(
                adapter.verified(network, network.sensor(sensor.id)) == cover.macerator()
                    && network.connected(sensor.id)
                    && data.registry()
                        .find(owner, missing) == null
                    && data.registry()
                        .find(owner, sensor) != null,
                "confirmed move on disk");
            System.out.println("GTIE PASS: moved macerator, same DOWN UUID, 31 free sensors, 8176 EU");
        }
    }

    private void recoverFilledSite(int step) throws IOException {
        UUID actor = network.owner();
        Pos p = network.controllerPosition();
        // Reuse the cleared terminal site. The neighboring machine remains in the world.
        Pos site = new Pos(p.dimension, p.x, p.y, p.z + 1);
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        if (step == 0 || step == 14) {
            if (step == 0) check(
                world.isAirBlock(site.x, site.y, site.z) && world.setBlock(site.x, site.y, site.z, Blocks.stone),
                "wall at removed cable");
            missing = new Node(UUID.randomUUID(), step == 0 ? Kind.CABLE : Kind.TERMINAL, site, 63);
            network.bind(actor, missing);
            check(
                saveAndRead().registry()
                    .find(actor, missing) != null
                    && root.filledSite(UUID.randomUUID(), site, Face.UP, Blocks.stone, 0) == null,
                "saved offline slot, owner only");
        }
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step % 2 == 0) {
            click(site, false, step == 14 ? "wall_terminal" : "wall_cable");
        } else {
            if (step == 1) check(world.setBlock(site.x, site.y, site.z, Blocks.wool), "change wall block");
            if (step == 3) check(world.setBlockMetadataWithNotify(site.x, site.y, site.z, 4, 3), "recolor wall");
            if (step == 5) check(world.setBlock(site.x, site.y, site.z, Blocks.chest), "occupied by tile");
            if (step == 7) denyNorth = true;
            if (step == 11) {
                network.unbind(actor, missing.id);
                missing = new Node(missing.id, missing.kind, site, 63);
                network.bind(actor, missing);
            }
            if (step == 9) click(site, true, "release_cancelled", ForgeDirection.SOUTH, 0.5F, 1);
            else click(site, true, step < 13 ? "release_cancelled" : "released_missing");
            denyNorth = false;
            if (step == 5) {
                check(world.getTileEntity(site.x, site.y, site.z) != null, "chest preserved");
                check(world.setBlock(site.x, site.y, site.z, Blocks.stone), "restore wall");
            }
        }
        boolean released = step == 13 || step == 15;
        check(
            network.node(missing.id) == (released ? null : missing)
                && network.freeSlots(actor).cables == (step < 13 ? 253 : 254)
                && network.freeSlots(actor).terminals == (step == 14 ? 2 : 3)
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && cable.connected()
                && terminal.connected()
                && !bareHost.isDead()
                && bareHost.getStoredEU() == 128
                && controller.getStoredEU() == 8176,
            "wall release " + step);
        if (released) check(
            world.getBlock(site.x, site.y, site.z) == Blocks.stone && saveAndRead().registry()
                .find(actor, missing) == null,
            "only offline slot released on disk");
        if (step == 15) {
            System.out.println(
                "GTIE PASS: solid wall retained, cable and terminal slots freed, changed block, metadata, chest, denial, face and recreated slot cancelled");
        }
    }

    private void recoverWallCover(int step) throws IOException {
        UUID actor = network.owner();
        Pos p = network.controllerPosition();
        Pos site = new Pos(p.dimension, p.x, p.y, p.z + 1);
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step == 0) {
            north = new Node(UUID.randomUUID(), Kind.SENSOR, site, Face.NORTH.mask());
            other = new Node(UUID.randomUUID(), Kind.SENSOR, site, Face.SOUTH.mask());
            network.bind(actor, north);
            network.bind(actor, other);
            reservedSlots = SlotRecoverySmoke.fillEndpoints(network);
            check(network.topologyReady() && cover.installNeighbor() != null, "full network with unbound cover");
            click(sensor.pos, false, "wall_cover_at_limit", ForgeDirection.NORTH, 0.5F, 0);
            cover.removeNeighbor();
            MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
            check(
                root.filledSite(UUID.randomUUID(), site, Face.NORTH, Blocks.stone, 0) == null
                    && root.filledSite(actor, site, Face.UP, Blocks.stone, 0) == null,
                "private wall faces");
        } else if (step % 2 == 1) {
            click(site, false, "wall_cover", ForgeDirection.UP, 1, 0.125F);
            check(
                ("gtie.tool.face." + Face.NORTH.ordinal())
                    .equals(((ChatComponentTranslation) message.getFormatArgs()[1]).getKey()),
                "NORTH preview");
        } else {
            if (step == 6) {
                network.unbind(actor, north.id);
                north = new Node(north.id, Kind.SENSOR, site, north.faces);
                network.bind(actor, north);
            }
            denyNorth = step == 4;
            // Same top face, different edge. SOUTH has its own reservation.
            click(
                site,
                true,
                step == 8 ? "released_missing" : "release_cancelled",
                ForgeDirection.UP,
                1,
                step == 2 ? 0.875F : 0.125F);
            denyNorth = false;
        }
        check(
            network.node(north.id) == (step == 8 ? null : north) && network.node(other.id) == other
                && network.freeSlots(actor).sensors == (step == 8 ? 1 : 0)
                && world.getBlock(site.x, site.y, site.z) == Blocks.stone
                && world.getChunkProvider()
                    .getLoadedChunkCount() == chunks
                && cable.connected()
                && terminal.connected()
                && network.connected(sensor.id)
                && controller.getStoredEU() == 8176
                && bareHost.getStoredEU() == 128,
            "wall cover " + step);
        if (step == 0 || step == 8) {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(actor, other);
            check(
                copy != null && (step == 0 ? north.matches(copy.node(north.id)) : copy.node(north.id) == null),
                "only NORTH changes on disk");
        }
        if (step == 8) {
            for (Node slot : reservedSlots) network.unbind(actor, slot.id);
            network.unbind(actor, other.id);
            check(world.setBlockToAir(site.x, site.y, site.z), "fixture wall cleanup");
            System.out.println(
                "GTIE PASS: full wall, NORTH freed, SOUTH retained, wrong edge, denial and reused UUID cancelled");
        }
    }

    private void moveFromWall(int step) throws IOException {
        UUID actor = network.owner();
        Pos p = network.controllerPosition();
        Pos site = new Pos(p.dimension, p.x, p.y, p.z + 1);
        int chunks = world.getChunkProvider()
            .getLoadedChunkCount();
        if (step == 0) {
            check(
                world.isAirBlock(site.x, site.y, site.z) && world.setBlock(site.x, site.y, site.z, Blocks.stone)
                    && adapter.unbindSensor(network, sensor.pos, ForgeDirection.DOWN),
                "move from filled site");
            missing = new Node(sensor.id, Kind.SENSOR, site, sensor.faces);
            network.bind(actor, missing);
            reservedSlots = SlotRecoverySmoke.fillEndpoints(network);
            check(
                saveAndRead().registry()
                    .find(actor, missing) != null,
                "saved former face at capacity");
        } else {
            if (step == 2) check(world.setBlockToAir(site.x, site.y, site.z), "remove wall after preview");
            if (step == 3) check(world.setBlock(site.x, site.y, site.z, Blocks.wool), "new wall");
            if (step == 4) check(world.setBlockMetadataWithNotify(site.x, site.y, site.z, 4, 3), "change wall");
            boolean confirm = step % 2 == 0;
            click(
                sensor.pos,
                confirm,
                confirm ? (step == 6 ? "replaced" : "replacement_cancelled") : "move_wall_cover",
                ForgeDirection.SOUTH,
                0.125F,
                1);
        }
        check(
            network.freeSlots(actor).sensors == 0 && controller.getStoredEU() == 8176
                && sensor.matches(adapter.sensorAt(sensor.pos, ForgeDirection.DOWN))
                && chunks == world.getChunkProvider()
                    .getLoadedChunkCount()
                && cable.connected()
                && terminal.connected(),
            "no new slots, chunks or charge");
        if (step < 6) {
            check(network.sensor(sensor.id) == missing && !network.isLoaded(sensor.id), "offline until move");
            return;
        }
        NetworkSavedData data = saveAndRead();
        check(
            world.getBlock(site.x, site.y, site.z) == Blocks.wool && world.getBlockMetadata(site.x, site.y, site.z) == 4
                && data.registry()
                    .find(actor, missing) == null
                && data.registry()
                    .find(actor, sensor) != null
                && network.connected(sensor.id)
                && adapter.verified(network, network.sensor(sensor.id)) == cover.macerator(),
            "same cover restored through unchanged wall");
        for (Node slot : reservedSlots) network.unbind(actor, slot.id);
        check(world.setBlockToAir(site.x, site.y, site.z), "cleanup moved cover wall");
        System.out
            .println("GTIE PASS: moved DOWN from wall at 32 sensors, block and metadata changes cancelled, 8176 EU");
    }

    private void moveFromMachine(int step) throws IOException {
        Pos site = new Pos(sensor.pos.dimension, sensor.pos.x + 2, sensor.pos.y, sensor.pos.z);
        UUID actor = network.owner();
        if (step == 0) {
            check(adapter.unbindSensor(network, sensor.pos, ForgeDirection.DOWN), "stage carried sensor");
            missing = new Node(sensor.id, Kind.SENSOR, site, sensor.faces);
            network.bind(actor, missing);
            reservedSlots = SlotRecoverySmoke.fillEndpoints(network);
            placeBareMachine(site);
            return;
        }
        if (step == 2) {
            check(world.setBlockToAir(site.x, site.y, site.z), "change former machine");
            placeBareMachine(site);
        }
        if (step == 3) other = installCover(bareHost, ForgeDirection.WEST);
        denyNorth = step == 4;
        if (step == 6) bareHost.setOwnerUuid(UUID.randomUUID());
        if (step == 8) installCover(bareHost, ForgeDirection.DOWN);
        BaseMetaTileEntity duplicate = step == 10 ? bareHost : cover.macerator();
        if (step == 10 || step == 12) {
            ItemStack item = new ItemStack(GtieMod.monitoringCover);
            CoverRegistry.getCoverPlacer(item)
                .placeCover(player, item, duplicate, ForgeDirection.NORTH);
            MonitoringCover moving = (MonitoringCover) cover.macerator()
                .getCoverAtSide(ForgeDirection.DOWN);
            MonitoringCover copy = (MonitoringCover) duplicate.getCoverAtSide(ForgeDirection.NORTH);
            copy.readDataFromNbt(moving.saveDataToNbt());
            check(sensor.id.equals(copy.nodeId()), "duplicate on another face");
        }
        boolean confirm = step % 2 == 0;
        click(
            sensor.pos,
            confirm,
            confirm ? (step == 14 ? "replaced" : "replacement_cancelled") : "move_machine_cover",
            ForgeDirection.SOUTH,
            0.125F,
            1);
        denyNorth = false;
        if (step == 6) bareHost.setOwnerUuid(actor);
        if (step == 8) check(bareHost.detachCover(ForgeDirection.DOWN) != null, "occupied face retained");
        if (step == 10 || step == 12) check(duplicate.detachCover(ForgeDirection.NORTH) != null, "copy retained");
        check(
            network.freeSlots(actor).sensors == 0 && controller.getStoredEU() == 8176
                && bareHost.getStoredEU() == 128
                && cable.connected()
                && terminal.connected()
                && (step < 3 || other.matches(adapter.sensorAt(site, ForgeDirection.WEST))),
            "machine move preserved slot, adjacent cover, links and energy");
        if (step < 14) {
            check(network.sensor(sensor.id) == missing && !network.isLoaded(sensor.id), "no early transfer");
            return;
        }
        NetworkSavedData data = saveAndRead();
        check(
            data.registry()
                .find(actor, missing) == null
                && data.registry()
                    .find(actor, sensor) != null
                && network.connected(sensor.id)
                && adapter.verified(network, network.sensor(sensor.id)) == cover.macerator(),
            "confirmed carried cover on disk");
        for (Node slot : reservedSlots) network.unbind(actor, slot.id);
        check(world.setBlockToAir(site.x, site.y, site.z), "remove former test machine");
        System.out.println(
            "GTIE PASS: moved DOWN from owned machine at capacity, WEST retained, copies rejected, 128 and 8176 EU");
    }

    private void placeBlockedController() {
        Pos site = missing.pos;
        network.bind(network.owner(), missing);
        ItemStack item = GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1);
        check(
            world.isAirBlock(site.x, site.y, site.z) && ((ItemBlock) item.getItem())
                .placeBlockAt(item, player, world, site.x, site.y, site.z, 1, 0.5F, 1, 0.5F, 0),
            "MK I over a missing link");
    }

    private void moveFromController(int step) throws IOException {
        Pos root = network.controllerPosition();
        Pos site = new Pos(root.dimension, root.x + 3, root.y, root.z + 2);
        UUID actor = network.owner();
        if (step == 0) {
            click(root, false, "selected");
            check(adapter.unbindSensor(network, sensor.pos, ForgeDirection.DOWN), "carry DOWN past MK I");
            missing = new Node(sensor.id, Kind.SENSOR, site, sensor.faces);
            placeBlockedController();
        }
        BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(site.x, site.y, site.z);
        check(
            placed.getStoredEU() == 0 && placed.injectEnergyUnits(ForgeDirection.UP, 128, 1) == 0
                && network.node(sensor.id) == missing
                && !network.isLoaded(sensor.id),
            "locked until transfer");
        if (step == 1) {
            replacementId = ControllerSmoke.identity(placed);
            other = installCover(placed, ForgeDirection.SOUTH);
        }
        if (step < 2) return;
        if (step >= 12 && step <= 19) {
            moveFirstOfTwo(step - 12, placed);
            return;
        }
        MTEIndustrialController blocked = (MTEIndustrialController) placed.getMetaTileEntity();
        NBTTagCompound original = new NBTTagCompound();
        if (step == 3) placed.disableWorking();
        if (step == 5) {
            blocked.saveNBTData(original);
            NBTTagCompound changed = (NBTTagCompound) original.copy();
            changed.getCompoundTag("gtieController")
                .setLong("least", replacementId.getLeastSignificantBits() ^ 1L);
            blocked.loadNBTData(changed);
        }
        denyNorth = step == 7;
        if (step == 9) network.bind(actor, new Node(UUID.randomUUID(), Kind.SENSOR, site, ForgeDirection.EAST.flag));
        if (step == 11) installCover(placed, ForgeDirection.DOWN);
        boolean confirm = step % 2 == 1;
        click(
            sensor.pos,
            confirm,
            confirm ? (step == 21 ? "replaced" : "replacement_cancelled") : "move_controller_cover",
            ForgeDirection.SOUTH,
            0.125F,
            1);
        if (step == 3) placed.enableWorking();
        if (step == 5) blocked.loadNBTData(original);
        denyNorth = false;
        if (step == 9) network.unbind(actor, network.offlineMember(actor, site, Face.EAST).id);
        if (step == 11) check(placed.detachCover(ForgeDirection.DOWN) != null, "intervening DOWN retained");
        check(
            placed.getInputAmperage() == 0 && other.matches(adapter.sensorAt(site, ForgeDirection.SOUTH))
                && network.freeSlots(actor).sensors == 31
                && terminal.connected(),
            "no early EU or extra slots");
        if (step == 21) check(
            sensor.matches(network.sensor(sensor.id)) && network.connected(sensor.id)
                && adapter.verified(network, network.sensor(sensor.id)) == cover.macerator(),
            "DOWN recovered before startup");
    }

    private void moveFirstOfTwo(int step, BaseMetaTileEntity placed) throws IOException {
        Pos root = network.controllerPosition();
        Pos target = new Pos(root.dimension, root.x, root.y, root.z + 1);
        UUID actor = network.owner();
        if (step == 0) {
            placeBareMachine(target);
            return;
        }
        if (step == 1) {
            north = installCover(bareHost, ForgeDirection.NORTH);
            network.bind(actor, new Node(north.id, Kind.SENSOR, missing.pos, north.faces));
        }
        if (step == 3) {
            network.unbind(actor, missing.id);
            missing = new Node(missing.id, missing.kind, missing.pos, missing.faces);
            network.bind(actor, missing);
        }
        if (step == 2 || step == 4) click(target, false, "move_controller_partial", ForgeDirection.UP, 1, 0.125F);
        if (step == 3 || step == 5)
            click(target, true, step == 3 ? "replacement_cancelled" : "replaced", ForgeDirection.UP, 1, 0.125F);
        check(
            placed.getInputAmperage() == 0 && bareHost.getStoredEU() == 128
                && network.node(missing.id) == missing
                && network.freeSlots(actor).sensors == 30
                && terminal.connected()
                && other.matches(adapter.sensorAt(missing.pos, ForgeDirection.SOUTH)),
            "partial move preserves both slots, unrelated cover and energy");
        if (step < 5) check(
            network.offlineMember(actor, missing.pos, Face.NORTH) == network.node(north.id)
                && network.node(north.id) != null,
            "no partial edits on changed sibling");
        if (step == 7) {
            NetworkSavedData savedData = saveAndRead();
            IndustrialNetwork copy = savedData.registry()
                .find(actor, north);
            check(
                copy != null && missing.matches(copy.node(missing.id))
                    && network.connected(north.id)
                    && savedData.registry()
                        .find(actor, new Node(replacementId, Kind.CONTROLLER, missing.pos, 63)) == null,
                "NORTH and pending DOWN saved before startup");
            check(
                adapter.unbindSensor(network, target, ForgeDirection.NORTH)
                    && world.setBlockToAir(target.x, target.y, target.z),
                "clear extra test machine");
            System.out.println("GTIE PASS: moved NORTH, DOWN still reserved, 30 free sensors, MK I locked");
        }
    }

    private void placeWaitingBlock(Pos site, Kind kind) {
        ItemStack item = new ItemStack(kind == Kind.CABLE ? GtieMod.dataCable : GtieMod.terminal);
        check(
            world.isAirBlock(site.x, site.y, site.z) && ((ItemBlock) item.getItem())
                .placeBlockAt(item, player, world, site.x, site.y, site.z, 1, 0.5F, 1, 0.5F, 0),
            "waiting block");
    }

    private void movePastEndpoint(int step, Kind kind) throws IOException {
        UUID actor = network.owner();
        Pos root = network.controllerPosition();
        Pos site = new Pos(root.dimension, root.x, root.y, root.z + 1);
        if (step == 0) {
            click(root, false, "selected");
            check(adapter.unbindSensor(network, sensor.pos, ForgeDirection.DOWN), "stage carried cover");
            missing = new Node(sensor.id, Kind.SENSOR, site, sensor.faces);
            network.bind(actor, missing);
            placeWaitingBlock(site, kind);
        }
        NetworkTile waiting = NetworkTile.loadedAt(world, site.x, site.y, site.z, kind);
        check(waiting != null && waiting.ownedBy(actor), "owned waiting block");
        Node before = waiting.node();
        if (step > 0 && step <= 12) {
            NBTTagCompound original = new NBTTagCompound();
            waiting.writeToNBT(original);
            if (step == 2 || step == 4 || step == 6) {
                NBTTagCompound changed = (NBTTagCompound) original.copy();
                NBTTagCompound identity = changed.getCompoundTag(kind == Kind.CABLE ? "gtieCable" : "gtieTerminal");
                UUID id = step == 6 ? cable.nodeId() : UUID.randomUUID();
                String field = step == 4 ? "owner" : "node";
                identity.setLong(field + "Most", id.getMostSignificantBits());
                identity.setLong(field + "Least", id.getLeastSignificantBits());
                waiting.readFromNBT(changed);
            }
            if (step == 8) {
                check(world.setBlockToAir(site.x, site.y, site.z), "replace loose block");
                placeWaitingBlock(site, kind);
                waiting = NetworkTile.loadedAt(world, site.x, site.y, site.z, kind);
                waiting.readFromNBT(original);
            }
            denyNorth = step == 10;
            boolean confirm = step % 2 == 0;
            click(
                sensor.pos,
                confirm,
                confirm ? (step == 12 ? "replaced" : "replacement_cancelled") : "move_endpoint_cover",
                ForgeDirection.SOUTH,
                0.125F,
                1);
            denyNorth = false;
            if (step == 2 || step == 4 || step == 6) waiting.readFromNBT(original);
        }
        if (step <= 12) check(
            waiting.binding() == null && before.matches(waiting.node())
                && network.node(before.id) == null
                && network.freeSlots(actor).sensors == 31
                && (step < 12 ? network.node(missing.id) == missing : sensor.matches(network.node(sensor.id))),
            "only move the carried sensor on confirmation");
        if (step == 13) click(site, false, kind == Kind.CABLE ? "bound" : "terminal_bound");
        if (step == 14) {
            IndustrialNetwork copy = saveAndRead().registry()
                .find(actor, before);
            check(
                copy != null && sensor.matches(copy.node(sensor.id))
                    && copy.boundNodes()
                        .size() == 6
                    && network.connected(sensor.id)
                    && waiting.connected()
                    && terminal.connected(),
                "saved carried sensor and separately bound block");
            check(waiting.unbind(actor, network) && world.setBlockToAir(site.x, site.y, site.z), "clear extra block");
            System.out.println("GTIE PASS: moved DOWN then bound " + kind + " separately, 6 saved nodes, 8176 EU");
        }
    }

    private void moveViaCable(int step) throws IOException {
        UUID actor = network.owner();
        Pos root = network.controllerPosition();
        Pos site = new Pos(root.dimension, root.x, root.y, root.z + 1);
        Pos target = new Pos(root.dimension, root.x, root.y, root.z + 2);
        if (step == 0) {
            click(root, false, "selected");
            // recoverBareMachine left this owned Macerator in place with its original charge.
            bareHost = (BaseMetaTileEntity) GtTelemetryAdapter.ownedMachine(world, target, actor);
            check(bareHost != null && !bareHost.hasCoverAtSide(ForgeDirection.NORTH), "vacant NORTH");
            return;
        }
        if (step == 1) {
            north = installCover(bareHost, ForgeDirection.NORTH);
            missing = new Node(north.id, Kind.SENSOR, site, north.faces);
            network.bind(actor, missing);
            reservedSlots = SlotRecoverySmoke.fillEndpoints(network);
            placeWaitingBlock(site, Kind.CABLE);
            return;
        }
        NetworkTile waiting = NetworkTile.loadedAt(world, site.x, site.y, site.z, Kind.CABLE);
        check(waiting != null && waiting.ownedBy(actor), "owned feed");
        Node wire = waiting.node();
        if (step == 5) {
            network.unbind(actor, missing.id);
            missing = new Node(missing.id, missing.kind, missing.pos, missing.faces);
            network.bind(actor, missing);
        }
        if (step == 9) {
            NBTTagCompound original = new NBTTagCompound();
            waiting.writeToNBT(original);
            check(world.setBlockToAir(site.x, site.y, site.z), "replace feed");
            placeWaitingBlock(site, Kind.CABLE);
            waiting = NetworkTile.loadedAt(world, site.x, site.y, site.z, Kind.CABLE);
            waiting.readFromNBT(original);
        }
        if (step < 14) {
            List<Node> full = step == 11 ? SlotRecoverySmoke.fillCables(network) : null;
            if (full != null) check(network.topologyReady(), "full cable graph");
            denyNorth = step == 7;
            boolean confirm = step % 2 == 1;
            click(
                target,
                confirm,
                confirm ? (step == 13 ? "joined" : "join_cancelled") : "move_via_cable",
                ForgeDirection.UP,
                1,
                step == 3 ? 0.875F : 0.125F);
            denyNorth = false;
            if (full != null) for (Node slot : full) network.unbind(actor, slot.id);
        }
        check(
            network.freeSlots(actor).sensors == 0 && bareHost.getStoredEU() == 128 && wire.matches(waiting.node()),
            "retain both identities, sensor capacity and machine energy");
        if (step < 13) check(
            network.node(missing.id) == missing && waiting.binding() == null
                && network.node(wire.id) == null
                && GtTelemetryAdapter.looseCover(world, actor, north) != null,
            "no partial move on preview or failed confirmation");
        if (step == 14) {
            NetworkSavedData data = saveAndRead();
            IndustrialNetwork copy = data.registry()
                .find(actor, north);
            check(
                copy != null && data.registry()
                    .find(actor, missing) == null
                    && wire.matches(copy.node(wire.id))
                    && copy.sensorCount() == 32
                    && copy.boundNodes()
                        .stream()
                        .filter(node -> node.kind == Kind.CABLE)
                        .count() == 3
                    && network.freeSlots(actor).cables == 253
                    && network.connected(north.id)
                    && waiting.connected()
                    && terminal.connected(),
                "save both links at sensor capacity");
            check(
                adapter.unbindSensor(network, target, ForgeDirection.NORTH) && waiting.unbind(actor, network)
                    && bareHost.detachCover(ForgeDirection.NORTH) != null
                    && bareHost.getStoredEU() == 128
                    && world.setBlockToAir(site.x, site.y, site.z),
                "clear joint move");
            for (Node slot : reservedSlots) network.unbind(actor, slot.id);
            System.out.println("GTIE PASS: moved NORTH via new cable, 32 sensors, 253 free cables, 8176 EU");
        }
    }

    private void recoverBlockedController(int step, Kind previous) {
        Pos root = network.controllerPosition();
        Pos site = new Pos(root.dimension, root.x + 3, root.y, root.z + 2);
        UUID actor = network.owner();
        if (step == 0) {
            click(root, false, "selected");
            missing = new Node(
                UUID.randomUUID(),
                previous,
                site,
                previous == Kind.SENSOR ? ForgeDirection.NORTH.flag : 63);
            placeBlockedController();
        }
        BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(site.x, site.y, site.z);
        if (step <= 12) check(
            placed.getStoredEU() == 0 && placed.getInputAmperage() == 0
                && placed.injectEnergyUnits(ForgeDirection.UP, 128, 1) == 0
                && network.node(missing.id) == missing,
            "reserved block must stay locked");
        if (step == 1) replacementId = ControllerSmoke.identity(placed);
        if (previous == Kind.SENSOR) {
            recoverControllerFace(step, placed);
            return;
        }
        if (step == 2 || step == 4 || step == 6 || step == 8 || step == 10) click(site, false, "controller_cable");
        if (step == 3) click(terminal.node().pos, true, "release_cancelled");
        if (step == 5) click(site, true, "release_cancelled", ForgeDirection.SOUTH, 0.5F, 1);
        if (step == 7) {
            denyNorth = true;
            click(site, true, "release_cancelled");
            denyNorth = false;
        }
        if (step == 9) {
            placed.setOwnerUuid(UUID.randomUUID());
            click(site, true, "release_cancelled");
            placed.setOwnerUuid(actor);
        }
        if (step == 11) {
            network.unbind(actor, missing.id);
            missing = new Node(missing.id, Kind.TERMINAL, site, 63);
            network.bind(actor, missing);
            click(site, true, "release_cancelled");
        }
        if (step == 12) {
            click(site, false, "controller_terminal");
            return;
        }
        if (step != 13) return;
        click(site, true, "controller_freed");
        check(
            network.node(missing.id) == null && placed.getInputAmperage() == 0
                && replacementId.equals(ControllerSmoke.identity(placed))
                && terminal.connected(),
            "only the stale link is released before startup");
    }

    private Node installCover(BaseMetaTileEntity host, ForgeDirection side) {
        ItemStack item = new ItemStack(GtieMod.monitoringCover);
        CoverRegistry.getCoverPlacer(item)
            .placeCover(player, item, host, side);
        Node installed = adapter
            .sensorAt(new Pos(world.provider.dimensionId, host.xCoord, host.yCoord, host.zCoord), side);
        check(installed != null, "real diagnostic cover installed");
        return installed;
    }

    private void recoverControllerFace(int step, BaseMetaTileEntity placed) {
        UUID actor = network.owner();
        Pos site = missing.pos;
        if (step == 1) other = installCover(placed, ForgeDirection.SOUTH);
        if (step < 2) return;
        if (step % 2 == 0) {
            click(site, false, "controller_cover");
            check(
                "gtie.tool.face.2".equals(((ChatComponentTranslation) message.getFormatArgs()[1]).getKey()),
                "preview identifies the old NORTH face");
            return;
        }
        if (step == 5) denyNorth = true;
        if (step == 7) north = installCover(placed, ForgeDirection.NORTH);
        if (step == 9) network.bind(actor, new Node(UUID.randomUUID(), Kind.SENSOR, site, ForgeDirection.EAST.flag));
        if (step == 11) {
            network.unbind(actor, missing.id);
            missing = new Node(missing.id, Kind.SENSOR, site, missing.faces);
            network.bind(actor, missing);
        }
        // Click the south edge first, then the north edge of the same top face.
        click(
            site,
            true,
            step == 13 ? "controller_freed" : "release_cancelled",
            ForgeDirection.UP,
            1,
            step == 3 ? 0.875F : 0.125F);
        denyNorth = false;
        if (step == 7) {
            check(
                north.matches(adapter.sensorAt(site, ForgeDirection.NORTH))
                    && placed.detachCover(ForgeDirection.NORTH) != null,
                "intervening cover retained");
        }
        if (step == 9) network.unbind(actor, network.offlineMember(actor, site, Face.EAST).id);
        check(
            network.node(missing.id) == (step == 13 ? null : missing) && placed.getInputAmperage() == 0
                && other.matches(adapter.sensorAt(site, ForgeDirection.SOUTH))
                && terminal.connected(),
            "only confirmed NORTH may change");
    }

    private void releaseControllerFaces(int step) throws IOException {
        UUID actor = network.owner();
        if (step <= 1) {
            recoverBlockedController(step, Kind.SENSOR);
            if (step == 0) {
                down = new Node(UUID.randomUUID(), Kind.SENSOR, missing.pos, ForgeDirection.DOWN.flag);
                network.bind(actor, down);
            }
            return;
        }
        Pos site = missing.pos;
        BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(site.x, site.y, site.z);
        check(
            placed.getStoredEU() == 0 && placed.getInputAmperage() == 0
                && placed.injectEnergyUnits(ForgeDirection.UP, 128, 1) == 0
                && network.node(down.id) == down
                && other.matches(adapter.sensorAt(site, ForgeDirection.SOUTH))
                && terminal.connected(),
            "DOWN keeps input locked and SOUTH remains installed");
        if (step <= 11) {
            if (step % 2 == 0) {
                // DOWN is first in registry order. Only the north edge of UP should choose NORTH.
                click(site, false, "controller_one_face", ForgeDirection.UP, 1, 0.125F);
                check(
                    "gtie.tool.face.2".equals(((ChatComponentTranslation) message.getFormatArgs()[1]).getKey()),
                    "explicit NORTH preview");
            } else {
                if (step == 5) {
                    network.unbind(actor, down.id);
                    down = new Node(down.id, down.kind, site, down.faces);
                    network.bind(actor, down);
                }
                if (step == 7) denyNorth = true;
                if (step == 9) north = installCover(placed, ForgeDirection.NORTH);
                if (step == 3) click(site, true, "release_cancelled", ForgeDirection.SOUTH, 0.125F, 1);
                else click(
                    site,
                    true,
                    step == 11 ? "controller_still_blocked" : "release_cancelled",
                    ForgeDirection.UP,
                    1,
                    0.125F);
                denyNorth = false;
                if (step == 9) check(
                    north.matches(adapter.sensorAt(site, ForgeDirection.NORTH))
                        && placed.detachCover(ForgeDirection.NORTH) != null,
                    "cannot discard a newly occupied face");
            }
            check(
                network.node(missing.id) == (step == 11 ? null : missing)
                    && network.freeSlots(actor).sensors == (step == 11 ? 30 : 29),
                "only confirmed NORTH is released");
        } else if (step == 12) {
            NetworkSavedData data = saveAndRead();
            IndustrialNetwork copy = data.registry()
                .find(actor, down);
            check(
                copy != null && down.matches(copy.node(down.id))
                    && copy.node(missing.id) == null
                    && copy.sensorCount() == 2
                    && data.registry()
                        .find(actor, new Node(replacementId, Kind.CONTROLLER, site, 63)) == null,
                "partial release persisted without an early second network");
            missing = down;
            System.out.println("GTIE PASS: released NORTH only, DOWN saved, SOUTH installed, MK I locked at 0 EU");
        } else if (step == 13) click(site, false, "controller_cover");
        else click(site, true, "controller_freed", ForgeDirection.SOUTH, 0.125F, 1);
    }

    private void checkSeparateController() throws IOException {
        Pos site = missing.pos;
        BaseMetaTileEntity placed = (BaseMetaTileEntity) world.getTileEntity(site.x, site.y, site.z);
        Node independent = new Node(replacementId, Kind.CONTROLLER, site, 63);
        NetworkSavedData snapshot = saveAndRead();
        IndustrialNetwork separate = snapshot.registry()
            .find(network.owner(), independent);
        check(
            separate != null && separate.boundNodes()
                .size() == 1
                && !network.id()
                    .equals(separate.id())
                && snapshot.registry()
                    .find(network.owner(), missing) == null
                && network.boundNodes()
                    .size() == 5
                && placed.getStoredEU() == 0
                && placed.injectEnergyUnits(ForgeDirection.UP, 128, 1) == 1
                && placed.getStoredEU() == 128,
            "independent saved MK I accepts one packet");
        if (missing.kind == Kind.SENSOR) {
            check(
                other.matches(adapter.sensorAt(site, ForgeDirection.SOUTH))
                    && network.freeSlots(network.owner()).sensors == 31,
                "one slot freed, SOUTH retained");
            if (missing.id.equals(sensor.id)) {
                check(
                    snapshot.registry()
                        .find(network.owner(), sensor) != null,
                    "same sensor moved on disk");
                System.out.println("GTIE PASS: moved DOWN and started separate MK I, SOUTH retained, 128 EU");
            } else if (missing == down) {
                System.out
                    .println("GTIE PASS: final DOWN released, SOUTH and UUID retained, independent MK I at 128 EU");
            } else System.out.println("GTIE PASS: MK I freed NORTH, preserved SOUTH and UUID, 128 EU");
        }
        check(
            world.setBlockToAir(site.x, site.y, site.z) && NetworkSavedData.get(world)
                .find(network.owner(), independent) == null,
            "remove test MK I");
        System.out
            .println("GTIE PASS: separate MK I after stale link, preserved UUID, 0 to 128 EU, five original nodes");
    }

    private NetworkSavedData saveAndRead() throws IOException {
        try {
            world.saveAllChunks(true, null);
        } catch (MinecraftException failure) {
            throw new IOException(failure);
        }
        return (NetworkSavedData) new MapStorage(world.getSaveHandler())
            .loadData(NetworkSavedData.class, NetworkSavedData.KEY);
    }

    private void replaceController() throws IOException {
        NetworkSavedData before = saveAndRead();
        saved = before.registry()
            .find(network.owner(), cable.node());
        check(
            saved != null && saved.boundNodes()
                .size() == 5
                && !saved.controllerLoaded()
                && terminal.node()
                    .matches(saved.node(terminal.nodeId()))
                && saved.node(savedAsTerminal.id) == null
                && saved.node(savedAsCable.id) == null,
            "cold declarations");
        Pos p = network.controllerPosition();
        cover.detachDiagnostic();
        check(world.setBlockToAir(p.x, p.y, p.z) && controller.isDead(), "remove old controller");
        check(
            NetworkSavedData.get(world)
                .find(network.owner(), cable.node()) == null,
            "ordinary removal");
        // Simulate an interrupted save with newer blocks than the registry. Only the test world is involved.
        world.setItemData(NetworkSavedData.KEY, before);
        ItemStack item = GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1);
        check(
            ((ItemBlock) item.getItem()).placeBlockAt(item, player, world, p.x, p.y, p.z, 1, 0.5F, 1, 0.5F, 0),
            "place replacement");
        controller = (BaseMetaTileEntity) world.getTileEntity(p.x, p.y, p.z);
        check(controller.getStoredEU() == 0 && controller.getInputAmperage() == 0, "pre-tick power lock");
    }

    private boolean recoverController() throws IOException {
        Pos p = saved.controllerPosition();
        int step = ++replacementTicks - 25;
        if (step < 0) return false;
        if (step <= 24) {
            check(
                !controller.isActive() && controller.getStoredEU() == 0
                    && !saved.controllerLoaded()
                    && controller.getInputAmperage() == 0
                    && controller.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 0,
                "conflict power lock");
            if (step == 0) replacementId = ControllerSmoke.identity(controller);
            check(
                !replacementId.equals(saved.id()) && replacementId.equals(ControllerSmoke.identity(controller)),
                "no implicit takeover");
            if (step == 0 || step == 8 || step == 20) click(p, false, "recover_controller");
            if (step == 4) click(terminal.node().pos, true, "replacement_cancelled");
            if (step == 12) {
                controller.setOwnerUuid(UUID.randomUUID());
                click(p, true, "replacement_cancelled");
            }
            if (step == 16) {
                click(p, false, "denied");
                controller.setOwnerUuid(network.owner());
            }
            if (step == 24) {
                click(p, true, "controller_restored");
                check(
                    ControllerSmoke.identity(controller)
                        .equals(saved.id()) && controller.getStoredEU() == 0
                        && !saved.controllerLoaded()
                        && controller.getInputAmperage() == 0,
                    "identity only");
            }
            return false;
        }
        // Charge the new, empty MK I with exactly 64 test packets. No EU survives from the old controller.
        if (step == 25) {
            check(
                saved.controllerLoaded() && !controller.isActive()
                    && cable.connected()
                    && terminal.connected()
                    && saved.isLoaded(sensor.id)
                    && saved.boundNodes()
                        .size() == 5,
                "automatic rejoin");
            controller.disableWorking();
        }
        if (step <= 88) {
            check(
                controller.getStoredEU() == (step - 25) * 128L
                    && controller.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 1,
                "replacement charge");
            if (step == 88) controller.enableWorking();
            return false;
        }
        MTEIndustrialController root = (MTEIndustrialController) controller.getMetaTileEntity();
        check(
            controller.isActive() && controller.getStoredEU() == 8176
                && root.sensorSnapshot(network.owner(), sensor.id).reading != null,
            "paid macerator sample");
        controller.disableWorking();
        cover.installDiagnostic(controller);
        System.out
            .println("GTIE PASS: replacement MK I, 5 rejoined, 0 inherited EU, 64 packets, 8176 EU and fresh reading");
        return true;
    }

    private void click(Pos p, boolean sneak, String expected) {
        click(p, sneak, expected, ForgeDirection.UP, 1, 0.5F);
    }

    private void click(Pos p, boolean sneak, String expected, ForgeDirection side, float y, float z) {
        message = null;
        player.setSneaking(sneak);
        ItemStack held = player.getHeldItem();
        boolean handled = player.theItemInWorldManager
            .activateBlockOrUseItem(player, world, held, p.x, p.y, p.z, side.ordinal(), 0.5F, y, z);
        check(
            handled && message != null && ("gtie.tool." + expected).equals(message.getKey()),
            expected + " got " + message);
        check(ItemStack.areItemStacksEqual(new ItemStack(GtieMod.configurationTool), player.getHeldItem()), "tool");
    }

    private static void check(boolean result, String step) {
        if (!result) throw new AssertionError("GTIE stale link: " + step);
    }
}
