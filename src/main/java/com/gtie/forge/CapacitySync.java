package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * One outstanding request for one or two local cells, no client recipe or target. Evaluate on the server thread only.
 */
final class CapacitySync extends SyncHandler<CapacitySync> {

    private final SurveyUI.Display display;
    private final AtomicReference<int[]> pending = new AtomicReference<>();
    private long next;
    private int request;
    private boolean paired;
    private volatile boolean waiting;
    private volatile ProcessProfile result;

    CapacitySync(SurveyUI.Display display) {
        this.display = display;
        allowC2S();
    }

    @Override
    public void readOnServer(int id, PacketBuffer buf) {
        if (pending.get() != null) return;
        int[] cells = decode(id, buf);
        if (cells != null) pending.compareAndSet(null, cells);
    }

    static int[] decode(int id, PacketBuffer buf) {
        if (id != 1 && id != 3 || buf.readableBytes() != (id == 3 ? 10 : 7)) return null;
        int[] cells = new int[id == 3 ? 7 : 4];
        cells[0] = buf.readInt();
        for (int i = 1; i < cells.length; i++) cells[i] = buf.readUnsignedByte();
        return cells;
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
        boolean pair = cell.length == 7;
        ProcessProfile quote = pair
            ? ProcessProfile.inspectPair(player, display, cell[1], cell[2], cell[3], cell[4], cell[5], cell[6])
            : ProcessProfile.inspect(player, display, cell[1], cell[2], cell[3]);
        syncToClient(pair ? 4 : 2, buf -> {
            buf.writeInt(cell[0]);
            quote.write(buf);
        });
    }

    @SideOnly(Side.CLIENT)
    boolean refresh(Pos pin, Pos other) {
        if (!isValid() || waiting) return false;
        Pos o = display.page.origin;
        result = null;
        waiting = true;
        int serial = ++request;
        paired = other != null;
        syncToServer(paired ? 3 : 1, buf -> {
            buf.writeInt(serial)
                .writeByte(pin.x - o.x)
                .writeByte(pin.y - o.y)
                .writeByte(pin.z - o.z);
            if (other != null) buf.writeByte(other.x - o.x)
                .writeByte(other.y - o.y)
                .writeByte(other.z - o.z);
        });
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buf) {
        if (id != (paired ? 4 : 2) || !waiting || buf.readableBytes() < 4 || buf.readInt() != request) return;
        result = ProcessProfile.read(buf, paired);
        waiting = false;
    }

    boolean waiting() {
        return waiting;
    }

    ProcessProfile result() {
        return result;
    }
}
