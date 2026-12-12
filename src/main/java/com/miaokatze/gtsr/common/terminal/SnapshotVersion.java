// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.terminal;

/** Compare only within one live session and anchor, with raw unsigned distance below 2^31. */
public final class SnapshotVersion {

    public static final int NO_DELTA = -1;

    private SnapshotVersion() {}

    static int next(int previous) {
        int candidate = previous + 1;
        return candidate == NO_DELTA ? 0 : candidate;
    }

    // Signed subtraction wraps intentionally. Exactly half a cycle is ambiguous in both directions.
    public static boolean newer(int candidate, int previous) {
        return candidate - previous > 0;
    }

    public static boolean atLeast(int candidate, int previous) {
        return candidate == previous || newer(candidate, previous);
    }

    public static boolean coversReceipt(int snapshot, int required) {
        return required == NO_DELTA || atLeast(snapshot, required);
    }
}
