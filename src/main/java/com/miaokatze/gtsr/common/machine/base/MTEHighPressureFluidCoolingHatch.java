// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.steam.SteamFuel;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEHighPressureFluidCoolingHatch extends MTEPressureSteamCoolingHatch {

    public MTEHighPressureFluidCoolingHatch(int id, String name, String regionalName) {
        super(id, name, regionalName);
    }

    private MTEHighPressureFluidCoolingHatch(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, tier, description, textures);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEHighPressureFluidCoolingHatch(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    protected int getDefaultCasingTexture() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 1);
    }

    @Override
    public int getCapacity() {
        return 4_096_000;
    }

    @Override
    protected int getOutputPerTick() {
        return 204_800;
    }

    @Override
    public boolean canStoreFluid(FluidStack fluid) {
        return fluid != null
            && (fluid.getFluid() == FluidRegistry.getFluid("ic2distilledwater") || SteamFuel.of(fluid) != null);
    }

    @Override
    protected String descriptionKey() {
        return "gtsr.tooltip.high_pressure_fluid_cooling_hatch";
    }
}
