package com.gtie.forge;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.enums.Textures;
import gregtech.api.enums.VoltageIndex;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTETieredMachineBlock;
import gregtech.api.render.TextureFactory;

/** GregTech owns placement, the machine item and the base tile. */
@IMetaTileEntity.SkipGenerateName
public final class MTEIndustrialController extends MTETieredMachineBlock {

    // Persisted by GT as mID. Never probe for a different slot on collision.
    static final int ID = 29300;
    static final String NAME = "gtie.industrial_controller.mk1";

    MTEIndustrialController() {
        super(ID, NAME, "Industrial Controller MK I", VoltageIndex.MV, 0, new String[0]);
    }

    private MTEIndustrialController(MTEIndustrialController prototype) {
        super(prototype.mName, prototype.mTier, 0, prototype.mDescriptionArray, prototype.mTextures);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEIndustrialController(this);
    }

    @Override
    public boolean isFacingValid(ForgeDirection side) {
        return side != ForgeDirection.UNKNOWN;
    }

    @Override
    public boolean ownerControl() {
        return true;
    }

    @Override
    public boolean isAccessAllowed(EntityPlayer player) {
        IGregTechTileEntity tile = getBaseMetaTileEntity();
        return player != null && tile != null
            && player.getUniqueID()
                .equals(tile.getOwnerUuid());
    }

    @Override
    public boolean allowPullStack(IGregTechTileEntity tile, int slot, ForgeDirection side, ItemStack stack) {
        return false;
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity tile, int slot, ForgeDirection side, ItemStack stack) {
        return false;
    }

    @Override
    public ITexture[][][] getTextureSet(ITexture[] textures) {
        // Textures are selected directly in getTexture, as in GT's MTEMonsterRepellent.
        return null;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        ITexture casing = Textures.BlockIcons.MACHINE_CASINGS[mTier][color + 1];
        if (side != facing) return new ITexture[] { casing };
        return new ITexture[] { casing, TextureFactory.of(Textures.BlockIcons.OVERLAY_SCREEN) };
    }

    @Override
    public void saveNBTData(NBTTagCompound tag) {}

    @Override
    public void loadNBTData(NBTTagCompound tag) {}
}
