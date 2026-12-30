// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.miaokatze.gtsr.client.machinevisual.MachineVisualVisibility;

/** Vanilla display lists become visible synchronously when updateRenderer returns. */
@Mixin(WorldRenderer.class)
public abstract class WorldRendererMachineVisualMixin {

    @Shadow
    public World worldObj;
    @Shadow
    public int posX, posY, posZ;
    @Shadow
    public boolean needsUpdate;

    @Inject(method = "setDontDraw", at = @At("RETURN"), require = 1)
    private void gtsr$releaseDisplayLists(CallbackInfo callback) {
        MachineVisualVisibility.vanillaDisposed(worldObj, this);
    }

    @WrapMethod(method = "updateRenderer")
    private void gtsr$compileMachineMasks(EntityLivingBase viewer, Operation<Void> original) {
        if (!needsUpdate) {
            original.call(viewer);
            return;
        }
        boolean complete = false;
        try {
            MachineVisualVisibility.beginSection(this, worldObj, this, posX, posY, posZ);
            MachineVisualVisibility.beginBuild(this, worldObj);
            original.call(viewer);
            MachineVisualVisibility.finishBuild(this, this);
            MachineVisualVisibility.uploadedSection(this, this, posX, posY, posZ, false);
            complete = true;
        } finally {
            MachineVisualVisibility.endBuild();
            if (!complete) MachineVisualVisibility.finishBuild(this, null);
        }
    }
}
