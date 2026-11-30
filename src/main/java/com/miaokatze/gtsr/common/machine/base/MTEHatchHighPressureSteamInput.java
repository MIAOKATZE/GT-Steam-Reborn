// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import com.miaokatze.gtsr.common.steam.SteamFuel;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEHatchHighPressureSteamInput extends MTEHatchPressureSteamInput {

    private static final int CAPACITY = 2_048_000;

    public MTEHatchHighPressureSteamInput(int id, String name, String regionalName, int tier) {
        super(id, name, regionalName, tier, CAPACITY);
    }

    private MTEHatchHighPressureSteamInput(String name, int tier, String[] description, ITexture[][][] textures) {
        super(name, tier, description, textures, CAPACITY);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEHatchHighPressureSteamInput(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    protected int getDefaultCasingTexture() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 1);
    }

    @Override
    protected boolean acceptsSteam(SteamFuel steam) {
        return steam != null;
    }

    @Override
    protected String descriptionKey() {
        return "gtsr.tooltip.high_pressure_steam_input_hatch.name";
    }

    @Override
    protected String steamTypesKey() {
        return "gtsr.tooltip.shared.steam_family_six";
    }
}
