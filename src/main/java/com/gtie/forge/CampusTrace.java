package com.gtie.forge;

import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;

import com.gtie.forge.CampusFeed.Material;
import com.gtie.forge.CampusLayout.Part;
import com.gtie.forge.CampusService.Machine;
import com.gtie.forge.CampusWalk.Entry;

/** Last projected route in this player's saved design. No sampled blocks, bill, permissions or cursor. */
final class CampusTrace {

    static final String KEY = "lastRouteV1";
    static final int WORDS = 12;
    private static final int EAST = 1, SECOND = 2, Z_FIRST = 4, SWAP = 8;
    final int revision, bay, slot, floor, x, z, port, material, mode, sx, sz, face;

    private CampusTrace(int[] data) {
        revision = data[0];
        bay = data[1];
        slot = data[2];
        floor = data[3];
        x = data[4];
        z = data[5];
        port = data[6];
        material = data[7];
        mode = data[8];
        sx = data[9];
        sz = data[10];
        face = data[11];
    }

    int[] encode() {
        return new int[] { revision, bay, slot, floor, x, z, port, material, mode, sx, sz, face };
    }

    private static int port(Machine m, Material type) {
        return type == Material.ME ? m.code : m.code & ~1;
    }

    static CampusTrace of(CampusFeed run, boolean second) {
        CampusPlan plan = run.service.layout.plan;
        Part room = run.service.approach.room;
        CampusSupply source = run.supply;
        int flags = (run.shaft.east ? EAST : 0) | (second ? SECOND : 0)
            | (run.zFirst ? Z_FIRST : 0)
            | (run.swap ? SWAP : 0);
        return decode(
            plan,
            new int[] { plan.revision, room.bay.id, room.slot, run.service.floor, run.target.x, run.target.z,
                port(run.target, run.material), run.material.flag, flags,
                source == null ? -1 : source.output.x - plan.west, source == null ? -1 : source.output.z - plan.north,
                source == null ? 0 : source.code });
    }

    private boolean has(int flag) {
        return (mode & flag) != 0;
    }

    private static boolean central(int x, int z) {
        return x >= 48 && x < 96 && z >= 48 && z < 96;
    }

    static CampusTrace decode(CampusPlan plan, int[] data) {
        if (plan == null || plan.revision <= 0 || plan.floors.size() == 0 || data == null || data.length != WORDS)
            return null;
        CampusTrace r = new CampusTrace(data);
        if (r.revision != plan.revision || r.bay < 30
            || r.bay > 31
            || r.slot < 0
            || r.slot >= CampusRooms.CAPACITY
            || r.floor != plan.floors.get(0).y
            || r.floor <= 0
            || !central(r.x, r.z)
            || r.mode < 0
            || r.mode > 15
            || r.port < 0
            || r.port > 255) return null;
        if (r.material == Material.MV.flag) {
            if ((r.port & 1) != 0 || !MachineFaces.verticalMv(r.port)) return null;
        } else {
            Material type = CampusFeed.portType(r.port);
            if (type == null || type.flag != r.material || type != Material.ME && (r.port & 1) != 0) return null;
        }
        if (r.face == 0) return r.sx == -1 && r.sz == -1 && !r.has(SWAP) ? r : null;
        if (r.material != Material.MV.flag || !central(r.sx, r.sz)
            || plan.floors.get(0).height < 4
            || r.face != GalleryRoute.FEED && r.face != GalleryRoute.FEED + 2) return null;
        return r;
    }

    static NBTTagCompound record(NBTTagCompound owner) {
        return owner.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag(CampusPlan.KEY);
    }

    static CampusTrace read(CampusPlan plan, NBTTagCompound owner) {
        NBTTagCompound record = record(owner);
        return record.hasKey(KEY, 11) ? decode(plan, record.getIntArray(KEY)) : null;
    }

    // Called only after confirming the exact projected branch on the server. Replacing the design drops this hint.
    boolean remember(CampusPlan plan, NBTTagCompound owner) {
        if (plan.revision != revision || !plan.current(owner)) return false;
        record(owner).setIntArray(KEY, encode());
        return true;
    }

    void write(PacketBuffer out) {
        for (int n : encode()) out.writeInt(n);
    }

    static int[] readWords(PacketBuffer in) {
        if (in.readableBytes() < WORDS * 4) return null;
        int[] data = new int[WORDS];
        for (int i = 0; i < WORDS; i++) data[i] = in.readInt();
        return data;
    }

    int sourceY() {
        return floor + (face == GalleryRoute.FEED ? 4 : 1);
    }

    String name() {
        return (has(EAST) ? "F6" : "D6") + " " + branch();
    }

    String branch() {
        return has(SECOND) ? "B" : "A";
    }

    // The next page can have a different origin, size and ordering. Resolve both ends by location and face.
    CampusFeed reopen(CampusService service) {
        if (service == null) return null;
        CampusPlan plan = service.layout.plan;
        if (plan.revision != revision || service.approach == null
            || service.floor != floor
            || service.approach.room.bay.id != bay
            || service.approach.room.slot != slot) return null;
        boolean mv = material == Material.MV.flag;
        List<Machine> targets = mv ? service.machines : service.ports;
        for (int i = 0; i < targets.size(); i++) {
            Machine target = targets.get(i);
            if (target.x != x || target.z != z) continue;
            if (mv && !service.passage(null, i, false, null)) return null;
            if (mv && !CampusFeed.available(service)) return null;
            CampusFeed line = mv ? new CampusFeed(service, has(Z_FIRST)) : CampusFeed.toPort(service, has(Z_FIRST), i);
            if (line == null || line.material.flag != material || port(target, line.material) != port) return null;
            CampusFeed run = line.link(has(EAST));
            if (run == null) return null;
            if (face != 0) {
                List<CampusSupply> sources = service.supplies();
                int index = 0;
                while (index < sources.size()) {
                    CampusSupply src = sources.get(index);
                    if (src.code == face && src.output.x == plan.west + sx && src.output.z == plan.north + sz) break;
                    index++;
                }
                run = run.connect(index, has(SWAP));
                if (run == null || run.exhausted()) return null;
            }
            run.focus(has(SECOND), false);
            service.choose(has(EAST) ? Entry.F6 : Entry.D6);
            return run;
        }
        return null;
    }
}
