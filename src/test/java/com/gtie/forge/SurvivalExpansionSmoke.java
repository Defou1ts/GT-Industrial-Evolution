package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;
import static com.gtie.forge.SurvivalClientSmoke.translated;
import static com.gtie.forge.SurvivalFilterSmoke.button;
import static com.gtie.forge.SurvivalFilterSmoke.press;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.drawable.text.RichText;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.RichTooltip;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.forge.TerminalUI.PageSync;

import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Keep the owner's repaired terminal open while the integrated server supplies a second level. */
final class SurvivalExpansionSmoke {

    private final SurvivalPageNetwork branch;
    private final EntityPlayerMP owner;
    private final BaseMetaTileEntity base;
    private final SurvivalQuestSmoke quests;
    private final IndustrialNetwork network;
    private final MTEIndustrialController root;
    private int step;
    private List<Node> expanded;
    private volatile boolean sawDuplicate;
    private boolean expectingDiagnostic;

    SurvivalExpansionSmoke(EntityPlayerMP player, BaseMetaTileEntity controller, TerminalTile terminal,
        SurvivalQuestSmoke quests) {
        branch = new SurvivalPageNetwork(player, controller, terminal);
        owner = player;
        base = controller;
        this.quests = quests;
        network = terminal.network();
        root = (MTEIndustrialController) controller.getMetaTileEntity();
    }

    // Server only, after polling and a verified MK I debit. Each topology edit clears the reading cache.
    void tick() {
        branch.checkWindow();
        int current = step++;
        if (current < 7) branch.extend(current);
        if (current == 7 || current == 8) branch.extendWest(current - 7);
        if (current >= 25 && current < 31) branch.connect(current - 25);
        if (current == 31) branch.duplicateFace();
        if (sawDuplicate && network.sensorCount() == 8) {
            check(reportingHosts() == 7, "eight sensors reporting from seven hosts");
            diagnose(7);
            quests.checkExpansion(false);
            branch.connect(6);
            check(reportingHosts() == 0, "cached readings after eighth host binding");
        }
        int reporting = reportingHosts();
        boolean ready = reporting == 8;
        check(root.hasExpandedNetwork(network.owner()) == ready, "distinct reporting hosts");
        quests.checkExpansion(ready);
        if (ready && expanded == null) {
            check(sawDuplicate && network.sensorCount() == 9, "missing duplicate-face control");
            diagnose(8);
            expanded = network.boundNodes();
            System.out.println("GTIE Survival: expansion task on first eight distinct fresh readings");
        }
        if (expanded != null) check(ready, "lost powered expansion");
    }

    private void diagnose(int expected) {
        expectingDiagnostic = true;
        owner.addChatComponentMessage(ToolSmoke.checkReporting(base, owner.getGameProfile(), expected));
        check(!expectingDiagnostic, "missing MK I click");
    }

    boolean diagnosticClick(PlayerInteractEvent event) {
        if (!expectingDiagnostic) return false;
        check(
            event.entityPlayer instanceof FakePlayer && network.owner()
                .equals(event.entityPlayer.getUniqueID())
                && event.entityPlayer.isSneaking()
                && event.entityPlayer.getHeldItem()
                    .getItem() == GtieMod.configurationTool
                && event.world == base.getWorld()
                && event.x == base.xCoord
                && event.y == base.yCoord
                && event.z == base.zCoord
                && event.face == ForgeDirection.UP.ordinal(),
            "unexpected diagnostic click");
        expectingDiagnostic = false;
        return true;
    }

    private int reportingHosts() {
        Set<Pos> reporting = new HashSet<>();
        long tick = GtieMod.TELEMETRY.tick();
        int maxAge = (network.sensorCount() - 1) / IndustrialNetwork.READS_PER_TICK;
        for (Node node : network.boundNodes()) {
            if (node.kind != Kind.SENSOR) continue;
            Snapshot sample = network.snapshot(node.id, tick);
            if (sample.state == State.WAITING && sample.reading == null) continue;
            check(
                sample.state == State.IDLE && sample.reading != null
                    && sample.tick <= tick
                    && tick - sample.tick <= maxAge
                    && sample.reading.storedEU
                        == (node.pos.y == network.controllerPosition().y ? SurvivalRecipeSmoke.FINAL : 128)
                    && sample.reading.capacityEU == SurvivalPowerSmoke.MACHINE_CAPACITY,
                "paid branch reading");
            reporting.add(node.pos);
        }
        return reporting.size();
    }

    List<Node> declarations() {
        check(expanded != null, "no powered expansion");
        return expanded;
    }

    // Client only. After the unfiltered control, isolate each cover at the same address.
    private boolean selectFace(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, String address) {
        if (message.sequence >= 8) return sharedCovers(window, sync, message, address);
        if (message.sequence == 0) {
            press(button(window, translated("all")), 1);
            press(button(window, translated("all_faces")), 1);
            press(button(window, translated("face.5")), 1);
            check(
                SurvivalFilterSmoke.typeCoordinates(window, sync, address)
                    .onKeyPressed('\r', Keyboard.KEY_RETURN) == Interactable.Result.SUCCESS,
                "filter exact XYZ");
            return false;
        }
        if (message.sequence == 3 || message.sequence == 7) {
            button(window, translated("all_faces"));
            check(message.page.total == 9 && message.page.rows.get(7).face == 4, "both faces after reset");
            if (message.sequence == 3) {
                SurvivalPagesSmoke.follow(window, sync, 7, "focus");
                return false;
            }
            System.out.println("GTIE PASS: WEST and NORTH isolated at " + address + ", reset to nine covers");
            System.out.println("GTIE PASS: position focus 9 -> 2 -> WEST -> 2 -> 9, " + translated("focus_face"));
            for (String name : new String[] { "all", "no_reading", "empty_buffer", "lowest_charge", "nearest" })
                press(button(window, translated(name)), 1);
            SurvivalFilterSmoke.blank(window, "updating");
            return false;
        }
        if (message.sequence >= 4) {
            boolean west = message.sequence == 5;
            check(
                sync.feed.query()
                    .equals(
                        TerminalQuery
                            .select(address, TerminalQuery.Filter.ALL, west ? IndustrialNetwork.Face.WEST : null))
                    && message.page.total == (west ? 1 : 2)
                    && message.page.rows.get(0).face == (west ? 4 : 2)
                    && (west || message.page.rows.get(1).face == 4),
                "follow west cover and return to both faces");
            for (Row row : message.page.rows) check(
                address.equals(row.coordinates()) && row.state == State.NO_POWER && !row.hasReading(),
                "focus leaked a different host or reading");
            if (message.sequence == 6) SurvivalFilterSmoke.reset(window, sync);
            else SurvivalPagesSmoke.follow(window, sync, west ? 0 : 1, west ? "focus" : "focus_face");
            return false;
        }
        int face = message.sequence == 1 ? 4 : 2;
        button(window, translated("no_reading"));
        check(message.page.total == 1, "unique face");
        Row row = message.page.rows.get(0);
        check(
            address.equals(row.coordinates()) && row.face == face
                && row.state == State.NO_POWER
                && row.stored == -1
                && row.capacity == -1,
            "combined face, state and coordinate filters");
        if (face == 4) {
            press(button(window, translated("face.4")), 1);
            press(button(window, translated("face.3")), 1);
            SurvivalFilterSmoke.blank(window, "updating");
        } else {
            button(window, translated("face.2"));
            SurvivalFilterSmoke.reset(window, sync);
        }
        return false;
    }

    private boolean sharedCovers(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, String address) {
        check(message.slots.sensors == 23 && message.slots.unloadedSensors == 0, "nine reservations unchanged");
        String label = translated("multi_cover");
        if (message.sequence == 10) {
            check(
                message.page.total == 9 && sync.feed.query()
                    .equals(TerminalQuery.ALL),
                "shared filter reset");
            System.out.println("GTIE PASS: shared covers 9 -> 2 -> WEST -> 9, " + label);
            return true;
        }
        boolean west = message.sequence == 9;
        RichTooltip tooltip = button(window, label).getTooltip();
        tooltip.buildTooltip();
        check(
            Minecraft.getMinecraft().fontRenderer.getStringWidth(label) <= 88 && tooltip.isAutoUpdate()
                && ((RichText) tooltip.getRichText()).getAsStrings()
                    .contains(translated("multi_cover_help")),
            "localized shared cover label and hint");
        check(
            sync.feed.query()
                .equals(
                    TerminalQuery
                        .select("", TerminalQuery.Filter.MULTI_COVER, west ? IndustrialNetwork.Face.WEST : null))
                && message.page.total == (west ? 1 : 2)
                && message.page.rows.get(0).face == (west ? 4 : 2)
                && (west || message.page.rows.get(1).face == 4),
            "match shared positions before face selection");
        for (Row row : message.page.rows) check(
            address.equals(row.coordinates()) && row.state == State.NO_POWER && row.stored == -1 && row.capacity == -1,
            "shared unpowered face without old EU");
        if (west) SurvivalFilterSmoke.reset(window, sync);
        else {
            press(button(window, translated("all_faces")), 1);
            press(button(window, translated("face.5")), 1);
            SurvivalFilterSmoke.blank(window, "updating");
        }
        return false;
    }

    // Two distinct packets per stage, same window and no filter.
    private TerminalProtocol previous;
    private int duplicatePages, expandedPages, coldPages;
    private int nextProgress = 7;

    // The server forwards the tool result so the client can keep the same read-only terminal open.
    void chat(String text) {
        String progress = I18n.format("gtie.diagnostic.reporting", nextProgress, 8);
        if (!text.endsWith(progress)) return;
        check(!text.contains("gtie.") && progress.contains(nextProgress + "/8"), "localized live progress");
        System.out.println("GTIE PASS: localized MK I progress " + progress);
        nextProgress++;
    }

    boolean observe(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, int x, int y, int z,
        boolean depleted) {
        if (coldPages >= 2 && depleted && !SurvivalClientSmoke.KIT)
            return selectFace(window, sync, message, x + " " + (y + 1) + " " + z);
        int count = message.page.total;
        check(message.sequence == 0 && count >= 1 && count <= 9 && message.page.rows.size() == count, "branch bounds");
        if (message == previous) return depleted && coldPages >= 2;
        previous = message;
        List<String> labels = SurvivalClientSmoke.labels(window);
        int header = labels.indexOf(translated("energy"));
        check(header >= 0, "energy column");
        boolean waiting = false;
        boolean cold = message.page.rows.get(0).state == State.NO_POWER;
        for (int i = 0; i < count; i++) {
            Row row = message.page.rows.get(i);
            // The west cover repeats the first upper host immediately before the final north cover.
            int dx = i == 0 || i == 7 ? 0 : i == 8 ? 6 : i - 1;
            int face = (i == 7 ? ForgeDirection.WEST : ForgeDirection.NORTH).ordinal();
            check(
                row.x == x + dx && row.y == y + (i == 0 ? 0 : 1) && row.z == z && row.face == face,
                "branch row " + i);
            boolean pending = row.state == State.WAITING;
            waiting |= pending;
            int eu = i == 0 ? SurvivalRecipeSmoke.FINAL : 128;
            check(
                row.state == (cold ? State.NO_POWER : pending ? State.WAITING : State.IDLE)
                    && row.stored == (cold || pending ? -1 : eu)
                    && row.capacity == (cold || pending ? -1 : SurvivalPowerSmoke.MACHINE_CAPACITY),
                "branch EU " + i);
            int cell = header + 1 + 3 * i;
            String position = row.x + " " + row.y + " " + row.z + " " + translated("face." + face);
            check(
                labels.get(cell)
                    .trim()
                    .replaceAll(" +", " ")
                    .equals(position)
                    && labels.get(cell + 1)
                        .equals(translated(cold ? "no_power" : pending ? "waiting" : "idle"))
                    && labels.get(cell + 2)
                        .equals(cold || pending ? "" : eu + " / 8192"),
                "branch labels " + i);
        }
        if (cold) {
            check(nextProgress == 9, "missing live progress in client chat");
            check(count == 9 && expandedPages >= 2, "lost power before expansion");
            if (++coldPages == 2) System.out.println("GTIE Survival: two NO_POWER pages with nine blank EU cells");
            return coldPages >= 2 && depleted && SurvivalClientSmoke.KIT;
        }
        check(coldPages == 0, "unexpected restart");
        if (waiting) return false;
        if (count == 8 && ++duplicatePages == 2) {
            System.out.println("GTIE Survival: eight sensors on seven machines, no expansion");
            sawDuplicate = true;
        }
        if (count == 9 && ++expandedPages == 2)
            System.out.println("GTIE Survival: nine sensors on eight machines in repaired terminal");
        return false;
    }
}
