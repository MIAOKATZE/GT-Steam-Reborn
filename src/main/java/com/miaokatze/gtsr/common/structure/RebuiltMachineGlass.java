// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import java.util.Collections;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;
import com.gtnewhorizon.structurelib.structure.StructureUtility;

import gregtech.api.GregTechAPI;
import gregtech.api.util.GTStructureUtility;
import gregtech.api.util.GlassTier;
import gregtech.common.misc.GTStructureChannels;

/** GT selects a glass by channel index and checks the voltage of the placed block independently. */
public final class RebuiltMachineGlass {

    private RebuiltMachineGlass() {}

    // The outer trigger transform in chainAllGlasses hides the channel from StructureLib's discovery.
    public static final IChannelDefinition CHANNEL = new IChannelDefinition() {

        @Override
        public String getChannel() {
            return GTStructureChannels.BOROGLASS.get();
        }

        @Override
        public int getMaximumValue() {
            // Builder validation can run before BartWorks and GTNL finish registering glass during init.
            // getGlassList() freezes the list on first access, so defer it until post-init.
            if (!GregTechAPI.sPostloadStarted) return GlassTier.getMaxTierIndex();
            return GlassTier.getGlassList()
                .size();
        }
    };

    public static <T> IStructureElement<T> element(BiConsumer<T, Integer> setter, Function<T, Integer> getter) {
        IStructureElement<T> glass = GTStructureUtility.chainAllGlasses(-1, setter, getter);
        // Keep the native element visible to BlockRenderer when NEI looks up uses for a glass variant.
        IStructureElement<T>[] elements = StructureUtility.ofChain(glass)
            .fallbacks();
        return new IStructureElementChain<>() {

            @Override
            public IStructureElement<T>[] fallbacks() {
                return elements;
            }

            @Override
            public List<String> getDescription(T context) {
                // GTNL registers MAX glass beyond GT's UXV description table.
                if (getter.apply(context) >= GlassTier.getTierLangKeys()
                    .size()) return Collections.singletonList("GT5U.structure.tiered_glass");
                return glass.getDescription(context);
            }
        };
    }
}
