// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.workeffects;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

import net.minecraft.client.Minecraft;
import net.minecraft.world.World;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

public final class ReviewedExhaust {

    private static final double[] FORWARD = { 0, 0, 1 }, STILL = { 0, 0, 0 };
    private static final Map<String, Program> PROGRAMS = load();
    private static final Map<IMetaTileEntity, Clock> CLOCKS = new WeakHashMap<>();

    private static Map<String, Program> load() {
        try (InputStreamReader reader = new InputStreamReader(
            ReviewedExhaust.class.getResourceAsStream("/assets/gtsr/machinevisual/reviewed/exhaust.json"),
            StandardCharsets.UTF_8)) {
            return new Gson().fromJson(reader, new TypeToken<Map<String, Program>>() {}.getType());
        } catch (java.io.IOException error) {
            throw new IllegalStateException("Unable to read exhaust programs", error);
        }
    }

    private static final class Program {

        Group[] groups;
        Object thermal;
    }

    private static final class Group {

        int every, count, pulsePercent = 100;
        boolean each;
        double scale, birthSize, scaleVariation;
        String color;
        int[] phase;
        Plume plume;
        Spray spray;
        Outlet[] outlets;
    }

    private static final class Outlet {

        double[] position, direction = FORWARD, above;
        double jitter = .8, height;
        boolean precise, checkAir = true;
        int[] phase;
    }

    private static class Pulse {

        int[] intervalTicks;
        int minCount = 1;
        double staggerMs;
    }

    private static final class Plume extends Pulse {

        double[] speed, rise, wind = STILL, lifetimeMs, secondarySpeed;
        double spread;
    }

    private static final class Spray extends Pulse {

        double speed, lift, gravity, spread, scaleVariation;
    }

    private static final class Valve {

        long due, stroke = -1;
        int credit = 50;
    }

    private static final class Clock {

        boolean active;
        long start, lastTick = Long.MIN_VALUE;
        final Valve[] valves;

        Clock(int count) {
            valves = new Valve[count];
            for (int i = 0; i < count; i++) valves[i] = new Valve();
        }
    }

    private ReviewedExhaust() {}

    /** Receives an authoritative sampled machine state or the existing per-controller active flag. */
    public static void tick(IMetaTileEntity owner, ExtendedFacing facing, long tick, long motionMs, boolean working,
        double heat) {
        IGregTechTileEntity tile = owner.getBaseMetaTileEntity();
        ControllerRevision pair = ControllerRevision.byMeta(tile.getMetaTileID());
        Program program = pair == null ? null : PROGRAMS.get(pair.designId());
        if (program == null || !ControllerRevision.isNew(owner.getMetaName())) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.renderViewEntity == null || mc.theWorld != tile.getWorld()
            || mc.isGamePaused()
            || mc.gameSettings.particleSetting == 2
            || mc.renderViewEntity.getDistanceSq(tile.getXCoord() + .5, tile.getYCoord() + .5, tile.getZCoord() + .5)
                > 4096)
            return;
        Clock clock = CLOCKS.computeIfAbsent(owner, key -> new Clock(program.groups.length));
        if (clock.lastTick == tick) return;
        World world = tile.getWorld();
        Random random = world.rand;
        if (working && (!clock.active || tick - clock.lastTick > 2)) {
            clock.start = tick;
            for (Valve valve : clock.valves) {
                valve.due = Long.MIN_VALUE;
                valve.stroke = -1;
            }
        }
        clock.lastTick = tick;
        clock.active = working;
        if (!working && !(program.thermal != null && heat > 0)) return;
        long phase = motionMs < 0 ? (tick - clock.start) * 50 : motionMs;
        List<Puff> puffs = new ArrayList<>(CloudParticleQueue.MAX_PER_OWNER);
        for (int i = 0; i < program.groups.length && puffs.size() < CloudParticleQueue.MAX_PER_OWNER; i++) {
            Group g = program.groups[i];
            if (tick % g.every != 0 || !inPhase(g.phase, phase, true)) continue;
            boolean thermal = program.thermal != null;
            Pulse pulse = g.plume != null ? g.plume : g.spray != null && g.spray.intervalTicks != null ? g.spray : null;
            int count = g.count;
            Valve valve = clock.valves[i];
            if (thermal) {
                double n = Math.max(0, Math.min(CloudParticleQueue.MAX_PER_OWNER, heat / .5));
                count = (int) n + (random.nextDouble() < n % 1 ? 1 : 0);
            } else if (pulse != null) {
                if (g.phase != null && g.plume != null) {
                    long stroke = phase / g.phase[0];
                    if (stroke == valve.stroke) continue;
                    valve.stroke = stroke;
                } else {
                    if (valve.due == Long.MIN_VALUE)
                        valve.due = tick + (pulse.intervalTicks == null ? 0 : random.nextInt(pulse.intervalTicks[1]));
                    if (tick < valve.due) continue;
                    valve.due = tick + (pulse.intervalTicks == null ? g.every
                        : between(random, pulse.intervalTicks[0], pulse.intervalTicks[1]));
                }
                count = between(random, pulse.minCount, g.count);
            }
            if (count == 0) continue;
            if (!thermal && g.pulsePercent < 100) {
                valve.credit += g.pulsePercent;
                if (valve.credit < 100) continue;
                valve.credit -= 100;
            }
            List<Outlet> available = new ArrayList<>();
            for (Outlet outlet : g.outlets) if (inPhase(outlet.phase, phase, false)) available.add(outlet);
            if (available.isEmpty()) continue;
            boolean paired = pulse != null && !thermal;
            int lead = paired ? random.nextInt(available.size()) : 0;
            for (int n = 0; n < count && puffs.size() < CloudParticleQueue.MAX_PER_OWNER; n++) {
                int slot = paired && !g.each ? lead
                    : !thermal && g.each && n < available.size() ? (lead + n) % available.size()
                        : random.nextInt(available.size());
                Outlet outlet = available.get(slot);
                double[] point = position(tile, facing, outlet.position);
                if (outlet.checkAir && !outlet.precise
                    && (!air(world, point)
                        || outlet.above != null && !air(world, position(tile, facing, outlet.above))))
                    continue;
                point[0] += (random.nextDouble() - .5) * outlet.jitter;
                point[2] += (random.nextDouble() - .5) * outlet.jitter;
                point[1] += outlet.height;
                if (outlet.precise && !air(world, point)) continue;
                double stagger = pulse == null || n == 0 ? 0
                    : Math.min(pulse.staggerMs, g.phase == null ? pulse.staggerMs : g.phase[2] - phase % g.phase[0]);
                puffs.add(
                    new Puff(
                        g,
                        outlet,
                        facing,
                        point,
                        slot != lead,
                        Math.max(0, Math.round(stagger * random.nextDouble() / 50)),
                        random));
            }
        }
        if (!puffs.isEmpty()) CloudParticleQueue.submitReviewed(owner, facing, puffs);
    }

    private static int between(Random r, int a, int b) {
        return a + r.nextInt(b - a + 1);
    }

    private static boolean inPhase(int[] limits, long time, boolean inclusive) {
        if (limits == null) return true;
        long t = Math.floorMod(time, (long) limits[0]);
        return t >= limits[1] && (inclusive ? t <= limits[2] : t < limits[2]);
    }

    private static boolean air(World w, double[] p) {
        int x = (int) Math.floor(p[0]), y = (int) Math.floor(p[1]), z = (int) Math.floor(p[2]);
        return w.blockExists(x, y, z) && w.isAirBlock(x, y, z);
    }

    private static double[] orient(ExtendedFacing facing, double[] p) {
        return MachineVisualSpace.transform(facing, p[0], p[1], -p[2]);
    }

    private static double[] position(IGregTechTileEntity tile, ExtendedFacing facing, double[] p) {
        double[] v = orient(facing, p);
        v[0] += tile.getXCoord() + .5;
        v[1] += tile.getYCoord() + .5;
        v[2] += tile.getZCoord() + .5;
        return v;
    }

    private static double range(Random r, double[] bounds) {
        return bounds[0] + r.nextDouble() * (bounds[1] - bounds[0]);
    }

    static final class Puff {

        final double[] origin, velocity, wind;
        final double scale, birthSize, gravity;
        final int lifetime, delay, tint;

        Puff(Group g, Outlet outlet, ExtendedFacing facing, double[] point, boolean secondary, long delayTicks,
            Random r) {
            origin = point;
            delay = (int) delayTicks;
            tint = g.color == null ? 0xffffff : Integer.parseInt(g.color.substring(1), 16);
            Plume plume = g.plume;
            Spray spray = g.spray;
            boolean ballistic = spray != null && spray.gravity > 0;
            double size = g.scale > 0 ? g.scale : plume != null || ballistic && spray.intervalTicks != null ? 2.55 : 1;
            birthSize = g.birthSize > 0 ? g.birthSize : plume != null || ballistic ? .24 : .18;
            double varied = ballistic ? spray.scaleVariation : g.scaleVariation;
            double[] direction = orient(facing, outlet.direction);
            double spread = plume != null ? plume.spread : ballistic ? spray.spread : 0;
            double angle = Math.atan2(direction[0], direction[2]) + (2 * r.nextDouble() - 1) * spread;
            if (plume != null) {
                double speed = range(r, plume.speed)
                    * (secondary && plume.secondarySpeed != null ? range(r, plume.secondarySpeed) : 1);
                velocity = new double[] { Math.sin(angle) * speed, range(r, plume.rise), Math.cos(angle) * speed };
                wind = orient(facing, plume.wind);
                gravity = -1;
                lifetime = Math.max(1, (int) Math.round(range(r, plume.lifetimeMs) / 50));
                size *= .8 + .4 * r.nextDouble();
            } else if (ballistic) {
                double speed = spray.speed * (.8 + .4 * r.nextDouble()),
                    lift = spray.lift * (.85 + .3 * r.nextDouble());
                velocity = new double[] { Math.sin(angle) * speed, lift, Math.cos(angle) * speed };
                wind = STILL;
                gravity = spray.gravity;
                lifetime = Math.max(1, (int) Math.ceil(40 * lift / gravity));
            } else {
                velocity = wind = STILL;
                gravity = 0;
                lifetime = 14 + r.nextInt(11);
            }
            scale = size * (1 + (2 * r.nextDouble() - 1) * Math.min(1, varied));
        }
    }
}
