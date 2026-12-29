// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.main;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.spongepowered.asm.mixin.MixinEnvironment;

import com.gtnewhorizon.gtnhmixins.ILateMixinLoader;
import com.gtnewhorizon.gtnhmixins.LateMixin;

/** Optional mod targets must be inspected after FML has added the discovered mod jars. */
@LateMixin
public final class GTSRLateMixinLoader implements ILateMixinLoader {

    @Override
    public String getMixinConfig() {
        return "mixins.gtsr.late.json";
    }

    @Override
    public List<String> getMixins(Set<String> loadedMods) {
        // Probing this target in the early config poisons classic LaunchWrapper's negative resource cache.
        List<String> mixins = new ArrayList<>();
        if (loadedMods.contains("personalspace")) mixins.add("PersonalWorldProviderCriticalNightMixin");
        if (loadedMods.contains("IC2")) {
            mixins.add("Ic2RuinsExplosionMixin");
            mixins.add("Ic2RuinsReactorMixin");
        }
        if (loadedMods.contains("Avaritia")) mixins.add("InfinitySwordEncounterMixin");
        if (loadedMods.contains("betterquesting") && MixinEnvironment.getCurrentEnvironment()
            .getSide() == MixinEnvironment.Side.CLIENT) mixins.add("BqFluidTaskMixin");
        return mixins;
    }
}
