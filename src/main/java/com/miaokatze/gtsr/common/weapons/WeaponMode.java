// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

/** Per-weapon mode IDs stored in gun NBT and frozen into each projectile. */
public final class WeaponMode {

    public static final int STANDARD = 0, ALTERNATE = 1, DRUM = 2;

    public static final int DRAW_TICKS = 16, UNSTABLE_TICKS = 60, FRAGMENTS = 30, SPIN_STEP = 2;

    public static final int LEGACY_QLZ_CAPACITY = 12;

    private WeaponMode() {}

    public static int count(WeaponKind kind) {
        return kind == WeaponKind.QLZ04 ? 3 : 2;
    }

    public static int mode(WeaponKind kind, int value) {
        return value >= 0 && value < count(kind) ? value : 0;
    }

    public static int capacity(WeaponKind kind, int mode) {
        if (kind == WeaponKind.QLZ04) return WeaponReload.wheel(kind, mode) ? 8 : 6;
        return kind == WeaponKind.SINGULARITY ? 1 : kind.capacity;
    }

    public static int interval(WeaponKind kind, int mode) {
        if (kind == WeaponKind.CONTAINMENT && mode == ALTERNATE) return 4;
        return kind == WeaponKind.QLZ04 && mode == STANDARD ? 4 : kind.interval;
    }

    public static double projectileSpeed(WeaponKind kind, int mode) {
        return kind.projectileSpeed * (kind == WeaponKind.SINGULARITY && mode == ALTERNATE ? 2 : 1);
    }

    public static double gravity(WeaponKind kind, int mode) {
        // Scaling speed and gravity together doubles range while preserving flight duration.
        return kind.gravity * (kind == WeaponKind.SINGULARITY && mode == ALTERNATE ? 2 : 1);
    }

    /** A projectile, one canister fragment or one radiation pulse. Singularity damage uses its two separate stages. */
    public static float damage(WeaponKind kind, int mode) {
        if (kind == WeaponKind.CONTAINMENT && mode == STANDARD) return 45;
        if (mode == ALTERNATE) {
            if (kind == WeaponKind.LM12) return 5;
            if (kind == WeaponKind.T20) return 22;
            if (kind == WeaponKind.QLZ04) return 4;
        }
        if (kind == WeaponKind.QLZ04 && mode == DRUM) return 48;
        return kind.damage;
    }

    public static int lm12SpinLimit(int mode) {
        return mode == ALTERNATE ? 60 : 120;
    }

    public static int lm12SpinStart(int mode) {
        return mode == ALTERNATE ? 12 : 20;
    }

    public static int lm12Interval(int spin, int mode) {
        int start = lm12SpinStart(mode);
        float fraction = Math.max(0, Math.min(1, (spin - start) / (float) (lm12SpinLimit(mode) - start)));
        return Math.round((mode == ALTERNATE ? 2 : 1) / (.125F + .875F * fraction));
    }
}
