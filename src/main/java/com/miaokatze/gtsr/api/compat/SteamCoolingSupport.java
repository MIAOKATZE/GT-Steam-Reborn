// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.api.compat;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;

import gregtech.api.metatileentity.implementations.MTEHatch;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

/**
 * 蒸汽冷却支持公共逻辑工具类。
 * <p>
 * 抽取自 {@link com.miaokatze.gtsr.mixin.MTESteamMultiBaseMixin}，供 GTSR 父类 mixin 与
 * GTNL 专用 mixin 共享，避免代码重复。所有方法均为静态，工具类风格，不可实例化。
 * <p>
 * 通过 {@link ICoolingHatchHolder} 接口访问冷却舱室列表与累积蒸汽状态，
 * 使 GTNL 子类 mixin 能间接访问父类 mixin 注入的 @Unique private 字段。
 */
public final class SteamCoolingSupport {

    /** 普通蒸汽转冷却水的比例：160L 蒸汽 = 1L 水 */
    private static final int STEAM_PER_WATER = 160;

    /** 私有构造器，工具类不可实例化 */
    private SteamCoolingSupport() {
        throw new UnsupportedOperationException("工具类不可实例化");
    }

    public static void recordFuelPayment(ICoolingHatchHolder holder, SteamFuelAccount account, SteamFuel fuel,
        int actualAmount, int divisor) {
        SteamFuel previous = account.fuel();
        if (!account.credit(fuel, actualAmount, divisor)) return;
        if (previous == null) {
            account.importLegacyCooling(holder.gtsr$getAccumulatedSteam(), holder.gtsr$getPendingSuperheatedSteam());
        }
        holder.gtsr$setAccumulatedSteam(0);
        holder.gtsr$setPendingSuperheatedSteam(0);
    }

    public static boolean hasFuelCoolingReceiver(ICoolingHatchHolder holder, SteamFuel fuel) {
        if (fuel.condenses() && holder.gtsr$getCoolingHatches()
            .stream()
            .anyMatch(h -> h != null && h.isValid())) {
            return true;
        }
        return holder.gtsr$getPressureHatches()
            .stream()
            .anyMatch(
                h -> h != null && h.isValid()
                    && (fuel == SteamFuel.SUPERHEATED || h instanceof MTEHighPressureFluidCoolingHatch));
    }

    /**
     * Unified fuel-switch cooling guard: always attempts a single flush when {@code pendingCoolant > 0},
     * regardless of whether {@code nextFuel == account.fuel()}. Only permits proceeding with non-zero
     * {@code pendingCoolant} when the structure is formed AND confirmed to have zero bound compatible
     * cooling hatches (no invalid/unloaded compatible entries, not mid-rescan). Incompatible hatches
     * that cannot receive {@code account.fuel()}'s coolant do not deadlock fuel switching. Otherwise
     * preserves {@code pendingCoolant} and returns {@code false}.
     */
    public static boolean prepareFuelSwitch(ICoolingHatchHolder holder, SteamFuelAccount account, SteamFuel nextFuel,
        boolean structureFormed) {
        if (account == null || account.pendingCoolant() <= 0 || account.fuel() == null) return true;
        if (holder == null) return false;
        flushFuelCooling(holder, account);
        if (account.pendingCoolant() <= 0) return true;
        if (!structureFormed) return false;
        java.util.List<? extends ICoolingHatch> coolingHatches = holder.gtsr$getCoolingHatches();
        java.util.List<? extends IPressureSteamCoolingHatch> pressureHatches = holder.gtsr$getPressureHatches();
        if (coolingHatches == null || pressureHatches == null) return false;
        SteamFuel fuel = account.fuel();
        if (fuel.condenses() && !coolingHatches.isEmpty()) {
            return false;
        }
        for (IPressureSteamCoolingHatch hatch : pressureHatches) {
            if (hatch == null || fuel == SteamFuel.SUPERHEATED || hatch instanceof MTEHighPressureFluidCoolingHatch) {
                return false;
            }
        }
        return true;
    }

    /** Flushes a single typed cooling balance; detached ports leave existing obligations in place. */
    public static boolean flushFuelCooling(ICoolingHatchHolder holder, SteamFuelAccount account) {
        if (account.pendingCoolant() == 0 || account.fuel() == null) return true;
        SteamFuel fuel = account.fuel();
        boolean hasReceiver = false;
        if (fuel.condenses()) {
            for (ICoolingHatch hatch : holder.gtsr$getCoolingHatches()) {
                if (hatch == null || !hatch.isValid()) continue;
                hasReceiver = true;
                account
                    .takeCoolant(hatch.pushCoolingWater((int) Math.min(Integer.MAX_VALUE, account.pendingCoolant())));
                if (account.pendingCoolant() == 0) return true;
            }
        }
        Fluid coolant = null;
        boolean coolantResolved = false;
        for (IPressureSteamCoolingHatch hatch : holder.gtsr$getPressureHatches()) {
            if (hatch == null || !hatch.isValid()) continue;
            int offered = (int) Math.min(Integer.MAX_VALUE, account.pendingCoolant());
            if (hatch instanceof MTEHighPressureFluidCoolingHatch high) {
                if (!coolantResolved) {
                    coolant = fuel.coolant();
                    coolantResolved = true;
                }
                if (coolant != null) {
                    hasReceiver = true;
                    account.takeCoolant(high.acceptCoolingFluid(new FluidStack(coolant, offered), true));
                }
            } else if (fuel == SteamFuel.SUPERHEATED) {
                hasReceiver = true;
                account.takeCoolant(hatch.pushCoolingSteam(offered));
            }
            if (account.pendingCoolant() == 0) return true;
        }
        return !hasReceiver || account.pendingCoolant() == 0;
    }

    /**
     * 推送冷却产物到冷却舱室。
     * <p>
     * 过热蒸汽 → 遍历压力冷却舱室调用 {@code pushCoolingSteam}；
     * 普通蒸汽 → 累积到 holder，每 160L 转 1L 水推送至普通冷却舱室。
     *
     * @param holder        冷却舱室持有者
     * @param steamConsumed 本次消耗的蒸汽量
     * @param isSuperheated 是否为过热蒸汽
     */
    public static void pushCoolingProducts(ICoolingHatchHolder holder, int steamConsumed, boolean isSuperheated) {
        if (isSuperheated) {
            // v1.10.61：过热蒸汽 → 先推送 pending 累积量再推本次新量（合并总量后逐仓顺序填充，
            // pushCoolingSteam 返回实际放入量，未放入部分退回 pending；不再每仓全额，消除 N 倍放大）
            long remaining = holder.gtsr$getPendingSuperheatedSteam() + steamConsumed;
            for (IPressureSteamCoolingHatch hatch : holder.gtsr$getPressureHatches()) {
                if (remaining <= 0) break;
                if (hatch != null && hatch.isValid()) {
                    remaining -= hatch.pushCoolingSteam((int) Math.min(remaining, Integer.MAX_VALUE));
                }
            }
            holder.gtsr$setPendingSuperheatedSteam(remaining);
        } else {
            // 普通蒸汽 → 累积，每 160L 转 1L 水跨仓顺序推送至普通冷却舱室
            holder.gtsr$setAccumulatedSteam(holder.gtsr$getAccumulatedSteam() + steamConsumed);
            long acc = holder.gtsr$getAccumulatedSteam();
            long waterAmount = acc / STEAM_PER_WATER;
            if (waterAmount > 0) {
                // v1.10.61：跨仓顺序填充（逐仓 pushCoolingWater 累减 remaining），
                // 未放入部分按 remaining × STEAM_PER_WATER 退回累积器（保持余数语义）
                long remaining = waterAmount;
                for (ICoolingHatch hatch : holder.gtsr$getCoolingHatches()) {
                    if (remaining <= 0) break;
                    if (hatch != null && hatch.isValid()) {
                        remaining -= hatch.pushCoolingWater((int) Math.min(remaining, Integer.MAX_VALUE));
                    }
                }
                holder.gtsr$setAccumulatedSteam(remaining * STEAM_PER_WATER + acc % STEAM_PER_WATER);
            }
        }
    }

    /**
     * 更新冷却仓底材纹理（v1.9.41 新增）。
     * <p>
     * 蒸汽机器的 {@code updateHatchTexture()} 必须调用本方法，否则冷却仓底材停留在
     * 结构 adder 初始化的最低 tier 材质，分级机器升级后显示错误。
     *
     * @param holder    冷却舱室持有者
     * @param textureID 当前机器 tier 对应的外壳贴图索引
     */
    public static void updateHatchTextures(ICoolingHatchHolder holder, int textureID) {
        for (ICoolingHatch hatch : holder.gtsr$getCoolingHatches()) {
            if (hatch != null && hatch.isValid()) {
                hatch.updateTexture(textureID);
            }
        }
        for (IPressureSteamCoolingHatch hatch : holder.gtsr$getPressureHatches()) {
            if (hatch != null && hatch.isValid()) {
                hatch.updateTexture(textureID);
            }
        }
    }

    /**
     * 检测蒸汽输入舱室中是否含有过热蒸汽。
     * <p>
     * 遍历 {@code mSteamInputFluids}（public 字段），检查是否存在
     * {@code ic2superheatedsteam} 且 amount > 0。
     *
     * @param self 蒸汽多方块机器实例
     * @return 含有过热蒸汽返回 true，否则 false
     */
    public static boolean hasSuperheatedSteam(MTESteamMultiBlockBase self) {
        // GT5U jar 中 mSteamInputFluids 未保留泛型签名（原始类型 ArrayList），需显式 instanceof + 强转
        for (Object hatchObj : self.mSteamInputFluids) {
            if (!(hatchObj instanceof MTEHatchCustomFluidBase)) continue;
            MTEHatchCustomFluidBase hatch = (MTEHatchCustomFluidBase) hatchObj;
            FluidStack fluid = hatch.getFluid();
            if (fluid != null && fluid.getFluid() != null
                && "ic2superheatedsteam".equals(
                    fluid.getFluid()
                        .getName())
                && fluid.amount > 0) {
                return true;
            }
        }
        // v1.10.4：ME 输入仓/普通输入仓（mInputHatches）超热蒸汽检测（3 参 drain 模拟，兼容 ME 输入仓）
        // v1.10.6：统一走 GTSRHatchFluidAccess（按需量探测）
        FluidStack superheated = FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
        if (superheated == null) return false;
        for (MTEHatch hatch : self.mInputHatches) {
            if (hatch == null) continue;
            FluidStack result = GTSRHatchFluidAccess.probeFluidAmount(hatch, superheated.getFluid(), 1);
            if (result != null && result.amount > 0) {
                return true;
            }
        }
        if (GTSRHatchFluidAccess.probeFluidAmountFromDuals(self.mDualInputHatches, superheated) > 0) return true;
        if (self instanceof IAdditionalSteamSourceHolder holder) {
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
                FluidStack probe = hatch.drain(1, false);
                if (probe != null && probe.isFluidEqual(superheated) && probe.amount > 0) return true;
            }
        }
        return false;
    }

    /**
     * 清空冷却舱室列表与累积蒸汽状态。
     * <p>
     * 在 {@code clearHatches} 注入中调用，确保机器结构重建时清理冷却舱室引用。
     *
     * @param holder 冷却舱室持有者
     */
    public static void clearHatches(ICoolingHatchHolder holder) {
        holder.gtsr$getCoolingHatches()
            .clear();
        holder.gtsr$getPressureHatches()
            .clear();
        // v1.10.61：重载不清零累积器——删除 accumulatedSteam 清零，避免结构重建时蒸汽累积丢失
    }

    /**
     * 保存累积蒸汽状态到 NBT。
     *
     * @param holder 冷却舱室持有者
     * @param aNBT   NBT 标签
     */
    public static void saveNBT(ICoolingHatchHolder holder, NBTTagCompound aNBT) {
        aNBT.setLong("gtsr.accumulatedSteam", holder.gtsr$getAccumulatedSteam());
        aNBT.setLong("gtsr.pendingSuperheatedSteam", holder.gtsr$getPendingSuperheatedSteam());
    }

    /**
     * 从 NBT 加载累积蒸汽状态。
     *
     * @param holder 冷却舱室持有者
     * @param aNBT   NBT 标签
     */
    public static void loadNBT(ICoolingHatchHolder holder, NBTTagCompound aNBT) {
        holder.gtsr$setAccumulatedSteam(aNBT.getLong("gtsr.accumulatedSteam"));
        holder.gtsr$setPendingSuperheatedSteam(aNBT.getLong("gtsr.pendingSuperheatedSteam"));
    }
}
