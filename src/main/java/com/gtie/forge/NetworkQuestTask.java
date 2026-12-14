package com.gtie.forge;

import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ResourceLocation;

import betterquesting.api.api.ApiReference;
import betterquesting.api.api.QuestingAPI;
import betterquesting.api.enums.EnumLogic;
import betterquesting.api.properties.NativeProps;
import betterquesting.api.questing.IQuest;
import betterquesting.api.questing.IQuestDatabase;
import betterquesting.api.questing.tasks.ITask;
import betterquesting.api2.client.gui.misc.IGuiRect;
import betterquesting.api2.client.gui.panels.IGuiPanel;
import betterquesting.api2.registry.IFactoryData;
import betterquesting.api2.utils.ParticipantInfo;
import bq_standard.tasks.base.TaskBase;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Optional BQ adapter. BQ owns per-player task persistence and the normal quest completion pass. */
final class NetworkQuestTask extends TaskBase {

    private final NetworkMilestone milestone;

    private NetworkQuestTask(NetworkMilestone milestone) {
        this.milestone = milestone;
    }

    static void register() {
        for (NetworkMilestone event : NetworkMilestone.values()) {
            QuestingAPI.getAPI(ApiReference.TASK_REG)
                .register(new Factory(event));
            event.listener = listener(QuestingAPI.getAPI(ApiReference.QUEST_DB), event);
        }
    }

    static BiConsumer<MTEIndustrialController, UUID> listener(IQuestDatabase database, NetworkMilestone event) {
        return (machine, owner) -> {
            IQuest quest = database.get(event.quest);
            if (quest == null || quest.getTasks()
                .size() != 1) return;
            ITask task = quest.getTasks()
                .getValue(0);
            if (!(task instanceof NetworkQuestTask) || ((NetworkQuestTask) task).milestone != event
                || task.isComplete(owner)) return;
            // Reject copied tasks, altered prerequisites and non-personal progress.
            if (!event.parents.equals(quest.getRequirements())
                || quest.getProperty(NativeProps.LOGIC_QUEST) != EnumLogic.AND
                || quest.getProperty(NativeProps.LOGIC_TASK) != EnumLogic.AND
                || quest.getProperty(NativeProps.GLOBAL)
                || quest.getProperty(NativeProps.GLOBAL_SHARE)
                || quest.getProperty(NativeProps.REPEAT_TIME) >= 0
                || quest.isComplete(owner)) return;
            for (UUID id : event.parents) {
                IQuest parent = database.get(id);
                if (parent == null || parent.getProperty(NativeProps.GLOBAL) || !parent.isComplete(owner)) return;
            }
            if (!machine.canConfigure(owner)) return;
            if (event == NetworkMilestone.EXPAND && !machine.hasExpandedNetwork(owner)) return;
            task.setComplete(owner);
        };
    }

    @Override
    public ResourceLocation getFactoryID() {
        return milestone.task;
    }

    @Override
    public String getUnlocalisedName() {
        return "gtie.task." + milestone.task.getResourcePath();
    }

    @Override
    public void detect(ParticipantInfo participant, Map.Entry<UUID, IQuest> quest) {
        // Deliberately inert. A Detect request carries no server evidence.
    }

    @Override
    public NBTTagCompound writeToNBT(NBTTagCompound tag) {
        return tag;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {}

    @Override
    @SideOnly(Side.CLIENT)
    public IGuiPanel getTaskGui(IGuiRect rect, Map.Entry<UUID, IQuest> quest) {
        // GuiQuest displays the localized task title without an interaction panel.
        return null;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public GuiScreen getTaskEditor(GuiScreen parent, Map.Entry<UUID, IQuest> quest) {
        return null;
    }

    // The pinned TASK_REG type still requires IFactoryData in 3.8.92-GTNH.
    private static final class Factory implements IFactoryData<ITask, NBTTagCompound> {

        private final NetworkMilestone milestone;

        Factory(NetworkMilestone milestone) {
            this.milestone = milestone;
        }

        @Override
        public ResourceLocation getRegistryName() {
            return milestone.task;
        }

        @Override
        public ITask createNew() {
            return new NetworkQuestTask(milestone);
        }

        @Override
        public ITask loadFromData(NBTTagCompound tag) {
            return createNew();
        }
    }
}
