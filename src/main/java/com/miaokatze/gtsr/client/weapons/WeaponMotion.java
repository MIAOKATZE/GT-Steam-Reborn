// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;

/** Pose samples are taken from the shared reload and shot clocks, for both cameras. */
final class WeaponMotion {

    // The top marker is one pitch radius above the rotor pivot on the muzzle axis.
    static final float DRUM_X = 0, DRUM_Y = (float) (WeaponPose.localMuzzle(WeaponKind.QLZ04).yCoord - .145);
    private static final float TAKE = .13F, SEAT = .79F;

    private WeaponMotion() {}

    static float ease(float value) {
        float t = Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }

    static float transfer(float reload) {
        if (reload < .34F) return .25F * ease((reload - TAKE) / (.34F - TAKE));
        if (reload < .53F) return .25F + .4F * ease((reload - .34F) / .19F);
        return .65F + .35F * ease((reload - .53F) / (SEAT - .53F));
    }

    static float cover(float reload) {
        return -64 * (ease(reload / TAKE) - ease((reload - SEAT) / .14F));
    }

    static float bolt(float reload, float fire) {
        if (reload <= 0) return fire * .075F;
        return .122F * (ease((reload - SEAT) / .12F) - ease((reload - .91F) / .09F));
    }

    static float drum(int remaining, float age) {
        return -45 * (8 - remaining - (remaining < 8 ? 1 - ease(age / 3) : 0));
    }

    static float reach(float reload) {
        return ease(reload / TAKE) - ease((reload - SEAT) / (1 - SEAT));
    }

    static Vec3 feedHand(WeaponKind kind, boolean drum, float reload) {
        double x = kind == WeaponKind.QLZ04 ? drum ? -.19 : -.123
            : kind == WeaponKind.T20 ? -.319 : kind == WeaponKind.CONTAINMENT ? -.225 : -.277;
        double y = kind == WeaponKind.QLZ04 ? DRUM_Y : -.035;
        double z = kind == WeaponKind.QLZ04 ? .130 : .157;
        Vec3 move = WeaponPose.reloadOffset(kind, transfer(reload));
        float reach = reach(reload);
        return Vec3.createVectorHelper(
            -1.05 + (1.05 + x) * reach + move.xCoord,
            .28 + (y - .28) * reach + move.yCoord,
            .50 + (z - .50) * reach + move.zCoord);
    }
}
