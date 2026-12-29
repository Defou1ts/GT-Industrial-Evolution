package com.gtie.forge;

import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.network.PacketBuffer;

import com.cleanroommc.modularui.factory.GuiManager;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusHallCable.Refusal;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusPassage.Result;
import com.gtie.forge.CampusPassage.State;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.CampusService.Route;
import com.gtie.forge.CampusWalk.Entry;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One explicit request for one saved street route. Never accepts world coordinates or air from a client. */
final class CampusPassageSync extends SyncHandler<CampusPassageSync> {

    private static final int CHECK = 1, ANSWER = 2, CABLE = 3;
    static final int SHOW_A = 4, SHOW_B = 5;
    private static final int GUIDE = 6;
    static final int FLOOR_A = 7, FLOOR_B = 8, BUILD_A = 9, BUILD_B = 10;
    private static final int FLOOR_REPLY = 11;
    static final int SECTION_A = 12, SECTION_B = 13, SHOW_SECTION_A = 14, SHOW_SECTION_B = 15;
    private static final int SECTION_REPLY = 16;
    static final int SCOPED_A = 17, SCOPED_B = 18;
    static final int ASCENT = 19, JOURNEY = 20;
    private static final int JOURNEY_REPLY = 21;
    static final int SPAN = 22, SHOW_SPAN = 23;
    private static final int SPAN_REPLY = 24;
    static final int JOINT = 25, SHOW_JOINT = 26;
    private static final int JOINT_REPLY = 27;
    static final int PIN_JOINT = 28, RESUME_JOINT = 29;
    // Parallel requests retain the old wire lengths and cannot be replayed across walks.
    static final int STREET = 30, SHOW_STREET = 31, THROUGH = 32, SHOW_THROUGH = 33, PIN_THROUGH = 34,
        RESUME_THROUGH = 35, TAIL = 36, SHOW_TAIL = 37;
    private static final int[] STREET_ACTIONS = { SPAN, SHOW_SPAN, JOINT, SHOW_JOINT, PIN_JOINT, RESUME_JOINT, SPAN,
        SHOW_SPAN };
    static final int PAIR = 38, SHOW_PAIR = 39;
    static final int PAIR_ROUTE = 40, SHOW_PAIR_ROUTE = 41, PIN_PAIR_ROUTE = 42, RESUME_PAIR_ROUTE = 43;
    static final int PAVING = 44, SHOW_PAVING = 45, PIN_PAVING = 46;
    static final int RIM = 47, SHOW_RIM = 48, PIN_RIM = 49;
    static final int HALLS = 50, SHOW_HALLS = 51, PIN_HALLS = 52;
    static final int LINK = 53, SHOW_LINK = 54, PIN_LINK = 55, RESUME_LINK = 56;
    private static final int LOWER_STOP = 57;
    static final int POWER = 58, SHOW_POWER_A = 59, SHOW_POWER_B = 60;
    private static final int POWER_REPLY = 61, POWER_GUIDE = 62;
    static final int PIN_POWER_A = 63, PIN_POWER_B = 64;
    private static final int POWER_SAVED = 65;
    static final int HALL_ME = 66, SHOW_ME_A = 67, SHOW_ME_B = 68;
    private static final int ME_REPLY = 69, ME_GUIDE = 70;
    static final int PIN_ME_A = 71, PIN_ME_B = 72;
    private static final int ME_SAVED = 73;
    static final int SCAN_ME_A = 74, SCAN_ME_B = 75;
    private boolean scanningMe;
    private CampusFeed checkingMe, checkedMe, refusedMe;
    private int refusalSerial;
    private Refusal refusal;
    private boolean savingPower;
    private CampusFeed checkingPower, checkedPower;
    private static final int WHOLE = 8;
    private volatile CampusJoint checkingJoint;
    private CampusJoint checkedJoint;
    @SideOnly(Side.CLIENT)
    private JointBatch jointBatch;
    private volatile CampusSpan measuring;
    private CampusSpan measured;
    private int measuredId, startPad;
    private volatile CampusJourney following;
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
    private Request reviewed;
    private volatile CampusFeed priced;
    private int projecting = -1, sector = -1;
    private boolean resuming;
    private CampusBuild resumeBuild;
    private int room = -1, part;
    private CampusCourse building;
    private Phase startPhase;
    private BooleanSupplier currentView;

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
        final int choice, source;
        CampusTrace trace;
        CampusBuild build;
        int zone = -1, sector = -1;
        int room = -1, part;
        int upper, destination = -1;
        int partner = -1;
        CampusFork.Branch branch = CampusFork.Branch.ALL;
        boolean footing, span, joint, whole, resume, street, tail;
        int point = -1, wallPoint = -1;
        CampusJoint.Report jointReport;
        CampusHallCable glass;
        int meChoice = -1, scanBend = -1;
        Survey.Scan resurvey;
        CampusMePin cursor;

        CampusMePin returnTarget(CampusPlan plan, Survey page, SiteReservations sites) {
            if (scanBend < 0 || plan == null || plan.revision != revision) return null;
            CampusJourney j = CampusJourney
                .select(CampusPassage.street(plan, page, sites, bay, slot), upper, destination);
            CampusJoint link = CampusJoint.link(CampusRim.design(j, flags, finish, partner, branch, layer, mask));
            if (!CampusPowerStage.eligible(link)) return null;
            link.returnPad = wallPoint;
            return CampusMePin.cursor(link, power.resolve(link), glass.resolve(link), scanBend == 1, sector);
        }

        private CampusJoint pendingMe;
        private CampusFeed mvRoute;
        CampusFeed.Bill[] meBills;
        byte[] approvedMe;
        private Refusal refused = Refusal.UNVERIFIED;

        void writeMeGuide(PacketBuffer out) {
            if (approvedMe != null) out.writeBytes(approvedMe);
            else refused.write(out);
        }

        CampusMePin savedMe;
        CampusPowerStage power;
        int powerChoice = -1;
        private CampusJoint pendingPower;
        byte[] approvedPower;
        int powerSector = -1;
        Phase powerPhase;
        CampusPowerPin savedPower;
        PlatformDraft.Finish finish;
        CampusSpan.Bill spanBill;
        boolean paving;
        int layer, mask;
        CampusPaving.Scan pavingScan;
        Result[] journeys;
        CampusFloorBill floor;
        CampusStorey scan;
        private CampusFeed.Bill firstRun;
        CampusFeed.Bill[] quotes;
        SiteReservations reservations;

        Request(PacketBuffer in, int choice) {
            this.choice = choice;
            ticket = in.readLong();
            serial = in.readInt();
            revision = in.readInt();
            bay = in.readUnsignedByte();
            slot = in.readUnsignedByte();
            machine = in.readShort();
            int header = in.readUnsignedByte();
            flags = header & ~64;
            prior = in.readInt();
            source = (header & 64) == 0 ? -1 : in.readableBytes() == 2 ? in.readUnsignedShort() : -2;
        }

        boolean cable() {
            return flags >= 4;
        }

        boolean port() {
            return (flags & 15) >= 6;
        }

        CampusFeed feed(CampusPlan plan, Survey page, SiteReservations sites) {
            if (!cable() || plan == null || plan.revision != revision) return null;
            CampusFeed run = branch(plan, page, sites);
            if (run == null || flags < 16) return run;
            CampusFeed trunk = run.link(flags >= 32);
            return trunk == null || source < 0 ? trunk : trunk.connect(source >>> 1, (source & 1) != 0);
        }

        private CampusFeed branch(CampusPlan plan, Survey page, SiteReservations sites) {
            if (port()) {
                CampusService s = CampusPassage.street(plan, page, sites, bay, slot);
                CampusFeed run = CampusFeed.toPort(s, (flags & 1) != 0, machine);
                return run != null && run.material.flag == (flags & 14) ? run : null;
            }
            CampusService s = CampusPassage.select(plan, page, sites, bay, slot, null, machine, false, null);
            return s == null ? null : new CampusFeed(s, (flags & 1) != 0);
        }

        boolean matches(Request previous) {
            return previous != null && previous.serial == prior
                && previous.ticket == ticket
                && previous.revision == revision
                && previous.bay == bay
                && previous.slot == slot
                && previous.machine == machine
                && previous.source == source
                && previous.part == part
                && previous.upper == upper
                && previous.finish == finish
                && previous.tail == tail
                && previous.street == street
                && previous.partner == partner
                && previous.span == span
                && previous.paving == paving
                && previous.mask == mask
                && (power == null ? previous.power == null : power.same(previous.power))
                && (glass == null ? previous.glass == null : glass.same(previous.glass))
                && previous.joint == joint
                && (!joint || !paving || previous.branch == branch && previous.layer == layer)
                && previous.whole == whole
                && previous.destination == destination
                && previous.flags == flags;
        }

        // The server derives the entire sequence. Clients only name a pair and the page to open.
        boolean review(CampusFeed feed, CampusFeed.Bill line, SiteReservations sites,
            java.util.function.ToIntFunction<Pos> sample) {
            if (!CampusStorey.valid(part)) {
                floor = CampusFloorBill.design(feed, room == 1, part);
                if (floor != null) floor.check(sites, sample);
                return true;
            }
            if (scan == null) {
                CampusCrossing pair = CampusCrossing.select(feed, CampusStorey.crossing(part));
                if (pair == null || CampusStorey.page(part) >= CampusStorey.pages(pair)) return true;
                scan = new CampusStorey(pair, part);
                firstRun = line;
            } else if (CampusProjection.confirm(firstRun, line, true) == null) return true;
            floor = scan.advance(feed, room == 1, part, sites, sample);
            return floor != null || scan.invalid();
        }

        byte[] project(Request previous, CampusFeed.Bill[] fresh) {
            if (choice < 0 || !matches(previous)
                || previous.quotes == null
                || fresh == null
                || previous.quotes.length != 2
                || fresh.length != 2) return null;
            if (room >= 0 && (floor == null || !floor.same(previous.floor))) return null;
            byte[] pieces = CampusProjection.confirm(previous.quotes[choice], fresh[choice], room >= 0);
            if (pieces != null && zone >= 0) {
                build = CampusBuild.accepted(trace, floor, zone, sector);
                if (build == null) return null;
            }
            return pieces;
        }

        // One extra grant after the walking checks, with the same session, revision and reservations.
        void reviewPower(CampusJoint link, Request previous, java.util.function.ToIntFunction<Pos> sample) {
            if (link.report == null || link.report.remaining() < 0 || power == null) return;
            if (powerChoice >= 0
                && (!matches(previous) || previous.quotes == null || !link.report.unchanged(previous.jointReport)))
                return;
            CampusFeed run = power.resolve(link);
            CampusFeed.Bill[] fresh = CampusPowerStage.inspect(link, run, sample);
            if (fresh == null) return;
            if (glass != null) {
                int mv = glass.mvEast ? 1 : 0;
                if (fresh[mv].state != CampusFeed.State.CLEAR
                    || meChoice >= 0 && CampusProjection.confirm(previous.quotes[mv], fresh[mv], true) == null) return;
                quotes = fresh;
                mvRoute = run;
                pendingMe = link;
                return;
            }
            if (powerChoice < 0) {
                quotes = fresh;
                jointReport = link.report;
            } else {
                approvedPower = CampusProjection.confirm(previous.quotes[powerChoice], fresh[powerChoice]);
                if (powerPhase != null) {
                    savedPower = CampusPowerPin
                        .accepted(link, run, powerChoice == 1, approvedPower, powerSector, powerPhase);
                    approvedPower = null;
                    if (savedPower != null) {
                        jointReport = link.report;
                        quotes = fresh;
                    }
                } else if (approvedPower != null) trace = CampusTrace.of(run, powerChoice == 1);
            }
        }

        // Keep the glass pass in its own grant. Never replace the saved MV address with a passive stub.
        void reviewMe(Request previous, java.util.function.ToIntFunction<Pos> sample) {
            if (pendingMe == null) return;
            CampusJoint link = pendingMe;
            pendingMe = null;
            meBills = glass.inspect(link, mvRoute, sample);
            CampusFeed mv = mvRoute;
            mvRoute = null;
            if (meBills == null) return;
            if (meChoice < 0) jointReport = link.report;
            else if (matches(previous) && previous.meBills != null) {
                byte[] pieces = CampusProjection.confirm(previous.meBills[meChoice], meBills[meChoice]);
                if (powerSector < 0) {
                    approvedMe = pieces;
                    CampusFeed.Bill priorBill = previous.meBills[meChoice];
                    if (pieces == null && priorBill.pieces != null && priorBill.needsGuide(priorBill.pieces.length))
                        refused = Refusal.from(meBills[meChoice]);
                } else if (pieces != null) {
                    savedMe = CampusMePin.accepted(link, mv, glass.resolve(link), meChoice == 1, pieces, powerSector);
                    if (savedMe != null) jointReport = link.report;
                }
            }
        }

        Pos obstacle(Request previous) {
            return matches(previous) ? previous.obstruction : null;
        }
    }

    static Request decode(PacketBuffer in) {
        return decode(CHECK, in);
    }

    static Request decode(int id, PacketBuffer in) {
        if (id == SCAN_ME_A || id == SCAN_ME_B) {
            if (in.readableBytes() != 41) return null;
            int sector = in.readByte(), pad = in.readUnsignedShort();
            if (sector < -1 || sector >= CampusPlan.COUNT
                || pad >= CampusSpan.LIMIT + CampusPaving.MAX_FLOORS + 4 * CampusRim.MAX) return null;
            Request r = decode(HALL_ME, in);
            if (r == null) return null;
            r.scanBend = id - SCAN_ME_A;
            r.sector = sector;
            r.wallPoint = pad;
            return r;
        }
        if (id == PIN_ME_A || id == PIN_ME_B) {
            if (in.readableBytes() != 41) return null;
            int sector = in.readUnsignedByte(), pad = in.readUnsignedShort();
            if (sector >= CampusPlan.COUNT || pad >= CampusSpan.LIMIT + CampusPaving.MAX_FLOORS + 4 * CampusRim.MAX)
                return null;
            Request r = decode(id == PIN_ME_A ? SHOW_ME_A : SHOW_ME_B, in);
            if (r == null) return null;
            r.powerSector = sector;
            r.wallPoint = pad;
            return r;
        }
        if (id >= HALL_ME && id <= SHOW_ME_B) {
            if (in.readableBytes() != 38) return null;
            CampusHallCable cable = CampusHallCable.read(in);
            if (cable == null) return null;
            Request r = decode(id == HALL_ME ? POWER : cable.mvEast ? SHOW_POWER_B : SHOW_POWER_A, in);
            if (r == null) return null;
            r.glass = cable;
            r.meChoice = id - SHOW_ME_A;
            return r;
        }
        if (id == PIN_POWER_A || id == PIN_POWER_B) {
            if (in.readableBytes() != 39) return null;
            int sector = in.readUnsignedByte(), phase = in.readUnsignedByte(), pad = in.readUnsignedShort();
            if (sector >= CampusPlan.COUNT || phase >= Phase.values().length
                || pad >= CampusSpan.LIMIT + CampusPaving.MAX_FLOORS + 4 * CampusRim.MAX) return null;
            Request r = decode(id == PIN_POWER_A ? SHOW_POWER_A : SHOW_POWER_B, in);
            if (r == null) return null;
            r.powerSector = sector;
            r.powerPhase = Phase.values()[phase];
            r.wallPoint = pad;
            return r;
        }
        if (id >= POWER && id <= SHOW_POWER_B) {
            if (in.readableBytes() != 35) return null;
            CampusPowerStage power = CampusPowerStage.read(in);
            if (power == null) return null;
            Request r = decode(id == POWER ? LINK : SHOW_LINK, in);
            if (r == null || r.mask != 15) return null;
            r.power = power;
            r.powerChoice = id - SHOW_POWER_A;
            return r;
        }
        if (id >= PAIR_ROUTE && id <= RESUME_PAIR_ROUTE) {
            if (in.readableBytes() != (id >= PIN_PAIR_ROUTE ? 29 : 27)) return null;
            int partner = in.readUnsignedByte();
            Request r = decode(THROUGH + (id - PAIR_ROUTE), in);
            if (r == null || !CampusFork.valid((r.bay - 30) * CampusRooms.CAPACITY + r.slot, partner)) return null;
            r.partner = partner;
            return r;
        }
        boolean stageAddress = id == PIN_LINK || id == RESUME_LINK;
        boolean link = id == LINK || id == SHOW_LINK || stageAddress;
        boolean grouped = link || id >= HALLS && id <= PIN_HALLS;
        boolean rim = grouped || id >= RIM && id <= PIN_RIM;
        boolean paving = rim || id >= PAVING && id <= PIN_PAVING;
        if (paving || id == PAIR || id == SHOW_PAIR) {
            boolean pin = id == PIN_PAVING || id == PIN_RIM || id == PIN_HALLS;
            boolean show = pin || id == SHOW_PAIR || id == SHOW_PAVING || id == SHOW_RIM || id == SHOW_HALLS;
            int size = rim ? (pin ? 32 : show ? 30 : 29) : pin ? 31 : show ? 29 : 27;
            if (in.readableBytes() != size + (grouped ? 1 : 0) + (stageAddress ? 4 : 0)) return null;
            int partner = in.readUnsignedByte();
            int branch = show || rim ? in.readUnsignedByte() : 0;
            if (branch >= CampusFork.Branch.values().length) return null;
            CampusFork.Branch stage = CampusFork.Branch.values()[branch];
            if (paving ? !stage.validPaving(partner) : !stage.validFor(partner)) return null;
            int layer = rim ? in.readUnsignedByte() : 0;
            int mask = grouped ? in.readUnsignedByte() : rim ? CampusRim.bit(stage) : 0;
            if (rim && (!CampusRim.validMask(stage, partner, mask) || layer < 1
                || layer > CampusFloors.MAX_HEIGHT
                || grouped && Integer.bitCount(mask) < 2)) return null;
            int point = pin || stageAddress ? in.readUnsignedShort() : -1;
            int wallPoint = stageAddress ? in.readUnsignedShort() : -1;
            int maxPads = CampusSpan.LIMIT + CampusPaving.MAX_FLOORS + Integer.bitCount(mask) * CampusRim.MAX;
            if (stageAddress ? point >= CampusJourney.LIMIT - 1 || wallPoint >= maxPads : point >= maxPads) return null;
            int route = id == LINK || id == RESUME_LINK ? THROUGH : SHOW_THROUGH;
            Request r = decode(link ? route : show ? SHOW_STREET : STREET, in);
            if (r == null || link && !r.whole
                || !CampusFork.valid((r.bay - 30) * CampusRooms.CAPACITY + r.slot, partner)) return null;
            r.partner = partner;
            if (paving && show && r.sector < 0) return null;
            r.branch = stage;
            r.paving = paving;
            r.layer = layer;
            r.mask = mask;
            r.resume = id == RESUME_LINK;
            r.wallPoint = wallPoint;
            r.point = point;
            return r;
        }
        if (id >= STREET && id <= SHOW_TAIL) {
            Request r = decode(STREET_ACTIONS[id - STREET], in);
            if (r == null) return null;
            r.tail = id >= TAIL;
            r.street = !r.tail;
            return r;
        }
        if (id == PIN_JOINT || id == RESUME_JOINT) {
            if (in.readableBytes() != 28) return null;
            int point = in.readUnsignedShort();
            if (point >= CampusJourney.LIMIT - 1) return null;
            Request r = decode(id == PIN_JOINT ? SHOW_JOINT : JOINT, in);
            if (r == null) return null;
            r.resume = id == RESUME_JOINT;
            r.point = point;
            return r;
        }
        // Existing front-only requests retain their original length. Extra requests name a stage, never a box.
        boolean section = id >= SECTION_A && id <= SHOW_SECTION_B;
        int part = CampusFloorBill.FRONT;
        int zone = -1, sector = -1;
        if (id == SCOPED_A || id == SCOPED_B) {
            if (in.readableBytes() < 3) return null;
            part = CampusStorey.readPart(in);
            if (in.readableBytes() < 2) return null;
            zone = in.readUnsignedByte();
            sector = in.readByte();
            if (!CampusBuild.valid(part, zone, sector)) return null;
            id = BUILD_A + (id - SCOPED_A);
        } else if (section) {
            if (!in.isReadable()) return null;
            part = CampusStorey.readPart(in);
            if (part == CampusFloorBill.FRONT || !CampusFloorBill.validPart(part)
                || CampusStorey.valid(part) && id >= SHOW_SECTION_A) return null;
            id = FLOOR_A + (id - SECTION_A);
        }
        int destination = -1;
        PlatformDraft.Finish finish = null;
        boolean joint = id == JOINT || id == SHOW_JOINT;
        boolean projectJoint = id == SHOW_JOINT;
        boolean whole = false;
        boolean span = joint || id == SPAN || id == SHOW_SPAN;
        boolean showSpan = id == SHOW_SPAN;
        if (id == JOURNEY || span) {
            if (in.readableBytes() != (showSpan ? 27 : 26)) return null;
            if (showSpan) {
                sector = in.readByte();
                if (sector < -1 || sector >= CampusPlan.COUNT) return null;
            }
            destination = in.readUnsignedByte();
            if (span) {
                finish = PlatformDraft.Finish.byCode(destination >>> 4);
                destination &= 15;
                if (joint) {
                    whole = (destination & WHOLE) != 0;
                    destination &= ~WHOLE;
                }
                if (finish == null || destination > CampusJourney.GREENHOUSE) return null;
            }
            if ((destination & ~CampusJourney.FLOOR) > CampusJourney.GREENHOUSE) return null;
            id = ASCENT;
        }
        boolean ascent = id == ASCENT;
        if (ascent) id = CHECK;
        boolean floor = id == FLOOR_A || id == FLOOR_B;
        boolean build = id == BUILD_A || id == BUILD_B;
        if (!floor && !build && id != CHECK && id != SHOW_A && id != SHOW_B
            || in.readableBytes() != 25 && in.readableBytes() != 27) return null;
        Request r = new Request(in, floor || id == CHECK ? -1 : build ? id - BUILD_A : id - SHOW_A);
        if (ascent) {
            // The short normally naming a machine names the adjacent floor. No source or detour.
            if (r.machine <= 0 || r.machine >= CampusFloors.LIMIT
                || r.flags > 3
                || r.source != -1
                || (showSpan || projectJoint) != (r.prior != 0)
                || span && r.flags > 1) return null;
            r.span = span;
            r.joint = joint;
            r.whole = whole;
            r.finish = finish;
            r.sector = sector;
            r.upper = r.machine;
            if (destination >= 0) {
                r.destination = destination & ~CampusJourney.FLOOR;
                r.footing = (destination & CampusJourney.FLOOR) != 0;
            }
        }
        if (floor || build) {
            if (r.flags < 16) return null;
            r.part = part;
            r.zone = zone;
            r.sector = sector;
            r.room = floor ? id - FLOOR_A : r.choice;
        }
        // Two source planes of at most 32 x 32 cells. Low bit exchanges the two incoming bends.
        if (in.readableBytes() != 0 || r.source < -1
            || r.source >= 4096
            || r.source >= 0 && (r.flags < 16 || (r.flags & 14) != 4)) return null;
        if (r.choice >= 0 && (r.prior == 0 || r.flags < 16)) return null;
        if (r.serial <= 0 || r.prior < 0
            || r.prior >= r.serial
            || r.revision <= 0
            || r.bay < 30
            || r.bay > 31
            || r.slot >= CampusRooms.CAPACITY
            || r.machine < -1
            || r.machine >= 1024
            || (r.flags & 15) > 11
            || r.flags >= 48
            || r.flags >= 16 && (r.flags & 15) < 4
            || r.choice < 0 && r.cable() && r.prior != 0
            || r.machine == -1 && r.flags >= 2) return null;
        return r;
    }

    @Override
    public void readOnServer(int id, PacketBuffer in) {
        if (display.source == null || pending.get() != null) return;
        Request request = decode(id, in);
        if (request != null) pending.compareAndSet(null, request);
    }

    private static int sample(EntityPlayerMP player, Pos pos) {
        return sample(player, pos, false);
    }

    private static int sample(EntityPlayerMP player, Pos pos, boolean fullFaces) {
        if (!player.getServerForPlayer()
            .getPlayerManager()
            .isPlayerWatchingChunk(player, pos.x >> 4, pos.z >> 4)) return Survey.Cell.UNKNOWN.ordinal();
        return Survey.sample(player, pos, fullFaces);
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
        boolean small = sites == null || check != null
            || r.resurvey != null
            || r.cable() && r.room < 0
            || r.pendingPower != null
            || r.pendingMe != null;
        if (!SurveyUI.INSTANCE.takeChecks(small ? 1 : 4)) return;
        next = now + 1;
        if (sites == null) {
            if ((r.choice >= 0 || r.span && r.prior > 0) && (!r.matches(reviewed) || reviewed.reservations == null
                || !reviewed.reservations.current(player.getEntityData()))) {
                finish(r, CampusPassage.RESCAN);
                return;
            }
            sites = platform.checkedSites(player);
            if (sites == null || !plan.current(player.getEntityData())) {
                finish(r, CampusPassage.RESCAN);
                return;
            }
            if (r.scanBend >= 0) return;
            check = new CampusSync.Check(display.page);
        }
        if (r.scanBend >= 0) {
            resurvey(player, plan, r);
            return;
        }
        if (check != null) {
            if (check.advance(pos -> sample(player, pos))) {
                if (check.stale) finish(r, CampusPassage.RESCAN);
                check = null;
            }
            return;
        }
        if (r.cable()) {
            if (!current(player, display, plan, sites, r)) {
                finish(r, CampusPassage.RESCAN);
                return;
            }
            CampusFeed feed = r.feed(plan, display.page, sites);
            CampusFeed.Bill[] bills = feed == null ? null : feed.verifyAll(pos -> sample(player, pos, true));
            if (r.room >= 0 && bills != null && bills[r.room].state == CampusFeed.State.CLEAR) {
                if (!r.review(feed, bills[r.room], sites, pos -> sample(player, pos))) return;
            }
            if (r.choice >= 0 && bills != null) r.trace = CampusTrace.of(feed, r.choice == 1);
            finish(r, CampusPassage.RESCAN, bills);
        } else {
            Result result = verify(player, display, plan, sites, r, r.span ? reviewed : blocked[r.flags & 1]);
            if (result != null) finish(r, result);
        }
    }

    static Result verify(EntityPlayerMP player, SurveyUI.Display display, CampusPlan plan, SiteReservations sites,
        Request r, Request previous) {
        r.journeys = null;
        r.spanBill = null;
        r.jointReport = null;
        Pos excluded = r.obstacle(previous);
        if (!current(player, display, plan, sites, r)) return CampusPassage.RESCAN;
        if (r.paving) return paving(player, display, plan, sites, r, previous);
        if (r.destination >= 0) {
            CampusJourney journey = CampusJourney
                .select(CampusPassage.street(plan, display.page, sites, r.bay, r.slot), r.upper, r.destination);
            if (r.span) {
                CampusSpan span = r.partner >= 0 && !r.joint ? CampusFork.design(journey, r.flags, r.finish, r.partner)
                    : CampusSpan.design(journey, r.flags, r.finish, r.street && !r.joint, r.tail);
                if (span == null) return CampusPassage.RESCAN;
                if (r.prior > 0 && (!r.matches(previous) || previous.reservations == null
                    || !previous.reservations.current(player.getEntityData()))) return CampusPassage.RESCAN;
                if (r.joint) {
                    CampusJoint joint = CampusJoint.design(span, r.whole, r.street, r.partner);
                    if (joint == null) return CampusPassage.RESCAN;
                    if (r.resume) {
                        CampusJointPin saved = CampusJointPin.read(plan, player.getEntityData());
                        if (saved == null || saved.index(joint) != r.point) return CampusPassage.RESCAN;
                    }
                    joint.report = joint.inspect(pos -> sample(player, pos));
                    if (joint.report == null || r.prior > 0 && !joint.report.same(previous.jointReport))
                        return CampusPassage.RESCAN;
                    if (r.point >= 0 && !r.resume) {
                        CampusJointPin pin = CampusJointPin.of(joint, r.point);
                        if (pin == null || !pin.remember(plan, player.getEntityData())) return CampusPassage.RESCAN;
                    }
                    r.jointReport = joint.report;
                } else {
                    span.branch = r.branch;
                    span.bill = span.inspect(pos -> sample(player, pos));
                    if (r.prior == 0 || span.approved(previous.spanBill, r.sector)) r.spanBill = span.bill;
                }
            } else if (journey != null) {
                journey.floor = r.footing;
                r.journeys = journey.inspect(r.flags, pos -> sample(player, pos));
            }
            return CampusPassage.RESCAN;
        }
        if (r.upper != 0) {
            CampusService rise = CampusAscent
                .select(plan, display.page, sites, r.bay, r.slot, r.upper, (r.flags & 1) == 0 ? Entry.D6 : Entry.F6);
            if (rise == null) return CampusPassage.RESCAN;
            rise.route.inspectDown = (r.flags & 2) != 0;
            return CampusPassage.inspect(rise, pos -> sample(player, pos));
        }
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

    // Returning null keeps this request pending for another granted tick. verify() checks
    // the session, plan and reservations on every visit, including the two repeat pages.
    private static Result paving(EntityPlayerMP player, SurveyUI.Display display, CampusPlan plan,
        SiteReservations sites, Request r, Request previous) {
        if (r.prior > 0 && (!r.matches(previous) || previous.reservations == null
            || !previous.reservations.current(player.getEntityData()))) return CampusPassage.RESCAN;
        if (r.pendingMe != null) {
            r.reviewMe(previous, pos -> sample(player, pos, true));
            return CampusPassage.RESCAN;
        }
        if (r.pendingPower != null) {
            r.reviewPower(r.pendingPower, previous, pos -> sample(player, pos, true));
            r.pendingPower = null;
            return r.pendingMe == null ? CampusPassage.RESCAN : null;
        }
        if (r.pavingScan == null) {
            CampusJourney j = CampusJourney
                .select(CampusPassage.street(plan, display.page, sites, r.bay, r.slot), r.upper, r.destination);
            CampusSpan span = r.layer > 0 ? CampusRim.design(j, r.flags, r.finish, r.partner, r.branch, r.layer, r.mask)
                : CampusPaving.design(j, r.flags, r.finish, r.partner);
            if (span == null) return CampusPassage.RESCAN;
            span.branch = r.branch;
            r.pavingScan = new CampusPaving.Scan(span);
        }
        CampusSpan span = r.pavingScan.span;
        // The linked stair and gallery consume their own grant after both
        // passes of the lower bill. Reuse neither a client price nor an old scan.
        if (r.joint && span.bill != null) {
            r.pavingScan = null;
            CampusJoint joint = CampusJoint.link(span);
            if (joint == null) return CampusPassage.RESCAN;
            joint.returnPad = r.wallPoint;
            if (r.resume) {
                CampusJointPin saved = CampusJointPin.readLink(plan, player.getEntityData());
                if (saved == null || saved.index(joint) != r.point || saved.wall.pavingIndex(span) != r.wallPoint)
                    return CampusPassage.RESCAN;
            }
            if (span.bill.state != State.CLEAR) {
                if (r.prior == 0 && span.bill.state == State.BLOCKED) r.spanBill = span.bill;
                return CampusPassage.RESCAN;
            }
            joint.report = joint.inspect(pos -> sample(player, pos));
            if (r.power != null) {
                if (joint.report == null || joint.report.remaining() < 0) return CampusPassage.RESCAN;
                r.pendingPower = joint;
                return null;
            }
            if (joint.report == null || r.prior > 0 && !joint.report.same(previous.jointReport))
                return CampusPassage.RESCAN;
            if (r.point >= 0 && !r.resume) {
                CampusJointPin pin = CampusJointPin.of(joint, r.point);
                if (pin == null || !pin.remember(plan, player.getEntityData())) return CampusPassage.RESCAN;
            }
            r.jointReport = joint.report;
            return CampusPassage.RESCAN;
        }
        span.bill = r.pavingScan.advance(pos -> sample(player, pos));
        if (span.bill == null
            || r.joint && (span.bill.state == State.CLEAR || r.prior == 0 && span.bill.state == State.BLOCKED))
            return null;
        r.pavingScan = null;
        if (r.joint) {
            // A matching projection or pin can hit a new obstruction. Return only
            // its address on this authorized tick. Unknowns never identify a cell.
            if (r.prior > 0 && span.bill.state == State.BLOCKED) r.spanBill = span.bill;
            return CampusPassage.RESCAN;
        }
        if (r.prior > 0 && !span.approved(previous.spanBill, r.sector)) return CampusPassage.RESCAN;
        if (r.point >= 0) {
            CampusJointPin pin = CampusJointPin.floor(span, r.point);
            if (pin == null || !span.includes(r.point, r.sector) || !pin.remember(plan, player.getEntityData()))
                return CampusPassage.RESCAN;
        }
        r.spanBill = span.bill;
        return CampusPassage.RESCAN;
    }

    // One geometry grant followed by ordinary 256-cell grants. The stale page supplies
    // only the identity of the requested route, never a price or evidence of free space.
    private void resurvey(EntityPlayerMP player, CampusPlan plan, Request r) {
        if (!current(player, display, plan, sites, r)) {
            finish(r, CampusPassage.RESCAN);
            return;
        }
        if (r.resurvey == null) {
            reviewed = null;
            r.cursor = r.returnTarget(plan, display.page, sites);
            r.resurvey = Survey.begin(display.source.first, display.source.last);
            if (r.cursor == null || r.resurvey == null || !r.resurvey.sameBounds(display.page))
                finish(r, CampusPassage.RESCAN);
            return;
        }
        Survey page = r.resurvey.sample(pos -> sample(player, pos), 256);
        if (page == null) return;
        SurveyUI.INSTANCE.afterChecks(() -> {
            if (player.playerNetServerHandler == null || !player.playerNetServerHandler.netManager.isChannelOpen()
                || !isValid()
                || player.openContainer != getSyncManager().getContainer()
                || pending.get() != r) return;
            if (campus.deckPlan(r.ticket) != plan || !current(player, display, plan, sites, r)) {
                finish(r, CampusPassage.RESCAN);
                return;
            }
            pending.set(null);
            sites = null;
            GuiManager.open(
                SurveyUI.INSTANCE,
                new SurveyUI.Display(player, page, display.source, r.cursor.encode(), r.sector < 0),
                player);
        });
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
        Request previous = reviewed;
        reviewed = null;
        if (request.choice < 0 && request.flags >= 16 && bills != null) {
            request.quotes = bills;
            request.reservations = sites;
            reviewed = request;
        }
        if (request.savedPower != null && !request.savedPower.remember(
            campus.deckPlan(request.ticket),
            display.getPlayer()
                .getEntityData())) {
            request.savedPower = null;
            request.jointReport = null;
            request.quotes = null;
        }
        if (request.savedMe != null && !request.savedMe.remember(
            campus.deckPlan(request.ticket),
            display.getPlayer()
                .getEntityData())) {
            request.savedMe = null;
            request.jointReport = null;
            request.quotes = null;
        }
        if (request.span
            && (request.prior == 0 || request.point >= 0 || request.savedPower != null || request.savedMe != null)
            && (request.jointReport != null || request.spanBill != null && request.spanBill.state == State.CLEAR)) {
            request.reservations = sites;
            reviewed = request;
        }
        sites = null;
        if (request.glass != null && request.spanBill == null) {
            pending.set(null);
            boolean save = request.powerSector >= 0;
            boolean show = request.meChoice >= 0 && !save;
            syncToClient(save ? ME_SAVED : show ? ME_GUIDE : ME_REPLY, out -> {
                out.writeInt(request.serial);
                if (show) {
                    request.writeMeGuide(out);
                } else if (request.jointReport != null) {
                    if (request.savedMe != null) request.savedMe.write(out);
                    CampusPowerStage.writeBills(out, request.meBills);
                    CampusPowerStage.writeBills(out, request.quotes);
                    request.jointReport.write(out);
                }
            });
            return;
        }
        if (request.power != null && request.spanBill == null) {
            boolean show = request.powerChoice >= 0 && request.powerPhase == null;
            if (show && request.approvedPower != null) {
                CampusPlan plan = campus.deckPlan(request.ticket);
                if (plan == null || request.trace == null
                    || !request.trace.remember(
                        plan,
                        display.getPlayer()
                            .getEntityData()))
                    request.approvedPower = null;
            }
            pending.set(null);
            syncToClient(show ? POWER_GUIDE : request.powerPhase != null ? POWER_SAVED : POWER_REPLY, out -> {
                out.writeInt(request.serial);
                if (show) {
                    if (request.approvedPower != null) out.writeBytes(request.approvedPower);
                } else if (request.jointReport != null) {
                    if (request.savedPower != null) request.savedPower.write(out);
                    CampusPowerStage.writeBills(out, request.quotes);
                    request.jointReport.write(out);
                }
            });
            return;
        }
        if (request.span) {
            pending.set(null);
            int reply = !request.joint ? SPAN_REPLY : request.spanBill != null ? LOWER_STOP : JOINT_REPLY;
            syncToClient(reply, out -> {
                out.writeInt(request.serial);
                if (request.jointReport != null) request.jointReport.write(out);
                else if (request.spanBill != null) request.spanBill.write(out);
            });
            return;
        }
        if (request.destination >= 0) {
            pending.set(null);
            syncToClient(JOURNEY_REPLY, out -> {
                out.writeInt(request.serial);
                CampusJourney.write(out, request.journeys);
            });
            return;
        }
        if (request.choice >= 0) {
            byte[] pieces = request.project(previous, bills);
            if (pieces != null && request.trace != null) {
                CampusPlan plan = campus.deckPlan(request.ticket);
                if (plan != null) {
                    if (request.build != null) request.build.remember(
                        plan,
                        display.getPlayer()
                            .getEntityData());
                    else request.trace.remember(
                        plan,
                        display.getPlayer()
                            .getEntityData());
                }
            }
            pending.set(null);
            syncToClient(GUIDE, out -> {
                out.writeInt(request.serial);
                if (pieces != null) out.writeBytes(pieces);
            });
            return;
        }
        if (request.cable()) {
            pending.set(null);
            syncToClient(reply(request.room, request.part), out -> {
                out.writeInt(request.serial);
                if (bills == null) return;
                if (request.room >= 0) {
                    if (request.floor == null) return;
                    request.floor.write(out);
                }
                for (CampusFeed.Bill bill : bills) bill.write(out);
                if (request.flags >= 16) for (CampusFeed.Bill bill : bills) CampusRunSheet.write(out, bill);
            });
            return;
        }
        if (request.upper == 0 && request.prior == 0) {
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

    private static int reply(int room, int part) {
        return room < 0 ? CABLE : part == CampusFloorBill.FRONT ? FLOOR_REPLY : SECTION_REPLY;
    }

    boolean busy() {
        return waiting != null || quoting != null || following != null || measuring != null || checkingJoint != null;
    }

    boolean canProject(CampusFeed feed) {
        return !busy() && priced == feed
            && feed.projectable()
            && campus.ready()
            && feed.service.layout.plan == campus.plan();
    }

    boolean project(CampusFeed feed, boolean local, BooleanSupplier view) {
        return project(feed, local, Phase.ALL, view);
    }

    boolean project(CampusFeed feed, boolean local, Phase phase, BooleanSupplier view) {
        if (!canProject(feed) || !isValid() || !feed.valid() || local && feed.sectorNeed() <= 0) return false;
        room = -1;
        building = null;
        sector = local ? feed.sector() : -1;
        if (phase != Phase.ALL && (!local || feed.sheet().sectors[sector].needed[phase.ordinal()] == 0)) return false;
        startPhase = phase;
        projecting = feed.focusEast ? 1 : 0;
        currentView = view;
        submit(feed, serial);
        return true;
    }

    boolean quoteFloor(CampusFeed feed, int selectedPart) {
        if (!CampusFloorBill.validPart(selectedPart)) return false;
        if (!isValid() || busy()
            || priced != feed
            || feed.sheet() == null
            || !feed.valid()
            || !campus.ready()
            || feed.service.layout.plan != campus.plan()) return false;
        part = selectedPart;
        room = feed.focusEast ? 1 : 0;
        building = null;
        resuming = false;
        resumeBuild = null;
        feed.floorBill = null;
        feed.bills = null;
        projecting = -1;
        submit(feed, 0);
        return true;
    }

    boolean canBuild(CampusFeed feed) {
        CampusFloorBill floor = feed.floorBill();
        return isValid() && !busy()
            && priced == feed
            && feed.valid()
            && floor != null
            && floor.status == CampusFloorBill.Status.CLEAR
            && campus.ready()
            && campus.plan() == floor.plan;
    }

    boolean build(CampusFeed feed, int selected, int zone, int row, BooleanSupplier view) {
        if (!canBuild(feed) || selected < -1 || selected >= CampusPlan.COUNT) return false;
        CampusFloorBill floor = feed.floorBill();
        CampusFloorBill.Count count = floor.count(feed.sheet(), selected, zone);
        if (count == null || count.needed[CampusFloorBill.TOTAL] == count.needed[CampusFloorBill.RUN]) return false;
        CampusCourse guide = new CampusCourse(floor, selected, zone);
        if (row != -1 && !guide.startAt(row)) return false;
        room = projecting = feed.focusEast ? 1 : 0;
        part = floor.part;
        building = guide;
        startPhase = Phase.ALL;
        sector = selected;
        currentView = view;
        submit(feed, serial);
        return true;
    }

    boolean quote(CampusFeed feed) {
        return quote(feed, false, null);
    }

    boolean quote(CampusFeed feed, boolean resume, CampusBuild build) {
        CampusService service = feed.service;
        if (!isValid() || busy()
            || !campus.ready()
            || service.layout.plan != campus.plan()
            || !feed.valid()
            || feed.exhausted()) return false;
        resuming = resume;
        resumeBuild = build;
        room = build == null ? -1 : feed.focusEast ? 1 : 0;
        part = build == null ? CampusFloorBill.FRONT : build.part;
        building = null;
        feed.floorBill = null;
        feed.bills = null;
        projecting = -1;
        submit(feed, 0);
        return true;
    }

    private void submit(CampusFeed feed, int prior) {
        CampusService service = feed.service;
        priced = null;
        quoting = feed;
        int flags = feed.material.flag + (feed.zFirst ? 1 : 0);
        if (feed.shaft != null) flags |= feed.shaft.east ? 32 : 16;
        int source = feed.supply == null ? -1 : 2 * feed.sourceIndex + (feed.swap ? 1 : 0);
        send(service, ++serial, flags, prior, feed.port < 0 ? service.selected : feed.port, source);
    }

    boolean request(CampusService service, Route route) {
        if (!isValid() || busy()
            || !campus.ready()
            || service.layout.plan != campus.plan()
            || !CampusPassage.anchored(service, route)) return false;
        priced = null;
        route.inspection = null;
        route.noDetour = false;
        int id = ++serial;
        route.inspectionId = id;
        room = -1;
        waiting = route;
        if (service.climbing()) {
            int flags = (route.entry == Entry.F6 ? 1 : 0) | (route.inspectDown ? 2 : 0);
            send(service, id, flags, 0, service.level, -1);
            return true;
        }
        send(
            service,
            id,
            (route.entry == Entry.F6 ? 1 : 0) | (service.outlet ? 2 : 0),
            route.direct == null ? 0 : route.direct.inspectionId,
            service.target() == null ? -1 : service.selected,
            -1);
        return true;
    }

    boolean canLocate(CampusJoint joint) {
        return !busy() && joint != null
            && checkedJoint == joint
            && checkedPower == null
            && measuredId == serial
            && campus.ready()
            && campus.plan() == joint.span.journey.street.layout.plan
            && joint.report != null
            && !joint.report.actions()
                .isEmpty();
    }

    CampusJointPin lastJoint() {
        return campus.lastJoint;
    }

    CampusJointPin lastLink() {
        return campus.lastLink;
    }

    CampusTrace lastRoute() {
        return campus.lastRoute;
    }

    boolean canPower(CampusJoint joint, CampusFeed run) {
        return inspectedPower(joint, run) && run.projectable();
    }

    boolean inspectedPower(CampusJoint joint, CampusFeed run) {
        return reviewedPower(joint, run) && run.sheet() != null;
    }

    boolean reviewedPower(CampusJoint joint, CampusFeed run) {
        return !busy() && checkedJoint == joint
            && checkedMe == null
            && checkedPower == run
            && measuredId == serial
            && joint != null
            && joint.report != null
            && run != null
            && run.bills != null
            && campus.ready()
            && run.service.layout.plan == campus.plan();
    }

    int wiringRevision() {
        return serial;
    }

    Refusal refusedGuide(CampusFeed line) {
        return line != null && line == refusedMe
            && refusalSerial == serial
            && !busy()
            && campus.ready()
            && campus.plan() == line.service.layout.plan ? refusal : null;
    }

    boolean canMe(CampusJoint joint, CampusFeed mv, CampusFeed line) {
        return inspectedMe(joint, mv, line) && line.projectable();
    }

    // A completely installed branch can still be inspected. It must not enable a guide.
    boolean inspectedMe(CampusJoint joint, CampusFeed mv, CampusFeed line) {
        return reviewedMe(joint, mv, line) && line.sheet() != null;
    }

    // A failed branch may supply a visible obstruction, never a material or projection grant.
    boolean reviewedMe(CampusJoint joint, CampusFeed mv, CampusFeed line) {
        return !busy() && joint != null
            && line != null
            && mv != null
            && checkedMe == line
            && checkedJoint == joint
            && checkedPower == mv
            && measuredId == serial
            && joint.report != null
            && mv.sheet() != null
            && line.bills != null
            && campus.ready()
            && campus.plan() == line.service.layout.plan;
    }

    CampusMePin glassFor(CampusPowerPin saved) {
        return campus.cursor != null && saved == campus.cursor.address ? campus.cursor : campus.lastMe;
    }

    boolean allGlass(CampusMePin pin) {
        return pin == campus.cursor && campus.cursorAll;
    }

    CampusMePin lastMe() {
        return campus.lastMe;
    }

    boolean requestMe(CampusJoint joint, CampusFeed mv, CampusFeed line, int scope, BooleanSupplier view) {
        return requestMe(joint, mv, line, scope, false, view);
    }

    boolean requestMe(CampusJoint joint, CampusFeed mv, CampusFeed line, int scope, boolean save,
        BooleanSupplier view) {
        return requestMe(joint, mv, line, scope, save, view, false);
    }

    boolean resurveyMe(CampusJoint joint, CampusFeed mv, CampusFeed line, int scope) {
        return requestMe(joint, mv, line, scope, false, null, true);
    }

    private boolean requestMe(CampusJoint joint, CampusFeed mv, CampusFeed line, int scope, boolean save,
        BooleanSupplier view, boolean scan) {
        if (!CampusPowerStage.eligible(joint) || busy()
            || !isValid()
            || !campus.ready()
            || scan && joint.returnPad < 0
            || CampusPowerStage.of(mv) == null
            || line == null
            || !line.valid()
            || line.hallCable == null
            || line.service != joint.span.journey.street
            || mv.service.layout != line.service.layout
            || line.hallCable.mvEast != mv.focusEast
            || scope < -1
            || scope >= CampusPlan.COUNT
            || save && (view != null || scope < 0 || joint.returnPad < 0)
            || (save || view != null) && (!canMe(joint, mv, line) || scope >= 0 && !line.focusGap(scope, Phase.ALL)))
            return false;
        sector = scope;
        startPhase = Phase.ALL;
        savingPower = save;
        checkingPower = mv;
        scanningMe = scan;
        checkingMe = line;
        if (requestJoint(joint, -1, view, false)) return true;
        scanningMe = false;
        checkingMe = null;
        checkingPower = null;
        savingPower = false;
        return false;
    }

    CampusPowerPin lastPower() {
        return campus.lastPower;
    }

    boolean requestPower(CampusJoint joint, CampusFeed run, int scope, Phase phase, boolean save,
        BooleanSupplier view) {
        if (!CampusPowerStage.eligible(joint) || busy()
            || !isValid()
            || !campus.ready()
            || joint.span.journey.street.layout.plan != campus.plan()
            || CampusPowerStage.of(run) == null
            || run.service.layout != joint.span.journey.street.layout
            || phase == null
            || scope < -1
            || scope >= CampusPlan.COUNT
            || save && (view != null || scope < 0 || joint.returnPad < 0)) return false;
        if ((save || view != null)
            && (!canPower(joint, run) || (scope >= 0 || phase != Phase.ALL) && !run.focusGap(scope, phase)))
            return false;
        sector = scope;
        startPhase = phase;
        savingPower = save;
        checkingPower = run;
        checkedPower = null;
        if (requestJoint(joint, -1, view, false)) return true;
        checkingPower = null;
        savingPower = false;
        return false;
    }

    boolean resumeJoint(CampusJoint joint, CampusJointPin pin) {
        if (pin == null || pin != (joint.linked() ? campus.lastLink : campus.lastJoint)) return false;
        int index = pin.index(joint);
        return index >= 0 && requestJoint(joint, index, null, true);
    }

    @SideOnly(Side.CLIENT)
    boolean projectJoint(CampusJoint joint, int start, JointBatch batch, BooleanSupplier view) {
        if (view == null || start < 0 || batch != null && !batch.gaps.get(start)) return false;
        if (busy()) return false;
        jointBatch = batch;
        if (requestJoint(joint, start, view)) return true;
        jointBatch = null;
        return false;
    }

    boolean requestJoint(CampusJoint joint, int start, BooleanSupplier view) {
        return requestJoint(joint, start, view, false);
    }

    private boolean requestJoint(CampusJoint joint, int start, BooleanSupplier view, boolean resume) {
        if (joint == null || !isValid()
            || busy()
            || !campus.ready()
            || joint.span.journey.street.layout.plan != campus.plan()) return false;
        if (joint.linked() && start >= 0 && view == null && joint.returnPad < 0) return false;
        boolean reviewedPoint = !resume && (start >= 0 || view != null || savingPower);
        if (reviewedPoint && checkingPower == null
            && (!canLocate(joint) || start < 0
                || !joint.report.actions()
                    .get(start)))
            return false;
        int prior = reviewedPoint ? serial : 0;
        joint.lowerStop = null;
        if (prior == 0) joint.report = null;
        checkedJoint = null;
        checkedPower = null;
        checkedMe = null;
        refusedMe = null;
        measured = null;
        priced = null;
        startPad = start;
        currentView = view;
        room = -1;
        checkingJoint = joint;
        CampusSpan span = joint.span;
        send(
            span.journey.street,
            ++serial,
            span.side,
            prior,
            span.journey.level,
            -1,
            span.journey.destination | (span.finish.code << 4) | (joint.whole ? WHOLE : 0));
        return true;
    }

    boolean canGuide(CampusSpan span, int scope) {
        return !busy() && span != null
            && measured == span
            && measuredId == serial
            && campus.ready()
            && campus.plan() == span.journey.street.layout.plan
            && (span.paving == null || scope >= 0)
            && span.next(scope, -1) >= 0;
    }

    boolean requestSpan(CampusSpan span, int scope, int start, BooleanSupplier view) {
        boolean guide = view != null || start >= 0;
        if (start >= 0 && view == null && (span == null || span.paving == null)) return false;
        if (span == null || !isValid() || busy() || !campus.ready() || span.journey.street.layout.plan != campus.plan())
            return false;
        if (guide && (!canGuide(span, scope) || start < 0
            || start >= span.pads.size()
            || !span.includes(start, scope)
            || !span.bill.missing(start))) return false;
        int prior = guide ? serial : 0;
        if (!guide) span.bill = null;
        measured = null;
        priced = null;
        startPad = start;
        currentView = view;
        sector = guide ? scope : -1;
        room = -1;
        measuring = span;
        send(
            span.journey.street,
            ++serial,
            span.side,
            prior,
            span.journey.level,
            -1,
            span.journey.destination | (span.finish.code << 4));
        return true;
    }

    boolean request(CampusJourney journey, int priority, boolean reverse) {
        if (!isValid() || busy()
            || !campus.ready()
            || journey.street.layout.plan != campus.plan()
            || priority < 0
            || priority > 1
            || journey.paths[priority] == null
            || !journey.paths[priority].anchored()) return false;
        priced = null;
        journey.readings = null;
        journey.reverse = reverse;
        following = journey;
        room = -1;
        send(
            journey.street,
            ++serial,
            priority | (reverse ? 2 : 0),
            0,
            journey.level,
            -1,
            journey.destination | (journey.floor ? CampusJourney.FLOOR : 0));
        return true;
    }

    private void send(CampusService service, int id, int flags, int prior, int target, int source) {
        send(service, id, flags, prior, target, source, -1);
    }

    private void send(CampusService service, int id, int flags, int prior, int target, int source, int destination) {
        Part room = service.approach.room;
        int action = checkingJoint != null
            ? prior > 0 ? currentView == null ? PIN_JOINT : SHOW_JOINT : startPad >= 0 ? RESUME_JOINT : JOINT
            : measuring != null ? prior > 0 ? SHOW_SPAN : SPAN
                : destination >= 0 ? JOURNEY
                    : service.climbing() ? ASCENT : flags >= 16 && prior != 0 ? SHOW_A + projecting : CHECK;
        int section = this.room < 0 ? CampusFloorBill.FRONT : part;
        CampusCourse scope = this.room >= 0 && prior != 0 ? building : null;
        if (scope != null) action = SCOPED_A + this.room;
        else if (this.room >= 0) action = (section == CampusFloorBill.FRONT ? FLOOR_A : SECTION_A) + this.room;
        boolean showSpan = action == SHOW_SPAN;
        boolean paving = measuring != null && measuring.paving != null;
        boolean link = checkingJoint != null && checkingJoint.linked();
        CampusSpan ground = link ? checkingJoint.approach : measuring;
        int layer = ground != null && ground.rim != null ? ground.rim.layer : 0;
        int mask = layer == 0 ? 0 : ground.rim.group.mask;
        boolean grouped = Integer.bitCount(mask) > 1;
        int point = action == PIN_JOINT || action == RESUME_JOINT || paving && showSpan && currentView == null
            ? startPad
            : -1;
        if (measuring != null && measuring.tail) action = showSpan ? SHOW_TAIL : TAIL;
        if (measuring != null && measuring.lower) action = showSpan ? SHOW_STREET : STREET;
        int partner = checkingJoint != null ? checkingJoint.partner
            : measuring != null && measuring.pair != null ? measuring.pair.address() : -1;
        int group = ground == null ? 0 : ground.branch.ordinal();
        int wallPoint = link && point >= 0 ? checkingJoint.returnPad : -1;
        if (link) action = point >= 0 ? prior > 0 ? PIN_LINK : RESUME_LINK : prior > 0 ? SHOW_LINK : LINK;
        else if (checkingJoint != null && checkingJoint.through) {
            action = prior > 0 ? currentView == null ? PIN_THROUGH : SHOW_THROUGH
                : startPad >= 0 ? RESUME_THROUGH : THROUGH;
            if (partner >= 0) action += PAIR_ROUTE - THROUGH;
        } else if (grouped) action = point >= 0 ? PIN_HALLS : showSpan ? SHOW_HALLS : HALLS;
        else if (layer > 0) action = point >= 0 ? PIN_RIM : showSpan ? SHOW_RIM : RIM;
        else if (paving) action = point >= 0 ? PIN_PAVING : showSpan ? SHOW_PAVING : PAVING;
        else if (partner >= 0) action = showSpan ? SHOW_PAIR : PAIR;
        CampusPowerStage power = CampusPowerStage.of(checkingPower);
        if (power != null) action = prior == 0 ? POWER
            : savingPower ? checkingPower.focusEast ? PIN_POWER_B : PIN_POWER_A
                : checkingPower.focusEast ? SHOW_POWER_B : SHOW_POWER_A;
        if (checkingMe != null) action = scanningMe ? checkingMe.focusEast ? SCAN_ME_B : SCAN_ME_A
            : prior == 0 ? HALL_ME
                : savingPower ? checkingMe.focusEast ? PIN_ME_B : PIN_ME_A
                    : checkingMe.focusEast ? SHOW_ME_B : SHOW_ME_A;
        syncToServer(action, out -> {
            if (savingPower || scanningMe) {
                out.writeByte(sector);
                if (checkingMe == null) out.writeByte(startPhase.ordinal());
                out.writeShort(checkingJoint.returnPad);
            }
            if (checkingMe != null) checkingMe.hallCable.write(out);
            if (power != null) power.write(out);
            if (partner >= 0) {
                out.writeByte(partner);
                if (showSpan || layer > 0) out.writeByte(group);
                if (layer > 0) out.writeByte(layer);
                if (grouped) out.writeByte(mask);
            }
            if (point >= 0) out.writeShort(point);
            if (wallPoint >= 0) out.writeShort(wallPoint);
            if (showSpan) out.writeByte(sector);
            if (destination >= 0) out.writeByte(destination);
            if (scope != null) {
                CampusStorey.writePart(out, section);
                out.writeByte(scope.zone);
                out.writeByte(scope.sector);
            } else if (section != CampusFloorBill.FRONT) CampusStorey.writePart(out, section);
            out.writeLong(campus.ticket());
            out.writeInt(id);
            out.writeInt(service.layout.plan.revision);
            out.writeByte(room.bay.id);
            out.writeByte(room.slot);
            out.writeShort(target);
            out.writeByte(source < 0 ? flags : flags | 64);
            out.writeInt(prior);
            if (source >= 0) out.writeShort(source);
        });
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void readOnClient(int id, PacketBuffer in) {
        if (checkingPower != null) {
            CampusJoint joint = checkingJoint;
            CampusFeed run = checkingPower;
            CampusFeed line = checkingMe;
            BooleanSupplier view = currentView;
            int expected = serial;
            if (joint == null
                || id != LOWER_STOP && id != (line != null ? savingPower ? ME_SAVED : view == null ? ME_REPLY : ME_GUIDE
                    : savingPower ? POWER_SAVED : view == null ? POWER_REPLY : POWER_GUIDE)
                || in.readableBytes() < 4
                || in.readInt() != expected) return;
            if (id == LOWER_STOP) {
                joint.report = null;
                joint.readLowerStop(in);
            } else if (view == null) {
                CampusMePin glass = savingPower && line != null
                    ? CampusMePin.decode(campus.plan(), CampusJointPin.readWords(in, CampusMePin.WORDS))
                    : null;
                CampusPowerPin saved = savingPower && line == null
                    ? CampusPowerPin.decode(campus.plan(), CampusJointPin.readWords(in, CampusPowerPin.WORDS))
                    : null;
                joint.report = savingPower && saved == null && glass == null
                    || line != null && !CampusPowerStage.readPair(in, line) ? null
                        : CampusPowerStage.readBills(in, joint, run);
                if (joint.report != null) {
                    if (sector >= 0) (line == null ? run : line).focusGap(sector, startPhase);
                    if (glass != null) campus.lastMe = glass;
                    if (saved != null) campus.lastPower = saved;
                    checkedJoint = joint;
                    checkedPower = run;
                    checkedMe = line;
                    measuredId = expected;
                } else {
                    run.bills = null;
                    if (line != null) line.bills = null;
                }
            } else {
                int selected = sector;
                CampusFeed route = line == null ? run : line;
                CampusProjection guide = CampusProjection.read(route, route.focusEast, in, selected);
                if (guide == null && line != null) {
                    refusedMe = line;
                    refusalSerial = expected;
                    refusal = Refusal.read(in);
                }
                if (guide != null && (startPhase == Phase.ALL || guide.missing(startPhase) > 0))
                    ArchitectOverlay.showShaft(
                        display,
                        this,
                        guide,
                        route.step(),
                        startPhase,
                        null,
                        selected,
                        () -> expected == serial && view.getAsBoolean()
                            && campus.ready()
                            && campus.plan() == run.service.layout.plan);
                joint.report = null;
                run.bills = null;
            }
            if (line != null && view != null) line.bills = null;
            scanningMe = false;
            checkingMe = null;
            checkingPower = null;
            savingPower = false;
            currentView = null;
            checkingJoint = null;
            return;
        }
        if (id == JOINT_REPLY || id == LOWER_STOP) {
            CampusJoint joint = checkingJoint;
            if (joint == null || in.readableBytes() < 4 || in.readInt() != serial) return;
            CampusJoint.Report prior = joint.report;
            joint.report = id == LOWER_STOP ? null : joint.read(in);
            if (id == LOWER_STOP) joint.readLowerStop(in);
            BooleanSupplier visible = currentView;
            int expected = serial;
            if (visible == null && joint.report != null) {
                if (prior != null && startPad >= 0) {
                    CampusJointPin pin = joint.report.same(prior) ? CampusJointPin.of(joint, startPad) : null;
                    if (pin == null) joint.report = null;
                    else if (joint.linked()) campus.lastLink = pin;
                    else campus.lastJoint = pin;
                }
                if (joint.report != null) {
                    checkedJoint = joint;
                    measuredId = expected;
                }
            } else if (joint.report != null && joint.report.same(prior)) {
                ArchitectOverlay.showJoint(
                    display,
                    this,
                    new CampusJoint.Guide(joint),
                    jointBatch,
                    startPad,
                    () -> expected == serial && visible.getAsBoolean()
                        && campus.ready()
                        && campus.plan() == joint.span.journey.street.layout.plan);
            } else joint.report = null;
            currentView = null;
            jointBatch = null;
            checkingJoint = null;
            return;
        }
        if (id == SPAN_REPLY) {
            CampusSpan span = measuring;
            if (span == null || in.readableBytes() < 4 || in.readInt() != serial) return;
            CampusSpan.Bill prior = span.bill;
            span.bill = span.read(in);
            BooleanSupplier visible = currentView;
            int expected = serial;
            if (visible == null) {
                if (span.paving != null && startPad >= 0) {
                    CampusJointPin pin = span.bill.same(prior) ? CampusJointPin.floor(span, startPad) : null;
                    if (pin == null) span.bill = CampusSpan.RESCAN;
                    else campus.lastJoint = pin;
                }
                if (span.bill.state == State.CLEAR) {
                    measured = span;
                    measuredId = expected;
                }
            } else if (span.approved(prior, sector)) {
                CampusSpan.Guide guide = new CampusSpan.Guide(span, sector, startPad);
                ArchitectOverlay.showSpan(
                    display,
                    this,
                    guide,
                    () -> expected == serial && visible.getAsBoolean()
                        && campus.ready()
                        && campus.plan() == span.journey.street.layout.plan);
            } else span.bill = CampusSpan.RESCAN;
            currentView = null;
            measuring = null;
            return;
        }
        if (id == JOURNEY_REPLY) {
            CampusJourney journey = following;
            if (journey != null && in.readableBytes() >= 4 && in.readInt() == serial) {
                journey.receive(in);
                following = null;
            }
            return;
        }
        CampusFeed feed = quoting;
        int expectedId = projecting >= 0 ? GUIDE : reply(room, part);
        if (feed != null && id == expectedId && in.readableBytes() >= 4 && in.readInt() == serial) {
            if (projecting < 0) {
                if (room >= 0) feed.receiveFloor(in, room == 1, part, resumeBuild);
                else if (feed.shaft == null) feed.receive(in);
                else feed.receiveShaft(in, resuming);
                if (feed.shaft != null && feed.best() >= 0) priced = feed;
            } else {
                int expected = serial, choice = projecting;
                BooleanSupplier visible = currentView;
                int selectedSector = sector;
                CampusCourse accepted = building;
                CampusProjection guide = CampusProjection
                    .read(feed, choice == 1, in, accepted == null ? selectedSector : -1, accepted != null);
                if (guide != null && (startPhase == Phase.ALL || guide.missing(startPhase) > 0))
                    ArchitectOverlay.showShaft(
                        display,
                        this,
                        guide,
                        feed.step(),
                        startPhase,
                        accepted,
                        selectedSector,
                        () -> serial == expected && visible.getAsBoolean()
                            && feed.focusEast == (choice == 1)
                            && (accepted != null || selectedSector < 0 || feed.sector() == selectedSector)
                            && !feed.spareLane()
                            && campus.ready()
                            && campus.plan() == feed.service.layout.plan);
                feed.bills = new CampusFeed.Bill[] { CampusFeed.RESCAN, CampusFeed.RESCAN };
                feed.floorBill = null;
                building = null;
                currentView = null;
                projecting = -1;
            }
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
        if (state == State.CLEAR && step == (route.inspectDown ? 0 : route.path.size() - 1) && !in.isReadable())
            return new Result(state, step, null);
        if ((state != State.BLOCKED && state != State.GAP) || in.readableBytes() != 9) return CampusPassage.RESCAN;
        Pos point = new Pos(dimension, in.readInt(), in.readUnsignedByte(), in.readInt());
        return route.headroom(step, point) ? new Result(state, step, point) : CampusPassage.RESCAN;
    }
}
