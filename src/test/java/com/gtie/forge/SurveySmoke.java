package com.gtie.forge;

import net.minecraft.network.PacketBuffer;
import net.minecraft.world.WorldServer;

import com.cleanroommc.modularui.factory.GuiData;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import io.netty.buffer.Unpooled;

/** Sample an in-flight paid recipe without touching the host or loading the missing column. */
final class SurveySmoke {

    static void exercise(WorldServer world, ToolSmoke.Tester owner, BaseMetaTileEntity host) {
        Pos first = new Pos(owner.dimension, host.xCoord, host.yCoord, host.zCoord);
        Pos last = new Pos(owner.dimension, first.x + 2, first.y + 3, first.z);
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        int progress = machine.mProgresstime;
        long eu = host.getStoredEU();
        require(host.isActive() && progress > 0, "running host");
        Survey page = Survey.capture(last, first, pos -> Survey.inspect(owner, pos));
        require(page.at(0, 0, 0) == Cell.ACTIVE, "active machine " + page.at(0, 0, 0));
        ToolSmoke.Tester other = new ToolSmoke.Tester(world, "SurveyVisitor");
        require(Survey.inspect(other, first) == Cell.PRIVATE, "foreign machine");
        owner.capabilities.allowEdit = false;
        require(Survey.inspect(owner, first) == Cell.PRIVATE, "revoked edit");
        owner.capabilities.allowEdit = true;
        Pos missing = new Pos(owner.dimension, first.x + 4000000, first.y, first.z);
        require(
            !world.blockExists(missing.x, missing.y, missing.z) && Survey.inspect(owner, missing) == Cell.UNKNOWN
                && !world.blockExists(missing.x, missing.y, missing.z),
            "forced chunk");
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buffer);
            GuiData request = SurveyUI.INSTANCE.readGuiData(owner, buffer);
            require(!SurveyUI.INSTANCE.canInteractWith(owner, request) && buffer.readableBytes() == 31, "forged open");
            require(
                Survey.read(buffer)
                    .at(0, 0, 0) == Cell.ACTIVE,
                "wire");
        } finally {
            buffer.release();
        }
        require(host.isActive() && eu == host.getStoredEU() && machine.mProgresstime == progress, "machine changed");
        System.out.println(
            "GTIE PASS: A1 active assembler, owner, revoked, unloaded, forged open, unchanged EU and progress");
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError("A1 " + reason);
    }
}
