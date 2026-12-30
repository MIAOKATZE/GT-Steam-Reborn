// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.common.critical.CriticalNightClock;
import com.miaokatze.gtsr.main.GTSteamReborn;

/** Applies night gameplay only to the World instance holding the critical dimension claim. */
@Mixin(World.class)
public abstract class MixinWorldCriticalTime {

    @Inject(method = "getWorldTime", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$localTime(CallbackInfoReturnable<Long> cir) {
        World world = (World) (Object) this;
        if (world.isRemote && GTSteamReborn.proxy != null && GTSteamReborn.proxy.isCriticalNightSampling(world)) {
            cir.setReturnValue(GTSteamReborn.proxy.getCriticalNightSampledTime(world));
            return;
        }
        if (!CriticalNightClock.isAnyActive()) return;
        long time = CriticalNightClock.timeOrAbsent(world);
        if (time != CriticalNightClock.TIME_ABSENT) cir.setReturnValue(time);
    }

    @Inject(method = "getCelestialAngle", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$localAngle(float partialTicks, CallbackInfoReturnable<Float> cir) {
        World world = (World) (Object) this;
        if (world.isRemote && GTSteamReborn.proxy != null && GTSteamReborn.proxy.isCriticalNightSampling(world)) {
            cir.setReturnValue(
                GTSteamReborn.proxy.isCriticalNightSamplingMidnight(world) ? .5F
                    : world.provider
                        .calculateCelestialAngle(GTSteamReborn.proxy.getCriticalNightSampledTime(world), partialTicks));
            return;
        }
        if (!CriticalNightClock.isAnyActive()) return;
        long time = CriticalNightClock.timeOrAbsent(world);
        if (time != CriticalNightClock.TIME_ABSENT) cir.setReturnValue(
            CriticalNightClock.isNight(world) ? .5F : world.provider.calculateCelestialAngle(time, partialTicks));
    }

    @Inject(method = "isDaytime", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$night(CallbackInfoReturnable<Boolean> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight((World) (Object) this))
            cir.setReturnValue(false);
    }

    @Inject(method = "calculateSkylightSubtracted", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$darkSky(float partialTicks, CallbackInfoReturnable<Integer> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight((World) (Object) this))
            cir.setReturnValue(12);
    }

    @Inject(method = "getSunBrightnessFactor", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gtsr$noSun(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight((World) (Object) this))
            cir.setReturnValue(0F);
    }

    @Inject(method = "getCurrentMoonPhaseFactor", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$moonlight(CallbackInfoReturnable<Float> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight((World) (Object) this))
            cir.setReturnValue(0F);
    }
}
