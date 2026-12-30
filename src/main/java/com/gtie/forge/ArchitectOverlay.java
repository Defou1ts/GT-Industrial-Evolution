package com.gtie.forge;

import java.util.BitSet;
import java.util.function.BooleanSupplier;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.EmptyChunk;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.RenderWorldLastEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusProjection.Phase;
import com.gtie.forge.Survey.Cell;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;

/** A temporary local guide. The server only attests the snapshot, never a placement or resource claim. */
@SideOnly(Side.CLIENT)
public final class ArchitectOverlay {

    private static final ArchitectOverlay INSTANCE = new ArchitectOverlay();
    private static final int ADD = 0x50e5ed, DONE = 0x81d899, BLOCKED = 0xff7065, LOW = 0xffc34f;
    private volatile Runnable pending;
    private Guide active;
    private LocalGhost shaft;

    static void register() {
        MinecraftForge.EVENT_BUS.register(INSTANCE);
        FMLCommonHandler.instance()
            .bus()
            .register(INSTANCE);
    }

    static void exclude(EntityPlayer player, SiteReservations sites) {
        INSTANCE.pending = () -> {
            if (INSTANCE.shaft != null && INSTANCE.shaft.player == player) INSTANCE.shaft = null;
            Guide guide = INSTANCE.active;
            if (guide != null && guide.player == player && sites.intersecting(guide.plan) != null)
                INSTANCE.active = null;
        };
    }

    static void show(SurveyUI.Display display, PlatformDraft draft, PlatformSync channel, boolean staged,
        GalleryRoute route) {
        INSTANCE.pending = () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || display.getPlayer() != mc.thePlayer
                || !channel.isValid()
                || mc.thePlayer.openContainer != channel.getSyncManager()
                    .getContainer())
                return;
            int stage = -1;
            if (staged) {
                if (draft.bay == null) return;
                stage = new WorkshopBay.Bill(display.page, draft, null).nextStage();
                if (stage < 0 || stage >= draft.width / 3) return;
            }
            GalleryRoute checked = null;
            if (route != null) {
                if (staged || !GalleryRoute.supports(draft)) return;
                checked = new GalleryRoute(
                    display.page,
                    draft,
                    new WorkshopBay.Bill(display.page, draft, null),
                    route.kind,
                    route.leftTop,
                    route.rightTop);
                if (checked.problem != null) return;
            }
            INSTANCE.shaft = null;
            INSTANCE.active = new Guide(mc.thePlayer, display.page, draft, channel.title(draft), stage, checked);
            mc.thePlayer.closeScreen();
        };
    }

    static void showDeck(SurveyUI.Display display, CampusDeckSync channel, int serial, PlatformDraft strip,
        CampusDeck deck, CampusFlight flight, CampusFacade facade, CampusTrimScope scope, CampusPaneScope pane,
        String title) {
        INSTANCE.pending = () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || display.getPlayer() != mc.thePlayer
                || !channel.isValid()
                || !channel.current(serial)
                || mc.thePlayer.openContainer != channel.getSyncManager()
                    .getContainer())
                return;
            Guide guide = new Guide(mc.thePlayer, display.page, strip, title, -1, null);
            guide.deck = deck;
            guide.flight = flight;
            guide.facade = facade;
            if (facade != null && (facade.choice.landing() || facade.lookout != null))
                guide.garden = new CampusGardenScope(facade);
            guide.scope = scope;
            guide.pane = pane;
            INSTANCE.shaft = null;
            INSTANCE.active = guide;
            mc.thePlayer.closeScreen();
        };
    }

    static void showShaft(SurveyUI.Display display, CampusPassageSync channel, CampusProjection plan, int start,
        Phase initial, CampusCourse course, int sector, BooleanSupplier current) {
        INSTANCE.pending = () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || display.getPlayer() != mc.thePlayer
                || !channel.isValid()
                || mc.thePlayer.openContainer != channel.getSyncManager()
                    .getContainer()
                || !current.getAsBoolean()) return;
            INSTANCE.active = null;
            INSTANCE.shaft = new ShaftGhost(mc.thePlayer, plan, start, initial, course, sector);
            mc.thePlayer.closeScreen();
        };
    }

    static void showSpan(SurveyUI.Display display, CampusPassageSync channel, CampusSpan.Guide guide,
        BooleanSupplier current) {
        showLocal(display, channel, player -> new SpanGhost(player, guide), current);
    }

    static void showJoint(SurveyUI.Display display, CampusPassageSync channel, CampusJoint.Guide guide,
        JointBatch batch, int start, BooleanSupplier current) {
        showLocal(display, channel, player -> new JointGhost(player, guide, batch, start), current);
    }

    private static void showLocal(SurveyUI.Display display, CampusPassageSync channel,
        java.util.function.Function<EntityPlayer, LocalGhost> create, BooleanSupplier current) {
        INSTANCE.pending = () -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null || display.getPlayer() != mc.thePlayer
                || !channel.isValid()
                || mc.thePlayer.openContainer != channel.getSyncManager()
                    .getContainer()
                || !current.getAsBoolean()) return;
            INSTANCE.active = null;
            INSTANCE.shaft = create.apply(mc.thePlayer);
            mc.thePlayer.closeScreen();
        };
    }

    // A short, local reference only. Never promote a client observation into installation credit.
    private abstract static class LocalGhost {

        final EntityPlayer player;
        final World world;
        final Pos origin;
        int ticks, next = -1;
        boolean held, stopped;

        LocalGhost(EntityPlayer player, Pos origin) {
            this.player = player;
            world = player.worldObj;
            this.origin = origin;
        }

        abstract boolean keep(Minecraft mc);

        abstract void legend(RenderGameOverlayEvent.Post event);

        abstract void draw(Tessellator mesh, Pos origin);

        final boolean expired(Minecraft mc) {
            return mc.thePlayer != player || mc.theWorld != world
                || !player.isEntityAlive()
                || player.dimension != origin.dimension
                || ticks >= 1200
                || mc.currentScreen == null && player.isSneaking() && Keyboard.isKeyDown(Keyboard.KEY_H);
        }

        final Chunk loaded(Pos p) {
            if (!world.blockExists(p.x, p.y, p.z)) return null;
            Chunk chunk = world.getChunkFromChunkCoords(p.x >> 4, p.z >> 4);
            return chunk == null || chunk instanceof EmptyChunk || !chunk.isChunkLoaded ? null : chunk;
        }

        final Cell surface(Pos p) {
            Chunk chunk = loaded(p);
            if (chunk == null) return Cell.UNKNOWN;
            int x = p.x & 15, z = p.z & 15;
            if (chunk.chunkTileEntityMap.containsKey(new ChunkPosition(x, p.y, z))) return Cell.UNSUPPORTED;
            return Survey.surface(chunk.getBlock(x, p.y, z), chunk.getBlockMetadata(x, p.y, z));
        }

        final boolean near(Pos p) {
            return player.getDistanceSq(p.x + .5, p.y + .5, p.z + .5) <= 24 * 24;
        }

        static String point(Pos p) {
            return p.x + " / " + p.y + " / " + p.z;
        }

    }

    private static final class JointGhost extends LocalGhost {

        final CampusJoint.Guide guide;
        final BitSet targets;
        final String scope;
        int cursor;

        JointGhost(EntityPlayer player, CampusJoint.Guide guide, JointBatch batch, int start) {
            super(player, guide.joint.checks.get(start).pos);
            this.guide = guide;
            targets = (BitSet) guide.remaining.clone();
            if (batch != null) targets.and(batch.gaps);
            scope = batch == null ? "" : JointView.batchName(batch) + "   ";
            cursor = start;
        }

        @Override
        boolean keep(Minecraft mc) {
            if (expired(mc)) return false;
            boolean key = Keyboard.isKeyDown(Keyboard.KEY_H);
            boolean cycle = key && !held && mc.currentScreen == null;
            held = key;
            int page = ticks++ % Math.max(5, guide.pages());
            if (page < guide.pages() && !stopped) {
                stopped = !guide.refreshPage(this::surface, page);
                targets.and(guide.remaining);
            }
            next = -1;
            if (stopped || targets.isEmpty()) return true;
            if (cycle || !targets.get(cursor)) {
                cursor = targets.nextSetBit(cursor + 1);
                if (cursor < 0) cursor = targets.nextSetBit(0);
            }
            if (near(guide.joint.checks.get(cursor).pos)) next = cursor;
            return true;
        }

        @Override
        void legend(RenderGameOverlayEvent.Post event) {
            int center = event.resolution.getScaledWidth() / 2, y = 55;
            if (stopped || targets.isEmpty()) {
                routeLine(
                    scope + I18n.format(stopped ? "gtie.model.roomRetry" : "gtie.model.rowDone"),
                    center,
                    y - 14,
                    stopped ? BLOCKED : DONE);
            } else {
                CampusFlight.Point p = guide.joint.checks.get(cursor);
                String status = guide.diagnostic ? JointView.problem(p) : JointView.label("place");
                routeLine(
                    scope + status + "    " + targets.cardinality(),
                    center,
                    y - 42,
                    guide.diagnostic ? BLOCKED : Scada.TEXT);
                routeLine(JointView.target(p), center, y - 28, ADD);
                CampusPlan plan = guide.joint.span.journey.street.layout.plan;
                String sector = CampusPlan.label(plan.sector(p.pos.x, p.pos.z));
                routeLine(sector + "   " + point(p.pos), center, y - 14, next < 0 ? LOW : Scada.TEXT);
            }
            routeLine(
                (next < 0 && !stopped && !targets.isEmpty() ? JointView.label("near") + "   " : "") + "H >   Shift+H",
                center,
                y,
                LOW);
        }

        @Override
        void draw(Tessellator mesh, Pos origin) {
            CampusFlight.Point p = guide.joint.checks.get(next);
            int x = p.pos.x - origin.x, y = p.pos.y - origin.y, z = p.pos.z - origin.z;
            box(mesh, x, y, z, guide.diagnostic ? BLOCKED : ADD, true, !guide.diagnostic);
            mesh.setColorRGBA_I(guide.diagnostic ? BLOCKED : ADD, 255);
            line(mesh, x + .5, y + 1.05, z + .5, x + .5, y + 1.65, z + .5);
            if (p.stair()) {
                double dz = p.target == Cell.STEPS_SOUTH ? .4 : -.4;
                line(mesh, x + .5, y + 1.12, z + .5 - dz, x + .5, y + 1.12, z + .5 + dz);
                for (double dx : new double[] { -.18, .18 })
                    line(mesh, x + .5 + dx, y + 1.12, z + .5, x + .5, y + 1.12, z + .5 + dz);
            }
        }
    }

    private static final class SpanGhost extends LocalGhost {

        final CampusSpan.Guide guide;
        int cursor;
        boolean attached;

        private BitSet visible() {
            return attached ? guide.edges : guide.gaps;
        }

        SpanGhost(EntityPlayer player, CampusSpan.Guide guide) {
            super(player, guide.pads.get(guide.start).pos);
            this.guide = guide;
            cursor = guide.start;
        }

        @Override
        boolean keep(Minecraft mc) {
            if (expired(mc)) return false;
            boolean key = Keyboard.isKeyDown(Keyboard.KEY_H);
            boolean cycle = key && !held && mc.currentScreen == null;
            held = key;
            int page = ticks++ % Math.max(5, guide.pages());
            if (!stopped && page < guide.pages()) stopped = !guide.refreshPage(this::surface, page);
            if (cycle && GuiScreen.isCtrlKeyDown()) {
                attached = !attached;
                cycle = false;
            }
            if (stopped || visible().isEmpty()) {
                next = -1;
                return true;
            }
            if (cycle) cursor = (cursor + 1) % guide.pads.size();
            next = -1;
            int first = -1;
            for (int n = 0; n < guide.pads.size(); n++) {
                int i = (cursor + n) % guide.pads.size();
                if (!visible().get(i)) continue;
                if (first < 0) first = i;
                if (near(guide.pads.get(i).pos)) {
                    next = i;
                    break;
                }
            }
            cursor = next < 0 ? first : next;
            return true;
        }

        @Override
        void legend(RenderGameOverlayEvent.Post event) {
            int center = event.resolution.getScaledWidth() / 2, y = event.resolution.getScaledHeight() - 74;
            if (stopped || guide.gaps.isEmpty()) {
                routeLine(
                    I18n.format(stopped ? "gtie.model.roomRetry" : "gtie.model.rowDone"),
                    center,
                    y - 14,
                    stopped ? BLOCKED : Scada.GOOD);
                routeLine(I18n.format("gtie.model.verifyRow") + "   Shift+H", center, y, LOW);
                return;
            }
            String toggle = "Ctrl+H " + I18n.format(attached ? "gtie.model.spanAll" : "gtie.model.spanEdge");
            routeLine(toggle + "   H >   Shift+H", center, y + 14, LOW);
            if (visible().isEmpty()) {
                routeLine(I18n.format("gtie.model.spanNone"), center, y, LOW);
                return;
            }
            if (attached) {
                CampusSpan.Pad from = guide.pads.get(guide.contact(cursor));
                routeLine(CampusPlan.label(from.sector) + "   " + point(from.pos) + "   >", center, y - 42, DONE);
            }
            CampusSpan.Pad pad = guide.pads.get(cursor);
            String sector = CampusPlan.label(pad.sector);
            String item = I18n.format("gtie.plan." + WorkshopBay.key(pad.target));
            String heading = guide.rim != null ? SpanView.rimName(guide.rim, guide.layer)
                : guide.paving ? SpanView.pavingName(guide.branch, guide.first, guide.second, guide.third, guide.fourth)
                    : guide.second >= 0
                        ? SpanView.branchName(guide.branch, guide.first, guide.second, guide.third, guide.joined)
                        : I18n.format(
                            guide.tail ? "gtie.joint.upper" : guide.lower ? "gtie.joint.lower" : "gtie.model.span");
            routeLine(
                heading + "   "
                    + sector
                    + "   "
                    + I18n.format("gtie.model.feedCost")
                    + " "
                    + (attached ? guide.edges.cardinality() + " / " : "")
                    + guide.gaps.cardinality(),
                center,
                y - 28,
                Scada.TEXT);
            routeLine(item + "   " + point(pad.pos), center, y - 14, next < 0 ? LOW : ADD);
            routeLine(I18n.format(guide.rim != null ? "gtie.model.rimCheck" : "gtie.model.noFooting"), center, y, LOW);
        }

        @Override
        void draw(Tessellator mesh, Pos origin) {
            if (attached && next >= 0) {
                Pos from = guide.pads.get(guide.contact(next)).pos;
                if (near(from)) box(mesh, from.x - origin.x, from.y - origin.y, from.z - origin.z, DONE, true, false);
            }
            BitSet shown = visible();
            for (int i = shown.nextSetBit(0); i >= 0; i = shown.nextSetBit(i + 1)) {
                CampusSpan.Pad pad = guide.pads.get(i);
                Pos p = pad.pos;
                if (!near(p)) continue;
                int tint = pad.target == Cell.GLOW ? LOW
                    : pad.target == Cell.CYAN || pad.target == Cell.GLASS ? Scada.INCOMING : ADD;
                box(mesh, p.x - origin.x, p.y - origin.y, p.z - origin.z, tint, true, i == next);
            }
        }
    }

    private static final class ShaftGhost extends LocalGhost {

        final CampusProjection plan;
        final int start;
        final Object receiver, source;
        int joint = -1;
        int seam = -1, firstSeam;
        Phase phase;

        final CampusFloorBill floor;
        final int sector;
        final CampusCourse course;
        int aimed = -1;

        ShaftGhost(EntityPlayer player, CampusProjection plan, int start, Phase initial, CampusCourse course,
            int sector) {
            super(player, plan.input);
            this.course = course;
            this.sector = sector;
            floor = course == null ? null : course.floor;
            phase = initial;
            this.plan = plan;
            this.start = start;
            if (floor == null && plan.missing == 0) joint = 0;
            firstSeam = floor == null ? plan.nextSeam(-1, initial) : -1;
            receiver = host(plan.input);
            source = plan.supply == null ? null : host(plan.supply.output);
        }

        private boolean sourceChanged() {
            if (plan.supply == null) return false;
            if (!(source instanceof BaseMetaTileEntity) || host(plan.supply.output) != source) return true;
            BaseMetaTileEntity gt = (BaseMetaTileEntity) source;
            return gt.isInvalid() || gt.getMetaTileID() != MetaTileEntityIDs.BATTERY_BUFFER_1_BY_1_MV.ID
                || gt.getFrontFacing() != (plan.supply.up ? ForgeDirection.UP : ForgeDirection.DOWN);
        }

        private Object host(Pos p) {
            Chunk c = loaded(p);
            return c == null ? null : c.chunkTileEntityMap.get(new ChunkPosition(p.x & 15, p.y, p.z & 15));
        }

        private boolean stable(Pos p, int mask) {
            Chunk c = loaded(p);
            if (c == null) return false;
            Block b = c.getBlock(p.x & 15, p.y, p.z & 15);
            if (mask < 0) return b == Blocks.air;
            Object t = c.chunkTileEntityMap.get(new ChunkPosition(p.x & 15, p.y, p.z & 15));
            if (plan.material == CampusFeed.Material.ME)
                return cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")
                    && GalleryDrive.visibleMask(t) == mask;
            if (b != GregTechAPI.sBlockMachines || !(t instanceof BaseMetaPipeEntity)) return false;
            BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) t;
            int id = plan.material == CampusFeed.Material.ITEMS ? GalleryItems.ID
                : plan.material == CampusFeed.Material.WATER ? GalleryWater.ID : GalleryCopper.ID;
            return !pipe.isInvalid() && pipe.getMetaTileID() == id && (pipe.getConnections() & 63) == mask;
        }

        // Recheck the complete footprint, including the opening. Draw just one horizontal course.
        private void refreshFloor(boolean cycle, boolean turn) {
            stopped = !course.refresh(i -> surface(floor.points.get(i)), i -> near(floor.points.get(i)), cycle, turn);
            next = course.next;
        }

        boolean near(int i) {
            return near(plan.path.get(i));
        }

        boolean keep(Minecraft mc) {
            if (expired(mc)) return false;
            boolean h = Keyboard.isKeyDown(Keyboard.KEY_H);
            boolean pressed = !stopped && !held && h && mc.currentScreen == null;
            boolean cycle = pressed && GuiScreen.isCtrlKeyDown();
            boolean alt = Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
            boolean turn = pressed && !cycle && alt && course != null && course.pages > 1;
            boolean isolate = pressed && !cycle && !alt && course != null;
            if (isolate) course.isolate(next);
            held = h;
            boolean inspect = pressed && alt && !cycle && firstSeam >= 0 && joint < 0;
            if (inspect) seam = plan.nextSeam(seam, phase);
            if (cycle && floor == null) {
                seam = -1;
                if (joint >= 0) joint = plan.nextJoint(joint);
                else {
                    phase = plan.advance(phase);
                    if (phase == Phase.ALL) joint = plan.nextJoint(-1);
                }
                firstSeam = plan.nextSeam(-1, phase);
            }
            // Filtering never narrows the safety check or extends the projection lifetime.
            if ((ticks++ % 5 == 0 || cycle || turn || isolate || inspect) && !stopped) {
                stopped = receiver == null || receiver != host(plan.input) || sourceChanged();
                for (int i = 0; !stopped && i < plan.path.size(); i++)
                    stopped = !stable(plan.path.get(i), plan.mask(i));
                for (Pos p : plan.spare) if (!stable(p, -1)) {
                    stopped = true;
                    break;
                }
                if (floor == null) next = plan.next(start, phase, this::near);
                else if (!stopped) refreshFloor(cycle, turn);
            }
            if (course != null && !stopped) {
                aimed = mc.currentScreen == null ? aim(mc.objectMouseOver) : -1;
                next = aimed < 0 ? course.next : aimed;
            }
            return true;
        }

        private int aim(MovingObjectPosition hit) {
            if (hit == null || hit.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK
                || hit.sideHit < 0
                || hit.sideHit >= 6) return -1;
            ForgeDirection face = ForgeDirection.getOrientation(hit.sideHit);
            return course.at(hit.blockX + face.offsetX, hit.blockY + face.offsetY, hit.blockZ + face.offsetZ);
        }

        void legend(RenderGameOverlayEvent.Post event) {
            int center = event.resolution.getScaledWidth() / 2, y = event.resolution.getScaledHeight() - 74;
            if (stopped) {
                routeLine(I18n.format("gtie.plan.resurvey") + "   Shift+H", center, y, BLOCKED);
                return;
            }
            if (floor != null) {
                if (course.first < 0) {
                    routeLine(I18n.format("gtie.model.rowDone"), center, y - 14, Scada.GOOD);
                    routeLine(I18n.format("gtie.model.verifyRow") + "   Shift+H", center, y, LOW);
                    return;
                }
                int i = next < 0 ? course.first : next;
                Pos p = floor.points.get(i);
                Cell target = floor.targets.get(i);
                String item = I18n.format("gtie.plan." + WorkshopBay.key(target)) + " × " + course.needed(target);
                String scope = sector < 0 ? I18n.format("gtie.model.floorAll") : CampusPlan.label(sector);
                if (floor.pair != null) scope = ServiceView.zoneName(floor.pair, course.zone) + "  " + scope;
                routeLine(
                    scope + "   Y " + course.y + "   " + I18n.format("gtie.model.liveRow") + " " + course.remaining,
                    center,
                    y - 28,
                    Scada.TEXT);
                routeLine((aimed >= 0 ? "[+] " : "") + item + "   " + point(p), center, y - 14, next < 0 ? LOW : ADD);
                String page = course.pages > 1 ? "   Alt+H  " + (course.page + 1) + "/" + course.pages : "";
                routeLine(I18n.format("gtie.model.noFooting") + page, center, y, LOW);
                routeLine(
                    "H  " + I18n.format(course.focus == null ? "gtie.model.oneType" : "gtie.model.allTypes")
                        + "   Ctrl+H  "
                        + I18n.format("gtie.model.course")
                        + "   Shift+H",
                    center,
                    y + 14,
                    Scada.INCOMING);
                return;
            }
            if (joint >= 0) {
                routeLine(
                    plan.name + "   " + I18n.format("gtie.model.mvRepairs") + " " + (joint + 1) + "/" + plan.repairs,
                    center,
                    y - 28,
                    BLOCKED);
                routeLine(point(plan.endpoint(joint, false)), center, y - 14, Scada.TEXT);
                routeLine(point(plan.endpoint(joint, true)), center, y, Scada.INCOMING);
                routeLine("Ctrl+H   " + I18n.format("gtie.cable.unverified") + "   Shift+H", center, y + 14, LOW);
                return;
            }
            if (seam >= 0) {
                routeLine(plan.name + "   " + I18n.format(phase.key) + "   Alt+H", center, y - 28, Scada.TEXT);
                for (int i = seam - 1; i <= seam; i++) {
                    String status = I18n.format(plan.mask(i) < 0 ? "gtie.model.mvMissing" : "gtie.model.mvInstalled");
                    routeLine(
                        plan.sectorName(i) + "   " + point(plan.path.get(i)) + "   " + status,
                        center,
                        i == seam ? y : y - 14,
                        i == seam ? Scada.INCOMING : Scada.TEXT);
                }
                routeLine(I18n.format("gtie.cable.unverified") + "   Shift+H", center, y + 14, LOW);
                return;
            }
            int index = next < 0 ? plan.next(start, phase, i -> true) : next;
            Pos p = plan.path.get(index);
            String item = I18n.format(GalleryRoute.Kind.valueOf(plan.material.name()).material);
            routeLine(plan.name + "   " + item + " × " + plan.missing(phase), center, y - 28, Scada.TEXT);
            String boundary = firstSeam < 0 ? ""
                : "   Alt+H  " + plan.sectorName(firstSeam - 1) + " > " + plan.sectorName(firstSeam);
            routeLine("Ctrl+H   " + I18n.format(phase.key) + boundary, center, y + 14, Scada.INCOMING);
            routeLine(
                (index + 1) + "/" + plan.path.size() + "   " + p.x + " / " + p.y + " / " + p.z,
                center,
                y - 14,
                next < 0 ? LOW : ADD);
            routeLine(I18n.format("gtie.cable.unverified") + "   Shift+H", center, y, LOW);
            if (plan.repairs > 0)
                routeLine(I18n.format("gtie.model.mvRepairs") + " " + plan.repairs, center, y - 42, BLOCKED);
        }

        private void mark(Tessellator mesh, Pos origin, Pos p, int color) {
            if (near(p)) box(mesh, p.x - origin.x, p.y - origin.y, p.z - origin.z, color, true, false);
        }

        void draw(Tessellator mesh, Pos origin) {
            if (floor != null) {
                for (int i = course.visible.nextSetBit(0); i >= 0; i = course.visible.nextSetBit(i + 1)) {
                    Pos p = floor.points.get(i);
                    if (!near(p)) continue;
                    Cell c = floor.targets.get(i);
                    int tint = c == Cell.GLASS ? Scada.INCOMING : c == Cell.GLOW ? LOW : ADD;
                    box(mesh, p.x - origin.x, p.y - origin.y, p.z - origin.z, tint, true, i == next);
                }
                return;
            }
            if (joint >= 0) {
                mark(mesh, origin, plan.endpoint(joint, false), Scada.TEXT);
                mark(mesh, origin, plan.endpoint(joint, true), Scada.INCOMING);
                return;
            }
            if (seam >= 0) {
                mark(mesh, origin, plan.path.get(seam - 1), Scada.TEXT);
                mark(mesh, origin, plan.path.get(seam), Scada.INCOMING);
                return;
            }
            for (int i = 0; i < plan.path.size(); i++) {
                if (!plan.gap(i, phase) || !near(i)) continue;
                Pos p = plan.path.get(i);
                box(mesh, p.x - origin.x, p.y - origin.y, p.z - origin.z, ADD, true, i == next);
            }
        }
    }

    private static final class Guide {

        final EntityPlayer player;
        final World world;
        final PlatformDraft plan;
        final String title;
        final int stage;
        final GalleryRoute route;
        final boolean[][] known;
        private final Survey survey;
        final int[][] tint;
        int[][][] structure;
        final GalleryCopper.Observation copper;
        private GalleryCopper.Observation branch;
        CampusDeck deck;
        CampusFlight flight;
        CampusFacade facade;
        CampusTrimScope scope;
        CampusPaneScope pane;
        CampusGardenScope garden;
        int cranePass;
        CampusFlight.Bill progress, visible;
        CampusTrim.Pass pass = CampusTrim.Pass.ALL;
        boolean held;
        boolean stopped;
        Cell next;
        int nx, ny, nz;
        int ticks, add, done, blocked, low, missing;

        Guide(EntityPlayer player, Survey page, PlatformDraft plan, String title, int stage, GalleryRoute route) {
            this.route = route;
            this.stage = stage;
            this.title = title;
            survey = page;
            copper = GalleryRoute.supports(plan) ? new GalleryCopper.Observation(plan.width) : null;
            this.player = player;
            world = player.worldObj;
            this.plan = plan;
            known = new boolean[plan.width][plan.depth];
            tint = new int[plan.width][plan.depth];
            if (plan.bay != null) {
                structure = new int[plan.width][4][plan.depth];
                return;
            }
            Pos c = plan.corner;
            for (int i = 0; i < plan.width; i++) {
                for (int j = 0; j < plan.depth; j++) {
                    boolean visible = c.y + 2 < page.origin.y + page.height;
                    for (int k = 0; k < 3 && visible; k++) {
                        Cell cell = page.at(c.x - page.origin.x + i, c.y - page.origin.y + k, c.z - page.origin.z + j);
                        visible = cell != Cell.PRIVATE && cell != Cell.UNKNOWN && cell != Cell.UNSUPPORTED;
                    }
                    known[i][j] = visible;
                }
            }
        }

        boolean canFilter() {
            if (stopped || facade == null || facade.trim == null || progress == null) return false;
            if (scope != null) return scope.mixed() || pass != CampusTrim.Pass.ALL;
            int lamps = facade.trim.lamps[facade.choice.phase];
            return lamps > 0 && lamps < facade.points.size();
        }

        private CampusFlight.Bill filtered() {
            if (facade.crane != null) return facade.crane.visible(facade, progress, cranePass);
            if (garden != null) return garden.visible(progress);
            if (pane != null) return pane.visible(progress);
            return scope == null ? facade.trim.visible(progress, facade.choice.phase, pass)
                : scope.visible(progress, pass);
        }

        void filter(Minecraft mc) {
            if (facade == null || pane == null && garden == null && facade.trim == null && facade.crane == null) return;
            boolean key = Keyboard.isKeyDown(Keyboard.KEY_H);
            if (key && !held && mc.currentScreen == null && !stopped && progress != null) {
                if (facade.crane != null) {
                    if (GuiScreen.isCtrlKeyDown() && facade.crane.branch.size > 0)
                        cranePass = cranePass == 5 ? 0 : facade.crane.next(facade, progress, 4);
                    else cranePass = facade.crane.next(facade, progress, cranePass);
                } else if (garden != null) {
                    if (garden.hasParts()
                        && (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)))
                        garden.nextPart(progress);
                    else garden.next(progress, GuiScreen.isCtrlKeyDown());
                } else if (pane != null) pane.next(progress);
                else if (scope != null && GuiScreen.isCtrlKeyDown()) scope.nextSector(progress, pass);
                else if (scope != null
                    && (Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU)))
                    scope.nextRoom(progress, pass);
                else if (canFilter()) pass = scope != null && !scope.mixed() ? CampusTrim.Pass.ALL : pass.next();
                visible = filtered();
            }
            held = key;
        }

        void refresh() {
            if (stopped) return;
            add = done = blocked = low = missing = 0;
            if (flight != null || facade != null) {
                progress = scope != null ? scope.pair.inspect(null, this::surface)
                    : facade != null ? facade.inspect(this::surface, false) : flight.inspect(this::surface, false);
                stopped = progress.issue != CampusDeck.Issue.CLEAR;
                visible = facade != null && facade.desk != null ? facade.desk.visible(progress)
                    : facade != null && facade.crane != null || garden != null
                        || pane != null
                        || scope != null
                        || canFilter() ? filtered() : progress;
                done = progress.done;
                add = progress.missing.size();
                return;
            }
            if (plan.bay != null) {
                refreshBay();
                return;
            }
            for (int i = 0; i < plan.width; i++) {
                for (int j = 0; j < plan.depth; j++) {
                    int color = known[i][j] ? inspect(plan.corner.x + i, plan.corner.y, plan.corner.z + j) : 0;
                    tint[i][j] = color;
                    if (color == ADD) {
                        if (deck != null && (add == 0 || deck.index(i, j) < deck.index(nx, nz))) {
                            nx = i;
                            nz = j;
                        }
                        add++;
                    } else if (color == DONE) done++;
                    else if (color == BLOCKED) blocked++;
                    else if (color == LOW) low++;
                    else missing++;
                }
            }
            stopped = deck != null && missing + low + blocked > 0;
        }

        // A bay is only projected after the server has checked every cell and its service margin.
        private void refreshBay() {
            Pos c = plan.corner;
            next = null;
            if (route != null) {
                checkEnd(1, route.leftTop, route.left);
                checkEnd(plan.width - 2, route.rightTop, route.right);
            }
            for (int y = 0; y < 4; y++) {
                for (int x = -1; x <= plan.width; x++) {
                    for (int z = -1; z <= plan.depth; z++) {
                        int wx = c.x + x, wz = c.z + z, wy = c.y + y;
                        Chunk chunk = world.getChunkFromChunkCoords(wx >> 4, wz >> 4);
                        if (chunk == null || chunk instanceof EmptyChunk || !chunk.isChunkLoaded) {
                            missing++;
                            continue;
                        }
                        Block block = chunk.getBlock(wx & 15, wy, wz & 15);
                        Cell now = Survey.surface(block, chunk.getBlockMetadata(wx & 15, wy, wz & 15));
                        if (GalleryRoute.duct(plan, x, y, z)) {
                            int code = survey.code(wx - survey.origin.x, wy - survey.origin.y, wz - survey.origin.z);
                            if (GalleryRoute.glass(code)) {
                                Object tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
                                if (!cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")
                                    || !GalleryDrive.visible(tile, code)) missing++;
                                continue;
                            }
                            if (GalleryCopper.present(code) || GalleryWater.pipe(code) || GalleryItems.pipe(code)) {
                                // Client occupancy can invalidate a quote, never grant new credit.
                                Object tile = chunk.chunkTileEntityMap.get(new ChunkPosition(wx & 15, wy, wz & 15));
                                if (block != GregTechAPI.sBlockMachines || !(tile instanceof BaseMetaPipeEntity)
                                    || !matchesPipe((BaseMetaPipeEntity) tile, code, x, y)) missing++;
                                continue;
                            }
                        }
                        if (plan.bay.control() && (block == GtieMod.terminal || block == GtieMod.dataCable)) {
                            // Only the server may accept a newly installed endpoint. Never read client tile data.
                            Cell checked = survey.at(wx - survey.origin.x, wy - survey.origin.y, wz - survey.origin.z);
                            if (checked != (block == GtieMod.terminal ? Cell.TERMINAL : Cell.CABLE)) {
                                missing++;
                                continue;
                            }
                            now = checked;
                        }
                        if (x < 0 || x == plan.width || z < 0 || z == plan.depth) {
                            if (!plan.bay.marginClear(plan, x, y, z, now)) low++;
                            continue;
                        }
                        Cell target = plan.bay.target(plan, x, y, z);
                        if (route != null || stage >= 0 && x / 3 != stage) {
                            // Changes along a run or in another bay require a fresh server survey.
                            if (now != survey.at(wx - survey.origin.x, wy - survey.origin.y, wz - survey.origin.z))
                                missing++;
                            continue;
                        }
                        int color = 0;
                        if (now == target) {
                            if (target != Cell.AIR) {
                                done++;
                                color = DONE;
                            }
                        } else if (now != Cell.AIR) {
                            if (target == Cell.AIR) low++;
                            else blocked++;
                            color = BLOCKED;
                        } else {
                            add++;
                            color = WorkshopBay.color(target);
                            if (next == null) {
                                next = target;
                                nx = x;
                                ny = y;
                                nz = z;
                            }
                        }
                        structure[x][y][z] = color;
                    }
                }
            }
        }

        // Only check occupancy here. The local guide cannot certify an electrical or ME connection.
        private boolean matchesPipe(BaseMetaPipeEntity pipe, int code, int x, int y) {
            if (pipe.isInvalid()) return false;
            if (GalleryItems.pipe(code)) return pipe.getMetaTileID() == GalleryItems.ID
                && (pipe.getConnections() & 63) == GalleryItems.connections(code);
            if (GalleryWater.pipe(code)) return pipe.getMetaTileID() == GalleryWater.ID
                && (pipe.getConnections() & 63) == GalleryWater.connections(code);
            return pipe.getMetaTileID() == GalleryCopper.ID && copper.stable(x, y, pipe.getConnections(), code);
        }

        private void checkEnd(int column, boolean top, GalleryRoute.Contact contact) {
            int x = plan.corner.x + column, z = plan.corner.z + plan.depth - 1;
            int y = plan.corner.y + (top ? 4 : -1);
            Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
            if (chunk == null || chunk instanceof EmptyChunk
                || !chunk.isChunkLoaded
                || (chunk.getBlock(x & 15, y, z & 15) == Blocks.air) != (contact == GalleryRoute.Contact.OPEN))
                missing++;
        }

        String section(int number) {
            String prefix = title.isEmpty()
                ? I18n.format(
                    plan.bay.control() ? "gtie.plan.post" : plan.bay.gallery() ? "gtie.plan.gallery" : "gtie.plan.bay")
                : title;
            return prefix + "  " + number + "/" + plan.width / 3;
        }

        String bayHint() {
            if (missing > 0) return I18n.format("gtie.plan.refused");
            if (low + blocked > 0) return I18n.format("gtie.plan.shift");
            if (next == null && stage >= 0) return I18n.format("gtie.plan.resurvey");
            if (next == null) return I18n.format(plan.bay.control() ? "gtie.plan.inspect" : "gtie.plan.ready");
            Pos c = plan.corner;
            return I18n.format("gtie.plan." + WorkshopBay.key(next)) + "  "
                + (c.x + nx)
                + " / "
                + (c.y + ny)
                + " / "
                + (c.z + nz)
                + "   "
                + I18n.format("gtie.plan.guide");
        }

        // WorldClient supplies EmptyChunk for missing chunks. Never instantiate tiles.
        private int surface(Pos pos) {
            Chunk chunk = world.getChunkFromChunkCoords(pos.x >> 4, pos.z >> 4);
            if (chunk == null || chunk instanceof EmptyChunk || !chunk.isChunkLoaded) return Cell.UNKNOWN.ordinal();
            int x = pos.x & 15, z = pos.z & 15;
            Block block = chunk.getBlock(x, pos.y, z);
            int meta = chunk.getBlockMetadata(x, pos.y, z);
            if (facade != null && facade.crane != null && facade.crane.branch.size > 0) {
                int code = facade.snapshot(pos);
                if (GalleryCopper.present(code)) {
                    // Only corroborate the server's previously accepted cable. A new tile needs a fresh survey.
                    Object tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x, pos.y, z));
                    if (block != GregTechAPI.sBlockMachines || !(tile instanceof BaseMetaPipeEntity))
                        return Cell.UNSUPPORTED.ordinal();
                    BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) tile;
                    if (branch == null) branch = new GalleryCopper.Observation(facade.crane.length);
                    int b = facade.crane.west ? pos.x - facade.x : pos.z - facade.z;
                    return !pipe.isInvalid() && pipe.getMetaTileID() == GalleryCopper.ID
                        && branch.stable(b, pos.y - facade.room.y, pipe.getConnections(), code) ? code
                            : Cell.UNSUPPORTED.ordinal();
                }
            }
            if (facade != null && block.hasTileEntity(meta)) return Cell.UNSUPPORTED.ordinal();
            return Survey.surface(block, meta)
                .ordinal();
        }

        private int inspect(int x, int y, int z) {
            Chunk chunk = world.getChunkFromChunkCoords(x >> 4, z >> 4);
            if (chunk == null || chunk instanceof EmptyChunk || !chunk.isChunkLoaded) return 0;
            x &= 15;
            z &= 15;
            if (deck != null && !CampusDeck
                .support(Survey.surface(chunk.getBlock(x, y - 1, z), chunk.getBlockMetadata(x, y - 1, z))))
                return BLOCKED;
            Block floor = chunk.getBlock(x, y, z);
            if (floor != Blocks.air && Survey.surface(floor, chunk.getBlockMetadata(x, y, z)) != plan.finish.cell)
                return BLOCKED;
            if (chunk.getBlock(x, y + 1, z) != Blocks.air || chunk.getBlock(x, y + 2, z) != Blocks.air) return LOW;
            return floor == Blocks.air ? ADD : DONE;
        }
    }

    @SubscribeEvent
    public void update(TickEvent.ClientTickEvent tick) {
        if (tick.phase != TickEvent.Phase.END) return;
        Runnable start = pending;
        if (start != null) {
            pending = null;
            start.run();
        }
        if (shaft != null && !shaft.keep(Minecraft.getMinecraft())) shaft = null;
        if (active == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        Pos c = active.plan.corner;
        if (mc.thePlayer != active.player || mc.theWorld != active.world
            || !active.player.isEntityAlive()
            || active.player.dimension != c.dimension
            || active.ticks >= 6000
            || active.player.getDistanceSq(c.x + active.plan.width * .5, c.y, c.z + active.plan.depth * .5) > 64 * 64
            || mc.currentScreen == null && active.player.isSneaking() && Keyboard.isKeyDown(Keyboard.KEY_H))
            active = null;
        else {
            active.filter(mc);
            if (active.ticks++ % 10 == 0) active.refresh();
        }
    }

    @SubscribeEvent
    public void legend(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL || Minecraft.getMinecraft().currentScreen != null)
            return;
        if (shaft != null) {
            shaft.legend(event);
            return;
        }
        if (active == null) return;
        if (active.route != null) {
            routeLegend(event);
            return;
        }
        if (active.flight != null || active.facade != null) {
            flightLegend(event);
            return;
        }
        String stats = I18n
            .format("gtie.plan.hud", active.add, active.done, active.blocked, active.low, active.missing);
        int x = (event.resolution.getScaledWidth() - Scada.width(stats)) / 2;
        int y = event.resolution.getScaledHeight() - 74;
        Gui.drawRect(x - 4, y - 3, x + Scada.width(stats) + 4, y + 11, 0xd50b1c22);
        Scada.text(stats, x, y, Scada.TEXT);
        String finish = active.plan.bay == null ? I18n.format("gtie.plan." + active.plan.finish.key) : active.bayHint();
        int left = (event.resolution.getScaledWidth() - Scada.width(finish)) / 2;
        Gui.drawRect(left - 4, y - 16, left + Scada.width(finish) + 4, y - 3, 0xd50b1c22);
        Scada.text(finish, left, y - 14, Scada.ACTION);
        if (active.deck != null) {
            int center = event.resolution.getScaledWidth() / 2;
            Pos c = active.plan.corner;
            CampusDeck deck = active.deck;
            String target = active.stopped ? I18n.format("gtie.deck.retry")
                : active.add == 0 ? I18n.format("gtie.deck.complete")
                    : CampusPlan.label(deck.sector(deck.index(active.nx, active.nz) / 2)) + "   "
                        + (c.x + active.nx)
                        + " / "
                        + c.y
                        + " / "
                        + (c.z + active.nz);
            routeLine(Scada.fit(active.title, 76) + "   " + target, center, y - 27, active.stopped ? BLOCKED : ADD);
        }
        if (active.structure != null && active.next != null && active.missing + active.low + active.blocked == 0) {
            String section = active.section(active.nx / 3 + 1);
            int start = (event.resolution.getScaledWidth() - Scada.width(section)) / 2;
            Gui.drawRect(start - 4, y - 29, start + Scada.width(section) + 4, y - 16, Scada.SURFACE);
            Scada.text(section, start, y - 27, Scada.TEXT);
        }
    }

    private void routeLegend(RenderGameOverlayEvent.Post event) {
        GalleryRoute route = active.route;
        Pos c = active.plan.corner;
        int z = c.z + active.plan.depth - 1;
        int center = event.resolution.getScaledWidth() / 2;
        int y = event.resolution.getScaledHeight() - 74;
        String cable = I18n.format(route.kind.material);
        if (active.missing + active.low > 0) {
            routeLine(I18n.format("gtie.plan.resurvey"), center, y, BLOCKED);
            return;
        }
        routeLine(cable + " × " + route.remaining() + "    " + I18n.format("gtie.cable.unverified"), center, y, LOW);
        if (route.repairs() > 0)
            routeLine(I18n.format("gtie.cable.repair") + " " + route.repairs(), center, y - 42, BLOCKED);
        routeLine("A   " + (c.x + 1) + " / " + (c.y + (route.leftTop ? 4 : -1)) + " / " + z, center, y - 28, ADD);
        routeLine(
            "B   " + (c.x + active.plan.width - 2) + " / " + (c.y + (route.rightTop ? 4 : -1)) + " / " + z,
            center,
            y - 14,
            DONE);
    }

    private static void routeLine(String text, int center, int y, int color) {
        int half = Scada.width(text) / 2;
        Gui.drawRect(center - half - 4, y - 3, center + half + 5, y + 11, Scada.SURFACE);
        Scada.text(text, center - half, y, color | 0xff000000);
    }

    private void flightLegend(RenderGameOverlayEvent.Post event) {
        CampusFlight.Bill b = active.visible;
        if (b == null) return;
        int center = event.resolution.getScaledWidth() / 2, y = event.resolution.getScaledHeight() - 74;
        String side = active.scope != null ? I18n.format("gtie.model.cutList")
            : active.facade != null ? I18n.format("gtie.facade." + active.facade.choice.section.key)
                : active.flight.choice.east ? "F6" : "D6";
        String next;
        Pos pos = b.problem;
        if (active.stopped && active.facade != null && b.issue == CampusDeck.Issue.FLOOR)
            next = I18n.format("gtie.facade.occupied");
        else if (active.stopped && active.facade != null && b.issue == CampusDeck.Issue.ANCHOR)
            next = I18n.format("gtie.facade.rim");
        else if (active.stopped) next = CampusDeckView.problem(b.issue);
        else if (b.missing.isEmpty()) next = active.progress.missing.isEmpty() ? I18n.format("gtie.deck.complete")
            : I18n.format(
                active.scope == null && active.pane == null
                    && active.garden == null
                    && (active.facade == null || active.facade.crane == null) ? "gtie.model.trimPassDone"
                        : "gtie.model.pairDone",
                active.progress.missing.size());
        else {
            CampusFlight.Point point = b.missing.get(0);
            pos = point.pos;
            next = point.copper ? I18n.format("gtie.cable.copper")
                : point.stair()
                    ? I18n.format("gtie.flight.steps") + "  "
                        + I18n.format(point.target == Cell.STEPS_SOUTH ? "gtie.model.south" : "gtie.model.northView")
                    : I18n.format("gtie.plan." + WorkshopBay.key(point.target));
        }
        if (active.facade != null && active.facade.desk != null
            && active.facade.desk.both
            && !active.stopped
            && !b.missing.isEmpty()) {
            CampusDesk.Stage stage = active.facade.desk.stage(b.missing.get(0));
            side = I18n.format(stage.side == 0 ? "gtie.model.benchNorth" : "gtie.model.benchSouth");
            routeLine(
                I18n.format("gtie.model.deskTotal") + "  "
                    + active.progress.done
                    + " / "
                    + active.facade.points.size()
                    + "    +"
                    + active.progress.missing.size(),
                center,
                y - 39,
                Scada.INCOMING);
        }
        if (active.facade != null && active.facade.crane != null && !active.stopped) {
            if (active.facade.crane.branch.size > 0)
                routeLine(I18n.format("gtie.model.branchSurvey"), center, y - 52, Scada.MUTED);
            routeLine(
                "H  " + I18n.format("gtie.model.cranePass" + active.cranePass)
                    + "    "
                    + active.progress.done
                    + "/"
                    + active.facade.points.size(),
                center,
                y - 39,
                Scada.INCOMING);
        }
        if (active.garden != null && !active.stopped) {
            int sector = active.garden.sector(), height = active.garden.height();
            String area = sector < 0 ? I18n.format("gtie.model.cutAll") : CampusPlan.label(sector);
            String course = height < 0 ? "*" : Integer.toString(height);
            if (active.garden.hasParts()) routeLine(
                "Alt+H  " + I18n.format("gtie.model." + active.garden.partKey()),
                center,
                y - 52,
                Scada.INCOMING);
            routeLine(
                "Ctrl+H  " + area
                    + "    H  Y "
                    + course
                    + "    "
                    + active.progress.done
                    + "/"
                    + active.facade.points.size(),
                center,
                y - 39,
                Scada.INCOMING);
        }
        if (active.pane != null && !active.stopped) {
            int s = active.pane.section();
            String area = s < 0 ? I18n.format("gtie.model.paneBand") : I18n.format("gtie.model.paneNumber", s + 1);
            routeLine("#" + active.facade.room.number + "   " + area + "   H >", center, y - 39, Scada.INCOMING);
        }
        if (active.scope != null && !active.stopped) {
            CampusTrimScope scope = active.scope;
            String area = scope.sector() < 0 ? I18n.format("gtie.model.cutAll") : CampusPlan.label(scope.sector());
            String room = scope.room() == null ? I18n.format("gtie.model.pairBoth")
                : CampusDirectoryView.address(scope.room());
            routeLine("Ctrl+H  " + area + "    Alt+H  " + room, center, y - 39, Scada.INCOMING);
        }
        if (pos != null && active.facade != null)
            side += " " + CampusPlan.label(active.facade.plan.sector(pos.x, pos.z));
        if (pos != null) routeLine(side + "   " + pos.x + " / " + pos.y + " / " + pos.z, center, y - 26, Scada.TEXT);
        routeLine(next, center, y - 13, active.stopped ? BLOCKED : ADD);
        String status = active.stopped ? I18n.format("gtie.deck.retry")
            : I18n.format(
                "gtie.deck.done") + " " + b.done + " / " + (b.done + b.missing.size()) + "    +" + b.missing.size();
        if (active.canFilter()) status += "   " + I18n.format("gtie.model." + active.pass.key) + " H >";
        routeLine(status + "    Shift+H", center, y, Scada.TEXT);
    }

    private void drawFlight(Tessellator mesh) {
        if (active.visible == null || active.visible.missing.isEmpty()) return;
        CampusFlight.Point first = active.visible.missing.get(0);
        Pos c = active.plan.corner;
        boolean shell = active.facade != null && active.facade.shell != null;
        int drawn = 0;
        for (CampusFlight.Point p : active.visible.missing) {
            if ((shell || active.scope != null) && drawn >= 96) break;
            if (active.player.isSneaking() && p.pos.y != first.pos.y) continue;
            drawn++;
            int x = p.pos.x - c.x, y = p.pos.y - c.y, z = p.pos.z - c.z;
            if (p.stair()) {
                stairs(mesh, x, y, z, p.target == Cell.STEPS_SOUTH, true, LOW, p == first);
            } else box(
                mesh,
                x,
                y,
                z,
                p.copper ? 0xf59852 : p.target == Cell.GLASS ? 0x7daeff : p.target == Cell.GLOW ? LOW : ADD,
                true,
                p == first);
        }
    }

    private void drawRoute(Tessellator mesh) {
        GalleryRoute route = active.route;
        int z = active.plan.depth - 1;
        int end = active.plan.width - 2;
        int color = route.kind == GalleryRoute.Kind.ITEMS ? 0x6eeab1
            : route.kind == GalleryRoute.Kind.WATER ? 0x52c5ff : route.kind == GalleryRoute.Kind.ME ? 0xcf95ff : LOW;
        for (int x = 1; x <= end; x++) for (int y = 0; y < 4; y++) {
            if (!route.contains(active.plan, x, y, z)) continue;
            if (route.placed(x, y)) {
                if (route.reconnect(x, y)) box(mesh, x, y, z, BLOCKED, true, false);
                continue;
            }
            int tint = x == 1 && y == (route.leftTop ? 3 : 0) ? ADD
                : x == end && y == (route.rightTop ? 3 : 0) ? DONE : color;
            box(mesh, x, y, z, tint, true, false);
            mesh.setColorRGBA_I(color, 255);
            for (int side = 0; side < 2; side++) {
                ForgeDirection face = route.toward(active.plan, x, y, side == 1);
                line(mesh, x + .5, y + .5, z + .5, x + .5 + .5 * face.offsetX, y + .5 + .5 * face.offsetY, z + .5);
            }
        }
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent event) {
        if (shaft != null) {
            if (shaft.stopped || shaft.next < 0 || Minecraft.getMinecraft().currentScreen != null) return;
        } else {
            if (active == null || active.stopped || active.structure != null && active.missing > 0) return;
            if (active.route != null && active.low > 0) return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        Entity eye = mc.renderViewEntity;
        if (eye == null || eye.worldObj != (shaft == null ? active.world : shaft.world) || mc.gameSettings.hideGUI)
            return;
        Pos c = shaft == null ? active.plan.corner : shaft.origin;
        GL11.glPushMatrix();
        GL11.glPushAttrib(
            GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
                | GL11.GL_DEPTH_BUFFER_BIT
                | GL11.GL_COLOR_BUFFER_BIT
                | GL11.GL_LINE_BIT
                | GL11.GL_TEXTURE_BIT
                | GL11.GL_TRANSFORM_BIT);
        try {
            GL11.glTranslated(
                c.x - eye.lastTickPosX - (eye.posX - eye.lastTickPosX) * event.partialTicks,
                c.y - eye.lastTickPosY - (eye.posY - eye.lastTickPosY) * event.partialTicks,
                c.z - eye.lastTickPosZ - (eye.posZ - eye.lastTickPosZ) * event.partialTicks);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDisable(GL11.GL_LIGHTING);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glEnable(GL11.GL_DEPTH_TEST);
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            GL11.glLineWidth(2);
            Tessellator mesh = Tessellator.instance;
            mesh.startDrawing(GL11.GL_LINES);
            if (shaft != null) {
                shaft.draw(mesh, c);
                mesh.draw();
                return;
            }
            if (active.route != null) {
                drawRoute(mesh);
                mesh.draw();
                return;
            }
            if (active.flight != null || active.facade != null) {
                drawFlight(mesh);
                mesh.draw();
                return;
            }
            for (int x = 0; x < active.plan.width; x++) {
                if (active.stage >= 0 && x / 3 != active.stage) continue;
                for (int z = 0; z < active.plan.depth; z++) {
                    if (active.structure == null) {
                        if (active.deck != null && active.tint[x][z] != ADD) continue;
                        box(
                            mesh,
                            x,
                            0,
                            z,
                            active.tint[x][z],
                            false,
                            active.deck != null && x == active.nx && z == active.nz);
                    } else for (int y = 0; y < 4; y++) {
                        boolean highlight = active.next != null && x == active.nx && y == active.ny && z == active.nz;
                        if (mc.thePlayer.isSneaking() && active.next != null
                            && active.low + active.blocked == 0
                            && y != active.ny) continue;
                        int color = active.structure[x][y][z];
                        if (active.plan.bay.gallery() && color != BLOCKED && color != DONE) {
                            if (Gallery.shaft(active.plan, x, z)) {
                                mesh.setColorRGBA_I(0xffc34f, 185);
                                for (int i = 0; i < 4; i++) {
                                    double a = x + ((i & 1) == 0 ? .12 : .88);
                                    double b = z + (i < 2 ? .12 : .88);
                                    line(mesh, a, y + .1, b, a, y + .9, b);
                                }
                                continue;
                            }
                            Cell part = Gallery.target(active.plan, x, y, z);
                            if (Gallery.stair(part)) {
                                stairs(mesh, x, y, z, part == Cell.STEPS_EAST, false, color, highlight);
                                continue;
                            }
                        }
                        box(mesh, x, y, z, color, true, highlight);
                    }
                }
            }
            mesh.draw();
            if (active.structure != null && !active.player.isSneaking() && !mc.gameSettings.hideGUI) {
                GL11.glEnable(GL11.GL_TEXTURE_2D);
                if (active.stage >= 0) label(active, active.stage);
                else for (int i = 0; i < active.plan.width / 3; i++) label(active, i);
            }
        } finally {
            GL11.glPopAttrib();
            GL11.glPopMatrix();
        }
    }

    // Depth-tested local signs just above each color band. No sign tiles, no server writes.
    private static void label(Guide guide, int index) {
        String text = guide.section(index + 1);
        int half = Scada.width(text) / 2;
        double scale = Math.min(.022, 2.6 / (half * 2 + 10));
        GL11.glPushMatrix();
        try {
            GL11.glTranslated(
                index * 3 + 1.5,
                4.23,
                guide.plan.bay.control() ? ControlWalk.panelZ(guide.plan) + .5
                    : guide.plan.bay.gallery() ? Gallery.rail(guide.plan) * .5 + .5
                        : guide.plan.bay.option(WorkshopBay.FACE) ? guide.plan.depth - .5 : .5);
            GL11.glRotatef(-RenderManager.instance.playerViewY, 0, 1, 0);
            GL11.glRotatef(RenderManager.instance.playerViewX, 1, 0, 0);
            GL11.glScaled(-scale, -scale, scale);
            Gui.drawRect(-half - 4, -7, half + 4, 7, Scada.CANVAS);
            Scada.text(text, -half, -4, Scada.ACTION);
        } finally {
            GL11.glPopMatrix();
        }
    }

    private static void stairs(Tessellator mesh, int x, int y, int z, boolean positive, boolean alongZ, int color,
        boolean highlight) {
        mesh.setColorRGBA_I(highlight ? 0xffffff : color, highlight ? 255 : 220);
        int axis = alongZ ? z : x;
        double foot = axis + (positive ? .035 : .965), top = axis + (positive ? .965 : .035);
        double[] side = { foot, foot, axis + .5, axis + .5, top, top };
        double[] height = { .035, .5, .5, 1.015, 1.015, .035 };
        for (int i = 0; i < side.length; i++) {
            int j = (i + 1) % side.length;
            if (alongZ) line(mesh, x + .035, y + height[i], side[i], x + .965, y + height[i], side[i]);
            else line(mesh, side[i], y + height[i], z + .035, side[i], y + height[i], z + .965);
            for (int k = 0; k < 2; k++) {
                double edge = (alongZ ? x : z) + (k == 0 ? .035 : .965);
                if (alongZ) line(mesh, edge, y + height[i], side[i], edge, y + height[j], side[j]);
                else line(mesh, side[i], y + height[i], edge, side[j], y + height[j], edge);
            }
        }
    }

    private static void box(Tessellator mesh, int x, int y, int z, int color, boolean bay, boolean highlight) {
        if (color == 0) return;
        mesh.setColorRGBA_I(highlight ? 0xffffff : color, highlight || color == BLOCKED ? 255 : bay ? 162 : 220);
        for (int side = 0; side < 2; side++) {
            double edge = side == 0 ? .035 : .965;
            line(mesh, x + edge, y + 1.015, z + .035, x + edge, y + 1.015, z + .965);
            line(mesh, x + .035, y + 1.015, z + edge, x + .965, y + 1.015, z + edge);
            if (color == ADD || bay && color != DONE) {
                line(mesh, x + edge, y + .035, z + .035, x + edge, y + .035, z + .965);
                line(mesh, x + .035, y + .035, z + edge, x + .965, y + .035, z + edge);
                line(mesh, x + edge, y + .035, z + .035, x + edge, y + 1.015, z + .035);
                line(mesh, x + edge, y + .035, z + .965, x + edge, y + 1.015, z + .965);
            }
            if (highlight || color == BLOCKED || color == LOW)
                line(mesh, x + edge, y + 1.015, z + .035, x + 1 - edge, y + 1.015, z + .965);
        }
    }

    private static void line(Tessellator mesh, double x, double y, double z, double endX, double endY, double endZ) {
        mesh.addVertex(x, y, z);
        mesh.addVertex(endX, endY, endZ);
    }
}
