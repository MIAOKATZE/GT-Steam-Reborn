// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import net.minecraft.util.StatCollector;

import gregtech.api.util.MultiblockTooltipBuilder;

/** Standard GT tooltips with operating rules specific to each released machine. */
public final class CriticalTooltips {

    private CriticalTooltips() {}

    public static MultiblockTooltipBuilder create(CriticalMachineKind preset) {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        if (preset == null || CriticalMachineState.supportsV2Kind(preset)) {
            v2Structure(tt, preset);
        } else {
            legacyStructure(tt);
        }
        return tt.toolTipFinisher();
    }

    public static String solarMediumFlow(CriticalSolarPolicy.Entry entry) {
        return String.format(java.util.Locale.ROOT, "%,d", (long) entry.litresPerSecond);
    }

    /** The fixed preset A example must also render before Forge has populated the server fuel maps. */
    public static CriticalChemicalBlends.Result blendExample(int benzene) {
        CriticalChemicalBlends.Recipe recipe = CriticalChemicalBlends.defaults(0);
        recipe.parts[3] = benzene;
        // Relative GTNH heat values for methane, phenol, naphthenic acid and benzene, in preset order.
        return CriticalChemicalModel.calculate(recipe, new long[] { 104, 288, 80, 360 }, new int[] { 1, 1, 0, 1 });
    }

    private static void v2Structure(MultiblockTooltipBuilder tt, CriticalMachineKind preset) {
        tt.beginStructureBlock(112, 180, 112, false)
            .addController(tr(preset == null ? "v2.loom_controller" : "v2.main_controller"))
            .addStructureInfo(tr("tooltip.native.structure.region"))
            .addStructureInfo(tr("tooltip.native.structure.base"))
            .addInputBus(tr("v2.ports"))
            .addInputHatch(tr("v2.ports"))
            .addOutputBus(tr("v2.ports"))
            .addOutputHatch(tr("v2.ports"))
            .addEnergyHatch(tr("v2.ports"));
        if (preset == null) {
            tt.addStructureInfo(tr("tooltip.native.structure.loom_ports"));
        } else {
            tt.addStructureInfo(tr("tooltip.native.structure.main_ports"))
                .addStructureInfo(tr("tooltip.native.structure.main_ports_span"));
        }
        tt.addStructureInfo(tr("tooltip.physical_inputs"))
            .addStructureInfo(tr("tooltip.native.structure.hatches"));
    }

    private static void legacyStructure(MultiblockTooltipBuilder tt) {
        tt.beginStructureBlock(80, 162, 80, false)
            .addController(tr("tooltip.controller"))
            .addInputBus(tr("tooltip.ports"))
            .addInputHatch(tr("tooltip.ports"))
            .addOutputHatch(tr("tooltip.ports"))
            .addEnergyHatch(tr("tooltip.ports"))
            .addStructureInfo(tr("tooltip.loom_bounds"))
            .addStructureInfo(tr("tooltip.loom_hatches"))
            .addStructureInfo(tr("tooltip.bounds"))
            .addStructureInfo(tr("tooltip.material"))
            .addStructureInfo(tr("tooltip.hatches"))
            .addStructureInfo(tr("tooltip.loom_energy"))
            .addStructureInfo(tr("tooltip.physical_inputs"))
            .addStructureInfo(tr("tooltip.port_hint"));
    }

    private static String tr(String key) {
        return StatCollector.translateToLocal("gtsr.critical." + key);
    }
}
