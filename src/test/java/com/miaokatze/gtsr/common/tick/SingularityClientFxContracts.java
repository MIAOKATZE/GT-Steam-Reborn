// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.tick;

import static com.miaokatze.gtsr.ContractSupport.checks;
import static com.miaokatze.gtsr.ContractSupport.require;

import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.blocks.SingularityVisual;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.dimension.prosperity.altar.TileSpacetimeAltar;

/** Verify the same packaged profiles used by the renderer without starting a graphics context. */
public final class SingularityClientFxContracts {

    public static void main(String[] args) {
        checkProfile(new TileSpacetimeSingularity(), SingularityPreset.STABLE_LENS);
        checkProfile(new TileSpacetimeAltar(), SingularityPreset.ALTAR_LENS);
        System.out.println("PASS singularity client FX contracts: " + checks());
    }

    private static void checkProfile(TileRunawaySingularity node, SingularityPreset preset) {
        NBTTagCompound packet = new NBTTagCompound();
        node.readFromNBT(packet);
        SingularityVisual fallback = node.visual();
        require(fallback == node.visual(), "visual cached until next packet");
        require(
            !fallback.modules()
                .isEmpty(),
            "missing modular lens");
        require(!node.isVisualWorking(), "dormant without activation");
        if (node instanceof TileSpacetimeAltar) require(fallback.idle() > 0, "dormant altar marker");
        else require(fallback.idle() == 0, "dormant calibration hidden");

        NBTTagCompound data = new NBTTagCompound();
        NBTTagCompound visual = preset.visual();
        data.setTag("visual", visual);
        packet.setTag("gtsrSingularity", data);
        node.readFromNBT(packet);
        require(
            node.visual()
                .modules()
                .equals(fallback.modules()),
            "default lens uses its own preset modules");
        visual.setDouble("idle", .75);
        node.readFromNBT(packet);
        require(
            node.visual()
                .idle() == .75F,
            "explicit settings override defaults");
        data.removeTag("visual");
        node.readFromNBT(packet);
        require(
            node.visual()
                .idle() == fallback.idle(),
            "missing visual after reload restores preset");
    }
}
