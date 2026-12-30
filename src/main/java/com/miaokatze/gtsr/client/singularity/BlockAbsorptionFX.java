// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.singularity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Short inward streak at a consumed block, rendered on the vanilla particle sheet. */
@SideOnly(Side.CLIENT)
public final class BlockAbsorptionFX extends EntityFX {

    private static int activeCount;
    private final float brightness;

    private BlockAbsorptionFX(World world, double x, double y, double z, double dx, double dy, double dz, int point,
        float brightness) {
        super(world, x + .08 - .17 * point, y + .18 + .09 * point, z + .06);
        this.brightness = brightness;
        particleMaxAge = 5;
        double speed = (.31 + .08 * point)
            / (particleMaxAge * Math.max(1.0E-4, Math.sqrt(dx * dx + dy * dy + dz * dz)));
        motionX = dx * speed;
        motionY = dy * speed;
        motionZ = dz * speed;
        // EntityFX draws a quad with half-width 0.1 times the particle scale.
        particleScale = .77F - .18F * point;
        particleAlpha = brightness;
        setRBGColorF(.91F, .94F, .96F);
        setParticleTextureIndex(0);
        activeCount++;
    }

    public static void spawnAbsorbScheduled(int fx, int fy, int fz, int tx, int ty, int tz) {
        Minecraft mc = Minecraft.getMinecraft();
        World world = mc.theWorld;
        if (world == null) return;
        mc.func_152344_a(() -> {
            if (world != mc.theWorld || mc.renderViewEntity == null
                || mc.renderViewEntity.getDistanceSq(fx + .5, fy + .5, fz + .5) > 32 * 32
                || !world.blockExists(tx, ty, tz)) return;
            if (!(world.getTileEntity(tx, ty, tz) instanceof TileRunawaySingularity node)
                || node.getType() == TileRunawaySingularity.SingularityType.STABLE) return;
            float brightness = node.visual()
                .absorption();
            if (brightness <= 0) return;
            int count = node.isRogue() ? 2 : 1;
            for (int i = 0; i < count && activeCount < 384; i++) {
                mc.effectRenderer.addEffect(
                    new BlockAbsorptionFX(world, fx + .5, fy + .5, fz + .5, tx - fx, ty - fy, tz - fz, i, brightness));
            }
        });
    }

    @Override
    public void setDead() {
        if (!isDead) activeCount--;
        super.setDead();
    }

    @Override
    public void onUpdate() {
        prevPosX = posX;
        prevPosY = posY;
        prevPosZ = posZ;
        posX += motionX;
        posY += motionY;
        posZ += motionZ;
        particleScale *= .92F;
        float phase = (float) ++particleAge / particleMaxAge;
        particleAlpha = brightness * (1 - phase * phase * (3 - 2 * phase));
        setParticleTextureIndex(Math.min(5, (int) (phase * 7)));
        if (particleAge >= particleMaxAge) setDead();
    }
}
