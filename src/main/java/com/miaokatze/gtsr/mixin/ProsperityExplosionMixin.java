// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import net.minecraft.world.Explosion;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;

/** Also covers IC2 PointExplosion, which populates its block list without Forge's Detonate event. */
@Mixin(Explosion.class)
public abstract class ProsperityExplosionMixin {

    @Shadow
    private World worldObj;

    @Inject(method = "doExplosionB", at = @At("HEAD"), require = 1)
    private void gtsr$protectRuins(boolean particles, CallbackInfo ci) {
        if (!(worldObj.provider instanceof WorldProviderProsperityRuins)) return;
        Explosion blast = (Explosion) (Object) this;
        blast.affectedBlockPositions.clear();
        blast.isFlaming = false;
    }
}
