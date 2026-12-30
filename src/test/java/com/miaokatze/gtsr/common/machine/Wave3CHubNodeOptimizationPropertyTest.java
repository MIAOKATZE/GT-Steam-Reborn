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
import net.jqwik.api.constraints.IntRange;

import com.miaokatze.gtsr.common.machine.MTESingularityCompartmentBase.CompartmentSyncState;
import com.miaokatze.gtsr.common.machine.base.MTEFilteredCacheNode.RegistrationBackoff;
import com.miaokatze.gtsr.common.machine.base.MTEHubArrayBase.AutoOutputBackoff;

/**
 * Pure-Java property-based tests for Wave 3C hub/node/compartment steady-state optimizations:
 * exponential registration retry backoff, compartment zero-alloc sync-state detection, and
 * per-hatch auto-output backoff scheduling.
 */
class Wave3CHubNodeOptimizationPropertyTest {

    private static final int[] EXPECTED_REG_SCHEDULE = { 20, 40, 80, 160, 200 };
    private static final int[] EXPECTED_AUTO_OUTPUT_IDLE_SCHEDULE = { 5, 10, 20 };

    enum RetryEvent {
        FAIL,
        SUCCESS,
        REBIND
    }

    enum HatchOutcome {
        FLOW,
        NO_ADJACENT,
        ADJACENT_FULL,
        STORAGE_EMPTY
    }

    private static final class CompartmentSyncStep {

        final boolean bound;
        final String fluidName;

        CompartmentSyncStep(boolean bound, String fluidName) {
            this.bound = bound;
            this.fluidName = fluidName;
        }
    }

    @Provide
    Arbitrary<List<RetryEvent>> retryEventSequences() {
        return Arbitraries.of(RetryEvent.class)
            .list()
            .ofMinSize(1)
            .ofMaxSize(50);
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
            "true|steam",
            "false|",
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
    Arbitrary<List<CompartmentSyncStep>> compartmentSyncSequences() {
        return Combinators.combine(Arbitraries.of(true, false), fluidNamesWithNullAndPipes())
            .as(CompartmentSyncStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(40);
    }

    @Provide
    Arbitrary<List<HatchOutcome>> hatchOutcomeSequences() {
        return Arbitraries.of(HatchOutcome.class)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    // ===== 1. Registration exponential backoff (20 -> 40 -> 80 -> 160 -> 200, instant reset) =====

    @Property(tries = 200)
    void registrationBackoffFollowsExactScheduleAndResetsImmediately(
        @ForAll("retryEventSequences") List<RetryEvent> events) {
        RegistrationBackoff backoff = new RegistrationBackoff();
        int consecutiveFailures = 0;

        for (RetryEvent event : events) {
            if (event == RetryEvent.FAIL) {
                int expected = EXPECTED_REG_SCHEDULE[Math.min(consecutiveFailures, EXPECTED_REG_SCHEDULE.length - 1)];
                int actual = backoff.onFailure();
                assertEquals(expected, actual, "Backoff mismatch after failure #" + (consecutiveFailures + 1));
                assertEquals(expected, backoff.currentDelay());
                assertTrue(actual >= RegistrationBackoff.INITIAL_DELAY && actual <= RegistrationBackoff.MAX_DELAY);
                consecutiveFailures++;
            } else {
                backoff.reset();
                consecutiveFailures = 0;
                assertEquals(0, backoff.currentDelay(), "Success/rebind must reset backoff immediately");
            }
        }
    }

    @Property(tries = 200)
    void registrationNextFailureDelayIsBoundedAndNeverOverflows(@ForAll int previousDelay) {
        int next = RegistrationBackoff.nextFailureDelay(previousDelay);
        assertTrue(next >= RegistrationBackoff.INITIAL_DELAY, "Delay must be at least 20t");
        assertTrue(next <= RegistrationBackoff.MAX_DELAY, "Delay must be capped at 200t");
        if (previousDelay < RegistrationBackoff.INITIAL_DELAY) {
            assertEquals(RegistrationBackoff.INITIAL_DELAY, next);
        } else if (previousDelay >= RegistrationBackoff.MAX_DELAY) {
            assertEquals(RegistrationBackoff.MAX_DELAY, next);
        } else {
            assertEquals(Math.min(previousDelay * 2, RegistrationBackoff.MAX_DELAY), next);
        }
    }

    // ===== 2. Compartment zero-alloc sync state vs legacy bound + "|" + fluidName =====

    @Property(tries = 200)
    void compartmentSyncStateMatchesLegacyStringKeyAcrossArbitrarySequences(
        @ForAll("compartmentSyncSequences") List<CompartmentSyncStep> steps) {
        CompartmentSyncState state = new CompartmentSyncState();
        String legacyLastKey = null;

        for (CompartmentSyncStep step : steps) {
            String legacyKey = step.bound + "|" + step.fluidName;
            boolean expectedTrigger = !legacyKey.equals(legacyLastKey);
            if (expectedTrigger) {
                legacyLastKey = legacyKey;
            }

            boolean actualTrigger = state.checkAndUpdate(step.bound, step.fluidName);
            assertEquals(
                expectedTrigger,
                actualTrigger,
                "Trigger mismatch for (" + step.bound + ", " + step.fluidName + ")");

            // Steady-state repeat must never trigger a tile update.
            assertFalse(state.checkAndUpdate(step.bound, step.fluidName), "Immediate repeat must be a no-op");
        }
    }

    @Property(tries = 200)
    void compartmentSyncStateHandlesPipeDelimitersWithoutFalseMatches(@ForAll boolean bound,
        @ForAll("fluidNamesWithNullAndPipes") String firstFluid,
        @ForAll("fluidNamesWithNullAndPipes") String secondFluid) {
        CompartmentSyncState state = new CompartmentSyncState();
        assertTrue(state.checkAndUpdate(bound, firstFluid));
        assertFalse(state.checkAndUpdate(bound, firstFluid));

        boolean sameFluid = firstFluid == null ? secondFluid == null : firstFluid.equals(secondFluid);
        assertEquals(!sameFluid, state.checkAndUpdate(bound, secondFluid));
    }

    @Example
    void compartmentSyncStateDistinguishesNullFromLiteralNullAndEmpty() {
        CompartmentSyncState state = new CompartmentSyncState();
        assertTrue(state.checkAndUpdate(false, null));
        assertFalse(state.checkAndUpdate(false, null));
        assertTrue(state.checkAndUpdate(false, ""));
        assertFalse(state.checkAndUpdate(false, ""));
        assertTrue(state.checkAndUpdate(false, null));
        assertTrue(state.checkAndUpdate(false, "null"));
        assertFalse(state.checkAndUpdate(false, "null"));
    }

    // ===== 3. Auto-output hatch backoff schedule (1t active, 5 -> 10 -> 20 idle, instant reset) =====

    @Property(tries = 200)
    void autoOutputBackoffMaintains1tOnFlowAndBacksOff5To10To20OnIdle(
        @ForAll("hatchOutcomeSequences") List<HatchOutcome> outcomes) {
        AutoOutputBackoff tracker = new AutoOutputBackoff();
        int consecutiveIdles = 0;
        int lastAttemptTick = -1;
        int expectedGap = 1;
        boolean storageWasEmpty = true;

        int tick = 0;
        for (HatchOutcome outcome : outcomes) {
            if (outcome == HatchOutcome.STORAGE_EMPTY) {
                tracker.onStorageEmpty();
                consecutiveIdles = 0;
                storageWasEmpty = true;
                tick++;
                continue;
            }

            // Advance ticks until this hatch is eligible to attempt (verifying exact skip count).
            int waited = 0;
            while (true) {
                tracker.prepareForTick(1);
                if (tracker.shouldAttempt(0)) {
                    break;
                }
                assertFalse(storageWasEmpty, "First tick after storage 0 -> >0 must attempt immediately");
                waited++;
                tick++;
                assertTrue(waited <= AutoOutputBackoff.MAX_IDLE_INTERVAL, "Backoff must be bounded by 20t");
            }

            if (storageWasEmpty) {
                assertEquals(0, waited, "Storage 0 -> >0 transition must reset backoff immediately");
                storageWasEmpty = false;
            } else if (lastAttemptTick >= 0) {
                assertEquals(expectedGap, tick - lastAttemptTick, "Actual retry gap must match schedule");
            }
            lastAttemptTick = tick;

            if (outcome == HatchOutcome.FLOW) {
                tracker.recordFlow(0);
                consecutiveIdles = 0;
                expectedGap = 1;
                assertEquals(AutoOutputBackoff.ACTIVE_INTERVAL, tracker.currentInterval(0));
                assertEquals(0, tracker.currentCooldown(0));
            } else {
                tracker.recordIdle(0);
                int expectedInterval = EXPECTED_AUTO_OUTPUT_IDLE_SCHEDULE[Math
                    .min(consecutiveIdles, EXPECTED_AUTO_OUTPUT_IDLE_SCHEDULE.length - 1)];
                consecutiveIdles++;
                expectedGap = expectedInterval;
                assertEquals(expectedInterval, tracker.currentInterval(0));
                assertEquals(expectedInterval - 1, tracker.currentCooldown(0));
            }
            tick++;
        }
    }

    @Property(tries = 200)
    void autoOutputBackoffTracksMultipleHatchesIndependently(@ForAll @IntRange(min = 2, max = 8) int hatchCount,
        @ForAll @IntRange(min = 1, max = 6) int idleSteps) {
        AutoOutputBackoff tracker = new AutoOutputBackoff();
        tracker.prepareForTick(hatchCount);

        // Hatch 0 goes idle repeatedly; hatch 1 stays actively flowing on every single tick.
        for (int step = 0; step < idleSteps; step++) {
            assertTrue(tracker.shouldAttempt(0));
            tracker.recordIdle(0);
            int expectedIdleInterval = EXPECTED_AUTO_OUTPUT_IDLE_SCHEDULE[Math
                .min(step, EXPECTED_AUTO_OUTPUT_IDLE_SCHEDULE.length - 1)];
            assertEquals(expectedIdleInterval, tracker.currentInterval(0));

            for (int t = 0; t < expectedIdleInterval - 1; t++) {
                tracker.prepareForTick(hatchCount);
                assertFalse(tracker.shouldAttempt(0), "Idle hatch 0 must stay backed off");
                assertTrue(tracker.shouldAttempt(1), "Active hatch 1 must push every tick");
                tracker.recordFlow(1);
            }
            tracker.prepareForTick(hatchCount);
            assertTrue(tracker.shouldAttempt(1));
            tracker.recordFlow(1);
        }

        // Flow resume on hatch 0 resets it immediately to 1t without disturbing other hatches.
        assertTrue(tracker.shouldAttempt(0));
        tracker.recordFlow(0);
        assertEquals(AutoOutputBackoff.ACTIVE_INTERVAL, tracker.currentInterval(0));
        tracker.prepareForTick(hatchCount);
        assertTrue(tracker.shouldAttempt(0), "Flow resume must restore immediate 1t push");
    }
}
