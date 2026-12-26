// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponReload;

/** Rigid feed motion in the receiver's coordinates. Detached parts are visual only, never inventory entities. */
final class FeedMotion {

    // Each fill turns the wheel +45 degrees, bringing this opening onto the top firing axis.
    private static final double PORT = .145 * Math.sqrt(.5);
    private static final double WHEEL_X = -.66, WHEEL_Y = .29;
    final WeaponKind kind;
    final boolean wheel, fromWheel, heavy, launcher, empty;
    final int duration, seat, release, fetch;
    final float tick, open, latch;
    final int prefix;

    FeedMotion(WeaponKind kind, int mode, boolean swap, int duration, float elapsed) {
        this.kind = kind;
        wheel = WeaponReload.wheel(kind, mode);
        fromWheel = swap && !wheel;
        heavy = kind == WeaponKind.T20;
        launcher = kind == WeaponKind.QLZ04;
        empty = duration == kind.reloadTicks;
        prefix = WeaponReload.prefix(mode, swap);
        this.duration = duration - prefix;
        tick = elapsed - prefix;
        seat = WeaponReload.seat(kind, duration);
        release = heavy ? 20 : launcher ? (empty ? 12 : 10) : 17;
        fetch = heavy ? 28 : launcher ? (empty ? 18 : 15) : 24;
        open = heavy ? 10 : 8;
        latch = heavy ? 56 : 48;
    }

    static FeedMotion sample(WeaponKind kind, Snapshot state, float progress) {
        if (state == null || state.reloadTicks <= 0 || progress >= 1) return null;
        return new FeedMotion(
            kind,
            state.mode,
            state.swappingFeed,
            state.reloadDuration,
            progress * state.reloadDuration);
    }

    private static float step(float t, float a, float b) {
        return WeaponMotion.ease((t - a) / (b - a));
    }

    float cover() {
        if (launcher) return 0;
        return -73 * (step(tick, 2, open) - step(tick, seat + 4, latch - 2));
    }

    float bolt() {
        if (!empty || wheel) return 0;
        return (heavy ? .162F : .128F)
            * (step(tick, duration - 12, duration - 7) - step(tick, duration - 7, duration - 4));
    }

    /** The old magazine moves clear of the guide before the hand lets go. Gravity and spin then take over. */
    Vec3 outgoing() {
        if (wheel && prefix == 0) return null;
        float t = tick + (wheel ? prefix : 0);
        int letGo = wheel ? 8 : release;
        if (t >= letGo + 10) return null;
        float clear = step(t, wheel ? 2 : launcher ? 4 : open, letGo);
        double flight = Math.max(0, t - letGo);
        Vec3 releasePoint = clearFeed(clear);
        return Vec3.createVectorHelper(
            releasePoint.xCoord - (heavy ? .043 : .068) * flight,
            releasePoint.yCoord + .026 * flight - .028 * flight * flight,
            releasePoint.zCoord - .034 * flight);
    }

    // Draw straight out of the guide first. Bring the loose box alongside the receiver.
    private Vec3 clearFeed(float clear) {
        return Vec3.createVectorHelper(
            (launcher ? -.56 : heavy ? -.54 : -.50) * clear,
            (launcher ? .215 : heavy ? .18 : .19) * step(clear, .62F, 1),
            (launcher ? 0 : -.09) * clear);
    }

    float tumble() {
        float free = Math.max(0, tick + (wheel ? prefix - 8 : -release));
        return free * (heavy ? 10 : launcher ? 21 : 15);
    }

    /** Bring a different part from below the elbow. Level it before the last straight slide. */
    Vec3 incoming() {
        if (wheel || tick < fetch) return null;
        float lift = step(tick, fetch, seat - (heavy ? 6 : 5));
        float push = step(tick, seat - 4, seat);
        return mix(stowed(), clearFeed(1 - push), lift);
    }

    private Vec3 stowed() {
        return Vec3.createVectorHelper(launcher ? -.76 : heavy ? -.74 : -.70, -.96, .075);
    }

    float cant() {
        return (heavy ? -12 : launcher ? 23 : -19) * (1 - step(tick, fetch, seat - 4));
    }

    /** The carrier stays between the two bearing faces. The wheel swings out laterally for access. */
    float swing() {
        return step(tick, 0, 7) - step(tick, duration - WeaponReload.CLOSE, duration - 2);
    }

    Vec3 carrier() {
        if (tick < 0) {
            float approach = step(tick, -5, 0);
            if (approach <= 0) return null;
            return Vec3.createVectorHelper(-.64 * (1 - approach), -.46 * (1 - approach), 0);
        }
        float open = swing();
        return Vec3.createVectorHelper(WHEEL_X * open, WHEEL_Y * step(open, .65F, 1), 0);
    }

    /** The visible round reaches the outside chamber on the exact server contact. */
    Vec3 round() {
        if (!wheel || tick < 7 || tick >= duration - WeaponReload.CLOSE) return null;
        float t = tick % WeaponReload.STEP;
        float reach = step(t, 1, 5);
        float slide = step(t, 5, 7);
        return Vec3.createVectorHelper(
            WHEEL_X + PORT - .39 * (1 - reach),
            WeaponMotion.DRUM_Y + WHEEL_Y + PORT - .42 * (1 - reach),
            .13 + .17 * (1 - reach) + .17 * (1 - slide));
    }

    private Vec3 boxGrip(Vec3 delta, boolean drum) {
        if (launcher) return delta.addVector(drum ? -.253 : -.158, WeaponMotion.DRUM_Y, .13);
        return delta.addVector(heavy ? -.455 : -.402, heavy ? -.172 : -.147, .143);
    }

    private Vec3 gripCover() {
        double angle = Math.toRadians(cover()), c = Math.cos(angle), s = Math.sin(angle);
        double x = heavy ? -.156 : -.124, y = heavy ? -.008 : -.014;
        // Pinch the rear lip. Reaching across the middle sends the wrist through the exposed rounds.
        return Vec3.createVectorHelper(
            -.185 + x * c - y * s,
            WeaponMotion.hinge(kind) + x * s + y * c + .043,
            heavy ? .344 : .284);
    }

    Vec3 hand() {
        Vec3 rest = WeaponMotion.support(kind);
        if (wheel) return wheelHand(rest);
        if (tick <= 0 || tick >= duration) return rest;
        if (!launcher && tick < open) return mix(rest, gripCover(), step(tick, 0, 3));
        if (tick <= release) {
            Vec3 grip = boxGrip(outgoing(), fromWheel);
            return launcher ? mix(rest, grip, step(tick, 0, 4)) : mix(gripCover(), grip, step(tick, open, open + 3));
        }
        if (tick < fetch) {
            Vec3 last = boxGrip(clearFeed(1), fromWheel);
            Vec3 first = boxGrip(stowed(), false);
            return mix(last, first, step(tick, release, fetch));
        }
        Vec3 grip = boxGrip(incoming(), false);
        if (tick <= seat) return grip;
        float caught = launcher ? seat + 2 : latch - 2;
        Vec3 shut = launcher ? grip.addVector(0, -.082, 0) : gripCover();
        if (tick <= caught) return mix(grip, shut, step(tick, seat, seat + (launcher ? 2 : 4)));
        if (!empty) return mix(shut, rest, step(tick, caught, duration));
        Vec3 slide = Vec3.createVectorHelper(launcher ? -.28 : heavy ? -.257 : -.263, -.028, .421 + bolt());
        if (tick <= duration - 4) return mix(shut, slide, step(tick, caught, duration - 9));
        return mix(slide, rest, step(tick, duration - 4, duration));
    }

    private Vec3 wheelHand(Vec3 rest) {
        if (tick < 0) {
            float t = tick + prefix;
            if (t <= 8) return mix(rest, boxGrip(outgoing(), false), step(t, 0, 2));
            Vec3 hand = boxGrip(clearFeed(1), false);
            Vec3 cradle = carrier();
            if (cradle == null)
                return mix(hand, Vec3.createVectorHelper(-.893, WeaponMotion.DRUM_Y - .46, .13), step(t, 8, 11));
            return boxGrip(cradle, true);
        }
        Vec3 grip = boxGrip(carrier(), true);
        if (tick <= 7)
            return mix(prefix > 0 ? boxGrip(Vec3.createVectorHelper(0, 0, 0), true) : rest, grip, step(tick, 0, 5));
        Vec3 shell = round();
        if (shell != null) {
            Vec3 palm = shell.addVector(-.099, -.06, .113);
            float t = tick % WeaponReload.STEP;
            Vec3 previous = Vec3
                .createVectorHelper(WHEEL_X + PORT - .099, WeaponMotion.DRUM_Y + WHEEL_Y + PORT - .06, .243);
            return mix(tick < 14 ? grip : previous, palm, step(t, 0, 1.75F));
        }
        float last = duration - WeaponReload.CLOSE;
        return mix(grip, rest, step(tick, last + 4, duration));
    }

    private static Vec3 mix(Vec3 from, Vec3 to, float weight) {
        return from.addVector(
            (to.xCoord - from.xCoord) * weight,
            (to.yCoord - from.yCoord) * weight,
            (to.zCoord - from.zCoord) * weight);
    }
}
