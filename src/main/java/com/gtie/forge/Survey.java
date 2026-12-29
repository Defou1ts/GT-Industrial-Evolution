package com.gtie.forge;

import java.util.function.Function;
import java.util.function.ToIntFunction;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.ChunkPosition;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import com.gtie.domain.IndustrialNetwork.Pos;

import gregtech.api.GregTechAPI;
import gregtech.api.metatileentity.BaseMetaPipeEntity;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;

/** One bounded, immutable page. Never serialize tile data, inventories, identities or raw block states. */
final class Survey {

    enum Cell {
        AIR,
        BLOCK,
        IDLE,
        ACTIVE,
        NETWORK,
        UNSUPPORTED,
        PRIVATE,
        UNKNOWN,
        PAVING,
        EARTH,
        BRICK,
        QUARTZ,
        GLASS,
        BLUE_GLASS,
        GLOW,
        YELLOW,
        CYAN,
        STEPS_EAST,
        STEPS_WEST,
        HEDGE,
        TERMINAL,
        CABLE,
        STEPS_SOUTH,
        STEPS_NORTH
    }

    private static final Cell[] TYPES = Cell.values();
    private static final int SIDE = 32, VOLUME = 8192;
    final Pos origin;
    final int width, height, depth;
    private final byte[] cells;

    private Survey(Pos origin, int width, int height, int depth) {
        this.origin = origin;
        this.width = width;
        this.height = height;
        this.depth = depth;
        cells = new byte[width * height * depth];
    }

    static boolean valid(int x, int y, int z, long width, long height, long depth) {
        return width >= 1 && height >= 1
            && depth >= 1
            && width <= SIDE
            && height <= 16
            && depth <= SIDE
            && width * height * depth <= VOLUME
            && x >= -30000000
            && x + width <= 30000000
            && z >= -30000000
            && z + depth <= 30000000
            && y >= 0
            && y + height <= 256;
    }

    static Survey capture(Pos a, Pos b, Function<Pos, Cell> reader) {
        Scan scan = begin(a, b);
        return scan == null ? null : scan.advance(reader, VOLUME);
    }

    static Scan begin(Pos a, Pos b) {
        Pos min = new Pos(a.dimension, Math.min(a.x, b.x), Math.min(a.y, b.y), Math.min(a.z, b.z));
        long w = Math.abs((long) a.x - b.x) + 1, h = Math.abs((long) a.y - b.y) + 1, d = Math.abs((long) a.z - b.z) + 1;
        if (a.dimension != b.dimension || !valid(min.x, min.y, min.z, w, h, d)) return null;
        return new Scan(new Survey(min, (int) w, (int) h, (int) d));
    }

    // Never expose partially populated arrays (the default byte would look like air).
    static final class Scan {

        private final Survey page;
        private int index;

        private Scan(Survey page) {
            this.page = page;
        }

        Survey advance(Function<Pos, Cell> reader, int budget) {
            return sample(
                pos -> reader.apply(pos)
                    .ordinal(),
                budget);
        }

        Survey sample(ToIntFunction<Pos> reader, int budget) {
            Pos o = page.origin;
            while (index < page.cells.length && budget-- > 0) {
                int row = index / page.width;
                Pos pos = new Pos(
                    o.dimension,
                    o.x + index % page.width,
                    o.y + row / page.depth,
                    o.z + row % page.depth);
                page.cells[index] = (byte) reader.applyAsInt(pos);
                index++;
            }
            return index == page.cells.length ? page : null;
        }

        boolean sameBounds(Survey prior) {
            return prior != null && page.origin.equals(prior.origin)
                && page.width == prior.width
                && page.height == prior.height
                && page.depth == prior.depth;
        }

        int remaining() {
            return page.cells.length - index;
        }
    }

    Cell at(int x, int y, int z) {
        return type(code(x, y, z));
    }

    int code(int x, int y, int z) {
        return cells[(y * depth + z) * width + x] & 255;
    }

    static Cell type(int code) {
        if (GalleryRoute.supply(code) || GalleryWater.tank(code) || GalleryItems.buffer(code))
            return (code & 1) == 1 ? Cell.ACTIVE : Cell.IDLE;
        if (GalleryRoute.drive(code) || GalleryRoute.conduit(code)) return Cell.UNSUPPORTED;
        return MachineFaces.present(code) ? ((code & 1) == 1 ? Cell.ACTIVE : Cell.IDLE) : TYPES[code];
    }

    // Only the plain decorative variants qualify. Never substitute a functional casing.
    static Cell surface(Block block, int meta) {
        if (block == Blocks.air) return Cell.AIR;
        // Oak only. Bit 4 prevents decay, bit 8 is a transient leaf update.
        if (block == Blocks.leaves && (meta == 4 || meta == 12)) return Cell.HEDGE;
        // Upright cobblestone stairs only. Bit 2 means upside down.
        if (block == Blocks.stone_stairs && (meta == 0 || meta == 1))
            return meta == 0 ? Cell.STEPS_EAST : Cell.STEPS_WEST;
        if (block == Blocks.stone_stairs && (meta == 2 || meta == 3))
            return meta == 2 ? Cell.STEPS_SOUTH : Cell.STEPS_NORTH;
        if (block == Blocks.stone || block == Blocks.dirt || block == Blocks.grass) return Cell.EARTH;
        if (block == Blocks.stained_glass && meta == 3) return Cell.BLUE_GLASS;
        if (block == Blocks.stained_hardened_clay && meta == 4) return Cell.YELLOW;
        if (block == Blocks.stained_hardened_clay && meta == 9) return Cell.CYAN;
        if (meta == 0) {
            if (block == Blocks.glass) return Cell.GLASS;
            if (block == Blocks.glowstone) return Cell.GLOW;
            if (block == Blocks.cobblestone) return Cell.PAVING;
            if (block == Blocks.stonebrick) return Cell.BRICK;
            if (block == Blocks.quartz_block) return Cell.QUARTZ;
        }
        return Cell.BLOCK;
    }

    static Cell inspect(EntityPlayer player, Pos pos) {
        return type(sample(player, pos));
    }

    static int sample(EntityPlayer player, Pos pos) {
        return sample(player, pos, false);
    }

    // Only a live utility quote needs all six faces. Never write wide codes into a survey page.
    static int sample(EntityPlayer player, Pos pos, boolean fullFaces) {
        World world = player.worldObj;
        if (world.isRemote || pos.dimension != world.provider.dimensionId || !world.blockExists(pos.x, pos.y, pos.z))
            return Cell.UNKNOWN.ordinal();
        if (!player.capabilities.allowEdit || !ConfigurationTool.editableOnAllSides(player, player.getHeldItem(), pos))
            return Cell.PRIVATE.ordinal();
        // Chunk.getTileEntity can instantiate a missing tile or remove an invalid one.
        Chunk chunk = world.getChunkFromChunkCoords(pos.x >> 4, pos.z >> 4);
        int x = pos.x & 15, z = pos.z & 15;
        Block block = chunk.getBlock(x, pos.y, z);
        TileEntity tile = chunk.chunkTileEntityMap.get(new ChunkPosition(x, pos.y, z));
        if (tile == null) {
            if (block.hasTileEntity(chunk.getBlockMetadata(x, pos.y, z))) return Cell.UNSUPPORTED.ordinal();
            return surface(block, chunk.getBlockMetadata(x, pos.y, z)).ordinal();
        }
        if (tile.isInvalid() || tile.getWorldObj() != world
            || tile.xCoord != pos.x
            || tile.yCoord != pos.y
            || tile.zCoord != pos.z) return Cell.UNSUPPORTED.ordinal();
        if (tile instanceof NetworkTile) {
            NetworkTile node = (NetworkTile) tile;
            if (!node.ownedBy(player.getUniqueID())) return Cell.PRIVATE.ordinal();
            if (node.nodeId() == null) return Cell.UNSUPPORTED.ordinal();
            if (tile instanceof DataCableTile && block == GtieMod.dataCable) return Cell.CABLE.ordinal();
            if (!(tile instanceof TerminalTile) || block != GtieMod.terminal) return Cell.UNSUPPORTED.ordinal();
            // Recognize local hardware only. Actual readings always require a fresh TerminalSession.
            return TerminalSession.inReach(player, (TerminalTile) tile) ? Cell.TERMINAL.ordinal()
                : Cell.NETWORK.ordinal();
        }
        if (tile instanceof BaseMetaPipeEntity && block == GregTechAPI.sBlockMachines) {
            BaseMetaPipeEntity pipe = (BaseMetaPipeEntity) tile;
            if (pipe.getMetaTileID() == GalleryItems.ID) return GalleryItems.sample(pipe, fullFaces);
            if (pipe.getMetaTileID() == GalleryWater.ID) return GalleryWater.sample(pipe, fullFaces);
            return GalleryCopper.sample(pipe);
        }
        if (!(tile instanceof BaseMetaTileEntity)) {
            if (!cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) return Cell.UNSUPPORTED.ordinal();
            return GalleryDrive.sample(tile, player, fullFaces);
        }
        BaseMetaTileEntity gt = (BaseMetaTileEntity) tile;
        if (!player.getUniqueID()
            .equals(gt.getOwnerUuid())) return Cell.PRIVATE.ordinal();
        if (gt.isDead() || !gt.canAccessData()
            || gt.getMetaTileEntity() == null
            || gt.getMetaTileEntity()
                .getBaseMetaTileEntity() != gt)
            return Cell.UNSUPPORTED.ordinal();
        Cell state = gt.isActive() ? Cell.ACTIVE : Cell.IDLE;
        if (!(gt.getMetaTileEntity() instanceof MTEBasicMachine)) return GalleryRoute.supply(gt, state);
        MTEBasicMachine machine = (MTEBasicMachine) gt.getMetaTileEntity();
        int code = MachineFaces.encode(state, machine.mMainFacing, gt.getFrontFacing());
        if (!MachineFaces.present(code) || !GalleryRoute.load(gt)) return code;
        int mv = code + MachineFaces.MV_OFFSET;
        return GalleryWater.accepts(gt, machine) ? MachineFaces.encodeBath(mv) : mv;
    }

    void write(PacketBuffer out) {
        out.writeInt(origin.dimension);
        out.writeInt(origin.x);
        out.writeInt(origin.y);
        out.writeInt(origin.z);
        out.writeByte(width);
        out.writeByte(height);
        out.writeByte(depth);
        out.writeBytes(cells);
    }

    // Unchanged ordinary pages, or exactly one fixed-size navigation hint for this window.
    static final class Window {

        final Survey page;
        final int[] cursor;
        final boolean all;

        private Window(Survey page, int[] cursor, boolean all) {
            this.page = page;
            this.cursor = cursor;
            this.all = all;
        }

        static Window read(PacketBuffer in) {
            Survey page = Survey.read(in, 1 + 4 * CampusMePin.WORDS);
            if (page == null) return null;
            if (!in.isReadable()) return new Window(page, null, false);
            int all = in.readUnsignedByte();
            return all > 1 ? null : new Window(page, CampusJointPin.readWords(in, CampusMePin.WORDS), all == 1);
        }
    }

    static Survey read(PacketBuffer in) {
        return read(in, 0);
    }

    private static Survey read(PacketBuffer in, int extra) {
        if (in == null || in.readableBytes() < 19) return null;
        Pos min = new Pos(in.readInt(), in.readInt(), in.readInt(), in.readInt());
        int w = in.readUnsignedByte(), h = in.readUnsignedByte(), d = in.readUnsignedByte();
        int trailer = in.readableBytes() - w * h * d;
        if (!valid(min.x, min.y, min.z, w, h, d) || trailer != 0 && trailer != extra) return null;
        Survey result = new Survey(min, w, h, d);
        in.readBytes(result.cells);
        for (byte cell : result.cells) {
            int code = cell & 255;
            if (code >= TYPES.length && !MachineFaces.present(code)
                && !GalleryRoute.supply(code)
                && !GalleryWater.tank(code)
                && !GalleryItems.buffer(code)
                && !GalleryRoute.drive(code)
                && !GalleryRoute.conduit(code)) return null;
        }
        return result;
    }
}
