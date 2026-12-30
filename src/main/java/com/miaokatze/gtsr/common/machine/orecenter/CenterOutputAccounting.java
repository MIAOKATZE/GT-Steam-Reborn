// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Pure-Java output commit accounting for {@link CenterBatchOutput} and {@link MTEMineralIntegrationCenter}.
 * Zero MC/GT/AE2 {@code <clinit>} dependency.
 * <p>
 * Enforces the exact per-product conservation invariant:
 * {@code confirmedAmount + unattemptedAmount + attemptedUnknownAmount == originalAmount}.
 */
public final class CenterOutputAccounting {

    private CenterOutputAccounting() {}

    public static final class Entry {

        public final int productIndex;
        public final String resourceKey;
        public final long originalAmount;
        public final long confirmedAmount;
        public final long unattemptedAmount;
        public final long attemptedUnknownAmount;

        public Entry(int productIndex, String resourceKey, long originalAmount, long confirmedAmount,
            long unattemptedAmount, long attemptedUnknownAmount) {
            if (productIndex < 0) {
                throw new IllegalArgumentException("productIndex must be >= 0: " + productIndex);
            }
            if (originalAmount < 0L || confirmedAmount < 0L || unattemptedAmount < 0L || attemptedUnknownAmount < 0L) {
                throw new IllegalArgumentException(
                    "All amounts must be >= 0 (original=" + originalAmount
                        + ", confirmed="
                        + confirmedAmount
                        + ", unattempted="
                        + unattemptedAmount
                        + ", attemptedUnknown="
                        + attemptedUnknownAmount
                        + ")");
            }
            long sum;
            try {
                sum = Math.addExact(Math.addExact(confirmedAmount, unattemptedAmount), attemptedUnknownAmount);
            } catch (ArithmeticException overflow) {
                throw new IllegalArgumentException("Output accounting sum overflowed long", overflow);
            }
            if (sum != originalAmount) {
                throw new IllegalArgumentException(
                    "Output accounting invariant violated: confirmed(" + confirmedAmount
                        + ") + unattempted("
                        + unattemptedAmount
                        + ") + attemptedUnknown("
                        + attemptedUnknownAmount
                        + ") != original("
                        + originalAmount
                        + ")");
            }
            this.productIndex = productIndex;
            this.resourceKey = resourceKey == null || resourceKey.isEmpty() ? "output#" + productIndex : resourceKey;
            this.originalAmount = originalAmount;
            this.confirmedAmount = confirmedAmount;
            this.unattemptedAmount = unattemptedAmount;
            this.attemptedUnknownAmount = attemptedUnknownAmount;
        }

        public Entry(String resourceKey, long originalAmount, long confirmedAmount, long unattemptedAmount,
            long attemptedUnknownAmount) {
            this(0, resourceKey, originalAmount, confirmedAmount, unattemptedAmount, attemptedUnknownAmount);
        }

        public boolean hasFault() {
            return unattemptedAmount > 0L || attemptedUnknownAmount > 0L;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof Entry other)) return false;
            return productIndex == other.productIndex && originalAmount == other.originalAmount
                && confirmedAmount == other.confirmedAmount
                && unattemptedAmount == other.unattemptedAmount
                && attemptedUnknownAmount == other.attemptedUnknownAmount
                && resourceKey.equals(other.resourceKey);
        }

        @Override
        public int hashCode() {
            return Objects.hash(
                productIndex,
                resourceKey,
                originalAmount,
                confirmedAmount,
                unattemptedAmount,
                attemptedUnknownAmount);
        }
    }

    public static final class OutputCommitReceipt {

        public final List<Entry> entries;
        public final boolean persistenceUnconfirmed;

        public OutputCommitReceipt(List<Entry> entries, boolean persistenceUnconfirmed) {
            List<Entry> copy = entries == null ? Collections.emptyList() : new ArrayList<>(entries);
            for (Entry entry : copy) {
                Objects.requireNonNull(entry, "entry");
            }
            this.entries = Collections.unmodifiableList(copy);
            this.persistenceUnconfirmed = persistenceUnconfirmed;
        }

        public boolean hasFault() {
            if (persistenceUnconfirmed) {
                return true;
            }
            for (Entry entry : entries) {
                if (entry.hasFault()) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasUnattempted() {
            for (Entry entry : entries) {
                if (entry.unattemptedAmount > 0L) {
                    return true;
                }
            }
            return false;
        }

        public boolean hasAttemptedUnknown() {
            for (Entry entry : entries) {
                if (entry.attemptedUnknownAmount > 0L) {
                    return true;
                }
            }
            return false;
        }

        public long totalOriginal() {
            long total = 0L;
            for (Entry entry : entries) {
                total = Math.addExact(total, entry.originalAmount);
            }
            return total;
        }

        public long totalConfirmed() {
            long total = 0L;
            for (Entry entry : entries) {
                total = Math.addExact(total, entry.confirmedAmount);
            }
            return total;
        }

        public long totalUnattempted() {
            long total = 0L;
            for (Entry entry : entries) {
                total = Math.addExact(total, entry.unattemptedAmount);
            }
            return total;
        }

        public long totalAttemptedUnknown() {
            long total = 0L;
            for (Entry entry : entries) {
                total = Math.addExact(total, entry.attemptedUnknownAmount);
            }
            return total;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof OutputCommitReceipt other)) return false;
            return persistenceUnconfirmed == other.persistenceUnconfirmed && entries.equals(other.entries);
        }

        @Override
        public int hashCode() {
            return Objects.hash(entries, persistenceUnconfirmed);
        }
    }

    /**
     * Stateful per-batch tracker that starts with every product fully {@code unattempted} and transitions exact
     * quantities to {@code confirmed} or {@code attemptedUnknown} as each fill/slot executes.
     */
    public static final class Tracker {

        private final String[] resourceKeys;
        private final long[] originalAmounts;
        private final long[] confirmedAmounts;
        private final long[] unattemptedAmounts;
        private final long[] attemptedUnknownAmounts;
        private boolean persistenceUnconfirmed;

        public Tracker(String[] resourceKeys, long[] originalAmounts) {
            Objects.requireNonNull(resourceKeys, "resourceKeys");
            Objects.requireNonNull(originalAmounts, "originalAmounts");
            if (resourceKeys.length != originalAmounts.length) {
                throw new IllegalArgumentException(
                    "resourceKeys length (" + resourceKeys.length
                        + ") != originalAmounts length ("
                        + originalAmounts.length
                        + ")");
            }
            int n = originalAmounts.length;
            this.resourceKeys = new String[n];
            this.originalAmounts = new long[n];
            this.confirmedAmounts = new long[n];
            this.unattemptedAmounts = new long[n];
            this.attemptedUnknownAmounts = new long[n];
            for (int i = 0; i < n; i++) {
                if (originalAmounts[i] < 0L) {
                    throw new IllegalArgumentException("originalAmount must be >= 0 at index " + i);
                }
                this.resourceKeys[i] = resourceKeys[i] == null || resourceKeys[i].isEmpty() ? "output#" + i
                    : resourceKeys[i];
                this.originalAmounts[i] = originalAmounts[i];
                this.unattemptedAmounts[i] = originalAmounts[i];
            }
        }

        public void markConfirmed(int productIndex, long amount) {
            validateTransition(productIndex, amount);
            unattemptedAmounts[productIndex] -= amount;
            confirmedAmounts[productIndex] = Math.addExact(confirmedAmounts[productIndex], amount);
        }

        public void markAttemptedUnknown(int productIndex, long amount) {
            validateTransition(productIndex, amount);
            unattemptedAmounts[productIndex] -= amount;
            attemptedUnknownAmounts[productIndex] = Math.addExact(attemptedUnknownAmounts[productIndex], amount);
        }

        public void markPersistenceUnconfirmed() {
            this.persistenceUnconfirmed = true;
        }

        public OutputCommitReceipt build() {
            List<Entry> entries = new ArrayList<>(originalAmounts.length);
            for (int i = 0; i < originalAmounts.length; i++) {
                entries.add(
                    new Entry(
                        i,
                        resourceKeys[i],
                        originalAmounts[i],
                        confirmedAmounts[i],
                        unattemptedAmounts[i],
                        attemptedUnknownAmounts[i]));
            }
            return new OutputCommitReceipt(entries, persistenceUnconfirmed);
        }

        private void validateTransition(int productIndex, long amount) {
            if (productIndex < 0 || productIndex >= originalAmounts.length) {
                throw new IndexOutOfBoundsException("productIndex out of bounds: " + productIndex);
            }
            if (amount < 0L) {
                throw new IllegalArgumentException("amount must be >= 0: " + amount);
            }
            if (amount > unattemptedAmounts[productIndex]) {
                throw new IllegalArgumentException(
                    "amount (" + amount
                        + ") exceeds unattempted ("
                        + unattemptedAmounts[productIndex]
                        + ") for product "
                        + productIndex);
            }
        }
    }
}
