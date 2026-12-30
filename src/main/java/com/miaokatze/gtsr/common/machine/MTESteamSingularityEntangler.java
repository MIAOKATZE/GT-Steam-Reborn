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
import static gregtech.api.util.GTStructureUtility.ofFrame;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.event.GTSRSingularityOverlimitEvent;
import com.miaokatze.gtsr.common.event.GTSRSingularityStructCollapseEvent;
import com.miaokatze.gtsr.common.gui.MTESteamSingularityEntanglerGui;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;

/** Tier 1 steam entanglement machine. */
@IMetaTileEntity.SkipGenerateDescription
public class MTESteamSingularityEntangler extends MTESingularityMachineBase implements ISurvivalConstructable {

    private int mCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";

    /** T5 超限上限（%）：>500 触发装置超限爆炸链（沿用 SSE 自身 > 语义，v1.2 拍板） */
    private static final double OVERLIMIT_CAP = 500.0d;
    /** 结构崩解失稳阈值（%）：>100 触发结构崩解爆炸链 */
    private static final double INSTABILITY_COLLAPSE_THRESHOLD = 100.0d;

    private static IStructureDefinition<MTESteamSingularityEntangler> definition;

    public MTESteamSingularityEntangler(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTESteamSingularityEntangler(String aName) {
        super(aName);
        registerProgressEntries();
    }

    /** 注册终端数值词条（顺序 = GUI 显示顺序；热量 mHeat 口径 0-1，显示 ×100） */
    private void registerProgressEntries() {
        registerEntry("temperature", "gtsr.gui.entangler.heat", "%.2f%%", EnumChatFormatting.RED, () -> mHeat * 100.0d);
        // T5 超限/失稳词条（全部 .showZero()：0% 为安全态，GUI/红石仓监控需常显，v1.20.22 零值默认隐藏约定）
        registerEntry(
            GTSRProgressEntry
                .of("overlimit", "gtsr.gui.entangler.overlimit", "%.2f%%", EnumChatFormatting.RED, () -> mOverlimit)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "instability",
                    "gtsr.gui.entangler.instability",
                    "%.2f%%",
                    EnumChatFormatting.GOLD,
                    () -> mInstability)
                .showZero());
    }

    // region T5 超限模式（v1.2 §4）：超限 0-500% + 失稳 0-100%，双爆炸链首触即止；不实装撕裂

    @Override
    protected boolean hasOverlimitMechanics() {
        return true;
    }

    /** SSE 热量乘数：(1 + 超限/100)，500% 封顶 6×（不加失稳项，与 CESS 对称，v1.2 §4-35） */
    @Override
    protected double getHeatMultiplier() {
        return 1.0d + mOverlimit / 100.0d;
    }

    /** 双流体消耗：pyrotheum 提超限 + cryotheum 降温/超扣停机（与 CESS 同款，基类共享实现） */
    @Override
    protected void consumeOverlimitFluids() {
        consumePyrotheumAndCryotheum();
    }

    /**
     * 双爆炸链（顺序首触即止，v1.2 §4-34）：装置超限（>500%）→ 结构崩解（失稳>100%）。
     * 失控奇点参数 `40 80 5 4800 0 black 60`（duration 4800 tick = 4 分钟自毁，attribute 0 普通吸收）。
     */
    @Override
    protected boolean checkOverlimitExplosionChain() {
        if (mOverlimit > OVERLIMIT_CAP) {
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
        return false;
    }

    // endregion

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamSingularityEntangler(mName);
    }

    @Override
    protected int getRequiredTier() {
        return 1;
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
        return GTSRRecipeMaps.steamSingularityEntanglerRecipes;
    }

    private static IStructureDefinition<MTESteamSingularityEntangler> createStructureDefinition(MachineShape shape) {
        int casingIndex = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
        var builder = StructureDefinition.<MTESteamSingularityEntangler>builder()
            .addChannel("casing", 1, 1);
        shape.addTo(builder);
        return builder
            .addElement(
                'A',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTESteamSingularityEntangler.class).atLeast(SingularityHatchElement.SteamInput)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamInputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamOutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamOutputHatch)
                            .casingIndex(casingIndex)
                            .hint(2)
                            .build(),
                        onElementPass(t -> t.mCasingCount++, ofBlock(GregTechAPI.sBlockCasings2, 0)))))
            .addElement('B', ofBlock(GregTechAPI.sBlockCasings2, 13))
            .addElement('C', ofFrame(Materials.Steel))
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
        return MachineShape.of(ControllerRevision.STEAM_SINGULARITY_ENTANGLER);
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
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        PipelessSteamSupport.clear(this);
        mCasingCount = 0;
        mPressureSteamInputs.clear();
        mTier = getRequiredTier();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) return;
        if (mCasingCount < minimumCasings(machineShape(), STRUCTURE_PIECE_MAIN)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if ((mInputHatches.isEmpty() && (mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0))
            || mOutputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        updateAllHatchTextures();
    }

    @Override
    @Nullable
    protected EntanglementSpec getEntanglementSpec() {
        // D 定位块：形状偏移 (a+15, b-8, c+10)，经 ExtendedFacing 换算世界偏移（与 checkPiece 同源映射）
        SingularityPreset visual = SingularityPreset.ENTANGLER_CORONA;
        Vec3Impl off = visual.offset(getExtendedFacing());
        return new EntanglementSpec(
            off.get0(),
            off.get1(),
            off.get2(),
            9.0D,
            0.0D,
            0.0D,
            -1,
            -1,
            steamColor("white"),
            40.0D,
            visual);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        ControllerTooltips.addReviewedStructure(tt, ControllerRevision.STEAM_SINGULARITY_ENTANGLER);
        return tt.toolTipFinisher();
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return processAggregationCycle();
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        // Old mode keys are intentionally ignored; this machine is permanently tier 1 aggregation.
        mTier = 1;
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new MTESteamSingularityEntanglerGui(this);
    }
}
