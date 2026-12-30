// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock.clamp;
import static com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock.smooth;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;

import org.joml.Matrix4d;
import org.joml.Vector3d;

import com.miaokatze.gtsr.client.encounter.HiveMotion;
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
    private final HiveMotion ventPose = new HiveMotion();
    private final Vector3d slit = new Vector3d();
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
        if (duration <= 0 || clock >= duration || g.radius <= 0) return;
        double age = s.stage == 1 ? clock : clock - duration;
        double progress = smooth(clock / duration);
        switch (id) {
            case 1, 7, 8, 11 -> nest(id, age, progress, source, s.sequence & 31);
            case 3 -> {
                if (age < 0) mesh.build(BossFieldMesh.Style.HIVE, g, id, s.stage, clock, duration, low, s.sequence);
                pollen(age, source);
            }
            case 4, 14 -> {
                if (age < 0) {
                    mesh.build(BossFieldMesh.Style.HIVE, g, id, s.stage, clock, duration, compact, s.sequence);
                    mortar(id, beat, age, source);
                } else rupture(age, duration);
            }
            case 5, 10, 12 -> chambers(id, beat, age, source);
            case 6 -> wing(beat, age);
            case 9 -> silk(age, source);
            case 13 -> needle(age, s.sequence & 31, source);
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

    /** Crossed, tapering strands stay visible from the side and from the floor. */
    private void streak(double x, double y, double z, double dx, double dy, double dz, double w, int rgb, double q) {
        if (mesh.size + 6 > limit || q <= .002) return;
        double length = Math.hypot(dx, dz);
        double rx = length < .001 ? w : w * dz / length, rz = length < .001 ? 0 : -w * dx / length;
        mesh.air(x + rx, y, z + rz, BONE, q);
        mesh.air(x - rx, y, z - rz, rgb, .84 * q);
        mesh.air(x + dx, y + dy, z + dz, rgb, .04 * q);
        double r = length < .001 ? w : 0;
        mesh.air(x, y + w, z - r, BONE, q);
        mesh.air(x, y - w, z + r, rgb, .78 * q);
        mesh.air(x + dx, y + dy, z + dz, rgb, .06 * q);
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

    private void nest(int id, double age, double charge, EntityOldEcho source, int slot) {
        double remain = age < 0 ? 1 : 1 - clamp(age / 10);
        if (id == 11) {
            double u = smooth(age / HiveClock.MARCH);
            double x = g.tx + (g.x - g.tx) * u, z = g.tz + (g.z - g.tz) * u;
            ribbon(x, z, g.x, g.z, .09, .065, JADE, .61, true);
            ring(g.x, g.z, 1, .13, .074, HONEY, .63, low ? 8 : 16, true);
            ring(x, z, .81, .09, .089, BONE, .68, low ? 8 : 16, true);
            if (age >= 0) {
                double foot = age % 8 / 8;
                double step = smooth((age - age % 8) / HiveClock.MARCH);
                double px = g.tx + (g.x - g.tx) * step, pz = g.tz + (g.z - g.tz) * step;
                spray(px, g.y + .12, pz, .68 + .63 * foot, .38 * (1 - foot), .79 * (1 - foot), 0xba8565);
                if (age > 32) ring(g.x, g.z, 1.2 + .8 * (age - 32) / 8, .16, .14, BONE, .73, 16, true);
            }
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
            if (age >= 0) {
                spray(g.x, g.y + .22, g.z, .87 + .82 * (1 - remain), 6.2 * remain * (1 - remain), remain, 0x69eaf7);
            } else {
                double wave = .5 + .5 * Math.sin(age * .26);
                ring(g.x, g.z, .79 + .26 * wave, height, .061, 0xbefaff, tide, low ? 8 : 20, false);
                sac(g.x, g.y + height, g.z, .47 * tide, .49, .18, age * .076, BONE, .82 * tide);
            }
        } else if (id == 7 && age >= -23 && age < 0) {
            double t = (age + 23) / 23, x = g.tx + (g.x - g.tx) * t, z = g.tz + (g.z - g.tz) * t;
            double y = g.y + .22 + (1 - t) * 4.25 + 12 * t * (1 - t);
            sac(x, y, z, .39, .34, .27, age * .16, tint, 1);
            streak(
                x,
                y,
                z,
                (g.tx - g.x) * .1,
                (24 * t - 7.75) * .1,
                (g.tz - g.z) * .1,
                .18,
                HONEY,
                .84 * mesh.airVisibility(x, y, z, .81));
        } else if (id == 1) {
            double flare = smooth((age + 17) / 16) * remain;
            double gate = g.y + (slot % 2 == 0 ? 11.65 : 8.35);
            ring(g.tx, g.tz, .57 + .81 * flare, gate - g.y, .104, BONE, .92 * flare, 12, false);
            spray(g.tx, gate, g.tz, 1.41 - .93 * flare, .67, flare, HONEY);
        } else if (age >= 0) {
            ring(g.x, g.z, 1.27 - .67 * remain, .13, .05, BONE, remain * .76, low ? 8 : 20, true);
            spray(g.x, g.y + .11, g.z, .44 + .85 * (1 - remain), .6 * remain, remain, HONEY);
        }
    }

    private void spray(double x, double y, double z, double radius, double h, double opacity, int color) {
        int n = low ? 6 : 13;
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n, dx = Math.sin(a), dz = Math.cos(a);
            double px = x + radius * dx, py = y + h * (.53 + .19 * (i % 4)), pz = z + radius * dz;
            streak(
                px,
                py,
                pz,
                -.48 * dx,
                -.68 * h,
                -.48 * dz,
                .104,
                color,
                opacity * mesh.airVisibility(px, py, pz, .5));
        }
    }

    /** The growing shell rides the caster up to release. A launched shot uses only the locked server path. */
    private void charge(EntityOldEcho source, int id, int beat, double age) {
        if (source == null || source.getSkillId() != id) return;
        double axis = -Math.toRadians(source.rotationYaw);
        Matrix4d body = ventPose.emission(id, HiveClock.contact(id, beat) + age, axis);
        slit.sub(source.posX, source.posY, source.posZ);
        body.rotateY(-Math.PI - axis)
            .transformPosition(slit);
        slit.add(source.posX, source.posY, source.posZ);
    }

    private void mortar(int id, int beat, double age, EntityOldEcho source) {
        if (age <= -HiveClock.lead(id) - 5) return;
        boolean heavy = id == 14;
        double u = HiveClock.travel(id, age);
        double x = g.tx + u * (g.x - g.tx), z = g.tz + u * (g.z - g.tz);
        double y = g.y + HiveClock.altitude(id, age, 0), start = smooth((age + HiveClock.lead(id) + 5) / 5);
        double r = (heavy ? 1.29 : 1.06) * start;
        if (age < -HiveClock.lead(id)) {
            slit.set(x, y, z);
            charge(source, id, beat, age);
            sac(slit.x, slit.y, slit.z, r, 1.17 * r, heavy ? 2 * r : 1.07 * r, age * .089, HONEY, start);
            return;
        }
        sac(x, y, z, r, 1.17 * r, heavy ? 2 * r : 1.07 * r, age * .089, HONEY, start);
        // Keep the wake on the actual arc, including the pause just before a seeker drops.
        int n = low ? 4 : 12;
        for (int i = 0; i < n; i++) {
            double f = (double) i / n, before = age - 4 * f;
            double at = HiveClock.travel(id, before), a = age * .42 + i * 2.4;
            double px = g.tx + at * (g.x - g.tx) + Math.sin(a) * r * .56;
            double pz = g.tz + at * (g.z - g.tz) + Math.cos(a) * r * .56;
            double py = g.y + HiveClock.altitude(id, before, 0);
            double v = at - HiveClock.travel(id, before - 2);
            streak(
                px,
                py,
                pz,
                (g.tx - g.x) * v,
                g.y + HiveClock.altitude(id, before - 2, 0) - py,
                (g.tz - g.z) * v,
                .22 * (1 - f),
                heavy ? JADE : EDGE,
                start * (1 - f) * mesh.airVisibility(px, py, pz, .74));
        }
        if (!low) {
            // Smaller vesicles travel in the wake, not on separate collision paths.
            for (int i = 0; i < 4; i++) {
                double before = age - 1.4 - .71 * i;
                double at = HiveClock.travel(id, before), a = age * .36 + i * 1.57;
                double side = r * (.68 + .16 * i);
                double px = g.tx + at * (g.x - g.tx) + Math.sin(a) * side;
                double pz = g.tz + at * (g.z - g.tz) + Math.cos(a) * side;
                double py = g.y + HiveClock.altitude(id, before, 0) + .17 * i;
                double size = (.37 - .05 * i) * r;
                sac(px, py, pz, size, size, size * 1.42, a, JADE, start * smooth((age + HiveClock.lead(id)) / 4));
            }
        }
        // Fold the shadow into the locked footprint. The outer damage rim never contracts with it.
        if (age >= -14) {
            double lock = smooth((age + 14) / (heavy ? 7 : 14));
            double shadow = (heavy ? 3.06 : 2.22) * (1 - lock) + .45;
            double shade = smooth((age + 14) / 3);
            int petals = low ? 3 : 6;
            for (int i = 0; i < petals; i++) {
                double a = TAU * i / petals + .51 * lock;
                double px = g.x + shadow * Math.sin(a), pz = g.z + shadow * Math.cos(a);
                double dx = .76 * Math.sin(a), dz = .76 * Math.cos(a);
                ribbon(px, pz, px + dx, pz + dz, .124, .21, 0x16372b, .91 * shade, true);
                ribbon(px, pz, px + .58 * dx, pz + .58 * dz, .14, .09, heavy ? JADE : HONEY, shade, true);
            }
        }
        if (!heavy) return;
        ring(x, z, .65 * r, y - g.y - .48, .077, BONE, .83, low ? 8 : 16, false);
        if (age >= -14 && age < -4) {
            double lock = smooth((age + 14) / 7);
            ring(x, z, 1.34 - .6 * lock, y - g.y - 1, .098, JADE, .92, 12, false);
            if (!low) {
                for (int i = 0; i < 6; i++) {
                    double a = TAU * i / 6 + .51 * lock, side = 1.61 - .73 * lock;
                    double dx = side * Math.sin(a), dz = side * Math.cos(a);
                    streak(
                        x + dx,
                        y - 1,
                        z + dz,
                        -.31 * dx,
                        -1.4 - lock,
                        -.31 * dz,
                        .15,
                        JADE,
                        .82 * mesh.airVisibility(x + dx, y - 1, z + dz, .6));
                }
            }
        }
        for (int side = -1; side <= 1; side += 2) {
            double px = g.x + side * .26, pz = g.z + side * .18;
            ribbon(px, pz - .39, px, pz + .39, .13, .18, 0x10594d, .97, true);
            ribbon(px, pz - .21, px, pz + .26, .14, .08, JADE, .98, true);
        }
    }

    /** The lowest six shutters vent downward, then the jet rolls out across the floor, within the locked rim. */
    private void pollen(double age, EntityOldEcho source) {
        double load = smooth((age + 28) / 26), heat = load * smooth((10 - age) / 5);
        if (heat <= 0) return;
        double axis = Math.atan2(g.tx - g.x, g.tz - g.z);
        double draw = smooth((age + 20) / 15) * smooth(-age / 5);
        double kick = smooth((age + 4) / 4) * smooth((8 - age) / 8);
        double radius = 2.64 + 1.24 * load + .67 * draw - .32 * kick;
        Matrix4d body = ventPose.emission(3, age + HiveClock.contact(3, 0), axis);
        double spread = smooth((age + 4) / 5), tip = 2.51 + 1.46 * spread;
        for (int i = 0; i < 6; i++) {
            // Keep the warning readable even if the caster itself is culled and has no sampled lamps.
            if (source == null || source.getSkillId() != 3
                || HiveMotion.lamp(source, (float) (age - Math.floor(age)), 2, i, slit) < 0) {
                double angle = TAU * i / 6;
                body.transformPosition(slit.set(radius * Math.sin(angle), 5.44, -radius * Math.cos(angle)));
            }
            double port = Math.hypot(slit.x, slit.z), top = slit.y, a = Math.atan2(slit.x, slit.z);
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
        ring(g.x, g.z, g.radius - .22, .18, .16, BONE, .96, low ? 12 : 36, true);
    }

    private void billow(double axis, double age, double heat, int slices) {
        double u = clamp(age / (HiveClock.span(3, 0, 1) - 1)), front = g.radius * (1 - .57 * (1 - u) * (1 - u));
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

    private void rupture(double age, int duration) {
        // The generic impact seal fades to zero. Keep this live edge and new vesicles visible through the last tick.
        double pulse = .71 + .23 * Math.cos(age * .52);
        ring(g.x, g.z, g.radius - .17, .135, .16, BONE, pulse, low ? 10 : 24, true);
        ring(g.x, g.z, g.radius - .58, .095, .25, HONEY, .69, low ? 10 : 24, true);
        int seeds = low ? 8 : 24;
        for (int i = 0; i < seeds; i++) {
            double u = (age * .112 + i * .618) % 1, a = TAU * i / seeds + .25 * u;
            double r = g.radius * (.14 + .48 * (.5 + .5 * Math.sin(i * 4.41)) + .26 * u);
            double x = g.x + Math.sin(a) * r, z = g.z + Math.cos(a) * r;
            double floor = mesh.floor(x, z);
            if (Math.abs(floor - g.y) > 1) continue;
            double y = floor + .19 + (1.26 + .43 * Math.sin(i * 1.74)) * u;
            double alpha = (1 - u * u) * mesh.airVisibility(x, y, z, .63);
            if (i % 4 == 0) {
                double size = .14 + .16 * Math.sin(u * Math.PI);
                sac(x, y, z, size, size, 1.46 * size, a + .13 * age, JADE, 1 - u * u);
            }
            streak(x, y, z, -.37 * Math.sin(a), -.83 * u, -.37 * Math.cos(a), .135, HONEY, alpha);
        }
        if (!low) {
            double rise = smooth(age / 5) * smooth((duration - age) / 5);
            int row = 12;
            for (int i = 0; i < row; i++) {
                double a = TAU * i / row + age * .038, b = a + TAU / row;
                double r = g.radius * .87;
                double h = (.57 + .47 * Math.sin(age * .77 + i * 7)) * rise;
                mist(a, r, .13, EDGE, .51 * rise);
                mist(b, r, .13, HONEY, .34 * rise);
                mist(a, r - 1.16, h + .21, JADE, .12 * rise);
            }
        }
        if (age >= 10) return;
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

    private void chambers(int id, int beat, double age, EntityOldEcho source) {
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
                song ? BONE : HONEY,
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
        if (swarm && source != null && age >= -18) {
            double axis = -Math.toRadians(source.rotationYaw);
            for (int i = 0; i < 12; i++) {
                int lane = Math.min(i, 11 - i), row = (beat + lane) % 3;
                double a = axis + Math.PI / 3 * (i < 6 ? -1 : 1) * (lane < 3 ? 2 : 1);
                double r = 6.06 - 1.16 * row;
                double x = g.x + Math.sin(a) * r, z = g.z + Math.cos(a) * r;
                double h = row == 0 ? 11.65 : row == 1 ? 8.35 : 5.44;
                double flare = smooth((age + 18 - lane) / 11) * q;
                if (!low) ring(x, z, .38 + flare * .77, h, .09, HONEY, flare, 10, false);
                streak(x, g.y + h, z, Math.sin(a) * 1.82, .51, Math.cos(a) * 1.82, .36, HONEY, flare);
            }
        } else if (!swarm) {
            double glow = age < 0 ? q : smooth((14 - age) / 14);
            if (glow > 0) spray(g.x, g.y + 10.3, g.z, 4.77 + .71 * glow, 1.27 + glow, .92 * glow, HONEY);
        }
    }

    private void wing(int beat, double age) {
        double head = Math.atan2(g.tx - g.x, g.tz - g.z), half = HiveClock.WING_HALF;
        double a = head + HiveClock.wing(beat, age), end = head + HiveClock.wing(beat, 18);
        int slices = low ? 9 : 18;
        double lo = Math.min(a, end) - half, hi = Math.max(a, end) + half;
        for (int i = 0; i < slices; i++) {
            double start = lo + (hi - lo) * i / slices, stop = lo + (hi - lo) * (i + 1) / slices;
            arc(start, stop, g.radius - .12, .079, JADE, .66);
            arc(start, stop, 3.08, .069, JADE, .59);
        }
        for (int i = 0; i < slices; i++) {
            double start = a + half * (2. * i / slices - 1), stop = start + half * 2 / slices;
            arc(start, stop, g.radius - .27, .19, BONE, .96);
            if (!low) arc(start, stop, g.radius - 1.13, .13, EDGE, .54);
        }
        for (int i = 0; i <= 8; i++) {
            double b = a + half * (i / 4. - 1);
            boolean seam = i % 8 == 0;
            ribbon(
                g.x + 3.1 * Math.sin(b),
                g.z + 3.1 * Math.cos(b),
                g.x + (g.radius - .4) * Math.sin(b),
                g.z + (g.radius - .4) * Math.cos(b),
                .173,
                seam ? .109 : .19,
                seam ? BONE : HONEY,
                seam ? .86 : .26,
                true);
        }
        if (age < 0) return;
        // Short streamers travel with the lowered wing. Leave the three-block refuge completely open.
        int feathers = low ? 7 : 15;
        for (int i = 0; i < feathers; i++) {
            double u = (i + .5) / feathers, f = a + (beat == 0 ? -1 : 1) * half * u;
            double r = g.radius - .53 - Math.max(2.12, g.radius - 11.25) * u;
            double x = g.x + Math.sin(f) * r, z = g.z + Math.cos(f) * r;
            double trail = f + (beat == 0 ? -1 : 1) * (.13 + .29 * u);
            double y = g.y + .27 + .83 * u + .131 * Math.cos(age * .62 + i * .7);
            streak(
                x,
                y,
                z,
                g.x + r * Math.sin(trail) - x,
                .33 * u,
                g.z + r * Math.cos(trail) - z,
                .12,
                EDGE,
                .92 * mesh.airVisibility(x, y, z, .8));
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
                double pulse = smooth((age + 31 - i * 1.3) / 14);
                ribbon(x + sx * weave, z + sz * weave, x1 + sx * weave, z1 + sz * weave, .1, .088, 0xca9aff, .86, true);
                double u = weave - side * loose;
                double h = .28 + .17 * Math.sin(age * .09 + i * 1.84) + .19 * pulse;
                ribbon(x + sx * u, z + sz * u, x1, z1, h, .043 + .043 * taut, 0xe9d5ff, .84 * taut * pulse, true);
                ribbon(x1 + sx * u, z1 + sz * u, x, z, .15, .056, 0xb994f9, .9 * taut * pulse, true);
                if (!low) ribbon(
                    x + sx * u * .63,
                    z + sz * u * .63,
                    x1 + sx * u * .58,
                    z1 + sz * u * .58,
                    .21,
                    .043,
                    0xddc9ff,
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

    private void needle(double age, int slot, EntityOldEcho source) {
        double dx = g.tx - g.x, dz = g.tz - g.z, len = Math.max(.001, Math.hypot(dx, dz));
        double ux = dx / len, uz = dz / len;
        if (age < 0) {
            int n = low ? 6 : 12;
            for (int i = 0; i < n; i++) {
                double t = (i + .5) / n, x = g.x + t * dx, z = g.z + t * dz;
                double weight = .4 + .57 * smooth((age + 40) / 39);
                for (int side = -1; side <= 1; side += 2) {
                    double rx = (g.radius - .08) * side * uz, rz = -(g.radius - .08) * side * ux;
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
            if (age < -24) return;
        }
        double wind = smooth((age + 24) / 12);
        double x = HiveClock.needle(g, slot, false, age), z = HiveClock.needle(g, slot, true, age);
        double y = g.y + HiveClock.altitude(13, age, slot);
        if (age < -HiveClock.lead(13)) {
            slit.set(x, y, z);
            charge(source, 13, slot / 5, age);
            x = slit.x;
            y = slit.y;
            z = slit.z;
        }
        double q = wind * mesh.airVisibility(x, y, z, .85);
        if (age >= 0) {
            ring(x, z, g.radius - .11, .11, .107, 0xff622c, .96, 12, true);
            if (!low) ring(x, z, g.radius - .21, .14, .062, BONE, .93, 12, true);
        }
        double pitch = .82 * smooth(-age / 8), cos = Math.cos(pitch), sin = Math.sin(pitch);
        double reach = wind * 1.65, tail = wind * 1.42;
        for (int i = 0; i < 8; i++) {
            double a = TAU * i / 8, b = a + TAU / 8;
            double rx = .56 * Math.cos(a) * wind, ry = .51 * Math.sin(a) * wind;
            double sx = .56 * Math.cos(b) * wind, sy = .51 * Math.sin(b) * wind;
            double ax = x + uz * rx + ux * sin * ry, az = z - ux * rx + uz * sin * ry;
            double bx = x + uz * sx + ux * sin * sy, bz = z - ux * sx + uz * sin * sy;
            int tint = i % 4 == 0 ? BONE : i % 2 == 1 ? 0x5b3025 : HONEY;
            mesh.air(ax, y + cos * ry, az, tint, q);
            mesh.air(bx, y + cos * sy, bz, 0x613921, .99 * q);
            mesh.air(x + ux * reach * cos, y - reach * sin, z + uz * reach * cos, BONE, q);
            mesh.air(ax, y + cos * ry, az, EDGE, .96 * q);
            mesh.air(bx, y + cos * sy, bz, tint, .99 * q);
            mesh.air(x - ux * tail * cos, y + tail * sin, z - uz * tail * cos, 0x3e271f, .98 * q);
            if (i % 4 != 0) continue;
            mesh.air(ax, y + cos * ry, az, BONE, q);
            mesh.air(bx, y + cos * sy, bz, EDGE, q);
            mesh.air(
                ax + uz * rx * .71 - ux * tail * cos,
                y + tail * sin,
                az - ux * rx * .71 - uz * tail * cos,
                BONE,
                q);
        }
        if (age < 0) return;
        int n = low ? 3 : 9;
        for (int i = 0; i < n; i++) {
            double d = (double) i / n, lenBack = .45 + 3.5 * d;
            double flex = Math.cos(Math.PI * d + age * .41 + slot);
            for (int side = -1; side <= 1; side += 2) {
                double shift = side * (.32 + .13 * flex);
                streak(
                    x - ux * lenBack + uz * shift,
                    y + .21 * flex,
                    z - uz * lenBack - ux * shift,
                    -ux * .97,
                    -.13,
                    -uz * .97,
                    .13 * (1 - d),
                    HONEY,
                    q * (1 - d));
            }
        }
    }
}
