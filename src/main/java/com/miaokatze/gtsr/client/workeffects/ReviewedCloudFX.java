// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.workeffects;

import net.minecraft.client.particle.EntityFX;
import net.minecraft.world.World;

/** One native cloud sprite following the accepted pressure, drag or cutting trajectory. */
final class ReviewedCloudFX extends EntityFX {

    private final ReviewedExhaust.Puff puff;

    ReviewedCloudFX(World world, ReviewedExhaust.Puff puff) {
        super(world, puff.origin[0], puff.origin[1], puff.origin[2], 0, 0, 0);
        CloudParticleQueue.initializePosition(this);
        this.puff = puff;
        particleMaxAge = puff.lifetime;
        particleAge = -puff.delay;
        particleRed = ((puff.tint >> 16) & 255) / 255f;
        particleGreen = ((puff.tint >> 8) & 255) / 255f;
        particleBlue = (puff.tint & 255) / 255f;
        noClip = true;
        updateAppearance();
    }

    private void updateAppearance() {
        double age = Math.max(0, particleAge) / (double) particleMaxAge;
        double growth = puff.gravity < 0 ? .1 : puff.gravity > 0 ? -.1 : .5 - puff.birthSize;
        particleScale = (float) (5 * puff.scale * (puff.birthSize + growth * age));
        particleAlpha = particleAge < 0 ? 0 : (float) ((1 - age) * .88);
        setParticleTextureIndex(7 - Math.min(7, (int) (age * 8)));
    }

    @Override
    public void onUpdate() {
        prevPosX = posX;
        prevPosY = posY;
        prevPosZ = posZ;
        if (++particleAge >= particleMaxAge) {
            setDead();
            return;
        }
        updateAppearance();
        if (particleAge < 0) return;
        double t = particleAge * .05, glide = puff.gravity < 0 ? (1 - Math.exp(-1.55 * t)) / 1.55 : t;
        double x = puff.velocity[0] * glide + puff.wind[0] * (t - glide);
        double z = puff.velocity[2] * glide + puff.wind[2] * (t - glide);
        double y = puff.gravity < 0 ? puff.velocity[1] * glide + 1.65 * (t - glide)
            : puff.gravity > 0 ? puff.velocity[1] * t - .5 * puff.gravity * t * t
                : .3 * (1 - Math.pow(.96, t * 20)) / .04;
        setPosition(puff.origin[0] + x, puff.origin[1] + y, puff.origin[2] + z);
    }
}
