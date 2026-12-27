// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DC-08, server cast ticks. Volley launch times are not ground contact times. */
public final class HiveClock {

    public static final int LEAD = 20, VOICES = 5, FINAL = 6, CHORUS = 10, EXPOSED = 55, CADENCE = 12;
    public static final double MOUTH_Y = 4.14534, MOUTH_FORWARD = 3.08373;
    // Clockwise, halfway between the floor ribs. The Z coordinates are a quarter turn behind X.
    private static final int[] DUCT = { 16, 12, 4, -4, -12, -16, -16, -12, -4, 4, 12, 16 };
    public static final int DUCTS = DUCT.length;
    private static final int[][] BEATS = { {}, { 40, 56, 72 }, { 40, 60 }, { 40, 60, 76 }, { 40, 56, 76 },
        { 40, 56, 76 }, { 36, 54, 72, 86 }, { 50, 70, 90 }, { 30, 45, 60, 75, 90 }, { 30, 46, 62, 78, 94 },
        { 36, 48, 60, 72, 84, 96, 108 } };
    private static final int[] END = { 0, 84, 84, 84, 84, 84, 96, 112, 104, 104, 128 };

    private HiveClock() {}

    public static int ductX(int slot) {
        return DUCT[slot];
    }

    public static int ductZ(int slot) {
        return DUCT[(slot + 9) % DUCTS];
    }

    /** Zero-based. The last mark of 3/4/5 requires phase four, that of 6 requires phase three. */
    public static int contact(int skill, int beat) {
        if (skill < 1 || skill >= BEATS.length || beat < 0 || beat >= BEATS[skill].length) return -1;
        return BEATS[skill][beat];
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    public static int volley(int skill, int phase, int step) {
        if (skill < 2 || skill > 4 || phase < 1 || phase > 4 || step < 0) return -1;
        int count = skill == 2 ? (phase >= 3 ? 3 : 2) : skill;
        return step < count ? contact(skill, 0) + CADENCE * step : -1;
    }

    /** The final point always carries sequence slot 6. Direction only has wire values 0..5. */
    public static int beat(int skill, int sequence, int direction) {
        return skill == CHORUS ? sequence & 31 : direction;
    }
}
