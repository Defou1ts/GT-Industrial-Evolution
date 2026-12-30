package com.gtie.forge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import javax.imageio.ImageIO;

import org.junit.Test;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.TerminalPage.Location;

/** Validate the same resources Gradle puts on the game classpath, without starting a client. */
public final class AssetTest {

    @Test
    public void networkSpritesAreDistinctAndHaveTheRightTransparency() throws IOException {
        Set<String> pixels = new HashSet<>();
        for (String item : new String[] { "data_transceiver", "configuration_tool", "monitoring_cover",
            "control_processor", "apiary_service" }) checkSprite(pixels, "items/" + item, true);
        for (String block : new String[] { "data_cable", "industrial_terminal", "terminal_vent" })
            checkSprite(pixels, "blocks/" + block, false);
        for (String overlay : new String[] { "controller", "controller_active", "monitoring_cover", "apiary_service" })
            checkSprite(pixels, "blocks/gtie/" + overlay, true);
    }

    private static void checkSprite(Set<String> seen, String name, boolean cutout) throws IOException {
        try (InputStream stream = resource("textures/" + name + ".png")) {
            BufferedImage image = ImageIO.read(stream);
            assertNotNull(name, image);
            assertEquals(name, 16, image.getWidth());
            assertEquals(name, 16, image.getHeight());
            int[] pixels = image.getRGB(0, 0, 16, 16, null, 0, 16);
            int opaque = 0;
            for (int pixel : pixels) {
                int alpha = pixel >>> 24;
                assertTrue(name, alpha == 0 || alpha == 255);
                if (alpha == 255) opaque++;
            }
            assertTrue(name, opaque > 0);
            assertEquals(name, cutout, opaque < pixels.length);
            assertTrue("Duplicate sprite " + name, seen.add(Arrays.toString(pixels)));
        }
    }

    @Test
    public void terminalChargeDistinguishesCompactValuesWithoutOverflow() {
        assertEquals(TerminalView.compact(123000), TerminalView.compact(123999));
        assertEquals("61.5%", TerminalView.fill(123000, 200000, Locale.US));
        assertEquals("61.99%", TerminalView.fill(123999, 200000, Locale.US));
        assertEquals("99.99%", TerminalView.fill(Long.MAX_VALUE - 1, Long.MAX_VALUE, Locale.US));
        assertEquals("100%", TerminalView.fill(Long.MAX_VALUE, Long.MAX_VALUE, Locale.US));
        assertEquals("0%", TerminalView.fill(0, Long.MAX_VALUE, Locale.US));
    }

    @Test
    public void directionsUseThePlayersBlockEvenAcrossZero() {
        Location target = new Location(new Pos(0, -1, 64, 2));
        assertEquals(
            "1 WEST · 3 SOUTH · 2 UP",
            TerminalView.offset(target, 0.25, 62.9, -0.01, (face, n) -> n + " " + face));
        assertEquals(
            "2 EAST · 1 NORTH · 1 DOWN",
            TerminalView.offset(target, -2.01, 65, 3, (face, n) -> n + " " + face));
        assertEquals("0", TerminalView.offset(target, -0.01, 64, 2.99, (face, n) -> "unexpected"));
    }

    @Test
    public void languageFilesAgreeAndPreserveMessageArguments() throws IOException {
        Set<String> english = keys("en_US");
        assertEquals(english, keys("ru_RU"));
        assertEquals(english, keys("de_DE"));
    }

    private static Set<String> keys(String locale) throws IOException {
        Set<String> keys = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(resource("lang/" + locale + ".lang"), StandardCharsets.UTF_8.newDecoder()))) {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int split = line.indexOf('=');
                assertTrue(locale + " " + line, split > 0);
                String key = line.substring(0, split);
                String message = line.substring(split + 1);
                String label = locale + " " + key;
                assertTrue("Duplicate " + label, keys.add(key));
                assertFalse(
                    label,
                    message.trim()
                        .isEmpty());
                int arguments = 0;
                if (key.equals("gtie.plan.hud")) arguments = 5;
                if (key.equals("gtie.plan.phase") || key.equals("gtie.model.terraceInset")) arguments = 3;
                if (key.equals("gtie.terminal.page") || key.equals("gtie.tool.selected")
                    || key.equals("gtie.stock.scope")
                    || key.equals("gtie.bath.title")
                    || key.equals("gtie.bath.balance")
                    || key.equals("gtie.bath.output")
                    || key.equals("gtie.bath.free")
                    || key.equals("gtie.bath.result")
                    || key.equals("gtie.pair.single")
                    || key.equals("gtie.gather.source")
                    || key.equals("gtie.gather.title")
                    || key.equals("gtie.split.inlet")
                    || key.equals("gtie.supply.shared.inputs")
                    || key.equals("gtie.supply.shared.done")
                    || key.equals("gtie.supply.cycles")
                    || key.equals("gtie.supply.plan")
                    || key.equals("gtie.supply.feed")
                    || key.equals("gtie.route.title")
                    || key.equals("gtie.route.from")
                    || key.equals("gtie.route.to")
                    || key.equals("gtie.batch.source")
                    || key.equals("gtie.batch.destination")
                    || key.equals("gtie.batch.shared")
                    || key.equals("gtie.batch.split")
                    || key.equals("gtie.inlet.sum")
                    || key.equals("gtie.pair.section")
                    || key.equals("gtie.pair.balance")
                    || key.equals("gtie.pair.title")
                    || key.equals("gtie.pattern.target")
                    || key.equals("gtie.meter.flow")
                    || key.equals("gtie.meter.controller")
                    || key.equals("gtie.meter.path")
                    || key.equals("gtie.stock.me")
                    || key.equals("gtie.terminal.free_slots")
                    || key.equals("gtie.tool.sensor_reading")
                    || key.equals("gtie.diagnostic.missing")
                    || key.startsWith("gtie.diagnostic.mk1.")) arguments = 3;
                if (key.equals("gtie.apiary.armed") || key.equals("gtie.terminal.stored")
                    || key.equals("gtie.terminal.capacity")
                    || key.equals("gtie.stock.confirm")
                    || key.equals("gtie.stock.after_gap")
                    || key.equals("gtie.stock.more_inputs")
                    || key.equals("gtie.power.reserve")
                    || key.equals("gtie.gather.stock.make")
                    || key.equals("gtie.diagnostic.place_cable")
                    || key.equals("gtie.diagnostic.bind_cable")
                    || key.startsWith("gtie.terminal.mk1.")
                    || key.equals("gtie.terminal.fill")
                    || key.equals("gtie.terminal.break_at")
                    || key.equals("gtie.terminal.controller_at")
                    || key.equals("gtie.terminal.shortfall")
                    || key.equals("gtie.terminal.show_unloaded")
                    || key.equals("gtie.terminal.cover_side")
                    || key.equals("gtie.terminal.offset")
                    || key.startsWith("gtie.terminal.offset.")
                    || key.equals("gtie.terminal.sample_age")
                    || key.equals("gtie.tool.select_at")
                    || key.equals("gtie.tool.other_controller")
                    || key.equals("gtie.tool.cover_controller")
                    || key.equals("gtie.tool.terminal_controller")
                    || key.equals("gtie.tool.terminal_limit")
                    || key.equals("gtie.cable.batch")
                    || key.equals("gtie.tool.cable_limit")
                    || key.equals("gtie.tool.sensor_limit")
                    || key.equals("gtie.tool.repair_controller")
                    || key.equals("gtie.tool.sensor_status")
                    || key.equals("gtie.tool.linked_faces")
                    || key.equals("gtie.tool.unbound_covers")
                    || key.equals("gtie.tool.install_cover")
                    || key.equals("gtie.tool.cable_faces")
                    || key.equals("gtie.tool.can_bind")
                    || key.equals("gtie.tool.reconnect")
                    || key.equals("gtie.tool.isolated_cable")
                    || key.equals("gtie.tool.isolated_terminal")
                    || key.equals("gtie.tool.missing_at_limit")
                    || key.equals("gtie.tool.machine_at_limit")
                    || key.equals("gtie.tool.controller_cable")
                    || key.equals("gtie.tool.controller_terminal")
                    || key.equals("gtie.tool.release_missing_cable")
                    || key.equals("gtie.tool.release_missing_terminal")
                    || key.equals("gtie.tool.replace_cover_with_cable")
                    || key.equals("gtie.tool.replace_cover_with_terminal")
                    || key.startsWith("gtie.tool.neighbor.")
                    || key.equals("gtie.tool.cable_toward")
                    || key.equals("gtie.tool.sensor_stale")
                    || key.equals("gtie.tool.sensor_split")
                    || key.equals("gtie.tool.cable_split")
                    || key.equals("gtie.tool.terminal_split")
                    || key.equals("gtie.tool.repair_one")
                    || key.equals("gtie.tool.repair_gap")
                    || key.equals("gtie.tool.join_terminal")
                    || key.equals("gtie.tool.join_cover")
                    || key.equals("gtie.tool.replace_from_device")
                    || key.equals("gtie.tool.wall_cable")
                    || key.equals("gtie.tool.wall_at_limit")
                    || key.equals("gtie.tool.wall_terminal")
                    || key.equals("gtie.tool.edge_repair")
                    || key.equals("gtie.tool.repair_device")
                    || key.equals("gtie.bath.allow")
                    || key.equals("gtie.bath.choose")
                    || key.equals("gtie.bath.allowed")
                    || key.equals("gtie.batch.onlyPress")
                    || key.equals("gtie.batch.onlyMill")
                    || key.equals("gtie.batch.load")
                    || key.equals("gtie.batch.approveTotals")
                    || key.equals("gtie.batch.short")
                    || key.equals("gtie.batch.inletStock")
                    || key.equals("gtie.series.max")
                    || key.equals("gtie.batch.deposit")
                    || key.equals("gtie.batch.deposited")
                    || key.equals("gtie.batch.collect")
                    || key.equals("gtie.batch.pickedUp")
                    || key.equals("gtie.batch.afterPickup")
                    || key.equals("gtie.batch.excess")
                    || key.equals("gtie.line.extra")
                    || key.equals("gtie.line.readyCount")
                    || key.equals("gtie.line.pendingCount")
                    || key.equals("gtie.batch.pocket")
                    || key.equals("gtie.batch.bring")
                    || key.equals("gtie.batch.make")
                    || key.equals("gtie.batch.runs")
                    || key.equals("gtie.batch.left")
                    || key.equals("gtie.batch.remaining")
                    || key.equals("gtie.inlet.limit")
                    || key.equals("gtie.pair.surplus")
                    || key.equals("gtie.pair.feed")
                    || key.equals("gtie.route.both")
                    || key.equals("gtie.supply.preset.confirm")
                    || key.equals("gtie.route.confirm")
                    || key.equals("gtie.route.done")
                    || key.equals("gtie.pair.loaded")
                    || key.equals("gtie.pair.bend")
                    || key.equals("gtie.pair.wire")
                    || key.equals("gtie.pattern.plate_scope")
                    || key.equals("gtie.pattern.me_scope")
                    || key.equals("gtie.pattern.me_input")
                    || key.equals("gtie.pattern.me_yield")
                    || key.equals("gtie.pattern.debits")
                    || key.equals("gtie.pattern.stock")
                    || key.equals("gtie.pattern.title")
                    || key.equals("gtie.pattern.place_at")
                    || key.equals("gtie.pattern.supply_site")
                    || key.equals("gtie.pattern.check_site")
                    || key.equals("gtie.pattern.ready")
                    || key.equals("gtie.pattern.blanks")
                    || key.equals("gtie.pattern.plate_cost")
                    || key.equals("gtie.pattern.encode")
                    || key.equals("gtie.pattern.layout_free")
                    || key.equals("gtie.pattern.layout_count")
                    || key.equals("gtie.pattern.confirm")
                    || key.equals("gtie.meter.deficit")
                    || key.equals("gtie.tool.terminal_cable")
                    || key.equals("gtie.tool.terminal_gap")
                    || key.equals("gtie.tool.cable_first")
                    || key.equals("gtie.tool.cable_gap")
                    || key.equals("gtie.tool.sensor_shortfall")
                    || key.equals("gtie.tool.sensor_cable")
                    || key.equals("gtie.harvest.controller")
                    || key.equals("gtie.harvest.recipe")
                    || key.equals("gtie.survey.scanning")
                    || key.equals("gtie.plan.outlet")
                    || key.equals("gtie.plan.service")
                    || key.equals("gtie.plan.estimate")
                    || key.equals("gtie.plan.later")
                    || key.equals("gtie.model.trimPassDone")
                    || key.equals("gtie.model.pairSector")
                    || key.equals("gtie.model.pairDone")
                    || key.equals("gtie.model.paneNumber")
                    || key.equals("gtie.model.bedLift")
                    || key.equals("gtie.harvest.charge")) arguments = 1;
                if (key.equals("gtie.apiary.reserve") || key.equals("gtie.diagnostic.active")
                    || key.equals("gtie.plan.sides")
                    || key.equals("gtie.diagnostic.idle")
                    || key.equals("gtie.diagnostic.energy_stall")
                    || key.equals("gtie.terminal.help.precharge")
                    || key.equals("gtie.bath.confirm")
                    || key.equals("gtie.bath.limit")
                    || key.equals("gtie.preset.apply")
                    || key.equals("gtie.preset.saved")
                    || key.equals("gtie.batch.exchange")
                    || key.equals("gtie.batch.exchanged")
                    || key.equals("gtie.batch.refill")
                    || key.equals("gtie.batch.sharedPreset")
                    || key.equals("gtie.batch.cycles")
                    || key.equals("gtie.batch.goal")
                    || key.equals("gtie.batch.stock")
                    || key.equals("gtie.batch.single")
                    || key.equals("gtie.pair.transferred")
                    || key.equals("gtie.pair.shared")
                    || key.equals("gtie.timing.stack")
                    || key.equals("gtie.short.full")
                    || key.equals("gtie.short.funded")
                    || key.equals("gtie.portion.run")
                    || key.equals("gtie.portion.left")
                    || key.equals("gtie.split.confirm")
                    || key.equals("gtie.split.done")
                    || key.equals("gtie.gather.done")
                    || key.equals("gtie.gather.stock.total")
                    || key.equals("gtie.supply.preset.both")
                    || key.equals("gtie.supply.preset")
                    || key.equals("gtie.supply.both")
                    || key.equals("gtie.route.next")
                    || key.equals("gtie.model.streetLater")
                    || key.equals("gtie.model.branchPlan")
                    || key.equals("gtie.pair.cost")
                    || key.equals("gtie.pair.return")
                    || key.equals("gtie.pair.confirm")
                    || key.equals("gtie.pair.result")
                    || key.equals("gtie.pattern.pair_cost")
                    || key.equals("gtie.pattern.location")
                    || key.equals("gtie.pattern.picked")
                    || key.equals("gtie.pattern.partial")
                    || key.equals("gtie.pattern.result")
                    || key.equals("gtie.meter.storage")
                    || key.equals("gtie.meter.split")
                    || key.equals("gtie.stock.batch")
                    || key.equals("gtie.stock.yield")
                    || key.equals("gtie.stock.cpu_bytes")
                    || key.equals("gtie.stock.delivery")
                    || key.equals("gtie.power.flow")
                    || key.equals("gtie.power.space")
                    || key.equals("gtie.diagnostic.reporting")
                    || key.equals("gtie.tool.reporting_face")
                    || key.equals("gtie.tool.shared_slots")
                    || key.equals("gtie.tool.join_terminal_pair")
                    || key.equals("gtie.tool.join_cover_pair")
                    || key.equals("gtie.tool.terminal_pair")
                    || key.equals("gtie.tool.terminal_pair_gap")
                    || key.equals("gtie.tool.sensor_pair_gap")
                    || key.equals("gtie.tool.repair_pair_gap")
                    || key.equals("gtie.tool.reconnect_pair")
                    || key.equals("gtie.tool.terminal_via")
                    || key.equals("gtie.tool.cover_via")
                    || key.equals("gtie.tool.isolated_sensor")
                    || key.equals("gtie.tool.missing_cover_at_limit")
                    || key.equals("gtie.tool.wall_cover_at_limit")
                    || key.equals("gtie.tool.bare_face_at_limit")
                    || key.equals("gtie.tool.controller_cover")
                    || key.equals("gtie.tool.controller_one_face")
                    || key.equals("gtie.tool.wall_cover")
                    || key.equals("gtie.tool.refit_cover")
                    || key.equals("gtie.tool.release_missing_cover")
                    || key.equals("gtie.tool.move_cover")
                    || key.equals("gtie.tool.move_controller_cover")
                    || key.equals("gtie.tool.move_controller_partial")
                    || key.equals("gtie.tool.move_endpoint_cover")
                    || key.equals("gtie.tool.move_via_cable")
                    || key.equals("gtie.tool.move_machine_cover")
                    || key.equals("gtie.tool.move_wall_cover")
                    || key.equals("gtie.tool.edge_pair")
                    || key.equals("gtie.tool.restore_pair")
                    || key.equals("gtie.tool.repair_pair")
                    || key.equals("gtie.tool.cover_group")
                    || key.equals("gtie.tool.sensor_pair")) arguments = 2;
                String[] values = new String[arguments];
                for (int i = 0; i < arguments; i++) values[i] = "<arg" + i + ">";
                String rendered = String.format(Locale.ROOT, message, (Object[]) values);
                for (String value : values) {
                    assertTrue(label, rendered.contains(value));
                    assertEquals(label, rendered.indexOf(value), rendered.lastIndexOf(value));
                }
            }
        }
        return keys;
    }

    private static InputStream resource(String name) {
        InputStream stream = AssetTest.class.getResourceAsStream("/assets/gtie/" + name);
        assertNotNull(name, stream);
        return stream;
    }
}
