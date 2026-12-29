// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.crossmod.bq;

import java.util.Arrays;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.dimension.prosperity.fluid.ProsperityFluidContainers;

import betterquesting.api.utils.BigItemStack;
import betterquesting.api2.client.gui.misc.IGuiRect;
import betterquesting.api2.client.gui.panels.IGuiPanel;
import betterquesting.api2.client.gui.panels.content.PanelFluidSlot;
import betterquesting.api2.client.gui.resources.textures.ItemTexture;
import bq_standard.client.gui.tasks.PanelTaskFluid;
import bq_standard.tasks.TaskFluid;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Keep BQ's fluid slots, mB progress and NEI callbacks intact. Only the icon represents a stack of cells. */
@SideOnly(Side.CLIENT)
public final class BqFluidCellPanel extends PanelTaskFluid {

    public BqFluidCellPanel(IGuiRect rect, TaskFluid task) {
        super(rect, task);
    }

    @Override
    public void initPanel() {
        super.initPanel();
        for (IGuiPanel child : getChildren()) {
            if (!(child instanceof PanelFluidSlot slot)) continue;
            FluidStack fluid = slot.getStoredValue();
            if (fluid == null || fluid.getFluid() == null) continue;
            int count = BqCompat.fullCells(fluid.amount);
            if (count == 0) continue;
            FluidStack unit = fluid.copy();
            unit.amount = 1000;
            ItemStack cell;
            try {
                cell = ProsperityFluidContainers.preferredCell(unit, count);
            } catch (IllegalStateException unavailable) {
                // Some packs restrict what a universal cell can hold. Leave the original fluid visible.
                continue;
            }
            slot.setIcon(new ItemTexture(new BigItemStack(cell), true, true), 1);
            slot.setTooltip(
                Arrays.asList(
                    cell.getDisplayName() + " × " + count,
                    EnumChatFormatting.GRAY + fluid.getLocalizedName() + " " + fluid.amount + " mB"));
        }
    }
}
