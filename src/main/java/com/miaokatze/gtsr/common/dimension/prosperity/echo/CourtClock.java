// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import com.github.bsideup.jabel.Desugar;

/** Server and client share the same strike groups and footprints. END is the first free server tick. */
public final class CourtClock {

    public static final int GATE = 1, SPIKES = 2, BOLT = 3, FOLD = 4, BOIL = 5, BOOK = 6, FALL = 7, CROSS = 8,
        SURGE = 9, RIFT = 10, STASIS = 11, RAIN = 12, WEIGHT = 13, BOUNCE = 14, TIDE = 15;
    public static final int WARNING = 0, FREEZE = 6, AFTER = 14;
    public static final int FOLD_START = 58, FOLD_LAST = 92, FOLD_DAMAGE = 144;
    public static final int STOP = 48, RESUME = 108, COOLDOWN = 1200, LIMIT = 10, STASIS_DAMAGE = 180;
    public static final int BOIL_START = 48, INTERVAL = 20, PULSES = 8, TICK_DAMAGE = 10, WEIGHT_TICKS = 400;
    public static final int RIFT_INTERVAL = 12;
    private static final String ERASE = "boundary_erasure", PROJECT = "edict_projection", STORM = "rift_storm",
        GRAVITY = "gravity_fold";

    @Desugar
    private record Beat(int at, int last, int damage, Area[] marks) {}

    @Desugar
    private record Cast(String clip, int phase, int end, Beat... beats) {}

    private static Beat hit(int at, int damage, Area... marks) {
        return new Beat(at, at, damage, marks);
    }

    private static Beat hold(int at, int last, int damage, Area... marks) {
        return new Beat(at, last, damage, marks);
    }

    private static Area box(double x, double z, double width, double depth) {
        return cut(x, z, width, depth, 0);
    }

    private static Area cut(double x, double z, double width, double depth, double angle) {
        return new Area(x, z, width, depth, angle, 0, 0, 0);
    }

    private static Area travel(double x, double z, double width, double depth, double by) {
        return new Area(x, z, width, depth, 0, 0, 0, by);
    }

    private static Area ring(double x, double z, double inner, double radius) {
        return new Area(x, z, 0, 0, 0, inner, radius, 0);
    }

    /** Independent hit groups share five lanes. Crossing from one to the next never doubles a pulse. */
    private static Beat rain(int at, int damage) {
        Area[] lanes = new Area[5];
        for (int i = 0; i < lanes.length; ++i) lanes[i] = box((i - 2) * 8, 14, 5.5, 30);
        return hold(at, at + 11, damage, lanes);
    }

    private static Beat cross(int t, int damage, int a, int b) {
        return hit(t, damage, cut(0, 14, 3.6, 38, a), cut(0, 14, 3.6, 38, b));
    }

    // Each row is one cast. Multiple marks on a beat form a union, never independent packets or hits.
    private static final Cast[] BOOKLET = { null, new Cast(ERASE, 1, 115, hit(64, 108, box(0, 14, 40, 12))),
        new Cast(PROJECT, 1, 109, hit(62, 112, ring(0, 14, 0, 8.5))),
        new Cast(
            STORM,
            2,
            145,
            hit(60, 116, ring(0, 14, 0, 8)),
            hit(96, 128, ring(0, 14, 8, 17)),
            hit(120, 92, ring(0, 14, 0, 8))),
        new Cast(STORM, 2, 141, hold(FOLD_START, FOLD_LAST, FOLD_DAMAGE, travel(0, 2, 14, 8, 24))),
        new Cast(PROJECT, 3, 85, hold(BOIL_START, BOIL_START + INTERVAL * PULSES - 1, 0, ring(0, 0, 0, 36))),
        new Cast(GRAVITY, 3, 159, hit(90, 164, box(-14.5, 0, 21, 40), box(14.5, 0, 21, 40))),
        new Cast(GRAVITY, 3, 145, hit(80, 176, box(0, 14, 14, 14))),
        new Cast(PROJECT, 4, 171, cross(58, 100, -40, 40), cross(88, 112, 0, 90), cross(118, 132, -40, 40)),
        new Cast(
            STORM,
            4,
            185,
            hit(60, 112, ring(0, 0, 0, 16)),
            hit(98, 124, ring(0, 0, 16, 36)),
            hit(136, 152, ring(0, 0, 0, 16))),
        new Cast(
            STORM,
            4,
            301,
            hit(84, 120, ring(0, 0, 18, 36)),
            hold(148, 184, 144, box(0, 9, 8, 18)),
            hold(200, 260, 200, cut(-4, 0, 3.4, 35, 27), cut(5, 0, 3, 34, -36), cut(0, 4, 2.8, 34, 83))),
        new Cast(ERASE, 4, 168, hit(RESUME, STASIS_DAMAGE, ring(0, 14, 0, 1))),
        new Cast(STORM, 1, 138, rain(58, 104), rain(80, 68)),
        new Cast(GRAVITY, 1, 77, hold(40, 40 + WEIGHT_TICKS - 1, 0, ring(0, 0, 0, 36))),
        new Cast(
            STORM,
            2,
            173,
            hit(60, 80, ring(0, 14, 0, 7)),
            hit(82, 92, ring(-6, 14, 0, 7)),
            hit(104, 100, ring(5, 14, 0, 7)),
            hit(126, 112, ring(0, 14, 0, 7))),
        new Cast(GRAVITY, 2, 157, hold(64, 108, 144, travel(-9, 0, 22, 5, 27), travel(15, 0, 10, 5, 27))) };

    private CourtClock() {}

    public static int end(int skill) {
        return skill > 0 && skill < BOOKLET.length ? BOOKLET[skill].end : -1;
    }

    public static int phase(int skill) {
        return end(skill) > 0 ? BOOKLET[skill].phase : -1;
    }

    public static String clip(int skill) {
        return end(skill) > 0 ? BOOKLET[skill].clip : "idle";
    }

    public static int count(int skill) {
        return end(skill) > 0 ? BOOKLET[skill].beats.length : -1;
    }

    public static int zones(int skill) {
        return firstZone(skill, count(skill));
    }

    public static int firstZone(int skill, int beat) {
        if (beat < 0 || beat > count(skill)) return -1;
        int slot = 0;
        for (int i = 0; i < beat; i++) slot += BOOKLET[skill].beats[i].marks.length;
        return slot;
    }

    public static int contact(int skill, int beat) {
        return beat >= 0 && beat < count(skill) ? BOOKLET[skill].beats[beat].at : -1;
    }

    /** Real ticks spent at double speed. Stasis keeps its full warning and freeze. */
    static int quickWindup(int skill) {
        return skill == STASIS ? 0 : contact(skill, 0) / 2;
    }

    public static int through(int skill, int beat) {
        return beat >= 0 && beat < count(skill) ? BOOKLET[skill].beats[beat].last : -1;
    }

    public static int damage(int skill, int beat) {
        return beat >= 0 && beat < count(skill) ? BOOKLET[skill].beats[beat].damage : -1;
    }

    public static int beat(int skill, int zone) {
        for (int i = 0; zone >= 0 && i < count(skill); i++) {
            zone -= BOOKLET[skill].beats[i].marks.length;
            if (zone < 0) return i;
        }
        return -1;
    }

    public static Area area(int skill, int zone) {
        int beat = beat(skill, zone);
        return beat < 0 ? null : BOOKLET[skill].beats[beat].marks[zone - firstZone(skill, beat)];
    }

    public static int zoneContact(int skill, int zone) {
        return contact(skill, beat(skill, zone));
    }

    public static int freeze(int skill, int zone) {
        int at = zoneContact(skill, zone);
        return at < 0 ? -1 : skill == STASIS ? STOP : at - FREEZE;
    }

    /** Local X across the locked axis, local Z forward. Positive angles turn +Z towards +X. */
    public static final class Area {

        public final double x, z, width, depth, angle, inner, radius, travel, sin, cos;

        private Area(double x, double z, double width, double depth, double angle, double inner, double radius,
            double travel) {
            this.x = x;
            this.z = z;
            this.width = width;
            this.depth = depth;
            this.angle = angle;
            this.inner = inner;
            this.radius = radius;
            this.travel = travel;
            this.sin = Math.sin(Math.toRadians(angle));
            this.cos = Math.cos(Math.toRadians(angle));
        }

        public double at(double progress) {
            return z + travel * Math.max(0, Math.min(1, progress));
        }

        public boolean contains(double across, double along, double progress) {
            double dx = across - x, dz = along - at(progress);
            if (radius > 0) {
                double squared = dx * dx + dz * dz;
                return squared >= inner * inner - 1e-9 && squared <= radius * radius + 1e-9;
            }
            return Math.abs(dx * cos - dz * sin) <= width * .5 + 1e-9
                && Math.abs(dx * sin + dz * cos) <= depth * .5 + 1e-9;
        }

        /** Project the player's offset onto the locked axis. A moving wave needs no per-tick geometry. */
        boolean containsOffset(double dx, double dz, double fx, double fz, double progress) {
            return contains(dx * fz - dz * fx, dx * fx + dz * fz, progress);
        }
    }

    public static double progress(int skill, int beat, double tick) {
        int start = contact(skill, beat);
        return Math.min(1, Math.max(0, (tick - start) / Math.max(1, through(skill, beat) - start)));
    }

    public static double crease(double tick) {
        return area(FOLD, 0).at(progress(FOLD, 0, tick));
    }

    public static boolean folded(int tick, double along, double across) {
        return tick >= FOLD_START && tick <= FOLD_LAST
            && area(FOLD, 0).contains(across, along, progress(FOLD, 0, tick));
    }

    /** A shot can be well above the player floor. The two plaza revisions differ by a 28-block roof lift. */
    public static boolean inFlightVolume(double dx, double dy, double dz, double radius) {
        double horizontal = dx * dx + dz * dz;
        if (radius >= 48) return horizontal + dy * dy <= radius * radius;
        return dy >= -1 && dy <= (radius == 26 ? 24 : 52) && horizontal <= radius * radius;
    }

    public static boolean stopped(int age) {
        return age >= STOP && age < RESUME;
    }
}
