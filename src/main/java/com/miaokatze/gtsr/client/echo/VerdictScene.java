// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** One trajectory per brick, from the three falling curtains through the shell to the scatter. */
final class VerdictScene extends BattlefieldScenes.Scene {

    private static final int CURTAINS = 3 * 6 * 12;
    private static final double TAU = Math.PI * 2;
    private static final Skin[] STRATA = { Skin.ROOT, Skin.ROOT, Skin.ROOT, Skin.PATINA, Skin.HEARTH, Skin.OATH,
        Skin.CROWN, Skin.ROOT, Skin.ROOT, Skin.HEARTH };
    private static final Brick[] BRICKS = masonry();
    private final BlockMotionSample[] deck = new BlockMotionSample[149];
    private int cursor;

    VerdictScene(CombatEffects.Signal signal) {
        super(signal);
    }

    @Override
    void orient(Entity e) {
        EntitySilentKing king = (EntitySilentKing) e;
        x = king.getGravityX();
        y = king.getGravityY();
        z = king.getGravityZ();
        axis(x - king.posX, z - king.posZ);
    }

    @Override
    int probe(WorldClient world, int budget) {
        int start = cursor;
        while (cursor < deck.length && cursor - start < budget) {
            Brick p = BRICKS[CURTAINS + cursor];
            deck[cursor++] = sample(world, p.x, p.z);
        }
        return cursor - start;
    }

    private static double noise(int seed) {
        double v = 43758.5453 * Math.sin(12.9898 * seed + 78.233);
        return v - Math.floor(v);
    }

    private static final class Brick {

        final int index, bx, by, bz;
        final double r, order;
        int contact, tile = -1;
        Skin skin;
        double x, z, gap, f, g, h, w, radius, azimuth, orbit, lift, close, bulk, occlusion;

        Brick(int index, int bx, int by, int bz, double r) {
            this.index = index;
            this.bx = bx;
            this.by = by;
            this.bz = bz;
            this.r = r;
            order = noise(index + 927);
        }

        void start(int i, double x, double z, int level, Skin skin, int contact) {
            this.x = x;
            this.z = z;
            this.skin = skin;
            this.contact = contact;
            if (level == 1) tile = i - CURTAINS;
            f = noise(531 + i);
            g = noise(i + 870);
            h = noise(i + 33);
            w = noise(i + 1872);
            radius = Math.hypot(x, z);
            if (level == 1) occlusion = floorOcclusion(radius, h);
            azimuth = Math.atan2(x, z);
            double back = Math.max(0, bz / r), front = Math.max(0, -bz / r);
            lift = RoyalGravity.GATHER + 4 * Math.max(0, level - 1) + 7 * f + radius * .55;
            close = Math.min(
                RoyalGravity.SEALED,
                164 + 4 * g + 6 * (r - 2.32) / 3.28 + 8 * back * back * back + 26 * front * front * front);
            orbit = (Math.atan2(bx, bz) - azimuth + 2 * TAU) % TAU;
            if (orbit < 1.1) orbit += TAU;
            bulk = smooth(r, 3.24, 5.32);
        }
    }

    // Keep the sampled tile visible even with a high-contrast shader pack. Fade back into the floor at the lip.
    static double floorOcclusion(double radius, double variation) {
        return (.41 + .15 * variation) * (1 - .84 * smooth(radius, 2.6, 7));
    }

    /** Intersect the sight ray beyond a lifted tile with the shaft wall or its bed, whichever comes first. */
    static double pitDepth(double x, double z, double eyeX, double eyeY, double eyeZ) {
        double dx = x - eyeX, dz = z - eyeZ;
        double a = dx * dx + dz * dz, b = x * dx + z * dz;
        double inside = 49 - x * x - z * z;
        if (inside < 0 || eyeY <= 0) return 0;
        if (a < 1E-8) return 1.72;
        return Math.min(1.72, eyeY * (Math.sqrt(b * b + a * inside) - b) / a);
    }

    // A negative multiplier would wrap packed RGB channels at the bottom of the pit.
    static double pitShade(double occlusion, double depth, double scar) {
        return 1 - scar * (.12 + .32 * occlusion + .24 * depth);
    }

    // Project the two courses of masonry onto the open tile. This also works under an external shader pack.
    private static void cutaway(RuinBatch b, Brick p, double top, double scar) {
        int n = b.detail == 0 ? 2 : 1;
        b.transform.translation(p.x - .5, top, p.z - .5);
        for (int i = 0; i < n; ++i) for (int j = 0; j < n; ++j) {
            if (b.full()) return;
            double x = p.x - .5 + (i + .5) / n, z = p.z - .5 + (j + .5) / n;
            double depth = pitDepth(x, z, b.eyeX, b.eyeY - top, b.eyeZ);
            if (depth <= 0) continue;
            boolean wall = depth < 1.72;
            Skin skin = wall ? depth < .67 ? Skin.CROWN : Skin.ROOT : Skin.PATINA;
            double shade = pitShade(p.occlusion, depth, scar);
            int topColor = RuinBatch.color(wall ? 0xffdda6 : 0x8bcebc, shade, .46 * scar * Math.exp(-depth * 3));
            int baseColor = RuinBatch.color(wall ? 0x96a798 : 0x73b0a3, shade * .86, 0);
            b.face(0xB000C0);
            double u = (double) i / n, v = (double) j / n, du = 1.0 / n;
            b.vertex(b.icon(skin), u, 0, v, u, v, topColor);
            b.vertex(b.icon(skin), u + du, 0, v, u + du, v, topColor);
            b.vertex(b.icon(skin), u + du, 0, v + du, u + du, v + du, baseColor);
            b.vertex(b.icon(skin), u, 0, v + du, u, v + du, baseColor);
        }
    }

    /** Integer shell slots leave a continuous, hollow inner wall at eye level. Build and shuffle once. */
    private static Brick[] masonry() {
        List<Brick> shell = new ArrayList<>();
        for (int y = -5; y <= 5; y++) for (int z = -5; z <= 5; z++) for (int x = -5; x <= 5; x++) {
            double r = Math.sqrt(x * x + y * y + z * z);
            if (r >= 2.32 && r <= 5.6) shell.add(new Brick(shell.size(), x, y, z, r));
        }
        shell.sort(Comparator.comparingDouble(p -> p.order));
        int i = 0;
        for (int lane = 0; lane < 3; lane++) {
            for (int row = 0; row < 12; row++) for (int col = 0; col < 6; col++) {
                double x = col - 2.5, z = row - 5.5, crest = Math.abs(x) + Math.abs(z);
                Skin skin = crest == 2 ? Skin.AMBER
                    : crest == 3 || row == 0 || row == 11 ? Skin.CROWN
                        : Math.abs(x) == 2.5 ? Skin.OATH
                            : row == 2 || row == 9 ? Skin.PATINA : Math.abs(x) < 1 ? Skin.HEARTH : Skin.ROOT;
                Brick p = shell.get(i);
                p.gap = Math.abs(x) + Math.abs(z) * .27;
                p.start(i++, x + (lane == 0 ? -8 : lane == 1 ? 8 : 0), z, 0, skin, RoyalGravity.verdict(lane));
            }
        }
        for (int z = -7; z <= 7; z++) for (int x = -7; x <= 7; x++) {
            if (x * x + z * z > 49) continue;
            shell.get(i)
                .start(i++, x, z, 1, Math.abs(x) == 3 ? Skin.OATH : Skin.HEARTH, 0);
        }
        int cells = i - CURTAINS;
        for (int j = 0; i < shell.size(); j++, i++) {
            Brick base = shell.get(CURTAINS + j % cells);
            shell.get(i)
                .start(i, base.x, base.z, 2 + j / cells, STRATA[j % STRATA.length], 0);
        }
        return shell.toArray(new Brick[0]);
    }

    @Override
    void draw(RuinBatch b, double t) {
        if (t < 15 || t > 291) return;
        double body = RoyalGravity.verdictHeight(t, 1.06);
        double center = RoyalGravity.verdictHeight(Math.min(t, RoyalGravity.IMPACT), 1.06);
        double aperture = (1 - smooth(t, 167, 195)) * smooth(t, 137, 158);
        double lip = .94 * smooth(t, 164, 189) * (1 - smooth(t, 194.4, 196));
        double eyeDistance = b.eyeX * b.eyeX + b.eyeZ * b.eyeZ + (b.eyeY - center) * (b.eyeY - center);
        boolean inside = eyeDistance < 2.5 * 2.5;
        double glow = inside || b.detail == 2 ? 0 : 1 - smooth(t, 215, 223);
        double descent = smooth(t, RoyalGravity.SEALED, RoyalGravity.IMPACT);
        for (Brick p : BRICKS) {
            if (b.full()) return;
            double x = p.x, y = .54, z = p.z, rx = 0, ry = 0, rz = 0, size = 1, heat = 0;
            double f = p.f, g = p.g, h = p.h, w = p.w;
            BlockMotionSample floor = p.tile < 0 ? null : deck[p.tile];
            if (p.contact > 0) {
                double age = t - p.contact;
                if (age < -37) continue;
                double entry = smooth(age, -37, -27), squeeze = smooth(age, -24, -14);
                double lift = 1 - Math.pow(unit(age, -15, 0), 2.65);
                double top = 12.46 + .51 * p.gap
                    + (1 - squeeze) * (3.3 * f + 1.82 * h)
                    + .26 * Math.sin(p.index + t * .19);
                y += top * lift + (.25 + .78 * f) * arc(age, 0, 9);
                double gap = (.035 + (1 - squeeze) * .24) * lift;
                x += (x - 8 * Math.round(x / 8)) * gap;
                z += p.z * gap;
                size = (.927 + .04 * squeeze) * entry;
                rx = (f - .5) * (1 - squeeze) * .62;
                rz = (g - .5) * (1 - squeeze) * .62;
                heat = entry * (.23 + .54 * squeeze + .22 * arc(age, -14, 2)) * (1 - smooth(age, 1, 20));
                if (age > 0) {
                    double scatter = smooth(age, 0, 9);
                    x += (f - .5) * 1.06 * scatter;
                    z += (g - .5) * 1.02 * scatter;
                    y -= scatter * (.17 + .23 * w);
                    rx = (w - .5) * scatter * .58;
                    rz = (h - .5) * scatter * .47;
                    ry = (g - .5) * scatter * .55;
                }
            } else {
                if (t < p.lift - 3) continue;
                y = -.51;
                if (floor != null && t > p.lift
                    && t < 265
                    && !(inside && t >= RoyalGravity.SEALED && t < RoyalGravity.IMPACT)) {
                    double scar = smooth(t, p.lift, p.lift + 5) * (1 - smooth(t, 222 + f * 18, 251 + g * 14));
                    if (scar > .01) {
                        cutaway(b, p, floor.top - this.y + .019, scar);
                    }
                }
            }
            if (t >= p.lift - 3) {
                double u = unit(t, p.lift, p.close), move = u * u * (3 - 2 * u);
                double arc = Math.sin(Math.PI * u), drift = smooth(u, 0, .22);
                double spin = Math.max(-1.15, (Math.min(t, 216) - 196) * .036);
                double yaw = .31 * (1 - smooth(t, 159, 196)) * (.3 + w) + spin * p.bulk;
                if (u == 1) {
                    x = p.bx * Math.cos(yaw) + p.bz * Math.sin(yaw);
                    z = p.bz * Math.cos(yaw) - p.bx * Math.sin(yaw);
                    y = center + p.by;
                } else {
                    double radius = p.radius + (Math.hypot(p.bx, p.bz) - p.radius) * move + arc * (1.35 + 1.86 * f);
                    double theta = p.azimuth + (p.orbit + yaw) * move;
                    x += (Math.sin(theta) * radius - x) * drift;
                    z += (Math.cos(theta) * radius - z) * drift;
                    y += (12 + p.by - y) * move + arc * (.6 + 1.85 * w);
                }
                // The opening closes in front of the captive, in the same world geometry seen by observers.
                if (z < 0 && t > 137 && t < 196) {
                    double dy = y - body - .59, dist = Math.hypot(x, dy);
                    double open = (1.10 - z * .73) * aperture + lip;
                    if (dist < open) {
                        if (dist < .08) x = Math.copySign(open, f - .5);
                        else {
                            x *= open / dist;
                            y += dy * (open / dist - 1);
                        }
                    }
                }
                if (t > 128 && u < 1) {
                    double dy = y - body - .7, d = Math.sqrt(x * x + dy * dy + z * z);
                    if (d < 1.94 && d > .001) {
                        double push = (1.94 / d - 1) * smooth(t, 128, 143);
                        x += x * push;
                        y += dy * push;
                        z += z * push;
                    }
                }
                double shell = p.bulk * smooth(u, .61, 1);
                double swell = (.035 + .049 * (g - .5)) * shell;
                x *= 1 + swell;
                z *= 1 + swell;
                y += (y - center) * swell * .55;
                size += (1.044 + .047 * g - .12 * p.bulk + .056 * p.bulk * h - size) * move;
                heat = Math.max(heat, smooth(t, p.lift - 3, p.lift + 4) * (.46 + .36 * arc));
                rx = rx * (1 - drift) + move * (f - .5) * .107
                    + arc * (1.22 + .79 * w)
                    + shell * (.75 * (f - .5) - .19);
                ry = ry * (1 - drift) + move * (g - .5) * .13 + arc * 3.8 + yaw * move + shell * .63 * (g - .5);
                rz = rz * (1 - drift) + move * (w - .5) * .103 + arc * (h - .5) * 3.61 + shell * (.88 * (w - .5) + .14);
                if (p.contact == 0) size *= smooth(t, p.lift - 3, p.lift + 3);
                if (t >= RoyalGravity.IMPACT) {
                    double dt = t - RoyalGravity.IMPACT, age = unit(dt, 0, 11 + g * 16);
                    double settle = smooth(dt, 28 + g * 10, 55 + h * 20);
                    if (settle >= 1) continue;
                    double breakup = 1 - (1 - age) * (1 - age);
                    double theta = Math.atan2(x, z) + (w - .5) * .57;
                    double launch = (3.3 + 7 * h) * breakup;
                    x += Math.sin(theta) * launch;
                    z += Math.cos(theta) * launch;
                    y += (.12 + .28 * f - y) * smooth(age, 0, 1 / 1.44) + 4 * age * (1 - age) * (.32 + 2.07 * h)
                        + .38 * arc(dt, 11 + g * 16, 16 + g * 16)
                        - settle * .93;
                    size *= 1 - .36 * breakup - .55 * settle;
                    rx += breakup * (4 * w - 2);
                    ry += breakup * 4 * h;
                    rz += breakup * (3.5 * f - 1.75);
                    heat = (.7 + .3 * h) * (1 - smooth(dt, 0, 18));
                }
            }
            double dx = x - b.eyeX, dy = y - b.eyeY, dz = z - b.eyeZ;
            size *= smooth(dx * dx + dy * dy + dz * dz, .62, 2.46);
            if (size < .005 || y < -.86) continue;
            b.transform.translation(x, y, z)
                .rotateXYZ(rx, ry, rz);
            b.box(p.skin, floor, size, size, size, 1, p.skin == Skin.AMBER ? Math.max(.94, heat) : heat);
            // Recessed amber lining behind the outer bricks, never across the captive's sight line.
            if (glow > .01 && t > p.close - 14 && p.bulk > .88 && (p.index & 1) == 0) {
                double pulse = glow * smooth(t, p.close - 14, p.close)
                    * (.75 + .23 * Math.sin(p.azimuth * 4 - .29 * t + p.by));
                b.transform.translation(x * .93, center + (y - center) * .93, z * .93)
                    .rotateY(Math.atan2(x, z))
                    .rotateX(-Math.atan2(y - center, Math.hypot(x, z)));
                // A warm front sweeps down the shell as the king closes his palms.
                double front = Math.max(0, 1 - .46 * Math.abs(p.by - 6 + descent * 12));
                b.card(
                    Skin.EMBER,
                    size * 1.32 * pulse,
                    size * (1.42 + .37 * front) * pulse,
                    front > .62 ? 0xffedbc : 0xffac46);
            }
        }
        if (b.detail == 2) return;
        if (t > 116 && t < 258) storm(b, t, center);
        for (int beat = 0; beat <= 4; beat++) {
            if (beat == 3) continue;
            double age = t - RoyalGravity.verdict(beat);
            if (age > 0 && age < (beat == 4 ? 37 : 19)) strike(b, age, beat);
        }
    }

    /** Actual canopy cutouts ride the outer current, with faster bright splinters trailing the descent. */
    private static void storm(RuinBatch b, double t, double center) {
        double scatter = unit(t, 216, 244), whirl = unit(t, 126, 196);
        double speed = arc(t, 127, 165) + arc(t, 193, 216);
        for (int i = 0; i < (188 >> b.detail); i++) {
            Brick p = BRICKS[i];
            double f = p.f, g = p.g;
            double fade = smooth(t, 116 + f * 22, 124 + f * 22) * (1 - smooth(t, 228 + g * 11, 243 + f * 14));
            if (fade <= .005) continue;
            double swirl = smooth(t, 116 + f * 22, 171 + g * 11);
            double slope = (p.h - .5) * 2.18;
            double turn = i * 2.39996 + .7 * g + swirl * (3 + 5 * f) + whirl * 3.2 + scatter * .77;
            double radius = (2.04 + g * 7.23) * (1 - swirl) + (6.2 + g * 1.68) * Math.cos(slope) * swirl
                + scatter * (4 + 2 * g);
            double x = radius * Math.sin(turn), z = radius * Math.cos(turn);
            double lift = (.12 + .45 * f) * (1 - swirl) + (center + Math.sin(slope) * 6.5) * swirl;
            double y = Math.max(.17, lift * (1 - scatter * scatter) + Math.sin(scatter * Math.PI) * 2.1);
            double dx = x - b.eyeX, dy = y - b.eyeY, dz = z - b.eyeZ;
            if (dx * dx + dy * dy + dz * dz < 2.7) continue;
            b.transform.translation(x, y, z);
            if ((i & 1) == 0) {
                double size = (.28 + .4 * g) * fade;
                b.transform.rotateXYZ(.093 * t + i, turn, .74 * Math.cos(.078 * t + i));
                b.card(Skin.FERN, size, size, 0xFFF1C8);
            } else {
                double size = (.026 + .045 * g) * fade;
                b.transform.rotateY(turn)
                    .rotateX(.62 * (1 - scatter));
                b.card(Skin.EMBER, size, size * (1 + speed * 14), 0xFFE9B2);
            }
        }
    }

    private static void strike(RuinBatch b, double age, int beat) {
        boolean main = beat == 4;
        double lane = beat == 0 ? -8 : beat == 1 ? 8 : 0;
        for (int i = 0; i < ((main ? 124 : 56) >> b.detail); i++) {
            Brick p = BRICKS[i + beat * 53];
            double u = unit(age, 0, (main ? 20 : 10) * (1 + .83 * p.g));
            if (u >= 1) continue;
            double turn = i * 2.39996;
            double r = (main ? 4.8 : 1.55) + (.7 + p.f) * (main ? 8 : 3.1) * (1 - (1 - u) * (1 - u));
            double y = .1 + u * (1 - u) * (main ? 14 : 7) * p.h;
            b.transform.translation(lane + Math.sin(turn) * r, y, Math.cos(turn) * r * (main ? 1 : 1.5))
                .rotateY(turn)
                .rotateX(.9 - u * 1.8);
            double width = (.046 + .075 * p.f) * (1 - u);
            b.card(Skin.EMBER, width, width * 4.5, i % 3 == 0 ? 0xFF934E : 0xFFE7BC);
        }
    }
}
