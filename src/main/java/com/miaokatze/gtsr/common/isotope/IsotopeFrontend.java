// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.isotope;

import java.math.BigDecimal;
import java.util.Locale;

import net.minecraft.client.gui.Gui;
import net.minecraft.util.StatCollector;

import com.gtnewhorizons.modularui.api.drawable.IDrawable;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.GTValues;
import gregtech.api.recipe.BasicUIPropertiesBuilder;
import gregtech.api.recipe.NEIRecipePropertiesBuilder;
import gregtech.api.recipe.RecipeMapFrontend;
import gregtech.api.recipe.maps.FluidOnlyFrontend;
import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipeConstants;
import gregtech.nei.RecipeDisplayInfo;

public final class IsotopeFrontend {

    private IsotopeFrontend() {}

    // Exact five-by-seven p from the workbench. The ring and tracks are GoodGenerator's own texture.
    static final IDrawable PROTON_GLYPH = new IDrawable() {

        @Override
        @SideOnly(Side.CLIENT)
        public void draw(float x, float y, float width, float height, float partialTicks) {
            int left = (int) x, top = (int) y;
            int ink = 0xFFA7A4A4;
            Gui.drawRect(left, top, left + 5, top + 7, 0xFFF8F4F4);
            Gui.drawRect(left, top, left + 1, top + 7, ink);
            Gui.drawRect(left + 1, top + 1, left + 2, top + 2, ink);
            Gui.drawRect(left + 2, top, left + 4, top + 1, ink);
            Gui.drawRect(left + 4, top + 1, left + 5, top + 4, ink);
            Gui.drawRect(left + 1, top + 4, left + 4, top + 5, ink);
        }
    };

    static RecipeMapFrontend source(BasicUIPropertiesBuilder ui, NEIRecipePropertiesBuilder nei, Beam beam) {
        return new RecipeMapFrontend(ui, nei) {

            @Override
            public void drawDescription(RecipeDisplayInfo info) {
                int range = IsotopeRecipes.range(info.recipe);
                int low = range % 10000, high = range / 10000;
                String tier = GTValues.VN[beam.firstTier + beam.band(high)];
                info.drawText(text(beam == Beam.PROTON ? "proton.range" : "activation.range", low, high));
                info.drawText(text("activation.power", grouped(info.recipe.mEUt), tier));
                info.drawText(text("activation.duration", seconds(info.recipe.mDuration)));
                info.drawText(
                    text(
                        "activation.supply",
                        beam.supply(low, 1)
                            .getLocalizedName(),
                        beam.ratePerSecond(low)));
                drawReaction(info);
            }
        };
    }

    static RecipeMapFrontend decay(BasicUIPropertiesBuilder ui, NEIRecipePropertiesBuilder nei) {
        return new RecipeMapFrontend(ui, nei) {

            @Override
            public void drawDescription(RecipeDisplayInfo info) {
                drawDecay(info);
            }
        };
    }

    public static void drawDecay(RecipeDisplayInfo info) {
        info.drawText(
            text(
                "decay.half_life",
                info.recipe.getMetadataOrDefault(GTRecipeConstants.HALF_LIFE, 0d)
                    .intValue()));
        info.drawText(text(info.recipe.mFluidInputs.length == 0 ? "decay.dust" : "decay.fluid"));
        drawReaction(info);
    }

    public static void drawReaction(RecipeDisplayInfo info) {
        var reaction = IsotopeRecipes.REACTIONS.get(info.recipe);
        if (reaction == null) return;
        if (reaction.type != null) info.drawText(typeLabel(info.recipe));
        for (String part : reaction.formula.split(" / ")) info.drawText(text("formula", localize(part)));
    }

    public static String typeLabel(GTRecipe recipe) {
        String type = IsotopeRecipes.REACTIONS.get(recipe).type;
        String key = switch (type) {
            case "连续中子俘获" -> "chain_n";
            case "同位素混合" -> "mix";
            case "亚稳态稳定化" -> "stabilize";
            case "核熔合与电子俘获" -> "fusion_ec";
            case "碳-14与中子俘获" -> "c14_n";
            case "α粒子与中子俘获" -> "alpha_n";
            case "光致裂变与β衰变" -> "photo_fission";
            case "氚核与中子俘获" -> "tritium_n";
            case "中子活化" -> "n_activation";
            case "熔合蒸发反应" -> "evaporation";
            case "锂-6辐射俘获" -> "li6";
            case "氦-3与质子俘获" -> "he3_p";
            case "激光着色" -> "laser_color";
            case "铍-10与中子俘获" -> "be10_n";
            case "氦-6与中子俘获" -> "he6_n";
            case "激光诱导相变" -> "laser_phase";
            case "锂-7辐射俘获" -> "li7";
            case "双α俘获" -> "double_alpha";
            case "氧-16辐射俘获" -> "o16";
            case "玻璃掺锗" -> "ge_glass";
            case "辐照色心形成" -> "color_centers";
            case "光致α发射" -> "photo_alpha";
            case "连续质子俘获" -> "p_chain";
            case "辐射α俘获" -> "radiative_alpha";
            case "质子非弹性散射" -> "proton_inelastic";
            case "快中子非弹性散射" -> "neutron_inelastic";
            case "中子俘获" -> "capture";
            case "β⁻ 衰变" -> "beta";
            case "质子轰击净反应" -> "bombardment";
            case "电子俘获" -> "ec";
            case "连续俘获净反应" -> "chain";
            case "质子置换" -> "exchange";
            case "双中子发射" -> "two_n";
            case "质子敲出" -> "knockout";
            case "α 粒子发射" -> "alpha";
            case "裂变衰变净反应" -> "fission";
            case "亚稳态激发" -> "isomer";
            case "中子裂解" -> "split";
            case "中子敲出" -> "n_knockout";
            case "质子俘获" -> "p_capture";
            case "β⁻ 净反应" -> "net_beta";
            case "质子发射" -> "proton";
            case "电子俘获净反应" -> "net_ec";
            case "同质异能跃迁" -> "transition";
            case "β⁺ 衰变" -> "positron";
            case "倍增裂解净反应" -> "multiply";
            case "双靶净反应" -> "dual";
            case "中子俘获与 β⁻ 净反应" -> "capture_beta";
            case "α 衰变" -> "alpha_decay";
            case "质子散裂净反应" -> "p_spall";
            case "(n,α) 核反应" -> "n_alpha";
            case "(p,n) 电荷交换" -> "pn_charge_exchange";
            case "(p,α) 核反应" -> "p_alpha";
            case "γ 退激" -> "gamma_deexcitation";
            case "中子俘获-β⁻衰变" -> "ncapture_beta";
            case "中子诱发裂变" -> "n_induced_fission";
            case "同质异能退激" -> "isomer_deexcitation";
            case "级联衰变" -> "cascade_decay";
            case "质子散裂反应" -> "p_spallation";
            case "超重核熔合" -> "superheavy_fusion";
            case "辐射质子俘获" -> "radiative_p_capture";
            default -> null;
        };
        return text("type", key != null ? text("reaction." + key) : type);
    }

    public static String formulaLabel(GTRecipe recipe) {
        return text("formula", localize(IsotopeRecipes.REACTIONS.get(recipe).formula));
    }

    private static String localize(String formula) {
        return formula.replace("临界态", text("critical"))
            .replace("合金原料 + 冷却液", text("alloy"))
            .replace(" 锭", text("ingots"))
            .replace(" + ", "+")
            .replace(" → ", "→");
    }

    static RecipeMapFrontend reactor(BasicUIPropertiesBuilder ui, NEIRecipePropertiesBuilder nei) {
        return new FluidOnlyFrontend(ui, nei) {

            @Override
            public void drawDescription(RecipeDisplayInfo info) {
                long steam = info.recipe.getMetadataOrDefault(ReactorRecipes.BASE_STEAM, 0L);
                info.drawText(text("fluid_reactor.cycle", seconds(info.recipe.mDuration)));
                info.drawText(text("fluid_reactor.multiplier", info.recipe.mSpecialValue));
                info.drawText(text("fluid_reactor.steam", grouped(steam)));
            }
        };
    }

    private static String text(String key, Object... args) {
        return StatCollector.translateToLocalFormatted("gtsr.recipe." + key, args);
    }

    private static String grouped(long value) {
        return String.format(Locale.US, "%,d", value);
    }

    private static String seconds(int ticks) {
        return BigDecimal.valueOf(ticks * 5L, 2)
            .stripTrailingZeros()
            .toPlainString();
    }
}
