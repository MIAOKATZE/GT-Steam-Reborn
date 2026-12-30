// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.
package com.miaokatze.gtsr.client.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import com.miaokatze.gtsr.client.machinevisual.MachineVisualMeshCache.Result;
import com.miaokatze.miaokatzecore.client.miaomodel.StructureMesh;

/** Exercises admission, atlas reload and VBO lease ownership without a GL context. */
public final class MachineVisualMeshCacheContracts {

    private static final class Lease implements MachineVisualMeshCache.Mesh {

        int closes;
        boolean valid = true, failDelete;

        public boolean valid() {
            return valid;
        }

        public StructureMesh resource() {
            throw new AssertionError("cache admission does not draw");
        }

        public void close() {
            check(++closes == 1, "each lease released once");
            if (failDelete) throw new IllegalStateException("driver cleanup failure");
        }
    }

    private static void coldQueue() {
        MachineVisualMeshCache cache = new MachineVisualMeshCache();
        int[] compiles = { 0 };
        for (int quota : new int[] { 0, 1, 4 }) {
            int[] budget = { quota };
            for (int group = 0; group < 5; group++) {
                Result result = cache.prepare(0, group, 1, false, () -> budget[0] > 0 && budget[0]-- > 0, () -> {
                    compiles[0]++;
                    return new Lease();
                });
                boolean available = group < compiles[0];
                check(available == (result != Result.DEFERRED), "deferral is not a build");
                check(
                    (cache.get(0, group, 1) != null) == available && cache.get(1, group, 1) == null,
                    "layer ownership");
            }
            check(budget[0] == 0, "preparation never spends twice");
        }
        check(compiles[0] == 5 && cache.get(0, 2, 1) != null, "all five become available");
        check(cache.prepare(0, 2, 2, false, () -> false, Lease::new) == Result.DEFERRED, "stale cold miss");
        check(cache.get(0, 2, 1) == null && cache.get(0, 2, 2) == null, "no stale replay or fake draw");
        check(cache.prepare(0, 2, 2, false, () -> true, () -> null) == Result.EMPTY, "empty layer");
        check(cache.get(0, 2, 2) == null, "empty cannot mask terrain");
        check(
            cache.prepare(0, 2, 2, true, () -> { throw new AssertionError(); }, Lease::new) == Result.HIT,
            "a shared skin bypasses the upload budget");
        cache.clear();
    }

    private static void layerOwnership() {
        MachineVisualMeshCache cache = new MachineVisualMeshCache();
        Lease[] parts = { new Lease(), new Lease() };
        for (int layer = 0; layer < parts.length; layer++) {
            Lease lease = parts[layer];
            check(cache.prepare(layer, 2, 1, false, () -> true, () -> lease) == Result.BUILT, "first admission");
            check(cache.complete(2, 1, 3) == (layer == 1), "no partial takeover");
        }
        for (int frame = 0; frame < 10000; frame++) {
            for (int pass = 0; pass < 2; pass++) {
                check(cache.get(pass, 2, 1) == parts[pass], "resident layer is stable");
                check(
                    cache.prepare(pass, 2, 1, false, () -> { throw new AssertionError(); }, Lease::new) == Result.HIT,
                    "steady poses use no upload budget");
            }
        }
        check(cache.get(1, 2, 2) == null && !cache.complete(2, 2, 3), "material revision replaces static mesh");
        parts[1].valid = false;
        check(cache.get(1, 2, 1) == null && !cache.complete(2, 1, 3), "stale UVs revoke the whole group");
        Lease next = new Lease();
        cache.prepare(1, 2, 1, false, () -> true, () -> next);
        check(parts[1].closes == 1 && cache.complete(2, 1, 3), "new atlas takes ownership");
        cache.invalidate(2);
        check(parts[0].closes == 1 && next.closes == 1, "restoration releases all passes");
        cache.clear();
        cache.clear();
    }

    private static void failures() {
        MachineVisualMeshCache cache = new MachineVisualMeshCache();
        try {
            cache.prepare(0, 0, 1, false, () -> true, () -> { throw new IllegalStateException("upload failed"); });
            throw new AssertionError("failed upload was hidden");
        } catch (IllegalStateException expected) {
            check(cache.get(0, 0, 1) == null, "failed native batch is never published or replayed");
        }
        for (int group = 0; group < 2; group++) {
            Lease lease = new Lease();
            lease.failDelete = true;
            cache.prepare(0, group, 1, false, () -> true, () -> lease);
            check(cache.get(0, group, 1) == lease, "successful retry publishes exactly one mesh");
        }
        try {
            cache.clear();
            throw new AssertionError("cleanup failure swallowed");
        } catch (IllegalStateException expected) {
            check(expected.getSuppressed().length == 1, "cleanup attempts all owned leases");
        }
        cache.clear();
    }

    public static void main(String[] args) {
        coldQueue();
        layerOwnership();
        failures();
        System.out.println("PASS MachineVisualMeshCache contracts: " + checks());
        MachineVisualEntranceContracts.main(args);
    }
}
