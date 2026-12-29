package com.gtie.forge;

import java.util.List;
import java.util.function.ToIntFunction;

import net.minecraft.network.PacketBuffer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.CampusFeed.Bill;
import com.gtie.forge.CampusFeed.Material;
import com.gtie.forge.CampusLayout.Part;

/** A passive glass stub under one workshop, terminating at a surveyed Drive. No source or channel assumed. */
final class CampusHallCable {

    // A failed 1:1 request may carry one reason, never a position or a new bill.
    // Bytes above 64 cannot be part of a valid projection, even for an older reader.
    enum Refusal {

        UNVERIFIED(0, "meUnverified"),
        CHANGED(128, "meChanged"),
        BLOCKED(129, "airBlocked"),
        SPARE(130, "spareBusy"),
        BRANCH(131, "mvTee"),
        RESERVED(132, "mvReserved");

        private final int code;
        final String label;

        Refusal(int code, String label) {
            this.code = code;
            this.label = label;
        }

        static Refusal from(Bill fresh) {
            switch (fresh.state) {
                case CLEAR:
                    return CHANGED;
                case BLOCKED:
                    return BLOCKED;
                case SPARE:
                    return SPARE;
                case BRANCH:
                    return BRANCH;
                case RESERVED:
                    return RESERVED;
                default:
                    return UNVERIFIED;
            }
        }

        void write(PacketBuffer out) {
            if (this != UNVERIFIED) out.writeByte(code);
        }

        static Refusal read(PacketBuffer in) {
            if (in.readableBytes() != 1) return UNVERIFIED;
            int code = in.readUnsignedByte();
            for (Refusal reason : values()) if (reason.code == code) return reason;
            return UNVERIFIED;
        }
    }

    final int hall, port;
    final boolean upper, deep, mvEast;

    CampusHallCable(int hall, int port, boolean upper, boolean deep, boolean mvEast) {
        this.hall = hall;
        this.port = port;
        this.upper = upper;
        this.deep = deep;
        this.mvEast = mvEast;
    }

    static CampusHallCable read(PacketBuffer in) {
        if (in.readableBytes() < 3) return null;
        int p = in.readUnsignedShort(), bits = in.readUnsignedByte();
        return p >= 1024 || bits >= 32 ? null
            : new CampusHallCable(bits & 3, p, (bits & 4) != 0, (bits & 8) != 0, (bits & 16) != 0);
    }

    private int flags() {
        return hall | (upper ? 4 : 0) | (deep ? 8 : 0) | (mvEast ? 16 : 0);
    }

    void write(PacketBuffer out) {
        out.writeShort(port);
        out.writeByte(flags());
    }

    boolean same(CampusHallCable other) {
        return other != null && other.port == port && other.flags() == flags();
    }

    static int next(CampusService street, int after) {
        int n = street.ports.size();
        for (int i = 1; i <= n; i++) {
            int p = (after + i) % n;
            if (CampusFeed.portType(street.ports.get(p).code) == Material.ME) return p;
        }
        return -1;
    }

    static boolean top(int code) {
        return GalleryRoute.drive(code) && ((code - GalleryRoute.DRIVE) & 2) != 0;
    }

    CampusFeed resolve(CampusJoint joint) {
        if (!CampusPowerStage.eligible(joint) || hall < 0 || hall >= CampusPaving.HALLS.length) return null;
        CampusService street = joint.span.journey.street;
        if (!CampusFeed.hasPorts(street) || port < 0 || port >= street.ports.size()) return null;
        int code = street.ports.get(port).code;
        if (CampusFeed.portType(code) != Material.ME || upper && !top(code)
            || street.floor < (deep ? 6 : 4)
            || upper && street.floor > 252) return null;
        Part room = joint.approach.rim.group.member(CampusPaving.HALLS[hall]).room;
        CampusFeed line = new CampusFeed(street, this, room);
        for (CampusFeed.Branch b : new CampusFeed.Branch[] { line.west, line.east })
            if (b.cells.size() + b.spare.size() > 255) return null;
        return line.shaftSamples() <= 256 ? line : null;
    }

    Bill[] inspect(CampusJoint joint, CampusFeed mv, ToIntFunction<Pos> sample) {
        CampusFeed line = resolve(joint);
        if (line == null) return null;
        return CampusPowerStage.protect(joint, line, line.verifyAll(sample), mvEast ? mv.east : mv.west);
    }

    // The two bends approach the head from opposite sides. Keep a parallel riser slot under the hall.
    void trace(CampusFeed line, List<Pos> cells, List<Pos> spare, boolean second) {
        CampusService street = line.service;
        Pos drive = street.position(line.target);
        int x = street.layout.plan.west + line.room.centerX(), z = street.layout.plan.north + line.room.centerZ();
        int tx = drive.x + (upper ? (second ? 4 : -4) : 0), shelf = street.floor - (deep ? 6 : 4);
        for (int y = street.floor - 1; y >= shelf; y--) {
            cells.add(new Pos(drive.dimension, x, y, z));
            spare.add(new Pos(drive.dimension, x + (tx < x ? 1 : -1), y, z));
        }
        while (x != tx || z != drive.z) {
            if (z == drive.z || !second && x != tx) x += Integer.signum(tx - x);
            else z += Integer.signum(drive.z - z);
            cells.add(new Pos(drive.dimension, x, shelf, z));
        }
        int elbow = street.floor + (upper ? 3 : 0);
        for (int y = shelf + 1; y <= elbow; y++) cells.add(new Pos(drive.dimension, x, y, z));
        if (upper) {
            while (x != drive.x) {
                x += Integer.signum(drive.x - x);
                cells.add(new Pos(drive.dimension, x, elbow, z));
            }
            cells.add(new Pos(drive.dimension, x, elbow - 1, z));
        }
    }
}
