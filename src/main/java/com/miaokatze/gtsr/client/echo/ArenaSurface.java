// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;

import org.lwjgl.opengl.GL11;

import com.miaokatze.gtsr.client.echo.BossFieldMesh.Style;
import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionRenderer;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** One snapshot of the paving per strike, including the king's windup and suspended floor. */
final class ArenaSurface {

    static final int PROBES_PER_TICK = 80, MAX_TILES = 64;
    static final int TRACK_RETURN = 6, SPLIT = 5;
    private static final int RANGE = 48;
    static final int DRIFT = 8;
    static final int LOCKED = EntitySilentKing.METEOR_IMPACT_TICKS - EntitySilentKing.METEOR_TRACKING_TICKS;
    // Across, along, height weight, delay. Alternate wings so smaller budgets preserve both silhouettes.
    private static final double[][] RIDGES = { { -2, -2, .12, .25 }, { 2, 3, 0, .10 }, { -4, -1, 1, .58 },
        { 4, 1, .98, .50 }, { -3, 1, .41, .31 }, { 3, -2, .58, .36 }, { -2, 2, .02, .05 }, { 2, -2, .32, .26 },
        { -3, -1, .76, .18 }, { 3, 0, .54, .14 }, { -3, -2, .46, .47 }, { 2, -3, .09, .56 }, { -4, 0, .62, .69 },
        { 4, -1, .80, .69 }, { -3, 2, .21, .51 }, { 3, 2, .32, .27 } };
    final Tile[] tiles;
    int direction;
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
        direction = s.direction;
        double heading = 0;
        boolean orbit = style == Style.ROYAL && skill == EntitySilentKing.SKILL_ORBIT;
        if (orbit && g.shape != CombatGeometry.POINT) return;
        if (orbit || style == Style.ROYAL
            && (skill == EntitySilentKing.SKILL_THRONE || skill == EntitySilentKing.SKILL_ECHO)) {
            Entity king = world.getEntityByID(s.entity);
            if (king == null) return;
            heading = Math.atan2(g.z - king.posZ, g.x - king.posX);
            if (orbit && king instanceof EntitySilentKing caster)
                heading += (caster.getCombatPhase() == 4 ? -1 : 1) * Math.PI / 2;
        }
        scatter(g, s.sequence, s.duration, skill, heading, eye.posX, eye.posY, eye.posZ, (x, y, z) -> {
            BlockMotionSample sample = BlockMotionSample.capture(world, x, y, z);
            if (sample == null || !inside(g, skill, sample.centerX, sample.top, sample.centerZ)) return null;
            return new Tile(x, z, sample);
        }, peers);
    }

    private boolean inside(CombatGeometry g, int skill, double x, double y, double z) {
        if ((style == Style.HIVE || style == Style.COURT) && Math.abs(y - g.y) > 1) return false;
        if (style != Style.ROYAL || skill != EntitySilentKing.SKILL_SHOCK || g.shape != CombatGeometry.CIRCLE)
            return g.contains(x, y, z);
        // Match the server's three-block offset from the six-wide body, including its rounded corners.
        double dx = Math.max(0, Math.abs(x - g.x) - 3), dz = Math.max(0, Math.abs(z - g.z) - 3);
        return Math.abs(y - g.y) <= 5 && dx * dx + dz * dz <= g.radius * g.radius;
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
        if (g.radius <= 0 || Math.abs(ey - g.y) > RANGE) return;
        boolean lane = g.shape == CombatGeometry.LINE || g.shape == CombatGeometry.CHAIN;
        boolean court = style == Style.COURT;
        boolean mirror = style == Style.MIRROR;
        if (mirror && skill == 6) return;
        boolean forge = style == Style.FOUNDRY;
        boolean hive = style == Style.HIVE;
        boolean silk = hive && skill == 9 && lane;
        boolean clutch = hive && (skill == 7 || skill == 8);
        boolean charge = lane && forge && skill == 2;
        boolean throne = style == Style.ROYAL && skill == EntitySilentKing.SKILL_THRONE;
        boolean crush = style == Style.ROYAL && skill == EntitySilentKing.SKILL_ECHO;
        boolean domain = style == Style.ROYAL && skill == EntitySilentKing.SKILL_SHOCK;
        boolean orbit = style == Style.ROYAL && skill == EntitySilentKing.SKILL_ORBIT;
        if (orbit && g.shape != CombatGeometry.POINT) return;
        boolean verdict = style == Style.ROYAL && skill == EntitySilentKing.SKILL_VERDICT;
        int beat = (sequence & 31) / 4;
        boolean edict = style == Style.ROYAL && skill == EntitySilentKing.SKILL_EDICT && lane;
        int slot = sequence & 3;
        double aisle = 0;
        if (edict) {
            double dx = g.tx - g.x, dz = g.tz - g.z;
            aisle = Math.max(.25, Math.min(.75, ((ex - g.x) * dx + (ez - g.z) * dz) / Math.max(1, dx * dx + dz * dz)));
        }
        boolean seal = style == Style.ROYAL && skill == EntitySilentKing.SKILL_SEAL && lane;
        double[] pull = style == Style.ROYAL && skill == EntitySilentKing.SKILL_SWEEP
            ? RoyalSkillVisual.direction(direction)
            : null;
        boolean meteor = style == Style.ROYAL && skill == EntitySilentKing.SKILL_CROWN
            && CombatEffectsClient.isMeteor(sequence);
        if (crush && g.radius <= g.inner) return;
        if (throne && (g.inner > 0 || BossFieldMesh.throneSlam(style, skill, sequence))) return;
        double forwardX = Math.cos(heading), forwardZ = Math.sin(heading);
        double offset = (sequence * 73L & 255) / 256D;
        int count = throne ? RIDGES.length
            : crush || meteor || domain || orbit || seal || verdict || pull != null ? 32
                : Math.min(tiles.length, ordinary);
        // Four concurrent seals, with the previous strike still settling for part of the windup.
        int cap = court ? Math.min(tiles.length, skill == 4 || skill == 8 && lane ? 10 : 16)
            : silk || forge && (skill == 6 || skill == 8) ? Math.min(tiles.length, ordinary / 2)
                : verdict ? Math.min(tiles.length, ordinary >= 20 ? 8 : 4)
                    : edict ? Math.min(12, tiles.length) : tiles.length;
        candidate: for (int i = 0; i < count && probes < cap; i++) {
            double u = (i * .61803398875 + offset) % 1, noise = (i * .41421356 + offset) % 1;
            double v = .22 + i % 3 * .29 + .13 * noise;
            int x, z;
            if (domain) {
                double depth = g.inner > 0 ? g.inner + 1.5 + (i / 4 % 2) * 4 : 5;
                double across = (i / 4 + 1) / 2 * ((i & 4) == 0 ? 1 : -1);
                if (g.inner > 0) across *= 2;
                depth *= (i & 2) == 0 ? -1 : 1;
                x = (int) Math.floor(g.x + ((i & 1) == 0 ? depth : across));
                z = (int) Math.floor(g.z + ((i & 1) == 0 ? across : depth));
            } else if (throne) {
                double across = RIDGES[i][0], along = RIDGES[i][1];
                x = (int) Math.floor(g.x + forwardX * along + forwardZ * across);
                z = (int) Math.floor(g.z + forwardZ * along - forwardX * across);
            } else {
                if (court) {
                    // Stagger the lips of the true cut. Keep one opposing pair at its centre even in low detail.
                    if (lane) {
                        if (i < 2) u = i == 0 ? .485 : .515;
                        double offsetSide = skill == 7 ? .22 + .15 * noise : .32 + .09 * noise;
                        v = .5 + ((i & 1) == 0 ? -offsetSide : offsetSide);
                    } else if (g.inner > 0) {
                        v = (i & 1) == 0 ? .09 + .13 * noise : .78 + .12 * noise;
                    } else {
                        u = (sequence & 3) * .125 + (i % 4) * .25 + .09 * noise;
                        v = .31 + .5 * noise;
                    }
                } else if (mirror) {
                    // Sample the two lips of the fault, never the refuge between inversion rings.
                    if (lane) {
                        v = .5 + ((i & 1) == 0 ? -1 : 1) * (.14 + .21 * noise);
                    } else if (g.inner > 0) {
                        v = i % 2 == 0 ? .08 + .11 * noise : .78 + .12 * noise;
                    } else if (skill == 5 || skill == 7 || skill == 8) {
                        u = (i & 1) * .5 + .23 * (noise - .5) + .125 * (direction & 1);
                        v = .24 + .55 * ((i / 2 * .61803398875) % 1);
                    }
                } else if (silk) {
                    double border = (1.5 + noise) / (2 * g.radius);
                    v = (sequence & 1) == 0 ? 1 - border : border;
                } else if (clutch) {
                    v = .39 + .29 * noise;
                } else if (forge) {
                    if (charge) {
                        // Two staggered wheel tracks. Probe the entire course just once, then wake only swept tiles.
                        u = (.5 + (i / 2 * 7) % 18) / 18;
                        v = .5 + ((i & 1) == 0 ? -1 : 1) * (.27 + .09 * noise);
                    } else if (lane && skill == 8 && g.radius > 8) {
                        // Wide broken rails straddle a narrow open passage. Lift only their two *inside* edges.
                        boolean left = (sequence & 31) % 3 == 0;
                        v = (.75 + noise * 1.9) / (2 * g.radius);
                        if (left) v = 1 - v;
                    } else if (lane && skill == 7) v = .5 + ((i & 1) == 0 ? -.17 : .17);
                    else if (!lane && g.inner == 0 && skill == 1) v = .44 + .50 * noise;
                } else if (verdict) {
                    if (lane) {
                        u = .5 + ((i & 2) == 0 ? -1 : 1) * (.057 + .074 * (i / 4));
                        if (u <= 0 || u >= 1) continue;
                        v = (i & 1) == 0 ? .225 : .775;
                    } else {
                        v = g.inner > 0 ? .07 + .18 * noise : .32 + .34 * noise;
                    }
                } else if (edict) {
                    u = aisle + ((i & 1) == 0 ? -1 : 1) * (.016 + .033 * (i / 2));
                    if (u <= 0 || u >= 1) continue;
                    double margin = (1.62 + .54 * noise) / (2 * g.radius);
                    v = slot == 0 ? 1 - margin : margin;
                } else if (orbit) {
                    u = heading / (2 * Math.PI) + ((i & 1) == 0 ? -.25 : .25) + .31 * (noise - .5);
                    v = .52 + .31 * (i % 3) / 2;
                } else if (seal) {
                    u = .5 + ((i & 2) == 0 ? -1 : 1) * Math.min(.46, .035 + .084 * (i / 4));
                    v = .5 + ((i & 1) == 0 ? -1 : 1) * (.23 + .07 * noise);
                } else if (meteor) v = .69 + .19 * noise;
                else if (crush) {
                    // Opposing pairs at three depths. Never sample the centre of the second strike.
                    int pair = i / 2;
                    u = heading / (2 * Math.PI) + .25 + (i & 1) * .5 + pair * .38196601125;
                    v = pair % 3 == 0 ? .88 : pair % 3 == 1 ? .36 : .66;
                }
                double[] p = CombatEffectsClient.point(g, u, lane ? 2 * v - 1 : v);
                x = (int) Math.floor(p[0]);
                z = (int) Math.floor(p[1]);
            }
            double dx = x + .5 - ex, dz = z + .5 - ez;
            if (dx * dx + dz * dz > RANGE * RANGE || !inside(g, skill, x + .5, g.y, z + .5) || occupied(x, z)) continue;
            // A linked cut leaves the meteor's lifted cells alone, just as simultaneous stamps share the floor.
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
            if (court) {
                tile.court = true;
                double hand = (sequence & 1) == 0 ? 1 : -1;
                if (lane) {
                    double side = v < .5 ? -1 : 1;
                    tile.normal(g, skill == 5 ? hand : skill == 7 ? hand * side : -side);
                } else if (skill == 2 || skill == 6 && g.inner > 0) {
                    tile.dx = -dx;
                    tile.dz = -dz;
                }
                double depth = lane ? Math.abs(u - .5) * 2 : skill == 6 ? 1 - v : v;
                tile.start = depth * 1.25;
                tile.end = tile.start + (skill == 4 ? 3.7 : 5);
                tile.height = (skill == 8 ? .82 : skill == 2 || skill == 5 ? .68 : skill == 4 ? .39 : .55)
                    * (.7 + .3 * noise);
                tile.angle = (skill == 5 ? 31 : skill == 7 ? 26 : 18) * tile.height;
            } else if (mirror) {
                tile.porcelain = true;
                tile.press = skill == 3 && direction > 0 || skill == 8 && direction == 4;
                // A small opposing roll makes the whole cell appear displaced without moving its collision.
                double hand = (direction & 1) == 0 ? 1 : -1;
                if (lane) tile.normal(g, hand * Math.signum(.5 - v));
                else if (skill == 5 || skill == 7 || skill == 8) {
                    tile.dx = -dz * hand;
                    tile.dz = dx * hand;
                } else if (tile.press) {
                    tile.dx = -dx;
                    tile.dz = -dz;
                }
                double depth = lane ? Math.abs(v - .5) * 2 : v;
                tile.start = (tile.press ? 1 - depth : depth) * 1.4;
                tile.end = tile.start + (skill == 4 ? 3 : skill == 7 ? 4 : 6);
                tile.height = (skill == 3 ? .82 : skill == 8 ? .66 : lane ? .33 : .47) * (.72 + .28 * noise);
                tile.angle = -(9 + tile.height * 19);
            } else if (hive) {
                if (skill == 6 && direction < 2 && g.inner > 0) {
                    double sign = direction == 0 ? -1 : 1;
                    tile.dx = -dz * sign;
                    tile.dz = dx * sign;
                } else if (lane) tile.normal(g, Math.signum(v - .5));
                double front = lane ? Math.abs(v - .5) * 2 : skill == 5 ? 1 - v : v;
                tile.start = 1 + 2 * front;
                tile.end = tile.start + (silk ? 3 : clutch ? 6 : 5);
                double loft = silk ? .14
                    : clutch ? .45
                        : skill == 6 ? .39
                            : lane ? .19 : skill == 2 ? (g.radius >= 4 ? .72 : .48) * (1.21 - .66 * v) : .28;
                tile.height = loft * (.67 + .33 * noise);
                tile.angle = tile.height * 26;
            } else if (forge) {
                tile.forged = true;
                tile.waiting = charge;
                double front = lane ? u : v;
                if (lane && skill == 6) {
                    double sign = (sequence & 1) == 0 ? 1 : -1;
                    if ((sequence & 31) >= 4) sign = Math.signum(.5 - v);
                    tile.normal(g, sign);
                    front = sign > 0 ? v : 1 - v;
                } else if (lane && (skill == 8 || skill == 10 || skill == 5)) {
                    tile.normal(g, Math.signum(v - .5) * (skill == 8 && g.radius > 8 ? -1 : 1));
                    front = Math.abs(v - .5) * 2;
                } else if (skill == 9 || !lane && skill == 5 && g.inner > 0) {
                    tile.dx = -dx;
                    tile.dz = -dz;
                    front = 1 - v;
                }
                tile.start = front * (skill == 7 ? 3 : 2);
                tile.end = tile.start + (skill == 7 || skill == 8 ? 6 : 7);
                tile.height = (charge ? .51 : skill == 7 || skill == 8 ? .38 : skill == 1 || skill == 10 ? .96 : .72)
                    * (.69 + .31 * noise);
                tile.angle = (charge ? -30 : 26) * tile.height;
            } else if (throne) {
                double weight = RIDGES[i][2];
                tile.start = RIDGES[i][3];
                tile.end = RoyalGravity.HOLD + 3;
                tile.height = .72 + .74 * weight;
                tile.angle = 8 + 10 * weight + 6 * tile.start;
                tile.throne = true;
            } else if (verdict) {
                tile.mode = skill;
                if (lane) tile.normal(g, Math.signum(.5 - v));
                tile.start = lane ? Math.abs(u - .5) * 2 : v;
                tile.end = 7;
                tile.height = (.46 + .23 * noise) * (beat == 4 ? 1.14 : .68);
                tile.angle = beat == 4 ? (lane ? 28 : -28) : 16;
                tile.finalSeal = beat == 4;
            } else if (edict) {
                tile.mode = skill;
                tile.normal(g, slot == 0 ? 1 : -1);
                tile.start = noise;
                tile.end = 4;
                tile.height = .34 + .1 * noise;
                tile.angle = 19;
            } else if (seal) {
                tile.mode = skill;
                tile.normal(g, Math.signum(v - .5));
                tile.start = Math.abs(u - .5) * 2;
                tile.end = 8;
                tile.height = .4 + .25 * noise;
                tile.angle = -24;
            } else if (orbit) {
                tile.mode = skill;
                tile.dx = forwardX;
                tile.dz = forwardZ;
                tile.start = .5 + .5 * (dx * forwardX + dz * forwardZ) / g.radius;
                tile.end = 8;
                tile.height = .36 + .28 * noise;
                tile.angle = 21;
            } else if (pull != null) {
                tile.mode = skill;
                tile.dx = pull[0];
                tile.dz = pull[2];
                tile.start = .5 + .5 * (dx * tile.dx + dz * tile.dz) / g.radius;
                tile.end = 7;
                tile.height = (.47 + .24 * noise) * (pull[1] == 1 ? 1.65 : 1);
                tile.angle = pull[1] == 1 ? 0 : 24;
            } else if (domain) {
                tile.mode = skill;
                tile.dx = (i & 1) == 0 ? Math.signum(dx) : 0;
                tile.dz = (i & 1) == 0 ? 0 : Math.signum(dz);
                tile.start = Math.min(1, Math.abs((i & 1) == 0 ? dz : dx) / (g.inner > 0 ? 8 : 4));
                tile.end = 9;
                tile.height = .55 - .16 * tile.start;
                tile.angle = g.inner > 0 ? 21 : -21;
            } else if (meteor) {
                tile.meteor = true;
                tile.start = noise;
                tile.end = 14;
                tile.height = .62 + .56 * noise;
                tile.angle = -15 - 13 * noise;
            } else if (crush) {
                double radius = Math.hypot(dx, dz);
                double side = (dx * forwardZ - dz * forwardX) / Math.max(1, radius);
                tile.crush = true;
                tile.start = 1 - (radius - g.inner) / (g.radius - g.inner);
                tile.end = RoyalCrush.AFTER;
                tile.height = .12 + side * side * (.47 + .19 * noise);
                tile.angle = -30 * tile.height;
            } else {
                double wave = lane ? u : v;
                tile.start = wave * duration * .32;
                tile.end = Math.min(duration, tile.start + duration * (.62 + noise * .06));
                tile.tune(style, .63 + .37 * noise);
            }
            if (tile.end - tile.start >= 2) tiles[size++] = tile;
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
                && renderer.add(tile.sample, tile.height * scale, tile.tilt(age, scale), tile.dx, tile.dz);
            // Use the actual lift after camera fade, clearance and vertex budgeting. Never bridge a stair tread.
            tile.shadow = drawn
                && (tile.court || tile.porcelain
                    || tile.forged
                    || tile.throne
                    || tile.crush
                    || tile.meteor
                    || tile.mode != 0)
                && tile.sample.boxCount() == 1 ? tile.sample.motion.lift() : 0;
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
        boolean throne, court, crush, meteor, finalSeal, forged, waiting, porcelain, press;
        int mode;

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

        private void tune(Style style, double strength) {
            switch (style) {
                case ROYAL:
                    height = .64;
                    angle = 11;
                    break;
                default:
                    height = .84 * strength;
                    angle = 11 * strength;
            }
        }

        double scale(double age) {
            if (court) {
                double clock = age - 1;
                if (clock >= 0) return .34 * MiaoBlockMotion.pulse((clock - start) / (end - start));
                double up = Math
                    .max(0, Math.min(1, (clock + CourtClock.FREEZE - start) / (CourtClock.FREEZE - 1.5 - start)));
                return up * up * (3 - 2 * up) * Math.min(1, -clock / 1.5);
            }
            if (porcelain) {
                double clock = age - 1;
                if (clock >= 0) {
                    double rebound = MiaoBlockMotion.pulse((clock - start) / (end - start));
                    return press ? .16 * rebound : rebound;
                }
                // A loaded compression crashes to rest on contact. An opening cut merely tips before takeoff.
                double lift = Math.max(0, Math.min(1, (clock + SPLIT - start) / (SPLIT - 1 - start)));
                double arrest = Math.min(1, -clock);
                return (press ? 1 : .22) * lift * lift * (3 - 2 * lift) * arrest;
            }
            if (forged) return waiting ? 0 : MiaoBlockMotion.pulse((age - 1 - start) / (end - start));
            // ClientTick END decrements the field before the throne camera starts at tick zero.
            if (throne) return gravity(age - 1);
            if (crush) return compression(age - 1);
            if (mode == EntitySilentKing.SKILL_VERDICT) {
                double clock = age - 1;
                double hinge = Math.max(0, Math.min(1, (clock + 9 - 2 * start) / 6));
                double fall = Math.max(0, Math.min(1, -clock / 2));
                double recoil = MiaoBlockMotion.pulse((clock - start) / (end - start));
                return finalSeal ? hinge * fall + .28 * recoil : .36 * hinge * fall + recoil;
            }
            if (mode == EntitySilentKing.SKILL_EDICT) {
                double clock = age - 1;
                double lift = .55 * Math.max(0, Math.min(1, (clock + 8 - start * 2) / 5));
                double snap = .45 * Math.max(0, Math.min(1, clock + 2));
                return (lift + snap) * Math.max(0, Math.min(1, -clock));
            }
            if (mode == EntitySilentKing.SKILL_SEAL) {
                double clock = age - 1;
                double lip = .12 * Math.max(0, clock < 0 ? 1 + clock / 6 : 1 - clock);
                return lip + MiaoBlockMotion.pulse((clock - start) / (end - start));
            }
            if (mode == EntitySilentKing.SKILL_SHOCK || mode == EntitySilentKing.SKILL_SWEEP
                || mode == EntitySilentKing.SKILL_ORBIT) {
                double clock = age - 1;
                if (clock < 0) return .31 * Math.max(0, 1 + (clock - 2 * start) / 7);
                return Math.max(0, .31 * (1 - 2 * start / 7) * (1 - clock))
                    + MiaoBlockMotion.pulse((clock - start) / (end - start));
            }
            if (meteor) {
                double clock = age - 1;
                if (clock >= 0) return MiaoBlockMotion.pulse((clock - start) / (end - start));
                double lift = Math.max(0, Math.min(1, (clock + LOCKED - 18 * start) / 22));
                double pull = lift * lift * (3 - 2 * lift) * (.52 + .12 * Math.sin(.29 * clock + 11 * start));
                return pull * Math.min(1, -clock / 3);
            }
            double t = (age - start) / (end - start);
            if (t <= 0 || t >= 1) return 0;
            return 4 * t * (1 - t);
        }

        double tilt(double age, double scale) {
            if (court && age >= 1) return -angle * scale;
            if (age < 1 && (meteor || porcelain)) return -angle * scale;
            return (crush && age < 1 ? 48 * height : angle) * scale;
        }

        private double compression(double age) {
            if (age >= 0) {
                // The inner layer gives way first. The two flanks kick out, then settle under their own weight.
                double lag = 1.6 * (1 - start);
                return MiaoBlockMotion.pulse((age - lag) / (6 + 2 * start));
            }
            double elapsed = RoyalCrush.LOAD + age;
            double bend = Math.max(0, Math.min(1, (elapsed - 5 * start) / 3));
            double flatten = Math.max(0, Math.min(1, (elapsed - 8 - 5 * start) / 3));
            double weight = bend * bend * (3 - 2 * bend) * (1 - flatten * flatten * (3 - 2 * flatten));
            return weight * (.065 + .105 * RoyalCrush.pressure(elapsed)) / height;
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
