// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.api.enums.GTSRHatchElement.SteamOutputBus;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.fillReviewedWater;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;
import static gregtech.api.util.GTStructureUtility.ofAnyWater;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.IAlignmentLimits;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.IShiftRightClickDecalcifiable;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.GTSRWorkingFluidPayment;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.event.GTSRMachineEvent;
import com.miaokatze.gtsr.common.gui.MTELargeGeothermalSteamBoilerGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamOutputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamOutputHatch;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.ItemMachines;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.IDualInputHatch;

@IMetaTileEntity.SkipGenerateDescription
public class MTELargeGeothermalSteamBoiler extends MTEGTSRMultiBlockBase<MTELargeGeothermalSteamBoiler> implements
    IConstructable, ISurvivalConstructable, IShiftRightClickDecalcifiable, MachineVisualHost, FireboxEffects.Host {

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .effects("large_geothermal_steam_boiler", -3, -1, -1, 4, 7, 6);
    private final MachineVisualState workVisualState = new MachineVisualState();
    private long workVisualClientTicks;

    /** Actual client onPostTick calls, independent of work state, snapshot freshness and effect quality. */
    public long getWorkVisualClientTicks() {
        return workVisualClientTicks;
    }

    @Override
    public MachineVisualState visualState() {
        return workVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return WORK_VISUAL;
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        super.incrementProgressTime();
        workVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 71;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 3;
    private static final int VERTICAL_OFF_SET = 6;
    private static final int DEPTH_OFF_SET = 1;

    // GTUDK 导出结构（plan/大型地热锅炉等级2.java）：8 层 × 7 行 × 7 列；'~' 控制器在 (列 3, 层 6, 行 1)；
    // b=slice（层，顶→底）、c=row（深度线，前面第一）、a=char（列，自左向右）；
    // 字母语义：A=外壳+仓口、B=齿轮箱、C=管道、D=燃烧室、E=框架、F=泥土位（注水）、G=草方块位（粒子）、'-'=空气
    private static final String[][] SHAPE_MAIN = {
        { "       ", " EAAAE ", " AGGGA ", " AGGGA ", " AGGGA ", " EAAAE ", "       " },
        { "       ", " EAAAE ", " AEEEA ", " AEEEA ", " AEEEA ", " EAAAE ", "       " },
        { "       ", " EAAAE ", " A---A ", " A---A ", " A---A ", " EAAAE ", "       " },
        { "       ", " EAAAE ", " A---A ", " A---A ", " A---A ", " EAAAE ", "       " },
        { "       ", " ECCCE ", " C---C ", " C---C ", " C---C ", " ECCCE ", "       " },
        { " E   E ", "EBAAABE", " AFFFA ", " AFFFA ", " AFFFA ", "EBAAABE", " E   E " },
        { " E   E ", "EBA~ABE", " AFFFA ", " AFFFA ", " AFFFA ", "EBAAABE", " E   E " },
        { " E   E ", "EBDDDBE", " DDDDD ", " DDDDD ", " DDDDD ", "EBDDDBE", " E   E " } };

    private static IStructureDefinition<MTELargeGeothermalSteamBoiler> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTELargeGeothermalSteamBoiler> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);
    private static final NumberFormat numberFormat = NumberFormat.getNumberInstance();

    static {
        numberFormat.setMinimumFractionDigits(3);
        numberFormat.setMaximumFractionDigits(3);
    }

    public int mSetTier = -1;
    protected boolean needsWaterFill = false;
    protected int mCasingCount = 0;
    public double mHeat = 0.0d;
    public int mCurrentSteamOutput = 0;

    // 升温速率整体 ×2（青铜 0.012%/tick、钢 0.006%/tick）；超压模式下再 ×0.2
    private static final double HEAT_UP_BRONZE = 0.00012d;
    private static final double HEAT_UP_STEEL = 0.00006d;
    private static final double HEAT_DOWN = 0.002d;
    // 过热芯片升温速率：0.004%/tick（设计值，慢于钢/青铜，换取超热蒸汽产出）
    // v1.8.8 曾误改为 0.01%/tick 试图修 5% 掉热，真正根因是配方重启 1tick 空窗（v1.8.10 已修）
    private static final double HEAT_UP_CHIP = 0.00004d;

    private static final int[] MAX_OUTPUT = { 60_000, 150_000, 256_000, 400_000, 640_000, 960_000 };

    private static final int BASE_RECIPE_TIME = 60;
    private static final int[] HEATED_RECIPE_TIME = { 200, 100, 64, 40, 24, 12 };
    private static final int OVERHEAT_CHIP_RECIPE_TIME = 80;

    private static final int LAVA_PER_RECIPE = 1000;

    // 钙化延迟为 1 小时；满垢后产出降至 1%，并每 10 分钟向所有者发送提醒
    private static final int STEAM_PER_WATER = 160;
    private static final long CALCIFICATION_DELAY_TICKS = 72_000L;
    private static final long CALCIFICATION_WARN_INTERVAL_TICKS = 600L * 20;
    private long mCalcificationWarnTimer = 0L;

    public double mCalcification = 0.0d;
    public long mRunningTicks = 0L;

    // 超压模式：热量可越过 1.0 升至 2.0，产出/钙化加速；螺丝刀切换，热量跌破 1.0 自动退出
    public boolean mOverpressure = false;
    // 缺水停机标志：水/蒸馏水耗尽时置 true 阻止蒸汽产出（含停机冷却期），玩家重新开机（GUI 电源开关/软锤）时清除
    private boolean mWaterStop = false;
    private final GTSRWorkingFluidPayment lavaPayment = new GTSRWorkingFluidPayment();
    private final GTSRWorkingFluidPayment waterPayment = new GTSRWorkingFluidPayment();
    // 缺水提示已发送（NBT 持久）：每次停机周期只提示一次，重新开机时清除
    private boolean mNoWaterNotified = false;

    private final ArrayList<MTESteamOutputHatch> mSteamOutputHatches = new ArrayList<>();
    private final ArrayList<MTEPressureSteamOutputHatch> mPressureSteamOutputHatches = new ArrayList<>();

    /** Declares the same legal hatch types for world checks, NEI and native construction. */
    private enum GeothermalSteamOutputHatchElement implements IHatchElement<MTELargeGeothermalSteamBoiler> {

        SteamOutput(MTELargeGeothermalSteamBoiler::addSteamOutputToMachineList, MTESteamOutputHatch.class,
            MTEPressureSteamOutputHatch.class) {

            @Override
            public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
                return ImmutableList.of();
            }
        };

        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTELargeGeothermalSteamBoiler> adder;

        @SafeVarargs
        GeothermalSteamOutputHatchElement(IGTHatchAdder<MTELargeGeothermalSteamBoiler> adder,
            Class<? extends IMetaTileEntity>... classes) {
            this.mteClasses = Collections.unmodifiableList(Arrays.asList(classes));
            this.adder = adder;
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return mteClasses;
        }

        @Override
        public IGTHatchAdder<? super MTELargeGeothermalSteamBoiler> adder() {
            return adder;
        }

        @Override
        public long count(MTELargeGeothermalSteamBoiler t) {
            return t.mSteamOutputHatches.size() + t.mPressureSteamOutputHatches.size();
        }

        @Override
        public String getDescriptionLangKey() {
            return "GTSR.HatchElement.GeothermalSteamOutput";
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(getDescriptionLangKey());
        }
    }

    public MTELargeGeothermalSteamBoiler(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTELargeGeothermalSteamBoiler(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（热量/结垢/蒸汽输出，芯片警告行为文本行保留在 GUI）；
    // 三词条零值仍显示——词条渲染默认零值隐藏，热量停机衰减、结垢 0 起步、输出停机归零，
    // 不加 showZero 会让停机/新机锅炉词条整行消失（v1.20.22 修复）
    private void registerProgressEntries() {
        registerEntry(
            GTSRProgressEntry
                .of(
                    "temperature",
                    "gtsr.gui.geothermal_boiler.heat",
                    "%.3f%%",
                    EnumChatFormatting.GOLD,
                    () -> mHeat * 100.0d)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "calcification",
                    "gtsr.gui.geothermal_boiler.calcification",
                    "%.3f%%",
                    EnumChatFormatting.RED,
                    () -> mCalcification * 100.0d)
                .showZero());
        // 蒸汽输出行末尾 (蒸汽)/(超热蒸汽) 后缀：formatter 内读机器字段判定
        registerEntry(
            GTSRProgressEntry
                .ofCustom(
                    "steam_output",
                    "gtsr.gui.geothermal_boiler.steam_output",
                    EnumChatFormatting.AQUA,
                    () -> mCurrentSteamOutput,
                    v -> NumberFormatUtil.formatNumber((long) v) + " L/s "
                        + EnumChatFormatting.WHITE
                        + (hasOverheatChip() ? StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.superheated")
                            : StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.steam")))
                .showZero());
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTELargeGeothermalSteamBoiler(mName);
    }

    public String getMachineType() {
        return "Geothermal Boiler";
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.geothermalSteamBoilerRecipes;
    }

    @Override
    public boolean getDefaultHasMaintenanceChecks() {
        return false;
    }

    @Override
    public boolean shouldDisplayCheckRecipeResult() {
        return false;
    }

    @Override
    public boolean showRecipeTextInGUI() {
        return true;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        return OrdinarySteamMaterials.casingRank(block, meta);
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        return OrdinarySteamMaterials.frameRank(block, meta);
    }

    // v1.10.62：齿轮箱/管道/火箱 tier 提取器——配合 ofBlocksTiered 强制同元素同 tier（等级2 全钢，
    // 修复原 ofChain 双分支 + max setter 使青铜混入钢结构也能成型的问题）
    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        return OrdinarySteamMaterials.gearRank(block, meta);
    }

    @Nullable
    public static Integer getPipeTier(Block block, int meta) {
        return OrdinarySteamMaterials.pipeRank(block, meta);
    }

    @Nullable
    public static Integer getFireboxTier(Block block, int meta) {
        return OrdinarySteamMaterials.fireboxRank(block, meta);
    }

    protected int getCasingTextureID() {
        return OrdinarySteamMaterials.casingTexture(mSetTier);
    }

    protected void updateHatchTexture() {
        int textureID = getCasingTextureID();
        // v1.9.41 修复：补充 mOutputHatches——v1.9.40 开放 OutputHatch 位后，ME 输出仓/普通输出仓
        // 注册到 mOutputHatches，此前仅被结构 adder 的 bronzeCasingIndex 初始化，等级2 重刷遗漏
        // 导致底材停留在青铜材质。
        for (MTEHatch h : mInputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mOutputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mOutputBusses) h.updateTexture(textureID);
        for (MTEHatch h : mSteamOutputHatches) h.updateTexture(textureID);
        for (MTEHatch h : mPressureSteamOutputHatches) h.updateTexture(textureID);
        // v1.10.6：样板仓（mDualInputHatches）纹理更新（InputHatch 元素可接受样板仓）
        for (IDualInputHatch dual : mDualInputHatches) {
            if (dual != null) dual.updateTexture(textureID);
        }
    }

    @Override
    public void onValueUpdate(byte aValue) {
        // GT strips bit 7. The active state is on the base tile, leaving bits 0–2 for all six materials.
        int encodedTier = aValue & 0x07;
        mSetTier = encodedTier >= 1 && encodedTier <= 6 ? encodedTier : -1;
        mHeat = ((aValue >> 3) & 0x0F) / 15.0d * 2.0d;
    }

    @Override
    public byte getUpdateData() {
        // 热量 0~2.0（超压模式）量化到 4bit 0~15
        int heatQuantized = (int) Math.round(mHeat / 2.0d * 15.0);
        if (heatQuantized < 0) heatQuantized = 0;
        if (heatQuantized > 15) heatQuantized = 15;
        int encodedTier = mSetTier >= 1 && mSetTier <= 6 ? mSetTier : 0;
        return (byte) ((heatQuantized << 3) | encodedTier);
    }

    @Override
    public IStructureDefinition<MTELargeGeothermalSteamBoiler> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTELargeGeothermalSteamBoiler>builder()
                .addChannel(
                    "casing",
                    1,
                    OrdinarySteamMaterials.casingChoices()
                        .size())
                .addShape(STRUCTURE_PIECE_MAIN, transpose(SHAPE_MAIN))
                .addElement(
                    'A',
                    ofChain(
                        buildHatchAdder(MTELargeGeothermalSteamBoiler.class).atLeast(InputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTELargeGeothermalSteamBoiler.class)
                            .atLeast(GeothermalSteamOutputHatchElement.SteamOutput)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTELargeGeothermalSteamBoiler.class).atLeast(OutputHatch)
                            .hatchItemFilterAnd(
                                t -> stack -> !(ItemMachines.getMetaTileEntity(stack) instanceof MTESteamOutputHatch))
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTELargeGeothermalSteamBoiler.class).atLeast(SteamOutputBus)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                MTELargeGeothermalSteamBoiler::onCasingAdded,
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTELargeGeothermalSteamBoiler::getCasingTier,
                                        OrdinarySteamMaterials.casingChoices(),
                                        -1,
                                        (MTELargeGeothermalSteamBoiler t, Integer tier) -> {
                                            if (tier > t.mSetTier) t.mSetTier = tier;
                                        },
                                        (MTELargeGeothermalSteamBoiler t) -> t.mSetTier))))))
                .addElement(
                    'B',
                    // v1.10.62：ofChain 双分支 → ofBlocksTiered（与 A/E 同构，共享 mSetTier getter/setter）：
                    // StructureLib 语义保证同元素同 tier，青铜混入钢结构即拒（等级2 全钢）
                    onElementPass(
                        MTELargeGeothermalSteamBoiler::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTELargeGeothermalSteamBoiler::getGearTier,
                                OrdinarySteamMaterials.gearChoices(),
                                -1,
                                (MTELargeGeothermalSteamBoiler t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTELargeGeothermalSteamBoiler t) -> t.mSetTier))))
                .addElement(
                    'C',
                    onElementPass(
                        MTELargeGeothermalSteamBoiler::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTELargeGeothermalSteamBoiler::getPipeTier,
                                OrdinarySteamMaterials.pipeChoices(),
                                -1,
                                (MTELargeGeothermalSteamBoiler t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTELargeGeothermalSteamBoiler t) -> t.mSetTier))))
                .addElement(
                    'D',
                    onElementPass(
                        MTELargeGeothermalSteamBoiler::onCasingAdded,
                        FireboxEffects.element(
                            withChannel(
                                "casing",
                                ofBlocksTiered(
                                    MTELargeGeothermalSteamBoiler::getFireboxTier,
                                    OrdinarySteamMaterials.fireboxChoices(),
                                    -1,
                                    (MTELargeGeothermalSteamBoiler t, Integer tier) -> {
                                        if (tier > t.mSetTier) t.mSetTier = tier;
                                    },
                                    (MTELargeGeothermalSteamBoiler t) -> t.mSetTier)))))
                .addElement(
                    'E',
                    onElementPass(
                        MTELargeGeothermalSteamBoiler::onCasingAdded,
                        withChannel(
                            "casing",
                            ofBlocksTiered(
                                MTELargeGeothermalSteamBoiler::getFrameTier,
                                OrdinarySteamMaterials.frameChoices(),
                                -1,
                                (MTELargeGeothermalSteamBoiler t, Integer tier) -> {
                                    if (tier > t.mSetTier) t.mSetTier = tier;
                                },
                                (MTELargeGeothermalSteamBoiler t) -> t.mSetTier))))
                .addElement(
                    'F',
                    ofChain(
                        // 水位：泥土位可被水替代（洗矿机同款机制），否则接受空气（注水前）
                        ofAnyWater(false),
                        isAir()))
                .addElement('G', isAir())
                .addElement('-', isAir())
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.LARGE_GEOTHERMAL_STEAM_BOILER.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.mSetTier);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    private void onCasingAdded() {
        mCasingCount++;
    }

    /**
     * 覆写父类 addOutputBusToMachineList，使其兼容蒸汽版输出总线（MTEHatchSteamBusOutput）。
     * <p>
     * 父类 MTEMultiBlockBase.addOutputBusToMachineList 显式拒绝 MTEHatchSteamBusOutput（返回 false），
     * 导致大型地热蒸汽锅炉虽然结构允许 SteamOutputBus，但蒸汽输出总线无法注册到 mOutputBusses，
     * 副产物（黑曜石、灰烬粉等）无法输出。
     * 此处移除该拒绝逻辑，将蒸汽输出总线与标准输出总线一并加入 mOutputBusses 列表。
     * <p>
     * 注意：MTEHatchSteamBusOutput 是 MTEHatchOutputBus 的子类，
     * 故 instanceof MTEHatchOutputBus 会同时匹配标准与蒸汽两种输出总线。
     * <p>
     * 参考：MTELargeCokeOven.addOutputBusToMachineList、MTESiemensMartinFurnace.addOutputBusToMachineList。
     */
    public boolean addOutputBusToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return false;
        if (aMetaTileEntity instanceof MTEHatchOutputBus hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mOutputBusses.add(hatch);
        }
        return false;
    }

    private boolean addSteamOutputToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        // 必须先识别更具体的 MTEPressureSteamOutputHatch，因为它是 MTESteamOutputHatch 的子类。
        // 否则耐压蒸汽输出仓会被错误注册到普通蒸汽输出仓列表，导致过热蒸汽无法输出。
        if (aMetaTileEntity instanceof MTEPressureSteamOutputHatch pressureHatch) {
            pressureHatch.updateTexture(aBaseCasingIndex);
            return mPressureSteamOutputHatches.add(pressureHatch);
        }
        if (aMetaTileEntity instanceof MTESteamOutputHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mSteamOutputHatches.add(hatch);
        }
        return false;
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
        mMechanicalCasingCount = 0;
        mSetTier = -1;
        mCasingCount = 0;
        mSteamOutputHatches.clear();
        mPressureSteamOutputHatches.clear();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            // checkPiece 扫描可能已把 mSetTier 置 2，失败时必须重置
            mSetTier = -1;
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (mSetTier <= 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if (!hasValidOutputHatchesForTier()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }
        if (mInputHatches.isEmpty() && mDualInputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            mSetTier = -1;
            return;
        }

        updateHatchTexture();
        needsWaterFill = true;
    }

    // v1.9.40 修复：输出判定放宽——蒸汽输出仓、耐压蒸汽输出仓或任意普通流体输出仓（含 ME 输出仓）
    // 任一存在即可成型；产物流体类型由各仓 canStoreFluid 自行过滤（蒸汽输出仓只收蒸汽，普通仓默认全收）。
    private boolean hasValidOutputHatchesForTier() {
        return !mSteamOutputHatches.isEmpty() || !mPressureSteamOutputHatches.isEmpty() || !mOutputHatches.isEmpty();
    }

    private boolean hasOverheatChip() {
        if (mSetTier < 2 || mSetTier > 6) return false;
        ItemStack stack = getControllerSlot();
        return stack != null && GTSRItemList.GeothermalOverheatChip.isStackEqual(stack, true, true);
    }

    private boolean hasInvalidChip() {
        if (mSetTier >= 2 && mSetTier <= 6) return false;
        ItemStack stack = getControllerSlot();
        return stack != null && GTSRItemList.GeothermalOverheatChip.isStackEqual(stack, true, true);
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (GTSRHatchFluidAccess.hasUnsupportedWorkingFluidSources(mInputHatches, mDualInputHatches)) {
            return SimpleCheckRecipeResult.ofFailure("gtsr_unsupported_working_fluid_hatch");
        }
        if (lavaPayment.isUncertain() || waterPayment.isUncertain()) {
            return SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain");
        }
        if (!lavaPayment
            .pay(mInputHatches, mDualInputHatches, GTModHandler.getLava(LAVA_PER_RECIPE), this::markDirty)) {
            if (lavaPayment.isUncertain()) {
                return SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain");
            }
            return CheckRecipeResultRegistry.NO_RECIPE;
        }

        boolean hasChip = hasOverheatChip();
        java.util.ArrayList<ItemStack> outputs = new java.util.ArrayList<>();
        java.util.Random rng = getBaseMetaTileEntity().getWorld().rand;

        // 20% 黑曜石
        if (rng.nextDouble() < GeothermalByproducts.probability(0)) outputs.add(new ItemStack(Blocks.obsidian, 1));
        // 10% 灰烬粉
        if (rng.nextDouble() < GeothermalByproducts.probability(1))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Ash, 1));
        // 8% 硫粉
        if (rng.nextDouble() < GeothermalByproducts.probability(2))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Sulfur, 1));
        // 4% 钽铁矿粉
        if (rng.nextDouble() < GeothermalByproducts.probability(3))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Tantalite, 1));
        // 6% 氧化铝粉
        if (rng.nextDouble() < GeothermalByproducts.probability(4))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Aluminiumoxide, 1));
        // 2% 铜锭
        if (rng.nextDouble() < GeothermalByproducts.probability(5))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 1));
        // 1% 锡锭
        if (rng.nextDouble() < GeothermalByproducts.probability(6))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Tin, 1));
        // 0.5% 银锭
        if (rng.nextDouble() < GeothermalByproducts.probability(7))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Silver, 1));
        // 0.35% 金锭
        if (rng.nextDouble() < GeothermalByproducts.probability(8))
            outputs.add(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Gold, 1));

        // 装载地热过热芯片后额外产出
        if (hasChip) {
            // 0.1% 磷粉
            if (rng.nextDouble() < GeothermalByproducts.probability(9))
                outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Phosphorus, 1));
            // 0.05% 金红石粉
            if (rng.nextDouble() < GeothermalByproducts.probability(10))
                outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Rutile, 1));
            // 0.02% 白钨矿粉
            if (rng.nextDouble() < GeothermalByproducts.probability(11))
                outputs.add(GTOreDictUnificator.get(OrePrefixes.dust, Materials.Scheelite, 1));
        }

        mOutputItems = outputs.toArray(new ItemStack[0]);

        int duration = calculateActualDuration();
        mMaxProgresstime = duration;
        mEfficiency = 10000;
        mEfficiencyIncrease = 10000;
        lavaPayment.complete();
        markDirty();

        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    // 没有父 ProcessingLogic 消耗的配方输入；熔岩/工作水均经真实支付托管处理。
    @Override
    public void startRecipeProcessing() {}

    @Override
    public void endRecipeProcessing() {}

    private int calculateActualDuration() {
        int heatedTime = HEATED_RECIPE_TIME[OrdinarySteamMaterials.index(mSetTier)];
        if (mSetTier > 2) {
            double cycleHeat = Math.min(1.0d, Math.max(0.0d, mHeat));
            return (int) (BASE_RECIPE_TIME + cycleHeat * (heatedTime - BASE_RECIPE_TIME));
        }
        boolean hasChip = hasOverheatChip();
        if (hasChip) {
            double multiplier = 1.0
                + mHeat * ((double) (OVERHEAT_CHIP_RECIPE_TIME - BASE_RECIPE_TIME) / BASE_RECIPE_TIME);
            return (int) (BASE_RECIPE_TIME * multiplier);
        }
        double multiplier = 1.0 + mHeat * ((double) (heatedTime - BASE_RECIPE_TIME) / BASE_RECIPE_TIME);
        return (int) (BASE_RECIPE_TIME * multiplier);
    }

    private long getCalcificationFullTime() {
        // 等级1（青铜）12 小时满垢；等级2（钢）不装芯片 4 小时、装过热芯片 2 小时满垢
        if (mSetTier == 1) return 12L * 3600 * 20;
        return hasOverheatChip() ? 2L * 3600 * 20 : 4L * 3600 * 20;
    }

    /**
     * 结垢产出系数：未结垢时 100%，完全结垢时降至 1%（线性递减）。
     */
    private double getCalcificationOutputFactor() {
        return Math.max(0.01d, 1.0d - 0.99d * mCalcification);
    }

    /**
     * 满垢后每 10 分钟向所有者玩家发送一次聊天窗提醒。
     */
    private void tickCalcificationWarning() {
        if (mCalcification >= 1.0d) {
            if (mCalcificationWarnTimer <= 0L) {
                mCalcificationWarnTimer = CALCIFICATION_WARN_INTERVAL_TICKS;
                GTSRMachineEvent.sendToOwner(getBaseMetaTileEntity().getOwnerUuid(), "gtsr.chat.calcification_full");
            } else {
                mCalcificationWarnTimer--;
            }
        } else {
            mCalcificationWarnTimer = 0L;
        }
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isClientSide()) {
            workVisualClientTicks++;
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }
        if (GtsrStructureRecovery.isRecovering(this)) {
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }

        if (mMachine) {
            tickCalcificationWarning();
        }

        if (mMachine && !GtsrStructureRecovery.isUnknownStructurePause(this) && needsWaterFill && aTick % 20 == 0) {
            needsWaterFill = getStructureDefinition() instanceof ReviewedStructure<?>reviewed
                ? !fillReviewedWater(reviewed, STRUCTURE_PIECE_MAIN, aBaseMetaTileEntity, getExtendedFacing(), 'F')
                : !GTStructureUtility.fillStructureWithWater(
                    aBaseMetaTileEntity,
                    getExtendedFacing(),
                    transpose(SHAPE_MAIN),
                    HORIZONTAL_OFF_SET,
                    VERTICAL_OFF_SET,
                    DEPTH_OFF_SET,
                    'F');
        }

        if (aTick % 20 == 0) {
            // 超压自动退出：热量跌破 1.0（停机冷却等）时自动关闭超压模式并提示一次
            if (mOverpressure && mHeat < 1.0d) {
                mOverpressure = false;
                GTSRMachineEvent.sendToOwner(getBaseMetaTileEntity().getOwnerUuid(), "gtsr.chat.overpressure.off");
            }
            // 配方完成同 tick 会立即 checkRecipe() 重启新配方，重启 tick 存在 1 tick 的 mProgresstime==0 空窗，
            // 机器实际连续运行，不应视为停机；岩浆耗尽时 mMaxProgresstime=0 仍会正确进入下方冷却分支
            boolean isRunning = isRunningCycle();
            if (isRunning) {
                double rate = hasOverheatChip() ? HEAT_UP_CHIP : (mSetTier == 1 ? HEAT_UP_BRONZE : HEAT_UP_STEEL);
                if (mOverpressure) rate *= 0.2d;
                // 超压模式下热量上限放开到 2.0（普通模式仍钳 1.0）
                mHeat = Math.min(mOverpressure ? 2.0d : 1.0d, mHeat + rate);
            } else {
                // Cool down when structure is valid but idle, or after grace period when broken
                // 超压模式下散热加倍
                mHeat = Math.max(0.0d, mHeat - (mOverpressure ? HEAT_DOWN * 2.0d : HEAT_DOWN));
            }
        }

        // Steam generation from water (independent of lava recipe)
        // 缺水停机（mWaterStop）期间不产蒸汽：即使结构有效、热量仍高，也要等玩家重新开机
        if (aTick % 20 == 0 && mMachine && !mWaterStop && mHeat > 0.01d) {
            int maxOutput = MAX_OUTPUT[OrdinarySteamMaterials.index(mSetTier)];
            int maxWaterNeeded = maxOutput / STEAM_PER_WATER;
            int consumedWater = (int) (maxWaterNeeded * mHeat * getCalcificationOutputFactor());

            // 蒸馏水优先；只对足额真实支付的周期产汽，部分支付保存在独立 NBT 托管。
            boolean producedSteam = false;
            if (consumedWater > 0) {
                FluidStack distilledWater = GTModHandler.getDistilledWater(consumedWater);
                FluidStack water = GTModHandler.getWater(consumedWater);
                boolean hasDistilled = GTSRHatchFluidAccess
                    .probeWorkingFluid(mInputHatches, mDualInputHatches, distilledWater) >= consumedWater;
                FluidStack toDeplete = waterPayment.getTarget();
                if (toDeplete == null) toDeplete = hasDistilled ? distilledWater : water;
                boolean isDistilledWater = toDeplete.isFluidEqual(distilledWater);
                if (!GTSRHatchFluidAccess.hasUnsupportedWorkingFluidSources(mInputHatches, mDualInputHatches)
                    && waterPayment.pay(mInputHatches, mDualInputHatches, toDeplete, this::markDirty)) {
                    int steamOutput = toDeplete.amount * STEAM_PER_WATER;
                    mCurrentSteamOutput = steamOutput;
                    long previous = mRunningTicks;
                    mRunningTicks += 20;

                    // Calcification logic
                    // 超压且用普通水：跳过 1 小时延迟门槛（立刻开始结垢）、每次增量 ×20（0.01→0.2，
                    // 满垢时间 = 原满垢 1/20）；interval 周期调制保留，避免逐秒高速结垢；蒸馏水豁免保持
                    if (!isDistilledWater && (mOverpressure || mRunningTicks > CALCIFICATION_DELAY_TICKS)) {
                        long calcificationInterval = Math.max(1, getCalcificationFullTime() / 100);
                        if (mRunningTicks / calcificationInterval > previous / calcificationInterval) {
                            mCalcification = Math.min(1.0d, mCalcification + (mOverpressure ? 0.2d : 0.01d));
                        }
                    }

                    // Distribute steam
                    if (steamOutput > 0) {
                        boolean isSuperheated = hasOverheatChip();
                        FluidStack steam = isSuperheated
                            ? FluidRegistry.getFluidStack("ic2superheatedsteam", steamOutput)
                            : Materials.Steam.getGas(steamOutput);
                        distributeSteam(steam);
                    }
                    waterPayment.complete();
                    markDirty();
                    producedSteam = true;
                }
            }

            // 缺水断电：本次确实尝试消耗水（consumedWater > 0）但水/蒸馏水（含样板仓兜底）全部不足。
            // stopMachine 复位 mMaxProgresstime（断电即降温）并 disableWorking（mWorks=false，结构 mMachine 不变），
            // 玩家通过 GUI 电源开关 / 软锤重新开机（onEnableWorking 清除 mWaterStop 与 mNoWaterNotified）。
            if (!producedSteam && consumedWater > 0) {
                mWaterStop = true;
                if (!mNoWaterNotified) {
                    mNoWaterNotified = true;
                    GTSRMachineEvent.sendToOwner(getBaseMetaTileEntity().getOwnerUuid(), "gtsr.chat.no_water");
                }
                stopMachine(ShutDownReasonRegistry.NONE);
                if (waterPayment.isUncertain()) {
                    setResultIfFailure(
                        SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain"));
                } else if (GTSRHatchFluidAccess.hasUnsupportedWorkingFluidSources(mInputHatches, mDualInputHatches)) {
                    setResultIfFailure(SimpleCheckRecipeResult.ofFailure("gtsr_unsupported_working_fluid_hatch"));
                }
            }

            if (!producedSteam) {
                mCurrentSteamOutput = 0;
            }
        } else if (aTick % 20 == 0 && (!mMachine || mWaterStop || mHeat <= 0.01d)) {
            mCurrentSteamOutput = 0;
        }
        workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    // v1.9.40 修复：蒸汽输出分配统一优先级——
    // 超热蒸汽：耐压蒸汽输出仓 → 普通蒸汽输出仓 → 全部流体输出仓（含 ME 输出仓）
    // 普通蒸汽：蒸汽输出仓 → 耐压蒸汽输出仓 → 全部流体输出仓（含 ME 输出仓）
    // 各仓 canStoreFluid 自行过滤（蒸汽输出仓只收蒸汽，普通仓默认全收），剩余量静默丢弃（既有 voiding 设计）。
    private void distributeSteam(FluidStack steam) {
        if (steam == null) return;

        boolean isSuperheated = "ic2superheatedsteam".equals(FluidRegistry.getFluidName(steam.getFluid()));

        if (isSuperheated) {
            fillSteamOutputHatches(steam, mPressureSteamOutputHatches);
            fillSteamOutputHatches(steam, mSteamOutputHatches);
        } else {
            fillSteamOutputHatches(steam, mSteamOutputHatches);
            fillSteamOutputHatches(steam, mPressureSteamOutputHatches);
        }
        fillSteamOutputHatches(steam, mOutputHatches);
    }

    private void fillSteamOutputHatches(FluidStack steam, List<? extends MTEHatchOutput> hatches) {
        for (MTEHatchOutput hatch : hatches) {
            if (steam.amount <= 0) break;
            int filled = hatch.fill(ForgeDirection.UNKNOWN, steam.copy(), true);
            steam.amount -= filled;
        }
    }

    @Override
    protected MTEMultiBlockBaseGui<?> getGui() {
        return new MTELargeGeothermalSteamBoilerGui(this);
    }

    @Override
    public boolean onShiftRightClick(EntityPlayer aPlayer, ForgeDirection side, float aX, float aY, float aZ) {
        if (!getBaseMetaTileEntity().isServerSide()) return true;
        if (mCalcification > 0.0d || mRunningTicks > 0L) {
            mCalcification = 0.0d;
            mRunningTicks = 0L;
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.calcification_cleared");
            return true;
        }
        return false;
    }

    // 螺丝刀切换超压模式（覆写父类单配方锁定开关，本机不使用配方锁定）：
    // 开 → 关；关且热量 ≥100% → 开；关且热量不足 → 提示先升温
    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        if (aPlayer.worldObj.isRemote) return;
        if (mOverpressure) {
            mOverpressure = false;
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.off");
        } else if (mHeat >= 1.0d) {
            mOverpressure = true;
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.on");
        } else {
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.need_heat");
        }
        getBaseMetaTileEntity().markDirty();
    }

    // GT5U 原生重新开机入口（GUI 电源开关 / 软锤 / 工作控制 cover）：
    // 清除缺水停机标志与提示状态，让蒸汽产出与配方恢复
    @Override
    public void onEnableWorking() {
        super.onEnableWorking();
        mWaterStop = false;
        mNoWaterNotified = false;
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements
            .widget(
                TextWidget
                    .dynamicString(
                        () -> hasInvalidChip()
                            ? EnumChatFormatting.RED
                                + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.chip_tier2_warn")
                            : " ")
                    .setSynced(false)
                    .setDefaultColor(COLOR_TEXT_WHITE.get()))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.heat")
                        + EnumChatFormatting.GOLD
                        + numberFormat.format(mHeat * 100)
                        + "% "
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE
                        + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.calcification")
                        + EnumChatFormatting.RED
                        + numberFormat.format(mCalcification * 100)
                        + "% "
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE
                        + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.steam_output")
                        + EnumChatFormatting.AQUA
                        + NumberFormatUtil.formatNumber(mCurrentSteamOutput)
                        + " L/s "
                        + EnumChatFormatting.WHITE
                        + (hasOverheatChip() ? StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.superheated")
                            : StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.steam"))
                        + EnumChatFormatting.RESET))
            .widget(new FakeSyncWidget.DoubleSyncer(() -> mHeat, val -> mHeat = val))
            .widget(new FakeSyncWidget.DoubleSyncer(() -> mCalcification, val -> mCalcification = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mCurrentSteamOutput, val -> mCurrentSteamOutput = val));
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.desc"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.desc_2"))
            .addInfo(EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.heat"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.water_info"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.calcification"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.calcification_2"))
            .addInfo(
                EnumChatFormatting.GREEN
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.calcification_d"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.clear_calcification_hint"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_info"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_info_2"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.BLUE + "Tier 1 "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_bronze")
                    + EnumChatFormatting.GOLD
                    + " 60,000"
                    + EnumChatFormatting.GRAY
                    + " L/s "
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.max_output"))
            .addInfo(
                EnumChatFormatting.BLUE + "Tier 2 "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_steel")
                    + EnumChatFormatting.GOLD
                    + " 150,000"
                    + EnumChatFormatting.GRAY
                    + " L/s "
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.max_output"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.products"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.products_line1"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.products_line2"))
            .addInfo(
                EnumChatFormatting.GOLD
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_products"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_products_line"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.lava_rate"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.lava_rate_bronze"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.lava_rate_steel"))
            .addInfo(
                EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.lava_rate_chip"))
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE + StatCollector.translateToLocal("gtsr.tooltip.overpressure.enable"))
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE + StatCollector.translateToLocal("gtsr.tooltip.overpressure.effects"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.LARGE_GEOTHERMAL_STEAM_BOILER)) {
            tt.beginStructureBlock(7, 8, 7, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(
                    StatCollector.translateToLocal("gtsr.tooltip.structure.LargeGeothermalSteamBoiler.hatches"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.structurelib.ordinary_steam_material_levels"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.ctrl"))
                .addInputHatch(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.input_hatch"), 1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.steam_output"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addOutputBus(StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.output_bus"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.shared.bronze_steel_tier"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.casing"), 70, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.firebox"), 21, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 12, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 8, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 53, false)
                .addStructureInfo(
                    EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip")
                        + ": "
                        + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.chip_desc"))
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance");
        }
        return tt.toolTipFinisher();
    }

    @Override
    protected IAlignmentLimits getInitialAlignmentLimits() {
        return (d, r, f) -> d.offsetY == 0 && r.isNotRotated() && !f.isVerticallyFliped();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        if (side == facing) {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()),
                aActive ? getFrontOverlayActive() : getFrontOverlay() };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()) };
    }

    protected ITexture getFrontOverlay() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE);
    }

    protected ITexture getFrontOverlayActive() {
        return TextureFactory.of(Textures.BlockIcons.OVERLAY_FRONT_STEAM_FURNACE_ACTIVE);
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return 10000;
    }

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.geothermal_boiler.type"));

        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }

        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.heat")
                + EnumChatFormatting.RED
                + String.format("%.1f%%", mHeat * 100.0d));

        String statusKey;
        EnumChatFormatting statusColor;
        if (isRunningCycle()) {
            statusKey = "gtsr.gui.status.running";
            statusColor = EnumChatFormatting.AQUA;
        } else {
            statusKey = "gtsr.gui.status.idle";
            statusColor = EnumChatFormatting.GRAY;
        }
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.status")
                + " "
                + statusColor
                + StatCollector.translateToLocal(statusKey));

        String steamOutputType = hasOverheatChip() ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.steam_output")
                + " "
                + EnumChatFormatting.LIGHT_PURPLE
                + steamOutputType);

        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.geothermal_boiler.calcification")
                + EnumChatFormatting.RED
                + String.format("%.1f%%", mCalcification * 100.0d));

        return info.toArray(new String[0]);
    }

    private boolean isRunningCycle() {
        return mMachine && !GtsrStructureRecovery.isUnknownStructurePause(this) && mMaxProgresstime > 0;
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mSetTier", mSetTier);
        aNBT.setDouble("mHeat", mHeat);
        aNBT.setDouble("mCalcification", mCalcification);
        aNBT.setLong("mRunningTicks", mRunningTicks);
        aNBT.setLong("mCalcificationWarnTimer", mCalcificationWarnTimer);
        aNBT.setBoolean("mOverpressure", mOverpressure);
        aNBT.setBoolean("mWaterStop", mWaterStop);
        aNBT.setBoolean("mNoWaterNotified", mNoWaterNotified);
        lavaPayment.save(aNBT, "gtsr.lavaPayment");
        waterPayment.save(aNBT, "gtsr.waterPayment");
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSetTier = aNBT.getInteger("mSetTier");
        mHeat = aNBT.getDouble("mHeat");
        mCalcification = aNBT.getDouble("mCalcification");
        mRunningTicks = aNBT.getLong("mRunningTicks");
        mCalcificationWarnTimer = aNBT.getLong("mCalcificationWarnTimer");
        // 旧档缺省 false
        mOverpressure = aNBT.getBoolean("mOverpressure");
        mWaterStop = aNBT.getBoolean("mWaterStop");
        mNoWaterNotified = aNBT.getBoolean("mNoWaterNotified");
        lavaPayment.load(aNBT, "gtsr.lavaPayment");
        waterPayment.load(aNBT, "gtsr.waterPayment");
    }
}
