// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.util.List;

import net.minecraft.block.Block;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTUtility;

/**
 * Shared 4-tier casing family (Bronze / Steel / Titanium / Tungstensteel) and cached texture indices.
 */
public final class TieredCasingSupport {

    private static final List<Pair<Block, Integer>> CASING_FAMILY = ImmutableList.of(
        Pair.of(GregTechAPI.sBlockCasings1, 10),
        Pair.of(GregTechAPI.sBlockCasings2, 0),
        Pair.of(GregTechAPI.sBlockCasings4, 2),
        Pair.of(GregTechAPI.sBlockCasings4, 0));

    private static final int[] TIER_CASING_TEXTURE_IDS = {
        GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings1, 10),
        GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0),
        GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 2),
        GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings4, 0) };

    private TieredCasingSupport() {}

    public static List<Pair<Block, Integer>> casingFamily() {
        return CASING_FAMILY;
    }

    public static int tierCasingTextureId(int tier) {
        if (tier < 0 || tier >= TIER_CASING_TEXTURE_IDS.length) return TIER_CASING_TEXTURE_IDS[0];
        return TIER_CASING_TEXTURE_IDS[tier];
    }
}
