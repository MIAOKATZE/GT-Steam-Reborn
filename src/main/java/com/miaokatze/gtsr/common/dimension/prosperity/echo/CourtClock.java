// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** Shared DO-01 clocks. Tick zero is the announcement, END the first tick eligible for the next cast. */
public final class CourtClock {

    public static final int WARNING = 0, FREEZE = 6, AFTER = 14;
    public static final int FOLD = 4, FOLD_START = 58, FOLD_LAST = 92;
    public static final int STASIS = 11, STOP = 48, RESUME = 108, COOLDOWN = 1200, LIMIT = 10;
    public static final int FOLD_DAMAGE = 144, STASIS_DAMAGE = 180;
    private static final int[][] BEATS = { {}, { 64 }, { 50, 72 }, { 44, 60, 76 }, { FOLD_START }, { 52, 80 },
        { 56, 80 }, { 48, 62, 76, 90 }, { 60, 80, 100 }, {}, {}, { RESUME } };
    private static final int[] END = { 0, 84, 92, 96, 141, 100, 100, 110, 120, -1, -1, 168 };

    private CourtClock() {}

    public static int count(int skill) {
        return end(skill) > 0 ? BEATS[skill].length : -1;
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

    public static int freeze(int skill, int zone) {
        int at = zoneContact(skill, zone);
        return at < 0 ? -1 : skill == STASIS ? STOP : at - FREEZE;
    }

    /** Along the announced axis. Only the eight blocks centred on the moving crest are harmful. */
    public static double crease(double tick) {
        return 2 + 24 * Math.min(1, Math.max(0, (tick - FOLD_START) / (FOLD_LAST - FOLD_START)));
    }

    public static boolean folded(int tick, double along, double across) {
        return tick >= FOLD_START && tick <= FOLD_LAST && Math.abs(across) <= 7 && Math.abs(along - crease(tick)) <= 4;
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
