// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.mixin;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import net.jqwik.api.Arbitraries;
import net.jqwik.api.Arbitrary;
import net.jqwik.api.Combinators;
import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.Provide;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;

import com.miaokatze.gtsr.common.critical.CriticalNightClock;
import com.miaokatze.gtsr.common.machine.orecenter.CenterClaims;
import com.miaokatze.gtsr.common.machine.recovery.GtsrStructureRecovery;

/**
 * Pure-Java property-based tests (zero MC/GT {@code <clinit>} dependency) verifying Wave 3D-C global mixin
 * optimizations:
 * <ul>
 * <li>{@link GtsrStructureRecovery}: {@code ClassValue} cache equivalence with legacy superclass prefix walk.</li>
 * <li>{@link CriticalNightClock.FastPath}: primitive {@code Long.MIN_VALUE} sentinel, {@code anyActive} fast-path,
 * 20-tick {@code validateNightOwner} throttle, and dirty-skip logic.</li>
 * <li>{@link CenterClaims.FastPath}: chunk-key packing bijection and empty-map fast-path invariants.</li>
 * </ul>
 */
class Wave3DGlobalMixinOptimizationPropertyTest {

    private static class BaseNonMachine {
    }

    private static class MidNonMachine extends BaseNonMachine {
    }

    private static final class LeafNonMachine extends MidNonMachine {
    }

    private static final List<Class<?>> SAMPLE_CLASSES = Arrays.asList(
        Object.class,
        String.class,
        Integer.class,
        ArrayList.class,
        HashMap.class,
        RuntimeException.class,
        IllegalStateException.class,
        BaseNonMachine.class,
        MidNonMachine.class,
        LeafNonMachine.class,
        GtsrStructureRecovery.class,
        GtsrStructureRecovery.State.class,
        CriticalNightClock.FastPath.class,
        CenterClaims.FastPath.class);

    private static final class NightTickStep {

        final boolean hasOwner;
        final boolean ownerStillValid;

        NightTickStep(boolean hasOwner, boolean ownerStillValid) {
            this.hasOwner = hasOwner;
            this.ownerStillValid = ownerStillValid;
        }
    }

    @Provide
    Arbitrary<List<Integer>> sampleClassIndices() {
        return Arbitraries.integers()
            .between(0, SAMPLE_CLASSES.size() - 1)
            .list()
            .ofMinSize(1)
            .ofMaxSize(40);
    }

    @Provide
    Arbitrary<List<NightTickStep>> nightTickSequences() {
        return Combinators.combine(Arbitraries.of(false, true, true, true), Arbitraries.of(true, true, true, false))
            .as(NightTickStep::new)
            .list()
            .ofMinSize(1)
            .ofMaxSize(80);
    }

    @Property(tries = 200)
    void structureRecoveryClassValueMatchesLegacyPrefixWalk(@ForAll("sampleClassIndices") List<Integer> indices) {
        assertFalse(GtsrStructureRecovery.applies(null), "null instance must never apply");
        assertFalse(GtsrStructureRecovery.appliesClass(null), "null class must never apply");
        assertTrue(
            GtsrStructureRecovery.applies(new GtsrStructureRecovery.State()),
            "Instance in com.miaokatze.gtsr.common.machine.* must apply");
        assertFalse(
            GtsrStructureRecovery.applies(new LeafNonMachine()),
            "Instance outside com.miaokatze.gtsr.common.machine.* must not apply");

        for (int index : indices) {
            Class<?> candidate = SAMPLE_CLASSES.get(index);
            boolean expected = GtsrStructureRecovery.appliesUncached(candidate);
            boolean cachedFirst = GtsrStructureRecovery.appliesClass(candidate);
            boolean cachedSecond = GtsrStructureRecovery.appliesClass(candidate);
            assertEquals(expected, cachedFirst, "ClassValue result must match legacy prefix walk for " + candidate);
            assertEquals(cachedFirst, cachedSecond, "Repeated ClassValue lookups must be stable for " + candidate);
        }
    }

    @Property(tries = 200)
    void criticalNightClockPrimitiveSentinelAndAnyActiveFastPath(@ForAll boolean anyActive, @ForAll boolean stateActive,
        @ForAll @LongRange(min = 0, max = 10_000_000L) long stateTime, @ForAll boolean remoteAdvancing,
        @ForAll @LongRange(min = 0, max = 10_000_000L) long totalWorldTime,
        @ForAll @LongRange(min = 0, max = 10_000_000L) long anchor) {
        long resolved = CriticalNightClock.FastPath
            .resolveTimeOrAbsent(anyActive, stateActive, stateTime, remoteAdvancing, totalWorldTime, anchor);

        if (!anyActive || !stateActive) {
            assertEquals(
                Long.MIN_VALUE,
                resolved,
                "Inactive global or per-world clock must return Long.MIN_VALUE sentinel");
            assertEquals(CriticalNightClock.FastPath.TIME_ABSENT, resolved);
        } else {
            long expectedElapsed = remoteAdvancing ? Math.max(0L, totalWorldTime - anchor) : 0L;
            long expected = stateTime + expectedElapsed;
            assertEquals(expected, resolved, "Active clock must resolve exact local time without boxing");
            assertNotEquals(Long.MIN_VALUE, resolved);
        }
    }

    @Property(tries = 200)
    void criticalNightClockValidationThrottleAndDirtySkip(@ForAll @LongRange(min = 0, max = 100_000L) long startTick,
        @ForAll @LongRange(min = 0, max = 1_000_000L) long initialLocalTime,
        @ForAll("nightTickSequences") List<NightTickStep> steps) {
        boolean reconciled = false;
        boolean currentNight = false;
        long localTime = initialLocalTime;
        int dirtyCount = 0;

        for (int i = 0; i < steps.size(); i++) {
            long tick = startTick + i;
            NightTickStep step = steps.get(i);

            boolean shouldValidate = CriticalNightClock.FastPath
                .shouldValidateNightOwner(step.hasOwner, reconciled, currentNight, tick);
            if (!step.hasOwner) {
                assertFalse(shouldValidate, "Missing night owner must short-circuit without validateNightOwner");
                currentNight = false;
                reconciled = true;
            } else {
                boolean expectedValidate = !reconciled || !currentNight
                    || (tick % CriticalNightClock.FastPath.VALIDATE_INTERVAL_TICKS) == 0L;
                assertEquals(
                    expectedValidate,
                    shouldValidate,
                    "Validation must run immediately on load/transition or every 20 ticks");
                if (shouldValidate) {
                    currentNight = step.ownerStillValid;
                    reconciled = true;
                }
            }

            long nextLocal = CriticalNightClock.FastPath.computeNextLocalTime(localTime, currentNight, false);
            boolean shouldDirty = CriticalNightClock.FastPath.shouldMarkLocalTimeDirty(localTime, nextLocal);
            assertEquals(
                localTime != nextLocal,
                shouldDirty,
                "markDirty must be skipped whenever localTime is unchanged");
            if (shouldDirty) {
                localTime = nextLocal;
                dirtyCount++;
            }
            if (currentNight) {
                assertEquals(
                    18000L,
                    Math.floorMod(localTime, 24000L),
                    "Active night must hold localTime anchored at midnight (18000 mod 24000)");
            }
        }

        assertTrue(dirtyCount <= 1, "Anchored localTime with advancing=false should dirty at most once");
    }

    @Property(tries = 200)
    void centerClaimsChunkKeyBijectionAndNoCollisions(
        @ForAll @IntRange(min = Integer.MIN_VALUE, max = Integer.MAX_VALUE) int x1,
        @ForAll @IntRange(min = Integer.MIN_VALUE, max = Integer.MAX_VALUE) int z1,
        @ForAll @IntRange(min = Integer.MIN_VALUE, max = Integer.MAX_VALUE) int x2,
        @ForAll @IntRange(min = Integer.MIN_VALUE, max = Integer.MAX_VALUE) int z2) {
        long key1 = CenterClaims.FastPath.chunkKey(x1, z1);
        long key2 = CenterClaims.FastPath.chunkKey(x2, z2);

        assertEquals(x1, CenterClaims.FastPath.unpackChunkX(key1), "Unpacked chunkX must match original");
        assertEquals(z1, CenterClaims.FastPath.unpackChunkZ(key1), "Unpacked chunkZ must match original");
        assertEquals(x2, CenterClaims.FastPath.unpackChunkX(key2), "Unpacked chunkX must match original");
        assertEquals(z2, CenterClaims.FastPath.unpackChunkZ(key2), "Unpacked chunkZ must match original");

        if (x1 == x2 && z1 == z2) {
            assertEquals(key1, key2, "Identical chunk coordinates must produce identical keys");
        } else {
            assertNotEquals(key1, key2, "Distinct chunk coordinates must never collide");
        }
    }

    @Property(tries = 200)
    void centerClaimsEmptyMapFastPathInvariants(@ForAll boolean chunksEmpty, @ForAll boolean centerChunksEmpty) {
        assertEquals(
            chunksEmpty && centerChunksEmpty,
            CenterClaims.FastPath.shouldSkipChanged(chunksEmpty, centerChunksEmpty),
            "changed() fast-path must skip if and only if both chunk indices are empty");
        assertEquals(
            centerChunksEmpty,
            CenterClaims.FastPath.shouldSkipTileChanged(centerChunksEmpty),
            "tileChanged() fast-path must skip if and only if centerChunks is empty");
    }
}
