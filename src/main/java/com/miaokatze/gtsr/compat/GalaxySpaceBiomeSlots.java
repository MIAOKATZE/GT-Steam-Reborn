// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.compat;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.BitSet;

import com.miaokatze.gtsr.main.GTSteamReborn;

import gregtech.api.enums.Mods;

/** GalaxySpace can instantiate its configured biomes after GTSR postInit. */
public final class GalaxySpaceBiomeSlots {

    private static final BitSet RESERVED = new BitSet(256);
    public static final int SPACE = readSlots();

    private GalaxySpaceBiomeSlots() {}

    public static boolean reserved(int id) {
        return id >= 0 && RESERVED.get(id);
    }

    private static int readSlots() {
        if (!Mods.GalaxySpace.isModLoaded()) return -1;
        try {
            Class<?> config = Class.forName("galaxyspace.core.config.GSConfigBiomes");
            for (Field field : config.getFields()) {
                if (field.getType() != int.class || !Modifier.isStatic(field.getModifiers())
                    || !field.getName()
                        .startsWith("ID")
                    || !field.getName()
                        .contains("Biome"))
                    continue;
                int id = field.getInt(null);
                if (id >= 0 && id < 255) RESERVED.set(id);
            }
            return config.getField("IDSpaceBiome")
                .getInt(null);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            GTSteamReborn.LOG
                .warn("[GTSR] GalaxySpace biome configuration unavailable, reserving default Space slot", unavailable);
            RESERVED.set(201);
            return 201;
        }
    }
}
