// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.LongSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.miaokatze.gtsr.common.machine.MTEGearSteamCompressor;

import gregtech.api.metatileentity.implementations.MTEEnhancedMultiBlockBase;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

public class MTEGearSteamCompressorGui extends MTEMultiBlockBaseGui<MTEEnhancedMultiBlockBase<?>> {

    private final MTEGearSteamCompressor compressor;

    private IntSyncValue mCasingTierSync;
    private LongSyncValue mSteamConsumedLastTickSync;
    private LongSyncValue mSuperheatedOutputLastTickSync;
    private LongSyncValue mWaterOutputLastTickSync;

    public MTEGearSteamCompressorGui(MTEEnhancedMultiBlockBase<?> multiblock) {
        super(multiblock);
        this.compressor = (MTEGearSteamCompressor) multiblock;
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        mCasingTierSync = new IntSyncValue(() -> compressor.mCasingTier, val -> compressor.mCasingTier = val);
        mSteamConsumedLastTickSync = new LongSyncValue(
            () -> compressor.mSteamConsumedLastTick,
            val -> compressor.mSteamConsumedLastTick = val);
        mSuperheatedOutputLastTickSync = new LongSyncValue(
            () -> compressor.mSuperheatedOutputLastTick,
            val -> compressor.mSuperheatedOutputLastTick = val);
        mWaterOutputLastTickSync = new LongSyncValue(
            () -> compressor.mWaterOutputLastTick,
            val -> compressor.mWaterOutputLastTick = val);
        syncManager.syncValue("compressorCasingTier", mCasingTierSync);
        syncManager.syncValue("compressorSteamConsumed", mSteamConsumedLastTickSync);
        syncManager.syncValue("compressorSHOutput", mSuperheatedOutputLastTickSync);
        syncManager.syncValue("compressorWaterOutput", mWaterOutputLastTickSync);
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager syncManager, ModularPanel parent) {
        // 蒸汽输入/超热蒸汽输出/水输出数值行已迁移至 GTSRProgressBar 词条系统；等级为文本行保留
        ListWidget<IWidget, ?> list = super.createTerminalTextWidget(syncManager, parent);
        list.child(
            IKey.dynamic(
                () -> EnumChatFormatting.GOLD + StatCollector.translateToLocal("gtsr.gui.gear_compressor.tier")
                    + EnumChatFormatting.GREEN
                    + (mCasingTierSync.getValue() == 2 ? StatCollector.translateToLocal("gtsr.gui.tier.steel")
                        : mCasingTierSync.getValue() == 1 ? StatCollector.translateToLocal("gtsr.gui.tier.bronze")
                            : StatCollector.translateToLocal("gtsr.gui.tier.none")))
                .asWidget()
                .marginBottom(2)
                .fullWidth()
                .setEnabledIf(w -> multiblock.mMachine));
        GTSRProgressBarGuiHelper.appendEntryRows(list, syncManager, compressor);
        return list;
    }
}
