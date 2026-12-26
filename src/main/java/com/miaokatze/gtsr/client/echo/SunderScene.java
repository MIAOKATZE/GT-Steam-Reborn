// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import org.joml.Vector3d;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.FoundryMotion;
import com.miaokatze.gtsr.client.encounter.SunderPose;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** A torn cross-beam, still attached to the far elbow. Its impact throws the actual lane shoulders outwards. */
final class SunderScene extends BattlefieldScenes.Scene {

    private static final int IMPACT = FoundryClock.contact(FoundryClock.SUNDER, 0);
    private static final int TRENCH = 27 * 6;
    private final BlockMotionSample[] paving = new BlockMotionSample[TRENCH + 30 * 14];
    private final Vector3d stump = new Vector3d(), elbow = new Vector3d();
    private int cursor;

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
        for (int i = 0; i < (48 >> b.detail); i++) {
            double along = (i * .618033989 % 1) * 29 - 2.7, rim = (i & 1) == 0 ? 3.39 : -3.39;
            double u = (t * .039 + i * .41421356) % 1;
            double x = pose.frame.m00() * along + pose.frame.m10() * rim + pose.x + u * .53;
            double y = pose.frame.m01() * along + pose.frame.m11() * rim + pose.y - 7 * u * u;
            double z = pose.frame.m02() * along + pose.frame.m12() * rim + pose.z;
            if (y < .08) continue;
            b.transform.translation(x, y, z)
                .rotateY(i * 2.4 + .08 * t)
                .rotateZ(.13);
            b.card(Skin.EMBER, .082 * force, force * (.11 + .48 * u), i % 3 == 0 ? 0xFF8447 : 0xFFEAAA);
        }
    }

    private void tether(RuinBatch b, SunderPose pose, double t) {
        FoundryMotion.tether(pose, t, stump, elbow);
        double dx = elbow.x - stump.x, dy = elbow.y - stump.y, dz = elbow.z - stump.z;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < .2) return;
        double sag = Math.min(1.65, .19 * len) * (1 - pose.catchQ * .79);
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
            b.box(i % 3 == 0 ? Skin.TRIM : Skin.CHAIN, null, .32, .145, Math.hypot(base, h - y) + .08, .94, .18);
            x = a;
            y = h;
            z = c;
        }
    }

    private static void fissure(RuinBatch b, double t, boolean dig) {
        for (int i = 0; i < 60; i++) {
            double along = .5 * i;
            double age = dig ? t - 23 - .21 * along : t - IMPACT - along / 1.5;
            double open = smooth(age, 0, 6) * (1 - smooth(age, 18, 33));
            if (open < .006) continue;
            double half = (3.8 + .44 * Math.sin(i * 4.12) + .24 * Math.sin(i * .9)) * open * (dig ? .38 : 1);
            double split = .29 * Math.sin(i * 1.54);
            for (int side = -1; side <= 1; side += 2) {
                b.transform.translation(dig ? 9.7 : 0, .023, dig ? 2.74 : 12)
                    .rotateY(dig ? Math.PI * .5 + .17 : 0)
                    .translate(split + side * half * .5, 0, along - 14.75);
                b.box(Skin.GRAPHITE, null, half, .012, .5, .33, .11 * open);
                b.transform.translate(side * half * .48, .016, 0);
                b.box(Skin.EMBER, null, .12 * open, .026, .5, .83, 1);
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

    private static void fragments(RuinBatch b, double t, boolean dig) {
        for (int i = 0; i < (dig ? 95 : 204) >> b.detail; i++) {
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
            if (i % 3 == 0) b.box(Skin.EMBER, null, .058, .09, .54 * (1 - q), 1, 1);
            else b.box(Skin.HULL, null, size, size * .64, size, 1, .16);
        }
    }
}
