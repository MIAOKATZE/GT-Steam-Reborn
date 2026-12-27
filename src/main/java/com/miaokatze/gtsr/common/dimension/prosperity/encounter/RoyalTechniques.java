// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;

/** Timelines indexed by the original watched slot. One set of coordinates drives contact, tiles and the crown. */
public final class RoyalTechniques {

    private static final int[] PHASE = { 0, 1, 1, 3, 1, 2, 3, 3, 2, 4, 4, 0, 2 };
    private static final int[] LENGTH = { 0, 87, 109, 195, 94, 163, 193, 159, RoyalGravity.END + 1, 241,
        RoyalGravity.VERDICT_END + 1, 0, 198 };
    private static final int[] BEATS = { 0, 1, 1, 1, 1, 3, 7, 1, 2, 1, 5, 0, 1 };
    private static final double[] TEETH = { -7, -4.7, -2.4, 0, 2.4, 4.7, 7 };
    private static final double[] DEPTH = { 0, 2, -1, 0, 2, -1, 0 };
    public static final int SEATS = 50;
    public static final int WAKE = 40;
    public static final double REPEL = 7;
    // The centre leaves the raised hand at tick 54. Its origin follows the throne, even for an off-axis target.
    public static final double WELL_RIGHT = 3.871, WELL_HEIGHT = 8.958, WELL_FRONT = 4.492;

    public static double wellX(float throneYaw) {
        double a = Math.toRadians(throneYaw);
        return WELL_RIGHT * Math.cos(a) - WELL_FRONT * Math.sin(a);
    }

    public static double wellZ(float throneYaw) {
        double a = Math.toRadians(throneYaw);
        return WELL_FRONT * Math.cos(a) + WELL_RIGHT * Math.sin(a);
    }

    private RoyalTechniques() {}

    public static String clip(int slot) {
        return switch (slot) {
            case EntitySilentKing.SKILL_ECHO, EntitySilentKing.SKILL_THRONE -> "royal_shock";
            case EntitySilentKing.SKILL_PULSE, EntitySilentKing.SKILL_WELL -> "sound_vacuum";
            case EntitySilentKing.SKILL_CROWN -> "crown_gaze";
            case EntitySilentKing.SKILL_SHOCK, EntitySilentKing.SKILL_SWEEP -> "royal_sweep";
            case EntitySilentKing.SKILL_SEAL -> "seal_slash";
            case EntitySilentKing.SKILL_ORBIT, EntitySilentKing.SKILL_VERDICT -> "crown_orbit";
            case EntitySilentKing.SKILL_EDICT -> "silent_edict";
            default -> "idle";
        };
    }

    public static int phase(int slot) {
        return slot > 0 && slot < PHASE.length ? PHASE[slot] : 0;
    }

    public static int length(int slot) {
        return phase(slot) == 0 ? 0 : LENGTH[slot];
    }

    /** The guards carry the oath after waking. Only the order itself occupies the throne. */
    public static int recovery(int slot) {
        return slot == EntitySilentKing.SKILL_EDICT ? WAKE : length(slot) - 1;
    }

    public static int count(int slot) {
        return phase(slot) == 0 ? 0 : BEATS[slot];
    }

    public static int warning(int slot, int beat) {
        return switch (slot) {
            case EntitySilentKing.SKILL_SEAL -> 16 + 12 * beat;
            case EntitySilentKing.SKILL_THRONE -> beat == 0 ? 0 : RoyalGravity.FIRST;
            case EntitySilentKing.SKILL_VERDICT -> RoyalGravity.warning(beat);
            default -> 0;
        };
    }

    public static int impact(int slot, int beat) {
        return switch (slot) {
            case EntitySilentKing.SKILL_ECHO -> 40;
            case EntitySilentKing.SKILL_PULSE -> 42;
            case EntitySilentKing.SKILL_CROWN -> 124;
            case EntitySilentKing.SKILL_SHOCK -> 32;
            case EntitySilentKing.SKILL_SWEEP -> 64 + 22 * beat;
            case EntitySilentKing.SKILL_SEAL -> 60 + 12 * beat;
            case EntitySilentKing.SKILL_ORBIT -> 58;
            case EntitySilentKing.SKILL_THRONE -> RoyalGravity.contact(beat);
            case EntitySilentKing.SKILL_EDICT -> WAKE;
            case EntitySilentKing.SKILL_VERDICT -> RoyalGravity.verdict(beat);
            case EntitySilentKing.SKILL_WELL -> 54;
            default -> 0;
        };
    }

    /** Inclusive last active tick. The edict's visual cue ends independently of its death-gated shield. */
    public static int end(int slot, int beat) {
        return switch (slot) {
            case EntitySilentKing.SKILL_PULSE -> 66;
            case EntitySilentKing.SKILL_SHOCK -> 49;
            case EntitySilentKing.SKILL_ORBIT -> 96;
            case EntitySilentKing.SKILL_EDICT -> 199;
            case EntitySilentKing.SKILL_WELL -> 137;
            default -> impact(slot, beat);
        };
    }

    public static int amount(int slot, int beat) {
        return switch (slot) {
            case EntitySilentKing.SKILL_ECHO -> 26;
            case EntitySilentKing.SKILL_CROWN -> 54;
            case EntitySilentKing.SKILL_SWEEP -> 28;
            case EntitySilentKing.SKILL_SEAL -> 22;
            case EntitySilentKing.SKILL_ORBIT -> 34;
            case EntitySilentKing.SKILL_THRONE, EntitySilentKing.SKILL_VERDICT -> RoyalGravity.amount(slot, beat);
            default -> 0;
        };
    }

    public static boolean drift(int slot) {
        return slot == EntitySilentKing.SKILL_PULSE || slot == EntitySilentKing.SKILL_SHOCK
            || slot == EntitySilentKing.SKILL_WELL;
    }

    public static boolean physical(int slot, int beat) {
        return slot == EntitySilentKing.SKILL_ORBIT || slot == EntitySilentKing.SKILL_SEAL
            || slot == EntitySilentKing.SKILL_VERDICT && beat != 3;
    }

    public static double toothX(int tooth) {
        return TEETH[tooth];
    }

    public static double toothZ(int tooth) {
        return DEPTH[tooth];
    }

    public static double wheelX(double tick) {
        return Math.max(-10, Math.min(10, (tick - 77) * (20D / 38)));
    }

    /** World +Z from king to mark puts the left aisle at world -X. Heading = atan2(dz,dx). */
    public static CombatGeometry mark(int slot, int beat, double x, double y, double z, double heading, int tick) {
        double dx = Math.cos(heading), dz = Math.sin(heading);
        return switch (slot) {
            case EntitySilentKing.SKILL_ECHO -> disk(x, y, z, 4.5);
            case EntitySilentKing.SKILL_PULSE -> RoyalGravity.lane(x, y, z, heading, 0, 3, 11);
            case EntitySilentKing.SKILL_CROWN -> disk(x, y, z, 5.75);
            case EntitySilentKing.SKILL_SHOCK -> disk(x, y, z, REPEL);
            case EntitySilentKing.SKILL_SWEEP -> {
                double shift = (beat - 1) * 6;
                yield RoyalGravity.lane(x + dx * shift, y, z + dz * shift, heading, 0, 2, 9);
            }
            case EntitySilentKing.SKILL_SEAL -> disk(
                x + dx * DEPTH[beat] + dz * TEETH[beat],
                y,
                z + dz * DEPTH[beat] - dx * TEETH[beat],
                1.8);
            case EntitySilentKing.SKILL_ORBIT -> disk(x + dz * wheelX(tick), y, z - dx * wheelX(tick), 3.25);
            case EntitySilentKing.SKILL_EDICT -> disk(x, y, z, 5);
            case EntitySilentKing.SKILL_WELL -> disk(x - dx - 3 * dz, y, z - dz + 3 * dx, 7);
            case EntitySilentKing.SKILL_THRONE, EntitySilentKing.SKILL_VERDICT -> RoyalGravity
                .mark(slot, beat, x, y, z, heading);
            default -> throw new IllegalArgumentException("Unknown royal slot " + slot);
        };
    }

    private static CombatGeometry disk(double x, double y, double z, double radius) {
        return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, radius, 0);
    }

    /** Two staggered rows per aisle, in the same order as the actual kneeling soldiers. */
    public static double seatX(int seat) {
        return ((seat & 1) == 0 ? -1 : 1) * (13.62 + (seat >> 1 & 1) * 2.19);
    }

    public static double seatZ(int seat) {
        return .5 + (seat >> 1) * .845;
    }

    public static int salute(int seat) {
        return (int) Math.round((seat >> 2) * 1.52 + (seat >> 1 & 1) * 2.1);
    }
}
