// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/**
 * One immutable, oriented ground plane per observation. X is across the sightline, Z points away from the eye.
 * World-space bearing is kept in the signal, so later gaze, target motion and camera rotation cannot move the field.
 */
public final class ObserverPattern {

    public static final int COLUMNS = 7;
    public static final double APERTURE = 8.5, HALF_WIDTH = 1.75, HALF_LENGTH = 5.5, GAZE_MIN = 6, GAZE_MAX = 31,
        HALF_GAZE = 12, HALF_LEAF = 16, DEPTH = 7;
    private static final double EPS = 1e-7;

    private ObserverPattern() {}

    public static double column(int beat, int index) {
        return 5.5 * (index - COLUMNS / 2) + (beat == 1 ? 2.75 : 0);
    }

    /** The second shutter has a safe centre. Its floor warning shares the first impact's fixed origin. */
    public static double ringInner(int skill) {
        return skill == ObserverClock.EXPOSURE ? 5.5 : 4;
    }

    public static double ringOuter(int skill) {
        return skill == ObserverClock.EXPOSURE ? 13 : 16;
    }

    private static double progress(int skill, double tick) {
        double start = ObserverClock.contact(skill, 0);
        return Math.max(0, Math.min(1, (tick - start) / (ObserverClock.through(skill, 0) - start)));
    }

    public static double sweep(double tick) {
        return -75 + 150 * progress(ObserverClock.GAZE, tick);
    }

    public static double outer(double tick) {
        return 31 - 19 * progress(ObserverClock.ECLIPSE, tick);
    }

    /** Inclusive boundary at each active tick. In particular, no union with the previous tick's blade or ray. */
    public static boolean contains(int skill, int tick, double across, double along) {
        if (tick < ObserverClock.contact(skill, 0) || tick > ObserverClock.last(skill)) return false;
        if (skill == ObserverClock.VOLLEY) {
            if (Math.abs(along) > HALF_LENGTH + EPS) return false;
            for (int beat = 0; beat < 3; beat++) {
                if (tick != ObserverClock.contact(skill, beat)) continue;
                for (int i = 0; i < COLUMNS; i++)
                    if (Math.abs(across - column(beat, i)) <= HALF_WIDTH + EPS) return true;
            }
            return false;
        }
        double r2 = across * across + along * along;
        if (tick > ObserverClock.through(skill, 0)) {
            if (tick != ObserverClock.contact(skill, 1)) return false;
            double inner = ringInner(skill), outer = ringOuter(skill);
            return r2 >= inner * inner - EPS && r2 <= outer * outer + EPS;
        }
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
