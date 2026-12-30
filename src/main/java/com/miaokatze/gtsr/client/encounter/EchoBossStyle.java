// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import java.util.HashMap;
import java.util.Map;

import net.minecraft.util.ResourceLocation;
import net.minecraft.util.StatCollector;

/** Stable asset identities, independent of append-only wire enum positions. */
public final class EchoBossStyle {

    private static final class Style {

        final int fill;
        final ResourceLocation frame;

        Style(int fill, ResourceLocation frame) {
            this.fill = fill;
            this.frame = frame;
        }
    }

    private static final Map<String, Style> STYLES = new HashMap<>();

    static {
        define("di-01", 0x9373BC);
        define("di-02", 0xB57456);
        define("di-04", 0x519489);
        define("di-05", 0xAE667B);
        define("di-07", 0x739660);
        define("di-08", 0xB8809A);
        define("di-10", 0xC9AD69);
        define("di-11", 0x84A954);
        define("di-12", 0x648CBE);
        define("di-13", 0x68A6C1);
        define("dc-02", 0xC96535);
        define("dc-08", 0x84A362);
        define("dc-10", 0x9166AB);
        define("do-01", 0x248FC0);
        define("do-02", 0xB73755);
    }

    private EchoBossStyle() {}

    private static void define(String code, int fill) {
        String path = "dc-10".equals(code) ? "silent_king_frame" : code + "_boss_frame";
        STYLES.put(code, new Style(fill, new ResourceLocation("gtsr", "textures/gui/" + path + ".png")));
    }

    public static int palette(String code) {
        Style style = STYLES.get(code);
        return style == null ? 0xB9ADC8 : style.fill;
    }

    static String name(String code, boolean major) {
        String name = StatCollector.translateToLocal("echo.name." + code);
        return major ? name : "(" + StatCollector.translateToLocal("echo.name.prefix") + ") " + name;
    }

    public static ResourceLocation frame(String code) {
        return STYLES.getOrDefault(code, STYLES.get("di-10")).frame;
    }
}
