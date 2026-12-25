// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DO-01 server ticks. A beat can cut more than one plane, but only passes sentence once. */
public final class CourtClock {

    public static final int FREEZE = 6, AFTER = 14;
    private static final int[][] BEATS = { {}, { 64 }, { 50, 72 }, { 44, 60, 76 }, { 52, 58, 64, 70, 76 }, { 52, 80 },
        { 56, 80 }, { 48, 62, 76, 90 }, { 60, 80, 100 } };
    private static final int[] END = { 0, 84, 92, 96, 96, 100, 100, 110, 120 };

    // Chase until a sprint can still clear the half-width, then brake. A cross needs a diagonal escape.
    private static final int[][] BRAKE = { {}, { 29 }, { 43, 18 }, { 34, 34, 34 }, { 18, 18, 18, 18, 18 }, { 23, 27 },
        { 18, 29 }, { 18, 18, 18, 18 }, { 47, 18, 34, 34 } };

    private CourtClock() {}

    public static int count(int skill) {
        return skill > 0 && skill < BEATS.length ? BEATS[skill].length : -1;
    }

    public static int zones(int skill) {
        return skill == 8 ? 4 : count(skill);
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    public static int contact(int skill, int beat) {
        return beat >= 0 && beat < count(skill) ? BEATS[skill][beat] : -1;
    }

    /** The crossing blades of the verdict are zones 2 and 3 of the same final beat. */
    public static int beat(int skill, int zone) {
        if (zone < 0 || zone >= zones(skill)) return -1;
        return skill == 8 && zone == 3 ? 2 : zone;
    }

    public static int zoneContact(int skill, int zone) {
        return contact(skill, beat(skill, zone));
    }

    public static int brake(int skill, int zone) {
        int at = zoneContact(skill, zone);
        return at < 0 ? -1 : at - BRAKE[skill][zone];
    }

    public static int freeze(int skill, int zone) {
        int at = zoneContact(skill, zone);
        return at < 0 ? -1 : at - FREEZE;
    }
}
