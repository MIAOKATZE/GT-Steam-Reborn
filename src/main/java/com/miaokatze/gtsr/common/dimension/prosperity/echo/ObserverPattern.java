// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/**
 * One immutable, oriented ground plane per observation. X is across the sightline, Z points away from the eye.
 * World-space bearing is kept in the signal, so later gaze, target motion and camera rotation cannot move the field.
 */
public final class ObserverPattern {

    public static final double APERTURE = 5, HALF_WIDTH = 1, HALF_LENGTH = 3, GAZE_MIN = 10, GAZE_MAX = 25,
        HALF_GAZE = 8, HALF_LEAF = 12, DEPTH = 5;
    private static final double EPS = 1e-7;

    private ObserverPattern() {}

    public static double column(int beat, int index) {
        return 6 * (index - 2) + (beat == 1 ? 3 : 0);
    }

    private static double progress(int skill, double tick) {
        double start = ObserverClock.contact(skill, 0);
        return Math.max(0, Math.min(1, (tick - start) / (ObserverClock.last(skill) - start)));
    }

    public static double sweep(double tick) {
        return -60 + 120 * progress(ObserverClock.GAZE, tick);
    }

    public static double outer(double tick) {
        return 24 - 12 * progress(ObserverClock.ECLIPSE, tick);
    }

    /** Inclusive boundary at each active tick. In particular, no union with the previous tick's blade or ray. */
    public static boolean contains(int skill, int tick, double across, double along) {
        if (tick < ObserverClock.contact(skill, 0) || tick > ObserverClock.last(skill)) return false;
        if (skill == ObserverClock.VOLLEY) {
            if (Math.abs(along) > HALF_LENGTH + EPS) return false;
            for (int beat = 0; beat < 3; beat++) {
                if (tick != ObserverClock.contact(skill, beat)) continue;
                for (int i = 0; i < 5; i++) if (Math.abs(across - column(beat, i)) <= HALF_WIDTH + EPS) return true;
            }
            return false;
        }
        double r2 = across * across + along * along;
        if (skill == ObserverClock.EXPOSURE) return r2 <= APERTURE * APERTURE + EPS;
        double degrees = Math.toDegrees(Math.atan2(across, along));
        if (skill == ObserverClock.GAZE) return r2 >= GAZE_MIN * GAZE_MIN - EPS && r2 <= GAZE_MAX * GAZE_MAX + EPS
            && Math.abs(degrees - sweep(tick)) <= HALF_GAZE + EPS;
        if (skill != ObserverClock.ECLIPSE) return false;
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
