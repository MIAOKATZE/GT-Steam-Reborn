// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DO-02 cast ticks. Each zero-based beat has one immutable footprint from lock through contact. */
public final class ObserverClock {

    public static final int AFTER = 12, LEAD = 18, STEP = 10;
    public static final int BLADE = 4, WOUND = 48, DRAW = 60, BLADE_DAMAGE = 64;
    private static final int[][] BEATS = { {}, { 30, 53 }, { 32, 46, 62 }, { 43, 66, 88 }, { WOUND }, { 38, 58, 78 },
        { 54, 78 }, { 29, 41, 53, 65, 77 }, { 29, 45, 61, 78, 98 } };
    private static final int[] END = { 0, 88, 96, 112, 105, 108, 116, 100, 120 };

    private ObserverClock() {}

    public static int count(int skill, int phase) {
        if (skill < 1 || skill >= BEATS.length || phase < 1 || phase > 4) return -1;
        if ((skill == 1 || skill == 2) && phase < 3 || skill == 3 && phase < 4) return BEATS[skill].length - 1;
        return BEATS[skill].length;
    }

    public static int contact(int skill, int beat) {
        if (skill < 1 || skill >= BEATS.length || beat < 0 || beat >= BEATS[skill].length) return -1;
        return BEATS[skill][beat];
    }

    public static int lock(int skill, int beat) {
        int at = contact(skill, beat);
        return at < 0 ? -1 : beat == 0 ? 0 : at - LEAD;
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    /** Vector from the player to the eye. Looking down alone cannot evade the gaze. */
    public static boolean facing(double dx, double dz, float yaw) {
        double radians = Math.toRadians(yaw);
        return dz * Math.cos(radians) - dx * Math.sin(radians) > 0;
    }
}
