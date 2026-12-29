package com.gtie.forge;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The client may name a project and define storeys, never choose the anchor, bounds, observations or owner. */
final class CampusSync extends SyncHandler<CampusSync> {

    private static final int OPEN = 1, ATTACH = 2, READY = 3, SAVED = 4, REFUSED = 5, FULL = 6, WITH_ROUTE = 7;
    private static final int WITH_BUILD = 8, WITH_JOINT = 16, WITH_LINK = 32, WITH_POWER = 64, WITH_GLASS = 128;
    private final SurveyUI.Display display;
    CampusPassageSync passage;
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private long next, ticket;
    private boolean served;
    private Check check;
    private String title;
    private CampusFloors levels;
    private SiteReservations sites;
    private volatile CampusPlan plan;
    volatile CampusTrace lastRoute;
    volatile CampusBuild lastBuild;
    volatile CampusPowerPin lastPower;
    volatile CampusMePin lastMe, cursor;
    volatile boolean cursorAll;

    boolean returning() {
        return display.cursor != null;
    }

    volatile CampusJointPin lastJoint, lastLink;
    private volatile int state;

    static final class Request {

        final long ticket;
        final String name;

        final CampusFloors floors;

        Request(long ticket, String name, CampusFloors floors) {
            this.floors = floors;
            this.ticket = ticket;
            this.name = name;
        }
    }

    CampusSync(SurveyUI.Display display) {
        this.display = display;
        allowC2S();
    }

    static Request decode(int id, PacketBuffer in) {
        if (id == OPEN && !in.isReadable()) return new Request(0, null, null);
        if (id != ATTACH || in.readableBytes() < 12
            || in.readableBytes() > 9 + 2 * PlatformBook.LIMIT + CampusFloors.MAX_BYTES) return null;
        long token = in.readLong();
        String name = PlatformBook.readName(in);
        CampusFloors floors = CampusFloors.read(in);
        return in.isReadable() || floors == null || !PlatformBook.valid(name) ? null : new Request(token, name, floors);
    }

    @Override
    public void readOnServer(int id, PacketBuffer in) {
        if (display.source == null || pending.get() != null) return;
        Request request = decode(id, in);
        if (request != null) pending.compareAndSet(null, request);
    }

    // Only eligibility matters for the index. Active/idle changes on a running line are harmless.
    static final class Check {

        private final Survey page;
        private int index;
        boolean stale;

        Check(Survey page) {
            this.page = page;
        }

        boolean advance(java.util.function.ToIntFunction<Pos> sample) {
            Pos o = page.origin;
            int volume = page.width * page.depth * page.height;
            int end = Math.min(volume, index + 256);
            while (index < end && !stale) {
                int row = index / page.width;
                int x = index % page.width, z = row % page.depth, y = row / page.depth;
                int before = page.code(x, y, z);
                int after = sample.applyAsInt(new Pos(o.dimension, o.x + x, o.y + y, o.z + z));
                if (before != after) {
                    Cell a = Survey.type(before), b = Survey.type(after);
                    stale = !((a == Cell.ACTIVE || a == Cell.IDLE) && (b == Cell.ACTIVE || b == Cell.IDLE)
                        && (before & ~1) == (after & ~1));
                }
                index++;
            }
            return index == volume || stale;
        }
    }

    static boolean authorized(EntityPlayer player, SurveyUI.Display display) {
        return display.source != null && display.source.first != null
            && display.page != null
            && display.page.origin.dimension == player.dimension
            && SurveyUI.INSTANCE.canInteractWith(player, display);
    }

    @Override
    public void detectAndSendChanges(boolean init) {
        if (check == null && pending.get() == null) return;
        long now = GtieMod.TELEMETRY.tick();
        if (now < next) return;
        EntityPlayer player = display.getPlayer();
        if (getSyncManager().getPlayer() != player || player.openContainer != getSyncManager().getContainer()
            || !authorized(player, display)) {
            check = null;
            pending.set(null);
            return;
        }
        if (check == null) {
            Request request = pending.getAndSet(null);
            if (request == null) return;
            if (request.name == null) {
                if (served) return;
                served = true;
                next = now + 5;
                CampusPlan initial = SurveyUI.INSTANCE.preview(player, display.source.first);
                plan = CampusPlan.read(player.getEntityData(), initial);
                if (plan == null || plan.dimension != player.dimension) {
                    finish(REFUSED);
                    return;
                }
                ticket = UUID.randomUUID()
                    .getLeastSignificantBits();
                CampusTrace trace = CampusTrace.read(plan, player.getEntityData());
                CampusBuild build = trace == null ? null : CampusBuild.read(plan, player.getEntityData());
                CampusJointPin pin = CampusJointPin.read(plan, player.getEntityData());
                int reply = trace == null ? READY : build == null ? WITH_ROUTE : WITH_BUILD;
                CampusJointPin link = CampusJointPin.readLink(plan, player.getEntityData());
                CampusPowerPin power = CampusPowerPin.read(plan, player.getEntityData());
                CampusMePin glass = CampusMePin.read(plan, player.getEntityData());
                syncToClient(
                    reply | (glass == null ? 0 : WITH_GLASS)
                        | (power == null ? 0 : WITH_POWER)
                        | (pin == null ? 0 : WITH_JOINT)
                        | (link == null ? 0 : WITH_LINK),
                    out -> {
                        if (glass != null) glass.write(out);
                        if (power != null) power.write(out);
                        if (link != null) link.write(out);
                        if (pin != null) pin.write(out);
                        if (trace != null) trace.write(out);
                        if (build != null) build.write(out);
                        write(out, plan, ticket);
                    });
                return;
            }
            if (!served || plan == null
                || request.ticket != ticket
                || request.floors.size() < plan.floors.size()
                || !plan.contains(display.page)
                || plan.revision != 0 && !plan.name.equals(request.name)) {
                finish(REFUSED);
                return;
            }
            sites = SiteReservations.read(player.getEntityData());
            if (sites == null || !CampusLayout.allowed(plan, display.page, sites, request.floors)) {
                finish(REFUSED);
                return;
            }
            title = request.name;
            levels = request.floors;
            check = new Check(display.page);
        }
        if (!SurveyUI.INSTANCE.takeCheck()) return;
        next = now + 1;
        if (!check.advance(pos -> Survey.sample(player, pos))) return;
        if (check.stale || !sites.current(player.getEntityData())) finish(REFUSED);
        else {
            CampusPlan updated = plan.attach(display.page, title, levels);
            if (updated == null) finish(FULL);
            else finish(plan.store(player.getEntityData(), updated) ? SAVED : REFUSED);
        }
    }

    private void finish(int id) {
        check = null;
        plan = null;
        next = GtieMod.TELEMETRY.tick() + 10;
        syncToClient(id, out -> {});
    }

    static void write(PacketBuffer out, CampusPlan value, long ticket) {
        out.writeLong(ticket);
        PlatformBook.writeName(out, value.name);
        value.floors.write(out);
        for (int n : value.encode()) out.writeInt(n);
    }

    static CampusPlan read(PacketBuffer in) {
        String name = PlatformBook.readName(in);
        CampusFloors floors = CampusFloors.read(in);
        int size = in.readableBytes();
        if (name == null || size % 4 != 0 || size > 4 * CampusPlan.MAX_INTS) return null;
        int[] words = new int[size / 4];
        for (int i = 0; i < words.length; i++) words[i] = in.readInt();
        return CampusPlan.decode(words, name, floors);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer in) {
        boolean linked = (id & WITH_LINK) != 0, pinned = (id & WITH_JOINT) != 0;
        boolean powered = (id & WITH_POWER) != 0;
        boolean hasGlass = (id & WITH_GLASS) != 0;
        if (linked || pinned || powered || hasGlass) {
            id &= ~(WITH_JOINT | WITH_LINK | WITH_POWER | WITH_GLASS);
            if (id != READY && id != WITH_ROUTE && id != WITH_BUILD) return;
        }
        boolean routePresent = id == WITH_ROUTE || id == WITH_BUILD;
        int prefix = (hasGlass ? CampusMePin.WORDS * 4 : 0) + (powered ? CampusPowerPin.WORDS * 4 : 0)
            + (linked ? CampusJointPin.LINK_WORDS * 4 : 0)
            + (pinned ? CampusJointPin.WORDS * 4 : 0)
            + (routePresent ? CampusTrace.WORDS * 4 : 0)
            + (id == WITH_BUILD ? CampusBuild.BYTES : 0);
        if (state == OPEN && (id == READY || routePresent) && in.readableBytes() >= 9 + prefix) {
            int[] glass = hasGlass ? CampusJointPin.readWords(in, CampusMePin.WORDS) : null;
            int[] power = powered ? CampusJointPin.readWords(in, CampusPowerPin.WORDS) : null;
            int[] link = linked ? CampusJointPin.readWords(in, CampusJointPin.LINK_WORDS) : null;
            int[] pin = pinned ? CampusJointPin.readWords(in) : null;
            int[] route = routePresent ? CampusTrace.readWords(in) : null;
            int[] build = id == WITH_BUILD ? CampusBuild.readWords(in) : null;
            if (in.readableBytes() < 9 || id == WITH_BUILD && build == null) {
                state = REFUSED;
                return;
            }
            ticket = in.readLong();
            plan = read(in);
            lastMe = CampusMePin.decode(plan, glass);
            cursor = CampusMePin.decode(plan, display.cursor);
            cursorAll = display.all;
            lastPower = CampusPowerPin.decode(plan, power);
            lastJoint = CampusJointPin.decode(plan, pin);
            lastLink = CampusJointPin.decodeLink(plan, link);
            lastRoute = CampusTrace.decode(plan, route);
            lastBuild = lastRoute == null ? null : CampusBuild.decode(plan, build);
            state = plan != null && plan.dimension == display.page.origin.dimension ? READY : REFUSED;
        } else if (state == OPEN && id == REFUSED || state == ATTACH && (id == REFUSED || id == SAVED || id == FULL)) {
            state = in.isReadable() ? REFUSED : id;
        }
    }

    void open() {
        if (state != 0 || !isValid()) return;
        state = OPEN;
        syncToServer(OPEN, out -> {});
    }

    boolean attach(String name, CampusFloors floors) {
        if (!isValid() || state != READY || !plan.contains(display.page) || !PlatformBook.valid(name)) return false;
        state = ATTACH;
        syncToServer(ATTACH, out -> {
            out.writeLong(ticket);
            PlatformBook.writeName(out, name);
            floors.write(out);
        });
        return true;
    }

    long ticket() {
        return ticket;
    }

    CampusPlan deckPlan(long token) {
        return served && ticket == token && check == null && pending.get() == null && plan != null && plan.revision > 0
            ? plan
            : null;
    }

    CampusPlan plan() {
        return state == REFUSED ? null : plan;
    }

    boolean checking() {
        return state == ATTACH;
    }

    boolean ready() {
        return state == READY && plan.contains(display.page);
    }

    String status() {
        if (state == SAVED) return "saved";
        if (state == FULL) return "full";
        if (state == REFUSED) return "refused";
        if (state == ATTACH) return "checking";
        if (state == READY) return ready() ? "attach" : "outside";
        return "wait";
    }
}
