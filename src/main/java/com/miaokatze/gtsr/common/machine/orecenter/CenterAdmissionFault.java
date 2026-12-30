// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/**
 * Pure-Java immutable domain value object and NBT codec for quarantined admission/commit faults in
 * {@link MTEMineralIntegrationCenter}.
 * <p>
 * Pure-Java domain methods have zero MC/GT {@code <clinit>} dependency. NBT serialization helpers
 * ({@link #toNBT(CenterAdmissionFault)} and {@link #fromNBT(NBTTagCompound)}) are static helpers supporting Schema v2
 * persistence and lossless legacy v1 migration with deep-copy isolation.
 */
public final class CenterAdmissionFault {

    public static final int CURRENT_SCHEMA_VERSION = 2;
    public static final int MAX_SUMMARY_CODE_LENGTH = 64;
    public static final int MAX_FIELD_LENGTH = 128;
    public static final String DEFAULT_SUMMARY_CODE = "gtsr.orecenter.fault.unknown";

    public enum FaultStage {
        WINDOW_OPEN,
        DEBIT_ROLLBACK,
        DEBIT_THREW,
        WINDOW_CLOSE,
        WORKING_PAYMENT,
        COOLING,
        OUTPUT_COMMIT,
        LATE_MARK_DIRTY,
        LEGACY
    }

    public enum FaultStatus {
        QUARANTINED_ACTIVE,
        RESOLVED_CLEARED,
        RESOLVED_WRITTEN_OFF
    }

    public enum FaultResolutionResult {
        CLEARED,
        WRITTEN_OFF,
        DENIED_UNAUTHORIZED,
        DENIED_WRONG_INSTANCE,
        DENIED_STALE_OR_MISMATCH_ID,
        DENIED_NO_ACTIVE_FAULT,
        DENIED_DEBT_REQUIRES_WRITEOFF
    }

    public static final class FaultEntry {

        public final String sourceKind;
        public final String sourceId;
        public final String resourceKey;
        public final long knownDeficit;
        public final long unknownMin;
        public final long unknownMax;
        public final boolean persistenceUnconfirmed;

        public FaultEntry(String sourceKind, String sourceId, String resourceKey, long knownDeficit, long unknownMin,
            long unknownMax, boolean persistenceUnconfirmed) {
            if (knownDeficit < 0L) {
                throw new IllegalArgumentException("knownDeficit must be >= 0: " + knownDeficit);
            }
            if (unknownMin < 0L) {
                throw new IllegalArgumentException("unknownMin must be >= 0: " + unknownMin);
            }
            if (unknownMax < unknownMin) {
                throw new IllegalArgumentException("unknownMax (" + unknownMax + ") < unknownMin (" + unknownMin + ")");
            }
            this.sourceKind = sanitizeIdentifier(sourceKind, "unknown");
            this.sourceId = sanitizeIdentifier(sourceId, "");
            this.resourceKey = sanitizeIdentifier(resourceKey, "unknown");
            this.knownDeficit = knownDeficit;
            this.unknownMin = unknownMin;
            this.unknownMax = unknownMax;
            this.persistenceUnconfirmed = persistenceUnconfirmed;
        }

        public boolean hasDebt() {
            return knownDeficit > 0L || unknownMax > 0L;
        }

        public FaultEntry copy() {
            return new FaultEntry(
                sourceKind,
                sourceId,
                resourceKey,
                knownDeficit,
                unknownMin,
                unknownMax,
                persistenceUnconfirmed);
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof FaultEntry other)) return false;
            return knownDeficit == other.knownDeficit && unknownMin == other.unknownMin
                && unknownMax == other.unknownMax
                && persistenceUnconfirmed == other.persistenceUnconfirmed
                && sourceKind.equals(other.sourceKind)
                && sourceId.equals(other.sourceId)
                && resourceKey.equals(other.resourceKey);
        }

        @Override
        public int hashCode() {
            return Objects
                .hash(sourceKind, sourceId, resourceKey, knownDeficit, unknownMin, unknownMax, persistenceUnconfirmed);
        }
    }

    /** Immutable outcome of a single resolution evaluation against an active fault. */
    public static final class ResolutionOutcome {

        public final FaultResolutionResult result;
        public final CenterAdmissionFault resultingFault;

        public ResolutionOutcome(FaultResolutionResult result, CenterAdmissionFault resultingFault) {
            this.result = Objects.requireNonNull(result, "result");
            this.resultingFault = resultingFault;
        }

        public boolean isResolved() {
            return result == FaultResolutionResult.CLEARED || result == FaultResolutionResult.WRITTEN_OFF;
        }
    }

    /**
     * Pure-Java single-use active fault gate enforcing authorization, controller instance binding, exact fault UUID
     * matching, debt-requires-writeoff, and single-use consumption.
     */
    public static final class FaultGate {

        private final String instanceId;
        private CenterAdmissionFault activeFault;

        public FaultGate(String instanceId) {
            this.instanceId = sanitizeIdentifier(instanceId, "default");
        }

        public String instanceId() {
            return instanceId;
        }

        public CenterAdmissionFault activeFault() {
            return activeFault == null ? null : activeFault.copy();
        }

        public boolean hasActiveFault() {
            return activeFault != null && activeFault.status == FaultStatus.QUARANTINED_ACTIVE;
        }

        public void quarantine(CenterAdmissionFault fault) {
            Objects.requireNonNull(fault, "fault");
            if (fault.status != FaultStatus.QUARANTINED_ACTIVE) {
                this.activeFault = null;
                return;
            }
            this.activeFault = fault.copy();
        }

        public ResolutionOutcome tryResolve(boolean authorized, String targetInstanceId, UUID requestedFaultId,
            boolean writeOff) {
            ResolutionOutcome outcome = evaluateResolution(
                activeFault,
                authorized,
                this.instanceId.equals(targetInstanceId),
                requestedFaultId,
                writeOff);
            if (outcome.isResolved()) {
                this.activeFault = null;
            }
            return outcome;
        }
    }

    public final int schemaVersion;
    public final UUID faultId;
    public final FaultStage stage;
    public final long batchSequence;
    public final long createdTick;
    public final FaultStatus status;
    public final boolean hasUnresolvedDebt;
    public final List<FaultEntry> entries;
    public final String summaryCode;

    public CenterAdmissionFault(int schemaVersion, UUID faultId, FaultStage stage, long batchSequence, long createdTick,
        FaultStatus status, boolean hasUnresolvedDebt, List<FaultEntry> entries, String summaryCode) {
        this.schemaVersion = schemaVersion >= CURRENT_SCHEMA_VERSION ? schemaVersion : CURRENT_SCHEMA_VERSION;
        this.faultId = Objects.requireNonNull(faultId, "faultId");
        this.stage = Objects.requireNonNull(stage, "stage");
        this.batchSequence = batchSequence;
        this.createdTick = createdTick;
        this.status = Objects.requireNonNull(status, "status");
        List<FaultEntry> copied = copyEntries(entries);
        this.entries = Collections.unmodifiableList(copied);
        boolean entryDebt = false;
        for (FaultEntry entry : copied) {
            if (entry.hasDebt()) {
                entryDebt = true;
                break;
            }
        }
        this.hasUnresolvedDebt = hasUnresolvedDebt || entryDebt;
        this.summaryCode = sanitizeSummaryCode(summaryCode);
    }

    public static CenterAdmissionFault createActive(FaultStage stage, long batchSequence, long createdTick,
        boolean hasUnresolvedDebt, List<FaultEntry> entries, String summaryCode) {
        return new CenterAdmissionFault(
            CURRENT_SCHEMA_VERSION,
            UUID.randomUUID(),
            stage,
            batchSequence,
            createdTick,
            FaultStatus.QUARANTINED_ACTIVE,
            hasUnresolvedDebt,
            entries,
            summaryCode);
    }

    public CenterAdmissionFault withStatus(FaultStatus newStatus) {
        return new CenterAdmissionFault(
            schemaVersion,
            faultId,
            stage,
            batchSequence,
            createdTick,
            newStatus,
            hasUnresolvedDebt,
            entries,
            summaryCode);
    }

    public CenterAdmissionFault copy() {
        return new CenterAdmissionFault(
            schemaVersion,
            faultId,
            stage,
            batchSequence,
            createdTick,
            status,
            hasUnresolvedDebt,
            entries,
            summaryCode);
    }

    /**
     * Evaluates a fault resolution request against an active fault snapshot. Precedence:
     * unauthorized -> wrong instance -> no active fault -> stale/mismatched ID -> debt requires write-off -> resolve.
     */
    public static ResolutionOutcome evaluateResolution(CenterAdmissionFault activeFault, boolean authorized,
        boolean instanceMatches, UUID requestedFaultId, boolean writeOff) {
        if (!authorized) {
            return new ResolutionOutcome(FaultResolutionResult.DENIED_UNAUTHORIZED, activeFault);
        }
        if (!instanceMatches) {
            return new ResolutionOutcome(FaultResolutionResult.DENIED_WRONG_INSTANCE, activeFault);
        }
        if (activeFault == null || activeFault.status != FaultStatus.QUARANTINED_ACTIVE) {
            return new ResolutionOutcome(FaultResolutionResult.DENIED_NO_ACTIVE_FAULT, activeFault);
        }
        if (requestedFaultId == null || !activeFault.faultId.equals(requestedFaultId)) {
            return new ResolutionOutcome(FaultResolutionResult.DENIED_STALE_OR_MISMATCH_ID, activeFault);
        }
        if (!writeOff && activeFault.hasUnresolvedDebt) {
            return new ResolutionOutcome(FaultResolutionResult.DENIED_DEBT_REQUIRES_WRITEOFF, activeFault);
        }
        FaultStatus resolvedStatus = writeOff ? FaultStatus.RESOLVED_WRITTEN_OFF : FaultStatus.RESOLVED_CLEARED;
        FaultResolutionResult result = writeOff ? FaultResolutionResult.WRITTEN_OFF : FaultResolutionResult.CLEARED;
        return new ResolutionOutcome(result, activeFault.withStatus(resolvedStatus));
    }

    /**
     * Sanitizes a machine/localization key so {@code Throwable.getMessage()} text, stack traces, whitespace, control
     * characters, or unbounded strings can never be stored.
     */
    public static String sanitizeSummaryCode(String raw) {
        if (raw == null) {
            return DEFAULT_SUMMARY_CODE;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return DEFAULT_SUMMARY_CODE;
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.contains("exception") || lower.contains("throwable")
            || lower.contains("error:")
            || lower.contains("java.")
            || lower.contains("javax.")
            || lower.contains("\tat ")
            || lower.contains(" at ")) {
            return DEFAULT_SUMMARY_CODE;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            boolean allowed = (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                || (c >= '0' && c <= '9')
                || c == '.'
                || c == '_'
                || c == '-';
            if (!allowed) {
                return DEFAULT_SUMMARY_CODE;
            }
        }
        if (trimmed.length() > MAX_SUMMARY_CODE_LENGTH) {
            return trimmed.substring(0, MAX_SUMMARY_CODE_LENGTH);
        }
        return trimmed;
    }

    private static String sanitizeIdentifier(String raw, String fallback) {
        if (raw == null) {
            return fallback;
        }
        StringBuilder sb = new StringBuilder(Math.min(raw.length(), MAX_FIELD_LENGTH));
        for (int i = 0; i < raw.length() && sb.length() < MAX_FIELD_LENGTH; i++) {
            char c = raw.charAt(i);
            if (c >= 0x20 && c != 0x7F) {
                sb.append(c);
            }
        }
        String cleaned = sb.toString()
            .trim();
        return cleaned.isEmpty() ? fallback : cleaned;
    }

    private static List<FaultEntry> copyEntries(List<FaultEntry> entries) {
        if (entries == null || entries.isEmpty()) {
            return Collections.emptyList();
        }
        List<FaultEntry> out = new ArrayList<>(entries.size());
        for (FaultEntry entry : entries) {
            if (entry != null) {
                out.add(entry.copy());
            }
        }
        return out;
    }

    // -------------------------------------------------------------------------
    // NBT Codec Helpers (v2 + Legacy v1 Migration, Deep-Copy Isolated)
    // -------------------------------------------------------------------------

    public NBTTagCompound toNBT() {
        return toNBT(this);
    }

    public static NBTTagCompound toNBT(CenterAdmissionFault fault) {
        if (fault == null) {
            return null;
        }
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("SchemaVersion", CURRENT_SCHEMA_VERSION);
        tag.setLong("FaultIdMost", fault.faultId.getMostSignificantBits());
        tag.setLong("FaultIdLeast", fault.faultId.getLeastSignificantBits());
        tag.setString("Stage", fault.stage.name());
        tag.setLong("BatchSequence", fault.batchSequence);
        tag.setLong("CreatedTick", fault.createdTick);
        tag.setString("Status", fault.status.name());
        tag.setBoolean("HasUnresolvedDebt", fault.hasUnresolvedDebt);
        tag.setString("SummaryCode", sanitizeSummaryCode(fault.summaryCode));

        NBTTagList entryList = new NBTTagList();
        for (FaultEntry entry : fault.entries) {
            NBTTagCompound row = new NBTTagCompound();
            row.setString("SourceKind", entry.sourceKind);
            row.setString("SourceId", entry.sourceId);
            row.setString("ResourceKey", entry.resourceKey);
            row.setLong("KnownDeficit", entry.knownDeficit);
            row.setLong("UnknownMin", entry.unknownMin);
            row.setLong("UnknownMax", entry.unknownMax);
            row.setBoolean("PersistenceUnconfirmed", entry.persistenceUnconfirmed);
            entryList.appendTag(row);
        }
        tag.setTag("Entries", entryList);
        return (NBTTagCompound) tag.copy();
    }

    public static CenterAdmissionFault fromNBT(NBTTagCompound rawTag) {
        if (rawTag == null) {
            return null;
        }
        NBTTagCompound tag = (NBTTagCompound) rawTag.copy();
        if (tag.hasKey("SchemaVersion", 3) && tag.getInteger("SchemaVersion") >= CURRENT_SCHEMA_VERSION) {
            return readV2(tag);
        }
        return migrateLegacyV1(tag);
    }

    private static CenterAdmissionFault readV2(NBTTagCompound tag) {
        UUID faultId;
        if (tag.hasKey("FaultIdMost", 4) && tag.hasKey("FaultIdLeast", 4)) {
            faultId = new UUID(tag.getLong("FaultIdMost"), tag.getLong("FaultIdLeast"));
        } else if (tag.hasKey("FaultId", 8)) {
            faultId = parseUuidOrRandom(tag.getString("FaultId"));
        } else {
            faultId = UUID.randomUUID();
        }
        FaultStage stage = parseEnum(FaultStage.class, tag.getString("Stage"), FaultStage.LEGACY);
        long batchSequence = tag.getLong("BatchSequence");
        long createdTick = tag.getLong("CreatedTick");
        FaultStatus status = parseEnum(FaultStatus.class, tag.getString("Status"), FaultStatus.QUARANTINED_ACTIVE);
        if (status != FaultStatus.QUARANTINED_ACTIVE) {
            return null;
        }
        boolean hasUnresolvedDebt = tag.getBoolean("HasUnresolvedDebt");
        String summaryCode = sanitizeSummaryCode(tag.getString("SummaryCode"));

        List<FaultEntry> entries = new ArrayList<>();
        if (tag.hasKey("Entries", 9)) {
            NBTTagList list = tag.getTagList("Entries", 10);
            for (int i = 0; i < list.tagCount(); i++) {
                NBTTagCompound row = list.getCompoundTagAt(i);
                long knownDeficit = Math.max(0L, row.getLong("KnownDeficit"));
                long unknownMin = Math.max(0L, row.getLong("UnknownMin"));
                long unknownMax = Math.max(unknownMin, row.getLong("UnknownMax"));
                entries.add(
                    new FaultEntry(
                        row.getString("SourceKind"),
                        row.getString("SourceId"),
                        row.getString("ResourceKey"),
                        knownDeficit,
                        unknownMin,
                        unknownMax,
                        row.getBoolean("PersistenceUnconfirmed")));
            }
        }
        return new CenterAdmissionFault(
            CURRENT_SCHEMA_VERSION,
            faultId,
            stage,
            batchSequence,
            createdTick,
            status,
            hasUnresolvedDebt,
            entries,
            summaryCode);
    }

    private static CenterAdmissionFault migrateLegacyV1(NBTTagCompound tag) {
        String reason = tag.hasKey("Reason", 8) ? tag.getString("Reason") : DEFAULT_SUMMARY_CODE;
        long sequence = tag.getLong("Sequence");
        long createdTick = tag.hasKey("CreatedTick", 4) ? tag.getLong("CreatedTick") : 0L;
        boolean hasItems = tag.hasKey("Items", 9);
        boolean hasActual = tag.hasKey("ActualAtFailure");
        long actualAtFailure = hasActual ? tag.getLong("ActualAtFailure") : 0L;

        List<FaultEntry> entries = new ArrayList<>();
        boolean anyDebt = false;

        if (hasItems) {
            NBTTagList items = tag.getTagList("Items", 10);
            for (int i = 0; i < items.tagCount(); i++) {
                NBTTagCompound itemTag = items.getCompoundTagAt(i);
                String resourceKey = extractLegacyResourceKey(itemTag, i);
                long knownDeficit = extractLegacyPositiveLong(itemTag, "KnownDeficit", "Deficit", "Amount", "Count");
                long unknownMax = extractLegacyPositiveLong(itemTag, "UnknownMax", "Unknown");
                if (knownDeficit > 0L || unknownMax > 0L) {
                    anyDebt = true;
                }
                entries.add(
                    new FaultEntry("LEGACY", "legacy_item_" + i, resourceKey, knownDeficit, 0L, unknownMax, false));
            }
        }

        if (hasActual) {
            if (actualAtFailure > 0L) {
                anyDebt = true;
                entries.add(new FaultEntry("LEGACY", "legacy_actual", "legacy.actual", actualAtFailure, 0L, 0L, false));
            } else if (actualAtFailure < 0L) {
                // Legacy -1L sentinel denotes unknown failure magnitude.
                anyDebt = true;
                entries.add(new FaultEntry("LEGACY", "legacy_actual", "legacy.unknown", 0L, 0L, 1L, false));
            }
        }

        if (!hasItems && !hasActual) {
            // Legacy v1 working_steam / minimal fault tags omit both Items and ActualAtFailure;
            // conservatively assume unresolved debt so they cannot be cleared without explicit write-off.
            anyDebt = true;
        }

        return new CenterAdmissionFault(
            CURRENT_SCHEMA_VERSION,
            UUID.randomUUID(),
            FaultStage.LEGACY,
            sequence,
            createdTick,
            FaultStatus.QUARANTINED_ACTIVE,
            anyDebt,
            entries,
            sanitizeSummaryCode(reason));
    }

    private static String extractLegacyResourceKey(NBTTagCompound itemTag, int index) {
        if (itemTag.hasKey("ResourceKey", 8)) return itemTag.getString("ResourceKey");
        if (itemTag.hasKey("Key", 8)) return itemTag.getString("Key");
        if (itemTag.hasKey("Name", 8)) return itemTag.getString("Name");
        if (itemTag.hasKey("id", 8)) return itemTag.getString("id");
        if (itemTag.hasKey("id", 2)) return "item:" + itemTag.getShort("id") + "@" + itemTag.getShort("Damage");
        return "legacy.item." + index;
    }

    private static long extractLegacyPositiveLong(NBTTagCompound tag, String... keys) {
        for (String key : keys) {
            if (tag.hasKey(key)) {
                long value = tag.getLong(key);
                if (value > 0L) {
                    return value;
                }
                int intVal = tag.getInteger(key);
                if (intVal > 0) {
                    return intVal;
                }
            }
        }
        return 0L;
    }

    private static UUID parseUuidOrRandom(String raw) {
        try {
            return UUID.fromString(raw);
        } catch (IllegalArgumentException ignored) {
            return UUID.randomUUID();
        }
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String name, E fallback) {
        if (name == null || name.isEmpty()) {
            return fallback;
        }
        try {
            return Enum.valueOf(enumType, name);
        } catch (IllegalArgumentException ignored) {
            return fallback;
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (!(obj instanceof CenterAdmissionFault other)) return false;
        return schemaVersion == other.schemaVersion && batchSequence == other.batchSequence
            && createdTick == other.createdTick
            && hasUnresolvedDebt == other.hasUnresolvedDebt
            && faultId.equals(other.faultId)
            && stage == other.stage
            && status == other.status
            && entries.equals(other.entries)
            && summaryCode.equals(other.summaryCode);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
            schemaVersion,
            faultId,
            stage,
            batchSequence,
            createdTick,
            status,
            hasUnresolvedDebt,
            entries,
            summaryCode);
    }
}
