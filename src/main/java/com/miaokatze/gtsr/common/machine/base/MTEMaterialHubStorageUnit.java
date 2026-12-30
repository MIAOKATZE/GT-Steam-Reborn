// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;

@IMetaTileEntity.SkipGenerateDescription
public final class MTEMaterialHubStorageUnit extends MTESteamStorageUnit {

    private final HubMaterial material;

    public MTEMaterialHubStorageUnit(int id, String name, String regionalName, HubMaterial material) {
        super(id, name, regionalName, material.steamCapacity());
        this.material = material;
    }

    private MTEMaterialHubStorageUnit(String name, HubMaterial material, String[] description,
        ITexture[][][] textures) {
        super(name, material.steamCapacity(), description, textures);
        this.material = material;
    }

    public HubMaterial material() {
        return material;
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity tile) {
        return new MTEMaterialHubStorageUnit(mName, material, mDescriptionArray, mTextures);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity tile, ForgeDirection side, ForgeDirection facing, int color,
        boolean active, boolean redstone) {
        return storageTextures(material.casingTexture(), side, facing);
    }

    @Override
    public String[] getDescription() {
        return new String[0];
    }

    private static String formattedCapacity(String label, long capacity) {
        return EnumChatFormatting.AQUA + StatCollector
            .translateToLocal(label) + " " + EnumChatFormatting.GOLD + String.format("%,d", capacity) + " L";
    }
}
