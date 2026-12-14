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
final class ControllerPowerTask extends TaskBase {

    private static final ResourceLocation ID = new ResourceLocation(GtieMod.ID, "controller_powered");
    private static final UUID POWER = UUID.fromString("fa12b7d3-71df-53de-9561-979929cf128b");
    private static final UUID CONTROLLER = UUID.fromString("a42d25ad-ebd5-53e8-8609-29fb00307d35");

    static BiConsumer<MTEIndustrialController, UUID> register() {
        QuestingAPI.getAPI(ApiReference.TASK_REG)
            .register(new Factory());
        return listener(QuestingAPI.getAPI(ApiReference.QUEST_DB));
    }

    static BiConsumer<MTEIndustrialController, UUID> listener(IQuestDatabase database) {
        return (machine, owner) -> {
            IQuest quest = database.get(POWER);
            if (quest == null || quest.getTasks()
                .size() != 1) return;
            ITask task = quest.getTasks()
                .getValue(0);
            if (!(task instanceof ControllerPowerTask) || task.isComplete(owner)) return;
            // Bind this event to the original owner-scoped quest and its exact prerequisite.
            if (quest.getRequirements()
                .size() != 1
                || !quest.getRequirements()
                    .contains(CONTROLLER)
                || quest.getProperty(NativeProps.LOGIC_QUEST) != EnumLogic.AND
                || quest.getProperty(NativeProps.LOGIC_TASK) != EnumLogic.AND
                || quest.getProperty(NativeProps.GLOBAL)
                || quest.getProperty(NativeProps.GLOBAL_SHARE)
                || quest.getProperty(NativeProps.REPEAT_TIME) >= 0
                || quest.isComplete(owner)) return;
            IQuest parent = database.get(CONTROLLER);
            if (parent == null || parent.getProperty(NativeProps.GLOBAL) || !parent.isComplete(owner)) return;
            if (machine.canConfigure(owner)) task.setComplete(owner);
        };
    }

    @Override
    public ResourceLocation getFactoryID() {
        return ID;
    }

    @Override
    public String getUnlocalisedName() {
        return "gtie.task.controller_powered";
    }

    @Override
    public void detect(ParticipantInfo participant, Map.Entry<UUID, IQuest> quest) {
        // Deliberately inert. A Detect request carries no evidence of paid power.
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

        @Override
        public ResourceLocation getRegistryName() {
            return ID;
        }

        @Override
        public ITask createNew() {
            return new ControllerPowerTask();
        }

        @Override
        public ITask loadFromData(NBTTagCompound tag) {
            return createNew();
        }
    }
}
