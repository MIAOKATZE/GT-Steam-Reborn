// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import org.joml.Vector3d;
import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.FoundryMotion;
import com.miaokatze.gtsr.client.encounter.SunderPose;
import com.miaokatze.gtsr.client.encounter.TechniqueLight;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;
import com.miaokatze.miaokatzecore.client.render.GlScope;

/** A torn cross-beam, still attached to the far elbow. Its impact throws the actual lane shoulders outwards. */
final class SunderScene extends BattlefieldScenes.Scene {

    private static final int IMPACT = FoundryClock.contact(FoundryClock.SUNDER, 0);
    private static final int TRENCH = 27 * 6;
    private final BlockMotionSample[] paving = new BlockMotionSample[TRENCH + 30 * 14];
    private final Vector3d stump = new Vector3d(), elbow = new Vector3d();
    private final double[] rim = new double[120], glow = new double[60];
    private int cursor, detail;
    private double sampledAt;
    private SunderPose beam;

    SunderScene(CombatEffects.Signal signal) {
        super(signal);
    }

    @Override
    void orient(Entity e) {
        super.orient(e);
        x += fx * 3;
        z += fz * 3;
    }

    @Override
    int probe(WorldClient world, int budget) {
        int before = cursor;
        while (cursor < paving.length && cursor - before < budget) {
            int n = cursor < TRENCH ? cursor : cursor - TRENCH;
            int side = (n & 1) == 0 ? 1 : -1;
            if (cursor < TRENCH) {
                int x = n / 6 - 5;
                paving[cursor] = sample(world, x, 4.16 - x * .17 + side * (n / 2 % 3 + 1));
            } else paving[cursor] = sample(world, side * (4 + n / 2 % 7), n / 14 - 2);
            cursor++;
        }
        return cursor - before;
    }

    @Override
    void draw(RuinBatch b, double t) {
        if (t < 10 || t > 180) return;
        SunderPose pose = SunderPose.at(t);
        tether(b, pose, t);
        if (t < 23 || t >= 163) return;
        beam = pose;
        sampledAt = t;
        detail = b.detail;
        if (t < 146) SunderBeam.draw(b, pose, t);
        if (b.detail < 2 && t < 111) sparks(b, pose, t);
        if (t < 64 || t >= IMPACT) {
            boolean dig = t < 64;
            fissure(b, t, dig);
            wave(b, t, dig);
            if (b.detail < 2) fragments(b, t, dig);
        }
    }

    private static void sparks(RuinBatch b, SunderPose pose, double t) {
        double force = arc(t, 23, 111);
        for (int i = 0; i < (18 >> b.detail); i++) {
            double along = (i * .618033989 % 1) * 29 - 2.7, rim = (i & 1) == 0 ? 3.39 : -3.39;
            double u = (t * .039 + i * .41421356) % 1;
            double x = pose.frame.m00() * along + pose.frame.m10() * rim + pose.x + u * .53;
            double y = pose.frame.m01() * along + pose.frame.m11() * rim + pose.y - 7 * u * u;
            double z = pose.frame.m02() * along + pose.frame.m12() * rim + pose.z;
            if (y < .08) continue;
            b.transform.translation(x, y, z)
                .rotateY(i * 2.4 + .08 * t)
                .rotateZ(.13);
            b.card(Skin.IRON, .105 * force, force * (.16 + .51 * u), i % 3 == 0 ? 0xFFC469 : 0xA94624);
        }
    }

    private void tether(RuinBatch b, SunderPose pose, double t) {
        FoundryMotion.tether(pose, t, stump, elbow);
        double dx = elbow.x - stump.x, dy = elbow.y - stump.y, dz = elbow.z - stump.z;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < .2) return;
        double shock = arc(t, 24, 31) + arc(t, 108, 115);
        double sag = Math.min(1.65, .19 * len) * (1 - pose.catchQ * .79 - shock * .58);
        int links = Math.min(48, Math.max(4, (int) Math.ceil(len / .44)));
        double x = stump.x, y = stump.y, z = stump.z;
        for (int i = 1; i <= links; i++) {
            double u = (double) i / links;
            double a = stump.x + u * dx, h = stump.y + u * dy - 4 * sag * u * (1 - u), c = stump.z + u * dz;
            double base = Math.hypot(a - x, c - z);
            b.transform.translation((x + a) * .5, (y + h) * .5, (z + c) * .5)
                .rotateY(Math.atan2(a - x, c - z))
                .rotateX(Math.atan2(y - h, base))
                .rotateZ(i * Math.PI * .5);
            b.box(
                i % 3 == 0 ? Skin.TRIM : Skin.CHAIN,
                null,
                .38,
                .17,
                Math.hypot(base, h - y) + .08,
                .94,
                .18 + .46 * shock);
            x = a;
            y = h;
            z = c;
        }
    }

    private void fissure(RuinBatch b, double t, boolean dig) {
        for (int i = 0; i < 60; i++) {
            double along = .5 * i;
            double age = dig ? t - 23 - .21 * along : t - IMPACT - along / 1.5;
            double open = smooth(age, 0, 6) * (1 - smooth(age, 18, 33));
            double half = (3.8 + .44 * Math.sin(i * 4.12) + .24 * Math.sin(i * .9)) * open * (dig ? .38 : 1);
            double split = .29 * Math.sin(i * 1.54);
            rim[i] = split - half;
            rim[i + 60] = split + half;
            glow[i] = open * (.28 + .71 * (1 - smooth(age, 5, 13)));
            if (open < .006) continue;
            for (int side = -1; side <= 1; side += 2) {
                b.transform.translation(dig ? 9.7 : 0, .023, dig ? 2.74 : 12)
                    .rotateY(dig ? Math.PI * .5 + .17 : 0)
                    .translate(split + side * half * .5, 0, along - 14.75);
                b.box(Skin.GRAPHITE, null, half, .012, .5, .33, .17 * open);
                if (detail >= 2 || glow[i] > .18) {
                    b.transform.translate(side * half * .48, .016, 0);
                    b.box(Skin.EMBER, null, .19 * open, .038, .5, .68, glow[i]);
                }
            }
        }
    }

    private void wave(RuinBatch b, double t, boolean dig) {
        int end = Math.min(cursor, dig ? TRENCH : paving.length);
        for (int i = dig ? 0 : TRENCH; i < end; i++) {
            BlockMotionSample tile = paving[i];
            if (tile == null) continue;
            int n = dig ? i : i - TRENCH;
            int side = (n & 1) == 0 ? 1 : -1;
            double r = n / 2 % (dig ? 3 : 7);
            double x = dig ? n / 6 - 5 : side * (4 + r);
            double z = dig ? 4.16 - x * .17 + side * (r + 1) : n / 14 - 2;
            double start = dig ? 25 + (x + 5) * .35 + .62 * r : IMPACT + (z + 3) / 1.5 + r * .86;
            double u = MiaoBlockMotion.pulse((t - start) / (dig ? 21 : 23));
            if (u <= 0) continue;
            double lift = u * (dig ? 2.32 * (1 - .29 * r) : 3.84 * (1 - .128 * r));
            double travel = u * (dig ? .85 : 1.58) * side;
            double ground = tile.top - y;
            b.transform.translation(x, ground + .009, z);
            b.box(Skin.IRON, tile, 1, .012, 1, 1 - .81 * Math.min(1, lift), 0);
            b.transform.translation(x + (dig ? .17 * travel : travel), ground + lift - .5, z + (dig ? travel : .13 * u))
                .rotateX(dig ? -side * u * .96 : .13 * u)
                .rotateZ(dig ? .17 * u : u * side * 1.12);
            b.box(Skin.IRON, tile, 1, 1, 1, 1, .22 * u);
        }
    }

    /** Keep the fracture and its heat on the very same lips, first across the bay and then down the lane. */
    void heat(Minecraft mc, double ox, double oy, double oz, float partial) {
        double t = tick + partial;
        if (mc.gameSettings.particleSetting >= 2 || detail >= 2 || beam == null || t != sampledAt || t >= 161) return;
        try (GlScope ignored = new GlScope()) {
            GL11.glTranslated(x - ox, y - oy, z - oz);
            GL11.glRotated(Math.toDegrees(Math.atan2(fx, fz)), 0, 1, 0);
            try (TechniqueLight light = TechniqueLight.begin(t)) {
                if (t < IMPACT) rails(light, t);
                if (t < 64 || t >= IMPACT) rift(light, t, t < 64);
            }
        }
    }

    private void rails(TechniqueLight l, double t) {
        // The continuous flange on the actual beam is y=4, z=±1.5 after the panel offset.
        double pass = unit(t, 46, 86) * 34 - 3;
        double power = smooth(t, 33, 55) * (1 - smooth(t, 106, 108));
        if (power < .003) return;
        SunderPose previous = t > 96 && t < IMPACT ? SunderPose.at(t - 1.7) : null;
        for (int side = -1; side <= 1; side += 2) {
            double a = Math.min(27, Math.max(-1.63, pass)), b = Math.max(-3, a - 2.34);
            double x = beam.x + beam.frame.m10() * 4.06 + side * 1.5 * beam.frame.m20();
            double y = beam.y + beam.frame.m11() * 4.06 + side * 1.5 * beam.frame.m21();
            double z = beam.z + beam.frame.m12() * 4.06 + side * 1.5 * beam.frame.m22();
            double dx = beam.frame.m00(), dy = beam.frame.m01(), dz = beam.frame.m02();
            l.tube(
                TechniqueLight.HEAT,
                0xFFAB50,
                .91 * power,
                x + a * dx,
                y + a * dy,
                z + a * dz,
                x + b * dx,
                y + b * dy,
                z + b * dz,
                .67,
                2.21);
            // A wake hangs from the actual moving tip, behind both flanges, until the edge lands.
            if (previous != null) {
                double u = previous.x + previous.frame.m10() * 4.06 + side * 1.5 * previous.frame.m20();
                double v = previous.y + previous.frame.m11() * 4.06 + side * 1.5 * previous.frame.m21();
                double w = previous.z + previous.frame.m12() * 4.06 + side * 1.5 * previous.frame.m22();
                for (int i = 0; i < 6; i++) {
                    double along = 26.7 - 2.9 * i;
                    l.beam(
                        TechniqueLight.SPARK,
                        0xFFAF58,
                        .74 * (1 - .12 * i) * smooth(t, 96, 104),
                        x + dx * along,
                        y + dy * along,
                        z + dz * along,
                        u + previous.frame.m00() * along,
                        v + previous.frame.m01() * along,
                        w + previous.frame.m02() * along,
                        .23,
                        .94);
                }
            }
            if (t < 35 || t > 103) continue;
            for (int i = 0; i < (6 >> detail); i++) {
                double u = (t * .054 + i * .61803 + side * .1) % 1;
                double along = -2.84 + 29.64 * (i * .437 % 1), past = Math.max(0, u - .096);
                double px = x + dx * along, py = y + dy * along, pz = z + dz * along;
                if (py - 9 * u * u <= .1) continue;
                l.beam(
                    TechniqueLight.SPARK,
                    0xFFC064,
                    .66 * power * (1 - u),
                    px + u * side,
                    py - 9 * u * u,
                    pz,
                    px + past * side,
                    py - 9 * past * past,
                    pz,
                    .104,
                    .033);
            }
        }
    }

    private void rift(TechniqueLight l, double t, boolean dig) {
        double dx = dig ? Math.cos(.17) : 0, dz = dig ? -Math.sin(.17) : 1;
        double cx = dig ? 9.7 : 0, cz = dig ? 2.74 : 12;
        double front = (t - IMPACT) * 1.5;
        for (int side = -1; side <= 1; side += 2) {
            // The two leading contacts follow the same propagation clock as the displaced masonry.
            if (!dig && front < 31) {
                double a = Math.max(.18, Math.min(29.5, front));
                double b = Math.max(0, a - 2.65);
                l.tube(
                    TechniqueLight.HEAT,
                    0xFFB45D,
                    1.02 * (1 - smooth(front, 26, 31)),
                    4.07 * side,
                    .32,
                    a - 2.75,
                    4.14 * side,
                    .19,
                    b - 2.75,
                    .83,
                    2.72);
            }
            // Follow a hot spot on each ragged bank. Interpolate the sampled opening, including its closure.
            double along = dig ? (t - 25) * 1.32 : front - 7.8;
            if (along < 0 || detail > 0 && !dig) continue;
            double row = Math.min(59, 2 * along);
            int n = Math.min(58, (int) row), j = side < 0 ? n : n + 60;
            double q = row - n;
            double power = (glow[n] + q * (glow[n + 1] - glow[n])) * smooth(along, 0, 2.5);
            if (power < .02) continue;
            double edge = rim[j] + q * (rim[j + 1] - rim[j]);
            double offset = .5 * row - 14.75;
            l.pulse(0xFF913B, .85 * power, cx + dz * edge + dx * offset, .28, cz - dx * edge + dz * offset, .72, 2.17);
        }
        // Molten splinters follow the travelling fracture front. Heavier masonry follows behind.
        for (int i = 0; i < (24 >> detail); i++) {
            double along = 29.5 * (i * .61803 % 1);
            double age = dig ? t - 25 - .21 * along : t - IMPACT - along / 1.5;
            double q = age / (9 + i % 6);
            if (q <= 0 || q >= 1) continue;
            double side = (i & 1) * 2 - 1, height = 5 + i % 13, past = Math.max(0, q - .16);
            double off = side * (dig ? 1.28 : 3.84), speed = side * (3 + i % 5);
            double x = cx + dz * off + dx * (along - 14.75), z = cz - dx * off + dz * (along - 14.75);
            l.beam(
                TechniqueLight.SPARK,
                i % 3 == 0 ? 0xFFE598 : 0xFF8139,
                .8 * (1 - q * q),
                x + dz * speed * q,
                .16 + height * q * (1 - q),
                z - dx * speed * q,
                x + dz * speed * past,
                .16 + height * past * (1 - past),
                z - dx * speed * past,
                .147,
                .035);
        }
    }

    private static void fragments(RuinBatch b, double t, boolean dig) {
        for (int i = 0; i < (dig ? 95 : 204) >> b.detail; i++) {
            if (i % 3 == 0) continue;
            double f = (i * .6180339887) % 1, g = (i * .41421356) % 1;
            double x = 25 * f - 4.63, z = -2.3 + (i % 17) * 1.75;
            double side = (i & 1) == 0 ? 1 : -1;
            double q = dig ? (t - 24 - .36 * (x + 5)) / (18 + 12 * g) : (t - IMPACT - (z + 3) / 1.5) / 29;
            if (q <= 0 || q >= 1) continue;
            if (dig) z = 4.91 - x * .17 + side * (.17 + q * (1.73 + 3.1 * g));
            else x = side * (3.54 + q * (3.67 + 4.8 * f));
            double h = .13 + q * (1 - q) * (6 + 13 * g);
            double size = (.12 + .39 * g) * (1 - q);
            b.transform.translation(x, h, z)
                .rotateXYZ(q * 6, i, q * 4);
            b.box(Skin.HULL, null, size, size * .64, size, 1, .16);
        }
    }
}
