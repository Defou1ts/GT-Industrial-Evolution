package com.gtie.forge;

import java.io.File;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestLine;
import betterquesting.api.utils.JsonHelper;
import betterquesting.api.utils.NBTConverter;
import betterquesting.api.utils.UuidConverter;
import betterquesting.questing.QuestDatabase;
import betterquesting.questing.QuestLineDatabase;

/** Decode into detached BQ registries before touching a disposable world's definitions. */
final class QuestChapter {

    static final UUID LINE = UUID.fromString("03f2026b-4a3c-581d-a487-af400cb897db");

    enum Result {
        ADDED,
        UNCHANGED,
        CONFLICT
    }

    private final QuestDatabase additions = new QuestDatabase();
    private final IQuestLine line;

    QuestChapter(File staging) {
        additions.readFromNBT(QuestSmoke.readFragments(staging, new HashMap<>(), 12), false);
        File file = new File(staging.getParentFile(), "bq-lines/network-" + UuidConverter.encodeUuid(LINE) + ".json");
        NBTTagCompound tag = NBTConverter.JSONtoNBT_Object(JsonHelper.ReadFromFile(file), new NBTTagCompound(), true);
        NBTTagList books = new NBTTagList();
        books.appendTag(tag);
        QuestLineDatabase detached = new QuestLineDatabase();
        detached.readFromNBT(books, false);
        line = detached.get(LINE);
        if (line == null || line.size() != 12
            || !line.keySet()
                .equals(additions.keySet()))
            throw new AssertionError("GTIE BQ staged membership");
        for (IQuest quest : additions.values()) {
            if (!additions.keySet()
                .containsAll(quest.getRequirements())) throw new AssertionError("GTIE BQ external prerequisite");
        }
    }

    Result appendTo(QuestDatabase quests, QuestLineDatabase lines) {
        IQuestLine existing = lines.get(LINE);
        if (existing != null) {
            // Compare definitions only. A retry must leave all player state on the original objects.
            if (!line.writeToNBT(new NBTTagCompound())
                .equals(existing.writeToNBT(new NBTTagCompound()))) return Result.CONFLICT;
            for (Map.Entry<UUID, IQuest> entry : additions.entrySet()) {
                IQuest current = quests.get(entry.getKey());
                if (current == null || !entry.getValue()
                    .writeToNBT(new NBTTagCompound())
                    .equals(current.writeToNBT(new NBTTagCompound()))) return Result.CONFLICT;
            }
            return Result.UNCHANGED;
        }
        if (!Collections.disjoint(quests.keySet(), additions.keySet())) return Result.CONFLICT;
        // Reject orphaned references that would silently attach existing content to the new quests.
        for (IQuestLine other : lines.values()) {
            if (!Collections.disjoint(other.keySet(), additions.keySet())) return Result.CONFLICT;
        }
        for (IQuest other : quests.values()) {
            if (!Collections.disjoint(other.getRequirements(), additions.keySet())) return Result.CONFLICT;
        }
        // BQ 3.8.92 readFromNBT(..., true) still clears lineOrder. Append without re-reading the live DB.
        int order = lines.size();
        quests.putAll(additions);
        lines.put(LINE, line);
        lines.setOrderIndex(LINE, order);
        return Result.ADDED;
    }
}
