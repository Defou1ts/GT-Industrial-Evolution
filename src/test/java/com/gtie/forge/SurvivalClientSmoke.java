package com.gtie.forge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.screen.ModularContainer;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.gtie.domain.ControllerPower;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Snapshot;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** Only the integrated server supplies the site and items. The client aims and presses ordinary keys. */
@SideOnly(Side.CLIENT)
public final class SurvivalClientSmoke {

    private static final String PROFILE = System.getProperty("gtie.questProfile", "");
    static final boolean PROCESSOR_INPUT = PROFILE.equals("kit-processor-input");
    static final boolean TERMINAL_INPUT = PROCESSOR_INPUT || PROFILE.equals("kit-terminal-input");
    static final boolean CONTROLLER_INPUT = TERMINAL_INPUT || PROFILE.equals("kit-controller-input");
    static final boolean LV_INPUT = CONTROLLER_INPUT || PROFILE.equals("kit-lv-input");
    static final boolean CABLE_INPUT = LV_INPUT || PROFILE.equals("kit-cable-input");
    static final boolean ALL_WINDOWS = CABLE_INPUT || PROFILE.equals("kit-all-ui");
    static final boolean LV_WINDOWS = ALL_WINDOWS || PROFILE.equals("kit-lv-ui");
    static final boolean CABLE_WINDOW = LV_WINDOWS || PROFILE.equals("kit-cable-ui");
    static final boolean BOTH_WINDOWS = CABLE_WINDOW || PROFILE.equals("kit-parts-ui");
    static final boolean WINDOW = BOTH_WINDOWS || PROFILE.equals("kit-window");
    static final boolean STORAGE = PROFILE.equals("kit-storage");
    static final boolean KIT = WINDOW || STORAGE
        || PROFILE.equals("kit")
        || PROFILE.equals("kit-repair")
        || PROFILE.equals("kit-expand");
    static final boolean EXPAND = PROFILE.equals("expand") || PROFILE.equals("kit-expand");
    static final boolean REPAIR = EXPAND || PROFILE.equals("repair") || PROFILE.equals("kit-repair");
    private static final int TERMINAL_X = REPAIR ? -1 : 1, TERMINAL_Z = REPAIR ? -1 : 0;
    private static final boolean PAGES = Boolean.getBoolean("gtie.survivalPages");
    private static final String WORLD = "gtie-survival";
    static final int COVER = 4, MK = 5, CABLE = 6, TERMINAL = 7, TOOL = 8;
    private static final int Y = 128;

    private enum Action {

        PLACE_MK(-1, MK, Y - 1),
        PLACE_CABLE(0, CABLE, Y - 1),
        PLACE_TERMINAL(TERMINAL_X, TERMINAL_Z, TERMINAL, Y - 1),
        OPEN_UNBOUND(TERMINAL_X, TERMINAL_Z, MK, Y),
        LOCATE_TERMINAL(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        LOCATE_MK(0, TOOL, Y),
        LOCATE_COVER(0, TOOL, Y + 1),
        OTHER_BEFORE_BRIDGE(-2, TOOL, Y),
        FIND_COVER_BRIDGE(0, TOOL, Y + 1),
        FIND_TERMINAL_BRIDGE(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        COVER_AT_LIMIT(0, TOOL, Y + 1),
        TERMINAL_AT_LIMIT(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        SELECT(-1, TOOL, Y),
        BIND_EARLY(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        COVER_GAP(0, TOOL, Y + 2),
        CABLE_GAP(0, TOOL, Y + 1),
        TERMINAL_GAP(0, TOOL, Y + 2),
        BIND_CABLE(0, TOOL, Y),
        BIND_UPPER(0, TOOL, Y + 1),
        BIND_BRANCH(0, TOOL, Y + 2),
        REPAIR_TERMINAL(0, TOOL, Y + 2),
        REPAIR_COVER(1, TOOL, Y + 1),
        CHECK_PAIR_ROOT(-1, TOOL, Y),
        REPAIR_LOWER(0, TOOL, Y),
        CHECK_FEED(0, TOOL, Y),
        CHECK_REMAINING(0, TOOL, Y + 2),
        REPAIR_UPPER(0, TOOL, Y + 1),
        CHECK_EXTENSION(0, TOOL, Y),
        OTHER_BEFORE_TERMINAL(-2, TOOL, Y),
        FIND_TERMINAL_FEED(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        SELECT_TERMINAL_FEED(-1, TOOL, Y),
        BIND_TERMINAL(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        OPEN_EMPTY(TERMINAL_X, TERMINAL_Z, MK, Y),
        PROBE(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        OTHER_BEFORE_REPAIR(-2, TOOL, Y),
        FIND_REPAIR_FEED(0, TOOL, Y),
        REPAIR_AT_LIMIT(0, TOOL, Y),
        CHECK_ROOT(-1, TOOL, Y),
        RECONNECT(0, TOOL, Y),
        INSTALL(0, 1, COVER, Y),
        FIND_COVER(0, 1, TOOL, Y),
        CHECK_FULL(0, TOOL, Y),
        BIND_FULL(0, 1, TOOL, Y),
        FIND_ISOLATED(0, 1, TOOL, Y),
        FREE_ISOLATED(1, TOOL, Y + 1),
        CHECK_COVER(0, TOOL, Y),
        CHOOSE_OTHER(-2, TOOL, Y),
        TRACE_FEED(0, 1, TOOL, Y),
        SELECT_FEED(-1, TOOL, Y),
        BIND_SENSOR(0, 1, TOOL, Y),
        PROBE_CABLE(0, TOOL, Y),
        CABLE_LIMIT(0, TOOL, Y + 1),
        FREE_CABLE(0, TOOL, Y + 2),
        RETRY_CABLE(0, TOOL, Y + 1),
        TERMINAL_LIMIT(0, TOOL, Y + 1),
        FREE_TERMINAL(0, TOOL, Y + 2),
        RETRY_TERMINAL(0, TOOL, Y + 1),
        SELECT_OTHER(-2, TOOL, Y),
        TRACE_COVER(0, 1, TOOL, Y),
        TRACE_CABLE(0, TOOL, Y),
        TRACE_TERMINAL(TERMINAL_X, TERMINAL_Z, TOOL, Y),
        RESELECT(-1, TOOL, Y),
        OPEN_SENSOR(TERMINAL_X, TERMINAL_Z, MK, Y),
        PROBE_SENSOR(0, 1, TOOL, Y),
        PROBE_DRAINED(0, 1, TOOL, Y),
        REPLACE(0, CABLE, Y - 1),
        REBIND(0, TOOL, Y),
        REOPEN(TERMINAL_X, TERMINAL_Z, MK, Y);

        final int offset, depth, slot, y;

        Action(int offset, int slot, int y) {
            this(offset, 0, slot, y);
        }

        Action(int offset, int depth, int slot, int y) {
            this.offset = offset;
            this.depth = depth;
            this.slot = slot;
            this.y = y;
        }

        boolean onMachine() {
            return this == INSTALL || this == FIND_COVER
                || this == BIND_FULL
                || this == FIND_ISOLATED
                || this == TRACE_FEED
                || this == BIND_SENSOR
                || this == TRACE_COVER
                || this == PROBE_SENSOR
                || this == PROBE_DRAINED;
        }

        boolean sneak() {
            return this == INSTALL || this == FIND_COVER
                || this == FREE_ISOLATED
                || this == FREE_CABLE
                || this == FREE_TERMINAL;
        }
    }

    private static final List<Action> ACTIONS = actions();

    private static List<Action> actions() {
        List<Action> actions = new ArrayList<>(Arrays.asList(Action.values()));
        if (!REPAIR) actions.subList(actions.indexOf(Action.REPLACE), actions.size())
            .clear();
        // Only the basic placement profile tests initial setup and loss of the terminal link.
        if (SurvivalPowerSmoke.RECIPE || PAGES || Boolean.getBoolean("gtie.survivalNei")) {
            actions.remove(Action.OPEN_UNBOUND);
            actions.subList(actions.indexOf(Action.LOCATE_TERMINAL), actions.indexOf(Action.SELECT))
                .clear();
            actions.remove(Action.BIND_EARLY);
            actions.remove(Action.COVER_GAP);
            actions.remove(Action.CABLE_GAP);
            actions.remove(Action.TERMINAL_GAP);
            actions.subList(actions.indexOf(Action.BIND_UPPER), actions.indexOf(Action.BIND_TERMINAL))
                .clear();
            actions.subList(actions.indexOf(Action.PROBE), actions.indexOf(Action.RECONNECT))
                .clear();
            actions.subList(actions.indexOf(Action.PROBE_CABLE), actions.indexOf(Action.OPEN_SENSOR))
                .clear();
            actions.remove(Action.PROBE_SENSOR);
            actions.remove(Action.PROBE_DRAINED);
            actions.remove(Action.RECONNECT);
            actions.remove(Action.FIND_COVER);
            actions.remove(Action.CHECK_FULL);
            actions.remove(Action.BIND_FULL);
            actions.remove(Action.FIND_ISOLATED);
            actions.remove(Action.FREE_ISOLATED);
            actions.remove(Action.CHECK_COVER);
            actions.subList(actions.indexOf(Action.CHOOSE_OTHER), actions.indexOf(Action.BIND_SENSOR))
                .clear();
        }
        return actions;
    }

    private volatile boolean setupHint, cutRequested, located;
    private boolean checkingCover;
    private volatile boolean probeReady;
    private volatile int liveHints, drainedHints, fullProbes, coverOptions;
    private int probeTicks;
    private volatile int closeHints, fullHints, cableHints, pathHints, extensions, unboundCovers;
    private volatile int firstHints, pairHints, controllerHints, startOptions;
    private volatile int terminalHints, terminalLookups, coverLookups;
    private volatile int otherControllerHints, feedHints;
    private volatile int terminalFeeds, repairFeeds;
    private volatile int pairOptions, limitRepairs;
    private volatile int terminalBridges, coverBridges;
    private volatile int terminalAlternatives, coverAlternatives;
    private List<Node> secondReservations;
    private UUID upperId, branchId;
    private Node branchSensor;
    private Object branchBinding;
    private volatile int terminalRepairs, coverRepairs, remainingHints;
    private volatile int feedRepairs, rootRepairs;
    private final List<Node> reservedSensors = new ArrayList<>();
    private final SurvivalSlotsSmoke slots = new SurvivalSlotsSmoke();
    private SlotRecoverySmoke recovery;
    private volatile int cableSlots, terminalSlots, sensorSlots;
    private Node isolatedCover;
    private UUID disconnectedCable;
    private Object originalBinding;
    private UUID unboundId;

    private int repairDiagnostics, pickaxeHints, wrenchHints, monitorHints;

    private void checkRepairDiagnostic(String text) {
        if (text.equals(I18n.format("gtie.harvest.pickaxe")) && !text.contains("gtie.")) pickaxeHints++;
        if (text.equals(I18n.format("gtie.harvest.wrench")) && !text.contains("gtie.")) wrenchHints++;
        if (text.equals(I18n.format("gtie.harvest.monitor")) && !text.contains("gtie.")) monitorHints++;
        if (repairDiagnostics >= 2 || !text.endsWith(I18n.format("gtie.diagnostic.reporting", 0, 8))) return;
        String host = I18n.format(
            "gtie.diagnostic.missing",
            x + " " + Y + " " + (z + 1),
            I18n.format("gtie.tool.face.2"),
            translated("disconnected"));
        String action = I18n.format(
            repairDiagnostics == 0 ? "gtie.diagnostic.place_cable" : "gtie.diagnostic.bind_cable",
            x + " " + Y + " " + z);
        check(!text.contains("gtie.") && text.contains(host + " " + action), "localized repair diagnostic " + text);
        repairDiagnostics++;
        System.out.println("GTIE PASS: localized MK I repair " + host + " " + action);
    }

    @SubscribeEvent
    public void chat(ClientChatReceivedEvent event) {
        if (event.message == null) return;
        if (REPAIR) checkRepairDiagnostic(event.message.getUnformattedText());
        if (EXPAND && repair.expansion != null) repair.expansion.chat(event.message.getUnformattedText());
        if (!ACTIONS.contains(Action.OPEN_UNBOUND)) return;
        String text = event.message.getUnformattedText();
        if (text.equals(I18n.format("gtie.terminal.setup")) && !text.equals("gtie.terminal.setup")) setupHint = true;
        String position = x + " " + Y + " " + z;
        String mk = (x - 1) + " " + Y + " " + z;
        if (sent > 0 && text.contains(mk) && text.contains(position)) {
            Action action = ACTIONS.get(sent - 1);
            if (action == Action.LOCATE_TERMINAL && text.equals(I18n.format("gtie.tool.terminal_via", mk, position))) {
                terminalLookups++;
                System.out.println("GTIE PASS: localized terminal lookup " + text);
            }
            if (action == Action.LOCATE_COVER && text.equals(I18n.format("gtie.tool.cover_via", mk, position))) {
                coverLookups++;
                System.out.println("GTIE PASS: localized cover lookup " + text);
            }
            if (action == Action.FIND_TERMINAL_BRIDGE
                && text.equals(I18n.format("gtie.tool.terminal_via", mk, position))) {
                terminalBridges++;
                System.out.println("GTIE PASS: localized terminal bridge " + text);
            }
            if (action == Action.FIND_COVER_BRIDGE && text.equals(I18n.format("gtie.tool.cover_via", mk, position))) {
                coverBridges++;
                System.out.println("GTIE PASS: localized cover bridge " + text);
            }
            if (action == Action.TERMINAL_AT_LIMIT && !text.contains("gtie.")
                && text.equals(
                    I18n.format("gtie.tool.terminal_limit", I18n.format("gtie.tool.terminal_via", mk, position)))) {
                terminalAlternatives++;
                System.out.println("GTIE PASS: localized fifth terminal " + text);
            }
            if (action == Action.COVER_AT_LIMIT && !text.contains("gtie.")
                && text
                    .equals(I18n.format("gtie.tool.sensor_limit", I18n.format("gtie.tool.cover_via", mk, position)))) {
                coverAlternatives++;
                System.out.println("GTIE PASS: localized sensor alternative " + text);
            }
        }
        if (text.equals(I18n.format("gtie.tool.terminal_controller", mk)) && text.contains(mk)) {
            terminalFeeds++;
            System.out.println("GTIE PASS: localized terminal feed " + text);
        }
        if (text.equals(I18n.format("gtie.tool.repair_controller", mk)) && text.contains(mk)) {
            repairFeeds++;
            System.out.println("GTIE PASS: localized repair feed " + text);
        }
        if (text.contains(mk) && text.contains("256")
            && !text.contains("gtie.")
            && text.equals(I18n.format("gtie.tool.cable_limit", I18n.format("gtie.tool.repair_controller", mk)))) {
            limitRepairs++;
            System.out.println("GTIE PASS: localized cable limit repair " + text);
        }
        if (text.equals(I18n.format("gtie.tool.cover_controller", mk)) && text.contains(mk)) {
            feedHints++;
            System.out.println("GTIE PASS: localized cover feed " + text);
        }
        if (text.equals(I18n.format("gtie.tool.other_controller", mk)) && text.contains(mk)) {
            otherControllerHints++;
            System.out.println("GTIE PASS: localized other controller " + ACTIONS.get(sent - 1) + " " + text);
        }
        if (sent > 0 && ACTIONS.get(sent - 1) == Action.LOCATE_MK
            && text.equals(I18n.format("gtie.tool.select_at", mk))
            && text.contains(mk)) {
            controllerHints++;
            System.out.println("GTIE PASS: localized new cable lookup " + text);
        }
        String eastCable = I18n.format("gtie.tool.neighbor.cable", I18n.format("gtie.tool.face.5"));
        String selected = I18n.format("gtie.tool.selected", 256, 32, 4) + " · "
            + I18n.format("gtie.tool.can_bind", eastCable);
        if (text.equals(selected) && !text.contains("gtie.")) {
            startOptions++;
            System.out.println("GTIE PASS: localized MK I options " + text);
        }
        String upper = x + " " + (Y + 1) + " " + z;
        String spare = x + " " + (Y + 2) + " " + z;
        String host = (x + 1) + " " + (Y + 1) + " " + z;
        String west = I18n.format("gtie.tool.face.4");
        if (text.equals(I18n.format("gtie.tool.isolated_sensor", host, west)) && text.contains(host)
            && text.contains(west)
            && !text.contains("gtie.")) {
            sensorSlots++;
            System.out.println("GTIE PASS: localized isolated sensor " + text);
        }
        if (text.contains(spare) && !text.contains("gtie.")) {
            if (text.equals(I18n.format("gtie.tool.isolated_cable", spare))) {
                cableSlots++;
                System.out.println("GTIE PASS: localized isolated cable " + text);
            }
            if (text.equals(I18n.format("gtie.tool.isolated_terminal", spare))) {
                terminalSlots++;
                System.out.println("GTIE PASS: localized isolated terminal " + text);
            }
        }
        String route = I18n.format("gtie.tool.repair_pair", position, upper);
        if (route.contains(position) && route.indexOf(upper) > route.indexOf(position)) {
            if (text.equals(route)) {
                terminalRepairs++;
                System.out.println("GTIE PASS: localized terminal repair " + text);
            }
            if (text.equals(route + " · " + I18n.format("gtie.tool.linked_faces", I18n.format("gtie.tool.face.4")))) {
                coverRepairs++;
                System.out.println("GTIE PASS: localized cover repair " + text);
            }
        }
        if (text.equals(I18n.format("gtie.tool.repair_one", upper)) && text.contains(upper)) {
            remainingHints++;
            System.out.println("GTIE PASS: localized remaining cable " + text);
        }
        if (text.equals(I18n.format("gtie.tool.join_terminal_pair", position, upper)) && text.contains(position)
            && text.indexOf(upper) > text.indexOf(position)) {
            terminalHints++;
            System.out.println("GTIE PASS: localized terminal order " + text);
        }
        if (text.equals(I18n.format("gtie.tool.join_cover_pair", position, upper)) && text.contains(position)
            && text.indexOf(upper) > text.indexOf(position)) {
            pairHints++;
            System.out.println("GTIE PASS: localized cover order " + text);
        }
        if (text.equals(I18n.format("gtie.tool.cable_first", position)) && text.contains(position)) {
            firstHints++;
            System.out.println("GTIE PASS: localized first cable " + text);
        }
        if (text.equals(I18n.format("gtie.tool.join_terminal", position)) && text.contains(position)) {
            pathHints++;
            System.out.println("GTIE PASS: localized unbound cable " + text);
        }
        if (text.equals(I18n.format("gtie.terminal.closed_split")) && !text.equals("gtie.terminal.closed_split"))
            closeHints++;
        if (text.equals(I18n.format("gtie.tool.sensors_full")) && text.contains("32")) fullHints++;
        String diagnostic = I18n.format("gtie.diagnostic.idle", 0, 8192) + " · "
            + I18n.format("gtie.tool.unbound_covers", I18n.format("gtie.tool.face.2"));
        if (text.equals(diagnostic) && !text.contains("gtie.")) {
            unboundCovers++;
            System.out.println("GTIE PASS: localized hidden cover " + text);
        }
        String faces = " · " + I18n.format("gtie.tool.linked_faces", I18n.format("gtie.tool.face.2"));
        String reading = I18n.format("gtie.tool.sensor_reading", I18n.format("gtie.terminal.idle"), 128, 8192);
        if (text.equals(reading + faces) && !text.contains("gtie.")) {
            liveHints++;
            System.out.println("GTIE PASS: localized MK I reading " + text);
        }
        if (text.equals(I18n.format("gtie.tool.sensor_shortfall", 16) + faces) && !text.contains("gtie.")) {
            drainedHints++;
            System.out.println("GTIE PASS: localized cover after depletion " + text);
        }
        String controller = I18n.format("gtie.tool.neighbor.controller", west);
        String terminal = I18n.format("gtie.tool.neighbor.terminal", I18n.format("gtie.tool.face.5"));
        String east = I18n.format("gtie.tool.reconnect", I18n.format("gtie.tool.face.5"));
        String pair = I18n.format("gtie.tool.reconnect_pair", I18n.format("gtie.tool.face.5"), upper);
        String pairRepair = I18n.format("gtie.tool.selected", 256, 31, 3) + " · "
            + I18n.format("gtie.tool.can_bind", pair);
        if (text.equals(pairRepair) && text.contains(upper) && !text.contains("gtie.")) {
            pairOptions++;
            System.out.println("GTIE PASS: localized upstream pair " + text);
        }
        String rootRepair = I18n.format("gtie.tool.selected", 256, 32, 3) + " · "
            + I18n.format("gtie.tool.can_bind", east);
        if (text.equals(rootRepair) && !text.contains("gtie.")) {
            rootRepairs++;
            System.out.println("GTIE PASS: localized MK I repair option " + text);
        }
        String feed = I18n.format("gtie.tool.link_ok") + " · "
            + I18n.format("gtie.tool.cable_faces", controller)
            + " · "
            + I18n.format("gtie.tool.cable_toward", west)
            + " · ";
        String up = I18n.format("gtie.tool.reconnect", I18n.format("gtie.tool.face.1"));
        if (text.equals(feed + I18n.format("gtie.tool.can_bind", up) + ", " + terminal) && !text.contains("gtie.")) {
            feedRepairs++;
            System.out.println("GTIE PASS: localized cable repair option " + text);
        }
        String extension = feed + I18n.format("gtie.tool.can_bind", terminal);
        if (text.equals(extension) && !text.contains("gtie.")) {
            extensions++;
            System.out.println("GTIE PASS: localized extension " + text);
        }
        String south = I18n.format("gtie.tool.neighbor.sensor", I18n.format("gtie.tool.face.3"));
        String beforeBinding = I18n.format("gtie.tool.link_ok") + " · "
            + I18n.format("gtie.tool.cable_faces", controller)
            + ", "
            + terminal
            + " · "
            + I18n.format("gtie.tool.cable_toward", west);
        if (text.equals(beforeBinding) && !text.contains("gtie.")) fullProbes++;
        if (text.equals(beforeBinding + " · " + I18n.format("gtie.tool.can_bind", south)) && !text.contains("gtie.")) {
            coverOptions++;
            System.out.println("GTIE PASS: localized cover option " + text);
        }
        String links = I18n.format("gtie.tool.link_ok") + " · "
            + I18n.format("gtie.tool.cable_faces", south)
            + ", "
            + controller
            + ", "
            + terminal
            + " · "
            + I18n.format("gtie.tool.cable_toward", west);
        if (text.equals(links) && !text.contains("gtie.")) {
            cableHints++;
            System.out.println("GTIE PASS: localized cable junction " + text);
        }
        if (text.equals(I18n.format("gtie.tool.terminal_split", position)) && text.contains(position)) located = true;
    }

    // The server publishes coordinates and identity once, then acknowledges each interaction after it settles.
    private volatile int confirmed = -1;
    private int x, z;
    private UUID owner, sensor, topCover;
    private int serverTicks, clicks, settle;
    private int menuTicks, clientTicks, sent, visible;
    private boolean started, emptyChecked, done;
    private long emptyNonce;
    // The power handshakes cross threads. The server owns the circuit and the client owns the GUI.
    private volatile boolean powerRequested, depleted;
    private SurvivalPowerSmoke power;
    private SurvivalPageNetwork branch;
    private SurvivalPagesSmoke pages;
    private GuiContainerWrapper sensorWindow;
    private long sensorNonce;
    private TerminalProtocol lastReading, readyPage;
    private boolean seenRunning;
    private final SurvivalFilterSmoke filter = Boolean.getBoolean("gtie.survivalFilter") ? new SurvivalFilterSmoke()
        : null;
    private final SurvivalInterruptionSmoke interruption = Boolean.getBoolean("gtie.survivalInterrupt")
        ? new SurvivalInterruptionSmoke()
        : null;
    private final SurvivalStaleSmoke stale = Boolean.getBoolean("gtie.survivalStale") ? new SurvivalStaleSmoke() : null;
    private final SurvivalQuestSmoke quests = System.getProperty("gtie.survivalQuests") == null ? null
        : new SurvivalQuestSmoke();
    private final SurvivalRepairSmoke repair = REPAIR ? new SurvivalRepairSmoke(quests) : null;
    private final SurvivalNeiSmoke nei = Boolean.getBoolean("gtie.survivalNei") ? new SurvivalNeiSmoke() : null;
    private boolean reviewing, replacing;
    private boolean sawInput, sawReserve;
    private int livePages, chargingPages, activePages, finishedPages, stalledPages, resumedPages;
    private boolean lostPower;

    static void register() {
        SurvivalClientSmoke test = new SurvivalClientSmoke();
        FMLCommonHandler.instance()
            .bus()
            .register(test);
        MinecraftForge.EVENT_BUS.register(test);
        if (test.quests != null) MinecraftForge.EVENT_BUS.register(test.quests);
    }

    @SubscribeEvent
    public void interact(PlayerInteractEvent event) {
        if (event.world == null || event.world.isRemote || event.action != PlayerInteractEvent.Action.RIGHT_CLICK_BLOCK)
            return;
        if (REPAIR && repair.diagnosticClick(event)) return;
        if (confirmed < 0 && WINDOW) {
            SurvivalAssemblerSmoke assembler = quests.assembler();
            check(assembler != null, "unexpected click outside Assembler pickup");
            assembler.interact(event);
            return;
        }
        check(confirmed >= 0 && clicks == confirmed && clicks < ACTIONS.size(), "unexpected server click");
        Action target = ACTIONS.get(clicks);
        check(
            owner.equals(event.entityPlayer.getUniqueID()) && event.entityPlayer.inventory.currentItem == target.slot
                && event.x == x + target.offset
                && event.y == target.y
                && event.z == z + target.depth
                && (!target.onMachine() || event.face == ForgeDirection.UP.ordinal())
                && event.entityPlayer.isSneaking() == target.sneak(),
            "server target " + target);
        clicks++;
    }

    // Run after GtieMod advances the telemetry clock and before the player container sends updates.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void beforePlayers(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.START) return;
        if (interruption != null) interruption.beforePlayers();
        if (PAGES && powerRequested && pages.withholding) branch.withholdPowerPage();
    }

    // The loaded controller already submitted this tick. Run before GtieMod finishes the polling queue.
    @SubscribeEvent(priority = EventPriority.HIGH)
    public void beforePolling(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (stale != null) stale.beforePolling();
        if (repair != null) repair.beforePolling();
    }

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server == null || server.getConfigurationManager().playerEntityList.isEmpty()) return;
        check(
            server.isSinglePlayer() && WORLD.equals(server.getFolderName())
                && server.getConfigurationManager().playerEntityList.size() == 1,
            "isolated server");
        EntityPlayerMP player = server.getConfigurationManager().playerEntityList.get(0);
        World world = player.worldObj;
        check(
            player.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL
                && world.provider.dimensionId == 0,
            "Survival overworld");
        if (++serverTicks == 30) {
            owner = player.getUniqueID();
            x = (int) Math.floor(player.posX);
            z = (int) Math.floor(player.posZ) + 2;
            for (int a = x - 2; a <= x + 2; a++) {
                for (int b = z - 3; b <= z + 1; b++) {
                    check(
                        world.blockExists(a, Y - 1, b) && world.isAirBlock(a, Y - 1, b)
                            && world.isAirBlock(a, Y, b)
                            && world.isAirBlock(a, Y + 1, b)
                            && world.setBlock(a, Y - 1, b, Blocks.stone),
                        "empty test site");
                }
            }
        }
        if (serverTicks == 50) {
            player.playerNetServerHandler.setPlayerLocation(x + 0.5, Y, z - 1.5, 0, 0);
            ItemStack machine = ItemList.Machine_MV_Macerator.get(1L);
            check(
                world.isAirBlock(x, Y, z + 1) && ((ItemBlock) machine.getItem())
                    .placeBlockAt(machine, player, world, x, Y, z + 1, 1, 0.5F, 0.5F, 0.5F, 0),
                "MV macerator");
            BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x, Y, z + 1);
            host.setFrontFacing(ForgeDirection.SOUTH);
            if (PROFILE.equals("quests")) {
                // The existing top cover must survive aiming at its edge to install the player's cover under the cable.
                ItemStack cover = new ItemStack(GtieMod.monitoringCover);
                CoverPlacer placer = CoverRegistry.getCoverPlacer(cover);
                check(placer.isCoverPlaceable(ForgeDirection.UP, cover, host), "free macerator top");
                placer.placeCover(player, cover, host, ForgeDirection.UP);
                topCover = ((MonitoringCover) host.getCoverAtSide(ForgeDirection.UP)).nodeId();
                check(topCover != null, "existing top cover identity");
            }
            for (int slot = COVER; slot <= TOOL; slot++)
                check(player.inventory.getStackInSlot(slot) == null, "empty supply slot");
            if (!KIT) {
                equip(
                    player,
                    new ItemStack[] { new ItemStack(GtieMod.monitoringCover), controller(),
                        new ItemStack(GtieMod.dataCable, 8), new ItemStack(GtieMod.terminal),
                        new ItemStack(GtieMod.configurationTool) });
                System.out.println("GTIE Survival: supplied MV macerator and five stacks to integrated owner");
            }
            if (quests == null) confirmed = 0;
            else quests.install(player);
        }
        if (quests != null && serverTicks >= 50 && confirmed < 0 && quests.retrieved(player)) {
            check(stacks(player, 0), "equipment after BQ retrievals");
            confirmed = 0;
        }
        if (slots.changeRequested()) {
            slots.update(owner, (TerminalTile) NetworkTile.loadedAt(world, x + 1, Y, z, Kind.TERMINAL));
        }
        if (cutRequested) {
            cutRequested = false;
            BaseMetaTileEntity base = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
            MTEIndustrialController root = (MTEIndustrialController) base.getMetaTileEntity();
            disconnectedCable = DataCableTile.loadedAt(world, x, Y, z)
                .nodeId();
            originalBinding = NetworkTile.loadedAt(world, x + 1, Y, z, Kind.TERMINAL)
                .binding();
            check(
                player.openContainer instanceof ModularContainer && player.openContainer.canInteractWith(player)
                    && root.unbindCable(owner, new Pos(0, x, Y, z)),
                "fixture cuts the live terminal route");
        }
        if (powerRequested && !depleted) depleted = PAGES ? branch.tick(pages) : power.tick(stale, repair);
        if (quests != null && depleted) quests.afterPower(player);
        // After the original battery test, pay for eight more ticks with one isolated MV packet.
        if (depleted && confirmed == ACTIONS.indexOf(Action.PROBE_SENSOR)
            && player.openContainer == player.inventoryContainer
            && player.inventory.currentItem == TOOL) {
            BaseMetaTileEntity mk = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
            if (probeTicks++ == 0) {
                check(mk.getStoredEU() == 0 && mk.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 1, "probe supply");
            } else if (probeTicks <= 9) {
                check(mk.isActive() && mk.getStoredEU() == 128 - 16 * (probeTicks - 1), "probe debit");
                probeReady = true;
            } else {
                check(!mk.isActive() && mk.getStoredEU() == 0 && clicks > confirmed, "finite probe supply exhausted");
            }
            if (probeTicks <= 9) return;
        }
        if (confirmed < 0 || clicks == confirmed) return;
        if (settle == 0 && ACTIONS.get(confirmed) == Action.REPAIR_UPPER) {
            BaseMetaTileEntity mk = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
            check(mk.getStoredEU() == 0 && mk.injectEnergyUnits(ForgeDirection.NORTH, 128, 1) == 1, "repair supply");
        }
        if (++settle < 6) return;
        settle = 0;
        Action action = ACTIONS.get(confirmed);
        check(stacks(player, clicks), "server counts after " + action);
        BaseMetaTileEntity base = (BaseMetaTileEntity) world.getTileEntity(x - 1, Y, z);
        check(
            base != null && base.getMetaTileEntity() instanceof MTEIndustrialController
                && owner.equals(base.getOwnerUuid()),
            "MK I owner");
        DataCableTile cable = DataCableTile.loadedAt(world, x, Y, z);
        TerminalTile terminal = (TerminalTile) NetworkTile
            .loadedAt(world, x + TERMINAL_X, Y, z + TERMINAL_Z, Kind.TERMINAL);
        if (clicks > ACTIONS.indexOf(Action.PLACE_CABLE)) check(cable != null && cable.ownedBy(owner), "cable owner");
        if (clicks > ACTIONS.indexOf(Action.PLACE_TERMINAL))
            check(terminal != null && terminal.ownedBy(owner), "terminal owner");
        if (action == Action.OPEN_UNBOUND || action == Action.BIND_EARLY || action == Action.CHECK_EXTENSION) {
            if (action == Action.OPEN_UNBOUND) unboundId = terminal.nodeId();
            check(
                unboundId.equals(terminal.nodeId()) && terminal.binding() == null
                    && player.openContainer == player.inventoryContainer
                    && base.getStoredEU() == 0
                    && (action == Action.CHECK_EXTENSION || cable.binding() == null)
                    && ((MTEIndustrialController) base.getMetaTileEntity()).freeSlots(owner).terminals == 4,
                "hint must not bind or open the terminal");
        }
        if (action == Action.BIND_EARLY) prepareGap(player);
        if (action == Action.LOCATE_TERMINAL || action == Action.LOCATE_MK
            || action == Action.LOCATE_COVER
            || action == Action.OTHER_BEFORE_BRIDGE
            || action == Action.FIND_COVER_BRIDGE
            || action == Action.FIND_TERMINAL_BRIDGE
            || action == Action.COVER_AT_LIMIT
            || action == Action.TERMINAL_AT_LIMIT
            || (action == Action.SELECT && unboundId != null)) {
            IndustrialNetwork.FreeSlots free = ((MTEIndustrialController) base.getMetaTileEntity()).freeSlots(owner);
            check(
                cable.binding() == null && terminal.binding() == null
                    && free.cables == 256
                    && free.sensors == 32
                    && free.terminals == 4
                    && base.getStoredEU() == 0
                    && player.openContainer == player.inventoryContainer,
                "lookup and selection leave the first cable available");
            if (action == Action.LOCATE_MK) placeDownCover(player, Y + 1);
            if (action == Action.LOCATE_COVER || action == Action.FIND_COVER_BRIDGE
                || action == Action.COVER_AT_LIMIT) {
                Node cover = new GtTelemetryAdapter(world, owner)
                    .sensorAt(new Pos(0, x, Y + 1, z), ForgeDirection.DOWN);
                check(
                    cover != null && NetworkSavedData.unreserved(world, cover),
                    "lookup leaves the lower face unbound");
                if (action == Action.COVER_AT_LIMIT) check(world.setBlockToAir(x, Y + 1, z), "remove temporary host");
            }
            if (action == Action.FIND_TERMINAL_BRIDGE || action == Action.COVER_AT_LIMIT
                || action == Action.TERMINAL_AT_LIMIT) {
                BaseMetaTileEntity other = (BaseMetaTileEntity) world.getTileEntity(x - 2, Y, z);
                MTEIndustrialController selected = (MTEIndustrialController) other.getMetaTileEntity();
                Node origin = selected.readyController(owner);
                check(origin != null, "second MK I ready");
                IndustrialNetwork network = NetworkSavedData.declared(world, owner, origin);
                check(network != null && selected.serves(network), "second MK I identity");
                if (action == Action.FIND_TERMINAL_BRIDGE)
                    secondReservations = SlotRecoverySmoke.fillEndpoints(network);
                check(
                    other.getStoredEU() == 0 && secondReservations.size() == 36
                        && secondReservations.stream()
                            .allMatch(n -> network.node(n.id) == n && !network.isLoaded(n.id)),
                    "full MK I kept all offline reservations");
                if (action == Action.TERMINAL_AT_LIMIT) {
                    for (Node n : secondReservations) network.unbind(owner, n.id);
                    secondReservations.clear();
                }
            }
        }
        if (action == Action.COVER_GAP || action == Action.CABLE_GAP || action == Action.TERMINAL_GAP) {
            DataCableTile upper = DataCableTile.loadedAt(world, x, Y + 1, z);
            IndustrialNetwork.FreeSlots free = ((MTEIndustrialController) base.getMetaTileEntity()).freeSlots(owner);
            check(
                upper != null && upper.ownedBy(owner)
                    && upper.binding() == null
                    && cable.binding() == null
                    && terminal.binding() == null
                    && free.cables == 256
                    && free.sensors == 32
                    && free.terminals == 4
                    && base.getStoredEU() == 0
                    && player.openContainer == player.inventoryContainer,
                "read-only cable order");
            if (action == Action.CABLE_GAP) {
                ItemStack extra = new ItemStack(GtieMod.terminal);
                check(
                    world.setBlockToAir(x, Y + 2, z) && ((ItemBlock) extra.getItem())
                        .placeBlockAt(extra, player, world, x, Y + 2, z, 1, 0.5F, 0.5F, 0.5F, 0),
                    "temporary upper terminal");
                upperId = upper.nodeId();
                branchId = NetworkTile.loadedAt(world, x, Y + 2, z, Kind.TERMINAL)
                    .nodeId();
            }
        }
        if (branchId != null && (action == Action.TERMINAL_GAP || action == Action.BIND_CABLE
            || action == Action.BIND_UPPER
            || action == Action.BIND_BRANCH)) {
            checkBranch(player, action, cable, (MTEIndustrialController) base.getMetaTileEntity());
        }
        if (action == Action.REPAIR_TERMINAL || action == Action.REPAIR_COVER
            || action == Action.CHECK_PAIR_ROOT
            || action == Action.REPAIR_LOWER
            || action == Action.CHECK_FEED
            || action == Action.CHECK_REMAINING
            || action == Action.REPAIR_UPPER) {
            checkRepair(world, action, cable, base);
        }
        if (action == Action.LOCATE_TERMINAL) {
            ItemStack other = controller();
            check(
                world.isAirBlock(x - 2, Y, z) && ((ItemBlock) other.getItem())
                    .placeBlockAt(other, player, world, x - 2, Y, z, 1, 0.5F, 0.5F, 0.5F, 0),
                "temporary second MK I");
        }
        if (action == Action.OTHER_BEFORE_TERMINAL || action == Action.FIND_TERMINAL_FEED
            || action == Action.SELECT_TERMINAL_FEED) {
            check(
                unboundId.equals(terminal.nodeId()) && terminal.binding() == null
                    && ((MTEIndustrialController) base.getMetaTileEntity()).freeSlots(owner).terminals == 4
                    && base.getStoredEU() == 0
                    && player.openContainer == player.inventoryContainer,
                "terminal still awaits an explicit bind");
        }
        if (action == Action.BIND_TERMINAL && unboundId != null) {
            check(unboundId.equals(terminal.nodeId()), "retry the original terminal");
            System.out.println("GTIE PASS: localized setup and path hints, original terminal bound on retry");
        }
        boolean inspectingBreak = action == Action.PROBE || action == Action.CHECK_ROOT
            || action == Action.OTHER_BEFORE_REPAIR
            || action == Action.FIND_REPAIR_FEED
            || action == Action.REPAIR_AT_LIMIT;
        if (action == Action.FIND_REPAIR_FEED || action == Action.REPAIR_AT_LIMIT) {
            BaseMetaTileEntity other = (BaseMetaTileEntity) world.getTileEntity(x - 2, Y, z);
            MTEIndustrialController selected = (MTEIndustrialController) other.getMetaTileEntity();
            IndustrialNetwork network = NetworkSavedData.declared(world, owner, selected.readyController(owner));
            check(network != null && selected.serves(network) && other.getStoredEU() == 0, "other MK I for repair");
            if (action == Action.FIND_REPAIR_FEED) secondReservations = SlotRecoverySmoke.fillCables(network);
            else {
                check(
                    secondReservations.size() == 256 && secondReservations.stream()
                        .allMatch(n -> network.node(n.id) == n && !network.isLoaded(n.id)),
                    "all 256 cable reservations");
                for (Node n : secondReservations) network.unbind(owner, n.id);
                secondReservations.clear();
            }
        }
        if (inspectingBreak || action == Action.RECONNECT) {
            check(
                player.openContainer == player.inventoryContainer && disconnectedCable.equals(cable.nodeId())
                    && originalBinding == terminal.binding()
                    && unboundId.equals(terminal.nodeId()),
                "same cable and terminal, revoked window");
        }
        if (inspectingBreak) {
            check(cable.binding() == null && !terminal.connected(), "probe must leave the cable disconnected");
        } else if (action == Action.REPLACE) {
            repair.placed(cable, player, base);
        } else if (clicks > ACTIONS.indexOf(Action.BIND_CABLE) && action != Action.REPAIR_TERMINAL
            && action != Action.REPAIR_COVER
            && action != Action.CHECK_PAIR_ROOT
            && action != Action.BIND_BRANCH) check(cable.connected(), "tool cable binding");
        if (clicks > ACTIONS.indexOf(Action.BIND_TERMINAL) && action != Action.REPLACE && !inspectingBreak) {
            IndustrialNetwork network = terminal.network();
            MTEIndustrialController root = (MTEIndustrialController) base.getMetaTileEntity();
            boolean bound = clicks > ACTIONS.indexOf(Action.BIND_SENSOR);
            if (action == Action.BIND_SENSOR && !reservedSensors.isEmpty()) {
                check(
                    network.sensorCount() == IndustrialNetwork.MACHINE_LIMIT && network.isLoaded(sensor)
                        && network.connected(sensor),
                    "original cover took the only free slot");
                for (Node offline : reservedSensors) network.unbind(owner, offline.id);
                reservedSensors.clear();
            }
            int extra = recovery == null ? 0 : recovery.extraBindings();
            int reserved = reservedSensors.size() + (action == Action.FIND_ISOLATED ? 1 : 0);
            check(
                terminal.connected() && network == cable.network()
                    && network.canEdit(owner)
                    && network.boundNodes()
                        .size() == (bound ? 4 : 3) + reserved + extra
                    && network.sensorCount() == (bound ? 1 : 0) + reserved
                    && root.serves(network),
                "one connected network");
            if (clicks > ACTIONS.indexOf(Action.INSTALL)) verifyCover(world);
            if (action == Action.INSTALL && ACTIONS.contains(Action.BIND_FULL)) {
                // Simulate saved offline reservations. No extra machines, samples or player items.
                for (int i = 0; i < IndustrialNetwork.MACHINE_LIMIT; i++) {
                    Node offline = new Node(
                        UUID.randomUUID(),
                        Kind.SENSOR,
                        new Pos(0, x, Y + 10 + i, z),
                        ForgeDirection.DOWN.flag);
                    network.bind(owner, offline);
                    reservedSensors.add(offline);
                }
            }
            if (action == Action.FIND_COVER || action == Action.CHECK_FULL
                || action == Action.BIND_FULL
                || action == Action.FIND_ISOLATED
                || action == Action.FREE_ISOLATED
                || action == Action.CHECK_COVER) {
                check(
                    network.sensor(sensor) == null
                        && root.freeSlots(owner).sensors
                            == (action == Action.CHECK_COVER || action == Action.FREE_ISOLATED ? 1 : 0)
                        && base.getStoredEU() == 0
                        && reservedSensors.stream()
                            .allMatch(n -> network.sensor(n.id) == n),
                    "diagnosis and full refusal must preserve all reservations");
                if (action == Action.BIND_FULL) {
                    network.unbind(owner, reservedSensors.remove(0).id);
                    prepareIsolatedCover(player, root);
                } else if (action == Action.FIND_ISOLATED) {
                    check(
                        isolatedCover.matches(network.sensor(isolatedCover.id)) && network.isLoaded(isolatedCover.id)
                            && !network.connected(isolatedCover.id),
                        "WEST still reserved");
                } else if (action == Action.FREE_ISOLATED) {
                    Pos pos = isolatedCover.pos;
                    check(
                        network.sensor(isolatedCover.id) == null && isolatedCover
                            .matches(new GtTelemetryAdapter(world, owner).sensorAt(pos, ForgeDirection.WEST)),
                        "WEST released without removing the cover");
                    check(world.setBlockToAir(pos.x, pos.y, pos.z), "remove temporary host");
                }
            }
            if (action == Action.PROBE_SENSOR || action == Action.PROBE_DRAINED) {
                check(
                    ((BaseMetaTileEntity) world.getTileEntity(x, Y, z + 1)).getStoredEU() == 128
                        && player.openContainer == player.inventoryContainer,
                    "inspection without EU or GUI changes");
            }
            if (bound && (clicks <= ACTIONS.indexOf(Action.OPEN_SENSOR) + 1 || action == Action.PROBE_SENSOR
                || action == Action.PROBE_DRAINED)) {
                Snapshot sample = root.sensorSnapshot(owner, sensor);
                check(
                    network.connected(sensor) && sample != null
                        && sample.state == State.NO_POWER
                        && sample.reading == null
                        && base.getStoredEU() == 0,
                    "connected sensor without power");
            }
            if (action == Action.PROBE_CABLE) recovery = new SlotRecoverySmoke(player, root, cable, Kind.CABLE);
            if (action == Action.CABLE_LIMIT || action == Action.TERMINAL_LIMIT) recovery.refused();
            if (action == Action.CHOOSE_OTHER || action == Action.TRACE_FEED
                || action == Action.SELECT_FEED
                || action == Action.SELECT_OTHER
                || action == Action.TRACE_COVER
                || action == Action.TRACE_CABLE
                || action == Action.TRACE_TERMINAL
                || action == Action.RESELECT) {
                BaseMetaTileEntity second = (BaseMetaTileEntity) world.getTileEntity(x - 2, Y, z);
                if (!bound) check(
                    network.sensor(sensor) == null && root.freeSlots(owner).sensors == 1
                        && base.getStoredEU() == 0
                        && reservedSensors.stream()
                            .allMatch(n -> network.sensor(n.id) == n),
                    "manual selection before using the last sensor slot");
                IndustrialNetwork.FreeSlots free = ((MTEIndustrialController) second.getMetaTileEntity())
                    .freeSlots(owner);
                check(
                    free != null && free.cables == 256
                        && free.sensors == 32
                        && free.terminals == 4
                        && second.getStoredEU() == 0
                        && player.openContainer == player.inventoryContainer,
                    "second MK I stayed empty, no window opened");
                if (action == Action.RESELECT) check(world.setBlockToAir(x - 2, Y, z), "remove second MK I");
            }
            if (action == Action.FREE_CABLE || action == Action.FREE_TERMINAL) recovery.released();
            if (action == Action.RETRY_CABLE || action == Action.RETRY_TERMINAL) {
                recovery.finish();
                recovery = action == Action.RETRY_CABLE ? new SlotRecoverySmoke(player, root, cable, Kind.TERMINAL)
                    : null;
            }
        }
        if (action == Action.OPEN_EMPTY || action == Action.OPEN_SENSOR || action == Action.REOPEN) {
            check(
                player.getHeldItem() == null && player.openContainer instanceof ModularContainer
                    && ((ModularContainer) player.openContainer).getGuiData() instanceof TerminalUI.Opening
                    && player.openContainer.canInteractWith(player)
                    && player.openContainer.inventorySlots.isEmpty(),
                "authorized server terminal");
            if (action == Action.REOPEN) {
                repair.reopened(player, terminal, cable);
                power.reopened();
            }
            if (action == Action.OPEN_SENSOR) {
                if (repair != null) repair.attach(player, terminal, cable, sensor);
                if (interruption != null) interruption.attach(player);
                if (stale != null) stale.attach(terminal.network());
                if (PAGES) branch = new SurvivalPageNetwork(player, base, terminal);
                else power = new SurvivalPowerSmoke(
                    player,
                    base,
                    (BaseMetaTileEntity) world.getTileEntity(x, Y, z + 1),
                    sensor);
            }
        }
        System.out.println("GTIE Survival: server confirmed " + action);
        confirmed = clicks;
    }

    private void checkBranch(EntityPlayerMP player, Action action, DataCableTile cable, MTEIndustrialController root) {
        World world = player.worldObj;
        NetworkTile upper = DataCableTile.loadedAt(world, x, Y + 1, z);
        NetworkTile branch = NetworkTile.loadedAt(world, x, Y + 2, z, Kind.TERMINAL);
        boolean upperBound = action == Action.BIND_UPPER || action == Action.BIND_BRANCH;
        boolean finished = action == Action.BIND_BRANCH;
        IndustrialNetwork.FreeSlots free = root.freeSlots(owner);
        check(
            upper != null && branch != null
                && upperId.equals(upper.nodeId())
                && branchId.equals(branch.nodeId())
                && (upperBound ? upper.connected() && upper.network() == cable.network() : upper.binding() == null)
                && (finished ? branch.connected() && branch.network() == cable.network() : branch.binding() == null)
                && free.cables == (upperBound ? 254 : action == Action.BIND_CABLE ? 255 : 256)
                && free.terminals == (finished ? 3 : 4),
            "manual order " + action);
        if (finished) {
            Pos pos = new Pos(0, x + 1, Y + 1, z);
            check(
                root.bindSensor(owner, pos, ForgeDirection.WEST) == IndustrialNetwork.BindResult.BOUND,
                "temporary west cover");
            branchSensor = new GtTelemetryAdapter(world, owner).sensorAt(pos, ForgeDirection.WEST);
            branchBinding = branch.binding();
            check(
                branchSensor != null && branch.network()
                    .connected(branchSensor.id),
                "live cover before cut");
            // Remove both before the next traversal, so no single break position can explain the split.
            for (int y = Y; y <= Y + 1; y++) {
                ItemStack replacement = new ItemStack(GtieMod.dataCable);
                UUID previous = DataCableTile.loadedAt(world, x, y, z)
                    .nodeId();
                check(
                    world.setBlockToAir(x, y, z)
                        && ((ItemBlock) replacement.getItem())
                            .placeBlockAt(replacement, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0)
                        && !previous.equals(
                            DataCableTile.loadedAt(world, x, y, z)
                                .nodeId()),
                    "new cable identity");
            }
            System.out.println("GTIE PASS: manual terminal order, 256 -> 255 -> 254, 4 -> 3");
        }
    }

    private void checkRepair(World world, Action action, DataCableTile cable, BaseMetaTileEntity base) {
        NetworkTile upper = DataCableTile.loadedAt(world, x, Y + 1, z);
        NetworkTile branch = NetworkTile.loadedAt(world, x, Y + 2, z, Kind.TERMINAL);
        MTEIndustrialController root = (MTEIndustrialController) base.getMetaTileEntity();
        boolean lower = action != Action.REPAIR_TERMINAL && action != Action.REPAIR_COVER
            && action != Action.CHECK_PAIR_ROOT;
        boolean done = action == Action.REPAIR_UPPER;
        IndustrialNetwork.FreeSlots free = root.freeSlots(owner);
        Snapshot sample = root.sensorSnapshot(owner, branchSensor.id);
        check(
            branchId.equals(branch.nodeId()) && branchBinding == branch.binding()
                && branch.boundTo(owner, root)
                && branchSensor.matches(
                    branch.network()
                        .sensor(branchSensor.id))
                && branch.connected() == done
                && (upper.binding() != null) == done
                && (cable.binding() != null) == lower
                && free.cables == (done ? 254 : lower ? 255 : 256)
                && free.terminals == 3
                && free.sensors == 31,
            "same bindings during " + action);
        if (!done) {
            check(
                sample.state == State.DISCONNECTED && sample.reading == null && base.getStoredEU() == 0,
                "no free sample or charge during repair");
        } else {
            check(
                sample.state == State.IDLE && sample.reading != null
                    && sample.reading.capacityEU == 8192
                    && base.getStoredEU() == 48,
                "fresh sample after five paid ticks");
            check(
                root.unbindSensor(owner, branchSensor.pos, ForgeDirection.WEST) && world.setBlockToAir(x + 1, Y + 1, z)
                    && world.setBlockToAir(x, Y + 2, z)
                    && world.setBlockToAir(x, Y + 1, z)
                    && root.freeSlots(owner).sensors == 32
                    && root.freeSlots(owner).terminals == 4
                    && root.freeSlots(owner).cables == 255,
                "release test branch");
            System.out.println("GTIE PASS: repaired both endpoints, same UUIDs, 48 EU and fresh IDLE");
        }
    }

    // A temporary vertical branch above the player's cable, separate from the supplied inventory.
    private void prepareGap(EntityPlayerMP player) {
        World world = player.worldObj;
        ItemStack cable = new ItemStack(GtieMod.dataCable);
        check(
            world.isAirBlock(x, Y + 1, z) && ((ItemBlock) cable.getItem())
                .placeBlockAt(cable, player, world, x, Y + 1, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "temporary branch");
        placeDownCover(player, Y + 2);
        placeWestCover(player);
    }

    private void placeDownCover(EntityPlayerMP player, int y) {
        World world = player.worldObj;
        ItemStack machine = ItemList.Machine_MV_Macerator.get(1L);
        check(
            world.isAirBlock(x, y, z) && ((ItemBlock) machine.getItem())
                .placeBlockAt(machine, player, world, x, y, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "temporary machine over cable");
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x, y, z);
        host.setFrontFacing(ForgeDirection.SOUTH);
        ItemStack cover = new ItemStack(GtieMod.monitoringCover);
        CoverPlacer placer = CoverRegistry.getCoverPlacer(cover);
        check(placer.isCoverPlaceable(ForgeDirection.DOWN, cover, host), "free lower face");
        placer.placeCover(player, cover, host, ForgeDirection.DOWN);
    }

    private void prepareIsolatedCover(EntityPlayerMP player, MTEIndustrialController root) {
        World world = player.worldObj;
        ItemStack cable = new ItemStack(GtieMod.dataCable);
        check(
            world.isAirBlock(x, Y + 1, z)
                && ((ItemBlock) cable.getItem()).placeBlockAt(cable, player, world, x, Y + 1, z, 1, 0.5F, 0.5F, 0.5F, 0)
                && root.bindCable(owner, new Pos(0, x, Y + 1, z)),
            "temporary feed");
        placeWestCover(player);
        Pos pos = new Pos(0, x + 1, Y + 1, z);
        isolatedCover = new GtTelemetryAdapter(world, owner).sensorAt(pos, ForgeDirection.WEST);
        check(
            isolatedCover != null
                && root.bindSensor(owner, pos, ForgeDirection.WEST) == IndustrialNetwork.BindResult.BOUND
                && world.setBlockToAir(x, Y + 1, z),
            "isolate the last cover");
    }

    private void placeWestCover(EntityPlayerMP player) {
        World world = player.worldObj;
        ItemStack extra = ItemList.Machine_MV_Macerator.get(1L);
        check(
            world.isAirBlock(x + 1, Y + 1, z) && ((ItemBlock) extra.getItem())
                .placeBlockAt(extra, player, world, x + 1, Y + 1, z, 1, 0.5F, 0.5F, 0.5F, 0),
            "repair host");
        BaseMetaTileEntity repairHost = (BaseMetaTileEntity) world.getTileEntity(x + 1, Y + 1, z);
        repairHost.setFrontFacing(ForgeDirection.SOUTH);
        ItemStack west = new ItemStack(GtieMod.monitoringCover);
        CoverPlacer placer = CoverRegistry.getCoverPlacer(west);
        check(placer.isCoverPlaceable(ForgeDirection.WEST, west, repairHost), "free west face");
        placer.placeCover(player, west, repairHost, ForgeDirection.WEST);
    }

    private void verifyCover(World world) {
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x, Y, z + 1);
        check(host != null && owner.equals(host.getOwnerUuid()), "MV macerator owner");
        for (ForgeDirection face : ForgeDirection.VALID_DIRECTIONS) check(
            host.hasCoverAtSide(face)
                == (face == ForgeDirection.NORTH || (topCover != null && face == ForgeDirection.UP)),
            "unexpected macerator cover");
        GtTelemetryAdapter adapter = new GtTelemetryAdapter(world, owner);
        Pos pos = new Pos(0, x, Y, z + 1);
        Node installed = adapter.sensorAt(pos, ForgeDirection.NORTH);
        check(installed != null, "installed monitoring cover");
        if (topCover != null) {
            Node upper = adapter.sensorAt(pos, ForgeDirection.UP);
            check(upper != null && topCover.equals(upper.id) && !topCover.equals(installed.id), "top cover changed");
            if (ACTIONS.get(confirmed) == Action.BIND_SENSOR)
                System.out.println("GTIE PASS: occupied UP edge to NORTH, original cover intact, one sensor bound");
        }
        if (ACTIONS.get(confirmed) == Action.INSTALL) sensor = installed.id;
        check(installed.id.equals(sensor), "original sensor identity");
    }

    static ItemStack controller() {
        return GregTechAPI.METATILEENTITIES[MTEIndustrialController.ID].getStackForm(1);
    }

    private static ItemStack collectedStack(int slot) {
        if (slot == CABLE && CABLE_WINDOW) return new ItemStack(GtieMod.dataCable, 8);
        if (slot == COVER && LV_WINDOWS) return new ItemStack(GtieMod.monitoringCover);
        if (slot == TOOL && LV_WINDOWS) return new ItemStack(GtieMod.configurationTool);
        return null;
    }

    static void equip(EntityPlayerMP player, ItemStack[] items) {
        check(!ALL_WINDOWS, "no scripted delivery after seven window pickups");
        check(items.length == TOOL - COVER + 1, "five kit slots");
        // Validate every destination before writing any of the remaining outputs.
        for (int slot = COVER; slot <= TOOL; slot++) {
            ItemStack collected = collectedStack(slot);
            check(
                ItemStack.areItemStacksEqual(collected, player.inventory.getStackInSlot(slot))
                    && (items[slot - COVER] == null) == (collected != null),
                "unexpected kit delivery at " + slot);
        }
        for (int i = 0; i < items.length; i++) {
            if (items[i] != null) player.inventory.setInventorySlotContents(COVER + i, items[i]);
        }
        player.inventoryContainer.detectAndSendChanges();
    }

    static boolean deployedStacks(EntityPlayer player) {
        return stacks(player, ACTIONS.size());
    }

    private static boolean stacks(EntityPlayer player, int count) {
        if (KIT && !SurvivalKitSmoke.spareOnly(player)) return false;
        int cables = count <= ACTIONS.indexOf(Action.PLACE_CABLE) ? 8
            : REPAIR && count > ACTIONS.indexOf(Action.REPLACE) ? 6 : 7;
        return ItemStack.areItemStacksEqual(
            count > ACTIONS.indexOf(Action.INSTALL) ? null : new ItemStack(GtieMod.monitoringCover),
            player.inventory.getStackInSlot(COVER))
            && ItemStack.areItemStacksEqual(count == 0 ? controller() : null, player.inventory.getStackInSlot(MK))
            && ItemStack
                .areItemStacksEqual(new ItemStack(GtieMod.dataCable, cables), player.inventory.getStackInSlot(CABLE))
            && ItemStack.areItemStacksEqual(
                count < 3 ? new ItemStack(GtieMod.terminal) : null,
                player.inventory.getStackInSlot(TERMINAL))
            && ItemStack
                .areItemStacksEqual(new ItemStack(GtieMod.configurationTool), player.inventory.getStackInSlot(TOOL));
    }

    private static void checkGuide(EntityPlayer player, int slot, String name) {
        List<String> lines = player.inventory.getStackInSlot(slot)
            .getTooltip(player, false);
        for (int i = 1; i <= 4; i++) {
            String key = "item.gtie." + name + ".guide." + i;
            String line = I18n.format(key);
            check(!line.equals(key) && lines.contains(line), "missing item guide " + key + " in " + lines);
        }
    }

    static String translated(String name) {
        String key = "gtie.terminal." + name;
        String text = I18n.format(key);
        check(!text.isEmpty() && !text.equals(key), "missing translation " + key);
        return text;
    }

    // Read the live widget bindings as well as the packet. A missing reading must never render as zero EU.
    static List<String> labels(GuiContainerWrapper window) {
        List<String> labels = new ArrayList<>();
        for (IWidget child : window.getScreen()
            .getMainPanel()
            .getChildren()) {
            if (child instanceof TextWidget<?> && child.isValid() && child.isEnabled()) {
                // DynamicKey adds a reset code even to an empty cell.
                String text = ((TextWidget<?>) child).getKey()
                    .getFormatted();
                labels.add(EnumChatFormatting.getTextWithoutFormattingCodes(text));
            }
        }
        return labels;
    }

    private void verifyLabels(GuiContainerWrapper window, Row row) {
        List<String> labels = labels(window);
        check(labels.contains(translated("empty")) == (row == null), "empty network message");
        if (row == null) return;
        int status = labels.indexOf(
            translated(
                row.recipeCheckEU > 0 ? "precharge"
                    : row.energyStall ? "energy_stall"
                        : row.state.name()
                            .toLowerCase(Locale.ROOT)));
        String energy = row.hasReading() ? row.stored + " / " + row.capacity : "";
        String position = x + " " + Y + " " + (z + 1) + " " + translated("face." + ForgeDirection.NORTH.ordinal());
        check(
            status > 0 && status + 1 < labels.size()
                && labels.get(status - 1)
                    .trim()
                    .replaceAll(" +", " ")
                    .equals(position)
                && labels.get(status + 1)
                    .equals(energy),
            "sensor position, localized status and energy for " + row.state);
    }

    private void observeReading(Row row) {
        check(
            powerRequested && !lostPower && row.capacity == SurvivalPowerSmoke.MACHINE_CAPACITY,
            "powered macerator capacity");
        if (row.recipeCheckEU > 0) {
            check(
                SurvivalPowerSmoke.STALL && row.state == State.IDLE
                    && row.stored == 960
                    && row.recipeCheckEU == 1024
                    && !row.energyStall
                    && activePages == 0,
                "visible precharge");
            chargingPages++;
        } else if (row.energyStall) {
            check(
                SurvivalPowerSmoke.STALL && row.state == State.IDLE
                    && activePages >= 2
                    && resumedPages == 0
                    && finishedPages == 0,
                "pause during the original run");
            if (stalledPages++ == 0) check(row.stored == 0, "stalled on empty machine buffer");
        } else if (row.state == State.ACTIVE) {
            check(SurvivalPowerSmoke.RECIPE && livePages >= 2 && finishedPages == 0, "activity after initial idle");
            long previous = lastReading.page.rows.get(0).stored;
            boolean initialRun = SurvivalPowerSmoke.STALL && stalledPages == 0;
            if (initialRun && activePages == 0) previous = SurvivalPowerSmoke.MACHINE_EU;
            check(
                row.stored >= (initialRun ? 0 : SurvivalRecipeSmoke.FINAL) && row.stored < previous
                    && (previous - row.stored) % SurvivalRecipeSmoke.COST == 0,
                "decreasing active EU");
            if (stalledPages > 0) resumedPages++;
            activePages++;
        } else if (activePages > 0) {
            check(
                activePages >= 2 && row.state == State.IDLE && row.stored == SurvivalRecipeSmoke.FINAL,
                "idle after quartz output");
            finishedPages++;
        } else {
            check(
                row.state == State.IDLE
                    && (row.stored == SurvivalPowerSmoke.PRECHARGE || SurvivalPowerSmoke.STALL && chargingPages > 0
                        && (row.stored == 1024 || row.stored == 1152 || row.stored == 1280)),
                "initial idle balance");
        }
        livePages++;
    }

    private boolean observePower(GuiContainerWrapper window, TerminalUI.PageSync sync, TerminalProtocol page) {
        if (sensorWindow == null) {
            sensorWindow = window;
            sensorNonce = page.nonce;
        }
        check(window == sensorWindow && page.nonce == sensorNonce && page.nonce != emptyNonce, "same sensor window");
        SurvivalPagesSmoke.checkController(window, page, sync.feed.controllerDetails(TerminalUI.PageSync.now()));
        if (SurvivalPowerSmoke.STALL && page.power.hasFlow() && page.power.spentEU == 320) {
            int received = page.power.receivedEU;
            check(received % 128 == 0, "whole packets delivered to MK I");
            if (received > 0 && !sawInput || received == 0 && !sawReserve) {
                System.out.println("GTIE PASS: terminal " + I18n.format("gtie.power.flow", received, 320));
            }
            if (received > 0) sawInput = true;
            else if (sawInput) sawReserve = true;
        }
        if (ACTIONS.contains(Action.PROBE)) check(
            page.slots.cables == 255 && page.slots.sensors == 31
                && page.slots.terminals == 3
                && page.slots.unloadedSensors == 0,
            "installed cover occupies one slot");
        if (!page.page.rows.isEmpty()) {
            Row first = page.page.rows.get(0);
            if (first.hasReading()) check(page.power.status == ControllerPower.Status.RUNNING, "paid MK I");
            if (page.power.status == ControllerPower.Status.RUNNING) seenRunning = true;
            if (first.state == State.NO_POWER) {
                if (page.power.status == ControllerPower.Status.READY) {
                    check(
                        powerRequested && !seenRunning
                            && !depleted
                            && page.power.stored == 128
                            && (readyPage == null || readyPage == page),
                        "only the first packet may precede a paid tick");
                    if (pages != null && readyPage == null) pages.checkRefilled();
                    SurvivalPagesSmoke.checkStateHint(window, translated("help.waiting"));
                    SurvivalPagesSmoke.checkEnergy(window, -1);
                    if (readyPage == null) System.out.println("GTIE PASS: READY 128 EU, no sample before first debit");
                    readyPage = page;
                } else if (pages != null && page.power.status == ControllerPower.Status.DISABLED) {
                    check(
                        pages.readyForPower && !seenRunning
                            && readyPage == null
                            && page.power.stored == 0
                            && page.sequence == 2,
                        "disabled MK I before first MV input");
                } else {
                    check(
                        page.power.status == ControllerPower.Status.LOW_POWER && page.power.stored == 0
                            && (readyPage == null || seenRunning),
                        "drained MK I " + page.power.status + " " + page.power.stored);
                }
            }
        }
        if (pages != null) return pages.observe(window, sync, page, depleted);
        if (filter != null && filter.observe(window, sync, page)) return false;
        if (repair != null && repair.expansion != null) {
            repair.verify();
            return repair.expansion.observe(window, sync, page, x, Y, z + 1, depleted);
        }
        check(page.page.total == 1 && page.page.rows.size() == 1, "one sensor");
        Row row = page.page.rows.get(0);
        check(row.x == x && row.y == Y && row.z == z + 1 && row.face == ForgeDirection.NORTH.ordinal(), "north sensor");
        if (repair != null && row.state == State.DISCONNECTED) {
            check(!replacing && !row.hasReading() && row.stored == -1 && row.capacity == -1, "hidden EU during split");
            verifyLabels(window, row);
            String cable = x + " " + Y + " " + z;
            check(row.removedCable != null && cable.equals(row.removedCable.coordinates()), "broken cable location");
            String hint = I18n.format("gtie.terminal.break_at", cable);
            SurvivalPagesSmoke.checkEnergy(window, -1);
            if (page.sequence == 0) {
                SurvivalPagesSmoke.checkStateHint(
                    window,
                    hint,
                    SurvivalPagesSmoke.expectedOffset(false),
                    translated("copy_break"),
                    translated("focus_break"));
                if (repair.observeSplit(page)) SurvivalPagesSmoke.focusBreak(window, sync, row, hint);
            } else if (page.sequence == 1) {
                SurvivalPagesSmoke.returnFromBreak(window, sync, row, hint);
            } else {
                check(
                    page.sequence == 2 && sync.feed.query()
                        .equals(TerminalQuery.ALL),
                    "restored unfiltered split");
                TextWidget<?> splitStatus = SurvivalPagesSmoke.checkStateHint(
                    window,
                    hint,
                    SurvivalPagesSmoke.expectedOffset(false),
                    translated("copy_break"),
                    translated("focus_break"));
                repair.leaveSplit();
                System.out
                    .println("GTIE PASS: focused the broken cable and returned to all sensors in the same window");
                System.out.println("GTIE PASS: break tooltip " + hint + " " + SurvivalPagesSmoke.expectedOffset(false));
                System.out.println("GTIE Survival: two " + translated("disconnected") + " pages with blank EU");
                Minecraft.getMinecraft().thePlayer.closeScreen();
                SurvivalPagesSmoke.checkNoRepairCopy((Interactable) splitStatus);
                sensorWindow = null;
                replacing = true;
            }
            return false;
        }
        if (stale != null && page != lastReading && stale.observe(window, page, lastReading)) {
            verifyLabels(window, row);
            return false;
        }
        if (row.hasReading()) {
            // Frames can reuse one decoded response until the next four-tick update.
            if (page != lastReading) {
                observeReading(row);
                verifyLabels(window, row);
                if (row.recipeCheckEU > 0 && chargingPages == 1) {
                    String hint = I18n.format("gtie.terminal.help.precharge", 64, 1024);
                    SurvivalPagesSmoke.checkStateHint(window, hint, translated("focus_idle"));
                    System.out.println("GTIE PASS: terminal " + translated("precharge") + " " + hint);
                }
                if (row.energyStall && stalledPages == 1) {
                    SurvivalPagesSmoke
                        .checkStateHint(window, translated("help.energy_stall"), translated("focus_idle"));
                    System.out.println("GTIE PASS: terminal " + translated("energy_stall") + " 0 / " + row.capacity);
                }
                lastReading = page;
                if (repair != null && finishedPages >= 2) {
                    if (replacing) {
                        check(row.removedCable == null, "clear repaired coordinates");
                        SurvivalPagesSmoke.checkRepairedState(window);
                        repair.observeReopened(page);
                    } else repair.idleAfterOutput();
                }
                if (interruption != null) interruption.reading(window, page, activePages);
                if (filter != null && row.state == State.ACTIVE) filter.afterReading(window, sync, row, activePages);
            }
            return false;
        }
        check(
            row.state == State.NO_POWER && !row.hasReading() && row.stored == -1 && row.capacity == -1,
            "no reading while unpowered");
        if (!powerRequested) {
            if (++visible < 20) return false;
            verifyLabels(window, row);
            visible = 0;
            if (PAGES) pages = new SurvivalPagesSmoke(row);
            powerRequested = true;
            return false;
        }
        if (livePages == 0) return false;
        check(livePages >= 2, "repeated powered updates");
        if (SurvivalPowerSmoke.RECIPE) check(finishedPages >= 2, "missing completed recipe updates");
        if (SurvivalPowerSmoke.STALL) check(
            chargingPages >= 2 && stalledPages >= 2 && resumedPages >= 2,
            "visible precharge, pause and recovery");
        if (stale != null) check(stale.recovered(), "missing recovery after stale sample");
        if (interruption != null) check(interruption.recovered(), "missing live recovery after interruption");
        if (filter != null) check(filter.restored(), "missing active reading after search reset");
        if (repair != null) repair.verify();
        if (SurvivalPowerSmoke.STALL) check(sawInput && sawReserve, "live input then reserve on the same MK I");
        lostPower = true;
        verifyLabels(window, row);
        if (!depleted || ++visible < 20) return false;
        System.out.println(
            (REPAIR ? "GTIE Survival: repaired branch, " : "GTIE Survival: same window, ") + livePages
                + " powered updates, "
                + activePages
                + " active, "
                + finishedPages
                + " idle after output, EU hidden again");
        String processing = SurvivalPowerSmoke.RECIPE
            ? (SurvivalPowerSmoke.STALL ? " -> " + translated("precharge") : "") + " -> "
                + translated("active")
                + (SurvivalPowerSmoke.STALL ? " -> " + translated("energy_stall") + " -> " + translated("active") : "")
                + " -> "
                + translated("idle")
                + " "
                + SurvivalRecipeSmoke.FINAL
                + " / "
                + SurvivalPowerSmoke.MACHINE_CAPACITY
            : "";
        System.out.println(
            "GTIE Survival: " + Minecraft.getMinecraft().gameSettings.language
                + " "
                + translated("no_power")
                + " -> "
                + translated("idle")
                + " "
                + SurvivalPowerSmoke.PRECHARGE
                + " / "
                + SurvivalPowerSmoke.MACHINE_CAPACITY
                + processing
                + " -> "
                + translated("no_power"));
        return true;
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END || done) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!started) {
            if (!(mc.currentScreen instanceof GuiMainMenu) || mc.theWorld != null || ++menuTicks < 60) return;
            check(Files.notExists(Paths.get("saves", WORLD)), "fresh world");
            started = true;
            mc.gameSettings.pauseOnLostFocus = false;
            mc.gameSettings.showInventoryAchievementHint = false;
            // Exercise both minus signs in the terminal clipboard and the subsequent X search.
            long seed = PAGES ? 8L : 42L;
            mc.launchIntegratedServer(
                WORLD,
                WORLD,
                new WorldSettings(seed, WorldSettings.GameType.SURVIVAL, false, false, WorldType.FLAT));
            return;
        }
        check(++clientTicks < (KIT ? 2900 : REPAIR ? 1500 : 1200), "timeout sent=" + sent + " confirmed=" + confirmed);
        if (quests != null && quests.beforePlacement(mc)) return;
        if (reviewing) {
            if (quests.review(mc)) finish(mc);
            return;
        }
        if (sent != confirmed || mc.thePlayer == null || mc.theWorld == null || mc.thePlayer.posY < Y) return;
        check(
            mc.thePlayer.getUniqueID()
                .equals(owner) && !mc.playerController.isInCreativeMode(),
            "local Survival owner");
        if (!stacks(mc.thePlayer, sent)) return;
        if (sent > 0 && ((ACTIONS.get(sent - 1) == Action.OPEN_UNBOUND && !setupHint)
            || (ACTIONS.get(sent - 1) == Action.LOCATE_TERMINAL && terminalLookups == 0)
            || (ACTIONS.get(sent - 1) == Action.LOCATE_MK && controllerHints == 0)
            || (ACTIONS.get(sent - 1) == Action.LOCATE_COVER && coverLookups == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_TERMINAL_BRIDGE && terminalBridges == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_COVER_BRIDGE && coverBridges == 0)
            || (ACTIONS.get(sent - 1) == Action.TERMINAL_AT_LIMIT && terminalAlternatives == 0)
            || (ACTIONS.get(sent - 1) == Action.COVER_AT_LIMIT && coverAlternatives == 0)
            || (ACTIONS.get(sent - 1) == Action.SELECT && ACTIONS.contains(Action.LOCATE_MK) && startOptions == 0)
            || (ACTIONS.get(sent - 1) == Action.BIND_EARLY && pathHints == 0)
            || (ACTIONS.get(sent - 1) == Action.COVER_GAP && pairHints == 0)
            || (ACTIONS.get(sent - 1) == Action.CABLE_GAP && firstHints == 0)
            || (ACTIONS.get(sent - 1) == Action.TERMINAL_GAP && terminalHints == 0)
            || (ACTIONS.get(sent - 1) == Action.REPAIR_TERMINAL && terminalRepairs == 0)
            || (ACTIONS.get(sent - 1) == Action.REPAIR_COVER && coverRepairs == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_PAIR_ROOT && pairOptions == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_REMAINING && remainingHints == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_FEED && feedRepairs == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_ROOT && rootRepairs == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_EXTENSION && extensions == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_TERMINAL_FEED && terminalFeeds == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_REPAIR_FEED && repairFeeds == 0)
            || (ACTIONS.get(sent - 1) == Action.REPAIR_AT_LIMIT && limitRepairs == 0)
            || (ACTIONS.get(sent - 1) == Action.PROBE_CABLE && cableHints == 0)
            || (ACTIONS.get(sent - 1) == Action.TRACE_FEED && feedHints == 0)
            || (ACTIONS.get(sent - 1) == Action.TRACE_COVER && otherControllerHints < 1)
            || (ACTIONS.get(sent - 1) == Action.TRACE_CABLE && otherControllerHints < 2)
            || (ACTIONS.get(sent - 1) == Action.TRACE_TERMINAL && otherControllerHints < 3)
            || (ACTIONS.get(sent - 1) == Action.CABLE_LIMIT && cableSlots == 0)
            || (ACTIONS.get(sent - 1) == Action.TERMINAL_LIMIT && terminalSlots == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_FULL && fullProbes == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_ISOLATED && sensorSlots == 0)
            || (ACTIONS.get(sent - 1) == Action.CHECK_COVER && coverOptions == 0)
            || (ACTIONS.get(sent - 1) == Action.FIND_COVER && unboundCovers == 0)
            || (ACTIONS.get(sent - 1) == Action.BIND_FULL && fullHints == 0))) return;
        if (emptyChecked && ACTIONS.contains(Action.PROBE)) {
            if (closeHints == 0 || (sent > ACTIONS.indexOf(Action.PROBE) && !located)) return;
            check(closeHints == 1, "exactly one private terminal closure");
        }
        if (nei != null && sent == 0 && nei.beforePlacement(mc)) return;
        if (PAGES && sent == 0) {
            checkGuide(mc.thePlayer, COVER, "monitoring_cover");
            checkGuide(mc.thePlayer, TOOL, "configuration_tool");
        }
        if (checkingCover) {
            if (sent > ACTIONS.indexOf(Action.PROBE_SENSOR) && liveHints == 0) return;
            if (sent == ACTIONS.size()) {
                if (drainedHints == 0) return;
                check(liveHints == 1 && drainedHints == 1, "one cover reading and one shortfall");
                finish(mc);
                return;
            }
        }
        if ((!emptyChecked && sent == ACTIONS.indexOf(Action.OPEN_EMPTY) + 1)
            || (!replacing && !checkingCover && sent == ACTIONS.indexOf(Action.OPEN_SENSOR) + 1)
            || sent == ACTIONS.size()) {
            if (!(mc.thePlayer.openContainer instanceof ModularContainer)
                || !(mc.currentScreen instanceof GuiContainerWrapper)) return;
            ModularContainer container = (ModularContainer) mc.thePlayer.openContainer;
            GuiContainerWrapper window = (GuiContainerWrapper) mc.currentScreen;
            TerminalUI.PageSync sync = (TerminalUI.PageSync) container.getSyncManager()
                .findSyncHandlerNullable("telemetry", 0);
            TerminalProtocol page = sync == null ? null : sync.display();
            if (page == null) {
                check(stale == null || !powerRequested, "lost terminal updates during polling test");
                if (pages != null && pages.withholding) pages.checkInterrupted(window, sync);
                if (interruption != null && powerRequested) {
                    check(
                        window == sensorWindow && window.inventorySlots == container
                            && container.inventorySlots.isEmpty(),
                        "same read-only window during interruption");
                    interruption.missing(window, sync);
                }
                return;
            }
            check(
                window.inventorySlots == container && container.inventorySlots.isEmpty()
                    && (page.page.index == 0 || pages != null)
                    && mc.thePlayer.getHeldItem() == null,
                "read-only client page");
            String address = (x - 1) + " " + Y + " " + z;
            check(page.controller != null && address.equals(page.controller.coordinates()), "owner MK I location");
            if (!emptyChecked && slots.started()) {
                check(page.nonce == emptyNonce, "slot checks must stay in the same window");
                if (slots.observe(window, sync, page, x, Y + 10, z)) {
                    emptyChecked = true;
                    cutRequested = true;
                }
                return;
            }
            if (!emptyChecked) {
                check(page.page.total == 0 && page.page.rows.isEmpty(), "empty client page");
                if (++visible < 20) return;
                verifyLabels(window, null);
                SurvivalPagesSmoke.copyController(window, page, address);
                check(
                    page.slots.cables == 255 && page.slots.sensors == 32
                        && page.slots.terminals == 3
                        && page.slots.unloadedSensors == 0,
                    "free slots before first cover");
                check(
                    page.power.status == ControllerPower.Status.LOW_POWER && page.power.stored == 0,
                    "empty network shows the unpowered controller");
                System.out.println("GTIE Survival: empty network " + labels(window).get(1));
                emptyNonce = page.nonce;
                if (ACTIONS.contains(Action.PROBE)) slots.start(window, sync);
                else {
                    mc.thePlayer.closeScreen();
                    emptyChecked = true;
                }
                visible = 0;
                System.out.println("GTIE Survival: empty page confirmed");
                return;
            }
            if (!observePower(window, sync, page)) return;
            check(
                mc.theWorld.getTileEntity(x - 1, Y, z) instanceof BaseMetaTileEntity
                    && ((BaseMetaTileEntity) mc.theWorld.getTileEntity(x - 1, Y, z)).getMetaTileID()
                        == MTEIndustrialController.ID
                    && mc.theWorld.getBlock(x, Y, z) == GtieMod.dataCable
                    && mc.theWorld.getBlock(x + TERMINAL_X, Y, z + TERMINAL_Z) == GtieMod.terminal,
                "client blocks after server confirmation");
            if (ACTIONS.contains(Action.PROBE_SENSOR)) {
                checkingCover = true;
                mc.thePlayer.closeScreen();
            } else if (quests == null) finish(mc);
            else reviewing = true;
            return;
        }
        if (mc.currentScreen != null || !mc.thePlayer.onGround) return;
        Action action = ACTIONS.get(sent);
        boolean sneak = action.sneak();
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindSneak.getKeyCode(), sneak);
        if (mc.thePlayer.isSneaking() != sneak) return;
        if (mc.thePlayer.inventory.currentItem != action.slot) {
            KeyBinding.onTick(mc.gameSettings.keyBindsHotbar[action.slot].getKeyCode());
            return;
        }
        if (action == Action.PROBE_SENSOR && !probeReady) return;
        int tx = x + action.offset, tz = z + action.depth;
        if ((action == Action.CABLE_LIMIT || action == Action.TERMINAL_LIMIT) && mc.theWorld.getBlock(tx, action.y, tz)
            != (action == Action.CABLE_LIMIT ? GtieMod.dataCable : GtieMod.terminal)) return;
        // The cable hides NORTH. Aim at the top center for diagnosis and at the northern strip for cover edits.
        // In the repair layout the terminal stands in front of the controller.
        boolean top = action.onMachine() || action.y < Y || (REPAIR && action == Action.SELECT);
        double dx = tx + 0.5 - mc.thePlayer.posX;
        double dz = tz + (action.onMachine() && action != Action.FIND_COVER ? 0.125 : 0.5) - mc.thePlayer.posZ;
        double dy = action.y + (top ? 1 : 0.5) - mc.thePlayer.posY;
        if (action == Action.REPAIR_COVER || action == Action.FREE_ISOLATED
            || action == Action.OTHER_BEFORE_BRIDGE
            || action == Action.OTHER_BEFORE_TERMINAL
            || action == Action.OTHER_BEFORE_REPAIR
            || action == Action.CHOOSE_OTHER
            || action == Action.SELECT_OTHER) {
            if (mc.theWorld.isAirBlock(tx, action.y, tz)) return;
            dx = tx + 0.125 - mc.thePlayer.posX;
            dz = tz - mc.thePlayer.posZ;
        }
        if (action == Action.TERMINAL_GAP && mc.theWorld.getBlock(tx, Y + 2, tz) != GtieMod.terminal) return;
        if (action == Action.COVER_GAP || action == Action.LOCATE_COVER
            || action == Action.FIND_COVER_BRIDGE
            || action == Action.COVER_AT_LIMIT) {
            // Aim at the bottom edge of NORTH to inspect the hidden DOWN cover.
            if (mc.theWorld.getBlock(tx, action.y - 1, tz) != GtieMod.dataCable
                || mc.theWorld.isAirBlock(tx, action.y, tz)) return;
            dz = tz - mc.thePlayer.posZ;
            dy = action.y + 0.125 - mc.thePlayer.posY;
        }
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        mc.thePlayer.rotationPitch = (float) Math.toDegrees(Math.atan2(-dy, Math.hypot(dx, dz)));
        mc.entityRenderer.getMouseOver(1F);
        MovingObjectPosition hit = mc.objectMouseOver;
        check(
            hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK
                && hit.blockX == tx
                && hit.blockY == action.y
                && hit.blockZ == tz
                && (!top || hit.sideHit == ForgeDirection.UP.ordinal()),
            "client aim " + action);
        KeyBinding.onTick(mc.gameSettings.keyBindUseItem.getKeyCode());
        sent++;
    }

    private void finish(Minecraft mc) throws IOException {
        done = true;
        if (ACTIONS.contains(Action.PROBE)) {
            check(pathHints == 1 && extensions == 1, "one setup address and one extension before binding");
            check(firstHints == 1 && pairHints == 1, "one cable order from each target");
            check(controllerHints == 1 && startOptions == 1, "separate controller lookup and selection");
            check(terminalLookups == 1 && terminalHints == 1, "one terminal lookup and one cable order");
            check(coverLookups == 1, "one cover lookup through its facing cable");
            check(otherControllerHints == 3, "other MK I via cover, cable and terminal");
            check(feedHints == 1, "one eligible MK I before binding the cover");
            check(terminalFeeds == 1 && repairFeeds == 1, "one MK I for terminal setup and one for repair");
            check(pairOptions == 1 && limitRepairs == 1, "one pair preview and one alternative at the cable limit");
            check(terminalBridges == 1 && coverBridges == 1, "one MK I and cable in order for each endpoint");
            check(terminalAlternatives == 1 && coverAlternatives == 1, "one alternative for each full endpoint type");
            check(feedRepairs == 1 && rootRepairs == 1, "one repair option from each live input");
            check(cableSlots == 1 && terminalSlots == 1, "one isolated address for each full block type");
            check(
                terminalRepairs == 1 && coverRepairs == 1 && remainingHints == 1,
                "live repair route once per target");
            check(fullProbes == 1 && coverOptions == 1, "cover offered only with the last slot free");
            check(cableHints == 1, "one localized junction with the direction to MK I");
            check(unboundCovers == 1, "one north cover in the local diagnostic");
            check(fullHints == 1, "one localized sensor capacity message");
            check(sensorSlots == 1, "one localized cover address and face");
            System.out.println("GTIE PASS: localized 32-sensor refusal, same installed cover bound on retry");
            check(closeHints == 1 && located && sensorNonce != emptyNonce, "localized closure, probe and fresh window");
            System.out.println(
                "GTIE PASS: private terminal closure, tool located " + x
                    + " "
                    + Y
                    + " "
                    + z
                    + ", cable rebound and fresh nonce");
        }
        // Follow GuiIngameMenu's Save and Quit path. loadWorld(null) waits for the server to stop.
        MinecraftServer integrated = mc.getIntegratedServer();
        mc.thePlayer.closeScreen();
        mc.theWorld.sendQuittingDisconnectingPacket();
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
        check(
            integrated.isServerStopped() && mc.theWorld == null && mc.currentScreen instanceof GuiMainMenu,
            "return to main menu after shutdown");
        if (REPAIR) {
            check(repairDiagnostics == 2, "missing localized place and bind hints");
            check(pickaxeHints == 2 && wrenchHints == 1 && monitorHints == 1, "missing localized harvest hints");
        }
        UUID replacement = repair == null ? null : repair.verifySave(owner);
        if (quests != null) {
            quests.verifySave(Paths.get("saves", WORLD, "betterquesting"), mc.gameSettings.language);
            Files.write(
                Paths.get("survival-" + PROFILE + ".passed"),
                quests.assemblyRecord(replacement),
                StandardOpenOption.CREATE_NEW);
        }
        if (SurvivalPowerSmoke.RECIPE) Files.createFile(Paths.get("survival-recipe.passed"));
        if (filter != null) Files.createFile(Paths.get("survival-filter.passed"));
        if (stale != null) Files.createFile(Paths.get("survival-stale.passed"));
        if (interruption != null) Files.createFile(Paths.get("survival-interrupt.passed"));
        if (nei != null) Files.createFile(Paths.get("survival-nei.passed"));
        if (pages != null) Files.createFile(Paths.get("survival-pages.passed"));
        Files.createFile(Paths.get("survival-client.passed"));
        System.out.println(
            "GTIE PASS: Survival client, " + ACTIONS.size()
                + (WINDOW ? " network interactions after Assembler pickup" : " interactions")
                + ", owner, cover consumed, live EU and safe stop");
        mc.shutdown();
    }

    static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError("GTIE Survival: " + message);
    }
}
