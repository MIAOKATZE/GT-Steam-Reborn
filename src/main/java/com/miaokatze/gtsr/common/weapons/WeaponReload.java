// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

/** Server payment contacts and both cameras share the same clock. All values in ticks. */
public final class WeaponReload {

    private WeaponReload() {}

    public static boolean wheel(WeaponKind kind, int mode) {
        return kind == WeaponKind.QLZ04 && (mode == WeaponMode.DRUM || mode == WeaponMode.ALTERNATE);
    }

    public static int duration(WeaponKind kind, int mode, int loaded, int available) {
        if (available <= 0) return 0;
        if (kind == WeaponKind.QLZ04) {
            if (loaded >= WeaponMode.capacity(kind, mode)) return 0;
            return wheel(kind, mode) ? kind.reloadTicks : 36;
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
}
