// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.lang.ref.WeakReference;
import java.util.Arrays;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;

import org.joml.Vector3d;
import org.joml.Vector4d;

import com.miaokatze.gtsr.client.encounter.HiveMotion;
import com.miaokatze.gtsr.client.encounter.TechniqueLight;
import com.miaokatze.gtsr.client.singularity.SingularityShaderCompat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveBrood;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;
import com.miaokatze.miaokatzecore.client.render.GlScope;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;

/** The paving follows the cast. Incubation and the living shield follow the actual visible actors. */
public final class HiveScene extends BattlefieldScenes.Scene {

    private static final int NECTAR = 0xffb648, MINT = 0x52f4b1, PEARL = 0xffefac;
    private static final Int2FloatOpenHashMap lamps = new Int2FloatOpenHashMap(80);
    private static final String[] TIPS = { "elytron_1_0", "elytron_1_1", "elytron_1_2", "elytron_-1_0", "elytron_-1_1",
        "elytron_-1_2" };
    private static final Vector3d lightPort = new Vector3d();
    private static WeakReference<WorldClient> lightWorld = new WeakReference<>(null);
    private static long stamp;

    private final BlockMotionSample[] floor = new BlockMotionSample[HiveClock.MAX_MARKS * 7];
    private final double[] start = new double[floor.length];
    private final double[] px = new double[floor.length], pz = new double[floor.length];
    private final int[] index = new int[floor.length], cancelledAt = new int[32];
    private final double[] coords = new double[12];
    private final Vector4d basis = new Vector4d();
    private int count, sampled, prepared, active, withdrawn;

    /** Only the renderer submits a visible actor. Keep ids, never an entity list or a strong world reference. */
    public static void offer(EntityOldEcho actor, double heat) {
        Minecraft mc = Minecraft.getMinecraft();
        WorldClient world = mc.theWorld;
        if (world == null || actor.worldObj != world || mc.renderViewEntity == null) return;
        boolean queen = actor.getKind() == EchoKind.DC08;
        if (queen && actor.hiveVoiceMask() == 0 && breath(actor.getSkillId(), actor.getSkillTicks()) <= 0) return;
        double d = mc.renderViewEntity.getDistanceSqToEntity(actor);
        int reach = queen ? 56 : HiveBrood.egg(actor) ? 20 : 38;
        if (d > reach * reach || !queen && d < .9 || SingularityShaderCompat.isRenderingShadowPass()) return;
        if (lightWorld.get() != world) {
            clearLights();
            lightWorld = new WeakReference<>(world);
        }
        long now = world.getTotalWorldTime();
        if (stamp != now) {
            lamps.clear();
            stamp = now;
        }
        if (lamps.size() < (queen ? 80 : 78)) lamps.put(actor.getEntityId(), (float) heat);
    }

    static boolean hasLights() {
        return !lamps.isEmpty();
    }

    static void clearLights() {
        lamps.clear();
        lightWorld.clear();
    }

    /** One bounded light draw after the terrain batch, including the intervals between casts. */
    static void lights(Minecraft mc, double ox, double oy, double oz, float partial) {
        if (mc.theWorld == null || lightWorld.get() != mc.theWorld || stamp != mc.theWorld.getTotalWorldTime()) {
            clearLights();
            return;
        }
        boolean low = mc.gameSettings.particleSetting == 2;
        int remaining = low ? 2 : 5;
        try (GlScope ignored = new GlScope(); TechniqueLight light = TechniqueLight.begin((stamp & 4095) + partial)) {
            var items = lamps.int2FloatEntrySet()
                .fastIterator();
            while (items.hasNext()) {
                var item = items.next();
                Entity actor = mc.theWorld.getEntityByID(item.getIntKey());
                if (!(actor instanceof EntityOldEcho unit) || !unit.isEntityAlive()) continue;
                double x = unit.lastTickPosX - ox + partial * (unit.posX - unit.lastTickPosX);
                double y = unit.lastTickPosY - oy + partial * (unit.posY - unit.lastTickPosY);
                double z = unit.lastTickPosZ - oz + partial * (unit.posZ - unit.lastTickPosZ);
                if (unit.getKind() == EchoKind.DC08) remaining = mother(light, unit, x, y, z, partial, low, remaining);
                else if (HiveBrood.member(unit))
                    remaining = child(light, unit, x, y, z, partial, item.getFloatValue(), low, remaining);
            }
        } finally {
            lamps.clear();
        }
    }

    /** A single soft lobe faces the eye. Crossed quads would double the brightness of the yolk at some angles. */
    private static void gland(TechniqueLight l, int rgb, double alpha, double x, double y, double z, double r) {
        double dx = r * ActiveRenderInfo.rotationX, dz = r * ActiveRenderInfo.rotationZ;
        double ux = r * ActiveRenderInfo.rotationYZ, uy = r * ActiveRenderInfo.rotationXZ;
        double uz = r * ActiveRenderInfo.rotationXY;
        l.vertex(TechniqueLight.SPORE, rgb, alpha, x - dx - ux, y - uy, z - dz - uz, 0, -1);
        l.vertex(TechniqueLight.SPORE, rgb, alpha, x + dx - ux, y - uy, z + dz - uz, 0, 1);
        l.vertex(TechniqueLight.SPORE, rgb, alpha, x + dx + ux, y + uy, z + dz + uz, 1, 1);
        l.vertex(TechniqueLight.SPORE, rgb, alpha, x - dx + ux, y + uy, z - dz + uz, 1, -1);
    }

    /** One budget for all visible hives. The rest of the cohort stays on the small shared spore profile. */
    private static int focus(TechniqueLight l, int remaining, int rgb, double energy, double x, double y, double z,
        double radius, double reach) {
        if (remaining > 0 && energy > .04) {
            l.pulse(rgb, energy, x, y, z, radius, reach);
            return remaining - 1;
        }
        gland(l, rgb, .57 * energy, x, y, z, 1.22 * radius);
        return remaining;
    }

    private static int child(TechniqueLight l, EntityOldEcho unit, double x, double y, double z, float partial,
        double heat, boolean low, int remaining) {
        double age = HiveBrood.age(unit) + partial;
        if (HiveBrood.egg(unit)) {
            double throb = .5 + .5 * Math.sin(age * .21 + unit.getEntityId());
            // Only the last heartbeat lights the paving. A broken shell never reaches this window.
            if (age >= HiveClock.INCUBATION - 10)
                remaining = focus(l, remaining, NECTAR, .43 + .49 * heat, x, y + .33, z, .41 + .28 * heat, 1.67);
            else gland(l, NECTAR, .21 + .09 * throb + .34 * heat, x, y + .28, z, .41 + .08 * throb + .35 * heat);
            if (!low && heat > .02) {
                for (int i = 0; i < 3; i++) {
                    double a = Math.PI - Math.toRadians(unit.renderYawOffset) + .33 + i * Math.PI * 2 / 3;
                    double dx = Math.sin(a), dz = Math.cos(a);
                    l.beam(
                        TechniqueLight.ARC,
                        PEARL,
                        .65 * heat,
                        x + .07 * dx,
                        y + .59,
                        z + .07 * dz,
                        x + dx * .39,
                        y + .2,
                        z + dz * .39,
                        .14,
                        .079);
                }
            }
            return remaining;
        }
        if (unit.getKind() == EchoKind.DR04 && age < 12) {
            double u = age / 12;
            remaining = focus(
                l,
                remaining,
                PEARL,
                1.04 * (1 - smooth(age, 1, 10)),
                x,
                y + .33 + .48 * u,
                z,
                .67 + .69 * u,
                2.35);
        }
        if (HiveBrood.rooted(unit)) {
            boolean bee = unit.getKind() == EchoKind.DR18;
            double gain = smooth(age, 0, 3) * (1 - smooth(age, bee ? 22 : 6, bee ? 34 : 14));
            double h = y + unit.height * (bee ? .3 : .72);
            if (bee) gland(l, NECTAR, gain * .77, x, h, z, .93);
            else if (unit.getKind() == EchoKind.DR14)
                remaining = focus(l, remaining, MINT, .86 * gain, x, h, z, 1.03, 2.47);
            if (bee) {
                double dx = unit.posX - unit.lastTickPosX, dy = unit.posY - unit.lastTickPosY;
                double dz = unit.posZ - unit.lastTickPosZ;
                double length = Math.min(low ? 1.6 : 2.7, 2.48 / Math.max(.01, Math.sqrt(dx * dx + dy * dy + dz * dz)));
                l.beam(
                    TechniqueLight.ARC,
                    PEARL,
                    gain * .78,
                    x,
                    h,
                    z,
                    x - dx * length,
                    h - dy * length,
                    z - dz * length,
                    .32,
                    .085);
            }
        }
        boolean singing = HiveBrood.enhanced(unit), gift = HiveBrood.blessed(unit);
        if (!singing && !gift) return remaining;
        EntityOldEcho queen = HiveBrood.source(unit);
        if (queen == null || singing && queen.hiveVoiceMask() == 0) return remaining;
        // Gold travels down each blessing thread. The chorus answers in unison despite staggered thread LOD.
        double beat = queen.ticksExisted + partial;
        double pulse = singing ? .5 + .5 * Math.cos(beat * .36)
            : .5 + .5 * Math.cos((beat + (unit.getEntityId() & 7)) * (2 * Math.PI / 36));
        gland(l, singing ? MINT : NECTAR, .34 + .51 * pulse, x, y + unit.height * .62, z, .71 + .59 * pulse);
        if (gift) {
            // Regeneration glints stay on the actual recipients as the queen turns to attack.
            double t = unit.ticksExisted + partial;
            for (int i = 0; i < (low ? 1 : 3); i++) {
                double u = (t * .031 + i / 3.) % 1;
                double size = .32 * Math.sin(Math.PI * u), a = t * .043 + i * 2.4 + unit.getEntityId();
                double r = Math.max(.72, unit.width * .81);
                double px = x + r * Math.sin(a), pz = z + r * Math.cos(a);
                double py = y + .21 + u * (unit.height + .82);
                double dx = ActiveRenderInfo.rotationX * size, dz = ActiveRenderInfo.rotationZ * size;
                l.beam(TechniqueLight.EDGE, MINT, 1, px - dx, py, pz - dz, px + dx, py, pz + dz, size, size);
                l.beam(TechniqueLight.EDGE, MINT, 1, px, py - size, pz, px, py + size, pz, size, size);
                if (!low) gland(l, MINT, .41, px, py, pz, 2.65 * size);
            }
        }
        return remaining;
    }

    /** The shell lifts before impact. The wing keeps cutting for the full sweep. */
    private static double breath(int id, double time) {
        if (id < 1 || id > 14) return 0;
        int lead = switch (id) {
            case 5, 9, 10 -> 34;
            case 3, 11 -> 24;
            case 13 -> 21;
            case 7 -> 16;
            default -> 12;
        };
        double strength = id == HiveClock.SPORE ? flash(time - HiveClock.RELEASE, 12, 0, 8) : 0;
        for (int i = 0; HiveClock.contact(id, i) >= 0; i++) {
            double age = time - HiveClock.contact(id, i) + HiveClock.lead(id);
            int hold = id == 6 ? 18 : id == 9 ? HiveClock.SILK - 12 : 0;
            strength = Math.max(strength, flash(age, lead, hold, id == 11 ? 28 : 12));
        }
        return strength;
    }

    private static double flash(double age, int lead, int hold, int fade) {
        return smooth(age, -lead, -1) * (1 - smooth(age, hold, hold + fade));
    }

    private static int release(TechniqueLight l, EntityOldEcho queen, int id, double time, double heading, double x,
        double y, double z, float partial, int remaining) {
        double dx = Math.sin(heading), dz = Math.cos(heading);
        if (id == HiveClock.SPORE || id == 13) {
            double light = id == 13 ? breath(id, time) : flash(time - HiveClock.RELEASE, 12, 0, 8);
            lightPort.set(0, HiveClock.MOUTH_Y, -HiveClock.MOUTH_FORWARD);
            if (light > .01 && HiveMotion.socket(queen, partial, "launcher", lightPort)) remaining = focus(
                l,
                remaining,
                PEARL,
                light,
                x + lightPort.x,
                y + lightPort.y,
                z + lightPort.z,
                .68 + .83 * light,
                2.31);
        } else if (id == 4 || id == 14) {
            boolean heavy = id == 14;
            for (int i = 0; HiveClock.contact(id, i) >= 0; i++) {
                double age = time - HiveClock.contact(id, i) + HiveClock.lead(id);
                double light = flash(age, heavy ? 12 : 9, 0, 6);
                if (light < .01) continue;
                double across = heavy ? ((i & 1) == 0 ? -1.05 : 1.05) : .51 * (i - 3);
                double forward = heavy ? -1.8 : -1.7;
                // The centre shot draws from both sacs. Bridge the moving shell to its fixed release point.
                for (int side = -1; side <= 1; side += 2) {
                    if (side * across > 0) continue;
                    lightPort.set(side * .99, 14.61, 1.98);
                    if (!HiveMotion.socket(queen, partial, side > 0 ? "dorsal_1" : "dorsal_-1", lightPort)) continue;
                    double px = x + lightPort.x, h = y + lightPort.y, pz = z + lightPort.z;
                    remaining = focus(l, remaining, heavy ? MINT : NECTAR, light, px, h, pz, .85 + light, 2.65);
                    l.beam(
                        TechniqueLight.SPARK,
                        PEARL,
                        flash(age, 4, 0, 5),
                        px,
                        h,
                        pz,
                        x + dx * forward + dz * across,
                        y + HiveClock.altitude(id, -HiveClock.lead(id), i),
                        z + dz * forward - dx * across,
                        .56,
                        .14);
                }
            }
        } else if (id == 6) {
            for (int i = 0; i < TIPS.length; i++) {
                int row = i % 3;
                double age = time - HiveClock.contact(id, i / 3);
                double light = flash(age, 12, 18, 9);
                if (light < .01) continue;
                lightPort.set((i < 3 ? 1 : -1) * (6.612 - .81 * row), 4.302 - 1.13 * row, 3.849 + .75 * row);
                if (!HiveMotion.socket(queen, partial, TIPS[i], lightPort)) continue;
                remaining = focus(
                    l,
                    remaining,
                    row == 0 ? PEARL : NECTAR,
                    light,
                    x + lightPort.x,
                    y + lightPort.y,
                    z + lightPort.z,
                    1.24 - .19 * row,
                    2.36);
            }
        } else if (id == 9) {
            double age = time - HiveClock.contact(9, 0);
            double tension = .5 + .5 * Math.cos(age * .21);
            double light = flash(age, 32, HiveClock.SILK - 12, 12) * (.36 + .23 * tension + .41 * flash(age, 7, 0, 8));
            double reach = smooth(age, -29, -12) * (1 - smooth(age, HiveClock.SILK - 9, HiveClock.SILK));
            for (int side = -1; side <= 1; side += 2) {
                lightPort.set(side * 1.98, 1.49, -4.13);
                if (!HiveMotion.socket(queen, partial, side > 0 ? "mandible_1" : "mandible_-1", lightPort)) continue;
                double px = x + lightPort.x, h = y + lightPort.y, pz = z + lightPort.z;
                gland(l, 0xeacfff, .83 * light, px, h, pz, 1.22);
                l.beam(
                    TechniqueLight.ARC,
                    0xd7b6ff,
                    .84 * light,
                    px,
                    h,
                    pz,
                    px + (x + 2 * dx - side * 10 * dz - px) * reach,
                    h + (y + .42 - h) * reach,
                    pz + (z + 2 * dz + side * 10 * dx - pz) * reach,
                    .23,
                    .075);
            }
        }
        return remaining;
    }

    private static int mother(TechniqueLight l, EntityOldEcho queen, double x, double y, double z, float partial,
        boolean low, int remaining) {
        int id = queen.getSkillId(), voices = queen.hiveVoiceMask();
        double heading = -Math.toRadians(
            queen.prevRotationYaw
                + net.minecraft.util.MathHelper.wrapAngleTo180_float(queen.rotationYaw - queen.prevRotationYaw)
                    * partial);
        double time = queen.getSkillTicks() + partial, glow = breath(id, time);
        if (glow > 0) remaining = release(l, queen, id, time, heading, x, y, z, partial, remaining);
        if (glow > 0 && id != 4 && id != 6 && id != 9 && id != 14) {
            int first = id == 3 ? 2 : id == 5 || id == 13 ? 1 : 0;
            int last = id == 1 || id == 5 ? 1 : 2;
            double fall = id == 3 ? smooth(time - HiveClock.contact(3, 0), 0, 2.5) : 0;
            double front = 3.58 + (HiveClock.PULSE_RADIUS - 4) * smooth(time - HiveClock.contact(3, 0), 0, 5);
            for (int row = first; row <= last; row++) {
                for (int i = 0; i < 6; i++) {
                    boolean pair = i == 1 || i == 5;
                    if ((id == 1 || id == 8 || id == 11 || id == 13) && !pair || id == 12 && i % 3 == 0) continue;
                    double heat = glow * HiveMotion.lamp(queen, partial, row, i, lightPort);
                    if (heat < .02) continue;
                    double a = heading - i * Math.PI / 3;
                    double dx = Math.sin(a), dz = Math.cos(a);
                    double px = x + lightPort.x, h = y + lightPort.y, pz = z + lightPort.z;
                    int color = id == 8 || id == 11 ? MINT : id == HiveClock.CHORUS ? PEARL : NECTAR;
                    boolean highlight = id == 8 || id == 12 ? heat > .55 : row == last && (pair || i == 0);
                    if (highlight) {
                        remaining = focus(
                            l,
                            remaining,
                            color,
                            .94 * heat,
                            px + (x + dx * front - px) * fall,
                            h + (y + .64 - h) * fall,
                            pz + (z + dz * front - pz) * fall,
                            .76 + .53 * heat,
                            fall > 0 ? 2.8 : 2.36);
                    } else gland(l, color, .47 * heat, px, h, pz, 1.14 + .73 * heat);
                    if (!low) l.beam(
                        TechniqueLight.ARC,
                        PEARL,
                        .34 * heat,
                        px,
                        h,
                        pz,
                        px + dx * heat,
                        h - 1.48 * heat,
                        pz + dz * heat,
                        .37,
                        .09);
                }
            }
        }
        if (voices == 0) return remaining;
        // Six highlights climb the honeycomb independently of the mother's next cast.
        double t = queen.ticksExisted + partial;
        double strength = (.65 + .35 * Math.min(1, voices / 12.)) * (.85 + .15 * Math.cos(t * .36));
        for (int i = 0; i < 6; i++) {
            double a = heading + i * Math.PI / 3 + t * .004, dx = Math.sin(a), dz = Math.cos(a);
            double u = (t / 49 + i / 6.) % 1, pulse = Math.sin(Math.PI * u) * strength;
            double r = 9.14 * Math.sin(.4 + 2.28 * u);
            double h = y + 8.12 - 9.13 * Math.cos(.4 + 2.28 * u);
            if ((i & 1) == 0) {
                remaining = focus(
                    l,
                    remaining,
                    NECTAR,
                    .97 * pulse,
                    x + dx * r,
                    h,
                    z + dz * r,
                    .89 + .59 * pulse,
                    2.64);
            } else {
                gland(l, PEARL, .43 * pulse, x + dx * r, h, z + dz * r, .86 + .75 * pulse);
                if (i != 3) remaining = focus(
                    l,
                    remaining,
                    MINT,
                    .54 * strength + .24 * pulse,
                    x + dx * 4.73,
                    y + 1.1,
                    z + dz * 4.73,
                    .83,
                    2.61);
            }
            if (low) continue;
            double v = Math.max(0, u - .17);
            double back = 9.14 * Math.sin(.4 + 2.28 * v);
            l.beam(
                TechniqueLight.SPARK,
                PEARL,
                .62 * pulse,
                x + dx * r,
                h,
                z + dz * r,
                x + dx * back,
                y + 8.12 - 9.13 * Math.cos(.4 + 2.28 * v),
                z + dz * back,
                .6,
                .2);
        }
        return remaining;
    }

    static boolean accepts(int id) {
        return id == 6 || id == 9 || id == 11 || id == 13;
    }

    HiveScene(CombatEffects.Signal signal) {
        super(signal);
        receive(signal);
    }

    void reload() {
        Arrays.fill(floor, 0, sampled, null);
        sampled = 0;
    }

    void receive(CombatEffects.Signal signal) {
        int i = signal.sequence & 31;
        int beat = signal.direction, hit = HiveClock.contact(skill, beat);
        if (hit < 0 || !accepts(skill)) return;
        if (signal.stage == 2) {
            withdrawn |= 1 << i;
            cancelledAt[i] = tick;
            return;
        }
        if (signal.stage == 1) active |= 1 << i;
        if ((prepared & 1 << i) != 0) return;
        prepared |= 1 << i;
        CombatGeometry g = signal.geometry;
        if (skill == 6) {
            double axis = Math.atan2(g.tx - g.x, g.tz - g.z);
            // Four active tiles at most. The two tracks lie under the tips, never under the lifted wing.
            for (int step = 0; step < 14; step++) {
                double elapsed = step * 18. / 13, a = axis + HiveClock.wing(beat, elapsed);
                double r = step % 2 == 0 ? 8.72 : 10.44;
                point(i, g.x + Math.sin(a) * r, g.z + Math.cos(a) * r, hit + elapsed);
            }
            return;
        }
        double dx = g.tx - g.x, dz = g.tz - g.z, length = Math.max(.001, Math.hypot(dx, dz));
        if (skill == 9) {
            for (int row = 0; row <= 5; row++) {
                for (int side = -1; side <= 1; side += 2) {
                    double offset = side * (g.radius - .45) / length;
                    point(i, g.x + row * dx / 5. + dz * offset, g.z + row * dz / 5. - dx * offset, hit + row * .6);
                }
            }
        } else if (skill == 11) {
            for (int step = 1; step <= 5; step++) {
                double t = HiveClock.smooth(step / 5.), foot = (step % 2 == 0 ? -.57 : .57) / length;
                for (int side = -1; side <= 1; side += 2) {
                    for (int toe = -1; toe <= 1; toe += 2) {
                        double spread = foot + side * .52 / length, u = t + toe * .51 / length;
                        point(i, g.tx - dx * u + dz * spread, g.tz - dz * u - dx * spread, hit + step * 8);
                    }
                }
            }
        } else {
            for (int step = 0; step <= 6; step++) point(i, g.x + dx * step / 6., g.z + dz * step / 6., hit + step * 4);
        }
    }

    private void point(int slot, double x, double z, double time) {
        if (count == floor.length) return;
        double bx = Math.floor(x), bz = Math.floor(z);
        for (int n = count - 1; n >= 0 && index[n] == slot; n--) if (px[n] == bx && pz[n] == bz) return;
        index[count] = slot;
        start[count] = time;
        px[count] = bx;
        pz[count++] = bz;
    }

    @Override
    void orient(Entity owner) {
        x = owner.posX;
        y = geometry.y;
        z = owner.posZ;
        axis(0, 1);
    }

    @Override
    int probe(WorldClient world, int budget) {
        int used = 0;
        while (sampled < count && used < budget) {
            int i = sampled++;
            if ((withdrawn & 1 << index[i]) != 0 || tick > start[i] + 9) continue;
            floor[i] = sample(world, px[i] + .5 - x, pz[i] + .5 - z);
            used++;
        }
        return used;
    }

    @Override
    void draw(RuinBatch b, double time) {
        for (int i = 0; i < sampled && !b.full(); i++) {
            BlockMotionSample tile = floor[i];
            if (tile == null || (active & 1 << index[i]) == 0 || b.detail == 2 && (i & 1) != 0) continue;
            double age = time - start[i], span = skill == 6 ? 5.4 : 8;
            if (age <= 0 || age >= span || (withdrawn & 1 << index[i]) != 0 && start[i] >= cancelledAt[index[i]])
                continue;
            double u = MiaoBlockMotion.pulse(age / span);
            double lift = skill == 6 ? .68 : skill == 11 ? .34 : skill == 13 ? .22 : .13;
            double a = tile.centerX - x, f = tile.centerZ - z;
            if (!tile.motion.sample(lift * u, 26 * lift * u, a, f)) continue;
            AxisAlignedBB cell = tile.box(0);
            double cx = tile.centerX, cy = (cell.minY + cell.maxY) * .5, cz = tile.centerZ;
            tile.motion.transform(cx, cy, cz, coords, 0);
            tile.motion.transform(cx + 1, cy, cz, coords, 3);
            tile.motion.transform(cx, cy + 1, cz, coords, 6);
            tile.motion.transform(cx, cy, cz + 1, coords, 9);
            double w = cell.maxX - cell.minX, d = cell.maxZ - cell.minZ;
            b.transform.translation(a, tile.top - y + .008, f);
            b.box(RuinBatch.Skin.PAVING, tile, w, .013, d, 1 - .64 * u, 0);
            for (int k = 3; k < coords.length; k += 3) b.transform.setColumn(
                k / 3 - 1,
                basis.set(coords[k] - coords[0], coords[k + 1] - coords[1], coords[k + 2] - coords[2], 0));
            b.transform.setTranslation(a, coords[1] - y, f);
            b.box(RuinBatch.Skin.PAVING, tile, w, cell.maxY - cell.minY, d, 1, .05 * u);
        }
    }
}
