// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponPose;
import com.miaokatze.gtsr.common.weapons.WeaponReload;

/** Pose samples are taken from the shared reload and shot clocks, for both cameras. */
final class WeaponMotion {

    // The top marker is one pitch radius above the rotor pivot on the muzzle axis.
    static final float DRUM_X = 0, DRUM_Y = (float) (WeaponPose.localMuzzle(WeaponKind.QLZ04).yCoord - .145);

    // Authored HE mesh points down +Z. The weapon fires down -Z and the visible primer faces the loader.
    static final float ROUND_RADIUS_SCALE = .38F, ROUND_LENGTH_SCALE = .424F, ROUND_AXIS_Y = .1053225F;

    private WeaponMotion() {}

    // In weapon space the two rigid arms approach from below and behind. Only the contact translates.
    static final Arm LEFT = new Arm(.72, .43, -.58, -.02, -.02, -.041);
    static final Arm RIGHT = new Arm(-.68, .67, -.32, .054, -.016, -.14);

    static final class Arm {

        static final float PIXEL = 3F / 32;
        final Vec3 x, y, z;
        private final double side, lift, back;

        Arm(double dx, double dy, double dz, double side, double lift, double front) {
            double flat = Math.sqrt(dx * dx + dz * dz);
            double length = Math.sqrt(flat * flat + dy * dy);
            y = Vec3.createVectorHelper(dx / length, dy / length, dz / length);
            x = Vec3.createVectorHelper(-dz / flat, 0, dx / flat);
            z = x.crossProduct(y);
            this.side = side;
            this.lift = lift;
            // Put the leading edge against the contact without clipping the feed during a cover lift.
            back = front + 2 * PIXEL * (Math.abs(x.zCoord) + Math.abs(z.zCoord));
        }

        Vec3 end(Vec3 contact) {
            return contact.addVector(side, lift, back);
        }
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
        if (WeaponReload.wheel(kind, now.mode) && now.shotAge == 3 && before.shotAge < 3) return "drum_stop";
        if (now.reloadTicks <= 0 || now.reloadTicks >= before.reloadTicks
            || now.reloadDuration != before.reloadDuration) return null;
        int duration = now.reloadDuration, t = duration - now.reloadTicks;
        if (kind == WeaponKind.SINGULARITY || kind == WeaponKind.CONTAINMENT || kind == null) return null;
        FeedMotion feed = new FeedMotion(kind, now.mode, now.swappingFeed, duration, t);
        if (t == (feed.heavy ? 6 : 4)) return "magazine_reload";
        if (t == feed.release) return "feed_out";
        if (t == feed.fetch + 2) return "feed_guide";
        if (t == feed.seat) return "feed_seat";
        if (!feed.launcher && t == feed.latch - 2) return "drum_stop";
        if (feed.rack && t == duration - 7) return "feed_guide";
        if (feed.rack && t == duration - 4) return "drum_stop";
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

    // Return under spring pressure before the next four-tick quick magazine shot.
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

    static float reach(float reload) {
        return ease(reload / .14F) - ease((reload - .78F) / .22F);
    }

    static Vec3 support(WeaponKind kind) {
        // Brace the outer face below the feed path, leaving the top of the box and the cartridges exposed.
        return switch (kind) {
            case LM12 -> Vec3.createVectorHelper(-.351, -.216, .028);
            case T20 -> Vec3.createVectorHelper(-.410, -.248, .048);
            case QLZ04 -> Vec3.createVectorHelper(-.194, -.213, -.034);
            case SINGULARITY -> Vec3.createVectorHelper(-.176, -.142, -.095);
            case CONTAINMENT -> Vec3.createVectorHelper(-.182, -.168, -.087);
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
