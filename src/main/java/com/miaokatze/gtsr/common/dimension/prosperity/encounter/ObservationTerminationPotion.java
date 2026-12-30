// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The Observer's terminal cut temporarily limits surviving players to half a heart. */
public final class ObservationTerminationPotion extends PlayerHealthPotion {

    public static final int DURATION_TICKS = 30 * 20;
    private static ObservationTerminationPotion instance;

    private ObservationTerminationPotion(int id) {
        super(id, 0xB486E9, "potion.gtsr.observationTermination", DURATION_TICKS);
        setIconIndex(0, 0);
    }

    public static ObservationTerminationPotion register(int id) {
        return instance = register(instance, id, "observationTerminationId", ObservationTerminationPotion::new);
    }

    public static ObservationTerminationPotion instance() {
        return instance;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getStatusIconIndex() {
        com.miaokatze.gtsr.client.encounter.ObservationTerminationIcon.bind();
        return 0;
    }
}
