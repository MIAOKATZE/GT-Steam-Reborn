// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.gui;

import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.miaokatze.gtsr.common.api.progress.IGTSRProgressProvider;
import com.miaokatze.gtsr.common.machine.MTESteamFluidDrill;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;

import gregtech.common.gui.modularui.multiblock.base.MTESteamMultiBlockBaseGui;
import gtPlusPlus.xmod.gregtech.api.metatileentity.implementations.base.MTESteamMultiBlockBase;

public class MTESteamFluidDrillGui extends MTESteamMultiBlockBaseGui {

    public MTESteamFluidDrillGui(MTESteamMultiBlockBase<?> multiblock) {
        super(multiblock);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        com.miaokatze.gtsr.common.machine.MTESteamFluidDrill machine = (com.miaokatze.gtsr.common.machine.MTESteamFluidDrill) multiblock;
        syncManager.syncValue("gtsr.tier", new IntSyncValue(() -> machine.mSetTier));
        syncManager.syncValue("gtsr.outputMode", new IntSyncValue(() -> machine.mOutputMode));
        syncManager.syncValue("gtsr.drillSteamType", new IntSyncValue(machine::displayedFuelIndex));
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager syncManager, ModularPanel parent) {
        IntSyncValue tierSyncer = syncManager.findSyncHandler("gtsr.tier", IntSyncValue.class);
        IntSyncValue steamTypeSyncer = syncManager.findSyncHandler("gtsr.drillSteamType", IntSyncValue.class);
        IntSyncValue modeSyncer = syncManager.findSyncHandler("gtsr.outputMode", IntSyncValue.class);

        ListWidget<IWidget, ?> list = super.createTerminalTextWidget(syncManager, parent);
        list.child(IKey.dynamic(() -> {
            String tierText = OrdinarySteamMaterials.displayName(tierSyncer.getValue());
            return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.tier")
                + EnumChatFormatting.GOLD
                + tierText;
        })
            .asWidget()
            .marginBottom(2)
            .fullWidth())
            .child(IKey.dynamic(() -> {
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.steam_type")
                    + EnumChatFormatting.YELLOW
                    + MTESteamFluidDrill.displayedFuelName(steamTypeSyncer.getValue());
            })
                .asWidget()
                .marginBottom(2)
                .fullWidth())
            .child(IKey.dynamic(() -> {
                com.miaokatze.gtsr.common.machine.MTESteamFluidDrill machine = (com.miaokatze.gtsr.common.machine.MTESteamFluidDrill) multiblock;
                return EnumChatFormatting.YELLOW + StatCollector.translateToLocal("gtsr.gui.fluid_drill.output_mode")
                    + EnumChatFormatting.LIGHT_PURPLE
                    + machine.getOutputModeDisplayName(modeSyncer.getValue());
            })
                .asWidget()
                .marginBottom(2)
                .fullWidth());
        GTSRProgressBarGuiHelper.appendEntryRows(list, syncManager, (IGTSRProgressProvider) multiblock);
        return list;
    }
}
