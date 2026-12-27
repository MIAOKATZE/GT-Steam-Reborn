// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

/** The cast holds the body until end (exclusive). A coating has its own lifetime, independent of the cast. */
public final class ObserverClock {

    public static final int EXPOSURE = 1, SKIP = 2, NEGATIVE = 3, BLADE = 4, CINDER = 5, VOLLEY = 6, IMPLOSION = 7,
        GAZE = 8, REVERSE = 9, ECLIPSE = 10, LANCE = 11;
    public static final int WOUND = 48, AFTER = 12, DRAW = WOUND + AFTER, BLADE_DAMAGE = 64;
    private static final int[] FIRST = { 0, 44, 32, 36, WOUND, 60, 48, 52, 50, 40, 60, 80 };
    private static final int[] END = { 0, 89, 40, 44, 105, 117, 133, 109, 147, 48, 175, 137 };
    private static final int[] DAMAGE = { 0, 48, 0, 0, BLADE_DAMAGE, 88, 52, 112, 88, 0, 128, 160 };
    private static final String[] CLIPS = { "idle", "cognitive_erasure", "phase_excision", "mirror_echo",
        "unremembered_bolt", "projection", "projection", "phase_excision", "witness_gaze", "gravity_inversion",
        "final_erasure", "unremembered_bolt" };

    private ObserverClock() {}

    public static String clip(int skill) {
        return end(skill) > 0 ? CLIPS[skill] : CLIPS[0];
    }

    public static boolean causal(int skill) {
        return skill == BLADE || skill == CINDER || skill == IMPLOSION || skill == LANCE;
    }

    public static boolean terrain(int skill) {
        return skill == EXPOSURE || skill == VOLLEY || skill == ECLIPSE;
    }

    public static int phase(int skill) {
        if (end(skill) < 0) return -1;
        if (skill >= GAZE) return 4;
        if (skill >= VOLLEY) return 3;
        return skill == NEGATIVE || skill == CINDER ? 2 : 1;
    }

    public static int count(int skill, int phase) {
        if (end(skill) < 0 || phase < 1 || phase > 4) return -1;
        return skill == VOLLEY ? 3 : skill == EXPOSURE || skill == ECLIPSE ? 2 : 1;
    }

    public static int contact(int skill, int beat) {
        if (beat < 0 || beat >= count(skill, 4)) return -1;
        return skill == ECLIPSE && beat == 1 ? 134 : FIRST[skill] + 22 * beat;
    }

    public static int lock(int skill, int beat) {
        int at = contact(skill, beat);
        return at < 0 ? -1 : beat == 0 ? 0 : at - (skill == VOLLEY ? 32 : 22);
    }

    public static int amount(int skill, int beat) {
        if (contact(skill, beat) < 0) return -1;
        if (beat == 0) return DAMAGE[skill];
        if (skill == EXPOSURE) return 24;
        if (skill == ECLIPSE) return 36;
        return beat == 1 ? 56 : 64;
    }

    public static int last(int skill) {
        return through(skill, count(skill, 4) - 1);
    }

    public static int through(int skill, int beat) {
        if (beat != 0) return contact(skill, beat);
        return switch (skill) {
            case SKIP -> 631;
            case NEGATIVE -> 115;
            case GAZE -> 98;
            case REVERSE -> 339;
            case ECLIPSE -> 112;
            default -> contact(skill, 0);
        };
    }

    public static int lifetime(int skill) {
        return end(skill) > 0 ? last(skill) - contact(skill, 0) + 1 : 0;
    }

    public static int cooldown(int skill) {
        return skill == SKIP ? 2400 : skill == REVERSE ? 1200 : 0;
    }

    public static int end(int skill) {
        return skill > 0 && skill < END.length ? END[skill] : -1;
    }
}
