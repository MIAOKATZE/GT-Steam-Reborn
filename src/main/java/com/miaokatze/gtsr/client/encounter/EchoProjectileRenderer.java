// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;

/** Solid voxel core with translucent rotating satellites; no frame-owned particle emissions. */
public final class EchoProjectileRenderer extends Render {

    private static final HiveMortar MORTAR = new HiveMortar();
    private static final float[][] COLORS = { { .95F, .48F, .16F }, { .7F, .3F, .95F }, { 1F, .7F, .2F },
        { .7F, .25F, .95F } };

    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        if (((EchoCombatProjectile) entity).hasExploded()) return;
        float[] c = COLORS[Math.max(0, Math.min(3, ((EchoCombatProjectile) entity).getPalette()))];
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(x, y, z);
            FineRuneRenderer.unlit();
            double age = entity.ticksExisted + partial;
            if (((EchoCombatProjectile) entity).isHiveSpore()) {
                spore(
                    entity.motionX,
                    entity.motionY,
                    entity.motionZ,
                    x - ActiveRenderInfo.objectX,
                    y - ActiveRenderInfo.objectY,
                    z - ActiveRenderInfo.objectZ,
                    age);
                return;
            }
            try (GlScope core = new GlScope()) {
                GL11.glRotated(age * 7, 1, 1, 0);
                FineRuneRenderer.voxel(0, 0, 0, .16, c[0], c[1], c[2], .88F, true);
            }
            FineRuneRenderer.orbit(.28, age * 5, 4, c[0], c[1], c[2], .68F, .03);
        }
    }

    /** The telegraph owns the parabolic flight. Only a confirmed impact releases the shell. */
    public static int mortar(CombatGeometry g, int beat, double tick, boolean impact, boolean compact, int budget) {
        return MORTAR.draw(g, beat, tick, impact, compact, budget);
    }

    private static void spore(double mx, double my, double mz, double x, double y, double z, double age) {
        double distance = Math.sqrt(x * x + y * y + z * z);
        double alpha = Math.min(1, (distance - .45) / 1.35);
        if (alpha <= 0) return;
        double horizontal = Math.hypot(mx, mz);
        double speed = Math.hypot(horizontal, my);
        double trail = speed * Math.min(1.6, age);
        GL11.glRotated(Math.toDegrees(Math.atan2(mx, mz)), 0, 1, 0);
        GL11.glRotated(-Math.toDegrees(Math.atan2(my, horizontal)), 1, 0, 0);
        GL11.glRotated(age * 12, 0, 0, 1);
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glBegin(GL11.GL_TRIANGLES);
        try {
            for (int i = 0; i < 6; i++) {
                double a = i * Math.PI / 3, b = (i + 1) * Math.PI / 3;
                double ax = .18 * Math.cos(a), ay = .18 * Math.sin(a);
                double bx = .18 * Math.cos(b), by = .18 * Math.sin(b);
                GL11.glColor4d(1, .91, .61, alpha);
                GL11.glVertex3d(0, 0, .29);
                GL11.glColor4d(.92, .52, .23, alpha);
                GL11.glVertex3d(ax, ay, 0);
                GL11.glColor4d(.53, .36, .51, alpha);
                GL11.glVertex3d(bx, by, 0);
                GL11.glColor4d(.48, .37, .49, alpha);
                GL11.glVertex3d(ax, ay, 0);
                GL11.glColor4d(.88, .65, .43, alpha);
                GL11.glVertex3d(bx, by, 0);
                GL11.glVertex3d(0, 0, -.23);
                if ((i & 1) == 0 && trail > .23) {
                    GL11.glColor4d(.57, .92, .92, .62 * alpha);
                    GL11.glVertex3d(ax, ay, 0);
                    GL11.glVertex3d(.46 * ax, .46 * ay, -.13);
                    GL11.glColor4d(.63, .42, .67, 0);
                    GL11.glVertex3d(.38 * ax, .38 * ay, -trail);
                }
            }
        } finally {
            GL11.glEnd();
        }
    }

    protected ResourceLocation getEntityTexture(Entity entity) {
        return null;
    }
}
