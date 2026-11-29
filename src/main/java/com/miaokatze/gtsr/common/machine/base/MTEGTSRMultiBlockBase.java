// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleFunction;
import java.util.function.DoubleSupplier;

import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.api.compat.IAdditionalSteamSourceHolder;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressBar;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.api.progress.IGTSRProgressProvider;
import com.miaokatze.gtsr.compat.gtnl.IndependentSteamSupport;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.interfaces.IOutputHatch;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.api.metatileentity.implementations.MTEHatch;

/**
 * GTSR 自有多方块基类：扩展 GT5U MTEEnhancedMultiBlockBase，统一接入 GTSR 进度显示基础设施
 * （IGTSRProgressProvider + 组合 GTSRProgressBar）。Enhanced 直系 GTSR 机器改挂本类后，
 * 子类机器在构造时调用 registerEntry(...) 注册词条，GUI 终端统一渲染。
 * 接口与便捷方法签名与 {@link MTESingularityModeMachineBase} 完全一致（子类统一调用 registerEntry(...)）。
 */
public abstract class MTEGTSRMultiBlockBase<T extends MTEGTSRMultiBlockBase<T>> extends MTEEnhancedMultiBlockBase<T>
    implements IGTSRProgressProvider, IAdditionalSteamSourceHolder {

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

    @Override
    public boolean addInputHatchToMachineList(IGregTechTileEntity tile, int casing) {
        return IndependentSteamSupport.accepts(this) && PipelessSteamSupport.add(this, tile, casing)
            || super.addInputHatchToMachineList(tile, casing);
    }

    /** GTSR 进度显示基础设施：子类机器构造时用 registerEntry(...) 注册词条，GUI 终端统一渲染 */
    protected final GTSRProgressBar progressBar = new GTSRProgressBar();

    @Override
    public List<IOutputHatch> getOutputHatches() {
        return PipelessSteamSupport.restrictVentOutputs(super.getOutputHatches());
    }

    protected MTEGTSRMultiBlockBase(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
    }

    protected MTEGTSRMultiBlockBase(String aName) {
        super(aName);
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
