// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;

import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;

/** Exported channel aliases must resolve to native StructureLib channel names. */
class StructureChannelResolutionPropertyTest {

    @Property(tries = 200)
    void normalizationEliminatesLegacyAliasesAndPreservesCanonicalChannels(
        @ForAll GTSRStructureChannels canonicalChannel) {
        assertEquals("casing", MachineShape.normalizeChannel("master"));
        assertEquals("length", MachineShape.normalizeChannel("lenght"));
        assertEquals("", MachineShape.normalizeChannel(null));
        assertEquals("", MachineShape.normalizeChannel(""));

        String id = canonicalChannel.get();
        assertEquals(id, MachineShape.normalizeChannel(id));
        assertEquals(canonicalChannel, GTSRStructureChannels.forChannel(id));
        assertEquals(GTSRStructureChannels.SECTOR, GTSRStructureChannels.forChannel(CenterStructure.SECTOR_CHANNEL));
        assertNull(GTSRStructureChannels.forChannel("master"));
        assertNull(GTSRStructureChannels.forChannel("lenght"));
    }
}
