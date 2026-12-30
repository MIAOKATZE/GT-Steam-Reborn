// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

import org.apache.commons.lang3.tuple.Pair;

import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.api.progress.IGTSRProgressProvider;
import com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.LongItemSource;
import com.miaokatze.gtsr.common.machine.hatch.critical.MTEHatchCriticalInputBusME;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;

import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.MachineSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.me.GridAccessException;
import appeng.me.helpers.AENetworkProxy;
import appeng.util.Platform;
import appeng.util.item.AEItemStack;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatchInputBus;
import gregtech.api.metatileentity.implementations.MTEHatchInputBusDebug;
import gregtech.api.util.GTUtility;
import gregtech.common.tileentities.machines.MTEHatchInputBusME;

/** 统一奇点模式基类：mSingularityMode 0=关/1=普通(Steam)/2=临界(Critical)；工作才消耗（canConsumeSingularity 门控）、关机仅计时；默认 200s。 */
public abstract class MTESingularityModeMachineBase<T extends MTESingularityModeMachineBase<T>>
    extends MTEEnhancedMultiBlockBase<T> implements IGTSRProgressProvider {

    public static final int SINGULARITY_DURATION_TICKS = 4000; // 200s 默认
    public int mSingularityMode = 0; // 0=关 1=普通 2=临界
    public int mSingularityModeTicks = 0;
    protected int mSingularityCheckCooldown = 0;
    /** GTSR 进度显示基础设施：子类机器构造时用 registerEntry(...) 注册词条，GUI 终端统一渲染 */
    protected final GTSRProgressBar progressBar = new GTSRProgressBar();

    protected MTESingularityModeMachineBase(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    protected MTESingularityModeMachineBase(String aName) {
        super(aName);
    }

    /** 持续时间（tick），具体机器可覆写 */
    protected int getSingularityDurationTicks() {
        return SINGULARITY_DURATION_TICKS;
    }

    /** 模式关联的奇点物品，具体机器可覆写；mode==2 用 CriticalSteamEntangledSingularity，否则 SteamEntangledSingularity */
    protected ItemStack getSingularityItemForMode(int mode) {
        return mode == 2 ? GTSRItemList.CriticalSteamEntangledSingularity.get(1)
            : GTSRItemList.SteamEntangledSingularity.get(1);
    }

    /** 是否允许消耗奇点（进入/续杯）；默认仅工作中（允许工作且周期进行中），具体机器可覆写 */
    protected boolean canConsumeSingularity() {
        return mMachine && !GtsrStructureRecovery.isUnknownStructurePause(this)
            && getBaseMetaTileEntity().isAllowedToWork()
            && mMaxProgresstime > 0;
    }

    /** 奇点模式退出回调（默认空；地壳物质聚合器用于时运钳位） */
    protected void onSingularityModeExpired() {}

    /**
     * 每 20 tick 调用（onPostTick 节奏）：
     * 模式 0：canConsumeSingularity() 门控下，先试消耗 1 个临界奇点进入模式 2、失败再试普通奇点进入模式 1
     * （进入时重置时长并 markDirty）；
     * 模式 >0 且 mSingularityModeTicks<=0：canConsumeSingularity() 门控下按当前模式物品续杯（重置时长 + markDirty），
     * 失败则退出模式 0 并调 onSingularityModeExpired()。
     * 关机/停机期间倒计时照常递减（onPostTick），但不消耗奇点——倒计时到 0 且门控拒绝续杯时直接退出模式，
     * 等待下次开机重新消耗进入。
     */
    protected void checkSingularityMode() {
        // 开机门控（v1.10.51）：关机/停机不自动消耗奇点（含进入模式与续杯）
        if (!canConsumeSingularity()) {
            if (mSingularityMode != 0 && mSingularityModeTicks <= 0) {
                mSingularityMode = 0;
                onSingularityModeExpired();
                getBaseMetaTileEntity().markDirty();
            }
            return;
        }
        if (mSingularityMode == 0) {
            // 临界奇点优先
            if (consumeSingularityFromInputBuses(1, getSingularityItemForMode(2))) {
                mSingularityMode = 2;
                mSingularityModeTicks = getSingularityDurationTicks();
                getBaseMetaTileEntity().markDirty();
            } else if (consumeSingularityFromInputBuses(1, getSingularityItemForMode(1))) {
                mSingularityMode = 1;
                mSingularityModeTicks = getSingularityDurationTicks();
                getBaseMetaTileEntity().markDirty();
            }
        } else if (mSingularityModeTicks <= 0) {
            // 倒计时耗尽瞬间：按当前模式对应物品无缝续杯，模式全程不断
            if (consumeSingularityFromInputBuses(1, getSingularityItemForMode(mSingularityMode))) {
                mSingularityModeTicks = getSingularityDurationTicks();
                getBaseMetaTileEntity().markDirty();
            } else {
                // 续杯失败退出模式（回调供具体机器收尾，如地壳物质聚合器的时运钳位）
                mSingularityMode = 0;
                onSingularityModeExpired();
                getBaseMetaTileEntity().markDirty();
            }
        }
    }

    /** onPostTick：super 后，服务端每 tick 递减 mSingularityModeTicks（>0 时 -1）；每 20 tick 调 checkSingularityMode() */
    @Override
    public void onPostTick(IGregTechTileEntity aBaseMetaTileEntity, long aTick) {
        super.onPostTick(aBaseMetaTileEntity, aTick);
        if (aBaseMetaTileEntity.isClientSide() || GtsrStructureRecovery.isRecovering(this)) return;
        // 奇点模式：每 tick 倒计时，每 20 tick 检查进入/无缝续杯。
        // 关机仅计时：倒计时不受开关机门控（canConsumeSingularity 只管消耗），到 0 无法续杯即退出模式
        if (mSingularityModeTicks > 0) mSingularityModeTicks--;
        if (++mSingularityCheckCooldown >= 20) {
            mSingularityCheckCooldown = 0;
            if (mSingularityMode > 0 && mSingularityModeTicks > 0) {
                // 模式倒计时未耗尽，无需打开配方窗口或扫描输入总线
            } else if (!canConsumeSingularity()) {
                // 关机/停机仅结算到期退出，不消耗奇点，无需打开配方窗口
                checkSingularityMode();
            } else {
                // 包配方窗口使 ME 输入总线的虚拟引用可读（getStackInSlot 仅窗口内有效）；
                // v1.10.61：dual 样板仓消耗分支已删除，窗口包装仅服务于输入总线奇点消耗，仍须保留；
                // 父 tick 的配方窗口已结束；这里只打开独立读取窗口。ME 燃料直接实扣，不改虚拟视图。
                startRecipeProcessing();
                try {
                    checkSingularityMode();
                } finally {
                    endRecipeProcessing();
                }
            }
        }
    }

    /**
     * 奇点消耗（amount 个指定奇点物品）：输入总线候选收集，物理槽/原生 ME 网络分别实扣。
     * v1.10.61：移除 mDualInputHatches（样板仓）分支——奇点燃料仅走输入总线；
     * 遵循 v1.10.8 教训：绝不用 getAllItems() 对 CraftingInputME 的内嵌物品栈做活引用直改
     * （会损坏样板数据/存档复活=复制燃料），对返回副本的实现则扣减静默失效（免费燃料）。
     *
     * @return 是否成功消耗全部数量
     */
    protected boolean consumeSingularityFromInputBuses(int amount, ItemStack singularity) {
        return consumeSingularity(mInputBusses, amount, singularity);
    }

    public static boolean consumeSingularity(List<MTEHatchInputBus> buses, int amount, ItemStack singularity) {
        if (singularity == null || amount <= 0) return false;
        int remaining = amount;
        // 先探测可见槽位；原生 ME 的可见数量不是支付保证，实扣仍以下方返回收据为准。
        List<Pair<MTEHatchInputBus, Integer>> candidates = new ArrayList<>();
        for (MTEHatchInputBus bus : GTUtility.validMTEList(buses)) {
            if (bus == null) continue;
            for (int i = 0; i < bus.getSizeInventory(); i++) {
                ItemStack stack = bus.getStackInSlot(i);
                if (stack != null && stack.stackSize > 0 && GTUtility.areUnificationsEqual(stack, singularity, true)) {
                    candidates.add(Pair.of(bus, i));
                    remaining -= stack.stackSize;
                    if (remaining <= 0) break;
                }
            }
            if (remaining <= 0) break;
        }
        if (remaining > 0) {
            return false;
        }
        // 实扣：物理槽用 decrStackSize；原生 ME 配置槽必须取得网络支付收据。
        remaining = amount;
        for (Pair<MTEHatchInputBus, Integer> candidate : candidates) {
            MTEHatchInputBus bus = candidate.getLeft();
            int slot = candidate.getRight();
            ItemStack stack = bus.getStackInSlot(slot);
            if (stack == null || !GTUtility.areUnificationsEqual(stack, singularity, true)) continue;
            int toConsume = Math.min(remaining, stack.stackSize);
            ItemStack removed = extractBusStack(bus, slot, stack, toConsume);
            if (removed != null && GTUtility.areUnificationsEqual(removed, singularity, true)) {
                remaining -= Math.min(toConsume, Math.max(0, removed.stackSize));
            }
            if (remaining <= 0) break;
        }
        for (MTEHatchInputBus bus : GTUtility.validMTEList(buses)) {
            if (bus != null) bus.updateSlots();
        }
        return remaining <= 0;
    }

    /** Native stocking slots are virtual: debit AE now without changing their deferred debit view. */
    public static ItemStack extractBusStack(MTEHatchInputBus bus, int slot, ItemStack stack, int amount) {
        if (amount <= 0) return null;
        if (bus instanceof MTEHatchInputBusDebug debug) {
            if (slot < 0 || slot >= debug.getSizeInventory() - 1) return null;
            ItemStack offered = debug.getStackInSlot(slot);
            if (offered == null || offered.stackSize <= 0
                || !offered.isItemEqual(stack)
                || !ItemStack.areItemStackTagsEqual(offered, stack)) return null;
            offered.stackSize = Math.min(amount, offered.stackSize);
            return offered;
        }
        if (bus instanceof MTEHatchInputBusME me && slot < MTEHatchInputBusME.SLOT_COUNT) {
            if (me.getClass() == MTEHatchCriticalInputBusME.class) {
                LongItemSource source = ((MTEHatchCriticalInputBusME) me).getLongInputSource(slot);
                if (source == null || !GTUtility.areUnificationsEqual(source.prototype(), stack, true)) return null;
                int paid = (int) source.extract(amount, true);
                if (paid <= 0) return null;
                ItemStack removed = stack.copy();
                removed.stackSize = paid;
                return removed;
            }
            // Unknown stocking subclasses may impose their own access or accounting policy.
            if (me.getClass() != MTEHatchInputBusME.class || !me.isAllowedToWork()) return null;
            try {
                AENetworkProxy proxy = me.getProxy();
                ItemStack request = stack.copy();
                request.stackSize = amount;
                IAEItemStack paid = Platform.poweredExtraction(
                    proxy.getEnergy(),
                    proxy.getStorage()
                        .getItemInventory(),
                    AEItemStack.create(request),
                    new MachineSource((IActionHost) me.getBaseMetaTileEntity()));
                return paid == null ? null : paid.getItemStack();
            } catch (GridAccessException unavailable) {
                return null;
            }
        }
        // During GT recipe processing the physical manual slot follows the virtual stocking slots.
        if (bus instanceof MTEHatchInputBusME me) {
            if (slot != MTEHatchInputBusME.SLOT_COUNT + me.getManualSlot() || me.getStackInSlot(slot) != stack)
                return null;
            // decrStackSize reads the virtual index but clears the physical index. Split the real
            // manual stack instead; the bus's own updateSlots clears it when exhausted.
            ItemStack result = stack.splitStack(Math.min(amount, stack.stackSize));
            me.updateSlots();
            me.markDirty();
            return result;
        }
        return bus.decrStackSize(slot, amount);
    }

    public int getSingularityModeForGui() {
        return mSingularityMode;
    }

    public int getSingularityTicksForGui() {
        return mSingularityModeTicks;
    }

    @Override
    public void saveNBTData(NBTTagCompound aNBT) {
        super.saveNBTData(aNBT);
        aNBT.setInteger("mSingularityMode", mSingularityMode);
        aNBT.setInteger("mSingularityModeTicks", mSingularityModeTicks);
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        mSingularityMode = aNBT.getInteger("mSingularityMode");
        if (mSingularityMode < 0 || mSingularityMode > 2) mSingularityMode = 0;
        mSingularityModeTicks = mSingularityMode == 0 ? 0
            : Math.max(0, Math.min(getSingularityDurationTicks(), aNBT.getInteger("mSingularityModeTicks")));
    }

    // region GTSR 进度显示基础设施（IGTSRProgressProvider）
    // 词条注册/查询全部委托 progressBar；子类机器在构造时调用 registerEntry(...) 注册显示口径

    @Override
    public List<GTSRProgressEntry> getProgressEntries() {
        return progressBar.getProgressEntries();
    }

    @Override
    public boolean hasEntry(String internalKey) {
        return progressBar.hasEntry(internalKey);
    }

    @Override
    public double getEntryValue(String internalKey) {
        return progressBar.getEntryValue(internalKey);
    }

    @Override
    public String getDisplayKey(String internalKey) {
        return progressBar.getDisplayKey(internalKey);
    }

    /** 注册词条（直接实例）；同 internalKey 重复注册后者覆盖 */
    protected final void registerEntry(GTSRProgressEntry entry) {
        progressBar.registerEntry(entry);
    }

    /** 注册词条（默认格式化）：format 为 String.format(Locale.ENGLISH, format, value) 模板 */
    protected final void registerEntry(String internalKey, String displayKey, String format, EnumChatFormatting color,
        DoubleSupplier valueSupplier) {
        registerEntry(GTSRProgressEntry.of(internalKey, displayKey, format, color, valueSupplier));
    }

    /** 注册词条（自定义格式化，如带条件后缀） */
    protected final void registerEntryCustom(String internalKey, String displayKey, EnumChatFormatting color,
        DoubleSupplier valueSupplier, DoubleFunction<String> formatter) {
        registerEntry(GTSRProgressEntry.ofCustom(internalKey, displayKey, color, valueSupplier, formatter));
    }

    // endregion
}
