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

    enum Contact {
        OPEN,
        SOURCE,
        LOAD,
        ME,
        BLOCKED,
        UNKNOWN
    }

    final boolean me, leftTop, rightTop;
    final Contact left, right;
    final int length;
    final String problem;

    static boolean supports(PlatformDraft plan) {
        return plan != null && plan.bay != null && plan.bay.gallery() && plan.bay.option(WorkshopBay.FACE);
    }

    static boolean supply(int code) {
        return code >= FEED && code < FEED + 4;
    }

    static boolean drive(int code) {
        return code > DRIVE && code <= DRIVE + 3;
    }

    static int supply(BaseMetaTileEntity host, Cell state) {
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

    GalleryRoute(Survey page, PlatformDraft plan, WorkshopBay.Bill bill, boolean me, boolean leftTop,
        boolean rightTop) {
        this.me = me;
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
        else if (!me && left == right && left != Contact.OPEN) problem = "pair";
        else problem = null;
        length = problem == null ? plan.width - 2 + (leftTop ? 3 : 0) + (rightTop ? 3 : 0) : 0;
    }

    private Contact contact(Survey page, PlatformDraft plan, int x, boolean top) {
        Pos c = plan.corner;
        int y = c.y - page.origin.y + (top ? 4 : -1);
        if (y < 0 || y >= page.height) return Contact.UNKNOWN;
        int code = page.code(c.x - page.origin.x + x, y, c.z - page.origin.z + plan.depth - 1);
        if (code == Cell.AIR.ordinal()) return Contact.OPEN;
        if (drive(code)) return me && ((code - DRIVE) & (top ? 1 : 2)) != 0 ? Contact.ME : Contact.BLOCKED;
        if (supply(code)) return !me && (code < FEED + 2) == top ? Contact.SOURCE : Contact.BLOCKED;
        if (MachineFaces.verticalMv(code) && !me) return Contact.LOAD;
        return Contact.BLOCKED;
    }

    // The two elbows are included once in the horizontal span.
    boolean contains(PlatformDraft plan, int x, int y, int z) {
        return problem == null && z == plan.depth - 1
            && x >= 1
            && x <= plan.width - 2
            && (y == 0 || y >= 1 && y <= 3 && (x == 1 && leftTop || x == plan.width - 2 && rightTop));
    }

    int loss() {
        if (problem != null || me) throw new IllegalStateException();
        return length * LOSS;
    }
}
