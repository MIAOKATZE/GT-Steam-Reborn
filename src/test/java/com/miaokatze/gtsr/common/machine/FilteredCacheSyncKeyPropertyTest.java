// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.Example;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;

import com.miaokatze.gtsr.common.machine.base.MTEFilteredCacheNode.SyncState;

/**
 * Pure-Java property-based tests for {@link SyncState}, verifying identical change-detection triggers
 * compared to the legacy {@code bound + "|" + outputMode + "|" + fluidName} string-concat key across
 * arbitrary sequences including {@code null} and {@code "|"} characters.
 */
class FilteredCacheSyncKeyPropertyTest {

    private static final class SyncStep {

        final boolean bound;
        final boolean outputMode;
        final String fluidName;

        SyncStep(boolean bound, boolean outputMode, String fluidName) {
            this.bound = bound;
            this.outputMode = outputMode;
            this.fluidName = fluidName;
        }
    }

    @Provide
    Arbitrary<String> fluidNamesWithNullAndPipes() {
        Arbitrary<String> fixed = Arbitraries.of(
            "",
            "steam",
            "ic2superheatedsteam",
            "water",
            "|",
            "a|b",
            "true|false|steam",
            "|leading",
            "trailing|",
            "a||b||c");
        Arbitrary<String> random = Arbitraries.strings()
            .withChars("abcde0123|_-")
            .ofMinLength(0)
            .ofMaxLength(16);
        return Arbitraries.oneOf(fixed, random)
            .injectNull(0.2);
    }

    @Provide
    Arbitrary<List<SyncStep>> syncStepSequences() {
        return Combinators
            .combine(Arbitraries.of(true, false), Arbitraries.of(true, false), fluidNamesWithNullAndPipes())
            .as(SyncStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(40);
    }

    @Property(tries = 200)
    void matchesLegacyStringConcatKeyAcrossArbitrarySequences(@ForAll("syncStepSequences") List<SyncStep> steps) {
        SyncState state = new SyncState();
        String legacyLastKey = null;

        for (SyncStep step : steps) {
            String legacyKey = step.bound + "|" + step.outputMode + "|" + step.fluidName;
            boolean expectedTrigger = !legacyKey.equals(legacyLastKey);
            if (expectedTrigger) {
                legacyLastKey = legacyKey;
            }

            boolean actualTrigger = state.checkAndUpdate(step.bound, step.outputMode, step.fluidName);
            assertEquals(
                expectedTrigger,
                actualTrigger,
                "Trigger mismatch for (" + step.bound + ", " + step.outputMode + ", " + step.fluidName + ")");

            // Steady-state repeat must never trigger a tile update.
            assertFalse(
                state.checkAndUpdate(step.bound, step.outputMode, step.fluidName),
                "Immediate repeat must be a no-op");
        }
    }

    @Property(tries = 200)
    void pipeDelimitersInFluidNamesNeverCauseFalseMatches(@ForAll boolean bound, @ForAll boolean outputMode,
        @ForAll("fluidNamesWithNullAndPipes") String firstFluid,
        @ForAll("fluidNamesWithNullAndPipes") String secondFluid) {
        SyncState state = new SyncState();
        assertTrue(state.checkAndUpdate(bound, outputMode, firstFluid));
        assertFalse(state.checkAndUpdate(bound, outputMode, firstFluid));

        boolean sameFluid = firstFluid == null ? secondFluid == null : firstFluid.equals(secondFluid);
        assertEquals(!sameFluid, state.checkAndUpdate(bound, outputMode, secondFluid));
    }

    @Example
    void nullFluidNameHandledWithoutNpeAndDistinguishedFromLiteralNull() {
        SyncState state = new SyncState();
        assertTrue(state.checkAndUpdate(false, true, null));
        assertFalse(state.checkAndUpdate(false, true, null));
        assertTrue(state.checkAndUpdate(false, true, ""));
        assertFalse(state.checkAndUpdate(false, true, ""));
        assertTrue(state.checkAndUpdate(false, true, null));
        assertTrue(state.checkAndUpdate(false, true, "null"));
        assertFalse(state.checkAndUpdate(false, true, "null"));
    }
}
