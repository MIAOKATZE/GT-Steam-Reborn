// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.util.HatchTextureDefaults;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTModHandler;
import gregtech.common.blocks.BlockCasings2;

@IMetaTileEntity.SkipGenerateDescription
public class MTEPressureSteamOutputHatch extends MTESteamOutputHatch {

    private static final int PRESSURE_CAPACITY = 1_024_000;
    private static final int PRESSURE_OUTPUT_PER_TICK = 51_200;
    private static final int PRESSURE_OUTPUT_PER_SECOND = 1_024_000;
    private static final int DEFAULT_TEXTURE_INDEX = ((BlockCasings2) GregTechAPI.sBlockCasings2).getTextureIndex(0);

    public MTEPressureSteamOutputHatch(int aID, String aName, String aNameRegional) {
        super(
            aID,
            aName,
            aNameRegional,
            2,
            new String[] { "Pressure Steam Output for Solar Array", "Capacity: " + PRESSURE_CAPACITY + "L",
                "Output: " + PRESSURE_OUTPUT_PER_SECOND + "L/s", "Fluid Type: Steam & Superheated Steam",
                "No External Input Allowed" },
            4);
        setPressureDefaultTextureIndex();
    }

    public MTEPressureSteamOutputHatch(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aDescription, aTextures);
        setPressureDefaultTextureIndex();
    }

    private void setPressureDefaultTextureIndex() {
        HatchTextureDefaults.set(this, DEFAULT_TEXTURE_INDEX >> 7, DEFAULT_TEXTURE_INDEX & 127);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEPressureSteamOutputHatch(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public int getCapacity() {
        return PRESSURE_CAPACITY;
    }

    @Override
    public boolean acceptsFluid(FluidStack aFluid) {
        return false;
    }

    @Override
    public int fill(ForgeDirection side, FluidStack aFluid, boolean doFill) {
        if (aFluid == null) return 0;
        if (!GTModHandler.isSteam(aFluid)
            && !"ic2superheatedsteam".equals(FluidRegistry.getFluidName(aFluid.getFluid()))) return 0;
        return fillHatchOutput(side, aFluid, doFill);
    }

    @Override
    protected int getOutputPerTick() {
        return PRESSURE_OUTPUT_PER_TICK;
    }

    @Override
    public boolean canStoreFluid(FluidStack aFluidToStore) {
        if (aFluidToStore == null) return false;
        return GTModHandler.isSteam(aFluidToStore)
            || "ic2superheatedsteam".equals(FluidRegistry.getFluidName(aFluidToStore.getFluid()));
    }

    @Override
    public String[] getDescription() {
        return new String[0];
    }
}
