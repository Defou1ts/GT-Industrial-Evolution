package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntityChest;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.FabricationUI.Command;

import io.netty.buffer.Unpooled;

/** Reuse the live two-route and exact-batch fixtures and their conservation checks. */
final class PresetSmoke {

    private PresetSmoke() {}

    private static void require(boolean ok, String why) {
        if (!ok) throw new AssertionError("GTIE M1k " + why);
    }

    static void saveAlternate(EntityPlayer owner, FabricationPlan page, TileEntityChest inlet) {
        FabricationPair pair = FabricationPair.bind(owner, page.pos, inlet);
        require(pair.preset(page) == FabricationPreset.EMPTY, "no previous preset");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(7)
                .writeByte(2)
                .writeByte(2);
            for (int n = 0; n < 10; n++) {
                buf.setIndex(0, n);
                require(Command.read(page, 4, 7, buf) == null, "short save");
            }
            buf.setIndex(0, 10);
            require(Command.read(page, 4, 8, buf) == null, "stale window");
            buf.setIndex(0, 10);
            buf.writeByte(1);
            require(Command.read(page, 4, 7, buf) == null, "trailing bytes");
            buf.setIndex(0, 10);
            Command save = Command.read(page, 4, 7, buf);
            require(save != null && save.saveOnly && save.order.same(page.alternate), "save assignment");
            require(pair.submit(save.order, save.saveOnly) && !pair.confirm(save.order), "save cannot load");
            FabricationPair next = FabricationPair.bind(owner, page.pos, inlet);
            FabricationPreset preset = next.preset(page);
            require(preset.route(page) == page.alternate && SectionSmoke.count(inlet, null) == 4, "no debit");
            buf.clear();
            preset.write(buf);
            page.write(buf);
            FabricationPreset hint = FabricationPreset.read(buf);
            FabricationPlan copy = FabricationPlan.read(buf, owner.dimension);
            require(
                hint.validFor(copy) && hint.route(copy) == copy.alternate
                    && save.order.same(
                        hint.route(copy)
                            .select(hint.bend, hint.wire)),
                "reverse hint");
        } finally {
            buf.release();
        }
    }

    static FabricationPlan repeat(EntityPlayer owner, FabricationPlan page, TileEntityChest inlet,
        FabricationPlan expected) {
        FabricationPair pair = FabricationPair.bind(owner, page.pos, inlet);
        FabricationPreset previous = pair.preset(page);
        require(previous.route(page) == page && previous.bend == 2 && previous.wire == 2, "reordered inputs");
        NBTTagCompound personal = owner.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound original = personal.getCompoundTag(FabricationPreset.KEY);
        for (int i = 0; i < 6; i++) {
            NBTTagCompound changed = (NBTTagCompound) original.copy();
            NBTTagCompound lane = changed.getCompoundTag("lane0");
            if (i == 0) changed.setInteger("version", 2);
            if (i == 1) changed.setString("owner", "different");
            if (i == 2) lane.setInteger("cycles", 0);
            if (i == 3) lane.getCompoundTag("feed")
                .setString("item", "missing:material");
            if (i == 4) lane.setInteger("port", -1);
            if (i == 5) lane.setString("rate", "broken");
            personal.setTag(FabricationPreset.KEY, changed);
            NBTTagCompound before = (NBTTagCompound) changed.copy();
            require(
                pair.preset(page) == FabricationPreset.INVALID && !FabricationPair.bind(owner, page.pos, inlet)
                    .submit(expected, true) && before.equals(personal.getCompoundTag(FabricationPreset.KEY)),
                "unreadable preserved " + i);
        }
        personal.setTag(FabricationPreset.KEY, original);
        for (String key : new String[] { "selector", "ticks", "rate" }) {
            NBTTagCompound changed = (NBTTagCompound) original.copy();
            NBTTagCompound lane = changed.getCompoundTag("lane0");
            lane.setInteger(key, lane.getInteger(key) == 1 ? 2 : 1);
            personal.setTag(FabricationPreset.KEY, changed);
            require(pair.preset(page) == FabricationPreset.BLOCKED, "changed " + key);
        }
        personal.setTag(FabricationPreset.KEY, original);
        FabricationPlan elsewhere = new FabricationPlan(
            new Pos(owner.dimension, page.pos.x + 1, page.pos.y, page.pos.z));
        for (int i = 0; i < 2; i++) {
            elsewhere.lanes[i] = page.lanes[i];
            elsewhere.source(i, i, page.lanes[i].feed.stackSize);
        }
        require(pair.preset(elsewhere) == FabricationPreset.BLOCKED, "other section");
        FabricationPair denied = FabricationPair.bind(owner, page.pos, inlet);
        owner.capabilities.allowEdit = false;
        require(
            !denied.submit(expected, true) && original.equals(personal.getCompoundTag(FabricationPreset.KEY)),
            "revoked access");
        owner.capabilities.allowEdit = true;
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(42)
                .writeByte(3)
                .writeByte(2);
            Command replace = Command.read(page, 3, 42, buf);
            require(
                replace.saveOnly && pair.submit(replace.order, true) && SectionSmoke.count(inlet, null) == 15,
                "replace only");
            FabricationPair reopened = FabricationPair.bind(owner, page.pos, inlet);
            FabricationPlan current = reopened.preview();
            FabricationPreset hint = reopened.preset(current);
            require(hint.route(current) == current && hint.bend == 3 && hint.wire == 2, "recall");
            buf.clear();
            buf.writeLong(77)
                .writeByte(hint.bend)
                .writeByte(hint.wire);
            Command load = Command.read(current, 1, 77, buf);
            require(!load.saveOnly && expected.same(load.order), "normal approval");
            return load.order;
        } finally {
            buf.release();
        }
    }
}
