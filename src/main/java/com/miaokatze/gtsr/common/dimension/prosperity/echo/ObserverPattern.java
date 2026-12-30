// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/**
 * One immutable, oriented ground plane per observation. X is across the sightline, Z points away from the eye.
 * World-space bearing is kept in the signal, so later gaze, target motion and camera rotation cannot move the field.
 */
public final class ObserverPattern {

    public static final int COLUMNS = 9;
    public static final double APERTURE = 10, HALF_WIDTH = 2.125, HALF_LENGTH = 7.5, GAZE_MIN = 5, GAZE_MAX = 35,
        HALF_GAZE = 16, HALF_LEAF = 17, DEPTH = 9;
    private static final double EPS = 1e-7;

    private ObserverPattern() {}

    public static double column(int beat, int index) {
        return 6 * (index - COLUMNS / 2) + (beat & 1) * 3;
    }

    /** Successive rings share the frozen origin, but each has its own untouched centre. */
    public static double ringInner(int skill, int beat) {
        if (skill == ObserverClock.EXPOSURE) return beat == 1 ? 7 : 12;
        return beat == 1 ? 4 : 14;
    }

    public static double ringOuter(int skill, int beat) {
        if (skill == ObserverClock.EXPOSURE) return beat == 1 ? 16 : 23;
        return beat == 1 ? 18 : 30;
    }

    private static double progress(int skill, int beat, double tick) {
        double start = ObserverClock.contact(skill, beat);
        return Math.max(0, Math.min(1, (tick - start) / (ObserverClock.through(skill, beat) - start)));
    }

    /** Hold the far edge throughout the return warning. */
    public static double sweep(double tick) {
        return -90 + 180 * (progress(ObserverClock.GAZE, 0, tick) - progress(ObserverClock.GAZE, 1, tick));
    }

    public static double outer(double tick) {
        return 35 - 22 * progress(ObserverClock.ECLIPSE, 0, tick);
    }

    /** Inclusive boundary at each active tick. In particular, no union with the previous tick's blade or ray. */
    public static boolean contains(int skill, int tick, double across, double along) {
        if (tick < ObserverClock.contact(skill, 0) || tick > ObserverClock.last(skill)) return false;
        if (skill == ObserverClock.VOLLEY) {
            if (Math.abs(along) > HALF_LENGTH + EPS) return false;
            for (int beat = 0; beat < ObserverClock.count(skill, 4); beat++) {
                if (tick != ObserverClock.contact(skill, beat)) continue;
                for (int i = 0; i < COLUMNS; i++)
                    if (Math.abs(across - column(beat, i)) <= HALF_WIDTH + EPS) return true;
            }
            return false;
        }
        double r2 = across * across + along * along;
        double degrees = Math.toDegrees(Math.atan2(across, along));
        if (skill == ObserverClock.GAZE) {
            if (tick > ObserverClock.through(skill, 0) && tick < ObserverClock.contact(skill, 1)) return false;
            return r2 >= GAZE_MIN * GAZE_MIN - EPS && r2 <= GAZE_MAX * GAZE_MAX + EPS
                && Math.abs(degrees - sweep(tick)) <= HALF_GAZE + EPS;
        }
        if (skill != ObserverClock.EXPOSURE && skill != ObserverClock.ECLIPSE) return false;
        if (tick > ObserverClock.through(skill, 0)) {
            int beat = tick == ObserverClock.contact(skill, 1) ? 1 : 2;
            if (tick != ObserverClock.contact(skill, beat)) return false;
            double inner = ringInner(skill, beat), outer = ringOuter(skill, beat);
            return r2 >= inner * inner - EPS && r2 <= outer * outer + EPS;
        }
        if (skill == ObserverClock.EXPOSURE) return r2 <= APERTURE * APERTURE + EPS;
        double edge = outer(tick), inner = edge - DEPTH;
        return r2 >= inner * inner - EPS && r2 <= edge * edge + EPS
            && Math.abs(Math.IEEEremainder(degrees, 45)) <= HALF_LEAF + EPS;
    }

    public static boolean covers(CombatGeometry field, int skill, int tick, double x, double y, double z) {
        if (Math.abs(y - field.y) > 5) return false;
        double dx = x - field.x, dz = z - field.z;
        double fx = field.tx - field.x, fz = field.tz - field.z;
        double length = Math.hypot(fx, fz);
        if (length < .001) return false;
        return contains(skill, tick, (dx * fz - dz * fx) / length, (dx * fx + dz * fz) / length);
    }
}
