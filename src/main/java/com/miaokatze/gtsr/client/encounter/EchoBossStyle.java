// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

/** Stable asset identities, independent of append-only wire enum positions. */
public final class EchoBossStyle {

    private static final Map<String, ResourceLocation> FRAMES = new HashMap<>();

    static {
        for (String code : new String[] { "di-02", "di-05", "di-08", "di-10", "di-13", "dc-02", "dc-08", "do-02",
            "do-01" }) FRAMES.put(code, new ResourceLocation("gtsr", "textures/gui/" + code + "_boss_frame.png"));
        FRAMES.put("dc-10", new ResourceLocation("gtsr", "textures/gui/silent_king_frame.png"));
    }

    private EchoBossStyle() {}

    public static int palette(String code) {
        if ("di-02".equals(code)) return 0xB57456;
        if ("di-05".equals(code)) return 0x84B49B;
        if ("di-08".equals(code)) return 0xB9ADC8;
        if ("di-10".equals(code)) return 0xC9BD80;
        if ("di-13".equals(code)) return 0x68A6C1;
        if ("dc-02".equals(code)) return 0xC96535;
        if ("dc-10".equals(code)) return 0x9166AB;
        if ("do-01".equals(code)) return 0x248FC0;
        if ("do-02".equals(code)) return 0xB73755;
        if ("dc-08".equals(code)) return 0x84A362;
        // Added DI identities share a neutral purple-steel frame until a dedicated asset exists.
        return 0xB9ADC8;
    }

    static String name(String code, boolean major) {
        String name = StatCollector.translateToLocal("echo.name." + code);
        return major ? name : "(" + StatCollector.translateToLocal("echo.name.prefix") + ") " + name;
    }

    public static ResourceLocation frame(String code) {
        return FRAMES.getOrDefault(code, FRAMES.get("di-10"));
    }
}
