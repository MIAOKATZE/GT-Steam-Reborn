// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** One layer and four equal phases for the endgame encounters. */
public final class BossVitality {

    public static final int LAYER = 1000;
    public static final int FOUNDRY = 160 * LAYER;
    public static final int HIVE = 100 * LAYER;
    public static final int KING = 240 * LAYER;
    public static final int CAUSAL_OBSERVER = 500 * LAYER;
    public static final int COURT = 999 * LAYER;
    public static final int SHIFT_TICKS = 60;
    public static final float RANGED_CAP = 20F;

    public static final int ECHO_SCHEMA = 5;
    static final int KING_SCHEMA = 8;

    private BossVitality() {}

    public static int phase(float health, float maximum) {
        if (maximum <= 0 || health > maximum * .75F) return 1;
        return health > maximum * .5F ? 2 : health > maximum * .25F ? 3 : 4;
    }

    /** Equality belongs to the next phase. A single hit stops on exactly one boundary. */
    public static float floor(int phase, float maximum) {
        return (4 - Math.max(1, Math.min(4, phase))) * .25F * maximum;
    }

    public static int layers(float health, int size) {
        return (int) Math.ceil(Math.max(0, health) / (double) size);
    }

    public static float segment(float health, int size) {
        int count = layers(health, size);
        return count == 0 ? 0 : (health - (count - 1) * size) / size;
    }

    /** Round only the result so exact quarter boundaries survive a change of maximum. */
    public static float rescale(float health, float oldMax, float maximum) {
        if (!(health > 0) || !(oldMax > 0)) return 0;
        return (float) (Math.min(1D, (double) health / oldMax) * maximum);
    }

    /** King saves before v5 had an unequal first phase. Preserve progress within that phase. */
    public static float migrateKing(float oldHealth, int schema) {
        if (!(oldHealth > 0)) return 0;
        if (schema >= KING_SCHEMA) return Math.min(KING, oldHealth);
        if (schema == 7) return rescale(oldHealth, 80000, KING);
        if (schema >= 5) return rescale(oldHealth, schema == 5 ? 120000 : 240000, KING);
        float old = schema == 0 ? oldHealth * 3 : oldHealth;
        if (schema < 4) old = old > 1500 ? 2400 + (old - 1500) * .4F : old * 1.6F;
        return Math.min(KING, old > 2400 ? KING * .75F + (old - 2400) * (KING / 2400F) : old * (KING / 3200F));
    }
}
