// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionRenderer;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** One snapshot of the paving per strike, including the king's windup and suspended floor. */
final class ArenaSurface {

    static final int PROBES_PER_TICK = 80, MAX_TILES = 64;
    static final int TRACK_RETURN = 6;
    private static final int RANGE = 48;
    static final int DRIFT = 8;
    // Across, along, height weight, delay. Alternate wings so smaller budgets preserve both silhouettes.
    private static final double[][] RIDGES = { { -2, -2, .12, .25 }, { 2, 3, 0, .10 }, { -4, -1, 1, .58 },
        { 4, 1, .98, .50 }, { -3, 1, .41, .31 }, { 3, -2, .58, .36 }, { -2, 2, .02, .05 }, { 2, -2, .32, .26 },
        { -3, -1, .76, .18 }, { 3, 0, .54, .14 }, { -3, -2, .46, .47 }, { 2, -3, .09, .56 }, { -4, 0, .62, .69 },
        { 4, -1, .80, .69 }, { -3, 2, .21, .51 }, { 3, 2, .32, .27 } };
    final Tile[] tiles;
    private final Style style;
    private final int ordinary;
    private double emittedAge = Double.NaN;
    int size, probes;

    ArenaSurface(Style style, int limit, int particles) {
        this.style = style;
        ordinary = (style == Style.FOUNDRY ? 36 : style == Style.HIVE ? 24 : 20) >> particles;
        int count = style == Style.ROYAL ? Math.max(ordinary, RIDGES.length - 4 * particles) : ordinary;
        tiles = new Tile[Math.min(limit, count)];
    }

    void capture(WorldClient world, Entity eye, CombatEffects.Signal s, int skill, ArenaSurface... peers) {
        CombatGeometry g = s.geometry;
        double heading = 0;
        if (style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE) {
            Entity king = world.getEntityByID(s.entity);
            if (king == null) return;
            heading = Math.atan2(g.z - king.posZ, g.x - king.posX);
        }
        scatter(g, s.sequence, s.duration, skill, heading, eye.posX, eye.posY, eye.posZ, (x, y, z) -> {
            BlockMotionSample sample = BlockMotionSample.capture(world, x, y, z);
            if (sample == null || style == Style.HIVE && Math.abs(sample.top - g.y) > 1
                || !g.contains(sample.centerX, sample.top, sample.centerZ)) return null;
            return new Tile(x, z, sample);
        }, peers);
    }

    interface Sampler {

        Tile read(int x, double y, int z);
    }

    /** Only the 7x3 shoulder is live. The pre-clipped warning starts 1.5 blocks in front of the chassis. */
    static CombatGeometry sweep(CombatGeometry lane, double x0, double z0, double x, double z) {
        double dx = lane.tx - lane.x, dz = lane.tz - lane.z;
        double length = Math.hypot(dx, dz);
        if (length < .001) return null;
        dx /= length;
        dz /= length;
        if ((x - x0) * dx + (z - z0) * dz < -1E-6) return null;
        double back = Math.max(0, (x - lane.x) * dx + (z - lane.z) * dz + FoundryClock.BACK);
        double front = Math.min(length, back + FoundryClock.FRONT - FoundryClock.BACK);
        if (front <= back) return null;
        return new CombatGeometry(
            CombatGeometry.LINE,
            lane.x + dx * back,
            lane.y,
            lane.z + dz * back,
            lane.x + dx * front,
            lane.z + dz * front,
            lane.radius,
            0);
    }

    void advanceCharge(CombatGeometry swept, double age) {
        for (int i = 0; i < size; i++) {
            Tile tile = tiles[i];
            if (!tile.waiting || !swept.contains(tile.x + .5, swept.y, tile.z + .5)) continue;
            tile.waiting = false;
            tile.start = age;
            tile.end = age + TRACK_RETURN;
        }
    }

    void scatter(CombatGeometry g, int sequence, int duration, int skill, double heading, double ex, double ey,
        double ez, Sampler sampler, ArenaSurface... peers) {
        if (duration <= 0 || g.radius <= 0 || Math.abs(ey - g.y) > RANGE) return;
        boolean lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        boolean throne = style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE;
        boolean verdict = style == Style.ROYAL && skill == EntitySilentKing.SKILL_VERDICT;
        boolean forge = style == Style.FOUNDRY && (skill == 1 || skill == 2 || skill == FoundryClock.SUNDER);
        boolean hive = style == Style.HIVE && (skill == HiveClock.SPORE || skill == 3 || skill == 4 || skill == 14);
        // Every other technique owns its scenery. Never probe a second floor beneath those scenes.
        if (!throne && !verdict && !forge && !hive) return;
        if (throne && (g.inner > 0 || BossFieldMesh.throneSlam(style, skill, sequence))) return;
        if (verdict && (sequence & 31) == RoyalGravity.PRISON_SLOT) return;
        boolean charge = lane && forge && skill == 2;
        int beat = (sequence & 31) / 4;
        double forwardX = Math.cos(heading), forwardZ = Math.sin(heading);
        double offset = (sequence * 73L & 255) / 256D;
        int count = throne ? RIDGES.length : verdict ? 32 : tiles.length;
        int cap = verdict ? Math.min(tiles.length, ordinary >= 20 ? 8 : 4) : tiles.length;
        double[] p = throne ? null : new double[2];
        candidate: for (int i = 0; i < count && probes < cap; i++) {
            double u = (i * .61803398875 + offset) % 1, noise = (i * .41421356 + offset) % 1;
            double v = .22 + i % 3 * .29 + .13 * noise;
            int x, z;
            if (throne) {
                double across = RIDGES[i][0], along = RIDGES[i][1];
                x = (int) Math.floor(g.x + forwardX * along + forwardZ * across);
                z = (int) Math.floor(g.z + forwardZ * along - forwardX * across);
            } else {
                if (charge) {
                    // Two staggered wheel tracks. Probe the entire course just once, then wake only swept tiles.
                    u = (.5 + (i / 2 * 7) % 18) / 18;
                    v = .5 + ((i & 1) == 0 ? -1 : 1) * (.27 + .09 * noise);
                } else if (forge && !lane && g.inner == 0 && skill == 1) {
                    v = .44 + .50 * noise;
                } else if (verdict) {
                    if (lane) {
                        u = .5 + ((i & 2) == 0 ? -1 : 1) * (.057 + .074 * (i / 4));
                        if (u <= 0 || u >= 1) continue;
                        v = (i & 1) == 0 ? .225 : .775;
                    } else {
                        v = g.inner > 0 ? .07 + .18 * noise : .32 + .34 * noise;
                    }
                }
                CombatEffectsClient.point(g, u, lane ? 2 * v - 1 : v, p);
                x = (int) Math.floor(p[0]);
                z = (int) Math.floor(p[1]);
            }
            double dx = x + .5 - ex, dz = z + .5 - ez;
            if (dx * dx + dz * dz > RANGE * RANGE || !g.contains(x + .5, g.y, z + .5) || occupied(x, z)) continue;
            // Nearby simultaneous strikes share the same paving.
            if (peers != null) {
                for (ArenaSurface peer : peers) if (peer != null && peer.occupied(x, z)) continue candidate;
            }
            dx = x + .5 - g.x;
            dz = z + .5 - g.z;
            probes++;
            Tile tile = sampler.read(x, g.y, z);
            if (tile == null) continue;
            tile.dx = lane ? g.tx - g.x : dx;
            tile.dz = lane ? g.tz - g.z : dz;
            if (hive) {
                if (lane) tile.normal(g, Math.signum(v - .5));
                double front = lane ? Math.abs(v - .5) * 2 : v;
                tile.start = 1 + 2 * front;
                tile.end = tile.start + 5;
                double loft = lane ? .19
                    : skill == HiveClock.SPORE ? (g.radius > 5 ? .72 : .48) * (1.21 - .66 * v) : .28;
                tile.height = loft * (.67 + .33 * noise);
                tile.angle = tile.height * 26;
            } else if (forge) {
                tile.forged = true;
                tile.waiting = charge;
                tile.start = (lane ? u : v) * 2;
                tile.end = tile.start + 7;
                tile.height = (charge ? .51 : skill == 1 ? .96 : .72) * (.69 + .31 * noise);
                tile.angle = (charge ? -30 : 26) * tile.height;
            } else if (throne) {
                double weight = RIDGES[i][2];
                tile.start = RIDGES[i][3];
                tile.end = RoyalGravity.HOLD + 3;
                tile.height = .72 + .74 * weight;
                tile.angle = 8 + 10 * weight + 6 * tile.start;
                tile.throne = true;
            } else {
                tile.verdict = true;
                if (lane) tile.normal(g, Math.signum(.5 - v));
                tile.start = lane ? Math.abs(u - .5) * 2 : v;
                tile.end = 7;
                tile.height = (.46 + .23 * noise) * (beat == 4 ? 1.14 : .68);
                tile.angle = beat == 4 ? (lane ? 28 : -28) : 16;
                tile.finalSeal = beat == 4;
            }
            tiles[size++] = tile;
        }
    }

    private boolean occupied(int x, int z) {
        for (int i = 0; i < size; i++) if (tiles[i].x == x && tiles[i].z == z) return true;
        return false;
    }

    void emit(BlockMotionRenderer renderer, double age) {
        emittedAge = age;
        for (int i = 0; i < size; i++) {
            Tile tile = tiles[i];
            double scale = tile.scale(age);
            boolean drawn = scale > 0
                && renderer.add(tile.sample, tile.height * scale, tile.angle * scale, tile.dx, tile.dz);
            // Use the actual lift after camera fade, clearance and vertex budgeting. Never bridge a stair tread.
            tile.shadow = drawn && style != Style.HIVE && tile.sample.boxCount() == 1 ? tile.sample.motion.lift() : 0;
        }
    }

    /** Append to the caller's untextured triangle batch after the block pass. */
    int drawShadows(double age, int vertices) {
        if (style == Style.HIVE || age != emittedAge) return 0;
        int used = 0;
        for (int i = 0; i < size && vertices - used >= SHADOW.length; i++) {
            Tile tile = tiles[i];
            if (tile.shadow < .009) continue;
            double x = tile.x + .5 - RenderManager.renderPosX, z = tile.z + .5 - RenderManager.renderPosZ;
            double y = tile.sample.top + .015 - RenderManager.renderPosY;
            used += shadow(x, y, z, tile.shadow, vertices - used, ArenaSurface::shade);
        }
        return used;
    }

    // A dark core and four feathered edges, clipped to the one surveyed cell.
    private static final int[] SHADOW = { 0, 1, 2, 0, 2, 3, 0, 4, 5, 0, 5, 1, 1, 5, 6, 1, 6, 2, 2, 6, 7, 2, 7, 3, 3, 7,
        4, 3, 4, 0 };

    interface Shade {

        void vertex(double x, double y, double z, float alpha);
    }

    static int shadow(double x, double y, double z, double lift, int vertices, Shade sink) {
        if (vertices < SHADOW.length || lift < .009) return 0;
        double u = Math.min(1, lift / .22);
        float alpha = (float) (.74 * u * u * (3 - 2 * u) / (1 + .42 * lift));
        double half = .39 - .1 * lift;
        for (int i : SHADOW) {
            int corner = i & 3;
            double radius = i < 4 ? half : .5;
            sink.vertex(
                x + (corner < 2 ? -radius : radius),
                y,
                z + (corner == 0 || corner == 3 ? -radius : radius),
                i < 4 ? alpha : 0);
        }
        return SHADOW.length;
    }

    private static void shade(double x, double y, double z, float alpha) {
        GL11.glColor4f(.057F, .033F, .047F, alpha);
        GL11.glVertex3d(x, y, z);
    }

    static final class Tile {

        final int x, z;
        final BlockMotionSample sample;
        double start, end, dx, dz, height, angle, shadow;
        boolean throne, verdict, finalSeal, forged, waiting;

        Tile(int x, int z, BlockMotionSample sample) {
            this.x = x;
            this.z = z;
            this.sample = sample;
        }

        private void normal(CombatGeometry g, double sign) {
            double weight = sign / Math.max(1, Math.hypot(g.tx - g.x, g.tz - g.z));
            dx = (g.z - g.tz) * weight;
            dz = (g.tx - g.x) * weight;
        }

        double scale(double age) {
            if (forged) return waiting ? 0 : MiaoBlockMotion.pulse((age - 1 - start) / (end - start));
            // ClientTick END decrements the field before the throne camera starts at tick zero.
            if (throne) return gravity(age - 1);
            if (verdict) {
                double clock = age - 1;
                double hinge = Math.max(0, Math.min(1, (clock + 9 - 2 * start) / 6));
                double fall = Math.max(0, Math.min(1, -clock / 2));
                double recoil = MiaoBlockMotion.pulse((clock - start) / (end - start));
                return finalSeal ? hinge * fall + .28 * recoil : .36 * hinge * fall + recoil;
            }
            double t = (age - start) / (end - start);
            if (t <= 0 || t >= 1) return 0;
            return 4 * t * (1 - t);
        }

        private double gravity(double age) {
            if (age >= RoyalGravity.HOLD)
                return .09 * MiaoBlockMotion.pulse((age - RoyalGravity.HOLD) / (end - RoyalGravity.HOLD));
            // Stagger the rise, then let every block fall on the same downbeat as the captured player.
            double lift = RoyalGravity.rise(age < RoyalGravity.FALL ? age - start : age);
            double u = Math.max(0, Math.min(1, 1 + age / (DRIFT - 2 * start)));
            double drift = age < RoyalGravity.FALL ? .11 * u * u * (3 - 2 * u) : 0;
            return drift * (1 - lift) + lift * (1 + .03 * Math.sin(.49 * age + 9 * start));
        }
    }
}
