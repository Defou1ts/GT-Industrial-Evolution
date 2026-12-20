package com.gtie.forge;

import java.util.List;
import java.util.UUID;

import net.minecraft.client.resources.I18n;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.covers.CoverContext;
import gregtech.api.covers.CoverPlacer;
import gregtech.api.covers.CoverRegistry;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Textures;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.render.TextureFactory;
import gregtech.common.covers.Cover;

/** D00 B1. A native GT cover on an MV buffer. No remote inventory, work queue or intermediate storage. */
final class ApiaryServiceCover extends Cover {

    static final int COST = 128;
    private UUID installer;
    private NBTBase saved;
    private boolean full;

    static final class Plate extends Item {

        @Override
        public boolean canItemEditBlocks() {
            return false;
        }

        @Override
        @SideOnly(Side.CLIENT)
        public void addInformation(ItemStack stack, EntityPlayer player, List<String> lines, boolean advanced) {
            for (int i = 1; i <= 4; i++) lines.add(I18n.format("item.gtie.apiary_service.guide." + i));
        }
    }

    private ApiaryServiceCover(CoverContext context) {
        super(context, null);
    }

    static void register(ItemStack stack) {
        CoverPlacer placer = CoverPlacer.builder()
            .onlyPlaceIf(
                (side, item, tile) -> tile instanceof BaseMetaTileEntity && supports((BaseMetaTileEntity) tile, side)
                    && !tile.hasCoverAtSide(side))
            .build();
        CoverRegistry.registerCover(
            stack,
            TextureFactory.of(Textures.BlockIcons.custom(GtieMod.ID, "gtie/apiary_service")),
            ApiaryServiceCover::new,
            placer);
        if (CoverRegistry.getCoverPlacer(stack) != placer)
            throw new IllegalStateException("GTIE apiary cover conflict");
    }

    private static boolean supports(BaseMetaTileEntity host, ForgeDirection side) {
        return side != null && side != ForgeDirection.UNKNOWN
            && side.offsetY == 0
            && host.getMetaTileID() == ItemList.Battery_Buffer_1by1_MV.get(1)
                .getItemDamage();
    }

    @Override
    public void onPlayerAttach(EntityPlayer player, ItemStack stack) {
        if (player == null || !(getTile() instanceof BaseMetaTileEntity)) return;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        if (!host.isServerSide() || !player.getUniqueID()
            .equals(host.getOwnerUuid()) || host.getCoverAtSide(getSide()) != this) return;
        installer = player.getUniqueID();
        NBTTagCompound data = new NBTTagCompound();
        data.setInteger("version", 1);
        data.setLong("ownerMost", installer.getMostSignificantBits());
        data.setLong("ownerLeast", installer.getLeastSignificantBits());
        saved = data;
        host.markDirty();
    }

    @Override
    protected NBTBase saveDataToNbt() {
        return saved == null ? new NBTTagCompound() : saved.copy();
    }

    @Override
    protected void readDataFromNbt(NBTBase raw) {
        installer = null;
        saved = raw.copy();
        if (!(raw instanceof NBTTagCompound)) return;
        NBTTagCompound data = (NBTTagCompound) raw;
        if (data.hasKey("version", 3) && data.getInteger("version") == 1
            && data.hasKey("ownerMost", 4)
            && data.hasKey("ownerLeast", 4))
            installer = new UUID(data.getLong("ownerMost"), data.getLong("ownerLeast"));
    }

    @Override
    public int getMinimumTickRate() {
        return 20;
    }

    @Override
    public void doCoverThings(byte redstone, long tick) {
        if (installer != null && getTile().isServerSide()) service(
            getTile().getWorld()
                .func_152378_a(installer));
    }

    void service(EntityPlayer player) {
        if (player == null || !player.isEntityAlive()
            || !player.capabilities.allowEdit
            || !player.getUniqueID()
                .equals(installer)
            || !(getTile() instanceof BaseMetaTileEntity)
            || !Loader.isModLoaded("Forestry")) return;
        BaseMetaTileEntity host = (BaseMetaTileEntity) getTile();
        World world = host.getWorld();
        ForgeDirection side = getSide();
        if (world == null || world.isRemote
            || player.worldObj != world
            || host.isDead()
            || !host.isAllowedToWork()
            || !supports(host, side)
            || host.getCoverAtSide(side) != this
            || !installer.equals(host.getOwnerUuid())
            || host.getStoredEU() < COST) return;
        int x = host.xCoord, y = host.yCoord, z = host.zCoord;
        int hx = x + side.offsetX, hz = z + side.offsetZ, cx = hx + side.offsetX, cz = hz + side.offsetZ;
        // One chunk-save unit for the energy source, product and destination. Do not load chest neighbors.
        if ((x >> 4) != (cx >> 4) || (z >> 4) != (cz >> 4)
            || !world.blockExists(x, y, z)
            || world.getTileEntity(x, y, z) != host
            || !world.blockExists(cx - 1, y, cz)
            || !world.blockExists(cx + 1, y, cz)
            || !world.blockExists(cx, y, cz - 1)
            || !world.blockExists(cx, y, cz + 1)) return;
        ItemStack tool = new ItemStack(GtieMod.apiaryService);
        int face = side.getOpposite()
            .ordinal();
        if (!editable(player, x, y, z, side.ordinal(), tool) || !editable(player, hx, y, hz, face, tool)
            || !editable(player, cx, y, cz, face, tool)) return;
        TileEntity housing = world.getTileEntity(hx, y, hz);
        TileEntity target = world.getTileEntity(cx, y, cz);
        if (housing == null || housing.isInvalid()
            || target == null
            || target.isInvalid()
            || target.getClass() != TileEntityChest.class
            || world.getBlock(cx, y, cz) != Blocks.chest
            || Blocks.chest.func_149951_m(world, cx, y, cz) != target) return;
        TileEntityChest chest = (TileEntityChest) target;
        if (!chest.isUseableByPlayer(player)) return;
        boolean blocked = ForestryProducts.collect(player, host, housing, chest, face) == Result.FULL;
        if (blocked && !full) ServerInteractionItem.tell(player, "gtie.apiary.full");
        full = blocked;
    }

    enum Result {
        IDLE,
        FULL,
        MOVED
    }

    private static boolean editable(EntityPlayer player, int x, int y, int z, int side, ItemStack item) {
        return player.getDistanceSq(x + .5, y + .5, z + .5) <= 64
            && ServerInteractionItem.editable(player, player.worldObj, new Pos(player.dimension, x, y, z), side, item);
    }
}
