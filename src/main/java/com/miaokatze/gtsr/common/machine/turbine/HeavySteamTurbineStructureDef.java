// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.turbine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.List;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ITierConverter;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTUtility;

/** Every structural material shares one tier accumulator; mixed bronze/steel cannot form. */
public final class HeavySteamTurbineStructureDef {

    public static final int BRONZE_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10);
    public static final int STEEL_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
    private static IStructureDefinition<MTEHeavySteamTurbine> currentDefinition;

    private HeavySteamTurbineStructureDef() {}

    private static IStructureElement<MTEHeavySteamTurbine> material(ITierConverter<Integer> lookup,
        List<Pair<net.minecraft.block.Block, Integer>> blocks) {
        return withChannel(
            "casing",
            ofBlocksTiered(
                lookup,
                blocks,
                -1,
                (machine, tier) -> machine.mMaterialTier = tier,
                machine -> machine.mMaterialTier));
    }

    public static IStructureDefinition<MTEHeavySteamTurbine> definition(MachineShape shape) {
        if (currentDefinition == null) currentDefinition = buildDefinition(shape);
        return currentDefinition;
    }

    private static IStructureDefinition<MTEHeavySteamTurbine> buildDefinition(MachineShape shape) {
        IStructureElement<MTEHeavySteamTurbine> casing = material(
            OrdinarySteamMaterials::casingRank,
            OrdinarySteamMaterials.casingChoices());
        IStructureElement<MTEHeavySteamTurbine> casingWithHatches = ofChain(
            buildHatchAdder(MTEHeavySteamTurbine.class)
                .atLeast(
                    MTEHeavySteamTurbine.DynamoElement.FUEL,
                    OutputHatch,
                    MTEHeavySteamTurbine.DynamoElement.OUTPUT)
                .casingIndex(BRONZE_CASING_INDEX)
                .hint(1)
                .build(),
            casing);
        var builder = StructureDefinition.<MTEHeavySteamTurbine>builder()
            .addChannel(
                "casing",
                1,
                OrdinarySteamMaterials.casingChoices()
                    .size());
        shape.addTo(
            builder,
            turbine -> turbine.mMaterialTier,
            (turbine, tier) -> turbine.mMaterialTier = tier,
            shape.glass(turbine -> turbine.mGlassTier, (turbine, tier) -> turbine.mGlassTier = tier));
        return builder.addElement('B', withRedstoneHatch(casingWithHatches))
            .build();
    }
}
