// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java single-tick atomic kernel for {@link MTEMineralIntegrationCenter}.
 * Zero MC/GT/AE2 {@code <clinit>} dependency so unit and property tests execute directly against production logic.
 */
public final class CenterSingleTickKernel {

    public static final int[] BACKOFF_STEPS = { 1, 2, 4, 8, 20 };
    public static final int BATCH_INTERVAL_TICKS = 20;
    public static final int ACTION_NONE = 0;
    public static final int ACTION_DIRTY = 1;
    public static final int ACTION_COOLING = 2;

    public static final String STAGE_WINDOW_OPEN = "WINDOW_OPEN";
    public static final String STAGE_DEBIT_ROLLBACK = "DEBIT_ROLLBACK";
    public static final String STAGE_DEBIT_THREW = "DEBIT_THREW";
    public static final String STAGE_WINDOW_CLOSE = "WINDOW_CLOSE";
    public static final String STAGE_OUTPUT_COMMIT = "OUTPUT_COMMIT";
    public static final String STAGE_LATE_MARK_DIRTY = "LATE_MARK_DIRTY";

    private final BackoffScheduler backoff = new BackoffScheduler();
    private final MaintenanceBatcher maintenance = new MaintenanceBatcher();

    public CenterSingleTickKernel() {}

    public static boolean canShortCircuitStructureTick(boolean legacyClaimsEmpty, int unconvertedModuleCount,
        boolean geometryDirty, boolean attachClaims, int reviewSectors, boolean facingMatches, boolean towerFastSweep,
        boolean anySectorFastSweep) {
        return legacyClaimsEmpty && unconvertedModuleCount == 0
            && !geometryDirty
            && !attachClaims
            && reviewSectors == 0
            && facingMatches
            && !towerFastSweep
            && !anySectorFastSweep;
    }

    public BackoffScheduler backoff() {
        return backoff;
    }

    public MaintenanceBatcher maintenance() {
        return maintenance;
    }

    public void wakeUp() {
        backoff.wakeUp();
    }

    public void reset() {
        backoff.reset();
        maintenance.reset();
    }

    public static final class BackoffScheduler {

        private int stepIndex;
        private long nextProbeTick;
        private boolean wakeupPending;

        public BackoffScheduler() {}

        public boolean shouldProbe(long currentTick) {
            if (wakeupPending) {
                wakeupPending = false;
                stepIndex = 0;
                nextProbeTick = currentTick;
                return true;
            }
            return currentTick >= nextProbeTick;
        }

        public void onIdle(long currentTick) {
            int delay = BACKOFF_STEPS[stepIndex];
            if (stepIndex < BACKOFF_STEPS.length - 1) {
                stepIndex++;
            }
            nextProbeTick = currentTick + delay;
        }

        public void onCommit(long currentTick) {
            stepIndex = 0;
            wakeupPending = false;
            nextProbeTick = currentTick + 1L;
        }

        public void wakeUp() {
            stepIndex = 0;
            nextProbeTick = 0L;
            wakeupPending = true;
        }

        public void reset() {
            stepIndex = 0;
            nextProbeTick = 0L;
            wakeupPending = false;
        }

        public int stepIndex() {
            return stepIndex;
        }

        public long nextProbeTick() {
            return nextProbeTick;
        }

        public boolean isWakeupPending() {
            return wakeupPending;
        }
    }

    public static final class MaintenanceBatcher {

        private boolean dirtyPending;
        private int dirtyTicks;
        private int coolingTicks;

        public MaintenanceBatcher() {}

        public int onWorkTick(boolean hasPendingCoolant, boolean hasCoolingRoom) {
            int actions = ACTION_NONE;
            dirtyPending = true;
            dirtyTicks++;
            if (dirtyTicks >= BATCH_INTERVAL_TICKS) {
                actions |= ACTION_DIRTY;
                dirtyTicks = 0;
                dirtyPending = false;
            }
            if (hasPendingCoolant) {
                coolingTicks++;
                if (!hasCoolingRoom || coolingTicks >= BATCH_INTERVAL_TICKS) {
                    actions |= ACTION_COOLING;
                    coolingTicks = 0;
                }
            }
            return actions;
        }

        public boolean consumeDirtyOnBoundary() {
            if (dirtyPending) {
                dirtyPending = false;
                dirtyTicks = 0;
                return true;
            }
            return false;
        }

        public void resetCoolingTimer() {
            coolingTicks = 0;
        }

        public void reset() {
            dirtyPending = false;
            dirtyTicks = 0;
            coolingTicks = 0;
        }

        public boolean isDirtyPending() {
            return dirtyPending;
        }

        public int dirtyTicks() {
            return dirtyTicks;
        }

        public int coolingTicks() {
            return coolingTicks;
        }
    }

    public enum TransactionOutcome {
        COMMITTED,
        IDLE_NO_WORK,
        BLOCKED_OUTPUT_FULL,
        FAILED_ROLLED_BACK,
        QUARANTINED
    }

    public enum WindowCloseStatus {
        OK,
        REJECTED,
        THREW_UNKNOWN,
        NULL_UNKNOWN
    }

    public static final class WindowCloseEntry {

        public final int hatchIndex;
        public final String hatchId;
        public final WindowCloseStatus status;

        public WindowCloseEntry(int hatchIndex, WindowCloseStatus status) {
            this(hatchIndex, "hatch#" + hatchIndex, status);
        }

        public WindowCloseEntry(int hatchIndex, String hatchId, WindowCloseStatus status) {
            this.hatchIndex = hatchIndex;
            this.hatchId = hatchId == null ? "" : hatchId;
            this.status = Objects.requireNonNull(status, "status");
        }

        public boolean isReversible() {
            return status == WindowCloseStatus.REJECTED;
        }
    }

    public static final class WindowCloseReceipt {

        public final List<WindowCloseEntry> entries;
        public final boolean allOk;

        public WindowCloseReceipt(List<WindowCloseEntry> entries, boolean allOk) {
            List<WindowCloseEntry> copied = entries == null ? Collections.emptyList() : new ArrayList<>(entries);
            boolean computedAllOk = allOk;
            for (WindowCloseEntry entry : copied) {
                Objects.requireNonNull(entry, "entry");
                if (entry.status != WindowCloseStatus.OK) {
                    computedAllOk = false;
                }
            }
            this.entries = Collections.unmodifiableList(copied);
            this.allOk = computedAllOk;
        }

        public static WindowCloseReceipt of(List<WindowCloseEntry> entries) {
            return new WindowCloseReceipt(entries, true);
        }

        public static WindowCloseReceipt okEmpty() {
            return new WindowCloseReceipt(Collections.emptyList(), true);
        }

        public static WindowCloseReceipt allOk(List<WindowCloseEntry> entries) {
            return new WindowCloseReceipt(entries, true);
        }

        public static WindowCloseReceipt threwUnknown(int hatchIndex) {
            return new WindowCloseReceipt(
                Collections.singletonList(new WindowCloseEntry(hatchIndex, WindowCloseStatus.THREW_UNKNOWN)),
                false);
        }

        public static WindowCloseReceipt nullUnknown(int hatchIndex) {
            return new WindowCloseReceipt(
                Collections.singletonList(new WindowCloseEntry(hatchIndex, WindowCloseStatus.NULL_UNKNOWN)),
                false);
        }

        public boolean anyOk() {
            for (WindowCloseEntry entry : entries) {
                if (entry.status == WindowCloseStatus.OK) {
                    return true;
                }
            }
            return false;
        }

        public boolean anyRejected() {
            for (WindowCloseEntry entry : entries) {
                if (entry.status == WindowCloseStatus.REJECTED) {
                    return true;
                }
            }
            return false;
        }

        public boolean anyUnknown() {
            for (WindowCloseEntry entry : entries) {
                if (entry.status == WindowCloseStatus.THREW_UNKNOWN || entry.status == WindowCloseStatus.NULL_UNKNOWN) {
                    return true;
                }
            }
            return false;
        }
    }

    public static final class RollbackReceipt {

        public final boolean clean;
        public final boolean anyUnknown;
        public final int rolledBackCount;
        public final int failedIndex;

        public RollbackReceipt(boolean clean, boolean anyUnknown, int rolledBackCount, int failedIndex) {
            this.clean = clean && !anyUnknown;
            this.anyUnknown = anyUnknown;
            this.rolledBackCount = Math.max(0, rolledBackCount);
            this.failedIndex = failedIndex;
        }

        public static RollbackReceipt clean(int rolledBackCount) {
            return new RollbackReceipt(true, false, rolledBackCount, -1);
        }

        public static RollbackReceipt failed(int rolledBackCount, int failedIndex, boolean anyUnknown) {
            return new RollbackReceipt(false, anyUnknown, rolledBackCount, failedIndex);
        }

        public static RollbackReceipt unknown(int failedIndex) {
            return new RollbackReceipt(false, true, 0, failedIndex);
        }
    }

    public static final class WindowOpenReceipt {

        public final boolean openSucceeded;
        public final int openedCount;
        public final int failedOpenIndex;
        public final RollbackReceipt openRollbackReceipt;

        public WindowOpenReceipt(boolean openSucceeded, int openedCount, int failedOpenIndex,
            RollbackReceipt openRollbackReceipt) {
            this.openSucceeded = openSucceeded;
            this.openedCount = Math.max(0, openedCount);
            this.failedOpenIndex = failedOpenIndex;
            this.openRollbackReceipt = openRollbackReceipt;
        }

        public static WindowOpenReceipt ok(int openedCount) {
            return new WindowOpenReceipt(true, openedCount, -1, null);
        }

        public static WindowOpenReceipt failed(int openedCount, int failedOpenIndex,
            RollbackReceipt openRollbackReceipt) {
            return new WindowOpenReceipt(false, openedCount, failedOpenIndex, openRollbackReceipt);
        }

        public boolean requiresQuarantine() {
            if (openSucceeded) {
                return false;
            }
            if (failedOpenIndex < 0) {
                return true;
            }
            return openRollbackReceipt == null || !openRollbackReceipt.clean || openRollbackReceipt.anyUnknown;
        }
    }

    public static final class PublishReceipt {

        public final boolean published;
        public final boolean markDirtyFailed;
        public final CenterOutputAccounting.OutputCommitReceipt outputReceipt;

        public PublishReceipt(boolean published, boolean markDirtyFailed,
            CenterOutputAccounting.OutputCommitReceipt outputReceipt) {
            this.published = published;
            this.markDirtyFailed = markDirtyFailed;
            this.outputReceipt = outputReceipt;
        }

        public static PublishReceipt ok() {
            return new PublishReceipt(true, false, null);
        }

        public static PublishReceipt lateMarkDirtyFailed() {
            return new PublishReceipt(true, true, null);
        }

        public static PublishReceipt of(boolean published, boolean markDirtyFailed,
            CenterOutputAccounting.OutputCommitReceipt outputReceipt) {
            return new PublishReceipt(published, markDirtyFailed, outputReceipt);
        }
    }

    public interface TransactionHooks {

        WindowOpenReceipt startAwareWindow();

        boolean snapshotAndPlan();

        boolean validateAndStageOutputs();

        CenterPhase2Logic.AtomicDebitOutcome executeDebits();

        WindowCloseReceipt endAwareWindow();

        RollbackReceipt rollbackCommittedDebits(WindowCloseReceipt closeReceipt);

        PublishReceipt publishCommit();

        void quarantineFault(String reason, int failedIndex, long actualAtFailure);
    }

    public static final class SingleTickTransaction {

        private SingleTickTransaction() {}

        public static TransactionOutcome run(TransactionHooks hooks) {
            if (hooks == null) {
                throw new IllegalArgumentException("hooks must not be null");
            }
            WindowOpenReceipt openReceipt;
            try {
                openReceipt = hooks.startAwareWindow();
            } catch (RuntimeException failure) {
                hooks.quarantineFault(STAGE_WINDOW_OPEN, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (openReceipt == null) {
                hooks.quarantineFault(STAGE_WINDOW_OPEN, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (!openReceipt.openSucceeded) {
                if (openReceipt.requiresQuarantine()) {
                    hooks.quarantineFault(STAGE_WINDOW_OPEN, openReceipt.failedOpenIndex, -1L);
                    return TransactionOutcome.QUARANTINED;
                }
                return TransactionOutcome.FAILED_ROLLED_BACK;
            }

            TransactionOutcome earlyOutcome = null;
            CenterPhase2Logic.AtomicDebitOutcome failedDebit = null;
            boolean debitThrew = false;
            boolean debitsCommitted = false;
            WindowCloseReceipt closeReceipt = null;

            try {
                boolean planned;
                try {
                    planned = hooks.snapshotAndPlan();
                } catch (RuntimeException failure) {
                    earlyOutcome = TransactionOutcome.FAILED_ROLLED_BACK;
                    planned = false;
                }
                if (earlyOutcome == null && !planned) {
                    earlyOutcome = TransactionOutcome.IDLE_NO_WORK;
                }

                if (earlyOutcome == null) {
                    boolean outputsReady;
                    try {
                        outputsReady = hooks.validateAndStageOutputs();
                    } catch (RuntimeException failure) {
                        earlyOutcome = TransactionOutcome.FAILED_ROLLED_BACK;
                        outputsReady = false;
                    }
                    if (earlyOutcome == null && !outputsReady) {
                        earlyOutcome = TransactionOutcome.BLOCKED_OUTPUT_FULL;
                    }
                }

                if (earlyOutcome == null) {
                    CenterPhase2Logic.AtomicDebitOutcome outcome;
                    try {
                        outcome = hooks.executeDebits();
                    } catch (RuntimeException failure) {
                        debitThrew = true;
                        earlyOutcome = TransactionOutcome.QUARANTINED;
                        outcome = null;
                    }
                    if (!debitThrew) {
                        if (outcome == null) {
                            debitThrew = true;
                            earlyOutcome = TransactionOutcome.QUARANTINED;
                        } else if (!outcome.committed) {
                            if (!outcome.rolledBackCleanly) {
                                failedDebit = outcome;
                                earlyOutcome = TransactionOutcome.QUARANTINED;
                            } else {
                                earlyOutcome = TransactionOutcome.FAILED_ROLLED_BACK;
                            }
                        } else {
                            debitsCommitted = true;
                        }
                    }
                }
            } finally {
                try {
                    closeReceipt = hooks.endAwareWindow();
                } catch (RuntimeException failure) {
                    closeReceipt = WindowCloseReceipt.threwUnknown(-1);
                }
                if (closeReceipt == null) {
                    closeReceipt = WindowCloseReceipt.nullUnknown(-1);
                }
            }

            if (!debitsCommitted) {
                if (debitThrew) {
                    hooks.quarantineFault(STAGE_DEBIT_THREW, -1, -1L);
                    return TransactionOutcome.QUARANTINED;
                }
                if (earlyOutcome == TransactionOutcome.QUARANTINED && failedDebit != null) {
                    hooks.quarantineFault(STAGE_DEBIT_ROLLBACK, failedDebit.failedIndex, failedDebit.actualAtFailure);
                    return TransactionOutcome.QUARANTINED;
                }
                if (!closeReceipt.allOk && closeReceipt.anyUnknown()) {
                    hooks.quarantineFault(STAGE_WINDOW_CLOSE, -1, -1L);
                    return TransactionOutcome.QUARANTINED;
                }
                return earlyOutcome != null ? earlyOutcome : TransactionOutcome.FAILED_ROLLED_BACK;
            }

            if (!closeReceipt.allOk) {
                RollbackReceipt rollbackReceipt;
                try {
                    rollbackReceipt = hooks.rollbackCommittedDebits(closeReceipt);
                } catch (RuntimeException failure) {
                    rollbackReceipt = RollbackReceipt.unknown(-1);
                }
                if (rollbackReceipt == null) {
                    rollbackReceipt = RollbackReceipt.unknown(-1);
                }
                boolean mustQuarantine = closeReceipt.anyOk() || closeReceipt.anyUnknown()
                    || !rollbackReceipt.clean
                    || rollbackReceipt.anyUnknown;
                if (mustQuarantine) {
                    hooks.quarantineFault(STAGE_WINDOW_CLOSE, rollbackReceipt.failedIndex, -1L);
                    return TransactionOutcome.QUARANTINED;
                }
                return TransactionOutcome.FAILED_ROLLED_BACK;
            }

            PublishReceipt publishReceipt;
            try {
                publishReceipt = hooks.publishCommit();
            } catch (RuntimeException failure) {
                hooks.quarantineFault(STAGE_OUTPUT_COMMIT, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (publishReceipt == null) {
                hooks.quarantineFault(STAGE_OUTPUT_COMMIT, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (publishReceipt.published && publishReceipt.markDirtyFailed) {
                hooks.quarantineFault(STAGE_LATE_MARK_DIRTY, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (!publishReceipt.published) {
                hooks.quarantineFault(STAGE_OUTPUT_COMMIT, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            if (publishReceipt.outputReceipt != null && publishReceipt.outputReceipt.hasFault()) {
                boolean onlyPersistenceUnconfirmed = publishReceipt.outputReceipt.persistenceUnconfirmed
                    && !publishReceipt.outputReceipt.hasUnattempted()
                    && !publishReceipt.outputReceipt.hasAttemptedUnknown();
                hooks
                    .quarantineFault(onlyPersistenceUnconfirmed ? STAGE_LATE_MARK_DIRTY : STAGE_OUTPUT_COMMIT, -1, -1L);
                return TransactionOutcome.QUARANTINED;
            }
            return TransactionOutcome.COMMITTED;
        }
    }
}
