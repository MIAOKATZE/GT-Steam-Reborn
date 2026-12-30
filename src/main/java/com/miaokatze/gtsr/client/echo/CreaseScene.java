// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.util.IIcon;

import com.miaokatze.gtsr.client.echo.RuinBatch.Skin;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.miaokatzecore.api.animation.MiaoBlockMotion;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;

/** A fourteen-block strip of the court. The tiles follow the arc length of each fold independently. */
final class CreaseScene extends BattlefieldScenes.Scene {

    private static final int FIRST = -7, LAST = 35, WIDTH = 15;
    private final BlockMotionSample[] paving = new BlockMotionSample[WIDTH * (LAST - FIRST + 1)];
    private final double[] depth = { -4, -2.89, -1.84, 0, 0, 0, 0, 0, 0, 1.65, 2.68, 3.15, 4 };
    private final double[] rise = new double[13], span = new double[12];
    private final double[] bottom = new double[13], back = new double[13];
    private int cursor;

    CreaseScene(CombatEffects.Signal signal) {
        super(signal);
    }

    static CombatGeometry footprint(CombatGeometry area, boolean warning, double age) {
        double dx = area.tx - area.x, dz = area.tz - area.z;
        double len = Math.max(.001, Math.hypot(dx, dz));
        double center = CourtClock.crease(CourtClock.FOLD_START + age);
        double lo = (warning ? -2 : center - 4) / len;
        double hi = (warning ? 30 : center + 4) / len;
        return new CombatGeometry(
            CombatGeometry.LINE,
            area.x + dx * lo,
            area.y,
            area.z + dz * lo,
            area.x + dx * hi,
            area.z + dz * hi,
            7,
            0);
    }

    @Override
    int probe(WorldClient world, int budget) {
        int before = cursor;
        while (cursor < paving.length && cursor - before < budget) {
            int col = cursor % WIDTH - 7;
            paving[cursor] = sample(world, col, FIRST + cursor / WIDTH);
            cursor++;
        }
        return cursor - before;
    }

    private BlockMotionSample tile(int col, int row) {
        return paving[(row - FIRST) * WIDTH + col + 7];
    }

    @Override
    void draw(RuinBatch b, double t) {
        if (t <= 44 || t >= 104) return;
        double at = CourtClock.crease(t);
        double crest = 8.25 + .24 * MiaoBlockMotion.pulse((t - 57) / 12) - .29 * MiaoBlockMotion.pulse((t - 92) / 12);
        for (int i = -7; i <= 7; i++) {
            double wing = Math.min(Math.abs(i), 6.75) / 7;
            double k = i + 7;
            double a = smooth(t, 44 + 4.4 * wing, 58) * (1 - smooth(t, 92, 104 - 3 * wing));
            if (a < .001) continue;
            double strain = .19 * Math.sin(k * 1.5 - .31 * t) + .34 * Math.sin(k * .78 + .23 * t);
            double top = crest * a * (1 - .32 * wing * wing)
                + a * wing * (strain + .21 * MiaoBlockMotion.pulse((t - 57 - wing * 1.5) / 10));
            double lead = wing * a * (strain - .6 * wing);
            depth[3] = -1.43 + lead;
            depth[4] = -1.16 + lead;
            depth[5] = lead;
            depth[6] = .58 + lead;
            depth[7] = 1.16 + lead - .94 * a;
            depth[8] = 1.37 + lead - .72 * a;
            // Both lips start below the actual support plane. The first bevel comes up through the paving.
            rise[0] = support(i, at - 4) - .085 * a;
            rise[12] = support(i, at + 4) - .085 * a;
            rise[1] = .28 * a;
            rise[2] = top * .21;
            rise[3] = top * .53;
            rise[4] = top * .86;
            rise[5] = top;
            rise[6] = top * .896;
            rise[7] = top * .59;
            rise[8] = top * .275;
            rise[9] = .61 * a;
            rise[10] = a * (2.6 + .82 * Math.sin(k * .46 + .3 * t));
            rise[11] = rise[10] * .42;
            double half = 4 + 4.35 * a;
            underside();
            b.transform.translation(Math.copySign(Math.min(Math.abs(i), 6.75), i), .014, at);
            lay(b, i, 0, 5, at - half, half);
            lay(b, i, 5, 12, at, half);
            if (a > .18) {
                // The same paving catches the light at the two facets of the passing fold.
                BlockMotionSample cap = tile(i, (int) Math.round(at));
                IIcon face = cap == null ? b.icon(Skin.PAVING) : cap.icon(1);
                double width = Math.abs(i) == 7 ? .25 : .5;
                double gleam = .5 + .5 * Math.cos(.59 * i - .31 * at);
                int rim = RuinBatch.color(0xD8FFFF, .71 + .47 * gleam, 0);
                for (int j = 4; j <= 6; j += 2) {
                    double q = a * (.17 + .19 * gleam);
                    double z = depth[5] + q * (depth[j] - depth[5]);
                    double y = top + .024 + q * (rise[j] - top);
                    int wall = j == 4 ? 0x47657B : 0x93BDCC;
                    b.face(0xF000F0);
                    b.vertex(face, -width, top + .024, depth[5], 0, .49, rim);
                    b.vertex(face, width, top + .024, depth[5], 1, .49, rim);
                    b.vertex(face, width, y, z, 1, .49 + q * (j - 5), wall);
                    b.vertex(face, -width, y, z, 0, .49 + q * (j - 5), wall);
                }
            }
        }
        if (b.detail == 2) return;
        double power = smooth(t, 44, 58) * (1 - smooth(t, 92, 104));
        for (int i = 0; i < (76 >> b.detail); i++) {
            double u = t * .137 + i * .61803;
            u -= Math.floor(u);
            double across = (i * 37 % 75 - 37) * .186;
            double z = at + (i % 4 == 0 ? -1 : 1) * (3.25 + .69 * u);
            double y = power * (.16 + u * (1 - u) * (3 + (i * 17 % 8)));
            double size = power * (.041 + .014 * (i * 19 % 8)) * (1 - u);
            b.transform.translation(across, y, z)
                .rotateXYZ(i + .1 * t, i * .61, 4 * u);
            b.box(
                Skin.PAVING,
                tile((int) Math.round(across), (int) Math.round(z)),
                size,
                .77 * size,
                1.24 * size,
                1,
                0);
        }
    }

    private double support(int col, double z) {
        BlockMotionSample ground = tile(col, (int) Math.round(z));
        return ground == null ? 0 : ground.top - y;
    }

    /**
     * Mitre adjacent sections against one shared underside. Sharp reversals compress the joint instead of
     * stretching the wall across the next bend. No end caps are placed between slices of the same brick.
     */
    private void underside() {
        for (int j = 0; j < span.length; j++) {
            span[j] = Math.hypot(depth[j + 1] - depth[j], rise[j + 1] - rise[j]);
        }
        for (int j = 0; j < rise.length; j++) {
            int left = Math.max(0, j - 1), right = Math.min(j, span.length - 1);
            double dy = (rise[left + 1] - rise[left]) / span[left] + (rise[right + 1] - rise[right]) / span[right];
            double dz = (depth[left + 1] - depth[left]) / span[left] + (depth[right + 1] - depth[right]) / span[right];
            double normal = Math.max(.01, Math.hypot(dy, dz));
            double scale = Math.min(1.19, 1.68 / normal) / normal;
            bottom[j] = rise[j] - dz * scale;
            back[j] = depth[j] + dy * scale;
        }
    }

    private static double lerp(double[] values, int j, double amount) {
        return values[j] + (values[j + 1] - values[j]) * amount;
    }

    private void lay(RuinBatch b, int col, int begin, int end, double source, double half) {
        double length = 0;
        for (int j = begin; j < end; j++) length += span[j];
        double width = Math.abs(col) == 7 ? .5 : 1;
        for (int j = begin; j < end; j++) {
            double next = source + half * span[j] / length;
            for (int row = (int) Math.floor(source + .5); row <= Math.floor(next + .5); row++) {
                double lo = Math.max(row - .5, source), hi = Math.min(row + .5, next);
                if (hi - lo <= 1e-10) continue;
                double a = (lo - source) / (next - source), c = (hi - source) / (next - source);
                b.slab(
                    tile(col, row),
                    width,
                    lo - row + .5,
                    hi - row + .5,
                    lerp(rise, j, a),
                    lerp(depth, j, a),
                    lerp(rise, j, c),
                    lerp(depth, j, c),
                    lerp(bottom, j, a),
                    lerp(back, j, a),
                    lerp(bottom, j, c),
                    lerp(back, j, c));
            }
            source = next;
        }
    }
}
