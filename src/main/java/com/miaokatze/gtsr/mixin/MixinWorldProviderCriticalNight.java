// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import net.minecraft.world.WorldProvider;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.miaokatze.gtsr.common.critical.CriticalNightClock;
import com.miaokatze.gtsr.main.GTSteamReborn;

/** Provider callers must observe the same night as World callers. */
@Mixin(WorldProvider.class)
public abstract class MixinWorldProviderCriticalNight {

    @Inject(method = "isDaytime", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gtsr$night(CallbackInfoReturnable<Boolean> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight(((WorldProvider) (Object) this).worldObj))
            cir.setReturnValue(false);
    }

    @Inject(method = "getSunBrightnessFactor", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gtsr$noSun(float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight(((WorldProvider) (Object) this).worldObj))
            cir.setReturnValue(0F);
    }

    @Inject(method = "calculateCelestialAngle", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$midnight(long time, float partialTicks, CallbackInfoReturnable<Float> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight(((WorldProvider) (Object) this).worldObj))
            cir.setReturnValue(.5F);
    }

    @Inject(method = "getCurrentMoonPhaseFactor", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gtsr$moonlight(CallbackInfoReturnable<Float> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight(((WorldProvider) (Object) this).worldObj))
            cir.setReturnValue(0F);
    }

    @Inject(method = "getMoonPhase", at = @At("HEAD"), cancellable = true, require = 1)
    private void gtsr$newMoon(long time, CallbackInfoReturnable<Integer> cir) {
        if (CriticalNightClock.isAnyActive() && CriticalNightClock.isNight(((WorldProvider) (Object) this).worldObj))
            cir.setReturnValue(4);
    }

    @Inject(method = "getWorldTime", at = @At("HEAD"), cancellable = true, require = 1, remap = false)
    private void gtsr$time(CallbackInfoReturnable<Long> cir) {
        net.minecraft.world.World world = ((WorldProvider) (Object) this).worldObj;
        if (world != null && world.isRemote
            && GTSteamReborn.proxy != null
            && GTSteamReborn.proxy.isCriticalNightSampling(world)) {
            cir.setReturnValue(GTSteamReborn.proxy.getCriticalNightSampledTime(world));
            return;
        }
        if (!CriticalNightClock.isAnyActive()) return;
        long time = CriticalNightClock.timeOrAbsent(world);
        if (time != CriticalNightClock.TIME_ABSENT) cir.setReturnValue(time);
    }
}
