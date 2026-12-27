// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** DC-02 cast ticks and live surfaces. Local x runs across the tooling and z follows the locked bearing. */
public final class FoundryClock {

    public static final int LOCK = 8, SUNDER = 11, CHARGE_STEPS = 30, EXPOSED = 55;
    public static final int EMBER_TICKS = 3, EMBER_INTERVAL = 20, EMBER_DAMAGE = 4;
    public static final double CHARGE_STEP = .6, SHOULDER = 3.5, BACK = 1.5, FRONT = 4.5;
    public static final double TRAVEL = CHARGE_STEPS * CHARGE_STEP;

    public static final double JAW = 2.12, JAW_START = 9.4, JAW_Z = 7.8, JAW_DEPTH = 1.7;
    public static final double TOW_X = -9, TOW_Z = 6;
    public static final int HOT = 1;
    public static final int BRACE = 3, ARMOR_TICKS = 50 * 20;
    public static final int ARMOR_COOLDOWN = ARMOR_TICKS + 10 * 20;

    // Slots 2 and 3 are the shoulder (F3) and closing armour (F2) respectively.
    private static final int[] FIRST = { 0, 40, 40, 32, 42, 46, 32, 42, 46, 36, 62, 108 };
    private static final int[] LAST = { 0, 40, 70, FIRST[BRACE] + ARMOR_TICKS - 1, 63, 102, 86, 115, 100, 72, 62, 108 };
    private static final int[] END = { 0, 87, 126, 116, 114, 151, 123, 154, 155, 111, 143, 193 };

    private FoundryClock() {}

    public static String clip(int slot) {
        return switch (slot) {
            case 1 -> "seismic_impact";
            case 2, 9 -> "walk";
            case 3, 6 -> "exposed";
            case 4 -> "pincer";
            case 5, 7 -> "overload";
            case 8 -> "fault_line";
            case 10, 11 -> "terminal_quake";
            default -> "idle";
        };
    }

    /** The first shoulder sample is stationary at tick 40. The thirtieth step ends the sweep at tick 70. */
    public static int contact(int skill, int beat) {
        return skill > 0 && skill < FIRST.length && beat == 0 ? FIRST[skill] : -1;
    }

    public static int through(int skill) {
        return skill > 0 && skill < LAST.length ? LAST[skill] : -1;
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }

    /** The gauntlets are free on engagement. The short effects track can finish under the next attack. */
    public static int recovery(int skill) {
        return skill == BRACE ? FIRST[BRACE] : end(skill);
    }

    /** The steel edge advances linearly, even when the shoulder or hip winds up nonlinearly. */
    public static double progress(int skill, double tick) {
        int first = FIRST[skill];
        return Math.max(0, Math.min(1, (tick - first) / Math.max(1, LAST[skill] - first)));
    }

    public static double jaw(double tick) {
        return JAW + (JAW_START - JAW) * (1 - progress(4, tick));
    }

    public static double angle(int skill, double tick) {
        return (skill == 5 ? 58 : 100) * (2 * progress(skill, tick) - 1);
    }

    public static double halfArc(int skill) {
        return skill == 5 ? 6 : 9.5;
    }

    public static int inner(int skill) {
        return skill == 5 ? 9 : 10;
    }

    public static int outer(int skill) {
        return skill == 5 ? 24 : 16;
    }

    /** Both jaws belong to one hit. Neither the cable nor the cooling wake is a contact. */
    public static boolean covers(int skill, int tick, double across, double along) {
        if (tick < contact(skill, 0) || tick > through(skill)) return false;
        return switch (skill) {
            case 4 -> Math.abs(Math.abs(across) - jaw(tick)) <= JAW + 1E-8
                && Math.abs(along - JAW_Z) <= JAW_DEPTH + 1E-8;
            case 5, 8 -> {
                double d2 = across * across + along * along;
                yield d2 >= inner(skill) * inner(skill) - 1E-8 && d2 <= outer(skill) * outer(skill) + 1E-8
                    && Math.abs(Math.toDegrees(Math.atan2(across, along)) - angle(skill, tick))
                        <= halfArc(skill) + 1E-8;
            }
            case 7 -> Math.abs(across) <= 2 + 1E-8 && Math.abs(along - 13) <= 9 + 1E-8;
            case 10 -> Math.abs(across) <= 5.5 + 1E-8 && Math.abs(along - 8) <= 6.5 + 1E-8;
            default -> false;
        };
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
