// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef.DEPTH_OFFSET;
import static com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef.HORIZONTAL_OFFSET;
import static com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef.SOLID_STEEL_CASING_INDEX;
import static com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef.VERTICAL_OFFSET;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nonnull;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidStack;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizons.modularui.api.math.Alignment;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.gui.MTEMegaSteamTurbineArrayGui;
import com.miaokatze.gtsr.common.machine.base.MTEHatchHighPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHatchPressureSteamInput;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEOverpressureTurbineInputHatch;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESingularityModeMachineBase;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycle;
import com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbinePolicy;
import com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbineStructureDef;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes;
import com.miaokatze.gtsr.common.machine.turbine.SteamTurbineSteamTypes.SteamType;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.GTValues;
import gregtech.api.enums.Textures;
import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchDynamo;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.render.RenderOverlay;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTUtility;
import gregtech.api.util.IGTHatchAdder;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.api.util.shutdown.ShutDownReason;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.misc.GTStructureChannels;
import tectech.thing.metaTileEntity.hatch.MTEHatchDynamoMulti;

@IMetaTileEntity.SkipGenerateDescription
public class MTEMegaSteamTurbineArray extends MTESingularityModeMachineBase<MTEMegaSteamTurbineArray>
    implements IConstructable, ISurvivalConstructable, MachineVisualHost, IAdditionalSteamSourceHolder {

    private static ReviewedStructure<MTEMegaSteamTurbineArray> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFFSET, VERTICAL_OFFSET, DEPTH_OFFSET);

    private final List<MTEHatch> additionalSteamSources = new ArrayList<>();

    @Override
    public List<MTEHatch> gtsr$getAdditionalSteamSources() {
        return additionalSteamSources;
    }

    @Override
    public void clearHatches() {
        super.clearHatches();
        additionalSteamSources.clear();
    }

    @Override
    public ArrayList<FluidStack> getStoredFluids() {
        ArrayList<FluidStack> fluids = super.getStoredFluids();
        fluids.addAll(PipelessSteamSupport.getStored(this));
        return fluids;
    }

    private final MachineVisualState machineVisualState = new MachineVisualState();
    private final HeavySteamTurbineCycle.ReloadGuard reloadGuard = new HeavySteamTurbineCycle.ReloadGuard();
    private boolean workedThisTick;
    public int mGlassTier = -1;

    public static final int MAX_EXTRA_STACKS = 4;

    // 结构定义与等级映射域（完整轴向 shape、惰性 casing 表、casingTier/pipeTier/gearTier/frameTier、
    // 结构 piece/高度/底材常量）已单源至 common/machine/turbine/MegaSteamTurbineStructureDef
    // （O2-04/A01 段 2 外移；建造入口与偏移算式留本类）。

    private int mCasingAmount = 0;
    public int mStackCount = 0;
    public int mCasingTier = -1;
    public int mMaterialTier = -1;
    public int mPipeTier = -1;
    public int mGearTier = -1;
    public int mFrameTier = -1;
    private int excessWater = 0;
    private SteamType lastCoolingFuel = SteamType.NONE;

    public int mTheoreticalEUt = 0;
    public int mSteamConsumption = 0;
    /** 全精度基础 EU/t：tier 10+ 临界+芯片下基数超 int max，int mEUt 饱和会把 ×5 增幅压成约 2×；不持久化，首 tick 重算 */
    public long mFullBaseEUt = 0;

    /** 全局功率参数：10/8/6/4/2，对应 100%/80%/60%/40%/20% */
    public int mPowerParameter = 10;
    // 奇点模式字段（mSingularityMode/mSingularityModeTicks）与持续时间常量
    // SINGULARITY_DURATION_TICKS 由父类 MTESingularityModeMachineBase 提供
    private static final int[] POWER_PARAMETERS = { 10, 8, 6, 4, 2 };

    /**
     * 奇点模式功率倍率：mode 2=×5、mode 1=×2、mode 0=×1。
     * 临界模式功率×5，蒸汽纠缠模式功率翻倍，普通模式无加成。
     */
    private int getSingularityPowerMult() {
        return MegaSteamTurbinePolicy.powerMultiplier(mSingularityMode);
    }

    private final List<MTEHatchPressureSteamInput> mPressureSteamInputs = new ArrayList<>();
    private final List<MTEOverpressureTurbineInputHatch> mOverpressureInputs = new ArrayList<>();
    private final List<MTESteamCoolingHatch> mSteamCoolingHatches = new ArrayList<>();
    private final List<MTEPressureSteamCoolingHatch> mPressureCoolingHatches = new ArrayList<>();
    private final ArrayList<MTEHatchDynamoMulti> eDynamoMulti = new ArrayList<>();
    protected final List<RenderOverlay.OverlayTicket> overlayTickets = new ArrayList<>();
    private boolean mOverlimitChipCacheInitialized = false;
    private boolean mCachedHasOverlimitChip = false;
    private int mCachedMaterialRank = 0;
    private final EnumSet<SteamType> mReusableAvailableTypes = EnumSet.noneOf(SteamType.class);
    private final Set<GTUtility.FluidId> mReusableSeenFluids = new HashSet<>();

    /**
     * Local hatch elements for the mega steam turbine array.
     * <p>
     * Candidate classes, descriptions and counters match the custom registration lists.
     */
    public enum MegaSteamTurbineArrayHatchElement implements IHatchElement<MTEMegaSteamTurbineArray> {

        PressureSteamInput("GTSR.HatchElement.PressureSteamInput",
            MTEMegaSteamTurbineArray::addPressureSteamToMachineList, MTEHatchPressureSteamInput.class,
            MTEHatchHighPressureSteamInput.class) {

            @Override
            public long count(MTEMegaSteamTurbineArray t) {
                return t.mPressureSteamInputs.size() + PipelessSteamSupport.count(t);
            }
        },

        OverpressureInput("GTSR.HatchElement.OverpressureInput",
            MTEMegaSteamTurbineArray::addOverpressureInputToMachineList, MTEOverpressureTurbineInputHatch.class) {

            @Override
            public long count(MTEMegaSteamTurbineArray t) {
                return t.mOverpressureInputs.size();
            }
        },

        DynamoOutput("GT5U.MBTT.DynamoHatch", MTEMegaSteamTurbineArray::addDynamoToMachineList, MTEHatchDynamo.class,
            MTEHatchDynamoMulti.class) {

            @Override
            public long count(MTEMegaSteamTurbineArray t) {
                return t.mDynamoHatches.size() + t.eDynamoMulti.size();
            }
        },

        CoolingHatch("GTSR.HatchElement.CoolingHatch", MTEMegaSteamTurbineArray::addCoolingHatchToMachineList,
            MTEPressureSteamCoolingHatch.class, MTESteamCoolingHatch.class, MTEHighPressureFluidCoolingHatch.class) {

            @Override
            public long count(MTEMegaSteamTurbineArray t) {
                return t.mSteamCoolingHatches.size() + t.mPressureCoolingHatches.size();
            }
        };

        private final String translationKey;
        private final List<Class<? extends IMetaTileEntity>> mteClasses;
        private final IGTHatchAdder<MTEMegaSteamTurbineArray> adder;

        @SafeVarargs
        MegaSteamTurbineArrayHatchElement(String translationKey, IGTHatchAdder<MTEMegaSteamTurbineArray> adder,
            Class<? extends IMetaTileEntity>... mteClasses) {
            this.translationKey = translationKey;
            this.mteClasses = ImmutableList.copyOf(mteClasses);
            this.adder = adder;
        }

        @Override
        public boolean matchesHatch(IMetaTileEntity tile) {
            return PipelessSteamSupport.matches(tile, mteClasses());
        }

        @Override
        public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
            return PipelessSteamSupport.candidates(mteClasses, this == PressureSteamInput);
        }

        @Override
        public IGTHatchAdder<? super MTEMegaSteamTurbineArray> adder() {
            return adder;
        }

        @Override
        public String getDisplayName() {
            return StatCollector.translateToLocal(translationKey);
        }

        @Override
        public String getDescriptionLangKey() {
            return translationKey;
        }
    }

    public MTEMegaSteamTurbineArray(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTEMegaSteamTurbineArray(String aName) {
        super(aName);
        registerProgressEntries();
    }

    /**
     * 注册终端数值词条（顺序 = GUI 显示顺序；文本行由 GUI 保留）。
     * 效率行颜色/「(Max)」后缀随值变化，颜色内嵌于 formatter（词条颜色 RESET 不干扰）。
     */
    private void registerProgressEntries() {
        registerEntryCustom(
            "power_output",
            "gtsr.gui.turbine_array.eu_t",
            EnumChatFormatting.AQUA,
            () -> (long) (getVoltage() * mPowerParameter
                * getPowerGroupCount()
                * BASE_POWER_MULTIPLIER
                * getSingularityPowerMult()
                * (getMaxEfficiencyLimit(mSteamType) / 10000.0)
                * getEffectiveSteamEffFactor(mSteamType)),
            value -> NumberFormatUtil.formatNumber((long) value) + " EU/t");
        registerEntryCustom(
            "steam_output",
            "gtsr.gui.turbine_array.steam",
            EnumChatFormatting.AQUA,
            () -> mSteamType != SteamType.NONE ? calcSteamConsumption(mSteamType)
                : (mMachine ? calcSteamConsumption(SteamType.STEAM) : 0),
            value -> {
                String base = NumberFormatUtil.formatNumber((long) value) + " L/t";
                return mSteamType != SteamType.NONE
                    ? base + " (" + StatCollector.translateToLocal(mSteamType.nameKey) + ")"
                    : base + " (" + StatCollector.translateToLocal("gtsr.gui.turbine_array.theoretical") + ")";
            });
        registerEntry(
            "steam_savings",
            "gtsr.gui.turbine_array.savings",
            "%.0f%%",
            EnumChatFormatting.GREEN,
            () -> getSteamSavings() * 100);
        registerEntryCustom(
            "efficiency",
            "gtsr.gui.turbine_array.efficiency",
            EnumChatFormatting.RESET,
            () -> mEfficiency / 100.0d,
            value -> (mEfficiency >= getMaxEfficiencyLimit(mSteamType) ? EnumChatFormatting.LIGHT_PURPLE
                : mEfficiency >= 10000 ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW)
                + String.format("%.1f%%", value)
                + (mEfficiency >= getMaxEfficiencyLimit(mSteamType)
                    ? StatCollector.translateToLocal("gtsr.gui.turbine_array.max")
                    : ""));
        registerEntry(
            "max_efficiency",
            "gtsr.gui.turbine_array.max_efficiency",
            "%.1f%%",
            EnumChatFormatting.LIGHT_PURPLE,
            () -> getMaxEfficiencyLimit(mSteamType) / 100.0d);
        registerEntryCustom(
            "base_output",
            "gtsr.gui.turbine_array.output",
            EnumChatFormatting.GREEN,
            () -> Math.abs(mFullBaseEUt * mEfficiency / 10000),
            value -> NumberFormatUtil.formatNumber((long) value) + " EU/t");
        registerEntry(
            "power_parameter",
            "gtsr.gui.turbine_array.power_param",
            "%.0f%%",
            EnumChatFormatting.AQUA,
            () -> mPowerParameter * 10);
    }

    // 蒸汽类型域（SteamType 枚举、PRIORITY、分类/总量/因子换算）已单源至
    // common/machine/turbine/SteamTurbineSteamTypes（O2-04/A01 段 1 外移，纯函数零状态）。

    public SteamType mSteamType = SteamType.NONE;

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTEMegaSteamTurbineArrayGui(this);
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        // GUI 分区私有方法化（O2-04/A01 段 3）：12 个闭包按分区拆方法，行序与闭包体逐字保留。
        addMachineStateSyncers(screenElements);
        addSteamTypeRow(screenElements);
        addPowerRow(screenElements);
        addSteamConsumptionRow(screenElements);
        addStatRows(screenElements);
        addSingularityCountdownRow(screenElements);
        addChipStateRow(screenElements);
    }

    /**
     * 同步器组：mCasingTier/mStackCount/mTheoreticalEUt/mSteamConsumption/mSteamType 客户端镜像。
     */
    private void addMachineStateSyncers(DynamicPositionedColumn screenElements) {
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mCasingTier, val -> mCasingTier = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mMaterialTier, this::setMaterialTier));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mStackCount, val -> mStackCount = val));
        screenElements.widget(new FakeSyncWidget.IntegerSyncer(() -> mTheoreticalEUt, val -> mTheoreticalEUt = val));
        screenElements
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mSteamConsumption, val -> mSteamConsumption = val));
        screenElements.widget(
            new FakeSyncWidget.IntegerSyncer(() -> mSteamType.ordinal(), val -> mSteamType = SteamType.values()[val]));
    }

    /**
     * 蒸汽类型行：高阶类型紫色标注 + (Tier 6+) 后缀。
     */
    private void addSteamTypeRow(DynamicPositionedColumn screenElements) {
        screenElements
            .widget(
                TextWidget
                    .dynamicString(
                        () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.steam_type")
                            + (mSteamType.requiresHighTier() ? EnumChatFormatting.LIGHT_PURPLE
                                : EnumChatFormatting.YELLOW)
                            + StatCollector.translateToLocal(mSteamType.nameKey)
                            + (mSteamType.requiresHighTier() ? EnumChatFormatting.GRAY + " (Tier 6+)" : ""))
                    .setTextAlignment(Alignment.CenterLeft)
                    .setDefaultColor(COLOR_TEXT_WHITE.get())
                    .setEnabled(w -> mMachine));
    }

    /**
     * 功率行：EU/t = voltage × powerParameter × groupCount × powerMult × effLimit × effFactor。
     */
    private void addPowerRow(DynamicPositionedColumn screenElements) {
        screenElements.widget(TextWidget.dynamicString(() -> {
            int powerMult = getSingularityPowerMult();
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.eu_t")
                + EnumChatFormatting.AQUA
                + NumberFormatUtil.formatNumber(
                    (long) (getVoltage() * mPowerParameter
                        * getPowerGroupCount()
                        * BASE_POWER_MULTIPLIER
                        * powerMult
                        * (getMaxEfficiencyLimit(mSteamType) / 10000.0)
                        * getEffectiveSteamEffFactor(mSteamType)))
                + " EU/t";
        })
            .setTextAlignment(Alignment.CenterLeft)
            .setDefaultColor(COLOR_TEXT_WHITE.get())
            .setEnabled(w -> mMachine));
    }

    /**
     * 蒸汽消耗行：calcSteamConsumption L/t。
     */
    private void addSteamConsumptionRow(DynamicPositionedColumn screenElements) {
        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.steam")
                        + EnumChatFormatting.AQUA
                        + NumberFormatUtil.formatNumber(calcSteamConsumption(mSteamType))
                        + " L/t")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));
    }

    /**
     * 节省/编组/效率/上限/输出/功率参数六行：纯读数行组。
     */
    private void addStatRows(DynamicPositionedColumn screenElements) {
        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.savings")
                        + EnumChatFormatting.GREEN
                        + String.format("%.0f%%", getSteamSavings() * 100))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.AQUA
                        + StatCollector.translateToLocalFormatted(
                            "gtsr.gui.turbine_array.group_summary",
                            getGroupCount(),
                            getPowerGroupCount())
                        + EnumChatFormatting.GRAY
                        + " ("
                        + (mStackCount == 0 ? StatCollector.translateToLocal("gtsr.gui.turbine_array.baseline")
                            : "+" + mStackCount + StatCollector.translateToLocal("gtsr.gui.turbine_array.extra"))
                        + ")")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.efficiency")
                        + (mEfficiency >= getMaxEfficiencyLimit(mSteamType) ? EnumChatFormatting.LIGHT_PURPLE
                            : mEfficiency >= 10000 ? EnumChatFormatting.GREEN : EnumChatFormatting.YELLOW)
                        + String.format("%.1f%%", mEfficiency / 100.0)
                        + (mEfficiency >= getMaxEfficiencyLimit(mSteamType)
                            ? StatCollector.translateToLocal("gtsr.gui.turbine_array.max")
                            : ""))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD
                        + StatCollector.translateToLocal("gtsr.gui.turbine_array.max_efficiency")
                        + EnumChatFormatting.LIGHT_PURPLE
                        + String.format("%.1f%%", getMaxEfficiencyLimit(mSteamType) / 100.0))
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.output")
                        + EnumChatFormatting.GREEN
                        + NumberFormatUtil.formatNumber(Math.abs(mFullBaseEUt * mEfficiency / 10000))
                        + " EU/t")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));

        screenElements.widget(
            TextWidget
                .dynamicString(
                    () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.power_param")
                        + EnumChatFormatting.AQUA
                        + (mPowerParameter * 10)
                        + "%")
                .setTextAlignment(Alignment.CenterLeft)
                .setDefaultColor(COLOR_TEXT_WHITE.get())
                .setEnabled(w -> mMachine));
    }

    /**
     * 奇点模式倒计时行：蒸汽纠缠（1）与临界（2）共用倒计时，前缀文案区分。
     */
    private void addSingularityCountdownRow(DynamicPositionedColumn screenElements) {
        screenElements.widget(TextWidget.dynamicString(() -> {
            if (mSingularityMode == 0) {
                return EnumChatFormatting.GOLD
                    + StatCollector.translateToLocal("gtsr.gui.turbine_array.singularity_mode")
                    + EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.gui.turbine_array.singularity_off");
            }
            // 临界模式（2）与蒸汽纠缠模式（1）共用倒计时显示，前缀文案区分
            String prefixKey = mSingularityMode == 2 ? "gtsr.gui.turbine_array.singularity_critical"
                : "gtsr.gui.turbine_array.singularity_mode";
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal(prefixKey)
                + EnumChatFormatting.LIGHT_PURPLE
                + (mSingularityModeTicks / 20)
                + "s";
        })
            .setTextAlignment(Alignment.CenterLeft)
            .setDefaultColor(COLOR_TEXT_WHITE.get())
            .setEnabled(w -> mMachine));
    }

    /**
     * 循环超限芯片状态行：未安装 / 已安装但叠加层不足 / 已激活。
     */
    private void addChipStateRow(DynamicPositionedColumn screenElements) {
        // 循环超限芯片状态：未安装 / 已安装但叠加层不足 / 已激活（控制器槽物品客户端可读，mStackCount 经 IntegerSyncer 同步）
        screenElements.widget(TextWidget.dynamicString(() -> {
            if (!hasCycleOverlimitChip()) {
                return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_state")
                    + EnumChatFormatting.GRAY
                    + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_missing");
            }
            if (!isCycleOverlimitActive()) {
                return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_state")
                    + EnumChatFormatting.YELLOW
                    + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_needs_stacks");
            }
            return EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_state")
                + EnumChatFormatting.GREEN
                + StatCollector.translateToLocal("gtsr.gui.turbine_array.chip_active");
        })
            .setTextAlignment(Alignment.CenterLeft)
            .setDefaultColor(COLOR_TEXT_WHITE.get())
            .setEnabled(w -> mMachine));
    }

    /** One material channel validates shell, pipe and gear together; legacy fields remain derived mirrors. */
    public void setMaterialTier(int tier) {
        mMaterialTier = tier;
        mPipeTier = tier;
        mGearTier = tier;
        mCachedMaterialRank = RebuiltMachineMaterials.materialRank(tier);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEMegaSteamTurbineArray(mName);
    }

    @Override
    public IStructureDefinition<MTEMegaSteamTurbineArray> getStructureDefinition() {
        IStructureDefinition<MTEMegaSteamTurbineArray> legacy = MegaSteamTurbineStructureDef.definition();
        if (!ControllerRevision.isNew(mName)) return legacy;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.MEGA_STEAM_TURBINE_ARRAY.designId(),
                legacy,
                Collections.emptyMap(),
                turbine -> RebuiltMachineMaterials.materialRank(turbine.mMaterialTier) - 1);
        }
        return REVIEWED_DEFINITION;
    }

    /**
     * 只计数真实标准机械壳；替换仓室不参与等级判定。
     */
    public void onCasingAdded() {
        mCasingAmount++;
    }

    private boolean addPressureSteamToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (PipelessSteamSupport.add(this, aTileEntity, aBaseCasingIndex)) return true;
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEHatchPressureSteamInput hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            addIfSmartInput(hatch);
            mPressureSteamInputs.add(hatch);
            return true;
        }
        return false;
    }

    private boolean addOverpressureInputToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEOverpressureTurbineInputHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            addIfSmartInput(hatch);
            mOverpressureInputs.add(hatch);
            return true;
        }
        return false;
    }

    private boolean hasPressureSteamHatch() {
        return PipelessSteamSupport.count(this) > 0 || !mPressureSteamInputs.isEmpty()
            || !mOverpressureInputs.isEmpty();
    }

    private boolean hasSteamCoolingHatch() {
        return !mSteamCoolingHatches.isEmpty();
    }

    private boolean hasPressureCoolingHatch() {
        return !mPressureCoolingHatches.isEmpty();
    }

    private boolean addCoolingHatchToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity mte = aTileEntity.getMetaTileEntity();
        if (mte instanceof MTEPressureSteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mPressureCoolingHatches.add(hatch);
        }
        if (mte instanceof MTESteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            return mSteamCoolingHatches.add(hatch);
        }
        return false;
    }

    /** Reset through GT's hatch lifecycle before rebuilding accepted pieces after a failed stack probe. */
    private void resetStructureRegistration() {
        additionalSteamSources.clear();
        clearHatches();
        mCasingAmount = 0;
        mStackCount = 0;
        mCasingTier = -1;
        mMaterialTier = -1;
        mPipeTier = -1;
        mGearTier = -1;
        mFrameTier = -1;
        mGlassTier = -1;
        mPressureSteamInputs.clear();
        mOverpressureInputs.clear();
        mSteamCoolingHatches.clear();
        mPressureCoolingHatches.clear();
        eDynamoMulti.clear();
    }

    private boolean checkLegacyStructure(List<StructureError> errors) {
        // Each candidate is the complete approved axial model, including its own relocated rear equipment.
        // Reset the hatch lifecycle between probes so a rejected longer candidate cannot leave registrations.
        for (int count = MAX_EXTRA_STACKS; count >= 0; count--) {
            resetStructureRegistration();
            if (checkPiece(
                MegaSteamTurbineStructureDef.piece(count),
                HORIZONTAL_OFFSET,
                VERTICAL_OFFSET,
                DEPTH_OFFSET,
                null)) {
                mStackCount = count;
                return true;
            }
        }
        resetStructureRegistration();
        checkPiece(MegaSteamTurbineStructureDef.piece(0), HORIZONTAL_OFFSET, VERTICAL_OFFSET, DEPTH_OFFSET, errors);
        errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
        return false;
    }

    private boolean checkReviewedStructure(ReviewedStructure<?> reviewed, List<StructureError> errors) {
        resetStructureRegistration();
        ReviewedStructure.Detection detected = reviewed.detectLength(getBaseMetaTileEntity(), getExtendedFacing());
        if (detected.length() == 0 && detected.unloaded()) {
            GtsrStructureRecovery.markUnknown(this);
            errors.add(StructureErrorRegistry.BLOCK_NOT_LOADED);
            return false;
        }
        String piece = reviewed.piece(Math.max(1, detected.length()));
        Offsets offsets = reviewed.offsets(piece);
        if (!checkPiece(piece, offsets.a(), offsets.b(), offsets.c(), errors)) return false;
        if (detected.length() == 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return false;
        }
        mStackCount = detected.length() - 1;
        return true;
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        int requiredCasings = 1;
        if (getStructureDefinition() instanceof ReviewedStructure<?>reviewed) {
            if (!checkReviewedStructure(reviewed, errors)) return;
            requiredCasings += reviewed.count(reviewed.piece(mStackCount + 1), "fixed:U");
        } else if (!checkLegacyStructure(errors)) return;
        if (mCasingAmount < requiredCasings || !MegaSteamTurbinePolicy.supportsCasing(mCasingTier)
            || mGlassTier < mCasingTier
            || RebuiltMachineMaterials.materialRank(mMaterialTier) == 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        // v1.9.39 修复：hasInput 计入 mDualInputHatches——样板输入仓（MTEHatchCraftingInputME/Slave，
        // implements IDualInputHatch）经 addInputBusToMachineList 重定向到 mDualInputHatches，
        // 此前漏检导致放了输入总线/样板仓仍提示无输入。ME 流体输入仓（MTEHatchInputME）非
        // IDualInputHatch，正常进 mInputHatches，由 getStoredFluids 特判与 depleteInput 支持。
        boolean hasInput = !mInputHatches.isEmpty() || !mInputBusses.isEmpty()
            || !mDualInputHatches.isEmpty()
            || hasPressureSteamHatch();
        boolean hasOutput = !mOutputHatches.isEmpty() || hasSteamCoolingHatch() || hasPressureCoolingHatch();
        if (!hasInput || !hasOutput || (mDynamoHatches.isEmpty() && eDynamoMulti.isEmpty())) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        mCachedMaterialRank = RebuiltMachineMaterials.materialRank(mMaterialTier);
        mOverlimitChipCacheInitialized = false;
        updateAllHatchTextures();
    }

    /** Extra axial length in blocks, independent of the effective power group count. */
    private int getStackLayers() {
        return mStackCount * MegaSteamTurbineStructureDef.STACK_PITCH;
    }

    public static final int BASE_POWER_MULTIPLIER = 4;

    /** Physical rings, including the base; kept separate from the power formula. */
    public int getGroupCount() {
        return mStackCount + 1;
    }

    /** Base power counts twice; this does not create an efficiency or steam-savings bonus. */
    public int getPowerGroupCount() {
        return mStackCount + 2;
    }

    /**
     * 最大效率上限 (含所有加成，加算).
     * 基准: 10000 = 100%效率，1% = 100
     * - 每额外组+10%效率上限 = +1000
     * - 统一材料档钛+10%、钨钢+20%效率上限 = +1000/+2000
     * - 机器等级每提高一级(等级-1)，增加5%效率上限 = +500
     * - 奇点模式：蒸汽纠缠+50% = +5000，临界+100% = +10000
     */
    public int getMaxEfficiencyLimit(SteamType type) {
        return MegaSteamTurbinePolicy
            .efficiencyLimit(type.maxEfficiency, mCasingTier, mStackCount, mMaterialTier, mSingularityMode);
    }

    /**
     * 计算蒸汽节省率。
     * 基础节省率随功率参数变化：10→20%，8→15%，6→10%，4→5%，2→0%。
     * 每额外环+2%，统一材料档钛+2%/钨钢+5%，奇点额外+5%/临界+10%。
     */
    public float getSteamSavings() {
        return MegaSteamTurbinePolicy.savingsPercent(mPowerParameter, mStackCount, mMaterialTier, mSingularityMode)
            / 100.0f;
    }

    public long getVoltage() {
        // 客户端 GUI 构建期（DoubleSyncValue 构造即求值词条）可能带着未同步/越界的 mCasingTier
        // 未同步的等级使用 LV 预览；高于 UV 的旧存档不产生电压，不能降档运行。
        if (mCasingTier > MegaSteamTurbinePolicy.MAX_CASING_TIER) return 0;
        int tier = mCasingTier > 0 ? mCasingTier : 1;
        return GTValues.V[tier];
    }

    private float getCustomEfficiency() {
        int eff = mEfficiency;
        if (eff <= 0) return 0.0f;
        return eff / 10000.0f;
    }

    /**
     * 是否安装了蒸汽轮机循环超限芯片（读控制器槽）。
     */
    private boolean hasCycleOverlimitChip() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base != null && base.isServerSide()) {
            if (!mOverlimitChipCacheInitialized || base.hasInventoryBeenModified()) {
                ItemStack stack = getControllerSlot();
                mCachedHasOverlimitChip = stack != null
                    && GTSRItemList.SteamTurbineCycleOverlimitChip.isStackEqual(stack, true, true);
                mOverlimitChipCacheInitialized = true;
            }
            return mCachedHasOverlimitChip;
        }
        ItemStack stack = getControllerSlot();
        return stack != null && GTSRItemList.SteamTurbineCycleOverlimitChip.isStackEqual(stack, true, true);
    }

    /**
     * 循环超限是否激活：芯片已安装且叠加层数达到上限（MAX_EXTRA_STACKS）。
     */
    public boolean isCycleOverlimitActive() {
        return hasCycleOverlimitChip() && mStackCount >= MAX_EXTRA_STACKS;
    }

    /**
     * 循环超限芯片：仅提升输出侧蒸汽转换倍率，蒸汽家族内叠加，致密族只叠加致密族。
     * 纯函数单源在 SteamTurbineSteamTypes（因子值以 SteamType.steamEffFactor 字段为单一事实来源）。
     */
    public float getEffectiveSteamEffFactor(SteamType type) {
        return SteamTurbineSteamTypes.effectiveSteamEffFactor(type, isCycleOverlimitActive());
    }

    private long nominalPower() {
        return getVoltage() * BASE_POWER_MULTIPLIER
            * mPowerParameter
            * getPowerGroupCount()
            * getSingularityPowerMult();
    }

    public long calcSteamConsumption(SteamType type) {
        if (type == SteamType.NONE) return 0;
        return type.steamDemand(nominalPower(), getSteamSavings());
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        if (!MegaSteamTurbinePolicy.supportsCasing(mCasingTier)) {
            mEUt = 0;
            mFullBaseEUt = 0;
            mTheoreticalEUt = 0;
            mSteamConsumption = 0;
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }
        List<FluidStack> tFluids = workingSteamInputs();
        if (tFluids.isEmpty() && mPressureSteamInputs.isEmpty() && mOverpressureInputs.isEmpty()) {
            mEUt = 0;
            mFullBaseEUt = 0;
            mTheoreticalEUt = 0;
            mSteamConsumption = 0;
            mSteamType = SteamType.NONE;
            mEfficiency = Math.max(0, mEfficiency - 500);
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }

        long nominal = nominalPower();
        float efficiency = getCustomEfficiency();
        float savings = getSteamSavings();

        EnumSet<SteamType> availableTypes = mReusableAvailableTypes;
        availableTypes.clear();
        for (FluidStack fs : tFluids) {
            SteamType type = classifyFluid(fs);
            if (type != SteamType.NONE) availableTypes.add(type);
        }
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && fs.amount > 0) {
                SteamType type = classifyFluid(fs);
                if (type != SteamType.NONE) availableTypes.add(type);
            }
        }
        for (MTEOverpressureTurbineInputHatch hatch : mOverpressureInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && fs.amount > 0) {
                SteamType type = classifyFluid(fs);
                if (type != SteamType.NONE) availableTypes.add(type);
            }
        }

        boolean canUseHighTier = mCasingTier >= 6;
        if (!canUseHighTier) {
            availableTypes.remove(SteamType.DENSE_STEAM);
            availableTypes.remove(SteamType.DENSE_SH_STEAM);
            availableTypes.remove(SteamType.SC_STEAM);
            availableTypes.remove(SteamType.DENSE_SC_STEAM);
        }

        int materialRank = mCachedMaterialRank > 0 ? mCachedMaterialRank
            : RebuiltMachineMaterials.materialRank(mMaterialTier);
        availableTypes.removeIf(
            type -> !type.fuel()
                .isAllowed(materialRank));

        SteamType selectedType = SteamType.NONE;
        long baseEUt = 0;
        long generatedEUt = 0;
        long steamConsumption = 0;
        long selectedAvailable = 0;

        for (SteamType type : SteamTurbineSteamTypes.PRIORITY) {
            if (!availableTypes.contains(type)) continue;
            // 基础 EU/t: 不含当前效率，由 onRunningTick 覆写（mFullBaseEUt long 路径）统一乘 mEfficiency/10000 后输出
            // 当前理论 EU/t = baseEUt × efficiency
            long base = (long) (nominal * getEffectiveSteamEffFactor(type));
            long eu = (long) (base * efficiency);
            long consumption = type.steamDemand(nominal, savings);
            // v1.10.61：门控 long 化——UIV/UMV 级（V[11]=33.6M、V[12]=134M）+ 3 组/临界模式时
            // 蒸汽消耗 > int max，int 求和溢出为负导致永久假 NO_FUEL（见 getTotalSteamAmount）
            long probeTarget = (mFullBaseEUt == base && consumption <= Long.MAX_VALUE / 20L) ? consumption * 20L
                : consumption;
            long totalAvailable = getTotalSteamAmount(type, tFluids, probeTarget);
            if (totalAvailable >= consumption) {
                selectedType = type;
                baseEUt = base;
                generatedEUt = eu;
                steamConsumption = consumption;
                selectedAvailable = totalAvailable;
                break;
            }
        }

        if (selectedType == SteamType.NONE) {
            mEUt = 0;
            mFullBaseEUt = 0;
            mTheoreticalEUt = 0;
            mSteamConsumption = 0;
            mSteamType = SteamType.NONE;
            mEfficiency = Math.max(0, mEfficiency - 500);
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }

        int batchTicks = (mFullBaseEUt == baseEUt && steamConsumption <= Long.MAX_VALUE / 20L
            && selectedAvailable >= steamConsumption * 20L) ? 20 : 1;
        long steamToDeplete = steamConsumption * batchTicks;

        // v1.10.8：饱和钳制到 int 范围——tier 11+（UIV/UMV）baseEUt 可达 13B+，
        // 原 (int) 强转溢出为负导致父类 onRunningTick 走耗电分支/输出异常。
        this.mTheoreticalEUt = (int) Math.min(Integer.MAX_VALUE, generatedEUt);
        // v1.10.88-r2：mSteamConsumption 字段保 int 仅作显示/NBT 旧档兼容（饱和钳制）；
        // 实扣与冷却产物改传未钳制 long——原 int 钳位使 UIV/UMV+临界档门控按 10B 存量放行、
        // 每 tick 实扣却截断至 2.147B（虚省约 4.7 倍）
        this.mSteamConsumption = (int) Math.min(Integer.MAX_VALUE, steamConsumption);
        this.mSteamType = selectedType;

        // A stocking snapshot is not a receipt (e.g. an ME network may have stock but no extraction power).
        // Never authorize energy or cooling products when the real input sources did not pay the full demand.
        if (!depleteSteamByType(selectedType, steamToDeplete, tFluids)) {
            mEUt = 0;
            mFullBaseEUt = 0;
            mTheoreticalEUt = 0;
            mSteamConsumption = 0;
            mSteamType = SteamType.NONE;
            mMaxProgresstime = 0;
            return CheckRecipeResultRegistry.NO_FUEL_FOUND;
        }
        if (lastCoolingFuel != SteamType.NONE && selectedType != lastCoolingFuel) excessWater = 0;
        lastCoolingFuel = selectedType;
        outputCoolingProduct(selectedType, steamToDeplete);

        // mFullBaseEUt 存储全精度基础 EU/t，平滑插值在 long 域进行（公式不变：每 tick 1% 或 10）；
        // int mEUt 保留钳制派生值仅供父类内部使用，实际输出走 onRunningTick 覆写的 long 路径
        long difference = baseEUt - mFullBaseEUt;
        long maxChange = Math.max(10, Math.abs(difference) / 100);
        if (Math.abs(difference) > maxChange) {
            mFullBaseEUt += maxChange * (difference > 0 ? 1 : -1);
        } else {
            mFullBaseEUt = baseEUt;
        }
        mEUt = (int) Math.min(Integer.MAX_VALUE, mFullBaseEUt);

        mMaxProgresstime = batchTicks;
        int maxEff = getMaxEfficiencyLimit(selectedType);
        // v1.10.8：换低限蒸汽类型时钳制回落（防止高限类型残留效率超限运行）
        if (mEfficiency > maxEff) {
            mEfficiency = maxEff;
        }
        if (mEfficiency < 10000) {
            mEfficiencyIncrease = 10;
        } else if (mEfficiency < maxEff) {
            mEfficiencyIncrease = 1;
        } else {
            mEfficiencyIncrease = 0;
        }

        workedThisTick = true;
        return CheckRecipeResultRegistry.GENERATING;
    }

    /**
     * 螺丝刀右击循环切换全局功率参数：10 → 8 → 6 → 4 → 2 → 10。
     */
    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        if (hasReviewedRotor() && aPlayer.isSneaking()) {
            if (!aPlayer.worldObj.isRemote) {
                stopAllRendering = !stopAllRendering;
                GTUtility
                    .sendChatTrans(aPlayer, stopAllRendering ? "GT5U.chat.rendering.off" : "GT5U.chat.rendering.on");
                getBaseMetaTileEntity().issueTileUpdate();
                getBaseMetaTileEntity().markDirty();
            }
            return;
        }
        int idx = 0;
        for (int i = 0; i < POWER_PARAMETERS.length; i++) {
            if (POWER_PARAMETERS[i] == mPowerParameter) {
                idx = i;
                break;
            }
        }
        mPowerParameter = POWER_PARAMETERS[(idx + 1) % POWER_PARAMETERS.length];
        if (aPlayer.worldObj.isRemote) return;
        GTUtility.sendChatToPlayer(
            aPlayer,
            StatCollector.translateToLocal("gtsr.gui.turbine_array.power_param") + ": "
                + EnumChatFormatting.AQUA
                + (mPowerParameter * 10)
                + "%");
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        workedThisTick = false;
        int savedEfficiency = mEfficiency;
        long savedBasePower = mFullBaseEUt;
        if (aBaseMetaTileEntity.isServerSide()
            && reloadGuard.shouldRecheckStructure(mMachine, aBaseMetaTileEntity.isAllowedToWork(), aTick)) {
            checkStructure(true, aBaseMetaTileEntity);
        }
        super.onPostTick(aBaseMetaTileEntity, aTick);
        boolean recoveringStructure = aBaseMetaTileEntity.isServerSide() && GtsrStructureRecovery.isRecovering(this);
        if (aBaseMetaTileEntity.isServerSide() && !mMachine && reloadGuard.isGuarding()) {
            aBaseMetaTileEntity.setActive(false);
        }
        if (aBaseMetaTileEntity.isServerSide()
            && (recoveringStructure || reloadGuard.shouldFreezeCounters(workedThisTick))) {
            // Keep warm-up and the power ramp while GT waits for a real fuel receipt.
            // A fresh fuel debit or an explicit stop revokes recovery before this restoration.
            mEfficiency = Math.max(mEfficiency, savedEfficiency);
            mFullBaseEUt = Math.max(mFullBaseEUt, savedBasePower);
        }
        if (aBaseMetaTileEntity.isServerSide()) {
            reloadGuard.onTickEnd(aBaseMetaTileEntity.isAllowedToWork(), workedThisTick, recoveringStructure);
        }
        machineVisualState.observe(
            this,
            aTick,
            mMachine && MegaSteamTurbinePolicy.supportsCasing(mCasingTier),
            mProgresstime,
            mMaxProgresstime,
            true);
    }

    /**
     * 全精度输出：父类 onRunningTick 以 int mEUt 输出（tier 10+ 被钳到 2^31-1，临界 ×5 增幅饱和成约 2×），
     * 改用 mFullBaseEUt（long）输出；路由与既有规则不变（dynamo 吞吐不足即爆炸）。
     */
    @Override
    public boolean onRunningTick(ItemStack aStack) {
        // An old higher-tier save cannot emit one last tick before its next structure check.
        if (!MegaSteamTurbinePolicy.supportsCasing(mCasingTier)) return false;
        if (mFullBaseEUt > 0) {
            addEnergyOutput(mFullBaseEUt * mEfficiency / 10000);
            return true;
        }
        return super.onRunningTick(aStack);
    }

    /**
     * Waila「当前发电」修正：父类 getWailaNBTData 用 int mEUt（钳制值）写 energyUsage
     * （MTEMultiBlockBase.java:2709-2710），tier 10+ 临界+芯片下被钳在 2^31-1×eff；
     * 以全精度基数覆写该标签——仅显示口径，不影响实际输出路径。
     */
    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);
        if (mFullBaseEUt > 0 && getBaseMetaTileEntity() != null && getBaseMetaTileEntity().isActive()) {
            tag.setLong("energyUsage", -(mFullBaseEUt * mEfficiency / 10000));
        }
    }

    public long getMaximumOutput() {
        long aTotal = 0;
        for (MTEHatchDynamo aDynamo : GTUtility.validMTEList(mDynamoHatches)) {
            aTotal += aDynamo.maxAmperesOut() * aDynamo.maxEUOutput();
        }
        for (MTEHatchDynamoMulti aExoticDynamo : GTUtility.validMTEList(eDynamoMulti)) {
            aTotal += aExoticDynamo.maxAmperesOut() * aExoticDynamo.maxEUOutput();
        }
        return aTotal;
    }

    @Override
    public boolean addEnergyOutputMultipleDynamos(long aEU, boolean aAllowMixedVoltageDynamos) {
        long totalOutput = 0;
        for (int i = 0, n = mDynamoHatches.size(); i < n; i++) {
            MTEHatchDynamo aDynamo = mDynamoHatches.get(i);
            if (aDynamo != null && aDynamo.isValid()) {
                totalOutput += aDynamo.maxAmperesOut() * aDynamo.maxEUOutput();
            }
        }
        for (int i = 0, n = eDynamoMulti.size(); i < n; i++) {
            MTEHatchDynamoMulti aDynamo = eDynamoMulti.get(i);
            if (aDynamo != null && aDynamo.isValid()) {
                totalOutput += aDynamo.maxAmperesOut() * aDynamo.maxEUOutput();
            }
        }
        if (totalOutput < aEU) {
            // 输出仓总吞吐不足 -> 与原版 GT5U 一致直接爆炸
            explodeMultiblock();
            return false;
        }
        long injected = 0;
        for (int i = 0, n = mDynamoHatches.size(); i < n; i++) {
            MTEHatchDynamo aDynamo = mDynamoHatches.get(i);
            if (aDynamo != null && aDynamo.isValid()) {
                injected = injectEnergyIntoDynamo(aEU, injected, aDynamo);
            }
        }
        for (int i = 0, n = eDynamoMulti.size(); i < n; i++) {
            MTEHatchDynamoMulti aDynamo = eDynamoMulti.get(i);
            if (aDynamo != null && aDynamo.isValid()) {
                injected = injectEnergyIntoDynamo(aEU, injected, aDynamo);
            }
        }
        return injected > 0;
    }

    private long injectEnergyIntoDynamo(long aEU, long injected, MTEHatchDynamo aDynamo) {
        long leftToInject = aEU - injected;
        long aVoltage = aDynamo.maxEUOutput();
        long aAmpsToInject = leftToInject / aVoltage;
        long aRemainder = leftToInject - (aAmpsToInject * aVoltage);
        long ampsOnCurrentHatch = Math.min(aDynamo.maxAmperesOut(), aAmpsToInject);
        aDynamo.getBaseMetaTileEntity()
            .increaseStoredEnergyUnits(aVoltage * ampsOnCurrentHatch, false);
        injected += aVoltage * ampsOnCurrentHatch;
        if (aRemainder > 0 && ampsOnCurrentHatch < aDynamo.maxAmperesOut()) {
            aDynamo.getBaseMetaTileEntity()
                .increaseStoredEnergyUnits(aRemainder, false);
            injected += aRemainder;
        }
        return injected;
    }

    private SteamType classifyFluid(FluidStack fs) {
        return SteamTurbineSteamTypes.classifyFluid(fs);
    }

    private List<FluidStack> workingSteamInputs() {
        List<FluidStack> fluids = getStoredFluids();
        fluids.addAll(GTSRHatchFluidAccess.getDualFluidIdentities(mDualInputHatches));
        return fluids;
    }

    // Stocking stacks identify a fluid; their int quantity cannot bound a long network request.
    private long getTotalSteamAmount(SteamType type, List<FluidStack> stored, long required) {
        long total = 0;
        Set<GTUtility.FluidId> seen = mReusableSeenFluids;
        seen.clear();
        for (FluidStack fluid : stored) {
            if (classifyFluid(fluid) != type || !seen.add(GTUtility.FluidId.create(fluid))) continue;
            total += GTSRHatchFluidAccess.probeFluidAmountAcross(mInputHatches, fluid, required - total);
            total += GTSRHatchFluidAccess.probeFluidAmountFromDuals(mDualInputHatches, fluid, required - total);
            if (total >= required) return total;
        }
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack fluid = hatch.getFluid();
            if (classifyFluid(fluid) == type) total += Math.min(required - total, fluid.amount);
            if (total >= required) return total;
        }
        for (MTEOverpressureTurbineInputHatch hatch : mOverpressureInputs) {
            FluidStack fluid = hatch.getFluid();
            if (classifyFluid(fluid) == type) total += Math.min(required - total, fluid.amount);
            if (total >= required) return total;
        }
        return total;
    }

    // Native ME uses one bounded long payment; physical steam hatches keep their int tank API.
    private boolean depleteSteamByType(SteamType type, long amount, List<FluidStack> inputs) {
        long remaining = amount;
        Set<GTUtility.FluidId> seen = mReusableSeenFluids;
        seen.clear();
        for (FluidStack fluid : inputs) {
            if (classifyFluid(fluid) != type || !seen.add(GTUtility.FluidId.create(fluid))) continue;
            remaining -= GTSRHatchFluidAccess.depleteFluidAcross(mInputHatches, fluid, remaining);
            remaining -= GTSRHatchFluidAccess.depleteFluidFromDuals(mDualInputHatches, fluid, remaining);
            if (remaining <= 0) return true;
        }
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && classifyFluid(fs) == type) {
                int canDrain = (int) Math.min(fs.amount, remaining);
                if (canDrain > 0) {
                    hatch.drain(canDrain, true);
                    remaining -= canDrain;
                }
                if (remaining <= 0) return true;
            }
        }
        for (MTEOverpressureTurbineInputHatch hatch : mOverpressureInputs) {
            FluidStack fs = hatch.getFluid();
            if (fs != null && classifyFluid(fs) == type) {
                int canDrain = (int) Math.min(fs.amount, remaining);
                if (canDrain > 0) {
                    hatch.consumeSteam(canDrain);
                    remaining -= canDrain;
                }
                if (remaining <= 0) return true;
            }
        }
        for (FluidStack stored : PipelessSteamSupport.getStored(this)) {
            if (classifyFluid(stored) != type) continue;
            remaining -= PipelessSteamSupport.drain(this, stored, remaining, false);
            if (remaining <= 0) return true;
        }
        return remaining <= 0;
    }

    private void outputCoolingProduct(SteamType type, long consumedAmount) {
        SteamFuel fuel = type.fuel();
        if (fuel == null || consumedAmount <= 0) return;
        if (fuel.condenses() || isCycleOverlimitActive()) {
            long equivalent = Math.min(consumedAmount, (Long.MAX_VALUE - excessWater) / fuel.density())
                * fuel.density();
            outputCoolingWater(condenseSteam(equivalent));
            return;
        }

        if (fuel.coolant() == null) return;
        FluidStack coolant = new FluidStack(fuel.coolant(), (int) Math.min(Integer.MAX_VALUE, consumedAmount));
        for (MTEPressureSteamCoolingHatch hatch : GTUtility.validMTEList(mPressureCoolingHatches)) {
            coolant.amount -= hatch.acceptCoolingFluid(coolant, true);
            if (coolant.amount <= 0) return;
        }
        addOutput(coolant);
    }

    // v1.10.61：condenseSteam long 化——致密族 equivalentSteam（consumedAmount×1000）可超 int max；
    // excessWater 保持 int 字段（每次取模后 <160 不溢出），返回水量 clamp 回 int 防御。
    private int condenseSteam(long steam) {
        long total = excessWater + steam;
        excessWater = (int) (total % GTValues.STEAM_PER_WATER);
        long water = total / GTValues.STEAM_PER_WATER;
        return (int) Math.min(Integer.MAX_VALUE, water);
    }

    private void outputCoolingWater(int waterAmount) {
        if (waterAmount <= 0) return;
        FluidStack coolant = GTModHandler.getDistilledWater(waterAmount);
        if (coolant == null) return;
        for (MTESteamCoolingHatch hatch : GTUtility.validMTEList(mSteamCoolingHatches)) {
            coolant.amount -= hatch.pushCoolingWater(coolant.amount);
            if (coolant.amount <= 0) return;
        }
        for (MTEPressureSteamCoolingHatch hatch : GTUtility.validMTEList(mPressureCoolingHatches)) {
            coolant.amount -= hatch.acceptCoolingFluid(coolant, true);
            if (coolant.amount <= 0) return;
        }
        addOutput(coolant);
    }

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.type"));

        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }

        String tierText = MegaSteamTurbinePolicy.supportsCasing(mCasingTier) ? GTValues.VN[mCasingTier] : "Unknown";
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText);

        String statusKey;
        EnumChatFormatting statusColor;
        if (mMaxProgresstime > 0) {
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

        info.add(
            EnumChatFormatting.AQUA + StatCollector.translateToLocalFormatted(
                "gtsr.gui.turbine_array.group_summary",
                getGroupCount(),
                getPowerGroupCount()));
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.turbine_array.stack_layers")
                + EnumChatFormatting.GOLD
                + getStackLayers());

        String steamType = mSteamType != SteamType.NONE ? StatCollector.translateToLocal(mSteamType.nameKey)
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                + (mSteamType.requiresHighTier() ? EnumChatFormatting.LIGHT_PURPLE : EnumChatFormatting.YELLOW)
                + steamType);

        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.turbine_array.output_power")
                + EnumChatFormatting.GREEN
                + NumberFormatUtil.formatNumber(mFullBaseEUt * mEfficiency / 10000)
                + " EU/t");

        return info.toArray(new String[0]);
    }

    private boolean stopAllRendering;

    @Override
    public boolean hasReviewedRotor() {
        return ControllerRevision.isNew(mName);
    }

    @Override
    public boolean rotorRenderingEnabled() {
        return !stopAllRendering;
    }

    @Override
    public void writeToStream(io.netty.buffer.ByteBuf buffer) {
        super.writeToStream(buffer);
        if (hasReviewedRotor()) buffer.writeBoolean(stopAllRendering);
    }

    @Override
    public void readFromStream(io.netty.buffer.ByteBuf buffer) {
        super.readFromStream(buffer);
        if (hasReviewedRotor()) stopAllRendering = buffer.readBoolean();
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        if (hasReviewedRotor()) aNBT.setBoolean("stopAllRendering", stopAllRendering);
        aNBT.setInteger("excessWater", excessWater);
        aNBT.setInteger("lastCoolingFuel", lastCoolingFuel.ordinal());
        aNBT.setInteger("mCasingTier", mCasingTier);
        aNBT.setInteger("mMaterialTier", mMaterialTier);
        aNBT.setInteger("mTheoreticalEUt", mTheoreticalEUt);
        aNBT.setInteger("mSteamConsumption", mSteamConsumption);
        aNBT.setLong("mFullBaseEUt", mFullBaseEUt);
        aNBT.setInteger("mEfficiency", mEfficiency);
        aNBT.setInteger("mPowerParameter", mPowerParameter);
        // 奇点模式字段（mSingularityMode/mSingularityModeTicks）由父类 saveNBTData 持久化
        // v1.10.9：持久化蒸汽类型——修复重进存档后 mSteamType 为 NONE 导致
        // getMaxEfficiency 返回 10000、父类钳制把存档效率砍到 100% 的 bug。
        aNBT.setInteger("mSteamType", mSteamType.ordinal());
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        if (hasReviewedRotor()) stopAllRendering = aNBT.getBoolean("stopAllRendering");
        excessWater = aNBT.getInteger("excessWater");
        int previousFuel = aNBT.hasKey("lastCoolingFuel") ? aNBT.getInteger("lastCoolingFuel")
            : aNBT.getInteger("mSteamType");
        lastCoolingFuel = SteamType.values()[Math.max(0, Math.min(previousFuel, SteamType.values().length - 1))];
        mCasingTier = aNBT.getInteger("mCasingTier");
        setMaterialTier(aNBT.hasKey("mMaterialTier") ? aNBT.getInteger("mMaterialTier") : -1);
        mTheoreticalEUt = aNBT.getInteger("mTheoreticalEUt");
        mSteamConsumption = aNBT.getInteger("mSteamConsumption");
        mFullBaseEUt = aNBT.getLong("mFullBaseEUt");
        mEfficiency = aNBT.getInteger("mEfficiency");
        mPowerParameter = aNBT.hasKey("mPowerParameter") ? aNBT.getInteger("mPowerParameter") : 10;
        mSteamType = SteamType.values()[Math
            .max(0, Math.min(aNBT.getInteger("mSteamType"), SteamType.values().length - 1))];
        reloadGuard.onLoad(mEfficiency);
    }

    @Override
    public void stopMachine(@Nonnull ShutDownReason reason) {
        boolean structureIncomplete = reason == ShutDownReasonRegistry.STRUCTURE_INCOMPLETE;
        if (structureIncomplete
            && (GtsrStructureRecovery.isRecovering(this) || reloadGuard.shouldSuppressStructureStop(true))) {
            return;
        }
        reloadGuard.finish();
        super.stopMachine(reason);
    }

    @Override
    public boolean addToMachineList(IGregTechTileEntity tTileEntity, int aBaseCasingIndex) {
        return addPressureSteamToMachineList(tTileEntity, aBaseCasingIndex)
            || addOverpressureInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addCoolingHatchToMachineList(tTileEntity, aBaseCasingIndex)
            || addInputToMachineList(tTileEntity, aBaseCasingIndex)
            || addOutputToMachineList(tTileEntity, aBaseCasingIndex)
            || addDynamoToMachineList(tTileEntity, aBaseCasingIndex);
    }

    @Override
    public boolean addInputToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        // Exclude MTEOverpressureTurbineInputHatch - it has its own adder
        if (aTileEntity != null && aTileEntity.getMetaTileEntity() instanceof MTEOverpressureTurbineInputHatch) {
            return false;
        }
        return super.addInputToMachineList(aTileEntity, aBaseCasingIndex);
    }

    @Override
    public boolean addDynamoToMachineList(IGregTechTileEntity aTileEntity, int aBaseCasingIndex) {
        if (aTileEntity == null) return false;
        IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity instanceof MTEHatchDynamo) {
            ((MTEHatch) aMetaTileEntity).updateTexture(aBaseCasingIndex);
            return mDynamoHatches.add((MTEHatchDynamo) aMetaTileEntity);
        } else if (aMetaTileEntity instanceof MTEHatchDynamoMulti) {
            ((MTEHatch) aMetaTileEntity).updateTexture(aBaseCasingIndex);
            return eDynamoMulti.add((MTEHatchDynamoMulti) aMetaTileEntity);
        }
        return false;
    }

    private void updateAllHatchTextures() {
        int textureIndex = getCasingTextureIndex();
        for (MTEHatchPressureSteamInput hatch : mPressureSteamInputs) {
            hatch.updateTexture(textureIndex);
        }
        for (MTEOverpressureTurbineInputHatch hatch : mOverpressureInputs) {
            hatch.updateTexture(textureIndex);
        }
        for (MTESteamCoolingHatch hatch : mSteamCoolingHatches) {
            hatch.updateTexture(textureIndex);
        }
        for (MTEPressureSteamCoolingHatch hatch : mPressureCoolingHatches) {
            hatch.updateTexture(textureIndex);
        }
        for (var inputHatch : GTUtility.validMTEList(mInputHatches)) {
            inputHatch.updateTexture(textureIndex);
        }
        for (var outputHatch : GTUtility.validMTEList(mOutputHatches)) {
            outputHatch.updateTexture(textureIndex);
        }
        // v1.9.41 修复：补 mInputBusses（atLeast(InputBus) 元素注册）与 mDualInputHatches（样板仓），
        // 此前 12 级分级下 tier≥2 时输入总线/样板仓底材停滞钢材质
        for (var inputBus : GTUtility.validMTEList(mInputBusses)) {
            inputBus.updateTexture(textureIndex);
        }
        if (mDualInputHatches != null) {
            for (var dualHatch : mDualInputHatches) {
                if (dualHatch != null) {
                    dualHatch.updateTexture(textureIndex);
                }
            }
        }
        for (var dynamoHatch : GTUtility.validMTEList(mDynamoHatches)) {
            dynamoHatch.updateTexture(textureIndex);
        }
        for (var exoticDynamoHatch : GTUtility.validMTEList(eDynamoMulti)) {
            exoticDynamoHatch.updateTexture(textureIndex);
        }
        PipelessSteamSupport.updateTextures(this, getCasingTextureIndex());
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        if (!MegaSteamTurbineStructureDef.supportsConstruction(stackSize)) return;
        String piece = constructionPiece(stackSize);
        Offsets offsets = structureOffsets(piece);
        buildPiece(piece, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    private String constructionPiece(ItemStack stackSize) {
        int extraStacks = MegaSteamTurbineStructureDef.constructExtraStacks(stackSize);
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.piece(extraStacks + 1)
            : MegaSteamTurbineStructureDef.piece(extraStacks);
    }

    private Offsets structureOffsets(String piece) {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(piece)
            : LEGACY_OFFSETS;
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        if (!MegaSteamTurbineStructureDef.supportsConstruction(stackSize)) return 0;
        String piece = constructionPiece(stackSize);
        Offsets offsets = structureOffsets(piece);
        return survivalBuildPiece(
            piece,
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
        return false;
    }

    @Override
    public boolean shouldDisplayCheckRecipeResult() {
        return false;
    }

    @Override
    public boolean showRecipeTextInGUI() {
        return false;
    }

    public String getMachineType() {
        return "Mega Steam Turbine Array";
    }

    @Override
    public int getMaxEfficiency(ItemStack aStack) {
        return getMaxEfficiencyLimit(mSteamType);
    }

    public int getTierRecipes() {
        return 0;
    }

    @Override
    public boolean supportsPowerPanel() {
        return false;
    }

    @Override
    public String[] getStructureDescription(ItemStack stackSize) {
        return new String[] { StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_size"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_casings"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_hatches"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_required"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.height_channel"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_glass"),
            EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_material"),
            StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_channels") };
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.type"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.desc"))
            .addInfo(EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.desc2"))
            .addInfo(EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.desc3"))
            .addInfo(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.desc4"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.tier_system"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.steam_progression"))
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.stacking_desc"))
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.stacking_desc_2"))
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.stacking_desc_3"))
            .addInfo(EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.hint_pipe"))
            .addInfo(EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.hint_gear"))
            .addSeparator()
            .addInfo(EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.formula"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.formula_2"))
            .addInfo(
                EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.power_param"))
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.power_param_2"))
            .addInfo(
                EnumChatFormatting.GREEN + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.power_param_3"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.singularity_mode"))
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.singularity_mode_2"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.singularity_mode_3"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.LIGHT_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.cycle_overlimit_chip"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.cycle_overlimit_chip_2"))
            .addInfo(
                EnumChatFormatting.GREEN
                    + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.cycle_overlimit_chip_3"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.MEGA_STEAM_TURBINE_ARRAY)) {
            tt.beginVariableStructureBlock(51, 51, 25, 25, 79, 127, true)
                .addController(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.ctrl"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_size"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_casings"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_glass"))
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_hatches"),
                    StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_hatch_location"),
                    1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_cooling_hatches"),
                    StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_hatch_location"),
                    1)
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_required"))
                .addStructureInfo(
                    EnumChatFormatting.BLUE
                        + StatCollector.translateToLocal("gtsr.tooltip.turbine_array.structure_material"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.turbine_array.height_channel"))
                .addSubChannelUsage(GTStructureChannels.TIER_CASING)
                .addStructureHint("gtsr.structurelib.channel.material.usage");
        }
        return tt.toolTipFinisher();
    }

    private int getCasingTextureIndex() {
        if (MegaSteamTurbinePolicy.supportsCasing(mCasingTier)) {
            return GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, mCasingTier);
        }
        return SOLID_STEEL_CASING_INDEX;
    }

    @Override
    public void onValueUpdate(byte value) {
        int tier = value & 15;
        mCasingTier = tier > 0 ? tier : -1;
        mStackCount = Math.min(MAX_EXTRA_STACKS, (value & 0x70) >>> 4);
    }

    @Override
    public byte getUpdateData() {
        return (byte) (Math.max(0, mCasingTier) | mStackCount << 4);
    }

    @Override
    public MachineVisualState visualState() {
        return machineVisualState;
    }

    @Override
    public MachineVisualDefinition visualDefinition() {
        return MegaSteamTurbineStructureDef.visual(mStackCount);
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    @Override
    protected void incrementProgressTime() {
        super.incrementProgressTime();
        machineVisualState.advanced(getBaseMetaTileEntity().getTimer());
    }

    /** Retained for integrations; the rebuilt machine renders its controller on one block. */
    @Deprecated
    protected void setTurbineOverlay() {}

    @Deprecated
    public IIconContainer[] getTurbineTextureActive() {
        return Textures.BlockIcons.TURBINE_NEW_ACTIVE;
    }

    @Deprecated
    public IIconContainer[] getTurbineTextureFull() {
        return Textures.BlockIcons.TURBINE_NEW;
    }

    @Deprecated
    public IIconContainer[] getTurbineTextureEmpty() {
        return Textures.BlockIcons.TURBINE_NEW_EMPTY;
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int aColorIndex, boolean aActive, boolean aRedstone) {
        int casingIndex = getCasingTextureIndex();
        if (side == facing) {
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex),
                TextureFactory.of(
                    aActive ? Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE
                        : Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL),
                TextureFactory.builder()
                    .addIcon(
                        aActive ? Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_ACTIVE_GLOW
                            : Textures.BlockIcons.OVERLAY_FRONT_ORE_DRILL_GLOW)
                    .extFacing()
                    .glow()
                    .build() };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(casingIndex) };
    }
}
