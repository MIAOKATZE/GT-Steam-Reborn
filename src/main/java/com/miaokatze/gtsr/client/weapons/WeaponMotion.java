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
    // Both belt guns use the same 50-tick loading cycle. The latch must clear before the belt moves.
    private static final float OPEN = .10F, RAISED = .20F, OUT = .26F, IN = .66F, CLOSE = .70F, SHUT = .78F;
    private static final float PULL = .84F, BACK = .90F, LOCK = .94F;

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

    private static float phase(float t, float a, float b) {
        return ease((t - a) / (b - a));
    }

    static float hinge(WeaponKind kind) {
        return kind == WeaponKind.T20 ? .106F : .093F;
    }

    static float cover(float reload) {
        return -64 * (phase(reload, OPEN, RAISED) - phase(reload, CLOSE, SHUT));
    }

    static float bolt(float reload, float fire) {
        if (reload <= 0) return fire * .075F;
        return .122F * (phase(reload, PULL, BACK) - phase(reload, BACK, LOCK));
    }

    // Return under spring pressure, well before the next 20 mm or four-tick drum shot.
    static float recoil(WeaponKind kind, float age) {
        if (kind == WeaponKind.LM12) return phase(age, 0, .24F) - phase(age, .24F, 1);
        float end = kind == WeaponKind.T20 ? 3.6F : 3;
        return phase(age, 0, .55F) - phase(age, .7F, end);
    }

    static float heat(float temperature, boolean locked) {
        float glow = phase(temperature, .12F, 1);
        return locked ? .25F + .5F * glow : .60F * glow;
    }

    static float drum(int remaining, float age) {
        return -45 * (8 - remaining - (remaining < 8 ? 1 - phase(age, .55F, 3) : 0));
    }

    static float seatDrum(int previous, int remaining, float elapsed) {
        // An empty wheel already faces the full wheel's first chamber. Use the shortest detent path.
        int steps = (remaining - previous + 12) % 8 - 4;
        return drum(remaining, 3) - 45 * steps * (1 - phase(elapsed, 0, 2));
    }

    static float reach(float reload) {
        return ease(reload / TAKE) - ease((reload - SEAT) / (1 - SEAT));
    }

    static Vec3 feedOffset(WeaponKind kind, float reload) {
        if (kind == WeaponKind.QLZ04) return WeaponPose.attachmentOffset(kind, "magazine", transfer(reload));
        // Clear the fixed hopper lip before dipping outside it. The OBJ belt is authored .1 aft.
        float travel = phase(reload, OUT, .42F) - phase(reload, .50F, IN);
        float dip = phase(travel, .48F, 1);
        return WeaponPose.attachmentOffset(kind, "belt", 0)
            .addVector(-.94 * travel, .064 * phase(travel, 0, .14F) - .32 * dip, -.18 * dip);
    }

    private static Vec3 mix(Vec3 a, Vec3 b, float weight) {
        return a
            .addVector((b.xCoord - a.xCoord) * weight, (b.yCoord - a.yCoord) * weight, (b.zCoord - a.zCoord) * weight);
    }

    static Vec3 feedHand(WeaponKind kind, boolean drum, float reload) {
        boolean launcher = kind == WeaponKind.QLZ04, heavy = kind == WeaponKind.T20;
        Vec3 rest = Vec3.createVectorHelper(heavy ? -.19 : -.225, heavy ? -.155 : -.18, -.31);
        if (reload <= 0 || reload >= 1) return rest;
        Vec3 pull = Vec3.createVectorHelper(launcher ? -.28 : heavy ? -.257 : -.263, -.028, .421 + bolt(reload, 0));
        if (reload >= PULL) return mix(pull, rest, phase(reload, LOCK, 1));
        Vec3 offset = feedOffset(kind, reload);
        if (launcher) {
            Vec3 hand = offset.addVector(drum ? -.212 : -.123, DRUM_Y, .130);
            return reload <= SEAT ? mix(rest, hand, phase(reload, 0, TAKE))
                : mix(hand, pull, phase(reload, SEAT, PULL));
        }
        Vec3 hand = offset.addVector(heavy ? -.368 : -.301, heavy ? .017 : -.009, .241);
        if (reload >= OUT && reload <= IN) return hand;
        // Follow the actual outer latch around the cover's -Z-facing hinge.
        double angle = Math.toRadians(cover(reload)), c = Math.cos(angle), s = Math.sin(angle);
        double x = heavy ? -.156 : -.124, y = heavy ? -.008 : -.014;
        Vec3 latch = Vec3.createVectorHelper(-.14 + x * c - y * s, hinge(kind) + x * s + y * c, heavy ? .129 : .150);
        if (reload < OPEN) return mix(rest, latch, phase(reload, 0, OPEN));
        if (reload < OUT) return mix(latch, hand, phase(reload, RAISED, OUT));
        if (reload < CLOSE) return mix(hand, latch, phase(reload, IN, CLOSE));
        return mix(latch, pull, phase(reload, SHUT, PULL));
    }
}
