// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

/** Locks the surviving health of a player after an ordinary damaging boss hit. */
public final class LifeDisintegrationPotion extends PlayerHealthPotion {

    public static final int DURATION_TICKS = 60;
    private static LifeDisintegrationPotion instance;

    private LifeDisintegrationPotion(int id) {
        super(id, 0x8D243B, "potion.gtsr.lifeDisintegration", DURATION_TICKS);
        setIconIndex(2, 2);
    }

    public static LifeDisintegrationPotion register(int id) {
        return instance = register(instance, id, "lifeDisintegrationId", LifeDisintegrationPotion::new);
    }

    public static LifeDisintegrationPotion instance() {
        return instance;
    }
}
