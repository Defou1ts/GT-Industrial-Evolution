package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One outstanding local cell, no client recipe or target. Evaluate on the server thread only. */
final class CapacitySync extends SyncHandler<CapacitySync> {

    private final SurveyUI.Display display;
    private final AtomicReference<int[]> pending = new AtomicReference<>();
    private long next;
    private int request;
    private volatile boolean waiting;
    private volatile ProcessProfile result;

    CapacitySync(SurveyUI.Display display) {
        this.display = display;
        allowC2S();
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {
        if (id != 1 || buf.readableBytes() != 7 || pending.get() != null) return;
        pending.compareAndSet(
            null,
            new int[] { buf.readInt(), buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readUnsignedByte() });
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        if (pending.get() == null) return;
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        int[] cell = pending.getAndSet(null);
        EntityPlayer player = display.getPlayer();
        if (cell == null || getSyncManager().getPlayer() != player
            || player.openContainer != getSyncManager().getContainer()) return;
        next = now + 10;
        ProcessProfile quote = ProcessProfile.inspect(player, display, cell[1], cell[2], cell[3]);
        syncToClient(2, buf -> {
            buf.writeInt(cell[0]);
            quote.write(buf);
        });
    }

    @SideOnly(Side.CLIENT)
    boolean refresh(Pos pin) {
        if (!isValid() || waiting) return false;
        Pos o = display.page.origin;
        result = null;
        waiting = true;
        int serial = ++request;
        syncToServer(
            1,
            buf -> buf.writeInt(serial)
                .writeByte(pin.x - o.x)
                .writeByte(pin.y - o.y)
                .writeByte(pin.z - o.z));
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buf) {
        if (id != 2 || !waiting || buf.readableBytes() < 4 || buf.readInt() != request) return;
        result = ProcessProfile.read(buf);
        waiting = false;
    }

    boolean waiting() {
        return waiting;
    }

    ProcessProfile result() {
        return result;
    }
}
