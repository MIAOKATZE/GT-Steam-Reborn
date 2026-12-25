// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DC-02 cast ticks. Simultaneous footprints share a beat. Optional beats keep their original index. */
public final class FoundryClock {

    public static final int LOCK = 8, CHARGE_STEPS = 24, EXPOSED = 55;
    public static final double CHARGE_STEP = .65, SHOULDER = 5.5;

    private static final int[][] CONTACTS = { {}, { 40, 54, 62, 76 }, { 30 }, { 40, 56, 72, 82 }, { 40, 56, 72 },
        { 40, 60, 80 }, { 36, 54, 72, 86 }, { 50, 70, 90, 104 }, { 30, 45, 60, 75, 90 }, { 30, 45, 60, 76, 91 },
        { 36, 50, 66, 82, 98, 112 } };
    private static final int[] END = { 0, 84, 74, 84, 84, 84, 96, 112, 104, 104, 128 };

    private FoundryClock() {}

    /** Zero-based beat. Skill 1 beat 1 is the distant aftershock. Skill 2 starts its sweep on beat 0. */
    public static int contact(int skill, int beat) {
        if (skill < 1 || skill >= CONTACTS.length || beat < 0 || beat >= CONTACTS[skill].length) return -1;
        return CONTACTS[skill][beat];
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }
}
