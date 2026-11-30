// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.base;

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.util.StatCollector;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.miaokatze.gtsr.common.structure.RebuiltMachineMaterials;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.util.GTUtility;

public enum HubMaterial {

    BRONZE(1, "bronze", () -> GregTechAPI.sBlockCasings1, 10, 320_000_000L, 1_280_000),
    STEEL(2, "steel", () -> GregTechAPI.sBlockCasings2, 0, 1_280_000_000L, 5_120_000),
    ALUMINIUM(4, "aluminium", () -> GregTechAPI.sBlockCasings2, 1, 2_560_000_000L, 7_680_000),
    STAINLESS_STEEL(5, "stainlesssteel", () -> GregTechAPI.sBlockCasings4, 1, 5_120_000_000L, 10_240_000),
    TITANIUM(6, "titanium", () -> GregTechAPI.sBlockCasings4, 2, 10_240_000_000L, 15_360_000),
    TUNGSTEN_STEEL(3, "tungstensteel", () -> GregTechAPI.sBlockCasings4, 0, 20_480_000_000L, 20_480_000);

    // StructureLib uses the list index for hints, preserving the three original channel values.
    private static final List<HubMaterial> CHANNEL_ORDER = ImmutableList.of(
        BRONZE, STEEL, TUNGSTEN_STEEL, ALUMINIUM, STAINLESS_STEEL, TITANIUM);

    private final int channel;
    private final String displayName;
    private final Supplier<Block> casing;
    private final int casingMeta;
    private final long steamCapacity;
    private final long waterCapacity;

    HubMaterial(int channel, String displayName, Supplier<Block> casing, int casingMeta, long steamCapacity,
        long waterCapacity) {
        this.channel = channel;
        this.displayName = displayName;
        this.casing = casing;
        this.casingMeta = casingMeta;
        this.steamCapacity = steamCapacity;
        this.waterCapacity = waterCapacity;
    }

    public static List<HubMaterial> channels() {
        return CHANNEL_ORDER;
    }

    public static HubMaterial fromChannel(int channel) {
        return channel < 1 || channel > CHANNEL_ORDER.size() ? null : CHANNEL_ORDER.get(channel - 1);
    }

    public static HubMaterial fromUnit(IMetaTileEntity unit) {
        if (unit instanceof MTEMaterialHubStorageUnit materialUnit) return materialUnit.material();
        if (unit instanceof MTEHubStorageUnit) return BRONZE;
        if (unit instanceof MTEReinforcedHubStorageUnit) return STEEL;
        if (unit instanceof MTEOverpressureHubStorageUnit) return TUNGSTEN_STEEL;
        return null;
    }

    public int channel() {
        return channel;
    }

    public String localizedName() {
        return StatCollector.translateToLocal("gtsr.gui.tier." + displayName);
    }

    public int casingTexture() {
        return GTUtility.getCasingTextureIndex(casing.get(), casingMeta);
    }

    public long steamCapacity() {
        return steamCapacity;
    }

    public long waterCapacity() {
        return waterCapacity;
    }

    public static List<Pair<Block, Integer>> casingChoices() {
        return withBronze(Pair.of(GregTechAPI.sBlockCasings1, 10), RebuiltMachineMaterials.shellChoices());
    }

    public static List<Pair<Block, Integer>> pipeChoices() {
        return withBronze(Pair.of(GregTechAPI.sBlockCasings2, 12), RebuiltMachineMaterials.pipeChoices());
    }

    public static List<Pair<Block, Integer>> gearChoices() {
        return withBronze(Pair.of(GregTechAPI.sBlockCasings2, 2), RebuiltMachineMaterials.gearChoices());
    }

    public static List<Pair<Block, Integer>> frameChoices() {
        return withBronze(Pair.of(GregTechAPI.sBlockFrames, Materials.Bronze.mMetaItemSubID),
            RebuiltMachineMaterials.frameChoices());
    }

    private static List<Pair<Block, Integer>> withBronze(Pair<Block, Integer> bronze,
        List<Pair<Block, Integer>> rebuilt) {
        return ImmutableList.of(
            bronze,
            rebuilt.get(RebuiltMachineMaterials.STEEL - 1),
            rebuilt.get(RebuiltMachineMaterials.TUNGSTEN_STEEL - 1),
            rebuilt.get(RebuiltMachineMaterials.ALUMINIUM - 1),
            rebuilt.get(RebuiltMachineMaterials.STAINLESS_STEEL - 1),
            rebuilt.get(RebuiltMachineMaterials.TITANIUM - 1));
    }

    public static Integer casingTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings1 && meta == 10) return BRONZE.channel;
        return fromRebuiltMaterial(RebuiltMachineMaterials.shellTier(block, meta));
    }

    public static Integer pipeTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 12) return BRONZE.channel;
        return fromRebuiltMaterial(RebuiltMachineMaterials.pipeTier(block, meta));
    }

    public static Integer gearTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockCasings2 && meta == 2) return BRONZE.channel;
        if (block == GregTechAPI.sBlockCasings2 && meta == 15) return TUNGSTEN_STEEL.channel;
        return fromRebuiltMaterial(RebuiltMachineMaterials.gearTier(block, meta));
    }

    public static Integer frameTier(Block block, int meta) {
        if (block == GregTechAPI.sBlockFrames && meta == Materials.Bronze.mMetaItemSubID) return BRONZE.channel;
        return fromRebuiltMaterial(RebuiltMachineMaterials.frameTier(block, meta));
    }

    private static Integer fromRebuiltMaterial(Integer tier) {
        if (tier == null) return null;
        return switch (tier) {
            case RebuiltMachineMaterials.STEEL -> STEEL.channel;
            case RebuiltMachineMaterials.ALUMINIUM -> ALUMINIUM.channel;
            case RebuiltMachineMaterials.STAINLESS_STEEL -> STAINLESS_STEEL.channel;
            case RebuiltMachineMaterials.TITANIUM -> TITANIUM.channel;
            case RebuiltMachineMaterials.TUNGSTEN_STEEL -> TUNGSTEN_STEEL.channel;
            default -> null;
        };
    }
}
