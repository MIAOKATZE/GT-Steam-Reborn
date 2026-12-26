// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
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

    // The handle runs along Z at y=.34. Keep the palm above the charging rail even during a belt change.
    static final double FIST_HALF = .111;

    static Vec3 handleWrist(Vec3 grip) {
        return grip.addVector(.136, .014, 0);
    }

    static Vec3 knuckles(Vec3 grip) {
        return grip.addVector(-.094, .014, 0);
    }

    /**
     * The server already sends a receipt for every loading tick. Use the model's own contact times
     * on that stream. Late observers never replay a removed belt and a cancelled reload has no tail.
     * Seating a cartridge is mechanical. Only effect 2 confirms the actual inventory transaction.
     */
    static String handling(Snapshot before, Snapshot now) {
        if (before == null || before.kind != now.kind || before.mode != now.mode || before.shotSerial != now.shotSerial)
            return null;
        // The last round starts an automatic reload before its drum tooth reaches the stop.
        if (now.kind == WeaponKind.QLZ04.id && now.mode == WeaponMode.DRUM && now.shotAge == 3 && before.shotAge < 3)
            return "drum_stop";
        if (now.reloadTicks <= 0) return null;
        if (now.reloadTicks >= before.reloadTicks || now.reloadDuration != before.reloadDuration) return null;
        int duration = now.reloadDuration, tick = duration - now.reloadTicks;
        if (now.kind == WeaponKind.T20.id || now.kind == WeaponKind.LM12.id) {
            if (tick == Math.round(OPEN * duration)) return "magazine_reload";
            if (tick == Math.round(OUT * duration)) return "feed_out";
            if (tick == duration / 2) return "feed_guide";
            if (tick == Math.round(IN * duration)) return "feed_seat";
            if (tick == Math.round(SHUT * duration)) return "drum_stop";
            if (tick == Math.round(PULL * duration)) return "feed_guide";
        } else if (now.kind == WeaponKind.QLZ04.id) {
            if (tick == Math.round(TAKE * duration)) return "magazine_reload";
            if (tick == Math.round(.34F * duration)) return "feed_out";
            if (tick == Math.round(.53F * duration)) return "feed_guide";
            if (tick == Math.round(SEAT * duration)) return "feed_seat";
        } else if (now.kind == WeaponKind.SINGULARITY.id) {
            if (tick == 12) return "magazine_reload";
            if (tick == 42) return "feed_guide";
            if (tick == 62) return "feed_seat";
            if (tick == 75) return "drum_stop";
        }
        return null;
    }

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

    private static float withdrawal(float reload) {
        return phase(reload, OUT, .42F) - phase(reload, .50F, IN);
    }

    /** The links and case are two rigid OBJ groups. The tail remains inside the hopper during the exchange. */
    static Vec3 hopper(float reload) {
        float travel = withdrawal(reload);
        float dip = phase(travel, .38F, 1);
        return Vec3.createVectorHelper(-.74 * travel, -.046 * phase(travel, 0, .22F) - .26 * dip, -.155 * dip);
    }

    static Vec3 feedOffset(WeaponKind kind, float reload) {
        if (kind == WeaponKind.QLZ04) return WeaponPose.attachmentOffset(kind, "magazine", transfer(reload));
        if (reload <= OUT || reload >= IN) return Vec3.createVectorHelper(0, 0, -.1);
        // Both imported belts are authored .1 aft. Lift the top link before drawing the box clear.
        float slack = phase(withdrawal(reload), 0, .12F);
        return hopper(reload).addVector(-.018 * slack, .024 * slack, -.1);
    }

    static Vec3 support(WeaponKind kind) {
        // Fixed lower receiver faces, clear of the LM12 rotor, T20 sled and QLZ wheel.
        return switch (kind) {
            case LM12 -> Vec3.createVectorHelper(-.157, -.105, -.271);
            case T20 -> Vec3.createVectorHelper(-.139, -.110, -.228);
            case QLZ04 -> Vec3.createVectorHelper(-.165, -.107, -.205);
            case SINGULARITY -> Vec3.createVectorHelper(-.143, -.110, -.182);
            case CONTAINMENT -> Vec3.createVectorHelper(-.156, -.095, -.184);
        };
    }

    static Vec3 singleHand(float reload, float remote) {
        Vec3 body = WeaponPose.singularityReloadBody(reload);
        Vec3 rest = support(WeaponKind.SINGULARITY).addVector(0, 0, body.zCoord);
        if (reload > 0 && reload < .80F) {
            Vec3 slide = WeaponPose.singularityReloadBarrel(reload);
            Vec3 core = SingularityModel.intakeOffset(reload)
                .addVector(-.146 + slide.xCoord, .076875 + slide.yCoord, -.74 + body.zCoord + slide.zCoord);
            rest = mix(rest, core, phase(reload, 0, .12F) - phase(reload, .62F, .80F));
        }
        // The remote lock lasts 50 ticks, but the palm is free to catch the moving cartridge after the impulse.
        if (remote <= 0 || remote >= .48F) return rest;
        return mix(rest, WeaponPose.remoteHand(remote), phase(remote, 0, .18F) - phase(remote, .27F, .48F));
    }

    static float cellReach(float age) {
        return phase(age, 0, 2) - phase(age, 12, 15);
    }

    static Vec3 cellHand(float age) {
        Vec3 rest = support(WeaponKind.CONTAINMENT);
        if (age >= 15) return rest;
        Vec3 palm = ContainmentModel.cellOffset(ContainmentModel.cellTravel(age))
            .addVector(-.314, -.040, .157);
        return mix(rest, palm, cellReach(age));
    }

    private static Vec3 mix(Vec3 a, Vec3 b, float weight) {
        return a
            .addVector((b.xCoord - a.xCoord) * weight, (b.yCoord - a.yCoord) * weight, (b.zCoord - a.zCoord) * weight);
    }

    static Vec3 feedHand(WeaponKind kind, boolean drum, float reload) {
        boolean launcher = kind == WeaponKind.QLZ04, heavy = kind == WeaponKind.T20;
        Vec3 rest = support(kind);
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
