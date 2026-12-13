// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.IFluidHandler;

import com.miaokatze.gtsr.api.compat.ICoolingHatch;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.util.HatchTextureDefaults;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.util.GTModHandler;
import gregtech.common.blocks.BlockCasings1;

// O2-B03②：接入 api 契约接口（isValid/updateTexture 继承 GT5U MTEHatch 链、pushCoolingWater 既有公有方法），零行为变化
@IMetaTileEntity.SkipGenerateDescription
public class MTESteamCoolingHatch extends MTEHatchOutput implements ICoolingHatch {

    private static final int CAPACITY = 64_000;
    private static final int STEAM_PER_WATER = 160;
    private static final int OUTPUT_PER_TICK = 3_200;
    private static final int DEFAULT_TEXTURE_INDEX = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);
    private final MTESteamOutputHatch.OutputPushGate mPushGate = new MTESteamOutputHatch.OutputPushGate();

    public MTESteamCoolingHatch(int aID, String aName, String aNameRegional) {
        this(aID, aName, aNameRegional, 4);
    }

    public MTESteamCoolingHatch(int aID, String aName, String aNameRegional, int aTier) {
        super(
            aID,
            aName,
            aNameRegional,
            aTier,
            new String[] { "Steam Cooling for Multiblocks", "Capacity: " + CAPACITY + "L",
                "Converts consumed Steam into Water", "Water = Steam / " + STEAM_PER_WATER,
                "No External Input Allowed" },
            4);
        setDefaultTextureIndex();
    }

    public MTESteamCoolingHatch(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aDescription, aTextures);
        setDefaultTextureIndex();
    }

    private void setDefaultTextureIndex() {
        HatchTextureDefaults.set(this, 0, DEFAULT_TEXTURE_INDEX & 127);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamCoolingHatch(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public int getCapacity() {
        return CAPACITY;
    }

    public boolean acceptsFluid(FluidStack aFluid) {
        return false;
    }

    @Override
    public int fill(ForgeDirection side, FluidStack aFluid, boolean doFill) {
        if (aFluid == null) return 0;
        if (side != ForgeDirection.UNKNOWN) return 0;
        if (!canStoreFluid(aFluid)) return 0;
        return super.fill(side, aFluid, doFill);
    }

    @Override
    public boolean canStoreFluid(FluidStack aFluidToStore) {
        if (aFluidToStore == null) return false;
        Fluid fluid = aFluidToStore.getFluid();
        return fluid == FluidRegistry.getFluid("ic2distilledwater");
    }

    public int pushCoolingWater(int waterAmount) {
        if (waterAmount <= 0) return 0;
        FluidStack water = GTModHandler.getDistilledWater(waterAmount);
        return acceptCoolingFluid(water, true);
    }

    public int acceptCoolingFluid(FluidStack fluid, boolean doFill) {
        if (fluid == null || fluid.amount <= 0) return 0;
        return fill(ForgeDirection.UNKNOWN, fluid, doFill);
    }

    protected int getOutputPerTick() {
        return OUTPUT_PER_TICK;
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        // GT205's output-hatch tick owns an unbounded push and an inventory notification;
        // its ancestors have no tick work. Replace only the push, notifying with the real tank
        // visible (temporarily hiding mFluid around super would mislead native watchers).
        if (!aBaseMetaTileEntity.isServerSide()) return;
        try {
            if (!aBaseMetaTileEntity.isAllowedToWork()) return;
            int stored = mFluid == null ? 0 : mFluid.amount;
            ForgeDirection outputDirection = aBaseMetaTileEntity.getFrontFacing();
            if (!mPushGate.shouldAttempt(stored, outputDirection.ordinal())) return;
            IFluidHandler tank = aBaseMetaTileEntity.getITankContainerAtSide(outputDirection);
            if (tank == null) {
                mPushGate.recordIdle();
                return;
            }
            FluidStack outgoing = drain(getOutputPerTick(), false);
            if (outgoing == null || outgoing.amount <= 0) {
                mPushGate.recordFlow(0);
                return;
            }
            int offered = outgoing.amount;
            int accepted = tank.fill(outputDirection.getOpposite(), outgoing, true);
            if (accepted > 0) {
                drain(Math.min(offered, accepted), true);
                mPushGate.recordFlow(mFluid == null ? 0 : mFluid.amount);
            } else {
                mPushGate.recordIdle();
            }
        } finally {
            detectInventoryChange();
        }
    }

    @Override
    public String[] getDescription() {
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.steam_cooling_hatch.name"),
            EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.shared.capacity")
                + EnumChatFormatting.GOLD
                + String.format("%,d", CAPACITY)
                + " "
                + StatCollector.translateToLocal("gtsr.tooltip.shared.l"),
            EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.steam_cooling_hatch.desc"),
            EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.shared.output_rate")
                + EnumChatFormatting.GOLD
                + String.format("%,d", OUTPUT_PER_TICK * 20)
                + " "
                + StatCollector.translateToLocal("gtsr.tooltip.shared.l_s"),
            EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.shared.no_external_input"),
            GTSRUtils.getAddedByLine() };
    }
}
