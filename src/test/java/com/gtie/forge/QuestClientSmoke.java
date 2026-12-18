package com.gtie.forge;

import static com.gtie.forge.NetworkMilestone.DIAGNOSE;
import static com.gtie.forge.NetworkMilestone.EXPAND;
import static com.gtie.forge.NetworkMilestone.TELEMETRY;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.resources.Language;
import net.minecraft.client.resources.LanguageManager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.StatCollector;

import com.google.gson.JsonParser;

import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.questing.tasks.ITask;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api2.utils.QuestTranslation;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Read stopped solo fixtures into detached registries at the main menu. No login or default quest import. */
@SideOnly(Side.CLIENT)
public final class QuestClientSmoke {

    private static final String[] LOCALES = { "en_US", "ru_RU", "de_DE" };
    private static final UUID OWNER = UUID.fromString("41c82c87-7afb-4024-ba57-13d2c99cae77");
    private static final UUID OTHER = new UUID(4, 7);
    private final Path snapshots;
    private int ticks, index;

    QuestClientSmoke(Path snapshots) {
        this.snapshots = snapshots;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) throws IOException {
        if (event.phase != TickEvent.Phase.END || index >= LOCALES.length) return;
        Minecraft client = Minecraft.getMinecraft();
        if (!(client.currentScreen instanceof GuiMainMenu) || client.theWorld != null || ++ticks % 40 != 0) return;
        try {
            verify(client, LOCALES[index++]);
            if (index == LOCALES.length) {
                Files.createFile(Paths.get("quest-client.passed"));
                client.shutdown();
            }
        } catch (IOException | RuntimeException | AssertionError failure) {
            client.shutdown();
            throw failure;
        }
    }

    private void verify(Minecraft client, String locale) throws IOException {
        LanguageManager manager = client.getLanguageManager();
        for (Language language : manager.getLanguages()) {
            if (locale.equals(language.getLanguageCode())) manager.setCurrentLanguage(language);
        }
        check(
            locale.equals(
                manager.getCurrentLanguage()
                    .getLanguageCode()),
            "missing language " + locale);
        client.gameSettings.language = locale;
        client.refreshResources();

        QuestDatabase db = readChapter(snapshots.resolve("verified/betterquesting"), locale);
        // Reuse the registry in both directions to expose stale completion flags.
        progress(db, "saved", 7);
        progress(db, "restored", 10);
        progress(db, "control", 10);
        progress(db, "repaired", 11);
        progress(db, "repair-control", 11);
        progress(db, "expanded", 12);
        progress(db, "verified", 12);
        progress(db, "saved", 7);
        progress(db, "verified", 12);
        System.out
            .println("GTIE PASS: BQ client " + locale + " 26 strings, five tasks, 15 links, 7/10/10/11/11/12/12/7/12");
    }

    static QuestDatabase readChapter(Path directory, String locale) throws IOException {
        NBTTagCompound saved = read(directory.resolve("QuestDatabase.json"));
        check("3.8.92-GTNH".equals(saved.getString("build")), "unexpected BQ version");
        QuestDatabase db = new QuestDatabase();
        db.readFromNBT(saved.getTagList("questDatabase", 10), false);
        QuestLineDatabase lines = new QuestLineDatabase();
        lines.readFromNBT(saved.getTagList("questLines", 10), false);
        verifyChapter(db, lines, locale);
        return db;
    }

    static void verifyChapter(QuestDatabase db, QuestLineDatabase lines, String locale) throws IOException {
        UUID id = QuestChapter.LINE;
        IQuestLine line = lines.get(id);
        check(lines.size() == 1 && line != null && lines.getOrderIndex(id) == 0, "line order");
        check(
            db.size() == 12 && db.keySet()
                .equals(line.keySet()),
            "line membership");

        Map<String, String> text = translations("gtie", locale);
        check(
            text.keySet()
                .stream()
                .filter(key -> key.startsWith("betterquesting.quest"))
                .count() == 26,
            "quest translation count");
        translated(text, QuestTranslation.buildQuestLineNameKey(id), QuestTranslation.translateQuestLineName(id, line));
        translated(
            text,
            QuestTranslation.buildQuestLineDescriptionKey(id),
            QuestTranslation.translateQuestLineDescription(id, line));
        int edges = 0;
        for (Map.Entry<UUID, IQuest> entry : db.entrySet()) {
            IQuest quest = entry.getValue();
            UUID key = entry.getKey();
            translated(text, QuestTranslation.buildQuestNameKey(key), QuestTranslation.translateQuestName(key, quest));
            translated(
                text,
                QuestTranslation.buildQuestDescriptionKey(key),
                QuestTranslation.translateQuestDescription(key, quest));
            check(
                quest.getTasks()
                    .size() == 1
                    && quest.getRewards()
                        .size() == 0,
                "tasks or rewards");
            check(
                db.keySet()
                    .containsAll(quest.getRequirements()),
                "external prerequisite");
            edges += quest.getRequirements()
                .size();
        }
        check(edges == 15, "prerequisite count");
        for (NetworkMilestone event : NetworkMilestone.values()) {
            IQuest quest = db.get(event.quest);
            ITask task = quest.getTasks()
                .getValue(0);
            check(
                quest.getRequirements()
                    .equals(event.parents),
                "event prerequisites");
            check(task instanceof NetworkQuestTask && event.task.equals(task.getFactoryID()), "event type");
            String key = task.getUnlocalisedName();
            translated(text, key, QuestTranslation.translate(key));
        }
    }

    private void progress(QuestDatabase db, String name, int count) throws IOException {
        readProgress(db, snapshots.resolve(name + "/betterquesting"), OWNER, count);
    }

    static void readProgress(QuestDatabase db, Path directory, UUID owner, int count) throws IOException {
        String name = directory.toString();
        NBTTagCompound data = read(directory.resolve("QuestProgress/" + owner + ".json"));
        NBTTagList records = data.getTagList("questProgress", 10);
        // BQ only replaces rows present in the input. A missing ID would retain credit from the last snapshot.
        Set<UUID> remaining = new HashSet<>(db.keySet());
        for (int i = 0; i < records.tagCount(); i++) {
            NBTTagCompound row = records.getCompoundTagAt(i);
            UUID id = NBTConverter.UuidValueType.QUEST.readId(row);
            check(remaining.remove(id), name + " unknown or duplicate quest " + id);
            checkSoloCredit(row, db.get(id), owner);
        }
        check(remaining.isEmpty(), "missing progress " + name);
        db.readProgressFromNBT(records, false);
        verifyProgress(db, owner, count, name);
    }

    // Validate the raw rows before BQ can collapse duplicate users or ignore an unexpected task.
    private static void checkSoloCredit(NBTTagCompound row, IQuest quest, UUID owner) {
        NBTTagList tasks = row.getTagList("tasks", 10);
        NBTTagCompound task = tasks.getCompoundTagAt(0);
        check(
            tasks.tagCount() == 1 && quest.getTasks()
                .getValue(0)
                .getFactoryID()
                .toString()
                .equals(task.getString("taskID")),
            "saved task identity");
        NBTTagList users = task.getTagList("completeUsers", 8);
        NBTTagList completed = row.getTagList("completed", 10);
        check(users.tagCount() == completed.tagCount() && users.tagCount() <= 1, "solo completion count");
        if (users.tagCount() == 0) return;
        NBTTagCompound credit = completed.getCompoundTagAt(0);
        check(
            owner.toString()
                .equals(credit.getString("uuid"))
                && owner.toString()
                    .equals(users.getStringTagAt(0))
                && credit.getLong("timestamp") > 0
                && !credit.getBoolean("claimed"),
            "owner completion without claim");
    }

    static Map<UUID, Long> credits(QuestDatabase db, UUID owner, int count) {
        Map<UUID, Long> result = new HashMap<>();
        for (Map.Entry<UUID, IQuest> entry : db.entrySet()) {
            NBTTagCompound credit = entry.getValue()
                .getCompletionInfo(owner);
            if (credit == null) continue;
            // hasClaimed() always returns true for reward-free quests in BQ 3.8.92.
            check(!credit.getBoolean("claimed") && credit.getLong("timestamp") > 0, "unexpected saved claim");
            result.put(entry.getKey(), credit.getLong("timestamp"));
        }
        check(result.size() == count, "expected " + count + " credits");
        return result;
    }

    static void verifyProgress(QuestDatabase db, UUID owner, int count, String name) {
        Set<UUID> completed = new HashSet<>(QuestWorldSmoke.SAVED);
        if (count >= 10) {
            completed.addAll(TELEMETRY.parents);
            completed.add(TELEMETRY.quest);
        }
        if (count >= 11) completed.add(DIAGNOSE.quest);
        if (count == 12) completed.add(EXPAND.quest);
        check(
            completed.size() == count && db.keySet()
                .containsAll(completed),
            "expected membership");
        for (UUID id : db.keySet()) {
            IQuest quest = db.get(id);
            ITask task = quest.getTasks()
                .getValue(0);
            boolean done = completed.contains(id);
            check(quest.isComplete(owner) == done && task.isComplete(owner) == done, name + " owner " + id);
            check(!quest.isComplete(OTHER) && !task.isComplete(OTHER), name + " foreign " + id);
        }
    }

    private static NBTTagCompound read(Path path) throws IOException {
        // BQ's JsonHelper can write a backup next to malformed input. Keep stopped snapshots read-only.
        try (BufferedReader input = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            return NBTConverter.JSONtoNBT_Object(
                new JsonParser().parse(input)
                    .getAsJsonObject(),
                new NBTTagCompound(),
                true);
        }
    }

    private static Map<String, String> translations(String mod, String locale) throws IOException {
        String path = "/assets/" + mod + "/lang/" + locale + ".lang";
        InputStream stream = QuestClientSmoke.class.getResourceAsStream(path);
        check(stream != null, path);
        Map<String, String> result = new HashMap<>();
        try (BufferedReader input = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = input.readLine()) != null) {
                int split = line.indexOf('=');
                if (split > 0 && !line.startsWith("#")) {
                    check(result.put(line.substring(0, split), line.substring(split + 1)) == null, "duplicate key");
                }
            }
        }
        return result;
    }

    private static void translated(Map<String, String> text, String key, String value) {
        check(StatCollector.canTranslate(key) && !value.isEmpty() && value.equals(text.get(key)), "translation " + key);
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError("GTIE quest client: " + reason);
    }
}
