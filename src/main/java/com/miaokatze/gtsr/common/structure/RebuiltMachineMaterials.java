// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.block.Block;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.miaokatze.gtsr.common.blocks.BlocksGTSR;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.util.CasingTier;

/** Shared voltage cabinet and stable StructureLib material codes for the rebuilt machines. */
public final class RebuiltMachineMaterials {

    public static final int STEEL = 1;
    public static final int TITANIUM = 2;
    public static final int TUNGSTEN_STEEL = 3;
    public static final int ALUMINIUM = 4;
    public static final int STAINLESS_STEEL = 5;

    private RebuiltMachineMaterials() {}

    /** Ascending steam material rank. The channel codes preserve existing blueprints and saves. */
    public static int materialRank(int material) {
        return switch (material) {
            case STEEL -> 2;
            case ALUMINIUM -> 3;
            case STAINLESS_STEEL -> 4;
            case TITANIUM -> 5;
            case TUNGSTEN_STEEL -> 6;
            default -> 0;
        };
    }

    public static List<Pair<Block, Integer>> voltageChoices() {
        List<Pair<Block, Integer>> choices = new ArrayList<>();
        for (Pair<Block, Integer> casing : CasingTier.getCasingList())
            if (voltageTier(casing.getLeft(), casing.getRight()) != null) choices.add(casing);
        return choices;
    }

    public static Integer voltageTier(Block block, int meta) {
        Integer tier = CasingTier.getCasingBlockTier(block, meta);
        // GT's casing tiers include ULV as 1; recipe voltage tiers include ULV as 0.
        return tier != null && tier >= 2 && tier <= 13 ? tier - 1 : null;
    }

    public static List<Pair<Block, Integer>> shellChoices() {
        return ImmutableList.of(
            Pair.of(GregTechAPI.sBlockCasings2, 0),
            Pair.of(GregTechAPI.sBlockCasings4, 2),
            Pair.of(GregTechAPI.sBlockCasings4, 0),
            Pair.of(GregTechAPI.sBlockCasings2, 1),
            Pair.of(GregTechAPI.sBlockCasings4, 1));
    }

    public static Integer shellTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 0) return STEEL;
        if (block == GregTechAPI.sBlockCasings4 && meta == 2) return TITANIUM;
        if (block == GregTechAPI.sBlockCasings4 && meta == 0) return TUNGSTEN_STEEL;
        if (block == GregTechAPI.sBlockCasings2 && meta == 1) return ALUMINIUM;
        if (block == GregTechAPI.sBlockCasings4 && meta == 1) return STAINLESS_STEEL;
        return null;
    }

    public static List<Pair<Block, Integer>> pipeChoices() {
        return ImmutableList.of(
            Pair.of(GregTechAPI.sBlockCasings2, 13),
            Pair.of(GregTechAPI.sBlockCasings2, 14),
            Pair.of(GregTechAPI.sBlockCasings2, 15),
            Pair.of(BlocksGTSR.aluminiumPipeCasing, 0),
            Pair.of(BlocksGTSR.stainlessSteelPipeCasing, 0));
    }

    public static Integer pipeTier(Block block, int meta) {
        if (meta == 0 && block == BlocksGTSR.aluminiumPipeCasing) return ALUMINIUM;
        if (meta == 0 && block == BlocksGTSR.stainlessSteelPipeCasing) return STAINLESS_STEEL;
        return block == GregTechAPI.sBlockCasings2 && meta >= 13 && meta <= 15 ? meta - 12 : null;
    }

    public static List<Pair<Block, Integer>> frameChoices() {
        return ImmutableList.of(
            Pair.of(GregTechAPI.sBlockFrames, Materials.Steel.mMetaItemSubID),
            Pair.of(GregTechAPI.sBlockFrames, Materials.Titanium.mMetaItemSubID),
            Pair.of(GregTechAPI.sBlockFrames, Materials.TungstenSteel.mMetaItemSubID),
            Pair.of(GregTechAPI.sBlockFrames, Materials.Aluminium.mMetaItemSubID),
            Pair.of(GregTechAPI.sBlockFrames, Materials.StainlessSteel.mMetaItemSubID));
    }

    public static Integer frameTier(Block block, int meta) {
        if (block != GregTechAPI.sBlockFrames) return null;
        if (meta == Materials.Steel.mMetaItemSubID) return STEEL;
        if (meta == Materials.Titanium.mMetaItemSubID) return TITANIUM;
        if (meta == Materials.TungstenSteel.mMetaItemSubID) return TUNGSTEN_STEEL;
        if (meta == Materials.Aluminium.mMetaItemSubID) return ALUMINIUM;
        if (meta == Materials.StainlessSteel.mMetaItemSubID) return STAINLESS_STEEL;
        return null;
    }

    public static List<Pair<Block, Integer>> gearChoices() {
        return ImmutableList.of(
            Pair.of(GregTechAPI.sBlockCasings2, 3),
            Pair.of(GregTechAPI.sBlockCasings2, 4),
            Pair.of(BlocksGTSR.tungstenSteelGearbox, 0),
            Pair.of(BlocksGTSR.aluminiumGearbox, 0),
            Pair.of(BlocksGTSR.stainlessSteelGearbox, 0));
    }

    public static Integer gearTier(Block block, int meta) {
        if (meta == 0 && block == BlocksGTSR.tungstenSteelGearbox) return TUNGSTEN_STEEL;
        if (meta == 0 && block == BlocksGTSR.aluminiumGearbox) return ALUMINIUM;
        if (meta == 0 && block == BlocksGTSR.stainlessSteelGearbox) return STAINLESS_STEEL;
        return block == GregTechAPI.sBlockCasings2 && meta >= 3 && meta <= 4 ? meta - 2 : null;
    }
}
