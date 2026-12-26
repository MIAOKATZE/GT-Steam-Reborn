// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DC-02 cast ticks. Simultaneous footprints share a beat. Optional beats keep their original index. */
public final class FoundryClock {

    public static final int LOCK = 8, SUNDER = 11, CHARGE_STEPS = 30, EXPOSED = 55;
    public static final int EMBER_TICKS = 3, EMBER_INTERVAL = 20, EMBER_DAMAGE = 4;
    public static final double CHARGE_STEP = .6, SHOULDER = 3.5, BACK = 1.5, FRONT = 4.5;
    public static final double TRAVEL = CHARGE_STEPS * CHARGE_STEP;

    private static final int[][] CONTACTS = { {}, { 40 }, { 40 }, { 40, 56, 72, 82 }, { 40, 56, 72 }, { 40, 60, 80 },
        { 36, 54, 72, 86 }, { 50, 70, 90, 104 }, { 30, 45, 60, 75, 90 }, { 30, 45, 60, 76, 91 },
        { 36, 50, 66, 82, 98, 112 }, { 108 } };
    private static final int[] END = { 0, 87, 126, 84, 84, 84, 96, 112, 104, 104, 128, 193 };

    private FoundryClock() {}

    /** The first shoulder sample is stationary at tick 40. The thirtieth step ends the sweep at tick 70. */
    public static int contact(int skill, int beat) {
        if (skill < 1 || skill >= CONTACTS.length || beat < 0 || beat >= CONTACTS[skill].length) return -1;
        return CONTACTS[skill][beat];
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    static CombatGeometry hammer(double x, double y, double z, double dx, double dz) {
        return new CombatGeometry(CombatGeometry.CIRCLE, x + 9 * dx, y, z + 9 * dz, 0, 0, 3.6, 0);
    }

    static CombatGeometry sunder(double x, double y, double z, double dx, double dz) {
        return new CombatGeometry(CombatGeometry.LINE, x - 3 * dx, y, z - 3 * dz, x + 27 * dx, z + 27 * dz, 4.5, 0);
    }

    /** Travel is zero for a single 7x3 contact and clipped to the passable distance for its full warning. */
    public static CombatGeometry shoulder(double x, double y, double z, double dx, double dz, double travel) {
        double front = FRONT + travel;
        return new CombatGeometry(
            CombatGeometry.LINE,
            x + BACK * dx,
            y,
            z + BACK * dz,
            x + front * dx,
            z + front * dz,
            SHOULDER,
            0);
    }
}
