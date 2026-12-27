package com.gtie.forge;

import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.Survey.Cell;

import gregtech.api.enums.MetaTileEntityIDs;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicBatteryBuffer;

/** A single manual run inside a saved bridge. No routing across unsurveyed boundaries or assumed grid capacity. */
final class GalleryRoute {

    // Survey codes 24..27 preserve the active bit of a downward/upward MV source. 28..30 are ME faces.
    static final int FEED = 24, DRIVE = 27;
    // Pinned GT5 cableGt01Copper. PowerSmoke checks all three properties on the actual cable.
    static final int VOLTAGE = 128, AMPS = 1, LOSS = 2;

    enum Kind {

        MV("eu", "copper"),
        ME("me", "glass"),
        WATER("water", "bronze"),
        ITEMS("items", "tin");

        final String label, material;

        Kind(String label, String material) {
            this.label = "gtie.cable." + label;
            this.material = "gtie.cable." + material;
        }
    }

    enum Contact {
        OPEN,
        SOURCE,
        LOAD,
        ME,
        TANK,
        BATH,
        SEND,
        RECEIVE,
        BLOCKED,
        UNKNOWN
    }

    final Kind kind;
    final boolean leftTop, rightTop;
    final Contact left, right;
    final int length;
    final String problem;

    // The largest bay is 15 × 4 cells in this plane. Keep material and disconnected ends separate.
    private long installed, loose;

    private static long mark(int x, int y) {
        return 1L << (4 * x + y);
    }

    int remaining() {
        return problem == null ? length - Long.bitCount(installed) : 0;
    }

    boolean placed(int x, int y) {
        return (installed & mark(x, y)) != 0;
    }

    boolean reconnect(int x, int y) {
        return (loose & mark(x, y)) != 0;
    }

    int repairs() {
        return Long.bitCount(loose);
    }

    static boolean supports(PlatformDraft plan) {
        return plan != null && plan.bay != null && plan.bay.gallery() && plan.bay.option(WorkshopBay.FACE);
    }

    static boolean duct(PlatformDraft plan, int x, int y, int z) {
        return GalleryRoute.supports(plan) && z == plan.depth - 1
            && x >= 1
            && x <= plan.width - 2
            && (y == 0 || y > 0 && y <= 3 && Gallery.shaft(plan, x, z));
    }

    // Unsigned survey codes 232..247 compress only the bridge plane (D U W E).
    private static final int GLASS = GalleryCopper.BASE + 64;

    static boolean glass(int code) {
        return code >= GLASS && code < GLASS + 16;
    }

    static boolean conduit(int code) {
        return GalleryCopper.present(code) || glass(code) || GalleryWater.pipe(code) || GalleryItems.pipe(code);
    }

    static int encodeGlass(int mask) {
        if ((mask & ~0x33) != 0) return Cell.UNSUPPORTED.ordinal();
        return GLASS + ((mask & 3) | ((mask & 48) >> 2));
    }

    static int connections(int code) {
        if (GalleryCopper.present(code)) return code - GalleryCopper.BASE;
        if (GalleryWater.pipe(code)) return GalleryWater.connections(code);
        if (GalleryItems.pipe(code)) return GalleryItems.connections(code);
        int faces = code - GLASS;
        return (faces & 3) | ((faces & 12) << 2);
    }

    static boolean supply(int code) {
        return code >= FEED && code < FEED + 4;
    }

    static boolean drive(int code) {
        return code > DRIVE && code <= DRIVE + 3;
    }

    static int supply(BaseMetaTileEntity host, Cell state) {
        if (host.getMetaTileID() == MetaTileEntityIDs.CHEST_BUFFER_LV.ID) return GalleryItems.contact(host, state);
        if (host.getMetaTileID() == MetaTileEntityIDs.SUPER_TANK_LV.ID) return GalleryWater.source(host, state);
        ForgeDirection face = host.getFrontFacing();
        if (host.getMetaTileID() != MetaTileEntityIDs.BATTERY_BUFFER_1_BY_1_MV.ID
            || !(host.getMetaTileEntity() instanceof MTEBasicBatteryBuffer)
            || face == null
            || face.offsetY == 0
            || host.getTimer() <= 20
            || host.hasCoverAtSide(face)
            || host.getOutputVoltage() != VOLTAGE
            || !host.outputsEnergyTo(face, false)) return state.ordinal();
        return FEED + (face == ForgeDirection.UP ? 2 : 0) + (state == Cell.ACTIVE ? 1 : 0);
    }

    static boolean load(BaseMetaTileEntity host) {
        return MvLineMeter.supportedLoad(host.getMetaTileID()) && host.getTimer() > 20
            && host.getInputVoltage() == VOLTAGE
            && host.getFrontFacing().offsetY == 0
            && !host.hasCoverAtSide(ForgeDirection.UP)
            && !host.hasCoverAtSide(ForgeDirection.DOWN)
            && host.inputEnergyFrom(ForgeDirection.UP, false)
            && host.inputEnergyFrom(ForgeDirection.DOWN, false);
    }

    GalleryRoute(Survey page, PlatformDraft plan, WorkshopBay.Bill bill, Kind kind, boolean leftTop, boolean rightTop) {
        this.kind = kind;
        this.leftTop = leftTop;
        this.rightTop = rightTop;
        if (!supports(plan) || !bill.clear()) {
            left = right = Contact.UNKNOWN;
            problem = "refused";
            length = 0;
            return;
        }
        left = contact(page, plan, 1, leftTop);
        right = contact(page, plan, plan.width - 2, rightTop);
        if (bill.ductPort) problem = "protected";
        else if (left == Contact.UNKNOWN || right == Contact.UNKNOWN) problem = "extend";
        else if (left == Contact.BLOCKED || right == Contact.BLOCKED) problem = "change";
        else if (kind == Kind.WATER
            && !(left == Contact.TANK && right == Contact.BATH || left == Contact.BATH && right == Contact.TANK))
            problem = "water_pair";
        else if (kind == Kind.ITEMS
            && !(left == Contact.SEND && right == Contact.RECEIVE || left == Contact.RECEIVE && right == Contact.SEND))
            problem = "item_pair";
        else if (kind == Kind.MV && left == right && left != Contact.OPEN) problem = "pair";
        else problem = inspect(page, plan);
        length = problem == null ? plan.width - 2 + (leftTop ? 3 : 0) + (rightTop ? 3 : 0) : 0;
    }

    // A cable pointing at an empty planned cell is fine. Never count an off-axis branch,
    // an unused riser or a different material as part of a proposed run.
    private String inspect(Survey page, PlatformDraft plan) {
        int end = plan.width - 2, z = plan.depth - 1;
        int ox = plan.corner.x - page.origin.x, oy = plan.corner.y - page.origin.y;
        int pz = plan.corner.z - page.origin.z + z;
        for (int x = 1; x <= end; x++) for (int y = 0; y <= 3; y++) {
            int code = page.code(ox + x, oy + y, pz);
            if (!conduit(code)) continue;
            if (kind != Kind.MV && GalleryCopper.present(code)) return "occupied";
            if (kind != Kind.ME && glass(code)) return "glass_here";
            if (kind != Kind.WATER && GalleryWater.pipe(code)) return "pipe_here";
            if (kind != Kind.ITEMS && GalleryItems.pipe(code)) return "tin_here";
            if (y > 0 && !(x == 1 ? leftTop : rightTop)) return "height";
            ForgeDirection a = toward(plan, x, y, false), b = toward(plan, x, y, true);
            int mask = connections(code);
            if ((mask & ~(GalleryCopper.bit(a) | GalleryCopper.bit(b))) != 0) return "branch";
            installed |= mark(x, y);
            if (detached(page, ox + x, oy + y, pz, a, mask) || detached(page, ox + x, oy + y, pz, b, mask)) {
                if (kind == Kind.WATER || kind == Kind.ITEMS) return "disconnected";
                loose |= mark(x, y);
            }
        }
        return null;
    }

    ForgeDirection toward(PlatformDraft plan, int x, int y, boolean rightEnd) {
        int end = rightEnd ? plan.width - 2 : 1;
        if (x == end) return (rightEnd ? rightTop : leftTop) ? ForgeDirection.UP : ForgeDirection.DOWN;
        if (y > 0) return ForgeDirection.DOWN;
        return rightEnd ? ForgeDirection.EAST : ForgeDirection.WEST;
    }

    // The bill and contact checks guarantee a known neighbor on both sides of this run.
    private static boolean detached(Survey page, int x, int y, int z, ForgeDirection side, int mask) {
        return (mask & GalleryCopper.bit(side)) == 0
            && page.code(x + side.offsetX, y + side.offsetY, z) != Cell.AIR.ordinal();
    }

    private Contact contact(Survey page, PlatformDraft plan, int x, boolean top) {
        Pos c = plan.corner;
        int y = c.y - page.origin.y + (top ? 4 : -1);
        if (y < 0 || y >= page.height) return Contact.UNKNOWN;
        int code = page.code(c.x - page.origin.x + x, y, c.z - page.origin.z + plan.depth - 1);
        if (code == Cell.AIR.ordinal()) return Contact.OPEN;
        if (kind == Kind.ITEMS) {
            if ((code & ~1) == GalleryItems.INLET) return Contact.RECEIVE;
            return (code & ~1) == (top ? GalleryItems.DOWN : GalleryItems.UP) ? Contact.SEND : Contact.BLOCKED;
        }
        if (kind == Kind.WATER) {
            if (GalleryWater.tank(code) && (code < GalleryWater.TANK + 2) == top) return Contact.TANK;
            return MachineFaces.bath(code) ? Contact.BATH : Contact.BLOCKED;
        }
        if (drive(code)) return kind == Kind.ME && ((code - DRIVE) & (top ? 1 : 2)) != 0 ? Contact.ME : Contact.BLOCKED;
        if (supply(code)) return kind == Kind.MV && (code < FEED + 2) == top ? Contact.SOURCE : Contact.BLOCKED;
        if (MachineFaces.verticalMv(code) && kind == Kind.MV) return Contact.LOAD;
        return Contact.BLOCKED;
    }

    // The two elbows are included once in the horizontal span.
    boolean contains(PlatformDraft plan, int x, int y, int z) {
        return problem == null && duct(plan, x, y, z) && (y == 0 || (x == 1 ? leftTop : rightTop));
    }

    int loss() {
        if (problem != null || kind != Kind.MV) throw new IllegalStateException();
        return length * LOSS;
    }
}
