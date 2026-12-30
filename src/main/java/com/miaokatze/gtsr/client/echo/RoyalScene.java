// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.lang.ref.WeakReference;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import org.joml.Vector3d;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.RoyalFlight;
import com.miaokatze.gtsr.client.encounter.RoyalInk;
import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** One cast, one native deck sample per displaced tile. No world edits or spawned debris entities. */
final class RoyalScene extends BattlefieldScenes.Scene {

    private static final double TAU = Math.PI * 2;
    private static final int STEP = RoyalTechniques.STEP_WIDTH * RoyalTechniques.STEP_DEPTH, CHIPS = 12;
    private final BlockMotionSample[] deck;
    private final double[] px, pz;
    private final Vector3d heart = new Vector3d(), finger = new Vector3d();
    private final Vector3d release = new Vector3d(
        RoyalTechniques.WELL_RIGHT,
        RoyalTechniques.WELL_HEIGHT,
        RoyalTechniques.WELL_FRONT);
    private final RoyalInk marks = new RoyalInk();
    private WeakReference<EntitySilentKing> caster;
    private int cursor;
    private double range;

    RoyalScene(CombatEffects.Signal signal) {
        super(signal);
        int n = switch (skill) {
            case EntitySilentKing.SKILL_ECHO -> 65;
            case EntitySilentKing.SKILL_PULSE -> RoyalTechniques.PULSE_WIDTH * RoyalTechniques.PULSE_DEPTH / 4;
            case EntitySilentKing.SKILL_SHOCK -> 52;
            case EntitySilentKing.SKILL_SWEEP -> 3 * STEP;
            case EntitySilentKing.SKILL_SEAL -> 7 * CHIPS;
            case EntitySilentKing.SKILL_ORBIT -> 2 * (2 * RoyalTechniques.PASS + 1);
            case EntitySilentKing.SKILL_CROWN -> 130;
            case EntitySilentKing.SKILL_WELL -> 20;
            default -> 0;
        };
        deck = new BlockMotionSample[n];
        px = new double[n];
        pz = new double[n];
        for (int i = 0; i < n; ++i) {
            double angle = i * 2.39996323, r = Math.sqrt((i + .5) / n);
            double u = Math.sin(angle), v = Math.cos(angle);
            switch (skill) {
                case EntitySilentKing.SKILL_PULSE -> {
                    int columns = RoyalTechniques.PULSE_WIDTH / 2;
                    px[i] = 2 * (i % columns) - columns + 1;
                    pz[i] = 2 * (i / columns) - RoyalTechniques.PULSE_DEPTH / 2 + 1;
                }
                case EntitySilentKing.SKILL_SWEEP -> {
                    int width = RoyalTechniques.STEP_WIDTH, depth = RoyalTechniques.STEP_DEPTH;
                    px[i] = i % width - (width - 1) * .5;
                    pz[i] = 6 * (i / STEP - 1) + (i / width % depth) - (depth - 1) * .5;
                }
                case EntitySilentKing.SKILL_SEAL -> {
                    double radius = .86 + random(i) * (RoyalTechniques.NAIL - 1.38);
                    px[i] = radius * u;
                    pz[i] = radius * v;
                }
                case EntitySilentKing.SKILL_ORBIT -> {
                    px[i] = i / 2 - RoyalTechniques.PASS;
                    pz[i] = (i % 2 == 0 ? 1 : -1) * (.8 + 3.1 * random(i));
                }
                case EntitySilentKing.SKILL_WELL -> {
                    px[i] = -3 + (RoyalTechniques.WELL - 1.1) * r * u;
                    pz[i] = -1 + (RoyalTechniques.WELL - 1.1) * r * v;
                }
                default -> {
                    double radius = skill == EntitySilentKing.SKILL_SHOCK ? 6.7 + 3.1 * r
                        : skill == EntitySilentKing.SKILL_CROWN ? (RoyalTechniques.CROWN + .65) * r
                            : (RoyalTechniques.ECHO - .35) * r;
                    px[i] = radius * u;
                    pz[i] = radius * v;
                }
            }
        }
    }

    @Override
    void orient(Entity entity) {
        EntitySilentKing king = (EntitySilentKing) entity;
        caster = new WeakReference<>(king);
        x = king.getGravityX();
        y = king.getGravityY();
        z = king.getGravityZ();
        range = Math.hypot(x - king.posX, z - king.posZ);
        if (range > .001) axis(x - king.posX, z - king.posZ);
        else {
            double yaw = Math.toRadians(king.getHomeYaw());
            axis(-Math.sin(yaw), Math.cos(yaw));
        }
        if (skill == EntitySilentKing.SKILL_WELL) {
            double dx = king.posX + RoyalTechniques.wellX(king.getHomeYaw()) - x;
            double dz = king.posZ + RoyalTechniques.wellZ(king.getHomeYaw()) - z;
            release.set(dx * ux + dz * uz, king.posY + RoyalTechniques.WELL_HEIGHT - y, dx * fx + dz * fz);
        }
    }

    @Override
    int probe(WorldClient world, int budget) {
        int start = cursor;
        while (cursor < deck.length && cursor - start < budget) {
            if (skill == EntitySilentKing.SKILL_SEAL) {
                int i = cursor / CHIPS;
                if (tick < RoyalTechniques.warning(skill, i)) break;
                EntitySilentKing king = caster.get();
                CombatGeometry lock = king == null ? null : king.nail(i);
                if (lock == null) {
                    if (tick < RoyalTechniques.impact(skill, i)) break;
                    cursor++;
                    continue;
                }
                double dx = lock.x - x, dz = lock.z - z;
                px[cursor] += dx * ux + dz * uz;
                pz[cursor] += dx * fx + dz * fz;
            }
            deck[cursor] = sample(world, px[cursor], pz[cursor]);
            cursor++;
        }
        return cursor - start;
    }

    private static double random(int seed) {
        double q = Math.sin(seed * 12.9898 + 71.95) * 43758.5453;
        return q - Math.floor(q);
    }

    @Override
    void draw(RuinBatch b, double t) {
        switch (skill) {
            case EntitySilentKing.SKILL_SWEEP -> stairs(b, t);
            case EntitySilentKing.SKILL_CROWN -> star(b, t);
            case EntitySilentKing.SKILL_WELL -> well(b, t);
            case EntitySilentKing.SKILL_EDICT -> {
                // The living retinue is rendered through the entity tracker, including outside a cast.
            }
            default -> scatter(b, t);
        }
    }

    static double stairHeight(int row, double t) {
        int contact = RoyalTechniques.impact(EntitySilentKing.SKILL_SWEEP, row);
        double fall = unit(t, contact - 10, contact);
        return (2.7 + 2.6 * row) * smooth(t, 7 + 8 * row, 32 + 9 * row) * (1 - fall * fall);
    }

    private void stairs(RuinBatch b, double t) {
        for (int row = 0; row < 3; row++) {
            int hit = RoyalTechniques.impact(skill, row);
            double height = stairHeight(row, t);
            double heat = .35 * smooth(t, hit - 15, hit);
            if (height > .005) {
                for (int i = row * STEP; i < (row + 1) * STEP; ++i) {
                    b.transform.translation(px[i], height - .5, pz[i]);
                    b.box(Skin.HEARTH, deck[i], 1, 1, 1, 1.05, heat);
                }
                // The footprint stays put as the stair rises. Increase contrast during the last ten ticks.
                b.transform.translation(0, .012, 6 * (row - 1));
                b.box(
                    Skin.HEARTH,
                    null,
                    RoyalTechniques.STEP_WIDTH,
                    .008,
                    RoyalTechniques.STEP_DEPTH,
                    .84 - .5 * smooth(t, hit - 12, hit),
                    0);
                // Gilded stringers beneath the two outer edges make the full hanging shadow readable.
                for (int side = -1; side <= 1; side += 2) {
                    b.transform.translation(0, height - .89, 6 * (row - 1) + side * RoyalTechniques.STEP_DEPTH * .5);
                    b.box(Skin.OATH, null, RoyalTechniques.STEP_WIDTH + .02, .21, .13, 1.12, heat);
                    // Tether each edge to its shadow. Stop at the underside, never above the walking surface.
                    if (b.detail < 2 && height > 1) {
                        for (int post = -1; post <= 1; ++post) {
                            b.transform.translation(
                                post * (RoyalTechniques.STEP_WIDTH * .5 - 1),
                                (height - 1) * .5,
                                6 * (row - 1) + side * RoyalTechniques.STEP_DEPTH * .5);
                            b.box(Skin.AMBER, null, .068, height - 1, .068, 1, .68 + .8 * heat);
                        }
                    }
                }
            } else if (t >= hit && t < hit + 18) {
                for (int i = 0; i < 28; ++i) {
                    double u = unit(t, hit, hit + 11 + random(i) * 7);
                    double w = (.09 + .31 * random(i + 20)) * (1 - u);
                    if (w < .01) continue;
                    b.transform
                        .translation(
                            (RoyalTechniques.STEP_WIDTH - .5) * (random(i + 3) - .5),
                            4 * u * (1 - u) * (1 + random(i + 10)),
                            6 * (row - 1) + (i % 2 == 0 ? -1 : 1) * (2.4 + u))
                        .rotateZ(i + 6 * u);
                    b.box(Skin.OATH, null, w, w * .6, w * .89, 1.08, .23);
                }
            }
        }
    }

    private void scatter(RuinBatch b, double t) {
        for (int i = 0; i < deck.length; i++) {
            double a = px[i], z = pz[i], seed = random(i + 2);
            double u, y, w, angle = 0, drift = 0, floor = 0;
            switch (skill) {
                case EntitySilentKing.SKILL_ECHO -> {
                    double tap = unit(t, 33, 40);
                    double press = smooth(t, 8 + 15 * seed, 33) * (1 - tap * tap);
                    double impact = arc(t, 40, 49 + 12 * seed);
                    y = press * (.15 + seed * .35) + impact * (.25 + seed * .81);
                    angle = impact * .42;
                }
                case EntitySilentKing.SKILL_PULSE -> {
                    u = smooth(t, 29 + seed * 13, 54 + seed * 8) * (1 - smooth(t, 67, 84));
                    y = u * (.26 + .92 * seed);
                    drift = -u * (1.18 + seed * .71);
                    angle = .63 * u;
                }
                case EntitySilentKing.SKILL_SHOCK -> {
                    u = arc(t, 26 + seed * 8, 48 + seed * 9);
                    y = u * (.36 + seed * .95);
                    angle = u * -.53;
                    a *= 1 + .23 * u;
                    z *= 1 + .23 * u;
                }
                case EntitySilentKing.SKILL_ORBIT -> {
                    double cut = 77 + a * 19 / RoyalTechniques.PASS;
                    u = arc(t, cut - 6, cut + 11);
                    y = u * (.7 + seed * .59);
                    angle = -.76 * u;
                    drift = .69 * u;
                }
                default -> {
                    double strike = RoyalTechniques.impact(skill, i / CHIPS);
                    if (t < strike || t >= strike + 13) continue;
                    if (caster != null) {
                        EntitySilentKing king = caster.get();
                        CombatGeometry lock = king == null ? null : king.nail(i / CHIPS);
                        if (i >= cursor || lock == null) continue;
                        floor = lock.y - this.y;
                    }
                    u = arc(t, strike, strike + 13);
                    y = u * (.67 + 1.61 * seed);
                    angle = u * 1.11;
                }
            }
            if (y < .006) continue;
            if (b.detail < 2 && skill != EntitySilentKing.SKILL_SEAL) {
                double pull = Math.min(1, y * 1.51);
                double dx = skill == EntitySilentKing.SKILL_SHOCK ? a * .22 : drift;
                double dz = skill == EntitySilentKing.SKILL_SHOCK ? z * .22 : 0;
                b.transform.translation(a + dx * 1.36, y + .19 + .41 * seed, z + dz * 1.36)
                    .rotateY(Math.atan2(-dz, dx))
                    .rotateZ(angle);
                b.card(Skin.EMBER, (.18 + Math.abs(dx) + Math.abs(dz)) * pull, .086 * pull, 0xffdc91);
            }
            w = skill == EntitySilentKing.SKILL_SEAL ? .59 : .95;
            b.transform.translation(a + drift, floor + y - .45, z)
                .rotateZ(angle);
            b.box(Skin.HEARTH, deck[i], w, .91, w, 1.23, .14);
        }
    }

    private void star(RuinBatch b, double t) {
        double y = RoyalSkillVisual.meteorHeight(t);
        double radius = 2.26 * smooth(t, 35, 102) * (1 - smooth(t, 124, 131));
        if (radius > .04) {
            b.transform.translation(0, y, 0)
                .rotateY(t * .033)
                .rotateX(.58);
            b.box(Skin.AMBER, null, 1.58 * radius, 1.58 * radius, 1.58 * radius, 1.4, 1);
        }
        for (int i = 0; i < deck.length; ++i) {
            double seed = random(i), q = (i + .5) / deck.length * 2 - 1, r = Math.sqrt(1 - q * q);
            double a = 2.39996323 * i + Math.min(t, 104) * .049;
            double arrival = smooth(t, 11 + 42 * seed, 60 + 38 * seed);
            if (arrival < .0001) continue;
            double wait = 1 - arrival, swell = arc(t, 124, 148 + 8 * seed);
            if (t >= 124) {
                double u = unit(t, 124, 148 + seed * 8);
                double distance = (1 - (1 - u) * (1 - u)) * (2 + (RoyalTechniques.CROWN - 2) * r);
                double w = (.38 + seed * .4) * (1 - u);
                if (w < .01) continue;
                b.transform
                    .translation(
                        Math.cos(a) * distance,
                        (1.57 + q * 1.4) * (1 - u) + swell * (1 + 2 * seed),
                        Math.sin(a) * distance)
                    .rotateZ(u * 7 + a)
                    .rotateY(a);
                b.box(Skin.ROOT, deck[i], w, .91 * w, w, 1.1, .42 * (1 - u));
                continue;
            }
            double dx = px[i] * wait + r * radius * Math.cos(a) * arrival;
            double dz = pz[i] * wait + r * radius * Math.sin(a) * arrival;
            double h = -.45 * wait + (y + radius * q) * arrival;
            double size = .9 * wait + (.22 + .22 * seed) * radius * arrival;
            b.transform.translation(dx, h, dz)
                .rotateXYZ(.14 * i * arrival, a * arrival, .17 * i * arrival);
            b.box(Skin.ROOT, deck[i], size, size * .9, size, 1.15, .21 + .36 * arrival);
        }
    }

    private void well(RuinBatch b, double t) {
        double turn = smooth(t, 54, 78);
        EntitySilentKing king = caster == null ? null : caster.get();
        if (t < 54 && king != null && RoyalFlight.finger(king, t - tick, finger)) {
            double wx = finger.x - x, wz = finger.z - z;
            finger.set(wx * ux + wz * uz, finger.y - y, wx * fx + wz * fz);
        } else finger.set(release);
        heart.set(
            finger.x * (1 - turn) - 5.5 * turn,
            finger.y * (1 - turn) + 5.8 * turn + 1.27 * Math.sin(turn * Math.PI),
            finger.z * (1 - turn) - turn);
        double build = smooth(t, 0, 15) * (1 - smooth(t, 174, 194));
        if (build < .005) return;
        // Only splinters and branches orbit. The floor strains towards the moving hand, then settles.
        for (int i = 0; i < deck.length; i++) {
            double seed = random(i + 81);
            double pull = smooth(t, 35 + 14 * seed, 65 + 9 * seed) * (1 - smooth(t, 136, 154 + 12 * seed));
            if (pull < .005) continue;
            double dx = heart.x - px[i], dz = heart.z - pz[i];
            double angle = Math.atan2(-dz, dx), strain = pull * (.44 + .32 * seed);
            b.transform.translation(px[i], strain * (.92 + .09 * Math.sin(t * .26 + i)) - .46, pz[i])
                .rotateY(angle)
                .rotateZ(strain)
                .rotateY(-angle);
            b.box(Skin.HEARTH, deck[i], .98, .92, .98, 1.21, .28 * pull);
            if (b.detail != 0) continue;
            double q = (t * .056 + seed) % 1;
            b.transform.translation(px[i] + q * dx, .26 + q * q * heart.y, pz[i] + q * dz)
                .rotateY(angle)
                .rotateZ(.6 + q);
            double width = .067 * pull * Math.sin(q * Math.PI);
            b.card(Skin.EMBER, width * 5, width, 0xffd589);
        }
        double w = Math.max(0, Math.min(t, 138) - 30);
        double spin = (w < 20 ? w * w / 40 : w - 10) * .086;
        double tilt = .63 + .37 * smooth(t, 55, 84);
        for (int i = 0; i < 26 + (b.detail == 0 ? 28 : 12); i++) {
            boolean wood = i < 6, fern = i >= 26;
            double lead = random(i + 26), seed = random(i + 81), side = (i & 1) == 0 ? 1 : -1;
            double rise = smooth(t, 13 + 13 * seed, 42 + 7 * lead), down = smooth(t, 138 + 3 * lead, 169 + 8 * seed);
            double lift = rise * (1 - down);
            double homeX = wood ? side * (7.4 + 1.5 * (i / 2)) : fern ? side * (8.8 + lead * 2) : px[i - 6];
            double homeZ = wood ? 6.7 + 3.94 * (i / 2) - range : fern ? 5.8 + seed * 9.4 - range : pz[i - 6];
            double homeY = wood ? .39 : fern ? .26 : -.45;
            double lag = wood ? 5 : fern ? 1 : 3;
            double u = smooth(t, 54 + lag, 80 + lag);
            double radius = (wood ? 2.84 : fern ? 2.73 : 1.98) + lead * .46 + (wood ? 1.36 : 1.02) * u;
            double initial = wood ? (i / 2 - 1) * TAU / 6 + (i % 2 == 1 ? 0 : Math.PI) : i * 2.4;
            double a = initial + (wood ? .99 : 1.08 + lead * .18) * spin;
            double high = radius * Math.sin(a);
            double dx = finger.x * (1 - u) - 5.5 * u + radius * Math.cos(a);
            double y = finger.y * (1 - u) + 5.8 * u
                + 1.27 * Math.sin(Math.PI * u)
                + high * Math.sin(tilt)
                + (seed - .5) * Math.cos(tilt);
            double dz = finger.z * (1 - u) - u + high * Math.cos(tilt) - (seed - .5) * Math.sin(tilt);
            dx = homeX + (dx - homeX) * lift;
            dz = homeZ + (dz - homeZ) * lift;
            y = homeY + (y - homeY) * rise * (1 - down * down) + 1.32 * Math.sin(Math.PI * rise);
            if (wood) bough(b, dx, y, dz, build, a + .32 * Math.sin(i + t * .036));
            else if (fern) {
                double size = build * (.52 + .58 * seed);
                b.transform.translation(dx, y, dz)
                    .rotateXYZ(1.57 - lift * (1.2 + .58 * Math.sin(a)), .74 * a, 1.34 * a);
                b.card(Skin.FERN, size, size, 0xDFFFC6);
            } else if (lift > .001) {
                double size = build * lift * (.26 + .22 * lead);
                b.transform.translation(dx, y, dz)
                    .rotateXYZ(.5 * lift * Math.sin(a), lift * a * .22, lift * a * .69);
                b.box(Skin.OATH, null, size, size * .64, size * 1.55, 1.37, .58);
            }
        }
    }

    private static void bough(RuinBatch b, double x, double y, double z, double size, double a) {
        double dx = Math.cos(a), dy = Math.sin(a);
        for (int j = -1; j <= 1; ++j) {
            double taper = (.52 - .087 * j) * size;
            b.transform.translation(x + j * .66 * dx, y + j * .66 * dy, z)
                .rotateZ(a);
            b.box(j == 1 ? Skin.CROWN : Skin.HEARTH, null, .72 * size, taper, taper, 1.18, .08);
        }
        double ax = Math.cos(a + 1.01), ay = Math.sin(a + 1.01);
        b.transform.translation(x + .36 * ax, y + .36 * ay, z)
            .rotateZ(a + 1.01);
        b.box(Skin.OATH, null, .86 * size, .27 * size, .28 * size, 1.13, 0);
        b.transform.translation(x + .76 * ax, y + .76 * ay, z)
            .rotateZ(a + 1.01);
        b.card(Skin.FERN, size, size, 0xD4F398);
        b.transform.translation(x + .95 * dx, y + .95 * dy, z)
            .rotateZ(a);
        b.card(Skin.FERN, 1.05 * size, 1.05 * size, 0xEDFFCC);
    }

    void ink(Minecraft mc, double ox, double oy, double oz, float partial) {
        EntitySilentKing king = caster == null ? null : caster.get();
        if (king == null || king.getSkillId() != skill || king.isDead) return;
        marks.draw(king, tick + partial, x - ox, y - oy, z - oz, fx, fz, range, heart, mc.gameSettings.particleSetting);
    }
}
