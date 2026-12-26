// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

/** Server payment contacts and both cameras share the same clock. All values in ticks. */
public final class WeaponReload {

    public static final int FIRST = 14, STEP = 7, CLOSE = 9;

    private WeaponReload() {}

    public static boolean wheel(WeaponKind kind, int mode) {
        return kind == WeaponKind.QLZ04 && mode == WeaponMode.DRUM;
    }

    /** On a box-to-wheel mode change, clear the box before exposing the first empty chamber. */
    public static int prefix(int mode, boolean swap) {
        return swap && mode == WeaponMode.DRUM ? 16 : 0;
    }

    public static int duration(WeaponKind kind, int mode, int loaded, int available) {
        if (available <= 0) return 0;
        if (kind == WeaponKind.QLZ04) {
            int count = Math.min(available, WeaponMode.capacity(kind, mode) - loaded);
            if (count <= 0) return 0;
            if (mode == WeaponMode.DRUM) return FIRST + (count - 1) * STEP + CLOSE;
            return loaded > 0 ? 36 : kind.reloadTicks;
        }
        if (kind == WeaponKind.LM12) return loaded > 0 ? 50 : kind.reloadTicks;
        if (kind == WeaponKind.T20) return loaded > 0 ? 56 : kind.reloadTicks;
        return 0;
    }

    public static int seat(WeaponKind kind, int duration) {
        if (kind == WeaponKind.LM12) return 36;
        if (kind == WeaponKind.T20) return 43;
        return duration == WeaponKind.QLZ04.reloadTicks ? 31 : 26;
    }

    public static boolean contact(WeaponKind kind, int mode, int duration, int elapsed) {
        if (duration <= 0) return false;
        if (!wheel(kind, mode)) return elapsed == seat(kind, duration);
        return elapsed >= FIRST && elapsed <= duration - CLOSE && (elapsed - FIRST) % STEP == 0;
    }
}
