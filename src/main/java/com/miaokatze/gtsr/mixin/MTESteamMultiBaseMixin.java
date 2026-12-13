// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.api.compat.GTSRHatchFluidAccess;
import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;
import com.miaokatze.gtsr.api.compat.ICoolingHatchHolder;
import com.miaokatze.gtsr.api.compat.ISelfManagedSteamMachine;
import com.miaokatze.gtsr.api.compat.SteamCoolingSupport;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.api.progress.IGTSRProgressProvider;
import com.miaokatze.gtsr.common.machine.base.MTEHighPressureFluidCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTEPressureSteamCoolingHatch;
import com.miaokatze.gtsr.common.machine.base.MTESteamCoolingHatch;
import com.miaokatze.gtsr.common.steam.SteamFuel;
import com.miaokatze.gtsr.common.steam.SteamFuelAccount;
import com.miaokatze.gtsr.common.steam.SteamFuelHost;
import com.miaokatze.gtsr.common.steam.SteamWorkTrancheHelper;

import gregtech.api.enums.Materials;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEExtendedPowerMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;
import gregtech.api.metatileentity.implementations.MTEHatchInput;
import gregtech.api.metatileentity.implementations.MTEHatchOutput;
import gregtech.api.metatileentity.implementations.MTEHatchOutputBus;
import gregtech.api.metatileentity.implementations.MTEHatchVoidBus;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.api.util.GTUtility;
import gregtech.api.util.VoidProtectionHelper;
import gregtech.api.util.shutdown.ShutDownReasonRegistry;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusInput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.MTEHatchSteamBusOutput;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTEHatchCustomFluidBase;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

@Mixin(value = MTESteamMultiBlockBase.class, remap = false)
public abstract class MTESteamMultiBaseMixin extends MTEExtendedPowerMultiBlockBase<MTESteamMultiBaseMixin>
    implements ICoolingHatchHolder, IGTSRProgressProvider {

    protected MTESteamMultiBaseMixin(String name) {
        super(name);
    }

    // Shadow fields from MTESteamMultiBlockBase (mSteamInputFluids is NOT final in GT5U source)
    @Shadow
    public ArrayList<MTEHatchCustomFluidBase> mSteamInputFluids;

    @Shadow
    public ArrayList<MTEHatchOutputBus> mSteamOutputs;

    @Shadow
    public ArrayList<MTEHatchSteamBusInput> mSteamInputs;

    // Note: mInputHatches, mOutputHatches, mInputBusses, mOutputBusses are defined in
    // MTEMultiBlockBase (parent class), NOT in MTESteamMultiBlockBase itself.
    // Mixin @Shadow only searches the target class, not inherited fields.
    // We access them via ((MTEMultiBlockBase) gtsr$self()).mInputHatches etc.

    @Unique
    private final ArrayList<MTESteamCoolingHatch> gtsr$mSteamCoolingHatches = new ArrayList<>();

    @Unique
    private final ArrayList<MTEPressureSteamCoolingHatch> gtsr$mPressureCoolingHatches = new ArrayList<>();

    @Unique
    private long gtsr$accumulatedSteam = 0; // v1.10.61：int → long，避免大容量累积溢出

    @Unique
    private long gtsr$pendingSuperheatedSteam = 0; // v1.10.61：新增，超热蒸汽顺序填充后未放入部分暂存

    @Unique
    private final GTSRProgressBar gtsr$progressBar = new GTSRProgressBar(); // GTSR 进度显示基础设施（机器子类构造时 registerEntry）

    @Unique
    private MTESteamMultiBlockBase<?> gtsr$self() {
        return (MTESteamMultiBlockBase<?>) (Object) this;
    }

    // region ICoolingHatchHolder 接口实现
    // 暴露 @Unique private 字段供 self-managed 专用 mixin 通过接口访问
    // （self-managed 子类 mixin 无法直接访问父类 mixin 的 @Unique private 字段）

    @Override
    @Unique
    public ArrayList<MTESteamCoolingHatch> gtsr$getCoolingHatches() {
        return gtsr$mSteamCoolingHatches;
    }

    @Override
    @Unique
    public ArrayList<MTEPressureSteamCoolingHatch> gtsr$getPressureHatches() {
        return gtsr$mPressureCoolingHatches;
    }

    @Override
    @Unique
    public long gtsr$getAccumulatedSteam() {
        return gtsr$accumulatedSteam;
    }

    @Override
    @Unique
    public void gtsr$setAccumulatedSteam(long value) {
        gtsr$accumulatedSteam = value;
    }

    @Override
    @Unique
    public long gtsr$getPendingSuperheatedSteam() {
        return gtsr$pendingSuperheatedSteam;
    }

    @Override
    @Unique
    public void gtsr$setPendingSuperheatedSteam(long value) {
        gtsr$pendingSuperheatedSteam = value;
    }

    // endregion

    // region IGTSRProgressProvider 接口实现（GTSR 进度显示基础设施）
    // 词条注册/查询全部委托 gtsr$progressBar。词条收集走惰性钩子 gtsr$collectProgressEntries：
    // mixin 注入的普通方法对 javac 不可见（GT++ jar 未修改），机器子类无法直接调用注入的
    // registerEntry——改为覆写钩子方法（运行时多态），钩子内调用真实容器类 GTSRProgressBar 的方法。

    @Override
    @Unique
    public List<GTSRProgressEntry> getProgressEntries() {
        if (!gtsr$entriesCollected) {
            gtsr$collectProgressEntries(gtsr$progressBar);
            gtsr$entriesCollected = true;
        }
        return gtsr$progressBar.getProgressEntries();
    }

    @Override
    @Unique
    public boolean hasEntry(String internalKey) {
        return gtsr$progressBar.hasEntry(internalKey);
    }

    @Override
    @Unique
    public double getEntryValue(String internalKey) {
        return gtsr$progressBar.getEntryValue(internalKey);
    }

    @Override
    @Unique
    public String getDisplayKey(String internalKey) {
        return gtsr$progressBar.getDisplayKey(internalKey);
    }

    /** 词条收集钩子（空实现）：蒸汽机器子类覆写本方法并调 bar.registerEntry(...) 注册显示口径；首次 getProgressEntries 时触发一次 */
    @Unique
    protected void gtsr$collectProgressEntries(GTSRProgressBar bar) {}

    @Unique
    private boolean gtsr$entriesCollected = false;

    // endregion

    @Unique
    private boolean gtsr$usesOwnSteamImplementation() {
        return this instanceof ISelfManagedSteamMachine;
    }

    /**
     * 判断元机器实体是否为 GTSR 冷却舱室（普通或压力）。
     * 先判断压力舱室，因其继承自普通舱室。
     *
     * @param aMetaTileEntity 元机器实体
     * @return 是冷却舱室返回 true，否则 false
     */
    @Unique
    private boolean gtsr$isCoolingHatch(IMetaTileEntity aMetaTileEntity) {
        return aMetaTileEntity instanceof MTEPressureSteamCoolingHatch
            || aMetaTileEntity instanceof MTESteamCoolingHatch;
    }

    @Unique
    private final SteamFuelAccount gtsr$fuelAccount = new SteamFuelAccount();

    @Unique
    public long gtsr$steamFuelCredit(SteamFuel fuel) {
        return gtsr$fuelAccount.available(fuel);
    }

    @Unique
    private FluidStack gtsr$batchFuel;

    @Unique
    private SteamFuel gtsr$batchSteamFuel;

    @Unique
    private MTEHatch gtsr$lastWorkingHatch;

    @Unique
    private FluidStack gtsr$lastWorkingIdentity;

    @Unique
    private SteamFuel gtsr$tickFuel;

    @Unique
    private int gtsr$workBudget;

    @Unique
    private boolean gtsr$completedWork;

    @Unique
    private long gtsr$workDoneMillis;

    @Unique
    private long gtsr$workTotalMillis;

    @Unique
    private SteamFuel gtsr$groupFuel;

    @Unique
    private int gtsr$groupMode;

    @Unique
    private int gtsr$groupMaterial;

    @Unique
    private long gtsr$groupWorkLeft;

    @Unique
    private int gtsr$groupCyclesLeft;

    @Unique
    private long gtsr$currentTick;

    @Unique
    private boolean gtsr$dirtyPending;

    @Unique
    private final ArrayList<MTEHatch> gtsr$steamSourcesScratch = new ArrayList<>();

    @Unique
    private FluidStack gtsr$requestScratch;

    @Override
    protected void runMachine(IGregTechTileEntity tile, long tick) {
        if (!((Object) this instanceof SteamFuelHost) || gtsr$usesOwnSteamImplementation()) {
            super.runMachine(tile, tick);
            return;
        }
        gtsr$currentTick = tick;
        boolean wasRunning = mMaxProgresstime > 0;
        gtsr$tickFuel = null;
        gtsr$workBudget = 0;
        if (mMaxProgresstime <= 0) {
            gtsr$clearBatchWork();
            gtsr$groupFuel = null;
        }
        // Reuse GT's normal output and next-recipe path for each completed fast cycle.
        for (int cycles = 0; cycles < 16; cycles++) {
            gtsr$completedWork = false;
            super.runMachine(tile, tick);
            if (gtsr$completedWork || mMaxProgresstime <= 0) gtsr$clearBatchWork();
            if (mMaxProgresstime <= 0) gtsr$groupFuel = null;
            if (!gtsr$completedWork || gtsr$workBudget <= 0 || mMaxProgresstime <= 0 || !tile.isAllowedToWork()) break;
        }
        boolean isRunning = mMaxProgresstime > 0;
        if (gtsr$dirtyPending && (wasRunning != isRunning || !isRunning)) {
            markDirty();
            gtsr$dirtyPending = false;
        }
    }

    @Unique
    private void gtsr$clearBatchWork() {
        gtsr$batchFuel = null;
        gtsr$batchSteamFuel = null;
        gtsr$workDoneMillis = 0;
        gtsr$workTotalMillis = 0;
    }

    @Unique
    private List<MTEHatch> gtsr$workingSteamSources() {
        gtsr$steamSourcesScratch.clear();
        for (int i = 0, n = mSteamInputFluids.size(); i < n; i++) {
            MTEHatch hatch = mSteamInputFluids.get(i);
            if (hatch != null && hatch.isValid()) gtsr$steamSourcesScratch.add(hatch);
        }
        for (int i = 0, n = mInputHatches.size(); i < n; i++) {
            MTEHatch hatch = mInputHatches.get(i);
            if (hatch != null && hatch.isValid()) gtsr$steamSourcesScratch.add(hatch);
        }
        if (this instanceof IAdditionalSteamSourceHolder holder) {
            List<? extends MTEHatch> extra = holder.gtsr$getAdditionalSteamSources();
            for (int i = 0, n = extra.size(); i < n; i++) {
                MTEHatch hatch = extra.get(i);
                if (hatch != null && hatch.isValid()) gtsr$steamSourcesScratch.add(hatch);
            }
        }
        return gtsr$steamSourcesScratch;
    }

    @Unique
    private FluidStack gtsr$reuseRequest(FluidStack identity, int amount) {
        if (gtsr$requestScratch != null && gtsr$requestScratch.getFluid() == identity.getFluid()
            && java.util.Objects.equals(gtsr$requestScratch.tag, identity.tag)) {
            gtsr$requestScratch.amount = amount;
            return gtsr$requestScratch;
        }
        gtsr$requestScratch = new FluidStack(identity, amount);
        return gtsr$requestScratch;
    }

    @Unique
    private List<FluidStack> gtsr$workingSteamIdentities() {
        List<FluidStack> fluids = gtsr$self().getStoredFluids();
        fluids.addAll(GTSRHatchFluidAccess.getDualFluidIdentities(mDualInputHatches));
        return fluids;
    }

    @Unique
    private FluidStack gtsr$probeFuel(SteamFuel fuel, int rank, long remaining, long rate, List<MTEHatch> sources,
        List<FluidStack> stored) {
        if (fuel == null || !fuel.isAllowed(rank) || gtsr$tickFuel != null && gtsr$tickFuel != fuel) return null;
        int budget = gtsr$tickFuel == null ? 1000 * fuel.speed() : gtsr$workBudget;
        int work = (int) Math.min(budget, remaining);
        if (work <= 0 || rate > Long.MAX_VALUE / work) return null;
        long needed = gtsr$fuelAccount.required(fuel, rate * work, 1000 * fuel.billingDivisor());
        if (needed > Integer.MAX_VALUE) return null;
        for (FluidStack tank : stored) {
            if (SteamFuel.of(tank) != fuel) continue;
            if (needed == 0 || GTSRHatchFluidAccess
                .probeWorkingFluid(sources, mDualInputHatches, gtsr$reuseRequest(tank, (int) needed)) >= needed) {
                return new FluidStack(tank, 1);
            }
        }
        return needed == 0 && fuel.resolveFluid() != null ? new FluidStack(fuel.resolveFluid(), 1) : null;
    }

    @Unique
    private void gtsr$recordBatchPayment(FluidStack paidIdentity, SteamFuel fuel, int actual, int divisor) {
        if (gtsr$batchFuel == null || !gtsr$batchFuel.isFluidEqual(paidIdentity)) {
            gtsr$batchFuel = new FluidStack(paidIdentity, 1);
        } else {
            gtsr$batchFuel.amount = 1;
        }
        gtsr$batchSteamFuel = fuel;
        SteamCoolingSupport.recordFuelPayment(this, gtsr$fuelAccount, fuel, actual, divisor);
        gtsr$dirtyPending = true;
    }

    @Unique
    private boolean gtsr$hasFuelCoolingReceiver(SteamFuel fuel) {
        if (fuel.condenses()) {
            for (int i = 0, n = gtsr$mSteamCoolingHatches.size(); i < n; i++) {
                MTESteamCoolingHatch h = gtsr$mSteamCoolingHatches.get(i);
                if (h != null && h.isValid()) return true;
            }
        }
        for (int i = 0, n = gtsr$mPressureCoolingHatches.size(); i < n; i++) {
            MTEPressureSteamCoolingHatch h = gtsr$mPressureCoolingHatches.get(i);
            if (h != null && h.isValid()
                && (fuel == SteamFuel.SUPERHEATED || h instanceof MTEHighPressureFluidCoolingHatch)) {
                return true;
            }
        }
        return false;
    }

    @Unique
    private FluidStack gtsr$probeCachedHatchFuel(SteamFuel fuel, int rank, long remaining, long rate) {
        if (fuel == null || !fuel.isAllowed(rank) || gtsr$tickFuel != null && gtsr$tickFuel != fuel) return null;
        int budget = gtsr$tickFuel == null ? 1000 * fuel.speed() : gtsr$workBudget;
        int work = (int) Math.min(budget, remaining);
        if (work <= 0 || rate > Long.MAX_VALUE / work) return null;
        long needed = gtsr$fuelAccount.required(fuel, rate * work, 1000 * fuel.billingDivisor());
        if (needed > Integer.MAX_VALUE) return null;
        FluidStack prototype = gtsr$lastWorkingIdentity != null && SteamFuel.of(gtsr$lastWorkingIdentity) == fuel
            ? gtsr$lastWorkingIdentity
            : null;
        if (prototype == null) {
            Fluid resolved = fuel.resolveFluid();
            if (resolved == null) return null;
            prototype = new FluidStack(resolved, 1);
        }
        if (needed == 0) return prototype;
        MTEHatch cached = gtsr$lastWorkingHatch;
        if (cached == null || !cached.isValid()) {
            gtsr$lastWorkingHatch = null;
            gtsr$lastWorkingIdentity = null;
            return null;
        }
        FluidStack sim = GTSRHatchFluidAccess.probeFluidAmount(cached, gtsr$reuseRequest(prototype, (int) needed));
        return sim != null && sim.amount >= needed ? prototype : null;
    }

    @Unique
    private boolean gtsr$advanceSteamWork(SteamFuelHost host, long perBaseTick) {
        if (mMaxProgresstime <= 0) return false;
        if (gtsr$workTotalMillis == 0) {
            gtsr$workTotalMillis = Math.max(1L, host.steamWorkMillis(mMaxProgresstime));
            long nativeProgress = Math.max(0, Math.min(mMaxProgresstime, mProgresstime));
            gtsr$workDoneMillis = gtsr$workTotalMillis / mMaxProgresstime * nativeProgress
                + gtsr$workTotalMillis % mMaxProgresstime * nativeProgress / mMaxProgresstime;
        }
        boolean isStart = gtsr$workDoneMillis == 0;
        SteamFuel prevGroupFuel = gtsr$groupFuel;
        FluidStack prevBatchFuel = gtsr$batchFuel;
        long remaining = gtsr$workTotalMillis - gtsr$workDoneMillis;
        int materialRank = host.steamMaterialRank();
        int cycleMode = host.steamCycleGroupKey();
        List<MTEHatch> sources = null;
        FluidStack identity = gtsr$batchFuel;
        if (identity == null) {
            if (gtsr$groupMode != cycleMode || gtsr$groupMaterial != materialRank
                || gtsr$groupCyclesLeft == 0
                || gtsr$workTotalMillis > gtsr$groupWorkLeft) gtsr$groupFuel = null;
            SteamFuel plannedFuel = host.steamPlannedRecipeFuel();
            SteamFuel fastFuel = plannedFuel != null ? plannedFuel : gtsr$groupFuel;
            if (fastFuel != null) {
                identity = gtsr$probeCachedHatchFuel(fastFuel, materialRank, remaining, perBaseTick);
            }
            if (identity == null) {
                sources = gtsr$workingSteamSources();
                List<FluidStack> stored = gtsr$workingSteamIdentities();
                if (plannedFuel != null) {
                    identity = gtsr$probeFuel(plannedFuel, materialRank, remaining, perBaseTick, sources, stored);
                } else {
                    identity = gtsr$probeFuel(gtsr$groupFuel, materialRank, remaining, perBaseTick, sources, stored);
                    if (identity == null && gtsr$tickFuel == null) gtsr$groupFuel = null;
                    for (SteamFuel candidate : SteamFuel.PRIORITY) {
                        if (identity != null) break;
                        identity = gtsr$probeFuel(candidate, materialRank, remaining, perBaseTick, sources, stored);
                    }
                }
            }
        }
        SteamFuel fuel = (identity == gtsr$batchFuel && gtsr$batchSteamFuel != null) ? gtsr$batchSteamFuel
            : SteamFuel.of(identity);
        if (fuel == null || !fuel.isAllowed(materialRank) || gtsr$tickFuel != null && gtsr$tickFuel != fuel)
            return false;
        if (fuel == gtsr$fuelAccount.fuel() && gtsr$fuelAccount.pendingCoolant() > 0) {
            boolean flushed = SteamCoolingSupport.flushFuelCooling(this, gtsr$fuelAccount);
            gtsr$dirtyPending = true;
            if (!flushed) {
                markDirty();
                gtsr$dirtyPending = false;
                return false;
            }
        }
        if (gtsr$tickFuel == null) {
            gtsr$tickFuel = fuel;
            gtsr$workBudget = 1000 * fuel.speed();
        }

        int advance = (int) Math.min(gtsr$workBudget, remaining);
        if (advance <= 0 || perBaseTick > Long.MAX_VALUE / advance) return false;
        if (advance == remaining && processingLogic != null && gtsr$protectedOutputsBlocked()) return false;
        int divisor = 1000 * fuel.billingDivisor();
        long work = perBaseTick * advance;
        long needed = gtsr$fuelAccount.required(fuel, work, divisor);
        if (needed > Integer.MAX_VALUE) return false;
        if (needed != 0) {
            long stepMillis = 1000L * fuel.speed();
            int maxEfficiency = getMaxEfficiency(mInventory != null && mInventory.length > 1 ? mInventory[1] : null);
            boolean allowTranche = mEfficiency >= maxEfficiency && maxEfficiency > 0;
            int singleNeeded = (int) needed;
            long trancheTarget = SteamWorkTrancheHelper.computeTrancheTargetLitres(
                gtsr$fuelAccount.available(fuel),
                perBaseTick,
                remaining,
                advance,
                stepMillis,
                divisor,
                allowTranche);
            int targetLitres = (int) Math.max(singleNeeded, Math.min(Integer.MAX_VALUE, trancheTarget));

            FluidStack paidIdentity = identity;
            FluidStack request = gtsr$reuseRequest(identity, targetLitres);
            boolean paidFromCache = false;
            MTEHatch cached = gtsr$lastWorkingHatch;
            if (cached != null && cached.isValid()) {
                FluidStack sim = GTSRHatchFluidAccess.probeFluidAmount(cached, request);
                int cachedAvail = sim == null ? 0 : sim.amount;
                if (cachedAvail >= targetLitres) {
                    int actual = GTSRHatchFluidAccess.drainFluidExact(cached, request);
                    if (actual > 0) {
                        gtsr$recordBatchPayment(paidIdentity, fuel, actual, divisor);
                        gtsr$lastWorkingIdentity = gtsr$batchFuel;
                    }
                    if (actual >= singleNeeded) {
                        paidFromCache = true;
                    } else {
                        gtsr$lastWorkingHatch = null;
                        gtsr$lastWorkingIdentity = null;
                        needed = gtsr$fuelAccount.required(fuel, work, divisor);
                        if (needed == 0) {
                            paidFromCache = true;
                        } else if (needed > Integer.MAX_VALUE) {
                            return false;
                        } else {
                            singleNeeded = (int) needed;
                            trancheTarget = SteamWorkTrancheHelper.computeTrancheTargetLitres(
                                gtsr$fuelAccount.available(fuel),
                                perBaseTick,
                                remaining,
                                advance,
                                stepMillis,
                                divisor,
                                allowTranche);
                            targetLitres = (int) Math.max(singleNeeded, Math.min(Integer.MAX_VALUE, trancheTarget));
                            request.amount = targetLitres;
                        }
                    }
                } else {
                    gtsr$lastWorkingHatch = null;
                    gtsr$lastWorkingIdentity = null;
                }
            }
            if (!paidFromCache) {
                if (sources == null) sources = gtsr$workingSteamSources();
                int available = GTSRHatchFluidAccess.probeWorkingFluid(sources, mDualInputHatches, request);
                long payLitres = SteamWorkTrancheHelper.computeAffordablePayLitres(
                    available,
                    singleNeeded,
                    targetLitres,
                    gtsr$fuelAccount.available(fuel),
                    perBaseTick,
                    remaining,
                    advance,
                    stepMillis,
                    divisor);
                if (payLitres < singleNeeded) return false;
                request.amount = (int) payLitres;
                GTSRHatchFluidAccess.payWorkingFluid(
                    sources,
                    mDualInputHatches,
                    request,
                    actual -> { gtsr$recordBatchPayment(paidIdentity, fuel, actual, divisor); });
                if (sources.size() == 1 && (mDualInputHatches == null || mDualInputHatches.isEmpty())) {
                    MTEHatch only = sources.get(0);
                    if (only != null && only.isValid()) {
                        gtsr$lastWorkingHatch = only;
                        gtsr$lastWorkingIdentity = gtsr$batchFuel;
                    }
                }
            }
        }
        if (!gtsr$fuelAccount.spend(fuel, work, divisor, gtsr$hasFuelCoolingReceiver(fuel))) {
            if (gtsr$dirtyPending) {
                markDirty();
                gtsr$dirtyPending = false;
            }
            return false;
        }
        if (gtsr$workDoneMillis == 0 && cycleMode >= 0) {
            if (gtsr$groupFuel != fuel) {
                gtsr$groupFuel = batchMode ? fuel : null;
                gtsr$groupMode = cycleMode;
                gtsr$groupMaterial = materialRank;
                gtsr$groupWorkLeft = 128_000L * fuel.speed();
                gtsr$groupCyclesLeft = 128;
            }
            if (gtsr$groupFuel != null) {
                gtsr$groupWorkLeft = Math.max(0, gtsr$groupWorkLeft - gtsr$workTotalMillis);
                gtsr$groupCyclesLeft--;
            }
        }
        gtsr$batchFuel = identity;
        gtsr$batchSteamFuel = fuel;
        gtsr$workBudget -= advance;
        gtsr$workDoneMillis += advance;
        gtsr$completedWork = gtsr$workDoneMillis == gtsr$workTotalMillis;
        // Native runMachine increments once after onRunningTick succeeds.
        mProgresstime = gtsr$completedWork ? mMaxProgresstime - 1
            : (int) Math
                .min(mMaxProgresstime - 1L, gtsr$workDoneMillis * (double) mMaxProgresstime / gtsr$workTotalMillis) - 1;
        if (gtsr$fuelAccount.pendingCoolant() > 0) {
            SteamCoolingSupport.flushFuelCooling(this, gtsr$fuelAccount);
        }
        gtsr$dirtyPending = true;
        boolean stateTransition = isStart || gtsr$completedWork
            || prevGroupFuel != gtsr$groupFuel
            || prevBatchFuel == null;
        if (com.miaokatze.gtsr.common.machine.MTEKineticProcessingArray.MarkDirtyThrottle
            .shouldMarkDirty(gtsr$currentTick, stateTransition, gtsr$dirtyPending)) {
            markDirty();
            gtsr$dirtyPending = false;
        }
        return true;
    }

    @Unique
    private boolean gtsr$protectedOutputsBlocked() {
        boolean items = protectsExcessItem() && gtsr$hasAnyNonNull(mOutputItems);
        boolean fluids = protectsExcessFluid() && gtsr$hasAnyNonNull(mOutputFluids);
        if (!items && !fluids) return false;

        // Native completion clears output arrays even when a formerly available port rejects them.
        var outputs = new VoidProtectionHelper().setMachine(this, items, fluids);
        if (items) outputs.setItemOutputs(mOutputItems);
        if (fluids) outputs.setFluidOutputs(mOutputFluids);
        outputs.build();
        return outputs.isItemFull() || outputs.isFluidFull();
    }

    @Unique
    private static boolean gtsr$hasAnyNonNull(Object[] array) {
        if (array == null || array.length == 0) return false;
        for (int i = 0, n = array.length; i < n; i++) {
            if (array[i] != null) return true;
        }
        return false;
    }

    // region Steam Consumption & Cooling

    /**
     * @reason Inject at HEAD to add cooling hatch support - pushes cooling products after steam consumption.
     *         Steam consumption formula: aSteamVal = (-lEUt * 10000) / max(1000, mEfficiency)
     *         Superheated: 4x consumption rate, 4x processing speed (via mMaxProgresstime / 4)
     * @author GTSR
     *         注：转为 @Inject(HEAD, cancellable=true) + self-managed 守卫，避免影响 self-managed 子类机器（self-managed 走原生）。
     */
    @Inject(method = "onRunningTick(Lnet/minecraft/item/ItemStack;)Z", at = @At("HEAD"), cancellable = true)
    private void gtsr$onRunningTickHead(ItemStack aStack, CallbackInfoReturnable<Boolean> cir) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生行为，跳过 GTSR 逻辑
        // （self-managed 覆写 onRunningTick 不调 super，本注入对 self-managed 机器不触发；守卫保留为双重保险）
        if (gtsr$usesOwnSteamImplementation()) return;

        MTESteamMultiBlockBase self = gtsr$self();
        if (self.lEUt < 0) {
            if ((Object) this instanceof SteamFuelHost host) {
                long base = self.lEUt < -Long.MAX_VALUE / 10000 ? Long.MAX_VALUE
                    : -self.lEUt * 10000 / Math.max(1000, self.mEfficiency);
                cir.setReturnValue(gtsr$advanceSteamWork(host, Math.max(1, base)));
                return;
            }
            long aSteamVal = ((-self.lEUt * 10000) / Math.max(1000, self.mEfficiency));
            boolean isSuperheated = SteamCoolingSupport.hasSuperheatedSteam(self);
            if (isSuperheated) {
                aSteamVal *= 4;
                if (self.mProgresstime == 0) {
                    self.mMaxProgresstime = Math.max(1, self.mMaxProgresstime / 4);
                }
            }
            if (!self.tryConsumeSteam((int) aSteamVal)) {
                self.stopMachine(ShutDownReasonRegistry.POWER_LOSS);
                cir.setReturnValue(false);
                return;
            }
            SteamCoolingSupport.pushCoolingProducts((ICoolingHatchHolder) this, (int) aSteamVal, isSuperheated);
        }
        cir.setReturnValue(true);
    }

    // endregion

    // region Output Bus Compatibility Fix

    /**
     * Inject at HEAD of addOutputPartial(ItemStack) to replace the inherited implementation.
     *
     * In GT5U 2.9.0+, MTESteamMultiBlockBase inherits addOutputPartial from MTEMultiBlockBase,
     * which uses ItemEjectionHelper with getOutputBusses(). MTESteamMultiBlockBase overrides
     * getOutputBusses() to return only mSteamOutputs, ignoring mOutputBusses entirely.
     * This means standard OutputBus hatches (added via atLeast(OutputBus) in structure
     * definitions) are invisible to the output system.
     *
     * Since addOutputPartial is inherited (not declared in MTESteamMultiBlockBase), we cannot
     * use @Overwrite. Instead, we use @Inject at HEAD with cancellation to completely replace
     * the inherited behavior.
     *
     * This fix outputs to mSteamOutputs first (preserving original behavior), then
     * falls back to mOutputBusses for any remaining items.
     * We use MTEHatchOutputBus.storePartial() instead of the protected dumpItem()
     * because Mixin classes cannot access protected methods of the target hierarchy.
     *
     * @author GTSR
     */
    @Inject(method = "addOutputPartial", at = @At("HEAD"), cancellable = true)
    private void gtsr$onAddOutputPartialHead(ItemStack aStack, CallbackInfo ci) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生 addOutputPartial 行为（不 cancel），跳过 GTSR 双总线输出逻辑
        if (gtsr$usesOwnSteamImplementation()) return;

        if (GTUtility.isStackInvalid(aStack)) {
            ci.cancel();
            return;
        }
        aStack = GTUtility.copyOrNull(aStack);

        // Step 1: Try mSteamOutputs first (original behavior)
        for (MTEHatchOutputBus tHatch : GTUtility.validMTEList(mSteamOutputs)) {
            if (aStack.stackSize <= 0) break;
            tHatch.storePartial(aStack, false);
        }
        if (aStack.stackSize <= 0) {
            ci.cancel();
            return;
        }

        // Step 2: Try mOutputBusses (standard output buses - NEW behavior)
        // 去重：跳过 MTEHatchSteamBusOutput（已在 Step 1 的 mSteamOutputs 中处理），
        // 防止 atLeast(OutputBus) 把蒸汽输出总线也加到 mOutputBusses 导致重复输出
        MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
        for (MTEHatchOutputBus tHatch : GTUtility.validMTEList(multiBlockSelf.mOutputBusses)) {
            if (aStack.stackSize <= 0) break;
            // v1.10.61：仅当已由 mSteamOutputs 处理时跳过；仅经 mOutputBusses 注册的
            // 蒸汽输出总线照常输出（修复产物被跳过销毁）
            if (tHatch instanceof MTEHatchSteamBusOutput && mSteamOutputs.contains(tHatch)) continue;
            tHatch.storePartial(aStack, false);
        }
        ci.cancel();
    }

    // endregion

    // region Hatch Registration Hooks

    /**
     * @reason Inject at HEAD to restore GTSR's hatch registration behavior.
     *         New GT5U 2.9.0+ addSteamInputFluidHatch only accepts hatches locked to
     *         Materials.Steam.mGas (excluding superheated steam), and limits to 1 input
     *         fluid hatch. It also doesn't handle MTEHatchOutput (fluid output) or
     *         GTSR's cooling hatches. This inject restores the old behavior:
     *         - All MTEHatchCustomFluidBase → mSteamInputFluids (no fluid lock check)
     *         - MTEHatchSteamBusInput → mSteamInputs + mInputBusses (dual registration)
     *         - MTEHatchSteamBusOutput/MTEHatchVoidBus → mSteamOutputs + mOutputBusses (dual registration)
     *         - MTEHatchInput → mInputHatches
     *         - MTEHatchOutput → mOutputHatches
     *         - GTSR cooling hatches → custom lists
     * @author GTSR
     *         注：转为 @Inject(HEAD, cancellable=true) + self-managed 守卫，避免影响 self-managed 子类机器（self-managed 走原生）。
     *         使用方法描述符避免与父类 MTEMultiBlockBase 的单参重载 addToMachineList(IGregTechTileEntity) 歧义。
     */
    @Inject(
        method = "addToMachineList(Lgregtech/api/interfaces/tileentity/IGregTechTileEntity;I)Z",
        at = @At("HEAD"),
        cancellable = true)
    private void gtsr$addToMachineListHead(final IGregTechTileEntity aTileEntity, final int aBaseCasingIndex,
        CallbackInfoReturnable<Boolean> cir) {
        // self-managed 守卫：self-managed 机器仅在开启增强且为冷却舱室时走 GTSR 注册，其他情况走原生
        // （避免输入翻倍回归：非冷却舱室走 self-managed 原生 addToMachineList）
        if (gtsr$usesOwnSteamImplementation()) {
            if (!((ISelfManagedSteamMachine) this).gtsr$allowsCoolingRegistration()) return;
            final IMetaTileEntity metaTileEntity = (aTileEntity == null) ? null : aTileEntity.getMetaTileEntity();
            if (!gtsr$isCoolingHatch(metaTileEntity)) return;
            // 开启增强 + 冷却舱室：走下方 GTSR 冷却舱室注册逻辑
        }

        if (aTileEntity == null) {
            cir.setReturnValue(false);
            return;
        }
        final IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) {
            cir.setReturnValue(false);
            return;
        }

        // Handle pressure cooling hatch first (more specific subclass of MTESteamCoolingHatch)
        // MTEPressureSteamCoolingHatch 继承自 MTEHatch（经 MTESteamCoolingHatch → MTEHatchOutput → MTEHatch），
        // 因此 hatch.updateTexture 可直接调用，无需冗余的 instanceof 检查（Java 21+ 会拒绝编译冗余模式匹配）。
        if (aMetaTileEntity instanceof MTEPressureSteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            gtsr$mPressureCoolingHatches.add(hatch);
            cir.setReturnValue(true);
            return;
        }

        // Handle regular cooling hatch (exclude pressure variant already handled above)
        if (aMetaTileEntity instanceof MTESteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            gtsr$mSteamCoolingHatches.add(hatch);
            cir.setReturnValue(true);
            return;
        }

        // All MTEHatchCustomFluidBase → mSteamInputFluids (no fluid lock check, no limit)
        // This includes MTEHatchPressureSteamInput (ic2superheatedsteam) which the new
        // addSteamInputFluidHatch would reject because mLockedFluid != Materials.Steam.mGas
        if (aMetaTileEntity instanceof MTEHatchCustomFluidBase fluidHatch) {
            cir.setReturnValue(gtsr$self().addToMachineListInternal(mSteamInputFluids, fluidHatch, aBaseCasingIndex));
            return;
        }

        // MTEHatchSteamBusInput → mSteamInputs only
        // 取消双注册到 mInputBusses：避免 self-managed 等模组的 getAllStoredInputs 同时遍历 mInputBusses 和 mSteamInputs 导致输入翻倍。
        // GTSR 机器的输入物品获取通过 gtsr$onGetAllStoredInputsTail 注入补充 mSteamInputs 遍历来保证。
        if (aMetaTileEntity instanceof MTEHatchSteamBusInput steamBus) {
            gtsr$self().resetRecipeMapForHatch(aTileEntity, gtsr$self().getRecipeMap());
            cir.setReturnValue(gtsr$self().addToMachineListInternal(mSteamInputs, steamBus, aBaseCasingIndex));
            return;
        }

        // MTEHatchSteamBusOutput / MTEHatchVoidBus → mSteamOutputs only
        // 取消双注册到 mOutputBusses：避免 self-managed 等模组的 getOutputBusses/addOutput 同时遍历 mOutputBusses 和 mSteamOutputs
        // 导致输出重复。
        // GTSR 机器的物品输出通过 gtsr$onGetOutputBussesTail 注入补充 mOutputBusses 遍历，以及 addOutputPartial Mixin 来保证。
        if (aMetaTileEntity instanceof MTEHatchSteamBusOutput || aMetaTileEntity instanceof MTEHatchVoidBus) {
            cir.setReturnValue(
                gtsr$self()
                    .addToMachineListInternal(mSteamOutputs, (MTEHatchOutputBus) aMetaTileEntity, aBaseCasingIndex));
            return;
        }

        // MTEHatchInput → mInputHatches (standard fluid input)
        // Note: MTEHatchInputBus, MTEHatchOutputBus, MTEHatchOutput are intentionally NOT
        // handled here — they should return false so that subsequent chain elements
        // (e.g. atLeast(InputBus/OutputBus) or casing blocks) can process them.
        // This matches vanilla MTESteamMultiBlockBase behavior and avoids inflating
        // their NEI priority above casing blocks in GT++ native steam machines.
        if (aMetaTileEntity instanceof MTEHatchInput inputHatch) {
            MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
            cir.setReturnValue(
                gtsr$self().addToMachineListInternal(multiBlockSelf.mInputHatches, inputHatch, aBaseCasingIndex));
            return;
        }

        cir.setReturnValue(
            this instanceof IAdditionalSteamSourceHolder holder
                && holder.gtsr$addAdditionalSteamSource(aTileEntity, aBaseCasingIndex));
    }

    // region GT5U Native Adder Compatibility

    /**
     * Inject into addSteamInputFluidHatch to also accept pressure steam hatches.
     *
     * GT5U's addSteamInputFluidHatch only accepts hatches locked to Materials.Steam.mGas,
     * rejecting MTEHatchPressureSteamInput (locked to ic2superheatedsteam).
     * We inject at TAIL: if the original method returned false but the hatch is a
     * MTEHatchCustomFluidBase, we add it to mSteamInputFluids ourselves.
     *
     * @author GTSR
     */
    @Inject(method = "addSteamInputFluidHatch", at = @At("TAIL"), cancellable = true)
    private void gtsr$onAddSteamInputFluidHatch(IGregTechTileEntity aTileEntity, int aBaseCasingIndex,
        CallbackInfoReturnable<Boolean> cir) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生 addSteamInputFluidHatch 行为（不 cancel），跳过 GTSR 扩展接受逻辑
        if (gtsr$usesOwnSteamImplementation()) return;

        // If original already succeeded, nothing to do
        if (cir.getReturnValueZ()) return;

        if (aTileEntity == null) return;
        final IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return;

        // Accept any MTEHatchCustomFluidBase (including pressure steam) that the original rejected
        if (aMetaTileEntity instanceof MTEHatchCustomFluidBase fluidHatch) {
            cir.setReturnValue(gtsr$self().addToMachineListInternal(mSteamInputFluids, fluidHatch, aBaseCasingIndex));
        } else if (this instanceof IAdditionalSteamSourceHolder holder
            && holder.gtsr$addAdditionalSteamSource(aTileEntity, aBaseCasingIndex)) {
                cir.setReturnValue(true);
            }
    }

    // gtsr$onAddSteamBusInput 已删除：取消双注册到 mInputBusses，避免 self-managed 等模组的 getAllStoredInputs 输入翻倍。
    // 蒸汽输入总线只加到 mSteamInputs（GT5U 原生行为），GTSR 机器通过 gtsr$onGetAllStoredInputsTail 注入补充遍历。

    /**
     * Inject into addSteamBusOutput to accept MTEHatchOutput (including cooling hatches) when original fails.
     *
     * 取消双注册到 mOutputBusses：避免 self-managed 等模组的 getOutputBusses/addOutput 输出重复。
     * 蒸汽输出总线只加到 mSteamOutputs（GT5U 原生行为），GTSR 机器通过 gtsr$onGetOutputBussesTail
     * 注入补充合并 mOutputBusses 遍历，以及 addOutputPartial Mixin 来保证物品输出。
     *
     * GT5U's addSteamBusOutput only handles MTEHatchSteamBusOutput and MTEHatchVoidBus.
     * Cooling hatches (MTESteamCoolingHatch extends MTEHatchOutput) are not recognized,
     * so they have nowhere to be placed in GT5U native steam machines.
     * We intercept at TAIL: if original failed but the hatch is an MTEHatchOutput,
     * we register it to mOutputHatches and cooling hatch lists.
     *
     * @author GTSR
     */
    @Inject(method = "addSteamBusOutput", at = @At("TAIL"), cancellable = true)
    private void gtsr$onAddSteamBusOutput(IGregTechTileEntity aTileEntity, int aBaseCasingIndex,
        CallbackInfoReturnable<Boolean> cir) {
        // self-managed 守卫：self-managed 机器仅在开启增强且为冷却舱室时走 GTSR 注册，其他情况走原生
        if (gtsr$usesOwnSteamImplementation()) {
            if (!((ISelfManagedSteamMachine) this).gtsr$allowsCoolingRegistration()) return;
            if (cir.getReturnValueZ()) return; // 原方法已成功，不再处理
            final IMetaTileEntity metaTileEntity = (aTileEntity == null) ? null : aTileEntity.getMetaTileEntity();
            if (!gtsr$isCoolingHatch(metaTileEntity)) return; // 非冷却舱室：走原生
            // 开启增强 + 原方法失败 + 冷却舱室：走下方 GTSR 冷却舱室注册逻辑
        }

        if (aTileEntity == null) return;
        final IMetaTileEntity aMetaTileEntity = aTileEntity.getMetaTileEntity();
        if (aMetaTileEntity == null) return;

        // 原方法成功（MTEHatchSteamBusOutput/MTEHatchVoidBus 已加到 mSteamOutputs），不再双注册到 mOutputBusses
        if (cir.getReturnValueZ()) {
            return;
        }

        // Original failed - check for MTEHatchOutput (cooling hatches, fluid output hatches)
        // Handle pressure cooling hatch first (more specific subclass)
        // 同上，MTEPressureSteamCoolingHatch 继承自 MTEHatch，hatch.updateTexture 可直接调用。
        if (aMetaTileEntity instanceof MTEPressureSteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            gtsr$mPressureCoolingHatches.add(hatch);
            // Also add to mOutputHatches so the structure accepts it
            MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
            gtsr$self().addToMachineListInternal(multiBlockSelf.mOutputHatches, hatch, aBaseCasingIndex);
            cir.setReturnValue(true);
            return;
        }

        // Handle regular cooling hatch
        if (aMetaTileEntity instanceof MTESteamCoolingHatch hatch) {
            hatch.updateTexture(aBaseCasingIndex);
            gtsr$mSteamCoolingHatches.add(hatch);
            // Also add to mOutputHatches so the structure accepts it
            MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
            gtsr$self().addToMachineListInternal(multiBlockSelf.mOutputHatches, hatch, aBaseCasingIndex);
            cir.setReturnValue(true);
            return;
        }

        // Handle generic MTEHatchOutput (fluid output hatches)
        if (aMetaTileEntity instanceof MTEHatchOutput outputHatch) {
            MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
            cir.setReturnValue(
                gtsr$self().addToMachineListInternal(multiBlockSelf.mOutputHatches, outputHatch, aBaseCasingIndex));
        }
    }

    // endregion

    /**
     * Inject after clearHatches() to also clear cooling hatch lists.
     * Note: MTESteamMultiBlockBase.clearHatches() calls super.clearHatches() which clears
     * mOutputBusses and mInputBusses, so we only need to clear our custom lists here.
     */
    @Inject(method = "clearHatches", at = @At("RETURN"))
    private void gtsr$onClearHatches(CallbackInfo ci) {
        // 移除 self-managed 守卫：self-managed 机器继承父类注入的 ICoolingHatchHolder 字段，清理无副作用
        // self-managed clearHatches 调 super，mixin 触发，让 self-managed 机器也清理冷却舱室列表
        SteamCoolingSupport.clearHatches((ICoolingHatchHolder) this);
        gtsr$lastWorkingHatch = null;
        gtsr$lastWorkingIdentity = null;
    }

    @Inject(method = "saveNBTData", at = @At("RETURN"))
    private void gtsr$onSaveNBTData(NBTTagCompound aNBT, CallbackInfo ci) {
        // 移除 self-managed 守卫：self-managed NBT 调 super，mixin 触发，让 self-managed 机器也持久化 accumulatedSteam
        SteamCoolingSupport.saveNBT((ICoolingHatchHolder) this, aNBT);
        if ((Object) this instanceof SteamFuelHost) {
            aNBT.setTag("gtsr.processingSteam", gtsr$fuelAccount.save());
            aNBT.setLong("gtsr.workDoneMillis", gtsr$workDoneMillis);
            aNBT.setLong("gtsr.workTotalMillis", gtsr$workTotalMillis);
            if (gtsr$groupFuel != null) {
                aNBT.setString("gtsr.groupFuel", gtsr$groupFuel.name());
                aNBT.setInteger("gtsr.groupMode", gtsr$groupMode);
                aNBT.setInteger("gtsr.groupMaterial", gtsr$groupMaterial);
                aNBT.setLong("gtsr.groupWorkLeft", gtsr$groupWorkLeft);
                aNBT.setInteger("gtsr.groupCyclesLeft", gtsr$groupCyclesLeft);
            } else {
                aNBT.removeTag("gtsr.groupFuel");
            }
            if (gtsr$batchFuel != null && mMaxProgresstime > 0) {
                aNBT.setTag("gtsr.batchFuel", gtsr$batchFuel.writeToNBT(new NBTTagCompound()));
            } else {
                aNBT.removeTag("gtsr.batchFuel");
            }
        }
    }

    @Inject(method = "loadNBTData", at = @At("RETURN"))
    private void gtsr$onLoadNBTData(NBTTagCompound aNBT, CallbackInfo ci) {
        // 移除 self-managed 守卫：self-managed NBT 调 super，mixin 触发，让 self-managed 机器也加载 accumulatedSteam
        SteamCoolingSupport.loadNBT((ICoolingHatchHolder) this, aNBT);
        if ((Object) this instanceof SteamFuelHost) {
            gtsr$fuelAccount.load(aNBT.getCompoundTag("gtsr.processingSteam"));
            gtsr$batchFuel = FluidStack.loadFluidStackFromNBT(aNBT.getCompoundTag("gtsr.batchFuel"));
            gtsr$batchSteamFuel = SteamFuel.of(gtsr$batchFuel);
            gtsr$lastWorkingHatch = null;
            gtsr$lastWorkingIdentity = null;
            gtsr$workTotalMillis = Math.max(0, aNBT.getLong("gtsr.workTotalMillis"));
            gtsr$workDoneMillis = Math.max(0, Math.min(gtsr$workTotalMillis, aNBT.getLong("gtsr.workDoneMillis")));
            gtsr$groupFuel = SteamFuel.load(aNBT.getString("gtsr.groupFuel"));
            gtsr$groupMode = aNBT.getInteger("gtsr.groupMode");
            gtsr$groupMaterial = aNBT.getInteger("gtsr.groupMaterial");
            gtsr$groupWorkLeft = Math.max(0, aNBT.getLong("gtsr.groupWorkLeft"));
            gtsr$groupCyclesLeft = Math.max(0, Math.min(128, aNBT.getInteger("gtsr.groupCyclesLeft")));
        }
    }

    // endregion

    // region Input/Output Aggregation (取消双注册后的合并读取层，含 self-managed 守卫)

    /**
     * 注入 getAllStoredInputs 的 RETURN，补充遍历 mSteamInputs。
     *
     * 取消双注册后，蒸汽输入总线（MTEHatchSteamBusInput）只在 mSteamInputs 中，不在 mInputBusses 中。
     * GT5U 原生的 getAllStoredInputs（定义在 MTEMultiBlockBase）只遍历 mInputBusses，找不到蒸汽输入总线中的物品。
     * 本注入在原方法执行后，补充遍历 mSteamInputs，确保 GTSR 机器能获取所有输入物品。
     *
     * 去重：由于取消了双注册，mInputBusses 和 mSteamInputs 没有重复对象。但为了保险（防止其他路径
     * 把蒸汽输入总线加到 mInputBusses），仍然用 IdentityHashMap 去重。
     *
     * 注意：self-managed 等模组自己覆写了 getAllStoredInputs，本注入对它们无效（mixin 优先级低于子类覆写）。
     *
     * cancellable=true 必填：方法体内（result == null 分支）调用 cir.setReturnValue(result) 覆写返回值，
     * 未声明 cancellable 会抛出 CancellationException: The call getAllStoredInputs is not cancellable.
     *
     * @author GTSR
     */
    @Inject(method = "getAllStoredInputs", at = @At("RETURN"), cancellable = true)
    private void gtsr$onGetAllStoredInputsTail(CallbackInfoReturnable<ArrayList<net.minecraft.item.ItemStack>> cir) {
        // self-managed 守卫：self-managed 机器若覆写 getAllStoredInputs 则本注入无效；若未覆写则避免 GTSR 补充 mSteamInputs
        // 遍历导致输入翻倍，统一跳过让 self-managed 走 GT5U 原生行为
        if (gtsr$usesOwnSteamImplementation()) return;

        ArrayList<net.minecraft.item.ItemStack> result = cir.getReturnValue();
        if (result == null) {
            result = new ArrayList<>();
            cir.setReturnValue(result);
        }

        // 去重集合：记录 mInputBusses 中已处理的 hatch
        java.util.Set<gregtech.api.metatileentity.implementations.MTEHatchInputBus> seen = java.util.Collections
            .newSetFromMap(new java.util.IdentityHashMap<>());
        MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
        for (gregtech.api.metatileentity.implementations.MTEHatchInputBus bus : GTUtility
            .validMTEList(multiBlockSelf.mInputBusses)) {
            seen.add(bus);
        }

        // 补充遍历 mSteamInputs（蒸汽输入总线）
        for (MTEHatchSteamBusInput tHatch : GTUtility.validMTEList(mSteamInputs)) {
            if (seen.contains(tHatch)) continue;
            tHatch.mRecipeMap = gtsr$self().getRecipeMap();
            IGregTechTileEntity tileEntity = tHatch.getBaseMetaTileEntity();
            for (int i = tileEntity.getSizeInventory() - 1; i >= 0; i--) {
                net.minecraft.item.ItemStack itemStack = tileEntity.getStackInSlot(i);
                if (itemStack != null) {
                    result.add(itemStack);
                }
            }
        }
    }

    /**
     * 注入 getStoredInputsForColor 的 RETURN，补充遍历 mInputBusses（标准输入总线）。
     *
     * MTESteamMultiBlockBase 覆写了 getStoredInputsForColor，但只遍历 mSteamInputs（蒸汽输入总线），
     * 完全忽略 mInputBusses。GT5U 标准配方流程 doCheckRecipe 经 getStoredInputsForColor 收集输入物品，
     * 导致结构上允许放置的标准输入总线（GTSRHatchElement.SteamInputBus → addInputBusToMachineList）
     * 中的物品永远不参与配方匹配（大型蒸汽熔炉早期 bug：只识别蒸汽输入总线中的物品）。
     * 本注入与原方法结果合并，对齐 GT5U 原生 getStoredInputsForColor 语义：
     * - 跳过 MTEHatchCraftingInputME（样板仓走 doCheckRecipe 的 mDualInputHatches 分支）
     * - 按 Optional color 过滤总线颜色
     * - 同步 mRecipeMap
     * - ME 输入总线按 ItemId 去重
     * - 防御性跳过 MTEHatchSteamBusInput（基类已遍历，防双注册重复）
     * 消耗侧无需处理：GTRecipe.consumeInput 直接扣减本方法返回的槽位 ItemStack 引用。
     * 对 GT++ 原生蒸汽机器无副作用（其 mInputBusses 为空）。
     *
     * cancellable=true 必填：result == null 分支调用 cir.setReturnValue(result) 覆写返回值。
     *
     * @author GTSR
     */
    @Inject(method = "getStoredInputsForColor", at = @At("RETURN"), cancellable = true)
    private void gtsr$onGetStoredInputsForColorTail(java.util.Optional<java.lang.Byte> color,
        CallbackInfoReturnable<ArrayList<net.minecraft.item.ItemStack>> cir) {
        // self-managed 守卫：self-managed 机器走自身覆写/原生行为，避免 GTSR 补充遍历导致输入翻倍
        if (gtsr$usesOwnSteamImplementation()) return;

        ArrayList<net.minecraft.item.ItemStack> result = cir.getReturnValue();
        if (result == null) {
            result = new ArrayList<>();
            cir.setReturnValue(result);
        }

        MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
        java.util.Map<gregtech.api.util.GTUtility.ItemId, net.minecraft.item.ItemStack> inputsFromME = new java.util.HashMap<>();
        for (gregtech.api.metatileentity.implementations.MTEHatchInputBus tHatch : GTUtility
            .validMTEList(multiBlockSelf.mInputBusses)) {
            if (tHatch instanceof gregtech.common.tileentities.machines.MTEHatchCraftingInputME) {
                continue;
            }
            // 防御性去重：仅当蒸汽输入总线已被基类 mSteamInputs 路径处理时跳过；
            // v1.10.61：经 GTSRHatchElement 注册进 mInputBusses 的照常纳入（修复物品对配方不可见）
            if (tHatch instanceof MTEHatchSteamBusInput && mSteamInputs.contains(tHatch)) {
                continue;
            }
            byte busColor = tHatch.getColor();
            if (color.isPresent() && busColor != -1 && busColor != color.get()) continue;
            tHatch.mRecipeMap = gtsr$self().getRecipeMap();
            IGregTechTileEntity tileEntity = tHatch.getBaseMetaTileEntity();
            boolean isMEBus = tHatch instanceof gregtech.common.tileentities.machines.MTEHatchInputBusME;
            for (int i = tileEntity.getSizeInventory() - 1; i >= 0; i--) {
                net.minecraft.item.ItemStack itemStack = tileEntity.getStackInSlot(i);
                if (itemStack != null) {
                    if (isMEBus) {
                        // 防止不同 ME 总线中的相同物品被重复识别（与 GT5U 原生行为一致）
                        inputsFromME.put(gregtech.api.util.GTUtility.ItemId.createNoCopy(itemStack), itemStack);
                    } else {
                        result.add(itemStack);
                    }
                }
            }
        }
        if (!inputsFromME.isEmpty()) {
            result.addAll(inputsFromME.values());
        }
    }

    /**
     * 注入 getOutputBusses 的 RETURN，补充合并 mOutputBusses。
     *
     * 取消双注册后，蒸汽输出总线只在 mSteamOutputs 中。GT5U 原生的 getOutputBusses（MTESteamMultiBlockBase 覆写）
     * 只返回 mSteamOutputs，不包含 mOutputBusses 中的标准输出总线。
     * 本注入在原方法执行后，补充合并 mOutputBusses（去重），确保所有输出总线都能被 ItemEjectionHelper 使用。
     *
     * 去重：用 IdentityHashMap 去重，防止同一 hatch 被加入两次。
     * 排除未锁定的 VoidBus（与 MTEMultiBlockBase.getOutputBusses 行为一致）。
     *
     * 注意：self-managed 等模组自己覆写了 getOutputBusses，本注入对它们无效（mixin 优先级低于子类覆写）。
     *
     * cancellable=true 必填：方法体内调用 cir.setReturnValue(result) 覆写返回值，
     * 未声明 cancellable 会导致运行时抛出 CancellationException: The call getOutputBusses is not cancellable.
     *
     * @author GTSR
     */
    @Inject(method = "getOutputBusses", at = @At("RETURN"), cancellable = true)
    private void gtsr$onGetOutputBussesTail(
        CallbackInfoReturnable<java.util.List<gregtech.api.interfaces.IOutputBus>> cir) {
        // self-managed 守卫：self-managed 机器若覆写 getOutputBusses 则本注入无效；若未覆写则避免 GTSR 合并 mOutputBusses
        // 导致输出重复，统一跳过让 self-managed 走 GT5U 原生行为
        if (gtsr$usesOwnSteamImplementation()) return;

        java.util.List<gregtech.api.interfaces.IOutputBus> original = cir.getReturnValue();
        java.util.List<gregtech.api.interfaces.IOutputBus> result = new java.util.ArrayList<>(original);

        // 去重集合：记录原返回列表中已包含的 hatch
        java.util.Set<MTEHatchOutputBus> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (gregtech.api.interfaces.IOutputBus bus : original) {
            if (bus instanceof MTEHatchOutputBus outputBus) {
                seen.add(outputBus);
            }
        }

        // 补充合并 mOutputBusses（去重，排除未锁定的 VoidBus）
        MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
        for (MTEHatchOutputBus outputBus : GTUtility.validMTEList(multiBlockSelf.mOutputBusses)) {
            if (outputBus instanceof MTEHatchVoidBus voidBus && !voidBus.isLocked()) {
                continue;
            }
            if (seen.add(outputBus)) {
                result.add(outputBus);
            }
        }

        cir.setReturnValue(result);
    }

    // endregion

    // region Recipe Fluid Collection (ME Hatch Visibility)

    /**
     * @reason Inject at HEAD to restore ME input hatch visibility in recipe fluid collection.
     *         GT5U native getStoredFluidsForColor has a special branch for MTEHatchInputME
     *         (via meHatch.getStoredFluids(), deduplicated by fluid type), but GT++'s
     *         MTESteamMultiBlockBase override replaces it with getFillableStack() (local tank),
     *         which is always null for ME hatches. This makes all MTESteamMultiBlockBase machines
     *         unable to see ME input hatch fluids during recipe collection.
     *         This override calls the GT5U native implementation while preserving the
     *         mSteamInputFluids (GT++ custom fluid hatches) iteration.
     * @author GTSR
     *         注：转为 @Inject(HEAD, cancellable=true) + self-managed 守卫，避免影响 self-managed 子类机器（self-managed 走原生）。
     *         使用方法描述符区分 getStoredInputsForColor(ItemStack) 相关重载。
     */
    @Inject(
        method = "getStoredFluidsForColor(Ljava/util/Optional;)Ljava/util/ArrayList;",
        at = @At("HEAD"),
        cancellable = true)
    private void gtsr$getStoredFluidsForColorHead(java.util.Optional<java.lang.Byte> color,
        CallbackInfoReturnable<java.util.ArrayList<net.minecraftforge.fluids.FluidStack>> cir) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生行为，跳过 GTSR 逻辑
        if (gtsr$usesOwnSteamImplementation()) return;

        ArrayList<net.minecraftforge.fluids.FluidStack> rList = new ArrayList<>();
        // GT++ 原语义：mSteamInputFluids（自定义流体仓，本地罐）
        for (MTEHatchCustomFluidBase tHatch : GTUtility.validMTEList(mSteamInputFluids)) {
            byte hatchColor = tHatch.getBaseMetaTileEntity()
                .getColorization();
            if (color.isPresent() && hatchColor != -1 && hatchColor != color.get()) continue;
            if (tHatch.getFillableStack() != null) {
                rList.add(tHatch.getFillableStack());
            }
        }
        // 直接复用正式版的 Solidifier 隔离、颜色过滤、配方映射和 ME 去重。
        rList.addAll(super.getStoredFluidsForColor(color));
        if (this instanceof IAdditionalSteamSourceHolder holder) {
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
                if (!hatch.isValid()) continue;
                byte hatchColor = hatch.getBaseMetaTileEntity()
                    .getColorization();
                if (color.isPresent() && hatchColor != -1 && hatchColor != color.get()) continue;
                FluidStack fluid = hatch.drain(Integer.MAX_VALUE, false);
                if (fluid != null && fluid.amount > 0) rList.add(fluid);
            }
        }
        cir.setReturnValue(rList);
    }

    // endregion

    // region Steam Stack & Deplete Input (HEAD Inject + self-managed 守卫)

    /**
     * @reason Recognize every steam identity across the original and additional fluid inputs.
     * @author GTSR
     *         注：转为 @Inject(HEAD, cancellable=true) + self-managed 守卫，避免影响 self-managed 子类机器（self-managed 走原生）。
     */
    @Inject(method = "getAllSteamStacks()Ljava/util/ArrayList;", at = @At("HEAD"), cancellable = true)
    private void gtsr$getAllSteamStacksHead(
        CallbackInfoReturnable<java.util.ArrayList<net.minecraftforge.fluids.FluidStack>> cir) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生 getAllSteamStacks 行为，跳过 GTSR 逻辑
        if (gtsr$usesOwnSteamImplementation()) return;

        ArrayList<FluidStack> aFluids = new ArrayList<>();
        List<MTEHatch> sources = gtsr$workingSteamSources();
        for (FluidStack identity : gtsr$workingSteamIdentities()) {
            if (SteamFuel.of(identity) == null) continue;
            if (aFluids.stream()
                .anyMatch(identity::isFluidEqual)) continue;
            FluidStack request = new FluidStack(identity, Integer.MAX_VALUE);
            int amount = GTSRHatchFluidAccess.probeWorkingFluid(sources, mDualInputHatches, request);
            if (amount > 0) aFluids.add(new FluidStack(identity, amount));
        }
        cir.setReturnValue(aFluids);
    }

    @Inject(method = "getTotalSteamStored()I", at = @At("HEAD"), cancellable = true)
    private void gtsr$totalAllowedWorkingSteam(CallbackInfoReturnable<Integer> cir) {
        if (!((Object) this instanceof SteamFuelHost host) || gtsr$usesOwnSteamImplementation()) return;
        int rank = host.steamMaterialRank();
        long total = 0;
        for (FluidStack stack : gtsr$self().getAllSteamStacks()) {
            SteamFuel fuel = SteamFuel.of(stack);
            if (fuel != null && fuel.isAllowed(rank)) total += stack.amount;
        }
        SteamFuel paidFuel = gtsr$fuelAccount.fuel();
        if (total == 0 && paidFuel != null && paidFuel.isAllowed(rank) && gtsr$fuelAccount.available(paidFuel) > 0) {
            total = 1;
        }
        cir.setReturnValue((int) Math.min(Integer.MAX_VALUE, total));
    }

    /**
     * @reason Inject at HEAD to support both regular steam and superheated steam input hatches.
     *         Superheated steam is consumed at the requested amount (acts as 4x dense steam).
     * @author GTSR
     *         注：转为 @Inject(HEAD, cancellable=true) + self-managed 守卫，避免影响 self-managed 子类机器（self-managed 走原生）。
     *         使用方法描述符避免与 depleteInput(ItemStack) 重载歧义。
     */
    @Inject(method = "depleteInput(Lnet/minecraftforge/fluids/FluidStack;)Z", at = @At("HEAD"), cancellable = true)
    private void gtsr$depleteInputHead(net.minecraftforge.fluids.FluidStack aLiquid,
        CallbackInfoReturnable<Boolean> cir) {
        // self-managed 守卫：self-managed 机器走 GT5U 原生 depleteInput(FluidStack) 行为，跳过 GTSR 逻辑
        if (gtsr$usesOwnSteamImplementation()) return;

        if (aLiquid == null) {
            cir.setReturnValue(false);
            return;
        }
        boolean isSteamRequest = aLiquid.isFluidEqual(Materials.Steam.getGas(1));
        for (MTEHatchCustomFluidBase tHatch : mSteamInputFluids) {
            net.minecraftforge.fluids.FluidStack tLiquid = tHatch.getFluid();
            if (tLiquid != null && tLiquid.isFluidEqual(aLiquid)) {
                tLiquid = tHatch.drain(aLiquid.amount, false);
                if (tLiquid != null && tLiquid.amount >= aLiquid.amount) {
                    tLiquid = tHatch.drain(aLiquid.amount, true);
                    cir.setReturnValue(tLiquid != null && tLiquid.amount >= aLiquid.amount);
                    return;
                }
            }
            if (isSteamRequest && tLiquid != null
                && "ic2superheatedsteam".equals(
                    tLiquid.getFluid()
                        .getName())) {
                tLiquid = tHatch.drain(aLiquid.amount, false);
                if (tLiquid != null && tLiquid.amount >= aLiquid.amount) {
                    tLiquid = tHatch.drain(aLiquid.amount, true);
                    cir.setReturnValue(tLiquid != null && tLiquid.amount >= aLiquid.amount);
                    return;
                }
            }
        }
        // v1.10.4：ME 输入仓/普通输入仓（mInputHatches）蒸汽来源支持。
        // 逐仓 3 参 drain(UNKNOWN,...) 模拟→实扣（传副本：ME 输入仓实现会改写请求对象）。
        // ME 输入仓在配方窗口内走虚拟引用、窗口外走网络提取（需仓槽配置对应流体）。
        // v1.10.6：统一走 GTSRHatchFluidAccess（先探测完整性，满足才实扣——与旧语义一致，
        // 不足时不部分扣减）。蒸汽请求时补超热直接扣减分支（与本地罐路径语义对齐，
        // 支持纯 ME 超热供汽：仓槽仅配置 ic2superheatedsteam 时普通蒸汽探测会失败）。
        MTEMultiBlockBase multiBlockSelf = (MTEMultiBlockBase) (Object) this;
        net.minecraftforge.fluids.FluidStack aSuperheatedSteam = null;
        if (isSteamRequest) {
            aSuperheatedSteam = net.minecraftforge.fluids.FluidRegistry.getFluidStack("ic2superheatedsteam", 1);
        }
        for (MTEHatchInput hatch : GTUtility.validMTEList(multiBlockSelf.mInputHatches)) {
            net.minecraftforge.fluids.FluidStack sim = GTSRHatchFluidAccess.probeFluidAmount(hatch, aLiquid);
            if (sim != null && sim.amount >= aLiquid.amount) {
                int drained = GTSRHatchFluidAccess.drainFluidExact(hatch, aLiquid);
                cir.setReturnValue(drained >= aLiquid.amount);
                return;
            }
            if (aSuperheatedSteam != null) {
                // v1.10.60：修复超热兜底分支死代码——探测/实扣必须按需求量（原 amount=1 探测后
                // 与 aLiquid.amount 比较恒 false，纯 ME 超热供汽永不生效；语义与本地罐路径对齐）。
                net.minecraftforge.fluids.FluidStack superRequest = new net.minecraftforge.fluids.FluidStack(
                    aSuperheatedSteam.getFluid(),
                    aLiquid.amount);
                net.minecraftforge.fluids.FluidStack simSuper = GTSRHatchFluidAccess
                    .probeFluidAmount(hatch, superRequest);
                if (simSuper != null && simSuper.amount >= aLiquid.amount) {
                    int drained = GTSRHatchFluidAccess.drainFluidExact(hatch, superRequest);
                    cir.setReturnValue(drained >= aLiquid.amount);
                    return;
                }
            }
        }
        if (GTSRHatchFluidAccess.probeFluidAmountFromDuals(multiBlockSelf.mDualInputHatches, aLiquid)
            >= aLiquid.amount) {
            cir.setReturnValue(
                GTSRHatchFluidAccess.depleteFluidFromDuals(multiBlockSelf.mDualInputHatches, aLiquid)
                    >= aLiquid.amount);
            return;
        }
        if (aSuperheatedSteam != null) {
            FluidStack superRequest = new FluidStack(aSuperheatedSteam, aLiquid.amount);
            if (GTSRHatchFluidAccess.probeFluidAmountFromDuals(multiBlockSelf.mDualInputHatches, superRequest)
                >= aLiquid.amount) {
                cir.setReturnValue(
                    GTSRHatchFluidAccess.depleteFluidFromDuals(multiBlockSelf.mDualInputHatches, superRequest)
                        >= aLiquid.amount);
                return;
            }
        }
        if (this instanceof IAdditionalSteamSourceHolder holder) {
            for (MTEHatch hatch : holder.gtsr$getAdditionalSteamSources()) {
                if (!hatch.isValid()) continue;
                FluidStack probe = hatch.drain(aLiquid.amount, false);
                if (probe == null || probe.amount < aLiquid.amount) continue;
                boolean matches = probe.isFluidEqual(aLiquid) || (isSteamRequest && "ic2superheatedsteam".equals(
                    probe.getFluid()
                        .getName()));
                if (!matches) continue;
                FluidStack drained = hatch.drain(aLiquid.amount, true);
                cir.setReturnValue(drained != null && drained.amount >= aLiquid.amount && drained.isFluidEqual(probe));
                return;
            }
        }
        cir.setReturnValue(false);
    }

    // endregion
}
