// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import net.minecraft.block.Block;
import net.minecraft.util.StatCollector;

import org.apache.commons.lang3.tuple.Pair;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.util.GTUtility;

/** Material ranks in the ordinary steam structures; 1 and 2 preserve the existing channel and save values. */
public final class OrdinarySteamMaterials {

    private OrdinarySteamMaterials() {}

    public static int index(int rank) {
        return rank >= 1 && rank <= 6 ? rank - 1 : 0;
    }

    public static String displayName(int rank) {
        if (rank < 1 || rank > 6) return StatCollector.translateToLocal("gtsr.gui.none");
        return Parts.MATERIALS.get(index(rank))
            .getLocalizedName();
    }

    public static int casingTexture(int rank) {
        Pair<Block, Integer> casing = casingChoices().get(index(rank));
        return GTUtility.getCasingTextureIndex(casing.getLeft(), casing.getRight());
    }

    public static List<Pair<Block, Integer>> casingChoices() {
        return Parts.CASINGS;
    }

    public static List<Pair<Block, Integer>> pipeChoices() {
        return Parts.PIPES;
    }

    public static List<Pair<Block, Integer>> gearChoices() {
        return Parts.GEARS;
    }

    public static List<Pair<Block, Integer>> fireboxChoices() {
        return Parts.FIREBOXES;
    }

    public static List<Pair<Block, Integer>> frameChoices() {
        return Parts.FRAMES;
    }

    public static Integer casingRank(Block block, int meta) {
        return rank(casingChoices(), block, meta);
    }

    public static Integer pipeRank(Block block, int meta) {
        return rank(pipeChoices(), block, meta);
    }

    public static Integer gearRank(Block block, int meta) {
        return rank(gearChoices(), block, meta);
    }

    public static Integer fireboxRank(Block block, int meta) {
        return rank(fireboxChoices(), block, meta);
    }

    public static Integer frameRank(Block block, int meta) {
        return rank(frameChoices(), block, meta);
    }

    public static Integer rank(List<Pair<Block, Integer>> choices, Block block, int meta) {
        if (block == null) return null;
        for (int index = 0; index < choices.size(); index++) {
            Pair<Block, Integer> choice = choices.get(index);
            if (choice.getLeft() == block && choice.getRight() == meta) return index + 1;
        }
        return null;
    }

    // All callers reach the part catalog after GT and GTSR block registration.
    private static final class Parts {

        private static final List<Materials> MATERIALS = tiers(
            Materials.Bronze,
            Materials.Steel,
            Materials.Aluminium,
            Materials.StainlessSteel,
            Materials.Titanium,
            Materials.TungstenSteel);
        private static final List<Pair<Block, Integer>> CASINGS = tiers(
            Pair.of(GregTechAPI.sBlockCasings1, 10),
            Pair.of(GregTechAPI.sBlockCasings2, 0),
            Pair.of(GregTechAPI.sBlockCasings2, 1),
            Pair.of(GregTechAPI.sBlockCasings4, 1),
            Pair.of(GregTechAPI.sBlockCasings4, 2),
            Pair.of(GregTechAPI.sBlockCasings4, 0));
        private static final List<Pair<Block, Integer>> PIPES = tiers(
            Pair.of(GregTechAPI.sBlockCasings2, 12),
            Pair.of(GregTechAPI.sBlockCasings2, 13),
            Pair.of(BlocksGTSR.aluminiumPipeCasing, 0),
            Pair.of(BlocksGTSR.stainlessSteelPipeCasing, 0),
            Pair.of(GregTechAPI.sBlockCasings2, 14),
            Pair.of(GregTechAPI.sBlockCasings2, 15));
        private static final List<Pair<Block, Integer>> GEARS = tiers(
            Pair.of(GregTechAPI.sBlockCasings2, 2),
            Pair.of(GregTechAPI.sBlockCasings2, 3),
            Pair.of(BlocksGTSR.aluminiumGearbox, 0),
            Pair.of(BlocksGTSR.stainlessSteelGearbox, 0),
            Pair.of(GregTechAPI.sBlockCasings2, 4),
            Pair.of(BlocksGTSR.tungstenSteelGearbox, 0));
        private static final List<Pair<Block, Integer>> FIREBOXES = tiers(
            Pair.of(GregTechAPI.sBlockCasings3, 13),
            Pair.of(GregTechAPI.sBlockCasings3, 14),
            Pair.of(BlocksGTSR.aluminiumFirebox, 0),
            Pair.of(BlocksGTSR.stainlessSteelFirebox, 0),
            Pair.of(GregTechAPI.sBlockCasings4, 3),
            Pair.of(GregTechAPI.sBlockCasings3, 15));
        private static final List<Pair<Block, Integer>> FRAMES = Collections.unmodifiableList(
            MATERIALS.stream()
                .map(material -> Pair.of((Block) GregTechAPI.sBlockFrames, material.mMetaItemSubID))
                .collect(Collectors.toList()));

        @SafeVarargs
        private static <T> List<T> tiers(T... choices) {
            return Collections.unmodifiableList(Arrays.asList(choices));
        }
    }
}
