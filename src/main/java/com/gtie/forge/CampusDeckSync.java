package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.forge.CampusDeck.Edge;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.CampusDeck.Result;
import com.gtie.forge.PlatformDraft.Finish;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Two separate player actions. Only an exact, previously reviewed selection can start a guide. */
final class CampusDeckSync extends SyncHandler<CampusDeckSync> {

    private static final int QUOTE = 1, GUIDE = 2, ANSWER = 3;
    private final SurveyUI.Display display;
    private final CampusSync campus;
    private final PlatformSync platform;
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private long next;
    private CampusSync.Check check;
    private boolean scanned;
    private Request active;
    private CampusDeck reviewed;
    private SiteReservations sites;

    private volatile int serial;
    private volatile Request sent;
    private volatile Result result;
    private volatile CampusDeck selected;

    static final class Request {

        final long ticket;
        final int serial;
        final CampusDeck deck;
        final boolean project;

        Request(long ticket, int serial, CampusDeck deck, boolean project) {
            this.ticket = ticket;
            this.serial = serial;
            this.deck = deck;
            this.project = project;
        }

        void write(PacketBuffer out) {
            out.writeLong(ticket)
                .writeInt(serial)
                .writeByte(deck.level)
                .writeByte(deck.edge.ordinal())
                .writeByte(deck.start)
                .writeByte(deck.length)
                .writeByte(deck.material.code);
        }
    }

    CampusDeckSync(SurveyUI.Display display, CampusSync campus, PlatformSync platform) {
        this.display = display;
        this.campus = campus;
        this.platform = platform;
        allowC2S();
    }

    static Request decode(int id, PacketBuffer in) {
        if (id != QUOTE && id != GUIDE || in.readableBytes() != 17) return null;
        long ticket = in.readLong();
        int serial = in.readInt(), level = in.readUnsignedByte(), edge = in.readUnsignedByte();
        if (edge >= Edge.values().length) return null;
        CampusDeck deck = new CampusDeck(
            level,
            Edge.values()[edge],
            in.readUnsignedByte(),
            in.readUnsignedByte(),
            Finish.byCode(in.readUnsignedByte()));
        return deck.valid() ? new Request(ticket, serial, deck, id == GUIDE) : null;
    }

    @Override
    public void readOnServer(int id, PacketBuffer in) {
        if (display.source == null || pending.get() != null) return;
        Request r = decode(id, in);
        if (r != null) pending.compareAndSet(null, r);
    }

    static Result verify(EntityPlayer player, SurveyUI.Display display, CampusPlan plan, SiteReservations sites,
        CampusDeck deck) {
        if (!CampusSync.authorized(player, display) || plan == null
            || sites == null
            || !sites.current(player.getEntityData())
            || !plan.current(player.getEntityData())) return new Result(Issue.RESCAN, -1);
        return deck.review(plan, display.page, sites, pos -> Survey.sample(player, pos));
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        if (active == null && pending.get() == null) return;
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        EntityPlayer player = display.getPlayer();
        if (getSyncManager().getPlayer() != player || player.openContainer != getSyncManager().getContainer()
            || !CampusSync.authorized(player, display)) {
            pending.set(null);
            active = null;
            reviewed = null;
            check = null;
            return;
        }
        if (active == null) {
            active = pending.getAndSet(null);
            if (active == null) return;
            boolean allowed = !active.project
                || active.deck.same(reviewed) && sites != null && sites.current(player.getEntityData());
            reviewed = null;
            sites = platform.checkedSites(player);
            if (!allowed || sites == null) {
                finish(new Result(Issue.RESCAN, -1));
                return;
            }
            check = new CampusSync.Check(display.page);
            scanned = false;
        }
        CampusPlan plan = campus.deckPlan(active.ticket);
        if (plan == null || !plan.contains(display.page)) {
            finish(new Result(Issue.RESCAN, -1));
            return;
        }
        if (!SurveyUI.INSTANCE.takeCheck()) return;
        next = now + 1;
        if (!scanned) {
            scanned = check.advance(pos -> Survey.sample(player, pos));
            if (check.stale) finish(new Result(Issue.RESCAN, -1));
            return;
        }
        Result verified = verify(player, display, plan, sites, active.deck);
        if (verified.issue == Issue.CLEAR) {
            if (!active.project) reviewed = active.deck;
            else if (verified.done() == active.deck.length * 2) verified = new Result(Issue.RESCAN, -1);
        }
        finish(verified);
    }

    private void finish(Result answer) {
        int id = active.serial;
        next = GtieMod.TELEMETRY.tick() + 10;
        active = null;
        check = null;
        syncToClient(
            ANSWER,
            out -> out.writeInt(id)
                .writeByte(answer.issue.ordinal())
                .writeByte(answer.row)
                .writeInt(answer.installed));
    }

    @SideOnly(Side.CLIENT)
    boolean request(CampusDeck deck, boolean project) {
        if (!isValid() || sent != null
            || !campus.ready()
            || deck == null
            || !deck.valid()
            || project && !canProject(deck)) return false;
        Request r = new Request(campus.ticket(), ++serial, deck, project);
        selected = deck;
        result = null;
        sent = r;
        syncToServer(project ? GUIDE : QUOTE, r::write);
        return true;
    }

    static Result read(PacketBuffer in, CampusDeck deck) {
        if (in.readableBytes() != 6) return null;
        int code = in.readUnsignedByte(), row = in.readByte(), bits = in.readInt();
        if (code >= Issue.values().length || row < -1 || row >= deck.length || bits >>> (deck.length * 2) != 0)
            return null;
        Issue issue = Issue.values()[code];
        if (issue == Issue.CLEAR) return row == -1 ? new Result(bits) : null;
        return bits == 0 ? new Result(issue, row) : null;
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void readOnClient(int id, PacketBuffer in) {
        Request r = sent;
        if (id != ANSWER || r == null || in.readableBytes() < 4 || in.readInt() != r.serial) return;
        Result response = read(in, r.deck);
        result = response == null ? new Result(Issue.RESCAN, -1) : response;
        if (r.project && response != null && response.issue == Issue.CLEAR && campus.ready() && isValid()) {
            CampusPlan plan = campus.plan();
            PlatformDraft strip = r.deck.draft(plan, display.page);
            if (strip != null && response.done() < r.deck.length * 2)
                ArchitectOverlay.showDeck(display, this, r.serial, strip, r.deck, plan.floors.get(r.deck.level).name);
        }
        sent = null;
    }

    boolean waiting() {
        return sent != null;
    }

    Result result(CampusDeck deck) {
        return selected == deck ? result : null;
    }

    boolean canProject(CampusDeck deck) {
        Result r = result(deck);
        return r != null && r.issue == Issue.CLEAR && r.done() < deck.length * 2;
    }

    boolean current(int request) {
        return request == serial && selected != null && campus.ready();
    }

    void cancel() {
        selected = null;
        result = null;
    }
}
