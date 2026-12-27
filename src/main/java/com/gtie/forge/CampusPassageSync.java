package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusWalk.Entry;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One explicit request for one saved street route. Never accepts world coordinates or air from a client. */
final class CampusPassageSync extends SyncHandler<CampusPassageSync> {

    private static final int CHECK = 1, ANSWER = 2, COPPER = 3;
    private final SurveyUI.Display display;
    private final CampusSync campus;
    private final PlatformSync platform;
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private CampusSync.Check check;
    // At most the last direct obstacle for each hatch in this open container.
    private final Request[] blocked = new Request[2];
    private SiteReservations sites;
    private long next;
    private volatile int serial;
    private volatile Route waiting;
    private volatile CampusFeed quoting;

    CampusPassageSync(SurveyUI.Display display, CampusSync campus, PlatformSync platform) {
        this.display = display;
        this.campus = campus;
        this.platform = platform;
        allowC2S();
    }

    static final class Request {

        final long ticket;
        final int serial, revision, bay, slot, machine, flags, prior;
        Pos obstruction;

        Request(PacketBuffer in) {
            ticket = in.readLong();
            serial = in.readInt();
            revision = in.readInt();
            bay = in.readUnsignedByte();
            slot = in.readUnsignedByte();
            machine = in.readShort();
            flags = in.readUnsignedByte();
            prior = in.readInt();
        }

        boolean copper() {
            return flags >= 4;
        }

        Pos obstacle(Request previous) {
            if (previous == null || previous.serial != prior
                || previous.ticket != ticket
                || previous.revision != revision
                || previous.bay != bay
                || previous.slot != slot
                || previous.machine != machine
                || previous.flags != flags) return null;
            return previous.obstruction;
        }
    }

    static Request decode(PacketBuffer in) {
        if (in.readableBytes() != 25) return null;
        Request r = new Request(in);
        if (r.serial <= 0 || r.prior < 0
            || r.prior >= r.serial
            || r.revision <= 0
            || r.bay < 30
            || r.bay > 31
            || r.slot >= CampusRooms.CAPACITY
            || r.machine < -1
            || r.machine >= 1024
            || r.flags > 5
            || r.copper() && r.prior != 0
            || r.machine == -1 && r.flags >= 2) return null;
        return r;
    }

    @Override
    public void readOnServer(int id, PacketBuffer in) {
        if (id != CHECK || display.source == null || pending.get() != null) return;
        Request request = decode(in);
        if (request != null) pending.compareAndSet(null, request);
    }

    private static int sample(EntityPlayerMP player, Pos pos) {
        if (!player.getServerForPlayer()
            .getPlayerManager()
            .isPlayerWatchingChunk(player, pos.x >> 4, pos.z >> 4)) return Survey.Cell.UNKNOWN.ordinal();
        return Survey.sample(player, pos);
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        Request r = pending.get();
        if (r == null) return;
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        if (!(display.getPlayer() instanceof EntityPlayerMP)) return;
        EntityPlayerMP player = (EntityPlayerMP) display.getPlayer();
        CampusPlan plan = campus.deckPlan(r.ticket);
        if (getSyncManager().getPlayer() != player || player.openContainer != getSyncManager().getContainer()
            || !CampusSync.authorized(player, display)
            || plan == null
            || plan.revision != r.revision
            || !plan.contains(display.page)) {
            finish(r, CampusPassage.RESCAN);
            return;
        }
        if (!SurveyUI.INSTANCE.takeChecks(sites == null || check != null || r.copper() ? 1 : 4)) return;
        next = now + 1;
        if (sites == null) {
            sites = platform.checkedSites(player);
            if (sites == null || !plan.current(player.getEntityData())) {
                finish(r, CampusPassage.RESCAN);
                return;
            }
            check = new CampusSync.Check(display.page);
        }
        if (check != null) {
            if (check.advance(pos -> sample(player, pos))) {
                if (check.stale) finish(r, CampusPassage.RESCAN);
                check = null;
            }
            return;
        }
        if (r.copper()) {
            CampusService service = current(player, display, plan, sites, r)
                ? CampusPassage.select(plan, display.page, sites, r.bay, r.slot, null, r.machine, false, null)
                : null;
            CampusFeed.Bill[] bills = service == null ? null
                : new CampusFeed(service, r.flags == 5).verify(pos -> sample(player, pos));
            finish(r, CampusPassage.RESCAN, bills);
        } else finish(r, verify(player, display, plan, sites, r, blocked[r.flags & 1]));
    }

    static Result verify(EntityPlayerMP player, SurveyUI.Display display, CampusPlan plan, SiteReservations sites,
        Request r, Request previous) {
        Pos excluded = r.obstacle(previous);
        if (!current(player, display, plan, sites, r)) return CampusPassage.RESCAN;
        if (r.prior != 0) {
            Survey.Cell cell = excluded == null ? Survey.Cell.UNKNOWN : Survey.type(sample(player, excluded));
            if (cell == Survey.Cell.AIR || CampusPassage.gap(cell)) {
                return CampusPassage.RESCAN;
            }
        }
        CampusService service = CampusPassage.select(
            plan,
            display.page,
            sites,
            r.bay,
            r.slot,
            (r.flags & 1) == 0 ? Entry.D6 : Entry.F6,
            r.machine,
            (r.flags & 2) != 0,
            excluded);
        return CampusPassage.inspect(service, pos -> sample(player, pos));
    }

    private static boolean current(EntityPlayerMP player, SurveyUI.Display display, CampusPlan plan,
        SiteReservations sites, Request r) {
        return CampusSync.authorized(player, display) && plan != null
            && plan.revision == r.revision
            && plan.current(player.getEntityData())
            && sites != null
            && sites.current(player.getEntityData());
    }

    private void finish(Request request, Result result) {
        finish(request, result, null);
    }

    private void finish(Request request, Result result, CampusFeed.Bill[] bills) {
        next = GtieMod.TELEMETRY.tick() + 10;
        check = null;
        sites = null;
        if (request.copper()) {
            pending.set(null);
            syncToClient(COPPER, out -> {
                out.writeInt(request.serial);
                if (bills != null) for (CampusFeed.Bill bill : bills) bill.write(out);
            });
            return;
        }
        if (request.prior == 0) {
            request.obstruction = result.state == State.BLOCKED ? result.point : null;
            blocked[request.flags & 1] = request.obstruction == null ? null : request;
        }
        pending.set(null);
        syncToClient(ANSWER, out -> {
            out.writeInt(request.serial);
            out.writeByte(result.state.ordinal());
            out.writeByte(result.step);
            if (result.point != null) {
                out.writeInt(result.point.x);
                out.writeByte(result.point.y);
                out.writeInt(result.point.z);
            }
        });
    }

    boolean busy() {
        return waiting != null || quoting != null;
    }

    boolean quote(CampusFeed feed) {
        CampusService service = feed.service;
        if (!isValid() || busy()
            || !campus.ready()
            || service.layout.plan != campus.plan()
            || !CampusFeed.available(service)) return false;
        feed.bills = null;
        quoting = feed;
        send(service, ++serial, feed.zFirst ? 5 : 4, 0);
        return true;
    }

    boolean request(CampusService service, Route route) {
        if (!isValid() || busy()
            || !campus.ready()
            || service.layout.plan != campus.plan()
            || !CampusPassage.anchored(service, route)) return false;
        route.inspection = null;
        route.noDetour = false;
        int id = ++serial;
        route.inspectionId = id;
        waiting = route;
        send(
            service,
            id,
            (route.entry == Entry.F6 ? 1 : 0) | (service.outlet ? 2 : 0),
            route.direct == null ? 0 : route.direct.inspectionId);
        return true;
    }

    private void send(CampusService service, int id, int flags, int prior) {
        Part room = service.approach.room;
        syncToServer(CHECK, out -> {
            out.writeLong(campus.ticket());
            out.writeInt(id);
            out.writeInt(service.layout.plan.revision);
            out.writeByte(room.bay.id);
            out.writeByte(room.slot);
            out.writeShort(service.target() == null ? -1 : service.selected);
            out.writeByte(flags);
            out.writeInt(prior);
        });
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer in) {
        CampusFeed feed = quoting;
        if (id == COPPER && feed != null && in.readableBytes() >= 4 && in.readInt() == serial) {
            feed.bills = in.readableBytes() == 8 ? new CampusFeed.Bill[] { feed.west.read(in), feed.east.read(in) }
                : new CampusFeed.Bill[] { CampusFeed.RESCAN, CampusFeed.RESCAN };
            quoting = null;
            return;
        }
        Route route = waiting;
        if (id != ANSWER || route == null || in.readableBytes() < 6 || in.readInt() != serial) return;
        route.inspection = read(in, route, display.page.origin.dimension);
        waiting = null;
    }

    static Result read(PacketBuffer in, Route route, int dimension) {
        if (in.readableBytes() < 2) return CampusPassage.RESCAN;
        int code = in.readUnsignedByte(), step = in.readUnsignedByte();
        if (step >= route.path.size() || code >= State.values().length) return CampusPassage.RESCAN;
        State state = State.values()[code];
        if (state == State.CLEAR && step == route.path.size() - 1 && !in.isReadable())
            return new Result(state, step, null);
        if ((state != State.BLOCKED && state != State.GAP) || in.readableBytes() != 9) return CampusPassage.RESCAN;
        Pos point = new Pos(dimension, in.readInt(), in.readUnsignedByte(), in.readInt());
        return route.headroom(step, point) ? new Result(state, step, point) : CampusPassage.RESCAN;
    }
}
