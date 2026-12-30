// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import java.util.List;
import java.util.Locale;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.util.StatCollector;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;

import gregtech.api.structure.IStructureChannels;

/** Canonical GT5u-aligned StructureLib channels for GTSR multiblocks. */
public enum GTSRStructureChannels implements IStructureChannels {

    /** Primary steam/voltage casing & unified steam material tier (and OreIntegrationCenter tower tier). */
    CASING("casing"),
    /** 5-tier rebuilt shell/pipe/gear/frame material (KPA & MegaSteamTurbineArray) and solar metal tier. */
    MATERIAL("material"),
    /** Tiered glass. */
    GLASS("glass"),
    /** Vertical stacking (SteamHubArray, WaterHubArray). */
    HEIGHT("height"),
    /** Horizontal stacking (MegaSteamTurbineArray). */
    LENGTH("length"),
    /** MTEMineralIntegrationCenter sectors (1..6). */
    SECTOR("sector");

    private static final String MOD_ID = "gtsr";

    private final String channel;

    GTSRStructureChannels(String channel) {
        this.channel = channel;
    }

    @Override
    public String get() {
        return channel;
    }

    @Override
    public String getDefaultTooltip() {
        return StatCollector
            .translateToLocal("gtsr.structurelib.channel." + name().toLowerCase(Locale.ROOT) + ".tooltip");
    }

    @Override
    public void registerAsIndicator(ItemStack indicator, int channelValue) {
        if (indicator != null && indicator.getItem() != null) {
            StructureLibAPI.registerChannelItem(get(), MOD_ID, channelValue, indicator);
        }
    }

    /** Maps a normalized channel identifier to its enum constant, or {@code null} if unknown. */
    public static GTSRStructureChannels forChannel(String channel) {
        if (channel == null || channel.isEmpty()) return null;
        if (CenterStructure.SECTOR_CHANNEL.equals(channel)) return SECTOR;
        for (GTSRStructureChannels value : values()) {
            if (value.channel.equals(channel)) return value;
        }
        return null;
    }

    /** Registers GTSR channel descriptions and indicator items cleanly after GT block registration. */
    public static void register() {
        for (GTSRStructureChannels value : values()) {
            StructureLibAPI
                .registerChannelDescription(value.get(), MOD_ID, "gtsr.structurelib.channel." + value.get() + ".desc");
        }
        StructureLibAPI.registerChannelDescription(
            CenterStructure.SECTOR_CHANNEL,
            MOD_ID,
            "gtsr.structurelib.channel.ore_center_sectors.desc");

        registerIndicators(CASING, OrdinarySteamMaterials.casingChoices());
        registerIndicators(MATERIAL, RebuiltMachineMaterials.shellChoices());
    }

    private static void registerIndicators(GTSRStructureChannels channel, List<Pair<Block, Integer>> choices) {
        for (int i = 0; i < choices.size(); i++) {
            Pair<Block, Integer> choice = choices.get(i);
            if (choice.getLeft() == null) continue;
            ItemStack indicator = new ItemStack(choice.getLeft(), 1, choice.getRight());
            channel.registerAsIndicator(indicator, i + 1);
        }
    }
}
