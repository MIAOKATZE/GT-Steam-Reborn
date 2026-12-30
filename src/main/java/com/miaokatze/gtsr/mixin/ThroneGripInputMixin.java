// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.miaokatze.gtsr.client.encounter.CourtStasisView;
import com.miaokatze.gtsr.client.encounter.GravityView;

@Mixin(EntityPlayerSP.class)
public abstract class ThroneGripInputMixin {

    // Vanilla has copied movement input and updated the view arms. The jump and travel steps still lie ahead.
    @Inject(method = "updateEntityActionState()V", at = @At("RETURN"), require = 1)
    private void gtsr$holdAtServerPosition(CallbackInfo ci) {
        EntityPlayerSP player = (EntityPlayerSP) (Object) this;
        if (player != Minecraft.getMinecraft().thePlayer) return;
        if (CourtStasisView.restrain(player)) return;
        if (!GravityView.held(player)) {
            GravityView.drift(player);
            return;
        }
        player.moveForward = player.moveStrafing = 0;
        player.setJumping(false);
        // Travel applies gravity after moving. Discard that velocity before the next move can trigger a correction.
        player.motionX = player.motionY = player.motionZ = 0;
        player.fallDistance = 0;
    }
}
