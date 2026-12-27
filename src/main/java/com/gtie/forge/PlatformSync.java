package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Explicit saves and read-only comparisons scoped to the server-selected window and current revision. */
final class PlatformSync extends SyncHandler<PlatformSync> {

    private static final int SAVE = 1, STATE = 2, SAVED = 3, REFUSED = 4, PROJECT = 5, PROJECTED = 6, GRADE = 7,
        GRADED = 8, STORE = 9, STORED = 10, RESERVE = 11, RELEASE = 12, SITES = 13, CHECK = 14, CHECKED = 15;
    private final SurveyUI.Display display;
    private final AtomicReference<Edit> pending = new AtomicReference<>();
    private volatile long revision;

    private static final class Edit {

        final int operation;
        final long revision;
        final PlatformDraft proposal;

        final int slot;
        final String name;

        Edit(int operation, long revision, PlatformDraft proposal, int slot, String name) {
            this.slot = slot;
            this.name = name;
            this.operation = operation;
            this.revision = revision;
            this.proposal = proposal;
        }
    }

    private long next;
    private int preferred = -1;
    private boolean sent;
    private volatile PlatformDraft saved;
    private volatile PlatformBook versions;
    private volatile SiteReservations sites;
    private volatile int state;
    private volatile PlatformDraft compared;
    private volatile boolean stagedProjection;
    private volatile GalleryRoute routeProjection;

    PlatformSync(SurveyUI.Display display) {
        this.display = display;
        allowC2S();
    }

    @Override
    public void readOnServer(int id, PacketBuffer buffer) {
        if (id != SAVE && id != PROJECT && id != GRADE && id != STORE && id != RESERVE && id != RELEASE && id != CHECK
            || display.source == null
            || display.page == null
            || buffer.readableBytes() < 15
            || buffer.readableBytes() > 17 + 2 * PlatformBook.LIMIT
            || pending.get() != null) return;
        long expected = buffer.readLong();
        PlatformDraft draft = PlatformDraft.local(
            display.page,
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte(),
            buffer.readUnsignedByte());
        if (draft != null) draft = draft.withFinish(PlatformDraft.Finish.byCode(buffer.readUnsignedByte()));
        if (draft != null) draft = draft.withStyle(buffer.readUnsignedByte());
        if (draft == null) return;
        int slot = -1;
        String name = null;
        if (id == STORE) {
            if (!buffer.isReadable()) return;
            slot = buffer.readUnsignedByte();
            name = PlatformBook.readName(buffer);
            if (slot >= PlatformBook.SIZE || !PlatformBook.valid(name)) return;
        }
        if (!buffer.isReadable()) pending.compareAndSet(null, new Edit(id, expected, draft, slot, name));
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        EntityPlayer player = display.getPlayer();
        if (display.source == null || getSyncManager().getPlayer() != player
            || player.openContainer != getSyncManager().getContainer()) return;
        if (!sent) {
            if (!SurveyUI.INSTANCE.canInteractWith(player, display)) return;
            saved = PlatformDraft.read(player.getEntityData());
            versions = PlatformBook.read(player.getEntityData());
            sites = SiteReservations.read(player.getEntityData());
            send(saved == null || versions == null || sites == null ? REFUSED : STATE);
            sent = true;
            return;
        }
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        Edit edit = pending.getAndSet(null);
        if (edit == null) return;
        PlatformDraft draft = edit.proposal;
        next = now + 10;
        if (edit.revision != revision || saved == null
            || versions == null
            || sites == null
            || !sites.current(player.getEntityData())) send(REFUSED);
        else if (edit.operation == RESERVE || edit.operation == RELEASE) {
            if (changeSite(player, display, sites, draft, edit.operation == RELEASE)) {
                sites = SiteReservations.read(player.getEntityData());
                send(SITES);
            } else send(REFUSED);
        } else if (edit.operation == STORE) {
            if (!draft.same(saved) || !fresh(player, display, draft, false)
                || !versions.store(player.getEntityData(), edit.slot, edit.name, saved)) send(REFUSED);
            else {
                versions = PlatformBook.read(player.getEntityData());
                send(STORED);
            }
        } else if (edit.operation == PROJECT) {
            send(saved.same(draft) && project(player, display, saved) ? PROJECTED : REFUSED);
        } else if (edit.operation == CHECK) {
            send(draft.bay != null && fresh(player, display, draft, false) ? CHECKED : REFUSED);
        } else if (edit.operation == GRADE) {
            send(fresh(player, display, draft, true) ? GRADED : REFUSED);
        } else if (save(player, display, draft, saved)) {
            saved = draft;
            send(SAVED);
        } else send(REFUSED);
    }

    static boolean save(EntityPlayer player, SurveyUI.Display display, PlatformDraft draft, PlatformDraft expected) {
        return expected != null && fresh(player, display, draft, false) && draft.save(player.getEntityData(), expected);
    }

    static boolean project(EntityPlayer player, SurveyUI.Display display, PlatformDraft draft) {
        return fresh(player, display, draft, false) && draft.same(PlatformDraft.read(player.getEntityData()));
    }

    static boolean changeSite(EntityPlayer player, SurveyUI.Display display, SiteReservations expected,
        PlatformDraft area, boolean release) {
        return display.source != null && SurveyUI.INSTANCE.canInteractWith(player, display)
            && area.fits(display.page)
            && (release || SiteReservations.visible(display.page, area, pos -> Survey.inspect(player, pos)))
            && expected != null
            && expected.update(player.getEntityData(), area, release);
    }

    static boolean fresh(EntityPlayer player, SurveyUI.Display display, PlatformDraft draft, boolean grading) {
        if (display.source == null || !SurveyUI.INSTANCE.canInteractWith(player, display)) return false;
        SiteReservations current = SiteReservations.read(player.getEntityData());
        return current != null && current.intersecting(draft) == null
            && draft.recheck(display.page, pos -> Survey.sample(player, pos), grading);
    }

    private void send(int status) {
        revision = java.util.UUID.randomUUID()
            .getLeastSignificantBits();
        syncToClient(status, buf -> {
            buf.writeLong(revision);
            if (status == REFUSED) return;
            buf.writeBoolean(saved != PlatformDraft.EMPTY);
            for (int value : saved.encode()) buf.writeInt(value);
            sites.write(buf);
            versions.write(buf);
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
        if ((id == STATE || id == SAVED
            || id == PROJECTED
            || id == GRADED
            || id == STORED
            || id == SITES
            || id == CHECKED) && buffer.isReadable()) {
            int present = buffer.readUnsignedByte();
            if (present == 0 && (id == STATE || id == GRADED || id == SITES || id == CHECKED))
                draft = PlatformDraft.EMPTY;
            if (present == 1 && buffer.readableBytes() >= 28) {
                draft = PlatformDraft.readPlan(buffer);
            }
        }
        sites = draft == null ? null : SiteReservations.read(buffer);
        versions = sites == null ? null : PlatformBook.decode(buffer);
        if (versions == null) draft = null;
        saved = draft;
        state = draft == null ? REFUSED : id;
        if (state == SITES) ArchitectOverlay.exclude(display.getPlayer(), sites);
        if (state == PROJECTED && draft.fits(display.page) && isValid()) {
            ArchitectOverlay.show(display, draft, this, stagedProjection, routeProjection);
        }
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
        if (draft.same(saved)) return "saved";
        return "replace";
    }

    @SideOnly(Side.CLIENT)
    boolean request(PlatformDraft draft) {
        return request(SAVE, draft);
    }

    @SideOnly(Side.CLIENT)
    boolean project(PlatformDraft draft, boolean staged, GalleryRoute route) {
        if (state == 0 || !draft.same(saved) || (staged || route != null) && !checked(draft)) return false;
        // Local display choice only. PROJECT always rechecks the entire saved plan.
        routeProjection = route;
        stagedProjection = staged;
        return request(PROJECT, draft);
    }

    @SideOnly(Side.CLIENT)
    boolean compare(PlatformDraft draft) {
        return draft.canGrade(display.page) && request(GRADE, draft);
    }

    @SideOnly(Side.CLIENT)
    boolean checkBill(PlatformDraft draft) {
        return draft.bay != null && request(CHECK, draft);
    }

    @SideOnly(Side.CLIENT)
    boolean checked(PlatformDraft draft) {
        return state == CHECKED && compared == draft;
    }

    @SideOnly(Side.CLIENT)
    boolean graded(PlatformDraft draft) {
        return state == GRADED && draft == compared;
    }

    SiteReservations checkedSites(EntityPlayer player) {
        return sites != null && sites.current(player.getEntityData()) ? sites : null;
    }

    @SideOnly(Side.CLIENT)
    SiteReservations sites() {
        return sites == null ? SiteReservations.EMPTY : sites;
    }

    @SideOnly(Side.CLIENT)
    boolean changeSite(PlatformDraft area, boolean release) {
        return request(release ? RELEASE : RESERVE, area);
    }

    @SideOnly(Side.CLIENT)
    PlatformBook book() {
        return versions;
    }

    @SideOnly(Side.CLIENT)
    PlatformDraft recall(int slot) {
        preferred = slot;
        return versions.plan(slot);
    }

    @SideOnly(Side.CLIENT)
    String title(PlatformDraft draft) {
        return versions == null ? "" : versions.label(draft, preferred);
    }

    @SideOnly(Side.CLIENT)
    boolean store(PlatformDraft draft, int slot, String name) {
        if (!draft.same(saved) || !PlatformBook.valid(name) || !request(STORE, draft, slot, name)) return false;
        preferred = slot;
        return true;
    }

    @SideOnly(Side.CLIENT)
    private boolean request(int id, PlatformDraft draft) {
        return request(id, draft, -1, null);
    }

    @SideOnly(Side.CLIENT)
    private boolean request(int id, PlatformDraft draft, int slot, String name) {
        if (!isValid() || state == 0 || saved == null || !draft.fits(display.page)) return false;
        state = 0;
        compared = id == GRADE || id == CHECK ? draft : null;
        syncToServer(id, buf -> {
            buf.writeLong(revision);
            buf.writeByte(draft.corner.x - display.page.origin.x);
            buf.writeByte(draft.corner.y - display.page.origin.y);
            buf.writeByte(draft.corner.z - display.page.origin.z);
            buf.writeByte(draft.width);
            buf.writeByte(draft.depth);
            buf.writeByte(draft.finish.code);
            buf.writeByte(draft.style());
            if (id == STORE) {
                buf.writeByte(slot);
                PlatformBook.writeName(buf, name);
            }
        });
        return true;
    }
}
