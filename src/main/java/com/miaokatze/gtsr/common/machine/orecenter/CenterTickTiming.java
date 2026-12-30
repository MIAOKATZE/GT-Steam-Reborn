// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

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
        MAINTENANCE,
        TOTAL,
        PAYMENT_PREPARATION,
        COMMIT_VALIDATION,
        COMMIT_DEBIT,
        COMMIT_PUBLICATION,
        OUTPUT_PLANNING,
        OUTPUT_APPLICATION,
        INPUT_SNAPSHOT,
        GRAPH_ADVANCE,
        BATCH_FINALIZATION,
        INPUT_DISCOVERY,
        INPUT_STOCK,
        INPUT_FLUID_FRAGMENTS,
        INPUT_SESSION,
        FINALIZATION_BILL,
        FINALIZATION_LISTS,
        FINALIZATION_CHAINS,
        PLANNING_BEFORE_CALL,
        PLANNING_CALL,
        PLANNING_AFTER_CALL
    }

    public enum Yield {
        NONE,
        DEADLINE,
        WORK_LIMIT,
        DEFERRED
    }

    @FunctionalInterface
    public interface Observer {

        void record(IGregTechTileEntity tile, Stage stage, long nanos);

        default void planningWork(IGregTechTileEntity tile, long queries, long hits, long routeHits, int routeChecks,
            int stockEntries, Yield yielded) {}

        default void tickOps(IGregTechTileEntity tile, int meQueries, int moduleScans, int snapshotCalls,
            int markDirtyCalls, int packetSends, int planningCalls, int wakeups) {}

        default void planningCall(IGregTechTileEntity tile, long start, long callStart, long callEnd, long end) {
            record(tile, Stage.PLANNING, end - start);
            record(tile, Stage.PLANNING_BEFORE_CALL, callStart - start);
            record(tile, Stage.PLANNING_CALL, callEnd - callStart);
            record(tile, Stage.PLANNING_AFTER_CALL, end - callEnd);
        }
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

    static void planning(IGregTechTileEntity tile, long start, long callStart, long callEnd) {
        if (start == 0) return;
        Observer current = observer;
        if (current != null) current.planningCall(tile, start, callStart, callEnd, System.nanoTime());
    }

    public static void recordOps(IGregTechTileEntity tile, int meQueries, int moduleScans, int snapshotCalls,
        int markDirtyCalls, int packetSends, int planningCalls, int wakeups) {
        Observer current = observer;
        if (current != null) {
            current.tickOps(
                tile,
                meQueries,
                moduleScans,
                snapshotCalls,
                markDirtyCalls,
                packetSends,
                planningCalls,
                wakeups);
        }
    }

    static void graph(IGregTechTileEntity tile, long start, CenterPlanner.Session session, long queries, long hits,
        long routeHits, int routeChecks, int stockEntries) {
        if (start == 0) return;
        Observer current = observer;
        if (current == null) return;
        long elapsed = System.nanoTime() - start;
        current.record(tile, Stage.GRAPH_ADVANCE, elapsed - session.finalizationNanos);
        if (session.finalizationNanos > 0) current.record(tile, Stage.BATCH_FINALIZATION, session.finalizationNanos);
        if (session.billNanos > 0) current.record(tile, Stage.FINALIZATION_BILL, session.billNanos);
        if (session.listNanos > 0) current.record(tile, Stage.FINALIZATION_LISTS, session.listNanos);
        if (session.chainNanos > 0) current.record(tile, Stage.FINALIZATION_CHAINS, session.chainNanos);
        current.planningWork(tile, queries, hits, routeHits, routeChecks, stockEntries, session.lastYield);
    }
}
