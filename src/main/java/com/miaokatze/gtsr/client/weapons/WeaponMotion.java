// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.gtsr.common.weapons.WeaponReload;

/** Pose samples are taken from the shared reload and shot clocks, for both cameras. */
final class WeaponMotion {

    // The top marker is one pitch radius above the rotor pivot on the muzzle axis.
    static final float DRUM_X = 0, DRUM_Y = (float) (WeaponPose.localMuzzle(WeaponKind.QLZ04).yCoord - .145);

    // Authored HE mesh points down +Z. The weapon fires down -Z and the visible primer faces the loader.
    static final float ROUND_RADIUS_SCALE = .38F, ROUND_LENGTH_SCALE = .424F, ROUND_AXIS_Y = .1053225F;

    private WeaponMotion() {}

    // The handle runs along Z at y=.34. Keep the palm above the charging rail even during a belt change.
    static final double FIST_HALF = .111;

    static Vec3 handleWrist(Vec3 grip) {
        return grip.addVector(.136, .014, 0);
    }

    static Vec3 knuckles(Vec3 grip) {
        return grip.addVector(-.094, .014, 0);
    }

    static Vec3 supportWrist(Vec3 contact) {
        return contact.addVector(-.165, 0, .07);
    }

    static Vec3 supportKnuckles(Vec3 contact) {
        return contact.addVector(.065, 0, .07);
    }

    /** No sound on a stale, cancelled or newly observed reload. */
    static String handling(Snapshot before, Snapshot now) {
        if (before == null || before.kind != now.kind || before.mode != now.mode) return null;
        if (now.kind == WeaponKind.CONTAINMENT.id) {
            float age = ContainmentModel.cellAge(now, 0);
            if (age == ContainmentModel.cellAge(before, 0)) return null;
            if (age == 2 && now.spentCell) return "feed_out";
            return age == 12 ? "containment_lock" : null;
        }
        if (before.shotSerial != now.shotSerial) return null;
        WeaponKind kind = WeaponKind.fromId(now.kind);
        if (kind == WeaponKind.QLZ04 && now.mode == WeaponMode.DRUM && now.shotAge == 3 && before.shotAge < 3)
            return "drum_stop";
        if (now.reloadTicks <= 0 || now.reloadTicks >= before.reloadTicks
            || now.reloadDuration != before.reloadDuration) return null;
        int duration = now.reloadDuration, t = duration - now.reloadTicks;
        if (WeaponReload.wheel(kind, now.mode)) {
            int prefix = WeaponReload.prefix(now.mode, now.swappingFeed);
            if (t < prefix) return t == 8 ? "feed_out" : null;
            t -= prefix;
            if (t == 5) return "magazine_reload";
            if (now.magazine > before.magazine) return "feed_seat";
            if (t >= WeaponReload.FIRST + 2 && (t - 2) % WeaponReload.STEP == 0 && now.reloadTicks >= 7)
                return "drum_stop";
            return now.reloadTicks == 3 ? "feed_guide" : null;
        }
        if (kind == WeaponKind.SINGULARITY || kind == WeaponKind.CONTAINMENT || kind == null) return null;
        FeedMotion feed = new FeedMotion(kind, now.mode, now.swappingFeed, duration, t);
        if (t == (feed.heavy ? 6 : 4)) return "magazine_reload";
        if (t == feed.release) return "feed_out";
        if (t == feed.fetch + 2) return "feed_guide";
        if (t == feed.seat) return "feed_seat";
        if (!feed.launcher && t == feed.latch - 2) return "drum_stop";
        if (feed.empty && t == duration - 7) return "feed_guide";
        if (feed.empty && t == duration - 4) return "drum_stop";
        return null;
    }

    static float ease(float value) {
        float t = Math.max(0, Math.min(1, value));
        return t * t * (3 - 2 * t);
    }

    private static float phase(float t, float a, float b) {
        return ease((t - a) / (b - a));
    }

    static float hinge(WeaponKind kind) {
        return kind == WeaponKind.T20 ? .106F : .093F;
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
        return ease(reload / .14F) - ease((reload - .78F) / .22F);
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

    static Vec3 singleHand(float remote) {
        Vec3 rest = support(WeaponKind.SINGULARITY);
        if (remote <= 0 || remote >= .48F) return rest;
        return mix(rest, WeaponPose.remoteHand(remote), phase(remote, 0, .18F) - phase(remote, .27F, .48F));
    }

    static Vec3 feedHand(WeaponKind kind, Snapshot state, float progress) {
        FeedMotion feed = FeedMotion.sample(kind, state, progress);
        return feed == null ? support(kind) : feed.hand();
    }

    static float cellReach(float age) {
        return age < 0 ? .32F * phase(age, -12, 0) : .32F + .68F * phase(age, 0, 4) - phase(age, 12, 16);
    }

    static Vec3 cellHand(float age) {
        Vec3 rest = support(WeaponKind.CONTAINMENT);
        if (age >= 16) return rest;
        Vec3 palm = ContainmentModel.incoming(age)
            .addVector(-.379, -.026, .074);
        return mix(rest, palm, phase(age, 0, 4) - phase(age, 12, 16));
    }

    private static Vec3 mix(Vec3 a, Vec3 b, float weight) {
        return a
            .addVector((b.xCoord - a.xCoord) * weight, (b.yCoord - a.yCoord) * weight, (b.zCoord - a.zCoord) * weight);
    }

}
