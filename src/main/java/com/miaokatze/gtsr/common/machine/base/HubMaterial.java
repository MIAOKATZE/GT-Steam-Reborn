// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.base;

import java.util.List;
import java.util.function.Supplier;

import net.minecraft.block.Block;
import net.minecraft.util.StatCollector;

import org.apache.commons.lang3.tuple.Pair;

import com.google.common.collect.ImmutableList;
import com.miaokatze.gtsr.common.structure.OrdinarySteamMaterials;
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

    // Construction follows declaration order. Formed machines use the stable codes below.
    private static final HubMaterial[] CONSTRUCTION_ORDER = values();
    private static final List<HubMaterial> CHANNEL_ORDER = ImmutableList
        .of(BRONZE, STEEL, TUNGSTEN_STEEL, ALUMINIUM, STAINLESS_STEEL, TITANIUM);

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

    public static HubMaterial fromConstructionLevel(int level) {
        return CONSTRUCTION_ORDER[Math.max(1, Math.min(CONSTRUCTION_ORDER.length, level)) - 1];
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

    public int constructionLevel() {
        return ordinal() + 1;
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
        return OrdinarySteamMaterials.casingChoices();
    }

    public static List<Pair<Block, Integer>> pipeChoices() {
        return OrdinarySteamMaterials.pipeChoices();
    }

    public static List<Pair<Block, Integer>> gearChoices() {
        return OrdinarySteamMaterials.gearChoices();
    }

    public static List<Pair<Block, Integer>> frameChoices() {
        return OrdinarySteamMaterials.frameChoices();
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
