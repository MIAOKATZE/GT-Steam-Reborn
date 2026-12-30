// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.tooltip;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.util.Arrays;
import java.util.List;

import net.minecraft.util.EnumChatFormatting;

import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipChart;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipTable;

/** Fixed reviewed six-fuel examples, including the exact visible fields and chart alignment. */
public final class MegaTurbineTooltipContract {

    public static void main(String[] args) {
        long[][] expected = { { 2293760, 8454144, 9397862, 22727884, 66650112, 66650112 },
            { 5898240, 20840448, 22727884, 53320089, 152961024, 229441536 },
            { 7208960, 24772608, 26660044, 61184409, 172621824, 431554560 },
            { 2949120, 10420224, 11363942, 26660044, 76480512, 76480512 },
            { 7208960, 24772608, 26660044, 61184409, 172621824, 258932736 },
            { 8519680, 28704768, 30592204, 69048729, 192282624, 480706560 } };
        int[] savings = { 20, 28, 34, 39, 44, 44 };
        for (int fuel = 0; fuel < expected.length; fuel++) {
            List<GTSRMegaTurbineTooltip.Stage> stages = GTSRMegaTurbineTooltip
                .stages(GTSRMegaTurbineTooltip.FUELS[fuel]);
            require(
                stages.get(0)
                    .materialTier() == RebuiltMachineMaterials.STEEL,
                "all six types start on steel");
            for (int i = 0; i < stages.size(); i++) {
                require(stages.get(i).total == expected[fuel][i], "reviewed exact EU/t, fuel=" + fuel + ", stage=" + i);
                require(stages.get(i).saving == savings[i], "singularity replaces rather than stacks savings");
                require(
                    stages.get(i)
                        .materialTier()
                        == (i < 2 ? RebuiltMachineMaterials.STEEL : RebuiltMachineMaterials.TUNGSTEN_STEEL),
                    "only the third upgrade step changes material");
            }
            for (boolean detail : new boolean[] { false, true }) {
                TooltipChart chart = GTSRMegaTurbineTooltip.chart(fuel, detail);
                require(chart.kind == TooltipChart.Kind.BARS && chart.maximum == 480706560, "shared bar scale");
                require(
                    chart.table.rows()
                        .size() == 6
                        && chart.table.headers()
                            .size() == (detail ? 4 : 5),
                    "all visible fields");
                require(
                    chart.table.measurementRows()
                        .size() >= 36,
                    "widths include all fuel variants");
                for (int column = 0; column < chart.table.headers()
                    .size(); column++)
                    require(chart.table.alignment(column) == TooltipTable.Alignment.LEFT, "reviewed left alignment");
                for (int i = 0; i < 6; i++) {
                    require(chart.value(0, i) == expected[fuel][i], "bars show total, never delta");
                    require(
                        chart.previous(i) == (detail || i == 0 ? expected[fuel][i] : expected[fuel][i - 1]),
                        "cyan baseline and common gain segment");
                    List<String> row = chart.table.rows()
                        .get(i);
                    require(plain(row.get(2)).equals(savings[i] + "%"), "savings visible next to efficiency and power");
                    require(
                        row.get(3)
                            .contains("A LuV") == detail,
                        "amps only on detailed total power");
                    if (!detail) require(
                        !row.get(4)
                            .contains("A LuV"),
                        "gain retains EU/t units");
                }
            }
        }
        require(
            GTSRMegaTurbineTooltip.reading(2293760, true, false)
                .equals("2,293,760 (70 A LuV)"),
            "detailed power units");
        require(
            GTSRMegaTurbineTooltip.reading(6160384, false, true)
                .equals("+6,160,384"),
            "signed increment");
        List<List<String>> effects = GTSRMegaTurbineTooltip.effects()
            .rows();
        require(effects.size() == 12, "three controls, five materials and four upgrades");
        String[][] materialBonuses = { { "0", "0" }, { "+3", "+1" }, { "+7", "+2" }, { "+12", "+3" }, { "+24", "+6" } };
        for (int i = 0; i < materialBonuses.length; i++) {
            require(
                effects.get(i + 3)
                    .subList(2, 4)
                    .equals(Arrays.asList(materialBonuses[i])),
                "material effects in progression order");
        }
        List<List<String>> fuels = GTSRMegaTurbineTooltip
            .fuelEffects(Arrays.asList("Steam", "Superheated", "Supercritical", "Dense", "Dense SH", "Dense SC"))
            .rows();
        String[][] fuelStats = { { "×0.5", "0.5", "150%" }, { "×1", "1", "200%" }, { "×1", "1", "250%" },
            { "×0.5", "500", "200%" }, { "×1", "1000", "250%" }, { "×1", "1000", "300%" } };
        require(fuels.size() == fuelStats.length, "all six steam fuels in the detailed table");
        for (int i = 0; i < fuelStats.length; i++) {
            require(
                fuels.get(i)
                    .subList(1, 4)
                    .equals(Arrays.asList(fuelStats[i])),
                "fuel formula inputs in table");
        }
        System.out.println(
            "PASS mega tooltip: six fuels on steel, five material effects, six cumulative stages, shared scale and widths");
    }

    private static String plain(String text) {
        return EnumChatFormatting.getTextWithoutFormattingCodes(text);
    }

}
