// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;

/** Pure-Java property tests for StructureLib channel normalization and precedence/clamping invariants. */
class StructureChannelResolutionPropertyTest {

    @Property(tries = 200)
    void namedChannelTakesPrecedenceOverLegacyAliasAndStackSize(@ForAll @IntRange(min = -5, max = 40) int namedValue,
        @ForAll @IntRange(min = -5, max = 40) int legacyAliasValue, @ForAll @IntRange(min = -5, max = 40) int stackSize,
        @ForAll @IntRange(min = 2, max = 30) int maxTier) {
        int resolved = ReviewedStructure.resolveChannelValue(namedValue, legacyAliasValue, stackSize, maxTier);
        int expected = Math.max(1, Math.min(maxTier, namedValue));
        assertEquals(expected, resolved);
        assertTrue(resolved >= 1 && resolved <= maxTier);
    }

    @Property(tries = 200)
    void legacyAliasTakesPrecedenceOverStackSizeWhenNamedAbsent(
        @ForAll @IntRange(min = -5, max = 40) int legacyAliasValue, @ForAll @IntRange(min = -5, max = 40) int stackSize,
        @ForAll @IntRange(min = 2, max = 30) int maxTier) {
        int resolved = ReviewedStructure.resolveChannelValue(null, legacyAliasValue, stackSize, maxTier);
        int expected = Math.max(1, Math.min(maxTier, legacyAliasValue));
        assertEquals(expected, resolved);
        assertTrue(resolved >= 1 && resolved <= maxTier);
    }

    @Property(tries = 200)
    void stackSizeFallbackAppliesWhenNoSubChannelSet(@ForAll @IntRange(min = -5, max = 40) int stackSize,
        @ForAll @IntRange(min = 2, max = 30) int maxTier) {
        int resolved = ReviewedStructure.resolveChannelValue(null, null, stackSize, maxTier);
        int expected = Math.max(1, Math.min(maxTier, stackSize));
        assertEquals(expected, resolved);
        assertTrue(resolved >= 1 && resolved <= maxTier);
    }

    @Property(tries = 200)
    void singleTierAlwaysResolvesToOne(@ForAll @IntRange(min = -5, max = 40) int namedValue,
        @ForAll @IntRange(min = -5, max = 40) int stackSize, @ForAll @IntRange(min = -2, max = 1) int maxTier) {
        assertEquals(1, ReviewedStructure.resolveChannelValue(namedValue, namedValue, stackSize, maxTier));
        assertEquals(1, ReviewedStructure.resolveChannelValue(null, namedValue, stackSize, maxTier));
        assertEquals(1, ReviewedStructure.resolveChannelValue(null, null, stackSize, maxTier));
    }

    @Property(tries = 200)
    void normalizationEliminatesLegacyAliasesAndPreservesCanonicalChannels(
        @ForAll GTSRStructureChannels canonicalChannel) {
        assertEquals("casing", ReviewedStructure.normalizeChannel("master"));
        assertEquals("length", ReviewedStructure.normalizeChannel("lenght"));
        assertEquals("", ReviewedStructure.normalizeChannel(null));
        assertEquals("", ReviewedStructure.normalizeChannel(""));

        String id = canonicalChannel.get();
        assertEquals(id, ReviewedStructure.normalizeChannel(id));
        assertEquals(canonicalChannel, GTSRStructureChannels.forChannel(id));
        assertEquals(GTSRStructureChannels.SECTOR, GTSRStructureChannels.forChannel(CenterStructure.SECTOR_CHANNEL));
        assertNull(GTSRStructureChannels.forChannel("master"));
        assertNull(GTSRStructureChannels.forChannel("lenght"));
    }
}
