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

    static void platform(BaseMetaTileEntity host) {
        WorldServer world = (WorldServer) host.getWorldObj();
        ToolSmoke.Tester owner = new ToolSmoke.Tester(
            world,
            new com.mojang.authlib.GameProfile(host.getOwnerUuid(), "Survey"));
        owner.setPosition(host.xCoord + .5, host.yCoord + 1, host.zCoord + .5);
        SurveyUI.Selection selection = new SurveyUI.Selection(owner);
        selection.first = new Pos(owner.dimension, host.xCoord, host.yCoord, host.zCoord);
        selection.last = new Pos(owner.dimension, host.xCoord + 1, host.yCoord + 2, host.zCoord);
        Survey page = selection.scan(owner);
        require(page != null, "cold survey");
        SurveyUI.Display display = new SurveyUI.Display(owner, page, selection);
        PlatformDraft draft = PlatformDraft.local(page, 0, 0, 0, 2, 1);
        require(
            !PlatformSync.save(new ToolSmoke.Tester(world, "Other"), display, draft, PlatformDraft.EMPTY),
            "another player");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "revoked save");
        owner.capabilities.allowEdit = true;
        Survey changed = Survey.capture(selection.first, selection.last, p -> Cell.AIR);
        require(
            !PlatformSync.save(owner, new SurveyUI.Display(owner, changed, selection), draft, PlatformDraft.EMPTY),
            "changed floor");
        require(PlatformDraft.read(owner.getEntityData()) == PlatformDraft.EMPTY, "unexpected draft");
        require(PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "save");
        require(!PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "stale save");
        require(
            PlatformDraft.read(owner.getEntityData())
                .fits(page) && host.getStoredEU() == 8176
                && !host.isAllowedToWork(),
            "reopen");
        System.out.println("GTIE PASS: A2 personal draft, revoked, stale, changed floor, cold MK I unchanged");
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError("A1 " + reason);
    }
}
