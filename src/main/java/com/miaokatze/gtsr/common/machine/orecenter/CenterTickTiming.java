// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Optional synchronous timing observation. Ordinary ticks do not allocate or read the clock for this observer. */
public final class CenterTickTiming {

    public enum Stage {
        BASE,
        STRUCTURE,
        PLANNING,
        COMMIT,
        OUTPUT,
        TOTAL,
        PAYMENT_PREPARATION,
        COMMIT_VALIDATION,
        COMMIT_DEBIT,
        COMMIT_PUBLICATION,
        OUTPUT_PLANNING,
        OUTPUT_APPLICATION,
        INPUT_SNAPSHOT,
        GRAPH_ADVANCE,
        BATCH_FINALIZATION
    }

    @FunctionalInterface
    public interface Observer {

        void record(IGregTechTileEntity tile, Stage stage, long nanos);

        default void planningWork(IGregTechTileEntity tile, long queries, long hits, boolean yielded) {}
    }

    private static volatile Observer observer;

    private CenterTickTiming() {}

    /** Test observations are installed and removed by the server thread. */
    public static void observe(Observer next) {
        if (observer != null) throw new IllegalStateException("Another ore center timing observation is active");
        observer = next;
    }

    public static void stop(Observer current) {
        if (observer == current) observer = null;
    }

    static long begin() {
        return observer == null ? 0 : System.nanoTime();
    }

    static void end(IGregTechTileEntity tile, Stage stage, long start) {
        if (start == 0) return;
        Observer current = observer;
        if (current != null) current.record(tile, stage, System.nanoTime() - start);
    }

    static void graph(IGregTechTileEntity tile, long start, long finalization, long queries, long hits,
        boolean yielded) {
        if (start == 0) return;
        Observer current = observer;
        if (current == null) return;
        long elapsed = System.nanoTime() - start;
        current.record(tile, Stage.GRAPH_ADVANCE, elapsed - finalization);
        if (finalization > 0) current.record(tile, Stage.BATCH_FINALIZATION, finalization);
        current.planningWork(tile, queries, hits, yielded);
    }
}
