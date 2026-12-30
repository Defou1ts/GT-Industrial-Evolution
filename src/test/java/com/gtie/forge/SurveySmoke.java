package com.gtie.forge;

import net.minecraft.init.Blocks;
import net.minecraft.network.PacketBuffer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.GuiData;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusDeck.Issue;
import com.gtie.forge.Survey.Cell;

import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import io.netty.buffer.Unpooled;

/** Sample an in-flight paid recipe without touching the host or loading the missing column. */
final class SurveySmoke {

    static void exercise(WorldServer world, ToolSmoke.Tester owner, BaseMetaTileEntity host) {
        Pos first = new Pos(owner.dimension, host.xCoord, host.yCoord, host.zCoord);
        Pos last = new Pos(owner.dimension, first.x + 2, first.y + 3, first.z);
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        int progress = machine.mProgresstime;
        long eu = host.getStoredEU();
        require(host.isActive() && progress > 0, "running host");
        Survey page = Survey.capture(last, first, pos -> Survey.inspect(owner, pos));
        require(page.at(0, 0, 0) == Cell.ACTIVE, "active machine " + page.at(0, 0, 0));
        ToolSmoke.Tester other = new ToolSmoke.Tester(world, "SurveyVisitor");
        require(Survey.inspect(other, first) == Cell.PRIVATE, "foreign machine");
        owner.capabilities.allowEdit = false;
        require(Survey.inspect(owner, first) == Cell.PRIVATE, "revoked edit");
        owner.capabilities.allowEdit = true;
        Pos missing = new Pos(owner.dimension, first.x + 4000000, first.y, first.z);
        require(
            !world.blockExists(missing.x, missing.y, missing.z) && Survey.inspect(owner, missing) == Cell.UNKNOWN
                && !world.blockExists(missing.x, missing.y, missing.z),
            "forced chunk");
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buffer);
            GuiData request = SurveyUI.INSTANCE.readGuiData(owner, buffer);
            require(!SurveyUI.INSTANCE.canInteractWith(owner, request) && buffer.readableBytes() == 31, "forged open");
            require(
                Survey.read(buffer)
                    .at(0, 0, 0) == Cell.ACTIVE,
                "wire");
        } finally {
            buffer.release();
        }
        SurveyUI.Selection source = new SurveyUI.Selection(owner);
        source.first = first;
        source.last = last;
        SurveyUI.Display display = new SurveyUI.Display(owner, page, source);
        PlatformDraft deck = PlatformDraft.local(page, 1, 0, 0, 1, 1);
        require(PlatformSync.save(owner, display, deck, PlatformDraft.EMPTY), "active save");
        require(
            PlatformSync.project(owner, display, deck) && PlatformSync.fresh(owner, display, deck, true),
            "active project");
        require(
            PlatformBook.read(owner.getEntityData())
                .store(owner.getEntityData(), 0, "Bay A", deck),
            "named save");
        require(!PlatformSync.project(other, display, deck), "visitor");
        require(!PlatformSync.project(owner, display, PlatformDraft.local(page, 0, 0, 0, 1, 1)), "unsaved");
        Survey stale = Survey.capture(first, last, p -> Cell.BLOCK);
        require(!PlatformSync.project(owner, new SurveyUI.Display(owner, stale, source), deck), "changed");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.project(owner, display, deck), "revoked projection");
        owner.capabilities.allowEdit = true;
        PlatformDraft protectedLine = PlatformDraft.local(page, 0, 0, 0, 2, 1);
        SiteReservations before = SiteReservations.read(owner.getEntityData());
        require(!PlatformSync.changeSite(other, display, before, protectedLine, false), "foreign reserve");
        require(
            !PlatformSync.changeSite(owner, new SurveyUI.Display(owner, stale, source), before, protectedLine, false),
            "stale reserve");
        require(
            PlatformSync.changeSite(owner, display, before, protectedLine, false),
            "reserve operating line and aisle");
        SiteReservations locked = SiteReservations.read(owner.getEntityData());
        require(
            !PlatformSync.project(owner, display, deck) && !PlatformSync.save(owner, display, deck, deck)
                && !PlatformSync.fresh(owner, display, deck, true),
            "stored plan blocked");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.changeSite(owner, display, locked, protectedLine, true), "revoked release");
        owner.capabilities.allowEdit = true;
        require(!PlatformSync.changeSite(owner, display, before, protectedLine, true), "stale release");
        require(
            PlatformSync.changeSite(owner, display, locked, protectedLine, true)
                && PlatformSync.project(owner, display, deck),
            "explicit release");
        require(
            Survey.surface(net.minecraft.init.Blocks.stonebrick, 0) == Cell.BRICK
                && Survey.surface(net.minecraft.init.Blocks.stonebrick, 1) == Cell.BLOCK
                && Survey.surface(net.minecraft.init.Blocks.quartz_block, 0) == Cell.QUARTZ
                && Survey.surface(net.minecraft.init.Blocks.quartz_block, 2) == Cell.BLOCK,
            "plain finishes only");
        System.out.println(
            "GTIE PASS: AR-06 line reservation blocks projection, save and grade until release, AR-14 exact finishes");
        System.out.println("GTIE PASS: AR-09 active assembler, named save, project, stale, unsaved, foreign, revoked");
        Pos outer = new Pos(owner.dimension, first.x - 2, first.y, first.z - 1);
        Pos opposite = new Pos(owner.dimension, first.x + 2, first.y + 3, first.z + 2);
        Survey around = Survey.capture(outer, opposite, pos -> Survey.inspect(owner, pos));
        PlatformDraft bay = PlatformDraft.local(around, 1, 0, 1, 3, 2)
            .withStyle(1);
        require(
            around.at(2, 0, 1) == Cell.ACTIVE && !new WorkshopBay.Bill(around, bay, null).clear(),
            "no casing substitution");
        require(
            !PlatformSync.save(owner, new SurveyUI.Display(owner, around, source), bay, deck)
                && deck.same(PlatformDraft.read(owner.getEntityData())),
            "protect assembler");
        require(
            Survey.surface(net.minecraft.init.Blocks.glass, 0) == Cell.GLASS
                && Survey.surface(net.minecraft.init.Blocks.stained_glass, 3) == Cell.BLUE_GLASS
                && Survey.surface(net.minecraft.init.Blocks.stained_glass, 9) == Cell.BLOCK
                && Survey.surface(net.minecraft.init.Blocks.glowstone, 0) == Cell.GLOW
                && Survey.surface(net.minecraft.init.Blocks.stained_hardened_clay, 9) == Cell.CYAN
                && Survey.surface(net.minecraft.init.Blocks.stained_hardened_clay, 4) == Cell.YELLOW,
            "bay materials");
        Pos south = new Pos(owner.dimension, first.x - 2, first.y - 1, first.z);
        Pos far = new Pos(owner.dimension, first.x + 2, first.y + 2, first.z + 5);
        Survey service = Survey.begin(south, far)
            .sample(pos -> Survey.sample(owner, pos), 256);
        int state = service.code(2, 1, 0);
        require(
            MachineFaces.present(state) && MachineFaces.main(state) == ForgeDirection.SOUTH
                && MachineFaces.output(state) == ForgeDirection.WEST,
            "panel and output");
        require(Survey.sample(other, first) == Cell.PRIVATE.ordinal(), "foreign faces");
        SurveyUI.Selection scope = new SurveyUI.Selection(owner);
        scope.first = far;
        scope.last = south;
        SurveyUI.Display shown = new SurveyUI.Display(owner, service, scope);
        PlatformDraft facade = PlatformDraft.local(service, 1, 0, 2, 3, 2)
            .withStyle(1);
        WorkshopBay.Bill rejected = new WorkshopBay.Bill(service, facade, null);
        require(
            first.equals(rejected.conflict) && !rejected.outlet
                && rejected.ports == 1
                && rejected.blocked + rejected.aisle + rejected.edge + rejected.unknown == 0,
            "single panel conflict");
        require(
            !PlatformSync.save(owner, shown, facade, deck) && deck.same(PlatformDraft.read(owner.getEntityData())),
            "preserve deck at service face");
        require(
            PlatformSync.fresh(owner, shown, facade.withStyle(9), false) && PlatformSync.fresh(
                owner,
                shown,
                PlatformDraft.local(service, 1, 0, 3, 3, 2)
                    .withStyle(1),
                false),
            "open aisle or move bay");
        System.out.println("GTIE PASS: AR-15 real panel conflict, foreign faces private, flip or move clear");
        SurveyUI.Selection extension = new SurveyUI.Selection(owner);
        extension.first = new Pos(owner.dimension, first.x - 3, first.y + 4, first.z + 4);
        extension.last = new Pos(owner.dimension, first.x + 4, first.y + 1, first.z + 1);
        Survey site = Survey.begin(extension.first, extension.last)
            .sample(pos -> Survey.sample(owner, pos), 128);
        SurveyUI.Display shop = new SurveyUI.Display(owner, site, extension);
        PlatformDraft pair = PlatformDraft.local(site, 1, 0, 1, 6, 2)
            .withStyle(1);
        WorkshopBay.Bill stages = new WorkshopBay.Bill(site, pair, null);
        require(stages.nextStage() == 0 && stages.stages.missing[0] == 18 && stages.add == 36, "extension bill");
        require(
            PlatformSync.save(owner, shop, pair, deck) && PlatformSync.project(owner, shop, pair),
            "saved extension");
        require(!PlatformSync.project(other, shop, pair), "private extension");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.project(owner, shop, pair), "revoked extension");
        owner.capabilities.allowEdit = true;
        require(PlatformSync.save(owner, display, deck, pair), "restore original draft");
        System.out.println("GTIE PASS: AR-13 saved two bays, first 18 of 36, visitor and revoked denied");
        GallerySmoke.exercise(world, owner, other, host, deck);
        require(
            Survey.surface(net.minecraft.init.Blocks.leaves, 4) == Cell.HEDGE
                && Survey.surface(net.minecraft.init.Blocks.leaves, 12) == Cell.HEDGE
                && Survey.surface(net.minecraft.init.Blocks.leaves, 0) == Cell.BLOCK
                && Survey.surface(net.minecraft.init.Blocks.leaves, 5) == Cell.BLOCK,
            "permanent oak only");
        System.out.println("GTIE PASS: AR-17 persistent oak, no natural foliage credit");
        atrium(world, first, other);
        stair(world, first, other);
        facade(world, first, other);
        require(host.isActive() && eu == host.getStoredEU() && machine.mProgresstime == progress, "machine changed");
        System.out
            .println("GTIE PASS: AR-14/15 exact bay materials, active assembler collision preserves deck and progress");
        System.out.println(
            "GTIE PASS: A1 active assembler, owner, revoked, unloaded, forged open, unchanged EU and progress");
    }

    static void platform(BaseMetaTileEntity host) {
        WorldServer world = (WorldServer) host.getWorldObj();
        ToolSmoke.Tester owner = new ToolSmoke.Tester(
            world,
            new com.mojang.authlib.GameProfile(host.getOwnerUuid(), "Survey"));
        owner.setPosition(host.xCoord + .5, host.yCoord + 1, host.zCoord + .5);
        SurveyUI.Selection selection = new SurveyUI.Selection(owner);
        selection.first = new Pos(owner.dimension, host.xCoord, host.yCoord, host.zCoord);
        selection.last = new Pos(owner.dimension, host.xCoord + 1, host.yCoord + 2, host.zCoord);
        Survey page = Survey.capture(selection.first, selection.last, pos -> Survey.inspect(owner, pos));
        require(page != null, "cold survey");
        SurveyUI.Display display = new SurveyUI.Display(owner, page, selection);
        PlatformDraft draft = PlatformDraft.local(page, 0, 0, 0, 2, 1);
        require(
            !PlatformSync.save(new ToolSmoke.Tester(world, "Other"), display, draft, PlatformDraft.EMPTY),
            "another player");
        owner.capabilities.allowEdit = false;
        require(!PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "revoked save");
        owner.capabilities.allowEdit = true;
        Survey changed = Survey.capture(selection.first, selection.last, p -> Cell.AIR);
        require(
            !PlatformSync.save(owner, new SurveyUI.Display(owner, changed, selection), draft, PlatformDraft.EMPTY),
            "changed floor");
        require(PlatformDraft.read(owner.getEntityData()) == PlatformDraft.EMPTY, "unexpected draft");
        require(PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "save");
        require(!PlatformSync.save(owner, display, draft, PlatformDraft.EMPTY), "stale save");
        require(PlatformSync.project(owner, display, draft), "verified saved projection");
        require(!PlatformSync.project(owner, display, PlatformDraft.local(page, 0, 0, 0, 1, 1)), "unsaved projection");
        require(
            !PlatformSync.project(owner, new SurveyUI.Display(owner, changed, selection), draft),
            "stale projection");
        require(!PlatformSync.project(new ToolSmoke.Tester(world, "Other"), display, draft), "foreign projection");
        owner.capabilities.allowEdit = false;
        require(
            !PlatformSync.project(owner, display, draft) && !PlatformSync.fresh(owner, display, draft, true),
            "revoked access");
        owner.capabilities.allowEdit = true;
        System.out.println("GTIE PASS: AR-09 saved projection only, stale, foreign and revoked refused");
        require(
            PlatformDraft.read(owner.getEntityData())
                .fits(page) && host.getStoredEU() == 8176
                && !host.isAllowedToWork(),
            "reopen");
        System.out.println("GTIE PASS: A2 personal draft, revoked, stale, changed floor, cold MK I unchanged");
    }

    // Disposable fixture in the already loaded assembler chunk. Only the fixture supplies or changes blocks.
    private static void atrium(WorldServer world, Pos host, ToolSmoke.Tester visitor) {
        ToolSmoke.Tester player = new ToolSmoke.Tester(world, "Deck");
        int x = (host.x & ~15) + 6, z = (host.z & ~15) + 5, y = 100;
        player.setPosition(x + .5, y, z + .5);
        for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
            require(
                world.blockExists(x + i, y, z + j) && world.isAirBlock(x + i, y - 1, z + j)
                    && world.setBlock(x + i, y - 1, z + j, Blocks.stone),
                "support fixture");
        }
        require(world.isAirBlock(x, y, z) && world.setBlock(x, y, z, Blocks.cobblestone), "installed fixture");
        SurveyUI.Selection source = new SurveyUI.Selection(player);
        source.first = new Pos(host.dimension, x - 1, y - 1, z - 1);
        source.last = new Pos(host.dimension, x + 4, y + 2, z + 2);
        Survey page = Survey.begin(source.first, source.last)
            .sample(p -> Survey.sample(player, p), 96);
        SurveyUI.Display display = new SurveyUI.Display(player, page, source);
        CampusPlan initial = CampusPlan.start(new Pos(host.dimension, x, y, z - 16));
        CampusPlan plan = initial.attach(page, "Mill", CampusFloors.EMPTY.edit(0, "Shop", y, 4));
        require(initial.store(player.getEntityData(), plan), "store floor");
        CampusDeck section = CampusDeck.fit(plan, page, 0, null, PlatformDraft.Finish.COBBLE);
        SiteReservations sites = SiteReservations.EMPTY;
        CampusDeck.Result bill = CampusDeckSync.verify(player, display, plan, sites, section);
        require(bill.issue == Issue.CLEAR && bill.installed == 1 && section.length == 4, "deck quote");
        require(CampusDeckSync.verify(visitor, display, plan, sites, section).issue == Issue.RESCAN, "visitor");
        player.capabilities.allowEdit = false;
        require(CampusDeckSync.verify(player, display, plan, sites, section).issue == Issue.RESCAN, "rights");
        player.capabilities.allowEdit = true;
        PlatformDraft strip = section.draft(plan, page);
        require(sites.update(player.getEntityData(), strip, false), "new reservation");
        SiteReservations reserved = SiteReservations.read(player.getEntityData());
        require(
            CampusDeckSync.verify(player, display, plan, sites, section).issue == Issue.RESCAN
                && CampusDeckSync.verify(player, display, plan, reserved, section).issue == Issue.LOCK,
            "lock");
        require(reserved.update(player.getEntityData(), strip, true), "release test reservation");
        require(
            world.isAirBlock(x + 3, y + 2, z + 1) && world.setBlock(x + 3, y + 2, z + 1, Blocks.glass),
            "new obstruction fixture");
        require(CampusDeckSync.verify(player, display, plan, sites, section).issue == Issue.RESCAN, "stale deck");
        Survey fresh = Survey.begin(source.first, source.last)
            .sample(p -> Survey.sample(player, p), 96);
        SurveyUI.Display reopened = new SurveyUI.Display(player, fresh, source);
        require(CampusDeckSync.verify(player, reopened, plan, sites, section).issue == Issue.HEIGHT, "low deck");
        require(
            plan.store(player.getEntityData(), plan.attach(fresh, plan.name))
                && CampusDeckSync.verify(player, reopened, plan, sites, section).issue == Issue.RESCAN,
            "revision");
        require(
            world.getBlock(x, y, z) == Blocks.cobblestone && world.getBlock(x + 3, y + 2, z + 1) == Blocks.glass
                && world.isAirBlock(x + 3, y, z + 1),
            "manual build only");
        System.out.println("GTIE PASS: AX-09 atrium 1/8, visitor, rights, reservation, changed clearance, revision");
    }

    private static void facade(WorldServer world, Pos host, ToolSmoke.Tester visitor) {
        ToolSmoke.Tester player = new ToolSmoke.Tester(world, "Front");
        // The full footprint can include the spawn controller and cable at Y=128..129.
        int x = (host.x & ~15) + 3, z = (host.z & ~15) - 4, y = 88;
        player.setPosition(x + 1.5, y + 1, z + 16.5);
        SurveyUI.Selection source = new SurveyUI.Selection(player);
        source.first = new Pos(host.dimension, x - 1, y, z - 1);
        source.last = new Pos(host.dimension, x + 1, y + 3, z + 18);
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 18; j++) require(
            world.blockExists(x + i, y, z + j) && world.isAirBlock(x + i, y, z + j)
                && world.setBlock(x + i, y, z + j, Blocks.stone),
            "wall base");
        require(world.isAirBlock(x, y + 1, z) && world.setBlock(x, y + 1, z, Blocks.stonebrick), "existing post");
        Survey page = Survey.begin(source.first, source.last)
            .sample(pos -> Survey.sample(player, pos), 240);
        SurveyUI.Display display = new SurveyUI.Display(player, page, source);
        CampusPlan initial = CampusPlan.start(new Pos(host.dimension, x - 3, y, z - 60));
        CampusFloors levels = CampusFloors.EMPTY.edit(0, "Shop", y, 4)
            .edit(1, "Gallery", y + 4, 4);
        CampusRooms.Bay bay = CampusRooms.layout(levels, 30)
            .window(0, 1).bay.edit(0, CampusRooms.Action.PIN).bay;
        if (!bay.room(0)
            .alongX()) bay = bay.edit(0, CampusRooms.Action.REROUTE).bay;
        CampusAvenue road = new CampusAvenue(new CampusLayout(initial, levels, page, SiteReservations.EMPTY));
        require(road.choose(31), "east wing");
        levels = levels.patch(31, road.faceBoth().bay);
        CampusPlan plan = initial.attach(page, "Mill", levels.patch(30, bay));
        require(initial.store(player.getEntityData(), plan), "save facade");
        CampusFacade.Choice choice = new CampusFacade.Choice(30, 0, 0, PlatformDraft.Finish.BRICK);
        CampusDeckSync.Request request = new CampusDeckSync.Request(7, 2, null, null, choice, true);
        CampusFacade wall = CampusFacade.select(plan, page, choice);
        SiteReservations sites = SiteReservations.EMPTY;
        require(
            wall.x == x && wall.z == z
                && wall.door == 9
                && wall.points.size() == 50
                && wall.inspect(wall::snapshot, false).done == 1
                && CampusDeckSync.verifyWall(player, display, plan, sites, request) == Issue.CLEAR,
            "wall quote");
        require(CampusDeckSync.verifyWall(visitor, display, plan, sites, request) == Issue.RESCAN, "wall visitor");
        player.capabilities.allowEdit = false;
        require(CampusDeckSync.verifyWall(player, display, plan, sites, request) == Issue.RESCAN, "wall rights");
        player.capabilities.allowEdit = true;
        for (int i = -18; i < -1; i++) for (int j = -1; j <= 18; j++) require(
            world.blockExists(x + i, y, z + j) && world.isAirBlock(x + i, y, z + j)
                && world.setBlock(x + i, y, z + j, Blocks.stone),
            "room base");
        SurveyUI.Selection area = new SurveyUI.Selection(player);
        area.first = new Pos(host.dimension, x - 18, y, z - 1);
        area.last = source.last;
        Survey full = Survey.begin(area.first, area.last)
            .sample(pos -> Survey.sample(player, pos), 1600);
        SurveyUI.Display interior = new SurveyUI.Display(player, full, area);
        CampusFacade.Choice shell = new CampusFacade.Choice(
            30,
            0,
            0,
            PlatformDraft.Finish.BRICK,
            CampusFacade.Section.ROOM);
        CampusDeckSync.Request guide = new CampusDeckSync.Request(7, 3, null, null, shell, true);
        CampusFacade room = CampusFacade.select(plan, full, shell);
        require(room.points.size() == 456 && room.inspect(room::snapshot, false).done == 1, "room credit");
        require(CampusDeckSync.verifyWall(player, display, plan, sites, guide) == Issue.MARGIN, "room margin");
        require(CampusDeckSync.verifyWall(player, interior, plan, sites, guide) == Issue.CLEAR, "room quote");
        require(CampusDeckSync.verifyWall(visitor, interior, plan, sites, guide) == Issue.RESCAN, "room visitor");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        packet.writeLong(7);
        packet.writeInt(1);
        packet.writeInt(plan.revision);
        packet.writeByte(30);
        packet.writeByte(0);
        packet.writeShort(-1);
        packet.writeByte(0);
        packet.writeInt(0);
        CampusPassageSync.Request walk = CampusPassageSync.decode(packet);
        packet.readerIndex(0);
        packet.setShort(18, 1);
        CampusPassageSync.Request rise = CampusPassageSync.decode(CampusPassageSync.ASCENT, packet);
        require(rise != null, "stair request");
        PacketBuffer trip = new PacketBuffer(Unpooled.buffer());
        trip.writeByte(CampusJourney.NORTH);
        trip.writeBytes(packet, 0, 25);
        CampusPassageSync.Request journey = CampusPassageSync.decode(CampusPassageSync.JOURNEY, trip);
        trip.readerIndex(0);
        CampusPassageSync.Request span = CampusPassageSync.decode(CampusPassageSync.SPAN, trip);
        require(span != null && span.span, "span request");
        trip.readerIndex(0);
        CampusPassageSync.Request joint = CampusPassageSync.decode(CampusPassageSync.JOINT, trip);
        require(joint != null && joint.joint, "joint request");
        trip.readerIndex(0);
        CampusPassageSync.Request lower = CampusPassageSync.decode(CampusPassageSync.STREET, trip);
        trip.setByte(0, 8);
        trip.readerIndex(0);
        CampusPassageSync.Request through = CampusPassageSync.decode(CampusPassageSync.THROUGH, trip);
        trip.setByte(0, CampusJourney.NORTH);
        require(
            lower != null && lower.street && through != null && through.whole && through.street,
            "street and through requests");
        SurveyUI.Selection lanes = new SurveyUI.Selection(player);
        // Finish on the near edge so the no-tracking test reaches the live read.
        lanes.first = new Pos(host.dimension, x + 10, y, z - 1);
        lanes.last = new Pos(host.dimension, x - 1, y + 3, z + 18);
        Survey streets = Survey.begin(lanes.first, lanes.last)
            .sample(pos -> Survey.sample(player, pos), 960);
        SurveyUI.Display doors = new SurveyUI.Display(player, streets, lanes);
        require(CampusSync.authorized(player, doors), "paired street survey in reach");
        PacketBuffer two = new PacketBuffer(Unpooled.buffer());
        two.writeByte(5);
        two.writeBytes(trip, 0, 26);
        CampusPassageSync.Request fork = CampusPassageSync.decode(CampusPassageSync.PAIR, two);
        two.readerIndex(0);
        CampusPassageSync.Request linked = CampusPassageSync.decode(CampusPassageSync.PAIR_ROUTE, two);
        two.setByte(0, CampusFork.pack(5, 4));
        two.readerIndex(0);
        CampusPassageSync.Request three = CampusPassageSync.decode(CampusPassageSync.PAIR, two);
        two.readerIndex(0);
        CampusPassageSync.Request threeRoute = CampusPassageSync.decode(CampusPassageSync.PAIR_ROUTE, two);
        require(three != null && threeRoute != null && threeRoute.partner == three.partner, "three entrances");
        two.setByte(0, CampusFork.CONNECTION | CampusFork.pack(5, 4));
        two.readerIndex(0);
        CampusPassageSync.Request connected = CampusPassageSync.decode(CampusPassageSync.PAIR, two);
        two.readerIndex(0);
        CampusPassageSync.Request connectedRoute = CampusPassageSync.decode(CampusPassageSync.PAIR_ROUTE, two);
        require(
            connected != null && connectedRoute != null && connectedRoute.partner == connected.partner,
            "connected entrances");
        two.readerIndex(0);
        CampusPassageSync.Request paving = CampusPassageSync.decode(CampusPassageSync.PAVING, two);
        require(paving != null && paving.paving && paving.partner == connected.partner, "paving entrances");
        PacketBuffer shellPacket = new PacketBuffer(Unpooled.buffer());
        shellPacket.writeByte(connected.partner);
        shellPacket.writeByte(CampusFork.Branch.HALL_THREE.ordinal());
        shellPacket.writeByte(1);
        shellPacket.writeBytes(two, 1, two.writerIndex() - 1);
        CampusPassageSync.Request rim = CampusPassageSync.decode(CampusPassageSync.RIM, shellPacket);
        require(rim != null && rim.layer == 1, "wall course");
        shellPacket.clear();
        shellPacket.writeByte(connected.partner);
        shellPacket.writeByte(CampusFork.Branch.HALL_THREE.ordinal());
        shellPacket.writeByte(1);
        shellPacket.writeByte(5);
        shellPacket.writeBytes(two, 1, two.writerIndex() - 1);
        CampusPassageSync.Request shells = CampusPassageSync.decode(CampusPassageSync.HALLS, shellPacket);
        require(shells != null && shells.mask == 5, "selected halls");
        shellPacket.setByte(4, CampusJourney.NORTH | 8);
        shellPacket.readerIndex(0);
        CampusPassageSync.Request gallery = CampusPassageSync.decode(CampusPassageSync.LINK, shellPacket);
        require(gallery != null && gallery.mask == 5 && gallery.joint && gallery.paving, "linked halls");
        PacketBuffer stagePacket = new PacketBuffer(Unpooled.buffer());
        stagePacket.writeBytes(shellPacket, 0, 4);
        stagePacket.writeShort(101);
        stagePacket.writeShort(517);
        stagePacket.writeBytes(shellPacket, 4, shellPacket.writerIndex() - 4);
        CampusPassageSync.Request stageResume = CampusPassageSync.decode(CampusPassageSync.RESUME_LINK, stagePacket);
        require(stageResume != null && stageResume.resume && stageResume.wallPoint == 517, "stage address");
        stagePacket.release();
        PacketBuffer powered = new PacketBuffer(Unpooled.buffer());
        powered.writeShort(0);
        powered.writeShort(0);
        powered.writeByte(5);
        powered.writeByte(CampusFork.four(0, 5, 4, 1));
        powered.writeByte(CampusFork.Branch.HALL_FOUR.ordinal());
        powered.writeByte(1);
        powered.writeByte(15);
        powered.writeBytes(shellPacket, 4, shellPacket.writerIndex() - 4);
        CampusPassageSync.Request supplyStage = CampusPassageSync.decode(CampusPassageSync.POWER, powered);
        require(supplyStage != null && supplyStage.power != null && supplyStage.mask == 15, "MV workshop phase");
        PacketBuffer glass = new PacketBuffer(Unpooled.buffer());
        new CampusHallCable(3, 0, true, false, true).write(glass);
        glass.writeBytes(powered, 0, powered.writerIndex());
        CampusPassageSync.Request passive = CampusPassageSync.decode(CampusPassageSync.HALL_ME, glass);
        require(
            passive != null && passive.glass.hall == 3
                && passive.glass.upper
                && passive.glass.mvEast
                && passive.power.same(supplyStage.power),
            "ME workshop phase");
        glass.release();
        PacketBuffer bookmark = new PacketBuffer(Unpooled.buffer());
        bookmark.writeByte(49);
        bookmark.writeByte(CampusProjection.Phase.SUPPLY.ordinal());
        bookmark.writeShort(517);
        powered.setInt(18, 2);
        powered.setInt(powered.writerIndex() - 4, 1);
        bookmark.writeBytes(powered, 0, powered.writerIndex());
        CampusPassageSync.Request supplyPin = CampusPassageSync.decode(CampusPassageSync.PIN_POWER_B, bookmark);
        require(supplyPin != null && supplyPin.powerSector == 49 && supplyPin.matches(supplyStage), "MV workshop save");
        bookmark.release();
        PacketBuffer meSave = new PacketBuffer(Unpooled.buffer());
        meSave.writeByte(49);
        meSave.writeShort(517);
        new CampusHallCable(3, 0, true, false, true).write(meSave);
        meSave.writeBytes(powered, 0, powered.writerIndex());
        CampusPassageSync.Request pinMe = CampusPassageSync.decode(CampusPassageSync.PIN_ME_A, meSave);
        require(pinMe != null && pinMe.powerSector == 49 && pinMe.matches(passive), "ME workshop save");
        meSave.release();
        powered.release();
        shellPacket.release();
        two.release();
        require(fork != null && linked != null && linked.joint && linked.partner == 5, "paired walks");
        PacketBuffer point = new PacketBuffer(Unpooled.buffer());
        point.writeShort(33);
        point.writeBytes(trip, 0, 26);
        CampusPassageSync.Request reopen = CampusPassageSync.decode(CampusPassageSync.RESUME_JOINT, point);
        point.readerIndex(0);
        point.setInt(11, 2);
        point.setInt(24, 1);
        CampusPassageSync.Request pin = CampusPassageSync.decode(CampusPassageSync.PIN_JOINT, point);
        point.release();
        require(reopen != null && pin != null && pin.matches(joint), "joint pin request");
        joint.reservations = sites;
        trip.release();
        require(journey != null, "journey request");
        packet.release();
        CampusPassage.Result refused = CampusPassageSync.verify(visitor, interior, plan, sites, walk, null);
        require(refused == CampusPassage.RESCAN, "street visitor");
        require(
            CampusPassageSync.verify(visitor, interior, plan, sites, rise, null) == CampusPassage.RESCAN,
            "stair visitor");
        CampusPassageSync.verify(visitor, interior, plan, sites, journey, null);
        require(journey.journeys == null, "journey visitor");
        CampusPassageSync.verify(visitor, interior, plan, sites, span, null);
        require(span.spanBill == null, "span visitor");
        CampusPassageSync.verify(visitor, interior, plan, sites, lower, null);
        CampusPassageSync.verify(visitor, interior, plan, sites, through, null);
        require(lower.spanBill == null && through.jointReport == null, "street and through visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, fork, null);
        CampusPassageSync.verify(visitor, doors, plan, sites, linked, null);
        require(fork.spanBill == null && linked.jointReport == null, "two halls visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, three, null);
        CampusPassageSync.verify(visitor, doors, plan, sites, threeRoute, null);
        require(three.spanBill == null && threeRoute.jointReport == null, "three halls visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, connected, null);
        CampusPassageSync.verify(visitor, doors, plan, sites, connectedRoute, null);
        require(connected.spanBill == null && connectedRoute.jointReport == null, "connected halls visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, paving, null);
        require(paving.spanBill == null && paving.pavingScan == null, "paving visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, rim, null);
        require(rim.spanBill == null && rim.pavingScan == null, "wall visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, shells, null);
        require(shells.spanBill == null && shells.pavingScan == null, "group visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, gallery, null);
        require(
            gallery.jointReport == null && gallery.spanBill == null && gallery.pavingScan == null,
            "gallery visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, pinMe, passive);
        require(pinMe.savedMe == null && pinMe.pavingScan == null && pinMe.meBills == null, "ME pin denied");
        CampusPassageSync.verify(visitor, doors, plan, sites, supplyPin, supplyStage);
        require(
            supplyPin.savedPower == null && supplyPin.pavingScan == null && supplyPin.quotes == null,
            "MV save denied");
        CampusPassageSync.verify(visitor, doors, plan, sites, supplyStage, null);
        require(
            supplyStage.jointReport == null && supplyStage.quotes == null
                && supplyStage.pavingScan == null
                && supplyStage.approvedPower == null,
            "MV workshop visitor");
        CampusPassageSync.verify(visitor, doors, plan, sites, stageResume, null);
        require(stageResume.jointReport == null && stageResume.pavingScan == null, "stage visitor");
        CampusPassageSync.verify(visitor, interior, plan, sites, joint, null);
        require(joint.jointReport == null, "joint visitor");
        CampusPassageSync.verify(visitor, interior, plan, sites, pin, joint);
        CampusPassageSync.verify(visitor, interior, plan, sites, reopen, null);
        require(
            pin.jointReport == null && reopen.jointReport == null
                && !CampusTrace.record(visitor.getEntityData())
                    .hasKey(CampusJointPin.KEY),
            "joint pin visitor");
        // This test player has no client tracking any chunk, including the loaded one under its feet.
        CampusPassage.Result hidden = CampusPassageSync.verify(player, interior, plan, sites, walk, null);
        require(hidden.state == CampusPassage.State.GAP, "street unobserved");
        require(
            CampusPassageSync.verify(player, interior, plan, sites, rise, null).state == CampusPassage.State.GAP,
            "stair unwatched");
        CampusPassageSync.verify(player, interior, plan, sites, journey, null);
        require(
            journey.journeys != null && journey.journeys[0].state == CampusPassage.State.GAP
                && journey.journeys[1].state == CampusPassage.State.GAP,
            "journey unwatched");
        CampusPassageSync.verify(player, interior, plan, sites, span, null);
        require(span.spanBill != null && span.spanBill.state == CampusPassage.State.GAP, "span unwatched");
        CampusPassageSync.verify(player, interior, plan, sites, lower, null);
        CampusPassageSync.verify(player, interior, plan, sites, through, null);
        require(
            lower.spanBill != null && lower.spanBill.state == CampusPassage.State.GAP && through.jointReport == null,
            "street and through unwatched");
        CampusPassageSync.verify(player, doors, plan, sites, fork, null);
        CampusPassageSync.verify(player, doors, plan, sites, linked, null);
        require(
            fork.spanBill != null && fork.spanBill.state == CampusPassage.State.GAP && linked.jointReport == null,
            "two halls unwatched");
        CampusPassageSync.verify(player, doors, plan, sites, three, null);
        CampusPassageSync.verify(player, doors, plan, sites, threeRoute, null);
        require(
            three.spanBill != null && three.spanBill.state == CampusPassage.State.GAP && threeRoute.jointReport == null,
            "three halls unwatched");
        CampusPassageSync.verify(player, doors, plan, sites, connected, null);
        CampusPassageSync.verify(player, doors, plan, sites, connectedRoute, null);
        require(
            connected.spanBill != null && connected.spanBill.state == CampusPassage.State.GAP
                && connectedRoute.jointReport == null,
            "connected halls unwatched");
        for (int step = 0; step < 4; step++)
            if (CampusPassageSync.verify(player, doors, plan, sites, paving, null) != null) break;
        require(paving.spanBill != null && paving.spanBill.state == CampusPassage.State.GAP, "paving unwatched");
        for (int step = 0; step < 12; step++)
            if (CampusPassageSync.verify(player, doors, plan, sites, rim, null) != null) break;
        require(rim.spanBill != null && rim.spanBill.state == CampusPassage.State.GAP, "wall unwatched");
        for (int step = 0; step < 28; step++)
            if (CampusPassageSync.verify(player, doors, plan, sites, shells, null) != null) break;
        require(shells.spanBill != null && shells.spanBill.state == CampusPassage.State.GAP, "group unwatched");
        for (int step = 0; step < 28; step++)
            if (CampusPassageSync.verify(player, doors, plan, sites, gallery, null) != null) break;
        require(
            gallery.jointReport == null && gallery.spanBill == null && gallery.pavingScan == null,
            "linked halls unwatched");
        for (int i = 0; i < 64; i++)
            if (CampusPassageSync.verify(player, doors, plan, sites, stageResume, null) != null) break;
        require(stageResume.jointReport == null && stageResume.pavingScan == null, "stage unwatched");
        CampusPassageSync.verify(player, interior, plan, sites, joint, null);
        require(joint.jointReport == null, "joint unwatched");
        CampusPassageSync.verify(player, interior, plan, sites, pin, joint);
        CampusPassageSync.verify(player, interior, plan, sites, reopen, null);
        require(
            pin.jointReport == null && reopen.jointReport == null
                && !CampusTrace.record(player.getEntityData())
                    .hasKey(CampusJointPin.KEY),
            "joint pin unwatched");
        player.capabilities.allowEdit = false;
        require(CampusDeckSync.verifyWall(player, interior, plan, sites, guide) == Issue.RESCAN, "room permission");
        refused = CampusPassageSync.verify(player, interior, plan, sites, walk, null);
        require(refused == CampusPassage.RESCAN, "street permission");
        require(
            CampusPassageSync.verify(player, interior, plan, sites, rise, null) == CampusPassage.RESCAN,
            "stair permission");
        CampusPassageSync.verify(player, interior, plan, sites, journey, null);
        require(journey.journeys == null, "journey permission");
        CampusPassageSync.verify(player, interior, plan, sites, span, null);
        require(span.spanBill == null, "span permission");
        CampusPassageSync.verify(player, interior, plan, sites, lower, null);
        CampusPassageSync.verify(player, interior, plan, sites, through, null);
        require(lower.spanBill == null && through.jointReport == null, "street and through permission");
        CampusPassageSync.verify(player, doors, plan, sites, fork, null);
        CampusPassageSync.verify(player, doors, plan, sites, linked, null);
        require(fork.spanBill == null && linked.jointReport == null, "two halls permission");
        CampusPassageSync.verify(player, doors, plan, sites, three, null);
        CampusPassageSync.verify(player, doors, plan, sites, threeRoute, null);
        require(three.spanBill == null && threeRoute.jointReport == null, "three halls permission");
        CampusPassageSync.verify(player, doors, plan, sites, connected, null);
        CampusPassageSync.verify(player, doors, plan, sites, connectedRoute, null);
        require(connected.spanBill == null && connectedRoute.jointReport == null, "connected halls permission");
        CampusPassageSync.verify(player, doors, plan, sites, paving, null);
        require(paving.spanBill == null && paving.pavingScan == null, "paving permission");
        CampusPassageSync.verify(player, doors, plan, sites, rim, null);
        require(rim.spanBill == null && rim.pavingScan == null, "wall permission");
        CampusPassageSync.verify(player, doors, plan, sites, shells, null);
        require(shells.spanBill == null && shells.pavingScan == null, "group permission");
        CampusPassageSync.verify(player, doors, plan, sites, gallery, null);
        require(
            gallery.jointReport == null && gallery.spanBill == null && gallery.pavingScan == null,
            "gallery permission");
        CampusPassageSync.verify(player, doors, plan, sites, pinMe, passive);
        require(pinMe.savedMe == null && pinMe.pavingScan == null && pinMe.meBills == null, "ME pin denied");
        CampusPassageSync.verify(player, doors, plan, sites, supplyPin, supplyStage);
        require(
            supplyPin.savedPower == null && supplyPin.pavingScan == null && supplyPin.quotes == null,
            "MV save denied");
        CampusPassageSync.verify(player, doors, plan, sites, supplyStage, null);
        require(
            supplyStage.jointReport == null && supplyStage.quotes == null
                && supplyStage.pavingScan == null
                && supplyStage.approvedPower == null,
            "MV workshop permission");
        CampusPassageSync.verify(player, doors, plan, sites, stageResume, null);
        require(stageResume.jointReport == null && stageResume.pavingScan == null, "stage permission");
        CampusPassageSync.verify(player, interior, plan, sites, joint, null);
        require(joint.jointReport == null, "joint permission");
        CampusPassageSync.verify(player, interior, plan, sites, pin, joint);
        CampusPassageSync.verify(player, interior, plan, sites, reopen, null);
        require(
            pin.jointReport == null && reopen.jointReport == null
                && !CampusTrace.record(player.getEntityData())
                    .hasKey(CampusJointPin.KEY),
            "joint pin permission");
        player.capabilities.allowEdit = true;
        require(
            world.isAirBlock(x - 6, y + 1, z + 6) && world.setBlock(x - 6, y + 1, z + 6, Blocks.chest),
            "protected interior fixture");
        Survey guarded = Survey.begin(area.first, area.last)
            .sample(pos -> Survey.sample(player, pos), 1600);
        SurveyUI.Display protectedRoom = new SurveyUI.Display(player, guarded, area);
        require(CampusDeckSync.verifyWall(player, protectedRoom, plan, sites, guide) == Issue.LOCK, "protected room");
        require(
            world.getBlock(x - 6, y + 1, z + 6) == Blocks.chest && world.setBlockToAir(x - 6, y + 1, z + 6),
            "clear test chest");
        require(
            world.isAirBlock(x + 1, y + 1, z + 9) && world.setBlock(x + 1, y + 1, z + 9, Blocks.stone)
                && CampusDeckSync.verifyWall(player, display, plan, sites, request) == Issue.RESCAN,
            "entry changed");
        require(
            CampusDeckSync.verifyWall(player, interior, plan, sites, guide) == Issue.RESCAN
                && world.isAirBlock(x - 17, y + 1, z)
                && world.isAirBlock(x - 8, y + 3, z + 8),
            "room changed");
        System.out.println("GTIE PASS: AX-09d 1/456, margin, visitor, revocation, changed entry, protected interior");
        Survey blocked = Survey.begin(source.first, source.last)
            .sample(pos -> Survey.sample(player, pos), 240);
        SurveyUI.Display refreshed = new SurveyUI.Display(player, blocked, source);
        require(
            CampusDeckSync.verifyWall(player, refreshed, plan, sites, request) == Issue.HEIGHT
                && world.getBlock(x, y + 1, z) == Blocks.stonebrick
                && world.isAirBlock(x, y + 1, z + 9),
            "door");
        require(
            plan.store(player.getEntityData(), plan.attach(blocked, "Mill", plan.floors))
                && CampusDeckSync.verifyWall(player, refreshed, plan, sites, request) == Issue.RESCAN,
            "wall revision");
        refused = CampusPassageSync.verify(player, interior, plan, sites, walk, null);
        require(refused == CampusPassage.RESCAN, "street revision");
        require(
            CampusPassageSync.verify(player, interior, plan, sites, rise, null) == CampusPassage.RESCAN,
            "stair revision");
        CampusPassageSync.verify(player, interior, plan, sites, journey, null);
        require(journey.journeys == null, "journey revision");
        CampusPassageSync.verify(player, interior, plan, sites, span, null);
        require(span.spanBill == null, "span revision");
        CampusPassageSync.verify(player, interior, plan, sites, lower, null);
        CampusPassageSync.verify(player, interior, plan, sites, through, null);
        require(lower.spanBill == null && through.jointReport == null, "street and through revision");
        CampusPassageSync.verify(player, doors, plan, sites, fork, null);
        CampusPassageSync.verify(player, doors, plan, sites, linked, null);
        require(fork.spanBill == null && linked.jointReport == null, "two halls revision");
        CampusPassageSync.verify(player, doors, plan, sites, three, null);
        CampusPassageSync.verify(player, doors, plan, sites, threeRoute, null);
        require(three.spanBill == null && threeRoute.jointReport == null, "three halls revision");
        CampusPassageSync.verify(player, doors, plan, sites, connected, null);
        CampusPassageSync.verify(player, doors, plan, sites, connectedRoute, null);
        require(connected.spanBill == null && connectedRoute.jointReport == null, "connected halls revision");
        CampusPassageSync.verify(player, doors, plan, sites, paving, null);
        require(paving.spanBill == null && paving.pavingScan == null, "paving revision");
        CampusPassageSync.verify(player, doors, plan, sites, rim, null);
        require(rim.spanBill == null && rim.pavingScan == null, "wall revision");
        CampusPassageSync.verify(player, doors, plan, sites, shells, null);
        require(shells.spanBill == null && shells.pavingScan == null, "group revision");
        CampusPassageSync.verify(player, doors, plan, sites, gallery, null);
        require(
            gallery.jointReport == null && gallery.spanBill == null && gallery.pavingScan == null,
            "gallery revision");
        CampusPassageSync.verify(player, doors, plan, sites, pinMe, passive);
        require(pinMe.savedMe == null && pinMe.pavingScan == null && pinMe.meBills == null, "ME pin denied");
        CampusPassageSync.verify(player, doors, plan, sites, supplyPin, supplyStage);
        require(
            supplyPin.savedPower == null && supplyPin.pavingScan == null && supplyPin.quotes == null,
            "MV save denied");
        CampusPassageSync.verify(player, doors, plan, sites, supplyStage, null);
        require(
            supplyStage.jointReport == null && supplyStage.quotes == null
                && supplyStage.pavingScan == null
                && supplyStage.approvedPower == null,
            "MV workshop revision");
        CampusPassageSync.verify(player, doors, plan, sites, stageResume, null);
        require(stageResume.jointReport == null && stageResume.pavingScan == null, "stage revision");
        CampusPassageSync.verify(player, interior, plan, sites, joint, null);
        require(joint.jointReport == null, "joint revision");
        CampusPassageSync.verify(player, interior, plan, sites, pin, joint);
        CampusPassageSync.verify(player, interior, plan, sites, reopen, null);
        require(
            pin.jointReport == null && reopen.jointReport == null
                && !CampusTrace.record(player.getEntityData())
                    .hasKey(CampusJointPin.KEY),
            "joint pin revision");
        System.out.println("GTIE PASS: AX-09be ground floors visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-09ba linked crossing visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-09ax three halls visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-09au paired halls visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-09ar street and through visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-09ao no joint pin or price for visitor, revoked, unwatched, stale");
        System.out.println("GTIE PASS: AX-07m joint visitor, revocation, unwatched, stale revision");
        System.out.println("GTIE PASS: AX-07l upper deck visitor, revocation, unwatched gap and revision");
        System.out.println("GTIE PASS: AX-07i two paths, visitor, revocation, unwatched gaps and revision");
        System.out.println("GTIE PASS: AX-07h stairs visitor, revocation, unwatched gap and revision");
        System.out.println("GTIE PASS: AX-07e street visitor, revocation, unwatched gap and revision");
        System.out.println("GTIE PASS: AX-09c two sectors, 1/50, visitor, revocation, changed entry, stale revision");
    }

    private static void stair(WorldServer world, Pos host, ToolSmoke.Tester visitor) {
        ToolSmoke.Tester player = new ToolSmoke.Tester(world, "Flight");
        int x = (host.x & ~15) - 48, z = (host.z & ~15) - 80, y = 112;
        player.setPosition(x + 60.5, y + 3, z + 93.5);
        SurveyUI.Selection source = new SurveyUI.Selection(player);
        source.first = new Pos(host.dimension, x + 50, y - 1, z + 82);
        source.last = new Pos(host.dimension, x + 61, y + 6, z + 94);
        for (int i = 51; i <= 60; i++) for (int j = 83; j <= 93; j++) {
            require(
                world.blockExists(x + i, y, z + j) && world.isAirBlock(x + i, y - 1, z + j)
                    && world.setBlock(x + i, y - 1, z + j, Blocks.stone),
                "stair support");
            if (i >= 59 && j >= 85 && j <= 86 || i >= 57 && i <= 58 && j == 83) {
                require(
                    world.setBlock(x + i, y, z + j, Blocks.cobblestone)
                        && world.setBlock(x + i, y + 3, z + j, Blocks.stone)
                        && world.setBlock(x + i, y + 4, z + j, Blocks.cobblestone),
                    "stair deck");
            }
        }
        require(world.setBlock(x + 55, y + 1, z + 87, Blocks.stone_stairs, 2, 3), "sunward stair");
        Survey page = Survey.begin(source.first, source.last)
            .sample(p -> Survey.sample(player, p), 1248);
        SurveyUI.Display display = new SurveyUI.Display(player, page, source);
        CampusPlan initial = CampusPlan.start(new Pos(host.dimension, x + 64, y, z + 64));
        CampusPlan plan = initial.attach(
            page,
            "Mill",
            CampusFloors.EMPTY.edit(0, "Shop", y, 4)
                .edit(1, "Gallery", y + 4, 4));
        require(initial.store(player.getEntityData(), plan), "stair store");
        CampusFloors mix = plan.floors.style(0, CampusStyle.BOULEVARD)
            .style(5, CampusStyle.TERRACES);
        CampusPlan mixed = plan.attach(page, "Mill", mix);
        require(
            CampusSync.authorized(player, display) && !CampusSync.authorized(visitor, display)
                && CampusLayout.allowed(plan, page, SiteReservations.EMPTY, mix)
                && plan.store(player.getEntityData(), mixed)
                && !plan.store(player.getEntityData(), mixed),
            "district revision and owner");
        plan = CampusPlan.read(player.getEntityData(), null);
        require(
            plan.revision == 2 && plan.floors.style(0) == CampusStyle.BOULEVARD
                && plan.floors.style(5) == CampusStyle.TERRACES
                && plan.floors.style(4) == CampusStyle.HYBRID,
            "mixed districts");
        System.out.println("GTIE PASS: AX-04f mixed B/C over D saved, visitor and stale revision refused");
        CampusLayout layout = new CampusLayout(plan, mix, page, SiteReservations.EMPTY);
        CampusFloors atrium = mix.preset(CampusStyle.ATRIUM, layout.locked)
            .paint(1, layout.locked);
        CampusPlan site = plan.attach(page, "Mill", atrium);
        require(
            CampusSync.authorized(player, display) && !CampusSync.authorized(visitor, display)
                && CampusLayout.allowed(plan, page, SiteReservations.EMPTY, atrium)
                && plan.store(player.getEntityData(), site)
                && !plan.store(player.getEntityData(), site),
            "preset rights");
        plan = CampusPlan.read(player.getEntityData(), null);
        require(
            plan.revision == 3 && plan.floors.base == CampusStyle.ATRIUM
                && plan.floors.style(0) == CampusStyle.BOULEVARD
                && plan.floors.style(5) == CampusStyle.TERRACES
                && plan.floors.sameDesign(atrium),
            "preset reload");
        System.out
            .println("GTIE PASS: AX-04g base A saved with mixed B/C and palette, visitor and stale revision refused");
        CampusFlight.Choice choice = new CampusFlight.Choice(false, PlatformDraft.Finish.COBBLE);
        CampusDeckSync.Request request = new CampusDeckSync.Request(7, 1, null, choice, false);
        SiteReservations sites = SiteReservations.EMPTY;
        CampusFlight flight = new CampusFlight(plan, page, choice);
        require(
            CampusDeckSync.verifyFlight(player, display, plan, sites, request) == Issue.CLEAR
                && flight.inspect(flight::snapshot, false).steps == 7,
            "stair quote");
        require(CampusDeckSync.verifyFlight(visitor, display, plan, sites, request) == Issue.RESCAN, "stair visitor");
        player.capabilities.allowEdit = false;
        require(CampusDeckSync.verifyFlight(player, display, plan, sites, request) == Issue.RESCAN, "stair revoked");
        player.capabilities.allowEdit = true;
        require(sites.update(player.getEntityData(), flight.frame, false), "reserve stairs");
        SiteReservations protectedSite = SiteReservations.read(player.getEntityData());
        require(
            CampusDeckSync.verifyFlight(player, display, plan, sites, request) == Issue.RESCAN
                && CampusDeckSync.verifyFlight(player, display, plan, protectedSite, request) == Issue.LOCK,
            "protected stair");
        require(protectedSite.update(player.getEntityData(), flight.frame, true), "release stairs");
        require(
            world.setBlockMetadataWithNotify(x + 55, y + 1, z + 87, 6, 3)
                && CampusDeckSync.verifyFlight(player, display, plan, sites, request) == Issue.RESCAN,
            "flipped");
        Survey changed = Survey.begin(source.first, source.last)
            .sample(p -> Survey.sample(player, p), 1248);
        SurveyUI.Display refreshed = new SurveyUI.Display(player, changed, source);
        require(
            CampusDeckSync.verifyFlight(player, refreshed, plan, sites, request) == Issue.STEP
                && world.getBlockMetadata(x + 55, y + 1, z + 87) == 6
                && world.isAirBlock(x + 57, y, z + 85)
                && world.isAirBlock(x + 56, y + 1, z + 87),
            "reject inverted stair and preserve hatch");
        System.out
            .println("GTIE PASS: AX-09b D6 seven stairs left, guest, revoked, reservation, inverted, hatch intact");
    }

    private static void require(boolean condition, String reason) {
        if (!condition) throw new AssertionError("A1 " + reason);
    }
}
