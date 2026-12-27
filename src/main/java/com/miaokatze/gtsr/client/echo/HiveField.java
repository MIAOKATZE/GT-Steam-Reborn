// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock.clamp;
import static com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock.smooth;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveSilk;

/** One bounded mesh per live signal. Ground anchors, moving tips and aerial sacks use the server's geometry. */
final class HiveField {

    private static final int JADE = 0x4dcbb8, HONEY = 0xf7b653, BONE = 0xffefb6, EDGE = 0xff8b46;
    private static final double TAU = 2 * Math.PI;
    private final BossFieldMesh mesh;
    private CombatGeometry g;
    private boolean low;
    private int limit;

    HiveField(BossFieldMesh mesh) {
        this.mesh = mesh;
    }

    static void build(BossFieldMesh m, EntityOldEcho source, CombatEffects.Signal s, double clock, boolean compact) {
        if (s.skill == 10 && s.stage == 1 && source != null && source.hiveVoiceMask() == 0) {
            m.hiveSurface(s.geometry);
            return;
        }
        m.hive.draw(source, s, clock, compact);
    }

    private void draw(EntityOldEcho source, CombatEffects.Signal s, double clock, boolean compact) {
        low = compact || s.skill == 3 && source != null && Minecraft.getMinecraft().gameSettings.particleSetting == 2;
        limit = low ? BossFieldMesh.COMPACT_LIMIT : BossFieldMesh.LIMIT;
        g = s.geometry;
        mesh.hiveSurface(g);
        int id = s.skill, beat = s.direction, duration = HiveClock.span(id, beat, s.stage);
        if (duration <= 0 || g.radius <= 0) return;
        double age = s.stage == 1 ? clock : clock - duration;
        double progress = smooth(clock / duration);
        switch (id) {
            case 1, 7, 8, 11 -> nest(id, age, progress, source);
            case 3 -> {
                if (age < 0) mesh.build(BossFieldMesh.Style.HIVE, g, id, s.stage, clock, duration, low, s.sequence);
                pollen(age);
            }
            case 4, 14 -> {
                mesh.build(BossFieldMesh.Style.HIVE, g, id, s.stage, clock, duration, compact, s.sequence);
                if (age < 0) mortar(id, age);
                else rupture(age);
            }
            case 5, 10, 12 -> chambers(id, beat, age);
            case 6 -> wing(beat, age);
            case 9 -> silk(age, source);
            case 13 -> needle(age, source);
        }
        mesh.solid = mesh.size;
    }

    /** A band at a constant y. Terrain-clipped bands reject entire triangles at broken ledges. */
    private void ribbon(double ax, double az, double bx, double bz, double height, double w, int color, double opacity,
        boolean terrain) {
        if (mesh.size + 6 > limit || opacity <= .002) return;
        double dx = bx - ax, dz = bz - az, d = Math.max(1E-6, Math.hypot(dx, dz));
        double rx = dz * w / d, rz = -dx * w / d;
        double a = g.y, b = a;
        if (terrain) {
            a = mesh.floor(ax, az);
            b = mesh.floor(bx, bz);
            if (Math.abs(a - g.y) > 1 || Math.abs(b - g.y) > 1 || Math.abs(a - b) > .75) return;
        }
        mesh.air(ax - rx, a + height, az - rz, color, .44 * opacity);
        mesh.air(ax + rx, a + height, az + rz, color, opacity);
        mesh.air(bx + rx, b + height, bz + rz, color, opacity);
        mesh.air(bx + rx, b + height, bz + rz, color, opacity);
        mesh.air(bx - rx, b + height, bz - rz, color, .44 * opacity);
        mesh.air(ax - rx, a + height, az - rz, color, .44 * opacity);
    }

    private void ring(double x, double z, double radius, double height, double w, int color, double opacity, int count,
        boolean terrain) {
        for (int i = 0; i < count; i++) {
            double a = TAU * i / count, b = TAU * (i + 1) / count;
            ribbon(
                x + Math.sin(a) * radius,
                z + Math.cos(a) * radius,
                x + Math.sin(b) * radius,
                z + Math.cos(b) * radius,
                height,
                w,
                color,
                opacity,
                terrain);
        }
    }

    /** A folded membrane, shaded to a narrow illuminated seam between petals. */
    private void sac(double x, double y, double z, double r, double cap, double stem, double spin, int tint, double q) {
        if (q <= .002) return;
        double alpha = q * mesh.airVisibility(x, y, z, Math.max(.6, r));
        int segments = low ? 6 : 12;
        for (int i = 0; i < segments && mesh.size + 12 <= limit; i++) {
            double a = spin + TAU * i / segments, b = spin + TAU * (i + .94) / segments;
            double ax = x + Math.sin(a) * r, az = z + Math.cos(a) * r;
            double bx = x + Math.sin(b) * r, bz = z + Math.cos(b) * r;
            int plate = i % 2 == 0 ? 0x165f55 : 0x233f3b;
            mesh.air(ax, y, az, plate, .97 * alpha);
            mesh.air(bx, y, bz, tint, .71 * alpha);
            mesh.air(x, y + cap, z, 0xb7f0bf, .86 * alpha);
            mesh.air(ax, y, az, plate, .9 * alpha);
            mesh.air(bx, y, bz, 0x236554, .88 * alpha);
            mesh.air(x, y - stem, z, 0x713d2a, .84 * alpha);
            mesh.air(ax, y, az, BONE, .92 * alpha);
            mesh.air(ax + .13 * (bx - ax), y, az + .13 * (bz - az), HONEY, .72 * alpha);
            mesh.air(x, y + cap, z, BONE, .62 * alpha);
            mesh.air(ax, y, az, HONEY, .91 * alpha);
            mesh.air(ax + .15 * (bx - ax), y, az + .15 * (bz - az), tint, .68 * alpha);
            mesh.air(x, y - stem, z, BONE, .63 * alpha);
        }
    }

    private boolean pressed(EntityOldEcho source) {
        if (source == null) return false;
        for (Object player : source.worldObj.playerEntities) {
            if (player instanceof EntityPlayer p && p.isEntityAlive()
                && !p.capabilities.isCreativeMode
                && Math.abs(p.posY - g.y) < .9
                && g.contains(p.posX, p.posY, p.posZ)) return true;
        }
        return false;
    }

    private void nest(int id, double age, double charge, EntityOldEcho source) {
        double remain = age < 0 ? 1 : 1 - clamp(age / 10);
        if (id == 11) {
            double u = smooth(age / HiveClock.MARCH);
            double x = g.tx + (g.x - g.tx) * u, z = g.tz + (g.z - g.tz) * u;
            ribbon(x, z, g.x, g.z, .09, .065, JADE, .61, true);
            ring(g.x, g.z, 1, .13, .074, HONEY, .63, low ? 8 : 16, true);
            ring(x, z, .81, .09, .089, BONE, .68, low ? 8 : 16, true);
            return;
        }
        if (id == 8 && age < 0 && pressed(source)) {
            ring(g.x, g.z, 1.26, .088, .077, 0x315e56, .79, low ? 8 : 20, true);
            sac(g.x, g.y + .09, g.z, 1.04, .082, .087, age * .014, 0x47796f, .29);
            return;
        }
        int tint = id == 8 ? 0x67dbdf : id == 7 ? HONEY : JADE;
        ring(g.x, g.z, g.radius - .08, .092, .079, tint, remain * (.48 + .43 * charge), low ? 8 : 20, true);
        if (id == 8) {
            double tide = age < 0 ? .12 + .88 * charge : remain;
            double height = .3 + tide * .48 + .055 * Math.sin(age * .29);
            sac(g.x, g.y + height, g.z, .66 + tide * .31, .16 + .71 * tide, height, age * .014, 0x6de2d8, .76 * remain);
            ring(g.x, g.z, .63 + .15 * Math.sin(age * .22), .17, .05, BONE, .88 * remain, low ? 8 : 20, true);
        } else if (id == 7 && age >= -23 && age < 0) {
            double t = (age + 23) / 23, x = g.tx + (g.x - g.tx) * t, z = g.tz + (g.z - g.tz) * t;
            double y = g.y + .22 + (1 - t) * 4.25 + 12 * t * (1 - t);
            sac(x, y, z, .34, .32, .27, age * .16, tint, 1);
        } else if (age >= 0) {
            ring(g.x, g.z, 1.27 - .67 * remain, .13, .05, BONE, remain * .76, low ? 8 : 20, true);
        }
    }

    private void mortar(int id, double age) {
        boolean heavy = id == 14;
        double u = HiveClock.travel(id, age);
        double x = g.tx + u * (g.x - g.tx), z = g.tz + u * (g.z - g.tz);
        double y = g.y + HiveClock.altitude(id, age), start = smooth((age + (heavy ? 38 : 36)) / 5);
        double r = (heavy ? 1.03 : .83) * start;
        sac(x, y, z, r, 1.17 * r, heavy ? 2 * r : 1.07 * r, age * .089, HONEY, start);
        if (!heavy) return;
        ring(x, z, .65 * r, y - g.y - .48, .077, BONE, .83, low ? 8 : 16, false);
        for (int side = -1; side <= 1; side += 2) {
            double px = g.x + side * .26, pz = g.z + side * .18;
            ribbon(px, pz - .39, px, pz + .39, .13, .18, 0x10594d, .97, true);
            ribbon(px, pz - .21, px, pz + .26, .14, .08, JADE, .98, true);
        }
    }

    /** The lowest six shutters vent downward, then the jet rolls out across the floor, within the locked rim. */
    private void pollen(double age) {
        double load = smooth((age + 28) / 26), heat = load * smooth((10 - age) / 5);
        if (heat <= 0) return;
        double axis = Math.atan2(g.tx - g.x, g.tz - g.z);
        double draw = smooth((age + 20) / 15) * smooth(-age / 5);
        double kick = smooth((age + 4) / 4) * smooth((8 - age) / 8);
        double port = 2.64 + 1.24 * load + .67 * draw - .32 * kick, top = 5.25 + .74 * draw - .83 * kick;
        double spread = smooth((age + 4) / 5), tip = 2.51 + 1.46 * spread;
        for (int i = 0; i < 6; i++) {
            double a = axis + TAU * i / 6;
            double w = .13 + .18 * spread, h = .43 + .33 * Math.cos(2 * i + age * .52);
            double distance = mesh.airVisibility(g.x + port * Math.sin(a), g.y + 2, g.z + port * Math.cos(a), 3);
            double jet = heat * (.44 + .56 * distance);
            // The fall starts at the amber slit. Split the thin stream into a widening, feathered fan.
            for (int side = -1; side <= 1; side += 2) {
                mist(a, port, top, BONE, .87 * jet);
                mist(a + .093 * side, port, top, HONEY, .41 * jet);
                mist(a + w * side, tip, h, EDGE, .04 * jet);
                mist(a, port, top, BONE, .87 * jet);
                mist(a + w * side, tip, h, EDGE, .04 * jet);
                mist(a + .46 * w * side, tip, h + .32, HONEY, (.37 + .44 * spread) * jet);
            }
        }
        if (age < 0) return;
        billow(axis, age, heat, low ? 3 : 7);
        if (!low && age > 2) billow(axis + .16, age - 2, .68 * heat, 4);
    }

    private void billow(double axis, double age, double heat, int slices) {
        double u = clamp(age / 6), front = g.radius * (1 - .57 * (1 - u) * (1 - u));
        double step = TAU / (6 * slices);
        for (int i = 0; i < 6 * slices; i++) {
            double a = axis + step * (i - slices * .5), b = a + step;
            double scallop = .5 + .5 * Math.cos(TAU * (i + .5) / slices);
            double h = (1.39 - .52 * scallop + .23 * Math.sin(i * 4.8 + age * .72)) * (1 - .36 * u);
            double r = front - .37 * scallop, tail = r - 1.91 + .52 * scallop;
            // A luminous, low leading edge with the rolling amber sheet visible behind it from above.
            mist(a, r, .08, EDGE, .08 * heat);
            mist(b, r, .08, EDGE, .08 * heat);
            mist(a, r - .16, h, BONE, .83 * heat);
            mist(a, r - .16, h, BONE, .83 * heat);
            mist(b, r, .08, EDGE, .08 * heat);
            mist(b, r - .16, h * .82, HONEY, .91 * heat);
            mist(a, r - .16, h, BONE, .64 * heat);
            mist(b, r - .16, h * .82, HONEY, .82 * heat);
            mist(a, tail, .16, EDGE, .07 * heat);
            mist(b, r - .16, h * .82, HONEY, .82 * heat);
            mist(b, tail, .14, EDGE, .04 * heat);
            mist(a, tail, .16, EDGE, .07 * heat);
            double v = .5 + .5 * Math.sin(i * 5.47 + age * .26);
            double mid = a + step * (.4 + .28 * v), y = .38 + 1.32 * v;
            double seed = r - .2 - 1.24 * (1 - v);
            mist(mid - .019, seed, y, BONE, .98 * heat);
            mist(mid + .019, seed, y, HONEY, .97 * heat);
            mist(mid, seed - .74, y - .22, EDGE, .04 * heat);
            mist(mid - .019, seed, y, BONE, .98 * heat);
            mist(mid + .019, seed, y, HONEY, .97 * heat);
            mist(mid, seed + .13, y + .1, BONE, .77 * heat);
        }
    }

    private void mist(double a, double r, double height, int color, double opacity) {
        double x = g.x + r * Math.sin(a), y = g.y + height, z = g.z + r * Math.cos(a);
        double visibility = mesh.airVisibility(x, y, z, .75);
        // Keep a soft trace below the player's knees. Never lay a sheet across the eye.
        double near = .29 * smooth((1.3 - height) / .76);
        mesh.air(x, y, z, color, opacity * (near + (1 - near) * visibility));
    }

    private void rupture(double age) {
        double fade = 1 - clamp(age / 10), reach = Math.sqrt(1 - fade);
        int count = low ? 12 : 28;
        ring(g.x, g.z, g.radius * reach, .28, .21, 0xffc371, fade, count, true);
        for (int i = 0; i < count && mesh.size + 3 <= limit; i++) {
            double a = TAU * i / count, r = g.radius * reach;
            double x = g.x + Math.sin(a) * r, z = g.z + Math.cos(a) * r;
            double h = (.6 + i % 4 * .37) * 1.31 * fade;
            double alpha = Math.min(.83, fade * 1.34) * mesh.airVisibility(x, g.y + .63, z, h);
            mesh.air(x, g.y + .11, z, EDGE, .77 * alpha);
            mesh.air(x + Math.cos(a) * .37, g.y + .1, z - Math.sin(a) * .37, JADE, .53 * alpha);
            mesh.air(x + Math.sin(a) * h, g.y + h, z + Math.cos(a) * h, BONE, .17 * alpha);
        }
    }

    private void chambers(int id, int beat, double age) {
        boolean song = id == 10, swarm = id == 12;
        double time = Math.max(0, age);
        double q = age < 0 ? smooth((age + 40) / 32)
            : swarm ? 1 - clamp(age / 10) : song ? smooth((222 - age) / 62) : smooth((160 - age) / 14);
        double spin = beat * .61 + age * .018, radius = 4.6 + .46 * q;
        int count = low ? 12 : 24;
        for (int i = 0; i < count; i++) {
            double a = spin + TAU * i / count, b = a + .83 * TAU / count;
            double h = (swarm ? 4.6 + 1.67 * (beat % 3) : 10.4 + (song ? 1.4 : 0)) + .63 * Math.sin(3 * a + time * .14)
                + q * .62;
            ribbon(
                g.x + Math.sin(a) * radius,
                g.z + Math.cos(a) * radius,
                g.x + Math.sin(b) * radius,
                g.z + Math.cos(b) * radius,
                h,
                .12,
                song ? JADE : HONEY,
                .67 * q,
                false);
            if (!low) {
                double x = g.x + Math.sin(a) * radius, z = g.z + Math.cos(a) * radius;
                mesh.air(x, g.y + h - .13, z, BONE, q * .67);
                mesh.air(x + Math.cos(a) * .14, g.y + h + .16, z - Math.sin(a) * .14, HONEY, q * .91);
                mesh.air(x - Math.sin(a) * .47, g.y + h + 1.74 * q, z - Math.cos(a) * .47, JADE, .09 * q);
            }
        }
        if (age >= 0 && !swarm)
            ring(g.x, g.z, 4.64 + smooth(age / 26) * 5, .18, .13, JADE, 1 - clamp(age / 27), count, true);
    }

    private void wing(int beat, double age) {
        double head = Math.atan2(g.tx - g.x, g.tz - g.z), half = Math.toRadians(16);
        double a = head + HiveClock.wing(beat, age), end = head + HiveClock.wing(beat, 18);
        int slices = low ? 9 : 18;
        double lo = Math.min(a, end) - half, hi = Math.max(a, end) + half;
        for (int i = 0; i < slices; i++) {
            double start = lo + (hi - lo) * i / slices, stop = lo + (hi - lo) * (i + 1) / slices;
            arc(start, stop, 10.88, .079, JADE, .66);
            arc(start, stop, 3.08, .069, JADE, .59);
        }
        for (int i = 0; i < slices; i++) {
            double start = a + half * (2. * i / slices - 1), stop = start + half * 2 / slices;
            arc(start, stop, 10.73, .19, BONE, .96);
            if (!low) arc(start, stop, 9.87, .13, EDGE, .54);
        }
        for (int i = 0; i <= 8; i++) {
            double b = a + half * (i / 4. - 1);
            boolean seam = i % 8 == 0;
            ribbon(
                g.x + 3.1 * Math.sin(b),
                g.z + 3.1 * Math.cos(b),
                g.x + 10.6 * Math.sin(b),
                g.z + 10.6 * Math.cos(b),
                .173,
                seam ? .109 : .19,
                seam ? BONE : HONEY,
                seam ? .86 : .26,
                true);
        }
    }

    private void arc(double a, double b, double radius, double w, int color, double opacity) {
        ribbon(
            g.x + Math.sin(a) * radius,
            g.z + Math.cos(a) * radius,
            g.x + Math.sin(b) * radius,
            g.z + Math.cos(b) * radius,
            .15,
            w,
            color,
            opacity,
            true);
    }

    private void silk(double age, EntityOldEcho source) {
        double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.01, Math.hypot(dx, dz));
        double sx = dz / len, sz = -dx / len;
        double taut = smooth((age + 32) / 32) * smooth((92 - age) / 9);
        int n = low ? 5 : 10;
        for (int side = -1; side <= 1; side += 2) {
            double weave = (g.radius - .11) * side;
            for (int i = 0; i < n; i++) {
                double t = (double) i / n, x = g.x + t * dx, z = g.z + t * dz;
                double x1 = x + dx / n, z1 = z + dz / n;
                double loose = .14 + .13 * Math.cos(i * 1.71 + age * .38);
                ribbon(x + sx * weave, z + sz * weave, x1 + sx * weave, z1 + sz * weave, .1, .088, JADE, .87, true);
                double u = weave - side * loose;
                ribbon(x + sx * u, z + sz * u, x1, z1, .2 + .072 * taut, .042 + .025 * taut, BONE, .64 * taut, true);
                ribbon(x1 + sx * u, z1 + sz * u, x, z, .12, .049, JADE, .83 * taut, true);
                if (!low) ribbon(
                    x + sx * u * .63,
                    z + sz * u * .63,
                    x1 + sx * u * .58,
                    z1 + sz * u * .58,
                    .21,
                    .043,
                    0xd7ffdd,
                    .64 * taut,
                    true);
            }
        }
        if (age < 0 || source == null) return;
        for (Object raw : source.worldObj.playerEntities) {
            if (!(raw instanceof EntityPlayer p) || !p.isEntityAlive()
                || !g.contains(p.posX, p.posY, p.posZ)
                || !HiveSilk.caught(p)) continue;
            double u = Math.floor(10 * ((p.posX - g.x) * dx + (p.posZ - g.z) * dz) / (len * len)) / 10;
            double h = p.posY - g.y + .24 + .035 * Math.sin(.3 * age);
            for (int i = -1; i <= 1; i += 2) {
                double edge = (g.radius - .22) * i;
                ribbon(
                    g.x + dx * u + sx * edge,
                    g.z + dz * u + sz * edge,
                    p.posX,
                    p.posZ,
                    h,
                    .081,
                    BONE,
                    .93 * taut,
                    false);
            }
            ring(p.posX, p.posZ, .36, h + .063, .072, JADE, .88 * taut, 8, false);
        }
    }

    private void needle(double age, EntityOldEcho source) {
        double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.001, Math.hypot(dx, dz));
        double ux = dx / len, uz = dz / len;
        if (age < 0) {
            int n = low ? 6 : 12;
            for (int i = 0; i < n; i++) {
                double t = (i + .5) / n, x = g.x + t * dx, z = g.z + t * dz;
                double weight = .4 + .57 * smooth((age + 40) / 39);
                for (int side = -1; side <= 1; side += 2) {
                    double rx = .82 * side * uz, rz = -.82 * side * ux;
                    ribbon(
                        x + rx - ux * .56,
                        z + rz - uz * .56,
                        x + rx + ux * .56,
                        z + rz + uz * .56,
                        .141,
                        .075,
                        EDGE,
                        weight,
                        true);
                }
            }
            if (age < -8) return;
        }
        double wind = smooth((age + 8) / 4);
        double x = HiveClock.needle(g.x, g.tx, source == null ? 0 : source.posX, age);
        double z = HiveClock.needle(g.z, g.tz, source == null ? 0 : source.posZ, age);
        double y = g.y + HiveClock.altitude(13, age);
        double q = wind * mesh.airVisibility(x, y, z, .85);
        if (age >= 0) ring(x, z, .81, .11, .059, BONE, .86, 10, true);
        for (int i = 0; i < 8; i++) {
            double a = TAU * i / 8 + age * .15, b = a + TAU / 8;
            double rx = .29 * Math.cos(a), ry = .29 * Math.sin(a), sx = .29 * Math.cos(b), sy = .29 * Math.sin(b);
            mesh.air(x + uz * rx, y + ry, z - ux * rx, EDGE, .93 * q);
            mesh.air(x + uz * sx, y + sy, z - ux * sx, 0x5b3924, .99 * q);
            mesh.air(x + ux, y, z + uz, BONE, .98 * q);
            mesh.air(x + uz * rx, y + ry, z - ux * rx, JADE, .83 * q);
            mesh.air(x + uz * sx, y + sy, z - ux * sx, BONE, .91 * q);
            mesh.air(x - ux * 2.15, y, z - uz * 2.15, HONEY, .12 * q);
        }
    }
}
