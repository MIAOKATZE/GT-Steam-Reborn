// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.MetaTileEntity;
import gregtech.api.render.TextureFactory;
import gregtech.api.util.GTModHandler;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchFluidGenerator;

/**
 * 蒸馏水仓：借助蒸汽纠缠奇点，从虚空中凝结出最为纯净的水源（蒸馏水）。
 * 容量 10,000,000 L；放置后立即补满一次，此后每 500 tick 补满一次。
 * 蒸馏水不会引发钙化，可长期为太阳能阵列/地热锅炉等机器供给免结垢工作介质。
 */
@IMetaTileEntity.SkipGenerateDescription
public class MTEDistilledWaterHatch extends MTEHatchFluidGenerator {

    private static final int GENERATED_AMOUNT = 10_000_000;
    private static final int REFILL_INTERVAL_TICKS = 500;

    private static IIconContainer OVERLAY_DISTILLED_WATER;
    private static Fluid sDistilledWaterFluid;
    private boolean mInitialFillDone = false;

    public MTEDistilledWaterHatch(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional, 4);
    }

    public MTEDistilledWaterHatch(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, aDescription, aTextures);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister aBlockIconRegister) {
        OVERLAY_DISTILLED_WATER = Textures.BlockIcons.custom("gtsr:OVERLAY_DISTILLED_WATER");
        super.registerIcons(aBlockIconRegister);
    }

    @Override
    public MetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEDistilledWaterHatch(mName, mTier, mDescriptionArray, mTextures);
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        // 放置（或重新加载）后的首个 tick 立即补满一次（已满则跳过 FluidStack 分配）
        if (!mInitialFillDone) {
            mInitialFillDone = true;
            if (aBaseMetaTileEntity.isServerSide() && (mFluid == null || mFluid.amount < GENERATED_AMOUNT)) {
                this.fill(new FluidStack(getFluidToGenerate(), GENERATED_AMOUNT), true);
            }
        }
    }

    @Override
    public String[] getCustomTooltip() {
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.distilled_water_hatch.desc") };
    }

    @Override
    public Fluid getFluidToGenerate() {
        Fluid cached = sDistilledWaterFluid;
        if (cached != null) return cached;
        FluidStack stack = GTModHandler.getDistilledWater(1);
        if (stack != null) {
            cached = stack.getFluid();
            sDistilledWaterFluid = cached;
        }
        return cached;
    }

    @Override
    public int getAmountOfFluidToGenerate() {
        return GENERATED_AMOUNT;
    }

    @Override
    public int getMaxTickTime() {
        return REFILL_INTERVAL_TICKS;
    }

    @Override
    public int getCapacity() {
        return GENERATED_AMOUNT;
    }

    @Override
    public boolean doesHatchMeetConditionsToGenerate() {
        return true;
    }

    @Override
    public void generateParticles(World aWorld, String name) {}

    @Override
    public ITexture[] getTexturesActive(ITexture aBaseTexture) {
        return new ITexture[] { aBaseTexture, TextureFactory.of(OVERLAY_DISTILLED_WATER) };
    }

    @Override
    public ITexture[] getTexturesInactive(ITexture aBaseTexture) {
        return new ITexture[] { aBaseTexture, TextureFactory.of(OVERLAY_DISTILLED_WATER) };
    }

    @Override
    public synchronized String[] getDescription() {
        return new String[0];
    }
}
