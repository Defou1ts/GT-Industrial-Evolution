package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One private slot. Only an explicit save can replace it, within this server-chosen window. */
final class PlatformSync extends SyncHandler<PlatformSync> {

    private static final int SAVE = 1, STATE = 2, SAVED = 3, REFUSED = 4;
    private final SurveyUI.Display display;
    private final AtomicReference<Edit> pending = new AtomicReference<>();
    private volatile long revision;

    private static final class Edit {

        final long revision;
        final PlatformDraft proposal;

        Edit(long revision, PlatformDraft proposal) {
            this.revision = revision;
            this.proposal = proposal;
        }
    }

    private long next;
    private boolean sent;
    private volatile PlatformDraft saved;
    private volatile int state;

    PlatformSync(SurveyUI.Display display) {
        this.display = display;
        allowC2S();
    }

    @Override
    public void readOnServer(int id, PacketBuffer buffer) {
        if (id != SAVE || display.source == null
            || display.page == null
            || buffer.readableBytes() != 13
            || pending.get() != null) return;
        long expected = buffer.readLong();
        PlatformDraft draft = PlatformDraft.local(
            display.page,
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte());
        if (draft != null) pending.compareAndSet(null, new Edit(expected, draft));
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        EntityPlayer player = display.getPlayer();
        if (display.source == null || getSyncManager().getPlayer() != player
            || player.openContainer != getSyncManager().getContainer()) return;
        if (!sent) {
            if (!SurveyUI.INSTANCE.canInteractWith(player, display)) return;
            saved = PlatformDraft.read(player.getEntityData());
            send(saved == null ? REFUSED : STATE);
            sent = true;
            return;
        }
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        Edit edit = pending.getAndSet(null);
        if (edit == null) return;
        PlatformDraft draft = edit.proposal;
        next = now + 10;
        if (edit.revision != revision || !save(player, display, draft, saved)) {
            send(REFUSED);
            return;
        }
        saved = draft;
        send(SAVED);
    }

    static boolean save(EntityPlayer player, SurveyUI.Display display, PlatformDraft draft, PlatformDraft expected) {
        return expected != null && SurveyUI.INSTANCE.canInteractWith(player, display)
            && draft.unchanged(display.page, display.source.scan(player))
            && draft.save(player.getEntityData(), expected);
    }

    private void send(int status) {
        revision = java.util.UUID.randomUUID()
            .getLeastSignificantBits();
        syncToClient(status, buf -> {
            buf.writeLong(revision);
            if (saved != null && status != REFUSED) for (int value : saved.encode()) buf.writeInt(value);
        });
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer buffer) {
        PlatformDraft draft = null;
        if (buffer.readableBytes() < 8) {
            saved = null;
            state = REFUSED;
            return;
        }
        revision = buffer.readLong();
        if (id == STATE && buffer.readableBytes() == 0) draft = PlatformDraft.EMPTY;
        else if ((id == STATE || id == SAVED) && buffer.readableBytes() == 28) {
            int[] raw = new int[7];
            for (int i = 0; i < raw.length; i++) raw[i] = buffer.readInt();
            draft = PlatformDraft.decode(raw);
        }
        saved = draft;
        state = draft == null ? REFUSED : id;
    }

    @SideOnly(Side.CLIENT)
    PlatformDraft saved() {
        return saved;
    }

    @SideOnly(Side.CLIENT)
    String label(PlatformDraft draft) {
        if (state == REFUSED) return "refused";
        if (state == 0 || saved == null) return "wait";
        if (saved == PlatformDraft.EMPTY) return "save";
        if (java.util.Arrays.equals(saved.encode(), draft.encode())) return "saved";
        return "replace";
    }

    @SideOnly(Side.CLIENT)
    boolean request(PlatformDraft draft) {
        if (!isValid() || state == 0 || saved == null || !draft.fits(display.page)) return false;
        state = 0;
        syncToServer(SAVE, buf -> {
            buf.writeLong(revision);
            buf.writeByte(draft.corner.x - display.page.origin.x);
            buf.writeByte(draft.corner.y - display.page.origin.y);
            buf.writeByte(draft.corner.z - display.page.origin.z);
            buf.writeByte(draft.width);
            buf.writeByte(draft.depth);
        });
        return true;
    }
}
