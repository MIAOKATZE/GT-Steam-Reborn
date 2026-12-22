// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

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
            case "临界态激发" -> "critical";
            case "质子俘获" -> "p_capture";
            case "β⁻ 净反应" -> "net_beta";
            case "质子发射" -> "proton";
            case "亚稳态增产" -> "boost";
            case "电子俘获净反应" -> "net_ec";
            case "同质异能跃迁" -> "transition";
            case "β⁺ 衰变" -> "positron";
            case "倍增裂解净反应" -> "multiply";
            case "锚晶组装" -> "anchor";
            case "双靶净反应" -> "dual";
            case "光致中子发射" -> "photo";
            case "中子俘获与 β⁻ 净反应" -> "capture_beta";
            case "α 衰变" -> "alpha_decay";
            case "质子散裂净反应" -> "p_spall";
            case "(n,α) 核反应" -> "n_alpha";
            case "(p,n) 电荷交换" -> "pn_charge_exchange";
            case "(p,α) 核反应" -> "p_alpha";
            case "γ 退激" -> "gamma_deexcitation";
            case "中子俘获-β⁻衰变" -> "ncapture_beta";
            case "中子联合活化" -> "joint_n_activation";
            case "中子诱发裂变" -> "n_induced_fission";
            case "同质异能态锁定" -> "isomer_lock";
            case "同质异能退激" -> "isomer_deexcitation";
            case "多核子熔合" -> "multinucleon_fusion";
            case "快核子俘获" -> "fast_nucleon_capture";
            case "级联衰变" -> "cascade_decay";
            case "质子散裂反应" -> "p_spallation";
            case "质子注入转化" -> "p_implant_transmute";
            case "超重核熔合" -> "superheavy_fusion";
            case "辐射质子俘获" -> "radiative_p_capture";
            case "逆β衰变中子化" -> "inv_beta_neutronize";
            default -> null;
        };
        return text("type", key != null ? text("reaction." + key) : type);
    }

    public static String formulaLabel(GTRecipe recipe) {
        return text("formula", localize(IsotopeRecipes.REACTIONS.get(recipe).formula));
    }

    private static String localize(String formula) {
        return formula.replace("3 种临界态→2 枚锚晶", text("anchor"))
            .replace("临界态", text("critical"))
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
