// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.client.echo.CourtLight.hold;
import static com.miaokatze.gtsr.client.echo.CourtLight.noise;
import static java.lang.Math.PI;
import static java.lang.Math.cos;
import static java.lang.Math.sin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;
import net.minecraft.util.IIcon;

import org.joml.Vector3d;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.client.encounter.CourtMotion;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock.Area;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Material and lighting come from the real court. All displacements use the watched tick, never a local timer.
 * The sampled world is strictly read-only: no temporary entities, liquids or collision changes.
 */
@SideOnly(Side.CLIENT)
final class CourtScene extends BattlefieldScenes.Scene {

    final Vector3d mouth = new Vector3d(0, 34, 0);
    private final CourtLight light;
    private final BlockMotionSample[] tiles;
    private final double[] px, pz, radii;
    private int used, cursor;

    CourtScene(CombatEffects.Signal s) {
        super(s);
        light = new CourtLight(skill);
        int n = switch (skill) {
            case CourtClock.GATE -> 32;
            case CourtClock.SPIKES -> 81;
            case CourtClock.BOLT -> 44;
            case CourtClock.BOOK -> 22 * 41 * 2;
            case CourtClock.FALL -> 225;
            case CourtClock.CROSS -> 6 * 38;
            case CourtClock.SURGE -> 37 * 37;
            case CourtClock.RIFT -> 37 * 37 + 114;
            case CourtClock.BOUNCE -> 42;
            default -> 0;
        };
        tiles = new BlockMotionSample[n];
        px = new double[n];
        pz = new double[n];
        radii = new double[n];
        layout();
    }

    private void add(double u, double v) {
        px[used] = u;
        pz[used] = v;
        radii[used++] = Math.hypot(u, v);
    }

    private void layout() {
        switch (skill) {
            case CourtClock.GATE -> {
                for (int j = 0; j < 32; j++) add(2 * (j % 16) - 15, j < 16 ? 11 : 17);
            }
            case CourtClock.SPIKES -> {
                for (int x = -5; x <= 5; ++x) for (int z = -5; z <= 5; ++z) if (x * x + z * z <= 25) add(x, z + 14);
            }
            case CourtClock.BOOK -> {
                // Sample each outer edge first, in the same order in which the turn exposes it.
                for (int j = 25; j >= 4; --j)
                    for (int sign = -1; sign <= 1; sign += 2) for (int k = -20; k <= 20; k++) add(j * sign, k);
            }
            case CourtClock.FALL -> {
                for (int i = -7; i <= 7; i++) for (int j = -7; j <= 7; j++) add(i, j + 14);
            }
            case CourtClock.CROSS -> {
                for (int k = 0; k < 6; ++k) {
                    Area area = CourtClock.area(skill, k);
                    for (int j = 0; j < 38; ++j) add(area.sin * (j - 18.5), 14 + area.cos * (j - 18.5));
                }
            }
            case CourtClock.SURGE, CourtClock.RIFT -> {
                int step = skill == CourtClock.SURGE ? 2 : 1;
                for (int x = -18; x <= 18; x++)
                    for (int z = -18; z <= 18; z++) if (x * x + z * z <= 324) add(x * step, z * step);
                if (skill == CourtClock.RIFT) for (int i = 0; i < 114; ++i) {
                    double a = 2 * PI * i / 114;
                    add(18.65 * cos(a), 18.65 * sin(a));
                }
            }
            case CourtClock.BOLT, CourtClock.BOUNCE -> {
                for (int k = 0; k < CourtClock.count(skill); ++k) {
                    int n = skill == CourtClock.BOUNCE ? 14 : k == 0 ? 16 : 28;
                    Area area = CourtClock.area(skill, k);
                    for (int j = 0; j < n; ++j) {
                        double a = j * 2 * PI / n, r = area.radius - .7 - noise(j);
                        add(area.x + r * sin(a), area.z + r * cos(a));
                    }
                }
            }
        }
    }

    @Override
    int probe(WorldClient world, int budget) {
        int before = cursor;
        while (cursor < used && cursor - before < budget) {
            tiles[cursor] = sample(world, px[cursor], pz[cursor]);
            cursor++;
        }
        return cursor - before;
    }

    void lights(Minecraft mc, double ox, double oy, double oz, float partial) {
        Entity echo = mc.theWorld.getEntityByID(id);
        if (echo == null) return;
        if (!CourtMotion.socket(echo, partial, skill, mouth)) mouth.set(echo.posX, echo.posY + 6, echo.posZ);
        double dx = mouth.x - x, dz = mouth.z - z;
        mouth.set(dx * ux + dz * uz, mouth.y - y, dx * fx + dz * fz);
        light.draw(this, ox, oy, oz, tick + partial, mc.gameSettings.particleSetting > 0);
    }

    @Override
    void draw(RuinBatch b, double t) {
        switch (skill) {
            case CourtClock.GATE -> gate(b, t);
            case CourtClock.SPIKES -> points(b, t);
            case CourtClock.BOOK -> book(b, t);
            case CourtClock.FALL -> fall(b, t);
            case CourtClock.SURGE -> surge(b, t);
            case CourtClock.RIFT -> rift(b, t);
            case CourtClock.BOLT, CourtClock.CROSS, CourtClock.BOUNCE -> impact(b, t);
        }
    }

    private void gate(RuinBatch b, double t) {
        double force = hold(t, 28, 60, 64, 83);
        if (force <= .002) return;
        for (int i = 0; i < used; i++) {
            double tilt = force * (.41 + .41 * noise(i));
            b.transform.translation(px[i], -.27 + .43 * tilt, pz[i])
                .rotateX(i < 16 ? tilt : -tilt);
            b.box(Skin.PAVING, tiles[i], .97, .73, .98, 1, 0);
        }
    }

    static double spike(double x, double z, double t) {
        double r = Math.hypot(x, z) / 5;
        double scale = hold(t, 51 + r * 5, 62, 66 + 4 * r, 88 + 5 * r);
        return scale * (3.2 + 7.2 * (1 - r)) * (.64 + .45 * noise((int) (17 * x + z)));
    }

    private static final int[] SX = { -1, -1, 1, 1 }, SZ = { -1, 1, 1, -1 };

    private void points(RuinBatch b, double t) {
        if (t <= 50 || t >= 94) return;
        for (int k = 0; k < used && !b.full(); ++k) {
            double x = px[k], z = pz[k], h = spike(x, z - 14, t);
            if (h <= .012) continue;
            BlockMotionSample tile = tiles[k];
            b.transform.translation(x, 0, z);
            int rgb = tile == null ? 0xFFFFFF : tile.color;
            int top = RuinBatch.foldTint(rgb, 1.28, h + 1);
            for (int i = 0; i < 4; ++i) {
                IIcon tex = tile == null ? b.icon(Skin.PAVING) : tile.icon(i + 2);
                int base = RuinBatch.color(rgb, .47 + .12 * i, 0);
                int next = (i + 1) & 3;
                b.face(tile == null ? 0xE000CF : tile.packedLight | 0xC0);
                b.vertex(tex, SX[i] * .49, 0, SZ[i] * .49, 0, 1, base);
                b.vertex(tex, SX[next] * .49, 0, SZ[next] * .49, 1, 1, base);
                b.vertex(tex, x * .04 + SX[next] * .019, h, (z - 14) * .04 + SZ[next] * .019, .56, 0, top);
                b.vertex(tex, x * .04 + SX[i] * .019, h, (z - 14) * .04 + SZ[i] * .019, .44, 0, top);
            }
            if (k % 7 == 0) {
                double q = hold(t, 52, 62, 64, 82);
                b.transform.translation(x, .31 * q, z)
                    .rotateX(q * .67);
                b.box(Skin.TRIM, tile, .99, .53, .98, .93, 0);
            }
        }
    }

    /** Integrate widths along the turning page. The brick next to a hinge starts exactly at X=±4. */
    private void book(RuinBatch b, double t) {
        if (t <= 16 || t >= 158) return;
        for (int side = -1; side <= 1; side += 2) {
            double x = 4, y = 0;
            for (int j = 4; j <= 25; ++j) {
                double width = j == 4 || j == 25 ? .5 : 1;
                double span = j == 4 ? .25 : j == 25 ? 20.75 : j - 4;
                double a = hold(
                    t,
                    16 + (21 - span) * .67,
                    90 - (21 - span) * .51,
                    99 + span * .66,
                    158 - (21 - span) * .62);
                double angle = a * (.058 + (PI - .15) * span / 21);
                double dx = cos(angle) * width, dy = sin(angle) * width;
                int first = ((25 - j) * 2 + (side == -1 ? 0 : 1)) * 41;
                if (a > .004) {
                    for (int k = 0; k < 41; ++k) {
                        if (b.full()) return;
                        boolean edge = k == 0 || k == 40;
                        double z = edge ? Math.copySign(19.75, k - 20) : k - 20;
                        b.transform.translation(side * (x + dx * .5), y + dy * .5, z)
                            .rotateZ(side * angle)
                            .translate(0, -.407, 0);
                        b.box(Skin.PAVING, tiles[first + k], width - .001, .81, edge ? .5 : 1, 1, 0);
                    }
                    // Four continuous underside ribs. Worst case 2 × 22 × (41 + 4) × 3 = 5940 faces.
                    for (int k = -15; k <= 15; k += 10) {
                        b.transform.translation(side * (x + dx * .5), y + dy * .5, k)
                            .rotateZ(side * angle)
                            .translate(0, -.94, 0);
                        b.box(j % 5 == 0 ? Skin.TRIM : Skin.GRAPHITE, null, width, .254, .56, .91, .09);
                    }
                }
                x += dx;
                y += dy;
            }
        }
    }

    static double ceiling(double t) {
        double q = unit(t, 48, 80);
        return 16 * (1 - q * q * q);
    }

    private void fall(RuinBatch b, double t) {
        if (t < 1 || t >= 144) return;
        for (int i = 0; i < used; i++) {
            double x = px[i], z = pz[i] - 14, seed = noise(i);
            double start = 80 + 4 * seed, q = unit(t, start, 113 + 31 * seed);
            double size = smooth(t, 11 * seed, 14 + 11 * seed) * (1 - .49 * smooth(t, start, start + 7))
                * (1 - smooth(q, .18, 1));
            if (size < .004) continue;
            double u = Math.copySign(Math.min(6.75, Math.abs(x)), x);
            double v = Math.copySign(Math.min(6.75, Math.abs(z)), z);
            double drift = 1 - Math.pow(1 - q, 3), h = ceiling(t) + 4 * q * (1 - q) * (2.4 + 7 * noise(i + 4));
            b.transform.translation(u * (1 + .78 * drift), h + size * .46, 14 + v * (1 + .78 * drift))
                .rotateXYZ((seed - .5) * 5.8 * drift, 3.5 * drift, (noise(i + 12) - .5) * 6 * drift);
            b.box(
                Skin.PAVING,
                tiles[i],
                (Math.abs(x) == 7 ? .5 : 1) * size,
                .92 * size,
                (Math.abs(z) == 7 ? .5 : 1) * size,
                1,
                0);
            // The underside is the reflected court. Frame the back along the same joints, then scatter both together.
            if (b.detail == 0 && Math.max(Math.abs(x), Math.abs(z)) <= 6 && (Math.abs(x) == 5 || Math.abs(z) == 5)) {
                b.transform.translate(0, .73 * size, 0);
                boolean corner = Math.abs(x) == Math.abs(z);
                double width = (Math.abs(z) == 5 ? .992 : .59) * size;
                double depth = (Math.abs(x) == 5 ? .992 : .59) * size;
                b.box(corner ? Skin.TRIM : Skin.GRAPHITE, null, width, .63 * size, depth, .92, corner ? .15 : 0);
            }
        }
    }

    private void impact(RuinBatch b, double t) {
        for (int i = 0; i < used; ++i) {
            int beat = skill == CourtClock.BOLT ? i < 16 ? 0 : 1 : skill == CourtClock.BOUNCE ? i / 14 : i / 76;
            int at = CourtClock.contact(skill, beat);
            double age = t - at, seed = noise(i);
            if (age < -1 || age > 25) continue;
            double h = MiaoBlockMotion.pulse((age + 1) / (17 + 9 * seed));
            if (h < .003) continue;
            double yaw = skill == CourtClock.CROSS ? Math.toRadians(CourtClock.area(skill, i / 38).angle)
                : seed * 2 * PI;
            b.transform.translation(px[i], -.29 + h * (.72 + seed), pz[i])
                .rotateY(yaw)
                .rotateX(h * (seed - .5) * 2.3);
            b.box(Skin.PAVING, tiles[i], .87, .71, .94, 1, 0);
            if (b.detail == 0) {
                b.transform.translation(px[i] + (seed - .5) * 1.17, h * (1.9 + seed * 2.2), pz[i])
                    .rotateXYZ(age * .106, yaw, age * .27);
                b.box(Skin.GRAPHITE, tiles[i], .18, .29, .27, 1.13, .04);
            }
        }
    }

    private void surge(RuinBatch b, double t) {
        for (int beat = 0; beat < 3; beat++) {
            double q = unit(t, CourtClock.contact(skill, beat) - 1, CourtClock.contact(skill, beat) + 26);
            if (q <= 0 || q >= 1) continue;
            double wave = beat == 1 ? 16 + 20 * q : 16 * (1 - q);
            double power = sin(PI * q);
            for (int k = 0; k < used; ++k) {
                double r = radii[k];
                if (r > geometry.radius || (beat == 1 ? r < 16 : r > 16)) continue;
                double dist = Math.abs(r - wave);
                double lift = (.67 + .67 * noise(k)) * power * (1 - smooth(dist, 0, 3.8));
                if (lift < .002) continue;
                for (int m = 0; m < 4; ++m) {
                    double x = px[k] + ((m & 1) == 0 ? .5 : -.5), z = pz[k] + ((m & 2) == 0 ? .5 : -.5);
                    if (beat == 1 ? x * x + z * z < 256 : x * x + z * z > 256) continue;
                    b.transform.translation(x, lift - .36, z)
                        .rotateX(.32 * lift * z / (1 + r));
                    b.box(Skin.PAVING, tiles[k], .994, .78, .994, 1 + .21 * power, 0);
                }
            }
        }
    }

    static double spineTilt(double t) {
        return .286 * hold(t, 92, 142, 148, 177);
    }

    private void rift(RuinBatch b, double t) {
        if (t <= 78 || t >= 300) return;
        double open = hold(t, 78, 93, 261, 300);
        double tilt = hold(t, 92, 142, 148, 177);
        double lift = hold(t, 148, 154, 157, 179);
        double split = hold(t, 188, 200, 224, 260);
        for (int i = 0; i < used; ++i) {
            double x = px[i], z = pz[i];
            if (radii[i] > 18.1) {
                double angle = Math.atan2(x, z);
                b.transform.translation(x, -.69 + open * (.91 + .99 * noise(i)), z)
                    .rotateY(angle)
                    .rotateX(open * (.26 + .54 * noise(i)));
                b.box(Skin.GRAPHITE, tiles[i], .97, 1.35, .96, .7, 0);
                continue;
            }
            if (tilt + lift + split < .001) continue;
            if (split == 0 && Math.abs(x) <= 4 && z >= 0) {
                // The axis and its two edges all pass through cell centres. Keep the outside halves on their
                // own banks. The central halves separate in opposite directions on the release tick.
                int nx = x == 0 || Math.abs(x) == 4 ? 2 : 1;
                int nz = z == 0 || z == 18 ? 2 : 1;
                for (int ix = 0; ix < nx; ++ix) for (int iz = 0; iz < nz; ++iz) {
                    double cx = x + (ix + .5) / nx - .5;
                    double cz = z + (iz + .5) / nz - .5;
                    boolean spine = Math.abs(cx) < 4 && cz > 0 && cz < 18;
                    double shift = spine ? Math.copySign(4.08 * lift, cx) : 0;
                    b.transform.translation(shift, spine ? lift * 2.87 : 0, 0)
                        .rotateX(spine ? -spineTilt(t) : -.042 * tilt)
                        .translate(cx, -.338, cz);
                    b.box(Skin.PAVING, tiles[i], .999 / nx, .78, .999 / nz, .88, 0, iz / (double) nz, (iz + 1.) / nz);
                }
                continue;
            }
            double dx = 0, dy = 0, dz = 0;
            if (split > 0) {
                // Each cell inherits only the rigid offsets of its bank, so the grout stays connected.
                int bank = 0;
                for (int k = 2; k < 5; ++k) {
                    Area a = CourtClock.area(skill, k);
                    double along = (x - a.x) * a.cos - (z - a.z) * a.sin;
                    if (Math.abs(along) < .5 * a.width) {
                        bank = -1;
                        break;
                    }
                    double d = Math.copySign(.54 * split, along);
                    dx += d * a.cos;
                    dz -= d * a.sin;
                    if (along > 0) bank |= 1 << (k - 2);
                }
                if (bank < 0) continue;
                dy += split * (.34 + 3.32 * noise(bank));
            }
            b.transform.translation(dx, dy, dz)
                .rotateX(-.042 * tilt)
                .translate(x, -.338, z);
            b.box(Skin.PAVING, tiles[i], .999, .78, .999, .88 + .17 * split, 0);
        }
    }
}
