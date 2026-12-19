package com.gtie.forge;

import static com.gtie.forge.NetworkMilestone.DIAGNOSE;
import static com.gtie.forge.NetworkMilestone.EXPAND;
import static com.gtie.forge.NetworkMilestone.TELEMETRY;
import static com.gtie.forge.SurvivalClientSmoke.check;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraftforge.client.event.GuiScreenEvent;

import betterquesting.api.api.QuestingAPI;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api2.cache.QuestCache;
import betterquesting.api2.client.gui.controls.PanelButtonQuest;
import betterquesting.api2.client.gui.panels.IGuiCanvas;
import betterquesting.api2.client.gui.panels.IGuiPanel;
import betterquesting.api2.client.gui.panels.lists.CanvasQuestLine;
import betterquesting.client.gui2.GuiQuestLines;
import betterquesting.handlers.SaveLoadHandler;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;
import betterquesting.storage.QuestSettings;
import bq_standard.handlers.EventHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent.PlayerLoggedInEvent;

/** Integrated BQ shares its databases with the local client. Only the server supplies items and changes quests. */
public final class SurvivalQuestSmoke {

    static final int EXPECTED = SurvivalClientSmoke.EXPAND ? 12 : SurvivalClientSmoke.REPAIR ? 11 : 10;

    // NORMAL visibility shows the unlocked root and its four immediate successors on a fresh profile.
    private static final Set<UUID> FIRST = new HashSet<>(
        Arrays.asList(
            QuestWorldSmoke.TRANSCEIVER,
            QuestWorldSmoke.CABLE,
            QuestWorldSmoke.COVER,
            QuestWorldSmoke.TOOL,
            QuestWorldSmoke.PROCESSOR));

    private final QuestDatabase db = QuestDatabase.INSTANCE;
    private final QuestLineDatabase lines = QuestLineDatabase.INSTANCE;
    private final SurvivalKitSmoke kit = SurvivalClientSmoke.KIT ? new SurvivalKitSmoke() : null;
    private UUID owner;
    private volatile boolean installed, seen, complete;
    private int ticks, wait;
    private Map<UUID, Long> original, completed;

    void install(EntityPlayerMP player) {
        owner = player.getUniqueID();
        check(owner.equals(QuestingAPI.getQuestingUUID(player)), "server quest owner");
        check(
            db.isEmpty() && lines.isEmpty() && !QuestSettings.INSTANCE.getProperty(NativeProps.EDIT_MODE),
            "fresh BQ world outside edit mode");
        QuestChapter chapter = new QuestChapter(new File(System.getProperty("gtie.survivalQuests")));
        check(chapter.appendTo(db, lines) == QuestChapter.Result.ADDED, "install network line");
        SaveLoadHandler.INSTANCE.markDirty();
        installed = true;
    }

    SurvivalAssemblerSmoke assembler() {
        return kit == null ? null : kit.assembler;
    }

    boolean retrieved(EntityPlayerMP player) {
        if (!seen) return false;
        if (kit != null && !kit.equipmentReady(player, db)) return false;
        check(++ticks <= 540, "waiting for seven BQ retrievals");
        if (ticks == 1 && kit == null) {
            check(
                player.inventory.getStackInSlot(9) == null && player.inventory.getStackInSlot(10) == null,
                "empty component slots");
            player.inventory.setInventorySlotContents(9, new ItemStack(GtieMod.dataTransceiver, 2));
            player.inventory.setInventorySlotContents(10, new ItemStack(GtieMod.controlProcessor, 2));
            if (!SurvivalClientSmoke.REPAIR) checkLoginRetrieval(player);
            else if (!SurvivalClientSmoke.EXPAND) checkPickupRetrieval(player);
            player.inventoryContainer.detectAndSendChanges();
        }
        // Only the supplied-item control requests scans. The crafted kit must advance without test intervention.
        if (kit == null && ticks % 20 == 1) EventHandler.schedulePlayerInventoryCheck(player);
        if (kit != null && !SurvivalClientSmoke.WINDOW) {
            SurvivalKitSmoke.checkHeldOnUnlock(db.get(QuestWorldSmoke.CONTROLLER), owner, "controller");
            SurvivalKitSmoke.checkHeldOnUnlock(db.get(QuestWorldSmoke.TERMINAL), owner, "terminal");
        }
        int count = 0;
        for (IQuest quest : db.values()) {
            if (quest.isComplete(owner)) count++;
        }
        if (ticks % 60 == 0) System.out.println("GTIE BQ Survival: " + count + " retrievals after " + ticks + " ticks");
        if (count < 7) return false;
        for (NetworkMilestone event : NetworkMilestone.values()) {
            IQuest quest = db.get(event.quest);
            check(
                !quest.isComplete(owner) && !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "early event " + event);
        }
        check(count == 7, "exactly seven retrievals");
        if (kit != null) {
            original = QuestClientSmoke.credits(db, owner, 7);
            kit.verifyRetrievals(player, original);
        } else check(
            ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(9), new ItemStack(GtieMod.dataTransceiver, 2))
                && ItemStack.areItemStacksEqual(
                    player.inventory.getStackInSlot(10),
                    new ItemStack(GtieMod.controlProcessor, 2)),
            "non-consuming BQ retrievals");
        System.out.println("GTIE BQ Survival: seven retrievals before placement");
        return true;
    }

    private void checkPickupRetrieval(EntityPlayerMP player) {
        IQuest first = db.get(QuestWorldSmoke.TRANSCEIVER);
        EntityItem drop = new EntityItem(
            player.worldObj,
            player.posX,
            player.posY,
            player.posZ,
            player.inventory.decrStackSize(9, 1));
        drop.delayBeforeCanPickup = 1;
        drop.onCollideWithPlayer(player);
        check(
            !drop.isDead && !first.getTasks()
                .getValue(0)
                .isComplete(owner) && player.inventory.getStackInSlot(9).stackSize == 1,
            "delayed pickup credited a missing transceiver");
        drop.delayBeforeCanPickup = 0;
        drop.onCollideWithPlayer(player);
        check(
            drop.isDead
                && ItemStack
                    .areItemStacksEqual(player.inventory.getStackInSlot(9), new ItemStack(GtieMod.dataTransceiver, 2))
                && first.getTasks()
                    .getValue(0)
                    .isComplete(owner)
                && !first.isComplete(owner),
            "pickup must register both transceivers before the next tick");
        check(
            !db.get(QuestWorldSmoke.PROCESSOR)
                .getTasks()
                .getValue(0)
                .isComplete(owner),
            "pickup credited locked processors");
        System.out.println("GTIE PASS: pickup registers the pair before the next inventory check");
    }

    // Exercise only the GTIE handler on the supplied stacks, before the book receives an inventory update.
    private void checkLoginRetrieval(EntityPlayerMP player) {
        IQuest first = db.get(QuestWorldSmoke.TRANSCEIVER);
        check(
            !first.getTasks()
                .getValue(0)
                .isComplete(owner),
            "premature login credit");
        new AssemblerRetrievals().joined(new PlayerLoggedInEvent(player));
        check(
            first.getTasks()
                .getValue(0)
                .isComplete(owner) && !first.isComplete(owner),
            "login detects the pair and leaves completion to BQ");
        for (IQuest quest : db.values()) {
            if (quest != first) check(
                !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "locked login task");
        }
        check(
            ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(9), new ItemStack(GtieMod.dataTransceiver, 2)),
            "login consumed the pair");
        System.out.println("GTIE PASS: login detects only the unlocked pair before inventory sync");
    }

    boolean readyToBreak() {
        if (!db.get(TELEMETRY.quest)
            .isComplete(owner)) return false;
        QuestClientSmoke.verifyProgress(db, owner, 10, "before cable removal");
        check(
            db.get(DIAGNOSE.quest)
                .isUnlocked(owner)
                && !db.get(EXPAND.quest)
                    .isUnlocked(owner),
            "diagnosis ready");
        Map<UUID, Long> observed = QuestClientSmoke.credits(db, owner, 10);
        if (kit != null) {
            check(
                observed.entrySet()
                    .containsAll(original.entrySet()),
                "changed crafted retrieval before repair");
            System.out.println("GTIE Survival kit: seven original retrieval timestamps intact before cable removal");
        }
        original = observed;
        return true;
    }

    void checkDiagnosis(boolean recovered) {
        IQuest quest = db.get(DIAGNOSE.quest);
        check(
            quest.getTasks()
                .getValue(0)
                .isComplete(owner) == recovered,
            "diagnosis requires a fresh paid sample");
        if (!recovered) check(!quest.isComplete(owner), "early diagnosis credit");
    }

    boolean readyToExpand(EntityPlayerMP player) {
        if (!db.get(DIAGNOSE.quest)
            .isComplete(owner)) return false;
        QuestClientSmoke.verifyProgress(db, owner, 11, "before expansion");
        check(
            db.get(EXPAND.quest)
                .isUnlocked(owner),
            "expansion unlocked");
        Map<UUID, Long> diagnosed = QuestClientSmoke.credits(db, owner, 11);
        check(
            diagnosed.entrySet()
                .containsAll(original.entrySet()),
            "changed pre-repair credit");
        original = diagnosed;
        if (kit != null) kit.beforeExpansion(player);
        return true;
    }

    void checkExpansion(boolean fresh) {
        IQuest quest = db.get(EXPAND.quest);
        check(
            quest.getTasks()
                .getValue(0)
                .isComplete(owner) == fresh,
            "expansion requires eight reporting hosts");
        if (!fresh) {
            check(!quest.isComplete(owner), "early expansion credit");
            check(original.equals(QuestClientSmoke.credits(db, owner, 11)), "changed credits before eighth host");
        }
    }

    void afterPower(EntityPlayerMP player) {
        if (complete) return;
        check(++wait <= 120, "waiting for automatic BQ completion");
        NetworkMilestone last = SurvivalClientSmoke.EXPAND ? EXPAND : SurvivalClientSmoke.REPAIR ? DIAGNOSE : TELEMETRY;
        if (!db.get(last.quest)
            .isComplete(owner)) return;
        QuestClientSmoke.verifyProgress(db, owner, EXPECTED, "integrated server");
        check(
            db.get(DIAGNOSE.quest)
                .isUnlocked(owner)
                && db.get(EXPAND.quest)
                    .isUnlocked(owner) == SurvivalClientSmoke.REPAIR,
            "next unlock");
        if (SurvivalClientSmoke.REPAIR || kit != null) {
            completed = QuestClientSmoke.credits(db, owner, EXPECTED);
            check(
                completed.entrySet()
                    .containsAll(original.entrySet()),
                "changed earlier credit");
        }
        if (kit != null && SurvivalClientSmoke.EXPAND) kit.afterExpansion(player);
        complete = true;
    }

    // Client thread only. Wait for a rendered frame, not just the construction of the screen.
    private GuiQuestLines screen;
    private boolean drawn;

    @SubscribeEvent
    public void drawn(GuiScreenEvent.DrawScreenEvent.Post event) {
        SurvivalAssemblerSmoke assembler = assembler();
        if (assembler != null) assembler.drawn(event.gui);
        if (screen != null && event.gui == screen) drawn = true;
    }

    boolean beforePlacement(Minecraft client) throws IOException {
        SurvivalAssemblerSmoke assembler = assembler();
        if (assembler != null && assembler.client(client)) return true;
        if (seen && kit != null && client.thePlayer != null) kit.observe(client.thePlayer);
        if (seen || !installed) return false;
        if (client.thePlayer != null && (client.currentScreen == null || client.currentScreen == screen)
            && inspect(client, false)) seen = true;
        return true;
    }

    boolean review(Minecraft client) throws IOException {
        if (!complete) return false;
        if (screen == null) client.thePlayer.closeScreen();
        return inspect(client, true);
    }

    boolean reopen(Minecraft client, UUID restoredOwner) throws IOException {
        owner = restoredOwner;
        if (screen == null) {
            open(client);
            // A cold client with completions has no selected chapter. Use BQ's normal quest navigation.
            screen.navigateToQuest(DIAGNOSE.quest);
            return false;
        }
        return inspect(client, true);
    }

    private void open(Minecraft client) {
        check(owner.equals(QuestingAPI.getQuestingUUID(client.thePlayer)), "client quest owner");
        screen = new GuiQuestLines(null);
        drawn = false;
        client.displayGuiScreen(screen);
    }

    private boolean inspect(Minecraft client, boolean finished) throws IOException {
        if (screen == null) {
            open(client);
            return false;
        }
        check(client.currentScreen == screen, "live quest screen");
        if (!drawn) return false;
        QuestClientSmoke.verifyChapter(db, lines, client.gameSettings.language);
        CanvasQuestLine canvas = findLine(screen);
        check(canvas != null && canvas.getQuestLine() == lines.get(QuestChapter.LINE), "network line on screen");
        Set<UUID> visible = new HashSet<>();
        for (PanelButtonQuest button : canvas.getQuestButtons()) {
            Map.Entry<UUID, IQuest> entry = button.getStoredValue();
            check(visible.add(entry.getKey()) && db.get(entry.getKey()) == entry.getValue(), "live quest button");
        }
        for (Map.Entry<UUID, IQuest> entry : db.entrySet()) {
            check(
                visible.contains(entry.getKey()) == QuestCache.isQuestShown(entry.getValue(), owner, client.thePlayer),
                "quest visibility " + entry.getKey());
            IQuest quest = entry.getValue();
            if (!finished) check(
                !quest.isComplete(owner) && !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "fresh owner");
        }
        check(visible.equals(finished ? db.keySet() : FIRST), "quest buttons");
        if (finished) QuestClientSmoke.verifyProgress(db, owner, EXPECTED, "client");
        System.out.println(
            "GTIE BQ Survival: " + client.gameSettings.language
                + " rendered "
                + visible.size()
                + " buttons, "
                + (finished ? EXPECTED : 0)
                + " complete");
        client.displayGuiScreen(null);
        screen = null;
        return true;
    }

    private static CanvasQuestLine findLine(IGuiCanvas parent) {
        for (IGuiPanel child : parent.getChildren()) {
            if (child instanceof CanvasQuestLine) return (CanvasQuestLine) child;
            if (child instanceof IGuiCanvas) {
                CanvasQuestLine line = findLine((IGuiCanvas) child);
                if (line != null) return line;
            }
        }
        return null;
    }

    byte[] assemblyRecord(UUID replacement) {
        return kit == null ? new byte[0] : kit.record(replacement);
    }

    void verifySave(Path directory, String locale) throws IOException {
        QuestDatabase saved = QuestClientSmoke.readChapter(directory, locale);
        QuestClientSmoke.readProgress(saved, directory, owner, EXPECTED);
        if (SurvivalClientSmoke.REPAIR || kit != null)
            check(completed.equals(QuestClientSmoke.credits(saved, owner, EXPECTED)), "changed saved credits");
        if (kit != null && SurvivalClientSmoke.REPAIR) {
            System.out.println(
                SurvivalClientSmoke.EXPAND
                    ? "GTIE PASS: BQ kit expansion, seven crafted retrievals and twelve saved completions"
                    : "GTIE PASS: BQ kit repair, seven crafted retrievals and eleven saved completions");
            return;
        }
        if (kit != null) {
            System.out.println("GTIE PASS: BQ Survival kit, seven crafted retrievals and ten saved completions");
            return;
        }
        if (SurvivalClientSmoke.REPAIR) {
            System.out.println(
                SurvivalClientSmoke.EXPAND ? "GTIE PASS: BQ expansion, eleven original timestamps and eighth host"
                    : "GTIE PASS: BQ repair, ten original timestamps and diagnosis, expansion pending");
            return;
        }
        System.out.println("GTIE PASS: BQ Survival, twelve quests, ten owner completions in stopped save");
    }
}
