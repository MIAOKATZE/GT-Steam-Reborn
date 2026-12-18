// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.turbine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.enums.HatchElement.OutputHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;

import java.util.List;

import net.minecraft.init.Blocks;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.ITierConverter;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.machine.MTEHeavySteamTurbine;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualDefinition;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTUtility;

/** Every structural material shares one tier accumulator; mixed bronze/steel cannot form. */
public final class HeavySteamTurbineStructureDef {

    public static final int BRONZE_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10);
    public static final int STEEL_CASING_INDEX = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
    private static IStructureDefinition<MTEHeavySteamTurbine> legacyDefinition;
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
        if (shape == null) {
            if (legacyDefinition == null) legacyDefinition = buildDefinition(null);
            return legacyDefinition;
        }
        if (currentDefinition == null) currentDefinition = buildDefinition(shape);
        return currentDefinition;
    }

    private static IStructureDefinition<MTEHeavySteamTurbine> buildDefinition(MachineShape shape) {
        IStructureElement<MTEHeavySteamTurbine> casing = material(
            OrdinarySteamMaterials::casingRank,
            OrdinarySteamMaterials.casingChoices());
        IStructureElement<MTEHeavySteamTurbine> pipe = material(
            OrdinarySteamMaterials::pipeRank,
            OrdinarySteamMaterials.pipeChoices());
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
        if (shape == null) {
            builder.addShape(
                "main",
                transpose(
                    MachineVisualDefinition.get("heavy_steam_turbine")
                        .shapeLayers()));
        } else {
            shape.addTo(
                builder,
                turbine -> turbine.mMaterialTier,
                (turbine, tier) -> turbine.mMaterialTier = tier,
                shape.glass(turbine -> turbine.mGlassTier, (turbine, tier) -> turbine.mGlassTier = tier));
        }
        return builder.addElement('B', withRedstoneHatch(casingWithHatches))
            .addElement('F', casingWithHatches)
            .addElement('H', casingWithHatches)
            .addElement('R', casing)
            .addElement('C', pipe)
            .addElement('S', pipe)
            .addElement('D', material(OrdinarySteamMaterials::gearRank, OrdinarySteamMaterials.gearChoices()))
            .addElement('E', material(OrdinarySteamMaterials::frameRank, OrdinarySteamMaterials.frameChoices()))
            .addElement('G', ofBlock(Blocks.glass, 0))
            .addElement('A', isAir())
            .build();
    }
}
