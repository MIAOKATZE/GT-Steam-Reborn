// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.weapons;

import net.minecraft.util.Vec3;

import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponReload;

/** Rigid feed motion in the receiver's coordinates. Detached parts are visual only, never inventory entities. */
final class FeedMotion {

    final WeaponKind kind;
    final boolean wheel, fromWheel, heavy, launcher, rack;
    final int duration, seat, release, fetch;
    final float tick, open, latch;

    FeedMotion(WeaponKind kind, int mode, boolean swap, int duration, float elapsed) {
        this.kind = kind;
        wheel = WeaponReload.wheel(kind, mode);
        heavy = kind == WeaponKind.T20;
        launcher = kind == WeaponKind.QLZ04;
        fromWheel = launcher && wheel != swap;
        rack = launcher ? wheel : duration == kind.reloadTicks;
        this.duration = duration;
        tick = elapsed;
        seat = WeaponReload.seat(kind, duration);
        release = heavy ? 20 : launcher ? (wheel ? 12 : 10) : 17;
        fetch = heavy ? 28 : launcher ? (wheel ? 18 : 15) : 24;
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
        if (!rack) return 0;
        return (heavy ? .162F : .128F)
            * (step(tick, duration - 12, duration - 7) - step(tick, duration - 7, duration - 4));
    }

    /** The old magazine moves clear of the guide before the hand lets go. Gravity and spin then take over. */
    Vec3 outgoing() {
        if (tick >= release + 10) return null;
        float clear = step(tick, launcher ? 4 : open, release);
        double flight = Math.max(0, tick - release);
        Vec3 releasePoint = clearFeed(clear, fromWheel);
        return Vec3.createVectorHelper(
            releasePoint.xCoord - (heavy ? .043 : .068) * flight,
            releasePoint.yCoord + .026 * flight - .028 * flight * flight,
            releasePoint.zCoord - .034 * flight);
    }

    // The complete wheel and cradle move as one. Clear the receiver before raising either feed.
    private Vec3 clearFeed(float clear, boolean drum) {
        return Vec3.createVectorHelper(
            (drum ? -.66 : launcher ? -.56 : heavy ? -.54 : -.50) * clear,
            (drum ? .24 : launcher ? .215 : heavy ? .18 : .19) * step(clear, launcher ? .78F : .62F, 1),
            (launcher ? 0 : -.09) * clear);
    }

    float tumble() {
        return Math.max(0, tick - release) * (fromWheel ? -16 : heavy ? 10 : launcher ? 21 : 15);
    }

    /** Bring a different part from below the elbow. Level it before the last straight slide. */
    Vec3 incoming() {
        if (tick < fetch) return null;
        float lift = step(tick, fetch, seat - (heavy ? 6 : 5));
        float push = step(tick, seat - 4, seat);
        return mix(stowed(), clearFeed(1 - push, wheel), lift);
    }

    /** Preview a filled replacement until the server reports what the selected pack actually supplied. */
    int replacementRounds(Snapshot state) {
        if (!launcher) return state.reloadDuration - state.reloadTicks >= seat ? state.magazine
            : Math.min(kind.capacity, Math.max(0, state.reserve - state.magazine));
        if (!wheel) return 1;
        if (state.reloadDuration - state.reloadTicks >= seat) return state.magazine;
        int capacity = WeaponMode.capacity(kind, state.mode);
        return Math.min(capacity, state.magazine + Math.min(capacity, state.reserve));
    }

    private Vec3 stowed() {
        return Vec3.createVectorHelper(launcher ? -.76 : heavy ? -.74 : -.70, -.96, .075);
    }

    float cant() {
        return (wheel ? -32 : heavy ? -12 : launcher ? 23 : -19) * (1 - step(tick, fetch, seat - 4));
    }

    private Vec3 boxGrip(Vec3 delta, boolean drum, float angle) {
        if (launcher) {
            double x = drum ? -.253 : -.158;
            double roll = Math.toRadians(angle);
            return delta.addVector(x * Math.cos(roll), WeaponMotion.DRUM_Y + x * Math.sin(roll), .13);
        }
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
        if (tick <= 0 || tick >= duration) return rest;
        if (!launcher && tick < open) return mix(rest, gripCover(), step(tick, 0, 3));
        if (tick <= release) {
            Vec3 grip = boxGrip(outgoing(), fromWheel, 0);
            return launcher ? mix(rest, grip, step(tick, 0, 4)) : mix(gripCover(), grip, step(tick, open, open + 3));
        }
        if (tick < fetch) {
            Vec3 last = boxGrip(clearFeed(1, fromWheel), fromWheel, 0);
            Vec3 first = boxGrip(stowed(), wheel, cant());
            return mix(last, first, step(tick, release, fetch));
        }
        Vec3 grip = boxGrip(incoming(), wheel, cant());
        if (tick <= seat) return grip;
        float caught = launcher ? seat + 2 : latch - 2;
        Vec3 shut = launcher ? grip.addVector(0, -.082, 0) : gripCover();
        if (tick <= caught) return mix(grip, shut, step(tick, seat, seat + (launcher ? 2 : 4)));
        if (!rack) return mix(shut, rest, step(tick, caught, duration));
        Vec3 slide = Vec3.createVectorHelper(launcher ? -.28 : heavy ? -.257 : -.263, -.028, .421 + bolt());
        if (tick <= duration - 4) return mix(shut, slide, step(tick, caught, duration - 9));
        return mix(slide, rest, step(tick, duration - 4, duration));
    }

    private static Vec3 mix(Vec3 from, Vec3 to, float weight) {
        return from.addVector(
            (to.xCoord - from.xCoord) * weight,
            (to.yCoord - from.yCoord) * weight,
            (to.zCoord - from.zCoord) * weight);
    }
}
