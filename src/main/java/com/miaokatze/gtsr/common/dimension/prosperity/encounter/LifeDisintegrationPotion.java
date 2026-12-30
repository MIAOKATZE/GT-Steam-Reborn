// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
