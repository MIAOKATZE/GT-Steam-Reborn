// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.LongRange;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/**
 * Pure-Java jqwik property tests for Stage 1C {@link CenterAdmissionFault}:
 * UUID uniqueness, summaryCode sanitization (no Throwable messages/stack traces),
 * debt-requires-writeoff enforcement, auth/instance/id/single-use resolution matrix,
 * Schema v2 NBT round-trip, and legacy v1 NBT migration with deep-copy isolation.
 */
class CenterAdmissionFaultPropertyTest {

    // -------------------------------------------------------------------------
    // 1. UUID Uniqueness
    // -------------------------------------------------------------------------

    @Property(tries = 100)
    void activeFaultsAlwaysReceiveUniqueUuids(@ForAll @IntRange(min = 2, max = 32) int count,
        @ForAll CenterAdmissionFault.FaultStage stage, @ForAll @LongRange(min = 0L, max = 100_000L) long seq) {
        Set<UUID> seen = new HashSet<>(count);
        for (int i = 0; i < count; i++) {
            CenterAdmissionFault fault = CenterAdmissionFault
                .createActive(stage, seq + i, 100L + i, false, Collections.emptyList(), "gtsr.orecenter.fault.test");
            assertNotNull(fault.faultId);
            assertTrue(seen.add(fault.faultId), "Every newly created fault must receive a unique UUID");
            assertEquals(CenterAdmissionFault.CURRENT_SCHEMA_VERSION, fault.schemaVersion);
            assertEquals(CenterAdmissionFault.FaultStatus.QUARANTINED_ACTIVE, fault.status);
        }
    }

    // -------------------------------------------------------------------------
    // 2. SummaryCode Sanitization (Never Store Throwable Messages or Stack Traces)
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void summaryCodeRejectsThrowableMessagesStackTracesAndControlChars(@ForAll String arbitraryMessage,
        @ForAll @IntRange(min = 1, max = 200) int extraLen) {
        RuntimeException simulated = new IllegalStateException(
            "secret/path: " + arbitraryMessage + "\n\tat com.example.Foo.bar(Foo.java:42)");
        String fromThrowable = CenterAdmissionFault.sanitizeSummaryCode(simulated.getMessage());
        assertSanitizedKey(fromThrowable);
        assertEquals(CenterAdmissionFault.DEFAULT_SUMMARY_CODE, fromThrowable);

        String stackLine = "java.lang.NullPointerException: boom\r\n\tat net.minecraft.World.tick(World.java:10)";
        assertEquals(CenterAdmissionFault.DEFAULT_SUMMARY_CODE, CenterAdmissionFault.sanitizeSummaryCode(stackLine));

        // Valid loc/machine keys must survive sanitization and respect length cap.
        StringBuilder longValid = new StringBuilder("gtsr.orecenter.fault.");
        for (int i = 0; i < extraLen; i++) {
            longValid.append((char) ('a' + (i % 26)));
        }
        String sanitizedLong = CenterAdmissionFault.sanitizeSummaryCode(longValid.toString());
        assertSanitizedKey(sanitizedLong);
        assertTrue(sanitizedLong.length() <= CenterAdmissionFault.MAX_SUMMARY_CODE_LENGTH);

        String validKey = "gtsr.orecenter.fault.window_close";
        assertEquals(validKey, CenterAdmissionFault.sanitizeSummaryCode(validKey));
        assertEquals(CenterAdmissionFault.DEFAULT_SUMMARY_CODE, CenterAdmissionFault.sanitizeSummaryCode(null));
        assertEquals(CenterAdmissionFault.DEFAULT_SUMMARY_CODE, CenterAdmissionFault.sanitizeSummaryCode("   "));
    }

    private static void assertSanitizedKey(String code) {
        assertNotNull(code);
        assertFalse(code.isEmpty());
        assertTrue(code.length() <= CenterAdmissionFault.MAX_SUMMARY_CODE_LENGTH);
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '.'
                || c == '_'
                || c == '-';
            assertTrue(allowed, "Disallowed character in summaryCode: " + c);
        }
    }

    // -------------------------------------------------------------------------
    // 3. Debt-Requires-WriteOff Enforcement
    // -------------------------------------------------------------------------

    @Property(tries = 200)
    void debtRequiresWriteOffAndCannotBeCleared(@ForAll @LongRange(min = 0L, max = 10_000L) long knownDeficit,
        @ForAll @LongRange(min = 0L, max = 10_000L) long unknownMin,
        @ForAll @LongRange(min = 0L, max = 10_000L) long unknownDelta, @ForAll boolean explicitDebtFlag,
        @ForAll boolean persistenceUnconfirmed) {
        long unknownMax = unknownMin + unknownDelta;
        CenterAdmissionFault.FaultEntry entry = new CenterAdmissionFault.FaultEntry(
            "ME_INPUT",
            "hatch#0",
            "gt.metaitem.01@1",
            knownDeficit,
            unknownMin,
            unknownMax,
            persistenceUnconfirmed);
        CenterAdmissionFault fault = CenterAdmissionFault.createActive(
            CenterAdmissionFault.FaultStage.WINDOW_CLOSE,
            1L,
            20L,
            explicitDebtFlag,
            Collections.singletonList(entry),
            "gtsr.orecenter.fault.window_close");

        boolean expectedDebt = explicitDebtFlag || knownDeficit > 0L || unknownMax > 0L;
        assertEquals(expectedDebt, fault.hasUnresolvedDebt);

        CenterAdmissionFault.FaultGate gate = new CenterAdmissionFault.FaultGate("controller-A");
        gate.quarantine(fault);

        // Attempt CLEAR (writeOff = false)
        CenterAdmissionFault.ResolutionOutcome clearAttempt = gate
            .tryResolve(true, "controller-A", fault.faultId, false);
        if (expectedDebt) {
            assertEquals(CenterAdmissionFault.FaultResolutionResult.DENIED_DEBT_REQUIRES_WRITEOFF, clearAttempt.result);
            assertFalse(clearAttempt.isResolved());
            assertTrue(gate.hasActiveFault(), "Denied CLEAR must leave active fault quarantined");

            // Now WRITE_OFF must succeed.
            CenterAdmissionFault.ResolutionOutcome writeOffAttempt = gate
                .tryResolve(true, "controller-A", fault.faultId, true);
            assertEquals(CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF, writeOffAttempt.result);
            assertTrue(writeOffAttempt.isResolved());
            assertEquals(CenterAdmissionFault.FaultStatus.RESOLVED_WRITTEN_OFF, writeOffAttempt.resultingFault.status);
            assertFalse(gate.hasActiveFault(), "Successful WRITE_OFF must consume active fault");
        } else {
            assertEquals(CenterAdmissionFault.FaultResolutionResult.CLEARED, clearAttempt.result);
            assertTrue(clearAttempt.isResolved());
            assertEquals(CenterAdmissionFault.FaultStatus.RESOLVED_CLEARED, clearAttempt.resultingFault.status);
            assertFalse(gate.hasActiveFault(), "Successful CLEAR must consume active fault");
        }
    }

    // -------------------------------------------------------------------------
    // 4. Auth / Instance / ID / Single-Use Matrix
    // -------------------------------------------------------------------------

    @Property(tries = 250)
    void resolutionGuardMatrixEnforcesAuthInstanceIdAndSingleUse(@ForAll boolean authorized,
        @ForAll boolean correctInstance, @ForAll boolean hasActiveFault, @ForAll boolean matchingId,
        @ForAll boolean hasDebt, @ForAll boolean writeOff) {
        CenterAdmissionFault.FaultGate gate = new CenterAdmissionFault.FaultGate("inst-1");
        UUID activeId = null;
        if (hasActiveFault) {
            CenterAdmissionFault fault = CenterAdmissionFault.createActive(
                CenterAdmissionFault.FaultStage.DEBIT_THREW,
                42L,
                1000L,
                hasDebt,
                Collections.emptyList(),
                "gtsr.orecenter.fault.debit_threw");
            activeId = fault.faultId;
            gate.quarantine(fault);
        }

        String targetInstance = correctInstance ? "inst-1" : "inst-2";
        UUID requestedId = (hasActiveFault && matchingId) ? activeId : UUID.randomUUID();

        CenterAdmissionFault.ResolutionOutcome outcome = gate
            .tryResolve(authorized, targetInstance, requestedId, writeOff);

        CenterAdmissionFault.FaultResolutionResult expected;
        if (!authorized) {
            expected = CenterAdmissionFault.FaultResolutionResult.DENIED_UNAUTHORIZED;
        } else if (!correctInstance) {
            expected = CenterAdmissionFault.FaultResolutionResult.DENIED_WRONG_INSTANCE;
        } else if (!hasActiveFault) {
            expected = CenterAdmissionFault.FaultResolutionResult.DENIED_NO_ACTIVE_FAULT;
        } else if (!matchingId) {
            expected = CenterAdmissionFault.FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID;
        } else if (hasDebt && !writeOff) {
            expected = CenterAdmissionFault.FaultResolutionResult.DENIED_DEBT_REQUIRES_WRITEOFF;
        } else {
            expected = writeOff ? CenterAdmissionFault.FaultResolutionResult.WRITTEN_OFF
                : CenterAdmissionFault.FaultResolutionResult.CLEARED;
        }

        assertEquals(expected, outcome.result);

        if (outcome.isResolved()) {
            // Single-use: replaying the exact same ID must fail with DENIED_NO_ACTIVE_FAULT.
            assertFalse(gate.hasActiveFault());
            assertEquals(
                CenterAdmissionFault.FaultResolutionResult.DENIED_NO_ACTIVE_FAULT,
                gate.tryResolve(true, "inst-1", activeId, writeOff).result);

            // Quarantining a new fault must generate a fresh UUID; replaying old ID must fail with
            // DENIED_STALE_OR_MISMATCH_ID.
            CenterAdmissionFault nextFault = CenterAdmissionFault.createActive(
                CenterAdmissionFault.FaultStage.OUTPUT_COMMIT,
                43L,
                1001L,
                false,
                Collections.emptyList(),
                "gtsr.orecenter.fault.output_commit");
            assertNotEquals(activeId, nextFault.faultId);
            gate.quarantine(nextFault);
            assertEquals(
                CenterAdmissionFault.FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID,
                gate.tryResolve(true, "inst-1", activeId, true).result);
        } else if (hasActiveFault) {
            assertTrue(gate.hasActiveFault(), "Denied attempt must not clear active fault");
        }
    }

    // -------------------------------------------------------------------------
    // 5. Schema v2 Round-Trip & Legacy v1 NBT Migration with Deep-Copy Isolation
    // -------------------------------------------------------------------------

    @Property(tries = 150)
    void v2NbtRoundTripsAndIsolatesDeepCopies(@ForAll CenterAdmissionFault.FaultStage stage,
        @ForAll @LongRange(min = 0L, max = 1_000_000L) long seq,
        @ForAll @LongRange(min = 0L, max = 1_000_000L) long tick,
        @ForAll @LongRange(min = 0L, max = 5000L) long deficit,
        @ForAll @LongRange(min = 0L, max = 5000L) long unknownMax, @ForAll boolean persistenceUnconfirmed) {
        List<CenterAdmissionFault.FaultEntry> entries = new ArrayList<>();
        entries.add(
            new CenterAdmissionFault.FaultEntry(
                "OUTPUT_BUS",
                "bus#1",
                "oreIron@0",
                deficit,
                0L,
                unknownMax,
                persistenceUnconfirmed));
        CenterAdmissionFault original = CenterAdmissionFault
            .createActive(stage, seq, tick, false, entries, "gtsr.orecenter.fault.roundtrip");

        NBTTagCompound tag = CenterAdmissionFault.toNBT(original);
        CenterAdmissionFault restored = CenterAdmissionFault.fromNBT(tag);
        assertEquals(original, restored);

        // Mutating the serialized tag must NOT affect either original or restored.
        tag.setString("SummaryCode", "corrupted");
        tag.setLong("BatchSequence", -999L);
        assertEquals(seq, restored.batchSequence);
        assertEquals("gtsr.orecenter.fault.roundtrip", restored.summaryCode);

        assertNull(CenterAdmissionFault.toNBT(null));
        assertNull(CenterAdmissionFault.fromNBT(null));
    }

    @Property(tries = 150)
    void legacyV1NbtMigratesToV2WithFreshUuidSanitizedReasonAndDebtFlag(
        @ForAll @LongRange(min = -1L, max = 5000L) long actualAtFailure,
        @ForAll @LongRange(min = 0L, max = 100_000L) long sequence, @ForAll @IntRange(min = 0, max = 3) int itemCount,
        @ForAll @LongRange(min = 0L, max = 500L) long itemAmount, @ForAll boolean unsafeReason) {
        NBTTagCompound legacy = new NBTTagCompound();
        legacy.setString(
            "Reason",
            unsafeReason ? "java.lang.IllegalStateException: leaked details\n\tat Foo.bar(Foo.java:1)"
                : "single_tick_debit");
        legacy.setLong("ActualAtFailure", actualAtFailure);
        legacy.setLong("Sequence", sequence);

        NBTTagList items = new NBTTagList();
        for (int i = 0; i < itemCount; i++) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("Key", "item.iron@" + i);
            row.setLong("Amount", itemAmount);
            items.appendTag(row);
        }
        legacy.setTag("Items", items);

        CenterAdmissionFault migratedA = CenterAdmissionFault.fromNBT(legacy);
        CenterAdmissionFault migratedB = CenterAdmissionFault.fromNBT(legacy);

        assertEquals(CenterAdmissionFault.CURRENT_SCHEMA_VERSION, migratedA.schemaVersion);
        assertEquals(CenterAdmissionFault.FaultStage.LEGACY, migratedA.stage);
        assertEquals(CenterAdmissionFault.FaultStatus.QUARANTINED_ACTIVE, migratedA.status);
        assertEquals(sequence, migratedA.batchSequence);
        assertNotNull(migratedA.faultId);
        assertNotEquals(migratedA.faultId, migratedB.faultId, "Each v1 migration must mint a fresh UUID");

        if (unsafeReason) {
            assertEquals(CenterAdmissionFault.DEFAULT_SUMMARY_CODE, migratedA.summaryCode);
        } else {
            assertEquals("single_tick_debit", migratedA.summaryCode);
        }

        boolean expectedDebt = actualAtFailure != 0L || (itemCount > 0 && itemAmount > 0L);
        assertEquals(expectedDebt, migratedA.hasUnresolvedDebt);
    }
}
