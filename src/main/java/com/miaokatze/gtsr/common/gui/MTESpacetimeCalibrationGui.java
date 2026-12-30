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
import com.miaokatze.gtsr.common.machine.MTESpacetimeCalibration;
import com.miaokatze.gtsr.common.machine.SpacetimeProduction;

import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/** Utility status uses server-owned sync values, independently of the recipe progress timer. */
public final class MTESpacetimeCalibrationGui extends MTEMultiBlockBaseGui<MTESpacetimeCalibration> {

    private static final String PREFIX = "gtsr.spacetime.gui.";
    private static final String[] STATES = { "idle", "preheating", "calibrated", "structure", "maintenance", "power",
        "disabled", "blocked", "producing", "output", "selection" };
    private IntSyncValue state, progress;
    private LongSyncValue setting;
    private LongSyncValue cost, input;
    private IntSyncValue output;

    public MTESpacetimeCalibrationGui(MTESpacetimeCalibration multiblock) {
        super(multiblock);
    }

    @Override
    protected void registerSyncValues(PanelSyncManager syncManager) {
        super.registerSyncValues(syncManager);
        setting = new LongSyncValue(multiblock::setting);
        syncManager.syncValue("spacetime.setting", setting);
        state = new IntSyncValue(multiblock::getStateForGui);
        progress = new IntSyncValue(multiblock::getPreheatTicksForGui);
        cost = new LongSyncValue(multiblock::getEnergyCostForGui);
        input = new LongSyncValue(multiblock::availablePower);
        output = new IntSyncValue(multiblock::getProductionForGui);
        syncManager.syncValue("spacetime.input", input);
        syncManager.syncValue("spacetime.output", output);
        syncManager.syncValue("spacetime.state", state);
        syncManager.syncValue("spacetime.progress", progress);
        syncManager.syncValue("spacetime.cost", cost);
    }

    @Override
    protected ListWidget<IWidget, ?> createTerminalTextWidget(PanelSyncManager syncManager, ModularPanel parent) {
        ListWidget<IWidget, ?> list = super.createTerminalTextWidget(syncManager, parent);
        list.child(
            IKey.dynamic(() -> line("status", statusText()))
                .asWidget()
                .marginBottom(2)
                .fullWidth());
        list.child(
            IKey.dynamic(
                () -> SpacetimeProduction.producing(setting.getLongValue())
                    ? line(
                        "selected",
                        Integer.toString(Long.bitCount(setting.getLongValue() & SpacetimeProduction.ALL)))
                    : line(
                        "preheat",
                        String.format("%.1f / 30 s (%d%%)", progress.getValue() / 20.0, progress.getValue() / 6)))
                .asWidget()
                .marginBottom(2)
                .fullWidth());
        list.child(
            IKey.dynamic(() -> line("cost", cost.getValue() + " EU/t"))
                .asWidget()
                .marginBottom(2)
                .fullWidth());
        list.child(
            IKey.dynamic(() -> throughput(true))
                .asWidget()
                .fullWidth()
                .setEnabledIf(widget -> SpacetimeProduction.producing(setting.getLongValue())));
        list.child(
            IKey.dynamic(() -> throughput(false))
                .asWidget()
                .fullWidth()
                .setEnabledIf(widget -> SpacetimeProduction.producing(setting.getLongValue())));
        list.child(
            IKey.lang(PREFIX + "hint")
                .asWidget()
                .marginBottom(2)
                .fullWidth());
        return list;
    }

    private long ratedSetting = -1, ratedPower = -1;
    private int ratedLitres;

    private String throughput(boolean actual) {
        long mode = setting.getLongValue();
        if (mode != ratedSetting || ratedPower != input.getLongValue()) {
            ratedSetting = mode;
            ratedPower = input.getLongValue();
            ratedLitres = SpacetimeProduction.rated(mode, ratedPower).litres;
        }
        long total = SpacetimeProduction.totalPerSecond(mode, actual ? output.getValue() : ratedLitres);
        return line(actual ? "actual" : "target", total + " L/s");
    }

    private String statusText() {
        int value = Math.max(0, Math.min(STATES.length - 1, state.getValue()));
        EnumChatFormatting color = value == 2 || value == 8 ? EnumChatFormatting.GREEN
            : value == 1 ? EnumChatFormatting.AQUA : value >= 3 ? EnumChatFormatting.RED : EnumChatFormatting.WHITE;
        return color + stateText(value);
    }

    static String stateText(int state) {
        return StatCollector.translateToLocal(PREFIX + STATES[Math.max(0, Math.min(STATES.length - 1, state))]);
    }

    private static String line(String key, String value) {
        return EnumChatFormatting.YELLOW + StatCollector.translateToLocal(PREFIX + key)
            + " "
            + EnumChatFormatting.WHITE
            + value;
    }
}
