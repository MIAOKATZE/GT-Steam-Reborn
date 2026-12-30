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

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.event.GTSRSingularityDimSolidifyEvent;
import com.miaokatze.gtsr.common.event.GTSRSingularityDimTearEvent;
import com.miaokatze.gtsr.common.event.GTSRSingularityOverlimitEvent;
import com.miaokatze.gtsr.common.event.GTSRSingularityStructCollapseEvent;
import com.miaokatze.gtsr.common.gui.MTECriticalSingularityCompressorGui;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;

/** Tier 2 steam entanglement machine. */
@IMetaTileEntity.SkipGenerateDescription
public class MTECriticalSingularityCompressor extends MTESingularityMachineBase
    implements ISurvivalConstructable, MachineVisualHost {

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .decorative("/assets/gtsr/machinevisual/reviewed/critical_singularity_compressor.json");
    private final MachineVisualState workVisualState = new MachineVisualState();

    @Override
    public MachineVisualState visualState() {
        return workVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return WORK_VISUAL;
    }

    @Override
    public void onPostTick(IGregTechTileEntity tile, long tick) {
        super.onPostTick(tile, tick);
        if (tile.isServerSide() && mMachine) {
            workVisualState.advanced(tick);
        }
        workVisualState.observe(this, tick, mMachine, 0, 1, true);
    }

    private int mCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";

    /** T6 超限上限（%）：>=1000 触发装置超限爆炸链（v1.1 §2.4） */
    private static final double OVERLIMIT_CAP = 1000.0d;
    /** 结构崩解失稳阈值（%）：>100 触发结构崩解爆炸链 */
    private static final double INSTABILITY_COLLAPSE_THRESHOLD = 100.0d;
    /** 维度撕裂爆炸阈值（%）：>100 触发维度撕裂爆炸链（紫色 rogue） */
    private static final double TEAR_THRESHOLD = 100.0d;
    /** 撕裂积累条件（v1.1 §2.6）：失稳 > 50 且超限 > 800（同条件机内奇点变紫） */
    private static final double TEAR_INSTABILITY_GATE = 50.0d;
    private static final double TEAR_OVERLIMIT_GATE = 800.0d;
    /** UU 物质流体双名（CMA:1325-1329 同款：GTNH 注册名 ic2uumatter 优先，回退旧名 uumatter） */
    private static final String UU_MATTER_FLUID_NAME = "ic2uumatter";
    private static final String UU_MATTER_FLUID_NAME_LEGACY = "uumatter";

    private static IStructureDefinition<MTECriticalSingularityCompressor> definition;

    public MTECriticalSingularityCompressor(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTECriticalSingularityCompressor(String aName) {
        super(aName);
        registerProgressEntries();
    }

    /** 注册终端数值词条（顺序 = GUI 显示顺序；热量 mHeat 口径 0-1，显示 ×100） */
    private void registerProgressEntries() {
        registerEntry(
            "temperature",
            "gtsr.gui.critical_singularity_compressor.heat",
            "%.2f%%",
            EnumChatFormatting.RED,
            () -> mHeat * 100.0d);
        // T6 超限/失稳/撕裂词条（全部 .showZero()：0% 为安全态，GUI/红石仓监控需常显，v1.20.22 零值默认隐藏约定）
        registerEntry(
            GTSRProgressEntry
                .of(
                    "overlimit",
                    "gtsr.gui.critical_singularity_compressor.overlimit",
                    "%.2f%%",
                    EnumChatFormatting.RED,
                    () -> mOverlimit)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "instability",
                    "gtsr.gui.critical_singularity_compressor.instability",
                    "%.2f%%",
                    EnumChatFormatting.GOLD,
                    () -> mInstability)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "tear",
                    "gtsr.gui.critical_singularity_compressor.tear",
                    "%.2f%%",
                    EnumChatFormatting.LIGHT_PURPLE,
                    () -> mTear)
                .showZero());
    }

    // region T6 超限模式（v1.1 机制不变，v1.2 适配）：三值全实装，三爆炸链首触即止

    /** 本秒是否实扣过 UU 物质（蠕变豁免：无 UU 时撕裂每秒 +0.1）；仅服务端秒级管线内读写 */
    private boolean mUUConsumedThisSecond = false;

    @Override
    protected boolean hasOverlimitMechanics() {
        return true;
    }

    @Override
    protected boolean hasTearMechanics() {
        return true;
    }

    /** CESS 热量乘数：(1 + 超限/100)(1 + 撕裂/100)（与 SSE 对称：两者均无失稳项，v1.2 §4-35） */
    @Override
    protected double getHeatMultiplier() {
        return (1.0d + mOverlimit / 100.0d) * (1.0d + mTear / 100.0d);
    }

    /**
     * 三流体消耗：pyrotheum 提超限 + cryotheum 降温/超扣停机（基类共享实现）+ UU 物质降撕裂/超扣停机。
     */
    @Override
    protected void consumeOverlimitFluids() {
        mUUConsumedThisSecond = false;
        consumePyrotheumAndCryotheum();
        // UU 物质（双名探测）：全量消耗 → 撕裂 -0.001x；超扣（减少量 > 当前撕裂）→ clamp 0 + 停机 + 聊天「维度固化→停机」
        FluidStack uuProbe = FluidRegistry.getFluidStack(UU_MATTER_FLUID_NAME, 1);
        if (uuProbe == null) uuProbe = FluidRegistry.getFluidStack(UU_MATTER_FLUID_NAME_LEGACY, 1);
        long uu = drainAllOfFluid(uuProbe);
        if (uu > 0) {
            mUUConsumedThisSecond = true;
            double reduction = 0.001d * uu;
            if (reduction > mTear) {
                mTear = 0.0d;
                GTSRSingularityDimSolidifyEvent event = newMachineEvent(GTSRSingularityDimSolidifyEvent::new);
                event.setBroadcast(true)
                    .sendChat(); // 聊天先于停机发送
                getBaseMetaTileEntity().disableWorking();
            } else {
                mTear -= reduction;
            }
        }
    }

    /**
     * 撕裂积累（v1.1 §2.6）：工作中且失稳>50 且超限>800 → 每秒 +失稳/100+超限/1000；
     * 蠕变：工作中且撕裂>0 且本秒未实扣 UU → 每秒 +0.1。（停机衰减与爆炸链由基类管线统一处理）
     */
    @Override
    protected void accumulateTear(boolean working) {
        if (working && mInstability > TEAR_INSTABILITY_GATE && mOverlimit > TEAR_OVERLIMIT_GATE) {
            mTear += mInstability / 100.0d + mOverlimit / 1000.0d;
        }
        if (working && mTear > 0.0d && !mUUConsumedThisSecond) {
            mTear += 0.1d; // 蠕变
        }
    }

    /** 撕裂积累条件成立（失稳>50 且超限>800）：机内奇点 spec 颜色 gray→purple 的同一状态源 */
    private boolean isTearAccumulating() {
        return mInstability > TEAR_INSTABILITY_GATE && mOverlimit > TEAR_OVERLIMIT_GATE;
    }

    /**
     * 三爆炸链（顺序首触即止，v1.1 §2.7）：装置超限（>=1000%）→ 结构崩解（失稳>100%）→ 维度撕裂（>100%，紫色 rogue）。
     * 装置超限/结构崩解黑色 rogue `20 5 5 1200 0 black 60`（60 秒自毁）；维度撕裂紫色 rogue `50 20 10 24000 0 purple 100`（20 分钟）。
     */
    @Override
    protected boolean checkOverlimitExplosionChain() {
        if (mOverlimit >= OVERLIMIT_CAP) {
            detonateRunawaySingularity(
                newMachineEvent(GTSRSingularityOverlimitEvent::new),
                40.0d,
                80.0d,
                5.0d,
                4800,
                0,
                "black",
                60.0d);
            return true;
        }
        if (mInstability > INSTABILITY_COLLAPSE_THRESHOLD) {
            detonateRunawaySingularity(
                newMachineEvent(GTSRSingularityStructCollapseEvent::new),
                40.0d,
                80.0d,
                5.0d,
                4800,
                0,
                "black",
                60.0d);
            return true;
        }
        if (mTear > TEAR_THRESHOLD) {
            detonateRunawaySingularity(
                newMachineEvent(GTSRSingularityDimTearEvent::new),
                90.0d,
                240.0d,
                15.0d,
                24000,
                0,
                "black",
                100.0d);
            return true;
        }
        return false;
    }

    // endregion

    @Override
    protected String getTooltipKeyPrefix() {
        return "gtsr.tooltip.critical_singularity_compressor.";
    }

    @Override
    public String getGuiKeyPrefix() {
        return "gtsr.gui.critical_singularity_compressor.";
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTECriticalSingularityCompressor(mName);
    }

    @Override
    protected int getRequiredTier() {
        return 2;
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
    protected boolean includeDenseSteam() {
        return true;
    }

    // v1.10.59 单级机器不显示等级
    @Override
    public boolean isHideTierInGui() {
        return true;
    }

    // NEI 展示用伪合成表：实际处理逻辑在 checkProcessing()，本 map 仅用于 NEI 显示。
    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.criticalSingularityCompressorRecipes;
    }

    // 奇点模式预留出口：输入总线可放置但非必需，后续接入奇点模式时恢复强制并接通消费逻辑
    @Override
    protected boolean requiresInputBus() {
        return false;
    }

    private static IStructureDefinition<MTECriticalSingularityCompressor> createStructureDefinition(
        MachineShape shape) {
        int casingIndex = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings8, 6);
        var builder = StructureDefinition.<MTECriticalSingularityCompressor>builder();
        shape.addTo(builder);
        return builder.addElement('-', isAir())
            .addElement(
                'G',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTECriticalSingularityCompressor.class)
                            .atLeast(SingularityHatchElement.SteamInput, gregtech.api.enums.HatchElement.Maintenance)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTECriticalSingularityCompressor.class)
                            .atLeast(SingularityHatchElement.SteamInputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTECriticalSingularityCompressor.class)
                            .atLeast(SingularityHatchElement.SteamOutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTECriticalSingularityCompressor.class)
                            .atLeast(SingularityHatchElement.SteamOutputHatch)
                            .casingIndex(casingIndex)
                            .hint(2)
                            .build(),
                        onElementPass(t -> t.mCasingCount++, ofBlock(GregTechAPI.sBlockCasings8, 6)))))
            .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public IStructureDefinition<MTESingularityMachineBase> getStructureDefinition() {
        if (definition == null) definition = createStructureDefinition(machineShape());
        return (IStructureDefinition<MTESingularityMachineBase>) (IStructureDefinition<?>) definition;
    }

    private MachineShape machineShape() {
        return MachineShape.of(ControllerRevision.CRITICAL_SINGULARITY_COMPRESSOR);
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

        if ((mInputHatches.isEmpty() && (mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0))
            || mOutputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (requiresInputBus() && mInputBusses.isEmpty() && mDualInputHatches.isEmpty()) {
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
    @Nullable
    protected EntanglementSpec getEntanglementSpec() {
        // I 定位块：形状偏移 (a+0, b+0, c+11)（I 字符在 slice10 行13 列13，控制器在 slice10 行2 列13），
        // 经 ExtendedFacing 换算世界偏移（与 checkPiece 同源映射）
        SingularityPreset visual = SingularityPreset.COMPRESSOR_LOCK;
        Vec3Impl off = visual.offset(getExtendedFacing());
        // T6 状态化颜色（v1.1 §2.6）：撕裂积累条件成立 → purple，解除 → gray；
        // 颜色随 spec 变化由基类自愈分支（参数比对不符即 setParams 重应用）自动落到机内奇点
        String color = isTearAccumulating() ? "purple" : steamColor("gray");
        return new EntanglementSpec(off.get0(), off.get1(), off.get2(), 9.0D, 0.0D, 0.0D, -1, -1, color, 40.0D, visual);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        ControllerTooltips.addReviewedStructure(tt, ControllerRevision.CRITICAL_SINGULARITY_COMPRESSOR);
        return tt.toolTipFinisher();
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return processAggregationCycle();
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new MTECriticalSingularityCompressorGui(this);
    }
}
