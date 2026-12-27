package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Properties;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.util.ForgeDirection;

import org.junit.Test;

import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.State;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;

public final class ControllerRegistrationTest {

    @Test
    public void packedMonitorInspectsAllFacesWithoutChangingTheMachineDrop() {
        int monitor = 12345;
        NBTTagCompound machine = new NBTTagCompound();
        machine.setInteger("id", monitor);
        assertFalse(GtieMod.packedMonitor(null, monitor));
        assertFalse(GtieMod.packedMonitor(machine, monitor));
        NBTTagList covers = new NBTTagList();
        machine.setTag("gt.covers", covers);
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) {
            NBTTagCompound cover = new NBTTagCompound();
            cover.setByte("s", (byte) face.ordinal());
            cover.setInteger("id", monitor + (1 << 16));
            covers.appendTag(cover);
        }
        assertFalse(GtieMod.packedMonitor(machine, monitor));
        NBTTagCompound last = covers.getCompoundTagAt(5);
        last.setInteger("id", monitor);
        last.setString("d", "preserve payload");
        NBTTagCompound before = (NBTTagCompound) machine.copy();
        assertTrue(GtieMod.packedMonitor(machine, monitor));
        assertEquals(before, machine);
        last.setInteger("id", monitor + 1);
        covers.appendTag(new NBTTagCompound());
        assertTrue(GtieMod.packedMonitor(machine, monitor));
    }

    @Test
    public void idAvoidsReservedRangesAndKnownMachines() {
        int id = MTEIndustrialController.ID;
        assertTrue(id > 2048 && id < GregTechAPI.MAXIMUM_METATILE_IDS);
        assertFalse(id >= 4096 && id <= 6099);
        for (MetaTileEntityIDs entry : MetaTileEntityIDs.values()) {
            assertNotEquals(entry.name(), entry.ID, id);
        }
    }

    @Test
    public void machineAndNetworkTasksAreLocalized() throws Exception {
        assertLocalized(
            "gt.blockmachines." + MTEIndustrialController.NAME + ".name",
            "gtie.task.controller_powered",
            "gtie.task.sensors_connected",
            "gtie.task.telemetry_seen",
            "gtie.task.disconnect_recovered",
            "gtie.task.eight_machines_connected");
    }

    @Test
    public void brokenQuestListenerIsIsolatedAfterPayment() {
        assertNull(NetworkMilestone.POWER.listener);
        UUID owner = UUID.randomUUID();
        int[] calls = { 0 };
        try {
            NetworkMilestone.CONNECT.listener = (machine, id) -> calls[0]++;
            NetworkMilestone.POWER.listener = (machine, id) -> {
                assertEquals(owner, id);
                calls[0]++;
                throw new IllegalStateException("test listener failure");
            };
            NetworkMilestone.POWER.fire(null, owner);
            NetworkMilestone.POWER.fire(null, owner);
            assertEquals(1, calls[0]);
            NetworkMilestone.CONNECT.fire(null, owner);
            assertEquals(2, calls[0]);
            assertNull(NetworkMilestone.POWER.listener);
        } finally {
            NetworkMilestone.POWER.listener = null;
            NetworkMilestone.CONNECT.listener = null;
        }
    }

    @Test
    public void sensorMaskIdentifiesTheSameForgeFace() {
        for (Face face : Face.values()) {
            ForgeDirection direction = ForgeDirection.valueOf(face.name());
            assertEquals(face.mask(), direction.flag);
            assertEquals(direction, ForgeDirection.getOrientation(Integer.numberOfTrailingZeros(face.mask())));
        }
    }

    @Test
    public void monitoringCoverIsLocalized() throws Exception {
        assertLocalized("item.gtie.monitoring_cover.name");
    }

    @Test
    public void remainingAssemblerOutputsAreLocalized() throws Exception {
        assertLocalized(
            "nei.subsets.gtie",
            "nei.subsets.gtie.lv",
            "nei.subsets.gtie.mv",
            "item.gtie.data_transceiver.name",
            "item.gtie.control_processor.name",
            "item.gtie.configuration_tool.name",
            "tile.gtie.data_cable.name");
    }

    @Test
    public void surveyIsLocalized() throws Exception {
        assertLocalized(
            "item.gtie.configuration_tool.guide.7",
            "item.gtie.configuration_tool.guide.8",
            "item.gtie.configuration_tool.guide.9",
            "item.gtie.configuration_tool.guide.10",
            "gtie.bath.setup",
            "gtie.bath.held",
            "gtie.bath.tank",
            "gtie.bath.missing",
            "gtie.bath.draw",
            "gtie.bath.batch",
            "gtie.bath.all",
            "gtie.bath.remain",
            "gtie.bath.title",
            "gtie.bath.limit",
            "gtie.bath.choose",
            "gtie.bath.reduce",
            "gtie.bath.balance",
            "gtie.bath.output",
            "gtie.bath.free",
            "gtie.bath.clear",
            "gtie.bath.full",
            "gtie.bath.allow",
            "gtie.bath.allowed",
            "gtie.bath.wait",
            "gtie.bath.confirm",
            "gtie.bath.stale",
            "gtie.bath.result",
            "item.gtie.configuration_tool.guide.11",
            "item.gtie.configuration_tool.guide.12",
            "item.gtie.configuration_tool.guide.13",
            "gtie.gather.title",
            "gtie.gather.source",
            "gtie.gather.done",
            "gtie.supply.preset.both",
            "gtie.supply.preset",
            "gtie.supply.preset.confirm",
            "gtie.supply.shared",
            "gtie.supply.shared.inputs",
            "gtie.supply.shared.done",
            "gtie.supply.room",
            "gtie.supply.both",
            "gtie.supply.cycles",
            "gtie.supply.open",
            "gtie.supply.enough",
            "gtie.supply.plan",
            "gtie.supply.feed",
            "gtie.supply.hint",
            "gtie.supply.back",
            "gtie.route.add",
            "gtie.route.remove",
            "gtie.route.unpaired",
            "gtie.route.cap",
            "gtie.route.both",
            "gtie.route.over",
            "gtie.split.title",
            "gtie.split.inlet",
            "gtie.split.equal",
            "gtie.split.max",
            "gtie.split.confirm",
            "gtie.split.invalid",
            "gtie.split.done",
            "gtie.route.title",
            "gtie.route.from",
            "gtie.route.to",
            "gtie.route.amount",
            "gtie.route.next",
            "gtie.route.confirm",
            "gtie.route.invalid",
            "gtie.route.blocked",
            "gtie.route.stale",
            "gtie.route.done",
            "gtie.pair.unavailable",
            "gtie.pair.swap",
            "gtie.preset.save",
            "gtie.preset.replace",
            "gtie.preset.empty",
            "gtie.preset.blocked",
            "gtie.preset.invalid",
            "gtie.preset.apply",
            "gtie.preset.saved",
            "gtie.pair.setup",
            "gtie.pair.transferred",
            "gtie.pair.shared",
            "gtie.pair.single",
            "gtie.pair.single.setup",
            "gtie.pair.source",
            "gtie.pair.section",
            "gtie.pair.wanted",
            "gtie.pair.surplus",
            "gtie.pair.cycles",
            "gtie.pair.max",
            "gtie.pair.balance",
            "gtie.pair.invalid",
            "gtie.pair.feed",
            "gtie.pair.loaded",
            "gtie.pair.title",
            "gtie.pair.bend",
            "gtie.pair.wire",
            "gtie.pair.cost",
            "gtie.pair.return",
            "gtie.pair.confirm",
            "gtie.pair.stale",
            "gtie.pair.result",
            "gtie.pattern.unavailable",
            "gtie.pattern.targets",
            "gtie.pattern.targets_a",
            "gtie.pattern.targets_ab",
            "gtie.pattern.pair_review",
            "gtie.pattern.checking_pair",
            "gtie.pattern.pair_cost",
            "gtie.pattern.fix_pair_full",
            "gtie.pattern.target_review",
            "gtie.pattern.target_retry",
            "gtie.pattern.target_empty",
            "gtie.pattern.target_supply",
            "gtie.pattern.target_help",
            "gtie.pattern.no_ingot",
            "gtie.pattern.fix_no_ingot",
            "gtie.pattern.installed",
            "gtie.pattern.pair_start",
            "gtie.pattern.pair_move",
            "gtie.pattern.pair_stop",
            "gtie.pattern.pair_unseen",
            "gtie.pattern.pair_recent",
            "gtie.pattern.a_unseen",
            "gtie.pattern.a_recent",
            "gtie.pattern.pair_on",
            "gtie.pattern.pair_reviewed",
            "gtie.pattern.pair_started",
            "gtie.pattern.pair_stopped",
            "gtie.pattern.start_watch",
            "gtie.pattern.move_watch",
            "gtie.pattern.stop_watch",
            "gtie.pattern.watch_hint",
            "gtie.pattern.watch_on",
            "gtie.pattern.watch_found",
            "gtie.pattern.watch_quiet",
            "gtie.pattern.unseen",
            "gtie.pattern.recent",
            "gtie.pattern.watch_review",
            "gtie.pattern.recent_empty",
            "gtie.pattern.started",
            "gtie.pattern.stopped",
            "gtie.pattern.plates",
            "gtie.pattern.plate_scope",
            "gtie.pattern.me_scope",
            "gtie.pattern.paired_plates",
            "gtie.pattern.paired_supply",
            "gtie.pattern.paired_retry",
            "gtie.pattern.plate_title",
            "gtie.pattern.plate_review",
            "gtie.pattern.plate_retry",
            "gtie.pattern.plate_cost",
            "gtie.pattern.plate_empty",
            "gtie.pattern.plate_supply",
            "gtie.pattern.plate_help",
            "gtie.pattern.scope",
            "gtie.pattern.keep",
            "gtie.pattern.pick",
            "gtie.pattern.picked",
            "gtie.pattern.checking",
            "gtie.pattern.invalid",
            "gtie.pattern.retry",
            "gtie.pattern.review",
            "gtie.pattern.fix_ready",
            "gtie.pattern.fix_missing",
            "gtie.pattern.fix_conflict",
            "gtie.pattern.fix_full",
            "gtie.pattern.isolated",
            "gtie.pattern.heading",
            "gtie.pattern.bender",
            "gtie.pattern.wiremill",
            "gtie.pattern.mixed",
            "gtie.pattern.stock",
            "gtie.pattern.add",
            "gtie.pattern.solo",
            "gtie.pattern.title",
            "gtie.pattern.target",
            "gtie.pattern.empty",
            "gtie.pattern.unsupported",
            "gtie.pattern.conflict",
            "gtie.pattern.on_grid",
            "gtie.pattern.location",
            "gtie.pattern.alternative",
            "gtie.pattern.ambiguous",
            "gtie.pattern.repeated",
            "gtie.pattern.me_input",
            "gtie.pattern.me_yield",
            "gtie.pattern.fix_alternative",
            "gtie.pattern.fix_ambiguous",
            "gtie.pattern.full",
            "gtie.pattern.missing",
            "gtie.pattern.ready",
            "gtie.pattern.help",
            "gtie.pattern.blanks",
            "gtie.pattern.layout",
            "gtie.pattern.encode",
            "gtie.pattern.layout_none",
            "gtie.pattern.layout_title",
            "gtie.pattern.layout_free",
            "gtie.pattern.layout_count",
            "gtie.pattern.layout_empty",
            "gtie.pattern.layout_retry",
            "gtie.pattern.layout_fit",
            "gtie.pattern.layout_inactive",
            "gtie.pattern.layout_unsupported",
            "gtie.pattern.layout_source",
            "gtie.pattern.layout_target",
            "gtie.pattern.layout_conflict",
            "gtie.pattern.layout_full",
            "gtie.pattern.layout_zero",
            "gtie.pattern.layout_lock",
            "gtie.pattern.layout_close",
            "gtie.pattern.confirm",
            "gtie.pattern.none",
            "gtie.pattern.result",
            "gtie.pattern.stale",
            "gtie.meter.start",
            "gtie.meter.start_pair",
            "gtie.meter.path",
            "gtie.meter.unknown",
            "gtie.meter.flow",
            "gtie.meter.controller",
            "gtie.meter.storage",
            "gtie.meter.split",
            "gtie.meter.deficit",
            "gtie.model.title",
            "gtie.model.rooms",
            "gtie.model.level0",
            "gtie.model.level1",
            "gtie.model.level2",
            "gtie.model.level3",
            "gtie.model.level4",
            "gtie.model.fixed",
            "gtie.model.locked",
            "gtie.model.wing",
            "gtie.model.reset",
            "gtie.model.inside",
            "gtie.model.outside",
            "gtie.model.undo",
            "gtie.model.apply",
            "gtie.model.slice",
            "gtie.model.empty",
            "gtie.model.low",
            "gtie.model.post",
            "gtie.model.done",
            "gtie.model.blocked",
            "gtie.model.turn",
            "gtie.model.mirror",
            "gtie.model.duplicate",
            "gtie.model.remove",
            "gtie.model.drag",
            "gtie.model.preview",
            "gtie.model.stack",
            "gtie.model.cut",
            "gtie.model.solo",
            "gtie.model.solid",
            "gtie.model.missing",
            "gtie.model.hall",
            "gtie.model.shop",
            "gtie.model.lab",
            "gtie.model.garden",
            "gtie.model.pond",
            "gtie.model.way",
            "gtie.model.walk",
            "gtie.model.core",
            "gtie.model.riser",
            "gtie.model.utility",
            "gtie.model.reserve",
            "gtie.model.line",
            "gtie.model.lock",
            "gtie.model.district0",
            "gtie.model.district1",
            "gtie.model.district2",
            "gtie.model.district3",
            "gtie.model.district4",
            "gtie.model.district5",
            "gtie.model.district6",
            "gtie.model.district7",
            "gtie.model.district8",
            "gtie.campus.floors",
            "gtie.campus.map",
            "gtie.campus.newFloor",
            "gtie.campus.floorName",
            "gtie.campus.base",
            "gtie.campus.height",
            "gtie.campus.overlapFloor",
            "gtie.campus.apply",
            "gtie.campus.jump",
            "gtie.campus.floorSave",
            "gtie.campus.savePlan",
            "gtie.campus.open",
            "gtie.campus.title",
            "gtie.campus.back",
            "gtie.campus.you",
            "gtie.campus.level",
            "gtie.campus.page",
            "gtie.campus.history",
            "gtie.campus.overlap",
            "gtie.campus.private",
            "gtie.campus.unknown",
            "gtie.campus.unseen",
            "gtie.campus.all",
            "gtie.campus.detail",
            "gtie.campus.default",
            "gtie.campus.inspect",
            "gtie.campus.invalid",
            "gtie.campus.attach",
            "gtie.campus.saved",
            "gtie.campus.wait",
            "gtie.campus.checking",
            "gtie.campus.refused",
            "gtie.campus.outside",
            "gtie.campus.full",
            "gtie.survey.first",
            "gtie.survey.second",
            "gtie.survey.off",
            "gtie.survey.denied",
            "gtie.survey.failed",
            "gtie.survey.title",
            "gtie.survey.visible",
            "gtie.survey.active",
            "gtie.survey.idle",
            "gtie.survey.network",
            "gtie.survey.block",
            "gtie.survey.unsupported",
            "gtie.survey.private",
            "gtie.survey.unknown",
            "gtie.survey.turn",
            "gtie.survey.layers",
            "gtie.capacity.next",
            "gtie.capacity.machine",
            "gtie.capacity.open",
            "gtie.capacity.target",
            "gtie.capacity.load",
            "gtie.capacity.sections",
            "gtie.capacity.utilities",
            "gtie.capacity.refresh",
            "gtie.capacity.unknown",
            "gtie.capacity.invalid",
            "gtie.capacity.changed",
            "gtie.capacity.waiting",
            "gtie.capacity.rescan",
            "gtie.capacity.host",
            "gtie.capacity.start",
            "gtie.capacity.feed",
            "gtie.capacity.recipe",
            "gtie.capacity.support",
            "gtie.capacity.limits",
            "gtie.capacity.future",
            "gtie.capacity.bend",
            "gtie.capacity.wire",
            "gtie.capacity.circuit",
            "gtie.capacity.cycle",
            "gtie.capacity.single",
            "gtie.capacity.need",
            "gtie.capacity.plan",
            "gtie.capacity.gap",
            "gtie.capacity.peak",
            "gtie.capacity.gates",
            "gtie.capacity.edit",
            "gtie.capacity.local",
            "gtie.capacity.power",
            "gtie.capacity.material",
            "gtie.capacity.space",
            "gtie.capacity.time",
            "gtie.capacity.shell",
            "gtie.capacity.gated",
            "gtie.capacity.two_needed",
            "gtie.capacity.pair",
            "gtie.capacity.partner",
            "gtie.capacity.simulate",
            "gtie.capacity.summary",
            "gtie.capacity.isolated",
            "gtie.capacity.tick",
            "gtie.capacity.made",
            "gtie.capacity.paid",
            "gtie.capacity.left",
            "gtie.capacity.worked",
            "gtie.capacity.condition",
            "gtie.capacity.state_running",
            "gtie.capacity.state_feed",
            "gtie.capacity.state_space",
            "gtie.capacity.state_charge",
            "gtie.capacity.state_power",
            "gtie.capacity.result",
            "gtie.capacity.estimate",
            "gtie.capacity.mismatch",
            "gtie.capacity.independent",
            "gtie.capacity.combined",
            "gtie.capacity.remaining",
            "gtie.capacity.overflow",
            "gtie.plan.edit",
            "gtie.plan.back",
            "gtie.plan.stone",
            "gtie.plan.collision",
            "gtie.plan.low",
            "gtie.plan.unknown",
            "gtie.plan.save",
            "gtie.plan.replace",
            "gtie.plan.saved",
            "gtie.cable.choose",
            "gtie.cable.back",
            "gtie.cable.eu",
            "gtie.cable.items",
            "gtie.cable.send",
            "gtie.cable.receive",
            "gtie.cable.batch",
            "gtie.cable.unknown_items",
            "gtie.cable.tin",
            "gtie.cable.item_pair",
            "gtie.cable.tin_here",
            "gtie.cable.water",
            "gtie.cable.bronze",
            "gtie.cable.tank",
            "gtie.cable.bath",
            "gtie.cable.rating",
            "gtie.cable.lps",
            "gtie.cable.unknown_flow",
            "gtie.cable.water_pair",
            "gtie.cable.pipe_here",
            "gtie.cable.disconnected",
            "gtie.cable.me",
            "gtie.cable.open",
            "gtie.cable.source",
            "gtie.cable.load",
            "gtie.cable.blocked",
            "gtie.cable.unknown",
            "gtie.cable.protected",
            "gtie.cable.extend",
            "gtie.cable.change",
            "gtie.cable.pair",
            "gtie.cable.glass",
            "gtie.cable.copper",
            "gtie.cable.packet",
            "gtie.cable.channels",
            "gtie.cable.nominal",
            "gtie.cable.unverified",
            "gtie.cable.laid",
            "gtie.cable.repair",
            "gtie.cable.occupied",
            "gtie.cable.glass_here",
            "gtie.cable.branch",
            "gtie.cable.height",
            "gtie.cable.refused",
            "gtie.cable.show",
            "gtie.plan.phases",
            "gtie.plan.whole",
            "gtie.plan.phase",
            "gtie.plan.later",
            "gtie.plan.resurvey",
            "gtie.plan.send_phase",
            "gtie.plan.wait",
            "gtie.plan.refused");
    }

    @Test
    public void stockIsLocalized() throws Exception {
        assertLocalized(
            "item.gtie.configuration_tool.guide.6",
            "gtie.stock.me",
            "gtie.stock.delivery",
            "gtie.stock.batch",
            "gtie.stock.no_pattern",
            "gtie.stock.no_batch",
            "gtie.stock.cpu_free",
            "gtie.stock.cpu_busy",
            "gtie.stock.plan",
            "gtie.stock.confirm",
            "gtie.stock.review",
            "gtie.stock.state.available",
            "gtie.stock.state.calculating",
            "gtie.stock.state.ready",
            "gtie.stock.state.input",
            "gtie.stock.state.shared",
            "gtie.stock.shared_hint",
            "gtie.stock.shared_at_review",
            "gtie.stock.input_at_review",
            "gtie.stock.input_hint",
            "gtie.stock.state.missing",
            "gtie.stock.state.cpu_small",
            "gtie.stock.state.cpu_assigned",
            "gtie.stock.state.cpu_incompatible",
            "gtie.stock.state.expired",
            "gtie.stock.cpu_bytes",
            "gtie.stock.cpu_required",
            "gtie.stock.cpu_available",
            "gtie.stock.cpu_expand",
            "gtie.stock.cpu_extra",
            "gtie.stock.renew",
            "gtie.stock.state.no_cpu",
            "gtie.stock.state.rejected",
            "gtie.stock.state.tracked",
            "gtie.stock.state.check",
            "gtie.stock.state.filled",
            "gtie.stock.state.changed",

            "gtie.stock.deliveries",
            "gtie.stock.unlisted",
            "gtie.stock.job_report",
            "gtie.stock.last_report",
            "gtie.stock.no_deliveries",
            "gtie.stock.expected",
            "gtie.stock.network_incoming",
            "gtie.stock.stock_seen",
            "gtie.stock.state.complete_short",
            "gtie.stock.check_return",
            "gtie.stock.return_hint",
            "gtie.stock.state.cancelled",
            "gtie.stock.cancel_hint",
            "gtie.stock.check_cancel",
            "gtie.stock.dismiss",
            "gtie.stock.dismiss_hint",
            "gtie.stock.delivery_wait",
            "gtie.stock.delivery_check",
            "gtie.stock.delivery_changed",
            "gtie.stock.denied",
            "gtie.stock.scope",
            "gtie.stock.sample",
            "gtie.stock.held",
            "gtie.stock.goal",
            "gtie.stock.gap",
            "gtie.stock.remove",
            "gtie.stock.help",
            "gtie.stock.choose",
            "gtie.stock.save",
            "gtie.stock.local",
            "gtie.stock.rejected",
            "gtie.stock.unknown",
            "gtie.stock.unreadable");
    }

    @Test
    public void toolFeedbackIsLocalized() throws Exception {
        for (int i = 1; i <= 4; i++)
            assertLocalized("item.gtie.monitoring_cover.guide." + i, "item.gtie.configuration_tool.guide." + i);
        assertLocalized(
            "gtie.tool.unreadable",
            "gtie.tool.unsaved",
            "gtie.place.unreadable",
            "gtie.harvest.unreadable",
            "gtie.harvest.unsaved",
            "gtie.save.failed",
            "gtie.save.recovered",
            "gtie.diagnostic.denied",
            "gtie.diagnostic.unavailable",
            "gtie.diagnostic.active",
            "gtie.diagnostic.idle",
            "gtie.tool.selected",
            "gtie.tool.shared_slots",
            "gtie.diagnostic.reporting",
            "gtie.diagnostic.missing",
            "gtie.diagnostic.place_cable",
            "gtie.diagnostic.bind_cable",
            "gtie.tool.reporting_face",
            "gtie.tool.select",
            "gtie.tool.select_at",
            "gtie.tool.other_controller",
            "gtie.tool.cover_controller",
            "gtie.tool.terminal_controller",
            "gtie.tool.terminal_limit",
            "gtie.tool.cable_limit",
            "gtie.tool.sensor_limit",
            "gtie.tool.repair_controller",
            "gtie.tool.denied",
            "gtie.tool.bound",
            "gtie.tool.link_ok",
            "gtie.tool.link_split",
            "gtie.tool.repair_one",
            "gtie.tool.repair_gap",
            "gtie.tool.repair_pair",
            "gtie.tool.repair_pair_gap",
            "gtie.tool.cable_split",
            "gtie.tool.sensors_full",
            "gtie.tool.isolated_sensor",
            "gtie.tool.unbound",
            "gtie.tool.rejected",
            "gtie.tool.sensor_status",
            "gtie.tool.sensor_reading",
            "gtie.tool.linked_faces",
            "gtie.tool.unbound_covers",
            "gtie.tool.install_cover",
            "gtie.tool.cable_faces",
            "gtie.tool.can_bind",
            "gtie.tool.reconnect",
            "gtie.tool.reconnect_pair",
            "gtie.tool.cable_none",
            "gtie.tool.cable_toward",
            "gtie.tool.sensor_stale",
            "gtie.tool.sensor_split",
            "gtie.tool.sensor_disabled",
            "gtie.tool.sensor_shortfall",
            "gtie.tool.sensor_bound",
            "gtie.tool.sensor_unbound",
            "gtie.tool.sensor_rejected",
            "gtie.tool.sensor_cable",
            "gtie.tool.updating");
    }

    @Test
    public void terminalIsLocalized() throws Exception {
        assertLocalized(
            "tile.gtie.industrial_terminal.name",
            "gtie.tool.terminal_bound",
            "gtie.tool.terminal_split",
            "gtie.tool.join_terminal_pair",
            "gtie.tool.join_cover_pair",
            "gtie.tool.pair_joined",
            "gtie.tool.join_terminal",
            "item.gtie.configuration_tool.guide.5",
            "gtie.tool.refit_cover",
            "gtie.tool.cover_group",
            "gtie.tool.covers_bound",
            "gtie.tool.cable_center",
            "gtie.tool.join_cover",
            "gtie.tool.joined",
            "gtie.tool.replace_from_device",
            "gtie.tool.repair_device",
            "gtie.tool.wall_at_limit",
            "gtie.tool.wall_cover_at_limit",
            "gtie.tool.wall_cover",
            "gtie.tool.move_controller_cover",
            "gtie.tool.move_controller_partial",
            "gtie.tool.move_endpoint_cover",
            "gtie.tool.move_via_cable",
            "gtie.tool.move_machine_cover",
            "gtie.tool.move_wall_cover",
            "gtie.tool.wall_cable",
            "gtie.tool.wall_terminal",
            "gtie.tool.controller_cable",
            "gtie.tool.controller_terminal",
            "gtie.tool.controller_cover",
            "gtie.tool.controller_one_face",
            "gtie.tool.controller_still_blocked",
            "gtie.tool.controller_freed",
            "gtie.tool.edge_repair",
            "gtie.tool.edge_pair",
            "gtie.tool.restore_pair",
            "gtie.tool.pair_restored",
            "gtie.tool.restored",
            "gtie.tool.join_cancelled",
            "gtie.tool.terminal_cable",
            "gtie.tool.terminal_gap",
            "gtie.tool.terminal_pair",
            "gtie.tool.terminal_pair_gap",
            "gtie.tool.terminal_via",
            "gtie.tool.cover_via",
            "gtie.tool.cable_first",
            "gtie.tool.cable_gap",
            "gtie.tool.sensor_pair",
            "gtie.tool.sensor_pair_gap",
            "gtie.tool.terminal_unbound",
            "gtie.tool.terminal_rejected",
            "gtie.tool.no_path",
            "gtie.tool.cables_full",
            "gtie.tool.isolated_cable",
            "gtie.tool.isolated_terminal",
            "gtie.tool.terminals_full",
            "gtie.terminal.setup",
            "gtie.terminal.rejoin",
            "gtie.terminal.split",
            "gtie.terminal.closed_split",
            "gtie.terminal.closed_rejoin",
            "gtie.terminal.denied",
            "gtie.terminal.position",
            "gtie.terminal.copy",
            "gtie.terminal.controller_at",
            "gtie.terminal.shortfall",
            "gtie.terminal.controller_disabled",
            "gtie.terminal.copy_controller",
            "gtie.terminal.find_unpowered",
            "gtie.terminal.free_slots",
            "gtie.terminal.show_unloaded",
            "gtie.terminal.offset",
            "gtie.terminal.focus",
            "gtie.terminal.focus_face",
            "gtie.terminal.copied",
            "gtie.terminal.copy_failed",
            "gtie.terminal.break_at",
            "gtie.terminal.copy_break",
            "gtie.terminal.at_break",
            "gtie.terminal.break_search",
            "gtie.terminal.focus_break",
            "gtie.terminal.focus_state",
            "gtie.terminal.focus_empty",
            "gtie.terminal.focus_charge",
            "gtie.terminal.back",
            "gtie.terminal.sample_age",
            "gtie.terminal.state",
            "gtie.terminal.energy",
            "gtie.power.reserve",
            "gtie.power.flow",
            "gtie.power.space",
            "gtie.power.save_wait",
            "gtie.power.locked",
            "gtie.terminal.empty",
            "gtie.terminal.page",
            "gtie.terminal.search",
            "gtie.terminal.search_help",
            "gtie.terminal.filter_help",
            "gtie.terminal.all",
            "gtie.terminal.all_faces",
            "gtie.terminal.face_help",
            "gtie.terminal.no_reading",
            "gtie.terminal.empty_buffer",
            "gtie.terminal.empty_buffer_help",
            "gtie.terminal.lowest_charge",
            "gtie.terminal.lowest_charge_help",
            "gtie.terminal.nearest",
            "gtie.terminal.nearest_help",
            "gtie.terminal.multi_cover",
            "gtie.terminal.multi_cover_help",
            "gtie.terminal.cover_side",
            "gtie.terminal.reset",
            "gtie.terminal.interrupted",
            "gtie.terminal.updating",
            "gtie.terminal.no_matches");
        for (Kind kind : Kind.values()) assertLocalized(
            "gtie.tool.neighbor." + kind.name()
                .toLowerCase(Locale.ROOT));
        for (Face face : Face.values()) {
            assertLocalized("gtie.terminal.face." + face.ordinal());
            assertLocalized("gtie.terminal.offset." + face.ordinal());
            assertLocalized("gtie.tool.face." + face.ordinal());
        }
        for (ControllerPower.Status status : ControllerPower.Status.values()) {
            if (status == ControllerPower.Status.UNAVAILABLE) continue;
            String name = status.name()
                .toLowerCase(Locale.ROOT);
            assertLocalized("gtie.diagnostic.mk1." + name, "gtie.terminal.mk1." + name);
        }
        for (State state : State.values()) {
            String name = state.name()
                .toLowerCase(Locale.ROOT);
            assertLocalized("gtie.terminal." + name, "gtie.terminal.help." + name);
        }
    }

    private void assertLocalized(String... keys) throws Exception {
        for (String locale : new String[] { "en_US", "ru_RU", "de_DE" }) {
            Properties names = new Properties();
            try (InputStream stream = getClass().getResourceAsStream("/assets/gtie/lang/" + locale + ".lang")) {
                assertNotNull(locale, stream);
                names.load(new InputStreamReader(stream, StandardCharsets.UTF_8));
            }
            for (String key : keys) {
                assertFalse(
                    locale + " " + key,
                    names.getProperty(key, "")
                        .trim()
                        .isEmpty());
            }
        }
    }
}
