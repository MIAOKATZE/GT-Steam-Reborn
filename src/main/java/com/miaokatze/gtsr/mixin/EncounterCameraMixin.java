// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;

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

    // Camera and pick use prevPos, while world and entity origins use lastTickPos. Restore both on render errors.
    @WrapOperation(
        method = "updateCameraAndRender(F)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/EntityRenderer;renderWorld(FJ)V"),
        require = 1)
    private void gtsr$gripFrame(EntityRenderer renderer, float partial, long time, Operation<Void> original) {
        Minecraft mc = Minecraft.getMinecraft();
        Vec3 from = GripInterpolation.previous(mc);
        if (from == null) {
            original.call(renderer, partial, time);
            return;
        }
        EntityPlayer p = mc.thePlayer;
        double px = p.prevPosX, py = p.prevPosY, pz = p.prevPosZ;
        double lx = p.lastTickPosX, ly = p.lastTickPosY, lz = p.lastTickPosZ;
        try {
            p.prevPosX = p.lastTickPosX = from.xCoord;
            p.prevPosY = p.lastTickPosY = from.yCoord;
            p.prevPosZ = p.lastTickPosZ = from.zCoord;
            original.call(renderer, partial, time);
        } finally {
            p.prevPosX = px;
            p.prevPosY = py;
            p.prevPosZ = pz;
            p.lastTickPosX = lx;
            p.lastTickPosY = ly;
            p.lastTickPosZ = lz;
        }
    }

    @Inject(method = "orientCamera(F)V", at = @At("HEAD"), require = 1)
    private void gtsr$battleImpulse(float partial, CallbackInfo ci) {
        BattleCamera.orient(partial);
    }

    @Inject(method = "orientCamera(F)V", at = @At("RETURN"), require = 1)
    private void gtsr$gravityEye(float partial, CallbackInfo ci) {
        BattleCamera.finishOrientation();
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
