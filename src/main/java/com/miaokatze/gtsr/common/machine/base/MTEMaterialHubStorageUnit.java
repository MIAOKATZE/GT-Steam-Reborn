// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.common.util.GTSRUtils;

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
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.hub_storage_unit.dual_hub"),
            formattedCapacity("gtsr.tooltip.hub_storage_unit.steam_water_hub", material.steamCapacity()),
            formattedCapacity("gtsr.tooltip.hub_storage_unit.water_hub", material.waterCapacity()),
            StatCollector
                .translateToLocalFormatted("gtsr.tooltip.hub_storage_unit.material_only", material.localizedName()),
            GTSRUtils.getAddedByLine() };
    }

    private static String formattedCapacity(String label, long capacity) {
        return EnumChatFormatting.AQUA + StatCollector
            .translateToLocal(label) + " " + EnumChatFormatting.GOLD + String.format("%,d", capacity) + " L";
    }
}
