// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.ICE;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.smooth;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.renderer.Tessellator;

import org.lwjgl.opengl.GL11;

import com.gtnewhorizon.gtnhlib.client.renderer.shader.ShaderProgram;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;

/** A print of the seated eye, never a second actor or a second set of attacking blades. */
final class ObserverNegative {

    private static final Map<EntityOldEcho, ObserverNegative> PRINTS = new WeakHashMap<>();
    private static final int AT = ObserverClock.contact(ObserverClock.NEGATIVE, 0);
    private final BossPose print = new BossPose();
    private double seen = Double.NEGATIVE_INFINITY;

    static void reset() {
        PRINTS.clear();
    }

    static double separation(double tick) {
        return smooth(tick, 1, AT);
    }

    static void draw(EntityOldEcho eye, RigAsset rig, boolean white, float partial) {
        double tick = eye.getSkillTicks() + (double) partial;
        boolean developing = eye.getSkillId() == ObserverClock.NEGATIVE && tick < AT;
        if (!developing && !white && PRINTS.isEmpty()) return;
        double now = eye.ticksExisted + (double) partial;
        ObserverNegative film = PRINTS.get(eye);
        if (developing || white) {
            if (film == null) {
                film = new ObserverNegative();
                PRINTS.put(eye, film);
            }
            if (white) film.seen = now;
        } else if (film == null) return;
        else if (now - film.seen >= 13 || now < film.seen) {
            PRINTS.remove(eye);
            return;
        }
        double amount = white || !developing ? 1 : separation(tick);
        if (amount <= .01) return;
        try (GlScope scope = new GlScope()) {
            GL11.glTranslated(-33.3 * amount, 20 + 1.53 * Math.sin(now * .1), 0);
            GL11.glRotated(-14 * amount, 0, 1, 0);
            GL11.glScaled(-.84, .84, .84);
            GL11.glTranslated(0, -20, 0);
            if (!white && !developing) {
                scatter(now - film.seen);
                return;
            }
            film.expose(eye, rig, now, amount, white);
        }
    }

    private void expose(EntityOldEcho eye, RigAsset rig, double now, double amount, boolean white) {
        // Reuse the cached model and its existing texture. Keep detached joints on the real attacker only.
        String clip = ObserverClock.clip(ObserverClock.NEGATIVE);
        int phase = eye.getCombatPhase();
        print.begin(clip, now, AT, AT, 0);
        print.sampleObserver(0, AT, phase, 0, eye.rotationPitch, false);
        double form = BossRigMotion.formTick(phase, 0, 0);
        GL11.glDisable(GL11.GL_CULL_FACE);
        boolean shader = TechniqueMaterial.GLASS.bind(now, -amount);
        try {
            rig.render(clip, AT, shader ? 1 : (float) (.64 * amount), form, rig.texture, print);
        } finally {
            if (shader) ShaderProgram.unbind();
        }
        ObserverGlass.setup();
        GL11.glMultMatrix(print.matrix(rig, "pupil", AT, form));
        GL11.glTranslated(0, 20, -18.2);
        GL11.glRotated(-90, 1, 0, 0);
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        color(0x142342, .84 * amount);
        ObserverGlass.sector(0, TAU, 0, 8.7, 0, 56);
        color(white ? 0xf7ffff : ICE, .92 * amount);
        ObserverGlass.sector(0, TAU, 8.3, 8.72, 0, 56);
        for (int i = 0; i < 24; i++) {
            double a = TAU * i / 24 + now * .02;
            ObserverGlass.sector(a, a + .057, 7.4, 8, 0, 1);
        }
        if (white) {
            b.addVertex(-4.8, 0, -1);
            b.addVertex(1.3, 0, 2.9);
            b.addVertex(4.8, 0, 1);
            b.addVertex(-1.3, 0, -2.9);
        }
        b.draw();
    }

    private static void scatter(double age) {
        ObserverGlass.setup();
        double q = age / 13, fade = smooth(q, 1, .32);
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        for (int i = 0; i < 104; i++) {
            double a = i * 2.39996, r = 2 + i % 17 + (7 + i % 13) * q;
            double x = r * Math.cos(a), y = 20 + r * Math.sin(a) - q * q * 17;
            double z = -10 + (i % 7 - 3) * (1.7 + 3.1 * q);
            color(i % 3 == 0 ? 0xf8ffff : ICE, fade);
            ObserverGlass.facet(x, y, z, (1 + i % 4 * .39) * fade, 3.2 * fade, a + q * 4);
        }
        b.draw();
    }
}
