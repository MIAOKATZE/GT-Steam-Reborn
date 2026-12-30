// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.util.ResourceLocation;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile;
import com.miaokatze.miaokatzecore.client.render.MatrixAttributeScope;

/** Solid voxel core with translucent rotating satellites; no frame-owned particle emissions. */
public final class EchoProjectileRenderer extends Render {

    private static final HiveMortar MORTAR = new HiveMortar();
    private static final ResourceLocation RUNES = new ResourceLocation("gtsr", "textures/fx/rune_glyphs.png");
    static final int STATE = GL11.GL_ENABLE_BIT | GL11.GL_CURRENT_BIT
        | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT
        | GL11.GL_LINE_BIT
        | GL11.GL_LIGHTING_BIT
        | GL11.GL_TEXTURE_BIT;
    private final Matrix4d frame = new Matrix4d();
    private final Vector3d point = new Vector3d();
    private static final float[][] COLORS = { { .95F, .48F, .16F }, { .7F, .3F, .95F }, { 1F, .7F, .2F },
        { .7F, .25F, .95F } };

    @Override
    public void doRender(Entity entity, double x, double y, double z, float yaw, float partial) {
        EchoCombatProjectile bolt = (EchoCombatProjectile) entity;
        if (bolt.hasExploded()) return;
        float[] c = COLORS[Math.max(0, Math.min(3, bolt.getPalette()))];
        // These immediate quads never change a texture matrix. Popping the lightmap matrix would
        // force Angelica to flush queued entity parts even if that matrix was never modified.
        int mode = GL11.glGetInteger(GL11.GL_MATRIX_MODE);
        if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(GL11.GL_MODELVIEW);
        try (MatrixAttributeScope scope = new MatrixAttributeScope(STATE)) {
            GL11.glTranslated(x, y, z);
            FineRuneRenderer.unlit();
            double age = entity.ticksExisted + partial;
            GL11.glPushMatrix();
            try {
                GL11.glRotated(age * 7, 1, 1, 0);
                FineRuneRenderer.voxel(0, 0, 0, .16, c[0], c[1], c[2], .88F, true);
            } finally {
                GL11.glPopMatrix();
            }
            orbit(age * 5, c);
        } finally {
            if (mode != GL11.GL_MODELVIEW) GL11.glMatrixMode(mode);
        }
    }

    private void orbit(double time, float[] c) {
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE);
        for (int layer = 0; layer < 2; layer++) {
            GL11.glPushMatrix();
            try {
                GL11.glRotated(layer == 0 ? 12 : -46, 1, 0, 0);
                GL11.glRotated(time * (layer == 0 ? .65 : -.85), 0, 1, 0);
                GL11.glColor4f(c[0], c[1], c[2], .68F * .14F);
                FineRuneRenderer.arc(.28 + layer * .055, .025, 0, time, layer, 1);
                GL11.glColor4f(c[0], c[1], c[2], .68F * .65F);
                FineRuneRenderer.arc(.28 + layer * .055, .006, 0, time, layer, 1);
            } finally {
                GL11.glPopMatrix();
            }
        }
        // The four glyphs and their soft surrounds share a single atlas draw.
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        bindTexture(RUNES);
        GL11.glBegin(GL11.GL_QUADS);
        try {
            for (int i = 0; i < 4; i++) {
                float alpha = satellite(frame, time, i);
                GL11.glColor4f(c[0], c[1], c[2], alpha * .21F);
                glyph(i, .15, .2);
                GL11.glColor4f(c[0], c[1], c[2], alpha);
                glyph(i, .1, .145);
            }
        } finally {
            GL11.glEnd();
        }
    }

    static float satellite(Matrix4d frame, double time, int i) {
        double angle = i * Math.PI * .5 + time * .011;
        frame.translation(Math.cos(angle) * .28, Math.sin(time * .07 + i * 1.7) * .0474, Math.sin(angle) * .28)
            .rotateY(Math.PI * .5 - angle)
            .rotateZ(Math.toRadians(Math.sin(time * .025 + i) * 7));
        return .68F * (float) (.78 + .22 * Math.sin(time * .075 + i));
    }

    private void glyph(int i, double width, double height) {
        for (int corner = 0; corner < 4; corner++) {
            boolean right = corner == 1 || corner == 2;
            frame.transformPosition(right ? width : -width, corner < 2 ? -height : height, 0, point);
            GL11.glTexCoord2d((i + (right ? 1 : 0)) * .125, corner < 2 ? 1 : 0);
            GL11.glVertex3d(point.x, point.y, point.z);
        }
    }

    /** The telegraph owns the parabolic flight. Only a confirmed impact releases the shell. */
    public static int mortar(CombatGeometry g, int beat, double tick, boolean impact, boolean compact, int budget) {
        return MORTAR.draw(g, beat, tick, impact, compact, budget);
    }

    @Override
    protected ResourceLocation getEntityTexture(Entity entity) {
        return RUNES;
    }
}
