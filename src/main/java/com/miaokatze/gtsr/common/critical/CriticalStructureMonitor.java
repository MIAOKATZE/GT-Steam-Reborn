// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.critical;

import java.util.BitSet;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;

/** Server-thread incremental validation. A failed round cannot restore validity midway through repairs. */
public final class CriticalStructureMonitor {

    public enum Sample {
        MATCH,
        BROKEN,
        UNLOADED
    }

    public enum Status {
        PENDING,
        VALID,
        BROKEN,
        UNLOADED
    }

    public static final int MAX_CHECKS_PER_TICK = 128;
    public static final int MAX_INITIAL_CHECKS_PER_TICK = 1024;
    public static final long INITIAL_SCAN_NANOS = 350_000L;
    private int cursor, count, lastChecks;
    private long revision;
    private boolean valid, roundClean = true;
    private boolean knownBroken;
    private final BitSet rechecks = new BitSet();
    private final BitSet missing = new BitSet();
    private final BitSet unavailable = new BitSet();
    private boolean fullRound = true;

    private void clearSamples() {
        rechecks.clear();
        missing.clear();
        unavailable.clear();
        fullRound = true;
    }

    private boolean initialSweep = true;
    private Status status = Status.PENDING;
    private Sample loom = Sample.MATCH;
    private long completedRounds;

    public void reset() {
        loom = Sample.MATCH;
        resetSamples();
    }

    private void resetSamples() {
        cursor = count = lastChecks = 0;
        revision++;
        valid = false;
        roundClean = true;
        knownBroken = false;
        clearSamples();
        initialSweep = true;
        status = Status.PENDING;
    }

    /** Seed a verified construction. Later changes require fresh evidence at their exact indices. */
    void primeConstruction(int total) {
        reset();
        completedRounds = 0;
        count = total;
        valid = total > 0;
        initialSweep = false;
        status = valid ? Status.VALID : Status.PENDING;
    }

    /** Resume a previously verified shape and immediately begin its bounded reload recheck. */
    public void restoreValidation(int total) {
        primeConstruction(total);
        requestFastSweep();
    }

    /** A manual loom verdict gates operation independently of indexed cells and paid placement losses. */
    void observeLoom(boolean geometryValid, boolean pending) {
        if (!pending) loom = geometryValid ? Sample.MATCH : Sample.BROKEN;
        else if (loom != Sample.BROKEN) loom = Sample.UNLOADED;
    }

    /** Revokes the cached result without restarting the sweep at its first voxel. */
    public void invalidate() {
        if (!initialSweep) requestFastSweep();
        valid = false;
        roundClean = false;
        knownBroken = true;
        status = Status.BROKEN;
    }

    /** Retain the verified prefix. Changes behind the cursor are sampled again before publication. */
    void cellChanged(int index) {
        if (index < 0 || index >= count) return; // An uninitialised layout is always swept in full.
        if (!initialSweep) {
            if (!roundClean) {
                requestFastSweep();
            } else {
                initialSweep = true;
                fullRound = false;
                cursor = count;
            }
        }
        if (index < cursor) rechecks.set(index);
        revision++;
        valid = false;
        status = knownBroken ? Status.BROKEN : Status.PENDING;
    }

    /** The durable ownership journal has already witnessed a removal, even if the block is replaced. */
    void lostPlacement(int index) {
        if (index < 0 || index >= count) {
            invalidate();
            return;
        }
        cellChanged(index);
        missing.set(index);
        knownBroken = true;
        status = Status.BROKEN;
    }

    /** Dependency changes are inconclusive until sampled; never invent damage from an event alone. */
    public void dependencyChanged() {
        requestFastSweep();
        valid = false;
        status = knownBroken ? Status.BROKEN : Status.PENDING;
    }

    /** A diagnostic sweep keeps the current verdict until a real mismatch or a complete round replaces it. */
    public void requestFastSweep() {
        cursor = lastChecks = 0;
        revision++;
        roundClean = true;
        clearSamples();
        initialSweep = true;
    }

    public boolean tick(int total, IntPredicate matches) {
        return tickSamples(total, index -> matches.test(index) ? Sample.MATCH : Sample.BROKEN);
    }

    /** Missing chunks are unknown, never evidence of a missing block. Recheck the full round after IO. */
    public void pauseUnloaded() {
        if (status != Status.UNLOADED) {
            cursor = 0;
            revision++;
            roundClean = true;
            clearSamples();
        }
        lastChecks = 0;
        valid = false;
        initialSweep = true;
        status = knownBroken ? Status.BROKEN : Status.UNLOADED;
    }

    public boolean tickSamples(int total, IntFunction<Sample> samples) {
        return tickSamples(total, 1, samples);
    }

    /** A multiplexing caller reports how often the monitor receives a server-thread slice. */
    public boolean tickSamples(int total, int elapsedTicks, IntFunction<Sample> samples) {
        return tickSamples(total, elapsedTicks, Integer.MAX_VALUE, samples);
    }

    /** Multiplexed structures share a per-tick sampling limit; stable structures incur no sampling debt. */
    public boolean tickSamples(int total, int elapsedTicks, int maxChecks, IntFunction<Sample> samples) {
        lastChecks = 0;
        if (total <= 0) {
            reset();
            return false;
        }
        if (count != total) {
            resetSamples();
            count = total;
        }
        // Stable verdicts are invalidated by indexed world/native lifecycle events, not a periodic full sweep.
        if (!initialSweep) return valid && loom == Sample.MATCH;
        status = knownBroken ? Status.BROKEN
            : !unavailable.isEmpty() ? Status.UNLOADED : valid ? Status.VALID : Status.PENDING;
        int budget = Math.min(MAX_INITIAL_CHECKS_PER_TICK, Math.max(0, maxChecks));
        long deadline = System.nanoTime() + INITIAL_SCAN_NANOS;
        long scanningRevision = revision;
        int nextDirty = 0;
        for (int i = 0; i < budget; i++) {
            int index = cursor < count ? cursor : rechecks.nextSetBit(nextDirty);
            if (index < 0) break;
            Sample sample = samples.apply(index);
            if (scanningRevision != revision) return false;
            if (cursor < count) cursor++;
            else {
                rechecks.clear(index);
                nextDirty = index + 1;
            }
            lastChecks++;
            unavailable.set(index, sample == Sample.UNLOADED);
            // A temporarily missing GT tile cannot disprove damage already seen at the same cell.
            if (sample != Sample.UNLOADED) missing.set(index, sample == Sample.BROKEN);
            if (sample != Sample.MATCH) {
                valid = false;
                knownBroken |= sample == Sample.BROKEN;
                status = knownBroken ? Status.BROKEN : Status.UNLOADED;
            }
            if ((lastChecks & 31) == 0 && System.nanoTime() >= deadline) break;
        }
        if (cursor == count && rechecks.isEmpty()) {
            valid = roundClean && missing.isEmpty() && unavailable.isEmpty();
            knownBroken = !roundClean || !missing.isEmpty() || !unavailable.isEmpty() && knownBroken;
            status = knownBroken ? Status.BROKEN : !unavailable.isEmpty() ? Status.UNLOADED : Status.VALID;
            cursor = 0;
            if (fullRound) completedRounds++;
            initialSweep = false;
        }
        return valid && loom == Sample.MATCH;
    }

    public Status getStatus() {
        if (loom == Sample.BROKEN) return Status.BROKEN;
        if (loom == Sample.UNLOADED && !knownBroken) return Status.UNLOADED;
        return status;
    }

    public boolean isFastSweep() {
        return initialSweep;
    }

    public boolean hasKnownDamage() {
        return knownBroken || loom == Sample.BROKEN;
    }

    /** Optional work ports follow the structure in the sample order. Ignore stale layouts. */
    BitSet damagedPorts(int geometrySize, int ports) {
        return ports > 0 && count == geometrySize + ports ? missing.get(geometrySize, count) : new BitSet();
    }

    public int getLastChecks() {
        return lastChecks;
    }

    public long getCompletedRounds() {
        return completedRounds;
    }
}
