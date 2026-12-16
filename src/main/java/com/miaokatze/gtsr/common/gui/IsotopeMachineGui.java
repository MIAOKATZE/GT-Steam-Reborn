// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.gui;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.layout.Flow;

import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;
import gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui;

/** Keep the selector visible even when StructureLib fills the entire scrollable terminal. */
public abstract class IsotopeMachineGui<T extends MTEMultiBlockBase> extends MTEMultiBlockBaseGui<T> {

    protected IsotopeMachineGui(T machine) {
        super(machine);
    }

    @Override
    protected int getTerminalRowHeight() {
        return super.getTerminalRowHeight() - 18;
    }

    @Override
    protected Flow createPanelGap(ModularPanel parent, PanelSyncManager sync) {
        return Flow.column()
            .fullWidth()
            .height(getTextBoxToInventoryGap() + 18)
            .child(
                settings(sync).size(getTerminalRowWidth(), 18)
                    .paddingLeft(4)
                    .paddingTop(2))
            .child(super.createPanelGap(parent, sync));
    }

    protected abstract Flow settings(PanelSyncManager sync);

    protected TextWidget<?> label(IKey text) {
        return new TextWidget<>(text).size(144, 14)
            .color(0xff252635);
    }
}
