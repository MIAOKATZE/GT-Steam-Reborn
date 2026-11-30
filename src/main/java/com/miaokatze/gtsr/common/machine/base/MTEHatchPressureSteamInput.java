// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizons.modularui.common.widget.FluidSlotWidget;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.HatchTextureDefaults;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.util.GTUtility;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;

@IMetaTileEntity.SkipGenerateDescription
public class MTEHatchPressureSteamInput extends MTEHatchCustomFluidBase {

    private static final int DEFAULT_CAPACITY = 512_000;

    public MTEHatchPressureSteamInput(int aID, String aName, String aNameRegional, int aTier) {
        this(aID, aName, aNameRegional, aTier, DEFAULT_CAPACITY);
    }

    public MTEHatchPressureSteamInput(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        this(aName, aTier, aDescription, aTextures, DEFAULT_CAPACITY);
    }

    protected MTEHatchPressureSteamInput(int id, String name, String regionalName, int tier, int capacity) {
        super(getSuperheatedSteamFluid(), capacity, id, name, regionalName, tier);
        setDefaultCasing();
    }

    protected MTEHatchPressureSteamInput(String name, int tier, String[] description, ITexture[][][] textures,
        int capacity) {
        super(getSuperheatedSteamFluid(), capacity, name, tier, description, textures);
        setDefaultCasing();
    }

    private void setDefaultCasing() {
        int texture = getDefaultCasingTexture();
        HatchTextureDefaults.set(this, texture >> 7, texture & 127);
    }

    protected int getDefaultCasingTexture() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
    }

    private static Fluid getSuperheatedSteamFluid() {
        Fluid fluid = FluidRegistry.getFluid("ic2superheatedsteam");
        if (fluid != null) return fluid;
        return Materials.Steam.getGas(1)
            .getFluid();
    }

    protected boolean acceptsSteam(SteamFuel steam) {
        return steam == SteamFuel.STEAM || steam == SteamFuel.SUPERHEATED;
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEHatchPressureSteamInput(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public boolean isFluidInputAllowed(FluidStack aFluid) {
        return acceptsSteam(SteamFuel.of(aFluid));
    }

    @Override
    protected FluidSlotWidget createFluidSlot() {
        return super.createFluidSlot().setFilter(f -> acceptsSteam(SteamFuel.of(f)));
    }

    @Override
    public boolean allowPutStack(IGregTechTileEntity aBaseMetaTileEntity, int aIndex, ForgeDirection side,
        ItemStack aStack) {
        if (side != aBaseMetaTileEntity.getFrontFacing() || aIndex != getInputSlot()) return false;
        FluidStack fluid = GTUtility.getFluidForFilledItem(aStack, true);
        if (fluid != null) return isFluidInputAllowed(fluid);
        return doesFillContainers() && GTUtility.fillFluidContainer(getFluid(), aStack, false, true) != null;
    }

    @Override
    public boolean doesFillContainers() {
        FluidStack stored = getFluid();
        return stored != null && stored.amount > 0 && !isFluidInputAllowed(stored);
    }

    @Override
    public int fill(FluidStack aFluid, boolean doFill) {
        if (aFluid == null || aFluid.getFluid() == null || aFluid.amount <= 0) return 0;
        if (!isFluidInputAllowed(aFluid)) return 0;
        if (!canTankBeFilled()) return 0;

        FluidStack existing = getFluid();
        if (existing == null || existing.amount <= 0) {
            int toFill = Math.min(aFluid.amount, getCapacity());
            if (doFill) {
                setFluid(aFluid.copy());
                if (getFluid().amount > getCapacity()) {
                    getFluid().amount = getCapacity();
                }
                getBaseMetaTileEntity().markDirty();
            }
            return toFill;
        }

        if (!existing.isFluidEqual(aFluid)) return 0;

        int space = getCapacity() - existing.amount;
        if (space <= 0) return 0;

        int toFill = Math.min(aFluid.amount, space);
        if (doFill) {
            existing.amount += toFill;
            getBaseMetaTileEntity().markDirty();
        }
        return toFill;
    }

    private void setFluid(FluidStack aFluid) {
        mFluid = aFluid;
    }

    @Override
    public String[] getDescription() {
        return new String[] { StatCollector.translateToLocal(descriptionKey()),
            EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.shared.capacity")
                + EnumChatFormatting.GOLD
                + String.format("%,d", getCapacity())
                + " "
                + StatCollector.translateToLocal("gtsr.tooltip.shared.l"),
            EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.shared.fluid_type")
                + EnumChatFormatting.YELLOW
                + StatCollector.translateToLocal(steamTypesKey()),
            EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.steam_machine_only"),
            GTSRUtils.getAddedByLine() };
    }

    protected String descriptionKey() {
        return "gtsr.tooltip.pressure_steam_input_hatch.name";
    }

    protected String steamTypesKey() {
        return "gtsr.tooltip.shared.steam_family_basic";
    }
}
