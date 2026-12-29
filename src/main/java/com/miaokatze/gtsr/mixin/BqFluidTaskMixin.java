// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import java.util.Map;
import java.util.UUID;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.crossmod.bq.BqCompat;
import com.miaokatze.gtsr.crossmod.bq.BqFluidCellPanel;

import betterquesting.api.questing.IQuest;
import betterquesting.api2.client.gui.misc.IGuiRect;
import betterquesting.api2.client.gui.panels.IGuiPanel;
import bq_standard.tasks.TaskFluid;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

@SideOnly(Side.CLIENT)
@Mixin(value = TaskFluid.class, remap = false)
public abstract class BqFluidTaskMixin {

    @Inject(method = "getTaskGui", at = @At("HEAD"), cancellable = true, require = 0)
    private void gtsr$showFluidCells(IGuiRect rect, Map.Entry<UUID, IQuest> quest,
        CallbackInfoReturnable<IGuiPanel> ci) {
        TaskFluid task = (TaskFluid) (Object) this;
        if (quest != null && BqCompat.showCellIcons(quest.getKey(), task.consume, task.autoConsume))
            ci.setReturnValue(new BqFluidCellPanel(rect, task));
    }
}
