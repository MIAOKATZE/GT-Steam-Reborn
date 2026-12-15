// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.fillReviewedWater;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static gregtech.api.enums.HatchElement.InputHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.metatileentity.BaseTileEntity.TOOLTIP_DELAY;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;
import static gregtech.api.util.GTStructureUtility.ofAnyWater;

import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.gtnewhorizon.gtnhlib.util.numberformatting.NumberFormatUtil;
import com.gtnewhorizon.structurelib.alignment.constructable.IConstructable;
import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.gtnewhorizons.modularui.api.drawable.IDrawable;
import com.gtnewhorizons.modularui.api.math.Pos2d;
import com.gtnewhorizons.modularui.api.screen.ModularWindow;
import com.gtnewhorizons.modularui.api.screen.UIBuildContext;
import com.gtnewhorizons.modularui.common.widget.ButtonWidget;
import com.gtnewhorizons.modularui.common.widget.DynamicPositionedColumn;
import com.gtnewhorizons.modularui.common.widget.FakeSyncWidget;
import com.gtnewhorizons.modularui.common.widget.SlotWidget;
import com.gtnewhorizons.modularui.common.widget.TextWidget;
import com.miaokatze.gtsr.api.IShiftRightClickDecalcifiable;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.GTSRWorkingFluidPayment;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.event.GTSRMachineEvent;
import com.miaokatze.gtsr.common.gui.MTELargeSolarOverpressureArrayGui;
import com.miaokatze.gtsr.common.machine.base.MTEGTSRMultiBlockBase;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamOutputHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamOutputHatch;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualState;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.ReviewedStructure;
import com.miaokatze.gtsr.common.structure.ReviewedStructure.Offsets;
import com.miaokatze.gtsr.common.util.GTSRUtils;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.GregTechAPI;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.Textures;
import gregtech.api.gui.modularui.GTUITextures;
import gregtech.api.interfaces.IIconContainer;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.recipe.check.CheckRecipeResultRegistry;
import gregtech.api.recipe.check.SimpleCheckRecipeResult;
import gregtech.api.render.TextureFactory;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTModHandler;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.MultiblockTooltipBuilder;
import gregtech.common.blocks.BlockCasings1;
import gregtech.common.blocks.BlockCasings2;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;
import gregtech.common.tileentities.machines.IDualInputHatch;

@IMetaTileEntity.SkipGenerateDescription
public class MTELargeSolarOverpressureArray extends MTEGTSRMultiBlockBase<MTELargeSolarOverpressureArray>
    implements IConstructable, ISurvivalConstructable, IShiftRightClickDecalcifiable, MachineVisualHost {

    private static final MachineVisualDefinition WORK_VISUAL = MachineVisualDefinition
        .effects("large_solar_overpressure_array", -3, -2, -1, 24, 5, 29);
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

    // Only retained mechanical casings on hatch-replaceable positions count toward this minimum.
    private static final int REPLACEABLE_CASING_POSITIONS = 1306;
    private static final int MIN_MECHANICAL_CASINGS = minimumCasings(REPLACEABLE_CASING_POSITIONS);
    private int mMechanicalCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 3;
    private static final int VERTICAL_OFF_SET = 4;
    private static final int DEPTH_OFF_SET = 1;

    // GTUDK 导出结构：27 列 × 7 层 × 30 行；'~' 控制器在 (列 3, 层 4, 行 1)；
    // b=slice（层，顶→底）、c=row（深度线，前面第一）、a=char（列，自左向右）
    private static final String[][] SHAPE_MAIN = {
        { "                           ", "  AAA                      ", " A---A                     ",
            " A---A                     ", " A---A                     ", "  AAA                      ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           " },
        { "                           ", "  AAA                      ", " A---A                     ",
            " A---A                     ", " A---A                     ", "  AAA                      ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           ",
            "                           ", "                           ", "                           " },
        { "                           ", " DAAAAAAAA           AAAAA ", " AFFFA                    A",
            " AFFFA                    A", " AFFFA                    A", " AAAA                   AA ",
            " A                         ", " A                      AA ", " A                        A",
            " A                        A", "                          A", "                        AA ",
            "                           ", "                        AA ", "                          A",
            "                          A", "                          A", "                        AA ",
            "                           ", "                        AA ", "                          A",
            "                          A", "                          A", "                        AA ",
            " A                         ", " A                      AA ", " A                        A",
            " A                        A", " A                        A", "  AAAAA              AAAAA " },
        { "                           ", " DAAAAAAAAAAAAAAAAAAAAAAAAD", " ACCCAGGGGGGGGGGGGGGGGGGGGA",
            " ACCCCGGGGGGGGGGGGGGGGGGGGA", " ACCCAGGGGGGGGGGGGGGGGGGGGA", " AAAAAAAAAAAAAAAAAAAAAAAAAD",
            " AGGGAD    D    D    D     ", " AGGGAAAAAAAAAAAAAAAAAAAAAD", " AGGGGGGGGGGGGGGGGGGGGGGGGA",
            " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGAAAAAAAAAAAAAAAAAAAAAD",
            " AGGGAD    D    D    D     ", " AGGGAAAAAAAAAAAAAAAAAAAAAD", " AGGGGGGGGGGGGGGGGGGGGGGGGA",
            " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGAAAAAAAAAAAAAAAAAAAAAD",
            " AGGGAD    D    D    D     ", " AGGGAAAAAAAAAAAAAAAAAAAAAD", " AGGGGGGGGGGGGGGGGGGGGGGGGA",
            " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGAAAAAAAAAAAAAAAAAAAAAD",
            " AGGGAD    D    D    D     ", " AGGGAAAAAAAAAAAAAAAAAAAAAD", " AGGGGGGGGGGGGGGGGGGGGGGGGA",
            " AGGGGGGGGGGGGGGGGGGGGGGGGA", " AGGGGGGGGGGGGGGGGGGGGGGGGA", " DAAAAAAAAAAAAAAAAAAAAAAAAD" },
        { "                           ", " DA~AAAAAAAAAAAAAAAAAAAAAAD", " ACCCAHHHHHHHHHHHHHHHHHHHHA",
            " ACCCCEEEEEEEEEEEEEEEEEEEEA", " ACCCAHHHHHHHHHHHHHHHHHHHHA", " AACAAAAAAAAAAAAAAAAAAAAAAD",
            " AHEHAD    D    D    D     ", " AHEHAAAAAAAAAAAAAAAAAAAAAD", " AHEHHHHHHHHHHHHHHHHHHHHHHA",
            " AHEEEEEEEEEEEEEEEEEEEEEEEA", " AHEHHHHHHHHHHHHHHHHHHHHHHA", " AHEHAAAAAAAAAAAAAAAAAAAAAD",
            " AHEHAD    D    D    D     ", " AHEHAAAAAAAAAAAAAAAAAAAAAD", " AHEHHHHHHHHHHHHHHHHHHHHHHA",
            " AHEEEEEEEEEEEEEEEEEEEEEEEA", " AHEHHHHHHHHHHHHHHHHHHHHHHA", " AHEHAAAAAAAAAAAAAAAAAAAAAD",
            " AHEHAD    D    D    D     ", " AHEHAAAAAAAAAAAAAAAAAAAAAD", " AHEHHHHHHHHHHHHHHHHHHHHHHA",
            " AHEEEEEEEEEEEEEEEEEEEEEEEA", " AHEHHHHHHHHHHHHHHHHHHHHHHA", " AHEHAAAAAAAAAAAAAAAAAAAAAD",
            " AHEHAD    D    D    D     ", " AHEHAAAAAAAAAAAAAAAAAAAAAD", " AHEHHHHHHHHHHHHHHHHHHHHHHA",
            " AHEEEEEEEEEEEEEEEEEEEEEEEA", " AHHHHHHHHHHHHHHHHHHHHHHHHA", " DAAAAAAAAAAAAAAAAAAAAAAAAD" },
        { "                           ", " DAAABBBBBBBBBBBBBBBBBBBBBD", " ACCCACCCCCCCCCCCCCCCCCCCCB",
            " ACCCCHHHHHHHHHHHHHHHHHHHHB", " ACCCACCCCCCCCCCCCCCCCCCCCB", " AACABBBBBBBBBBBBBBBBBBBBBD",
            " BCHCBD    D    D    D     ", " BCHCBBBBBBBBBBBBBBBBBBBBBD", " BCHCCCCCCCCCCCCCCCCCCCCCCB",
            " BCHHHHHHHHHHHHHHHHHHHHHHHB", " BCHCCCCCCCCCCCCCCCCCCCCCCB", " BCHCBBBBBBBBBBBBBBBBBBBBBD",
            " BCHCBD    D    D    D     ", " BCHCBBBBBBBBBBBBBBBBBBBBBD", " BCHCCCCCCCCCCCCCCCCCCCCCCB",
            " BCHH HHHHHHHHHHHHHHHHHHHHB", " BCHCCCCCCCCCCCCCCCCCCCCCCB", " BCHCBBBBBBBBBBBBBBBBBBBBBD",
            " BCHCBD    D    D    D     ", " BCHCBBBBBBBBBBBBBBBBBBBBBD", " BCHCHCCCCCCCCCCCCCCCCCCCCB",
            " BCHH HHHHHHHHHHHHHHHHHHHHB", " BCHCHCCCCCCCCCCCCCCCCCCCCB", " BCHCBBBBBBBBBBBBBBBBBBBBBD",
            " BCHCBD    D    D    D     ", " BCHCBBBBBBBBBBBBBBBBBBBBBD", " BCHCCCCCCCCCCCCCCCCCCCCCCB",
            " BCHHHHHHHHHHHHHHHHHHHHHHHB", " BCCCCCCCCCCCCCCCCCCCCCCCCB", " DBBBBBBBBBBBBBBBBBBBBBBBBD" },
        { " AAAA                      ", "ADAAAAAAAAAAAAAAAAAAAAAAAAD", "AAAAAAAAAAAAAAAAAAAAAAAAAAA",
            "AAAAAAAAAAAAAAAAAAAAAAAAAAA", "AAAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAD",
            " AAAAAD    D    D    D     ", " AAAAAAAAAAAAAAAAAAAAAAAAAD", " AAAAAAAAAAAAAAAAAAAAAAAAAA",
            " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAD",
            " AAAAAD    D    D    D     ", " AAAAAAAAAAAAAAAAAAAAAAAAAD", " AAAAAAAAAAAAAAAAAAAAAAAAAA",
            " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAD",
            " AAAAAD    D    D    D     ", " AAAAAAAAAAAAAAAAAAAAAAAAAD", " AAAAAAAAAAAAAAAAAAAAAAAAAA",
            " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAD",
            " AAAAAD    D    D    D     ", " AAAAAAAAAAAAAAAAAAAAAAAAAD", " AAAAAAAAAAAAAAAAAAAAAAAAAA",
            " AAAAAAAAAAAAAAAAAAAAAAAAAA", " AAAAAAAAAAAAAAAAAAAAAAAAAA", " DAAAAAAAAAAAAAAAAAAAAAAAAD" } };

    // 顶面方块形状偏移缓存（静态惰性初始化，运行时扫描 SHAPE_MAIN 计算，勿硬编码数量）
    private static List<Offsets> mTopSurfaceOffsets = null;

    private static IStructureDefinition<MTELargeSolarOverpressureArray> STRUCTURE_DEFINITION = null;
    private static ReviewedStructure<MTELargeSolarOverpressureArray> REVIEWED_DEFINITION;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);
    private static final NumberFormat numberFormat = NumberFormat.getNumberInstance();

    static {
        numberFormat.setMinimumFractionDigits(3);
        numberFormat.setMaximumFractionDigits(3);
    }

    protected int mSetTier = -1;
    public double mHeat = 0.0d;
    public double mCalcification = 0.0d;
    public long mRunningTicks = 0L;
    // 超压模式：mHeat 上限放开至 200%（升温速率 ×0.2、降温速率 ×2），产出随 mHeat 线性至 200%
    public boolean mOverpressure = false;
    // 缺水断电提示已发送标志：恢复开机（onEnableWorking）时清除，保证 gtsr.chat.no_water 只发一次
    private boolean mNoWaterNotified = false;
    protected boolean mIsHeating = false;
    protected boolean mIsOperating = false;
    private final GTSRWorkingFluidPayment waterPayment = new GTSRWorkingFluidPayment();
    private boolean mCycleUsesDistilled;
    protected int tierCasing = -1;
    protected int tierGlass = -1;
    protected int tierMetal = -1;
    protected int tierPipe = -1;
    protected int tierGear = -1;
    protected int tierFrame = -1;

    // 太阳可见比例（0~1）：顶面被遮挡时加热与产出按比例下降
    public double mSunRatio = 1.0d;
    private boolean needsWaterFill = false;
    private int[] mCachedSunWorldOffsets = null;
    private com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing mCachedSunFacing = null;
    private boolean mSolarBoosterCacheInitialized = false;
    private float mCachedSolarBooster = 1.0f;

    // 钙化延迟统一为 1 小时；满垢后产出降至 1%，并每 10 分钟向所有者发送提醒
    private static final long CALCIFICATION_DELAY_TICKS = 3600L * 20;
    private static final long CALCIFICATION_WARN_INTERVAL_TICKS = 600L * 20;
    private long mCalcificationWarnTimer = 0L;

    private static final int STEAM_PER_WATER = 160;

    private static IIconContainer OVERLAY_OFF;
    private static IIconContainer OVERLAY_ON;

    public MTELargeSolarOverpressureArray(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTELargeSolarOverpressureArray(String aName) {
        super(aName);
        registerProgressEntries();
    }

    // GTSR 进度词条：注册顺序 = GUI 终端显示顺序（热量/阳光比例/结垢/蒸汽输出；太阳能增幅行为文本行保留在 GUI）；
    // 四词条零值仍显示——词条渲染默认零值隐藏，热量停机衰减、阳光比例夜间归零、结垢 0 起步、输出停机归零，
    // 不加 showZero 会让停机/夜间/新机阵列词条整行消失（与地热锅炉 v1.20.22 同修）
    private void registerProgressEntries() {
        registerEntry(
            GTSRProgressEntry
                .of("temperature", "gtsr.gui.solar_array.heat", "%.3f%%", EnumChatFormatting.GOLD, () -> mHeat * 100.0d)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "sun_ratio",
                    "gtsr.gui.solar_array.sun_ratio",
                    "%.3f%%",
                    EnumChatFormatting.AQUA,
                    () -> mSunRatio * 100.0d)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "calcification",
                    "gtsr.gui.solar_array.calcification",
                    "%.3f%%",
                    EnumChatFormatting.RED,
                    () -> mCalcification * 100.0d)
                .showZero());
        // 蒸汽输出行末尾 (蒸汽)/(超热蒸汽) 后缀：formatter 内读机器字段判定
        registerEntry(
            GTSRProgressEntry
                .ofCustom(
                    "steam_output",
                    "gtsr.gui.solar_array.steam_output",
                    EnumChatFormatting.AQUA,
                    () -> mCurrentSteamOutput,
                    v -> NumberFormatUtil.formatNumber((long) v) + " L/s "
                        + EnumChatFormatting.WHITE
                        + (isNickel() ? StatCollector.translateToLocal("gtsr.gui.solar_array.superheated")
                            : StatCollector.translateToLocal("gtsr.gui.solar_array.steam")))
                .showZero());
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister aBlockIconRegister) {
        OVERLAY_OFF = Textures.BlockIcons.custom("gtsr:MTELargeSolarOverpressureArray_OFF");
        OVERLAY_ON = Textures.BlockIcons.custom("gtsr:MTELargeSolarOverpressureArray_ON");
        super.registerIcons(aBlockIconRegister);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTELargeSolarOverpressureArray(mName);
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

    public int getTier() {
        return mSetTier;
    }

    public boolean isBronze() {
        return mSetTier == 1;
    }

    public boolean isSteel() {
        return mSetTier == 2;
    }

    public boolean isNickel() {
        return mSetTier == 3;
    }

    @Nullable
    public static Integer getCasingTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings1 && meta == 10) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 0) return 2;
        return null;
    }

    @Nullable
    public static Integer getMetalTier(Block block, int meta) {
        if (block == Blocks.gold_block && meta == 0) return 1;
        if (block == GregTechAPI.sBlockMetal5 && meta == 4) return 2;
        if (block == GregTechAPI.sBlockMetal6 && meta == 10) return 3;
        return null;
    }

    @Nullable
    public static Integer getGlassTier(Block block, int meta) {
        if (block == Blocks.glass && meta == 0) return 1;
        // 防爆玻璃：三版共用 GregTechAPI.sBlockGlass1 meta10，现有门面直接读取
        if (block == GTVersionCompat.getReinforcedGlassBlock() && meta == GTVersionCompat.getReinforcedGlassMeta())
            return 2;
        return null;
    }

    @Nullable
    public static Integer getFrameTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Bronze.mMetaItemSubID) return 1;
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Steel.mMetaItemSubID) return 2;
        return null;
    }

    @Nullable
    public static Integer getPipeTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 12) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 13) return 2;
        return null;
    }

    @Nullable
    public static Integer getGearTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 2) return 1;
        if (block == GregTechAPI.sBlockCasings2 && meta == 3) return 2;
        return null;
    }

    protected int getCasingTextureID() {
        if (mSetTier == 2 || mSetTier == 3) {
            return ((BlockCasings2) GregTechAPI.sBlockCasings2).getTextureIndex(0);
        }
        return ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);
    }

    protected void updateAllHatchTextures() {
        if (mSetTier <= 0) return;
        int textureID = getCasingTextureID();

        for (IMetaTileEntity hatch : mOutputHatches) {
            if (hatch instanceof gregtech.api.metatileentity.implementations.MTEHatch h) {
                h.updateTexture(textureID);
            }
        }

        if (mSetTier >= 2) {
            for (IMetaTileEntity hatch : mInputHatches) {
                if (hatch instanceof gregtech.api.metatileentity.implementations.MTEHatch h) {
                    h.updateTexture(textureID);
                }
            }
        }
        // v1.10.6：样板仓（mDualInputHatches）纹理更新（InputHatch 元素可接受样板仓）
        for (IDualInputHatch dual : mDualInputHatches) {
            if (dual != null) dual.updateTexture(textureID);
        }
    }

    @Override
    public IStructureDefinition<MTELargeSolarOverpressureArray> getStructureDefinition() {
        if (STRUCTURE_DEFINITION == null) {
            final int bronzeCasingIndex = ((BlockCasings1) GregTechAPI.sBlockCasings1).getTextureIndex(10);

            STRUCTURE_DEFINITION = StructureDefinition.<MTELargeSolarOverpressureArray>builder()
                .addChannel("casing", 1, 2)
                .addChannel("glass", 1, 2)
                .addChannel("material", 1, 3)
                .addShape(STRUCTURE_PIECE_MAIN, transpose(SHAPE_MAIN))
                .addElement(
                    'A',
                    ofChain(
                        buildHatchAdder(MTELargeSolarOverpressureArray.class).atLeast(OutputHatch, InputHatch)
                            .casingIndex(bronzeCasingIndex)
                            .hint(1)
                            .build(),
                        onElementPass(
                            t -> t.mMechanicalCasingCount++,
                            onElementPass(
                                t -> {},
                                withChannel(
                                    "casing",
                                    ofBlocksTiered(
                                        MTELargeSolarOverpressureArray::getCasingTier,
                                        ImmutableList.of(
                                            Pair.of(GregTechAPI.sBlockCasings1, 10),
                                            Pair.of(GregTechAPI.sBlockCasings2, 0)),
                                        -1,
                                        (MTELargeSolarOverpressureArray t, Integer tier) -> t.tierCasing = tier,
                                        (MTELargeSolarOverpressureArray t) -> t.tierCasing))))))
                .addElement(
                    'B',
                    withChannel(
                        "casing",
                        ofBlocksTiered(
                            MTELargeSolarOverpressureArray::getGearTier,
                            ImmutableList
                                .of(Pair.of(GregTechAPI.sBlockCasings2, 2), Pair.of(GregTechAPI.sBlockCasings2, 3)),
                            -1,
                            (MTELargeSolarOverpressureArray t, Integer tier) -> t.tierGear = tier,
                            (MTELargeSolarOverpressureArray t) -> t.tierGear)))
                .addElement(
                    'C',
                    withChannel(
                        "casing",
                        ofBlocksTiered(
                            MTELargeSolarOverpressureArray::getPipeTier,
                            ImmutableList
                                .of(Pair.of(GregTechAPI.sBlockCasings2, 12), Pair.of(GregTechAPI.sBlockCasings2, 13)),
                            -1,
                            (MTELargeSolarOverpressureArray t, Integer tier) -> t.tierPipe = tier,
                            (MTELargeSolarOverpressureArray t) -> t.tierPipe)))
                .addElement(
                    'D',
                    withChannel(
                        "casing",
                        ofBlocksTiered(
                            MTELargeSolarOverpressureArray::getFrameTier,
                            ImmutableList.of(
                                Pair.of(GregTechAPI.sBlockFrames, Materials.Bronze.mMetaItemSubID),
                                Pair.of(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID)),
                            -1,
                            (MTELargeSolarOverpressureArray t, Integer tier) -> t.tierFrame = tier,
                            (MTELargeSolarOverpressureArray t) -> t.tierFrame)))
                .addElement(
                    'E',
                    ofChain(
                        // 水位：圆石位可被水替代（洗矿机同款机制），否则接受空气（注水前）
                        ofAnyWater(false),
                        isAir()))
                .addElement('F', isAir())
                .addElement(
                    'G',
                    withChannel(
                        "glass",
                        ofBlocksTiered(
                            MTELargeSolarOverpressureArray::getGlassTier,
                            ImmutableList.of(
                                Pair.of(Blocks.glass, 0),
                                // 防爆玻璃：三版共用 GregTechAPI.sBlockGlass1 meta10，现有门面直接读取
                                Pair.of(
                                    GTVersionCompat.getReinforcedGlassBlock(),
                                    GTVersionCompat.getReinforcedGlassMeta())),
                            -1,
                            (MTELargeSolarOverpressureArray t,
                                Integer tier) -> t.tierGlass = Math.max(t.tierGlass, tier),
                            (MTELargeSolarOverpressureArray t) -> t.tierGlass)))
                .addElement(
                    'H',
                    withChannel(
                        "material",
                        ofBlocksTiered(
                            MTELargeSolarOverpressureArray::getMetalTier,
                            ImmutableList.of(
                                Pair.of(Blocks.gold_block, 0),
                                Pair.of(GregTechAPI.sBlockMetal5, 4),
                                Pair.of(GregTechAPI.sBlockMetal6, 10)),
                            -1,
                            (MTELargeSolarOverpressureArray t, Integer tier) -> t.tierMetal = tier,
                            (MTELargeSolarOverpressureArray t) -> t.tierMetal)))
                .addElement('-', isAir())
                .build();
        }
        if (!ControllerRevision.isNew(mName)) return STRUCTURE_DEFINITION;
        if (REVIEWED_DEFINITION == null) {
            REVIEWED_DEFINITION = ReviewedStructure.create(
                ControllerRevision.LARGE_SOLAR_OVERPRESSURE_ARRAY.designId(),
                STRUCTURE_DEFINITION,
                Collections.emptyMap(),
                t -> t.tierCasing,
                t -> t.tierGlass = t.tierCasing);
        }
        return REVIEWED_DEFINITION;
    }

    private Offsets mainOffsets() {
        return getStructureDefinition() instanceof ReviewedStructure<?>reviewed ? reviewed.offsets(STRUCTURE_PIECE_MAIN)
            : LEGACY_OFFSETS;
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        mMechanicalCasingCount = 0;
        mSetTier = -1;
        tierCasing = -1;
        tierGlass = -1;
        tierMetal = -1;
        tierPipe = -1;
        tierGear = -1;
        tierFrame = -1;
        needsWaterFill = false;

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) {
            return;
        }
        int requiredCasings = minimumCasings(getStructureDefinition(), STRUCTURE_PIECE_MAIN, MIN_MECHANICAL_CASINGS);
        if (mMechanicalCasingCount < requiredCasings) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if (tierCasing == 1 && tierGear == 1 && tierPipe == 1 && tierFrame == 1 && tierGlass >= 1 && tierMetal == 1) {
            mSetTier = 1;
        } else if (tierCasing == 2 && tierGear == 2
            && tierPipe == 2
            && tierFrame == 2
            && tierGlass >= 1
            && tierMetal == 2) {
                mSetTier = 2;
            } else if (tierCasing == 2 && tierGear == 2
                && tierPipe == 2
                && tierFrame == 2
                && tierGlass >= 1
                && tierMetal == 3) {
                    mSetTier = 3;
                }

        if (mSetTier <= 0) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (!hasValidOutputHatchesForTier()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        if (mInputHatches.isEmpty() && mDualInputHatches.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        updateAllHatchTextures();
        needsWaterFill = true;
        mCachedSunWorldOffsets = null;
        mSolarBoosterCacheInitialized = false;
        calculateSunRatio();
    }

    private boolean hasValidOutputHatchesForTier() {
        return !mOutputHatches.isEmpty();
    }

    // 顶面方块形状偏移列表：对每个 (列 a, 行 c) 取 slice 索引最小（最高）的非空格/非'-'/非'~' 字符位置，
    // 记录形状差 (a-3, b-4, c-1)（相对控制器），惰性缓存（共 694 个顶面位置，勿硬编码）。
    private static List<Offsets> getTopSurfaceOffsets() {
        if (mTopSurfaceOffsets == null) {
            List<Offsets> offsets = new ArrayList<>();
            for (int c = 0; c < SHAPE_MAIN[0].length; c++) {
                for (int a = 0; a < SHAPE_MAIN[0][c].length(); a++) {
                    for (int b = 0; b < SHAPE_MAIN.length; b++) {
                        char ch = SHAPE_MAIN[b][c].charAt(a);
                        if (ch == ' ' || ch == '-' || ch == '~') continue;
                        offsets.add(new Offsets(a - HORIZONTAL_OFF_SET, b - VERTICAL_OFF_SET, c - DEPTH_OFF_SET));
                        break;
                    }
                }
            }
            mTopSurfaceOffsets = offsets;
        }
        return mTopSurfaceOffsets;
    }

    /**
     * 太阳可见比例：顶面各位置经 ExtendedFacing 换算世界偏移并叠加控制器坐标，
     * 用 canBlockSeeTheSky(wy + 1) 判定可见性（y+1 防止顶面方块自身遮挡；1.7.10 heightMap O(1) 查询）。
     */
    private void calculateSunRatio() {
        com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing facing = getExtendedFacing();
        if (mCachedSunWorldOffsets == null || mCachedSunFacing != facing) {
            List<Offsets> offsets = getStructureDefinition() instanceof ReviewedStructure<?>reviewed
                ? reviewed.topSurface(STRUCTURE_PIECE_MAIN)
                : getTopSurfaceOffsets();
            if (offsets.isEmpty()) {
                mCachedSunWorldOffsets = new int[0];
            } else {
                int[] flat = new int[offsets.size() * 3];
                for (int i = 0, n = offsets.size(); i < n; i++) {
                    Offsets off = offsets.get(i);
                    Vec3Impl worldOff = facing.getWorldOffset(new Vec3Impl(off.a(), off.b(), off.c()));
                    int idx = i * 3;
                    flat[idx] = worldOff.get0();
                    flat[idx + 1] = worldOff.get1() + 1;
                    flat[idx + 2] = worldOff.get2();
                }
                mCachedSunWorldOffsets = flat;
            }
            mCachedSunFacing = facing;
        }
        int total = mCachedSunWorldOffsets.length / 3;
        if (total == 0) {
            mSunRatio = 1.0d;
            return;
        }
        IGregTechTileEntity base = getBaseMetaTileEntity();
        World world = base.getWorld();
        int cx = base.getXCoord();
        int cy = base.getYCoord();
        int cz = base.getZCoord();
        int visible = 0;
        for (int i = 0; i < mCachedSunWorldOffsets.length; i += 3) {
            if (world.canBlockSeeTheSky(
                cx + mCachedSunWorldOffsets[i],
                cy + mCachedSunWorldOffsets[i + 1],
                cz + mCachedSunWorldOffsets[i + 2])) {
                visible++;
            }
        }
        mSunRatio = (double) visible / total;
    }

    @Override
    protected void incrementProgressTime() {
        // 本机由 onPostTick 的自定义蒸汽周期统一推进；父 runMachine 不再重复增加进度。
    }

    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isClientSide()) {
            workVisualClientTicks++;
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }
        // 加载保护必须在结构早退之前；不改变正常拆壳后的散热。
        if (GtsrStructureRecovery.isRecovering(this)) {
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }
        if (!mMachine || mSetTier <= 0) {
            // 结构失效时热量仍按衰减速度降至 0，保证客户端经 updateData 同步后停止粒子渲染
            if (mHeat > 0.0d) {
                mHeat -= getHeatDecreaseSpeed();
                if (mHeat < 0.0d) mHeat = 0.0d;
            }
            workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
            return;
        }

        boolean allowedToWork = aBaseMetaTileEntity.isAllowedToWork();
        if (!allowedToWork) {
            mIsOperating = false;
            mCurrentSteamOutput = 0;
        }

        boolean coarseTick = (aTick % 20 == 0);
        if (coarseTick) {
            tickCalcificationWarning();
        }

        if (aTick % 200 == 0) {
            calculateSunRatio();
        }

        if (needsWaterFill && coarseTick) {
            needsWaterFill = getStructureDefinition() instanceof ReviewedStructure<?>reviewed
                ? !fillReviewedWater(reviewed, STRUCTURE_PIECE_MAIN, aBaseMetaTileEntity, getExtendedFacing(), 'E')
                : !GTStructureUtility.fillStructureWithWater(
                    aBaseMetaTileEntity,
                    getExtendedFacing(),
                    transpose(SHAPE_MAIN),
                    HORIZONTAL_OFF_SET,
                    VERTICAL_OFF_SET,
                    DEPTH_OFF_SET,
                    'E');
        }

        if (coarseTick) {
            // 超压模式热量跌破 100% 时自动退出（关闭后 mOverpressure 已为 false，提示仅触发一次）
            if (mOverpressure && mHeat < 1.0d) {
                mOverpressure = false;
                getBaseMetaTileEntity().markDirty();
                GTSRMachineEvent.sendToOwner(getBaseMetaTileEntity().getOwnerUuid(), "gtsr.chat.overpressure.off");
            }

            World world = aBaseMetaTileEntity.getWorld();
            boolean isClearWeather = !world.isRaining() && !world.isThundering()
                || aBaseMetaTileEntity.getBiome().rainfall == 0.0F;
            boolean isDay = world.isDaytime();
            boolean canHeat = isClearWeather && isDay && mSunRatio > 0;
            boolean wasHeating = mIsHeating;

            // 统一原生恢复窗口内冻结热量；窗口结束后按实际运行状态结算。
            if (GtsrStructureRecovery.isRecovering(this)) {
                mIsHeating = false;
            } else if (canHeat && allowedToWork) {
                // 超压模式升温速率 ×0.2
                mHeat += getHeatIncreaseSpeed() * mSunRatio * (mOverpressure ? 0.2d : 1.0d);
                if (mHeat > (mOverpressure ? 2.0d : 1.0d)) mHeat = mOverpressure ? 2.0d : 1.0d;
                mIsHeating = true;
            } else {
                // 超压模式降温速率 ×2
                if (mHeat > 0.0d) {
                    mHeat -= getHeatDecreaseSpeed() * (mOverpressure ? 2.0d : 1.0d);
                    if (mHeat < 0.0d) mHeat = 0.0d;
                }
                mIsHeating = false;
            }

            if (wasHeating != mIsHeating) {
                aBaseMetaTileEntity.issueTextureUpdate();
            }
        }

        if (mMaxProgresstime > 0) {
            if (++mProgresstime >= mMaxProgresstime) {
                mProgresstime = 0;
                outputSteam();
            }
            workVisualState.advanced(aTick);
        } else if (allowedToWork && coarseTick) {
            setCheckRecipeResult(checkProcessing());
        }
        workVisualState.observe(this, aTick, mMachine, mProgresstime, mMaxProgresstime, true);
    }

    @Nonnull
    @Override
    public CheckRecipeResult checkProcessing() {
        if (waterPayment.isUncertain()) {
            return SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain");
        }
        if (!mMachine || mSetTier <= 0 || !getBaseMetaTileEntity().isAllowedToWork()) {
            mIsOperating = false;
            mCurrentSteamOutput = 0;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }
        if (GTSRHatchFluidAccess.hasUnsupportedWorkingFluidSources(mInputHatches, mDualInputHatches)) {
            return SimpleCheckRecipeResult.ofFailure("gtsr_unsupported_working_fluid_hatch");
        }

        double outputFactor = calculateSolarBooster() + mHeat - 1.0d;
        int desired = (int) (getBaseSteamProduction() / STEAM_PER_WATER
            * outputFactor
            * getCalcificationOutputFactor()
            * mSunRatio);
        // 零日照、量化为零或冷机都没有工作周期，不扣水，也不推进运行时间/钙化。
        if (mHeat <= 0.01d || desired <= 0) {
            mIsOperating = false;
            mCurrentSteamOutput = 0;
            return CheckRecipeResultRegistry.NO_RECIPE;
        }

        FluidStack request = waterPayment.getTarget();
        if (request == null) {
            int maxNeed = getBaseSteamProduction() / STEAM_PER_WATER;
            FluidStack distilled = GTModHandler.getDistilledWater(maxNeed);
            FluidStack water = GTModHandler.getWater(maxNeed);
            int available = GTSRHatchFluidAccess.probeWorkingFluid(mInputHatches, mDualInputHatches, distilled);
            request = available > 0 ? distilled : water;
            if (available <= 0) {
                available = GTSRHatchFluidAccess.probeWorkingFluid(mInputHatches, mDualInputHatches, water);
            }
            if (available <= 0) {
                stopForMissingWater();
                return CheckRecipeResultRegistry.NO_RECIPE;
            }
            // 保留原有可得基数与太阳/热量倍率，只改变真实支付和失败恢复语义。
            request.amount = (int) (Math.min(available, maxNeed) * outputFactor
                * getCalcificationOutputFactor()
                * mSunRatio);
            if (request.amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
        }
        if (!waterPayment.pay(mInputHatches, mDualInputHatches, request, this::markDirty)) {
            stopForMissingWater();
            return waterPayment.isUncertain()
                ? SimpleCheckRecipeResult.ofFailurePersistOnShutdown("gtsr_working_fluid_uncertain")
                : CheckRecipeResultRegistry.NO_RECIPE;
        }

        int steamAmount = request.amount * STEAM_PER_WATER;
        FluidStack steam = isNickel() ? FluidRegistry.getFluidStack("ic2superheatedsteam", steamAmount)
            : Materials.Steam.getGas(steamAmount);
        if (steam == null || steam.amount <= 0) return CheckRecipeResultRegistry.NO_RECIPE;
        mCycleUsesDistilled = request.isFluidEqual(GTModHandler.getDistilledWater(1));
        mOutputFluids = new FluidStack[] { steam };
        mMaxProgresstime = 20;
        mEfficiency = getMaxEfficiency(null);
        mCurrentSteamOutput = steamAmount;
        mIsOperating = true;
        waterPayment.complete();
        markDirty();
        return CheckRecipeResultRegistry.SUCCESSFUL;
    }

    // 本机没有父 ProcessingLogic 消耗的配方输入，工作水全部由实付托管负责。
    // 不开启 GT 的虚拟输入窗口，也不让 endRecipeProcessing 在收据完成后再次结算/停机。
    @Override
    public void startRecipeProcessing() {}

    @Override
    public void endRecipeProcessing() {}

    /** 缺水断电：停机 + 一次性 gtsr.chat.no_water（mNoWaterNotified 防重复，恢复开机时清除） */
    private void stopForMissingWater() {
        mIsOperating = false;
        mCurrentSteamOutput = 0;
        if (!mNoWaterNotified) {
            mNoWaterNotified = true;
            GTSRMachineEvent.sendToOwner(getBaseMetaTileEntity().getOwnerUuid(), "gtsr.chat.no_water");
        }
        getBaseMetaTileEntity().disableWorking();
    }

    private void outputSteam() {
        boolean completedSteamCycle = false;
        if (super.mOutputFluids != null && super.mOutputFluids.length > 0) {
            FluidStack outputSteam = super.mOutputFluids[0];
            if (outputSteam != null && outputSteam.amount > 0) {
                completedSteamCycle = true;
                if (isNickel()) {
                    distributeSuperheatedSteamToOutputHatches(outputSteam.amount);
                } else {
                    distributeSteamToOutputHatches(outputSteam.amount);
                }
            }
        }
        if (completedSteamCycle) {
            long previous = mRunningTicks;
            mRunningTicks += 20;
            long interval = Math.max(1, getCalcificationFullTime() / 100);
            if (!mCycleUsesDistilled && (mOverpressure || mRunningTicks > getCalcificationDelayTicks())
                && mRunningTicks / interval > previous / interval) {
                mCalcification = Math.min(1.0d, mCalcification + (mOverpressure ? 0.2d : 0.01d));
            }
        }
        super.mOutputFluids = null;
        mMaxProgresstime = 0;
        markDirty();
        setCheckRecipeResult(checkProcessing());
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        final MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        tt.addMachineType(StatCollector.translateToLocal("gtsr.tooltip.solar_array.type"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc2"))
            .addInfo(EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc2_2"))
            .addInfo(EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.solar_array.booster_label"))
            .addInfo(
                EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.tooltip.solar_array.booster_content"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.solar_array.booster_content_2"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.solar_array.booster_content_3"))
            .addSeparator()
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.calcification"))
            .addInfo(
                EnumChatFormatting.AQUA + StatCollector.translateToLocal("gtsr.tooltip.solar_array.calcification_2"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.calcification_d"))
            .addInfo(
                EnumChatFormatting.AQUA
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.clear_calcification_hint"))
            .addSeparator()
            .addInfo(
                EnumChatFormatting.BLUE + "Tier 1 "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_bronze")
                    + EnumChatFormatting.GOLD
                    + " 120,000"
                    + EnumChatFormatting.GRAY
                    + " L/s "
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.base_output")
                    + EnumChatFormatting.GREEN
                    + " ("
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.max_boosted_output")
                    + ": 480,000 L/s)")
            .addInfo(
                EnumChatFormatting.BLUE + "Tier 2 "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_steel")
                    + EnumChatFormatting.GOLD
                    + " 180,000"
                    + EnumChatFormatting.GRAY
                    + " L/s "
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.base_output")
                    + EnumChatFormatting.GREEN
                    + " ("
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.max_boosted_output")
                    + ": 720,000 L/s)")
            .addInfo(
                EnumChatFormatting.BLUE + "Tier 3 "
                    + EnumChatFormatting.DARK_PURPLE
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_nickel")
                    + EnumChatFormatting.GOLD
                    + " 240,000"
                    + EnumChatFormatting.GRAY
                    + " L/s "
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.base_output")
                    + EnumChatFormatting.GREEN
                    + " ("
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.max_boosted_output")
                    + ": 960,000 L/s)"
                    + EnumChatFormatting.GREEN
                    + " ("
                    + StatCollector.translateToLocal("gtsr.tooltip.solar_array.superheated_steam")
                    + ")")
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.overpressure.enable"))
            .addInfo(StatCollector.translateToLocal("gtsr.tooltip.overpressure.effects"))
            .addInfo(GTSRUtils.getAddedByLine());
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.LARGE_SOLAR_OVERPRESSURE_ARRAY)) {
            tt.beginStructureBlock(27, 7, 30, false)
                .addCasingInfoMin(
                    StatCollector.translateToLocal("gtsr.tooltip.shared.mechanical_casing"),
                    MIN_MECHANICAL_CASINGS,
                    false)
                .addStructureInfo(
                    StatCollector.translateToLocal("gtsr.tooltip.structure.LargeSolarOverpressureArray.hatches"))
                .addController(StatCollector.translateToLocal("gtsr.tooltip.solar_array.ctrl"))
                .addInputHatch(StatCollector.translateToLocal("gtsr.tooltip.solar_array.input_hatch"), 1)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.solar_array.steam_output"),
                    StatCollector.translateToLocal("gtsr.tooltip.shared.any_casing"),
                    1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.solar_array.three_tier"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc3"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc4"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc5"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.solar_array.desc6"))
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.solar_array.casing"), 1306, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.pipe"), 281, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.gear_box"), 255, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.solar_array.metal"), 381, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.solar_array.glass"), 381, false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.shared.frame"), 113, false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.solar_array.water_block"),
                    130,
                    false)
                .addCasingInfoExactly(
                    StatCollector.translateToLocal("gtsr.tooltip.solar_array.particle_block"),
                    9,
                    false)
                .addCasingInfoExactly(StatCollector.translateToLocal("gtsr.tooltip.solar_array.air_block"), 18, false)
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addSubChannelUsage(GTSRStructureChannels.GLASS)
                .addSubChannelUsage(GTSRStructureChannels.MATERIAL)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance")
                .addSeparator();
        }
        return tt.toolTipFinisher();
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity aBaseMetaTileEntity, ForgeDirection side, ForgeDirection facing,
        int colorIndex, boolean active, boolean redstoneLevel) {
        if (side == facing) {
            ITexture frontOverlay = mIsHeating ? TextureFactory.of(OVERLAY_ON) : TextureFactory.of(OVERLAY_OFF);
            return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()), frontOverlay };
        }
        return new ITexture[] { Textures.BlockIcons.getCasingTextureForId(getCasingTextureID()) };
    }

    @Override
    protected @Nonnull MTEMultiBlockBaseGui<?> getGui() {
        return new MTELargeSolarOverpressureArrayGui(this);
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

    @Override
    public void onScrewdriverRightClick(ForgeDirection side, EntityPlayer aPlayer, float aX, float aY, float aZ,
        ItemStack aTool) {
        if (aPlayer.worldObj.isRemote) return;
        if (mOverpressure) {
            mOverpressure = false;
            getBaseMetaTileEntity().markDirty();
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.off");
        } else if (mHeat >= 1.0d) {
            mOverpressure = true;
            getBaseMetaTileEntity().markDirty();
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.on");
        } else {
            GTSRMachineEvent.sendToPlayer(aPlayer, "gtsr.chat.overpressure.need_heat");
        }
    }

    @Override
    public void onEnableWorking() {
        super.onEnableWorking();
        // 恢复开机（软锤/打开 GUI 点电源开关）时清除缺水提示标志，下次缺水重新提示
        mNoWaterNotified = false;
    }

    @Deprecated
    @Override
    protected void drawTexts(DynamicPositionedColumn screenElements, SlotWidget inventorySlot) {
        super.drawTexts(screenElements, inventorySlot);
        screenElements
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE + StatCollector.translateToLocal("gtsr.gui.solar_array.heat")
                        + EnumChatFormatting.GOLD
                        + numberFormat.format(mHeat * 100)
                        + "% "
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE
                        + StatCollector.translateToLocal("gtsr.gui.solar_array.calcification")
                        + EnumChatFormatting.RED
                        + numberFormat.format(mCalcification * 100)
                        + "% "
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE + StatCollector.translateToLocal("gtsr.gui.solar_array.steam_output")
                        + EnumChatFormatting.AQUA
                        + NumberFormatUtil.formatNumber(mCurrentSteamOutput)
                        + " L/s "
                        + EnumChatFormatting.WHITE
                        + (isNickel() ? StatCollector.translateToLocal("gtsr.gui.solar_array.superheated")
                            : StatCollector.translateToLocal("gtsr.gui.solar_array.steam"))
                        + EnumChatFormatting.RESET))
            .widget(
                new TextWidget().setStringSupplier(
                    () -> EnumChatFormatting.WHITE
                        + StatCollector.translateToLocal("gtsr.gui.solar_array.solar_booster")
                        + EnumChatFormatting.GREEN
                        + numberFormat.format(calculateSolarBooster() * 100)
                        + "% "
                        + EnumChatFormatting.RESET))
            .widget(new FakeSyncWidget.DoubleSyncer(() -> mHeat, val -> mHeat = val))
            .widget(new FakeSyncWidget.DoubleSyncer(() -> mCalcification, val -> mCalcification = val))
            .widget(new FakeSyncWidget.IntegerSyncer(() -> mCurrentSteamOutput, val -> mCurrentSteamOutput = val));
    }

    @Override
    public void addUIWidgets(ModularWindow.Builder builder, UIBuildContext buildContext) {
        super.addUIWidgets(builder, buildContext);

        builder.widget(new ButtonWidget().setOnClick((clickData, widget) -> {
            if (clickData.mouseButton == 0) {
                mCalcification = 0;
                mRunningTicks = 0;
            }
        })
            .setPlayClickSound(true)
            .setBackground(
                () -> new IDrawable[] { GTUITextures.BUTTON_STANDARD,
                    GTUITextures.OVERLAY_BUTTON_MACHINEMODE_WASHPLANT })
            .addTooltip(
                EnumChatFormatting.WHITE + StatCollector.translateToLocal("gtsr.gui.solar_array.clear_calcification")
                    + EnumChatFormatting.RESET)
            .setTooltipShowUpDelay(TOOLTIP_DELAY)
            .setPos(new Pos2d(174, 91))
            .setSize(16, 16));
    }

    private float calculateSolarBooster() {
        IGregTechTileEntity base = getBaseMetaTileEntity();
        if (base != null && base.isServerSide() && mSolarBoosterCacheInitialized && !base.hasInventoryBeenModified()) {
            return mCachedSolarBooster;
        }
        float booster = 1.0f;

        ItemStack stack = getControllerSlot();
        if (stack != null) {
            if (ItemList.Machine_HP_Solar.isStackEqual(stack, false, false)) {
                booster += 2.0f * Math.min(stack.stackSize, 64) / 64.0f;
            } else if (ItemList.Machine_Bronze_Boiler_Solar.isStackEqual(stack, false, false)) {
                booster += 1.0f * Math.min(stack.stackSize, 64) / 64.0f;
            }
        }

        float clamped = Math.min(booster, 3.0f);
        if (base != null && base.isServerSide()) {
            mCachedSolarBooster = clamped;
            mSolarBoosterCacheInitialized = true;
        }
        return clamped;
    }

    // v1.9.40 修复：蒸汽输出分配开放——蒸汽输出仓/耐压蒸汽输出仓优先，剩余量回退到全部流体输出仓
    // （含 ME 输出仓）。此前 instanceof 只认蒸汽输出仓类，普通/ME 输出仓放上结构成立但蒸汽静默丢失。
    private void distributeSteamToOutputHatches(int totalSteam) {
        FluidStack steam = Materials.Steam.getGas(totalSteam);
        fillSteamOutputHatches(steam, MTESteamOutputHatch.class);
        fillSteamOutputHatches(steam, MTEPressureSteamOutputHatch.class);
        fillRemainingOutputHatches(steam);
    }

    private void distributeSuperheatedSteamToOutputHatches(int totalSuperheatedSteam) {
        FluidStack superheatedSteam = FluidRegistry.getFluidStack("ic2superheatedsteam", totalSuperheatedSteam);
        if (superheatedSteam == null) return;
        // 耐压蒸汽输出仓优先（MTESteamOutputHatch.canStoreFluid 只收普通蒸汽，不收超热蒸汽）
        fillSteamOutputHatches(superheatedSteam, MTEPressureSteamOutputHatch.class);
        fillRemainingOutputHatches(superheatedSteam);
    }

    private void fillSteamOutputHatches(FluidStack fluid, Class<? extends MTEHatchOutput> hatchClass) {
        for (IMetaTileEntity hatch : mOutputHatches) {
            if (fluid.amount <= 0) break;
            if (hatchClass.isInstance(hatch)) {
                int filled = ((MTEHatchOutput) hatch).fill(ForgeDirection.UNKNOWN, fluid.copy(), true);
                fluid.amount -= filled;
            }
        }
    }

    private void fillRemainingOutputHatches(FluidStack fluid) {
        for (IMetaTileEntity hatch : mOutputHatches) {
            if (fluid.amount <= 0) break;
            int filled = ((MTEHatchOutput) hatch).fill(ForgeDirection.UNKNOWN, fluid.copy(), true);
            fluid.amount -= filled;
        }
    }

    private int getBaseSteamProduction() {
        switch (mSetTier) {
            case 3:
                return 240000;
            case 2:
                return 180000;
            case 1:
            default:
                return 120000;
        }
    }

    private double getHeatIncreaseSpeed() {
        switch (mSetTier) {
            case 1:
                return 0.0006d;
            case 2:
                return 0.00048d;
            case 3:
                return 0.0002d;
            default:
                return 0.0006d;
        }
    }

    private double getHeatDecreaseSpeed() {
        switch (mSetTier) {
            case 1:
                return 0.0001d;
            case 2:
                return 0.00008d;
            case 3:
                return 0.00004d;
            default:
                return 0.0001d;
        }
    }

    private long getCalcificationDelayTicks() {
        return CALCIFICATION_DELAY_TICKS;
    }

    private long getCalcificationFullTime() {
        switch (mSetTier) {
            case 1:
                return 12L * 3600 * 20;
            case 2:
                return 4L * 3600 * 20;
            case 3:
                return 2L * 3600 * 20;
            default:
                return 12L * 3600 * 20;
        }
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
                mCalcificationWarnTimer = Math.max(0L, mCalcificationWarnTimer - 20L);
            }
        } else {
            mCalcificationWarnTimer = 0L;
        }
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
            true,
            true);
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mSetTier", mSetTier);
        aNBT.setDouble("mHeat", mHeat);
        aNBT.setDouble("mCalcification", mCalcification);
        aNBT.setLong("mRunningTicks", mRunningTicks);
        aNBT.setLong("mCalcificationWarnTimer", mCalcificationWarnTimer);
        aNBT.setDouble("mSunRatio", mSunRatio);
        aNBT.setBoolean("mOverpressure", mOverpressure);
        aNBT.setBoolean("mNoWaterNotified", mNoWaterNotified);
        aNBT.setBoolean("gtsr.cycleUsesDistilled", mCycleUsesDistilled);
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
        mSunRatio = aNBT.getDouble("mSunRatio");
        mOverpressure = aNBT.getBoolean("mOverpressure");
        mNoWaterNotified = aNBT.getBoolean("mNoWaterNotified");
        mCycleUsesDistilled = !aNBT.hasKey("gtsr.cycleUsesDistilled") || aNBT.getBoolean("gtsr.cycleUsesDistilled");
        waterPayment.load(aNBT, "gtsr.waterPayment");
    }

    @Override
    public void onValueUpdate(byte aValue) {
        boolean oldHeating = mIsHeating;
        int oldTier = mSetTier;
        mIsHeating = (aValue & 0x01) != 0;
        // mSetTier 1~3 占 2 bit（bit1-2）；GT 事件通道会剥掉 bit7，故 mHeat 用 bit3-6 共 4 bit，
        // 编码 0~2.0（超压模式热量上限 200%），精度 2/15≈13.3%
        mSetTier = (aValue >> 1) & 0x03;
        mHeat = ((aValue >> 3) & 0x0F) / 15.0d * 2.0d;
        if (oldHeating != mIsHeating || oldTier != mSetTier) {
            getBaseMetaTileEntity().issueTextureUpdate();
        }
    }

    @Override
    public byte getUpdateData() {
        // 4 bit 编码 0~2.0（超压模式 mHeat 可达 2.0），位布局不变
        int heatQuantized = (int) Math.round(mHeat / 2.0d * 15.0);
        if (heatQuantized < 0) heatQuantized = 0;
        if (heatQuantized > 15) heatQuantized = 15;
        return (byte) ((heatQuantized << 3) | ((mSetTier <= 0 ? 0 : mSetTier) << 1) | (mIsHeating ? 0x01 : 0x00));
    }

    public int mCurrentSteamOutput = 0;

    @Override
    public String[] getInfoData() {
        ArrayList<String> info = new ArrayList<>();
        info.add(EnumChatFormatting.BLUE + StatCollector.translateToLocal("gtsr.tooltip.solar_array.type"));

        if (!mMachine) {
            info.add(EnumChatFormatting.RED + StatCollector.translateToLocal("gtsr.gui.building"));
            return info.toArray(new String[0]);
        }

        String tierText = isNickel() ? StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_overpressure")
            : isSteel() ? StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_steel")
                : StatCollector.translateToLocal("gtsr.tooltip.solar_array.tier_bronze");
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText);

        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.solar_array.heat")
                + EnumChatFormatting.RED
                + String.format("%.1f%%", mHeat * 100.0d));

        String statusKey;
        EnumChatFormatting statusColor;
        if (mIsOperating) {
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

        String steamOutputType = isNickel() ? StatCollector.translateToLocal("gtsr.gui.steam_type.superheated")
            : StatCollector.translateToLocal("gtsr.gui.steam_type.normal");
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.solar_array.steam_output")
                + " "
                + EnumChatFormatting.LIGHT_PURPLE
                + steamOutputType);

        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.solar_array.calcification")
                + EnumChatFormatting.RED
                + String.format("%.1f%%", mCalcification * 100.0d));

        float booster = calculateSolarBooster();
        info.add(
            EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.solar_array.solar_booster")
                + EnumChatFormatting.GOLD
                + String.format("x%.2f", booster));

        return info.toArray(new String[0]);
    }
}
