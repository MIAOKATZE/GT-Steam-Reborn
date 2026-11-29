// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.compat.gtnl;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

import cpw.mods.fml.relauncher.FMLInjectionData;

/** The Mixin plugin reads the same file before controller classes are transformed. */
public final class GTNLCompatibilityConfig {

    private GTNLCompatibilityConfig() {}

    public static boolean enhancement(Configuration configuration) {
        return configuration
            .get(
                Configuration.CATEGORY_GENERAL,
                "gtnlEnhancement",
                false,
                "启用GTNL蒸汽机增强：真实足额过热供汽时叠加4倍耗汽/4倍速度，并启用GTSR冷却仓。默认关闭，修改后重启。")
            .setRequiresMcRestart(true)
            .getBoolean(false);
    }

    public static boolean pipeless(Configuration configuration) {
        return configuration
            .get(
                Configuration.CATEGORY_GENERAL,
                "gtnlPipelessSteam",
                false,
                "允许兼容的GTSR机器选装GTNL两档无管供汽仓和排气口。仅接入蒸汽和过热蒸汽；默认关闭，修改后重启。")
            .setRequiresMcRestart(true)
            .getBoolean(false);
    }

    public static Configuration startupConfiguration() {
        File gameDirectory = (File) FMLInjectionData.data()[6];
        File configurationDirectory = new File(gameDirectory, "config");
        File current = new File(configurationDirectory, "gtsr/gtsr.cfg");
        File legacy = new File(configurationDirectory, "gtsr.cfg");
        if (!current.exists() && !legacy.exists()) return new Configuration();
        Configuration configuration = new Configuration(!current.exists() && legacy.exists() ? legacy : current);
        configuration.load();
        return configuration;
    }
}
