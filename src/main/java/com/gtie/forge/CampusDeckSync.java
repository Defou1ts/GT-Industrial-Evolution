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

    private static final int QUOTE = 1, GUIDE = 2, ANSWER = 3, STAIR_QUOTE = 4, STAIR_GUIDE = 5, STAIR_ANSWER = 6,
        WALL_QUOTE = 7, WALL_GUIDE = 8, WALL_ANSWER = 9;
    private final SurveyUI.Display display;
    private final CampusSync campus;
    private final PlatformSync platform;
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private long next;
    private CampusSync.Check check;
    private boolean scanned;
    private Request active;
    private Request reviewed;
    private SiteReservations sites;

    private volatile int serial;
    private volatile Request sent;
    private volatile Result result;
    private volatile CampusDeck selected;
    private volatile CampusFlight selectedFlight;
    private volatile CampusFlight.Bill bill;
    private volatile CampusFacade selectedFacade;

    static final class Request {

        final long ticket;
        final int serial;
        final CampusDeck deck;
        final CampusFlight.Choice flight;
        final CampusFacade.Choice wall;
        final boolean project;

        Request(long ticket, int serial, CampusDeck deck, boolean project) {
            this(ticket, serial, deck, null, project);
        }

        Request(long ticket, int serial, CampusDeck deck, CampusFlight.Choice flight, boolean project) {
            this(ticket, serial, deck, flight, null, project);
        }

        Request(long ticket, int serial, CampusDeck deck, CampusFlight.Choice flight, CampusFacade.Choice wall,
            boolean project) {
            this.wall = wall;
            this.flight = flight;
            this.ticket = ticket;
            this.serial = serial;
            this.deck = deck;
            this.project = project;
        }

        boolean matches(Request previous) {
            if (previous == null || previous.ticket != ticket) return false;
            if (wall != null) return wall.same(previous.wall);
            return flight == null ? deck.same(previous.deck) : flight.same(previous.flight);
        }

        void write(PacketBuffer out) {
            out.writeLong(ticket)
                .writeInt(serial);
            if (wall != null) {
                out.writeByte(wall.bay)
                    .writeByte(wall.slot | ((wall.bay >>> 8) << 2))
                    .writeByte(wall.encodedPhase())
                    .writeByte(wall.material.code);
                return;
            }
            if (flight != null) {
                out.writeBoolean(flight.east)
                    .writeByte(flight.material.code);
                return;
            }
            out.writeByte(deck.level)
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
        if (id == WALL_QUOTE || id == WALL_GUIDE) {
            if (in.readableBytes() != 16) return null;
            long token = in.readLong();
            int number = in.readInt();
            int bay = in.readUnsignedByte(), slot = in.readUnsignedByte(), phase = in.readUnsignedByte();
            // Only the inset course addresses all eight floors. Slot bits 0..1 are unchanged.
            if (phase >>> 4 == CampusFacade.Section.TRIM.code && (slot & 4) != 0) {
                bay |= 256;
                slot &= ~4;
            }
            CampusFacade.Choice choice = new CampusFacade.Choice(
                bay,
                slot,
                phase & 15,
                Finish.byCode(in.readUnsignedByte()),
                CampusFacade.Section.decode(phase >>> 4));
            return choice.valid() ? new Request(token, number, null, null, choice, id == WALL_GUIDE) : null;
        }
        if (id == STAIR_QUOTE || id == STAIR_GUIDE) {
            if (in.readableBytes() != 14) return null;
            long token = in.readLong();
            int number = in.readInt(), side = in.readUnsignedByte();
            Finish finish = Finish.byCode(in.readUnsignedByte());
            return side > 1 || finish == null ? null
                : new Request(token, number, null, new CampusFlight.Choice(side == 1, finish), id == STAIR_GUIDE);
        }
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
        if (!current(player, display, plan, sites)) return new Result(Issue.RESCAN, -1);
        return deck.review(plan, display.page, sites, pos -> Survey.sample(player, pos));
    }

    private static boolean current(EntityPlayer player, SurveyUI.Display display, CampusPlan plan,
        SiteReservations sites) {
        return CampusSync.authorized(player, display) && plan != null
            && sites != null
            && sites.current(player.getEntityData())
            && plan.current(player.getEntityData());
    }

    static Issue verifyWall(EntityPlayer player, SurveyUI.Display display, CampusPlan plan, SiteReservations sites,
        Request request) {
        if (!current(player, display, plan, sites)) return Issue.RESCAN;
        CampusFacade wall = CampusFacade.select(plan, display.page, request.wall);
        if (wall == null) return Issue.RESCAN;
        CampusFlight.Bill quote = wall.review(sites, pos -> Survey.sample(player, pos));
        return request.project && quote.issue == Issue.CLEAR && quote.missing.isEmpty() ? Issue.RESCAN : quote.issue;
    }

    static Issue verifyFlight(EntityPlayer player, SurveyUI.Display display, CampusPlan plan, SiteReservations sites,
        Request request) {
        if (!current(player, display, plan, sites)) return Issue.RESCAN;
        CampusFlight flight = new CampusFlight(plan, display.page, request.flight);
        CampusFlight.Bill quote = flight.review(sites, pos -> Survey.sample(player, pos));
        return request.project && quote.issue == Issue.CLEAR && quote.missing.isEmpty() ? Issue.RESCAN : quote.issue;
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
                || active.matches(reviewed) && sites != null && sites.current(player.getEntityData());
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
        int slices = 1;
        if (scanned && (active.flight != null || active.wall != null)) {
            slices = active.wall != null && active.wall.section != CampusFacade.Section.FRONT ? 4 : 2;
        }
        if (!SurveyUI.INSTANCE.takeChecks(slices)) return;
        next = now + 1;
        if (!scanned) {
            scanned = check.advance(pos -> Survey.sample(player, pos));
            if (check.stale) finish(new Result(Issue.RESCAN, -1));
            return;
        }
        if (active.flight != null || active.wall != null) {
            Issue issue = active.wall != null ? verifyWall(player, display, plan, sites, active)
                : verifyFlight(player, display, plan, sites, active);
            if (issue == Issue.CLEAR && !active.project) reviewed = active;
            finish(new Result(issue, -1));
            return;
        }
        Result verified = verify(player, display, plan, sites, active.deck);
        if (verified.issue == Issue.CLEAR) {
            if (!active.project) reviewed = active;
            else if (verified.done() == active.deck.length * 2) verified = new Result(Issue.RESCAN, -1);
        }
        finish(verified);
    }

    private void finish(Result answer) {
        int id = active.serial;
        int response = active.wall != null ? WALL_ANSWER : active.flight != null ? STAIR_ANSWER : ANSWER;
        next = GtieMod.TELEMETRY.tick() + 10;
        active = null;
        check = null;
        if (response != ANSWER) {
            // The survey is immutable. One status byte attests the exact inputs already on screen.
            syncToClient(
                response,
                out -> out.writeInt(id)
                    .writeByte(answer.issue.ordinal()));
            return;
        }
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
        cancel();
        selected = deck;
        result = null;
        sent = r;
        syncToServer(project ? GUIDE : QUOTE, r::write);
        return true;
    }

    @SideOnly(Side.CLIENT)
    boolean request(CampusFlight flight, boolean project) {
        if (!isValid() || sent != null || !campus.ready() || flight.frame == null || project && !canProject(flight))
            return false;
        Request r = new Request(campus.ticket(), ++serial, null, flight.choice, project);
        cancel();
        selectedFlight = flight;
        sent = r;
        syncToServer(project ? STAIR_GUIDE : STAIR_QUOTE, r::write);
        return true;
    }

    @SideOnly(Side.CLIENT)
    boolean request(CampusFacade wall, boolean project) {
        if (!isValid() || sent != null
            || !campus.ready()
            || wall.frame == null
            || wall.plan != campus.plan()
            || project && !canProject(wall)) return false;
        Request r = new Request(campus.ticket(), ++serial, null, null, wall.choice, project);
        cancel();
        selectedFacade = wall;
        sent = r;
        syncToServer(project ? WALL_GUIDE : WALL_QUOTE, r::write);
        return true;
    }

    static Result read(PacketBuffer in, CampusDeck deck) {
        if (in.readableBytes() != 6) return null;
        int code = in.readUnsignedByte(), row = in.readByte(), bits = in.readInt();
        if (code > Issue.HEIGHT.ordinal() || row < -1 || row >= deck.length || bits >>> (deck.length * 2) != 0)
            return null;
        Issue issue = Issue.values()[code];
        if (issue == Issue.CLEAR) return row == -1 ? new Result(bits) : null;
        return bits == 0 ? new Result(issue, row) : null;
    }

    @SideOnly(Side.CLIENT)
    @Override
    public void readOnClient(int id, PacketBuffer in) {
        Request r = sent;
        if (r == null || id != (r.wall != null ? WALL_ANSWER : r.flight == null ? ANSWER : STAIR_ANSWER)
            || in.readableBytes() < 4
            || in.readInt() != r.serial) return;
        if (r.flight != null || r.wall != null) {
            CampusFacade wall = selectedFacade;
            CampusFlight flight = selectedFlight;
            int code = in.readableBytes() == 1 ? in.readUnsignedByte() : -1;
            if ((r.wall != null ? wall != null : flight != null) && campus.ready()
                && r.ticket == campus.ticket()
                && isValid()) {
                Issue status = code >= 0 && code < Issue.values().length ? Issue.values()[code] : Issue.RESCAN;
                CampusFlight.Bill quote = wall != null ? wall.inspect(wall::snapshot, false)
                    : flight.inspect(flight::snapshot, false);
                if (quote.issue != status) quote.fail(status == Issue.CLEAR ? Issue.RESCAN : status, null);
                bill = quote;
                if (r.project && wall != null && canProject(wall)) ArchitectOverlay.showDeck(
                    display,
                    this,
                    r.serial,
                    wall.frame,
                    null,
                    null,
                    wall,
                    wall.plan.floors.get(wall.room.level).name);
                else if (r.project && flight != null && canProject(flight)) ArchitectOverlay
                    .showDeck(display, this, r.serial, flight.frame, null, flight, null, flight.bottom.name);
            }
            sent = null;
            return;
        }
        Result response = read(in, r.deck);
        result = response == null ? new Result(Issue.RESCAN, -1) : response;
        if (r.project && response != null && response.issue == Issue.CLEAR && campus.ready() && isValid()) {
            CampusPlan plan = campus.plan();
            PlatformDraft strip = r.deck.draft(plan, display.page);
            if (strip != null && response.done() < r.deck.length * 2) ArchitectOverlay
                .showDeck(display, this, r.serial, strip, r.deck, null, null, plan.floors.get(r.deck.level).name);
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

    CampusFlight.Bill result(CampusFlight flight) {
        return selectedFlight == flight ? bill : null;
    }

    boolean canProject(CampusFlight flight) {
        CampusFlight.Bill b = result(flight);
        return b != null && b.issue == Issue.CLEAR && !b.missing.isEmpty();
    }

    CampusFlight.Bill result(CampusFacade wall) {
        return selectedFacade == wall ? bill : null;
    }

    boolean canProject(CampusFacade wall) {
        CampusFlight.Bill b = result(wall);
        return b != null && b.issue == Issue.CLEAR && !b.missing.isEmpty();
    }

    boolean current(int request) {
        return request == serial && (selected != null || selectedFlight != null || selectedFacade != null)
            && campus.ready();
    }

    void cancel() {
        selected = null;
        selectedFlight = null;
        selectedFacade = null;
        bill = null;
        result = null;
    }
}
