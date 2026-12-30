// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

/** Local-space voxel flow authored around actual model core pivots, independent of frame rate. */
public final class BossBodyRunes {

    private BossBodyRunes() {}

    static double centerY(int kind) {
        return kind == 1 ? 9.03 : 1.415;
    }

    static double centerZ(int kind) {
        // Keep the furnace glow just outside its front face (z = -2.26).
        return kind == 1 ? -2.33 : -.506;
    }

    /** Slag leaves the furnace mouth, cools from yellow to red and falls clear of the swinging leaves. */
    private static void coal(double age, int index, double[] out) {
        double t = Math.max(0, Math.min(1, age / 24));
        double a = index * 2.399963229728653;
        double rise = 3.25 + 1.23 * Math.cos(a * 1.7);
        double x = Math.sin(a) * (.22 + 1.18 * t);
        double y = centerY(1) + .36 * Math.cos(a) + t * (rise - 6.9 * t);
        double z = centerZ(1) - (.8 + .29 * Math.cos(a)) * (1 - Math.pow(1 - t, 4)) * 3.1;
        out[0] = x;
        out[1] = y;
        out[2] = z;
        out[3] = .098 - .052 * t;
        out[4] = 1 - .54 * t;
        out[5] = .69 - .56 * t;
        out[6] = .13 - .09 * t;
        out[7] = .88;
    }

    /** kind: 1 furnace core, 2 hive will_core. Output xyz,size,rgb,alpha. */
    public static double[] sample(int kind, int mask, double tick, int index, boolean awakening) {
        double[] out = new double[8];
        sample(kind, mask, tick, index, awakening, out);
        return out;
    }

    static void sample(int kind, int mask, double tick, int index, boolean awakening, double[] out) {
        if (kind == 1) {
            coal(tick, index, out);
            return;
        }
        double speed = mask == 0 ? .055 : .11 + (Integer.bitCount(mask) * .025);
        double a = tick * speed + index * 2.399963229728653;
        double pulse = .5 + .5 * Math.sin(tick * .19 + index);
        double radius = 1.45;
        if (awakening) radius *= .3 + .7 * pulse;
        if ((mask & 1) != 0) radius *= .5 + .5 * pulse;
        if ((mask & 8) != 0) radius *= 1 + .65 * pulse;
        double x = Math.cos(a) * radius;
        double y = centerY(kind) + Math.sin(a * 2) * .42;
        double z = centerZ(kind) + Math.sin(a) * radius;
        if ((mask & 1) != 0) y += pulse * 2.5;
        if ((mask & 6) != 0) {
            y += pulse;
            z -= pulse * .8;
        }
        double r = .72 + .17 * pulse;
        double scale = (awakening ? .12 : .075) + (mask != 0 ? .045 : 0) + pulse * .025;
        out[0] = x;
        out[1] = y;
        out[2] = z;
        out[3] = scale;
        out[4] = r;
        out[5] = .18 + .14 * pulse;
        out[6] = 1;
        out[7] = awakening ? .82 : mask == 0 ? .5 : .76;
    }
}
