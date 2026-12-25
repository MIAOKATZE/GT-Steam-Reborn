// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.player.EntityPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.client.encounter.BattleCamera;
import com.miaokatze.gtsr.client.encounter.GripInterpolation;

@Mixin(EntityRenderer.class)
public abstract class EncounterCameraMixin {

    // Camera and pick use prevPosY, while world and entity origins use lastTickPosY. Restore both even on render
    // errors.
    @WrapOperation(
        method = "updateCameraAndRender(F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V"),
        require = 1)
    private void gtsr$gripFrame(EntityRenderer renderer, float partial, long time, Operation<Void> original) {
        Minecraft mc = Minecraft.getMinecraft();
        double from = GripInterpolation.previousY(mc);
        if (Double.isNaN(from)) {
            original.call(renderer, partial, time);
            return;
        }
        EntityPlayer p = mc.thePlayer;
        double prev = p.prevPosY, last = p.lastTickPosY;
        try {
            p.prevPosY = p.lastTickPosY = from;
            original.call(renderer, partial, time);
        } finally {
            p.prevPosY = prev;
            p.lastTickPosY = last;
        }
    }

    @Inject(method = "orientCamera(F)V", at = @At("HEAD"), require = 1)
    private void gtsr$battleImpulse(float partial, CallbackInfo ci) {
        BattleCamera.orient(partial);
    }

    // Read GTMD's finished world angle before Angelica captures the projection. Never cancel another return hook.
    @ModifyExpressionValue(
        method = "setupCameraTransform(FI)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;getFOVModifier(FZ)F"),
        require = 1)
    private float gtsr$battleLens(float current, float partial, int pass) {
        return BattleCamera.worldFov(current, partial);
    }
}
