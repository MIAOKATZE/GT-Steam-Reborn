// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** One layer and four equal phases for the endgame encounters. */
public final class BossVitality {

    public static final int LAYER = 1000;
    public static final int FOUNDRY = 100 * LAYER;
    public static final int HIVE = 160 * LAYER;
    public static final int KING = 240 * LAYER;
    public static final int MIMETIC = 999 * LAYER;
    public static final int COURT = 9999 * LAYER;
    public static final int SHIFT_TICKS = 60;
    public static final float RANGED_CAP = 20F;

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

    /** King saves before v5 had an unequal first phase. Preserve progress within that phase. */
    public static float migrateKing(float oldHealth, int schema) {
        if (!(oldHealth > 0)) return 0;
        if (schema >= 5) return Math.min(KING, schema == 5 ? oldHealth * 2 : oldHealth);
        float old = schema == 0 ? oldHealth * 3 : oldHealth;
        if (schema < 4) old = old > 1500 ? 2400 + (old - 1500) * .4F : old * 1.6F;
        return Math.min(KING, old > 2400 ? KING * .75F + (old - 2400) * (KING / 2400F) : old * (KING / 3200F));
    }
}
