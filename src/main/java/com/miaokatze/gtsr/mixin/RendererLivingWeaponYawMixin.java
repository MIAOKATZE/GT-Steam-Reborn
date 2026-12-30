// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.client.renderer.entity.RendererLivingEntity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.miaokatze.gtsr.client.encounter.GravityView;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** Render-only body basis; vanilla tick/head network state is never written by a render frame. */
@Mixin(RendererLivingEntity.class)
public abstract class RendererLivingWeaponYawMixin {

    @Inject(method = "rotateCorpse(Lnet/minecraft/entity/EntityLivingBase;FFF)V", at = @At("TAIL"), require = 1)
    private void gtsr$upendBody(EntityLivingBase actor, float age, float yaw, float partial, CallbackInfo ci) {
        if (actor instanceof EntityPlayer p) GravityView.body(p, partial);
    }

    @WrapOperation(
        method = "doRender(Lnet/minecraft/entity/EntityLivingBase;DDDFF)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/entity/RendererLivingEntity;interpolateRotation(FFF)F",
            ordinal = 0),
        require = 1)
    private float gtsr$weaponBodyYaw(RendererLivingEntity renderer, float previous, float current, float partial,
        Operation<Float> original, EntityLivingBase entity) {
        if (entity instanceof EntityPlayer && PortableWeapons.kind(((EntityPlayer) entity).getHeldItem()) != null)
            return WeaponPose.yaw((EntityPlayer) entity, partial);
        return original.call(renderer, previous, current, partial);
    }
}
