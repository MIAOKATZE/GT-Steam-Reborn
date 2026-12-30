// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.FoundryClock;

/** Light and hot scale shed by the die, the skids and the two flanges. Reuses the strike triangle buffer. */
final class FoundryContact {

    private static final int ARC = 0xFFF5BD, GOLD = 0xFFB03C, FIRE = 0xFF5016, CINDER = 0xAB2309;
    private static final double TAU = Math.PI * 2;
    private final BossFieldMesh m;
    private double x, z, forwardX, forwardZ, eyeX, eyeY, eyeZ;
    private boolean low;

    FoundryContact(BossFieldMesh mesh) {
        m = mesh;
    }

    static boolean accepts(int skill, CombatGeometry area) {
        return skill == 1
            && (area.shape == CombatGeometry.CIRCLE && area.inner == 0
                || area.shape == CombatGeometry.RING && area.inner > 0)
            || (skill == 2 || skill == FoundryClock.SUNDER) && area.shape == CombatGeometry.LINE;
    }

    void draw(CombatGeometry g, int skill, double age, boolean compact, double ux, double uz, double length, double ex,
        double ey, double ez) {
        low = compact;
        x = g.x;
        z = g.z;
        forwardX = skill == 1 ? 1 : ux;
        forwardZ = skill == 1 ? 0 : uz;
        eyeX = ex;
        eyeY = ey;
        eyeZ = ez;
        if (skill == 1 && g.inner > 0) aftershock(age);
        else if (skill == 1) hammer(age, g.radius);
        else if (skill == 2) skids(age, g.radius, length);
        else girder(age, g.radius, length);
    }

    // The die throws a broken crescent through the joints. The outer rim is still the locked server radius.
    private void hammer(double age, double radius) {
        double shock = Math.min(1, age / 4.8);
        double flash = 1 / (1 + .55 * age);
        double r = .49 + .47 * shock * (2 - shock);
        int facets = low ? 8 : 24;
        for (int i = 0; i < facets; i++) {
            double a = (double) i / facets, b = (i + 1D) / facets;
            m.point(a, 0, -.05, ARC, .92 * flash);
            m.point(a, .99, -.05, FIRE, .12 * flash);
            m.point(b, .99, -.05, FIRE, .12 * flash);
            if (i % 4 == 2 || shock == 1) continue;
            double power = (1 - shock) * (.68 + .32 * noise(i));
            m.strip(a, b, r - .24, r, -.02, .02, FIRE, 0, .84 * power);
            m.strip(a, b, r - .052, r, .012, .02, ARC, power, .82 * power);
            if (!low) m.strip(a, b, r, Math.min(1, r + .16), .02, -.03, GOLD, .79 * power, 0);
        }
        // The heavier debris follows the instantaneous contact by one beat and rolls outside the stamped face.
        if (age > .6 && age < 8) {
            double q = (age - .6) / 7.4;
            int pieces = low ? 6 : 22;
            for (int i = 0; i < pieces; i++) {
                double a = (double) i / pieces, b = a + .91 / pieces;
                double rim = .61 + .92 * q * (2 - q) + .11 * noise(i);
                double h = (.42 + .76 * noise(i + 57)) * 4 * q * (1 - q);
                m.strip(a, b, rim - .35, rim, -.02, h, 0xBF8E65, .38 * (1 - q), 0);
            }
        }
        for (int i = 0; i < (low ? 4 : 9); i++) {
            double a = i * 2.4 + .22, b = a + .21 * (noise(i + 5) - .5);
            double ax = Math.cos(a), az = Math.sin(a), bx = Math.cos(b), bz = Math.sin(b);
            double hot = .43 + .53 * flash;
            seam(.21 * ax * radius, .21 * az * radius, .67 * bx * radius, .67 * bz * radius, .094, hot);
            seam(.67 * bx * radius, .67 * bz * radius, .98 * ax * radius, .98 * az * radius, .059, hot);
            if (!low) seam(
                .51 * bx * radius,
                .51 * bz * radius,
                (.79 * bx - .18 * bz) * radius,
                (.79 * bz + .18 * bx) * radius,
                .045,
                hot * .79);
        }
        for (int i = 0; i < (low ? 14 : 78); i++) {
            double n = noise(i + 13), k = noise(i + 77), a = 2.39996323 * i;
            double t = (age + .43 - (i % 4 == 0 ? 2.21 : 0)) / (5.7 + 4.7 * n);
            if (t <= 0 || t >= 1) continue;
            double span = 1.17 + 2.88 * k, v = t * (2 - t);
            double dist = radius * (.36 + .26 * n) + span * v;
            double lift = .43 + 2.22 * n * n, h = .13 + 4 * lift * t * (1 - t);
            double dx = Math.cos(a), dz = Math.sin(a), run = span * (.13 + .24 * k) * (1 - t);
            spark(
                dx * dist,
                dz * dist,
                h,
                dx * run,
                dz * run,
                .53 * lift * (1 - 2 * t),
                .043 + .051 * k,
                1 - .49 * t,
                i);
        }
    }

    /** Leave the die centre open. The hot scale peels radially across the announced annulus. */
    private void aftershock(double age) {
        double t = Math.min(1, age / 9);
        double front = .12 + .86 * t * (2 - t);
        int cuts = low ? 8 : 42;
        for (int i = 0; i < cuts; i++) {
            double a = i / (double) cuts, b = (i + 1D) / cuts;
            double lift = .17 + (.56 + 1.42 * noise(i)) * (1 - t);
            if (!low) m.strip(a, b, .05, front, 0, .16, FIRE, .05, .59);
            m.strip(a, b, front - .06, front, .1, .29, ARC, .71, .96);
            m.strip(a, b, front, Math.min(1, front + .08), .29, lift, GOLD, .93, 0);
        }
    }

    // Each skid strikes, spits a short fan, then leaves a stream of hot filings behind the moving shoulder.
    private void skids(double age, double radius, double length) {
        // A compressed bow of hot air rides the leading face, never the entire warned lane.
        int slices = low ? 6 : 16;
        for (int i = 0; i < slices; i++) {
            double u = (double) i / slices, v = (i + 1D) / slices;
            double rise = Math.sin(Math.PI * (u + v) * .5);
            double lift = rise * (1.35 + .26 * Math.cos(age * 1.57));
            m.strip(.97, 1, u, v, .1, .28, FIRE, .17, .41);
            m.point(1, u, .11, GOLD, .49 * rise);
            m.point(1, v, .11, GOLD, .49 * rise);
            m.point(.84, v, lift, GOLD, 0);
            m.point(1, u, .11, GOLD, .49 * rise);
            m.point(.84, v, lift, GOLD, 0);
            m.point(.84, u, lift, GOLD, 0);
        }
        for (int sign = -1; sign <= 1; sign += 2) {
            double rail = sign * radius * .52;
            double speed = Math.min(1, .26 + age * .18);
            for (int i = 0; i < (low ? 2 : 7); i++) {
                double u = (i + .5) / (low ? 2 : 7);
                double offset = rail + sign * (.29 + .68 * u), p = age * .47 + .618 * i;
                double flicker = .6 + .36 * Math.sin(p * 4);
                double end = length * (.84 - .46 * u), back = end - (.73 + 1.35 * speed);
                seam(back, offset, end, offset + .07 * sign, .052 + u * .062, flicker);
                seam(back - 1.44, offset, back, offset, .037, flicker * .68);
            }
            for (int i = 0; i < (low ? 12 : 64); i++) {
                int seed = 83 * sign + i;
                double n = noise(seed), f = noise(seed + 35);
                double q = (age / (4.1 + 3.4 * n) + f) % 1;
                double v = q * (2 - q);
                double side = .54 + 2.53 * noise(seed + 17), tail = (2.7 + n * 4.74) * speed;
                double along = length * (.21 + .42 * noise(seed + 9)) - tail * v;
                double across = rail + sign * (.13 + .94 * f + v * side);
                double lift = .22 + 1.14 * f * f + .43 * Math.pow(Math.cos(age * .785), 4);
                spark(
                    along,
                    across,
                    .13 + 4 * q * (1 - q) * lift,
                    -(.28 + tail * .21) * (1 - q),
                    sign * .28 * side * (1 - q),
                    .45 * lift * (1 - 2 * q),
                    .038 + .041 * n,
                    (1 - q * q) * .94,
                    seed);
            }
        }
    }

    // Both flanges hit together. The second burst follows the paving wave at 1.5 blocks per tick.
    private void girder(double age, double radius, double length) {
        int joints = low ? 4 : 9;
        for (int i = 0; i < joints; i++) {
            double start = (i + .03) / joints, end = (i + .97) / joints;
            double along = (i + .5) * length / joints, wave = age - along / 1.5;
            double beat = 1 / (1 + age * .46) + (wave > 0 ? .52 / (1 + wave * wave) : 0);
            for (int sign = -1; sign <= 1; sign += 2) {
                int seed = i * 31 + sign * 213;
                double edge = radius * .85 * sign;
                double heat = Math.min(1, beat * (.95 + .46 * noise(seed)));
                double v = .5 + .427 * sign;
                m.strip(start, end, v, v + sign * .073, .04, .28, FIRE, heat, 0);
                if (!low) m.strip(start, end, v - sign * .025, v + sign * .015, .03, .046, ARC, .56 * heat, heat);
                if (!low) m.strip(start, end, v, v + sign * .06, .07, .15, GOLD, .77 * heat, .18 * heat);
                double cut = along + (.31 - .62 * noise(seed));
                seam(along - .66, edge, cut, sign * .984 * radius, .098, .53 + .42 * heat);
                if (!low) seam(cut, sign * .984 * radius, along + .81, edge, .076, .72 * heat);
                for (int j = 0; j < (low ? 3 : 6); j++) {
                    int id = seed + j;
                    double f = noise(id + 43), n = noise(id + 7);
                    double since = j % 3 == 2 ? wave : age;
                    double q = (since + .72) / (6.9 + 4.83 * f);
                    if (since < 0 || q >= 1) continue;
                    double dist = 1.63 + 3.32 * n, rise = .69 + f * (1.73 + n);
                    double lateral = edge + sign * dist * q * (2 - q);
                    double run = (n - .5) * (length / joints - .26);
                    spark(
                        along + run,
                        lateral,
                        .22 + 4 * q * (1 - q) * rise,
                        .33 * run,
                        sign * dist * .43 * (1 - q),
                        .68 * rise * (1 - 2 * q),
                        .083 + .061 * f,
                        1 - q * .31,
                        id);
                }
            }
        }
    }

    /** One tapered incision with an amber penumbra. Query the cached floor at each end, never on the air trail. */
    private void seam(double a, double b, double c, double d, double width, double hot) {
        double ax = x + a * forwardX - b * forwardZ, az = z + a * forwardZ + b * forwardX;
        double bx = x + c * forwardX - d * forwardZ, bz = z + c * forwardZ + d * forwardX;
        double dx = bx - ax, dz = bz - az, f = width / Math.max(.001, Math.hypot(dx, dz));
        double ay = m.floor(ax, az) + .158, by = m.floor(bx, bz) + .158;
        if (Math.abs(ay - by) > 1) return;
        m.air(ax - dz * f * 3, ay, az + dx * f * 3, FIRE, 0);
        m.air(ax + dz * f * 3, ay, az - dx * f * 3, GOLD, hot * .72);
        m.air(bx, by, bz, FIRE, hot * .36);
        m.air(ax - dz * f, ay, az + dx * f, ARC, hot);
        m.air(ax + dz * f, ay, az - dx * f, ARC, hot);
        m.air(bx, by, bz, GOLD, hot * .85);
    }

    /** Cross velocity with the eye ray. A fleck stays readable from the side and foreshortens down its path. */
    private void spark(double along, double side, double height, double da, double ds, double dy, double size,
        double brightness, int seed) {
        double px = x + along * forwardX - side * forwardZ, pz = z + along * forwardZ + side * forwardX;
        double py = m.floor(px, pz) + height;
        double dx = da * forwardX - ds * forwardZ, dz = da * forwardZ + ds * forwardX;
        dy = Math.min(dy, height - .05);
        double vx = eyeX - px, vy = eyeY - py, vz = eyeZ - pz;
        double a = dy * vz - dz * vy, b = dz * vx - dx * vz, c = dx * vy - dy * vx;
        double scale = size / Math.sqrt(Math.max(.00001, a * a + b * b + c * c));
        a *= scale;
        b *= scale;
        c *= scale;
        double light = brightness
            * Math.min(m.airVisibility(px, py, pz, 1.04), m.airVisibility(px - dx, py - dy, pz - dz, 1.04));
        boolean chip = (seed & 3) == 0;
        m.air(px + a * 2.3, py + b * 2.3, pz + c * 2.3, FIRE, .51 * light);
        m.air(px - a * 2.3, py - b * 2.3, pz - c * 2.3, GOLD, .46 * light);
        m.air(px - dx, py - dy, pz - dz, CINDER, 0);
        m.air(px + a, py + b, pz + c, chip ? GOLD : ARC, light);
        m.air(px - a, py - b, pz - c, ARC, light);
        m.air(px - dx * .79, py - dy * .79, pz - dz * .79, FIRE, .47 * light);
        if (low) return;
        double f = (chip ? 2.42 : .84) * size / Math.sqrt(Math.max(.001, dx * dx + dy * dy + dz * dz));
        m.air(px + a, py + b, pz + c, chip ? GOLD : ARC, light);
        m.air(px - a, py - b, pz - c, ARC, light);
        m.air(px + dx * f, py + dy * f, pz + dz * f, chip ? CINDER : GOLD, .91 * light);
    }

    private static double noise(int i) {
        double n = .61803398875 * i + .314159265 * (i % 17) * (i % 29);
        return n - Math.floor(n);
    }
}
