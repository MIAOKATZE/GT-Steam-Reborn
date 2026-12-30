// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import static com.miaokatze.gtsr.client.echo.BattlefieldScenes.Scene.smooth;
import static com.miaokatze.gtsr.client.echo.CourtLight.hold;
import static com.miaokatze.gtsr.client.echo.CourtLight.noise;
import static java.lang.Math.sin;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock.Area;

/**
 * C15. Roll a closed cross section into a hollow lip. Clamp spray to its own breaker,
 * including while it drains, so there is never foam floating across the safe passage.
 */
final class CourtWave {

    // Depth in units of the five-block hit band, relative height, entrained foam.
    private static final double[][] PROFILE = { { -.48, .01, .2 }, { -.49, .21, .12 }, { -.43, .51, .17 },
        { -.31, .81, .27 }, { -.169, .94, .42 }, { .05, 1, .84 }, { .245, .962, .84 }, { .351, .862, .41 },
        { .366, .741, .24 }, { .31, .631, .59 }, { .205, .57, 1 }, { .149, .636, .74 }, { .173, .731, .47 },
        { .115, .802, .19 }, { .026, .804, .11 }, { -.046, .733, .053 }, { -.081, .59, .02 }, { -.056, .415, .042 },
        { .025, .237, .16 }, { .167, .115, .49 }, { .32, .064, .62 }, { .475, .04, .76 }, { .49, .016, .58 },
        { .32, .003, .17 }, { 0, .003, .11 } };
    private static final int N = PROFILE.length;
    private final double[] y = new double[2 * N], z = new double[2 * N];
    private final int[] color = new int[2 * N];

    void draw(CourtLight light, double t, boolean low) {
        double alpha = hold(t, 2, 29, 125, 153);
        if (alpha < .002) return;
        double grow = (.026 + .974 * smooth(t, 10, 64)) * (1 - .97 * smooth(t, 109, 136)) * (1 - smooth(t, 130, 152));
        double roll = hold(t, 36, 67, 109, 129);
        for (int side = 0; side < 2; side++) {
            Area area = CourtClock.area(CourtClock.TIDE, side);
            double center = area.at(CourtClock.progress(CourtClock.TIDE, 0, t));
            double left = area.x - area.width * .5;
            int n = (int) area.width * (low ? 2 : 4);
            for (int i = 0; i <= n; i++) {
                double x = left + area.width * i / n;
                int offset = (i & 1) * N;
                double height = crest(area, x, t) * grow;
                for (int k = 0; k < N; k++) {
                    double q = k / (double) N, foam = PROFILE[k][2];
                    double ripple = .016 * sin(x * 5.4 + q * 26 + t * .14) + .022 * sin(x * 2.36 - q * 34 - t * .23);
                    double curl = hold(q, .19, .39, .4, .61) * roll * (.5 + .5 * sin(x * 1.15 + t * .153));
                    double h = PROFILE[k][1] + foam * ripple * Math.min(1, PROFILE[k][1] * 4) - .133 * curl;
                    double depth = PROFILE[k][0] + .031 * sin(x * 1.12 + t * .092 + q * 14)
                        + ripple * foam
                        + .085 * curl;
                    y[offset + k] = .086 + height * Math.max(0, h);
                    z[offset + k] = center + area.depth * Math.max(-.5, Math.min(.5, depth));
                    double p = Math.min(1, .14 * h + foam * (.72 + 4 * ripple));
                    color[offset + k] = (int) (8 + 236 * p) << 16 | (int) (51 + 203 * p) << 8 | (int) (78 + 175 * p);
                }
                if (i == 0) continue;
                double prev = left + area.width * (i - 1) / n;
                for (int k = 0; k < N; k++) {
                    corner(light, N - offset, k, prev, alpha);
                    corner(light, offset, k, x, alpha);
                    corner(light, offset, k + 1, x, alpha);
                    corner(light, N - offset, k + 1, prev, alpha);
                }
            }
            if (roll > .001) {
                // Foam peels off the near-vertical cut on the water side of the opening.
                double x = area.x + (side == 0 ? 1 : -1) * (area.width * .5 - .21);
                double h = crest(area, x, t) * grow;
                light.ray(x, .1, center + 1.4, x, h, center + .36, .14, .047, CourtLight.WHITE, roll, .74 * roll);
                spray(light, t, area, center, grow, roll, low);
            }
        }
    }

    private void corner(CourtLight b, int start, int k, double x, double a) {
        int j = k % N, idx = start + j;
        double foam = PROFILE[j][2];
        b.vertex(x, y[idx], z[idx], foam, k / (double) N, color[idx], (.64 + foam * .35) * a);
    }

    private static double crest(Area area, double x, double t) {
        boolean passage = (x - area.x) * area.x < 0;
        double edge = smooth(area.width * .5 - Math.abs(x - area.x), 0, passage ? .23 : 1.32);
        double wave = .96 + .049 * sin(x * .76 + t * .137)
            + .039 * sin(x * 1.384 - t * .097)
            + .021 * sin(x * 3.44 + t * .156);
        return 9.25 * Math.sqrt(edge) * wave;
    }

    private static void spray(CourtLight b, double t, Area area, double z, double grow, double roll, boolean low) {
        int n = (int) area.width * (low ? 5 : 14);
        for (int i = 0; i < n; i++) {
            double x = area.x + (noise(13 * i) - .5) * (area.width - .38);
            double seed = noise(13 * i + 1);
            double f = (t * (.044 + .059 * seed) + noise(13 * i + 2)) % 1;
            double rise = 4 * f * (1 - f), w = .025 + .066 * noise(13 * i + 3);
            boolean lip = i % 3 != 0;
            double h = lip ? crest(area, x, t) * (.94 - .32 * f) : .23;
            double a = (h + rise * (.8 + seed * 2.1)) * grow;
            double v = z + (lip ? .26 + 2.05 * f : 1.32 + 1.02 * f);
            b.ray(
                x,
                a,
                v,
                x + .043,
                a + (.5 - f) * .57,
                v + .115,
                w,
                w * .13,
                CourtLight.WHITE,
                roll * rise,
                .08 * rise);
        }
    }
}
