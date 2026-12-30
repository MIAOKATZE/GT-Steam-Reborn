// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.FluidTankInfo;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.gui.MTEDenseStateManipulatorGui;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;

/** Tier 2 dense steam compressor/decompressor（致密态蒸汽操控装置，就地升级自致密态操控机）。 */
@IMetaTileEntity.SkipGenerateDescription
public class MTEDenseStateManipulator extends MTESingularityMachineBase implements ISurvivalConstructable {

    private int mCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";

    private static final long DENSE_COMPRESSION_RATIO = 1000L;

    private static IStructureDefinition<MTEDenseStateManipulator> definition;

    public static final int MODE_COMPRESS = 0;
    public static final int MODE_DECOMPRESS = 1;

    public int mMode = MODE_COMPRESS;
    private double mAccum = 0.0d;
    private int mAccumGrade = -1;

    private static IIconContainer OVERLAY_OFF;
    private static IIconContainer OVERLAY_ON;

    public MTEDenseStateManipulator(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    public MTEDenseStateManipulator(String aName) {
        super(aName);
    }

    @Override
    protected String getTooltipKeyPrefix() {
        return "gtsr.tooltip.dense_state_manipulator.";
    }

    @Override
    public String getGuiKeyPrefix() {
        return "gtsr.gui.dense_state_manipulator.";
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEDenseStateManipulator(mName);
    }

    @Override
    protected int getRequiredTier() {
        return 2;
    }

    @Override
    protected boolean includeDenseSteam() {
        return false;
    }

    // NEI 展示用伪合成表：实际处理逻辑在 checkProcessing()，本 map 仅用于 NEI 显示。
    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.denseStateManipulatorRecipes;
    }

    @Override
    protected boolean requiresOutputHatch() {
        return true;
    }

    @Override
    protected boolean requiresInputBus() {
        return true;
    }

    @Override
    protected boolean shouldRenderEntanglementSingularity(IGregTechTileEntity aBaseMetaTileEntity) {
        // v1.10.59：关机奇点消失；奇点模式倒计时未耗尽（模式持续中）时豁免，模式退出或结构破坏才消失
        return mMachine && (aBaseMetaTileEntity.isAllowedToWork() || mSingularityMode > 0);
    }

    @Override
    public boolean isDenseStateManipulator() {
        return true;
    }

    @Override
    public int getModeForGui() {
        return mMode;
    }

    @Override
    public boolean isHideTierInGui() {
        // v1.10.59：单级机器不显示等级
        return true;
    }

    @Override
    protected int getCasingTextureIndex() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings8, 6);
    }

    @Override
    protected int getHatchCasingTextureIndex() {
        return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings8, 6);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister aBlockIconRegister) {
        OVERLAY_OFF = Textures.BlockIcons.custom("gtsr:MTESingularityDrillingHub_OFF");
        OVERLAY_ON = Textures.BlockIcons.custom("gtsr:MTESingularityDrillingHub_ON");
        super.registerIcons(aBlockIconRegister);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int colorIndex, boolean aActive, boolean redstoneLevel) {
        int casingIndex = getCasingTextureIndex();
        if (side == facing) {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex),
                TextureFactory.of(aActive ? OVERLAY_ON : OVERLAY_OFF) };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex) };
    }

    private static IStructureDefinition<MTEDenseStateManipulator> createStructureDefinition(MachineShape shape) {
        int casingIndex = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings8, 6);
        var builder = StructureDefinition.<MTEDenseStateManipulator>builder();
        shape.addTo(builder);
        return builder
            .addElement(
                'E',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTEDenseStateManipulator.class)
                            .atLeast(SingularityHatchElement.SteamInput, gregtech.api.enums.HatchElement.Maintenance)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEDenseStateManipulator.class).atLeast(SingularityHatchElement.FuelInputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEDenseStateManipulator.class).atLeast(SingularityHatchElement.SteamInputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEDenseStateManipulator.class).atLeast(SingularityHatchElement.SteamOutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTEDenseStateManipulator.class)
                            .atLeast(SingularityHatchElement.SteamOutputHatch)
                            .casingIndex(casingIndex)
                            .hint(2)
                            .build(),
                        onElementPass(t -> t.mCasingCount++, ofBlock(GregTechAPI.sBlockCasings8, 6)))))
            .addElement('-', isAir())
            .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public IStructureDefinition<MTESingularityMachineBase> getStructureDefinition() {
        if (definition == null) definition = createStructureDefinition(machineShape());
        return (IStructureDefinition<MTESingularityMachineBase>) (IStructureDefinition<?>) definition;
    }

    private MachineShape machineShape() {
        return MachineShape.of(ControllerRevision.DENSE_STATE_MANIPULATOR);
    }

    private Offsets mainOffsets() {
        return machineShape().offsets(STRUCTURE_PIECE_MAIN);
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        Offsets offsets = mainOffsets();
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        Offsets offsets = mainOffsets();
        return survivalBuildPiece(
            STRUCTURE_PIECE_MAIN,
            stackSize,
            offsets.a(),
            offsets.b(),
            offsets.c(),
            elementBudget,
            env,
            false,
            true);
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return true;
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        PipelessSteamSupport.clear(this);
        mCasingCount = 0;
        mPressureSteamInputs.clear();
        mTier = getRequiredTier();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) return;
        checkHasMaintenanceHatch(errors);
        if (mCasingCount < minimumCasings(machineShape(), STRUCTURE_PIECE_MAIN)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if (mInputHatches.isEmpty() && (mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (requiresInputBus() && mInputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (requiresOutputHatch() && mOutputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        updateAllHatchTextures();
    }

    @Override
    protected List<EntanglementSpec> getEntanglementSpecs() {
        // 两个失控奇点定位位：F1 形状偏移 (0,-3,9)、F2 (14,-3,9)，经 ExtendedFacing 换算世界偏移（与 checkPiece 同源映射）。
        // 左白（range 14，fxRadius 30）/右灰（range 8，fxRadius 10）双失控节点动画（nullplus 无电弧，吸积盘 3+辉光）。
        Vec3Impl left = SingularityPreset.DENSE_DRIVER.offset(getExtendedFacing());
        Vec3Impl right = SingularityPreset.DENSE_ANVIL.offset(getExtendedFacing());
        return Arrays.asList(
            new EntanglementSpec(
                left.get0(),
                left.get1(),
                left.get2(),
                14.0D,
                0.0D,
                0.0D,
                -1,
                -3,
                "white",
                30.0D,
                SingularityPreset.DENSE_DRIVER),
            new EntanglementSpec(
                right.get0(),
                right.get1(),
                right.get2(),
                8.0D,
                0.0D,
                0.0D,
                -1,
                -3,
                "gray",
                10.0D,
                SingularityPreset.DENSE_ANVIL));
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        ControllerTooltips.addReviewedStructure(tt, ControllerRevision.DENSE_STATE_MANIPULATOR);
        return tt.toolTipFinisher();
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (mMode == MODE_DECOMPRESS) return processDecompressionCycle();
        mMode = MODE_COMPRESS;
        return processCompressionCycle();
    }

    /**
     * 尝试进入奇点模式：临界奇点优先（与 CMA/MSTA 一致），失败再试普通奇点；
     * v1.10.8 教训——调用前必须确认有流体可吞噬（本方法只消耗奇点，不验证流体）。
     */
    private boolean enterSingularityModeIfPossible() {
        if (consumeSingularityFromInputBuses(1, getSingularityItemForMode(2))) {
            mSingularityMode = 2;
            mSingularityModeTicks = getSingularityDurationTicks();
            getBaseMetaTileEntity().markDirty();
            return true;
        }
        if (consumeSingularityFromInputBuses(1, getSingularityItemForMode(1))) {
            mSingularityMode = 1;
            mSingularityModeTicks = getSingularityDurationTicks();
            getBaseMetaTileEntity().markDirty();
            return true;
        }
        return false;
    }

    private CheckRecipeResult processCompressionCycle() {
        if (mAccum < 1.0d) {
            int grade = findHighestGrade(false);
            if (grade < 0) return CheckRecipeResultRegistry.NO_RECIPE;
            long amount = sumGrade(grade, false);
            if (amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
            // v1.10.8：确认有流体可吞噬后才消耗奇点进入模式（原实现先扣燃料后验流体，
            // 无流体时燃料已扣、mFuelTicks=12000 空转 10 分钟）。
            if (mSingularityMode == 0) {
                if (!enterSingularityModeIfPossible()) return CheckRecipeResultRegistry.NO_RECIPE;
            }
            amount = drainGradePaid(grade, false);
            if (amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
            // v1.10.8：等级切换保留已累积量（按原等级比例折算续算），
            // 原实现 mAccum=0 使混合等级输入永久零产出、流体与燃料纯消耗。
            if (mAccumGrade >= 0 && grade != mAccumGrade) {
                mAccum = mAccum * getGradeRatio(mAccumGrade) / getGradeRatio(grade);
            }
            mAccumGrade = grade;
            mAccum += (double) amount / DENSE_COMPRESSION_RATIO * getSingularityOutputCoefficient();
        } else if (mSingularityMode == 0) {
            // 输出阶段模式耗尽：工作上下文内重新进入（输出未达 1 单位、无流体可吞时也需维持模式）
            if (!enterSingularityModeIfPossible()) return CheckRecipeResultRegistry.NO_RECIPE;
        }

        long output = (long) Math.floor(mAccum);
        if (output <= 0) {
            startCycle();
            return CheckRecipeResultRegistry.SUCCESSFUL;
        }
        if (mAccumGrade < 0) {
            mAccum = 0.0d;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        FluidStack dense = FluidRegistry
            .getFluidStack(DENSE_FLUID_NAMES[mAccumGrade], (int) Math.min(output, Integer.MAX_VALUE));
        if (dense == null || dense.amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
        mAccum -= fillOutput(dense);
        startCycle();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    private CheckRecipeResult processDecompressionCycle() {
        if (mAccum < 1.0d) {
            int grade = findHighestDenseGrade();
            if (grade < 0) return CheckRecipeResultRegistry.NO_RECIPE;
            long amount = sumDenseGrade(grade);
            if (amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
            // v1.10.8：确认有流体可吞噬后才消耗奇点进入模式（同 compression）
            if (mSingularityMode == 0) {
                if (!enterSingularityModeIfPossible()) return CheckRecipeResultRegistry.NO_RECIPE;
            }
            amount = drainDenseGrade(grade);
            if (amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
            // v1.10.8：等级切换保留已累积量（同 compression 折算续算）
            if (mAccumGrade >= 0 && grade != mAccumGrade) {
                mAccum = mAccum * getGradeRatio(mAccumGrade) / getGradeRatio(grade);
            }
            mAccumGrade = grade;
            mAccum += (double) amount * DENSE_COMPRESSION_RATIO * getSingularityOutputCoefficient();
        } else if (mSingularityMode == 0) {
            // 输出阶段模式耗尽：工作上下文内重新进入
            if (!enterSingularityModeIfPossible()) return CheckRecipeResultRegistry.NO_RECIPE;
        }

        long output = (long) Math.floor(mAccum);
        if (output <= 0) {
            startCycle();
            return CheckRecipeResultRegistry.SUCCESSFUL;
        }
        if (mAccumGrade < 0) {
            mAccum = 0.0d;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        FluidStack steam = FluidRegistry
            .getFluidStack(NORMAL_FLUID_NAMES[mAccumGrade], (int) Math.min(output, Integer.MAX_VALUE));
        if (steam == null || steam.amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
        mAccum -= fillOutput(steam);
        startCycle();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    /** v1.10.59：普通奇点模式 -20% 输出损失（压缩与解压均生效），临界奇点模式无损。 */
    private double getSingularityOutputCoefficient() {
        return mSingularityMode == 1 ? 0.8d : 1.0d;
    }

    /** 等级能量折算基准（与 GRADE_COEF 一致：grade0=0.5、grade1=1.0、grade2=2.0）。 */
    private double getGradeRatio(int grade) {
        return GRADE_COEF[grade];
    }

    private int findHighestDenseGrade() {
        for (int grade = 2; grade >= 0; grade--) {
            if (probeGrade(grade, false, true)) return grade;
        }
        return -1;
    }

    private long sumDenseGrade(int grade) {
        long amount = 0;
        FluidStack request = FluidRegistry.getFluidStack(DENSE_FLUID_NAMES[grade], 1);
        if (request == null) return 0;
        for (gregtech.api.metatileentity.implementations.MTEHatch hatch : getSteamInputHatches()) {
            FluidTankInfo[] tanks = GTSRHatchFluidAccess.inputTanks(hatch);
            if (tanks == null) continue;
            for (FluidTankInfo tank : tanks) {
                if (tank != null && tank.fluid != null && tank.fluid.isFluidEqual(request)) amount += tank.fluid.amount;
            }
        }
        return amount;
    }

    private long drainDenseGrade(int grade) {
        FluidStack request = FluidRegistry.getFluidStack(DENSE_FLUID_NAMES[grade], 1);
        if (request == null) return 0;
        long paid = 0;
        for (gregtech.api.metatileentity.implementations.MTEHatch hatch : GTUtility
            .validMTEList(getSteamInputHatches())) {
            // A native ME drain inside a recipe window is only a reservation. Account for real
            // powered extraction instead, including partial/zero receipts and shared networks.
            FluidStack full = request.copy();
            full.amount = Integer.MAX_VALUE;
            paid += GTSRHatchFluidAccess.drainFluidExact(hatch, full);
        }
        return paid;
    }

    @Override
    protected boolean shouldDecayHeat() {
        return false;
    }

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        if (aPlayer.worldObj.isRemote) return;
        if (mTier < 2) {
            GTUtility.sendChatTrans(aPlayer, "gtsr.chat.compressor_mode.require_tier2");
            return;
        }
        mMode = mMode == MODE_COMPRESS ? MODE_DECOMPRESS : MODE_COMPRESS;
        // 切换压缩/解压重置奇点模式与累积量
        mSingularityMode = 0;
        mSingularityModeTicks = 0;
        mAccum = 0.0d;
        mAccumGrade = -1;
        String key = mMode == MODE_COMPRESS ? "gtsr.chat.compressor_mode.on.compress"
            : "gtsr.chat.compressor_mode.on.decompress";
        GTUtility.sendChatTrans(aPlayer, key);
        getBaseMetaTileEntity().markDirty();
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        // 奇点倒计时/消耗已由 MTESingularityModeMachineBase.onPostTick 统一处理——关机仅计时、工作才消耗
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mMode", mMode);
        aNBT.setDouble("mAccum", mAccum);
        aNBT.setInteger("mAccumGrade", mAccumGrade);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mMode = aNBT.getInteger("mMode") == MODE_DECOMPRESS ? MODE_DECOMPRESS : MODE_COMPRESS;
        mAccum = aNBT.getDouble("mAccum");
        mAccumGrade = aNBT.getInteger("mAccumGrade");
    }

    @Override
    public String[] getInfoData() {
        String tooltipKeyPrefix = getTooltipKeyPrefix();
        String guiKeyPrefix = getGuiKeyPrefix();
        ArrayList<String> info = new ArrayList<>();
        info.add(
            EnumChatFormatting.BLUE + StatCollector.translateToLocal(tooltipKeyPrefix + "type")
                + EnumChatFormatting.RESET);
        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }
        // v1.10.59：燃料行 → 奇点模式行（与 GUI 终端一致）；单级机器不再显示 tier 行
        String singularityValue = mSingularityMode == 0
            ? StatCollector.translateToLocal(guiKeyPrefix + "singularity_off")
            : (mSingularityMode == 2 ? StatCollector.translateToLocal(guiKeyPrefix + "singularity_critical")
                : StatCollector.translateToLocal(guiKeyPrefix + "singularity_steam"))
                + String.format(" %ds", mSingularityModeTicks / 20);
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal(guiKeyPrefix + "singularity_mode")
                + EnumChatFormatting.RED
                + singularityValue
                + EnumChatFormatting.RESET);
        return info.toArray(new String[0]);
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new MTEDenseStateManipulatorGui(this);
    }
}
