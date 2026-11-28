// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.critical;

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
    private boolean roundUnloaded;
    private boolean initialSweep = true;
    private Status status = Status.PENDING;
    private long completedRounds;

    public void reset() {
        cursor = count = lastChecks = 0;
        revision++;
        valid = false;
        roundClean = true;
        knownBroken = false;
        roundUnloaded = false;
        initialSweep = true;
        status = Status.PENDING;
    }

    /** Trust only a just-finished paid construction; the next ordinary sweep starts at zero. */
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

    /** Revokes the cached result without restarting the sweep at its first voxel. */
    public void invalidate() {
        if (!initialSweep) requestFastSweep();
        valid = false;
        roundClean = false;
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
        roundUnloaded = false;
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
            roundUnloaded = false;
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
            reset();
            count = total;
        }
        // Stable verdicts are invalidated by indexed world/native lifecycle events, not a periodic full sweep.
        if (!initialSweep) return valid;
        status = knownBroken ? Status.BROKEN : roundUnloaded ? Status.UNLOADED : valid ? Status.VALID : Status.PENDING;
        int budget = Math.min(MAX_INITIAL_CHECKS_PER_TICK, Math.max(0, maxChecks));
        long deadline = System.nanoTime() + INITIAL_SCAN_NANOS;
        long scanningRevision = revision;
        for (int i = 0; i < budget && cursor < count; i++) {
            Sample sample = samples.apply(cursor);
            // A callback can mutate a dependency while sampling. Never publish its obsolete round.
            if (scanningRevision != revision) return false;
            cursor++;
            lastChecks++;
            if (sample == Sample.UNLOADED) {
                // Keep visiting loaded cells: an early unknown chunk must not hide later real damage.
                roundUnloaded = true;
                valid = false;
                initialSweep = true;
                status = knownBroken ? Status.BROKEN : Status.UNLOADED;
            }
            if (sample == Sample.BROKEN) invalidate();
            if (initialSweep && (lastChecks & 31) == 0 && System.nanoTime() >= deadline) break;
        }
        if (cursor == count) {
            valid = roundClean && !roundUnloaded;
            knownBroken = !roundClean || roundUnloaded && knownBroken;
            status = knownBroken ? Status.BROKEN : roundUnloaded ? Status.UNLOADED : Status.VALID;
            roundClean = true;
            cursor = 0;
            completedRounds++;
            // Completed unknown rounds wait for availability events rather than repeatedly scanning geometry.
            initialSweep = false;
            roundUnloaded = false;
        }
        return valid;
    }

    public Status getStatus() {
        return status;
    }

    public boolean isFastSweep() {
        return initialSweep;
    }

    public boolean hasKnownDamage() {
        return knownBroken;
    }

    public int getLastChecks() {
        return lastChecks;
    }

    public long getCompletedRounds() {
        return completedRounds;
    }
}
