// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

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

    public interface TransactionHooks {

        boolean startAwareWindow();

        boolean snapshotAndPlan();

        boolean validateAndStageOutputs();

        CenterPhase2Logic.AtomicDebitOutcome executeDebits();

        boolean endAwareWindow();

        boolean rollbackCommittedDebits();

        void publishCommit();

        void quarantineFault(String reason, int failedIndex, long actualAtFailure);
    }

    public static final class SingleTickTransaction {

        private SingleTickTransaction() {}

        public static TransactionOutcome run(TransactionHooks hooks) {
            if (hooks == null) {
                throw new IllegalArgumentException("hooks must not be null");
            }
            boolean windowStarted;
            try {
                windowStarted = hooks.startAwareWindow();
            } catch (RuntimeException failure) {
                return TransactionOutcome.FAILED_ROLLED_BACK;
            }
            if (!windowStarted) {
                return TransactionOutcome.FAILED_ROLLED_BACK;
            }

            TransactionOutcome earlyOutcome = null;
            CenterPhase2Logic.AtomicDebitOutcome failedDebit = null;
            boolean debitsCommitted = false;
            boolean endWindowOk = false;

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
                        earlyOutcome = TransactionOutcome.FAILED_ROLLED_BACK;
                        outcome = null;
                    }
                    if (earlyOutcome == null) {
                        if (outcome == null || !outcome.committed) {
                            if (outcome != null && !outcome.rolledBackCleanly) {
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
                if (windowStarted) {
                    try {
                        endWindowOk = hooks.endAwareWindow();
                    } catch (RuntimeException failure) {
                        endWindowOk = false;
                    }
                }
            }

            if (!debitsCommitted) {
                if (earlyOutcome == TransactionOutcome.QUARANTINED && failedDebit != null) {
                    hooks
                        .quarantineFault("debit_rollback_failed", failedDebit.failedIndex, failedDebit.actualAtFailure);
                }
                return earlyOutcome != null ? earlyOutcome : TransactionOutcome.FAILED_ROLLED_BACK;
            }

            if (!endWindowOk) {
                boolean rolledBackCleanly;
                try {
                    rolledBackCleanly = hooks.rollbackCommittedDebits();
                } catch (RuntimeException failure) {
                    rolledBackCleanly = false;
                }
                if (!rolledBackCleanly) {
                    hooks.quarantineFault("aware_window", -1, -1L);
                    return TransactionOutcome.QUARANTINED;
                }
                return TransactionOutcome.FAILED_ROLLED_BACK;
            }

            hooks.publishCommit();
            return TransactionOutcome.COMMITTED;
        }
    }
}
