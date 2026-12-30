// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.terminal.entanglement;

/** Percent-point calculations shared by production and the terminal's one-second forecast. */
public final class EntanglementMath {

    private EntanglementMath() {}

    public static double pyrotheum(long amount) {
        return 5.0d * amount / (amount + 5000.0d);
    }

    public static double cryotheum(long amount) {
        return amount / (amount + 1000.0d);
    }

    public static double decayOverlimit(double value) {
        return Math.max(0, value - (value < 0.01d ? 0.01d : value / 2000.0d));
    }

    // Slots 0..2 keep the original per-hatch limits. Slots 6..8 are the other density.
    public static boolean steam(int kind) {
        return kind >= 0 && kind <= 2 || kind >= 6 && kind <= 8;
    }

    public static int temperature(int kind) {
        return kind >= 6 ? kind - 6 : kind;
    }

    public static boolean dense(boolean critical, int kind) {
        return steam(kind) && (critical == (kind < 3));
    }

    public static boolean supported(boolean critical, int kind) {
        if (steam(kind)) return !critical || temperature(kind) == 2;
        return kind == 3 || kind == 4 || critical && kind == 5;
    }

    public static int grade(boolean critical, long[] amounts) {
        for (int phase = 0; phase < 2; phase++) {
            int offset = critical == (phase == 0) ? 0 : 6;
            for (int t = 2; t >= (critical ? 2 : 0); t--) {
                int kind = offset + t;
                if (amounts[kind] > 0) return kind;
            }
        }
        return -1;
    }

    public static double coefficient(int kind) {
        return steam(kind) ? (1 << temperature(kind)) * 0.5d : 0;
    }

    public static double efficiency(boolean critical, int kind) {
        return dense(critical, kind) ? (critical ? 0.5d : 0.05d) : 1;
    }

    public static long halfPoint(boolean critical, int kind) {
        // Express K in the same litres as the hatch. No long multiplication on a large debit.
        return (critical ? 5000L : 200000L) / (dense(critical, kind) ? 1000 : 1);
    }

    public static double heatGain(boolean critical, int kind, long paid, double multiplier) {
        if (!steam(kind) || !supported(critical, kind) || paid <= 0) return 0;
        return 2.5d * coefficient(kind)
            * efficiency(critical, kind)
            * multiplier
            * paid
            / (paid + (double) halfPoint(critical, kind));
    }

    public static final class Forecast {

        public double heat, overlimit, instability, tear, heatGain, multiplier;
        public boolean chill, solidify, overlimitExplosion, collapse, tearExplosion, output, outputSpace, reset;
        public int grade = -1;
    }

    public static Forecast predict(boolean critical, boolean formed, boolean allowed, boolean cycling,
        boolean outputSpace, boolean denseOutputSpace, boolean denseHeat, double heat, double overlimit,
        double instability, double tear, long[] requested) {
        Forecast result = new Forecast();
        result.heat = heat;
        result.overlimit = overlimit;
        result.instability = instability;
        result.tear = critical ? tear : 0;
        result.multiplier = (1 + overlimit / 100) * (critical ? 1 + tear / 100 : 1);
        boolean fluids = formed && allowed;
        result.grade = fluids ? grade(critical, requested) : -1;
        boolean dense = result.grade < 0 ? denseHeat : dense(critical, result.grade);
        result.outputSpace = dense ? denseOutputSpace : outputSpace;
        result.reset = dense != denseHeat;
        if (result.reset) result.heat = 0;
        if (result.grade >= 0) {
            long amount = requested[result.grade];
            result.heatGain = heatGain(critical, result.grade, amount, result.multiplier);
            result.heat += result.heatGain;
            if (result.heat >= 100 && result.outputSpace) {
                result.output = true;
                result.heat = 0;
            }
        }
        if (fluids) {
            result.overlimit += pyrotheum(requested[3]);
            double cooling = cryotheum(requested[4]);
            result.chill = requested[4] > 0 && cooling > result.instability;
            result.instability = Math.max(0, result.instability - cooling);
            if (critical) {
                double reduction = 0.001d * requested[5];
                result.solidify = requested[5] > 0 && reduction > result.tear;
                result.tear = Math.max(0, result.tear - reduction);
            }
        }
        result.overlimit = decayOverlimit(result.overlimit);
        boolean working = fluids && !result.chill && !result.solidify && (cycling || result.grade >= 0);
        if (working) {
            if (result.overlimit > 200) result.instability += result.overlimit / 1000;
            if (critical) {
                if (result.instability > 50 && result.overlimit > 800)
                    result.tear += result.instability / 100 + result.overlimit / 1000;
                if (result.tear > 0 && requested[5] == 0) result.tear += 0.1d;
            }
        } else {
            result.instability = Math.max(0, result.instability - 0.1d);
            result.tear = Math.max(0, result.tear - 0.1d);
            result.heat = Math.max(0, result.heat - 1);
        }
        result.overlimitExplosion = critical ? result.overlimit >= 1000 : result.overlimit > 500;
        result.collapse = !result.overlimitExplosion && result.instability > 100;
        result.tearExplosion = critical && !result.overlimitExplosion && !result.collapse && result.tear > 100;
        return result;
    }
}
