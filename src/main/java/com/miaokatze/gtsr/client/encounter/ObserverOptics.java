// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static com.miaokatze.gtsr.client.encounter.ObserverGlass.INK;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.PEARL;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.TAU;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.color;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.sector;
import static com.miaokatze.gtsr.client.encounter.ObserverGlass.smooth;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.client.renderer.Tessellator;

import org.joml.Matrix4d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Coloured inlays on two real bones. A reflected shot has a white pupil. Reverse film draws green light inward. */
@SideOnly(Side.CLIENT)
final class ObserverOptics {

    private static final int HONEY = 0xeab678, JADE = 0x8ae8bf;
    private static final Map<EntityOldEcho, Ripple> INGRESS = new WeakHashMap<>();

    private static final class Ripple {

        int code;
        double last = Double.NEGATIVE_INFINITY, angle;

        Ripple(EntityOldEcho eye) {
            code = eye.getDataWatcher()
                .getWatchableObjectInt(16) >>> 8;
        }
    }

    private ObserverOptics() {}

    static void reset() {
        INGRESS.clear();
        ObserverNegative.reset();
    }

    /** Freeze the incoming direction in the turning iris at contact, including the height of the shooter. */
    static double bearing(int flags, float facing, Matrix4d iris) {
        double a = (flags >>> 8 & 255) * Math.PI / 128 + Math.toRadians(facing);
        double b = (byte) (flags >>> 16) * Math.PI / 128;
        double x = -Math.sin(a) * Math.cos(b), y = Math.sin(b), z = -Math.cos(a) * Math.cos(b);
        double across = iris.m00() * x + iris.m01() * y + iris.m02() * z;
        double up = iris.m10() * x + iris.m11() * y + iris.m12() * z;
        return across * across + up * up < .004 ? Math.PI : Math.atan2(across, up);
    }

    static void draw(EntityOldEcho eye, RigAsset rig, float partial) {
        if (!eye.isEntityAlive() || eye.awakening() || SingularityShaderCompat.isRenderingShadowPass()) return;
        BossPose pose = BossPose.recent(eye, partial);
        if (pose == null) return;
        Matrix4d iris = pose.observerJoint("aperture"), pupil = pose.observerJoint("pupil");
        if (iris == null || pupil == null) return;
        int status = eye.getDataWatcher()
            .getWatchableObjectInt(16);
        boolean white = (status & ObserverCombat.WHITE) != 0, reverse = (status & ObserverCombat.REVERSED) != 0;
        boolean guard = (status & ObserverCombat.SKIPPING) != 0;
        double now = eye.ticksExisted + (double) partial;
        ObserverNegative.draw(eye, rig, white, partial);
        double inward = 0, angle = 0, age = Double.POSITIVE_INFINITY;
        if (reverse) {
            Ripple r = INGRESS.computeIfAbsent(eye, Ripple::new);
            if (r.code != status >>> 8) {
                r.code = status >>> 8;
                r.last = now;
                r.angle = bearing(status, pose.facing(), iris);
            }
            age = now - r.last;
            inward = smooth(age, 18, 4);
            angle = r.angle;
        } else if (!INGRESS.isEmpty()) INGRESS.remove(eye);
        try (GlScope scope = new GlScope()) {
            ObserverGlass.setup();
            GL11.glPushMatrix();
            try {
                GL11.glMultMatrix(pose.matrix(iris));
                GL11.glTranslated(0, 20, -9.11);
                GL11.glRotated(-90, 1, 0, 0);
                if (eye.getSkillId() == ObserverClock.ECLIPSE) ObserverEclipse.lens(eye.getSkillTicks() + partial);
                rim(angle, eye, guard, white, reverse, inward, partial);
            } finally {
                GL11.glPopMatrix();
            }
            if (guard) {
                GL11.glPushMatrix();
                try {
                    GL11.glMultMatrix(pose.matrix(iris));
                    GL11.glTranslated(0, 20, -20.8);
                    GL11.glRotated(-90, 1, 0, 0);
                    guard(now, eye.hurtTime > 0 && !reverse ? eye.maxHurtTime - eye.hurtTime + partial : 20);
                } finally {
                    GL11.glPopMatrix();
                }
            }
            boolean eclipse = eye.getSkillId() == ObserverClock.ECLIPSE;
            if (!white && !reverse && !eclipse) return;
            GL11.glMultMatrix(pose.matrix(pupil));
            // Local front changes sides when the pupil flips around z = -12.6.
            GL11.glTranslated(0, 20, reverse ? -7.42 : -17.8);
            GL11.glRotated(-90, 1, 0, 0);
            if (eclipse) {
                ObserverEclipse.glint(eye.getSkillTicks() + partial);
                if (!white && !reverse) return;
            }
            Tessellator b = Tessellator.instance;
            b.startDrawingQuads();
            color(INK, .92);
            sector(0, TAU, 0, 3.08, 0, 48);
            color(white ? 0xf6fcff : JADE, white ? 1 : .82);
            sector(0, TAU, white ? 0 : 1.6 - inward, 2.73, 0, 48);
            if (white) {
                color(0xa2d2ef, .5);
                sector(0, TAU, 2.31, 2.55, 0, 40);
                color(INK, .95);
                ObserverGlass.strip(0, -2.1, 0, 2.1, .23, 0);
            } else {
                color(PEARL, .87);
                for (int i = 0; i < 6; i++) {
                    double phase = i * TAU / 6;
                    sector(phase - .27, phase + .27, 1.62, 1.76, 0, 5);
                }
            }
            if (reverse) {
                color(0x70ecb0, .62);
                b.addVertex(-5.7, 0, -.85);
                b.addVertex(1.27, 0, 3.43);
                b.addVertex(5.7, 0, .85);
                b.addVertex(-1.27, 0, -3.43);
                color(0x0d302d, .95);
                ObserverGlass.strip(0, -1.72, 0, 1.72, .29, 0);
                if (inward > 0) {
                    double span = (.53 + .47 * smooth(age, 0, 3)) * inward;
                    cracks(angle, span * 6.2, inward);
                    color(0xc1ffdd, .93 * Math.sin(inward * Math.PI));
                    sector(0, TAU, 6.3 * inward, 6.3 * inward + .18, 0, 48);
                    for (int i = 0; i < 13; i++) {
                        double a = i * 2.39996 + angle + .72 * inward;
                        double r = (4.7 + 1.22 * Math.sin(i * 3.77)) * inward;
                        color(JADE, inward);
                        ObserverGlass.strip(
                            r * Math.sin(a),
                            r * Math.cos(a),
                            (r + .81) * Math.sin(a + .07),
                            (r + .81) * Math.cos(a + .07),
                            .18 * inward,
                            0);
                    }
                }
            }
            b.draw();
        }
    }

    /** Hit the guard as one octagonal plate. Its pressure front moves outward, opposite to a repair. */
    private static void guard(double now, double age) {
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        double rip = smooth(age, 12, 4);
        for (int i = 0; i < 8; i++) {
            double a = (i - .5) * TAU / 8, end = a + TAU / 8;
            double glint = .5 + .5 * Math.cos(2 * a + now * .15);
            color(HONEY, .024 + .066 * glint);
            sector(a, end, 0, 13.5, 0, 1);
            color(0xffba62, .94);
            sector(a, end, 13.23, 13.5, 0, 1);
            color(PEARL, .39 + .54 * glint);
            sector(a, end, 11.9, 12.01, 0, 1);
            ObserverGlass.strip(6 * Math.sin(a), 6 * Math.cos(a), 13.5 * Math.sin(a), 13.5 * Math.cos(a), .045, 0);
            if (rip > 0) {
                double r = 13 * smooth(age, 0, 10);
                color(PEARL, rip * .61);
                sector(a, end, r, r + .43, 0, 1);
            }
        }
        if (rip > 0) cracks(.6, 8.6 * (.4 + .6 * smooth(age, 0, 4)), rip);
        b.draw();
    }

    private static void cracks(double turn, double radius, double alpha) {
        for (int i = 0; i < 7; i++) {
            double a = turn + i * TAU / 7;
            double length = radius * (.76 + .24 * Math.sin(5 * i + .5));
            double x = 0, z = 0;
            for (int k = 1; k <= 6; k++) {
                double r = length * k / 6;
                double da = a + .113 * Math.sin(i * 7 + k * 3.76);
                double u = r * Math.sin(da), v = r * Math.cos(da);
                color(HONEY, alpha * .42);
                ObserverGlass.strip(x, z, u, v, .28, 0);
                color(0xffefac, alpha);
                ObserverGlass.strip(x, z, u, v, .156 - .018 * k, 0);
                x = u;
                z = v;
            }
        }
    }

    /** One exposure, one impact. The nine ports chant in unison; echoes never imply extra hits. */
    static double accent(int skill, double t) {
        if (t <= 0 || t >= ObserverClock.end(skill)) return 0;
        if (ObserverClock.causal(skill)) {
            double age = t - ObserverClock.contact(skill, 0) - ObserverClock.AFTER;
            return smooth(age, 0, 3) * smooth(age, 25, 8);
        }
        if (skill == ObserverClock.SKIP) return ObserverMotion.afterimage(t);
        if (skill == ObserverClock.EXPOSURE || skill == ObserverClock.VOLLEY) {
            double value = 0;
            for (int i = 0; i < ObserverClock.count(skill, 4); i++) {
                double age = t - ObserverClock.contact(skill, i);
                value = Math.max(value, smooth(age, -14, 0) * smooth(age, 7, 0));
            }
            return value;
        }
        if (skill == ObserverClock.GAZE)
            return smooth(t, 40, 50) * smooth(t, 85, 80) + smooth(t, 89, 96) * smooth(t, 133, 126);
        if (skill == ObserverClock.NEGATIVE || skill == ObserverClock.REVERSE)
            return smooth(t, 8, 34) * smooth(t, ObserverClock.end(skill), 38);
        return 0;
    }

    /** The lens mount is already in the moving iris frame. Leave the pupil and the firing axis clear. */
    private static void signature(int skill, double t) {
        double power = accent(skill, t);
        if (power <= .001) return;
        if (skill == ObserverClock.GAZE) {
            double edge = Math.toRadians(ObserverPattern.sweep(t));
            // The rotating iris overtakes the arc in the opposite direction (1.6x plus the body's roll).
            double trail = t < 90 ? .12 : -.12;
            for (int i = 0; i < 5; i++) {
                double a = edge + i * trail;
                color(i == 0 ? PEARL : ObserverGlass.CRIMSON, power * (1 - i * .19));
                sector(a - .055, a + .055, 8.6 + i, 17.6 - i, 1.8, 3);
            }
            return;
        }
        double launch = t - ObserverClock.contact(skill, 0) - ObserverClock.AFTER;
        int count = switch (skill) {
            case ObserverClock.BLADE -> 2;
            case ObserverClock.VOLLEY -> 9;
            case ObserverClock.CINDER -> 16;
            default -> 8;
        };
        for (int i = 0; i < count; i++) {
            double a = i * TAU / count;
            double sign = (i & 1) == 0 ? 1 : -1;
            switch (skill) {
                case ObserverClock.EXPOSURE -> {
                    color(PEARL, power);
                    sector(a - .24 * power, a + .24 * power, 12.7 - 4.5 * power, 13.4, 1.17, 6);
                }
                case ObserverClock.SKIP -> {
                    color(i % 2 == 0 ? HONEY : ObserverGlass.ICE, power);
                    sector(a + sign * .54 * power - .19, a + sign * .54 * power + .19, 15, 16.1, 3.6 * power, 5);
                }
                case ObserverClock.NEGATIVE -> {
                    color(0xe1f6ff, power);
                    double iris = a + t * .049;
                    sector(iris - .27, iris + .27, 12 - 2 * power, 13.1, 1 + 3 * power, 7);
                }
                case ObserverClock.BLADE -> {
                    color(ObserverGlass.ICE, power);
                    double cut = a + 1.57 - 1.21 * smooth(launch, 4, 10);
                    sector(cut - .55, cut + .55, 13, 14.3, 1.2, 11);
                    color(PEARL, power);
                    sector(cut - .58, cut - .49, 9, 18, 1.6, 2);
                }
                case ObserverClock.CINDER -> {
                    color(i % 3 == 0 ? PEARL : 0xff7132, power);
                    double r = 13 + power * (4 + 3 * Math.sin(t * .52 + i * 3.8));
                    ObserverGlass.ray(
                        11 * Math.sin(a),
                        1,
                        11 * Math.cos(a),
                        r * Math.sin(a - .31),
                        3 + 3 * sign,
                        r * Math.cos(a - .31),
                        .86,
                        .04);
                }
                case ObserverClock.VOLLEY -> {
                    color(i % 3 == 0 ? PEARL : ObserverGlass.ICE, power);
                    sector(a - .085, a + .085, 11.8, 12 + 5 * power, 2, 3);
                }
                case ObserverClock.IMPLOSION -> {
                    color(ObserverGlass.ICE, power);
                    double r = 10 + 13 * smooth(launch, 0, 19);
                    sector(a - .34, a + .34, r - 1.1, r, 1 + power, 9);
                }
                case ObserverClock.REVERSE -> {
                    double r = 17 - 9 * smooth(t, 12, 40);
                    color(JADE, power);
                    sector(a - .18, a + .18, r, r + 2, 1.21, 5);
                    color(PEARL, power);
                    sector(a - .06, a + .06, r - .53, r + .4, 1.38, 2);
                }
                case ObserverClock.LANCE -> {
                    color(i % 2 == 0 ? PEARL : ObserverGlass.CRIMSON, power);
                    ObserverGlass.ray(
                        13 * Math.sin(a),
                        1.5,
                        13 * Math.cos(a),
                        4 * Math.sin(a),
                        4 + 9 * power,
                        4 * Math.cos(a),
                        .74,
                        .13);
                }
            }
        }
    }

    private static void rim(double strike, EntityOldEcho eye, boolean guard, boolean white, boolean reverse,
        double inward, float partial) {
        double ghost = eye.getSkillId() == ObserverClock.SKIP ? ObserverMotion.afterimage(eye.getSkillTicks() + partial)
            : 0;
        int accent = white ? 0xe3f7ff : reverse ? JADE : guard ? HONEY : 0xee735e;
        Tessellator b = Tessellator.instance;
        b.startDrawingQuads();
        color(accent, .68);
        sector(0, TAU, 10.9, 11.07, 0, 96);
        for (int i = 0; i < 8; i++) {
            double a = i * TAU / 8;
            color(accent, .86);
            sector(a - .29, a + .29, 9.5, 9.76, 0, 8);
            for (int j = 0; j < 5; j++) {
                double r = a + (j - 2) * .094;
                color(j == 2 ? PEARL : accent, .73);
                sector(r - .009, r + .009, j == 2 ? 9.9 : 10.26, 10.62, 0, 1);
            }
            if (ghost > 0) {
                double offset = a + ((i & 1) == 0 ? .19 : -.19) * ghost;
                color(HONEY, .63 * ghost);
                sector(offset - .24, offset + .24, 11.46, 11.81, .15, 6);
            }
            if (guard) {
                double offset = (i & 1) == 0 ? 0 : .51;
                color(HONEY, .9);
                sector(a - .25, a + .25, 12 + offset, 12.44 + offset, .12, 6);
                if (eye.hurtTime > 0) {
                    double q = smooth(eye.hurtTime - partial, 0, 10);
                    color(PEARL, q);
                    sector(a - .25, a + .25, 15 - 2 * q, 15.25 - 2 * q, .12, 6);
                }
            }
        }
        signature(eye.getSkillId(), eye.getSkillTicks() + (double) partial);
        b.draw();
        if (inward <= 0) return;
        // Reverse film only: the bright end travels in from the actual hit bearing. Nothing flies back out.
        try (TechniqueLight light = TechniqueLight.begin(eye.ticksExisted + partial)) {
            for (int i = 0; i < 9; i++) {
                double angle = strike + .18 * (i - 4);
                double r = 3.1 + inward * (9 - .55 * Math.abs(i - 4));
                double tail = r + .72 + 2.7 * inward, x = Math.sin(angle), z = Math.cos(angle);
                light.beam(
                    TechniqueLight.SPARK,
                    i == 4 ? PEARL : JADE,
                    .79 * Math.min(1, inward * 3),
                    r * x,
                    .34,
                    r * z,
                    tail * x,
                    .34,
                    tail * z,
                    .84,
                    .41);
            }
        }
    }
}
