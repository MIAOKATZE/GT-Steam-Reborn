// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.api.enums;

import net.minecraft.block.Block;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtsr.register.CreativeTabManager;
import com.miaokatze.gtsr.register.IItemContainer;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/**
 * 模组物品统一索引枚举
 * 实现了 IItemContainer 接口，用于在代码中安全、统一地引用模组内的物品和方块。
 * 这种设计模式可以避免因游戏加载顺序导致的空指针问题，并提供便捷的物品堆栈操作方法。
 */
public enum GTSRItemList implements IItemContainer {

    // 基础单方块机器
    SteamCacheNode,
    ReinforcedSteamCacheNode,
    SteamHubOutputHatch,
    SteamHubInputHatch,
    HubStorageUnit,
    ReinforcedHubStorageUnit,
    AluminiumHubStorageUnit,
    StainlessSteelHubStorageUnit,
    TitaniumHubStorageUnit,

    // 多方块机器
    SteamHubArray,
    SteamFluidDrill,
    CrustSteamBorer,
    CrustMatterAggregator,
    PressureSteamHatch,
    HighPressureSteamHatch,
    VeinSteamPyrolyzer,
    VeinPyrolyzerChipT1,
    VeinPyrolyzerChipT2,
    VeinPyrolyzerChipT3,
    LargeSteamFurnace,
    SteamOutputHatch,
    SteamInputHatchGeneric,
    PressureSteamOutputHatch,
    LargeSolarOverpressureArray,
    LargeGeothermalSteamBoiler,
    GeothermalOverheatChip,
    SteamCoolingHatch,
    PressureSteamCoolingHatch,
    HighPressureFluidCoolingHatch,
    SteamSingularityEntangler,
    CriticalSingularityCompressor,
    CriticalLoom,
    CriticalSolar,
    CriticalTurbine,
    CriticalProcessing,
    CriticalEntangler,
    CriticalSun,
    CriticalDimension,
    CriticalBattery,
    CriticalAssembly,
    CriticalAccelerator,
    IrradiatedMoonDust,
    IrradiatedStoneDust,

    DenseStateManipulator,
    WaterHubArray,
    WaterHubOutputHatch,
    WaterHubInputHatch,
    WaterCacheNode,
    ReinforcedWaterCacheNode,
    OverpressureWaterCacheNode,
    SingularitySteamCompartment,
    SingularitySteamOutputCompartment,
    SingularityFluidInputCompartment,
    SingularityFluidOutputCompartment,
    SteamEntangledSingularity,
    CriticalSteamEntangledSingularity,
    HubSingularityChip,
    SingularityDrillingHub,
    SingularityMinerNode,
    SingularityDrillingNode,
    LargeCokeOven,
    SiemensMartinFurnace,
    SteamOutputHatchGeneric,
    MegaSteamTurbineArray,
    HeavySteamTurbine,
    KineticProcessingArray,
    AmmoniaPlant,
    AmmoniaCatalystNickel,
    AmmoniaCatalystPlatinum,
    AmmoniaCatalystUranium,
    AmmoniaCatalystOsmium,
    AmmoniaCatalystFeCo,
    AmmoniaCatalystRuthenium,
    AmmoniaCatalystQuantum,
    AirCompressor,
    AtmosphericCentrifuge,
    RareGasSeparationChip,
    GearSteamCompressor,
    ReinforcedBrickBlastFurnace,
    ReinforcedHubSingularityChip,
    SteamTurbineCycleOverlimitChip,
    OverpressureSteamCacheNode,
    OverpressureTurbineInputHatch,
    OverpressureHubStorageUnit,
    MegaAirInputHatch,
    DistilledWaterHatch,
    RedstoneHatch,
    CriticalInputHatchME,
    CriticalInputBusME,
    CriticalOutputHatchME,
    CriticalOutputBusME,
    HubTerminal,

    // 集群段（蒸汽动力矿物处理物流工程集群：总控/工作/增幅/物流）
    OreIntegrationCenter,
    ClusterController,
    ClusterUnitCrusher,
    ClusterUnitOreWasher,
    ClusterUnitCentrifuge,
    ClusterUnitThermalCentrifuge,
    ClusterUnitSifter,
    ClusterUnitMagneticSeparator,
    ClusterUnitFurnace,
    ClusterBoosterParallel,
    ClusterBoosterSpeed,
    ClusterBoosterPrimary,
    ClusterBoosterSecondary,
    ClusterBoosterSteamSaver,
    ClusterUnitLogistics,

    // 热化学致密蒸汽发生系统（TCDS）：控制器 + 致密蒸汽芯片
    TcdsController,
    TcdsBoostChip,

    // 调试工具（管理员物品，无配方无 NEI 途径）
    SingularityTuningWand,

    // v1.20.40 P19-U1：深渊执念桶（注册在 ItemLoader.initAbyssalBucket，CommonProxy.init 段
    // ——桶 isFull 依赖 BlockAbyssalFluid，后者须待 GT 材料流体注册后构造，故早于 init 不可行）
    AbyssalObsessionBucket,

    SpacetimeCalibration,
    SpacetimeAnchorBeacon,

    PortableLM12,
    PortableT20,
    PortableQLZ04,
    Ammo762Pack,
    Ammo20Pack,
    Ammo35Pack,
    PortableSingularity,
    MimicAmmo762Pack,
    MimicAmmo20Pack,
    MimicAmmo35Pack,

    ;

    // [GT-compat] beta 兼容层（beta1/beta2/beta3）：GTLog.err/GTMod.GT_FML_LOGGER 于 beta-3 移除，改用环境 log4j2（三版本通用）
    private static final Logger LOG = LogManager.getLogger("gtsr");

    // 存储对应的物品堆栈实例
    private ItemStack mStack;
    // 标记该条目是否已经被初始化赋值
    private boolean mHasNotBeenSet = true;
    // 警告标志，防止重复输出警告
    private boolean mWarned = false;

    /**
     * 通过 Item 对象设置当前枚举对应的物品
     * <p>
     * 该方法会创建一个数量为 1、元数据为 0 的标准物品堆栈，并标记该枚举项已初始化。
     *
     * @param aItem 要绑定的 Minecraft Item 对象
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(Item aItem) {
        mHasNotBeenSet = false;
        if (aItem == null) return this;
        ItemStack aStack = new ItemStack(aItem, 1, 0);
        mStack = gregtech.api.util.GTUtility.copyAmount(1, aStack);
        return this;
    }

    /**
     * 通过 ItemStack 对象设置当前枚举对应的物品
     * <p>
     * 直接引用给定的物品堆栈，通常用于需要保留特定 NBT 或元数据的场景。
     *
     * @param aStack 要绑定的物品堆栈
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(ItemStack aStack) {
        mHasNotBeenSet = false;
        mStack = gregtech.api.util.GTUtility.copyAmount(1, aStack);
        return this;
    }

    /**
     * 通过元机器实体 (MTE) 设置当前枚举对应的物品
     * <p>
     * 这是 GregTech 机器注册时最常用的方式。它会调用 MTE 的 `getStackForm` 方法获取带有正确显示名称和 Lore 的物品堆栈。
     *
     * @param aMetaTileEntity 要绑定的机器实体实例
     * @return 当前枚举实例，支持链式调用
     */
    @Override
    public IItemContainer set(IMetaTileEntity aMetaTileEntity) {
        mHasNotBeenSet = false;
        if (aMetaTileEntity != null) {
            mStack = aMetaTileEntity.getStackForm(1);
        }
        return this;
    }

    /**
     * 获取底层的 Item 对象
     * 
     * @throws IllegalAccessError 如果该枚举项尚未被初始化
     */
    @Override
    public Item getItem() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack)) return null;
        return mStack.getItem();
    }

    /**
     * 获取底层的 Block 对象
     */
    @Override
    public Block getBlock() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        return gregtech.api.util.GTUtility.getBlockFromItem(getItem());
    }

    /**
     * 获取物品的元数据 (Damage Value)
     */
    @Override
    public int getMeta() {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        return mStack.getItemDamage();
    }

    /**
     * 检查该枚举项是否已经完成初始化
     */
    @Override
    public final boolean hasBeenSet() {
        return !mHasNotBeenSet;
    }

    @Override
    public IItemContainer setAndRegister(Item item, String registerName, boolean shouldRegister) {
        if (!shouldRegister || item == null) return this;
        // 注册物品
        if (registerName == null) {
            registerName = item.getUnlocalizedName()
                .replace("item.", "");
        }
        GameRegistry.registerItem(item, registerName);
        // 设置物品索引
        set(item);
        // 添加到创造模式标签页
        CreativeTabManager.addItemToTab(get(1));
        return this;
    }

    @Override
    public void sanityCheck() {
        if (mHasNotBeenSet && !mWarned) {
            // [GT-compat] beta 兼容层（beta1/beta2/beta3）：GTLog.err/GTMod.GT_FML_LOGGER 于 beta-3 移除，改用环境 log4j2（三版本通用）
            LOG.error("Warning: Item '" + name() + "' has not been set!");
            mWarned = true;
        }
    }

    /**
     * 判断给定的物品堆栈是否与此枚举项代表的物品相等
     */
    @Override
    public boolean isStackEqual(Object aStack) {
        return isStackEqual(aStack, false, false);
    }

    /**
     * 判断给定的物品堆栈是否与此枚举项代表的物品相等（支持通配符和忽略 NBT）
     */
    @Override
    public boolean isStackEqual(Object aStack, boolean aWildcard, boolean aIgnoreNBT) {
        if (gregtech.api.util.GTUtility.isStackInvalid(aStack)) return false;
        return gregtech.api.util.GTUtility
            .areUnificationsEqual((ItemStack) aStack, aWildcard ? getWildcard(1) : get(1), aIgnoreNBT);
    }

    /**
     * 获取指定数量的物品堆栈
     */
    @Override
    public ItemStack get(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack));
    }

    /**
     * 获取指定数量的物品堆栈 (int 重载)
     */
    @Override
    public ItemStack get(int aAmount) {
        return get((long) aAmount);
    }

    /**
     * 获取通配符元数据的物品堆栈（常用于配方输入，匹配任意耐久度）
     */
    public ItemStack getWildcard(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            gregtech.api.enums.GTValues.W,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取耐久度为满的物品堆栈
     */
    public ItemStack getUndamaged(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            0,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取耐久度即将耗尽的物品堆栈
     */
    public ItemStack getAlmostBroken(long aAmount, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            mStack.getMaxDamage() - 1,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 获取带有自定义显示名称的物品堆栈
     */
    public ItemStack getWithName(long aAmount, String aDisplayName, Object... aReplacements) {
        ItemStack rStack = get(1, aReplacements);
        if (gregtech.api.util.GTUtility.isStackInvalid(rStack)) return null;
        rStack.setStackDisplayName(aDisplayName);
        return gregtech.api.util.GTUtility.copyAmount(aAmount, rStack);
    }

    /**
     * 旧接口占位，未实现充能，始终返回 null；保留签名供旧调用方链接。
     * 
     * @deprecated 不提供充能能力，请勿用于新代码。
     */
    @Deprecated
    public ItemStack getWithCharge(long aAmount, int aEnergy, Object... aReplacements) {
        ItemStack rStack = get(1, aReplacements);
        return null;
    }

    /**
     * 获取指定元数据值的物品堆栈
     */
    public ItemStack getWithDamage(long aAmount, long aMetaValue, Object... aReplacements) {
        if (mHasNotBeenSet)
            throw new IllegalAccessError("The Enum '" + name() + "' has not been set to an Item at this time!");
        if (gregtech.api.util.GTUtility.isStackInvalid(mStack))
            return gregtech.api.util.GTUtility.copyAmount(aAmount, aReplacements);
        return gregtech.api.util.GTUtility.copyMetaData(
            (int) aMetaValue,
            gregtech.api.util.GTUtility.copyAmount(aAmount, gregtech.api.util.GTUtility.updateItemStack(mStack)));
    }

    /**
     * 旧接口占位，不执行矿物词典注册。
     * 
     * @deprecated 不提供登记能力，请使用显式的 OreDictionary/GT 注册入口。
     */
    @Deprecated
    @Override
    public IItemContainer registerOre(Object... aOreNames) {
        return this;
    }

    /**
     * 旧接口占位，不执行通配符矿物词典注册。
     * 
     * @deprecated 不提供登记能力，请使用显式的 OreDictionary/GT 注册入口。
     */
    @Deprecated
    public IItemContainer registerWildcardAsOre(Object... aOreNames) {
        return this;
    }
}
