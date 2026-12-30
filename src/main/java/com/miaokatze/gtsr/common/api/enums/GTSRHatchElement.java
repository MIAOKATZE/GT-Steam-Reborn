// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.api.enums;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.util.StatCollector;

import com.google.common.collect.ImmutableList;
import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.interfaces.IHatchElement;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.IGTHatchAdder;
import gregtech.common.tileentities.machines.IDualInputHatch;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputME;
import gregtech.common.tileentities.machines.MTEHatchCraftingInputSlave;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusInput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBaseDebug;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/**
 * Custom HatchElement variants without GT5U's steam bus blacklist.
 * <p>
 * In GT5U 2.9.0+, {@code HatchElement.InputBus} and {@code HatchElement.OutputBus} added
 * {@code mteBlacklist()} that excludes {@code MTEHatchSteamBusInput} and
 * {@code MTEHatchSteamBusOutput} respectively. This prevents steam buses from being
 * recognized by steam multiblock machines that use {@code atLeast(InputBus)} or
 * {@code atLeast(OutputBus)}.
 * <p>
 * This enum provides blacklist-free alternatives. For {@code MTESteamMultiBlockBase} machines,
 * the adder dispatches to {@code addInputBusToMachineList}/{@code addOutputBusToMachineList}
 * (standard bus registration), NOT to the mixin-overridden {@code addToMachineList}.
 * <p>
 * 原因：GTSR 的 MTESteamMultiBaseMixin 改造了 addToMachineList，但该覆写只处理蒸汽专用仓类型
 * （冷却仓、蒸汽流体输入仓、蒸汽总线、MTEHatchInput），对标准 MTEHatchInputBus/MTEHatchOutputBus
 * 返回 false，导致结构检测失败。改用父类 MTEMultiBlockBase 的 addInputBusToMachineList/
 * addOutputBusToMachineList 可将标准总线正确注册到 mInputBusses/mOutputBusses。
 * 蒸汽总线通过 MTESteamMultiBlockBase 原生的 addSteamBusInput/addSteamBusOutput 或 GTSR Mixin
 * 的 addToMachineList 覆写单独处理。
 * <p>
 * For other {@code MTEMultiBlockBase} machines, the adder falls back to the standard
 * {@code addInputBusToMachineList}/{@code addOutputBusToMachineList} methods.
 * <p>
 * O2-B03①：GTSR machine 具体仓类（冷却仓两型/耐压蒸汽输入仓）不再由本枚举直接引用——
 * api 层零 machine import，类对象经 {@link #registerMachineHatchClasses} 由机器层 Init 期灌入
 * （晚绑定，语义与 GT5U mteClasses() 惰性取用兼容；注册须早于首个结构检测/NEI 查询，
 * MachineLoader.initMachines() 首行满足）。未注册即被取用时以 NPE 快速失败而非静默错检。
 */
public enum GTSRHatchElement implements IHatchElement<MTEMultiBlockBase> {

    SteamInputBus("GTSR.HatchElement.SteamInputBus", (t, te, idx) -> {
        // 对 MTESteamMultiBlockBase 也走 addInputBusToMachineList，而非 mixin 改造后的 addToMachineList。
        // mixin 的 addToMachineList 不处理标准 MTEHatchInputBus，会返回 false 导致结构检测失败。
        return t.addInputBusToMachineList(te, idx);
    }, () -> ImmutableList.of(MTEHatchInputBus.class, IDualInputHatch.class)) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t.mInputBusses.size() + t.mDualInputHatches.size();
        }

        @Override
        public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
            return ImmutableList.of(MTEHatchSteamBusInput.class);
        }
    },

    SteamOutputBus("GTSR.HatchElement.SteamOutputBus", (t, te, idx) -> {
        // 同上，对 MTESteamMultiBlockBase 走 addOutputBusToMachineList 注册到 mOutputBusses。
        return t.addOutputBusToMachineList(te, idx);
    }, () -> ImmutableList.of(MTEHatchOutputBus.class)) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t.mOutputBusses.size();
        }

        @Override
        public List<Class<? extends IMetaTileEntity>> mteBlacklist() {
            return ImmutableList.of(MTEHatchSteamBusOutput.class);
        }
    },

    SteamInputHatch("GTSR.HatchElement.SteamInputHatch", (t, te, idx) -> {
        if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
            return steamBase.addToMachineList(te, idx);
        }
        return t.addInputHatchToMachineList(te, idx);
    }, () -> ImmutableList.of(MTEHatchInput.class)) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t.mInputHatches.size() + PipelessSteamSupport.count(t);
        }
    },

    SteamOutputHatch("GTSR.HatchElement.SteamOutputHatch", (t, te, idx) -> {
        if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
            return steamBase.addToMachineList(te, idx);
        }
        return t.addOutputHatchToMachineList(te, idx);
    }, () -> ImmutableList.of(MTEHatchOutput.class)) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t.mOutputHatches.size();
        }
    },

    SteamCoolingHatch("GTSR.HatchElement.SteamCoolingHatch", (t, te, idx) -> {
        if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
            return steamBase.addToMachineList(te, idx);
        }
        return false;
    }, () -> ImmutableList
        .of(highPressureCoolingHatchClass(), pressureSteamCoolingHatchClass(), steamCoolingHatchClass())) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t instanceof ICoolingHatchHolder holder ? holder.gtsr$getCoolingHatches()
                .size()
                + holder.gtsr$getPressureHatches()
                    .size()
                : 0;
        }
    },

    PressureSteamCoolingHatch("GTSR.HatchElement.PressureSteamCoolingHatch", (t, te, idx) -> {
        if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
            return steamBase.addToMachineList(te, idx);
        }
        return false;
    }, () -> ImmutableList.of(highPressureCoolingHatchClass(), pressureSteamCoolingHatchClass())) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t instanceof ICoolingHatchHolder holder ? holder.gtsr$getPressureHatches()
                .size() : 0;
        }
    },

    HighPressureFluidCoolingHatch("GTSR.HatchElement.HighPressureFluidCoolingHatch",
        (t, te, idx) -> {
            return t instanceof MTESteamMultiBlockBase<?>steamBase && steamBase.addToMachineList(te, idx);
        }, () -> ImmutableList.of(highPressureCoolingHatchClass())) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t instanceof ICoolingHatchHolder holder ? holder.gtsr$getPressureHatches()
                .stream()
                .filter(highPressureCoolingHatchClass()::isInstance)
                .count() : 0;
        }
    },

    PressureSteamInputHatch("GTSR.HatchElement.PressureSteamInputHatch", (t, te, idx) -> {
        if (te.getMetaTileEntity() instanceof IDualInputHatch dual) {
            return GTSRHatchFluidAccess.isWorkingFluidDualInput(dual) && t.addInputBusToMachineList(te, idx);
        }
        if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
            return steamBase.addToMachineList(te, idx);
        }
        return false;
    }, () -> ImmutableList.of(
        highPressureSteamInputHatchClass(),
        pressureSteamInputHatchClass(),
        MTEHatchCustomFluidBaseDebug.class,
        MTEHatchInput.class,
        MTEHatchCraftingInputME.class,
        MTEHatchCraftingInputSlave.class)) {

        @Override
        public boolean matchesHatch(IMetaTileEntity mte) {
            if (mte instanceof IDualInputHatch dual) return GTSRHatchFluidAccess.isWorkingFluidDualInput(dual);
            return PipelessSteamSupport.matches(mte, mteClasses());
        }

        @Override
        public long count(MTEMultiBlockBase t) {
            long count = t.mInputHatches.size() + t.mDualInputHatches.stream()
                .filter(GTSRHatchFluidAccess::isWorkingFluidDualInput)
                .count();
            if (t instanceof MTESteamMultiBlockBase<?>steamBase) {
                count += steamBase.mSteamInputFluids.stream()
                    .filter(
                        hatch -> pressureSteamInputHatchClass().isInstance(hatch)
                            || hatch instanceof MTEHatchCustomFluidBaseDebug)
                    .count();
            }
            return count + PipelessSteamSupport.count(t);
        }
    },

    HighPressureSteamInputHatch("GTSR.HatchElement.HighPressureSteamInputHatch",
        (t, te, idx) -> {
            return t instanceof MTESteamMultiBlockBase<?>steamBase && steamBase.addToMachineList(te, idx);
        }, () -> ImmutableList.of(highPressureSteamInputHatchClass())) {

        @Override
        public long count(MTEMultiBlockBase t) {
            return t instanceof MTESteamMultiBlockBase<?>steamBase ? steamBase.mSteamInputFluids.stream()
                .filter(highPressureSteamInputHatchClass()::isInstance)
                .count() : 0;
        }
    };

    // O2-B03①：machine 具体仓类静态注册表（Init 期灌入，晚绑定取用）
    private static Class<? extends IMetaTileEntity> STEAM_COOLING_HATCH_CLASS;
    private static Class<? extends IMetaTileEntity> PRESSURE_STEAM_COOLING_HATCH_CLASS;
    private static Class<? extends IMetaTileEntity> PRESSURE_STEAM_INPUT_HATCH_CLASS;
    private static Class<? extends IMetaTileEntity> HIGH_PRESSURE_COOLING_HATCH_CLASS;
    private static Class<? extends IMetaTileEntity> HIGH_PRESSURE_STEAM_INPUT_HATCH_CLASS;

    /**
     * 机器层 Init 期灌入具体仓类（MachineLoader.initMachines() 首行调用；
     * 须早于首个结构检测与 NEI 仓类查询）。
     */
    public static void registerMachineHatchClasses(Class<? extends IMetaTileEntity> steamCoolingHatchClass,
        Class<? extends IMetaTileEntity> pressureSteamCoolingHatchClass,
        Class<? extends IMetaTileEntity> pressureSteamInputHatchClass,
        Class<? extends IMetaTileEntity> highPressureCoolingHatchClass,
        Class<? extends IMetaTileEntity> highPressureSteamInputHatchClass) {
        GTSRHatchElement.STEAM_COOLING_HATCH_CLASS = steamCoolingHatchClass;
        GTSRHatchElement.PRESSURE_STEAM_COOLING_HATCH_CLASS = pressureSteamCoolingHatchClass;
        GTSRHatchElement.PRESSURE_STEAM_INPUT_HATCH_CLASS = pressureSteamInputHatchClass;
        GTSRHatchElement.HIGH_PRESSURE_COOLING_HATCH_CLASS = highPressureCoolingHatchClass;
        GTSRHatchElement.HIGH_PRESSURE_STEAM_INPUT_HATCH_CLASS = highPressureSteamInputHatchClass;
    }

    // 枚举常量初始化器不得直接读后置声明静态字段（JLS 前向引用限制），经静态取值方法中转
    private static Class<? extends IMetaTileEntity> steamCoolingHatchClass() {
        return STEAM_COOLING_HATCH_CLASS;
    }

    private static Class<? extends IMetaTileEntity> pressureSteamCoolingHatchClass() {
        return PRESSURE_STEAM_COOLING_HATCH_CLASS;
    }

    private static Class<? extends IMetaTileEntity> pressureSteamInputHatchClass() {
        return PRESSURE_STEAM_INPUT_HATCH_CLASS;
    }

    private static Class<? extends IMetaTileEntity> highPressureCoolingHatchClass() {
        return HIGH_PRESSURE_COOLING_HATCH_CLASS;
    }

    private static Class<? extends IMetaTileEntity> highPressureSteamInputHatchClass() {
        return HIGH_PRESSURE_STEAM_INPUT_HATCH_CLASS;
    }

    private final String translationKey;
    private final Supplier<List<Class<? extends IMetaTileEntity>>> mteClassesSupplier;
    private final IGTHatchAdder<MTEMultiBlockBase> adder;

    GTSRHatchElement(String translationKey, IGTHatchAdder<MTEMultiBlockBase> adder,
        Supplier<List<Class<? extends IMetaTileEntity>>> mteClassesSupplier) {
        this.translationKey = translationKey;
        this.mteClassesSupplier = mteClassesSupplier;
        this.adder = adder;
    }

    @Override
    public boolean matchesHatch(IMetaTileEntity tile) {
        return PipelessSteamSupport.matches(tile, mteClasses());
    }

    @Override
    public List<? extends Class<? extends IMetaTileEntity>> mteClasses() {
        return PipelessSteamSupport
            .candidates(mteClassesSupplier.get(), this == SteamInputHatch || this == PressureSteamInputHatch);
    }

    @Override
    public IGTHatchAdder<? super MTEMultiBlockBase> adder() {
        return adder;
    }

    @Override
    public String getDisplayName() {
        // [GT-compat] beta 兼容层（beta1/beta2/beta3）：GTUtility.translate 于 beta-3 移除，改用 vanilla StatCollector（三版本通用）
        return StatCollector.translateToLocal(translationKey);
    }

    @Override
    public String getDescriptionLangKey() {
        return translationKey;
    }
}
